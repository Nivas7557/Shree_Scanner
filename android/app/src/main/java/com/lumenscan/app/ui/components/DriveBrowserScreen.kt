package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenscan.app.drive.DriveAccountInfo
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

enum class DriveAuthMode {
    AUTOMATIC,
    MANUAL
}

@Composable
fun DriveConnectPanel(
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    onConnectAutomatic: () -> Unit,
    onConnectManualEmail: (String) -> Unit,
    onConnectManualToken: (String) -> Unit,
    onAddDeviceAccount: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(DriveAuthMode.AUTOMATIC) }
    var manualEmail by remember { mutableStateOf("") }
    var manualToken by remember { mutableStateOf("") }
    val appSha1 = remember { GoogleDriveService.getAppSigningSha1(context) }

    GlossPanel(darkTheme = darkTheme, modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Default.Cloud,
                contentDescription = null,
                tint = LumenSky,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "Connect Google Drive",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "Choose Automatic to pick from your device's Google accounts, or Manual to enter an email or OAuth access token.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Mode selector: Automatic vs Manual
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            ) {
                FilterChip(
                    selected = mode == DriveAuthMode.AUTOMATIC,
                    onClick = { mode = DriveAuthMode.AUTOMATIC },
                    label = { Text("Automatic") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                FilterChip(
                    selected = mode == DriveAuthMode.MANUAL,
                    onClick = { mode = DriveAuthMode.MANUAL },
                    label = { Text("Manual") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }

            if (mode == DriveAuthMode.AUTOMATIC) {
                Text(
                    text = "Uses your phone's signed-in Google accounts via Google Play Services.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    enabled = !authBusy,
                    onClick = onConnectAutomatic,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (authBusy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text("Pick System Google Account", color = Color.White)
                    }
                }
            } else {
                // Manual Option 1: Enter Email directly
                OutlinedTextField(
                    value = manualEmail,
                    onValueChange = { manualEmail = it },
                    label = { Text("Google Account Email") },
                    placeholder = { Text("name@gmail.com") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !authBusy && manualEmail.trim().contains("@"),
                        onClick = { onConnectManualEmail(manualEmail.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Connect Email", color = Color.White, maxLines = 1)
                    }
                    OutlinedButton(
                        enabled = !authBusy,
                        onClick = onAddDeviceAccount
                    ) {
                        Icon(
                            Icons.Default.PersonAdd,
                            contentDescription = "Add Google account to phone",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Manual Option 2: Direct OAuth Access Token
                Text(
                    text = "Or connect directly with a Google OAuth 2.0 Access Token (works without Android SHA-1 setup):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = manualToken,
                    onValueChange = { manualToken = it },
                    label = { Text("OAuth 2.0 Access Token") },
                    placeholder = { Text("ya29.a0...") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    enabled = !authBusy && manualToken.trim().length > 12,
                    onClick = { onConnectManualToken(manualToken.trim()) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (authBusy) "Verifying token…" else "Connect with Access Token")
                }
            }

            if (!authError.isNullOrBlank()) {
                Text(
                    text = authError,
                    color = LumenRose,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
                if (appSha1 != null && (authError.contains("SHA-1", ignoreCase = true) ||
                        authError.contains("10") ||
                        authError.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                        authError.contains("28444"))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "APK SHA-1 (for Google Cloud Android OAuth):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = appSha1,
                                style = MaterialTheme.typography.labelSmall,
                                color = LumenSky,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("LumenScan SHA-1", appSha1))
                            onCopyFeedback("Copied APK SHA-1 fingerprint")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy SHA-1", tint = LumenSky)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DriveBrowserScreen(
    accessToken: String?,
    accountInfo: DriveAccountInfo?,
    darkTheme: Boolean,
    authBusy: Boolean,
    authError: String?,
    onConnectAutomatic: () -> Unit,
    onConnectManualEmail: (String) -> Unit,
    onConnectManualToken: (String) -> Unit,
    onAddDeviceAccount: () -> Unit,
    onCopyFeedback: (String) -> Unit,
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
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DriveConnectPanel(
                darkTheme = darkTheme,
                authBusy = authBusy,
                authError = authError,
                onConnectAutomatic = onConnectAutomatic,
                onConnectManualEmail = onConnectManualEmail,
                onConnectManualToken = onConnectManualToken,
                onAddDeviceAccount = onAddDeviceAccount,
                onCopyFeedback = onCopyFeedback
            )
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
                if (accountInfo != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = accountInfo.email,
                            style = MaterialTheme.typography.labelMedium,
                            color = LumenSky,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onSignOut) {
                            Text("Sign out")
                        }
                    }
                }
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
                        if (accountInfo == null) {
                            TextButton(onClick = onSignOut) {
                                Text("Sign out")
                            }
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
