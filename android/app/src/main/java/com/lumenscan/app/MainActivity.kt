package com.lumenscan.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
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
import com.google.android.gms.auth.api.identity.Identity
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
            var driveUploading by remember { mutableStateOf(false) }
            var processing by remember { mutableStateOf(false) }
            var pendingDriveAction by remember { mutableStateOf<((String) -> Unit)?>(null) }

            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            fun showToast(msg: String) {
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }

            val authIntentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                val authRes = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(result.data)
                val token = authRes.accessToken
                if (token != null) {
                    driveToken = token
                    pendingDriveAction?.invoke(token)
                    pendingDriveAction = null
                    showToast("Connected to Google Drive")
                } else {
                    pendingDriveAction = null
                    showToast("Google Drive sign-in cancelled")
                }
            }

            fun requestDriveAuth(afterAuth: ((String) -> Unit)? = null) {
                pendingDriveAction = afterAuth
                Identity.getAuthorizationClient(this)
                    .authorize(GoogleDriveService.buildAuthorizationRequest())
                    .addOnSuccessListener { res ->
                        if (res.hasResolution()) {
                            val req = IntentSenderRequest.Builder(res.pendingIntent!!.intentSender).build()
                            authIntentLauncher.launch(req)
                        } else if (res.accessToken != null) {
                            driveToken = res.accessToken
                            pendingDriveAction?.invoke(res.accessToken!!)
                            pendingDriveAction = null
                            showToast("Connected to Google Drive")
                        }
                    }
                    .addOnFailureListener { e ->
                        pendingDriveAction = null
                        showToast(e.message ?: "Google Drive sign-in failed")
                    }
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
                if (currentToken != null) action(currentToken) else requestDriveAuth(action)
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
                                darkTheme = appSettings.darkTheme,
                                onConnectDrive = { requestDriveAuth(null) },
                                onSignOut = {
                                    driveToken = null
                                    showToast("Signed out of Google Drive")
                                },
                                onTokenExpired = {
                                    driveToken = null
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
            }
        }
    }
}
