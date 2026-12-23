package com.lumenscan.app.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ThumbUp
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.GlossThemeStyle
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.UpdateChannel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.embeddedWell
import com.lumenscan.app.ui.theme.raisedBevel
import com.lumenscan.app.ui.theme.resolveGlossPalette
import com.lumenscan.app.utils.AppConstants
import com.lumenscan.app.utils.AppIntegrityGuard
import com.lumenscan.app.utils.AppPreferences
import com.lumenscan.app.utils.BiometricVault
import com.lumenscan.app.utils.CameraResolutionCatalog
import com.lumenscan.app.utils.CameraResolutionOption
import com.lumenscan.app.utils.CrashLogEntry
import com.lumenscan.app.utils.CrashLogger
import com.lumenscan.app.utils.CrashSeverity
import com.lumenscan.app.utils.DeviceDiagnostics
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lumenscan.app.utils.AppUpdateManager
import com.lumenscan.app.utils.FolderImportUtils
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import com.lumenscan.app.utils.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onClearCacheFeedback: (String) -> Unit,
    backupBusy: Boolean = false,
    onExportBackupZip: () -> Unit = {},
    onRestoreBackupZip: () -> Unit = {},
    onOpenQuickStartGuide: () -> Unit = {},
    onPickCustomSaveFolder: () -> Unit = {},
    onResetSaveFolder: () -> Unit = {},
    googleDriveEmail: String = "",
    onSignOutGoogleDrive: (() -> Unit)? = null,
    megaEmail: String = "",
    onSignOutMega: (() -> Unit)? = null,
    onOpenCloudTab: (() -> Unit)? = null,
    onResetHints: () -> Unit = {},
    onResetAllSettings: () -> Unit = {},
    updateCheckBusy: Boolean = false,
    updateStatusText: String? = null,
    onCheckForUpdates: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val glossPalette = LocalGlossPalette.current

    val appName = remember(context) { AppConstants.appName(context) }
    val appFolder = remember(context) { AppConstants.folderName(context) }
    val versionDisplay = remember(context) { AppConstants.versionDisplay(context) }
    val deviceSecured = remember(context) { BiometricVault.isDeviceSecured(context) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(SettingsCategory.ALL) }
    var storage by remember { mutableStateOf<StorageBreakdown?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var cameraOptions by remember { mutableStateOf<List<CameraResolutionOption>>(emptyList()) }
    var crashLogs by remember { mutableStateOf<List<CrashLogEntry>>(emptyList()) }
    var diagnostics by remember { mutableStateOf<DeviceDiagnostics?>(null) }
    var autoHintsActive by remember { mutableStateOf(true) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showClearLogsConfirm by remember { mutableStateOf(false) }
    var adminTapCount by remember { mutableIntStateOf(0) }
    var adminUnlocked by rememberSaveable { mutableStateOf(false) }
    val appSha1 = remember(adminUnlocked) {
        if (adminUnlocked) com.lumenscan.app.drive.GoogleDriveService.getAppSigningSha1(context) ?: "Unavailable" else ""
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onSettingsChange(settings.copy(expiryRemindersEnabled = true))
            onClearCacheFeedback("Expiry reminder notifications enabled")
        } else {
            onSettingsChange(settings.copy(expiryRemindersEnabled = false))
            onClearCacheFeedback("Notification permission denied — reminders kept off")
        }
    }

    var migratingStorage by remember { mutableStateOf(false) }
    var cleaningOrphans by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun refreshDynamicTelemetry() {
        scope.launch {
            val (nextStorage, nextLogs, nextDiag, nextHints) = withContext(Dispatchers.IO) {
                Quadruple(
                    ScanStorage.calculateStorageBreakdown(context),
                    CrashLogger.loadLogs(context),
                    CrashLogger.collectDiagnostics(context),
                    AppPreferences.isAutoHintEligible(context)
                )
            }
            storage = nextStorage
            crashLogs = nextLogs
            diagnostics = nextDiag
            autoHintsActive = nextHints
        }
    }

    fun triggerPublicStorageMigration() {
        if (migratingStorage) return
        migratingStorage = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ScanStorage.migrateSandboxToPublic(context)
            }
            refreshDynamicTelemetry()
            migratingStorage = false
            if (result.migrated) {
                onClearCacheFeedback(
                    "Moved ${result.documentCount} scan(s) (${PdfUtils.formatBytes(result.bytesMoved)}) to ${ScanStorage.publicRelativePath(context)}"
                )
            } else if (ScanStorage.isUsingPublicStorage(context)) {
                onClearCacheFeedback("Storage active at ${ScanStorage.publicDisplayPath(context)}")
            }
        }
    }

    val legacyWriteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            triggerPublicStorageMigration()
        } else {
            onClearCacheFeedback("Storage permission needed to use DCIM/Camera/$appFolder")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshDynamicTelemetry()
                if (ScanStorage.isUsingPublicStorage(context)) {
                    scope.launch {
                        val moved = withContext(Dispatchers.IO) {
                            ScanStorage.migrateSandboxToPublic(context)
                        }
                        if (moved.migrated) {
                            refreshDynamicTelemetry()
                            onClearCacheFeedback(
                                "Moved ${moved.imageCount} file(s) to ${ScanStorage.publicRelativePath(context)}"
                            )
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        scope.launch {
            cameraOptions = withContext(Dispatchers.IO) {
                CameraResolutionCatalog.queryBackCameraOptions(context)
            }
        }
        refreshDynamicTelemetry()
    }

    val normalizedQuery = searchQuery.trim().lowercase()
    fun matches(category: SettingsCategory, keywords: String): Boolean {
        val catOk = selectedCategory == SettingsCategory.ALL || selectedCategory == category
        if (!catOk) return false
        if (normalizedQuery.isEmpty()) return true
        return keywords.lowercase().contains(normalizedQuery)
    }

    val showScan = matches(
        SettingsCategory.SCAN,
        "scan camera resolution mp flatbed deskew dewarp magnetic snap edge ai filter clarity"
    )
    val showExport = matches(
        SettingsCategory.EXPORT,
        "page setup size orientation margin pdf quality save location folder downloads pictures"
    )
    val showAppearance = matches(
        SettingsCategory.APPEARANCE,
        "appearance dark mode light theme style liquid glass neon cyber aurora amethyst title watermark naming"
    )
    val showSecurity = matches(
        SettingsCategory.SECURITY,
        "vault biometric pin fingerprint lock important cloud google drive mega account sign out sync"
    )
    val showStorage = matches(
        SettingsCategory.STORAGE,
        "storage expiry bin trash validity backup restore zip cache clean"
    )
    val showDiagnostics = matches(
        SettingsCategory.DIAGNOSTICS,
        "crash logger log report error stack trace diagnostics device memory ram abi guide hints reset settings update updates beta stable release version github creator note mission quote release notes"
    )

    val fatalCount = remember(crashLogs) { crashLogs.count { it.severity == CrashSeverity.FATAL } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .testTag("settings_list"),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Health & Storage Banner
            item(key = "hero") {
                SettingsHeroBanner(
                    appName = appName,
                    versionDisplay = versionDisplay,
                    darkTheme = settings.darkTheme,
                    storage = storage,
                    crashCount = crashLogs.size,
                    fatalCount = fatalCount,
                    onJumpToDiagnostics = {
                        selectedCategory = SettingsCategory.DIAGNOSTICS
                        searchQuery = ""
                    },
                    onJumpToStorage = {
                        selectedCategory = SettingsCategory.STORAGE
                        searchQuery = ""
                    },
                    onOpenGitHubRepo = {
                        val intent = AppUpdateManager.buildOpenRepoIntent(context, settings)
                        if (intent != null) {
                            runCatching { context.startActivity(intent) }
                        } else {
                            selectedCategory = SettingsCategory.DIAGNOSTICS
                            searchQuery = ""
                            onClearCacheFeedback("Set GitHub Repository under App Updates below")
                        }
                    }
                )
            }

            // Search & Category Filters live in the bottom thumb-zone dock below the list

            // 1. Scan & Camera Engine
            if (showScan) {
                item(key = "scan") {
                    SettingsSectionCard(
                        title = "Scan & Camera Engine",
                        subtitle = "Sensor resolution, flatbed straightening, and edge capture",
                        icon = Icons.Default.AutoFixHigh,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_scan"
                    ) {
                        if (cameraOptions.isNotEmpty()) {
                            val activeCam = CameraResolutionCatalog.resolveSelectedOption(
                                cameraOptions,
                                settings.captureResolutionId
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CameraAlt,
                                        contentDescription = null,
                                        tint = glossPalette.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Capture Resolution",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = "${activeCam.tierLabel} · ${activeCam.mpShortLabel} (${activeCam.dimensionsLabel}) · ${activeCam.approxFileSizeLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    cameraOptions.forEach { opt ->
                                        FilterChip(
                                            selected = opt.id == activeCam.id,
                                            onClick = {
                                                onSettingsChange(settings.copy(captureResolutionId = opt.id))
                                            },
                                            label = { Text("${opt.tierLabel} ${opt.mpShortLabel}", maxLines = 1) },
                                            modifier = Modifier.testTag("settings_cam_res_${opt.id}")
                                        )
                                    }
                                }
                            }
                        }

                        SettingsToggleRow(
                            title = "Flatbed Deskew & Dewarp",
                            description = "Levels tilted rows and flattens curved paper lines.",
                            checked = settings.flatbedDewarp,
                            onCheckedChange = { onSettingsChange(settings.copy(flatbedDewarp = it)) },
                            icon = Icons.Default.Straighten,
                            testTag = "settings_toggle_flatbed"
                        )
                        SettingsToggleRow(
                            title = "Magnetic Edge Snap",
                            description = "Locks dragged crop handles onto detected paper edges.",
                            checked = settings.magnetSnapEnabled,
                            onCheckedChange = { onSettingsChange(settings.copy(magnetSnapEnabled = it)) },
                            icon = Icons.Default.GpsFixed,
                            testTag = "settings_toggle_magnet"
                        )
                        SettingsToggleRow(
                            title = "Auto AI Edge Detection",
                            description = "Runs edge detection right after capture. When off, opens with 4 clean corners.",
                            checked = settings.autoDetectEdges,
                            onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                            testTag = "settings_toggle_auto_ai"
                        )
                        SettingsChipRow(
                            label = "Default Clarity Filter",
                            options = FilterMode.entries,
                            selected = settings.defaultFilter,
                            itemLabel = { it.label },
                            onSelect = { onSettingsChange(settings.copy(defaultFilter = it)) },
                            testTagPrefix = "settings_filter"
                        )
                    }
                }
            }

            // 2. Page Setup & Export Defaults
            if (showExport) {
                item(key = "export") {
                    SettingsSectionCard(
                        title = "Page Setup & Export",
                        subtitle = "Default PDF dimensions, compression, and destination folder",
                        icon = Icons.Default.Description,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_export"
                    ) {
                        SettingsChipRow(
                            label = "Page Size",
                            options = PageSizeOption.entries,
                            selected = settings.pageSetup.pageSize,
                            itemLabel = { it.label },
                            onSelect = {
                                onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(pageSize = it)))
                            },
                            testTagPrefix = "settings_page_size"
                        )
                        SettingsChipRow(
                            label = "Orientation",
                            options = PageOrientationOption.entries,
                            selected = settings.pageSetup.orientation,
                            itemLabel = { it.label },
                            onSelect = {
                                onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(orientation = it)))
                            },
                            testTagPrefix = "settings_orientation"
                        )
                        SettingsChipRow(
                            label = "Page Margins",
                            options = PageMarginOption.entries,
                            selected = settings.pageSetup.margin,
                            itemLabel = { it.label },
                            onSelect = {
                                onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(margin = it)))
                            },
                            testTagPrefix = "settings_margin"
                        )
                        SettingsChipRow(
                            label = "Default PDF Quality",
                            options = PdfQuality.entries,
                            selected = settings.defaultQuality,
                            itemLabel = { it.label },
                            onSelect = { onSettingsChange(settings.copy(defaultQuality = it)) },
                            testTagPrefix = "settings_pdf_quality"
                        )

                        val hasCustomSave = settings.customSaveTreeUri.isNotBlank()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .embeddedWell(darkTheme = settings.darkTheme, cornerRadius = 14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.FolderOpen,
                                        contentDescription = null,
                                        tint = glossPalette.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("Default Save Location", style = MaterialTheme.typography.titleSmall)
                                }
                                Text(
                                    text = if (hasCustomSave) {
                                        "Custom folder: ${settings.customSaveFolderLabel.ifBlank { "Selected Folder" }}"
                                    } else {
                                        "PDF/ZIP → Downloads/$appFolder · JPG → Pictures/$appFolder"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onPickCustomSaveFolder,
                                        colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                        modifier = Modifier.testTag("settings_pick_save_folder")
                                    ) {
                                        Text(
                                            text = if (hasCustomSave) "Change Folder" else "Choose Folder",
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                    }
                                    if (hasCustomSave) {
                                        OutlinedButton(
                                            onClick = onResetSaveFolder,
                                            modifier = Modifier.testTag("settings_reset_save_folder")
                                        ) {
                                            Text("Reset Default", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Appearance & Naming
            if (showAppearance) {
                item(key = "appearance") {
                    SettingsSectionCard(
                        title = "Appearance & Naming",
                        subtitle = "Theme style, gradient or solid look, default title, and watermark",
                        icon = Icons.Default.Palette,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_appearance"
                    ) {
                        // 50/50 split row: Dark Mode (left) & Gradient Themes (right)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactSplitToggleCard(
                                title = "Dark Mode",
                                subtitle = if (settings.darkTheme) "Studio Dark" else "Soft Light",
                                checked = settings.darkTheme,
                                onCheckedChange = { onSettingsChange(settings.copy(darkTheme = it)) },
                                icon = if (settings.darkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_toggle_dark_mode",
                                modifier = Modifier.weight(1f)
                            )
                            CompactSplitToggleCard(
                                title = "Gradients",
                                subtitle = if (settings.gradientThemesEnabled) "Smooth Glass" else "Solid Matte",
                                checked = settings.gradientThemesEnabled,
                                onCheckedChange = { onSettingsChange(settings.copy(gradientThemesEnabled = it)) },
                                icon = Icons.Default.AutoAwesome,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_toggle_gradient_themes",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Theme Style",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (settings.gradientThemesEnabled) "Gradient" else "Solid",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = glossPalette.accent
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlossThemeStyle.entries.forEach { style ->
                                    val preview = resolveGlossPalette(
                                        style = style,
                                        darkTheme = settings.darkTheme,
                                        gradientThemes = settings.gradientThemesEnabled
                                    )
                                    val isSelected = settings.glossThemeStyle == style
                                    val swatchShape = RoundedCornerShape(14.dp)
                                    val swatchModifier = if (settings.gradientThemesEnabled) {
                                        Modifier
                                            .weight(1f)
                                            .raisedBevel(
                                                darkTheme = settings.darkTheme,
                                                cornerRadius = 14.dp,
                                                topColor = preview.panelTop,
                                                bottomColor = preview.panelBottom,
                                                accentRim = if (isSelected) preview.accent else preview.rimTop.copy(alpha = 0.55f),
                                                borderWidth = if (isSelected) 1.6.dp else 0.9.dp,
                                                lipDepth = if (isSelected) 2.dp else 1.4.dp
                                            )
                                    } else {
                                        Modifier
                                            .weight(1f)
                                            .clip(swatchShape)
                                            .background(preview.surfaceBase)
                                            .border(
                                                width = if (isSelected) 1.75.dp else 1.dp,
                                                color = if (isSelected) preview.accent else preview.rimTop,
                                                shape = swatchShape
                                            )
                                    }

                                    Box(
                                        modifier = swatchModifier
                                            .clickable {
                                                onSettingsChange(settings.copy(glossThemeStyle = style))
                                            }
                                            .testTag("settings_theme_${style.name.lowercase()}")
                                    ) {
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                val orbModifier = if (settings.gradientThemesEnabled) {
                                                    Modifier
                                                        .size(26.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            Brush.linearGradient(
                                                                listOf(preview.accent, preview.secondaryGlow, preview.tertiaryGlow)
                                                            )
                                                        )
                                                } else {
                                                    Modifier
                                                        .size(26.dp)
                                                        .clip(CircleShape)
                                                        .background(preview.accent)
                                                }
                                                Box(
                                                    modifier = orbModifier,
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (isSelected) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = "Active theme",
                                                            tint = MaterialTheme.colorScheme.onPrimary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = style.shortLabel,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 11.sp
                                                    ),
                                                    color = if (isSelected) preview.accent else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "${settings.glossThemeStyle.label} · ${settings.glossThemeStyle.subtitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedTextField(
                            value = settings.defaultDocPrefix,
                            onValueChange = { onSettingsChange(settings.copy(defaultDocPrefix = it)) },
                            label = { Text("Default Document Title") },
                            placeholder = { Text(AppConstants.DEFAULT_DOC_PREFIX) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_doc_prefix_input")
                        )

                        OutlinedTextField(
                            value = settings.defaultWatermark,
                            onValueChange = { onSettingsChange(settings.copy(defaultWatermark = it)) },
                            label = { Text("Default Privacy Watermark (Optional)") },
                            placeholder = { Text("e.g. FOR VERIFICATION ONLY") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_watermark_input")
                        )
                    }
                }
            }

            // 4. Vault Security & Cloud Accounts
            if (showSecurity) {
                item(key = "security") {
                    SettingsSectionCard(
                        title = "Vault & Cloud Accounts",
                        subtitle = "Protect important scans and manage connected cloud storage",
                        icon = Icons.Default.Lock,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_security"
                    ) {
                        SettingsToggleRow(
                            title = "Lock Important Vault",
                            description = if (deviceSecured) {
                                "Require fingerprint, face, or device PIN to open Important documents."
                            } else {
                                "Set a screen lock PIN, pattern, or fingerprint in Android Settings to enable Vault Lock."
                            },
                            checked = settings.importantLockEnabled && deviceSecured,
                            enabled = deviceSecured,
                            onCheckedChange = { enabled ->
                                onSettingsChange(settings.copy(importantLockEnabled = enabled))
                            },
                            icon = Icons.Default.Lock,
                            testTag = "settings_toggle_vault_lock"
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .embeddedWell(darkTheme = settings.darkTheme, cornerRadius = 14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CloudAccountStatusRow(
                                    providerName = "Google Drive",
                                    accountEmail = googleDriveEmail,
                                    onDisconnect = onSignOutGoogleDrive,
                                    onConnect = onOpenCloudTab,
                                    testTagPrefix = "settings_gdrive"
                                )
                                CloudAccountStatusRow(
                                    providerName = "MEGA Encrypted Cloud",
                                    accountEmail = megaEmail,
                                    onDisconnect = onSignOutMega,
                                    onConnect = onOpenCloudTab,
                                    testTagPrefix = "settings_mega"
                                )
                            }
                        }
                    }
                }
            }

            // 5. Storage, Expiry Bin & Backup
            if (showStorage) {
                item(key = "storage") {
                    SettingsSectionCard(
                        title = "Storage, Bin & Backup",
                        subtitle = "Visible folder control, retention lifecycle, and offline backups",
                        icon = Icons.Default.Storage,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_storage"
                    ) {
                        val isPublic = storage?.isPublicStorage == true
                        val publicRel = remember(context) { ScanStorage.publicRelativePath(context) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .embeddedWell(
                                    darkTheme = settings.darkTheme,
                                    cornerRadius = 14.dp,
                                    tint = if (isPublic) LumenEmerald else LumenAmber
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.FolderOpen,
                                            contentDescription = null,
                                            tint = if (isPublic) LumenEmerald else LumenAmber,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Raw & Scans Folder",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = (if (isPublic) LumenEmerald else LumenAmber).copy(alpha = 0.16f),
                                        border = BorderStroke(
                                            1.dp,
                                            (if (isPublic) LumenEmerald else LumenAmber).copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Text(
                                            text = if (isPublic) "Visible" else "Hidden Sandbox",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isPublic) LumenEmerald else LumenAmber,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isPublic) {
                                        "Internal Storage/$publicRel\nSubfolders: Raw/ (${PdfUtils.formatBytes(storage?.rawBytes ?: 0L)}) · Scans/ (${PdfUtils.formatBytes(storage?.processedBytes ?: 0L)}) · Index/ · Cache/"
                                    } else {
                                        "Currently in hidden app sandbox (${PdfUtils.formatBytes(storage?.scansBytes ?: 0L)}). Enable access to move all raw & processed scans visibly into Internal Storage/$publicRel with zero hiding."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isPublic) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val intent = ScanStorage.buildOpenStorageFolderIntent(context)
                                                val opened = intent != null && runCatching {
                                                    context.startActivity(intent)
                                                    true
                                                }.getOrDefault(false)
                                                if (!opened) {
                                                    onClearCacheFeedback("Open File Manager → Internal Storage/$publicRel")
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_open_storage_folder")
                                        ) {
                                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Open Folder", color = Color.White, maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (cleaningOrphans) return@OutlinedButton
                                                cleaningOrphans = true
                                                scope.launch {
                                                    val (count, freed) = withContext(Dispatchers.IO) {
                                                        ScanStorage.cleanupOrphanedImagesWithBytes(context)
                                                    }
                                                    refreshDynamicTelemetry()
                                                    cleaningOrphans = false
                                                    onClearCacheFeedback(
                                                        if (count > 0) "Removed $count unused raw file(s) (${PdfUtils.formatBytes(freed)})"
                                                        else "No orphaned raw files found"
                                                    )
                                                }
                                            },
                                            enabled = !cleaningOrphans,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_clean_orphans_button")
                                        ) {
                                            Text(
                                                text = if (cleaningOrphans) "Scanning…" else "Clean Unused",
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (storage?.hasPendingSandboxData == true) {
                                        OutlinedButton(
                                            onClick = { triggerPublicStorageMigration() },
                                            enabled = !migratingStorage,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (migratingStorage) "Moving files…"
                                                else "Finish Moving Remaining Sandbox Files (${PdfUtils.formatBytes(storage?.pendingSandboxBytes ?: 0L)})",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                val ok = runCatching {
                                                    context.startActivity(FolderImportUtils.buildAllFilesAccessIntent(context))
                                                    true
                                                }.getOrDefault(false)
                                                if (!ok) {
                                                    onClearCacheFeedback("Enable All files access in Android Settings → Apps → $appName")
                                                }
                                            } else {
                                                legacyWriteLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                            }
                                        },
                                        enabled = !migratingStorage,
                                        colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_move_to_public_storage")
                                    ) {
                                        if (migratingStorage) {
                                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        } else {
                                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Move to $publicRel",
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        SettingsChipRow(
                            label = "Expiry Bin Validity",
                            options = listOf(7, 15, 30, 60, 90, 0),
                            selected = settings.binValidityDays,
                            itemLabel = { if (it == 0) "Manual" else "$it Days" },
                            onSelect = { onSettingsChange(settings.copy(binValidityDays = it)) },
                            testTagPrefix = "settings_bin_days"
                        )
                        Text(
                            text = if (settings.binValidityDays > 0) {
                                "Trashed & expired Short-Term scans auto-purge after ${settings.binValidityDays} days."
                            } else {
                                "Manual mode: trashed scans stay until you empty the Bin."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsToggleRow(
                            title = "Expiry Reminder Alerts",
                            description = "Notify 24h before Short-Term scans move to Expiry Bin",
                            checked = settings.expiryRemindersEnabled,
                            icon = Icons.Default.Notifications,
                            onCheckedChange = { enable ->
                                if (!enable) {
                                    onSettingsChange(settings.copy(expiryRemindersEnabled = false))
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !com.lumenscan.app.utils.ExpiryReminderScheduler.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onSettingsChange(settings.copy(expiryRemindersEnabled = true))
                                }
                            },
                            testTag = "settings_expiry_reminders_toggle"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onExportBackupZip,
                                enabled = !backupBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_backup_zip_button")
                            ) {
                                if (backupBusy) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Backup ZIP", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRestoreBackupZip,
                                enabled = !backupBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_restore_zip_button")
                            ) {
                                Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore ZIP", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                if (clearingCache) return@OutlinedButton
                                clearingCache = true
                                scope.launch {
                                    val freed = withContext(Dispatchers.IO) {
                                        ScanStorage.clearExportCache(context)
                                    }
                                    refreshDynamicTelemetry()
                                    clearingCache = false
                                    onClearCacheFeedback("Cleared ${PdfUtils.formatBytes(freed)} of export cache")
                                }
                            },
                            enabled = !clearingCache,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_clear_cache_button")
                        ) {
                            if (clearingCache) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            val cacheLabel = storage?.exportCacheBytes?.let { " (${PdfUtils.formatBytes(it)})" }.orEmpty()
                            Text("Clear Export Cache$cacheLabel", maxLines = 1)
                        }
                    }
                }
            }

            // 6. Crash Logger, Device Diagnostics & Guide
            if (showDiagnostics) {
                item(key = "diagnostics") {
                    SettingsSectionCard(
                        title = "Crash Logger & Diagnostics",
                        subtitle = "Offline crash capture, stack traces, and live device telemetry",
                        icon = Icons.Default.BugReport,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_diagnostics",
                        trailing = {
                            IconButton(
                                onClick = { refreshDynamicTelemetry() },
                                modifier = Modifier.testTag("settings_refresh_diagnostics")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh diagnostics",
                                    tint = glossPalette.accent
                                )
                            }
                        }
                    ) {
                        diagnostics?.let { diag ->
                            DiagnosticsInfoGrid(diagnostics = diag, darkTheme = settings.darkTheme)
                        }

                        val integrityStatus = remember { AppIntegrityGuard.lastReport }
                        if (integrityStatus != null) {
                            val sealColor = when {
                                integrityStatus.isTampered -> LumenRose
                                integrityStatus.isOfficialSealed -> LumenEmerald
                                else -> glossPalette.accent
                            }
                            val sealText = when {
                                integrityStatus.isTampered -> "Build Integrity Alert: ${integrityStatus.reasons.firstOrNull().orEmpty()}"
                                integrityStatus.isOfficialSealed -> "Official Signed Release · Zero-Ad Seal Verified"
                                else -> "Local / Dev Build · Ad-SDK Shield Active"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .embeddedWell(darkTheme = settings.darkTheme, cornerRadius = 10.dp, tint = sealColor)
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = sealColor, modifier = Modifier.size(15.dp))
                                Text(
                                    text = sealText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = sealColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Crash log toolbar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {

                            Button(
                                onClick = {
                                    scope.launch {
                                        val reportText = withContext(Dispatchers.IO) {
                                            CrashLogger.buildCombinedReport(context, crashLogs)
                                        }
                                        val latest = crashLogs.firstOrNull()
                                        val issueTitle = if (latest != null) {
                                            "[${latest.severity.label}] ${latest.exceptionType} (${AppConstants.versionDisplay(context)})"
                                        } else {
                                            "[Diagnostics] Issue / Feedback (${AppConstants.versionDisplay(context)})"
                                        }
                                        CrashLogger.sendWebhookReportAsync(
                                            context = context,
                                            eventType = "user_diagnostics_report",
                                            title = issueTitle,
                                            details = reportText
                                        )
                                        val intent = CrashLogger.buildGitHubIssueIntent(
                                            context = context,
                                            settings = settings,
                                            title = issueTitle,
                                            body = reportText,
                                            labels = "bug,crash-report"
                                        )
                                        if (intent != null) {
                                            onClearCacheFeedback("Full report copied — opening GitHub Issues")
                                            runCatching { context.startActivity(intent) }
                                        } else {
                                            onClearCacheFeedback("Set GitHub Repository under App Updates first")
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                modifier = Modifier.testTag("settings_report_github_inbox")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Report to GitHub", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val intent = withContext(Dispatchers.IO) {
                                            CrashLogger.createShareReportIntent(context, crashLogs)
                                        }
                                        if (intent != null) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent.createChooser(intent, "Share $appName Crash Log")
                                                )
                                            }
                                        } else {
                                            onClearCacheFeedback("Could not generate crash log file")
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("settings_share_crash_logs")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share Report", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val report = withContext(Dispatchers.IO) {
                                            CrashLogger.buildCombinedReport(context, crashLogs)
                                        }
                                        copyToClipboard(context, "$appName Crash Report", report)
                                        onClearCacheFeedback("Copied full diagnostics report")
                                    }
                                },
                                modifier = Modifier.testTag("settings_copy_crash_logs")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy All", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { CrashLogger.recordTestLog(context) }
                                        refreshDynamicTelemetry()
                                        onClearCacheFeedback("Logged diagnostic test event")
                                    }
                                },
                                modifier = Modifier.testTag("settings_test_crash_log")
                            ) {
                                Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test Log", maxLines = 1)
                            }
                            if (crashLogs.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showClearLogsConfirm = true },
                                    modifier = Modifier.testTag("settings_clear_crash_logs")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteSweep,
                                        contentDescription = null,
                                        tint = LumenRose,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Clear", color = LumenRose, maxLines = 1)
                                }
                            }
                        }

                        if (crashLogs.isEmpty()) {
                            EmptyCrashLogBanner(darkTheme = settings.darkTheme)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                crashLogs.forEach { entry ->
                                    CrashLogEntryCard(
                                        entry = entry,
                                        darkTheme = settings.darkTheme,
                                        onCopy = {
                                            copyToClipboard(context, entry.exceptionType, entry.toReportText())
                                            onClearCacheFeedback("Copied crash entry")
                                        },
                                        onShare = {
                                            scope.launch {
                                                val intent = withContext(Dispatchers.IO) {
                                                    CrashLogger.createShareReportIntent(context, listOf(entry))
                                                }
                                                if (intent != null) {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent.createChooser(intent, "Share Crash Entry")
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onReport = {
                                            val issueTitle = "[${entry.severity.label}] ${entry.exceptionType} (${entry.appVersion})"
                                            val body = CrashLogger.buildCombinedReport(context, listOf(entry))
                                            CrashLogger.sendWebhookReportAsync(
                                                context = context,
                                                eventType = "crash_entry_report",
                                                title = issueTitle,
                                                details = body
                                            )
                                            val intent = CrashLogger.buildGitHubIssueIntent(
                                                context = context,
                                                settings = settings,
                                                title = issueTitle,
                                                body = body,
                                                labels = "bug,crash-report"
                                            )
                                            if (intent != null) {
                                                onClearCacheFeedback("Copied log & opening GitHub Issues")
                                                runCatching { context.startActivity(intent) }
                                            } else {
                                                onClearCacheFeedback("Set GitHub Repository under App Updates first")
                                            }
                                        },
                                        onDelete = {
                                            scope.launch {
                                                val updated = withContext(Dispatchers.IO) {
                                                    CrashLogger.deleteLog(context, entry.id)
                                                }
                                                crashLogs = updated
                                                storage = withContext(Dispatchers.IO) {
                                                    ScanStorage.calculateStorageBreakdown(context)
                                                }
                                                onClearCacheFeedback("Deleted log entry")
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // App Updates Card (Stable / Beta / Off)
                item(key = "app_updates") {
                    var editingRepo by remember { mutableStateOf(false) }
                    val resolvedRepo = remember(settings.updateRepoSlug) {
                        AppUpdateManager.resolveRepoSlug(context, settings)
                    }
                    val currentChannelTag = remember(context) { AppUpdateManager.currentChannelLabel(context) }
                    var repoDraft by remember(resolvedRepo) { mutableStateOf(resolvedRepo) }

                    SettingsSectionCard(
                        title = "App Updates",
                        subtitle = "Installed: $versionDisplay · $currentChannelTag",
                        icon = Icons.Default.SystemUpdate,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_updates"
                    ) {
                        SettingsChipRow(
                            label = "Update Channel",
                            options = UpdateChannel.entries,
                            selected = settings.updateChannel,
                            itemLabel = { it.label },
                            onSelect = { channel ->
                                onSettingsChange(settings.copy(updateChannel = channel))
                            },
                            testTagPrefix = "settings_update_channel"
                        )
                        Text(
                            text = settings.updateChannel.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!updateStatusText.isNullOrBlank()) {
                            Text(
                                text = updateStatusText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = glossPalette.accent
                            )
                        }
                        if (editingRepo || resolvedRepo.isBlank()) {
                            OutlinedTextField(
                                value = repoDraft,
                                onValueChange = { repoDraft = it },
                                label = { Text("GitHub Repository (owner/repo)") },
                                placeholder = { Text("owner/LumenScan") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_update_repo_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        repoDraft = resolvedRepo
                                        editingRepo = false
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Cancel", maxLines = 1) }
                                Button(
                                    onClick = {
                                        onSettingsChange(settings.copy(updateRepoSlug = repoDraft.trim()))
                                        editingRepo = false
                                        onClearCacheFeedback("Saved update repository")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Save Repo", color = Color.White, maxLines = 1) }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onCheckForUpdates,
                                enabled = !updateCheckBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_check_updates_button")
                            ) {
                                if (updateCheckBusy) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (updateCheckBusy) "Checking…" else "Check Now",
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                            if (resolvedRepo.isNotBlank() && !editingRepo) {
                                OutlinedButton(
                                    onClick = { editingRepo = true },
                                    modifier = Modifier.testTag("settings_edit_update_repo")
                                ) {
                                    Text("Source", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // What's New Changelog (Stable + Beta) & Author's Note Card
                item(key = "creator_note") {
                    val isBetaBuild = remember(context) { AppUpdateManager.isBetaBuild(context) }
                    val channelBadge = remember(context) { AppUpdateManager.currentChannelLabel(context) }
                    val currentChangelog = remember(context) { AppUpdateManager.resolveBuildChangelog(context) }
                    val channelColor = if (isBetaBuild) LumenAmber else LumenEmerald
                    var showHistory by remember { mutableStateOf(false) }
                    var loadingHistory by remember { mutableStateOf(false) }
                    var historyList by remember {
                        mutableStateOf<List<com.lumenscan.app.utils.ReleaseChangelogEntry>>(emptyList())
                    }

                    SettingsSectionCard(
                        title = "Changelog & Author's Note",
                        subtitle = "$versionDisplay · $channelBadge · PolyForm Noncommercial",
                        icon = Icons.Default.Shield,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_creator_note"
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .embeddedWell(
                                    darkTheme = settings.darkTheme,
                                    cornerRadius = 14.dp,
                                    tint = channelColor
                                )
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "What's New ($versionDisplay)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = channelColor
                                    )
                                    Text(
                                        text = channelBadge.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = channelColor
                                    )
                                }
                                Text(
                                    text = currentChangelog,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val repoForNote = AppUpdateManager.resolveRepoSlug(context, settings)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .embeddedWell(
                                    darkTheme = settings.darkTheme,
                                    cornerRadius = 14.dp,
                                    tint = glossPalette.accent
                                )
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Author's Note (Non-Profit Mission)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = glossPalette.accent,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (repoForNote.contains('/')) {
                                        IconButton(
                                            onClick = {
                                                AppUpdateManager.buildOpenRepoIntent(context, settings)
                                                    ?.let { intent -> runCatching { context.startActivity(intent) } }
                                            },
                                            modifier = Modifier.testTag("settings_author_github_icon")
                                        ) {
                                            GitHubMarkIcon(
                                                tint = glossPalette.accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "\"Tired of CamScanner, TapScanner, and bloated scanner apps forcing ads, watermarks, and paid walls on basic everyday scans — LumenScan was built strictly free, non-profit, and privacy-first for everyone.\"",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Loving an ad-free scanner? Tap 👍 Star on GitHub to encourage this non-profit project!",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = glossPalette.accent
                                )
                            }
                        }

                        if (repoForNote.contains('/')) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        AppUpdateManager.buildOpenRepoIntent(context, settings)
                                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                    modifier = Modifier.testTag("settings_creator_star_support")
                                ) {
                                    Icon(Icons.Default.ThumbUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Star & Support", color = Color.White, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        AppUpdateManager.buildOpenRepoIntent(context, settings)
                                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                                    },
                                    modifier = Modifier.testTag("settings_creator_open_repo")
                                ) {
                                    GitHubMarkIcon(tint = glossPalette.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("GitHub Repo", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        AppUpdateManager.buildOpenRepoIntent(context, settings, "releases")
                                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                                    },
                                    modifier = Modifier.testTag("settings_creator_open_releases")
                                ) {
                                    Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Releases", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val intent = CrashLogger.buildGitHubIssueIntent(
                                            context = context,
                                            settings = settings,
                                            title = "[Feedback] LumenScan ${AppConstants.versionDisplay(context)}",
                                            body = CrashLogger.buildCombinedReport(context, emptyList()),
                                            labels = "enhancement"
                                        )
                                        if (intent != null) {
                                            runCatching { context.startActivity(intent) }
                                        }
                                    },
                                    modifier = Modifier.testTag("settings_creator_feedback_github")
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("GitHub Inbox", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (showHistory) {
                                            showHistory = false
                                        } else {
                                            showHistory = true
                                            if (historyList.isEmpty() && !loadingHistory) {
                                                loadingHistory = true
                                                scope.launch {
                                                    historyList = AppUpdateManager.fetchRecentChangelogs(context, settings)
                                                    loadingHistory = false
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("settings_toggle_release_changelogs")
                                ) {
                                    Text(
                                        text = if (showHistory) "Hide Logs" else "Release Logs",
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (showHistory) {
                            if (loadingHistory) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Loading Stable & Beta changelogs…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (historyList.isEmpty()) {
                                Text(
                                    text = "No published Stable or Beta release changelogs found yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    historyList.forEach { rel ->
                                        val relColor = if (rel.isBeta) LumenAmber else LumenEmerald
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .embeddedWell(darkTheme = settings.darkTheme, cornerRadius = 12.dp, tint = relColor)
                                                .padding(10.dp)
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${rel.tagName} · ${if (rel.isBeta) "BETA" else "STABLE"}",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = relColor
                                                    )
                                                    if (rel.publishedAt.isNotBlank()) {
                                                        Text(
                                                            text = rel.publishedAt,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = rel.notes.take(450),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Guide, Hints & Reset Card
                item(key = "guide_reset") {
                    SettingsSectionCard(
                        title = "Quick Start & Reset",
                        subtitle = if (autoHintsActive) "Daily auto-hints active" else "Auto-hints retired · replay anytime",
                        icon = Icons.Default.Lightbulb,
                        darkTheme = settings.darkTheme,
                        testTag = "settings_section_guide_reset"
                    ) {
                        Button(
                            onClick = onOpenQuickStartGuide,
                            colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_quick_start")
                        ) {
                            Icon(
                                Icons.Default.MenuBook,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Open 5-Step Quick Start Guide", color = Color.White, maxLines = 1)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onResetHints()
                                    autoHintsActive = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_reset_hints")
                            ) {
                                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = LumenAmber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reset Hints", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showResetConfirm = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_reset_all")
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, tint = LumenRose, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reset Prefs", color = LumenRose, maxLines = 1)
                            }
                        }
                        Text(
                            text = "$appName $versionDisplay",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    if (!adminUnlocked) {
                                        adminTapCount++
                                        if (adminTapCount >= 7) {
                                            adminUnlocked = true
                                            onClearCacheFeedback("Admin developer info unlocked")
                                        } else if (adminTapCount >= 4) {
                                            onClearCacheFeedback("${7 - adminTapCount} taps left for admin info")
                                        }
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                        )
                        if (adminUnlocked) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .embeddedWell(darkTheme = settings.darkTheme, cornerRadius = 12.dp, tint = glossPalette.accent)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Admin · OAuth Signing Info",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = glossPalette.accent
                                    )
                                    TextButton(onClick = { adminUnlocked = false; adminTapCount = 0 }) {
                                        Text("Hide", fontSize = 11.sp)
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            copyToClipboard(context, "Package Name", context.packageName)
                                            onClearCacheFeedback("Copied package name")
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Package", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(context.packageName, style = MaterialTheme.typography.labelSmall, color = glossPalette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy package name", tint = glossPalette.accent, modifier = Modifier.size(16.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            copyToClipboard(context, "APK SHA-1", appSha1)
                                            onClearCacheFeedback("Copied APK SHA-1 fingerprint")
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("APK SHA-1 Fingerprint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(appSha1, style = MaterialTheme.typography.labelSmall, color = glossPalette.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy SHA-1", tint = glossPalette.accent, modifier = Modifier.size(16.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/apis/credentials"))
                                                    .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Open Cloud Console", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (!showScan && !showExport && !showAppearance && !showSecurity && !showStorage && !showDiagnostics) {
                item(key = "no_matches") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("No settings match \"$searchQuery\"", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = {
                                searchQuery = ""
                                selectedCategory = SettingsCategory.ALL
                            }) {
                                Text("Clear filter")
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        // Bottom Thumb-Zone Settings Dock: Category Filter Track + Recessed 3D Search Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .raisedBevel(
                    darkTheme = settings.darkTheme,
                    cornerRadius = 18.dp,
                    topColor = glossPalette.panelTop,
                    bottomColor = glossPalette.panelBottom,
                    accentRim = glossPalette.rimTop,
                    borderWidth = 0.95.dp,
                    lipDepth = 2.dp
                )
                .padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsCategory.entries.forEach { cat ->
                        val isSelected = selectedCategory == cat
                        val label = if (cat == SettingsCategory.DIAGNOSTICS && crashLogs.isNotEmpty()) {
                            "${cat.label} (${crashLogs.size})"
                        } else {
                            cat.label
                        }
                        val textColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                if (settings.darkTheme) Color.White else glossPalette.accentDeep
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            },
                            animationSpec = tween(durationMillis = 200),
                            label = "settingsTabText_${cat.name}"
                        )
                        val indicatorAlpha by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0f,
                            animationSpec = tween(durationMillis = 220),
                            label = "settingsTabIndicator_${cat.name}"
                        )
                        val indicatorWidthFraction by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0.35f,
                            animationSpec = tween(durationMillis = 240),
                            label = "settingsTabWidth_${cat.name}"
                        )
                        Column(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedCategory = cat }
                                .testTag("settings_category_${cat.name.lowercase()}")
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    letterSpacing = if (isSelected) 0.1.sp else 0.sp
                                ),
                                color = textColor,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .width((26f * indicatorWidthFraction).dp)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(glossPalette.accent.copy(alpha = indicatorAlpha))
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (settings.darkTheme) 0.09f else 0.07f))
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .embeddedWell(
                        darkTheme = settings.darkTheme,
                        cornerRadius = 13.dp,
                        accentBorder = if (searchQuery.isNotEmpty()) glossPalette.accent else null
                    )
                    .padding(start = 12.dp, end = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search settings, camera, vault, logs…",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(glossPalette.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_search_input")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.testTag("settings_search_clear")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Preferences?") },
            text = {
                Text("Resets theme, scan, export, and naming defaults. Your saved scans, custom groups, cloud links, and Vault lock stay untouched.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetAllSettings()
                    },
                    modifier = Modifier.testTag("settings_confirm_reset_prefs")
                ) {
                    Text("Reset", color = LumenRose)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearLogsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearLogsConfirm = false },
            title = { Text("Clear All Crash Logs?") },
            text = {
                Text("Permanently deletes all ${crashLogs.size} locally stored crash and diagnostic log entries.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearLogsConfirm = false
                        scope.launch {
                            withContext(Dispatchers.IO) { CrashLogger.clearAll(context) }
                            refreshDynamicTelemetry()
                            onClearCacheFeedback("Cleared crash logs")
                        }
                    },
                    modifier = Modifier.testTag("settings_confirm_clear_logs")
                ) {
                    Text("Clear All", color = LumenRose)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CloudAccountStatusRow(
    providerName: String,
    accountEmail: String,
    onDisconnect: (() -> Unit)?,
    onConnect: (() -> Unit)?,
    testTagPrefix: String
) {
    val connected = accountEmail.isNotBlank()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (connected) Icons.Default.Cloud else Icons.Default.CloudOff,
            contentDescription = null,
            tint = if (connected) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (connected) accountEmail else "Not connected",
                style = MaterialTheme.typography.bodySmall,
                color = if (connected) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (connected && onDisconnect != null) {
            TextButton(
                onClick = onDisconnect,
                modifier = Modifier.testTag("${testTagPrefix}_disconnect")
            ) {
                Text("Sign Out", color = LumenRose)
            }
        } else if (!connected && onConnect != null) {
            TextButton(
                onClick = onConnect,
                modifier = Modifier.testTag("${testTagPrefix}_connect")
            ) {
                Text("Manage")
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
