package com.lumenscan.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.lumenscan.app.drive.DriveAccountInfo
import com.lumenscan.app.drive.GoogleDriveService
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.components.CameraCaptureScreen
import com.lumenscan.app.ui.components.CropMeshCanvas
import com.lumenscan.app.ui.components.DriveBrowserScreen
import com.lumenscan.app.ui.components.DriveConnectPanel
import com.lumenscan.app.ui.components.FilterStudioScreen
import com.lumenscan.app.ui.components.LibraryScreen
import com.lumenscan.app.ui.components.SettingsScreen
import com.lumenscan.app.ui.theme.LumenScanTheme
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.AppPreferences
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private enum class AppTab { LIBRARY, SCANNER, DRIVE, SETTINGS }
private enum class ScannerStage { CAPTURE, CROP, ENHANCE }

class MainActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var appSettings by remember { mutableStateOf(AppPreferences.load(this)) }
            fun updateSettings(next: AppSettings) {
                appSettings = next
                AppPreferences.save(this, next)
            }

            var activeTab by remember { mutableStateOf(AppTab.LIBRARY) }
            var scannerStage by remember { mutableStateOf(ScannerStage.CAPTURE) }

            var activeDocId by remember { mutableStateOf(UUID.randomUUID().toString()) }
            var documentTitle by remember {
                mutableStateOf(appSettings.defaultDocPrefix.ifBlank { "Scanned Document" })
            }
            var pages by remember { mutableStateOf<List<ScanPage>>(emptyList()) }
            var activePageIndex by remember { mutableIntStateOf(0) }
            var libraryDocs by remember { mutableStateOf(ScanStorage.loadLibrary(this)) }

            var driveToken by remember { mutableStateOf<String?>(null) }
            var driveAccountInfo by remember { mutableStateOf<DriveAccountInfo?>(null) }
            var driveAuthBusy by remember { mutableStateOf(false) }
            var driveAuthError by remember { mutableStateOf<String?>(null) }
            var showDriveConnectDialog by remember { mutableStateOf(false) }
            var pendingManualEmail by remember { mutableStateOf<String?>(null) }
            var driveUploading by remember { mutableStateOf(false) }
            var processing by remember { mutableStateOf(false) }
            var pendingDriveAction by remember { mutableStateOf<((String) -> Unit)?>(null) }

            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            fun showToast(msg: String) {
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }

            fun completeDriveSignIn(token: String, knownInfo: DriveAccountInfo? = null) {
                driveToken = token
                driveAuthError = null
                driveAuthBusy = false
                showDriveConnectDialog = false
                if (knownInfo != null) {
                    driveAccountInfo = knownInfo
                } else {
                    scope.launch {
                        runCatching { GoogleDriveService.fetchAccountInfo(token) }
                            .onSuccess { driveAccountInfo = it }
                    }
                }
                val action = pendingDriveAction
                pendingDriveAction = null
                action?.invoke(token)
                showToast("Connected to Google Drive")
            }

            fun formatAuthError(t: Throwable): String {
                if (t is ApiException) {
                    return when (t.statusCode) {
                        10, 28444 ->
                            "Google OAuth client not configured for this APK's SHA-1 (Error ${t.statusCode}: DEVELOPER_ERROR). Add the SHA-1 below in Google Cloud Console, or switch to Manual → Access Token."
                        16 -> "Google Drive sign-in was cancelled."
                        7 -> "Network error while signing in. Check your internet connection."
                        else -> "Google sign-in failed (Error ${t.statusCode}): ${t.localizedMessage ?: "Unknown error"}"
                    }
                }
                return t.localizedMessage ?: "Google Drive sign-in failed"
            }

            val authIntentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                driveAuthBusy = false
                val data = result.data
                if (data == null) {
                    pendingDriveAction = null
                    driveAuthError = "Google Drive sign-in was cancelled."
                    showToast("Google Drive sign-in cancelled")
                    return@rememberLauncherForActivityResult
                }
                try {
                    val authRes = Identity.getAuthorizationClient(this)
                        .getAuthorizationResultFromIntent(data)
                    val token = authRes.accessToken
                    if (!token.isNullOrBlank()) {
                        completeDriveSignIn(token)
                    } else {
                        pendingDriveAction = null
                        driveAuthError = if (result.resultCode != Activity.RESULT_OK) {
                            "Google Drive sign-in was cancelled."
                        } else {
                            "No access token returned by Google Play Services."
                        }
                        showToast(driveAuthError ?: "Google Drive sign-in failed")
                    }
                } catch (e: ApiException) {
                    pendingDriveAction = null
                    val msg = formatAuthError(e)
                    driveAuthError = msg
                    showToast(msg)
                } catch (t: Throwable) {
                    pendingDriveAction = null
                    val msg = formatAuthError(t)
                    driveAuthError = msg
                    showToast(msg)
                }
            }

            val manualEmailConsentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val email = pendingManualEmail
                pendingManualEmail = null
                if (result.resultCode != Activity.RESULT_OK || email.isNullOrBlank()) {
                    driveAuthBusy = false
                    pendingDriveAction = null
                    driveAuthError = "Account authorization was cancelled."
                    return@rememberLauncherForActivityResult
                }
                scope.launch {
                    driveAuthBusy = true
                    try {
                        val token = GoogleDriveService.getTokenForEmail(this@MainActivity, email)
                        val info = runCatching { GoogleDriveService.fetchAccountInfo(token) }
                            .getOrDefault(DriveAccountInfo(email = email))
                        completeDriveSignIn(token, info)
                    } catch (t: Throwable) {
                        driveAuthBusy = false
                        pendingDriveAction = null
                        val msg = formatAuthError(t)
                        driveAuthError = msg
                        showToast(msg)
                    }
                }
            }

            fun requestAutomaticDriveAuth() {
                driveAuthBusy = true
                driveAuthError = null
                try {
                    Identity.getAuthorizationClient(this)
                        .authorize(GoogleDriveService.buildAuthorizationRequest())
                        .addOnSuccessListener { res ->
                            try {
                                val pendingIntent = res.pendingIntent
                                if (res.hasResolution() && pendingIntent != null) {
                                    val req = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                    authIntentLauncher.launch(req)
                                } else if (!res.accessToken.isNullOrBlank()) {
                                    completeDriveSignIn(res.accessToken!!)
                                } else {
                                    driveAuthBusy = false
                                    driveAuthError = "Google Play Services did not return a sign-in prompt or token."
                                }
                            } catch (t: Throwable) {
                                driveAuthBusy = false
                                pendingDriveAction = null
                                val msg = formatAuthError(t)
                                driveAuthError = msg
                                showToast(msg)
                            }
                        }
                        .addOnFailureListener { e ->
                            driveAuthBusy = false
                            pendingDriveAction = null
                            val msg = formatAuthError(e)
                            driveAuthError = msg
                            showToast(msg)
                        }
                } catch (t: Throwable) {
                    driveAuthBusy = false
                    pendingDriveAction = null
                    val msg = formatAuthError(t)
                    driveAuthError = msg
                    showToast(msg)
                }
            }

            fun requestManualEmailDriveAuth(email: String) {
                val trimmed = email.trim()
                if (!trimmed.contains("@")) {
                    driveAuthError = "Enter a valid Google email address."
                    return
                }
                driveAuthBusy = true
                driveAuthError = null
                scope.launch {
                    try {
                        val token = GoogleDriveService.getTokenForEmail(this@MainActivity, trimmed)
                        val info = runCatching { GoogleDriveService.fetchAccountInfo(token) }
                            .getOrDefault(DriveAccountInfo(email = trimmed))
                        completeDriveSignIn(token, info)
                    } catch (e: UserRecoverableAuthException) {
                        val consentIntent = e.intent
                        if (consentIntent != null) {
                            pendingManualEmail = trimmed
                            try {
                                manualEmailConsentLauncher.launch(consentIntent)
                            } catch (launchErr: Throwable) {
                                pendingManualEmail = null
                                driveAuthBusy = false
                                driveAuthError = formatAuthError(launchErr)
                            }
                        } else {
                            driveAuthBusy = false
                            driveAuthError = "Unable to open Google consent screen for $trimmed."
                        }
                    } catch (t: Throwable) {
                        driveAuthBusy = false
                        pendingDriveAction = null
                        val rawMsg = t.localizedMessage.orEmpty()
                        driveAuthError = if (rawMsg.contains("Unknown", ignoreCase = true) ||
                            rawMsg.contains("account", ignoreCase = true)
                        ) {
                            "Account \"$trimmed\" is not signed in on this device yet. Tap the Add Account button (+) or use Manual Access Token below."
                        } else {
                            formatAuthError(t)
                        }
                    }
                }
            }

            fun requestManualTokenDriveAuth(rawToken: String) {
                val cleanToken = rawToken.trim().removePrefix("Bearer ").trim()
                if (cleanToken.isBlank()) {
                    driveAuthError = "Paste a valid OAuth 2.0 access token."
                    return
                }
                driveAuthBusy = true
                driveAuthError = null
                scope.launch {
                    try {
                        val info = GoogleDriveService.fetchAccountInfo(cleanToken)
                        completeDriveSignIn(cleanToken, info)
                    } catch (_: GoogleDriveService.AuthExpiredException) {
                        driveAuthBusy = false
                        driveAuthError = "Access token is invalid or expired. Generate a fresh Drive OAuth 2.0 token."
                    } catch (t: Throwable) {
                        driveAuthBusy = false
                        driveAuthError = t.localizedMessage ?: "Could not verify access token."
                    }
                }
            }

            fun openAddGoogleAccountSettings() {
                try {
                    val intent = Intent(Settings.ACTION_ADD_ACCOUNT).apply {
                        putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
                    }
                    startActivity(intent)
                } catch (_: Throwable) {
                    try {
                        startActivity(Intent(Settings.ACTION_SYNC_SETTINGS))
                    } catch (_: Throwable) {
                        showToast("Open Android Settings → Accounts to add a Google account")
                    }
                }
            }

            fun promptDriveAuth(afterAuth: ((String) -> Unit)? = null) {
                pendingDriveAction = afterAuth
                driveAuthError = null
                showDriveConnectDialog = true
            }

            suspend fun ingestBitmaps(bitmaps: List<Bitmap>, titleHint: String?, openCropIfSingle: Boolean) {
                if (bitmaps.isEmpty()) return
                val currentSettings = appSettings
                processing = true
                try {
                    val created = withContext(Dispatchers.Default) {
                        bitmaps.map { bmp ->
                            val srcPath = ScanStorage.saveBitmapFile(this@MainActivity, "src", bmp, 94)
                            val mesh = if (currentSettings.autoDetectEdges) {
                                NativeScannerEngine.detectEdges(bmp)
                            } else {
                                EdgeMesh.default8Point()
                            }
                            val processedBmp = NativeScannerEngine.warpAndFilter(
                                source = bmp,
                                mesh = mesh,
                                filter = currentSettings.defaultFilter,
                                brightness = 0f,
                                contrast = 0f,
                                sharpness = 28f,
                                flatbedDewarp = currentSettings.flatbedDewarp
                            )
                            val outPath = ScanStorage.saveBitmapFile(this@MainActivity, "out", processedBmp, 92)
                            processedBmp.recycle()
                            ScanPage(
                                sourcePath = srcPath,
                                processedPath = outPath,
                                mesh = mesh,
                                filter = currentSettings.defaultFilter,
                                sharpness = 28f,
                                flatbedDewarp = currentSettings.flatbedDewarp
                            )
                        }
                    }

                    if (pages.isEmpty()) {
                        documentTitle = titleHint?.takeIf { it.isNotBlank() }
                            ?: currentSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                        activeDocId = UUID.randomUUID().toString()
                    }

                    val nextIdx = pages.size
                    pages = pages + created
                    activePageIndex = nextIdx
                    activeTab = AppTab.SCANNER
                    scannerStage = if (openCropIfSingle && created.size == 1) ScannerStage.CROP else ScannerStage.ENHANCE
                } finally {
                    processing = false
                }
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments()
            ) { uris: List<Uri> ->
                if (uris.isEmpty()) return@rememberLauncherForActivityResult
                scope.launch {
                    val bitmaps = withContext(Dispatchers.IO) {
                        val list = mutableListOf<Bitmap>()
                        for (uri in uris) {
                            val mime = contentResolver.getType(uri) ?: ""
                            if (mime == "application/pdf") {
                                list.addAll(PdfUtils.renderPdfUriToBitmaps(this@MainActivity, uri, 12))
                            } else {
                                contentResolver.openInputStream(uri)?.use { stream ->
                                    BitmapFactory.decodeStream(stream)?.let { list.add(it) }
                                }
                            }
                        }
                        list
                    }
                    ingestBitmaps(bitmaps, null, bitmaps.size == 1)
                }
            }

            fun sharePdfFile(pdfFile: File) {
                val uri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    pdfFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Share Scanned PDF"))
            }

            fun exportDocToDrive(docPages: List<ScanPage>, title: String, quality: PdfQuality) {
                val action: (String) -> Unit = { token ->
                    scope.launch {
                        driveUploading = true
                        try {
                            val pdfFile = withContext(Dispatchers.IO) {
                                PdfUtils.exportPagesToPdfFile(
                                    context = this@MainActivity,
                                    pages = docPages,
                                    title = title,
                                    quality = quality,
                                    pageSetup = appSettings.pageSetup
                                )
                            }
                            val folderId = GoogleDriveService.ensureLumenScanFolder(token)
                            val uploaded = GoogleDriveService.uploadPdf(
                                token = token,
                                file = pdfFile,
                                displayName = "${title.trim().ifEmpty { "LumenScan" }}.pdf",
                                folderId = folderId
                            )
                            val saved = SavedDocument(
                                id = activeDocId,
                                title = title.trim().ifEmpty { "Scanned Document" },
                                pages = docPages,
                                driveFileId = uploaded.id
                            )
                            libraryDocs = ScanStorage.saveDocument(this@MainActivity, saved)
                            showToast("Exported ${uploaded.name} to Google Drive")
                        } catch (_: GoogleDriveService.AuthExpiredException) {
                            driveToken = null
                            showToast("Google Drive session expired. Please sign in again.")
                        } catch (e: Exception) {
                            showToast(e.message ?: "Google Drive export failed")
                        } finally {
                            driveUploading = false
                        }
                    }
                }
                val currentToken = driveToken
                if (currentToken != null) action(currentToken) else promptDriveAuth(action)
            }

            LumenScanTheme(darkTheme = appSettings.darkTheme) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = { Text("LumenScan") },
                            actions = {
                                IconButton(onClick = {
                                    updateSettings(appSettings.copy(darkTheme = !appSettings.darkTheme))
                                }) {
                                    Icon(
                                        imageVector = if (appSettings.darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "Toggle theme"
                                    )
                                }
                            }
                        )
                    },
                    floatingActionButton = {
                        if (activeTab == AppTab.LIBRARY) {
                            FloatingActionButton(
                                onClick = {
                                    pages = emptyList()
                                    activePageIndex = 0
                                    activeDocId = UUID.randomUUID().toString()
                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.CAPTURE
                                },
                                containerColor = LumenSkyDeep,
                                contentColor = Color.White
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = "Scan Document")
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = activeTab == AppTab.LIBRARY,
                                onClick = { activeTab = AppTab.LIBRARY },
                                icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                label = { Text("Library") }
                            )
                            NavigationBarItem(
                                selected = activeTab == AppTab.SCANNER,
                                onClick = { activeTab = AppTab.SCANNER },
                                icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                                label = { Text("Scanner") }
                            )
                            NavigationBarItem(
                                selected = activeTab == AppTab.DRIVE,
                                onClick = { activeTab = AppTab.DRIVE },
                                icon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                                label = { Text("Drive") }
                            )
                            NavigationBarItem(
                                selected = activeTab == AppTab.SETTINGS,
                                onClick = { activeTab = AppTab.SETTINGS },
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text("Settings") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (activeTab) {
                            AppTab.SCANNER -> {
                                when (scannerStage) {
                                    ScannerStage.CAPTURE -> CameraCaptureScreen(
                                        darkTheme = appSettings.darkTheme,
                                        onCapturedBitmap = { bmp ->
                                            scope.launch { ingestBitmaps(listOf(bmp), null, true) }
                                        },
                                        onBatchFinished = { queuedBitmaps ->
                                            scope.launch {
                                                ingestBitmaps(
                                                    bitmaps = queuedBitmaps,
                                                    titleHint = "Batch Scan (${queuedBitmaps.size} pages)",
                                                    openCropIfSingle = false
                                                )
                                            }
                                        },
                                        onPickFilesClick = {
                                            filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                        }
                                    )

                                    ScannerStage.CROP -> {
                                        val page = pages.getOrNull(activePageIndex)
                                        val srcBmp = remember(page?.sourcePath, page?.rotation) {
                                            page?.let {
                                                ScanStorage.decodeSampledBitmap(it.sourcePath, 1600)
                                                    ?.let { b -> NativeScannerEngine.rotateBitmap(b, it.rotation) }
                                            }
                                        }
                                        if (page != null && srcBmp != null) {
                                            CropMeshCanvas(
                                                sourceBitmap = srcBmp,
                                                mesh = page.mesh,
                                                darkTheme = appSettings.darkTheme,
                                                applying = processing,
                                                onMeshChange = { newMesh ->
                                                    pages = pages.mapIndexed { idx, p ->
                                                        if (idx == activePageIndex) p.copy(mesh = newMesh) else p
                                                    }
                                                },
                                                onAutoDetect = {
                                                    val detected = NativeScannerEngine.detectEdges(srcBmp)
                                                    pages = pages.mapIndexed { idx, p ->
                                                        if (idx == activePageIndex) p.copy(mesh = detected) else p
                                                    }
                                                },
                                                onRotate = {
                                                    val nextRot = (page.rotation + 90) % 360
                                                    val nextMesh = ScanStorage.decodeSampledBitmap(page.sourcePath, 1600)
                                                        ?.let { raw ->
                                                            val rotBmp = NativeScannerEngine.rotateBitmap(raw, nextRot)
                                                            val detected = NativeScannerEngine.detectEdges(rotBmp)
                                                            if (rotBmp !== raw) rotBmp.recycle()
                                                            raw.recycle()
                                                            detected
                                                        } ?: page.mesh
                                                    pages = pages.mapIndexed { idx, p ->
                                                        if (idx == activePageIndex) p.copy(rotation = nextRot, mesh = nextMesh) else p
                                                    }
                                                },
                                                onApply = {
                                                    scope.launch {
                                                        processing = true
                                                        try {
                                                            val outPath = withContext(Dispatchers.Default) {
                                                                val outBmp = NativeScannerEngine.warpAndFilter(
                                                                    source = srcBmp,
                                                                    mesh = page.mesh,
                                                                    filter = page.filter,
                                                                    brightness = page.brightness,
                                                                    contrast = page.contrast,
                                                                    sharpness = page.sharpness,
                                                                    flatbedDewarp = page.flatbedDewarp
                                                                )
                                                                val p = ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 92)
                                                                outBmp.recycle()
                                                                p
                                                            }
                                                            pages = pages.mapIndexed { idx, p ->
                                                                if (idx == activePageIndex) p.copy(processedPath = outPath) else p
                                                            }
                                                            scannerStage = ScannerStage.ENHANCE
                                                        } finally {
                                                            processing = false
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    ScannerStage.ENHANCE -> FilterStudioScreen(
                                        pages = pages,
                                        activeIndex = activePageIndex,
                                        documentTitle = documentTitle,
                                        darkTheme = appSettings.darkTheme,
                                        driveUploading = driveUploading,
                                        isDriveConnected = driveToken != null,
                                        defaultQuality = appSettings.defaultQuality,
                                        pageSetup = appSettings.pageSetup,
                                        onPageSetupChange = { setup ->
                                            updateSettings(appSettings.copy(pageSetup = setup))
                                        },
                                        onTitleChange = { documentTitle = it },
                                        onSelectPage = { activePageIndex = it },
                                        onEditCrop = { idx ->
                                            activePageIndex = idx
                                            scannerStage = ScannerStage.CROP
                                        },
                                        onDeletePage = { idx ->
                                            val next = pages.filterIndexed { i, _ -> i != idx }
                                            pages = next
                                            if (next.isEmpty()) {
                                                scannerStage = ScannerStage.CAPTURE
                                                activePageIndex = 0
                                            } else if (activePageIndex >= next.size) {
                                                activePageIndex = next.lastIndex
                                            }
                                        },
                                        onAddPage = { scannerStage = ScannerStage.CAPTURE },
                                        onMergeIdCards = {
                                            if (pages.size == 2) {
                                                scope.launch {
                                                    val merged = withContext(Dispatchers.Default) {
                                                        val b1 = BitmapFactory.decodeFile(pages[0].processedPath)
                                                        val b2 = BitmapFactory.decodeFile(pages[1].processedPath)
                                                        val m = PdfUtils.mergeIdCardBitmaps(b1, b2)
                                                        b1.recycle(); b2.recycle()
                                                        m
                                                    }
                                                    pages = emptyList()
                                                    ingestBitmaps(listOf(merged), "$documentTitle — ID Merged", false)
                                                }
                                            }
                                        },
                                        onApplyFilter = { mode, b, c, s, dewarp ->
                                            val target = pages.getOrNull(activePageIndex) ?: return@FilterStudioScreen
                                            scope.launch {
                                                val outPath = withContext(Dispatchers.Default) {
                                                    val raw = ScanStorage.decodeSampledBitmap(target.sourcePath, 1600)
                                                        ?: return@withContext target.processedPath
                                                    val rotated = NativeScannerEngine.rotateBitmap(raw, target.rotation)
                                                    val outBmp = NativeScannerEngine.warpAndFilter(
                                                        source = rotated,
                                                        mesh = target.mesh,
                                                        filter = mode,
                                                        brightness = b,
                                                        contrast = c,
                                                        sharpness = s,
                                                        flatbedDewarp = dewarp
                                                    )
                                                    val p = ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 92)
                                                    outBmp.recycle()
                                                    if (rotated !== raw) rotated.recycle()
                                                    raw.recycle()
                                                    p
                                                }
                                                pages = pages.mapIndexed { idx, p ->
                                                    if (idx == activePageIndex) {
                                                        p.copy(
                                                            filter = mode,
                                                            brightness = b,
                                                            contrast = c,
                                                            sharpness = s,
                                                            flatbedDewarp = dewarp,
                                                            processedPath = outPath
                                                        )
                                                    } else p
                                                }
                                            }
                                        },
                                        onSharePdf = { quality ->
                                            scope.launch {
                                                val pdfFile = withContext(Dispatchers.IO) {
                                                    PdfUtils.exportPagesToPdfFile(
                                                        context = this@MainActivity,
                                                        pages = pages,
                                                        title = documentTitle,
                                                        quality = quality,
                                                        pageSetup = appSettings.pageSetup
                                                    )
                                                }
                                                sharePdfFile(pdfFile)
                                            }
                                        },
                                        onExportToDrive = { quality ->
                                            exportDocToDrive(pages, documentTitle, quality)
                                        },
                                        onSaveToLibrary = {
                                            val saved = SavedDocument(
                                                id = activeDocId,
                                                title = documentTitle.trim().ifEmpty { "Scanned Document" },
                                                pages = pages
                                            )
                                            libraryDocs = ScanStorage.saveDocument(this@MainActivity, saved)
                                            activeTab = AppTab.LIBRARY
                                            showToast("Saved \"${saved.title}\" to library")
                                        }
                                    )
                                }
                            }

                            AppTab.LIBRARY -> LibraryScreen(
                                documents = libraryDocs,
                                darkTheme = appSettings.darkTheme,
                                defaultQuality = appSettings.defaultQuality,
                                pageSetup = appSettings.pageSetup,
                                onOpenDocument = { doc ->
                                    activeDocId = doc.id
                                    documentTitle = doc.title
                                    pages = doc.pages
                                    activePageIndex = 0
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.ENHANCE
                                },
                                onSharePdfFile = { pdfFile ->
                                    sharePdfFile(pdfFile)
                                },
                                onShareDocument = { doc ->
                                    scope.launch {
                                        val pdf = withContext(Dispatchers.IO) {
                                            PdfUtils.exportPagesToPdfFile(
                                                context = this@MainActivity,
                                                pages = doc.pages,
                                                title = doc.title,
                                                quality = appSettings.defaultQuality,
                                                pageSetup = appSettings.pageSetup
                                            )
                                        }
                                        sharePdfFile(pdf)
                                    }
                                },
                                onUploadDocumentToDrive = { doc, quality ->
                                    exportDocToDrive(doc.pages, doc.title, quality)
                                },
                                onDeleteDocument = { docId ->
                                    libraryDocs = ScanStorage.deleteDocument(this@MainActivity, docId)
                                    showToast("Deleted scan from library")
                                },
                                onStartNewScan = {
                                    pages = emptyList()
                                    activePageIndex = 0
                                    activeDocId = UUID.randomUUID().toString()
                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.CAPTURE
                                },
                                onImportFiles = {
                                    pages = emptyList()
                                    activePageIndex = 0
                                    activeDocId = UUID.randomUUID().toString()
                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                    filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                }
                            )

                            AppTab.DRIVE -> DriveBrowserScreen(
                                accessToken = driveToken,
                                accountInfo = driveAccountInfo,
                                darkTheme = appSettings.darkTheme,
                                authBusy = driveAuthBusy,
                                authError = driveAuthError,
                                onConnectAutomatic = { requestAutomaticDriveAuth() },
                                onConnectManualEmail = { email -> requestManualEmailDriveAuth(email) },
                                onConnectManualToken = { token -> requestManualTokenDriveAuth(token) },
                                onAddDeviceAccount = { openAddGoogleAccountSettings() },
                                onCopyFeedback = { msg -> showToast(msg) },
                                onSignOut = {
                                    driveToken = null
                                    driveAccountInfo = null
                                    driveAuthError = null
                                    showToast("Signed out of Google Drive")
                                },
                                onTokenExpired = {
                                    driveToken = null
                                    driveAccountInfo = null
                                    showToast("Google Drive session expired. Please sign in again.")
                                },
                                onImportBitmaps = { title, bmps ->
                                    scope.launch {
                                        pages = emptyList()
                                        activePageIndex = 0
                                        activeDocId = UUID.randomUUID().toString()
                                        ingestBitmaps(bmps, title, bmps.size == 1)
                                    }
                                }
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = appSettings,
                                onSettingsChange = { next -> updateSettings(next) },
                                onClearCacheFeedback = { msg -> showToast(msg) }
                            )
                        }
                    }
                }

                if (showDriveConnectDialog) {
                    AlertDialog(
                        onDismissRequest = {
                            if (!driveAuthBusy) {
                                showDriveConnectDialog = false
                                pendingDriveAction = null
                            }
                        },
                        text = {
                            DriveConnectPanel(
                                darkTheme = appSettings.darkTheme,
                                authBusy = driveAuthBusy,
                                authError = driveAuthError,
                                onConnectAutomatic = { requestAutomaticDriveAuth() },
                                onConnectManualEmail = { email -> requestManualEmailDriveAuth(email) },
                                onConnectManualToken = { token -> requestManualTokenDriveAuth(token) },
                                onAddDeviceAccount = { openAddGoogleAccountSettings() },
                                onCopyFeedback = { msg -> showToast(msg) }
                            )
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(
                                enabled = !driveAuthBusy,
                                onClick = {
                                    showDriveConnectDialog = false
                                    pendingDriveAction = null
                                }
                            ) {
                                Text("Close")
                            }
                        }
                    )
                }
            }
        }
    }
}
