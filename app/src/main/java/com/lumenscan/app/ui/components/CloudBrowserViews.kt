package com.lumenscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.drive.CloudAccessConfig
import com.lumenscan.app.drive.CloudFileCategory
import com.lumenscan.app.drive.MegaQuotaInfo
import com.lumenscan.app.drive.SupportedCloudFiles
import com.lumenscan.app.model.CloudProvider
import com.lumenscan.app.model.DriveFileItem
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.utils.PdfUtils
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class CloudBreadcrumb(
    val id: String?,
    val label: String
)

internal sealed class CloudEntry(val key: String) {
    data class Folder(
        val id: String,
        val name: String,
        val childFolderCount: Int = 0,
        val childFileCount: Int = 0,
        val modifiedTime: String = ""
    ) : CloudEntry("folder_$id")

    data class FileItem(
        val item: DriveFileItem
    ) : CloudEntry("file_${item.id}")
}

@Composable
internal fun CloudProviderSegmentedBar(
    selectedProvider: CloudProvider,
    driveConnected: Boolean,
    megaConnected: Boolean,
    megaAccent: Color,
    darkTheme: Boolean,
    onSelect: (CloudProvider) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackBg = if (darkTheme) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(trackBg)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ProviderSegmentItem(
            label = "Google Drive",
            connected = driveConnected,
            selected = selectedProvider == CloudProvider.GOOGLE_DRIVE,
            accent = LumenSky,
            darkTheme = darkTheme,
            tag = "cloud_tab_google_drive",
            onClick = { onSelect(CloudProvider.GOOGLE_DRIVE) },
            modifier = Modifier.weight(1f)
        )
        ProviderSegmentItem(
            label = "MEGA Cloud",
            connected = megaConnected,
            selected = selectedProvider == CloudProvider.MEGA,
            accent = megaAccent,
            darkTheme = darkTheme,
            tag = "cloud_tab_mega",
            onClick = { onSelect(CloudProvider.MEGA) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ProviderSegmentItem(
    label: String,
    connected: Boolean,
    selected: Boolean,
    accent: Color,
    darkTheme: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeBg = if (darkTheme) accent.copy(alpha = 0.18f) else Color.White
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) activeBg else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    when {
                        connected -> LumenEmerald
                        selected -> accent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    }
                )
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = if (selected) {
                if (darkTheme) Color.White else accent
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CloudSearchHeaderBar(
    query: String,
    placeholder: String,
    isGridView: Boolean,
    loading: Boolean,
    accent: Color,
    darkTheme: Boolean,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onRefresh: () -> Unit,
    onToggleView: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = if (darkTheme) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.055f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(pillBg)
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cloud_search_input")
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.testTag("cloud_search_clear")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        IconButton(
            onClick = onToggleView,
            modifier = Modifier.testTag("cloud_toggle_view")
        ) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            enabled = !loading,
            onClick = onRefresh,
            modifier = Modifier.testTag("cloud_refresh_button")
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh cloud files",
                tint = if (loading) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun CloudAccountStrip(
    email: String,
    accent: Color,
    quota: MegaQuotaInfo? = null,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = email.firstOrNull()?.uppercase() ?: "C",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
            }
            Text(
                text = email,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("cloud_sign_out_button")
            ) {
                Text(
                    text = "Sign out",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (quota != null && quota.totalBytes > 0L) {
            val fraction = (quota.usedBytes.toFloat() / quota.totalBytes.toFloat()).coerceIn(0f, 1f)
            val pct = (fraction * 100f).toInt()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceAtLeast(0.015f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (fraction > 0.85f) LumenRose else accent)
                    )
                }
                Text(
                    text = "${PdfUtils.formatBytes(quota.usedBytes)} / ${PdfUtils.formatBytes(quota.totalBytes)} ($pct%)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun CloudScopeAndBreadcrumbsBar(
    folderOnly: Boolean,
    accent: Color,
    darkTheme: Boolean,
    accessConfig: CloudAccessConfig,
    breadcrumbs: List<CloudBreadcrumb>,
    summaryText: String,
    onSelectScope: (folderOnly: Boolean) -> Unit,
    onOpenAccessControls: () -> Unit,
    onBreadcrumbClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasCustomRules = accessConfig.restrictToSelectedFolders || !accessConfig.allTypesSelected
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactScopePill(
                label = "LumenScan",
                selected = folderOnly,
                accent = accent,
                darkTheme = darkTheme,
                onClick = { onSelectScope(true) }
            )
            CompactScopePill(
                label = "Supported Docs",
                selected = !folderOnly,
                accent = accent,
                darkTheme = darkTheme,
                onClick = { onSelectScope(false) }
            )
            Spacer(modifier = Modifier.weight(1f))
            if (!folderOnly) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (hasCustomRules) accent.copy(alpha = if (darkTheme) 0.22f else 0.14f)
                            else if (darkTheme) Color.White.copy(alpha = 0.06f)
                            else Color.Black.copy(alpha = 0.05f)
                        )
                        .clickable(onClick = onOpenAccessControls)
                        .testTag("cloud_access_controls_button")
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Folder and file type access",
                        tint = if (hasCustomRules) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (hasCustomRules) "Access*" else "Access",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        color = if (hasCustomRules) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            } else if (summaryText.isNotEmpty()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        if (!folderOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${accessConfig.folderSummaryLabel()} · ${accessConfig.typesSummaryLabel()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = accent.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenAccessControls)
                        .padding(vertical = 2.dp)
                )
                if (summaryText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            if (breadcrumbs.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    breadcrumbs.forEachIndexed { idx, crumb ->
                        val isLast = idx == breadcrumbs.lastIndex
                        Text(
                            text = crumb.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 12.5.sp
                            ),
                            color = if (isLast) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                accent
                            },
                            maxLines = 1,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isLast) { onBreadcrumbClick(idx) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        if (!isLast) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactScopePill(
    label: String,
    selected: Boolean,
    accent: Color,
    darkTheme: Boolean,
    onClick: () -> Unit
) {
    val bg = when {
        selected -> accent.copy(alpha = if (darkTheme) 0.22f else 0.14f)
        darkTheme -> Color.White.copy(alpha = 0.06f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
internal fun CompactCloudFolderRow(
    folder: CloudEntry.Folder,
    onClick: () -> Unit
) {
    val subtitle = buildFolderSubtitle(folder.childFolderCount, folder.childFileCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(LumenAmber.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = "Folder",
                tint = LumenAmber,
                modifier = Modifier.size(23.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open folder",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp)
        )
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        modifier = Modifier.padding(start = 58.dp)
    )
}

@Composable
internal fun CompactCloudFileRow(
    file: DriveFileItem,
    accent: Color,
    restoreBusy: Boolean,
    onView: () -> Unit,
    onImport: () -> Unit,
    onRestoreBackup: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val category = remember(file.name, file.mimeType) { SupportedCloudFiles.classify(file.name, file.mimeType) }
    val isZip = category == CloudFileCategory.BACKUP
    val iconColor = when (category) {
        CloudFileCategory.BACKUP -> LumenEmerald
        CloudFileCategory.PDF -> LumenRose
        CloudFileCategory.WORD -> LumenSky
        CloudFileCategory.SPREADSHEET -> LumenEmerald
        CloudFileCategory.IMAGE, null -> accent
    }
    val typeLabel = remember(file.name, file.mimeType) { SupportedCloudFiles.extensionBadge(file) }
    val shortDate = remember(file.modifiedTime) { formatCloudShortDate(file.modifiedTime) }
    val metaLine = buildString {
        append(typeLabel)
        append(" · ")
        append(PdfUtils.formatBytes(file.sizeBytes))
        if (shortDate.isNotEmpty()) {
            append(" · ")
            append(shortDate)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (isZip) {
                    if (!restoreBusy) onRestoreBackup()
                } else {
                    onView()
                }
            }
            .padding(start = 6.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (category) {
                    CloudFileCategory.BACKUP -> Icons.Default.Archive
                    CloudFileCategory.PDF -> Icons.Default.PictureAsPdf
                    CloudFileCategory.WORD -> Icons.Default.Description
                    CloudFileCategory.SPREADSHEET -> Icons.Default.TableChart
                    CloudFileCategory.IMAGE, null -> Icons.Default.Image
                },
                contentDescription = typeLabel,
                tint = iconColor,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = metaLine,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = if (isZip) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More actions for ${file.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                if (isZip) {
                    DropdownMenuItem(
                        enabled = !restoreBusy,
                        text = { Text("Restore Backup") },
                        leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, tint = LumenEmerald) },
                        onClick = {
                            menuExpanded = false
                            onRestoreBackup()
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Preview") },
                        leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onView()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Import to Scanner") },
                        leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null, tint = accent) },
                        onClick = {
                            menuExpanded = false
                            onImport()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete", color = LumenRose) },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        modifier = Modifier.padding(start = 58.dp)
    )
}

@Composable
internal fun CompactCloudFolderGridTile(
    folder: CloudEntry.Folder,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (darkTheme) Color.White.copy(alpha = 0.065f) else Color.Black.copy(alpha = 0.04f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = "Folder",
            tint = LumenAmber,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildFolderSubtitle(folder.childFolderCount, folder.childFileCount),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun CompactCloudFileGridTile(
    file: DriveFileItem,
    accent: Color,
    darkTheme: Boolean,
    restoreBusy: Boolean,
    onView: () -> Unit,
    onImport: () -> Unit,
    onRestoreBackup: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val category = remember(file.name, file.mimeType) { SupportedCloudFiles.classify(file.name, file.mimeType) }
    val isZip = category == CloudFileCategory.BACKUP
    val iconColor = when (category) {
        CloudFileCategory.BACKUP -> LumenEmerald
        CloudFileCategory.PDF -> LumenRose
        CloudFileCategory.WORD -> LumenSky
        CloudFileCategory.SPREADSHEET -> LumenEmerald
        CloudFileCategory.IMAGE, null -> accent
    }
    val typeLabel = remember(file.name, file.mimeType) { SupportedCloudFiles.extensionBadge(file) }
    val tileBg = if (darkTheme) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tileBg)
            .clickable {
                if (isZip) {
                    if (!restoreBusy) onRestoreBackup()
                } else {
                    onView()
                }
            }
            .padding(bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .background(iconColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (category) {
                    CloudFileCategory.BACKUP -> Icons.Default.Archive
                    CloudFileCategory.PDF -> Icons.Default.PictureAsPdf
                    CloudFileCategory.WORD -> Icons.Default.Description
                    CloudFileCategory.SPREADSHEET -> Icons.Default.TableChart
                    CloudFileCategory.IMAGE, null -> Icons.Default.Image
                },
                contentDescription = typeLabel,
                tint = iconColor,
                modifier = Modifier.size(30.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 0.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$typeLabel · ${PdfUtils.formatBytes(file.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = if (isZip) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More actions for ${file.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (isZip) {
                        DropdownMenuItem(
                            enabled = !restoreBusy,
                            text = { Text("Restore Backup") },
                            leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, tint = LumenEmerald) },
                            onClick = {
                                menuExpanded = false
                                onRestoreBackup()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Preview") },
                            leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onView()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import to Scanner") },
                            leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null, tint = accent) },
                            onClick = {
                                menuExpanded = false
                                onImport()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Delete", color = LumenRose) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun CloudEmptyStateView(
    title: String,
    subtitle: String,
    accent: Color,
    isSearch: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSearch) Icons.Default.CloudOff else Icons.Default.FolderOpen,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(28.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = accent.copy(alpha = 0.16f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onAction)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}

private fun isZipFile(file: DriveFileItem): Boolean =
    file.mimeType == "application/zip" ||
        file.mimeType == "application/x-zip-compressed" ||
        file.name.endsWith(".zip", ignoreCase = true)

private fun buildFolderSubtitle(folderCount: Int, fileCount: Int): String = when {
    folderCount > 0 && fileCount > 0 -> "$folderCount folder${if (folderCount == 1) "" else "s"} · $fileCount file${if (fileCount == 1) "" else "s"}"
    folderCount > 0 -> "$folderCount folder${if (folderCount == 1) "" else "s"}"
    fileCount > 0 -> "$fileCount file${if (fileCount == 1) "" else "s"}"
    else -> "Folder"
}

private fun formatCloudShortDate(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val cleaned = iso.substringBefore(".").removeSuffix("Z")
        val date = parser.parse(cleaned) ?: return ""
        SimpleDateFormat("d MMM yyyy", Locale.US).format(date)
    }.getOrDefault("")
}
