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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import java.io.File
import java.text.DateFormat
import java.util.Date

// Local Scanned Library with folder filtering, PDF preview, Export Hub jump, and multi-document Merge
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Search & Folder Filter Header (only shown when documents exist)
        if (documents.isNotEmpty()) {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search scanned documents…") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DocumentFolders.PRESETS.forEach { folder ->
                            FilterChip(
                                selected = selectedFolder == folder,
                                onClick = { selectedFolder = folder },
                                label = { Text(folder, maxLines = 1) }
                            )
                        }
                    }

                    if (mergeMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select 2+ scans to merge (${selectedIds.size} selected)",
                                style = MaterialTheme.typography.labelMedium,
                                color = LumenSky
                            )
                            Button(
                                enabled = selectedIds.size >= 2,
                                onClick = {
                                    val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                    mergeMode = false
                                    selectedIds.clear()
                                    if (chosen.size >= 2) onMergeDocuments(chosen)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Merge PDF", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Center Scanned Documents List
        if (documents.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = LumenSky, modifier = Modifier.size(44.dp))
                        Text("Your Document Library", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Use Scan or Import below to capture crisp flatbed-quality documents, save JPG/PDF, and sync to Cloud Drive.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredDocs, key = { it.id }) { doc ->
                    val cover = remember(doc.pages.firstOrNull()?.processedPath) {
                        doc.pages.firstOrNull()?.processedPath?.let { ScanStorage.decodeSampledBitmap(it, 360) }
                    }
                    val sizeText = remember(doc.id, doc.updatedAt, doc.pages.size) {
                        PdfUtils.formatBytes(PdfUtils.scannedSizeBytes(doc.pages))
                    }
                    val dateStr = remember(doc.updatedAt) {
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt))
                    }
                    val isPicked = selectedIds.contains(doc.id)

                    GlossPanel(
                        darkTheme = darkTheme,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isPicked) 2.dp else 0.dp,
                                color = if (isPicked) LumenEmerald else Color.Transparent,
                                shape = RoundedCornerShape(18.dp)
                            )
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
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(0.24f)
                                    .aspectRatio(0.74f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (darkTheme) Color(0xFF0A0F1A) else Color(0xFFE2E8F0))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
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
                                            .padding(4.dp)
                                            .size(20.dp)
                                    )
                                }
                                if (doc.pages.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xCC070A10))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text("${doc.pages.size}P", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(0.76f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = doc.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                val pageLabel = if (doc.pages.size == 1) "1 pg" else "${doc.pages.size} pgs"
                                Text(
                                    text = "${doc.folder} · $sizeText · $pageLabel · $dateStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { previewingDoc = doc }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF", tint = LumenSky, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { onOpenExportHub(doc) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Outbox, contentDescription = "Export JPG / PDF Hub", tint = LumenEmerald, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { onOpenDocument(doc) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Filters", modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { onShareDocument(doc) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Share, contentDescription = "Quick Share PDF", modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { deletingDoc = doc }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Ergonomic Bottom Action Dock (Scan / Import / Merge) right above persistent NavigationBar
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onStartNewScan,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    modifier = Modifier.weight(1.1f)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Scan", color = Color.White, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onImportFiles,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Import", maxLines = 1)
                }

                if (documents.size >= 2) {
                    OutlinedButton(
                        onClick = {
                            mergeMode = !mergeMode
                            selectedIds.clear()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.MergeType,
                            contentDescription = "Merge scans",
                            tint = if (mergeMode) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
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
