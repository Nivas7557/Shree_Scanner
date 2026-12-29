package shree.lumenscan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import shree.lumenscan.ui.theme.EmbeddedGrooveDivider
import shree.lumenscan.ui.theme.GlossPanel
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LocalGradientThemesEnabled
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.utils.CrashLogEntry
import shree.lumenscan.utils.CrashSeverity
import shree.lumenscan.utils.DeviceDiagnostics
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.StorageBreakdown
import kotlinx.coroutines.delay

enum class SettingsCategory(val label: String, val fullTitle: String, val subtitle: String) {
    SCAN_AI(
        label = "Scan & 3D",
        fullTitle = "Scanner & 3D Engine",
        subtitle = "Default filter, resolution, 3D dewarp & edge snap"
    ),
    APPEARANCE(
        label = "Appearance",
        fullTitle = "Appearance",
        subtitle = "Dark mode, accent theme & library layout"
    ),
    EXPORT_OCR(
        label = "Export",
        fullTitle = "Export & OCR",
        subtitle = "PDF quality, page setup, naming & OCR"
    ),
    STORAGE_CLOUD(
        label = "Storage",
        fullTitle = "Storage & Cloud",
        subtitle = "Save folder, expiry bin, backup & Drive/MEGA"
    ),
    SYSTEM(
        label = "System",
        fullTitle = "Updates & System",
        subtitle = "App updates, biometric lock, health & logs"
    )
}

