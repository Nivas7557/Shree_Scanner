package com.lumenscan.app.ui.components

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.model.TargetPdfSize
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Post-Filter LumenScan Document Export Hub:
// Provides Save to Gallery (JPG), Save PDF to Downloads, Share JPG, Share PDF,
// Target KB/MB Compressor, Privacy Watermark, Direct Print, and Cloud/System Drive Save.
@Composable
fun DocumentExportHubScreen(
    pages: List<ScanPage>,
    documentTitle: String,
    documentFolder: String,
    darkTheme: Boolean,
    defaultQuality: PdfQuality,
    defaultWatermark: String,
    pageSetup: PageSetupConfig,
    driveUploading: Boolean,
    isDriveConnected: Boolean,
    onTitleChange: (String) -> Unit,
    onFolderChange: (String) -> Unit,
    onPageSetupChange: (PageSetupConfig) -> Unit,
    onEditPageInStudio: (Int) -> Unit,
    onAddMorePages: () -> Unit,
    onSaveToGalleryJpg: (PdfQuality, String) -> Unit,
    onSavePdfToDownloads: (PdfQuality, TargetPdfSize, String) -> Unit,
    onShareJpg: (PdfQuality, String) -> Unit,
    onSharePdf: (PdfQuality, TargetPdfSize, String) -> Unit,
    onSaveViaSystemPicker: (PdfQuality, TargetPdfSize, String) -> Unit,
    onUploadDirectDrive: (PdfQuality, TargetPdfSize, String) -> Unit,
    onPrintPdf: (PdfQuality, TargetPdfSize, String) -> Unit,
    onSaveToLibrary: () -> Unit
) {
    val context = LocalContext.current
    var quality by remember(defaultQuality) { mutableStateOf(defaultQuality) }
    var targetSize by remember { mutableStateOf(TargetPdfSize.NONE) }
    var watermarkText by remember(defaultWatermark) { mutableStateOf(defaultWatermark) }
    var livePdfSizeBytes by remember { mutableLongStateOf(0L) }

    // Estimate exact compiled PDF file size whenever quality, target limit, or page setup changes
    LaunchedEffect(pages, quality, targetSize, pageSetup, watermarkText) {
        if (pages.isEmpty()) return@LaunchedEffect
        livePdfSizeBytes = withContext(Dispatchers.IO) {
            runCatching {
                val f = PdfUtils.exportPagesToPdfFile(
                    context = context,
                    pages = pages,
                    title = documentTitle,
                    quality = quality,
                    pageSetup = pageSetup,
                    targetSize = targetSize,
                    watermarkText = watermarkText
                )
                f.length()
            }.getOrDefault(0L)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Document Summary + Page Filmstrip + Folder Tag
        item {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Document Ready · ${pages.size} ${if (pages.size == 1) "Page" else "Pages"}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        if (livePdfSizeBytes > 0L) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(LumenEmerald.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "PDF: ${PdfUtils.formatBytes(livePdfSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LumenEmerald
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = documentTitle,
                        onValueChange = onTitleChange,
                        label = { Text("Document Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Folder category chips
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Folder:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DocumentFolders.ASSIGNABLE.forEach { folder ->
                            FilterChip(
                                selected = documentFolder == folder,
                                onClick = { onFolderChange(folder) },
                                label = { Text(folder, maxLines = 1) }
                            )
                        }
                    }

                    // Horizontal page previews (tap any page to re-edit in Filter Studio)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(pages) { index, page ->
                            val thumb: Bitmap? = remember(page.processedPath) {
                                ScanStorage.decodeSampledBitmap(page.processedPath, 360)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable { onEditPageInStudio(index) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(82.dp)
                                        .aspectRatio(0.74f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.5.dp, LumenSky.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "Page ${index + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xCC070A10))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text("P${index + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                                Text("Tap to Edit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable(onClick = onAddMorePages)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(82.dp)
                                        .aspectRatio(0.74f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.5.dp, LumenSky.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add page", tint = LumenSky, modifier = Modifier.size(28.dp))
                                }
                                Text("Add Page", style = MaterialTheme.typography.labelSmall, color = LumenSky)
                            }
                        }
                    }
                }
            }
        }

        // 2. Primary Save & Share Action Tiles (Gallery JPG, PDF, Share JPG, Share PDF)
        item {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Save & Share",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportActionTile(
                            icon = Icons.Default.PhotoLibrary,
                            title = "Save Gallery",
                            subtitle = "High-res JPG",
                            accent = LumenEmerald,
                            onClick = { onSaveToGalleryJpg(quality, watermarkText) },
                            modifier = Modifier.weight(1f)
                        )
                        ExportActionTile(
                            icon = Icons.Default.Download,
                            title = "Save PDF",
                            subtitle = "To Downloads",
                            accent = LumenSky,
                            onClick = { onSavePdfToDownloads(quality, targetSize, watermarkText) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportActionTile(
                            icon = Icons.Default.Image,
                            title = "Share JPG",
                            subtitle = if (pages.size > 1) "All ${pages.size} images" else "Single image",
                            accent = LumenSky,
                            onClick = { onShareJpg(quality, watermarkText) },
                            modifier = Modifier.weight(1f)
                        )
                        ExportActionTile(
                            icon = Icons.Default.PictureAsPdf,
                            title = "Share PDF",
                            subtitle = if (livePdfSizeBytes > 0) PdfUtils.formatBytes(livePdfSizeBytes) else quality.label,
                            accent = LumenSky,
                            onClick = { onSharePdf(quality, targetSize, watermarkText) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSaveViaSystemPicker(quality, targetSize, watermarkText) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Save to Drive/Files", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { onPrintPdf(quality, targetSize, watermarkText) },
                            modifier = Modifier.weight(0.75f)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Print", maxLines = 1)
                        }
                    }

                    Button(
                        enabled = !driveUploading,
                        onClick = { onUploadDirectDrive(quality, targetSize, watermarkText) },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = when {
                                driveUploading -> " Uploading PDF…"
                                isDriveConnected -> " Direct Upload to Cloud Drive"
                                else -> " Connect Cloud Drive & Upload"
                            },
                            color = Color.White
                        )
                    }
                }
            }
        }

        // 3. Target File Size Compressor, Page Setup & Privacy Watermark
        item {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Compress, contentDescription = null, tint = LumenSky, modifier = Modifier.size(18.dp))
                        Text(
                            text = "PDF Size & Quality",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TargetPdfSize.entries.forEach { limit ->
                            FilterChip(
                                selected = targetSize == limit,
                                onClick = { targetSize = limit },
                                label = { Text(limit.label, maxLines = 1) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfQuality.entries.forEach { q ->
                            FilterChip(
                                selected = quality == q,
                                onClick = { quality = q },
                                label = { Text(q.label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Page:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PageSizeOption.entries.forEach { sz ->
                            FilterChip(
                                selected = pageSetup.pageSize == sz,
                                onClick = { onPageSetupChange(pageSetup.copy(pageSize = sz)) },
                                label = { Text(sz.label, maxLines = 1) }
                            )
                        }
                        PageMarginOption.entries.forEach { mg ->
                            FilterChip(
                                selected = pageSetup.margin == mg,
                                onClick = { onPageSetupChange(pageSetup.copy(margin = mg)) },
                                label = { Text("Margin: ${mg.label}", maxLines = 1) }
                            )
                        }
                    }

                    // Optional Privacy Watermark
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.WaterDrop, contentDescription = null, tint = LumenSky, modifier = Modifier.size(16.dp))
                        Text("Privacy Watermark (Optional)", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedTextField(
                        value = watermarkText,
                        onValueChange = { watermarkText = it },
                        placeholder = { Text("e.g. FOR VERIFICATION ONLY") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("None", "FOR VERIFICATION ONLY", "KYC PURPOSE ONLY", "CONFIDENTIAL").forEach { preset ->
                            val value = if (preset == "None") "" else preset
                            FilterChip(
                                selected = watermarkText == value,
                                onClick = { watermarkText = value },
                                label = { Text(preset, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Finish & Save to Local Library
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onEditPageInStudio(0) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Edit Filters")
                }
                Button(
                    onClick = onSaveToLibrary,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                    modifier = Modifier.weight(1.2f)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(" Save to Library", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ExportActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(24.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
