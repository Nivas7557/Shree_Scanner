package com.lumenscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.BackupCompressionMode
import com.lumenscan.app.model.BackupDatePreset
import com.lumenscan.app.model.BackupOptions
import com.lumenscan.app.model.BackupScope
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupBuilderDialog(
    allDocuments: List<SavedDocument>,
    customFolders: List<String>,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onConfirmExport: (BackupOptions) -> Unit
) {
    val palette = LocalGlossPalette.current
    var options by remember { mutableStateOf(BackupOptions()) }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    val availableGroups = remember(customFolders) {
        buildList {
            add(DocumentFolders.IMPORTANT)
            add(DocumentFolders.SHORT_TERM)
            add(DocumentFolders.UNASSIGNED)
            customFolders.forEach { if (it !in this) add(it) }
        }
    }

    val matchedDocs = remember(allDocuments, options) {
        ScanStorage.filterDocsForBackup(allDocuments, options)
    }
    val matchedPages = remember(matchedDocs) { matchedDocs.sumOf { it.pages.size } }
    val estimatedBytes = remember(matchedDocs, options) {
        ScanStorage.estimateBackupBytes(matchedDocs, options)
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val cardFill = if (darkTheme) Color(0xFF101B2E) else Color(0xFFF3F8FD)
    val cardBorder = palette.rimTop.copy(alpha = 0.55f)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (darkTheme) Color(0xF60E1728) else Color(0xFAFFFFFF),
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Archive, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                Column {
                    Text(
                        text = "Custom Backup (.zip)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Choose what to pack & compression mode",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Scope selector (All / ⭐ Important / Custom Groups)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Documents to Include",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BackupScope.entries.forEach { scope ->
                            FilterChip(
                                selected = options.scope == scope,
                                onClick = {
                                    options = options.copy(
                                        scope = scope,
                                        selectedGroups = if (scope == BackupScope.CUSTOM_GROUPS && options.selectedGroups.isEmpty()) {
                                            customFolders.toSet().ifEmpty { setOf(DocumentFolders.IMPORTANT) }
                                        } else {
                                            options.selectedGroups
                                        }
                                    )
                                },
                                label = { Text(scope.label, maxLines = 1) }
                            )
                        }
                    }

                    // Multi-select group picker when Custom Groups is active
                    if (options.scope == BackupScope.CUSTOM_GROUPS) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableGroups.forEach { grp ->
                                val picked = grp in options.selectedGroups
                                FilterChip(
                                    selected = picked,
                                    onClick = {
                                        val next = if (picked) options.selectedGroups - grp else options.selectedGroups + grp
                                        options = options.copy(selectedGroups = next)
                                    },
                                    leadingIcon = if (picked) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null,
                                    label = { Text(grp, maxLines = 1, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }

                // 2. Date Range Filter
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Date Range",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BackupDatePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = options.datePreset == preset,
                                onClick = { options = options.copy(datePreset = preset) },
                                label = { Text(preset.label, maxLines = 1) }
                            )
                        }
                    }
                    if (options.datePreset == BackupDatePreset.CUSTOM_RANGE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardFill,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { pickingStartDate = true }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text("From", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = options.customStartMillis?.let { dateFormatter.format(Date(it)) } ?: "Any start",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.accent
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardFill,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { pickingEndDate = true }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text("To", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = options.customEndMillis?.let { dateFormatter.format(Date(it)) } ?: "Today",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Smart ZIP Compression Selector (Smart Compact is Default!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.Compress, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(15.dp))
                        Text(
                            text = "ZIP Compression",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    BackupCompressionMode.entries.forEach { mode ->
                        val active = options.compressionMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) palette.navPillFill else cardFill)
                                .border(
                                    width = if (active) 1.3.dp else 1.dp,
                                    color = if (active) palette.navPillBorder else cardBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { options = options.copy(compressionMode = mode) }
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (active) palette.accent else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (mode == BackupCompressionMode.SMART_COMPACT) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(LumenEmerald.copy(alpha = 0.2f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "Default",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = LumenEmerald
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = mode.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (active) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }

                // 4. Extra Toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include Expiry Bin", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Keep OFF to skip trashed files",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = options.includeExpiryBin,
                        onCheckedChange = { options = options.copy(includeExpiryBin = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accentDeep)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include App Settings & Signature", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Theme, custom groups & saved signature",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = options.includeSettings,
                        onCheckedChange = { options = options.copy(includeSettings = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accentDeep)
                    )
                }

                // 5. Live Export Summary Strip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.accent.copy(alpha = if (darkTheme) 0.14f else 0.10f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${matchedDocs.size} scan(s) · $matchedPages page(s)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Est. ${PdfUtils.formatBytes(estimatedBytes)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = palette.accent
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = matchedDocs.isNotEmpty() || options.includeSettings,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                onClick = { onConfirmExport(options) }
            ) {
                Text("Export ZIP", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (pickingStartDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = options.customStartMillis)
        DatePickerDialog(
            onDismissRequest = { pickingStartDate = false },
            confirmButton = {
                TextButton(onClick = {
                    options = options.copy(customStartMillis = state.selectedDateMillis)
                    pickingStartDate = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { pickingStartDate = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = state)
        }
    }

    if (pickingEndDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = options.customEndMillis)
        DatePickerDialog(
            onDismissRequest = { pickingEndDate = false },
            confirmButton = {
                TextButton(onClick = {
                    options = options.copy(customEndMillis = state.selectedDateMillis)
                    pickingEndDate = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { pickingEndDate = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = state)
        }
    }
}