@Composable
fun SettingsHeroBanner(
    appName: String,
    versionDisplay: String,
    darkTheme: Boolean,
    storage: StorageBreakdown?,
    crashCount: Int,
    fatalCount: Int,
    updateCheckBusy: Boolean = false,
    updateDownloadProgress: Float? = null,
    readyUpdateTag: String? = null,
    updateStatusText: String? = null,
    onOpenCreatorNotes: () -> Unit = {},
    onCheckUpdatesAction: () -> Unit = {},
    onJumpToDiagnostics: () -> Unit,
    onJumpToStorage: () -> Unit,
    onOpenGitHubRepo: (() -> Unit)? = null
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val healthColor = when {
        fatalCount > 0 -> LumenRose
        crashCount > 0 -> LumenAmber
        else -> LumenEmerald
    }
    val healthLabel = when {
        fatalCount > 0 -> "$fatalCount crash${if (fatalCount == 1) "" else "es"}"
        crashCount > 0 -> "$crashCount event${if (crashCount == 1) "" else "s"}"
        else -> "Healthy"
    }

    val sheetBrush = if (gradientEnabled) {
        Brush.verticalGradient(
            listOf(
                palette.surfaceBase.copy(alpha = if (darkTheme) 0.94f else 0.96f),
                palette.panelBottom.copy(alpha = if (darkTheme) 0.90f else 0.92f)
            )
        )
    } else {
        val solid = palette.surfaceBase.copy(alpha = 0.98f)
        Brush.verticalGradient(listOf(solid, solid))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 0.dp)
            .testTag("settings_hero_banner"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$appName Tools",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusSuffix = updateStatusText?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                Text(
                    text = "$versionDisplay$statusSuffix",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (onOpenGitHubRepo != null) {
                    IconButton(
                        onClick = onOpenGitHubRepo,
                        modifier = Modifier.testTag("settings_hero_github_button")
                    ) {
                        GitHubMarkIcon(
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(healthColor.copy(alpha = if (darkTheme) 0.18f else 0.13f))
                        .clickable(onClick = onJumpToDiagnostics)
                        .testTag("settings_health_badge")
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(healthColor)
                    )
                    Text(
                        text = healthLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = healthColor,
                        maxLines = 1
                    )
                }
            }
        }

        //eng Persistent single-line quick action pills: Creator Notes (20s popover) & inline Check Updates.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val pillRim = if (darkTheme) palette.rimTop.copy(alpha = 0.42f) else palette.accent.copy(alpha = 0.28f)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(palette.surfaceBase.copy(alpha = if (darkTheme) 0.92f else 0.95f))
                    .border(0.9.dp, pillRim, CircleShape)
                    .clickable(onClick = onOpenCreatorNotes)
                    .testTag("settings_creator_notes_pill")
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Creator Notes",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val isDownloading = updateDownloadProgress != null
            val isReadyInstall = !readyUpdateTag.isNullOrBlank()
            val updateAccent = when {
                isReadyInstall -> LumenEmerald
                isDownloading -> palette.accent
                else -> palette.accent
            }
            val updateLabel = when {
                isReadyInstall -> "Install $readyUpdateTag"
                updateDownloadProgress != null && updateDownloadProgress >= 0f -> "Downloading ${(updateDownloadProgress * 100f).toInt().coerceIn(0, 100)}%"
                isDownloading -> "Downloading…"
                updateCheckBusy -> "Checking…"
                else -> "Check Updates"
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(
                        if (isReadyInstall) {
                            LumenEmerald.copy(alpha = if (darkTheme) 0.22f else 0.16f)
                        } else {
                            palette.surfaceBase.copy(alpha = if (darkTheme) 0.92f else 0.95f)
                        }
                    )
                    .border(
                        width = if (isReadyInstall || isDownloading) 1.1.dp else 0.9.dp,
                        color = updateAccent.copy(alpha = if (isReadyInstall || isDownloading) 0.72f else 0.34f),
                        shape = CircleShape
                    )
                    .clickable(enabled = !updateCheckBusy, onClick = onCheckUpdatesAction)
                    .testTag("settings_check_updates_pill")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (updateCheckBusy || isDownloading) {
                        CircularProgressIndicator(
                            color = updateAccent,
                            strokeWidth = 1.9.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isReadyInstall) Icons.Default.InstallMobile else Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = updateAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = updateLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isReadyInstall) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (updateDownloadProgress != null && updateDownloadProgress >= 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(updateDownloadProgress.coerceIn(0f, 1f))
                            .height(2.2.dp)
                            .background(palette.accent)
                    )
                }
            }
        }

        // Compact tonal Storage Summary Strip directly below the 2 action pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(sheetBrush)
                .border(0.75.dp, palette.rimTop.copy(alpha = if (darkTheme) 0.30f else 0.22f), RoundedCornerShape(18.dp))
                .clickable(onClick = onJumpToStorage)
                .testTag("settings_storage_summary")
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val total = (storage?.totalBytes ?: 0L).coerceAtLeast(1L)
            val scansFrac = ((storage?.scansBytes ?: 0L).toFloat() / total.toFloat()).coerceIn(0f, 1f)
            val exportFrac = ((storage?.exportCacheBytes ?: 0L).toFloat() / total.toFloat()).coerceIn(0f, 1f)
            val logFrac = ((storage?.crashLogBytes ?: 0L).toFloat() / total.toFloat()).coerceIn(0f, 1f)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = storage?.let {
                        if (it.isPublicStorage) "Public · ${it.storagePathLabel}"
                        else "Sandbox · Tap to move to DCIM"
                    } ?: "App Storage",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = when {
                        storage == null -> MaterialTheme.colorScheme.onSurface
                        storage.isPublicStorage -> LumenEmerald
                        else -> LumenAmber
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Text(
                    text = if (storage != null) PdfUtils.formatBytes(storage.totalBytes) else "…",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.accent
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceVariant.copy(alpha = 0.65f))
            ) {
                if (scansFrac > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(scansFrac)
                            .fillMaxHeight()
                            .background(palette.accent)
                    )
                }
                if (exportFrac > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(exportFrac)
                            .fillMaxHeight()
                            .background(LumenAmber)
                    )
                }
                if (logFrac > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(logFrac)
                            .fillMaxHeight()
                            .background(LumenRose)
                    )
                }
                val rest = (1f - scansFrac - exportFrac - logFrac).coerceAtLeast(0.001f)
                Box(modifier = Modifier.weight(rest).fillMaxHeight())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StorageLegendDot("Raw", storage?.rawBytes, palette.accent.copy(alpha = 0.75f))
                StorageLegendDot("Scans", storage?.processedBytes, palette.accent)
                StorageLegendDot("Cache", storage?.exportCacheBytes, LumenAmber)
                StorageLegendDot("Logs", storage?.crashLogBytes, LumenRose)
            }
        }
    }
}

