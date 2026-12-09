package com.lumenscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.GlossThemeStyle
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.resolveGlossPalette
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onClearCacheFeedback: (String) -> Unit,
    backupBusy: Boolean = false,
    onExportBackupZip: () -> Unit = {},
    onRestoreBackupZip: () -> Unit = {},
    onOpenQuickStartGuide: () -> Unit = {},
    onPickCustomSaveFolder: () -> Unit = {},
    onResetSaveFolder: () -> Unit = {}
) {
    val context = LocalContext.current
    val glossPalette = LocalGlossPalette.current
    val dynamicAccent = glossPalette.accent
    val dynamicAccentDeep = glossPalette.accentDeep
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
                        Icon(Icons.Default.Description, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(20.dp))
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

                    // Default Save Location (Custom SAF Folder or Built-in Downloads/Gallery)
                    val hasCustomSave = settings.customSaveTreeUri.isNotBlank()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (settings.darkTheme) Color.White.copy(alpha = 0.05f)
                                else Color.Black.copy(alpha = 0.03f)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Default Save Location",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            text = if (hasCustomSave) {
                                "Custom folder: ${settings.customSaveFolderLabel.ifBlank { "Selected Folder" }}"
                            } else {
                                "Default: PDF/ZIP → Downloads/LumenScan · JPG → Pictures/LumenScan"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onPickCustomSaveFolder,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = dynamicAccentDeep)
                            ) {
                                Text(
                                    text = if (hasCustomSave) "Change Folder" else "Choose Save Folder",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            if (hasCustomSave) {
                                OutlinedButton(
                                    onClick = onResetSaveFolder,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Reset Default", style = MaterialTheme.typography.labelMedium)
                                }
                            }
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
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(20.dp))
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
                                Icon(Icons.Default.Straighten, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(16.dp))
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
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = dynamicAccentDeep)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.GpsFixed, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(16.dp))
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
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = dynamicAccentDeep)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Auto AI Edge Detection", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Run AI automatically on capture. When OFF, opens with clean 4 corners — tap AI anytime.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoDetectEdges,
                            onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = dynamicAccentDeep)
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
                        Icon(Icons.Default.Palette, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(20.dp))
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
                            Text("Dark Mode", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Switch between dark studio and eye-comfort light UI.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.darkTheme,
                            onCheckedChange = { onSettingsChange(settings.copy(darkTheme = it)) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = dynamicAccentDeep
                            )
                        )
                    }

                    // Single compact row of 4 glossy theme mini-tiles
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = "Theme Style",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            GlossThemeStyle.entries.forEach { style ->
                                val preview = resolveGlossPalette(style, settings.darkTheme)
                                val isSelected = settings.glossThemeStyle == style
                                Surface(
                                    shape = RoundedCornerShape(13.dp),
                                    color = Color.Transparent,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.7.dp else 1.dp,
                                        color = if (isSelected) preview.accent else preview.rimTop.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(13.dp))
                                        .clickable {
                                            onSettingsChange(settings.copy(glossThemeStyle = style))
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier.background(
                                            Brush.linearGradient(listOf(preview.panelTop, preview.panelBottom))
                                        )
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .fillMaxWidth()
                                                .height(14.dp)
                                                .background(
                                                    Brush.verticalGradient(listOf(preview.specularTop, Color.Transparent))
                                                )
                                        )
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 6.dp, vertical = 9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.linearGradient(
                                                            listOf(preview.accent, preview.secondaryGlow)
                                                        )
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        Icons.Default.Check,
                                                        contentDescription = "Active theme",
                                                        tint = if (settings.darkTheme) Color(0xFF04101B) else Color.White,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = style.shortLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 11.sp
                                                ),
                                                color = if (isSelected) preview.accent else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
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
                        Icon(Icons.Default.SettingsSuggest, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Storage & App Info",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    // Expiry Bin (Trash) Validity Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(17.dp))
                            Text(
                                text = "Expiry Bin Validity",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = if (settings.binValidityDays > 0) {
                                "Deleted & expired Short-Term scans stay in Bin for ${settings.binValidityDays} days. Files expiring today glow on the Bin icon."
                            } else {
                                "Manual mode: trashed scans stay in Bin until you permanently empty them."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val binOptions = listOf(
                                7 to "7 Days",
                                15 to "15 Days",
                                30 to "30 Days",
                                60 to "60 Days",
                                90 to "90 Days",
                                0 to "Manual"
                            )
                            binOptions.forEach { (days, label) ->
                                FilterChip(
                                    selected = settings.binValidityDays == days,
                                    onClick = { onSettingsChange(settings.copy(binValidityDays = days)) },
                                    label = { Text(label, maxLines = 1) }
                                )
                            }
                        }
                    }

                    // 1-Tap Offline Full Backup & Restore (.zip) for effortless phone transfers
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Archive, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(17.dp))
                            Text(
                                text = "Selective Compressed Backup & Restore (.zip)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = "Pick All, ⭐ Important, Custom Groups, or Date Ranges with Smart Compact ZIP compression (or Lossless Full) for fast transfer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onExportBackupZip,
                                enabled = !backupBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = dynamicAccentDeep),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (backupBusy) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Text(" Backup ZIP", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRestoreBackupZip,
                                enabled = !backupBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Restore ZIP", maxLines = 1)
                            }
                        }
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

        // Help & Interactive Quick Start Guide (replay anytime)
        item {
            GlossPanel(darkTheme = settings.darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Quick Start Guide & Hints",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Text(
                        text = "Revisit the 5-step walkthrough covering Smart Crop segments, Torn-Corner Paper Fill, Printer Pro alignment, Biometric Vault, and Cloud Sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenQuickStartGuide,
                        colors = ButtonDefaults.buttonColors(containerColor = dynamicAccentDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.MenuBook,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(" Open 5-Step Quick Start Guide", color = Color.White, maxLines = 1)
                    }
                }
            }
        }
    }
}
