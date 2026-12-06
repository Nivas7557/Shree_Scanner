package com.lumenscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onClearCacheFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    var storageBytes by remember { mutableLongStateOf(ScanStorage.calculateStorageBytes(context)) }
    val versionInfo = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val name = info.versionName ?: "0.0.1"
            val code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)
            "v$name (Build $code)"
        }.getOrDefault("v0.0.1")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Page Setup & PDF Export Defaults
        item {
            GlossPanel(darkTheme = settings.darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Page Setup & PDF Export",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Text("Page Size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PageSizeOption.entries.forEach { size ->
                            FilterChip(
                                selected = settings.pageSetup.pageSize == size,
                                onClick = {
                                    onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(pageSize = size)))
                                },
                                label = { Text(size.label, maxLines = 1) }
                            )
                        }
                    }

                    Text("Orientation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PageOrientationOption.entries.forEach { orient ->
                            FilterChip(
                                selected = settings.pageSetup.orientation == orient,
                                onClick = {
                                    onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(orientation = orient)))
                                },
                                label = { Text(orient.label, maxLines = 1) }
                            )
                        }
                    }

                    Text("Page Margins", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PageMarginOption.entries.forEach { margin ->
                            FilterChip(
                                selected = settings.pageSetup.margin == margin,
                                onClick = {
                                    onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(margin = margin)))
                                },
                                label = { Text(margin.label, maxLines = 1) }
                            )
                        }
                    }

                    Text("Default PDF Quality", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfQuality.entries.forEach { q ->
                            FilterChip(
                                selected = settings.defaultQuality == q,
                                onClick = { onSettingsChange(settings.copy(defaultQuality = q)) },
                                label = { Text(q.label, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Flatbed, Edge Detection & Magnet Processing Defaults
        item {
            GlossPanel(darkTheme = settings.darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Scan & Flatbed Engine",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Straighten, contentDescription = null, tint = LumenSky, modifier = Modifier.size(16.dp))
                                Text("Flatbed Deskew & Dewarp", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = "Levels tilted rows & flattens curved paper lines like a flatbed scanner.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.flatbedDewarp,
                            onCheckedChange = { onSettingsChange(settings.copy(flatbedDewarp = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.GpsFixed, contentDescription = null, tint = LumenSky, modifier = Modifier.size(16.dp))
                                Text("Magnetic Edge Snap", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = "Automatically locks dragged crop handles onto strong paper edges.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.magnetSnapEnabled,
                            onCheckedChange = { onSettingsChange(settings.copy(magnetSnapEnabled = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Auto Detect Page Edges", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Automatically finds document corners on capture & import.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoDetectEdges,
                            onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                        )
                    }

                    Text("Default Clarity Filter", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.defaultFilter == mode,
                                onClick = { onSettingsChange(settings.copy(defaultFilter = mode)) },
                                label = { Text(mode.label, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        // 3. Appearance, Naming & Default Watermark
        item {
            GlossPanel(darkTheme = settings.darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Appearance & Naming",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Glossy Dark Mode", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Toggle between dark studio glass and bright light UI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.darkTheme,
                            onCheckedChange = { onSettingsChange(settings.copy(darkTheme = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                        )
                    }

                    OutlinedTextField(
                        value = settings.defaultDocPrefix,
                        onValueChange = { onSettingsChange(settings.copy(defaultDocPrefix = it)) },
                        label = { Text("Default Document Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = settings.defaultWatermark,
                        onValueChange = { onSettingsChange(settings.copy(defaultWatermark = it)) },
                        label = { Text("Default Privacy Watermark (Optional)") },
                        placeholder = { Text("e.g. FOR VERIFICATION ONLY") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 4. Storage & App Info
        item {
            GlossPanel(darkTheme = settings.darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.SettingsSuggest, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Storage & App Info",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Text(
                        text = "Local scans & cache: ${PdfUtils.formatBytes(storageBytes)}",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedButton(
                        onClick = {
                            val freed = ScanStorage.clearExportCache(context)
                            storageBytes = ScanStorage.calculateStorageBytes(context)
                            onClearCacheFeedback("Cleared ${PdfUtils.formatBytes(freed)} of export cache")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Clear Export PDF Cache")
                    }

                    Text(
                        text = "LumenScan $versionInfo · com.lumenscan.app",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
