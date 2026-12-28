package shree.lumenscan.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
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
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import shree.lumenscan.filemanager.LumenFileManagerDialog
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.CustomThemePreset
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.GlossThemeStyle
import shree.lumenscan.model.PageMarginOption
import shree.lumenscan.model.PageOrientationOption
import shree.lumenscan.model.PageSizeOption
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.UpdateChannel
import shree.lumenscan.ui.theme.EmbeddedGrooveDivider
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LocalGradientThemesEnabled
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.ThemePaletteEngine
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.ui.theme.resolveGlossPalette
import shree.lumenscan.utils.AppConstants
import shree.lumenscan.utils.AppIntegrityGuard
import shree.lumenscan.utils.AppPreferences
import shree.lumenscan.utils.AppUpdateManager
import shree.lumenscan.utils.BiometricVault
import shree.lumenscan.utils.CameraResolutionCatalog
import shree.lumenscan.utils.CameraResolutionOption
import shree.lumenscan.utils.CrashLogEntry
import shree.lumenscan.utils.CrashLogger
import shree.lumenscan.utils.CrashSeverity
import shree.lumenscan.utils.DeviceDiagnostics
import shree.lumenscan.utils.FolderImportUtils
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ReleaseChangelogEntry
import shree.lumenscan.utils.ScanStorage
import shree.lumenscan.utils.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class StorageSwapTab(val label: String) {
    FOLDER("Folder"),
    BIN("Expiry Bin"),
    BACKUP("Backup")
}

