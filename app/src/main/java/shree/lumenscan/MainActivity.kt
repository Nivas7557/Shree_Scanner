package shree.lumenscan

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import shree.lumenscan.drive.DriveAccountInfo
import shree.lumenscan.drive.DriveAuthResult
import shree.lumenscan.drive.GoogleDriveAuthManager
import shree.lumenscan.drive.GoogleDriveService
import shree.lumenscan.drive.MegaCloudService
import shree.lumenscan.drive.MegaSession
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.BackupCompressionMode
import shree.lumenscan.model.BackupOptions
import shree.lumenscan.model.BackupScope
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.ExportOptions
import shree.lumenscan.model.ExternalImportFile
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.LinkedImportFolder
import shree.lumenscan.model.NormPoint
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.SavedDocument
import shree.lumenscan.model.ScanPage
import shree.lumenscan.model.TargetPdfSize
import shree.lumenscan.nativebridge.NativeScannerEngine
import shree.lumenscan.nativebridge.OnnxAiBrainEngine
import shree.lumenscan.state.rememberDocumentEditStateManager
import shree.lumenscan.utils.AiBrainPackManager
import shree.lumenscan.ui.components.ActiveDidYouKnowHint
import shree.lumenscan.ui.components.BackupBuilderDialog
import shree.lumenscan.ui.components.BackupDestination
import shree.lumenscan.ui.components.BackupReadyDestinationDialog
import shree.lumenscan.ui.components.CloudBackupOption
import shree.lumenscan.ui.components.ReadyBackupFile
import shree.lumenscan.ui.components.RestoreCloudSource
import shree.lumenscan.ui.components.RestoreSourceDialog
import shree.lumenscan.ui.screens.ScannerScreen
import shree.lumenscan.ui.components.ContextualHintSheet
import shree.lumenscan.ui.components.CropMeshCanvas
import shree.lumenscan.ui.components.DidYouKnowBreezeToast
import shree.lumenscan.ui.components.DocumentExportHubScreen
import shree.lumenscan.ui.components.DriveBrowserScreen
import shree.lumenscan.ui.components.DriveConnectPanel
import shree.lumenscan.ui.components.ExpiryBinSheet
import shree.lumenscan.ui.components.FilterStudioScreen
import shree.lumenscan.ui.components.FolderImportHubDialog
import shree.lumenscan.ui.components.FullscreenShredderModal
import shree.lumenscan.ui.components.GlowingExpiryBinAction
import shree.lumenscan.ui.components.createSyntheticPaperBitmap
import shree.lumenscan.ui.components.GlowingHintBulbButton
import shree.lumenscan.ui.components.HintContext
import shree.lumenscan.ui.components.IdCardMergeDialog
import shree.lumenscan.ui.components.BatchNotificationHelper
import shree.lumenscan.ui.components.ImportEntryDialog
import shree.lumenscan.ui.components.LibraryScreen
import shree.lumenscan.ui.components.LocalAnimatedVisibilityScope
import shree.lumenscan.ui.components.LocalSharedTransitionScope
import shree.lumenscan.ui.components.LumenMotionSpecs
import shree.lumenscan.ui.components.LumenFloatingSnackbarOverlay
import shree.lumenscan.ui.components.MegaConnectPanel
import shree.lumenscan.ui.components.OcrTextResultDialog
import shree.lumenscan.ui.components.QuickStartGuideDialog
import shree.lumenscan.ui.components.ScannerHubScreen
import shree.lumenscan.ui.components.SettingsScreen
import shree.lumenscan.ui.components.ShareInImportDialog
import shree.lumenscan.ui.components.SignatureStampDialog
import shree.lumenscan.ui.components.SrinivasAnimatedBrandLogo
import shree.lumenscan.ui.components.ToastTone
import shree.lumenscan.ui.components.TopBarTransferIndicator
import shree.lumenscan.ui.components.TransferController
import shree.lumenscan.ui.components.TransferStatus
import shree.lumenscan.ui.components.WhiteoutRedactDialog
import shree.lumenscan.ui.components.WordViewDialog
import shree.lumenscan.ui.components.WorkspaceBatchProgressOverlay
import shree.lumenscan.ui.components.isBinDocExpiringToday
import shree.lumenscan.ui.components.rememberBatchProgressController
import shree.lumenscan.ui.components.rememberLumenToastController
import kotlinx.coroutines.yield
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenGlossBackdrop
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenScanTheme
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.utils.AppConstants
import shree.lumenscan.utils.PdfEncryptedException
import shree.lumenscan.utils.AppIntegrityGuard
import shree.lumenscan.utils.AppPreferences
import shree.lumenscan.utils.AppUpdateManager
import shree.lumenscan.utils.BiometricVault
import shree.lumenscan.utils.BitmapPreviewCache
import shree.lumenscan.utils.CameraResolutionCatalog
import shree.lumenscan.utils.CrashLogEntry
import shree.lumenscan.utils.CrashLogger
import shree.lumenscan.utils.ReleaseUpdateInfo
import shree.lumenscan.utils.UpdateCheckOutcome
import shree.lumenscan.ui.components.AdminErrorReportDialog
import shree.lumenscan.ui.components.ReleaseChangelogAndAuthorDialog
import shree.lumenscan.ui.components.TamperedBuildDummyScreen
import shree.lumenscan.ui.components.UnexpectedCrashReportDialog
import shree.lumenscan.ui.components.UpdateAvailableDialog
import shree.lumenscan.ui.components.UpdateReadyInstallDialog
import shree.lumenscan.utils.DocumentAutoProfile
import shree.lumenscan.utils.ExpiryReminderScheduler
import shree.lumenscan.utils.FolderImportUtils
import shree.lumenscan.utils.OcrHelper
import shree.lumenscan.utils.OcrLayoutResult
import shree.lumenscan.utils.OcrUtils
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ScanStorage
import shree.lumenscan.utils.SmartAutoProfile
import shree.lumenscan.utils.StructuredWordDocument
import shree.lumenscan.utils.WordDocumentConverter
import shree.lumenscan.utils.WordPageInput
import shree.lumenscan.ui.components.didYouKnowTipsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID

private enum class AppTab { LIBRARY, SCANNER, DRIVE, SETTINGS }
private enum class ScannerStage { HUB, CAPTURE, CROP, ENHANCE, EXPORT_HUB }
private enum class PendingCloudTarget { DRIVE, MEGA }

class MainActivity : ComponentActivity() {

    private data class IncomingShareBatch(
        val id: Long,
        val uris: List<Uri>,
        val mimeHint: String? = null
    )

    private val incomingShareSeq = java.util.concurrent.atomic.AtomicLong(0L)

    // Holds image/PDF URIs shared or opened into LumenScan from external apps via ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE
    private val incomingSharedBatch = mutableStateOf<IncomingShareBatch?>(null)

    // Holds launcher long-press shortcut actions (Quick Scan, ⭐ Important, Import Files)
    private val pendingShortcutAction = mutableStateOf<String?>(null)

    private fun extractShortcutAction(intent: Intent?): String? = when (intent?.action) {
        AppConstants.ACTION_QUICK_SCAN,
        AppConstants.ACTION_BATCH_SCAN,
        AppConstants.ACTION_OPEN_IMPORTANT,
        AppConstants.ACTION_QUICK_IMPORT -> intent.action
        else -> null
    }

