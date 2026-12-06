package com.lumenscan.app.ui.components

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import java.io.File
import java.text.DateFormat
import java.util.Date

// Compact, clean Document Library screen with minimal top folder pills,
// crisp document cards, and a low-height bottom dock uniting Search + Scan + Import
@Composable
fun LibraryScreen(
    documents: List<SavedDocument>,
    darkTheme: Boolean,
    defaultQuality: PdfQuality,
    pageSetup: PageSetupConfig,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenExportHub: (SavedDocument) -> Unit,
    onSharePdfFile: (File) -> Unit,
    onShareDocument: (SavedDocument) -> Unit,
    onUploadDocumentToDrive: (SavedDocument, PdfQuality) -> Unit,
    onMergeDocuments: (List<SavedDocument>) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onStartNewScan: () -> Unit,
    onImportFiles: () -> Unit
) {
    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf("All") }

    // Multi-document selection state for merging 2+ scans into a single PDF
    var mergeMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val filteredDocs = remember(documents, searchQuery, selectedFolder) {
        documents.filter { doc ->
            val folderMatch = selectedFolder == "All" || doc.folder.equals(selectedFolder, ignoreCase = true)
            val queryMatch = searchQuery.isBlank() || doc.title.contains(searchQuery.trim(), ignoreCase = true)
            folderMatch && queryMatch
        }
    }

    val cardBg = if (darkTheme) Color(0xFF101724) else Color(0xFFFFFFFF)
    val cardBorder = if (darkTheme) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val subtleFill = if (darkTheme) Color(0xFF161F30) else Color(0xFFF1F5F9)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Minimal slim Folder filter pills (no bulky card container)
        if (documents.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DocumentFolders.PRESETS.forEach { folder ->
                    val isSelected = selectedFolder == folder
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) LumenSky.copy(alpha = if (darkTheme) 0.22f else 0.16f)
                                else subtleFill
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) LumenSky.copy(alpha = 0.65f) else cardBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedFolder = folder }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = folder,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 12.sp
                            ),
                            color = if (isSelected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            if (mergeMode) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LumenEmerald.copy(alpha = if (darkTheme) 0.14f else 0.10f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LumenEmerald.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select 2+ scans (${selectedIds.size} picked)",
                            style = MaterialTheme.typography.labelMedium,
                            color = LumenEmerald
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        mergeMode = false
                                        selectedIds.clear()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selectedIds.size >= 2) LumenEmerald else subtleFill)
                                    .clickable(enabled = selectedIds.size >= 2) {
                                        val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                        mergeMode = false
                                        selectedIds.clear()
                                        if (chosen.size >= 2) onMergeDocuments(chosen)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Merge PDF",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selectedIds.size >= 2) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Center Scanned Documents List (or clean empty prompt)
        if (documents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(LumenSky.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = LumenSky,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "No Scans Yet",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Tap Scan or Import below to capture crisp documents, save JPG/PDF, and sync to Cloud Drive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (filteredDocs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching documents found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredDocs, key = { it.id }) { doc ->
                    val cover = remember(doc.pages.firstOrNull()?.processedPath) {
                        doc.pages.firstOrNull()?.processedPath?.let { ScanStorage.decodeSampledBitmap(it, 320) }
                    }
                    val sizeText = remember(doc.id, doc.updatedAt, doc.pages.size) {
                        PdfUtils.formatBytes(PdfUtils.scannedSizeBytes(doc.pages))
                    }
                    val dateStr = remember(doc.updatedAt) {
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt))
                    }
                    val isPicked = selectedIds.contains(doc.id)

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isPicked) 1.5.dp else 1.dp,
                                color = if (isPicked) LumenEmerald else cardBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (mergeMode) {
                                    if (isPicked) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                } else {
                                    previewingDoc = doc
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .aspectRatio(0.75f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (darkTheme) Color(0xFF0A0F1A) else Color(0xFFE2E8F0))
                                    .border(0.75.dp, cardBorder, RoundedCornerShape(8.dp))
                            ) {
                                if (cover != null) {
                                    Image(
                                        bitmap = cover.asImageBitmap(),
                                        contentDescription = doc.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (isPicked) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = LumenEmerald,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(3.dp)
                                            .size(18.dp)
                                    )
                                }
                                if (doc.pages.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(3.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xCC070A10))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "${doc.pages.size}P",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = doc.title,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                val pageLabel = if (doc.pages.size == 1) "1 pg" else "${doc.pages.size} pgs"
                                Text(
                                    text = "${doc.folder} · $sizeText · $pageLabel · $dateStr",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { previewingDoc = doc }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF", tint = LumenSky, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onOpenExportHub(doc) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Outbox, contentDescription = "Export JPG / PDF Hub", tint = LumenEmerald, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onOpenDocument(doc) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Filters", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(onClick = { onShareDocument(doc) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Share, contentDescription = "Quick Share PDF", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(onClick = { deletingDoc = doc }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sleek, low-height Bottom Dock combining Search bar + Scan / Import / Merge right above NavigationBar
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Compact 36dp Search field (easy thumb reach at the bottom, zero excess height)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(subtleFill)
                        .border(0.75.dp, cardBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search documents…",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(LumenSky),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }

                // Slim 38dp Scan / Import / Merge row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1.1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumenSkyDeep)
                            .clickable { onStartNewScan() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Scan",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = Color.White,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(subtleFill)
                            .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
                            .clickable { onImportFiles() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = LumenSky,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Import",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    if (documents.size >= 2) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (mergeMode) LumenEmerald.copy(alpha = 0.2f) else subtleFill
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (mergeMode) LumenEmerald else cardBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    mergeMode = !mergeMode
                                    selectedIds.clear()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.MergeType,
                                contentDescription = "Merge scans",
                                tint = if (mergeMode) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val viewing = previewingDoc
    if (viewing != null) {
        BuiltInPdfViewerDialog(
            document = viewing,
            darkTheme = darkTheme,
            initialQuality = defaultQuality,
            pageSetup = pageSetup,
            onDismiss = { previewingDoc = null },
            onEditDocument = onOpenDocument,
            onSharePdfFile = onSharePdfFile,
            onUploadToDrive = onUploadDocumentToDrive
        )
    }

    val target = deletingDoc
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deletingDoc = null },
            title = { Text("Delete saved scan?") },
            text = { Text("Remove \"${target.title}\" from your device? Files already exported to Cloud Drive stay intact.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        onDeleteDocument(target.id)
                        deletingDoc = null
                    }
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDoc = null }) { Text("Cancel") }
            }
        )
    }
}
