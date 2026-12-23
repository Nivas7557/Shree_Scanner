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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowBack
import com.lumenscan.app.model.DriveFileItem
import com.lumenscan.app.ui.theme.LumenSky
import kotlinx.coroutines.launch

enum class BackupDestination {
    LOCAL,
    GOOGLE_DRIVE,
    MEGA
}

enum class RestoreCloudSource {
    GOOGLE_DRIVE,
    MEGA
}

data class CloudBackupOption(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedLabel: String,
    val source: RestoreCloudSource,
    val driveItem: DriveFileItem? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupBuilderDialog(
    allDocuments: List<SavedDocument>,
    customFolders: List<String>,
    darkTheme: Boolean,
    driveConnectedEmail: String? = null,
    megaConnectedEmail: String? = null,
    onDismiss: () -> Unit,
    onConfirmDestination: (BackupOptions, BackupDestination) -> Unit
) {
    var step by remember { mutableStateOf(0) } // 0 = options, 1 = pick destination (zero bytes written yet!)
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
    val modeEstimates = remember(matchedDocs, options.includeExpiryBin, options.includeSettings) {
        BackupCompressionMode.entries.associateWith { mode ->
            ScanStorage.estimateBackupBytes(matchedDocs, options.copy(compressionMode = mode))
        }
    }
    val estimatedBytes = modeEstimates[options.compressionMode] ?: 0L

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val cardFill = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.65f else 0.54f)
    val cardBorder = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.75f)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceBase,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (step == 0) Icons.Default.Archive else Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = if (step == 0) "Custom Backup (.zip)" else "Choose Destination",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = if (step == 0) {
                            "Choose what to pack & compression mode"
                        } else {
                            "ZIP is built only after you pick a destination"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            if (step == 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            Column {
                                Text(
                                    text = "${matchedDocs.size} scan(s) · $matchedPages page(s)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${options.compressionMode.label} · 0 B used until started",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "~${PdfUtils.formatBytes(estimatedBytes)}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = palette.accent
                            )
                        }
                    }

                    BackupDestinationRow(
                        icon = Icons.Default.PhoneAndroid,
                        iconTint = palette.accent,
                        title = "Save to Phone (Local)",
                        subtitle = "Pick a folder first — streams ZIP directly with zero duplicate cache copy",
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = { onConfirmDestination(options, BackupDestination.LOCAL) }
                    )

                    BackupDestinationRow(
                        icon = Icons.Default.CloudUpload,
                        iconTint = LumenSky,
                        title = "Google Drive · LumenScan/Backups",
                        subtitle = if (!driveConnectedEmail.isNullOrBlank()) {
                            "Signed in as $driveConnectedEmail · builds & uploads in background"
                        } else {
                            "Sign in & upload to LumenScan/Backups folder"
                        },
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = { onConfirmDestination(options, BackupDestination.GOOGLE_DRIVE) }
                    )

                    BackupDestinationRow(
                        icon = Icons.Default.CloudUpload,
                        iconTint = Color(0xFFEF4444),
                        title = "MEGA Cloud · LumenScan/Backups",
                        subtitle = if (!megaConnectedEmail.isNullOrBlank()) {
                            "Signed in as $megaConnectedEmail · builds & uploads in background"
                        } else {
                            "Sign in & upload to LumenScan/Backups folder"
                        },
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = { onConfirmDestination(options, BackupDestination.MEGA) }
                    )
                }
            } else {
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
                            val modeBytes = modeEstimates[mode] ?: 0L
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "~${PdfUtils.formatBytes(modeBytes)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp
                                    ),
                                    color = if (active) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                if (active) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                }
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
            }
        },
        confirmButton = {
            if (step == 0) {
                Button(
                    enabled = matchedDocs.isNotEmpty() || options.includeSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                    onClick = { step = 1 }
                ) {
                    Text("Next: Destination", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            if (step == 1) {
                TextButton(onClick = { step = 0 }) { Text("Back") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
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

data class ReadyBackupFile(
    val file: File,
    val displayName: String,
    val documentCount: Int,
    val imageCount: Int,
    val compressionLabel: String
)

/**
 * Shown right after the backup ZIP finishes building so the user can choose
 * Local Device Storage, Cloud (Google Drive or MEGA Cloud), or both.
 */
@Composable
fun BackupReadyDestinationDialog(
    ready: ReadyBackupFile,
    darkTheme: Boolean,
    driveConnectedEmail: String?,
    megaConnectedEmail: String?,
    savedLocal: Boolean,
    savedDrive: Boolean,
    savedMega: Boolean,
    uploadingTarget: String?,
    onSaveLocal: () -> Unit,
    onUploadGoogleDrive: () -> Unit,
    onUploadMega: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val cardFill = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.65f else 0.54f)
    val cardBorder = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.75f)
    val busy = uploadingTarget != null

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = palette.surfaceBase,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = LumenEmerald,
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Text(
                        text = "Backup Ready!",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Choose where to save your backup ZIP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Ready file summary strip
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LumenEmerald.copy(alpha = if (darkTheme) 0.14f else 0.10f),
                    border = BorderStroke(1.dp, LumenEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = ready.displayName,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "${PdfUtils.formatBytes(ready.file.length())} · ${ready.documentCount} scan(s) · ${ready.imageCount} image(s) · ${ready.compressionLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 1. Local Device Storage Destination
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardFill)
                        .border(1.dp, if (savedLocal) LumenEmerald.copy(alpha = 0.65f) else cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Local Storage",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        if (savedLocal) {
                            Text(
                                text = "Saved",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = LumenEmerald
                            )
                        }
                    }
                    Text(
                        text = "Save directly into Downloads, SD card, or any phone folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onSaveLocal,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (savedLocal) Icons.Default.Check else Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (savedLocal) " Save Another Local Copy" else " Save to Phone (Local)",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                // 2. Cloud Storage Destination (Google Drive or MEGA Cloud)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardFill)
                        .border(1.dp, if (savedDrive || savedMega) LumenEmerald.copy(alpha = 0.65f) else cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Cloud Storage",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Text(
                        text = "Uploads in the background — track, pause, or cancel from the top-right progress icon.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Google Drive button
                    OutlinedButton(
                        onClick = onUploadGoogleDrive,
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uploadingTarget == "gdrive") {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                            Text(" Uploading to Google Drive...", maxLines = 1)
                        } else {
                            Icon(
                                imageVector = if (savedDrive) Icons.Default.Check else Icons.Default.CloudUpload,
                                contentDescription = null,
                                tint = if (savedDrive) LumenEmerald else palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            val label = when {
                                savedDrive -> " Uploaded to Google Drive"
                                !driveConnectedEmail.isNullOrBlank() -> " Google Drive ($driveConnectedEmail)"
                                else -> " Upload to Google Drive"
                            }
                            Text(label, maxLines = 1)
                        }
                    }

                    // MEGA Cloud button
                    OutlinedButton(
                        onClick = onUploadMega,
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uploadingTarget == "mega") {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                            Text(" Uploading to MEGA Cloud...", maxLines = 1)
                        } else {
                            Icon(
                                imageVector = if (savedMega) Icons.Default.Check else Icons.Default.CloudUpload,
                                contentDescription = null,
                                tint = if (savedMega) LumenEmerald else Color(0xFFEF4444),
                                modifier = Modifier.size(16.dp)
                            )
                            val label = when {
                                savedMega -> " Uploaded to MEGA Cloud"
                                !megaConnectedEmail.isNullOrBlank() -> " MEGA Cloud ($megaConnectedEmail)"
                                else -> " Upload to MEGA Cloud"
                            }
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = onDismiss
            ) {
                Text(
                    text = if (savedLocal || savedDrive || savedMega) "Done" else "Close",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}

@Composable
private fun BackupDestinationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    cardFill: Color,
    cardBorder: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardFill)
            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Lets users choose whether to restore a backup ZIP from Local Phone Storage
 * or directly from their Cloud `LumenScan/Backups` folder (Google Drive / MEGA).
 */
@Composable
fun RestoreSourceDialog(
    darkTheme: Boolean,
    driveConnectedEmail: String?,
    megaConnectedEmail: String?,
    onPickLocalZip: () -> Unit,
    onLoadCloudBackups: suspend (RestoreCloudSource) -> Result<List<CloudBackupOption>>,
    onSelectCloudBackup: (CloudBackupOption) -> Unit,
    onSignInAndLoad: (RestoreCloudSource, onSignedIn: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val cardFill = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.65f else 0.54f)
    val cardBorder = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.75f)

    var activeSource by remember { mutableStateOf<RestoreCloudSource?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cloudItems by remember { mutableStateOf<List<CloudBackupOption>>(emptyList()) }

    fun fetchList(source: RestoreCloudSource) {
        activeSource = source
        loading = true
        errorMsg = null
        scope.launch {
            val res = onLoadCloudBackups(source)
            loading = false
            res.onSuccess { cloudItems = it }
                .onFailure {
                    cloudItems = emptyList()
                    errorMsg = it.message ?: "Could not load backups"
                }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceBase,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = when (activeSource) {
                            RestoreCloudSource.GOOGLE_DRIVE -> "Google Drive Backups"
                            RestoreCloudSource.MEGA -> "MEGA Cloud Backups"
                            null -> "Restore Backup"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = if (activeSource == null) {
                            "Choose local ZIP or cloud LumenScan/Backups"
                        } else {
                            "Tap a backup ZIP to download & restore"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            val source = activeSource
            if (source == null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BackupDestinationRow(
                        icon = Icons.Default.PhoneAndroid,
                        iconTint = palette.accent,
                        title = "From Phone (Local ZIP)",
                        subtitle = "Pick a saved .zip backup from Downloads or SD card",
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = {
                            onDismiss()
                            onPickLocalZip()
                        }
                    )
                    BackupDestinationRow(
                        icon = Icons.Default.Cloud,
                        iconTint = LumenSky,
                        title = "From Google Drive",
                        subtitle = if (!driveConnectedEmail.isNullOrBlank()) {
                            "Browse LumenScan/Backups ($driveConnectedEmail)"
                        } else {
                            "Sign in to browse LumenScan/Backups"
                        },
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = {
                            if (!driveConnectedEmail.isNullOrBlank()) {
                                fetchList(RestoreCloudSource.GOOGLE_DRIVE)
                            } else {
                                onSignInAndLoad(RestoreCloudSource.GOOGLE_DRIVE) {
                                    fetchList(RestoreCloudSource.GOOGLE_DRIVE)
                                }
                            }
                        }
                    )
                    BackupDestinationRow(
                        icon = Icons.Default.Cloud,
                        iconTint = Color(0xFFEF4444),
                        title = "From MEGA Cloud",
                        subtitle = if (!megaConnectedEmail.isNullOrBlank()) {
                            "Browse LumenScan/Backups ($megaConnectedEmail)"
                        } else {
                            "Sign in to browse LumenScan/Backups"
                        },
                        cardFill = cardFill,
                        cardBorder = cardBorder,
                        onClick = {
                            if (!megaConnectedEmail.isNullOrBlank()) {
                                fetchList(RestoreCloudSource.MEGA)
                            } else {
                                onSignInAndLoad(RestoreCloudSource.MEGA) {
                                    fetchList(RestoreCloudSource.MEGA)
                                }
                            }
                        }
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        loading -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 22.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(strokeWidth = 2.4.dp, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "  Loading backups…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        errorMsg != null -> {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFEF4444),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        cloudItems.isEmpty() -> {
                            Text(
                                text = "No backup .zip files found inside LumenScan/Backups yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                cloudItems.forEach { backup ->
                                    BackupDestinationRow(
                                        icon = Icons.Default.Archive,
                                        iconTint = if (source == RestoreCloudSource.GOOGLE_DRIVE) LumenSky else Color(0xFFEF4444),
                                        title = backup.name,
                                        subtitle = buildString {
                                            if (backup.sizeBytes > 0L) append(PdfUtils.formatBytes(backup.sizeBytes))
                                            if (backup.modifiedLabel.isNotBlank()) {
                                                if (isNotEmpty()) append(" · ")
                                                append(backup.modifiedLabel)
                                            }
                                        }.ifBlank { "Backup ZIP" },
                                        cardFill = cardFill,
                                        cardBorder = cardBorder,
                                        onClick = {
                                            onDismiss()
                                            onSelectCloudBackup(backup)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val source = activeSource
            if (source != null) {
                TextButton(onClick = { fetchList(source) }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Refresh")
                }
            }
        },
        dismissButton = {
            if (activeSource != null) {
                TextButton(onClick = {
                    activeSource = null
                    errorMsg = null
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Back")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
