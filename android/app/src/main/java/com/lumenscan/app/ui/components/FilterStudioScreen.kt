package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import kotlin.math.roundToInt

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

    val previewBitmap = remember(activePage.processedPath) {
        BitmapFactory.decodeFile(activePage.processedPath)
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
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Title & Edit Points Bar
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = documentTitle,
                    onValueChange = onTitleChange,
                    label = { Text("Document Title") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { onEditCrop(activeIndex) }) {
                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Edit Points", maxLines = 1)
                }
            }
        }

        // Main Processed Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)),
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
        }

        // Multi-Page Filmstrip
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pages.forEachIndexed { idx, page ->
                    val thumb: Bitmap? = remember(page.processedPath) {
                        BitmapFactory.decodeFile(page.processedPath)
                    }
                    val selected = idx == activeIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) LumenSky else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectPage(idx) }
                            .padding(6.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 52.dp, height = 68.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            Text(
                                text = "P${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (pages.size > 1) {
                            IconButton(
                                onClick = { onDeletePage(idx) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Remove page",
                                    tint = LumenRose,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddPage,
                    modifier = Modifier.height(74.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Add")
                }

                if (pages.size == 2) {
                    OutlinedButton(
                        onClick = onMergeIdCards,
                        modifier = Modifier.height(74.dp)
                    ) {
                        Icon(Icons.Default.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Merge ID")
                    }
                }
            }
        }

        // Clarity Filter Modes
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Clarity Filters", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterMode.entries.forEach { mode ->
                        FilterChip(
                            selected = activePage.filter == mode,
                            onClick = { onApplyFilter(mode, brightness, contrast, sharpness) },
                            label = { Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                Text(
                    text = activePage.filter.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Contrast: ${contrast.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = contrast,
                    onValueChange = { contrast = it },
                    onValueChangeFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness) },
                    valueRange = -35f..35f
                )

                Text("Brightness: ${brightness.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = brightness,
                    onValueChange = { brightness = it },
                    onValueChangeFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness) },
                    valueRange = -35f..35f
                )

                Text("Sharpness: ${sharpness.roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = sharpness,
                    onValueChange = { sharpness = it },
                    onValueChangeFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness) },
                    valueRange = 0f..100f
                )
            }
        }

        // Export & Google Drive Sync
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PDF Quality & Cloud Export", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfQuality.entries.forEach { q ->
                        FilterChip(
                            selected = selectedQuality == q,
                            onClick = { selectedQuality = q },
                            label = { Text(q.label, maxLines = 1) }
                        )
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
                            driveUploading -> " Uploading PDF to Google Drive…"
                            isDriveConnected -> " Export PDF to Google Drive"
                            else -> " Connect Google Drive & Export"
                        },
                        color = Color.White
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        Text(" Save Scan", maxLines = 1)
                    }
                }
            }
        }
    }
}