/**
 * Creator Notes popover dialog with 20-second auto-close timer and manual Close control.
 */
@Composable
fun CreatorNotesPopoverDialog(
    appName: String,
    versionDisplay: String,
    channelLabel: String,
    changelog: String,
    darkTheme: Boolean,
    hasRepoConfigured: Boolean,
    onOpenRepo: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val autoCloseSeconds = 20
    var remainingSec by remember { mutableIntStateOf(autoCloseSeconds) }
    val countdownBar = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        countdownBar.snapTo(1f)
        countdownBar.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = autoCloseSeconds * 1000, easing = LinearEasing)
        )
    }

    LaunchedEffect(Unit) {
        while (remainingSec > 0) {
            delay(1000L)
            remainingSec--
        }
        onDismiss()
    }

    Dialog(onDismissRequest = onDismiss) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("creator_notes_popover_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceBase.copy(alpha = 0.98f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Creator Notes",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$appName $versionDisplay · $channelLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("creator_notes_close_icon")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close creator notes",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.accent.copy(alpha = if (darkTheme) 0.15f else 0.10f),
                        border = BorderStroke(0.9.dp, palette.accent.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Author's Non-Profit Open-Source Mission",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.accent
                            )
                            Text(
                                text = "\"Tired of bloated scanner apps forcing ads, watermarks, and paid walls on basic everyday scans — LumenScan is built free, non-profit, and privacy-first for everyone.\"",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    if (changelog.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 140.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceVariant.copy(alpha = if (darkTheme) 0.55f else 0.50f))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Build Highlights",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasRepoConfigured) {
                            OutlinedButton(
                                onClick = onOpenRepo,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("creator_notes_open_repo")
                            ) {
                                GitHubMarkIcon(tint = palette.accent, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("GitHub Repo", maxLines = 1)
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("creator_notes_close_button")
                        ) {
                            Text(
                                text = "Close (${remainingSec}s)",
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(palette.accent.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(countdownBar.value.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(palette.accent)
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageLegendDot(label: String, bytes: Long?, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = if (bytes != null) "$label ${PdfUtils.formatBytes(bytes)}" else "$label …",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Compact tonal sheet container used in focused category tabs.
 */
@Composable
fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    darkTheme: Boolean,
    testTag: String,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val sheetBrush = if (gradientEnabled) {
        Brush.verticalGradient(
            listOf(
                palette.panelTop.copy(alpha = if (darkTheme) 0.84f else 0.88f),
                palette.panelBottom.copy(alpha = if (darkTheme) 0.74f else 0.74f)
            )
        )
    } else {
        val solid = palette.surfaceBase.copy(alpha = 0.94f)
        Brush.verticalGradient(listOf(solid, solid))
    }
    val rimColor = palette.rimTop.copy(alpha = if (darkTheme) 0.38f else 0.84f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = if (darkTheme) 0.20f else 0.14f))
                    .border(0.6.dp, palette.accent.copy(alpha = 0.28f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (darkTheme) palette.accent else palette.accentDeep,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            trailing?.invoke()
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(sheetBrush)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

/**
 * EXPAND TYPE: Compact accordion card displaying a live 1-line summary pill in the header
 * and smoothly revealing full controls on tap (or automatically when searching).
 */
@Composable
fun ExpandableSettingsCard(
    title: String,
    summary: String,
    icon: ImageVector,
    darkTheme: Boolean,
    testTag: String,
    initialExpanded: Boolean = false,
    forceExpanded: Boolean = false,
    trailingHeaderAction: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    var userExpanded by rememberSaveable(testTag) { mutableStateOf(initialExpanded) }
    val expanded = forceExpanded || userExpanded

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "accordionChevron_$testTag"
    )
    val sheetBrush = if (gradientEnabled) {
        Brush.verticalGradient(
            listOf(
                palette.panelTop.copy(alpha = if (darkTheme) 0.84f else 0.88f),
                palette.panelBottom.copy(alpha = if (darkTheme) 0.74f else 0.74f)
            )
        )
    } else {
        val solid = palette.surfaceBase.copy(alpha = 0.94f)
        Brush.verticalGradient(listOf(solid, solid))
    }
    val rimColor = if (expanded) {
        palette.accent.copy(alpha = if (darkTheme) 0.45f else 0.40f)
    } else {
        palette.rimTop.copy(alpha = if (darkTheme) 0.36f else 0.82f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(sheetBrush)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { userExpanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = if (darkTheme) 0.20f else 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (darkTheme) palette.accent else palette.accentDeep,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (darkTheme) palette.accent else palette.accentDeep,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingHeaderAction?.invoke()
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(210)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EmbeddedGrooveDivider(darkTheme = darkTheme)
                content()
            }
        }
    }
}

/**
 * SWAP TYPE (Segmented Control): Single-row equal-width pill switcher for 2..4 options.
 * Eliminates horizontal scrolling chips and keeps choices compact and visible at once.
 */
@Composable
fun <T> SegmentedSwapBar(
    label: String? = null,
    options: List<T>,
    selected: T,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit,
    darkTheme: Boolean,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(palette.surfaceVariant.copy(alpha = if (darkTheme) 0.56f else 0.48f))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { idx, opt ->
                val isSelected = opt == selected
                val bg by animateColorAsState(
                    targetValue = if (isSelected) palette.navPillFill else Color.Transparent,
                    animationSpec = tween(180),
                    label = "segBg_${testTagPrefix}_$idx"
                )
                val borderCol by animateColorAsState(
                    targetValue = if (isSelected) palette.navPillBorder.copy(alpha = 0.65f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "segBorder_${testTagPrefix}_$idx"
                )
                val txtCol by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (darkTheme) palette.accent else palette.accentDeep
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(180),
                    label = "segTxt_${testTagPrefix}_$idx"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(bg)
                        .border(if (isSelected) 0.8.dp else 0.dp, borderCol, CircleShape)
                        .clickable { onSelect(opt) }
                        .testTag("${testTagPrefix}_$idx")
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = itemLabel(opt),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp
                        ),
                        color = txtCol,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * SWAP TYPE (Compact Multi-Row Grid): Displays 4..6 options in clean 2- or 3-column rows
 * so every choice is immediately visible without awkward horizontal chip scrolling.
 */
@Composable
fun <T> CompactGridSwapSelector(
    label: String? = null,
    options: List<T>,
    selected: T,
    columns: Int = 3,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit,
    darkTheme: Boolean,
    testTagPrefix: String
) {
    val palette = LocalGlossPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val rows = options.chunked(columns.coerceAtLeast(1))
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEachIndexed { colIdx, opt ->
                    val globalIdx = rowIdx * columns + colIdx
                    val isSelected = opt == selected
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) palette.navPillFill else palette.surfaceVariant.copy(alpha = if (darkTheme) 0.50f else 0.44f),
                        animationSpec = tween(180),
                        label = "gridSwapBg_${testTagPrefix}_$globalIdx"
                    )
                    val borderCol = if (isSelected) {
                        palette.navPillBorder.copy(alpha = 0.72f)
                    } else {
                        palette.rimTop.copy(alpha = if (darkTheme) 0.28f else 0.58f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .clickable { onSelect(opt) }
                            .testTag("${testTagPrefix}_$globalIdx")
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = itemLabel(opt),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.5.sp
                            ),
                            color = if (isSelected) {
                                if (darkTheme) palette.accent else palette.accentDeep
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                val remainder = columns - rowItems.size
                repeat(remainder) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * LIST TYPE: Clean, borderless 1-tap action/status row for unified compact Settings lists.
 */
@Composable
fun SettingsActionListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    tint: Color? = null,
    trailingText: String? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String
) {
    val palette = LocalGlossPalette.current
    val resolvedTint = tint ?: palette.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(resolvedTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp
                ),
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = resolvedTint,
                maxLines = 1
            )
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val palette = LocalGlossPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp, horizontal = 2.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (enabled) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.88f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = palette.accentDeep
            )
        )
    }
}

@Composable
fun CompactSplitToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    darkTheme: Boolean,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val shape = RoundedCornerShape(16.dp)
    val tileBrush = when {
        checked && gradientEnabled -> Brush.linearGradient(
            listOf(
                palette.navPillFill,
                palette.secondaryGlow.copy(alpha = if (darkTheme) 0.14f else 0.09f)
            )
        )
        checked -> {
            val c = palette.navPillFill
            Brush.linearGradient(listOf(c, c))
        }
        else -> {
            val c = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.54f else 0.48f)
            Brush.linearGradient(listOf(c, c))
        }
    }

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(tileBrush)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (checked) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.80f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = palette.accentDeep
            )
        )
    }
}

/**
 * Crisp GitHub-style Octocat mark drawn cleanly on Canvas with zero bitmap overhead.
 */
@Composable
fun GitHubMarkIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = (minOf(w, h) * 0.46f)

        drawCircle(
            color = tint.copy(alpha = 0.16f),
            radius = r,
            center = Offset(cx, cy)
        )

        val head = Path().apply {
            moveTo(cx - r * 0.52f, cy - r * 0.18f)
            lineTo(cx - r * 0.56f, cy - r * 0.62f)
            lineTo(cx - r * 0.22f, cy - r * 0.44f)
            cubicTo(
                cx - r * 0.08f, cy - r * 0.49f,
                cx + r * 0.08f, cy - r * 0.49f,
                cx + r * 0.22f, cy - r * 0.44f
            )
            lineTo(cx + r * 0.56f, cy - r * 0.62f)
            lineTo(cx + r * 0.52f, cy - r * 0.18f)
            cubicTo(
                cx + r * 0.66f, cy + r * 0.05f,
                cx + r * 0.56f, cy + r * 0.36f,
                cx + r * 0.26f, cy + r * 0.42f
            )
            lineTo(cx + r * 0.26f, cy + r * 0.88f)
            lineTo(cx - r * 0.26f, cy + r * 0.88f)
            lineTo(cx - r * 0.26f, cy + r * 0.42f)
            cubicTo(
                cx - r * 0.56f, cy + r * 0.36f,
                cx - r * 0.66f, cy + r * 0.05f,
                cx - r * 0.52f, cy - r * 0.18f
            )
            close()
        }
        drawPath(path = head, color = tint)
    }
}

