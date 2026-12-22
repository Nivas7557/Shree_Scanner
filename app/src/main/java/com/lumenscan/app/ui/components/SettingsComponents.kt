package com.lumenscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGradientThemesEnabled
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.embeddedWell
import com.lumenscan.app.ui.theme.raisedBevel
import com.lumenscan.app.utils.CrashLogEntry
import com.lumenscan.app.utils.CrashSeverity
import com.lumenscan.app.utils.DeviceDiagnostics
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.StorageBreakdown

enum class SettingsCategory(val label: String) {
    ALL("All"),
    SCAN("Scan"),
    EXPORT("Export"),
    APPEARANCE("Theme"),
    SECURITY("Vault & Cloud"),
    STORAGE("Storage"),
    DIAGNOSTICS("Diagnostics")
}

@Composable
fun SettingsHeroBanner(
    appName: String,
    versionDisplay: String,
    darkTheme: Boolean,
    storage: StorageBreakdown?,
    crashCount: Int,
    fatalCount: Int,
    onJumpToDiagnostics: () -> Unit,
    onJumpToStorage: () -> Unit,
    onOpenGitHubRepo: (() -> Unit)? = null
) {
    val palette = LocalGlossPalette.current
    val healthColor = when {
        fatalCount > 0 -> LumenRose
        crashCount > 0 -> LumenAmber
        else -> LumenEmerald
    }
    val healthLabel = when {
        fatalCount > 0 -> "$fatalCount crash${if (fatalCount == 1) "" else "es"} logged"
        crashCount > 0 -> "$crashCount event${if (crashCount == 1) "" else "s"} logged"
        else -> "Healthy · 0 crashes"
    }

    GlossPanel(
        darkTheme = darkTheme,
        cornerRadius = 22.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_hero_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$appName Settings",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = versionDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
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
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onJumpToDiagnostics,
                        shape = RoundedCornerShape(50),
                        color = healthColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, healthColor.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("settings_health_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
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
            }

            // Recessed 3D Segmented Storage Gauge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .embeddedWell(darkTheme = darkTheme, cornerRadius = 14.dp)
                    .clickable(onClick = onJumpToStorage)
                    .testTag("settings_storage_summary")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            text = "App Storage Usage",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (storage != null) PdfUtils.formatBytes(storage.totalBytes) else "Calculating…",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.accent
                        )
                    }

                    storage?.let { s ->
                        Text(
                            text = if (s.isPublicStorage) {
                                "📁 ${s.storagePathLabel}"
                            } else {
                                "⚠️ ${s.storagePathLabel} · Tap to move to DCIM/Camera"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (s.isPublicStorage) LumenEmerald else LumenAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .embeddedWell(darkTheme = darkTheme, cornerRadius = 5.dp)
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
    }
}

@Composable
private fun StorageLegendDot(label: String, bytes: Long?, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = if (bytes != null) "$label ${PdfUtils.formatBytes(bytes)}" else "$label …",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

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
    GlossPanel(
        darkTheme = darkTheme,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .embeddedWell(
                            darkTheme = darkTheme,
                            cornerRadius = 11.dp,
                            tint = palette.accent,
                            accentBorder = palette.accent.copy(alpha = 0.42f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
                trailing?.invoke()
            }
            content()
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
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (enabled) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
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
    val shape = RoundedCornerShape(14.dp)

    val cardModifier = if (gradientEnabled) {
        modifier.raisedBevel(
            darkTheme = darkTheme,
            cornerRadius = 14.dp,
            topColor = palette.panelTop,
            bottomColor = palette.panelBottom,
            accentRim = if (checked) palette.accent.copy(alpha = 0.72f) else palette.rimTop.copy(alpha = 0.55f),
            borderWidth = if (checked) 1.2.dp else 0.9.dp,
            lipDepth = 1.6.dp
        )
    } else {
        modifier
            .clip(shape)
            .background(palette.surfaceVariant.copy(alpha = if (darkTheme) 0.65f else 0.55f))
            .border(
                width = if (checked) 1.25.dp else 1.dp,
                color = if (checked) palette.accent.copy(alpha = 0.70f) else palette.rimTop,
                shape = shape
            )
    }

    Column(
        modifier = cardModifier
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = palette.accentDeep
                )
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (checked) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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

        // Outer ring
        drawCircle(
            color = tint.copy(alpha = 0.16f),
            radius = r,
            center = Offset(cx, cy)
        )

        // Cat silhouette head + ears + shoulders
        val head = Path().apply {
            // Left ear
            moveTo(cx - r * 0.52f, cy - r * 0.18f)
            lineTo(cx - r * 0.56f, cy - r * 0.62f)
            lineTo(cx - r * 0.22f, cy - r * 0.44f)
            // Top dome
            cubicTo(
                cx - r * 0.08f, cy - r * 0.49f,
                cx + r * 0.08f, cy - r * 0.49f,
                cx + r * 0.22f, cy - r * 0.44f
            )
            // Right ear
            lineTo(cx + r * 0.56f, cy - r * 0.62f)
            lineTo(cx + r * 0.52f, cy - r * 0.18f)
            // Right cheek down to body
            cubicTo(
                cx + r * 0.66f, cy + r * 0.05f,
                cx + r * 0.56f, cy + r * 0.36f,
                cx + r * 0.26f, cy + r * 0.42f
            )
            // Right torso
            lineTo(cx + r * 0.26f, cy + r * 0.88f)
            lineTo(cx - r * 0.26f, cy + r * 0.88f)
            // Left torso
            lineTo(cx - r * 0.26f, cy + r * 0.42f)
            // Left cheek up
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .embeddedWell(darkTheme = darkTheme, cornerRadius = 14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rows.forEach { (key, value) ->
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

    val logPalette = LocalGlossPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .raisedBevel(
                darkTheme = darkTheme,
                cornerRadius = 14.dp,
                topColor = logPalette.panelTop,
                bottomColor = logPalette.panelBottom,
                accentRim = severityColor.copy(alpha = 0.50f),
                borderWidth = 0.95.dp,
                lipDepth = 1.6.dp
            )
            .testTag("crash_log_entry_${entry.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(severityColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = severityIcon,
                        contentDescription = entry.severity.label,
                        tint = severityColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.formattedTimestamp(),
                        style = MaterialTheme.typography.labelSmall,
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
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            .embeddedWell(darkTheme = darkTheme, cornerRadius = 10.dp)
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
                                .padding(10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onCopy,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("copy_crash_log_${entry.id}")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        TextButton(
                            onClick = onShare,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("share_crash_log_${entry.id}")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                        if (onReport != null) {
                            TextButton(
                                onClick = onReport,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("report_crash_log_${entry.id}")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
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
}

@Composable
fun EmptyCrashLogBanner(darkTheme: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .embeddedWell(
                darkTheme = darkTheme,
                cornerRadius = 14.dp,
                tint = LumenEmerald,
                accentBorder = LumenEmerald.copy(alpha = 0.45f)
            )
            .testTag("crash_log_empty_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BugReport,
                contentDescription = null,
                tint = LumenEmerald,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "No crashes recorded",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = LumenEmerald
                )
                Text(
                    text = "Global crash protection is active and stores stack traces locally offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
