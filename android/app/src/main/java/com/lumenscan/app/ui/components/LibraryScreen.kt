package com.lumenscan.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun LibraryScreen(
    documents: List<SavedDocument>,
    darkTheme: Boolean,
    onOpenDocument: (SavedDocument) -> Unit,
    onSharePdfFile: (File) -> Unit,
    onShareDocument: (SavedDocument) -> Unit,
    onUploadDocumentToDrive: (SavedDocument, PdfQuality) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onStartNewScan: () -> Unit,
    onImportFiles: () -> Unit
) {
    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredDocs = remember(documents, searchQuery) {
        if (searchQuery.isBlank()) documents
        else documents.filter { it.title.contains(searchQuery.trim(), ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Action Tiles + Search Header
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStartNewScan,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Scan Camera", color = Color.White, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onImportFiles,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Import File", maxLines = 1)
                    }
                }

                if (documents.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search your scanned documents…") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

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
                            text = "Tap Scan Camera above (or the camera button below) to capture single or batch pages, preview PDFs, and sync to Google Drive.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredDocs, key = { it.id }) { doc ->
                    val cover = remember(doc.pages.firstOrNull()?.processedPath) {
                        doc.pages.firstOrNull()?.processedPath?.let { BitmapFactory.decodeFile(it) }
                    }
                    GlossPanel(
                        darkTheme = darkTheme,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { previewingDoc = doc }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (cover != null) {
                                Image(
                                    bitmap = cover.asImageBitmap(),
                                    contentDescription = doc.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 74.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val dateStr = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt))
                                Text(
                                    text = "${doc.pages.size} pages · $dateStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(onClick = { previewingDoc = doc }) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF", tint = LumenSky)
                            }
                            IconButton(onClick = { onOpenDocument(doc) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit in Studio")
                            }
                            IconButton(onClick = { onShareDocument(doc) }) {
                                Icon(Icons.Default.Share, contentDescription = "Share PDF")
                            }
                            IconButton(onClick = { onUploadDocumentToDrive(doc, PdfQuality.HIGH) }) {
                                Icon(Icons.Default.CloudUpload, contentDescription = "Export to Drive", tint = LumenSky)
                            }
                            IconButton(onClick = { deletingDoc = doc }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose)
                            }
                        }
                    }
                }
            }
        }
    }

    // Built-in PDF Viewer Modal
    val viewing = previewingDoc
    if (viewing != null) {
        BuiltInPdfViewerDialog(
            document = viewing,
            darkTheme = darkTheme,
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
            text = { Text("Remove \"${target.title}\" from your device? Files already exported to Google Drive stay intact.") },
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
                TextButton(onClick = { deletingDoc = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
