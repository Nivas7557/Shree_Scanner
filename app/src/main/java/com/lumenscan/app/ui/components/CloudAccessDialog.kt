package com.lumenscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.drive.CloudAccessConfig
import com.lumenscan.app.drive.CloudFileCategory
import com.lumenscan.app.drive.ParsedCloudDocumentPreview
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky

internal data class SelectableCloudFolder(
    val id: String,
    val name: String,
    val depth: Int = 0,
    val docCountLabel: String = ""
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CloudAccessControlDialog(
    providerTitle: String,
    accent: Color,
    initialConfig: CloudAccessConfig,
    availableFolders: List<SelectableCloudFolder>,
    foldersLoading: Boolean,
    onRefreshFolders: () -> Unit,
    onApply: (CloudAccessConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategories by remember(initialConfig) { mutableStateOf(initialConfig.allowedCategories) }
    var restrictFolders by remember(initialConfig) { mutableStateOf(initialConfig.restrictToSelectedFolders) }
    var selectedFolderIds by remember(initialConfig) { mutableStateOf(initialConfig.allowedFolderIds) }
    var folderNames by remember(initialConfig) { mutableStateOf(initialConfig.allowedFolderNames) }
    var hideEmpty by remember(initialConfig) { mutableStateOf(initialConfig.hideEmptyOrMediaFolders) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "$providerTitle Access & Filters",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Choose which document extensions & folders LumenScan shows. Videos and unsupported media are always excluded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // File Types Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Allowed File Types",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { selectedCategories = CloudFileCategory.entries.toSet() }
                        ) {
                            Text("All", fontSize = 12.sp)
                        }
                        TextButton(
                            onClick = {
                                selectedCategories = setOf(
                                    CloudFileCategory.PDF,
                                    CloudFileCategory.WORD,
                                    CloudFileCategory.SPREADSHEET
                                )
                            }
                        ) {
                            Text("Docs Only", fontSize = 12.sp)
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CloudFileCategory.entries.forEach { category ->
                        val active = category in selectedCategories
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedCategories = if (active) {
                                    if (selectedCategories.size > 1) selectedCategories - category else selectedCategories
                                } else {
                                    selectedCategories + category
                                }
                            },
                            label = { Text(category.shortLabel, fontSize = 12.sp) },
                            leadingIcon = if (active) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else null
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp)

                // Folder Scope Section
                Text(
                    text = "Folder Access",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !restrictFolders,
                        onClick = { restrictFolders = false },
                        label = { Text("All Folders", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = restrictFolders,
                        onClick = {
                            restrictFolders = true
                            if (availableFolders.isEmpty() && !foldersLoading) {
                                onRefreshFolders()
                            }
                        },
                        label = {
                            Text(
                                if (selectedFolderIds.isEmpty()) "Specific Folders"
                                else "Selected (${selectedFolderIds.size})",
                                fontSize = 12.sp
                            )
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { hideEmpty = !hideEmpty }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hide empty / video-only folders",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = "Show only folders with supported docs",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hideEmpty,
                        onCheckedChange = { hideEmpty = it }
                    )
                }

                if (restrictFolders) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select folders to list",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onRefreshFolders, enabled = !foldersLoading) {
                                Text(if (foldersLoading) "Loading…" else "Reload", fontSize = 11.5.sp)
                            }
                        }

                        if (foldersLoading && availableFolders.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else if (availableFolders.isEmpty()) {
                            Text(
                                text = "No subfolders found in this account yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        } else {
                            availableFolders.forEach { folder ->
                                val checked = folder.id in selectedFolderIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (checked) {
                                                selectedFolderIds = selectedFolderIds - folder.id
                                            } else {
                                                selectedFolderIds = selectedFolderIds + folder.id
                                                folderNames = folderNames + (folder.id to folder.name)
                                            }
                                        }
                                        .padding(
                                            start = (folder.depth * 14).dp,
                                            end = 4.dp,
                                            top = 2.dp,
                                            bottom = 2.dp
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            if (isChecked) {
                                                selectedFolderIds = selectedFolderIds + folder.id
                                                folderNames = folderNames + (folder.id to folder.name)
                                            } else {
                                                selectedFolderIds = selectedFolderIds - folder.id
                                            }
                                        }
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = LumenAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (folder.docCountLabel.isNotEmpty()) {
                                            Text(
                                                text = folder.docCountLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                onClick = {
                    val finalRestrict = restrictFolders && selectedFolderIds.isNotEmpty()
                    onApply(
                        CloudAccessConfig(
                            allowedCategories = selectedCategories,
                            restrictToSelectedFolders = finalRestrict,
                            allowedFolderIds = selectedFolderIds,
                            allowedFolderNames = folderNames,
                            hideEmptyOrMediaFolders = hideEmpty
                        )
                    )
                }
            ) {
                Text("Apply", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun CloudOfficePreviewDialog(
    loading: Boolean,
    preview: ParsedCloudDocumentPreview?,
    accent: Color,
    onOpenInExternalApp: () -> Unit,
    onImportAsPages: (ParsedCloudDocumentPreview) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = LumenSky,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = preview?.title ?: "Loading document…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            if (loading || preview == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "${preview.badge} Document",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (!preview.note.isNullOrBlank()) {
                        Text(
                            text = preview.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    preview.lines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview != null && preview.lines.isNotEmpty()) {
                    OutlinedButton(onClick = { onImportAsPages(preview) }) {
                        Text("Import", maxLines = 1)
                    }
                }
                Button(
                    enabled = preview != null,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                    onClick = onOpenInExternalApp
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open in App", color = Color.White, maxLines = 1)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
