package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.drive.GoogleDriveService
import com.lumenscan.app.model.DriveFileItem
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DriveBrowserScreen(
    accessToken: String?,
    darkTheme: Boolean,
    onConnectDrive: () -> Unit,
    onSignOut: () -> Unit,
    onTokenExpired: () -> Unit,
    onImportBitmaps: (String, List<Bitmap>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var folderOnly by remember { mutableStateOf(true) }
    var folderId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<DriveFileItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var previewFile by remember { mutableStateOf<DriveFileItem?>(null) }
    var previewBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewLoading by remember { mutableStateOf(false) }
    var deletingFile by remember { mutableStateOf<DriveFileItem?>(null) }

    fun refresh() {
        val token = accessToken ?: return
        scope.launch {
            loading = true
            errorMsg = null
            try {
                if (folderOnly && folderId == null) {
                    folderId = GoogleDriveService.ensureLumenScanFolder(token)
                }
                files = GoogleDriveService.listFiles(token, folderOnly, folderId, searchQuery)
            } catch (_: GoogleDriveService.AuthExpiredException) {
                onTokenExpired()
            } catch (e: Exception) {
                errorMsg = e.message ?: "Failed to load Drive files."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(accessToken, folderOnly) {
        if (accessToken != null) {
            refresh()
        } else {
            files = emptyList()
            folderId = null
        }
    }

    if (accessToken == null) {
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
                    Icon(Icons.Default.Cloud, contentDescription = null, tint = LumenSky, modifier = Modifier.size(44.dp))
                    Text("Sync with Google Drive", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Connect your Google account to export scanned PDFs into a dedicated LumenScan folder, preview stored scans, and import Drive PDFs or images back into the editor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onConnectDrive,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                    ) {
                        Text("Sign in with Google", color = Color.White)
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = folderOnly,
                            onClick = { folderOnly = true },
                            label = { Text("LumenScan Folder") }
                        )
                        FilterChip(
                            selected = !folderOnly,
                            onClick = { folderOnly = false },
                            label = { Text("All Drive") }
                        )
                    }
                    Row {
                        IconButton(onClick = { refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                        TextButton(onClick = onSignOut) {
                            Text("Sign out")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Drive PDFs & images…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { refresh() }) {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    }
                }
            }
        }

        if (errorMsg != null) {
            Text(errorMsg!!, color = LumenRose, style = MaterialTheme.typography.bodySmall)
        }

        if (loading && files.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = LumenSky)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(files, key = { it.id }) { file ->
                    val isPdf = file.mimeType == "application/pdf"
                    GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isPdf) Icons.Default.PictureAsPdf else Icons.Default.Image,
                                contentDescription = null,
                                tint = if (isPdf) LumenRose else LumenSky,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${if (isPdf) "PDF" else "Image"} · ${PdfUtils.formatBytes(file.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                previewFile = file
                                previewBitmaps = emptyList()
                                previewLoading = true
                                scope.launch {
                                    try {
                                        val tmp = File(context.cacheDir, "drive_view_${file.id}")
                                        GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                        val bmps = withContext(Dispatchers.IO) {
                                            if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 8)
                                            else listOfNotNull(BitmapFactory.decodeFile(tmp.absolutePath))
                                        }
                                        tmp.delete()
                                        previewBitmaps = bmps
                                    } catch (_: GoogleDriveService.AuthExpiredException) {
                                        previewFile = null
                                        onTokenExpired()
                                    } catch (e: Exception) {
                                        errorMsg = e.message
                                        previewFile = null
                                    } finally {
                                        previewLoading = false
                                    }
                                }
                            }) {
                                Icon(Icons.Default.Visibility, contentDescription = "View")
                            }

                            IconButton(onClick = {
                                scope.launch {
                                    loading = true
                                    try {
                                        val tmp = File(context.cacheDir, "drive_imp_${file.id}")
                                        GoogleDriveService.downloadFile(accessToken, file.id, tmp)
                                        val bmps = withContext(Dispatchers.IO) {
                                            if (isPdf) PdfUtils.renderPdfFileToBitmaps(tmp, 10)
                                            else listOfNotNull(BitmapFactory.decodeFile(tmp.absolutePath))
                                        }
                                        tmp.delete()
                                        if (bmps.isNotEmpty()) {
                                            onImportBitmaps(file.name.substringBeforeLast('.'), bmps)
                                        }
                                    } catch (_: GoogleDriveService.AuthExpiredException) {
                                        onTokenExpired()
                                    } catch (e: Exception) {
                                        errorMsg = e.message
                                    } finally {
                                        loading = false
                                    }
                                }
                            }) {
                                Icon(Icons.Default.FileUpload, contentDescription = "Import", tint = LumenSky)
                            }

                            IconButton(onClick = { deletingFile = file }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose)
                            }
                        }
                    }
                }
            }
        }
    }

    // Preview Modal
    val viewing = previewFile
    if (viewing != null) {
        AlertDialog(
            onDismissRequest = { previewFile = null },
            title = { Text(viewing.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                if (previewLoading) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = LumenSky)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        previewBitmaps.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = previewBitmaps.isNotEmpty(),
                    onClick = {
                        val bmps = previewBitmaps
                        val title = viewing.name.substringBeforeLast('.')
                        previewFile = null
                        onImportBitmaps(title, bmps)
                    }
                ) {
                    Text("Import to Scanner")
                }
            },
            dismissButton = {
                TextButton(onClick = { previewFile = null }) {
                    Text("Close")
                }
            }
        )
    }

    // Explicit Delete Confirmation Dialog
    val toDelete = deletingFile
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingFile = null },
            title = { Text("Delete from Google Drive?") },
            text = { Text("Are you sure you want to permanently delete \"${toDelete.name}\" from Google Drive? This cannot be undone.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        val target = toDelete
                        deletingFile = null
                        scope.launch {
                            try {
                                GoogleDriveService.deleteFile(accessToken, target.id)
                                files = files.filterNot { it.id == target.id }
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                onTokenExpired()
                            } catch (e: Exception) {
                                errorMsg = e.message
                            }
                        }
                    }
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFile = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