@Composable
fun <T> SettingsChipRow(
    label: String,
    options: List<T>,
    selected: T,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit,
    testTagPrefix: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
                    shape = CircleShape,
                    label = { Text(itemLabel(opt), maxLines = 1) },
                    modifier = Modifier.testTag("${testTagPrefix}_$idx")
                )
            }
        }
    }
}

@Composable
fun DiagnosticsInfoGrid(diagnostics: DeviceDiagnostics, darkTheme: Boolean) {
    val rows = listOf(
        "Package" to diagnostics.packageName,
        "Version" to diagnostics.versionDisplay,
        "Device" to diagnostics.deviceModel,
        "OS" to diagnostics.androidVersion,
        "CPU ABI" to diagnostics.cpuAbi,
        "App Heap" to "${PdfUtils.formatBytes(diagnostics.ramUsedBytes)} / ${PdfUtils.formatBytes(diagnostics.ramMaxBytes)}",
        "Disk Free" to "${PdfUtils.formatBytes(diagnostics.freeStorageBytes)} / ${PdfUtils.formatBytes(diagnostics.totalStorageBytes)}"
    )
    val palette = LocalGlossPalette.current
    val softTint = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.48f else 0.42f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(softTint)
            .border(0.6.dp, palette.rimTop.copy(alpha = if (darkTheme) 0.25f else 0.55f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        rows.forEachIndexed { index, (key, value) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = key,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (index < rows.lastIndex) {
                EmbeddedGrooveDivider(darkTheme = darkTheme)
            }
        }
    }
}

@Composable
fun CrashLogEntryCard(
    entry: CrashLogEntry,
    darkTheme: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onReport: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val (severityColor, severityIcon) = when (entry.severity) {
        CrashSeverity.FATAL -> LumenRose to Icons.Default.ErrorOutline
        CrashSeverity.NON_FATAL -> LumenAmber to Icons.Default.WarningAmber
        CrashSeverity.INFO -> MaterialTheme.colorScheme.primary to Icons.Default.Info
    }

    val entryBg = severityColor.copy(alpha = if (darkTheme) 0.11f else 0.075f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(entryBg)
            .testTag("crash_log_entry_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(severityColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = severityIcon,
                    contentDescription = entry.severity.label,
                    tint = severityColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = entry.severity.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = severityColor
                    )
                    Text(
                        text = "· ${entry.screenBreadcrumb}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = entry.exceptionType,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.formattedTimestamp(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse log" else "Expand log",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (entry.message.isNotBlank()) {
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Thread: ${entry.threadName} · ${entry.memorySummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (darkTheme) 0.12f else 0.05f))
                ) {
                    Text(
                        text = entry.stackTrace.take(3500),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(8.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("copy_crash_log_${entry.id}")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                    TextButton(
                        onClick = onShare,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("share_crash_log_${entry.id}")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    if (onReport != null) {
                        TextButton(
                            onClick = onReport,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("report_crash_log_${entry.id}")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("GitHub")
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_crash_log_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete crash log",
                            tint = LumenRose,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyCrashLogBanner(darkTheme: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LumenEmerald.copy(alpha = if (darkTheme) 0.14f else 0.10f))
            .testTag("crash_log_empty_banner")
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(LumenEmerald.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.BugReport,
                contentDescription = null,
                tint = LumenEmerald,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "No crashes recorded",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp),
                color = LumenEmerald
            )
            Text(
                text = "Global crash protection is active and stores traces locally.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Compact anchored overlay dropdown row — replaces tall multi-button segmented strips with
 * a crisp single-line row and a glass pill displaying the active value.
 */
@Composable
fun <T> SettingsDropdownRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    options: List<T>,
    selected: T,
    itemLabel: (T) -> String,
    itemSubtitle: ((T) -> String?)? = null,
    onSelect: (T) -> Unit,
    darkTheme: Boolean,
    tint: Color? = null,
    testTagPrefix: String
) {
    val palette = LocalGlossPalette.current
    val resolvedTint = tint ?: palette.accent
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = true }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("${testTagPrefix}_dropdown"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(resolvedTint.copy(alpha = if (darkTheme) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = resolvedTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(resolvedTint.copy(alpha = if (darkTheme) 0.16f else 0.11f))
                        .border(
                            width = 0.75.dp,
                            color = resolvedTint.copy(alpha = if (darkTheme) 0.44f else 0.34f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = itemLabel(selected),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        color = if (darkTheme) palette.accent else palette.accentDeep,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Choose $title",
                        tint = if (darkTheme) palette.accent else palette.accentDeep,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier
                        .background(palette.surfaceBase.copy(alpha = 0.98f))
                        .testTag("${testTagPrefix}_menu")
                ) {
                    options.forEach { opt ->
                        val isSelected = opt == selected
                        val sub = itemSubtitle?.invoke(opt)
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = itemLabel(opt),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 13.5.sp
                                        ),
                                        color = if (isSelected) resolvedTint else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!sub.isNullOrBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = resolvedTint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                expanded = false
                                onSelect(opt)
                            },
                            modifier = Modifier.testTag("${testTagPrefix}_opt_${itemLabel(opt).lowercase().replace(' ', '_')}")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean borderless-feel grouped container with optional subtle section caption (zero duplicate headers).
 */
@Composable
fun SettingsCompactGroup(
    caption: String? = null,
    darkTheme: Boolean,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (!caption.isNullOrBlank()) {
            Text(
                text = caption.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(palette.surfaceBase.copy(alpha = if (darkTheme) 0.78f else 0.90f))
                .border(
                    width = 0.8.dp,
                    color = palette.rimTop.copy(alpha = if (darkTheme) 0.30f else 0.65f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
    }
}