    private val pendingOpenUpdateInstall = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uris = extractSharedUris(intent)
        if (uris.isNotEmpty()) {
            incomingSharedBatch.value = IncomingShareBatch(
                id = incomingShareSeq.incrementAndGet(),
                uris = uris,
                mimeHint = intent.type
            )
        }
        extractShortcutAction(intent)?.let { pendingShortcutAction.value = it }
        if (intent.getBooleanExtra(AppUpdateManager.EXTRA_OPEN_UPDATE_INSTALL, false)) {
            pendingOpenUpdateInstall.value = true
        }
    }

    /**
     * Extracts shared or opened image/PDF URIs across Android API levels and intent actions.
     * Supports ACTION_VIEW ("Open with..."), ACTION_SEND (single share), and ACTION_SEND_MULTIPLE (bulk share).
     * Inspects intent.data, clipData items, and EXTRA_STREAM with safe permission acquisition.
     * Deduplicates URIs to prevent ghost/duplicate pages or files.
     */
    private fun extractSharedUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val collected = mutableListOf<Uri>()

        // 1. Check clipData items (commonly used by modern system choosers and file managers)
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uri -> collected.add(uri) }
            }
        }

        // 2. Check primary action-specific payload
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri -> collected.add(uri) }
            }
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                streamUri?.let { collected.add(it) }
                if (collected.isEmpty()) {
                    intent.data?.let { collected.add(it) }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streamList?.filterNotNull()?.let { collected.addAll(it) }
            }
        }

        // 3. Request persistable read permissions if granted by calling app
        val takeFlags = intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (takeFlags != 0) {
            collected.forEach { uri ->
                if (uri.scheme == "content") {
                    runCatching { contentResolver.takePersistableUriPermission(uri, takeFlags) }
                }
            }
        }

        // 4. Return distinct list to prevent duplicate page ingestion
        return collected.distinct()
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialShared = extractSharedUris(intent)
        if (initialShared.isNotEmpty()) {
            incomingSharedBatch.value = IncomingShareBatch(
                id = incomingShareSeq.incrementAndGet(),
                uris = initialShared,
                mimeHint = intent.type
            )
        }
        extractShortcutAction(intent)?.let { pendingShortcutAction.value = it }

        setContent {
            var appSettings by remember { mutableStateOf(AppPreferences.load(this)) }
            fun updateSettings(next: AppSettings) {
                appSettings = next
                AppPreferences.saveAsync(applicationContext, next)
            }
            fun updateSettingsTransform(transform: (AppSettings) -> AppSettings) {
                val next = transform(appSettings)
                appSettings = next
                AppPreferences.saveAsync(applicationContext, next)
            }

            var activeTab by remember { mutableStateOf(AppTab.LIBRARY) }
            var scannerStage by remember { mutableStateOf(ScannerStage.HUB) }
            var lastWorkStage by remember { mutableStateOf(ScannerStage.ENHANCE) }
            var openedFromLibrary by remember { mutableStateOf(false) }

            // Dynamic processing dimension synced to the user's selected Camera MP tier
            val activeMaxDim = remember(appSettings.captureResolutionId) {
                CameraResolutionCatalog.resolveMaxProcessingDim(
                    this@MainActivity,
                    appSettings.captureResolutionId
                )
            }
            LaunchedEffect(scannerStage) {
                if (scannerStage == ScannerStage.CROP ||
                    scannerStage == ScannerStage.ENHANCE ||
                    scannerStage == ScannerStage.EXPORT_HUB
                ) {
                    lastWorkStage = scannerStage
                }
            }

            var activeDocId by remember { mutableStateOf(UUID.randomUUID().toString()) }
            var documentTitle by remember {
                mutableStateOf(appSettings.defaultDocPrefix.ifBlank { "Scanned Document" })
            }
            var documentFolder by remember { mutableStateOf(DocumentFolders.UNASSIGNED) }
            var documentImportant by remember { mutableStateOf(false) }
            var documentExpiresAt by remember { mutableStateOf<Long?>(null) }
            val editState = rememberDocumentEditStateManager(maxHistory = 40)
            val pages = editState.pages
            val activePageIndex = editState.activePageIndex
            var cornerAdjustedPageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            var idCardPendingMerge by remember { mutableStateOf(false) }
            var retakingPageIndex by remember { mutableStateOf<Int?>(null) }
            var retakeReturnStage by remember { mutableStateOf(ScannerStage.CROP) }
            var libraryDocs by remember { mutableStateOf<List<SavedDocument>>(emptyList()) }
            LaunchedEffect(Unit) {
                libraryDocs = withContext(Dispatchers.IO) { ScanStorage.loadLibrary(this@MainActivity) }
            }

            // Expiry Bin (Trash) + Built-in Android Screen Lock verification + Global Shredder state
            var showExpiryBinSheet by remember { mutableStateOf(false) }
            var globalShredTask by remember { mutableStateOf<Pair<Bitmap, () -> Unit>?>(null) }
            var pendingCredentialAction by remember { mutableStateOf<(() -> Unit)?>(null) }
            var fallbackDeletePrompt by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
            var fallbackDeleteInput by remember { mutableStateOf("") }
            var requestedLibraryTab by remember { mutableStateOf<String?>(null) }
            var backupBusy by remember { mutableStateOf(false) }
            var exportBusyLabel by remember { mutableStateOf<String?>(null) }
            var showBackupBuilderDialog by remember { mutableStateOf(false) }
            var showRestoreSourceDialog by remember { mutableStateOf(false) }
            val megaBackupNodeCache = remember { mutableMapOf<String, shree.lumenscan.drive.MegaFileNode>() }
            var availableUpdateInfo by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
            var readyUpdateInstall by remember { mutableStateOf<Pair<ReleaseUpdateInfo, File>?>(null) }
            var showReadyInstallDialog by remember { mutableStateOf(false) }
            var updateCheckBusy by remember { mutableStateOf(false) }
            var updateStatusText by remember { mutableStateOf<String?>(null) }
            val integrityReport = remember { AppIntegrityGuard.verify(this@MainActivity) }
            var pendingFatalCrash by remember { mutableStateOf<CrashLogEntry?>(null) }
            var pendingAdminError by remember { mutableStateOf<CrashLogEntry?>(null) }
            var showReleaseNotesDialog by remember { mutableStateOf(false) }
            var includeAuthorNoteInDialog by remember { mutableStateOf(false) }
            var pendingBackupOptions by remember { mutableStateOf(BackupOptions()) }
            var readyBackupFile by remember { mutableStateOf<ReadyBackupFile?>(null) }
            var backupSavedLocal by remember { mutableStateOf(false) }
            var backupSavedDrive by remember { mutableStateOf(false) }
            var backupSavedMega by remember { mutableStateOf(false) }
            var backupUploadTarget by remember { mutableStateOf<String?>(null) }
            val activeTransferFilePaths = remember { mutableSetOf<String>() }
            // Optional ⭐ Important vault unlock session (auto-locks on app background when enabled)
            var importantUnlocked by remember { mutableStateOf(!appSettings.importantLockEnabled) }
            val appLifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(appLifecycleOwner, appSettings.importantLockEnabled) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP && appSettings.importantLockEnabled) {
                        importantUnlocked = false
                    }
                }
                appLifecycleOwner.lifecycle.addObserver(observer)
                onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val activeLibraryDocs = remember(libraryDocs) { libraryDocs.filter { !it.isTrashed } }
            var startCameraInBatchMode by remember { mutableStateOf(false) }
            var suggestedDocProfile by remember { mutableStateOf<DocumentAutoProfile?>(null) }
            var dismissedProfileDocId by remember { mutableStateOf<String?>(null) }
            var showUploadPendingCloudPicker by remember { mutableStateOf(false) }
            var uploadingPendingBatch by remember { mutableStateOf(false) }

            // Only resync AlarmManager when actual reminder-relevant metadata changes (avoids IPC churn on renames/OCR).
            val reminderScheduleKey = remember(activeLibraryDocs, appSettings.expiryRemindersEnabled) {
                if (!appSettings.expiryRemindersEnabled) {
                    "off"
                } else {
                    activeLibraryDocs
                        .filter { !it.isTrashed && it.expiresAt != null }
                        .joinToString("|") { "${it.id}:${it.expiresAt}:${it.title}" }
                }
            }
            LaunchedEffect(reminderScheduleKey) {
                withContext(Dispatchers.IO) {
                    ExpiryReminderScheduler.syncReminders(
                        context = this@MainActivity,
                        documents = activeLibraryDocs,
                        enabled = appSettings.expiryRemindersEnabled
                    )
                }
            }

            // Computes a 1-tap Smart Auto-Profile suggestion in Filter Studio without silently overwriting user edits.
            LaunchedEffect(scannerStage, activeDocId, documentTitle, idCardPendingMerge) {
                if (scannerStage != ScannerStage.ENHANCE || dismissedProfileDocId == activeDocId) {
                    suggestedDocProfile = null
                    return@LaunchedEffect
                }
                val existingOcr = libraryDocs.firstOrNull { it.id == activeDocId }?.ocrSearchText.orEmpty()
                val direct = SmartAutoProfile.suggest(
                    ocrText = existingOcr,
                    titleHint = documentTitle,
                    isIdCardPair = idCardPendingMerge
                )
                if (direct != null) {
                    suggestedDocProfile = direct
                    return@LaunchedEffect
                }
                if (existingOcr.isBlank()) {
                    val previewPath = pages.firstOrNull()?.processedPath
                    if (!previewPath.isNullOrBlank()) {
                        kotlinx.coroutines.delay(220L)
                        val extracted = withContext(Dispatchers.Default) {
                            val bmp = ScanStorage.decodeSampledBitmap(previewPath, 1200) ?: return@withContext ""
                            try {
                                OcrUtils.extractText(bmp).getOrNull().orEmpty().take(2000)
                            } finally {
                                bmp.recycle()
                            }
                        }
                        if (dismissedProfileDocId != activeDocId && scannerStage == ScannerStage.ENHANCE) {
                            suggestedDocProfile = SmartAutoProfile.suggest(
                                ocrText = extracted,
                                titleHint = documentTitle,
                                isIdCardPair = idCardPendingMerge
                            )
                        }
                    } else {
                        suggestedDocProfile = null
                    }
                } else {
                    suggestedDocProfile = null
                }
            }
            val trashedLibraryDocs = remember(libraryDocs) { libraryDocs.filter { it.isTrashed } }
            val hasBinExpiringToday = remember(trashedLibraryDocs, appSettings.binValidityDays) {
                trashedLibraryDocs.any { isBinDocExpiringToday(it, appSettings.binValidityDays) }
            }

            // Auto-draft recovery prompt state
            var recoverableDraft by remember { mutableStateOf<SavedDocument?>(null) }

            // Drive & MEGA Cloud authentication + upload state
            val driveAuthManager = remember { GoogleDriveAuthManager(this@MainActivity) }
            var driveToken by remember { mutableStateOf<String?>(null) }
            var driveAccountInfo by remember { mutableStateOf<DriveAccountInfo?>(null) }
            var driveAuthBusy by remember { mutableStateOf(false) }
            var driveAuthError by remember { mutableStateOf<String?>(null) }
            var showDriveConnectDialog by remember { mutableStateOf(false) }
            var pendingManualEmail by remember { mutableStateOf<String?>(null) }
            var driveUploading by remember { mutableStateOf(false) }
            var megaSession by remember { mutableStateOf<MegaSession?>(null) }
            LaunchedEffect(Unit) {
                megaSession = withContext(Dispatchers.IO) { MegaCloudService.loadSavedSession(this@MainActivity) }
            }
            var megaAuthBusy by remember { mutableStateOf(false) }
            var megaAuthError by remember { mutableStateOf<String?>(null) }
            var megaMfaRequired by remember { mutableStateOf(false) }
            var showMegaConnectDialog by remember { mutableStateOf(false) }
            var pendingMegaAction by remember { mutableStateOf<((MegaSession) -> Unit)?>(null) }
            var processing by remember { mutableStateOf(false) }
            var scanningCropEdges by remember { mutableStateOf(false) }
            var pendingAiScanPageId by remember { mutableStateOf<String?>(null) }
            var pendingDriveAction by remember { mutableStateOf<((String) -> Unit)?>(null) }

            // Silent background Google Drive token auto-refresh for remembered account
            LaunchedEffect(Unit) {
                val savedEmail = appSettings.savedGoogleDriveEmail.trim()
                if (driveToken == null && savedEmail.contains("@")) {
                    val refreshed = driveAuthManager.silentRefresh(savedEmail)
                    if (!refreshed.isNullOrBlank()) {
                        try {
                            val info = GoogleDriveService.fetchAccountInfo(refreshed)
                            driveToken = refreshed
                            driveAccountInfo = info
                        } catch (_: GoogleDriveService.AuthExpiredException) {
                            // Dead token — leave disconnected until user signs in again
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: GoogleDriveService.DriveApiException) {
                            // Do not cache a token rejected by Drive API (e.g., HTTP 403)
                        } catch (_: Throwable) {
                            // Keep offline-tolerant startup if metadata call hit a transient network issue
                            driveToken = refreshed
                            driveAccountInfo = DriveAccountInfo(email = savedEmail)
                        }
                    }
                }
            }

            // Temporary compiled PDF waiting for System Drive/Files CreateDocument picker URI
            var pendingSystemSavePdf by remember { mutableStateOf<File?>(null) }

            // Filter Studio tool dialogs (OCR, Live Word View/.docx, E-Signature, Whiteout/Redact)
            var showOcrDialog by remember { mutableStateOf(false) }
            var ocrLoading by remember { mutableStateOf(false) }
            var ocrResultText by remember { mutableStateOf<String?>(null) }
            var ocrLayoutResult by remember { mutableStateOf<OcrLayoutResult?>(null) }
            var showWordViewDialog by remember { mutableStateOf(false) }
            var wordViewLoading by remember { mutableStateOf(false) }
            var wordViewProgress by remember { mutableStateOf("") }
            var wordDocument by remember { mutableStateOf<StructuredWordDocument?>(null) }
            var signaturePageBitmap by remember { mutableStateOf<Bitmap?>(null) }
            var redactPageBitmap by remember { mutableStateOf<Bitmap?>(null) }

            // Smart Folder Import Hub & Upgraded Share-In dialog states
            var showImportEntryDialog by remember { mutableStateOf(false) }
            var showFolderImportHub by remember { mutableStateOf(false) }
            var importTargetGroup by remember { mutableStateOf(DocumentFolders.UNASSIGNED) }
            var folderHubRefreshNonce by remember { mutableIntStateOf(0) }
            var hasAllFilesAccess by remember { mutableStateOf(FolderImportUtils.hasAllFilesAccess(this)) }
            var folderImportBusy by remember { mutableStateOf(false) }
            var folderImportProgressText by remember { mutableStateOf("") }
            var pendingShareInItems by remember { mutableStateOf<List<ExternalImportFile>>(emptyList()) }

            // First-launch 5-step Quick Start Guide & non-blocking "Did you know?" breeze toast
            var showQuickStartGuide by remember {
                mutableStateOf(!AppPreferences.hasSeenQuickStartGuide(this@MainActivity))
            }
            var showContextualHintsSheet by remember { mutableStateOf(false) }
            var pendingIdMergePages by remember { mutableStateOf<Pair<ScanPage, ScanPage>?>(null) }
            var activeDidYouKnowHint by remember { mutableStateOf<ActiveDidYouKnowHint?>(null) }
            val sessionAutoHintedTabs = remember { mutableSetOf<HintContext>() }
            var dailyHintResetNonce by remember { mutableIntStateOf(0) }

            fun resolveCurrentHintContext(): HintContext = when {
                activeTab == AppTab.LIBRARY -> HintContext.LIBRARY
                activeTab == AppTab.DRIVE -> HintContext.CLOUD
                activeTab == AppTab.SETTINGS -> HintContext.SETTINGS
                scannerStage == ScannerStage.CROP -> HintContext.CROP
                scannerStage == ScannerStage.ENHANCE -> HintContext.FILTER_STUDIO
                scannerStage == ScannerStage.EXPORT_HUB -> HintContext.EXPORT_HUB
                else -> HintContext.SCANNER_HUB
            }

            fun showNextDidYouKnowTip(ctx: HintContext) {
                val pool = didYouKnowTipsFor(ctx)
                if (pool.isEmpty()) return
                val idx = AppPreferences.nextTipIndexForContext(this@MainActivity, ctx.name, pool.size)
                activeDidYouKnowHint = ActiveDidYouKnowHint(
                    id = System.nanoTime(),
                    context = ctx,
                    tip = pool[idx],
                    index = idx,
                    total = pool.size
                )
            }

            // Record install timestamp once & reset daily auto-hint gate if app stays in memory overnight
            DisposableEffect(appLifecycleOwner) {
                AppPreferences.ensureInstallTimestamp(this@MainActivity)
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_START &&
                        AppPreferences.isAutoHintEligible(this@MainActivity) &&
                        AppPreferences.getLastAutoHintDay(this@MainActivity) != AppPreferences.currentDayKey()
                    ) {
                        sessionAutoHintedTabs.clear()
                        dailyHintResetNonce++
                    }
                }
                appLifecycleOwner.lifecycle.addObserver(observer)
                onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Auto-fade each ultra-slim non-interactive breeze tip cleanly after 4.2 seconds
            LaunchedEffect(activeDidYouKnowHint?.id) {
                val currentId = activeDidYouKnowHint?.id ?: return@LaunchedEffect
                delay(4200L)
                if (activeDidYouKnowHint?.id == currentId) {
                    activeDidYouKnowHint = null
                }
            }

            val toastController = rememberLumenToastController()
            val scope = rememberCoroutineScope()
            val transferController = remember(scope) { TransferController(scope, this@MainActivity) }
            val batchController = rememberBatchProgressController(this@MainActivity)
            var askedBatchNotifPermission by remember { mutableStateOf(false) }
            val batchNotifPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    batchController.activeJob?.let { job ->
                        if (job.notifyWhenDone) {
                            BatchNotificationHelper.showProgress(this@MainActivity, job)
                        }
                    }
                }
            }

            // Clear stale passive feedback & auto-trigger 5-sec "Did you know?" on Home & Scanner
            // (ONLY on cold launch or first open of a new day, and ONLY during first 30 days; veteran 1+ month users use manual bulb tap)
            LaunchedEffect(activeTab, scannerStage, showQuickStartGuide, dailyHintResetNonce) {
                CrashLogger.setBreadcrumb(
                    if (activeTab == AppTab.SCANNER) "${activeTab.name}/${scannerStage.name}" else activeTab.name
                )
                toastController.dismissPassive()
                val ctx = resolveCurrentHintContext()
                if (activeDidYouKnowHint != null && activeDidYouKnowHint?.context != ctx) {
                    activeDidYouKnowHint = null
                }
                if (!showQuickStartGuide &&
                    AppPreferences.isAutoHintEligible(this@MainActivity) &&
                    (ctx == HintContext.LIBRARY || ctx == HintContext.SCANNER_HUB) &&
                    !sessionAutoHintedTabs.contains(ctx)
                ) {
                    sessionAutoHintedTabs.add(ctx)
                    AppPreferences.setLastAutoHintDay(this@MainActivity)
                    delay(550L)
                    if (resolveCurrentHintContext() == ctx) {
                        showNextDidYouKnowTip(ctx)
                    }
                }
            }

            // Show What's New Changelog on first Settings open for both Stable & Beta;
            // show Author's Note ONLY on Stable versions (never repeated on Beta builds).
            LaunchedEffect(activeTab) {
                if (activeTab == AppTab.SETTINGS &&
                    !integrityReport.isTampered &&
                    AppPreferences.shouldShowChangelogOnSettingsOpen(this@MainActivity)
                ) {
                    includeAuthorNoteInDialog = AppPreferences.shouldIncludeAuthorNote(this@MainActivity)
                    AppPreferences.markReleaseNotesSeen(this@MainActivity)
                    showReleaseNotesDialog = true
                }
            }

            fun showToast(msg: String, durationMs: Long = 2000L) {
                toastController.show(text = msg, durationMs = durationMs)
            }

            // Requests notification permission on Android 13+ only when user opts in from Short-Term tab.
            val libraryNotifPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    updateSettings(appSettings.copy(expiryRemindersEnabled = true))
                    ExpiryReminderScheduler.ensureChannel(this@MainActivity)
                    ExpiryReminderScheduler.syncReminders(this@MainActivity, activeLibraryDocs, true)
                    showToast("Expiry reminder alerts turned ON")
                } else {
                    updateSettings(appSettings.copy(expiryRemindersEnabled = false))
                    showToast("Notification permission denied · Alerts stayed OFF")
                }
            }

            fun performEditUndo() {
                editState.undo()?.let { label ->
                    toastController.show(
                        text = "Undid $label",
                        durationMs = 1400L,
                        tone = ToastTone.UNDO
                    )
                }
            }

            fun performEditRedo() {
                editState.redo()?.let { label ->
                    toastController.show(
                        text = "Redid $label",
                        durationMs = 1400L,
                        tone = ToastTone.REDO
                    )
                }
            }

            // Native Android Screen Lock (Fingerprint / PIN / Pattern) launcher for deleting ⭐ Important files
            val deviceCredentialLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val action = pendingCredentialAction
                pendingCredentialAction = null
                if (result.resultCode == Activity.RESULT_OK) {
                    action?.invoke()
                } else {
                    showToast("Verification cancelled — ⭐ Important scan kept safe")
                }
            }

            fun requestDeviceCredential(title: String, desc: String, onVerified: () -> Unit) {
                val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                @Suppress("DEPRECATION")
                val credIntent = if (km?.isDeviceSecure == true) {
                    km.createConfirmDeviceCredentialIntent(title, desc)
                } else null
                if (credIntent != null) {
                    pendingCredentialAction = onVerified
                    deviceCredentialLauncher.launch(credIntent)
                } else {
                    // Graceful fallback if phone has no screen lock configured
                    fallbackDeleteInput = ""
                    fallbackDeletePrompt = title to onVerified
                }
            }

            // Quietly indexes inside-document OCR text & smart multilingual tags in background for Library search
            fun indexDocumentOcrInBackground(docId: String, firstPagePath: String?) {
                if (firstPagePath.isNullOrBlank()) return
                scope.launch(Dispatchers.IO) {
                    val bmp = ScanStorage.decodeSampledBitmap(firstPagePath, 1600) ?: return@launch
                    val extracted = try {
                        OcrUtils.extractText(bmp).getOrNull().orEmpty()
                            .replace(Regex("\\s+"), " ")
                            .trim()
                            .take(3000)
                    } finally {
                        bmp.recycle()
                    }
                    if (extracted.isNotBlank()) {
                        val updated = ScanStorage.updateDocumentIfPresent(this@MainActivity, docId) { match ->
                            val smartTags = SmartAutoProfile.extractMultilingualTags(
                                ocrText = extracted,
                                titleHint = match.title,
                                pageCount = match.pages.size
                            )
                            val mergedTags = (smartTags + match.tags).distinct().take(5)
                            if (match.ocrSearchText != extracted || match.tags != mergedTags) {
                                match.copy(ocrSearchText = extracted, tags = mergedTags)
                            } else {
                                match
                            }
                        }
                        if (updated != null) {
                            withContext(Dispatchers.Main) {
                                libraryDocs = updated
                            }
                        }
                    }
                }
            }

            // Refresh retention sweep immediately when returning to the app
            var retentionResumeTick by remember { mutableIntStateOf(0) }
            DisposableEffect(appLifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        retentionResumeTick++
                    }
                }
                appLifecycleOwner.lifecycle.addObserver(observer)
                onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Automatic live retention maintenance: sweeps only when retention-relevant state changes or on resume
            val retentionScheduleKey = remember(libraryDocs) {
                libraryDocs
                    .filter { it.isTrashed || (!it.isImportant && it.expiresAt != null) }
                    .joinToString("|") { "${it.id}:${it.isTrashed}:${it.isImportant}:${it.expiresAt}:${it.deletedAt}" }
            }
            LaunchedEffect(appSettings.binValidityDays, retentionScheduleKey, retentionResumeTick) {
                val binLimitMs = appSettings.binValidityDays.toLong() * 86_400_000L
                while (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
                    val (updated, counts) = withContext(Dispatchers.IO) {
                        ScanStorage.runRetentionMaintenance(this@MainActivity, appSettings.binValidityDays)
                    }
                    val (movedToBin, purged) = counts
                    if (movedToBin > 0 || purged > 0) {
                        libraryDocs = updated
                        if (movedToBin > 0) {
                            showToast("$movedToBin expired Short-Term scan(s) moved to Expiry Bin")
                        } else {
                            showToast("Cleared $purged expired scan(s) from Expiry Bin")
                        }
                        break
                    }
                    val nowMs = System.currentTimeMillis()
                    val nextShortTerm = updated
                        .asSequence()
                        .filter { !it.isTrashed && !it.isImportant && it.expiresAt != null }
                        .mapNotNull { it.expiresAt }
                        .filter { it > nowMs }
                        .minOrNull()
                    val nextBinPurge = if (appSettings.binValidityDays > 0) {
                        updated
                            .asSequence()
                            .filter { it.isTrashed && it.deletedAt != null }
                            .mapNotNull { it.deletedAt?.plus(binLimitMs) }
                            .filter { it > nowMs }
                            .minOrNull()
                    } else null
                    val nextDeadline = listOfNotNull(nextShortTerm, nextBinPurge).minOrNull() ?: break
                    val sleepMs = (nextDeadline - nowMs + 250L).coerceIn(1_000L, 3_600_000L)
                    delay(sleepMs)
                }
            }

            // Auto-migrate existing sandbox scans into visible DCIM/Camera/LumenScan whenever access is available
            LaunchedEffect(retentionResumeTick) {
                if (ScanStorage.isUsingPublicStorage(this@MainActivity)) {
                    val result = withContext(Dispatchers.IO) {
                        ScanStorage.migrateSandboxToPublic(this@MainActivity)
                    }
                    if (result.migrated) {
                        libraryDocs = withContext(Dispatchers.IO) { ScanStorage.loadLibrary(this@MainActivity) }
                        showToast(
                            "Moved ${result.documentCount} scan(s) (${PdfUtils.formatBytes(result.bytesMoved)}) to ${ScanStorage.publicRelativePath(this@MainActivity)}"
                        )
                    }
                }
            }

            // Check for an unsaved scan draft once on startup + clean up orphaned temp images & stale update APKs
            LaunchedEffect(Unit) {
                if (integrityReport.isTampered) {
                    withContext(Dispatchers.IO) {
                        CrashLogger.recordTamperSecurityEvent(this@MainActivity, integrityReport)
                        CrashLogger.sendWebhookReportAsync(
                            context = this@MainActivity,
                            eventType = "tamper_detected",
                            title = "[Security] Tampered / Ad-Injected APK ($packageName)",
                            details = integrityReport.reasons.joinToString("\n")
                        )
                    }
                    return@LaunchedEffect
                }
                pendingFatalCrash = withContext(Dispatchers.IO) {
                    CrashLogger.consumePendingFatalCrash(this@MainActivity)
                }
                if (pendingFatalCrash == null) {
                    pendingAdminError = withContext(Dispatchers.IO) {
                        CrashLogger.consumePendingAdminError(this@MainActivity)
                    }
                }
                val draft = withContext(Dispatchers.IO) { ScanStorage.loadDraft(this@MainActivity) }
                if (draft != null && incomingSharedBatch.value == null && pendingShareInItems.isEmpty() && pages.isEmpty()) {
                    recoverableDraft = draft
                }
                withContext(Dispatchers.IO) {
                    ScanStorage.cleanupOrphanedImages(this@MainActivity)
                    ScanStorage.cleanupStaleExports(this@MainActivity)
                    AppUpdateManager.cleanupStaleUpdateApks(this@MainActivity)
                }
                // Quiet startup release check honoring user's Stable/Beta/Off setting (no duplicate popups)
                when (val outcome = AppUpdateManager.checkForUpdate(this@MainActivity, appSettings, manualCheck = false)) {
                    is UpdateCheckOutcome.Available -> {
                        val cachedApk = withContext(Dispatchers.IO) {
                            AppUpdateManager.findReadyDownloadedApk(this@MainActivity, outcome.info)
                        }
                        if (cachedApk != null) {
                            readyUpdateInstall = outcome.info to cachedApk
                            updateStatusText = "Ready to install: ${outcome.info.tagName}"
                        } else {
                            availableUpdateInfo = outcome.info
                            updateStatusText = "Update available: ${outcome.info.tagName}"
                        }
                    }
                    is UpdateCheckOutcome.UpToDate -> {
                        updateStatusText = "Up to date (${outcome.currentVersion})"
                    }
                    else -> Unit
                }
            }

            // Re-open install confirmation dialog if user tapped the "Update ready" system notification
            LaunchedEffect(pendingOpenUpdateInstall.value) {
                if (pendingOpenUpdateInstall.value) {
                    pendingOpenUpdateInstall.value = false
                    if (readyUpdateInstall != null) {
                        showReadyInstallDialog = true
                    }
                }
            }

            // Auto-save active working pages as a draft so background process death never loses scans (debounced to avoid typing/slider I/O storms)
            LaunchedEffect(pages, documentTitle, documentFolder, documentImportant, documentExpiresAt, activeTab) {
                if (pages.isNotEmpty() && activeTab == AppTab.SCANNER) {
                    kotlinx.coroutines.delay(320L)
                    val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                    val draft = SavedDocument(
                        id = activeDocId,
                        title = documentTitle,
                        pages = pages,
                        folder = documentFolder,
                        isImportant = documentImportant,
                        expiresAt = documentExpiresAt,
                        driveFileId = existing?.driveFileId,
                        ocrSearchText = existing?.ocrSearchText.orEmpty(),
                        tags = existing?.tags.orEmpty()
                    )
                    withContext(Dispatchers.IO) { ScanStorage.saveDraft(this@MainActivity, draft) }
                }
            }

            // Core HD optical pipeline: combines Printed-Line Lock OCR assist + Fine Straighten + Laser Stroke Polish + 3D Flatbed Dewarp
            suspend fun processPageBitmap(
                source: Bitmap,
                mesh: EdgeMesh,
                filter: FilterMode,
                brightness: Float,
                contrast: Float,
                sharpness: Float,
                flatbedDewarp: Boolean,
                fineStraightenDeg: Float = 0f,
                dewarpMode: DewarpMode = DewarpMode.AUTO
            ): Bitmap = withContext(Dispatchers.Default) {
                var ocrSkewHint = 0f
                //eng Skip OCR skew pre-pass when running in pure-Kotlin fallback mode (saves 1.5-2.5s per Printer Pro scan).
                if (NativeScannerEngine.isLoaded && filter == FilterMode.PRINTER && flatbedDewarp && kotlin.math.abs(fineStraightenDeg) < 0.05f) {
                    val probeBmp = NativeScannerEngine.renderForOcr(
                        source = source,
                        mesh = mesh,
                        flatbedDewarp = false,
                        dewarpMode = dewarpMode,
                        maxOutputDim = 1100
                    )
                    ocrSkewHint = try {
                        OcrUtils.estimateSkewAngleDegrees(probeBmp)
                    } finally {
                        if (!probeBmp.isRecycled) probeBmp.recycle()
                    }
                }
                val hasExternalOnnx = flatbedDewarp &&
                    dewarpMode != DewarpMode.PLANAR &&
                    OnnxAiBrainEngine.hasActiveOnnxPack(this@MainActivity)
                if (hasExternalOnnx) {
                    val baseRgb = NativeScannerEngine.warpAndFilter(
                        source = source,
                        mesh = mesh,
                        filter = FilterMode.ORIGINAL,
                        brightness = 0f,
                        contrast = 0f,
                        sharpness = 0f,
                        flatbedDewarp = false,
                        dewarpMode = DewarpMode.PLANAR,
                        maxOutputDim = activeMaxDim,
                        ocrSkewHintDeg = 0f,
                        manualSkewDeg = fineStraightenDeg
                    )
                    val (onnxOut, appliedByOnnx) = OnnxAiBrainEngine.applyActivePackIfReady(
                        context = this@MainActivity,
                        source = baseRgb,
                        onlyForHeavyBends = appSettings.aiBrainAutoUse
                    )
                    if (appliedByOnnx) {
                        val filtered = NativeScannerEngine.warpAndFilter(
                            source = onnxOut,
                            mesh = EdgeMesh.fullFrame(),
                            filter = filter,
                            brightness = brightness,
                            contrast = contrast,
                            sharpness = sharpness,
                            flatbedDewarp = false,
                            dewarpMode = DewarpMode.PLANAR,
                            maxOutputDim = activeMaxDim,
                            ocrSkewHintDeg = ocrSkewHint,
                            manualSkewDeg = 0f
                        )
                        if (onnxOut !== baseRgb && !onnxOut.isRecycled) onnxOut.recycle()
                        if (!baseRgb.isRecycled) baseRgb.recycle()
                        return@withContext filtered
                    }
                    if (!baseRgb.isRecycled) baseRgb.recycle()
                }
                NativeScannerEngine.warpAndFilter(
                    source = source,
                    mesh = mesh,
                    filter = filter,
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness,
                    flatbedDewarp = flatbedDewarp,
                    dewarpMode = dewarpMode,
                    maxOutputDim = activeMaxDim,
                    ocrSkewHintDeg = ocrSkewHint,
                    manualSkewDeg = fineStraightenDeg
                )
            }

            fun completeDriveSignIn(token: String, knownInfo: DriveAccountInfo? = null) {
                driveToken = token
                driveAuthError = null
                driveAuthBusy = false
                showDriveConnectDialog = false
                if (knownInfo != null) {
                    driveAccountInfo = knownInfo
                    if (knownInfo.email.contains("@") && appSettings.savedGoogleDriveEmail != knownInfo.email) {
                        updateSettings(appSettings.copy(savedGoogleDriveEmail = knownInfo.email))
                    }
                } else {
                    scope.launch {
                        runCatching { GoogleDriveService.fetchAccountInfo(token) }
                            .onSuccess { info ->
                                driveAccountInfo = info
                                if (info.email.contains("@") && appSettings.savedGoogleDriveEmail != info.email) {
                                    updateSettings(appSettings.copy(savedGoogleDriveEmail = info.email))
                                }
                            }
                    }
                }
                val action = pendingDriveAction
                pendingDriveAction = null
                action?.invoke(token)
                showToast("Connected to Google Drive")
            }

            suspend fun trySilentGoogleDriveRefresh(staleToken: String? = driveToken): String? {
                val email = driveAccountInfo?.email?.takeIf { it.contains("@") }
                    ?: appSettings.savedGoogleDriveEmail.takeIf { it.contains("@") }
                    ?: return null
                val fresh = driveAuthManager.silentRefresh(email, staleToken)
                if (!fresh.isNullOrBlank()) {
                    driveToken = fresh
                    return fresh
                }
                return null
            }

            val authIntentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                scope.launch {
                    when (val outcome = driveAuthManager.handleAuthorizationIntent(this@MainActivity, result.resultCode, result.data)) {
                        is DriveAuthResult.Authorized -> completeDriveSignIn(outcome.accessToken, outcome.accountInfo)
                        is DriveAuthResult.Cancelled -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = "Google Drive sign-in was cancelled."
                            showToast("Google Drive sign-in cancelled")
                        }
                        is DriveAuthResult.Failed -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = outcome.message
                            showToast(outcome.message)
                        }
                        else -> {
                            driveAuthBusy = false
                        }
                    }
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
                    when (val outcome = driveAuthManager.authorizeWithEmail(email)) {
                        is DriveAuthResult.Authorized -> completeDriveSignIn(outcome.accessToken, outcome.accountInfo)
                        is DriveAuthResult.Failed -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = outcome.message
                            showToast(outcome.message)
                        }
                        else -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                        }
                    }
                }
            }

            // Zero-Setup System Drive / Files Saver via Android Storage Access Framework
            val createSystemPdfLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/pdf")
            ) { uri: Uri? ->
                val srcPdf = pendingSystemSavePdf
                pendingSystemSavePdf = null
                if (uri == null || srcPdf == null || !srcPdf.exists()) return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openOutputStream(uri)?.use { out ->
                                FileInputStream(srcPdf).use { input -> input.copyTo(out) }
                            }
                            true
                        }.getOrDefault(false)
                    }
                    showToast(if (ok) "Saved PDF to selected Drive / folder" else "Could not write PDF to selected location")
                }
            }

            fun requestAutomaticDriveAuth() {
                driveAuthBusy = true
                driveAuthError = null
                scope.launch {
                    when (val outcome = driveAuthManager.requestAuthorization(this@MainActivity)) {
                        is DriveAuthResult.Authorized -> completeDriveSignIn(outcome.accessToken, outcome.accountInfo)
                        is DriveAuthResult.NeedsResolution -> {
                            runCatching {
                                authIntentLauncher.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
                            }.onFailure { err ->
                                driveAuthBusy = false
                                pendingDriveAction = null
                                val (msg, _) = driveAuthManager.formatError(err)
                                driveAuthError = msg
                                showToast(msg)
                            }
                        }
                        is DriveAuthResult.Cancelled -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = "Google Drive sign-in was cancelled."
                        }
                        is DriveAuthResult.Failed -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = outcome.message
                            showToast(outcome.message)
                        }
                        else -> {
                            driveAuthBusy = false
                        }
                    }
                }
            }

            fun requestManualEmailDriveAuth(email: String) {
                driveAuthBusy = true
                driveAuthError = null
                scope.launch {
                    when (val outcome = driveAuthManager.authorizeWithEmail(email)) {
                        is DriveAuthResult.Authorized -> completeDriveSignIn(outcome.accessToken, outcome.accountInfo)
                        is DriveAuthResult.NeedsConsentIntent -> {
                            pendingManualEmail = outcome.email
                            runCatching {
                                manualEmailConsentLauncher.launch(outcome.consentIntent)
                            }.onFailure { launchErr ->
                                pendingManualEmail = null
                                driveAuthBusy = false
                                val (msg, _) = driveAuthManager.formatError(launchErr)
                                driveAuthError = msg
                            }
                        }
                        is DriveAuthResult.Failed -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                            driveAuthError = outcome.message
                        }
                        else -> {
                            driveAuthBusy = false
                            pendingDriveAction = null
                        }
                    }
                }
            }

            fun requestManualTokenDriveAuth(rawToken: String) {
                driveAuthBusy = true
                driveAuthError = null
                scope.launch {
                    when (val outcome = driveAuthManager.authorizeWithAccessToken(rawToken)) {
                        is DriveAuthResult.Authorized -> completeDriveSignIn(outcome.accessToken, outcome.accountInfo)
                        is DriveAuthResult.Failed -> {
                            driveAuthBusy = false
                            driveAuthError = outcome.message
                        }
                        else -> {
                            driveAuthBusy = false
                        }
                    }
                }
            }

            val googleAccountPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode != Activity.RESULT_OK) {
                    driveAuthBusy = false
                    return@rememberLauncherForActivityResult
                }
                val pickedEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim()
                if (!pickedEmail.isNullOrBlank()) {
                    requestManualEmailDriveAuth(pickedEmail)
                } else {
                    driveAuthBusy = false
                    driveAuthError = "No Google account selected."
                }
            }

            fun requestDeviceAccountPickerAuth() {
                driveAuthError = null
                runCatching {
                    googleAccountPickerLauncher.launch(driveAuthManager.buildChooseGoogleAccountIntent())
                }.onFailure { err ->
                    val (msg, _) = driveAuthManager.formatError(err)
                    driveAuthError = msg
                    showToast(msg)
                }
            }

            fun openAddDeviceAccountSettings() {
                try {
                    startActivity(driveAuthManager.buildAddGoogleAccountIntent())
                } catch (_: Throwable) {
                    try {
                        startActivity(Intent(Settings.ACTION_SYNC_SETTINGS))
                    } catch (_: Throwable) {
                        showToast("Open Android Settings → Accounts to add an account")
                    }
                }
            }

            fun promptDriveAuth(afterAuth: ((String) -> Unit)? = null) {
                pendingDriveAction = afterAuth
                driveAuthError = null
                showDriveConnectDialog = true
            }

            fun promptMegaAuth(afterAuth: ((MegaSession) -> Unit)? = null) {
                pendingMegaAction = afterAuth
                megaAuthError = null
                showMegaConnectDialog = true
            }

            fun requestMegaLogin(email: String, password: String, mfaCode: String?) {
                megaAuthBusy = true
                megaAuthError = null
                scope.launch {
                    try {
                        val session = MegaCloudService.login(email, password, mfaCode)
                        MegaCloudService.saveSession(this@MainActivity, session)
                        megaSession = session
                        megaMfaRequired = false
                        megaAuthBusy = false
                        megaAuthError = null
                        showMegaConnectDialog = false
                        val pending = pendingMegaAction
                        pendingMegaAction = null
                        pending?.invoke(session)
                        showToast("Connected to MEGA Cloud (${session.email})")
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        megaAuthBusy = false
                        throw ce
                    } catch (_: MegaCloudService.MegaMfaRequiredException) {
                        megaAuthBusy = false
                        megaMfaRequired = true
                        megaAuthError = "Enter your 6-digit MEGA 2FA authenticator code to finish signing in."
                    } catch (t: Throwable) {
                        megaAuthBusy = false
                        megaAuthError = t.localizedMessage ?: "MEGA sign-in failed."
                    }
                }
            }

            // Triggers non-blocking offline AI smart title suggestion when the current title is still generic
            fun maybeSuggestSmartTitle(previewPath: String) {
                val curTitle = documentTitle.trim()
                val isGenericTitle = !openedFromLibrary && (
                    curTitle.isEmpty() ||
                        curTitle.equals(AppConstants.DEFAULT_DOC_PREFIX, ignoreCase = true) ||
                        curTitle.startsWith("IMG", ignoreCase = true) ||
                        curTitle.startsWith(AppConstants.folderName(this@MainActivity), ignoreCase = true) ||
                        curTitle.startsWith("Scan", ignoreCase = true) ||
                        curTitle.startsWith("Batch Scan", ignoreCase = true)
                    )
                if (isGenericTitle) {
                    scope.launch {
                        val suggested = withContext(Dispatchers.Default) {
                            val bmp = ScanStorage.decodeSampledBitmap(previewPath, 1800)
                            if (bmp != null) {
                                val name = OcrUtils.suggestSmartDocumentTitle(bmp)
                                bmp.recycle()
                                name
                            } else null
                        }
                        if (!suggested.isNullOrBlank() && documentTitle.trim() == curTitle) {
                            documentTitle = suggested
                        }
                    }
                }
            }

            // Finishes any un-rendered pages in the Crop queue (and optional ID Card Front+Back merge), then enters Enhance
            suspend fun finishCropQueueAndEnterEnhance(mergeIdCards: Boolean) {
                val snapshot = editState.pages
                if (snapshot.isEmpty()) {
                    idCardPendingMerge = false
                    scannerStage = ScannerStage.CAPTURE
                    return
                }
                val pendingRenderCount = snapshot.count { it.processedPath == it.sourcePath }
                val batchJobId = if (pendingRenderCount > 1) {
                    batchController.start(
                        title = "Dewarping & Enhancing",
                        total = pendingRenderCount,
                        subtitle = "Processing page 1 / $pendingRenderCount…"
                    )
                } else -1L
                val rendered = mutableListOf<ScanPage>()
                var processedStep = 0
                try {
                    for (p in snapshot) {
                        if (p.processedPath == p.sourcePath) {
                            processedStep++
                            if (batchJobId >= 0L) {
                                batchController.update(
                                    batchJobId,
                                    processedStep,
                                    pendingRenderCount,
                                    "Dewarping page $processedStep of $pendingRenderCount…"
                                )
                                yield()
                            }
                            val raw = withContext(Dispatchers.IO) {
                                ScanStorage.decodeSampledBitmap(p.sourcePath, activeMaxDim)
                            }
                            if (raw != null) {
                                val oriented = NativeScannerEngine.rotateBitmap(raw, p.rotation)
                                if (oriented !== raw) raw.recycle()
                                val outBmp = processPageBitmap(
                                    source = oriented,
                                    mesh = p.mesh,
                                    filter = p.filter,
                                    brightness = p.brightness,
                                    contrast = p.contrast,
                                    sharpness = p.sharpness,
                                    flatbedDewarp = p.flatbedDewarp,
                                    fineStraightenDeg = p.fineStraightenDeg,
                                    dewarpMode = p.dewarpMode
                                )
                                oriented.recycle()
                                val outPath = withContext(Dispatchers.IO) {
                                    ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                }
                                //eng Warm preview cache for first enhanced page so Studio renders Frame 1 with zero pop-in.
                                if (rendered.isEmpty()) {
                                    BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                }
                                outBmp.recycle()
                                rendered.add(p.copy(processedPath = outPath))
                            } else {
                                rendered.add(p)
                            }
                        } else {
                            rendered.add(p)
                        }
                    }

                    if (mergeIdCards && rendered.size == 2) {
                        idCardPendingMerge = false
                        editState.commitTransformation(
                            actionLabel = "Prepare ID Cards",
                            nextPages = rendered,
                            nextActiveIndex = 0
                        )
                        scannerStage = ScannerStage.ENHANCE
                        pendingIdMergePages = rendered[0] to rendered[1]
                        if (batchJobId >= 0L) {
                            batchController.finish(batchJobId, "Prepared ID Card pair", "Ready for merge")
                        }
                        return
                    }

                    idCardPendingMerge = false
                    editState.commitTransformation(
                        actionLabel = if (rendered.size > 1) "Apply Batch Crop" else "Apply Crop",
                        nextPages = rendered,
                        nextActiveIndex = if (rendered.size > 1) 0 else editState.activePageIndex.coerceIn(0, rendered.lastIndex)
                    )
                    scannerStage = ScannerStage.ENHANCE
                    rendered.firstOrNull()?.processedPath?.let { maybeSuggestSmartTitle(it) }
                    if (batchJobId >= 0L) {
                        batchController.finish(
                            batchJobId,
                            "Dewarped $pendingRenderCount pages",
                            "Ready in Filter Studio"
                        )
                    }
                } finally {
                    if (batchJobId >= 0L && batchController.activeJob?.id == batchJobId) {
                        batchController.cancelQuietly(batchJobId)
                    }
                }
            }

            // Replaces ONLY the single page being retaken without touching any other pages in the batch
            suspend fun replaceRetakenPage(
                pageIndex: Int,
                bmp: Bitmap,
                initialCorners: List<NormPoint> = emptyList()
            ) {
                val curSettings = appSettings
                processing = true
                try {
                    val srcPath = withContext(Dispatchers.IO) {
                        ScanStorage.saveBitmapFile(this@MainActivity, "src", bmp, 97)
                    }
                    BitmapPreviewCache.putDisplayBitmap(srcPath, 0, bmp)
                    val seededMesh = if (initialCorners.size == 4) {
                        EdgeMesh(corners = initialCorners)
                    } else {
                        EdgeMesh.default4Point()
                    }
                    val curPages = editState.pages
                    val existing = curPages.getOrNull(pageIndex)
                    val newPage = ScanPage(
                        sourcePath = srcPath,
                        processedPath = srcPath,
                        mesh = seededMesh,
                        filter = existing?.filter ?: curSettings.defaultFilter,
                        brightness = existing?.brightness ?: 0f,
                        contrast = existing?.contrast ?: 0f,
                        sharpness = existing?.sharpness ?: 26f,
                        flatbedDewarp = existing?.flatbedDewarp ?: curSettings.flatbedDewarp,
                        dewarpMode = existing?.dewarpMode ?: curSettings.dewarpMode,
                        rotation = 0
                    )
                    if (pageIndex in curPages.indices) {
                        val updated = curPages.mapIndexed { idx, p ->
                            if (idx == pageIndex) newPage else p
                        }
                        editState.commitTransformation(
                            actionLabel = "Retake Page ${pageIndex + 1}",
                            nextPages = updated,
                            nextActiveIndex = pageIndex
                        )
                    } else {
                        val updated = curPages + newPage
                        editState.commitTransformation(
                            actionLabel = "Retake Page",
                            nextPages = updated,
                            nextActiveIndex = updated.lastIndex
                        )
                    }
                    if (curSettings.autoDetectEdges) {
                        pendingAiScanPageId = newPage.id
                    }
                    retakingPageIndex = null
                    scannerStage = ScannerStage.CROP
                    showToast("Retook Page ${pageIndex + 1} · Adjust crop if needed")
                } finally {
                    processing = false
                }
            }

            // Ingests newly captured or imported bitmaps; when openCrop is true, enters single/batch Crop with clean 4 corners
            suspend fun ingestBitmaps(
                bitmaps: List<Bitmap>,
                titleHint: String?,
                openCrop: Boolean,
                folderHint: String? = null,
                isIdCardPair: Boolean = false,
                initialCorners: List<NormPoint> = emptyList(),
                skipReCropAndFilter: Boolean = false
            ) {
                if (bitmaps.isEmpty()) return
                val currentSettings = appSettings
                processing = true
                val batchJobId = if (bitmaps.size > 1) {
                    batchController.start(
                        title = if (openCrop) "Importing Pages" else "Preparing Scan Batch",
                        total = bitmaps.size,
                        subtitle = "Processing page 1 / ${bitmaps.size}…"
                    )
                } else -1L
                try {
                    val created = mutableListOf<ScanPage>()
                    for ((idx, bmp) in bitmaps.withIndex()) {
                        if (batchJobId >= 0L) {
                            batchController.update(
                                batchJobId,
                                idx + 1,
                                bitmaps.size,
                                "Processing page ${idx + 1} of ${bitmaps.size}…"
                            )
                            yield()
                        }
                        //eng Save raw capture as fast 97% JPEG (~90ms) instead of 2.5s 12MP PNG.
                        val srcPath = withContext(Dispatchers.IO) {
                            ScanStorage.saveBitmapFile(this@MainActivity, "src", bmp, 97)
                        }
                        if (openCrop) {
                            if (idx == 0) {
                                BitmapPreviewCache.putDisplayBitmap(srcPath, 0, bmp)
                            }
                            val seededMesh = if (idx == 0 && initialCorners.size == 4) {
                                EdgeMesh(corners = initialCorners)
                            } else {
                                EdgeMesh.default4Point()
                            }
                            created.add(
                                ScanPage(
                                    sourcePath = srcPath,
                                    processedPath = srcPath,
                                    mesh = seededMesh,
                                    filter = currentSettings.defaultFilter,
                                    sharpness = 26f,
                                    flatbedDewarp = currentSettings.flatbedDewarp,
                                    dewarpMode = currentSettings.dewarpMode
                                )
                            )
                        } else if (skipReCropAndFilter) {
                            //eng AI Document Scanner already cropped & cleaned shadows; avoid double-cropping/re-compressing.
                            val outPath = withContext(Dispatchers.IO) {
                                ScanStorage.saveBitmapFile(this@MainActivity, "out", bmp, 96)
                            }
                            if (idx == 0) {
                                BitmapPreviewCache.putDisplayBitmap(outPath, 0, bmp)
                            }
                            created.add(
                                ScanPage(
                                    sourcePath = srcPath,
                                    processedPath = outPath,
                                    mesh = EdgeMesh.fullFrame(),
                                    filter = FilterMode.ORIGINAL,
                                    sharpness = 0f,
                                    flatbedDewarp = false,
                                    dewarpMode = currentSettings.dewarpMode
                                )
                            )
                        } else {
                            val mesh = withContext(Dispatchers.Default) {
                                if (currentSettings.autoDetectEdges) {
                                    NativeScannerEngine.detect4CornersWithAi(bmp)
                                } else {
                                    EdgeMesh.default4Point()
                                }
                            }
                            val processedBmp = processPageBitmap(
                                source = bmp,
                                mesh = mesh,
                                filter = currentSettings.defaultFilter,
                                brightness = 0f,
                                contrast = 0f,
                                sharpness = 26f,
                                flatbedDewarp = currentSettings.flatbedDewarp,
                                dewarpMode = currentSettings.dewarpMode
                            )
                            val outPath = withContext(Dispatchers.IO) {
                                ScanStorage.saveBitmapFile(this@MainActivity, "out", processedBmp, 96)
                            }
                            if (idx == 0) {
                                BitmapPreviewCache.putDisplayBitmap(outPath, 0, processedBmp)
                            }
                            processedBmp.recycle()
                            created.add(
                                ScanPage(
                                    sourcePath = srcPath,
                                    processedPath = outPath,
                                    mesh = mesh,
                                    filter = currentSettings.defaultFilter,
                                    sharpness = 26f,
                                    flatbedDewarp = currentSettings.flatbedDewarp,
                                    dewarpMode = currentSettings.dewarpMode
                                )
                            )
                        }
                        if (!bmp.isRecycled) bmp.recycle()
                    }

                    if (editState.pages.isEmpty()) {
                        documentTitle = titleHint?.takeIf { it.isNotBlank() }
                            ?: currentSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                        documentFolder = folderHint ?: documentFolder.ifBlank { DocumentFolders.UNASSIGNED }
                        activeDocId = UUID.randomUUID().toString()
                        openedFromLibrary = false
                        idCardPendingMerge = isIdCardPair && created.size == 2
                        cornerAdjustedPageIds = emptySet()
                        editState.resetSession(created, 0)
                    } else {
                        if (folderHint != null) {
                            documentFolder = folderHint
                        }
                        val nextIdx = editState.pages.size
                        val label = if (created.size == 1) "Add Page" else "Add ${created.size} Pages"
                        idCardPendingMerge = false
                        editState.commitTransformation(label, editState.pages + created, nextIdx)
                    }
                    activeTab = AppTab.SCANNER
                    if (openCrop) {
                        pendingAiScanPageId = if (currentSettings.autoDetectEdges) created.first().id else null
                        scannerStage = ScannerStage.CROP
                    } else {
                        scannerStage = ScannerStage.ENHANCE
                    }
                    if (batchJobId >= 0L) {
                        batchController.finish(
                            batchJobId,
                            "Prepared ${created.size} pages",
                            if (openCrop) "Adjust edges or tap Skip" else "Ready in Filter Studio"
                        )
                    }
                } finally {
                    bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                    processing = false
                    if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                }
            }

            // Ingests already-saved disk JPEG paths from disk-backed Batch Camera capture (zero RAM spike!)
            suspend fun ingestSourcePaths(
                paths: List<String>,
                titleHint: String?,
                openCrop: Boolean = true,
                folderHint: String? = null
            ) {
                if (paths.isEmpty()) return
                val currentSettings = appSettings
                processing = true
                try {
                    val created = paths.map { srcPath ->
                        ScanPage(
                            sourcePath = srcPath,
                            processedPath = srcPath,
                            mesh = EdgeMesh.default4Point(),
                            filter = currentSettings.defaultFilter,
                            sharpness = 26f,
                            flatbedDewarp = currentSettings.flatbedDewarp,
                            dewarpMode = currentSettings.dewarpMode
                        )
                    }
                    if (editState.pages.isEmpty()) {
                        documentTitle = titleHint?.takeIf { it.isNotBlank() }
                            ?: currentSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                        documentFolder = folderHint ?: documentFolder.ifBlank { DocumentFolders.UNASSIGNED }
                        activeDocId = UUID.randomUUID().toString()
                        openedFromLibrary = false
                        idCardPendingMerge = false
                        cornerAdjustedPageIds = emptySet()
                        editState.resetSession(created, 0)
                    } else {
                        if (folderHint != null) {
                            documentFolder = folderHint
                        }
                        val nextIdx = editState.pages.size
                        val label = if (created.size == 1) "Add Page" else "Add ${created.size} Pages"
                        idCardPendingMerge = false
                        editState.commitTransformation(label, editState.pages + created, nextIdx)
                    }
                    activeTab = AppTab.SCANNER
                    if (openCrop) {
                        //eng Pre-warm first batch page in memory cache so Crop opens immediately without blank frame.
                        withContext(Dispatchers.IO) {
                            val firstSrc = created.first().sourcePath
                            if (BitmapPreviewCache.get(firstSrc, 0) == null) {
                                ScanStorage.decodeSampledBitmap(firstSrc, activeMaxDim)?.let { decoded ->
                                    BitmapPreviewCache.putDisplayBitmap(firstSrc, 0, decoded)
                                    decoded.recycle()
                                }
                            }
                        }
                        pendingAiScanPageId = if (currentSettings.autoDetectEdges) created.first().id else null
                        scannerStage = ScannerStage.CROP
                    } else {
                        finishCropQueueAndEnterEnhance(mergeIdCards = false)
                    }
                } finally {
                    processing = false
                }
            }

            data class DecodedUriBatch(
                val bitmaps: List<Bitmap>,
                val encryptedPdfCount: Int = 0,
                val failedCount: Int = 0
            )

            fun isPdfUri(uri: Uri): Boolean {
                val mime = runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty()
                if (mime.equals("application/pdf", ignoreCase = true) ||
                    mime.equals("application/x-pdf", ignoreCase = true)
                ) return true
                if (uri.toString().endsWith(".pdf", ignoreCase = true) ||
                    uri.path?.endsWith(".pdf", ignoreCase = true) == true
                ) return true
                val hasPdfName = runCatching {
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            cursor.getString(0).orEmpty().endsWith(".pdf", ignoreCase = true)
                        } else false
                    } ?: false
                }.getOrDefault(false)
                if (hasPdfName) return true
                return FolderImportUtils.hasPdfMagicHeader(this@MainActivity, uri)
            }

            /**
             * Decodes multiple image or PDF URIs with complete EXIF auto-rotation and high-fidelity downsampling.
             * Accurately distinguishes PDFs even when calling apps send generic 'application/octet-stream' MIME types.
             * Isolates exceptions per URI so a single corrupted or encrypted file reports status without crashing the batch.
             */
            suspend fun decodeUrisDetailed(uris: List<Uri>): DecodedUriBatch {
                val batchJobId = if (uris.size > 1) {
                    batchController.start(
                        title = "Reading Selected Files",
                        total = uris.size,
                        subtitle = "Decoding file 1 of ${uris.size}…"
                    )
                } else -1L
                return try {
                    withContext(Dispatchers.IO) {
                        val list = mutableListOf<Bitmap>()
                        var encryptedCount = 0
                        var failedCount = 0
                        try {
                            uris.forEachIndexed { idx, uri ->
                                if (batchJobId >= 0L) {
                                    batchController.update(
                                        batchJobId,
                                        idx + 1,
                                        uris.size,
                                        "Decoding file ${idx + 1} of ${uris.size}…"
                                    )
                                }
                                try {
                                    if (isPdfUri(uri)) {
                                        val rendered = PdfUtils.renderPdfUriToBitmaps(this@MainActivity, uri, maxPages = 24)
                                        if (rendered.isEmpty()) failedCount++ else list.addAll(rendered)
                                    } else {
                                        val bmp = PdfUtils.decodeUriWithExif(this@MainActivity, uri, activeMaxDim)
                                        if (bmp != null) list.add(bmp) else failedCount++
                                    }
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    throw ce
                                } catch (_: PdfEncryptedException) {
                                    encryptedCount++
                                } catch (_: Throwable) {
                                    failedCount++
                                }
                            }
                            DecodedUriBatch(list, encryptedCount, failedCount)
                        } catch (t: Throwable) {
                            list.forEach { if (!it.isRecycled) it.recycle() }
                            throw t
                        }
                    }
                } finally {
                    if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                }
            }

            suspend fun decodeUrisToBitmaps(uris: List<Uri>): List<Bitmap> = decodeUrisDetailed(uris).bitmaps

            fun saveDocAsync(saved: SavedDocument, clearDraft: Boolean = false) {
                scope.launch(Dispatchers.IO) {
                    val updated = ScanStorage.saveDocument(this@MainActivity, saved)
                    if (clearDraft) ScanStorage.saveDraft(this@MainActivity, null)
                    withContext(Dispatchers.Main) { libraryDocs = updated }
                }
            }

            fun trashDocsAsync(ids: List<String>) {
                if (ids.isEmpty()) return
                scope.launch(Dispatchers.IO) {
                    val trashed = ScanStorage.moveDocumentsToTrash(this@MainActivity, ids)
                    withContext(Dispatchers.Main) { libraryDocs = trashed }
                }
            }

            fun importLocalFilesFromManager(chosenFiles: List<File>) {
                val items = chosenFiles.filter { it.exists() && it.isFile }.map { file ->
                    val isPdf = file.extension.equals("pdf", ignoreCase = true)
                    ExternalImportFile(
                        sourceKey = FolderImportUtils.buildSourceKey(file.name, file.length(), file.lastModified()),
                        displayName = file.name,
                        mimeType = if (isPdf) "application/pdf" else "image/*",
                        sizeBytes = file.length(),
                        lastModified = file.lastModified(),
                        filePath = file.absolutePath
                    )
                }
                if (items.isNotEmpty()) {
                    pendingShareInItems = (pendingShareInItems + items).distinctBy { it.sourceKey }
                }
            }

            // Bulk imports external PDF/image files directly into Library preserving exact original filenames.
            // Supports both Direct Original Quality (lossless, no re-crop) and Re-Enhance (C++ dewarp + Printer Pro).
            suspend fun importExternalFilesIntoLibrary(
                items: List<ExternalImportFile>,
                targetGroup: String,
                createGroupIfMissing: Boolean,
                directOriginalMode: Boolean
            ): Int {
                if (items.isEmpty()) return 0
                folderImportBusy = true
                var importedDocsCount = 0
                var encryptedPdfCount = 0
                val newlyImportedKeys = mutableSetOf<String>()
                val finalGroup = targetGroup.trim().ifEmpty { DocumentFolders.UNASSIGNED }
                val batchJobId = if (items.size > 1) {
                    batchController.start(
                        title = if (directOriginalMode) "Importing Scans" else "Re-Enhancing Imports",
                        total = items.size,
                        subtitle = "Importing 1 / ${items.size}…"
                    )
                } else -1L

                try {
                    if (createGroupIfMissing && !finalGroup.equals("All", ignoreCase = true)) {
                        val existingGroups = DocumentFolders.allFilterGroups(appSettings.customFolders)
                        if (existingGroups.none { it.equals(finalGroup, ignoreCase = true) }) {
                            updateSettingsTransform { prev ->
                                if (prev.customFolders.any { it.equals(finalGroup, ignoreCase = true) }) prev
                                else prev.copy(customFolders = prev.customFolders + finalGroup)
                            }
                        }
                    }

                    val currentSettings = appSettings
                    for ((idx, item) in items.withIndex()) {
                        folderImportProgressText = "Importing ${idx + 1} / ${items.size}…"
                        if (batchJobId >= 0L) {
                            batchController.update(
                                batchJobId,
                                idx + 1,
                                items.size,
                                "${idx + 1} / ${items.size} · ${item.displayName}"
                            )
                            yield()
                        }
                        val bitmaps = withContext(Dispatchers.IO) {
                            try {
                                FolderImportUtils.decodeExternalItemToBitmaps(this@MainActivity, item)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: PdfEncryptedException) {
                                encryptedPdfCount++
                                emptyList()
                            } catch (_: Throwable) {
                                emptyList()
                            }
                        }
                        if (bitmaps.isEmpty()) continue

                        val docPages = mutableListOf<ScanPage>()
                        try {
                            for (bmp in bitmaps) {
                                if (directOriginalMode) {
                                    // Direct As-Is mode: zero re-cropping or double-filtering for already-scanned docs
                                    val savedPath = withContext(Dispatchers.IO) {
                                        ScanStorage.saveBitmapFile(this@MainActivity, "out", bmp, 96)
                                    }
                                    bmp.recycle()
                                    docPages.add(
                                        ScanPage(
                                            sourcePath = savedPath,
                                            processedPath = savedPath,
                                            mesh = EdgeMesh.fullFrame(),
                                            filter = FilterMode.ORIGINAL,
                                            sharpness = 0f,
                                            flatbedDewarp = false,
                                            dewarpMode = currentSettings.dewarpMode
                                        )
                                    )
                                } else {
                                    // Re-Enhance mode: runs full C++ edge detection + Band-Leveling Skew Fix + default filter
                                    val srcPath = withContext(Dispatchers.IO) {
                                        ScanStorage.saveBitmapFile(this@MainActivity, "src", bmp, 96)
                                    }
                                    val mesh = withContext(Dispatchers.Default) {
                                        if (currentSettings.autoDetectEdges) {
                                            NativeScannerEngine.detectEdgesWithAi(bmp)
                                        } else {
                                            EdgeMesh.fullFrame()
                                        }
                                    }
                                    val processedBmp = processPageBitmap(
                                        source = bmp,
                                        mesh = mesh,
                                        filter = currentSettings.defaultFilter,
                                        brightness = 0f,
                                        contrast = 0f,
                                        sharpness = 28f,
                                        flatbedDewarp = currentSettings.flatbedDewarp,
                                        dewarpMode = currentSettings.dewarpMode
                                    )
                                    val outPath = withContext(Dispatchers.IO) {
                                        ScanStorage.saveBitmapFile(this@MainActivity, "out", processedBmp, 96)
                                    }
                                    processedBmp.recycle()
                                    bmp.recycle()
                                    docPages.add(
                                        ScanPage(
                                            sourcePath = srcPath,
                                            processedPath = outPath,
                                            mesh = mesh,
                                            filter = currentSettings.defaultFilter,
                                            sharpness = 28f,
                                            flatbedDewarp = currentSettings.flatbedDewarp,
                                            dewarpMode = currentSettings.dewarpMode
                                        )
                                    )
                                }
                            }
                        } finally {
                            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                        }

                        if (docPages.isNotEmpty()) {
                            val docTitle = FolderImportUtils.cleanTitleFromFilename(
                                rawName = item.displayName,
                                fallback = currentSettings.defaultDocPrefix.ifBlank { "Imported Document" }
                            )
                            val savedDoc = SavedDocument(
                                id = UUID.randomUUID().toString(),
                                title = docTitle,
                                pages = docPages,
                                folder = finalGroup
                            )
                            libraryDocs = withContext(Dispatchers.IO) {
                                ScanStorage.saveDocument(this@MainActivity, savedDoc)
                            }
                            newlyImportedKeys.add(item.sourceKey)
                            importedDocsCount++
                        }
                    }

                    if (newlyImportedKeys.isNotEmpty()) {
                        updateSettingsTransform { prev ->
                            prev.copy(importedSourceKeys = prev.importedSourceKeys + newlyImportedKeys)
                        }
                    }
                    if (importedDocsCount == 0 && encryptedPdfCount > 0) {
                        showToast("Password-protected PDF cannot be imported directly", durationMs = 3200L)
                    } else if (batchJobId >= 0L) {
                        batchController.finish(
                            batchJobId,
                            "Imported $importedDocsCount document(s)",
                            "Added to $finalGroup"
                        )
                    }
                } finally {
                    folderImportBusy = false
                    folderImportProgressText = ""
                    if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                }
                return importedDocsCount
            }

            // SAF Folder Picker: lets the user permanently link any device folder with zero extra permissions
            val linkFolderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { treeUri: Uri? ->
                if (treeUri == null) return@rememberLauncherForActivityResult
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val uriStr = treeUri.toString()
                val displayName = FolderImportUtils.resolveTreeDisplayName(this, treeUri)
                if (appSettings.linkedFolders.none { it.treeUri == uriStr }) {
                    updateSettings(
                        appSettings.copy(
                            linkedFolders = appSettings.linkedFolders + LinkedImportFolder(
                                treeUri = uriStr,
                                displayName = displayName
                            )
                        )
                    )
                    folderHubRefreshNonce++
                    showToast("Pinned folder \"$displayName\"")
                } else {
                    showToast("\"$displayName\" is already pinned")
                }
            }

            // System All-Files access settings launcher (optional — used only when opting into Auto-Detect Folders)
            val allFilesAccessLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                hasAllFilesAccess = FolderImportUtils.hasAllFilesAccess(this)
                folderHubRefreshNonce++
                if (hasAllFilesAccess) {
                    showToast("Auto-Detect scan folders enabled")
                }
            }

            // Handle incoming Open-With / Share-In intents (images/PDFs from Gallery, WhatsApp, or File Managers)
            val sharedBatch = incomingSharedBatch.value
            LaunchedEffect(sharedBatch?.id) {
                val batch = sharedBatch ?: return@LaunchedEffect
                incomingSharedBatch.value = null
                // Launch in Activity/composition scope so clearing incomingSharedBatch never cancels IO staging
                scope.launch {
                    val staged = withContext(Dispatchers.IO) {
                        batch.uris.mapNotNull { uri ->
                            FolderImportUtils.stageIncomingUri(
                                context = this@MainActivity,
                                uri = uri,
                                mimeHint = batch.mimeHint
                            )
                        }
                    }
                    if (staged.isNotEmpty()) {
                        pendingShareInItems = (pendingShareInItems + staged).distinctBy { it.sourceKey }
                        val failedCount = batch.uris.size - staged.size
                        if (failedCount > 0) {
                            showToast("Could not read $failedCount shared file(s)", durationMs = 3000L)
                        }
                    } else {
                        showToast("Could not read shared file(s)", durationMs = 3200L)
                    }
                }
            }

            // Handle Android App Icon Long-Press Shortcuts (Quick Scan, ⭐ Important, Import Files)
            val shortcutAction = pendingShortcutAction.value
            LaunchedEffect(shortcutAction) {
                val action = shortcutAction ?: return@LaunchedEffect
                pendingShortcutAction.value = null
                when (action) {
                    AppConstants.ACTION_QUICK_SCAN -> {
                        startCameraInBatchMode = false
                        editState.resetSession(emptyList())
                        activeDocId = UUID.randomUUID().toString()
                        documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                        documentFolder = DocumentFolders.UNASSIGNED
                        documentImportant = false
                        documentExpiresAt = null
                        openedFromLibrary = false
                        activeTab = AppTab.SCANNER
                        scannerStage = ScannerStage.CAPTURE
                    }
                    AppConstants.ACTION_BATCH_SCAN -> {
                        startCameraInBatchMode = true
                        editState.resetSession(emptyList())
                        activeDocId = UUID.randomUUID().toString()
                        documentTitle = appSettings.defaultDocPrefix.ifBlank { "Batch Scan" }
                        documentFolder = DocumentFolders.UNASSIGNED
                        documentImportant = false
                        documentExpiresAt = null
                        openedFromLibrary = false
                        activeTab = AppTab.SCANNER
                        scannerStage = ScannerStage.CAPTURE
                    }
                    AppConstants.ACTION_OPEN_IMPORTANT -> {
                        activeTab = AppTab.LIBRARY
                        requestedLibraryTab = DocumentFolders.IMPORTANT
                    }
                    AppConstants.ACTION_QUICK_IMPORT -> {
                        activeTab = AppTab.LIBRARY
                        showImportEntryDialog = true
                    }
                }
            }

            // Selective Compressed Backup (.zip) exporter via Android Storage Access Framework
            // Only creates & streams the ZIP AFTER the user confirms the destination folder (zero duplicate cache copy!).
            val exportBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/zip")
            ) { destUri: Uri? ->
                if (destUri == null) return@rememberLauncherForActivityResult
                val chosenOptions = pendingBackupOptions
                val modeTag = if (chosenOptions.compressionMode == BackupCompressionMode.SMART_COMPACT) "Compact" else "Lossless"
                val transferId = "backup_local_${System.currentTimeMillis()}"
                transferController.enqueue(
                    id = transferId,
                    title = "Saving Local Backup ($modeTag)",
                    subtitle = "Packing & streaming to chosen folder…",
                    totalBytes = 0L,
                    canPauseResume = false
                ) { onProgress ->
                    backupBusy = true
                    try {
                        onProgress(-1f, 0L, "Compressing & saving backup ZIP…")
                        val result = withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(destUri)?.use { out ->
                                ScanStorage.exportBackupZip(this@MainActivity, out, appSettings, chosenOptions)
                            } ?: throw IllegalStateException("Unable to open backup destination")
                        }
                        showToast("$modeTag backup saved: ${result.documentCount} scans (${result.imageCount} images)")
                    } finally {
                        backupBusy = false
                    }
                }
                showToast("Saving backup locally — check notification panel or top-right ring")
            }

            // 1-Tap Local Full Restore (.zip) importer via Android Storage Access Framework
            val restoreBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { srcUri: Uri? ->
                if (srcUri == null) return@rememberLauncherForActivityResult
                val transferId = "restore_local_${System.currentTimeMillis()}"
                transferController.enqueue(
                    id = transferId,
                    title = "Restoring Local Backup",
                    subtitle = "Reading backup archive…",
                    totalBytes = 0L,
                    canPauseResume = false
                ) { onProgress ->
                    backupBusy = true
                    try {
                        onProgress(-1f, 0L, "Extracting scans & settings…")
                        val result = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(srcUri)?.use { input ->
                                ScanStorage.restoreBackupZip(this@MainActivity, input, appSettings)
                            } ?: throw IllegalStateException("Unable to read backup archive")
                        }
                        result.restoredSettings?.let { updateSettings(it) }
                        libraryDocs = withContext(Dispatchers.IO) { ScanStorage.loadLibrary(this@MainActivity) }
                        showToast("Restored ${result.documentCount} scans (${result.imageCount} images)")
                    } finally {
                        backupBusy = false
                    }
                }
                showToast("Restoring backup — check notification panel or top-right ring")
            }

            // Default Export Save Location picker via Android Storage Access Framework (persists across restarts)
            val pickCustomSaveFolderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { treeUri: Uri? ->
                if (treeUri == null) return@rememberLauncherForActivityResult
                runCatching {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    contentResolver.takePersistableUriPermission(treeUri, flags)
                }
                val label = PdfUtils.resolveTreeFolderLabel(this@MainActivity, treeUri)
                updateSettings(
                    appSettings.copy(
                        customSaveTreeUri = treeUri.toString(),
                        customSaveFolderLabel = label
                    )
                )
                showToast("Default Save Folder set to: $label", durationMs = 3600L)
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments()
            ) { uris: List<Uri> ->
                if (uris.isEmpty()) return@rememberLauncherForActivityResult
                scope.launch {
                    val firstTitle = if (uris.size == 1) {
                        withContext(Dispatchers.IO) {
                            val meta = FolderImportUtils.resolveUriImportFile(this@MainActivity, uris.first())
                            FolderImportUtils.cleanTitleFromFilename(meta.displayName, "")
                        }.takeIf { it.isNotBlank() }
                    } else null
                    val hasPdf = withContext(Dispatchers.IO) { uris.any { isPdfUri(it) } }
                    val decoded = decodeUrisDetailed(uris)
                    if (decoded.bitmaps.isNotEmpty()) {
                        ingestBitmaps(decoded.bitmaps, firstTitle, openCrop = !hasPdf)
                    } else if (decoded.encryptedPdfCount > 0) {
                        showToast("Password-protected PDF cannot be imported directly", durationMs = 3200L)
                    } else {
                        showToast("Could not decode the selected file(s)")
                    }
                }
            }

            // Optional Play Services ML Kit AI Document Scanner launcher (auto-capture + shadow removal)
            val aiScannerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
                val scanRes = GmsDocumentScanningResult.fromActivityResultIntent(result.data) ?: return@rememberLauncherForActivityResult
                val imageUris = scanRes.pages?.map { it.imageUri }.orEmpty()
                if (imageUris.isEmpty()) return@rememberLauncherForActivityResult
                scope.launch {
                    val bitmaps = decodeUrisToBitmaps(imageUris)
                    if (bitmaps.isNotEmpty()) {
                        val titleHint = if (bitmaps.size == 1) "AI Scan" else "AI Scan (${bitmaps.size} pages)"
                        //eng AI Document Scanner already cropped & enhanced; enter Studio directly with zero double-crop lag.
                        ingestBitmaps(
                            bitmaps = bitmaps,
                            titleHint = titleHint,
                            openCrop = false,
                            skipReCropAndFilter = true
                        )
                    } else {
                        showToast("Could not decode AI scanned pages")
                    }
                }
            }

            fun launchAiQuickScan() {
                val options = GmsDocumentScannerOptions.Builder()
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setGalleryImportAllowed(true)
                    .setPageLimit(20)
                    .build()
                GmsDocumentScanning.getClient(options)
                    .getStartScanIntent(this@MainActivity)
                    .addOnSuccessListener { intentSender ->
                        aiScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener {
                        showToast("AI Quick Scan is unavailable on this device")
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
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Share Scanned PDF"))
                }.onFailure {
                    shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.sharePdfFile", it)
                    showToast("No app available to share this PDF")
                }
            }

            fun shareDocxFile(docxFile: File) {
                val uri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    docxFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Share Word Document (.docx)"))
                }.onFailure {
                    shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.shareDocxFile", it)
                    showToast("No app available to share this document")
                }
            }

            fun shareZipFile(zipFile: File) {
                val uri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    zipFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Share Batch JPGs (.zip)"))
                }.onFailure {
                    shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.shareZipFile", it)
                    showToast("No app available to share this ZIP archive")
                }
            }

            // Converts scanned pages into live Exact-Original-Format Word View:
            // Uses dual-channel rendering (AI Ink-Preserving OCR render + Printer Pro Visual render)
            // so handwriting is maximally legible AND real ruled tables / official seals are preserved!
            fun openWordViewForPages(title: String, targetPages: List<ScanPage>) {
                if (targetPages.isEmpty()) return
                showWordViewDialog = true
                wordViewLoading = true
                wordViewProgress = "AI preparing ink & visual layout…"
                wordDocument = null
                scope.launch {
                    try {
                        val pageInputs = withContext(Dispatchers.Default) {
                            targetPages.mapNotNull { page ->
                                val raw = ScanStorage.decodeSampledBitmap(page.sourcePath, 2400)
                                if (raw != null) {
                                    val rotated = NativeScannerEngine.rotateBitmap(raw, page.rotation)
                                    val ocrBmp = NativeScannerEngine.renderForOcr(
                                        source = rotated,
                                        mesh = page.mesh,
                                        flatbedDewarp = page.flatbedDewarp,
                                        dewarpMode = page.dewarpMode,
                                        manualSkewDeg = page.fineStraightenDeg,
                                        maxOutputDim = 2400
                                    )
                                    val visualBmp = NativeScannerEngine.warpAndFilter(
                                        source = rotated,
                                        mesh = page.mesh,
                                        filter = FilterMode.PRINTER,
                                        brightness = page.brightness,
                                        contrast = page.contrast,
                                        sharpness = 26f,
                                        flatbedDewarp = page.flatbedDewarp,
                                        dewarpMode = page.dewarpMode,
                                        manualSkewDeg = page.fineStraightenDeg,
                                        maxOutputDim = 2000
                                    )
                                    if (rotated !== raw) rotated.recycle()
                                    raw.recycle()
                                    WordPageInput(ocrBitmap = ocrBmp, visualBitmap = visualBmp)
                                } else {
                                    val fallback = ScanStorage.decodeSampledBitmap(page.processedPath, 2400)
                                    fallback?.let { WordPageInput(ocrBitmap = it, visualBitmap = it) }
                                }
                            }
                        }
                        val doc = WordDocumentConverter.convertPageInputsToWordDocument(
                            title = title,
                            pages = pageInputs,
                            onProgress = { cur, total ->
                                wordViewProgress = "AI detecting layout, tables & seals ($cur/$total)…"
                            }
                        )
                        pageInputs.forEach { input ->
                            input.ocrBitmap.recycle()
                            if (input.visualBitmap !== input.ocrBitmap) {
                                input.visualBitmap.recycle()
                            }
                        }
                        wordDocument = doc
                    } catch (t: Throwable) {
                        shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.openWordViewForPages", t)
                        showToast("Could not convert scan to Word layout")
                        showWordViewDialog = false
                    } finally {
                        wordViewLoading = false
                        wordViewProgress = ""
                    }
                }
            }

            // Shares multiple separate PDF files together via ACTION_SEND_MULTIPLE
            fun sharePdfFiles(pdfFiles: List<File>) {
                if (pdfFiles.isEmpty()) return
                if (pdfFiles.size == 1) {
                    sharePdfFile(pdfFiles.first())
                    return
                }
                val uris = ArrayList<Uri>(pdfFiles.map { file ->
                    FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                })
                val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/pdf"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Share ${pdfFiles.size} Scanned PDFs"))
                }.onFailure {
                    shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.sharePdfFiles", it)
                    showToast("No app available to share these PDFs")
                }
            }

            fun shareImageFiles(imageFiles: List<File>) {
                if (imageFiles.isEmpty()) return
                val uris = ArrayList<Uri>(imageFiles.map { file ->
                    FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                })
                val shareIntent = if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uris.first())
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "image/jpeg"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Share Scanned Images"))
                }.onFailure {
                    shree.lumenscan.utils.CrashLogger.recordNonFatal("MainActivity.shareImageFiles", it)
                    showToast("No app available to share these images")
                }
            }

            fun exportDocToDriveWithOptions(
                docPages: List<ScanPage>,
                title: String,
                options: ExportOptions
            ) {
                val action: (String) -> Unit = { initialToken ->
                    scope.launch {
                        driveUploading = true
                        try {
                            val pdfFile = withContext(Dispatchers.IO) {
                                PdfUtils.exportPagesToPdfWithOptions(
                                    context = this@MainActivity,
                                    pages = docPages,
                                    title = title,
                                    options = options,
                                    pageSetup = appSettings.pageSetup
                                )
                            }
                            val displayName = "${title.trim().ifEmpty { AppConstants.folderName(this@MainActivity) }}.pdf"
                            val uploaded = try {
                                val folderId = GoogleDriveService.ensureLumenScanFolder(initialToken)
                                GoogleDriveService.uploadPdf(initialToken, pdfFile, displayName, folderId)
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                val refreshed = trySilentGoogleDriveRefresh(initialToken)
                                    ?: throw GoogleDriveService.AuthExpiredException()
                                val folderId = GoogleDriveService.ensureLumenScanFolder(refreshed)
                                GoogleDriveService.uploadPdf(refreshed, pdfFile, displayName, folderId)
                            }
                            val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                            val saved = SavedDocument(
                                id = activeDocId,
                                title = title.trim().ifEmpty { "Scanned Document" },
                                pages = docPages,
                                driveFileId = uploaded.id,
                                folder = documentFolder,
                                isImportant = existing?.isImportant ?: documentImportant,
                                expiresAt = existing?.expiresAt ?: documentExpiresAt,
                                ocrSearchText = existing?.ocrSearchText.orEmpty()
                            )
                            libraryDocs = withContext(Dispatchers.IO) {
                                val updatedDocs = ScanStorage.saveDocument(this@MainActivity, saved)
                                ScanStorage.saveDraft(this@MainActivity, null)
                                updatedDocs
                            }
                            showToast("Uploaded ${uploaded.name} (${PdfUtils.formatBytes(pdfFile.length())}) to Google Drive")
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: GoogleDriveService.AuthExpiredException) {
                            driveToken = null
                            showToast("Google Drive session expired. Please sign in again.")
                        } catch (e: Exception) {
                            showToast(e.message ?: "Google Drive upload failed")
                        } finally {
                            driveUploading = false
                        }
                    }
                }
                val currentToken = driveToken
                if (currentToken != null) action(currentToken) else promptDriveAuth(action)
            }

            fun exportDocToMegaWithOptions(
                docPages: List<ScanPage>,
                title: String,
                options: ExportOptions
            ) {
                val action: (MegaSession) -> Unit = { session ->
                    scope.launch {
                        driveUploading = true
                        try {
                            val pdfFile = withContext(Dispatchers.IO) {
                                PdfUtils.exportPagesToPdfWithOptions(
                                    context = this@MainActivity,
                                    pages = docPages,
                                    title = title,
                                    options = options,
                                    pageSetup = appSettings.pageSetup
                                )
                            }
                            val displayName = "${title.trim().ifEmpty { AppConstants.folderName(this@MainActivity) }}.pdf"
                            val uploaded = MegaCloudService.uploadPdf(
                                session = session,
                                file = pdfFile,
                                displayName = displayName
                            )
                            val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                            val saved = SavedDocument(
                                id = activeDocId,
                                title = title.trim().ifEmpty { "Scanned Document" },
                                pages = docPages,
                                driveFileId = existing?.driveFileId ?: "mega:${uploaded.id}",
                                folder = documentFolder,
                                isImportant = existing?.isImportant ?: documentImportant,
                                expiresAt = existing?.expiresAt ?: documentExpiresAt,
                                ocrSearchText = existing?.ocrSearchText.orEmpty()
                            )
                            libraryDocs = withContext(Dispatchers.IO) {
                                val updatedDocs = ScanStorage.saveDocument(this@MainActivity, saved)
                                ScanStorage.saveDraft(this@MainActivity, null)
                                updatedDocs
                            }
                            showToast("Uploaded ${uploaded.name} (${PdfUtils.formatBytes(pdfFile.length())}) to MEGA Cloud")
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: MegaCloudService.MegaSessionExpiredException) {
                            MegaCloudService.clearSavedSession(this@MainActivity)
                            megaSession = null
                            showToast("MEGA session expired. Please sign in again.")
                        } catch (e: Exception) {
                            showToast(e.message ?: "MEGA Cloud upload failed")
                        } finally {
                            driveUploading = false
                        }
                    }
                }
                val activeMega = megaSession
                if (activeMega != null) action(activeMega) else promptMegaAuth(action)
            }

            fun exportDocToDrive(
                docPages: List<ScanPage>,
                title: String,
                quality: PdfQuality,
                targetSize: TargetPdfSize = TargetPdfSize.NONE,
                watermark: String = ""
            ) {
                exportDocToDriveWithOptions(
                    docPages = docPages,
                    title = title,
                    options = ExportOptions(
                        qualityPercent = quality.jpegQuality,
                        targetMaxBytes = targetSize.maxBytes,
                        targetLabel = targetSize.label,
                        watermarkText = watermark
                    )
                )
            }

            // Sequentially uploads all unsynced active documents to the chosen connected cloud provider via Transfer Center.
            fun uploadPendingDocsToCloud(target: PendingCloudTarget) {
                if (uploadingPendingBatch) return
                val pending = activeLibraryDocs.filter { it.driveFileId.isNullOrBlank() && it.pages.isNotEmpty() }
                if (pending.isEmpty()) {
                    showToast("All documents are already synced")
                    return
                }
                val providerLabel = if (target == PendingCloudTarget.DRIVE) "Google Drive" else "MEGA Cloud"
                val transferId = "pending_sync_${target.name.lowercase()}"
                transferController.enqueue(
                    id = transferId,
                    title = "Syncing ${pending.size} Scan(s) → $providerLabel",
                    subtitle = "Preparing PDFs…",
                    totalBytes = pending.size.toLong(),
                    canPauseResume = true
                ) { onProgress ->
                    uploadingPendingBatch = true
                    driveUploading = true
                    var uploadedCount = 0
                    try {
                        val exportOptions = ExportOptions(
                            qualityPercent = appSettings.defaultQuality.jpegQuality,
                            watermarkText = appSettings.defaultWatermark
                        )
                        var currentDriveToken = driveToken
                        val currentMegaSession = megaSession
                        val driveFolderId = if (target == PendingCloudTarget.DRIVE && currentDriveToken != null) {
                            try {
                                GoogleDriveService.ensureLumenScanFolder(currentDriveToken)
                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                val refreshed = trySilentGoogleDriveRefresh(currentDriveToken)
                                    ?: throw GoogleDriveService.AuthExpiredException()
                                currentDriveToken = refreshed
                                GoogleDriveService.ensureLumenScanFolder(refreshed)
                            }
                        } else null

                        val remaining = activeLibraryDocs.filter { it.driveFileId.isNullOrBlank() && it.pages.isNotEmpty() }
                        val totalDocs = remaining.size.coerceAtLeast(1)
                        for ((idx, doc) in remaining.withIndex()) {
                            onProgress(idx.toFloat() / totalDocs, idx.toLong(), "${idx + 1}/$totalDocs · ${doc.title}")
                            val pdfFile = withContext(Dispatchers.IO) {
                                PdfUtils.exportPagesToPdfWithOptions(
                                    context = this@MainActivity,
                                    pages = doc.pages,
                                    title = doc.title,
                                    options = exportOptions,
                                    pageSetup = appSettings.pageSetup
                                )
                            }
                            val displayName = "${doc.title.trim().ifEmpty { AppConstants.folderName(this@MainActivity) }}.pdf"
                            val syncedId: String? = when (target) {
                                PendingCloudTarget.DRIVE -> {
                                    val tok = currentDriveToken ?: break
                                    val uploaded = try {
                                        GoogleDriveService.uploadPdf(tok, pdfFile, displayName, driveFolderId) { sent, tot ->
                                            val frac = ((idx + (sent.toFloat() / tot.coerceAtLeast(1L))) / totalDocs).coerceIn(0f, 1f)
                                            onProgress(frac, (idx + 1).toLong(), "${idx + 1}/$totalDocs · ${doc.title}")
                                        }
                                    } catch (_: GoogleDriveService.AuthExpiredException) {
                                        val refreshed = trySilentGoogleDriveRefresh(tok)
                                            ?: throw GoogleDriveService.AuthExpiredException()
                                        currentDriveToken = refreshed
                                        val fId = GoogleDriveService.ensureLumenScanFolder(refreshed)
                                        GoogleDriveService.uploadPdf(refreshed, pdfFile, displayName, fId)
                                    }
                                    uploaded.id
                                }
                                PendingCloudTarget.MEGA -> {
                                    val session = currentMegaSession ?: break
                                    val uploaded = MegaCloudService.uploadPdf(
                                        session = session,
                                        file = pdfFile,
                                        displayName = displayName
                                    ) { sent, tot ->
                                        val frac = ((idx + (sent.toFloat() / tot.coerceAtLeast(1L))) / totalDocs).coerceIn(0f, 1f)
                                        onProgress(frac, (idx + 1).toLong(), "${idx + 1}/$totalDocs · ${doc.title}")
                                    }
                                    "mega:${uploaded.id}"
                                }
                            }
                            if (!syncedId.isNullOrBlank()) {
                                uploadedCount++
                                val updatedList = ScanStorage.updateDocumentIfPresent(this@MainActivity, doc.id) { match ->
                                    match.copy(driveFileId = syncedId)
                                }
                                if (updatedList != null) {
                                    libraryDocs = updatedList
                                }
                            }
                        }
                        showToast("Uploaded $uploadedCount of ${remaining.size} pending scan(s) to $providerLabel")
                    } catch (_: GoogleDriveService.AuthExpiredException) {
                        driveToken = null
                        showToast("Google Drive session expired. Please sign in again.")
                        throw RuntimeException("Google Drive session expired")
                    } catch (_: MegaCloudService.MegaSessionExpiredException) {
                        MegaCloudService.clearSavedSession(this@MainActivity)
                        megaSession = null
                        showToast("MEGA session expired. Please sign in again.")
                        throw RuntimeException("MEGA session expired")
                    } finally {
                        uploadingPendingBatch = false
                        driveUploading = false
                    }
                }
                showToast("Uploading ${pending.size} scan(s) — tap top-right progress icon")
            }

            // Full-screen work stages maximize space during Crop, Filter Studio & Export
            val isFullScreenWork = activeTab == AppTab.SCANNER &&
                (scannerStage == ScannerStage.CROP ||
                    scannerStage == ScannerStage.ENHANCE ||
                    scannerStage == ScannerStage.EXPORT_HUB)

            // Shared completion flow: saves active scan cleanly to Library, clears pending scanner state, returns Home
            fun finishExportAndGoHome() {
                val snapshotPages = pages
                val snapshotDocId = activeDocId
                val snapshotTitle = documentTitle.trim().ifEmpty { "Scanned Document" }
                val snapshotFolder = documentFolder
                val snapshotImportant = documentImportant
                val snapshotExpiresAt = documentExpiresAt
                val existing = libraryDocs.firstOrNull { it.id == snapshotDocId }
                if (snapshotPages.isNotEmpty()) {
                    val saved = SavedDocument(
                        id = snapshotDocId,
                        title = snapshotTitle,
                        pages = snapshotPages,
                        folder = snapshotFolder,
                        isImportant = snapshotImportant,
                        expiresAt = snapshotExpiresAt,
                        driveFileId = existing?.driveFileId,
                        ocrSearchText = existing?.ocrSearchText.orEmpty()
                    )
                    saveDocAsync(saved, clearDraft = true)
                } else {
                    scope.launch(Dispatchers.IO) { ScanStorage.saveDraft(this@MainActivity, null) }
                }
                editState.resetSession(emptyList())
                cornerAdjustedPageIds = emptySet()
                idCardPendingMerge = false
                startCameraInBatchMode = false
                retakingPageIndex = null
                openedFromLibrary = false
                scannerStage = ScannerStage.HUB
                lastWorkStage = ScannerStage.HUB
                activeTab = AppTab.LIBRARY
                showToast("Saved & returned to Home", durationMs = 2600L)
            }

            fun handleStepBack() {
                when (activeTab) {
                    AppTab.SCANNER -> when (scannerStage) {
                        ScannerStage.EXPORT_HUB -> scannerStage = ScannerStage.ENHANCE
                        ScannerStage.ENHANCE -> {
                            if (openedFromLibrary) {
                                activeTab = AppTab.LIBRARY
                            } else if (pages.isNotEmpty()) {
                                scannerStage = ScannerStage.CROP
                            } else {
                                scannerStage = ScannerStage.HUB
                            }
                        }
                        ScannerStage.CROP -> {
                            if (pages.size > 1 && activePageIndex > 0) {
                                editState.selectPage(activePageIndex - 1)
                            } else if (openedFromLibrary) {
                                scannerStage = ScannerStage.ENHANCE
                            } else {
                                scannerStage = ScannerStage.CAPTURE
                            }
                        }
                        ScannerStage.CAPTURE -> {
                            if (retakingPageIndex != null) {
                                retakingPageIndex = null
                                scannerStage = retakeReturnStage
                            } else {
                                scannerStage = ScannerStage.HUB
                            }
                        }
                        ScannerStage.HUB -> activeTab = AppTab.LIBRARY
                    }
                    AppTab.DRIVE, AppTab.SETTINGS -> activeTab = AppTab.LIBRARY
                    AppTab.LIBRARY -> {}
                }
            }

            // Hardware / gesture Back button: on Export Hub (where Done is) behaves identically to clicking Done!
            BackHandler(enabled = activeTab != AppTab.LIBRARY) {
                if (activeTab == AppTab.SCANNER && scannerStage == ScannerStage.EXPORT_HUB) {
                    finishExportAndGoHome()
                } else {
                    handleStepBack()
                }
            }

            // Dynamic compact percentage-based chrome heights adapted to each phone's screen height
            val screenHeightDp = LocalConfiguration.current.screenHeightDp.coerceAtLeast(540)
            val dynamicTopBarHeight = (screenHeightDp * 0.048f).dp.coerceIn(40.dp, 46.dp)
            val dynamicLogoHeight = (screenHeightDp * 0.036f).dp.coerceIn(28.dp, 36.dp)
            val dynamicBottomBarHeight = (screenHeightDp * 0.058f).dp.coerceIn(48.dp, 54.dp)
            val dynamicNavIconSize = (dynamicBottomBarHeight * 0.37f).coerceIn(19.dp, 21.dp)

            val toastBottomOffset by animateDpAsState(
                targetValue = when {
                    activeTab == AppTab.SCANNER &&
                        scannerStage == ScannerStage.EXPORT_HUB -> dynamicBottomBarHeight + 92.dp
                    activeTab == AppTab.SCANNER &&
                        scannerStage != ScannerStage.CAPTURE &&
                        scannerStage != ScannerStage.HUB -> dynamicBottomBarHeight + 76.dp
                    else -> dynamicBottomBarHeight + 24.dp
                },
                animationSpec = tween(220),
                label = "toastBottomOffset"
            )

            LumenScanTheme(
                darkTheme = appSettings.darkTheme,
                glossStyle = appSettings.glossThemeStyle,
                gradientThemes = appSettings.gradientThemesEnabled,
                activeCustomThemeSlot = appSettings.activeCustomThemeSlot,
                customThemes = appSettings.customThemes
            ) {
                val glossPalette = LocalGlossPalette.current
                val navUnselectedColor = MaterialTheme.colorScheme.onSurfaceVariant

                if (integrityReport.isTampered) {
                    LumenGlossBackdrop(modifier = Modifier.fillMaxSize()) {
                        val repoSlug = remember(appSettings.updateRepoSlug) {
                            AppUpdateManager.resolveRepoSlug(this@MainActivity, appSettings)
                        }
                        TamperedBuildDummyScreen(
                            report = integrityReport,
                            darkTheme = appSettings.darkTheme,
                            hasRepoConfigured = repoSlug.contains('/'),
                            onOpenOfficialReleases = {
                                if (repoSlug.contains('/')) {
                                    runCatching {
                                        startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://github.com/$repoSlug/releases/latest")
                                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                        )
                                    }
                                }
                            },
                            onReportCloneToGitHub = {
                                val body = buildString {
                                    appendLine("Unofficial / Ad-Modified LumenScan APK detected:")
                                    appendLine("Package: $packageName")
                                    appendLine("Version: ${AppConstants.versionDisplay(this@MainActivity)}")
                                    appendLine("Live Cert SHA-256: ${integrityReport.liveCertSha256}")
                                    appendLine("Expected Cert SHA-256: ${integrityReport.expectedCertSha256}")
                                    appendLine("Reasons:")
                                    integrityReport.reasons.forEach { appendLine("- $it") }
                                }
                                CrashLogger.sendWebhookReportAsync(
                                    context = this@MainActivity,
                                    eventType = "user_tamper_report",
                                    title = "[Security] Unofficial / Tampered APK ($packageName)",
                                    details = body
                                )
                                CrashLogger.buildGitHubIssueIntent(
                                    context = this@MainActivity,
                                    settings = appSettings,
                                    title = "[Security] Unofficial / Ad-Modified APK ($packageName)",
                                    body = body,
                                    labels = "security,unofficial-build"
                                )?.let { intent -> runCatching { startActivity(intent) } }
                            }
                        )
                    }
                } else {
                LumenGlossBackdrop(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        topBar = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                glossPalette.chromeBgTop.copy(alpha = 0.90f),
                                                glossPalette.chromeBgBottom.copy(alpha = 0.45f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                                    .statusBarsPadding()
                                    .height(dynamicTopBarHeight)
                                    .padding(horizontal = 8.dp)
                            ) {
                                GlowingHintBulbButton(
                                    darkTheme = appSettings.darkTheme,
                                    onClick = { showNextDidYouKnowTip(resolveCurrentHintContext()) },
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 2.dp)
                                )

                                Box(modifier = Modifier.align(Alignment.Center)) {
                                    SrinivasAnimatedBrandLogo(
                                        darkTheme = appSettings.darkTheme,
                                        logoHeight = dynamicLogoHeight
                                    )
                                }

                                Row(
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TopBarTransferIndicator(
                                        controller = transferController,
                                        darkTheme = appSettings.darkTheme
                                    )
                                    if (activeTab == AppTab.LIBRARY) {
                                        GlowingExpiryBinAction(
                                            trashedCount = trashedLibraryDocs.size,
                                            hasExpiringToday = hasBinExpiringToday,
                                            onClick = { showExpiryBinSheet = true }
                                        )
                                    }
                                    IconButton(onClick = {
                                        updateSettings(appSettings.copy(darkTheme = !appSettings.darkTheme))
                                    }) {
                                        Icon(
                                            imageVector = if (appSettings.darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                            contentDescription = "Toggle theme",
                                            tint = glossPalette.accent
                                        )
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            // Theme-driven Floating Translucent Capsule Navigation Dock
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(dynamicBottomBarHeight)
                                        .floatingGlassDock(
                                            darkTheme = appSettings.darkTheme,
                                            cornerRadius = 28.dp,
                                            fillTop = glossPalette.chromeBgTop.copy(alpha = if (appSettings.darkTheme) 0.92f else 0.95f),
                                            fillBottom = glossPalette.chromeBgBottom.copy(alpha = if (appSettings.darkTheme) 0.96f else 0.91f),
                                            accentRim = glossPalette.accent,
                                            elevation = 12.dp
                                        )
                                        .padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceAround
                                ) {
                                    val navTabs = listOf(
                                        Triple("Library", Icons.Default.FolderOpen, activeTab == AppTab.LIBRARY) to {
                                            activeTab = AppTab.LIBRARY
                                        },
                                        Triple("Scanner", Icons.Default.DocumentScanner, activeTab == AppTab.SCANNER) to {
                                            scannerStage = ScannerStage.HUB
                                            activeTab = AppTab.SCANNER
                                        },
                                        Triple("Cloud", Icons.Default.Cloud, activeTab == AppTab.DRIVE) to {
                                            activeTab = AppTab.DRIVE
                                        },
                                        Triple("Settings", Icons.Default.Settings, activeTab == AppTab.SETTINGS) to {
                                            activeTab = AppTab.SETTINGS
                                        }
                                    )
                                    val haptics = LocalHapticFeedback.current
                                    navTabs.forEach { (tabInfo, onTabClick) ->
                                        val (label, icon, selected) = tabInfo
                                        val tint by animateColorAsState(
                                            targetValue = if (selected) {
                                                if (appSettings.darkTheme) glossPalette.accent else glossPalette.accentDeep
                                            } else navUnselectedColor,
                                            animationSpec = tween(durationMillis = 190),
                                            label = "navTint_$label"
                                        )
                                        val pillColor by animateColorAsState(
                                            targetValue = if (selected) glossPalette.navPillFill else Color.Transparent,
                                            animationSpec = tween(durationMillis = 200),
                                            label = "navPill_$label"
                                        )
                                        val iconScale by animateFloatAsState(
                                            targetValue = if (selected) 1.08f else 0.95f,
                                            animationSpec = LumenMotionSpecs.pillPopSpring,
                                            label = "navIconScale_$label"
                                        )
                                        val pillPadH by animateDpAsState(
                                            targetValue = if (selected) 16.dp else 10.dp,
                                            animationSpec = spring(
                                                dampingRatio = 0.82f,
                                                stiffness = 400f
                                            ),
                                            label = "navPillPad_$label"
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CircleShape)
                                                .clickable {
                                                    if (!selected) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    onTabClick()
                                                }
                                                .padding(vertical = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(pillColor)
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(
                                                                width = 0.75.dp,
                                                                color = glossPalette.navPillBorder.copy(alpha = 0.45f),
                                                                shape = CircleShape
                                                            )
                                                        } else Modifier
                                                    )
                                                    .padding(horizontal = pillPadH, vertical = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    tint = tint,
                                                    modifier = Modifier
                                                        .size(dynamicNavIconSize)
                                                        .graphicsLayer {
                                                            scaleX = iconScale
                                                            scaleY = iconScale
                                                        }
                                                )
                                            }
                                            Text(
                                                text = label,
                                                color = tint,
                                                fontSize = 10.sp,
                                                lineHeight = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                    SharedTransitionLayout(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Direction-aware Shared Element & Motion choreography between Library, Tabs, and Document Views
                        AnimatedContent(
                            targetState = activeTab to scannerStage,
                            transitionSpec = {
                                val (fromTab, fromStage) = initialState
                                val (toTab, toStage) = targetState
                                val openingEditorFromLibrary = fromTab == AppTab.LIBRARY &&
                                    toTab == AppTab.SCANNER &&
                                    (toStage == ScannerStage.ENHANCE || toStage == ScannerStage.EXPORT_HUB)
                                val returningToLibraryFromEditor = fromTab == AppTab.SCANNER &&
                                    toTab == AppTab.LIBRARY &&
                                    (fromStage == ScannerStage.ENHANCE || fromStage == ScannerStage.EXPORT_HUB)

                                when {
                                    openingEditorFromLibrary -> LumenMotionSpecs.editorReveal(opening = true)
                                    returningToLibraryFromEditor -> LumenMotionSpecs.editorReveal(opening = false)
                                    fromTab == AppTab.SCANNER && toTab == AppTab.SCANNER -> {
                                        if (fromStage == ScannerStage.CAPTURE || toStage == ScannerStage.CAPTURE) {
                                            //eng Use natural optical dissolve for camera enter/exit so live viewfinder glides cleanly.
                                            LumenMotionSpecs.cameraDissolveTransition(
                                                enteringCamera = toStage == ScannerStage.CAPTURE
                                            )
                                        } else {
                                            LumenMotionSpecs.stageTransition(forward = toStage.ordinal >= fromStage.ordinal)
                                        }
                                    }
                                    else -> {
                                        LumenMotionSpecs.tabTransition(forward = toTab.ordinal >= fromTab.ordinal)
                                    }
                                }
                            },
                            label = "screenStageTransition"
                        ) { (tabState, stageState) ->
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                LocalAnimatedVisibilityScope provides this@AnimatedContent
                            ) {
                            when (tabState) {
                                AppTab.SCANNER -> {
                                    when (stageState) {
                                        ScannerStage.HUB -> {
                                            val stageLabel = when (lastWorkStage) {
                                                ScannerStage.CROP -> "Adjust Crop"
                                                ScannerStage.ENHANCE -> "Filter Studio"
                                                ScannerStage.EXPORT_HUB -> "Export Ready"
                                                else -> "In Progress"
                                            }
                                            ScannerHubScreen(
                                                inProgressPages = pages,
                                                inProgressTitle = documentTitle,
                                                inProgressStageLabel = stageLabel,
                                                selectedResolutionId = appSettings.captureResolutionId,
                                                darkTheme = appSettings.darkTheme,
                                                onResumeInProgress = {
                                                    if (pages.isNotEmpty()) {
                                                        scannerStage = when (lastWorkStage) {
                                                            ScannerStage.CROP,
                                                            ScannerStage.ENHANCE,
                                                            ScannerStage.EXPORT_HUB -> lastWorkStage
                                                            else -> ScannerStage.ENHANCE
                                                        }
                                                    } else {
                                                        scannerStage = ScannerStage.CAPTURE
                                                    }
                                                },
                                                onDiscardInProgress = {
                                                    editState.resetSession(emptyList())
                                                    activeDocId = UUID.randomUUID().toString()
                                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                                    documentFolder = DocumentFolders.UNASSIGNED
                                                    documentImportant = false
                                                    documentExpiresAt = null
                                                    openedFromLibrary = false
                                                    scope.launch(Dispatchers.IO) {
                                                        ScanStorage.saveDraft(this@MainActivity, null)
                                                    }
                                                    showToast("Discarded in-progress scan")
                                                },
                                                onStartFreshScan = { saveDraftFirst ->
                                                    if (saveDraftFirst && pages.isNotEmpty()) {
                                                        val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                                                        val saved = SavedDocument(
                                                            id = activeDocId,
                                                            title = documentTitle.trim().ifEmpty { "Scanned Document" },
                                                            pages = pages,
                                                            folder = documentFolder,
                                                            isImportant = documentImportant,
                                                            expiresAt = documentExpiresAt,
                                                            driveFileId = existing?.driveFileId,
                                                            ocrSearchText = existing?.ocrSearchText.orEmpty()
                                                        )
                                                        saveDocAsync(saved, clearDraft = true)
                                                        showToast("Saved \"${saved.title}\" to Library")
                                                    } else {
                                                        scope.launch(Dispatchers.IO) {
                                                            ScanStorage.saveDraft(this@MainActivity, null)
                                                        }
                                                    }
                                                    editState.resetSession(emptyList())
                                                    activeDocId = UUID.randomUUID().toString()
                                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                                    documentFolder = DocumentFolders.UNASSIGNED
                                                    documentImportant = false
                                                    documentExpiresAt = null
                                                    openedFromLibrary = false
                                                    scannerStage = ScannerStage.CAPTURE
                                                },
                                                onImportFiles = {
                                                    importTargetGroup = DocumentFolders.UNASSIGNED
                                                    showImportEntryDialog = true
                                                }
                                            )
                                        }

                                        ScannerStage.CAPTURE -> ScannerScreen(
                                        darkTheme = appSettings.darkTheme,
                                        selectedResolutionId = appSettings.captureResolutionId,
                                        initialBatchMode = startCameraInBatchMode,
                                        onSelectResolution = { resId ->
                                            updateSettings(appSettings.copy(captureResolutionId = resId))
                                        },
                                        onDocumentCaptured = { bmp, detectedCorners ->
                                            startCameraInBatchMode = false
                                            val retakeIdx = retakingPageIndex
                                            if (retakeIdx != null) {
                                                scope.launch { replaceRetakenPage(retakeIdx, bmp, detectedCorners) }
                                            } else {
                                                scope.launch {
                                                    ingestBitmaps(
                                                        bitmaps = listOf(bmp),
                                                        titleHint = null,
                                                        openCrop = true,
                                                        initialCorners = detectedCorners
                                                    )
                                                }
                                            }
                                        },
                                        onBatchCapturedPaths = { queuedPaths ->
                                            startCameraInBatchMode = false
                                            val retakeIdx = retakingPageIndex
                                            if (retakeIdx != null && queuedPaths.isNotEmpty()) {
                                                scope.launch {
                                                    val bmp = withContext(Dispatchers.IO) {
                                                        ScanStorage.decodeSampledBitmap(queuedPaths.first(), activeMaxDim)
                                                    }
                                                    if (bmp != null) {
                                                        replaceRetakenPage(retakeIdx, bmp)
                                                        bmp.recycle()
                                                    } else {
                                                        retakingPageIndex = null
                                                        scannerStage = retakeReturnStage
                                                    }
                                                }
                                            } else {
                                                scope.launch {
                                                    ingestSourcePaths(
                                                        paths = queuedPaths,
                                                        titleHint = if (queuedPaths.size == 1) null else "Batch Scan (${queuedPaths.size} pages)",
                                                        openCrop = true
                                                    )
                                                }
                                            }
                                        },
                                        onIdCardCaptured = { frontBmp, backBmp ->
                                            startCameraInBatchMode = false
                                            scope.launch {
                                                ingestBitmaps(
                                                    bitmaps = listOf(frontBmp, backBmp),
                                                    titleHint = "ID Card (Front & Back)",
                                                    openCrop = true,
                                                    isIdCardPair = true
                                                )
                                            }
                                        },
                                        onBookSpreadCaptured = { splitPages ->
                                            startCameraInBatchMode = false
                                            scope.launch {
                                                ingestBitmaps(
                                                    bitmaps = splitPages,
                                                    titleHint = "Book Scan (${splitPages.size} pages)",
                                                    openCrop = false
                                                )
                                            }
                                        },
                                        onImportGalleryClick = {
                                            filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                        },
                                        onLaunchAiQuickScan = { launchAiQuickScan() },
                                        onCaptureError = { errMsg -> showToast(errMsg) },
                                        onCloseClick = {
                                            startCameraInBatchMode = false
                                            scannerStage = ScannerStage.HUB
                                        }
                                    )

                                    ScannerStage.CROP -> {
                                        val page = pages.getOrNull(activePageIndex)
                                        // Hold last valid bitmap across page switches/rotations so Crop never flashes blank mint.
                                        var loadedCropBmp by remember {
                                            mutableStateOf(
                                                page?.let { BitmapPreviewCache.get(it.sourcePath, it.rotation) }
                                            )
                                        }
                                        LaunchedEffect(page?.sourcePath, page?.rotation, activeMaxDim) {
                                            val targetPage = page ?: return@LaunchedEffect
                                            val cached = BitmapPreviewCache.get(targetPage.sourcePath, targetPage.rotation)
                                            if (cached != null) {
                                                loadedCropBmp = cached
                                                return@LaunchedEffect
                                            }
                                            val decoded = withContext(Dispatchers.IO) {
                                                ScanStorage.decodeSampledBitmap(targetPage.sourcePath, activeMaxDim)?.let { b ->
                                                    val rot = NativeScannerEngine.rotateBitmap(b, targetPage.rotation)
                                                    if (rot !== b) b.recycle()
                                                    BitmapPreviewCache.putDisplayBitmap(targetPage.sourcePath, targetPage.rotation, rot)
                                                    rot
                                                }
                                            }
                                            if (decoded != null) {
                                                loadedCropBmp = decoded
                                            }
                                        }
                                        val srcBmp = loadedCropBmp
                                        if (page != null && srcBmp != null) {
                                            // Only auto-runs AI 4-corner detection when Settings -> Auto AI Edge Detection is ON
                                            LaunchedEffect(page.id, pendingAiScanPageId, srcBmp) {
                                                if (pendingAiScanPageId == page.id) {
                                                    pendingAiScanPageId = null
                                                    scanningCropEdges = true
                                                    try {
                                                        //eng Run fast edge detection without artificial 580ms stall so Crop feels immediate.
                                                        val detected = withContext(Dispatchers.Default) {
                                                            NativeScannerEngine.detect4CornersWithAi(srcBmp)
                                                        }
                                                        cornerAdjustedPageIds = cornerAdjustedPageIds + page.id
                                                        editState.updateLivePages(
                                                            editState.pages.map { p ->
                                                                if (p.id == page.id) p.copy(mesh = detected) else p
                                                            }
                                                        )
                                                    } finally {
                                                        scanningCropEdges = false
                                                    }
                                                }
                                            }

                                            fun rotateCropPageInstant(deltaDeg: Int) {
                                                val targetPage = page
                                                val nextRot = (targetPage.rotation + deltaDeg + 360) % 360
                                                val nextMesh = if (deltaDeg > 0) {
                                                    targetPage.mesh.rotatedClockwise90()
                                                } else {
                                                    targetPage.mesh.rotatedCounterClockwise90()
                                                }
                                                scope.launch {
                                                    val rotatedCache = BitmapPreviewCache.get(targetPage.sourcePath, nextRot)
                                                        ?: withContext(Dispatchers.Default) {
                                                            val base = BitmapPreviewCache.get(targetPage.sourcePath, targetPage.rotation) ?: srcBmp
                                                            val r = NativeScannerEngine.rotateBitmap(base, deltaDeg)
                                                            BitmapPreviewCache.putDisplayBitmap(targetPage.sourcePath, nextRot, r)
                                                            r
                                                        }
                                                    loadedCropBmp = rotatedCache
                                                    editState.commitTransformation(
                                                        actionLabel = if (deltaDeg > 0) "Rotate 90° Right" else "Rotate 90° Left",
                                                        nextPages = editState.pages.map { p ->
                                                            if (p.id == targetPage.id) p.copy(rotation = nextRot, mesh = nextMesh) else p
                                                        }
                                                    )
                                                }
                                            }

                                            CropMeshCanvas(
                                                sourceBitmap = srcBmp,
                                                mesh = page.mesh,
                                                darkTheme = appSettings.darkTheme,
                                                magnetEnabled = appSettings.magnetSnapEnabled,
                                                applying = processing && batchController.activeJob == null,
                                                scanningEdges = scanningCropEdges,
                                                canUndo = editState.canUndo,
                                                canRedo = editState.canRedo,
                                                pageIndex = activePageIndex,
                                                totalPages = pages.size,
                                                isIdCardPair = idCardPendingMerge && pages.size == 2,
                                                cornersReadyForCurveAi = page.id in cornerAdjustedPageIds,
                                                onCornerManuallyAdjusted = {
                                                    cornerAdjustedPageIds = cornerAdjustedPageIds + page.id
                                                },
                                                onSelectPage = { targetIdx ->
                                                    if (targetIdx in editState.pages.indices) {
                                                        editState.selectPage(targetIdx)
                                                    }
                                                },
                                                onSkipAll = {
                                                    scope.launch {
                                                        processing = true
                                                        try {
                                                            finishCropQueueAndEnterEnhance(idCardPendingMerge)
                                                        } finally {
                                                            processing = false
                                                        }
                                                    }
                                                },
                                                onDeleteCurrentPage = {
                                                    val curIdx = editState.activePageIndex
                                                    val next = editState.pages.filterIndexed { i, _ -> i != curIdx }
                                                    if (next.isEmpty()) {
                                                        idCardPendingMerge = false
                                                        editState.resetSession(emptyList())
                                                        scannerStage = ScannerStage.CAPTURE
                                                        showToast("Deleted shot")
                                                    } else {
                                                        if (next.size < 2) idCardPendingMerge = false
                                                        val nextIdx = curIdx.coerceAtMost(next.lastIndex)
                                                        editState.commitTransformation("Delete Page", next, nextIdx)
                                                        showToast("Deleted page ${curIdx + 1} (${next.size} left)")
                                                    }
                                                },
                                                onRetakeCurrentPage = {
                                                    retakingPageIndex = editState.activePageIndex
                                                    retakeReturnStage = ScannerStage.CROP
                                                    scannerStage = ScannerStage.CAPTURE
                                                    showToast("Retake Page ${editState.activePageIndex + 1} · Capture a fresh shot")
                                                },
                                                onBack = { handleStepBack() },
                                                onRecordCheckpoint = { actionLabel ->
                                                    editState.recordCheckpoint(actionLabel)
                                                },
                                                onUndo = { performEditUndo() },
                                                onRedo = { performEditRedo() },
                                                onMagnetToggle = { enabled ->
                                                    updateSettings(appSettings.copy(magnetSnapEnabled = enabled))
                                                },
                                                onMeshChange = { newMesh ->
                                                    val curIdx = editState.activePageIndex
                                                    editState.updateLivePages(
                                                        editState.pages.mapIndexed { idx, p ->
                                                            if (idx == curIdx) p.copy(mesh = newMesh) else p
                                                        }
                                                    )
                                                },
                                                onAutoDetect = {
                                                    // Step 1 AI: detect clean 4 corners first
                                                    scope.launch {
                                                        scanningCropEdges = true
                                                        try {
                                                            val detected = withContext(Dispatchers.Default) {
                                                                NativeScannerEngine.detect4CornersWithAi(srcBmp)
                                                            }
                                                            cornerAdjustedPageIds = cornerAdjustedPageIds + page.id
                                                            editState.commitTransformation(
                                                                actionLabel = "AI 4-Corner Detect",
                                                                nextPages = editState.pages.map { p ->
                                                                    if (p.id == page.id) p.copy(mesh = detected) else p
                                                                }
                                                            )
                                                            showToast("4 corners set · tap AI+ to trace edge curves")
                                                        } finally {
                                                            scanningCropEdges = false
                                                        }
                                                    }
                                                },
                                                onAutoDetectCurvesOnly = {
                                                    // Step 2 AI: LOCK all 4 corners 100% and trace intermediate edge curves only!
                                                    scope.launch {
                                                        scanningCropEdges = true
                                                        try {
                                                            val traced = withContext(Dispatchers.Default) {
                                                                NativeScannerEngine.traceEdgeCurvesKeepingCorners(srcBmp, page.mesh)
                                                            }
                                                            cornerAdjustedPageIds = cornerAdjustedPageIds + page.id
                                                            editState.commitTransformation(
                                                                actionLabel = "AI Fit Curves (Corners Locked)",
                                                                nextPages = editState.pages.map { p ->
                                                                    if (p.id == page.id) p.copy(mesh = traced) else p
                                                                }
                                                            )
                                                            if (traced.totalPointCount <= 4) {
                                                                showToast("Edges look straight · kept clean 4-Pt crop")
                                                            } else {
                                                                showToast("Edge curves fitted · 4 corners locked")
                                                            }
                                                        } finally {
                                                            scanningCropEdges = false
                                                        }
                                                    }
                                                },
                                                onAiRedetectCorners = {
                                                    scope.launch {
                                                        scanningCropEdges = true
                                                        try {
                                                            val detected = withContext(Dispatchers.Default) {
                                                                NativeScannerEngine.detect4CornersWithAi(srcBmp)
                                                            }
                                                            cornerAdjustedPageIds = cornerAdjustedPageIds + page.id
                                                            editState.commitTransformation(
                                                                actionLabel = "AI Re-detect 4 Corners",
                                                                nextPages = editState.pages.map { p ->
                                                                    if (p.id == page.id) p.copy(mesh = detected) else p
                                                                }
                                                            )
                                                        } finally {
                                                            scanningCropEdges = false
                                                        }
                                                    }
                                                },
                                                onRotateLeft = { rotateCropPageInstant(-90) },
                                                onRotateRight = { rotateCropPageInstant(90) },
                                                onApply = {
                                                    scope.launch {
                                                        processing = true
                                                        try {
                                                            //eng Preserve full activeMaxDim detail if Crop preview is display-capped in BitmapPreviewCache.
                                                            val needFullRes = kotlin.math.max(srcBmp.width, srcBmp.height) < minOf(activeMaxDim, 2400)
                                                            val fullSource = if (needFullRes) {
                                                                withContext(Dispatchers.IO) {
                                                                    ScanStorage.decodeSampledBitmap(page.sourcePath, activeMaxDim)?.let { raw ->
                                                                        val rot = NativeScannerEngine.rotateBitmap(raw, page.rotation)
                                                                        if (rot !== raw) raw.recycle()
                                                                        rot
                                                                    }
                                                                }
                                                            } else null
                                                            val outBmp = processPageBitmap(
                                                                source = fullSource ?: srcBmp,
                                                                mesh = page.mesh,
                                                                filter = page.filter,
                                                                brightness = page.brightness,
                                                                contrast = page.contrast,
                                                                sharpness = page.sharpness,
                                                                flatbedDewarp = page.flatbedDewarp,
                                                                fineStraightenDeg = page.fineStraightenDeg,
                                                                dewarpMode = page.dewarpMode
                                                            )
                                                            if (fullSource != null && fullSource !== srcBmp && !fullSource.isRecycled) {
                                                                fullSource.recycle()
                                                            }
                                                            val outPath = withContext(Dispatchers.IO) {
                                                                ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                            }
                                                            //eng Cache enhanced bitmap right before Studio transition so FilterStudioScreen draws Frame 1 immediately.
                                                            BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                                            outBmp.recycle()
                                                            val curIdx = editState.activePageIndex
                                                            val updatedPages = editState.pages.mapIndexed { idx, p ->
                                                                if (idx == curIdx) p.copy(processedPath = outPath) else p
                                                            }
                                                            if (curIdx < updatedPages.lastIndex) {
                                                                // Pre-warm next page into BitmapPreviewCache before switching so Crop advances smoothly.
                                                                val nextIdx = curIdx + 1
                                                                val nextPage = updatedPages[nextIdx]
                                                                val prewarmed = BitmapPreviewCache.get(nextPage.sourcePath, nextPage.rotation)
                                                                    ?: withContext(Dispatchers.IO) {
                                                                        ScanStorage.decodeSampledBitmap(nextPage.sourcePath, activeMaxDim)?.let { rawNext ->
                                                                            val rotNext = NativeScannerEngine.rotateBitmap(rawNext, nextPage.rotation)
                                                                            if (rotNext !== rawNext) rawNext.recycle()
                                                                            BitmapPreviewCache.putDisplayBitmap(nextPage.sourcePath, nextPage.rotation, rotNext)
                                                                            rotNext
                                                                        }
                                                                    }
                                                                if (prewarmed != null) loadedCropBmp = prewarmed
                                                                editState.commitTransformation(
                                                                    actionLabel = "Crop Page ${curIdx + 1}",
                                                                    nextPages = updatedPages,
                                                                    nextActiveIndex = nextIdx
                                                                )
                                                                if (appSettings.autoDetectEdges && nextPage.id !in cornerAdjustedPageIds) {
                                                                    pendingAiScanPageId = nextPage.id
                                                                }
                                                            } else {
                                                                editState.commitTransformation(
                                                                    actionLabel = "Apply Crop",
                                                                    nextPages = updatedPages
                                                                )
                                                                finishCropQueueAndEnterEnhance(idCardPendingMerge)
                                                            }
                                                        } finally {
                                                            processing = false
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    ScannerStage.ENHANCE -> {
                                        fun rotateEnhancePage(idx: Int, deltaDeg: Int) {
                                            val target = editState.pages.getOrNull(idx) ?: return
                                            scope.launch {
                                                processing = true
                                                try {
                                                    val nextRot = (target.rotation + deltaDeg + 360) % 360
                                                    val nextMesh = if (deltaDeg > 0) {
                                                        target.mesh.rotatedClockwise90()
                                                    } else {
                                                        target.mesh.rotatedCounterClockwise90()
                                                    }
                                                    val raw = withContext(Dispatchers.IO) {
                                                        ScanStorage.decodeSampledBitmap(target.sourcePath, activeMaxDim)
                                                    } ?: return@launch
                                                    val rotated = NativeScannerEngine.rotateBitmap(raw, nextRot)
                                                    val outBmp = processPageBitmap(
                                                        source = rotated,
                                                        mesh = nextMesh,
                                                        filter = target.filter,
                                                        brightness = target.brightness,
                                                        contrast = target.contrast,
                                                        sharpness = target.sharpness,
                                                        flatbedDewarp = target.flatbedDewarp,
                                                        fineStraightenDeg = target.fineStraightenDeg,
                                                        dewarpMode = target.dewarpMode
                                                    )
                                                    val outPath = withContext(Dispatchers.IO) {
                                                        ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                    }
                                                    //eng Keep rotated preview hot in cache so Studio updates without blank flash.
                                                    BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                                    outBmp.recycle()
                                                    if (rotated !== raw) rotated.recycle()
                                                    raw.recycle()
                                                    editState.commitTransformation(
                                                        actionLabel = if (deltaDeg > 0) "Rotate 90° Right" else "Rotate 90° Left",
                                                        nextPages = editState.pages.mapIndexed { i, p ->
                                                            if (i == idx) {
                                                                p.copy(rotation = nextRot, mesh = nextMesh, processedPath = outPath)
                                                            } else p
                                                        }
                                                    )
                                                } finally {
                                                    processing = false
                                                }
                                            }
                                        }

                                        FilterStudioScreen(
                                        pages = pages,
                                        activeIndex = activePageIndex,
                                        documentId = activeDocId,
                                        documentTitle = documentTitle,
                                        isImportant = documentImportant,
                                        expiresAt = documentExpiresAt,
                                        darkTheme = appSettings.darkTheme,
                                        processingFilter = processing,
                                        hasActiveBatchOverlay = batchController.activeJob != null,
                                        isBatchMinimized = batchController.isMinimizedBubbleVisible || batchController.completionNotice != null,
                                        enableSharedTransition = openedFromLibrary,
                                        canUndo = editState.canUndo,
                                        canRedo = editState.canRedo,
                                        onUndo = { performEditUndo() },
                                        onRedo = { performEditRedo() },
                                        onTitleChange = { documentTitle = it },
                                        onRetentionChange = { imp, exp ->
                                            documentImportant = imp
                                            documentExpiresAt = exp
                                        },
                                        onSelectPage = { editState.selectPage(it) },
                                        onMovePage = { fromIdx, toIdx ->
                                            val curPages = editState.pages
                                            if (fromIdx in curPages.indices && toIdx in curPages.indices && fromIdx != toIdx) {
                                                val mutable = curPages.toMutableList()
                                                val item = mutable.removeAt(fromIdx)
                                                mutable.add(toIdx, item)
                                                editState.commitTransformation(
                                                    actionLabel = "Reorder Pages",
                                                    nextPages = mutable,
                                                    nextActiveIndex = toIdx
                                                )
                                            }
                                        },
                                        onEditCrop = { idx ->
                                            editState.selectPage(idx)
                                            scannerStage = ScannerStage.CROP
                                        },
                                        onRotatePageLeft = { idx -> rotateEnhancePage(idx, -90) },
                                        onRotatePage = { idx -> rotateEnhancePage(idx, 90) },
                                        onDeletePage = { idx ->
                                            val next = editState.pages.filterIndexed { i, _ -> i != idx }
                                            val nextIdx = when {
                                                next.isEmpty() -> 0
                                                editState.activePageIndex >= next.size -> next.lastIndex
                                                else -> editState.activePageIndex
                                            }
                                            editState.commitTransformation("Delete Page", next, nextIdx)
                                            val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                                            if (next.isEmpty()) {
                                                if (existing != null) {
                                                    trashDocsAsync(listOf(activeDocId))
                                                    showToast("Moved scan to Expiry Bin")
                                                    activeTab = AppTab.LIBRARY
                                                } else {
                                                    showToast("Page deleted")
                                                }
                                                scannerStage = ScannerStage.CAPTURE
                                            } else {
                                                if (existing != null) {
                                                    saveDocAsync(existing.copy(pages = next, updatedAt = System.currentTimeMillis()))
                                                }
                                                showToast("Deleted page ${idx + 1}")
                                            }
                                        },
                                        onAddPage = {
                                            retakingPageIndex = null
                                            scannerStage = ScannerStage.CAPTURE
                                        },
                                        onRetakeCurrentPage = { idx ->
                                            retakingPageIndex = idx
                                            retakeReturnStage = ScannerStage.ENHANCE
                                            scannerStage = ScannerStage.CAPTURE
                                            showToast("Retake Page ${idx + 1} · Capture a fresh shot")
                                        },
                                        onBack = { handleStepBack() },
                                        onMergeIdCards = {
                                            val curPages = editState.pages
                                            if (curPages.size == 2) {
                                                pendingIdMergePages = curPages[0] to curPages[1]
                                            }
                                        },
                                        onSplitCurrentPage = {
                                            val splitIdx = editState.activePageIndex
                                            val target = editState.pages.getOrNull(splitIdx) ?: return@FilterStudioScreen
                                            scope.launch {
                                                processing = true
                                                try {
                                                    val newPages = withContext(Dispatchers.Default) {
                                                        val bmp = ScanStorage.decodeSampledBitmap(target.processedPath, 3200) ?: return@withContext emptyList()
                                                        val halves = NativeScannerEngine.splitBookSpreadBitmap(bmp)
                                                        bmp.recycle()
                                                        halves.map { half ->
                                                            val srcPath = ScanStorage.saveBitmapFile(this@MainActivity, "src", half, 94)
                                                            val outPath = ScanStorage.saveBitmapFile(this@MainActivity, "out", half, 93)
                                                            half.recycle()
                                                            ScanPage(
                                                                sourcePath = srcPath,
                                                                processedPath = outPath,
                                                                mesh = EdgeMesh.fullFrame(),
                                                                filter = target.filter,
                                                                brightness = target.brightness,
                                                                contrast = target.contrast,
                                                                sharpness = target.sharpness,
                                                                flatbedDewarp = target.flatbedDewarp,
                                                                dewarpMode = target.dewarpMode
                                                            )
                                                        }
                                                    }
                                                    if (newPages.size == 2 && splitIdx in editState.pages.indices) {
                                                        val mutable = editState.pages.toMutableList()
                                                        mutable.removeAt(splitIdx)
                                                        mutable.addAll(splitIdx, newPages)
                                                        editState.commitTransformation(
                                                            actionLabel = "Split Page",
                                                            nextPages = mutable,
                                                            nextActiveIndex = splitIdx
                                                        )
                                                        showToast("Split page into Left & Right pages")
                                                    }
                                                } finally {
                                                    processing = false
                                                }
                                            }
                                        },
                                        onExtractOcrText = {
                                            val target = pages.getOrNull(activePageIndex) ?: return@FilterStudioScreen
                                            showOcrDialog = true
                                            ocrLoading = true
                                            ocrResultText = null
                                            ocrLayoutResult = null
                                            scope.launch {
                                                // Render a dedicated high-res natural-stroke grayscale image from original source
                                                // so ML Kit reconstructs exact pad layout, columns, and fine text.
                                                val result = withContext(Dispatchers.Default) {
                                                    val raw = ScanStorage.decodeSampledBitmap(target.sourcePath, 2600)
                                                    if (raw != null) {
                                                        val rotated = NativeScannerEngine.rotateBitmap(raw, target.rotation)
                                                        val ocrBmp = NativeScannerEngine.renderForOcr(
                                                            source = rotated,
                                                            mesh = target.mesh,
                                                            flatbedDewarp = target.flatbedDewarp,
                                                            maxOutputDim = 2400
                                                        )
                                                        if (rotated !== raw) rotated.recycle()
                                                        raw.recycle()
                                                        try {
                                                            OcrHelper.extractWithLayout(ocrBmp).getOrNull()
                                                        } finally {
                                                            ocrBmp.recycle()
                                                        }
                                                    } else {
                                                        val fallback = ScanStorage.decodeSampledBitmap(target.processedPath, 2400)
                                                            ?: return@withContext null
                                                        try {
                                                            OcrHelper.extractWithLayout(fallback).getOrNull()
                                                        } finally {
                                                            fallback.recycle()
                                                        }
                                                    }
                                                }
                                                ocrLayoutResult = result
                                                ocrResultText = result?.layoutText.orEmpty()
                                                ocrLoading = false
                                            }
                                        },
                                        onOpenWordView = {
                                            openWordViewForPages(documentTitle, pages)
                                        },
                                        onOpenSignatureTool = {
                                            val target = pages.getOrNull(activePageIndex) ?: return@FilterStudioScreen
                                            scope.launch {
                                                val bmp = withContext(Dispatchers.IO) {
                                                    ScanStorage.decodeSampledBitmap(target.processedPath, 2800)
                                                }
                                                if (bmp != null) signaturePageBitmap = bmp
                                            }
                                        },
                                        onOpenRedactTool = {
                                            val target = pages.getOrNull(activePageIndex) ?: return@FilterStudioScreen
                                            scope.launch {
                                                val bmp = withContext(Dispatchers.IO) {
                                                    ScanStorage.decodeSampledBitmap(target.processedPath, 2800)
                                                }
                                                if (bmp != null) redactPageBitmap = bmp
                                            }
                                        },
                                        onApplyFilter = { mode, b, c, s, dewarp, fineDeg, dMode ->
                                            val targetIdx = editState.activePageIndex
                                            val target = editState.pages.getOrNull(targetIdx) ?: return@FilterStudioScreen
                                            scope.launch {
                                                processing = true
                                                try {
                                                    val raw = withContext(Dispatchers.IO) {
                                                        ScanStorage.decodeSampledBitmap(target.sourcePath, activeMaxDim)
                                                    } ?: return@launch
                                                    val rotated = NativeScannerEngine.rotateBitmap(raw, target.rotation)
                                                    val outBmp = processPageBitmap(
                                                        source = rotated,
                                                        mesh = target.mesh,
                                                        filter = mode,
                                                        brightness = b,
                                                        contrast = c,
                                                        sharpness = s,
                                                        flatbedDewarp = dewarp,
                                                        fineStraightenDeg = fineDeg,
                                                        dewarpMode = dMode
                                                    )
                                                    val outPath = withContext(Dispatchers.IO) {
                                                        ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                    }
                                                    //eng Keep newly filtered page hot in cache for zero-flicker pager swap.
                                                    BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                                    outBmp.recycle()
                                                    if (rotated !== raw) rotated.recycle()
                                                    raw.recycle()
                                                    editState.commitTransformation(
                                                        actionLabel = "Filter: ${mode.label}",
                                                        nextPages = editState.pages.mapIndexed { idx, p ->
                                                            if (idx == targetIdx) {
                                                                p.copy(
                                                                    filter = mode,
                                                                    brightness = b,
                                                                    contrast = c,
                                                                    sharpness = s,
                                                                    flatbedDewarp = dewarp,
                                                                    dewarpMode = dMode,
                                                                    fineStraightenDeg = fineDeg,
                                                                    processedPath = outPath
                                                                )
                                                            } else p
                                                        }
                                                    )
                                                } finally {
                                                    processing = false
                                                }
                                            }
                                        },
                                        onApplyFilterToAll = { mode, b, c, s, dewarp, fineDeg, dMode ->
                                            val curPages = editState.pages
                                            if (curPages.isEmpty()) return@FilterStudioScreen
                                            val targetDocId = activeDocId
                                            scope.launch {
                                                processing = true
                                                val total = curPages.size
                                                val batchJobId = if (total > 1) {
                                                    batchController.start(
                                                        title = "Applying ${mode.label}",
                                                        total = total,
                                                        subtitle = "Enhancing page 1 of $total…"
                                                    )
                                                } else -1L
                                                try {
                                                    val updated = mutableListOf<ScanPage>()
                                                    curPages.forEachIndexed { idx, p ->
                                                        if (batchJobId >= 0L) {
                                                            batchController.update(
                                                                batchJobId,
                                                                idx + 1,
                                                                total,
                                                                "Enhancing page ${idx + 1} of $total…"
                                                            )
                                                            yield()
                                                        }
                                                        val raw = withContext(Dispatchers.IO) {
                                                            ScanStorage.decodeSampledBitmap(p.sourcePath, activeMaxDim)
                                                        }
                                                        if (raw == null) {
                                                            updated.add(p)
                                                            return@forEachIndexed
                                                        }
                                                        val rotated = NativeScannerEngine.rotateBitmap(raw, p.rotation)
                                                        val outBmp = processPageBitmap(
                                                            source = rotated,
                                                            mesh = p.mesh,
                                                            filter = mode,
                                                            brightness = b,
                                                            contrast = c,
                                                            sharpness = s,
                                                            flatbedDewarp = dewarp,
                                                            fineStraightenDeg = fineDeg,
                                                            dewarpMode = dMode
                                                        )
                                                        val outPath = withContext(Dispatchers.IO) {
                                                            ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                        }
                                                        if (idx == editState.activePageIndex) {
                                                            BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                                        }
                                                        outBmp.recycle()
                                                        if (rotated !== raw) rotated.recycle()
                                                        raw.recycle()
                                                        updated.add(
                                                            p.copy(
                                                                filter = mode,
                                                                brightness = b,
                                                                contrast = c,
                                                                sharpness = s,
                                                                flatbedDewarp = dewarp,
                                                                dewarpMode = dMode,
                                                                fineStraightenDeg = fineDeg,
                                                                processedPath = outPath
                                                            )
                                                        )
                                                    }
                                                    if (activeDocId == targetDocId) {
                                                        editState.commitTransformation(
                                                            actionLabel = "Apply ${mode.label} to All",
                                                            nextPages = updated,
                                                            nextActiveIndex = editState.activePageIndex.coerceIn(0, updated.lastIndex)
                                                        )
                                                    }
                                                    val existingDoc = libraryDocs.firstOrNull { it.id == targetDocId }
                                                    if (existingDoc != null) {
                                                        libraryDocs = withContext(Dispatchers.IO) {
                                                            ScanStorage.saveDocument(
                                                                this@MainActivity,
                                                                existingDoc.copy(
                                                                    pages = updated,
                                                                    updatedAt = System.currentTimeMillis()
                                                                )
                                                            )
                                                        }
                                                    }
                                                    if (batchJobId >= 0L) {
                                                        batchController.finish(
                                                            batchJobId,
                                                            "Applied ${mode.label} to ${updated.size} pages",
                                                            "All pages updated"
                                                        )
                                                    } else {
                                                        showToast("Applied ${mode.label} to all ${updated.size} pages")
                                                    }
                                                } finally {
                                                    processing = false
                                                    if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                }
                                            }
                                        },
                                        onAutoSmartFilter = {
                                            val targetIdx = editState.activePageIndex
                                            val target = editState.pages.getOrNull(targetIdx) ?: return@FilterStudioScreen
                                            scope.launch {
                                                processing = true
                                                try {
                                                    val raw = withContext(Dispatchers.IO) {
                                                        ScanStorage.decodeSampledBitmap(target.sourcePath, activeMaxDim)
                                                    } ?: return@launch
                                                    val rotated = NativeScannerEngine.rotateBitmap(raw, target.rotation)
                                                    val visuals = withContext(Dispatchers.Default) {
                                                        NativeScannerEngine.analyzeDocumentVisuals(rotated)
                                                    }
                                                    val recFilter = visuals.recommendedFilter
                                                    val outBmp = processPageBitmap(
                                                        source = rotated,
                                                        mesh = target.mesh,
                                                        filter = recFilter,
                                                        brightness = 0f,
                                                        contrast = 0f,
                                                        sharpness = 28f,
                                                        flatbedDewarp = target.flatbedDewarp,
                                                        fineStraightenDeg = target.fineStraightenDeg,
                                                        dewarpMode = target.dewarpMode
                                                    )
                                                    val outPath = withContext(Dispatchers.IO) {
                                                        ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                    }
                                                    //eng Keep Auto AI filtered page hot in cache for seamless transition.
                                                    BitmapPreviewCache.putDisplayBitmap(outPath, 0, outBmp)
                                                    outBmp.recycle()
                                                    if (rotated !== raw) rotated.recycle()
                                                    raw.recycle()
                                                    editState.commitTransformation(
                                                        actionLabel = "Auto AI: ${recFilter.label}",
                                                        nextPages = editState.pages.mapIndexed { idx, p ->
                                                            if (idx == targetIdx) {
                                                                p.copy(
                                                                    filter = recFilter,
                                                                    brightness = 0f,
                                                                    contrast = 0f,
                                                                    sharpness = 28f,
                                                                    processedPath = outPath
                                                                )
                                                            } else p
                                                        }
                                                    )
                                                    showToast("Auto AI selected: ${recFilter.label}")
                                                } finally {
                                                    processing = false
                                                }
                                            }
                                        },
                                        suggestedProfile = suggestedDocProfile,
                                        onApplySuggestedProfile = { profile ->
                                            dismissedProfileDocId = activeDocId
                                            suggestedDocProfile = null
                                            val folderName = profile.suggestedFolder.trim()
                                            if (folderName.isNotEmpty()) {
                                                val known = DocumentFolders.allFilterGroups(appSettings.customFolders)
                                                if (known.none { it.equals(folderName, ignoreCase = true) } &&
                                                    !DocumentFolders.isSystemTab(folderName)
                                                ) {
                                                    updateSettings(
                                                        appSettings.copy(customFolders = appSettings.customFolders + folderName)
                                                    )
                                                }
                                                documentFolder = folderName
                                            }
                                            if (profile.recommendImportant) {
                                                documentImportant = true
                                            }
                                            val targetIdx = editState.activePageIndex
                                            val target = editState.pages.getOrNull(targetIdx)
                                            if (target != null) {
                                                scope.launch {
                                                    processing = true
                                                    try {
                                                        val raw = withContext(Dispatchers.IO) {
                                                            ScanStorage.decodeSampledBitmap(target.sourcePath, activeMaxDim)
                                                        } ?: return@launch
                                                        val rotated = NativeScannerEngine.rotateBitmap(raw, target.rotation)
                                                        val outBmp = processPageBitmap(
                                                            source = rotated,
                                                            mesh = target.mesh,
                                                            filter = profile.suggestedFilter,
                                                            brightness = 0f,
                                                            contrast = 0f,
                                                            sharpness = 26f,
                                                            flatbedDewarp = target.flatbedDewarp,
                                                            fineStraightenDeg = target.fineStraightenDeg,
                                                            dewarpMode = target.dewarpMode
                                                        )
                                                        val outPath = withContext(Dispatchers.IO) {
                                                            ScanStorage.saveBitmapFile(this@MainActivity, "out", outBmp, 96)
                                                        }
                                                        outBmp.recycle()
                                                        if (rotated !== raw) rotated.recycle()
                                                        raw.recycle()
                                                        editState.commitTransformation(
                                                            actionLabel = "Profile: ${profile.profileLabel}",
                                                            nextPages = editState.pages.mapIndexed { idx, p ->
                                                                if (idx == targetIdx) {
                                                                    p.copy(
                                                                        filter = profile.suggestedFilter,
                                                                        brightness = 0f,
                                                                        contrast = 0f,
                                                                        sharpness = 26f,
                                                                        processedPath = outPath
                                                                    )
                                                                } else p
                                                            }
                                                        )
                                                    } finally {
                                                        processing = false
                                                    }
                                                }
                                            }
                                            showToast("Applied ${profile.profileLabel} (${profile.suggestedFilter.label} · ${profile.suggestedFolder})")
                                        },
                                        onDismissSuggestedProfile = {
                                            dismissedProfileDocId = activeDocId
                                            suggestedDocProfile = null
                                        },
                                        onFinishToExportHub = {
                                            // Auto-save document into Library on Done (with Permanent/Short-Term/Important + OCR tags)
                                            if (pages.isNotEmpty()) {
                                                val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                                                val resolvedTitle = documentTitle.trim().ifEmpty { "Scanned Document" }
                                                val baselineTags = SmartAutoProfile.extractMultilingualTags(
                                                    ocrText = existing?.ocrSearchText.orEmpty(),
                                                    titleHint = resolvedTitle,
                                                    pageCount = pages.size
                                                )
                                                val saved = SavedDocument(
                                                    id = activeDocId,
                                                    title = resolvedTitle,
                                                    pages = pages,
                                                    folder = documentFolder,
                                                    isImportant = documentImportant,
                                                    expiresAt = documentExpiresAt,
                                                    driveFileId = existing?.driveFileId,
                                                    ocrSearchText = existing?.ocrSearchText.orEmpty(),
                                                    tags = (baselineTags + existing?.tags.orEmpty()).distinct().take(5)
                                                )
                                                saveDocAsync(saved, clearDraft = true)
                                                indexDocumentOcrInBackground(saved.id, saved.pages.firstOrNull()?.processedPath)
                                                scannerStage = ScannerStage.EXPORT_HUB
                                            }
                                        }
                                    )
                                    }

                                    ScannerStage.EXPORT_HUB -> if (pages.isEmpty()) {
                                        // Safety guard: never render an empty 0-page Export Hub
                                        LaunchedEffect(Unit) { scannerStage = ScannerStage.CAPTURE }
                                    } else {
                                        DocumentExportHubScreen(
                                            pages = pages,
                                            documentId = activeDocId,
                                            documentTitle = documentTitle,
                                            documentFolder = documentFolder,
                                            customFolders = appSettings.customFolders,
                                            isImportant = documentImportant,
                                            expiresAt = documentExpiresAt,
                                            darkTheme = appSettings.darkTheme,
                                            defaultQuality = appSettings.defaultQuality,
                                            defaultWatermark = appSettings.defaultWatermark,
                                            pageSetup = appSettings.pageSetup,
                                            driveUploading = driveUploading,
                                            exportingAction = exportBusyLabel,
                                            customSaveFolderLabel = appSettings.customSaveFolderLabel,
                                            isDriveConnected = driveToken != null,
                                            isMegaConnected = megaSession != null,
                                            onTitleChange = { newTitle ->
                                                documentTitle = newTitle
                                                val docIdSnapshot = activeDocId
                                                val pagesSnapshot = pages
                                                val folderSnapshot = documentFolder
                                                val impSnapshot = documentImportant
                                                val expSnapshot = documentExpiresAt
                                                val existing = libraryDocs.firstOrNull { it.id == docIdSnapshot }
                                                val nextTitle = newTitle.trim().ifEmpty { AppConstants.DEFAULT_DOC_PREFIX }
                                                val refreshedTags = SmartAutoProfile.extractMultilingualTags(
                                                    ocrText = existing?.ocrSearchText.orEmpty(),
                                                    titleHint = nextTitle,
                                                    pageCount = pagesSnapshot.size
                                                )
                                                val saved = SavedDocument(
                                                    id = docIdSnapshot,
                                                    title = nextTitle,
                                                    pages = pagesSnapshot,
                                                    folder = folderSnapshot,
                                                    isImportant = impSnapshot,
                                                    expiresAt = expSnapshot,
                                                    driveFileId = existing?.driveFileId,
                                                    ocrSearchText = existing?.ocrSearchText.orEmpty(),
                                                    tags = (refreshedTags + existing?.tags.orEmpty()).distinct().take(5)
                                                )
                                                saveDocAsync(saved)
                                            },
                                            onFolderChange = { newFolder ->
                                                documentFolder = newFolder
                                                val docIdSnapshot = activeDocId
                                                val titleSnapshot = documentTitle
                                                val pagesSnapshot = pages
                                                val impSnapshot = documentImportant
                                                val expSnapshot = documentExpiresAt
                                                val existing = libraryDocs.firstOrNull { it.id == docIdSnapshot }
                                                val saved = SavedDocument(
                                                    id = docIdSnapshot,
                                                    title = titleSnapshot.trim().ifEmpty { AppConstants.DEFAULT_DOC_PREFIX },
                                                    pages = pagesSnapshot,
                                                    folder = newFolder,
                                                    isImportant = impSnapshot,
                                                    expiresAt = expSnapshot,
                                                    driveFileId = existing?.driveFileId,
                                                    ocrSearchText = existing?.ocrSearchText.orEmpty(),
                                                    tags = existing?.tags.orEmpty()
                                                )
                                                saveDocAsync(saved)
                                            },
                                            onRetentionChange = { imp, exp ->
                                                documentImportant = imp
                                                documentExpiresAt = exp
                                                val docIdSnapshot = activeDocId
                                                val titleSnapshot = documentTitle
                                                val pagesSnapshot = pages
                                                val folderSnapshot = documentFolder
                                                val existing = libraryDocs.firstOrNull { it.id == docIdSnapshot }
                                                val saved = SavedDocument(
                                                    id = docIdSnapshot,
                                                    title = titleSnapshot.trim().ifEmpty { AppConstants.DEFAULT_DOC_PREFIX },
                                                    pages = pagesSnapshot,
                                                    folder = folderSnapshot,
                                                    isImportant = imp,
                                                    expiresAt = exp,
                                                    driveFileId = existing?.driveFileId,
                                                    ocrSearchText = existing?.ocrSearchText.orEmpty(),
                                                    tags = existing?.tags.orEmpty()
                                                )
                                                saveDocAsync(saved)
                                            },
                                            onPageSetupChange = { setup ->
                                                updateSettings(appSettings.copy(pageSetup = setup))
                                            },
                                            onEditPageInStudio = { idx ->
                                                editState.selectPage(idx)
                                                scannerStage = ScannerStage.ENHANCE
                                            },
                                            onMovePage = { fromIdx, toIdx ->
                                                val curPages = editState.pages
                                                if (fromIdx in curPages.indices && toIdx in curPages.indices && fromIdx != toIdx) {
                                                    val mutable = curPages.toMutableList()
                                                    val item = mutable.removeAt(fromIdx)
                                                    mutable.add(toIdx, item)
                                                    editState.commitTransformation(
                                                        actionLabel = "Reorder Pages",
                                                        nextPages = mutable,
                                                        nextActiveIndex = toIdx
                                                    )
                                                    val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                                                    if (existing != null) {
                                                        saveDocAsync(existing.copy(pages = mutable, updatedAt = System.currentTimeMillis()))
                                                    }
                                                }
                                            },
                                            onDeletePage = { idx ->
                                                val curPages = editState.pages
                                                if (idx !in curPages.indices) return@DocumentExportHubScreen
                                                val next = curPages.filterIndexed { i, _ -> i != idx }
                                                val nextIdx = when {
                                                    next.isEmpty() -> 0
                                                    editState.activePageIndex >= next.size -> next.lastIndex
                                                    else -> editState.activePageIndex
                                                }
                                                editState.commitTransformation("Delete Page", next, nextIdx)
                                                val existing = libraryDocs.firstOrNull { it.id == activeDocId }
                                                if (next.isEmpty()) {
                                                    if (existing != null) {
                                                        trashDocsAsync(listOf(activeDocId))
                                                        showToast("Moved scan to Expiry Bin")
                                                        activeTab = AppTab.LIBRARY
                                                    } else {
                                                        showToast("Page deleted")
                                                    }
                                                    scannerStage = ScannerStage.CAPTURE
                                                } else {
                                                    if (existing != null) {
                                                        saveDocAsync(existing.copy(pages = next, updatedAt = System.currentTimeMillis()))
                                                    }
                                                    showToast("Deleted page ${idx + 1}")
                                                }
                                            },
                                            onAddMorePages = {
                                                scannerStage = ScannerStage.CAPTURE
                                            },
                                            onSaveToGalleryJpg = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Saving JPG Images",
                                                            total = total,
                                                            subtitle = "Saving page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Saving JPG…"
                                                        -1L
                                                    }
                                                    try {
                                                        val (savedCount, locationLabel) = withContext(Dispatchers.IO) {
                                                            PdfUtils.savePagesToLocationJpgWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                customTreeUri = appSettings.customSaveTreeUri,
                                                                customFolderLabel = appSettings.customSaveFolderLabel,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Saving JPG $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(
                                                                batchJobId,
                                                                if (savedCount > 0) "Saved $savedCount JPG images" else "JPG save failed",
                                                                if (savedCount > 0) "Saved to $locationLabel" else "Storage error",
                                                                success = savedCount > 0
                                                            )
                                                        } else {
                                                            showToast(
                                                                if (savedCount > 0) "✓ Saved $savedCount JPG image(s) → $locationLabel"
                                                                else "Failed to save JPG images",
                                                                durationMs = 4000L
                                                            )
                                                        }
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "JPG save failed", e.message ?: "Storage error", success = false)
                                                        } else {
                                                            showToast("JPG save failed: ${e.message ?: "Storage error"}", durationMs = 4000L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onSaveJpgZip = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Packing JPG ZIP",
                                                            total = total,
                                                            subtitle = "Packing page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Packing JPG into ZIP…"
                                                        -1L
                                                    }
                                                    try {
                                                        val safeBase = PdfUtils.sanitizeFilename(exportTitle, AppConstants.folderName(this@MainActivity))
                                                        val (ok, loc, zipBytes) = withContext(Dispatchers.IO) {
                                                            val zipFile = PdfUtils.exportPagesToJpgZipWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Packing JPG $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                            val (savedOk, locationLabel) = PdfUtils.saveZipToLocation(
                                                                context = this@MainActivity,
                                                                sourceZip = zipFile,
                                                                displayName = "${safeBase}_JPGs.zip",
                                                                customTreeUri = appSettings.customSaveTreeUri,
                                                                customFolderLabel = appSettings.customSaveFolderLabel
                                                            )
                                                            Triple(savedOk, locationLabel, zipFile.length())
                                                        }
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(
                                                                batchJobId,
                                                                if (ok) "Saved ${safeBase}_JPGs.zip (${PdfUtils.formatBytes(zipBytes)})" else "Could not save Batch JPG ZIP",
                                                                if (ok) "Saved to $loc" else "Storage error",
                                                                success = ok
                                                            )
                                                        } else {
                                                            showToast(
                                                                if (ok) "✓ Saved \"${safeBase}_JPGs.zip\" (${PdfUtils.formatBytes(zipBytes)}) → $loc"
                                                                else "Could not save Batch JPG ZIP",
                                                                durationMs = 4200L
                                                            )
                                                        }
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "ZIP save failed", e.message ?: "Storage error", success = false)
                                                        } else {
                                                            showToast("ZIP save failed: ${e.message ?: "Storage error"}", durationMs = 4000L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onSavePdfToDownloads = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Building PDF",
                                                            total = total,
                                                            subtitle = "Rendering page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Saving PDF…"
                                                        -1L
                                                    }
                                                    try {
                                                        val safeName = PdfUtils.sanitizeFilename(exportTitle, AppConstants.folderName(this@MainActivity))
                                                        val (ok, loc, pdfBytes) = withContext(Dispatchers.IO) {
                                                            val pdf = PdfUtils.exportPagesToPdfWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                pageSetup = appSettings.pageSetup,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Building PDF page $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                            val (savedOk, locationLabel) = PdfUtils.savePdfToLocation(
                                                                context = this@MainActivity,
                                                                sourcePdf = pdf,
                                                                displayName = safeName,
                                                                customTreeUri = appSettings.customSaveTreeUri,
                                                                customFolderLabel = appSettings.customSaveFolderLabel
                                                            )
                                                            Triple(savedOk, locationLabel, pdf.length())
                                                        }
                                                        val lockTag = if (options.pdfPassword.isNotBlank()) "🔒 " else ""
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(
                                                                batchJobId,
                                                                if (ok) "Saved $lockTag$safeName.pdf (${PdfUtils.formatBytes(pdfBytes)})" else "Could not save PDF",
                                                                if (ok) "Saved to $loc" else "Storage error",
                                                                success = ok
                                                            )
                                                        } else {
                                                            showToast(
                                                                if (ok) "✓ Saved $lockTag\"$safeName.pdf\" (${PdfUtils.formatBytes(pdfBytes)}) → $loc"
                                                                else "Could not save PDF",
                                                                durationMs = 4200L
                                                            )
                                                        }
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "PDF save failed", e.message ?: "Storage error", success = false)
                                                        } else {
                                                            showToast("PDF save failed: ${e.message ?: "Storage error"}", durationMs = 4000L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onShareJpg = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Preparing JPGs to Share",
                                                            total = total,
                                                            subtitle = "Preparing page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Preparing JPG to share…"
                                                        -1L
                                                    }
                                                    try {
                                                        val jpgs = withContext(Dispatchers.IO) {
                                                            PdfUtils.exportPagesToJpegWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Optimizing JPG $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "Ready to share ${jpgs.size} JPGs", "Opening share sheet")
                                                        }
                                                        shareImageFiles(jpgs)
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "Share failed", e.message ?: "Error", success = false)
                                                        } else {
                                                            showToast("Share failed: ${e.message ?: "Error"}", durationMs = 3600L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onShareJpgZip = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Packing JPG ZIP",
                                                            total = total,
                                                            subtitle = "Packing page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Packing JPG ZIP to share…"
                                                        -1L
                                                    }
                                                    try {
                                                        val zipFile = withContext(Dispatchers.IO) {
                                                            PdfUtils.exportPagesToJpgZipWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Packing JPG $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "JPG ZIP ready to share", "Opening share sheet")
                                                        }
                                                        shareZipFile(zipFile)
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "ZIP share failed", e.message ?: "Error", success = false)
                                                        } else {
                                                            showToast("ZIP share failed: ${e.message ?: "Error"}", durationMs = 3600L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onSharePdf = { options ->
                                                val exportPages = pages
                                                val exportTitle = documentTitle
                                                scope.launch {
                                                    val total = exportPages.size
                                                    val batchJobId = if (total > 1) {
                                                        batchController.start(
                                                            title = "Preparing PDF to Share",
                                                            total = total,
                                                            subtitle = "Rendering page 1 of $total…"
                                                        )
                                                    } else {
                                                        exportBusyLabel = "Preparing PDF to share…"
                                                        -1L
                                                    }
                                                    try {
                                                        val pdfFile = withContext(Dispatchers.IO) {
                                                            PdfUtils.exportPagesToPdfWithOptions(
                                                                context = this@MainActivity,
                                                                pages = exportPages,
                                                                title = exportTitle,
                                                                options = options,
                                                                pageSetup = appSettings.pageSetup,
                                                                onProgress = { cur, tot ->
                                                                    if (batchJobId >= 0L) {
                                                                        batchController.update(batchJobId, cur, tot, "Building PDF page $cur of $tot…")
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "PDF ready ($total pages)", "Opening share sheet")
                                                        }
                                                        sharePdfFile(pdfFile)
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        if (batchJobId >= 0L) {
                                                            batchController.finish(batchJobId, "PDF share failed", e.message ?: "Error", success = false)
                                                        } else {
                                                            showToast("PDF share failed: ${e.message ?: "Error"}", durationMs = 3600L)
                                                        }
                                                    } finally {
                                                        exportBusyLabel = null
                                                        if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                                    }
                                                }
                                            },
                                            onSaveViaSystemPicker = { options ->
                                                scope.launch {
                                                    val pdfFile = withContext(Dispatchers.IO) {
                                                        PdfUtils.exportPagesToPdfWithOptions(
                                                            context = this@MainActivity,
                                                            pages = pages,
                                                            title = documentTitle,
                                                            options = options,
                                                            pageSetup = appSettings.pageSetup
                                                        )
                                                    }
                                                    pendingSystemSavePdf = pdfFile
                                                    val suggested = "${PdfUtils.sanitizeFilename(documentTitle, AppConstants.folderName(this@MainActivity))}.pdf"
                                                    createSystemPdfLauncher.launch(suggested)
                                                }
                                            },
                                            onUploadDirectDrive = { options ->
                                                exportDocToDriveWithOptions(pages, documentTitle, options)
                                            },
                                            onUploadDirectMega = { options ->
                                                exportDocToMegaWithOptions(pages, documentTitle, options)
                                            },
                                            onPrintPdf = { options ->
                                                scope.launch {
                                                    val pdfFile = withContext(Dispatchers.IO) {
                                                        PdfUtils.exportPagesToPdfWithOptions(
                                                            context = this@MainActivity,
                                                            pages = pages,
                                                            title = documentTitle,
                                                            options = options.copy(pdfPassword = ""),
                                                            pageSetup = appSettings.pageSetup
                                                        )
                                                    }
                                                    PdfUtils.printPdfFile(this@MainActivity, pdfFile, documentTitle)
                                                }
                                            },
                                            onSaveRenderedPdfFile = { renderedPdf ->
                                                scope.launch {
                                                    try {
                                                        val safeName = PdfUtils.sanitizeFilename(documentTitle, AppConstants.folderName(this@MainActivity))
                                                        val (ok, loc) = withContext(Dispatchers.IO) {
                                                            PdfUtils.savePdfToLocation(
                                                                context = this@MainActivity,
                                                                sourcePdf = renderedPdf,
                                                                displayName = safeName,
                                                                customTreeUri = appSettings.customSaveTreeUri,
                                                                customFolderLabel = appSettings.customSaveFolderLabel
                                                            )
                                                        }
                                                        showToast(
                                                            if (ok) "✓ Saved \"$safeName.pdf\" (${PdfUtils.formatBytes(renderedPdf.length())}) → $loc"
                                                            else "Could not save PDF",
                                                            durationMs = 4200L
                                                        )
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (e: Exception) {
                                                        showToast("PDF save failed: ${e.message ?: "Storage error"}", durationMs = 4000L)
                                                    }
                                                }
                                            },
                                            onShareRenderedPdfFile = { renderedPdf ->
                                                sharePdfFile(renderedPdf)
                                            },
                                            onBack = { handleStepBack() },
                                            onDoneToHome = { finishExportAndGoHome() }
                                        )
                                    }
                                }
                            }

                            AppTab.LIBRARY -> LibraryScreen(
                                documents = activeLibraryDocs,
                                customFolders = appSettings.customFolders,
                                darkTheme = appSettings.darkTheme,
                                defaultQuality = appSettings.defaultQuality,
                                pageSetup = appSettings.pageSetup,
                                onOpenDocument = { doc ->
                                    activeDocId = doc.id
                                    documentTitle = doc.title
                                    documentFolder = doc.folder
                                    documentImportant = doc.isImportant
                                    documentExpiresAt = doc.expiresAt
                                    editState.resetSession(doc.pages, 0)
                                    openedFromLibrary = true
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.ENHANCE
                                },
                                onOpenExportHub = { doc ->
                                    activeDocId = doc.id
                                    documentTitle = doc.title
                                    documentFolder = doc.folder
                                    documentImportant = doc.isImportant
                                    documentExpiresAt = doc.expiresAt
                                    editState.resetSession(doc.pages, 0)
                                    openedFromLibrary = true
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.EXPORT_HUB
                                },
                                onConvertToWord = { doc ->
                                    openWordViewForPages(doc.title, doc.pages)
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
                                                pageSetup = appSettings.pageSetup,
                                                watermarkText = appSettings.defaultWatermark
                                            )
                                        }
                                        sharePdfFile(pdf)
                                    }
                                },
                                onShareMultipleIndividual = { selectedDocs ->
                                    scope.launch {
                                        processing = true
                                        val totalDocs = selectedDocs.size
                                        val batchJobId = if (totalDocs > 1) {
                                            batchController.start(
                                                title = "Preparing Batch PDFs",
                                                total = totalDocs,
                                                subtitle = "Building PDF 1 of $totalDocs…"
                                            )
                                        } else -1L
                                        try {
                                            val usedNames = mutableMapOf<String, Int>()
                                            val pdfFiles = withContext(Dispatchers.IO) {
                                                selectedDocs.mapIndexedNotNull { idx, doc ->
                                                    if (batchJobId >= 0L) {
                                                        batchController.update(batchJobId, idx + 1, totalDocs, "${idx + 1} / $totalDocs · ${doc.title}")
                                                    }
                                                    if (doc.pages.isEmpty()) return@mapIndexedNotNull null
                                                    val base = doc.title.trim().ifEmpty { "Scanned Document" }
                                                    val count = (usedNames[base.lowercase()] ?: 0) + 1
                                                    usedNames[base.lowercase()] = count
                                                    val uniqueTitle = if (count == 1) base else "${base}_$count"
                                                    PdfUtils.exportPagesToPdfFile(
                                                        context = this@MainActivity,
                                                        pages = doc.pages,
                                                        title = uniqueTitle,
                                                        quality = appSettings.defaultQuality,
                                                        pageSetup = appSettings.pageSetup,
                                                        watermarkText = appSettings.defaultWatermark
                                                    )
                                                }
                                            }
                                            if (batchJobId >= 0L) {
                                                batchController.finish(batchJobId, "Prepared ${pdfFiles.size} PDFs", "Opening share sheet")
                                            }
                                            sharePdfFiles(pdfFiles)
                                        } finally {
                                            processing = false
                                            if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                        }
                                    }
                                },
                                onShareMultipleCombined = { selectedDocs ->
                                    scope.launch {
                                        val combinedPages = selectedDocs.flatMap { it.pages }
                                        if (combinedPages.isEmpty()) return@launch
                                        processing = true
                                        val total = combinedPages.size
                                        val batchJobId = if (total > 1) {
                                            batchController.start(
                                                title = "Combining ${selectedDocs.size} Docs",
                                                total = total,
                                                subtitle = "Combining page 1 of $total…"
                                            )
                                        } else -1L
                                        try {
                                            val combinedTitle = "Combined_Scans_${selectedDocs.size}_Docs"
                                            val pdf = withContext(Dispatchers.IO) {
                                                PdfUtils.exportPagesToPdfWithOptions(
                                                    context = this@MainActivity,
                                                    pages = combinedPages,
                                                    title = combinedTitle,
                                                    options = ExportOptions(
                                                        qualityPercent = appSettings.defaultQuality.jpegQuality,
                                                        watermarkText = appSettings.defaultWatermark
                                                    ),
                                                    pageSetup = appSettings.pageSetup,
                                                    onProgress = { cur, tot ->
                                                        if (batchJobId >= 0L) {
                                                            batchController.update(batchJobId, cur, tot, "Combining page $cur of $tot…")
                                                        }
                                                    }
                                                )
                                            }
                                            if (batchJobId >= 0L) {
                                                batchController.finish(batchJobId, "Combined ${selectedDocs.size} docs ($total pages)", "Opening share sheet")
                                            }
                                            sharePdfFile(pdf)
                                        } finally {
                                            processing = false
                                            if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                        }
                                    }
                                },
                                onUploadDocumentToDrive = { doc, quality ->
                                    exportDocToDrive(doc.pages, doc.title, quality)
                                },
                                onMergeDocuments = { selectedDocs ->
                                    val combinedPages = selectedDocs.flatMap { it.pages }
                                    if (combinedPages.isNotEmpty()) {
                                        val mergedDoc = SavedDocument(
                                            id = UUID.randomUUID().toString(),
                                            title = "Merged Scan (${combinedPages.size} pages)",
                                            pages = combinedPages,
                                            folder = selectedDocs.firstOrNull()?.folder ?: DocumentFolders.UNASSIGNED
                                        )
                                        scope.launch(Dispatchers.IO) {
                                            val saved = ScanStorage.saveDocument(this@MainActivity, mergedDoc)
                                            withContext(Dispatchers.Main) { libraryDocs = saved }
                                        }
                                        activeDocId = mergedDoc.id
                                        documentTitle = mergedDoc.title
                                        documentFolder = mergedDoc.folder
                                        editState.resetSession(mergedDoc.pages, 0)
                                        openedFromLibrary = true
                                        activeTab = AppTab.SCANNER
                                        scannerStage = ScannerStage.EXPORT_HUB
                                        showToast("Merged ${selectedDocs.size} documents (${combinedPages.size} pages)")
                                    }
                                },
                                onDeleteDocument = { docId ->
                                    scope.launch(Dispatchers.IO) {
                                        val trashed = ScanStorage.moveDocumentsToTrash(this@MainActivity, listOf(docId))
                                        withContext(Dispatchers.Main) { libraryDocs = trashed }
                                    }
                                    showToast("Moved scan to Expiry Bin")
                                },
                                onDeleteDocuments = { docIds ->
                                    // Safety double-guard: never bulk-trash ⭐ Important docs
                                    val safeIds = docIds.filter { id ->
                                        libraryDocs.firstOrNull { it.id == id }?.isImportant != true
                                    }
                                    if (safeIds.isNotEmpty()) {
                                        scope.launch(Dispatchers.IO) {
                                            val trashed = ScanStorage.moveDocumentsToTrash(this@MainActivity, safeIds)
                                            withContext(Dispatchers.Main) { libraryDocs = trashed }
                                        }
                                        val label = if (safeIds.size == 1) "1 scan" else "${safeIds.size} scans"
                                        showToast("Moved $label to Expiry Bin")
                                    }
                                },
                                onMoveDocumentsToFolder = { docIds, targetFolder ->
                                    val idSet = docIds.toSet()
                                    var movedCount = 0
                                    val updatedDocs = libraryDocs.map { doc ->
                                        if (doc.id in idSet && doc.folder != targetFolder) {
                                            movedCount++
                                            doc.copy(folder = targetFolder, updatedAt = System.currentTimeMillis())
                                        } else {
                                            doc
                                        }
                                    }
                                    if (movedCount > 0) {
                                        libraryDocs = updatedDocs
                                        val label = if (movedCount == 1) "1 scan" else "$movedCount scans"
                                        showToast("Moved $label to \"$targetFolder\"")
                                        scope.launch(Dispatchers.IO) {
                                            val saved = ScanStorage.saveAllDocuments(this@MainActivity, updatedDocs)
                                            withContext(Dispatchers.Main) {
                                                libraryDocs = saved
                                            }
                                        }
                                    }
                                },
                                onCreateCustomFolder = { rawName ->
                                    val cleanName = rawName.trim()
                                    val existing = DocumentFolders.allFilterGroups(appSettings.customFolders)
                                    if (cleanName.isNotEmpty() && !DocumentFolders.isSystemTab(cleanName) &&
                                        existing.none { it.equals(cleanName, ignoreCase = true) }
                                    ) {
                                        updateSettings(
                                            appSettings.copy(customFolders = appSettings.customFolders + cleanName)
                                        )
                                        showToast("Created group \"$cleanName\"")
                                    } else if (cleanName.isNotEmpty()) {
                                        showToast("Group \"$cleanName\" already exists")
                                    }
                                },
                                onDeleteCustomFolder = { folderName, includeFiles ->
                                    val nowMs = System.currentTimeMillis()
                                    var trashedCount = 0
                                    var protectedCount = 0
                                    val updatedList = libraryDocs.map { doc ->
                                        if (!doc.isTrashed && doc.folder.equals(folderName, ignoreCase = true)) {
                                            if (includeFiles && !doc.isImportant) {
                                                trashedCount++
                                                doc.copy(folder = DocumentFolders.UNASSIGNED, deletedAt = nowMs)
                                            } else {
                                                if (includeFiles && doc.isImportant) protectedCount++
                                                doc.copy(folder = DocumentFolders.UNASSIGNED)
                                            }
                                        } else {
                                            doc
                                        }
                                    }
                                    libraryDocs = updatedList
                                    scope.launch(Dispatchers.IO) {
                                        val saved = ScanStorage.saveAllDocuments(this@MainActivity, updatedList)
                                        withContext(Dispatchers.Main) {
                                            libraryDocs = saved
                                        }
                                    }
                                    if (documentFolder.equals(folderName, ignoreCase = true)) {
                                        documentFolder = DocumentFolders.UNASSIGNED
                                    }
                                    updateSettings(
                                        appSettings.copy(
                                            customFolders = appSettings.customFolders.filterNot { it.equals(folderName, ignoreCase = true) }
                                        )
                                    )
                                    val msg = when {
                                        !includeFiles -> "Removed group \"$folderName\" (scans kept in All)"
                                        protectedCount > 0 -> "Deleted \"$folderName\" ($trashedCount moved to Bin · $protectedCount ⭐ Important protected)"
                                        else -> "Deleted \"$folderName\" ($trashedCount scan(s) moved to Expiry Bin)"
                                    }
                                    showToast(msg)
                                },
                                onStartNewScan = { targetFolder ->
                                    editState.resetSession(emptyList())
                                    activeDocId = UUID.randomUUID().toString()
                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                    documentFolder = targetFolder.ifBlank { DocumentFolders.UNASSIGNED }
                                    documentImportant = false
                                    documentExpiresAt = null
                                    openedFromLibrary = false
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.CAPTURE
                                },
                                onImportFiles = { targetFolder ->
                                    val cleanTarget = targetFolder.ifBlank { DocumentFolders.UNASSIGNED }
                                    importTargetGroup = if (cleanTarget.equals("All", ignoreCase = true)) {
                                        appSettings.customFolders.firstOrNull { it.equals("Imports", ignoreCase = true) }
                                            ?: DocumentFolders.UNASSIGNED
                                    } else {
                                        cleanTarget
                                    }
                                    showImportEntryDialog = true
                                },
                                onToggleImportant = { doc, makeImportant ->
                                    val updatedDoc = doc.copy(
                                        isImportant = makeImportant,
                                        expiresAt = if (makeImportant) null else doc.expiresAt
                                    )
                                    scope.launch(Dispatchers.IO) {
                                        val saved = ScanStorage.saveDocument(this@MainActivity, updatedDoc)
                                        withContext(Dispatchers.Main) { libraryDocs = saved }
                                    }
                                    if (makeImportant) {
                                        showToast("Added \"${doc.title}\" to ⭐ Important")
                                    } else {
                                        // Actionable Undo floating snackbar with slim countdown bar
                                        toastController.show(
                                            text = "Removed \"${doc.title}\" from ⭐ Important",
                                            durationMs = 4500L,
                                            tone = ToastTone.UNDO,
                                            actionLabel = "UNDO",
                                            onAction = {
                                                val restored = libraryDocs.firstOrNull { it.id == doc.id }?.copy(
                                                    isImportant = true,
                                                    expiresAt = null
                                                )
                                                if (restored != null) {
                                                    scope.launch(Dispatchers.IO) {
                                                        val saved = ScanStorage.saveDocument(this@MainActivity, restored)
                                                        withContext(Dispatchers.Main) { libraryDocs = saved }
                                                    }
                                                    showToast("Restored \"${doc.title}\" to ⭐ Important")
                                                }
                                            }
                                        )
                                    }
                                },
                                onUpdateDocExpiry = { doc, newExpiresAt ->
                                    val updatedDoc = doc.copy(
                                        expiresAt = newExpiresAt,
                                        isImportant = if (newExpiresAt != null) false else doc.isImportant
                                    )
                                    scope.launch(Dispatchers.IO) {
                                        val saved = ScanStorage.saveDocument(this@MainActivity, updatedDoc)
                                        withContext(Dispatchers.Main) { libraryDocs = saved }
                                    }
                                    showToast(
                                        if (newExpiresAt == null) "Kept \"${doc.title}\" Permanent"
                                        else "Moved \"${doc.title}\" to ⏳ Short-Term"
                                    )
                                },
                                onRequestImportantDelete = { doc ->
                                    requestDeviceCredential(
                                        title = "Delete ⭐ Important Scan",
                                        desc = "Verify screen lock to shred & move \"${doc.title}\" to Expiry Bin"
                                    ) {
                                        val coverPath = doc.pages.firstOrNull()?.processedPath
                                        scope.launch {
                                            val bmp = withContext(Dispatchers.IO) {
                                                coverPath?.let { ScanStorage.decodeSampledBitmap(it, 1000) }
                                            } ?: createSyntheticPaperBitmap(
                                                title = doc.title,
                                                subtitle = "${doc.pages.size} page(s) · ⭐ Important",
                                                badge = "IMPORTANT"
                                            )
                                            globalShredTask = bmp to {
                                                scope.launch(Dispatchers.IO) {
                                                    val trashed = ScanStorage.moveDocumentsToTrash(this@MainActivity, listOf(doc.id))
                                                    withContext(Dispatchers.Main) { libraryDocs = trashed }
                                                }
                                                showToast("Verified · Shredded & moved \"${doc.title}\" to Expiry Bin")
                                            }
                                        }
                                    }
                                },
                                onCompressLargeDoc = { doc ->
                                    scope.launch {
                                        processing = true
                                        val total = doc.pages.size
                                        val batchJobId = if (total > 1) {
                                            batchController.start(
                                                title = "Compressing Storage",
                                                total = total,
                                                subtitle = "Optimizing page 1 of $total…"
                                            )
                                        } else -1L
                                        try {
                                            val savedBytes = withContext(Dispatchers.IO) {
                                                ScanStorage.recompressDocumentStorage(
                                                    context = this@MainActivity,
                                                    doc = doc,
                                                    jpegQuality = 72,
                                                    onProgress = { cur, tot ->
                                                        if (batchJobId >= 0L) {
                                                            batchController.update(batchJobId, cur, tot, "Optimizing page $cur of $tot…")
                                                        }
                                                    }
                                                )
                                            }
                                            libraryDocs = withContext(Dispatchers.IO) {
                                                ScanStorage.loadLibrary(this@MainActivity)
                                            }
                                            if (batchJobId >= 0L) {
                                                batchController.finish(
                                                    batchJobId,
                                                    if (savedBytes > 0L) "Freed ${PdfUtils.formatBytes(savedBytes)} on ${doc.title}" else "${doc.title} is already compact",
                                                    "Storage Saver complete"
                                                )
                                            } else {
                                                showToast(
                                                    if (savedBytes > 0L) "Storage Saver freed ${PdfUtils.formatBytes(savedBytes)} on \"${doc.title}\""
                                                    else "\"${doc.title}\" is already compact"
                                                )
                                            }
                                        } finally {
                                            processing = false
                                            if (batchJobId >= 0L) batchController.cancelQuietly(batchJobId)
                                        }
                                    }
                                },
                                isGridView = appSettings.libraryGridView,
                                onToggleGridView = { gridEnabled ->
                                    updateSettings(appSettings.copy(libraryGridView = gridEnabled))
                                },
                                onBatchRenameDocuments = { renameMap ->
                                    if (renameMap.isNotEmpty()) {
                                        val updated = libraryDocs.map { doc ->
                                            val nextTitle = renameMap[doc.id]?.trim()
                                            if (!nextTitle.isNullOrEmpty()) doc.copy(title = nextTitle, updatedAt = System.currentTimeMillis()) else doc
                                        }
                                        libraryDocs = updated
                                        renameMap[activeDocId]?.takeIf { it.isNotBlank() }?.let { documentTitle = it }
                                        showToast("Renamed ${renameMap.size} document(s)")
                                        scope.launch(Dispatchers.IO) {
                                            val saved = ScanStorage.saveAllDocuments(this@MainActivity, updated)
                                            withContext(Dispatchers.Main) {
                                                libraryDocs = saved
                                            }
                                        }
                                    }
                                },
                                requestedTabTarget = requestedLibraryTab,
                                onTabTargetConsumed = { requestedLibraryTab = null },
                                importantLockEnabled = appSettings.importantLockEnabled,
                                importantUnlocked = importantUnlocked,
                                onRequestUnlockImportant = {
                                    BiometricVault.authenticate(
                                        context = this@MainActivity,
                                        title = "Unlock ⭐ Important Vault",
                                        subtitle = "Verify with Fingerprint, Face, or Phone PIN",
                                        onSuccess = {
                                            importantUnlocked = true
                                            showToast("⭐ Important unlocked")
                                        },
                                        onFailure = { err -> showToast(err) }
                                    )
                                },
                                onRelockImportant = {
                                    importantUnlocked = false
                                    showToast("⭐ Important vault locked")
                                },
                                onToggleImportantLock = { enable ->
                                    BiometricVault.authenticate(
                                        context = this@MainActivity,
                                        title = if (enable) "Enable ⭐ Important Lock" else "Disable ⭐ Important Lock",
                                        subtitle = if (enable) {
                                            "Verify once to protect your ⭐ Important tab with Fingerprint / PIN"
                                        } else {
                                            "Verify to turn off ⭐ Important tab lock"
                                        },
                                        onSuccess = {
                                            updateSettings(appSettings.copy(importantLockEnabled = enable))
                                            importantUnlocked = true
                                            showToast(
                                                if (enable) "⭐ Important Lock ON (tap Lock anytime or auto-locks on exit)"
                                                else "⭐ Important Lock turned OFF"
                                            )
                                        },
                                        onFailure = { err -> showToast(err) }
                                    )
                                },
                                hasConnectedCloud = driveToken != null || megaSession != null,
                                onUploadPendingDocs = {
                                    when {
                                        driveToken != null && megaSession != null -> showUploadPendingCloudPicker = true
                                        driveToken != null -> uploadPendingDocsToCloud(PendingCloudTarget.DRIVE)
                                        megaSession != null -> uploadPendingDocsToCloud(PendingCloudTarget.MEGA)
                                        else -> showToast("Connect Google Drive or MEGA in Cloud tab first")
                                    }
                                },
                                expiryRemindersEnabled = appSettings.expiryRemindersEnabled,
                                onToggleExpiryReminders = { enable ->
                                    if (!enable) {
                                        updateSettings(appSettings.copy(expiryRemindersEnabled = false))
                                        ExpiryReminderScheduler.syncReminders(this@MainActivity, activeLibraryDocs, false)
                                        showToast("Expiry reminder alerts turned OFF")
                                    } else if (ExpiryReminderScheduler.hasNotificationPermission(this@MainActivity)) {
                                        updateSettings(appSettings.copy(expiryRemindersEnabled = true))
                                        ExpiryReminderScheduler.ensureChannel(this@MainActivity)
                                        ExpiryReminderScheduler.syncReminders(this@MainActivity, activeLibraryDocs, true)
                                        showToast("Expiry reminder alerts turned ON")
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        libraryNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onImportLocalFiles = { importLocalFilesFromManager(it) }
                            )

                            AppTab.DRIVE -> DriveBrowserScreen(
                                accessToken = driveToken,
                                accountInfo = driveAccountInfo,
                                megaSession = megaSession,
                                darkTheme = appSettings.darkTheme,
                                authBusy = driveAuthBusy,
                                authError = driveAuthError,
                                megaAuthBusy = megaAuthBusy,
                                megaAuthError = megaAuthError,
                                megaMfaRequired = megaMfaRequired,
                                onConnectAutomatic = { requestAutomaticDriveAuth() },
                                onConnectManualEmail = { email -> requestManualEmailDriveAuth(email) },
                                onConnectManualToken = { token -> requestManualTokenDriveAuth(token) },
                                onAddDeviceAccount = { openAddDeviceAccountSettings() },
                                onConnectMega = { email, password, mfa ->
                                    requestMegaLogin(email, password, mfa)
                                },
                                onResetMegaMfa = {
                                    megaMfaRequired = false
                                    megaAuthError = null
                                },
                                onSignOutMega = {
                                    MegaCloudService.clearSavedSession(this@MainActivity)
                                    megaSession = null
                                    megaAuthError = null
                                    megaMfaRequired = false
                                    showToast("Signed out of MEGA Cloud")
                                },
                                onMegaSessionExpired = {
                                    MegaCloudService.clearSavedSession(this@MainActivity)
                                    megaSession = null
                                    showToast("MEGA session expired. Please sign in again.")
                                },
                                onOpenSystemDrivePicker = {
                                    editState.resetSession(emptyList())
                                    activeDocId = UUID.randomUUID().toString()
                                    documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                                    documentFolder = DocumentFolders.UNASSIGNED
                                    openedFromLibrary = false
                                    filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                },
                                onCopyFeedback = { msg -> showToast(msg) },
                                onSignOut = {
                                    val oldToken = driveToken
                                    driveToken = null
                                    driveAccountInfo = null
                                    driveAuthError = null
                                    if (appSettings.savedGoogleDriveEmail.isNotEmpty()) {
                                        updateSettings(appSettings.copy(savedGoogleDriveEmail = ""))
                                    }
                                    scope.launch { driveAuthManager.signOut(oldToken) }
                                    showToast("Signed out of Google Drive")
                                },
                                onTokenExpired = {
                                    scope.launch {
                                        val refreshed = trySilentGoogleDriveRefresh(driveToken)
                                        if (refreshed == null) {
                                            driveToken = null
                                            driveAccountInfo = null
                                            showToast("Google Drive session expired. Please sign in again.")
                                        }
                                    }
                                },
                                onImportBitmaps = { title, bmps ->
                                    scope.launch {
                                        editState.resetSession(emptyList())
                                        activeDocId = UUID.randomUUID().toString()
                                        ingestBitmaps(bmps, title, openCrop = bmps.size == 1)
                                    }
                                },
                                onRestoreBackupZipFile = { zipFile, displayName ->
                                    scope.launch {
                                        backupBusy = true
                                        try {
                                            val result = withContext(Dispatchers.IO) {
                                                zipFile.inputStream().use { input ->
                                                    ScanStorage.restoreBackupZip(this@MainActivity, input, appSettings)
                                                }
                                            }
                                            runCatching { zipFile.delete() }
                                            result.restoredSettings?.let { updateSettings(it) }
                                            libraryDocs = withContext(Dispatchers.IO) { ScanStorage.loadLibrary(this@MainActivity) }
                                            showToast("Restored ${result.documentCount} scans (${result.imageCount} images) from $displayName")
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (e: Exception) {
                                            runCatching { zipFile.delete() }
                                            showToast("Cloud restore failed: ${e.message ?: "Invalid backup ZIP"}")
                                        } finally {
                                            backupBusy = false
                                        }
                                    }
                                },
                                onPickDeviceAccount = { requestDeviceAccountPickerAuth() }
                            )

                            AppTab.SETTINGS -> {
                                val activeUpdateTransfer = transferController.items.firstOrNull {
                                    it.id.startsWith("app_update_") &&
                                        (it.status == TransferStatus.RUNNING || it.status == TransferStatus.PAUSED)
                                }
                                SettingsScreen(
                                    settings = appSettings,
                                    onSettingsChange = { next -> updateSettings(next) },
                                    onClearCacheFeedback = { msg -> showToast(msg) },
                                    backupBusy = backupBusy,
                                    onExportBackupZip = {
                                        showBackupBuilderDialog = true
                                    },
                                    onRestoreBackupZip = {
                                        showRestoreSourceDialog = true
                                    },
                                    onOpenQuickStartGuide = {
                                        showQuickStartGuide = true
                                    },
                                    onPickCustomSaveFolder = {
                                        pickCustomSaveFolderLauncher.launch(null)
                                    },
                                    onResetSaveFolder = {
                                        updateSettings(
                                            appSettings.copy(
                                                customSaveTreeUri = "",
                                                customSaveFolderLabel = ""
                                            )
                                        )
                                        showToast("Save folder reset to default (Downloads / Gallery)", durationMs = 3000L)
                                    },
                                    googleDriveEmail = driveAccountInfo?.email.orEmpty().ifBlank { appSettings.savedGoogleDriveEmail },
                                    onSignOutGoogleDrive = {
                                        val oldToken = driveToken
                                        driveToken = null
                                        driveAccountInfo = null
                                        driveAuthError = null
                                        if (appSettings.savedGoogleDriveEmail.isNotEmpty()) {
                                            updateSettings(appSettings.copy(savedGoogleDriveEmail = ""))
                                        }
                                        scope.launch { driveAuthManager.signOut(oldToken) }
                                        showToast("Signed out of Google Drive")
                                    },
                                    megaEmail = megaSession?.email.orEmpty(),
                                    onSignOutMega = {
                                        MegaCloudService.clearSavedSession(this@MainActivity)
                                        megaSession = null
                                        megaAuthError = null
                                        megaMfaRequired = false
                                        showToast("Signed out of MEGA Cloud")
                                    },
                                    onOpenCloudTab = {
                                        activeTab = AppTab.DRIVE
                                    },
                                    onResetHints = {
                                        AppPreferences.resetHintsAndGuide(this@MainActivity)
                                        sessionAutoHintedTabs.clear()
                                        dailyHintResetNonce++
                                        showToast("Hints & Quick Start Guide reset")
                                    },
                                    onResetAllSettings = {
                                        updateSettings(AppPreferences.resetPreferencesPreservingLibrary(appSettings))
                                        showToast("Preferences reset to defaults")
                                    },
                                    updateCheckBusy = updateCheckBusy,
                                    updateDownloadProgress = activeUpdateTransfer?.progress,
                                    readyUpdateTag = readyUpdateInstall?.first?.tagName,
                                    updateStatusText = updateStatusText,
                                    onInstallReadyUpdate = {
                                        if (readyUpdateInstall != null) {
                                            showReadyInstallDialog = true
                                        }
                                    },
                                    onCheckForUpdates = {
                                        if (activeUpdateTransfer != null) {
                                            val pct = if (activeUpdateTransfer.progress >= 0f) {
                                                "${(activeUpdateTransfer.progress * 100f).toInt().coerceIn(0, 100)}%"
                                            } else {
                                                "in progress"
                                            }
                                            showToast("Downloading update ($pct)")
                                            return@SettingsScreen
                                        }
                                        if (updateCheckBusy) return@SettingsScreen
                                        updateCheckBusy = true
                                        updateStatusText = "Checking for updates…"
                                        scope.launch {
                                            val outcome = try {
                                                AppUpdateManager.checkForUpdate(
                                                    this@MainActivity,
                                                    appSettings,
                                                    manualCheck = true
                                                )
                                            } finally {
                                                updateCheckBusy = false
                                            }
                                            when (outcome) {
                                                is UpdateCheckOutcome.Available -> {
                                                    val cachedApk = withContext(Dispatchers.IO) {
                                                        AppUpdateManager.findReadyDownloadedApk(this@MainActivity, outcome.info)
                                                    }
                                                    if (cachedApk != null) {
                                                        readyUpdateInstall = outcome.info to cachedApk
                                                        updateStatusText = "Ready to install: ${outcome.info.tagName}"
                                                        showReadyInstallDialog = true
                                                    } else {
                                                        updateStatusText = "Update available: ${outcome.info.tagName}"
                                                        availableUpdateInfo = outcome.info
                                                    }
                                                }
                                                is UpdateCheckOutcome.UpToDate -> {
                                                    updateStatusText = "Up to date (${outcome.currentVersion})"
                                                    showToast("You're on the latest ${appSettings.updateChannel.label} release")
                                                }
                                                is UpdateCheckOutcome.Disabled -> {
                                                    updateStatusText = outcome.message
                                                    showToast("Select Stable or Beta channel to check updates")
                                                }
                                                is UpdateCheckOutcome.NotConfigured -> {
                                                    updateStatusText = outcome.message
                                                    showToast(outcome.message)
                                                }
                                                is UpdateCheckOutcome.Error -> {
                                                    updateStatusText = outcome.message
                                                    showToast(outcome.message)
                                                }
                                            }
                                        }
                                    },
                                    onImportLocalFiles = { importLocalFilesFromManager(it) }
                                )
                            }
                            }
                            }
                        }

                        // 100% non-interactive, touch-through crystal-sheer hint breeze pill
                        DidYouKnowBreezeToast(
                            activeHint = if (batchController.activeJob == null && batchController.completionNotice == null) {
                                activeDidYouKnowHint
                            } else null,
                            darkTheme = appSettings.darkTheme,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )

                        // Universal workspace batch progress card / top-right minimized bubble / auto-close completion banner
                        WorkspaceBatchProgressOverlay(
                            controller = batchController,
                            darkTheme = appSettings.darkTheme,
                            onRequestNotifyPermissionIfNeeded = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !BatchNotificationHelper.hasPermission(this@MainActivity) &&
                                    !askedBatchNotifPermission
                                ) {
                                    askedBatchNotifPermission = true
                                    batchNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                    }
                    }
                }

                // Float glossy toast near the top below header so it never blocks the document canvas or bottom controls.
                LumenFloatingSnackbarOverlay(
                    controller = toastController,
                    darkTheme = appSettings.darkTheme,
                    bottomPadding = 0.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 60.dp)
                )
                }

                // Lazy 2-Step Backup Builder: ZERO bytes written until destination (Local / Drive / MEGA) is picked!
                if (showBackupBuilderDialog) {
                    val connectedDriveEmail = driveAccountInfo?.email?.ifBlank { null }
                        ?: appSettings.savedGoogleDriveEmail.ifBlank { null }
                    BackupBuilderDialog(
                        allDocuments = libraryDocs,
                        customFolders = appSettings.customFolders,
                        darkTheme = appSettings.darkTheme,
                        driveConnectedEmail = connectedDriveEmail,
                        megaConnectedEmail = megaSession?.email,
                        onDismiss = { showBackupBuilderDialog = false },
                        onConfirmDestination = { chosen, destination ->
                            pendingBackupOptions = chosen
                            showBackupBuilderDialog = false
                            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
                                .format(java.util.Date())
                            val scopeTag = when (chosen.scope) {
                                BackupScope.ALL -> "Backup"
                                BackupScope.IMPORTANT_ONLY -> "Important"
                                BackupScope.CUSTOM_GROUPS -> "Groups"
                            }
                            val fileName = "${AppConstants.folderName(this@MainActivity)}_${scopeTag}_$stamp.zip"
                            val modeTag = if (chosen.compressionMode == BackupCompressionMode.SMART_COMPACT) "Compact" else "Lossless"

                            when (destination) {
                                BackupDestination.LOCAL -> {
                                    // Opens Android folder picker first — ZIP is created ONLY after user chooses location!
                                    exportBackupLauncher.launch(fileName)
                                }

                                BackupDestination.GOOGLE_DRIVE -> {
                                    val launchDriveUpload: (String) -> Unit = { initialToken ->
                                        val exportDir = ScanStorage.exportCacheDir(this@MainActivity)
                                        val tempZip = File(exportDir, fileName)
                                        val uploadId = "backup_gdrive_${System.currentTimeMillis()}"
                                        activeTransferFilePaths.add(tempZip.absolutePath)
                                        transferController.enqueue(
                                            id = uploadId,
                                            title = "Backup → Google Drive/Backups",
                                            subtitle = "Packing $fileName ($modeTag)…",
                                            totalBytes = 0L,
                                            canPauseResume = true,
                                            onCancelCleanup = {
                                                activeTransferFilePaths.remove(tempZip.absolutePath)
                                                runCatching { tempZip.delete() }
                                            }
                                        ) { onProgress ->
                                            backupBusy = true
                                            try {
                                                onProgress(-1f, 0L, "Packing backup ZIP ($modeTag)…")
                                                withContext(Dispatchers.IO) {
                                                    tempZip.outputStream().use { out ->
                                                        ScanStorage.exportBackupZip(this@MainActivity, out, appSettings, chosen)
                                                    }
                                                }
                                                val totalZipBytes = tempZip.length().coerceAtLeast(1L)
                                                onProgress(0f, 0L, "Uploading to LumenScan/Backups…")
                                                val tok = driveToken ?: initialToken
                                                val uploaded = try {
                                                    val backupsFolderId = GoogleDriveService.ensureBackupsFolder(tok)
                                                    GoogleDriveService.uploadPdf(
                                                        token = tok,
                                                        file = tempZip,
                                                        displayName = fileName,
                                                        folderId = backupsFolderId,
                                                        mimeType = "application/zip"
                                                    ) { sent, tot ->
                                                        onProgress(
                                                            sent.toFloat() / tot.coerceAtLeast(1L),
                                                            sent,
                                                            "${PdfUtils.formatBytes(sent)} / ${PdfUtils.formatBytes(totalZipBytes)}"
                                                        )
                                                    }
                                                } catch (_: GoogleDriveService.AuthExpiredException) {
                                                    val refreshed = trySilentGoogleDriveRefresh(tok)
                                                        ?: throw GoogleDriveService.AuthExpiredException()
                                                    val backupsFolderId = GoogleDriveService.ensureBackupsFolder(refreshed)
                                                    GoogleDriveService.uploadPdf(
                                                        token = refreshed,
                                                        file = tempZip,
                                                        displayName = fileName,
                                                        folderId = backupsFolderId,
                                                        mimeType = "application/zip"
                                                    ) { sent, tot ->
                                                        onProgress(
                                                            sent.toFloat() / tot.coerceAtLeast(1L),
                                                            sent,
                                                            "${PdfUtils.formatBytes(sent)} / ${PdfUtils.formatBytes(totalZipBytes)}"
                                                        )
                                                    }
                                                }
                                                showToast("Uploaded ${uploaded.name} to Google Drive · LumenScan/Backups")
                                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                                driveToken = null
                                                throw RuntimeException("Google Drive session expired")
                                            } finally {
                                                backupBusy = false
                                                activeTransferFilePaths.remove(tempZip.absolutePath)
                                                runCatching { tempZip.delete() }
                                            }
                                        }
                                        showToast("Packing & uploading to Drive/Backups — check top-right ring")
                                    }
                                    val tok = driveToken
                                    if (tok != null) launchDriveUpload(tok) else promptDriveAuth(launchDriveUpload)
                                }

                                BackupDestination.MEGA -> {
                                    val launchMegaUpload: (MegaSession) -> Unit = { initialSession ->
                                        val exportDir = ScanStorage.exportCacheDir(this@MainActivity)
                                        val tempZip = File(exportDir, fileName)
                                        val uploadId = "backup_mega_${System.currentTimeMillis()}"
                                        activeTransferFilePaths.add(tempZip.absolutePath)
                                        transferController.enqueue(
                                            id = uploadId,
                                            title = "Backup → MEGA/Backups",
                                            subtitle = "Packing $fileName ($modeTag)…",
                                            totalBytes = 0L,
                                            canPauseResume = true,
                                            onCancelCleanup = {
                                                activeTransferFilePaths.remove(tempZip.absolutePath)
                                                runCatching { tempZip.delete() }
                                            }
                                        ) { onProgress ->
                                            backupBusy = true
                                            try {
                                                onProgress(-1f, 0L, "Packing backup ZIP ($modeTag)…")
                                                withContext(Dispatchers.IO) {
                                                    tempZip.outputStream().use { out ->
                                                        ScanStorage.exportBackupZip(this@MainActivity, out, appSettings, chosen)
                                                    }
                                                }
                                                val totalZipBytes = tempZip.length().coerceAtLeast(1L)
                                                onProgress(0f, 0L, "Uploading to LumenScan/Backups…")
                                                val session = megaSession ?: initialSession
                                                val backupsFolderId = MegaCloudService.ensureBackupsFolder(session)
                                                val uploaded = MegaCloudService.uploadPdf(
                                                    session = session,
                                                    file = tempZip,
                                                    displayName = fileName,
                                                    targetFolderHandle = backupsFolderId,
                                                    mimeType = "application/zip"
                                                ) { sent, tot ->
                                                    onProgress(
                                                        sent.toFloat() / tot.coerceAtLeast(1L),
                                                        sent,
                                                        "${PdfUtils.formatBytes(sent)} / ${PdfUtils.formatBytes(totalZipBytes)}"
                                                    )
                                                }
                                                showToast("Uploaded ${uploaded.name} to MEGA · LumenScan/Backups")
                                            } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                                MegaCloudService.clearSavedSession(this@MainActivity)
                                                megaSession = null
                                                throw RuntimeException("MEGA session expired")
                                            } finally {
                                                backupBusy = false
                                                activeTransferFilePaths.remove(tempZip.absolutePath)
                                                runCatching { tempZip.delete() }
                                            }
                                        }
                                        showToast("Packing & uploading to MEGA/Backups — check top-right ring")
                                    }
                                    val activeMega = megaSession
                                    if (activeMega != null) launchMegaUpload(activeMega) else promptMegaAuth(launchMegaUpload)
                                }
                            }
                        }
                    )
                }

                // Unified Restore Source Picker: Local ZIP vs Cloud LumenScan/Backups (Google Drive / MEGA)
                if (showRestoreSourceDialog) {
                    val connectedDriveEmail = driveAccountInfo?.email?.ifBlank { null }
                        ?: appSettings.savedGoogleDriveEmail.ifBlank { null }
                    RestoreSourceDialog(
                        darkTheme = appSettings.darkTheme,
                        driveConnectedEmail = connectedDriveEmail,
                        megaConnectedEmail = megaSession?.email,
                        onPickLocalZip = {
                            restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        },
                        onLoadCloudBackups = { source ->
                            runCatching {
                                when (source) {
                                    RestoreCloudSource.GOOGLE_DRIVE -> {
                                        val tok = driveToken ?: throw IllegalStateException("Please sign in to Google Drive first.")
                                        val items = try {
                                            GoogleDriveService.listBackupZips(tok)
                                        } catch (_: GoogleDriveService.AuthExpiredException) {
                                            val refreshed = trySilentGoogleDriveRefresh(tok)
                                                ?: throw IllegalStateException("Google Drive session expired. Please sign in again.")
                                            GoogleDriveService.listBackupZips(refreshed)
                                        }
                                        items.map { item ->
                                            CloudBackupOption(
                                                id = item.id,
                                                name = item.name,
                                                sizeBytes = item.sizeBytes,
                                                modifiedLabel = item.modifiedTime.take(10),
                                                source = RestoreCloudSource.GOOGLE_DRIVE,
                                                driveItem = item
                                            )
                                        }
                                    }
                                    RestoreCloudSource.MEGA -> {
                                        val session = megaSession ?: throw IllegalStateException("Please sign in to MEGA Cloud first.")
                                        val nodes = MegaCloudService.listBackupZips(session)
                                        megaBackupNodeCache.clear()
                                        nodes.forEach { megaBackupNodeCache[it.item.id] = it }
                                        nodes.map { node ->
                                            CloudBackupOption(
                                                id = node.item.id,
                                                name = node.item.name,
                                                sizeBytes = node.item.sizeBytes,
                                                modifiedLabel = node.item.modifiedTime.take(10),
                                                source = RestoreCloudSource.MEGA,
                                                driveItem = node.item
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        onSignInAndLoad = { source, onSignedIn ->
                            when (source) {
                                RestoreCloudSource.GOOGLE_DRIVE -> promptDriveAuth { onSignedIn() }
                                RestoreCloudSource.MEGA -> promptMegaAuth { onSignedIn() }
                            }
                        },
                        onSelectCloudBackup = { option ->
                            val exportDir = ScanStorage.exportCacheDir(this@MainActivity)
                            val tempZip = File(exportDir, "restore_${option.name}")
                            val transferId = "restore_cloud_${option.id}"
                            transferController.enqueue(
                                id = transferId,
                                title = "Restoring ${option.name}",
                                subtitle = "Downloading from ${if (option.source == RestoreCloudSource.GOOGLE_DRIVE) "Google Drive" else "MEGA"}…",
                                totalBytes = option.sizeBytes,
                                canPauseResume = true,
                                onCancelCleanup = { runCatching { tempZip.delete() } }
                            ) { onProgress ->
                                backupBusy = true
                                try {
                                    when (option.source) {
                                        RestoreCloudSource.GOOGLE_DRIVE -> {
                                            val tok = driveToken ?: throw RuntimeException("Google Drive not signed in")
                                            try {
                                                GoogleDriveService.downloadFile(tok, option.id, tempZip) { read, tot ->
                                                    val frac = if (tot > 0L) read.toFloat() / tot else -1f
                                                    onProgress(frac, read, "Downloading ${option.name}…")
                                                }
                                            } catch (_: GoogleDriveService.AuthExpiredException) {
                                                val refreshed = trySilentGoogleDriveRefresh(tok)
                                                    ?: throw RuntimeException("Google Drive session expired")
                                                GoogleDriveService.downloadFile(refreshed, option.id, tempZip) { read, tot ->
                                                    val frac = if (tot > 0L) read.toFloat() / tot else -1f
                                                    onProgress(frac, read, "Downloading ${option.name}…")
                                                }
                                            }
                                        }
                                        RestoreCloudSource.MEGA -> {
                                            val session = megaSession ?: throw RuntimeException("MEGA Cloud not signed in")
                                            val node = megaBackupNodeCache[option.id]
                                                ?: MegaCloudService.listBackupZips(session).firstOrNull { it.item.id == option.id }
                                                ?: throw RuntimeException("Backup file no longer found on MEGA")
                                            MegaCloudService.downloadFile(session, node, tempZip) { read, tot ->
                                                val frac = if (tot > 0L) read.toFloat() / tot else -1f
                                                onProgress(frac, read, "Decrypting & downloading…")
                                            }
                                        }
                                    }
                                    onProgress(-1f, option.sizeBytes, "Extracting scans & settings…")
                                    val result = withContext(Dispatchers.IO) {
                                        tempZip.inputStream().use { input ->
                                            ScanStorage.restoreBackupZip(this@MainActivity, input, appSettings)
                                        }
                                    }
                                    result.restoredSettings?.let { updateSettings(it) }
                                    libraryDocs = withContext(Dispatchers.IO) { ScanStorage.loadLibrary(this@MainActivity) }
                                    showToast("Restored ${result.documentCount} scans (${result.imageCount} images) from ${option.name}")
                                } finally {
                                    backupBusy = false
                                    runCatching { tempZip.delete() }
                                }
                            }
                            showToast("Downloading & restoring — check notification panel or top-right ring")
                        },
                        onDismiss = { showRestoreSourceDialog = false }
                    )
                }

                // Startup / Manual Update Available Popup (respects Stable/Beta channel & Skip/Snooze guard)
                availableUpdateInfo?.let { updateInfo ->
                    UpdateAvailableDialog(
                        info = updateInfo,
                        currentVersionLabel = AppUpdateManager.currentVersionLabel(this@MainActivity),
                        darkTheme = appSettings.darkTheme,
                        onDismissLater = {
                            AppPreferences.snoozeUpdateTag(this@MainActivity, updateInfo.tagName)
                            availableUpdateInfo = null
                        },
                        onSkipVersion = {
                            updateSettings(appSettings.copy(skippedUpdateTag = updateInfo.tagName))
                            availableUpdateInfo = null
                            showToast("Skipped ${updateInfo.tagName} — won't prompt again")
                        },
                        onDownloadUpdate = {
                            availableUpdateInfo = null
                            val apkFile = File(
                                AppUpdateManager.updatesDir(this@MainActivity),
                                updateInfo.assetName.ifBlank { "LumenScan-${updateInfo.tagName}.apk" }
                            )
                            updateStatusText = "Downloading ${updateInfo.tagName}…"
                            transferController.enqueue(
                                id = "app_update_${updateInfo.tagName}",
                                title = "Updating to ${updateInfo.tagName}",
                                subtitle = "Downloading ${if (updateInfo.isBeta) "Beta" else "Stable"} APK…",
                                totalBytes = updateInfo.assetSizeBytes,
                                canPauseResume = true,
                                onCancelCleanup = { runCatching { apkFile.delete() } }
                            ) { onProgress ->
                                AppUpdateManager.downloadApk(
                                    context = this@MainActivity,
                                    info = updateInfo,
                                    destFile = apkFile
                                ) { frac, done, _ ->
                                    onProgress(frac, done, "Downloading ${updateInfo.tagName}…")
                                }
                                readyUpdateInstall = updateInfo to apkFile
                                updateStatusText = "Ready to install: ${updateInfo.tagName}"
                                AppUpdateManager.showInstallReadyNotification(this@MainActivity, updateInfo)
                                showReadyInstallDialog = true
                            }
                            showToast("Downloading ${updateInfo.tagName} — check notification panel or Settings pill")
                        }
                    )
                }

                // Ready-to-Install Confirmation Popup
                if (showReadyInstallDialog) {
                    readyUpdateInstall?.let { (info, apkFile) ->
                        val needsPerm = remember(retentionResumeTick, readyUpdateInstall, showReadyInstallDialog) {
                            !AppUpdateManager.canRequestPackageInstalls(this@MainActivity)
                        }
                        UpdateReadyInstallDialog(
                            info = info,
                            darkTheme = appSettings.darkTheme,
                            needsPermission = needsPerm,
                            onInstallNow = {
                                AppUpdateManager.dismissInstallReadyNotification(this@MainActivity)
                                if (!AppUpdateManager.canRequestPackageInstalls(this@MainActivity)) {
                                    runCatching {
                                        startActivity(AppUpdateManager.buildUnknownSourcesSettingsIntent(this@MainActivity))
                                    }
                                    showToast("Enable \"Install unknown apps\" for LumenScan, then tap Install")
                                } else {
                                    showReadyInstallDialog = false
                                    when (AppUpdateManager.launchApkInstallerWithStatus(this@MainActivity, apkFile)) {
                                        AppUpdateManager.ApkInstallResult.LAUNCHED -> Unit
                                        AppUpdateManager.ApkInstallResult.DOWNGRADE_BLOCKED -> {
                                            readyUpdateInstall = null
                                            updateStatusText = "Installed build is already newer than ${info.tagName}"
                                            showToast("Blocked older version — installed build is newer")
                                        }
                                        AppUpdateManager.ApkInstallResult.SIGNATURE_MISMATCH -> {
                                            readyUpdateInstall = null
                                            showToast("Update signing key does not match this app build")
                                        }
                                        AppUpdateManager.ApkInstallResult.INVALID_PACKAGE -> {
                                            readyUpdateInstall = null
                                            showToast("Downloaded APK is invalid or corrupted")
                                        }
                                        AppUpdateManager.ApkInstallResult.MISSING_FILE -> {
                                            readyUpdateInstall = null
                                            showToast("Downloaded APK file is missing — please download again")
                                        }
                                        AppUpdateManager.ApkInstallResult.LAUNCH_FAILED -> {
                                            showToast("Could not open installer for ${info.tagName}")
                                        }
                                    }
                                }
                            },
                            onLater = { showReadyInstallDialog = false }
                        )
                    }
                }

                // Backup Ready -> Local Storage or Cloud (Google Drive / MEGA Cloud) Picker
                readyBackupFile?.let { ready ->
                    val connectedDriveEmail = driveAccountInfo?.email?.ifBlank { null }
                        ?: appSettings.savedGoogleDriveEmail.ifBlank { null }
                    BackupReadyDestinationDialog(
                        ready = ready,
                        darkTheme = appSettings.darkTheme,
                        driveConnectedEmail = connectedDriveEmail,
                        megaConnectedEmail = megaSession?.email,
                        savedLocal = backupSavedLocal,
                        savedDrive = backupSavedDrive,
                        savedMega = backupSavedMega,
                        uploadingTarget = backupUploadTarget,
                        onSaveLocal = {
                            exportBackupLauncher.launch(ready.displayName)
                        },
                        onUploadGoogleDrive = {
                            val backupFile = ready.file
                            val backupName = ready.displayName
                            val totalZipBytes = backupFile.length().coerceAtLeast(1L)
                            val action: (String) -> Unit = { initialToken ->
                                // Dismiss blocking dialog immediately and upload via top-right Transfer Center
                                activeTransferFilePaths.add(backupFile.absolutePath)
                                readyBackupFile = null
                                backupUploadTarget = null
                                val uploadId = "backup_gdrive_${System.currentTimeMillis()}"
                                transferController.enqueue(
                                    id = uploadId,
                                    title = "Backup → Google Drive",
                                    subtitle = backupName,
                                    totalBytes = totalZipBytes,
                                    canPauseResume = true,
                                    onCancelCleanup = {
                                        activeTransferFilePaths.remove(backupFile.absolutePath)
                                    }
                                ) { onProgress ->
                                    try {
                                        val tok = driveToken ?: initialToken
                                        val uploaded = try {
                                            val folderId = GoogleDriveService.ensureLumenScanFolder(tok)
                                            GoogleDriveService.uploadPdf(
                                                token = tok,
                                                file = backupFile,
                                                displayName = backupName,
                                                folderId = folderId,
                                                mimeType = "application/zip"
                                            ) { sent, tot ->
                                                onProgress(sent.toFloat() / tot.coerceAtLeast(1L), sent, backupName)
                                            }
                                        } catch (_: GoogleDriveService.AuthExpiredException) {
                                            val refreshed = trySilentGoogleDriveRefresh(tok)
                                                ?: throw GoogleDriveService.AuthExpiredException()
                                            val folderId = GoogleDriveService.ensureLumenScanFolder(refreshed)
                                            GoogleDriveService.uploadPdf(
                                                token = refreshed,
                                                file = backupFile,
                                                displayName = backupName,
                                                folderId = folderId,
                                                mimeType = "application/zip"
                                            ) { sent, tot ->
                                                onProgress(sent.toFloat() / tot.coerceAtLeast(1L), sent, backupName)
                                            }
                                        }
                                        backupSavedDrive = true
                                        activeTransferFilePaths.remove(backupFile.absolutePath)
                                        showToast("Uploaded ${uploaded.name} (${PdfUtils.formatBytes(totalZipBytes)}) to Google Drive")
                                    } catch (_: GoogleDriveService.AuthExpiredException) {
                                        driveToken = null
                                        throw RuntimeException("Google Drive session expired")
                                    }
                                }
                                showToast("Uploading backup in background — tap top-right progress icon")
                            }
                            val currentToken = driveToken
                            if (currentToken != null) action(currentToken) else promptDriveAuth(action)
                        },
                        onUploadMega = {
                            val backupFile = ready.file
                            val backupName = ready.displayName
                            val totalZipBytes = backupFile.length().coerceAtLeast(1L)
                            val action: (MegaSession) -> Unit = { initialSession ->
                                activeTransferFilePaths.add(backupFile.absolutePath)
                                readyBackupFile = null
                                backupUploadTarget = null
                                val uploadId = "backup_mega_${System.currentTimeMillis()}"
                                transferController.enqueue(
                                    id = uploadId,
                                    title = "Backup → MEGA Cloud",
                                    subtitle = backupName,
                                    totalBytes = totalZipBytes,
                                    canPauseResume = true,
                                    onCancelCleanup = {
                                        activeTransferFilePaths.remove(backupFile.absolutePath)
                                    }
                                ) { onProgress ->
                                    try {
                                        val session = megaSession ?: initialSession
                                        val uploaded = MegaCloudService.uploadPdf(
                                            session = session,
                                            file = backupFile,
                                            displayName = backupName,
                                            mimeType = "application/zip"
                                        ) { sent, tot ->
                                            onProgress(sent.toFloat() / tot.coerceAtLeast(1L), sent, backupName)
                                        }
                                        backupSavedMega = true
                                        activeTransferFilePaths.remove(backupFile.absolutePath)
                                        showToast("Uploaded ${uploaded.name} (${PdfUtils.formatBytes(totalZipBytes)}) to MEGA Cloud")
                                    } catch (_: MegaCloudService.MegaSessionExpiredException) {
                                        MegaCloudService.clearSavedSession(this@MainActivity)
                                        megaSession = null
                                        throw RuntimeException("MEGA session expired")
                                    }
                                }
                                showToast("Uploading backup in background — tap top-right progress icon")
                            }
                            val activeMega = megaSession
                            if (activeMega != null) action(activeMega) else promptMegaAuth(action)
                        },
                        onDismiss = {
                            if (ready.file.absolutePath !in activeTransferFilePaths) {
                                runCatching { ready.file.delete() }
                            }
                            readyBackupFile = null
                            backupSavedLocal = false
                            backupSavedDrive = false
                            backupSavedMega = false
                            backupUploadTarget = null
                        }
                    )
                }

                // Expiry Bin (Recycle Bin) Modal Sheet
                if (showExpiryBinSheet) {
                    ExpiryBinSheet(
                        trashedDocs = trashedLibraryDocs,
                        binValidityDays = appSettings.binValidityDays,
                        darkTheme = appSettings.darkTheme,
                        onRestoreDoc = { docId ->
                            scope.launch(Dispatchers.IO) {
                                val restored = ScanStorage.restoreDocumentsFromTrash(this@MainActivity, listOf(docId))
                                withContext(Dispatchers.Main) { libraryDocs = restored }
                            }
                            showToast("Restored scan to Library")
                        },
                        onRestoreAll = {
                            val ids = trashedLibraryDocs.map { it.id }
                            if (ids.isNotEmpty()) {
                                scope.launch(Dispatchers.IO) {
                                    val restored = ScanStorage.restoreDocumentsFromTrash(this@MainActivity, ids)
                                    withContext(Dispatchers.Main) { libraryDocs = restored }
                                }
                                showToast("Restored ${ids.size} scan(s) to Library")
                            }
                        },
                        onPermanentlyDeleteDoc = { doc ->
                            // Individual Bin delete uses normal confirmation + shredder (no lock screen needed)
                            scope.launch(Dispatchers.IO) {
                                val remaining = ScanStorage.permanentlyDeleteDocuments(this@MainActivity, listOf(doc.id))
                                withContext(Dispatchers.Main) { libraryDocs = remaining }
                            }
                            showToast("Shredded & permanently deleted \"${doc.title}\"")
                        },
                        onEmptyBin = {
                            // Empty Bin ALWAYS requires Android Screen Lock authentication, then shreds all trashed scans!
                            val allTrashIds = trashedLibraryDocs.map { it.id }
                            if (allTrashIds.isNotEmpty()) {
                                requestDeviceCredential(
                                    title = "Authenticate to Empty Bin",
                                    desc = "Verify screen lock to permanently shred all ${allTrashIds.size} trashed scan(s)"
                                ) {
                                    showExpiryBinSheet = false
                                    val paperStackBmp = createSyntheticPaperBitmap(
                                        title = "Expiry Bin (${allTrashIds.size} Scans)",
                                        subtitle = "Permanent Shred · All Trashed Files",
                                        badge = "EMPTY BIN"
                                    )
                                    globalShredTask = paperStackBmp to {
                                        scope.launch(Dispatchers.IO) {
                                            val remaining = ScanStorage.permanentlyDeleteDocuments(this@MainActivity, allTrashIds)
                                            withContext(Dispatchers.Main) { libraryDocs = remaining }
                                        }
                                        showToast("Shredded & emptied Expiry Bin")
                                    }
                                }
                            }
                        },
                        onDismiss = { showExpiryBinSheet = false }
                    )
                }

                // Global Full-Screen Paper Shredder & Dissolve Modal (for authenticated Empty Bin & ⭐ Important deletes)
                val activeGlobalShred = globalShredTask
                if (activeGlobalShred != null) {
                    FullscreenShredderModal(
                        bitmap = activeGlobalShred.first,
                        onFinished = {
                            val action = activeGlobalShred.second
                            globalShredTask = null
                            action()
                        }
                    )
                }

                // Fallback verification dialog when device has no Android Screen Lock configured
                val fallbackCred = fallbackDeletePrompt
                if (fallbackCred != null) {
                    AlertDialog(
                        onDismissRequest = { fallbackDeletePrompt = null },
                        title = { Text(fallbackCred.first) },
                        text = {
                            Column {
                                Text("No Android screen lock is set on this device. Type DELETE to confirm.")
                                OutlinedTextField(
                                    value = fallbackDeleteInput,
                                    onValueChange = { fallbackDeleteInput = it },
                                    placeholder = { Text("Type DELETE") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = fallbackDeleteInput.trim().equals("DELETE", ignoreCase = true),
                                colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                                onClick = {
                                    val action = fallbackCred.second
                                    fallbackDeletePrompt = null
                                    action()
                                }
                            ) {
                                Text("Confirm Delete", color = Color.White)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { fallbackDeletePrompt = null }) { Text("Cancel") }
                        }
                    )
                }

                // Unsaved Scan Draft Recovery Dialog
                val draft = recoverableDraft
                if (draft != null) {
                    AlertDialog(
                        onDismissRequest = { recoverableDraft = null },
                        title = { Text("Restore Unsaved Scan?") },
                        text = {
                            Text("You have an unsaved scan \"${draft.title}\" with ${draft.pages.size} page(s). Would you like to continue editing it?")
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    activeDocId = draft.id
                                    documentTitle = draft.title
                                    documentFolder = draft.folder
                                    documentImportant = draft.isImportant
                                    documentExpiresAt = draft.expiresAt
                                    editState.resetSession(draft.pages, 0)
                                    openedFromLibrary = false
                                    recoverableDraft = null
                                    activeTab = AppTab.SCANNER
                                    scannerStage = ScannerStage.ENHANCE
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                            ) {
                                Text("Restore", color = Color.White)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                scope.launch(Dispatchers.IO) {
                                    ScanStorage.saveDraft(this@MainActivity, null)
                                }
                                recoverableDraft = null
                            }) {
                                Text("Discard")
                            }
                        }
                    )
                }

                // OCR Text Extraction Dialog
                if (showOcrDialog) {
                    OcrTextResultDialog(
                        loading = ocrLoading,
                        extractedText = ocrResultText,
                        layoutResult = ocrLayoutResult,
                        onDismiss = { showOcrDialog = false },
                        onCopiedFeedback = { msg -> showToast(msg) }
                    )
                }

                // Live Word View & Editor (.docx) Dialog
                if (showWordViewDialog) {
                    WordViewDialog(
                        loading = wordViewLoading,
                        progressText = wordViewProgress,
                        wordDocument = wordDocument,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = { showWordViewDialog = false },
                        onUpdateDocument = { updated -> wordDocument = updated },
                        onShareDocxFile = { docxFile -> shareDocxFile(docxFile) },
                        onFeedback = { msg -> showToast(msg) }
                    )
                }

                // E-Signature Placement Dialog (bakes cleanly into both sourcePath & processedPath so filter changes never erase it)
                val sigTargetBmp = signaturePageBitmap
                if (sigTargetBmp != null) {
                    SignatureStampDialog(
                        pageBitmap = sigTargetBmp,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = {
                            signaturePageBitmap = null
                        },
                        onApplyStampedBitmap = { stamped ->
                            signaturePageBitmap = null
                            scope.launch {
                                val outPath = withContext(Dispatchers.IO) {
                                    ScanStorage.saveBitmapFile(this@MainActivity, "signed", stamped, 95)
                                }
                                stamped.recycle()
                                val targetIdx = editState.activePageIndex
                                editState.commitTransformation(
                                    actionLabel = "Add Signature",
                                    nextPages = editState.pages.mapIndexed { idx, p ->
                                        if (idx == targetIdx) {
                                            p.copy(
                                                sourcePath = outPath,
                                                processedPath = outPath,
                                                rotation = 0,
                                                mesh = EdgeMesh.fullFrame(),
                                                filter = FilterMode.ORIGINAL,
                                                brightness = 0f,
                                                contrast = 0f,
                                                sharpness = 0f,
                                                flatbedDewarp = false,
                                                fineStraightenDeg = 0f
                                            )
                                        } else p
                                    }
                                )
                                showToast("Applied E-Signature permanently to page ${targetIdx + 1}")
                            }
                        }
                    )
                }

                // Whiteout & Privacy Redact Brush Dialog (bakes permanently into both sourcePath & processedPath)
                val redactTargetBmp = redactPageBitmap
                if (redactTargetBmp != null) {
                    WhiteoutRedactDialog(
                        pageBitmap = redactTargetBmp,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = {
                            redactPageBitmap = null
                        },
                        onApplyEditedBitmap = { cleaned ->
                            redactPageBitmap = null
                            scope.launch {
                                val outPath = withContext(Dispatchers.IO) {
                                    ScanStorage.saveBitmapFile(this@MainActivity, "redacted", cleaned, 95)
                                }
                                cleaned.recycle()
                                val targetIdx = editState.activePageIndex
                                editState.commitTransformation(
                                    actionLabel = "Privacy Redact / Whiteout",
                                    nextPages = editState.pages.mapIndexed { idx, p ->
                                        if (idx == targetIdx) {
                                            p.copy(
                                                sourcePath = outPath,
                                                processedPath = outPath,
                                                rotation = 0,
                                                mesh = EdgeMesh.fullFrame(),
                                                filter = FilterMode.ORIGINAL,
                                                brightness = 0f,
                                                contrast = 0f,
                                                sharpness = 0f,
                                                flatbedDewarp = false,
                                                fineStraightenDeg = 0f
                                            )
                                        } else p
                                    }
                                )
                                showToast("Applied privacy cleanup permanently to page ${targetIdx + 1}")
                            }
                        }
                    )
                }

                // Cloud Drive Connect Modal (triggered when uploading from Export Hub or Library without an active session)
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
                                onAddDeviceAccount = { openAddDeviceAccountSettings() },
                                onOpenSystemDrivePicker = {
                                    showDriveConnectDialog = false
                                    pendingDriveAction = null
                                    filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                },
                                onCopyFeedback = { msg -> showToast(msg) },
                                onPickDeviceAccount = { requestDeviceAccountPickerAuth() }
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

                // Direct MEGA Cloud Connect Modal (triggered when uploading to MEGA from Export Hub without an active session)
                if (showMegaConnectDialog) {
                    AlertDialog(
                        onDismissRequest = {
                            if (!megaAuthBusy) {
                                showMegaConnectDialog = false
                                pendingMegaAction = null
                                megaMfaRequired = false
                                megaAuthError = null
                            }
                        },
                        text = {
                            MegaConnectPanel(
                                darkTheme = appSettings.darkTheme,
                                authBusy = megaAuthBusy,
                                authError = megaAuthError,
                                mfaRequired = megaMfaRequired,
                                onConnectMega = { email, password, mfa ->
                                    requestMegaLogin(email, password, mfa)
                                },
                                onResetMfa = {
                                    megaMfaRequired = false
                                    megaAuthError = null
                                }
                            )
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(
                                enabled = !megaAuthBusy,
                                onClick = {
                                    showMegaConnectDialog = false
                                    pendingMegaAction = null
                                    megaMfaRequired = false
                                    megaAuthError = null
                                }
                            ) {
                                Text("Close")
                            }
                        }
                    )
                }
                // Import Method Chooser Sheet (Quick Gallery/PDF Picker vs Smart Folder Import Hub)
                if (showImportEntryDialog) {
                    ImportEntryDialog(
                        targetGroup = importTargetGroup,
                        linkedFolderCount = appSettings.linkedFolders.size,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = { showImportEntryDialog = false },
                        onQuickFilePicker = {
                            editState.resetSession(emptyList())
                            activeDocId = UUID.randomUUID().toString()
                            documentTitle = appSettings.defaultDocPrefix.ifBlank { "Scanned Document" }
                            documentFolder = importTargetGroup.ifBlank { DocumentFolders.UNASSIGNED }
                            openedFromLibrary = false
                            filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                        },
                        onOpenFolderHub = {
                            hasAllFilesAccess = FolderImportUtils.hasAllFilesAccess(this@MainActivity)
                            folderHubRefreshNonce++
                            showFolderImportHub = true
                        }
                    )
                }

                // Smart Folder Import Hub (Pinned Folders + Optional Auto-Detected Scan Folders)
                if (showFolderImportHub) {
                    FolderImportHubDialog(
                        initialTargetGroup = importTargetGroup,
                        customFolders = appSettings.customFolders,
                        linkedFolders = appSettings.linkedFolders,
                        hiddenAutoFolders = appSettings.hiddenAutoFolders,
                        importedSourceKeys = appSettings.importedSourceKeys,
                        hasAllFilesAccess = hasAllFilesAccess,
                        refreshNonce = folderHubRefreshNonce,
                        importingBusy = folderImportBusy,
                        importProgressText = folderImportProgressText,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = { showFolderImportHub = false },
                        onLinkNewFolder = { linkFolderLauncher.launch(null) },
                        onUnlinkFolder = { uriStr ->
                            updateSettings(
                                appSettings.copy(
                                    linkedFolders = appSettings.linkedFolders.filterNot { it.treeUri == uriStr }
                                )
                            )
                            showToast("Unlinked folder")
                        },
                        onRequestAllFilesAccess = {
                            runCatching {
                                allFilesAccessLauncher.launch(
                                    FolderImportUtils.buildAllFilesAccessIntent(this@MainActivity)
                                )
                            }.onFailure {
                                showToast("Could not open storage settings")
                            }
                        },
                        onHideAutoFolder = { absPath ->
                            updateSettings(
                                appSettings.copy(
                                    hiddenAutoFolders = (appSettings.hiddenAutoFolders + absPath).distinct()
                                )
                            )
                            showToast("Folder hidden from auto-detect")
                        },
                        onRestoreHiddenAutoFolders = {
                            updateSettings(appSettings.copy(hiddenAutoFolders = emptyList()))
                            folderHubRefreshNonce++
                            showToast("Restored hidden folders")
                        },
                        onImportSelectedFiles = { chosenItems, targetGroup, createGroupIfMissing, directMode ->
                            scope.launch {
                                val count = importExternalFilesIntoLibrary(
                                    items = chosenItems,
                                    targetGroup = targetGroup,
                                    createGroupIfMissing = createGroupIfMissing,
                                    directOriginalMode = directMode
                                )
                                if (count > 0) {
                                    showFolderImportHub = false
                                    activeTab = AppTab.LIBRARY
                                    val modeTag = if (directMode) "Original Quality" else "Enhanced"
                                    showToast("Imported $count doc(s) into \"$targetGroup\" ($modeTag)")
                                } else {
                                    showToast("Could not decode selected file(s)")
                                }
                            }
                        }
                    )
                }

                // Upgraded Share-In Dialog (preserves filenames, picks Target Group, Direct As-Is or Studio)
                if (pendingShareInItems.isNotEmpty()) {
                    ShareInImportDialog(
                        sharedItems = pendingShareInItems,
                        customFolders = appSettings.customFolders,
                        initialGroup = documentFolder,
                        importingBusy = folderImportBusy,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = { pendingShareInItems = emptyList() },
                        onDirectImport = { targetGroup ->
                            val itemsToImport = pendingShareInItems
                            val importedKeys = itemsToImport.map { it.sourceKey }.toSet()
                            scope.launch {
                                val count = importExternalFilesIntoLibrary(
                                    items = itemsToImport,
                                    targetGroup = targetGroup,
                                    createGroupIfMissing = false,
                                    directOriginalMode = true
                                )
                                pendingShareInItems = pendingShareInItems.filterNot { it.sourceKey in importedKeys }
                                activeTab = AppTab.LIBRARY
                                if (count > 0) {
                                    showToast("Imported $count shared doc(s) into \"$targetGroup\"")
                                } else {
                                    showToast("Could not import shared file(s)")
                                }
                            }
                        },
                        onOpenInStudio = { targetGroup ->
                            val itemsToEdit = pendingShareInItems
                            val editKeys = itemsToEdit.map { it.sourceKey }.toSet()
                            pendingShareInItems = pendingShareInItems.filterNot { it.sourceKey in editKeys }
                            scope.launch {
                                val uris = itemsToEdit.mapNotNull { item ->
                                    item.filePath?.takeIf { File(it).exists() }?.let { path -> Uri.fromFile(File(path)) }
                                        ?: item.contentUriString?.let(Uri::parse)
                                }
                                val decoded = decodeUrisDetailed(uris)
                                if (decoded.bitmaps.isNotEmpty()) {
                                    editState.resetSession(emptyList())
                                    val titleHint = FolderImportUtils.cleanTitleFromFilename(
                                        itemsToEdit.first().displayName,
                                        "Shared Scan"
                                    )
                                    val hasPdf = withContext(Dispatchers.IO) { uris.any { isPdfUri(it) } }
                                    ingestBitmaps(
                                        bitmaps = decoded.bitmaps,
                                        titleHint = titleHint,
                                        openCrop = !hasPdf,
                                        folderHint = targetGroup
                                    )
                                } else if (decoded.encryptedPdfCount > 0) {
                                    showToast("Password-protected PDF cannot be imported directly", durationMs = 3200L)
                                } else {
                                    showToast("Could not decode selected file(s)")
                                }
                            }
                        }
                    )
                }

                // Interactive ID Card Composer (Side-by-Side Equal Height vs Top & Bottom + Manual Size)
                val idPair = pendingIdMergePages
                if (idPair != null) {
                    IdCardMergeDialog(
                        card1Path = idPair.first.processedPath,
                        card2Path = idPair.second.processedPath,
                        darkTheme = appSettings.darkTheme,
                        onDismiss = { pendingIdMergePages = null },
                        onConfirmMerge = { cfg ->
                            pendingIdMergePages = null
                            scope.launch {
                                processing = true
                                try {
                                    val firstPage = if (cfg.swapOrder) idPair.second else idPair.first
                                    val secondPage = if (cfg.swapOrder) idPair.first else idPair.second
                                    val mergedPage = withContext(Dispatchers.Default) {
                                        val b1 = ScanStorage.decodeSampledBitmap(firstPage.processedPath, activeMaxDim)
                                            ?: return@withContext null
                                        val b2 = ScanStorage.decodeSampledBitmap(secondPage.processedPath, activeMaxDim)
                                        if (b2 == null) {
                                            b1.recycle()
                                            return@withContext null
                                        }
                                        val merged = PdfUtils.mergeIdCardBitmaps(
                                            front = b1,
                                            back = b2,
                                            sideBySide = cfg.sideBySide,
                                            scalePercent = cfg.scalePercent,
                                            showCutGuides = cfg.showCutGuides
                                        )
                                        b1.recycle()
                                        b2.recycle()
                                        val srcPath = ScanStorage.saveBitmapFile(this@MainActivity, "src", merged, 95)
                                        val outPath = ScanStorage.saveBitmapFile(this@MainActivity, "out", merged, 95)
                                        merged.recycle()
                                        ScanPage(
                                            sourcePath = srcPath,
                                            processedPath = outPath,
                                            mesh = EdgeMesh.fullFrame(),
                                            filter = FilterMode.ORIGINAL,
                                            sharpness = 0f,
                                            flatbedDewarp = false
                                        )
                                    }
                                    if (mergedPage != null) {
                                        editState.commitTransformation(
                                            actionLabel = if (cfg.sideBySide) "Merge ID Side-by-Side" else "Merge ID Stacked",
                                            nextPages = listOf(mergedPage),
                                            nextActiveIndex = 0
                                        )
                                        val modeName = if (cfg.sideBySide) "Side-by-Side" else "Top & Bottom"
                                        showToast("Merged ID Sheet · $modeName (${cfg.scalePercent}%)", durationMs = 3000L)
                                    }
                                } finally {
                                    processing = false
                                }
                            }
                        }
                    )
                }

                // Contextual All-Tips Sheet for the active screen
                if (showContextualHintsSheet) {
                    ContextualHintSheet(
                        context = resolveCurrentHintContext(),
                        darkTheme = appSettings.darkTheme,
                        onOpenFullGuide = {
                            showContextualHintsSheet = false
                            showQuickStartGuide = true
                        },
                        onDismiss = { showContextualHintsSheet = false }
                    )
                }

                // 5-Step Quick Start Guide (auto-shown once on fresh install, replayable anytime from Settings)
                if (showQuickStartGuide) {
                    QuickStartGuideDialog(
                        darkTheme = appSettings.darkTheme,
                        onFinish = {
                            AppPreferences.setQuickStartGuideSeen(this@MainActivity, true)
                            showQuickStartGuide = false
                        }
                    )
                }

                // Cloud destination picker shown when both Google Drive and MEGA are connected.
                if (showUploadPendingCloudPicker) {
                    val pendingCount = activeLibraryDocs.count { it.driveFileId.isNullOrBlank() && it.pages.isNotEmpty() }
                    AlertDialog(
                        onDismissRequest = { showUploadPendingCloudPicker = false },
                        title = { Text("Upload $pendingCount Pending Scan(s)") },
                        text = {
                            Text("Both Google Drive and MEGA Cloud are connected. Choose where to upload your unsynced PDFs.")
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showUploadPendingCloudPicker = false
                                    uploadPendingDocsToCloud(PendingCloudTarget.DRIVE)
                                }
                            ) {
                                Text("Google Drive")
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        showUploadPendingCloudPicker = false
                                        uploadPendingDocsToCloud(PendingCloudTarget.MEGA)
                                    }
                                ) {
                                    Text("MEGA Cloud")
                                }
                                TextButton(onClick = { showUploadPendingCloudPicker = false }) {
                                    Text("Cancel")
                                }
                            }
                        }
                    )
                }

                // Startup Fatal Crash Prompt -> GitHub Inbox
                pendingFatalCrash?.let { fatal ->
                    val repoSlug = remember(appSettings.updateRepoSlug) {
                        AppUpdateManager.resolveRepoSlug(this@MainActivity, appSettings)
                    }
                    UnexpectedCrashReportDialog(
                        entry = fatal,
                        darkTheme = appSettings.darkTheme,
                        hasRepoConfigured = repoSlug.contains('/'),
                        onReportToGitHub = {
                            pendingFatalCrash = null
                            val body = CrashLogger.buildCombinedReport(this@MainActivity, listOf(fatal))
                            val issueTitle = "[FATAL] ${fatal.exceptionType} (${fatal.appVersion})"
                            CrashLogger.sendWebhookReportAsync(
                                context = this@MainActivity,
                                eventType = "fatal_crash_report",
                                title = issueTitle,
                                details = body
                            )
                            CrashLogger.buildGitHubIssueIntent(
                                context = this@MainActivity,
                                settings = appSettings,
                                title = issueTitle,
                                body = body,
                                labels = "bug,crash-report"
                            )?.let { intent ->
                                showToast("Crash log copied — opening GitHub Issues")
                                runCatching { startActivity(intent) }
                            }
                        },
                        onShareOffline = {
                            pendingFatalCrash = null
                            CrashLogger.createShareReportIntent(this@MainActivity, listOf(fatal))?.let { intent ->
                                runCatching { startActivity(Intent.createChooser(intent, "Share Crash Log")) }
                            }
                        },
                        onDismiss = { pendingFatalCrash = null }
                    )
                }

                // One-Time Service / HTTP Error Prompt (deduplicated per version & error code)
                if (pendingFatalCrash == null) {
                    pendingAdminError?.let { adminErr ->
                        val repoSlug = remember(appSettings.updateRepoSlug) {
                            AppUpdateManager.resolveRepoSlug(this@MainActivity, appSettings)
                        }
                        AdminErrorReportDialog(
                            entry = adminErr,
                            darkTheme = appSettings.darkTheme,
                            hasRepoConfigured = repoSlug.contains('/'),
                            onReportToGitHub = {
                                pendingAdminError = null
                                val body = CrashLogger.buildCombinedReport(this@MainActivity, listOf(adminErr))
                                val issueTitle = "[Service] ${adminErr.exceptionType} (${adminErr.appVersion})"
                                CrashLogger.buildGitHubIssueIntent(
                                    context = this@MainActivity,
                                    settings = appSettings,
                                    title = issueTitle,
                                    body = body,
                                    labels = "bug,service-error"
                                )?.let { intent ->
                                    showToast("Error log copied — opening GitHub Issues")
                                    runCatching { startActivity(intent) }
                                }
                            },
                            onDismiss = { pendingAdminError = null }
                        )
                    }
                }

                // First-Open Settings Release Changelog (Stable + Beta) & Stable-Only Author's Note
                if (showReleaseNotesDialog) {
                    val repoSlug = remember(appSettings.updateRepoSlug) {
                        AppUpdateManager.resolveRepoSlug(this@MainActivity, appSettings)
                    }
                    ReleaseChangelogAndAuthorDialog(
                        versionDisplay = AppConstants.versionDisplay(this@MainActivity),
                        channelLabel = AppUpdateManager.currentChannelLabel(this@MainActivity),
                        isBeta = AppUpdateManager.isBetaBuild(this@MainActivity),
                        changelogText = AppUpdateManager.resolveBuildChangelog(this@MainActivity),
                        showAuthorNote = includeAuthorNoteInDialog,
                        darkTheme = appSettings.darkTheme,
                        hasRepoConfigured = repoSlug.contains('/'),
                        onOpenRepo = {
                            showReleaseNotesDialog = false
                            AppUpdateManager.buildOpenRepoIntent(this@MainActivity, appSettings)
                                ?.let { intent -> runCatching { startActivity(intent) } }
                        },
                        onSendFeedback = {
                            showReleaseNotesDialog = false
                            CrashLogger.buildGitHubIssueIntent(
                                context = this@MainActivity,
                                settings = appSettings,
                                title = "[Feedback] LumenScan ${AppConstants.versionDisplay(this@MainActivity)}",
                                body = CrashLogger.buildCombinedReport(this@MainActivity, emptyList()),
                                labels = "enhancement"
                            )?.let { intent -> runCatching { startActivity(intent) } }
                        },
                        onDismiss = { showReleaseNotesDialog = false }
                    )
                }
                }
            }
        }
    }
}