private enum class DiagnosticsSwapTab(val label: String) {
    HEALTH("Health"),
    LOGS("Logs"),
    UPDATES("Updates")
}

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
    updateDownloadProgress: Float? = null,
    readyUpdateTag: String? = null,
    updateStatusText: String? = null,
    onCheckForUpdates: () -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
    onImportLocalFiles: ((List<java.io.File>) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glossPalette = LocalGlossPalette.current

    val appName = remember(context) { AppConstants.appName(context) }
    val appFolder = remember(context) { AppConstants.folderName(context) }
    val versionDisplay = remember(context) { AppConstants.versionDisplay(context) }
    val deviceSecured = remember(context) { BiometricVault.isDeviceSecured(context) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val pagerState = rememberPagerState(initialPage = 0) { SettingsCategory.entries.size }
    val selectedCategory = SettingsCategory.entries.getOrElse(pagerState.currentPage) { SettingsCategory.ALL }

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
        if (adminUnlocked) shree.lumenscan.drive.GoogleDriveService.getAppSigningSha1(context) ?: "Unavailable" else ""
    }

    var storageSwapTab by rememberSaveable { mutableStateOf(StorageSwapTab.FOLDER) }
    var diagnosticsSwapTab by rememberSaveable { mutableStateOf(DiagnosticsSwapTab.HEALTH) }
    var editingCustomThemeSlot by remember { mutableStateOf<Int?>(null) }
    var showInBuiltFileManager by remember { mutableStateOf(false) }
    var showCreatorNotesPopover by rememberSaveable { mutableStateOf(false) }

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
    val isSearching = normalizedQuery.isNotEmpty()
    val fatalCount = remember(crashLogs) { crashLogs.count { it.severity == CrashSeverity.FATAL } }

    fun toggleExpiryAlerts(enable: Boolean) {
        if (!enable) {
            onSettingsChange(settings.copy(expiryRemindersEnabled = false))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shree.lumenscan.utils.ExpiryReminderScheduler.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onSettingsChange(settings.copy(expiryRemindersEnabled = true))
        }
    }

    val activeCam = remember(cameraOptions, settings.captureResolutionId) {
        if (cameraOptions.isNotEmpty()) {
            CameraResolutionCatalog.resolveSelectedOption(cameraOptions, settings.captureResolutionId)
        } else null
    }

    val activeCustomTheme = remember(settings.activeCustomThemeSlot, settings.customThemes) {
        settings.activeCustomThemeSlot?.let { slot -> settings.customThemes.firstOrNull { it.slotIndex == slot } }
    }
    val activeThemeShortLabel = activeCustomTheme?.name ?: settings.glossThemeStyle.shortLabel
    val activeThemeSubtitle = activeCustomTheme?.let { "Custom DIY multi-gradient theme" }
        ?: "${settings.glossThemeStyle.label} · ${settings.glossThemeStyle.subtitle}"

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun BuiltInThemeOrbCell(style: GlossThemeStyle, compactTiles: Boolean, modifier: Modifier = Modifier) {
        val preview = resolveGlossPalette(
            style = style,
            darkTheme = settings.darkTheme,
            gradientThemes = settings.gradientThemesEnabled
        )
        val isSelected = settings.activeCustomThemeSlot == null && settings.glossThemeStyle == style
        val orbSize = if (compactTiles) 30.dp else 34.dp
        val orbBrush = if (settings.gradientThemesEnabled) {
            Brush.linearGradient(listOf(preview.accent, preview.secondaryGlow, preview.tertiaryGlow))
        } else {
            Brush.linearGradient(listOf(preview.accent, preview.accent))
        }

        Column(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                    onSettingsChange(settings.copy(glossThemeStyle = style, activeCustomThemeSlot = null))
                }
                .testTag("settings_theme_${style.name.lowercase()}")
                .padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(orbSize + 4.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) preview.accent.copy(alpha = 0.20f) else Color.Transparent)
                    .border(
                        width = if (isSelected) 1.5.dp else 0.dp,
                        color = if (isSelected) preview.accent else Color.Transparent,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(orbSize - 2.dp)
                        .clip(CircleShape)
                        .background(orbBrush),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Active theme",
                            tint = ThemePaletteEngine.bestOnColor(preview.accent),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Text(
                text = style.shortLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 9.5.sp
                ),
                color = if (isSelected) {
                    if (settings.darkTheme) preview.accent else preview.accentDeep
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun CustomThemeOrbCell(slotIndex: Int, compactTiles: Boolean, modifier: Modifier = Modifier) {
        val preset = settings.customThemes.firstOrNull { it.slotIndex == slotIndex }
        val isSelected = preset != null && settings.activeCustomThemeSlot == slotIndex
        val preview = preset?.let {
            ThemePaletteEngine.resolveCustomGlossPalette(it, settings.darkTheme, settings.gradientThemesEnabled)
        }
        val orbSize = if (compactTiles) 30.dp else 34.dp

        Column(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = {
                        if (preset == null || isSelected) {
                            editingCustomThemeSlot = slotIndex
                        } else {
                            onSettingsChange(settings.copy(activeCustomThemeSlot = slotIndex))
                        }
                    },
                    onLongClick = { editingCustomThemeSlot = slotIndex }
                )
                .testTag("settings_theme_custom_$slotIndex")
                .padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier.size(orbSize + 4.dp),
                contentAlignment = Alignment.Center
            ) {
                if (preset != null && preview != null) {
                    val orbBrush = if (settings.gradientThemesEnabled) {
                        Brush.linearGradient(
                            listOf(
                                Color(preset.primaryArgb.toInt()),
                                Color(preset.secondaryArgb.toInt()),
                                Color(preset.tertiaryArgb.toInt())
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(
                                Color(preset.primaryArgb.toInt()),
                                Color(preset.primaryArgb.toInt())
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(orbSize + 4.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) preview.accent.copy(alpha = 0.22f) else Color.Transparent)
                            .border(
                                width = if (isSelected) 1.5.dp else 0.dp,
                                color = if (isSelected) preview.accent else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(orbSize - 2.dp)
                                .clip(CircleShape)
                                .background(orbBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Active custom theme",
                                    tint = ThemePaletteEngine.bestOnColor(Color(preset.primaryArgb.toInt())),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(0.6.dp, preview.accent.copy(alpha = 0.65f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Edit custom theme",
                            tint = preview.accentDeep,
                            modifier = Modifier.size(8.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(orbSize - 2.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (settings.darkTheme) 0.50f else 0.62f))
                            .border(
                                width = 0.9.dp,
                                color = glossPalette.accent.copy(alpha = 0.42f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Create DIY theme #${slotIndex + 1}",
                            tint = glossPalette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            Text(
                text = preset?.name?.take(8) ?: "DIY ${slotIndex + 1}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 9.5.sp
                ),
                color = when {
                    isSelected && preview != null -> if (settings.darkTheme) preview.accent else preview.accentDeep
                    preset != null -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    fun ThemeSwatchStrip(compactTiles: Boolean) {
        val allBuiltIns = GlossThemeStyle.entries
        val row1 = allBuiltIns.take(6)
        val row2BuiltIns = allBuiltIns.drop(6).take(2)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                row1.forEach { style ->
                    BuiltInThemeOrbCell(style = style, compactTiles = compactTiles, modifier = Modifier.weight(1f))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                row2BuiltIns.forEach { style ->
                    BuiltInThemeOrbCell(style = style, compactTiles = compactTiles, modifier = Modifier.weight(1f))
                }
                for (slotIdx in 0 until CustomThemePreset.MAX_SLOTS) {
                    CustomThemeOrbCell(slotIndex = slotIdx, compactTiles = compactTiles, modifier = Modifier.weight(1f))
                }
            }
            Text(
                text = "Tap any DIY orb to open color wheel · Tap active or long-press to remix",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    @Composable
    fun ScanDetailsContent(includeToggles: Boolean) {
        if (cameraOptions.isNotEmpty() && activeCam != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = glossPalette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text("Capture Resolution", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    Text(
                        text = "${activeCam.dimensionsLabel} · ${activeCam.approxFileSizeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                CompactGridSwapSelector(
                    options = cameraOptions,
                    selected = activeCam,
                    columns = cameraOptions.size.coerceIn(1, 3),
                    itemLabel = { "${it.tierLabel} ${it.mpShortLabel}" },
                    onSelect = { onSettingsChange(settings.copy(captureResolutionId = it.id)) },
                    darkTheme = settings.darkTheme,
                    testTagPrefix = "settings_cam_res"
                )
            }
        }

        CompactGridSwapSelector(
            label = "Default Clarity Filter",
            options = FilterMode.entries,
            selected = settings.defaultFilter,
            columns = 3,
            itemLabel = { it.label },
            onSelect = { onSettingsChange(settings.copy(defaultFilter = it)) },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_filter"
        )

        if (includeToggles) {
            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            SettingsToggleRow(
                title = "Flatbed Deskew & Dewarp",
                description = "Levels tilted rows and flattens curved paper lines.",
                checked = settings.flatbedDewarp,
                onCheckedChange = { onSettingsChange(settings.copy(flatbedDewarp = it)) },
                icon = Icons.Default.Straighten,
                testTag = "settings_toggle_flatbed"
            )
            if (settings.flatbedDewarp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DewarpMode.entries.forEach { mode ->
                        val isSel = settings.dewarpMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSel) glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.30f else 0.16f)
                                    else glossPalette.surfaceVariant.copy(alpha = 0.50f)
                                )
                                .border(
                                    0.8.dp,
                                    if (isSel) glossPalette.accent.copy(alpha = 0.85f)
                                    else glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.35f else 0.72f),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSettingsChange(settings.copy(dewarpMode = mode)) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.shortLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 10.sp
                                ),
                                color = if (isSel) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            SettingsToggleRow(
                title = "Magnetic Edge Snap",
                description = "Locks crop handles onto detected paper edges.",
                checked = settings.magnetSnapEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(magnetSnapEnabled = it)) },
                icon = Icons.Default.GpsFixed,
                testTag = "settings_toggle_magnet"
            )
            SettingsToggleRow(
                title = "Auto AI Edge Detection",
                description = "Detects paper corners right after capture.",
                checked = settings.autoDetectEdges,
                onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                testTag = "settings_toggle_auto_ai"
            )
        }
    }

    @Composable
    fun PageSetupContent() {
        SegmentedSwapBar(
            label = "Page Size",
            options = PageSizeOption.entries,
            selected = settings.pageSetup.pageSize,
            itemLabel = { it.label },
            onSelect = { onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(pageSize = it))) },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_page_size"
        )
        SegmentedSwapBar(
            label = "Orientation",
            options = PageOrientationOption.entries,
            selected = settings.pageSetup.orientation,
            itemLabel = { it.label },
            onSelect = { onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(orientation = it))) },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_orientation"
        )
        SegmentedSwapBar(
            label = "Page Margins",
            options = PageMarginOption.entries,
            selected = settings.pageSetup.margin,
            itemLabel = { it.label },
            onSelect = { onSettingsChange(settings.copy(pageSetup = settings.pageSetup.copy(margin = it))) },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_margin"
        )
        SegmentedSwapBar(
            label = "Default PDF Quality",
            options = PdfQuality.entries,
            selected = settings.defaultQuality,
            itemLabel = { it.label },
            onSelect = { onSettingsChange(settings.copy(defaultQuality = it)) },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_pdf_quality"
        )

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        val hasCustomSave = settings.customSaveTreeUri.isNotBlank()
        SettingsActionListRow(
            title = "Default Save Location",
            subtitle = if (hasCustomSave) {
                "Custom: ${settings.customSaveFolderLabel.ifBlank { "Selected Folder" }}"
            } else {
                "PDF/ZIP → Downloads/$appFolder · JPG → Pictures/$appFolder"
            },
            icon = Icons.Default.FolderOpen,
            trailingText = if (hasCustomSave) "Change" else "Choose",
            onClick = onPickCustomSaveFolder,
            testTag = "settings_pick_save_folder"
        )
        if (hasCustomSave) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onResetSaveFolder,
                    modifier = Modifier.testTag("settings_reset_save_folder")
                ) {
                    Text("Reset Default Folder")
                }
            }
        }
    }

    @Composable
    fun NamingContent() {
        OutlinedTextField(
            value = settings.defaultDocPrefix,
            onValueChange = { onSettingsChange(settings.copy(defaultDocPrefix = it)) },
            label = { Text("Default Document Title") },
            placeholder = { Text(AppConstants.DEFAULT_DOC_PREFIX) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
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
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_watermark_input")
        )
    }

    @Composable
    fun SecurityContent() {
        SettingsToggleRow(
            title = "Lock Important Vault",
            description = if (deviceSecured) {
                "Require fingerprint, face, or PIN to open Important scans."
            } else {
                "Set a device screen lock in Android Settings to enable."
            },
            checked = settings.importantLockEnabled && deviceSecured,
            enabled = deviceSecured,
            onCheckedChange = { enabled ->
                onSettingsChange(settings.copy(importantLockEnabled = enabled))
            },
            icon = Icons.Default.Lock,
            testTag = "settings_toggle_vault_lock"
        )
        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        CloudAccountStatusRow(
            providerName = "Google Drive",
            accountEmail = googleDriveEmail,
            onDisconnect = onSignOutGoogleDrive,
            onConnect = onOpenCloudTab,
            testTagPrefix = "settings_gdrive"
        )
        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        CloudAccountStatusRow(
            providerName = "MEGA Encrypted Cloud",
            accountEmail = megaEmail,
            onDisconnect = onSignOutMega,
            onConnect = onOpenCloudTab,
            testTagPrefix = "settings_mega"
        )
    }

    @Composable
    fun StorageSwapContent() {
        SegmentedSwapBar(
            options = StorageSwapTab.entries,
            selected = storageSwapTab,
            itemLabel = { it.label },
            onSelect = { storageSwapTab = it },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_storage_swap"
        )

        AnimatedContent(
            targetState = storageSwapTab,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "storageSwapContent"
        ) { activeTab ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (activeTab) {
                    StorageSwapTab.FOLDER -> {
                        val isPublic = storage?.isPublicStorage == true
                        val publicRel = remember(context) { ScanStorage.publicRelativePath(context) }
                        val storageTint = if (isPublic) LumenEmerald else LumenAmber
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(storageTint.copy(alpha = if (settings.darkTheme) 0.12f else 0.08f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = storageTint, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isPublic) "Visible · Internal/$publicRel" else "Hidden App Sandbox",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = storageTint
                                )
                                Text(
                                    text = if (isPublic) {
                                        "Raw ${PdfUtils.formatBytes(storage?.rawBytes ?: 0L)} · Scans ${PdfUtils.formatBytes(storage?.processedBytes ?: 0L)}"
                                    } else {
                                        "${PdfUtils.formatBytes(storage?.scansBytes ?: 0L)} inside private sandbox. Move to DCIM for File Manager access."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (isPublic) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        //eng Open LumenScan's in-built GDrive-style File Manager pointed right at DCIM/Camera/LumenScan.
                                        showInBuiltFileManager = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_open_storage_folder")
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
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
                                    Text(if (cleaningOrphans) "Scanning…" else "Clean Unused", maxLines = 1)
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
                                        else "Finish Moving Remaining Files (${PdfUtils.formatBytes(storage?.pendingSandboxBytes ?: 0L)})",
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
                                Text(
                                    text = if (migratingStorage) "Moving…" else "Move to $publicRel",
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    StorageSwapTab.BIN -> {
                        CompactGridSwapSelector(
                            label = "Expiry Bin Retention",
                            options = listOf(7, 15, 30, 60, 90, 0),
                            selected = settings.binValidityDays,
                            columns = 3,
                            itemLabel = { if (it == 0) "Manual" else "$it Days" },
                            onSelect = { onSettingsChange(settings.copy(binValidityDays = it)) },
                            darkTheme = settings.darkTheme,
                            testTagPrefix = "settings_bin_days"
                        )
                        Text(
                            text = if (settings.binValidityDays > 0) {
                                "Trashed & expired Short-Term scans auto-purge after ${settings.binValidityDays} days."
                            } else {
                                "Manual mode: trashed scans stay until you empty the Bin."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SettingsToggleRow(
                            title = "Expiry Reminder Alerts",
                            description = "Notify 24h before Short-Term scans expire",
                            checked = settings.expiryRemindersEnabled,
                            icon = Icons.Default.Notifications,
                            onCheckedChange = { toggleExpiryAlerts(it) },
                            testTag = "settings_expiry_reminders_toggle"
                        )
                    }

                    StorageSwapTab.BACKUP -> {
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
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                } else {
                                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(5.dp))
                                Text("Backup ZIP", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRestoreBackupZip,
                                enabled = !backupBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_restore_zip_button")
                            ) {
                                Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Restore ZIP", maxLines = 1)
                            }
                        }

                        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                        val cacheLabel = storage?.exportCacheBytes?.let { PdfUtils.formatBytes(it) } ?: "…"
                        SettingsActionListRow(
                            title = if (clearingCache) "Clearing Export Cache…" else "Clear Export Cache",
                            subtitle = "Removes temporary shared PDFs and preview cache",
                            icon = Icons.Default.CleaningServices,
                            trailingText = cacheLabel,
                            enabled = !clearingCache,
                            onClick = {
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
                            testTag = "settings_clear_cache_button"
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun DiagnosticsSwapContent() {
        SegmentedSwapBar(
            options = DiagnosticsSwapTab.entries,
            selected = diagnosticsSwapTab,
            itemLabel = { tab ->
                if (tab == DiagnosticsSwapTab.LOGS && crashLogs.isNotEmpty()) {
                    "Logs (${crashLogs.size})"
                } else {
                    tab.label
                }
            },
            onSelect = { diagnosticsSwapTab = it },
            darkTheme = settings.darkTheme,
            testTagPrefix = "settings_diag_swap"
        )

        AnimatedContent(
            targetState = diagnosticsSwapTab,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "diagSwapContent"
        ) { activeTab ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (activeTab) {
                    DiagnosticsSwapTab.HEALTH -> {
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
                                integrityStatus.isOfficialSealed -> "Official Signed Release · Zero-Ad Seal"
                                else -> "Local Build · Ad-SDK Shield Active"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(sealColor.copy(alpha = if (settings.darkTheme) 0.14f else 0.10f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = sealColor, modifier = Modifier.size(14.dp))
                                Text(
                                    text = sealText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = sealColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    DiagnosticsSwapTab.LOGS -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                            onClearCacheFeedback("Set GitHub Repository under Updates tab first")
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_report_github_inbox")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("GitHub", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val intent = withContext(Dispatchers.IO) {
                                            CrashLogger.createShareReportIntent(context, crashLogs)
                                        }
                                        if (intent != null) {
                                            runCatching {
                                                context.startActivity(Intent.createChooser(intent, "Share $appName Crash Log"))
                                            }
                                        } else {
                                            onClearCacheFeedback("Could not generate crash log file")
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_share_crash_logs")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share", maxLines = 1)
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
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_copy_crash_logs")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { CrashLogger.recordTestLog(context) }
                                        refreshDynamicTelemetry()
                                        onClearCacheFeedback("Logged diagnostic test event")
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_test_crash_log")
                            ) {
                                Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Test", maxLines = 1)
                            }
                            if (crashLogs.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showClearLogsConfirm = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("settings_clear_crash_logs")
                                ) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = LumenRose, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear", color = LumenRose, maxLines = 1)
                                }
                            }
                        }

                        if (crashLogs.isEmpty()) {
                            EmptyCrashLogBanner(darkTheme = settings.darkTheme)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                                        context.startActivity(Intent.createChooser(intent, "Share Crash Entry"))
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
                                                onClearCacheFeedback("Set GitHub Repository under Updates tab first")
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

                    DiagnosticsSwapTab.UPDATES -> {
                        var editingRepo by remember { mutableStateOf(false) }
                        val resolvedRepo = remember(settings.updateRepoSlug) {
                            AppUpdateManager.resolveRepoSlug(context, settings)
                        }
                        var repoDraft by remember(resolvedRepo) { mutableStateOf(resolvedRepo) }

                        SegmentedSwapBar(
                            label = "Update Channel",
                            options = UpdateChannel.entries,
                            selected = settings.updateChannel,
                            itemLabel = { it.label },
                            onSelect = { onSettingsChange(settings.copy(updateChannel = it)) },
                            darkTheme = settings.darkTheme,
                            testTagPrefix = "settings_update_channel"
                        )
                        Text(
                            text = settings.updateChannel.summary,
                            style = MaterialTheme.typography.labelSmall,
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
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(if (updateCheckBusy) "Checking…" else "Check Now", color = Color.White, maxLines = 1)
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
            }
        }
    }

    @Composable
    fun ChangelogAndAuthorContent() {
        val isBetaBuild = remember(context) { AppUpdateManager.isBetaBuild(context) }
        val channelBadge = remember(context) { AppUpdateManager.currentChannelLabel(context) }
        val currentChangelog = remember(context) { AppUpdateManager.resolveBuildChangelog(context) }
        val channelColor = if (isBetaBuild) LumenAmber else LumenEmerald
        val repoForNote = remember(settings.updateRepoSlug) { AppUpdateManager.resolveRepoSlug(context, settings) }
        var showHistory by remember { mutableStateOf(false) }
        var loadingHistory by remember { mutableStateOf(false) }
        var historyList by remember { mutableStateOf<List<ReleaseChangelogEntry>>(emptyList()) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(channelColor.copy(alpha = if (settings.darkTheme) 0.12f else 0.08f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.12f else 0.08f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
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
                        GitHubMarkIcon(tint = glossPalette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                text = "\"Tired of bloated scanner apps forcing ads, watermarks, and paid walls on basic everyday scans — LumenScan is built free, non-profit, and privacy-first for everyone.\"",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (repoForNote.contains('/')) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        AppUpdateManager.buildOpenRepoIntent(context, settings)
                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("settings_creator_star_support")
                ) {
                    Icon(Icons.Default.ThumbUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Star", color = Color.White, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        AppUpdateManager.buildOpenRepoIntent(context, settings)
                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("settings_creator_open_repo")
                ) {
                    GitHubMarkIcon(tint = glossPalette.accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Repo", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        AppUpdateManager.buildOpenRepoIntent(context, settings, "releases")
                            ?.let { intent -> runCatching { context.startActivity(intent) } }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("settings_creator_open_releases")
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("settings_creator_feedback_github")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Inbox", maxLines = 1)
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("settings_toggle_release_changelogs")
                ) {
                    Text(if (showHistory) "Hide Logs" else "Release Logs", maxLines = 1)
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
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                    Text("Loading release changelogs…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (historyList.isEmpty()) {
                Text("No published Stable or Beta release changelogs found yet.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    historyList.forEach { rel ->
                        val relColor = if (rel.isBeta) LumenAmber else LumenEmerald
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(relColor.copy(alpha = if (settings.darkTheme) 0.12f else 0.08f))
                                .padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${rel.tagName} · ${if (rel.isBeta) "BETA" else "STABLE"}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = relColor
                                )
                                if (rel.publishedAt.isNotBlank()) {
                                    Text(rel.publishedAt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(rel.notes.take(450), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun UtilityActionsSheet() {
        val gradientEnabled = LocalGradientThemesEnabled.current
        val sheetBrush = if (gradientEnabled) {
            Brush.verticalGradient(
                listOf(
                    glossPalette.panelTop.copy(alpha = if (settings.darkTheme) 0.84f else 0.88f),
                    glossPalette.panelBottom.copy(alpha = if (settings.darkTheme) 0.74f else 0.74f)
                )
            )
        } else {
            val solid = glossPalette.surfaceBase.copy(alpha = 0.94f)
            Brush.verticalGradient(listOf(solid, solid))
        }
        val rimColor = glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.36f else 0.82f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(sheetBrush)
                .border(0.75.dp, rimColor, RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("settings_section_guide_reset"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingsActionListRow(
                title = "5-Step Quick Start Guide",
                subtitle = "Interactive overview of capture, crop, and export",
                icon = Icons.AutoMirrored.Filled.MenuBook,
                onClick = onOpenQuickStartGuide,
                testTag = "settings_open_quick_start"
            )
            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            SettingsActionListRow(
                title = "Reset Daily Hints",
                subtitle = if (autoHintsActive) "Daily auto-hints active" else "Auto-hints retired · replay anytime",
                icon = Icons.Default.Lightbulb,
                tint = LumenAmber,
                onClick = {
                    onResetHints()
                    autoHintsActive = true
                },
                testTag = "settings_reset_hints"
            )
            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            SettingsActionListRow(
                title = "Reset Preferences",
                subtitle = "Restores theme, scan, and export defaults only",
                icon = Icons.Default.RestartAlt,
                tint = LumenRose,
                onClick = { showResetConfirm = true },
                testTag = "settings_reset_all"
            )
            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            Text(
                text = "$appName $versionDisplay",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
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
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            )
            if (adminUnlocked) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.12f else 0.08f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!isSearching) {
            //eng Keep LumenScan Tools header, Creator Notes + Check Updates pills, and Storage strip pinned across all sub-tabs.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                SettingsHeroBanner(
                    appName = appName,
                    versionDisplay = versionDisplay,
                    darkTheme = settings.darkTheme,
                    storage = storage,
                    crashCount = crashLogs.size,
                    fatalCount = fatalCount,
                    updateCheckBusy = updateCheckBusy,
                    updateDownloadProgress = updateDownloadProgress,
                    readyUpdateTag = readyUpdateTag,
                    updateStatusText = updateStatusText,
                    onOpenCreatorNotes = { showCreatorNotesPopover = true },
                    onCheckUpdatesAction = {
                        if (!readyUpdateTag.isNullOrBlank()) {
                            onInstallReadyUpdate()
                        } else {
                            onCheckForUpdates()
                        }
                    },
                    onJumpToDiagnostics = {
                        scope.launch { pagerState.animateScrollToPage(SettingsCategory.DIAGNOSTICS.ordinal) }
                    },
                    onJumpToStorage = {
                        scope.launch { pagerState.animateScrollToPage(SettingsCategory.STORAGE.ordinal) }
                    },
                    onOpenGitHubRepo = {
                        val intent = AppUpdateManager.buildOpenRepoIntent(context, settings)
                        if (intent != null) {
                            runCatching { context.startActivity(intent) }
                        } else {
                            diagnosticsSwapTab = DiagnosticsSwapTab.UPDATES
                            scope.launch { pagerState.animateScrollToPage(SettingsCategory.DIAGNOSTICS.ordinal) }
                            onClearCacheFeedback("Set GitHub Repository under Updates tab")
                        }
                    }
                )
            }
        }

        if (isSearching) {
            fun matchesQuery(keywords: String): Boolean = keywords.lowercase().contains(normalizedQuery)
            val showScan = matchesQuery("scan camera resolution mp flatbed deskew dewarp magnetic snap edge ai filter clarity")
            val showExport = matchesQuery("page setup size orientation margin pdf quality save location folder downloads pictures")
            val showAppearance = matchesQuery("appearance dark mode light theme style liquid glass neon cyber aurora amethyst title watermark naming")
            val showSecurity = matchesQuery("vault biometric pin fingerprint lock important cloud google drive mega account sign out sync")
            val showStorage = matchesQuery("storage expiry bin trash validity backup restore zip cache clean")
            val showDiagnostics = matchesQuery("crash logger log report error stack trace diagnostics device memory ram abi guide hints reset settings update updates beta stable release version github creator note mission quote release notes")

            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .testTag("settings_list"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showScan) {
                    item(key = "s_scan") {
                        ExpandableSettingsCard(
                            title = "Scan & Camera Engine",
                            summary = "${activeCam?.mpShortLabel ?: "Auto"} · ${settings.defaultFilter.label}",
                            icon = Icons.Default.AutoFixHigh,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_scan"
                        ) { ScanDetailsContent(includeToggles = true) }
                    }
                }
                if (showExport) {
                    item(key = "s_export") {
                        ExpandableSettingsCard(
                            title = "Page Setup & Export",
                            summary = "${settings.pageSetup.pageSize.label} · ${settings.pageSetup.orientation.label} · ${settings.defaultQuality.label}",
                            icon = Icons.Default.Description,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_export"
                        ) { PageSetupContent() }
                    }
                }
                if (showAppearance) {
                    item(key = "s_appearance") {
                        ExpandableSettingsCard(
                            title = "Theme & Document Naming",
                            summary = "$activeThemeShortLabel · ${if (settings.darkTheme) "Dark" else "Light"}",
                            icon = Icons.Default.Palette,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_appearance"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    subtitle = if (settings.gradientThemesEnabled) "Glass" else "Matte",
                                    checked = settings.gradientThemesEnabled,
                                    onCheckedChange = { onSettingsChange(settings.copy(gradientThemesEnabled = it)) },
                                    icon = Icons.Default.AutoAwesome,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_toggle_gradient_themes",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            ThemeSwatchStrip(compactTiles = false)
                            NamingContent()
                        }
                    }
                }
                if (showSecurity) {
                    item(key = "s_security") {
                        ExpandableSettingsCard(
                            title = "Vault & Cloud Accounts",
                            summary = if (settings.importantLockEnabled && deviceSecured) "Vault Locked" else "Unlocked",
                            icon = Icons.Default.Lock,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_security"
                        ) { SecurityContent() }
                    }
                }
                if (showStorage) {
                    item(key = "s_storage") {
                        ExpandableSettingsCard(
                            title = "Storage, Bin & Backup",
                            summary = if (storage?.isPublicStorage == true) "Public Folder" else "App Sandbox",
                            icon = Icons.Default.Storage,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_storage"
                        ) { StorageSwapContent() }
                    }
                }
                if (showDiagnostics) {
                    item(key = "s_diagnostics") {
                        ExpandableSettingsCard(
                            title = "Diagnostics, Logs & Updates",
                            summary = "${crashLogs.size} logs · ${settings.updateChannel.label}",
                            icon = Icons.Default.BugReport,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_diagnostics"
                        ) { DiagnosticsSwapContent() }
                    }
                    item(key = "s_creator_note") {
                        ExpandableSettingsCard(
                            title = "What's New & Author's Note",
                            summary = versionDisplay,
                            icon = Icons.Default.Shield,
                            darkTheme = settings.darkTheme,
                            forceExpanded = true,
                            testTag = "settings_section_creator_note"
                        ) { ChangelogAndAuthorContent() }
                    }
                    item(key = "s_utility") { UtilityActionsSheet() }
                }
                if (!showScan && !showExport && !showAppearance && !showSecurity && !showStorage && !showDiagnostics) {
                    item(key = "no_matches") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("No tools match \"$searchQuery\"", style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text("Clear filter")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
            ) { pageIdx ->
                val cat = SettingsCategory.entries[pageIdx]
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(if (pageIdx == 0) "settings_list" else "settings_page_${cat.name.lowercase()}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (cat) {
                        SettingsCategory.ALL -> {
                            // 2-Column Quick Toggle Matrix (Instant 1-Tap Controls — no wall of descriptions!)
                            item(key = "quick_toggles") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CompactSplitToggleCard(
                                            title = "Deskew",
                                            subtitle = if (settings.flatbedDewarp) "Flatbed On" else "Off",
                                            checked = settings.flatbedDewarp,
                                            onCheckedChange = { onSettingsChange(settings.copy(flatbedDewarp = it)) },
                                            icon = Icons.Default.Straighten,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_toggle_flatbed",
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactSplitToggleCard(
                                            title = "Mag Snap",
                                            subtitle = if (settings.magnetSnapEnabled) "Edge Lock" else "Free Drag",
                                            checked = settings.magnetSnapEnabled,
                                            onCheckedChange = { onSettingsChange(settings.copy(magnetSnapEnabled = it)) },
                                            icon = Icons.Default.GpsFixed,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_toggle_magnet",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CompactSplitToggleCard(
                                            title = "Auto AI",
                                            subtitle = if (settings.autoDetectEdges) "Auto Crop" else "Manual 4-Pt",
                                            checked = settings.autoDetectEdges,
                                            onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                                            icon = Icons.Default.AutoFixHigh,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_toggle_auto_ai",
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactSplitToggleCard(
                                            title = "Expiry Alert",
                                            subtitle = if (settings.expiryRemindersEnabled) "24h Notice" else "Muted",
                                            checked = settings.expiryRemindersEnabled,
                                            onCheckedChange = { toggleExpiryAlerts(it) },
                                            icon = Icons.Default.Notifications,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_expiry_reminders_toggle",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // Instant 1-tap Theme Swatch Bar
                            item(key = "theme_strip") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_section_appearance"),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    ThemeSwatchStrip(compactTiles = true)
                                }
                            }

                            // Expandable Accordions for Deep Controls (Clean 1-line summary pills!)
                            item(key = "acc_scan") {
                                ExpandableSettingsCard(
                                    title = "Camera Resolution & Clarity Filter",
                                    summary = "${activeCam?.let { "${it.tierLabel} ${it.mpShortLabel}" } ?: "Auto"} · ${settings.defaultFilter.label}",
                                    icon = Icons.Default.CameraAlt,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_scan"
                                ) {
                                    ScanDetailsContent(includeToggles = false)
                                }
                            }

                            item(key = "acc_export") {
                                ExpandableSettingsCard(
                                    title = "Page Setup & Save Location",
                                    summary = "${settings.pageSetup.pageSize.label} · ${settings.pageSetup.orientation.label} · ${settings.defaultQuality.label} PDF",
                                    icon = Icons.Default.Description,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_export"
                                ) {
                                    PageSetupContent()
                                }
                            }

                            item(key = "acc_naming") {
                                val wmSummary = if (settings.defaultWatermark.isBlank()) "No watermark" else settings.defaultWatermark
                                ExpandableSettingsCard(
                                    title = "Document Naming & Watermark",
                                    summary = "${settings.defaultDocPrefix.ifBlank { AppConstants.DEFAULT_DOC_PREFIX }} · $wmSummary",
                                    icon = Icons.Default.TextFields,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_naming"
                                ) {
                                    NamingContent()
                                }
                            }

                            item(key = "acc_security") {
                                val connectedCount = listOf(googleDriveEmail, megaEmail).count { it.isNotBlank() }
                                val vaultText = if (settings.importantLockEnabled && deviceSecured) "Vault Locked" else "Unlocked"
                                val cloudText = if (connectedCount == 0) "No cloud linked" else "$connectedCount Cloud linked"
                                ExpandableSettingsCard(
                                    title = "Vault Lock & Cloud Accounts",
                                    summary = "$vaultText · $cloudText",
                                    icon = Icons.Default.Lock,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_security"
                                ) {
                                    SecurityContent()
                                }
                            }

                            item(key = "acc_storage") {
                                val binSummary = if (settings.binValidityDays == 0) "Manual Bin" else "${settings.binValidityDays}d Bin"
                                val locSummary = if (storage?.isPublicStorage == true) "Public Folder" else "Sandbox"
                                ExpandableSettingsCard(
                                    title = "Storage, Bin & Backup ZIP",
                                    summary = "$locSummary · $binSummary",
                                    icon = Icons.Default.Storage,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_storage"
                                ) {
                                    StorageSwapContent()
                                }
                            }

                            item(key = "acc_diagnostics") {
                                val crashLabel = if (crashLogs.isEmpty()) "0 crashes" else "${crashLogs.size} logs"
                                ExpandableSettingsCard(
                                    title = "Diagnostics, Logs & Updates",
                                    summary = "$crashLabel · ${settings.updateChannel.label} channel",
                                    icon = Icons.Default.BugReport,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_diagnostics",
                                    trailingHeaderAction = {
                                        IconButton(
                                            onClick = { refreshDynamicTelemetry() },
                                            modifier = Modifier.testTag("settings_refresh_diagnostics")
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Refresh diagnostics", tint = glossPalette.accent, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                ) {
                                    DiagnosticsSwapContent()
                                }
                            }

                            item(key = "acc_creator_note") {
                                val channelBadge = remember(context) { AppUpdateManager.currentChannelLabel(context) }
                                ExpandableSettingsCard(
                                    title = "What's New & Author's Note",
                                    summary = "$versionDisplay · $channelBadge · Non-Profit",
                                    icon = Icons.Default.Shield,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_creator_note"
                                ) {
                                    ChangelogAndAuthorContent()
                                }
                            }

                            // Clean Unified Action List (No giant cards!)
                            item(key = "utility_list") {
                                UtilityActionsSheet()
                            }
                        }

                        SettingsCategory.SCAN -> {
                            item(key = "cat_scan") {
                                SettingsSectionCard(
                                    title = "Scan & Camera Engine",
                                    subtitle = "Sensor resolution, clarity filter, and capture tweaks",
                                    icon = Icons.Default.AutoFixHigh,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_scan"
                                ) {
                                    ScanDetailsContent(includeToggles = true)
                                }
                            }
                        }

                        SettingsCategory.EXPORT -> {
                            item(key = "cat_export") {
                                SettingsSectionCard(
                                    title = "Page Setup & Export",
                                    subtitle = "Default PDF dimensions, compression, and destination folder",
                                    icon = Icons.Default.Description,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_export"
                                ) {
                                    PageSetupContent()
                                }
                            }
                        }

                        SettingsCategory.APPEARANCE -> {
                            item(key = "cat_appearance") {
                                SettingsSectionCard(
                                    title = "Theme & Naming",
                                    subtitle = activeThemeSubtitle,
                                    icon = Icons.Default.Palette,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_appearance"
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    ThemeSwatchStrip(compactTiles = false)
                                    EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                    NamingContent()
                                }
                            }
                        }

                        SettingsCategory.SECURITY -> {
                            item(key = "cat_security") {
                                SettingsSectionCard(
                                    title = "Vault & Cloud Accounts",
                                    subtitle = "Protect important scans and manage connected cloud drives",
                                    icon = Icons.Default.Lock,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_security"
                                ) {
                                    SecurityContent()
                                }
                            }
                        }

                        SettingsCategory.STORAGE -> {
                            item(key = "cat_storage") {
                                SettingsSectionCard(
                                    title = "Storage, Bin & Backup",
                                    subtitle = "Swap tabs below between Folder, Expiry Bin, and ZIP Backup",
                                    icon = Icons.Default.Storage,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_storage"
                                ) {
                                    StorageSwapContent()
                                }
                            }
                        }

                        SettingsCategory.DIAGNOSTICS -> {
                            item(key = "cat_diag") {
                                SettingsSectionCard(
                                    title = "Diagnostics, Logs & Updates",
                                    subtitle = "Swap between device telemetry, crash traces, and app updates",
                                    icon = Icons.Default.BugReport,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_section_diagnostics",
                                    trailing = {
                                        IconButton(
                                            onClick = { refreshDynamicTelemetry() },
                                            modifier = Modifier.testTag("settings_refresh_diagnostics")
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Refresh diagnostics", tint = glossPalette.accent)
                                        }
                                    }
                                ) {
                                    DiagnosticsSwapContent()
                                }
                            }
                            item(key = "cat_changelog") {
                                ExpandableSettingsCard(
                                    title = "What's New & Author's Note",
                                    summary = "$versionDisplay · Non-Profit Mission",
                                    icon = Icons.Default.Shield,
                                    darkTheme = settings.darkTheme,
                                    initialExpanded = false,
                                    testTag = "settings_section_creator_note"
                                ) {
                                    ChangelogAndAuthorContent()
                                }
                            }
                            item(key = "cat_utility") { UtilityActionsSheet() }
                        }
                    }

                    item(key = "bottom_pad") {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }

        // Bottom Thumb-Zone Floating Settings Controls (Swipe-Synced Category Pills + Floating Search Capsule)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsCategory.entries.forEach { cat ->
                    val isSelected = selectedCategory == cat && !isSearching
                    val label = if (cat == SettingsCategory.DIAGNOSTICS && crashLogs.isNotEmpty()) {
                        "${cat.label} (${crashLogs.size})"
                    } else {
                        cat.label
                    }
                    val pillBg by animateColorAsState(
                        targetValue = when {
                            isSelected -> glossPalette.navPillFill
                            else -> glossPalette.surfaceBase.copy(alpha = if (settings.darkTheme) 0.72f else 0.80f)
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "settingsTabBg_${cat.name}"
                    )
                    val pillBorder by animateColorAsState(
                        targetValue = if (isSelected) {
                            glossPalette.navPillBorder
                        } else {
                            glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.35f else 0.72f)
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "settingsTabBorder_${cat.name}"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            if (settings.darkTheme) glossPalette.accent else glossPalette.accentDeep
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "settingsTabText_${cat.name}"
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(pillBg)
                            .border(if (isSelected) 1.dp else 0.6.dp, pillBorder, CircleShape)
                            .clickable {
                                searchQuery = ""
                                scope.launch { pagerState.animateScrollToPage(cat.ordinal) }
                            }
                            .testTag("settings_category_${cat.name.lowercase()}")
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = textColor,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .floatingGlassDock(
                        darkTheme = settings.darkTheme,
                        cornerRadius = 24.dp,
                        elevation = 8.dp
                    )
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search settings, camera, vault, logs…",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                            modifier = Modifier.size(17.dp)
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

    editingCustomThemeSlot?.let { slotIdx ->
        val existingPreset = settings.customThemes.firstOrNull { it.slotIndex == slotIdx }
        CustomThemeDiyDialog(
            slotIndex = slotIdx,
            existingPreset = existingPreset,
            darkTheme = settings.darkTheme,
            onDismiss = { editingCustomThemeSlot = null },
            onSave = { preset ->
                val updated = (settings.customThemes.filterNot { it.slotIndex == slotIdx } + preset)
                    .sortedBy { it.slotIndex }
                onSettingsChange(
                    settings.copy(
                        customThemes = updated,
                        activeCustomThemeSlot = slotIdx
                    )
                )
                editingCustomThemeSlot = null
                onClearCacheFeedback("Applied DIY theme \"${preset.name}\"")
            },
            onDelete = if (existingPreset != null) {
                {
                    val updated = settings.customThemes.filterNot { it.slotIndex == slotIdx }
                    val nextActive = if (settings.activeCustomThemeSlot == slotIdx) null else settings.activeCustomThemeSlot
                    onSettingsChange(
                        settings.copy(
                            customThemes = updated,
                            activeCustomThemeSlot = nextActive
                        )
                    )
                    editingCustomThemeSlot = null
                    onClearCacheFeedback("Cleared DIY theme slot #${slotIdx + 1}")
                }
            } else null
        )
    }

    //eng In-built GDrive/MEGA-style File Manager dialog opened straight from Settings "Open Folder".
    if (showInBuiltFileManager) {
        LumenFileManagerDialog(
            darkTheme = settings.darkTheme,
            initialDirectory = if (ScanStorage.isUsingPublicStorage(context)) {
                ScanStorage.publicStorageRoot(context)
            } else {
                null
            },
            onDismiss = { showInBuiltFileManager = false },
            onStatusMessage = onClearCacheFeedback,
            onImportFiles = onImportLocalFiles
        )
    }

    if (showCreatorNotesPopover) {
        val changelog = remember(context) { AppUpdateManager.resolveBuildChangelog(context) }
        val channelBadge = remember(context) { AppUpdateManager.currentChannelLabel(context) }
        val hasRepo = remember(context, settings.updateRepoSlug) {
            AppUpdateManager.resolveRepoSlug(context, settings).contains('/')
        }
        CreatorNotesPopoverDialog(
            appName = appName,
            versionDisplay = versionDisplay,
            channelLabel = channelBadge,
            changelog = changelog,
            darkTheme = settings.darkTheme,
            hasRepoConfigured = hasRepo,
            onOpenRepo = {
                showCreatorNotesPopover = false
                AppUpdateManager.buildOpenRepoIntent(context, settings)?.let { intent ->
                    runCatching { context.startActivity(intent) }
                }
            },
            onDismiss = { showCreatorNotesPopover = false }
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
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (connected) Icons.Default.Cloud else Icons.Default.CloudOff,
            contentDescription = null,
            tint = if (connected) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerName,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (connected) accountEmail else "Not connected",
                style = MaterialTheme.typography.labelSmall,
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
