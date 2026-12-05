package com.lumenscan.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
    onStartNewScan: () -> Unit
) {
    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }

    if (documents.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = LumenSky, modifier = Modifier.size(44.dp))
                    Text("No Saved Scans Yet", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Scan single or batch pages with your camera or import a photo/PDF to save and preview PDFs locally.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onStartNewScan,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                    ) {
                        Text("Open Scanner", color = Color.White)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(documents, key = { it.id }) { doc ->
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
