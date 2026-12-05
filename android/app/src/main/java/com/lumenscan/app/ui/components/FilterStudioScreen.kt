package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class StudioDeckTab { FILTERS, ADJUST, EXPORT }

@Composable
fun FilterStudioScreen(
    pages: List<ScanPage>,
    activeIndex: Int,
    documentTitle: String,
    darkTheme: Boolean,
    driveUploading: Boolean,
    isDriveConnected: Boolean,
    onTitleChange: (String) -> Unit,
    onSelectPage: (Int) -> Unit,
    onEditCrop: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onMergeIdCards: () -> Unit,
    onApplyFilter: (FilterMode, Float, Float, Float) -> Unit,
    onSharePdf: (PdfQuality) -> Unit,
    onExportToDrive: (PdfQuality) -> Unit,
    onSaveToLibrary: () -> Unit
) {
    val activePage = pages.getOrNull(activeIndex) ?: return
    var selectedQuality by remember { mutableStateOf(PdfQuality.HIGH) }
    var activeDeck by remember { mutableStateOf(StudioDeckTab.FILTERS) }

    val previewBitmap = remember(activePage.processedPath) {
        BitmapFactory.decodeFile(activePage.processedPath)
    }

    var filterThumbs by remember { mutableStateOf<Map<FilterMode, Bitmap>>(emptyMap()) }
    LaunchedEffect(activePage.id, activePage.sourcePath, activePage.rotation, activePage.mesh) {
        val thumbs = withContext(Dispatchers.Default) {
            val smallSrc = ScanStorage.decodeSampledBitmap(activePage.sourcePath, 420)
                ?: return@withContext emptyMap()
            val rotated = NativeScannerEngine.rotateBitmap(smallSrc, activePage.rotation)
            val map = mutableMapOf<FilterMode, Bitmap>()
            for (mode in FilterMode.entries) {
                map[mode] = NativeScannerEngine.warpAndFilter(
                    source = rotated,
                    mesh = activePage.mesh,
                    filter = mode,
                    brightness = 0f,
                    contrast = 0f,
                    sharpness = 15f,
                    maxOutputDim = 180
                )
            }
            if (rotated !== smallSrc) rotated.recycle()
            smallSrc.recycle()
            map
        }
        filterThumbs = thumbs
    }

    var brightness by remember(activePage.id, activePage.brightness) {
        mutableStateOf(activePage.brightness)
    }
    var contrast by remember(activePage.id, activePage.contrast) {
        mutableStateOf(activePage.contrast)
    }
    var sharpness by remember(activePage.id, activePage.sharpness) {
        mutableStateOf(activePage.sharpness)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact Top Strip (Inline Title + Edit Points Crop Icon + Save)
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = documentTitle,
                    onValueChange = onTitleChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(LumenSky),
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = { onEditCrop(activeIndex) },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = "Re-edit crop points", tint = LumenSky)
                }

                Button(
                    onClick = onSaveToLibrary,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Default.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Save", color = Color.White, maxLines = 1)
                }
            }
        }

        // Main Document Preview Stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (darkTheme) Color(0xFF05070C) else Color(0xFFE2E8F0))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = documentTitle,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xCC0B0F17))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pages.forEachIndexed { idx, _ ->
                    val selected = idx == activeIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) LumenSkyDeep else Color(0x33FFFFFF))
                            .clickable { onSelectPage(idx) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "P${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }

                if (pages.size > 1) {
                    IconButton(
                        onClick = { onDeletePage(activeIndex) },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete page", tint = LumenRose, modifier = Modifier.size(15.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x3338BDF8))
                        .clickable { onAddPage() }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = LumenSky, modifier = Modifier.size(14.dp))
                        Text(" Page", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }

                if (pages.size == 2) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x3338BDF8))
                            .clickable { onMergeIdCards() }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ViewColumn, contentDescription = null, tint = LumenSky, modifier = Modifier.size(14.dp))
                            Text(" ID Merge", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
        }

        // CamScanner-Style Fixed Bottom Control Deck (Horizontal Tile Strip)
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Clean 3-tab horizontal switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (darkTheme) Color(0x18FFFFFF) else Color(0xFFE2E8F0))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val tabs = listOf(
                        Triple(StudioDeckTab.FILTERS, "Filters", Icons.Default.Palette),
                        Triple(StudioDeckTab.ADJUST, "Adjust", Icons.Default.Tune),
                        Triple(StudioDeckTab.EXPORT, "Export", Icons.Default.PictureAsPdf)
                    )
                    tabs.forEach { (tab, label, icon) ->
                        val active = activeDeck == tab
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) LumenSkyDeep else Color.Transparent)
                                .clickable { activeDeck = tab }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = " $label",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                when (activeDeck) {
                    StudioDeckTab.FILTERS -> {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(FilterMode.entries) { mode ->
                                val selected = activePage.filter == mode
                                val thumb = filterThumbs[mode] ?: previewBitmap
                                Column(
                                    modifier = Modifier
                                        .width(78.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) LumenSky.copy(alpha = 0.16f)
                                            else Color.Transparent
                                        )
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) LumenSky else MaterialTheme.colorScheme.outline,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            onApplyFilter(mode, brightness, contrast, sharpness)
                                        }
                                        .padding(5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = mode.label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 66.dp, height = 62.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        color = if (selected) LumenSky else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    StudioDeckTab.ADJUST -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Contrast", style = MaterialTheme.typography.labelSmall)
                                Text("${contrast.roundToInt()}", style = MaterialTheme.typography.labelSmall)
                            }
                            Slider(
                                value = contrast,
                                onValueChange = { contrast = it },
                                onValueChangeFinished = {
                                    onApplyFilter(activePage.filter, brightness, contrast, sharpness)
                                },
                                valueRange = -35f..35f
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Brightness", style = MaterialTheme.typography.labelSmall)
                                Text("${brightness.roundToInt()}", style = MaterialTheme.typography.labelSmall)
                            }
                            Slider(
                                value = brightness,
                                onValueChange = { brightness = it },
                                onValueChangeFinished = {
                                    onApplyFilter(activePage.filter, brightness, contrast, sharpness)
                                },
                                valueRange = -35f..35f
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Sharpness", style = MaterialTheme.typography.labelSmall)
                                Text("${sharpness.roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                            }
                            Slider(
                                value = sharpness,
                                onValueChange = { sharpness = it },
                                onValueChangeFinished = {
                                    onApplyFilter(activePage.filter, brightness, contrast, sharpness)
                                },
                                valueRange = 0f..100f
                            )
                        }
                    }

                    StudioDeckTab.EXPORT -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PdfQuality.entries.forEach { q ->
                                    FilterChip(
                                        selected = selectedQuality == q,
                                        onClick = { selectedQuality = q },
                                        label = { Text(q.label, maxLines = 1) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onSharePdf(selectedQuality) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Share PDF", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onSaveToLibrary,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Library", maxLines = 1)
                                }
                            }

                            Button(
                                onClick = { onExportToDrive(selectedQuality) },
                                enabled = !driveUploading,
                                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    text = when {
                                        driveUploading -> " Exporting to Drive…"
                                        isDriveConnected -> " Export PDF to Google Drive"
                                        else -> " Connect Drive & Export PDF"
                                    },
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
