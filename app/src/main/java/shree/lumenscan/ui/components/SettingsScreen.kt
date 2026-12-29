package shree.lumenscan.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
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
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.automirrored.filled.ViewList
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
import shree.lumenscan.ui.theme.GlossyThumbBackButton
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

// 5-group priority-based Settings architecture (zero nested swap tabs).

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
    var openCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val openCategory = remember(openCategoryName) {
        openCategoryName?.let { name -> SettingsCategory.entries.firstOrNull { it.name == name } }
    }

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
        // Priority 1: Default Filter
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

        // Priority 2: Capture Resolution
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

        if (includeToggles) {
            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            // Priority 3: Dewarp Mode (Off / Smart 5-10% / AI Brain + Pro 1 Roll & Pro 2 Lines)
            Text(
                text = "Dewarp Engine Mode",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            val primaryModes = listOf(DewarpMode.PLANAR, DewarpMode.AUTO, DewarpMode.AI_BRAIN)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                primaryModes.forEach { mode ->
                    val isSel = settings.dewarpMode == mode && (mode == DewarpMode.PLANAR || settings.flatbedDewarp)
                    val label = when (mode) {
                        DewarpMode.PLANAR -> "Off (2D)"
                        DewarpMode.AUTO -> "Smart 5–10%"
                        DewarpMode.AI_BRAIN -> "AI Brain"
                        else -> mode.shortLabel
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSel) glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.28f else 0.16f)
                                else glossPalette.surfaceVariant.copy(alpha = 0.48f)
                            )
                            .border(
                                if (isSel) 1.dp else 0.7.dp,
                                if (isSel) glossPalette.accent else glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.34f else 0.70f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSettingsChange(
                                    settings.copy(
                                        flatbedDewarp = mode != DewarpMode.PLANAR,
                                        dewarpMode = mode
                                    )
                                )
                            }
                            .testTag("settings_dewarp_${mode.name.lowercase()}")
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp
                            ),
                            color = if (isSel) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(DewarpMode.CYLINDER, DewarpMode.TEXTLINE).forEach { mode ->
                    val isSel = settings.flatbedDewarp && settings.dewarpMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (isSel) glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.26f else 0.15f)
                                else glossPalette.surfaceVariant.copy(alpha = 0.32f)
                            )
                            .border(
                                0.7.dp,
                                if (isSel) glossPalette.accent.copy(alpha = 0.85f)
                                else glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.28f else 0.60f),
                                RoundedCornerShape(9.dp)
                            )
                            .clickable {
                                onSettingsChange(settings.copy(flatbedDewarp = true, dewarpMode = mode))
                            }
                            .testTag("settings_dewarp_${mode.name.lowercase()}")
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp
                            ),
                            color = if (isSel) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = if (!settings.flatbedDewarp) DewarpMode.PLANAR.summary else settings.dewarpMode.summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            // Priority 4: Optional AI Brain Pack (Download / Import / Manage / Delete)
            AiBrainPackSection(
                settings = settings,
                onSettingsChange = onSettingsChange,
                onFeedback = onClearCacheFeedback
            )

            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
            // Priority 5: Auto-Capture & Edge Assist
            SettingsToggleRow(
                title = "Auto-Capture Edge Detection",
                description = "Detects paper corners right after capture automatically.",
                checked = settings.autoDetectEdges,
                onCheckedChange = { onSettingsChange(settings.copy(autoDetectEdges = it)) },
                icon = Icons.Default.AutoFixHigh,
                testTag = "settings_toggle_auto_ai"
            )
            SettingsToggleRow(
                title = "Magnetic Edge Snap",
                description = "Locks crop handles onto detected paper edges.",
                checked = settings.magnetSnapEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(magnetSnapEnabled = it)) },
                icon = Icons.Default.GpsFixed,
                testTag = "settings_toggle_magnet"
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
        // Priority 1: Save Folder & Public Access
        val isPublic = storage?.isPublicStorage == true
        val publicRel = remember(context) { ScanStorage.publicRelativePath(context) }
        val storageTint = if (isPublic) LumenEmerald else LumenAmber
        val hasCustomSave = settings.customSaveTreeUri.isNotBlank()

        Text(
            text = "Save Folder",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        SettingsActionListRow(
            title = "Default Export Folder",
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = onResetSaveFolder,
                    modifier = Modifier.testTag("settings_reset_save_folder")
                ) { Text("Reset Default Folder") }
            }
        }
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showInBuiltFileManager = true },
                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                    modifier = Modifier.weight(1f).testTag("settings_open_storage_folder")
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
                    modifier = Modifier.weight(1f).testTag("settings_clean_orphans_button")
                ) { Text(if (cleaningOrphans) "Scanning…" else "Clean Unused", maxLines = 1) }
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
                modifier = Modifier.fillMaxWidth().testTag("settings_move_to_public_storage")
            ) {
                Text(
                    text = if (migratingStorage) "Moving…" else "Move to $publicRel",
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        // Priority 2: Expiry Bin
        Text(
            text = "Expiry Bin",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        CompactGridSwapSelector(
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

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        // Priority 3: Backup & Restore
        Text(
            text = "Backup & Restore",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onExportBackupZip,
                enabled = !backupBusy,
                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                modifier = Modifier.weight(1f).testTag("settings_backup_zip_button")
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
                modifier = Modifier.weight(1f).testTag("settings_restore_zip_button")
            ) {
                Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Restore ZIP", maxLines = 1)
            }
        }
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

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        // Priority 4: Drive & MEGA Links
        Text(
            text = "Cloud Links",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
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
    fun DiagnosticsSwapContent() {
        // Priority 1: App Updates
        var editingRepo by remember { mutableStateOf(false) }
        val resolvedRepo = remember(settings.updateRepoSlug) {
            AppUpdateManager.resolveRepoSlug(context, settings)
        }
        var repoDraft by remember(resolvedRepo) { mutableStateOf(resolvedRepo) }

        Text(
            text = "App Updates",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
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
                modifier = Modifier.fillMaxWidth().testTag("settings_update_repo_input")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { repoDraft = resolvedRepo; editingRepo = false },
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
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (!readyUpdateTag.isNullOrBlank()) onInstallReadyUpdate() else onCheckForUpdates()
                },
                enabled = !updateCheckBusy,
                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                modifier = Modifier.weight(1f).testTag("settings_check_updates_button")
            ) {
                if (updateCheckBusy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                } else {
                    Icon(
                        if (!readyUpdateTag.isNullOrBlank()) Icons.Default.SystemUpdate else Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = when {
                        updateCheckBusy -> "Checking…"
                        !readyUpdateTag.isNullOrBlank() -> "Install $readyUpdateTag"
                        else -> "Check Updates"
                    },
                    color = Color.White,
                    maxLines = 1
                )
            }
            if (resolvedRepo.isNotBlank() && !editingRepo) {
                OutlinedButton(
                    onClick = { editingRepo = true },
                    modifier = Modifier.testTag("settings_edit_update_repo")
                ) { Text("Source", maxLines = 1) }
            }
        }

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        // Priority 2: Biometric Lock
        Text(
            text = "Biometric Lock",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        SettingsToggleRow(
            title = "Lock Important Vault",
            description = if (deviceSecured) {
                "Require fingerprint, face, or PIN to open Important scans."
            } else {
                "Set a device screen lock in Android Settings to enable."
            },
            checked = settings.importantLockEnabled && deviceSecured,
            enabled = deviceSecured,
            onCheckedChange = { enabled -> onSettingsChange(settings.copy(importantLockEnabled = enabled)) },
            icon = Icons.Default.Lock,
            testTag = "settings_toggle_vault_lock"
        )

        EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
        // Priority 3: Health & Crash Logs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (crashLogs.isNotEmpty()) "Health & Crash Logs (${crashLogs.size})" else "Health & Crash Logs",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = { refreshDynamicTelemetry() },
                modifier = Modifier.testTag("settings_refresh_diagnostics")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh diagnostics", tint = glossPalette.accent, modifier = Modifier.size(18.dp))
            }
        }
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
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                        CrashLogger.sendWebhookReportAsync(context, "user_diagnostics_report", issueTitle, reportText)
                        val intent = CrashLogger.buildGitHubIssueIntent(context, settings, issueTitle, reportText, "bug,crash-report")
                        if (intent != null) {
                            onClearCacheFeedback("Full report copied — opening GitHub Issues")
                            runCatching { context.startActivity(intent) }
                        } else {
                            onClearCacheFeedback("Set GitHub Repository above first")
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
                        val intent = withContext(Dispatchers.IO) { CrashLogger.createShareReportIntent(context, crashLogs) }
                        if (intent != null) {
                            runCatching { context.startActivity(Intent.createChooser(intent, "Share $appName Crash Log")) }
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
                        val report = withContext(Dispatchers.IO) { CrashLogger.buildCombinedReport(context, crashLogs) }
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
                                    runCatching { context.startActivity(Intent.createChooser(intent, "Share Crash Entry")) }
                                }
                            }
                        },
                        onReport = {
                            val issueTitle = "[${entry.severity.label}] ${entry.exceptionType} (${entry.appVersion})"
                            val body = CrashLogger.buildCombinedReport(context, listOf(entry))
                            CrashLogger.sendWebhookReportAsync(context, "crash_entry_report", issueTitle, body)
                            val intent = CrashLogger.buildGitHubIssueIntent(context, settings, issueTitle, body, "bug,crash-report")
                            if (intent != null) {
                                onClearCacheFeedback("Copied log & opening GitHub Issues")
                                runCatching { context.startActivity(intent) }
                            } else {
                                onClearCacheFeedback("Set GitHub Repository above first")
                            }
                        },
                        onDelete = {
                            scope.launch {
                                val updated = withContext(Dispatchers.IO) { CrashLogger.deleteLog(context, entry.id) }
                                crashLogs = updated
                                storage = withContext(Dispatchers.IO) { ScanStorage.calculateStorageBreakdown(context) }
                                onClearCacheFeedback("Deleted log entry")
                            }
                        }
                    )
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

    BackHandler(enabled = openCategory != null && !isSearching) {
        openCategoryName = null
    }

    val hasReadyUpdate = !readyUpdateTag.isNullOrBlank()
    val connectedCloudCount = listOf(googleDriveEmail, megaEmail).count { it.isNotBlank() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Compact Header: Title + Compact App Version / Update Badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSearching) "Search Settings" else (openCategory?.fullTitle ?: "Settings"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isSearching && openCategory != null) {
                    Text(
                        text = openCategory.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            // Compact Version / Update Pill
            val badgeColor = if (hasReadyUpdate) LumenEmerald else glossPalette.accent
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = if (settings.darkTheme) 0.16f else 0.12f))
                    .border(0.8.dp, badgeColor.copy(alpha = if (settings.darkTheme) 0.50f else 0.40f), CircleShape)
                    .clickable {
                        if (hasReadyUpdate) {
                            onInstallReadyUpdate()
                        } else {
                            openCategoryName = SettingsCategory.SYSTEM.name
                            onCheckForUpdates()
                        }
                    }
                    .testTag("settings_version_update_badge")
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (updateCheckBusy) {
                    CircularProgressIndicator(
                        color = badgeColor,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(12.dp)
                    )
                } else if (hasReadyUpdate) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = "Update ready",
                        tint = badgeColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = if (hasReadyUpdate) "Update $readyUpdateTag" else versionDisplay,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = badgeColor,
                    maxLines = 1
                )
            }
        }

        // Top Compact Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(glossPalette.surfaceBase.copy(alpha = if (settings.darkTheme) 0.76f else 0.88f))
                .border(
                    0.8.dp,
                    glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.34f else 0.70f),
                    RoundedCornerShape(22.dp)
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
                        text = "Search AI pack, theme, PDF, folder, updates…",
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

        // Main Body: Search Results OR 5 Priority Group Cards OR Clean Drilled-In Sub-Page
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp)
        ) {
            if (isSearching) {
                fun matchesQuery(keywords: String): Boolean = keywords.lowercase().contains(normalizedQuery)
                val showScan = matchesQuery("scan scanner ai engine brain pack model download onnx tflite default filter camera resolution dewarp smart flat off roll textline auto capture edge magnet snap")
                val showAppearance = matchesQuery("appearance dark mode light theme accent color gradient matte library layout grid list haptics vibration")
                val showExport = matchesQuery("export ocr pdf quality page size orientation margin filename template prefix watermark naming language")
                val showStorage = matchesQuery("storage cloud save folder downloads pictures dcim expiry bin trash retention reminder backup restore zip cache google drive mega")
                val showSystem = matchesQuery("updates system channel beta stable repo github biometric vault lock fingerprint pin health diagnostics crash logs reset hints creator note")

                LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.fillMaxSize().testTag("settings_list"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showScan) {
                        item(key = "s_scan") {
                            SettingsSectionCard(
                                title = "Scanner & AI Engine",
                                subtitle = "${settings.defaultFilter.label} · ${if (settings.flatbedDewarp) settings.dewarpMode.shortLabel else "Off (2D)"}",
                                icon = Icons.Default.Psychology,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_section_scan"
                            ) { ScanDetailsContent(includeToggles = true) }
                        }
                    }
                    if (showAppearance) {
                        item(key = "s_appearance") {
                            SettingsSectionCard(
                                title = "Appearance",
                                subtitle = "${if (settings.darkTheme) "Dark Mode" else "Light Mode"} · $activeThemeShortLabel",
                                icon = Icons.Default.Palette,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_section_appearance"
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactSplitToggleCard(
                                        title = "Dark Mode",
                                        subtitle = if (settings.darkTheme) "On · Studio Dark" else "Off · Soft Light",
                                        checked = settings.darkTheme,
                                        onCheckedChange = { onSettingsChange(settings.copy(darkTheme = it)) },
                                        icon = if (settings.darkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                                        darkTheme = settings.darkTheme,
                                        testTag = "settings_toggle_dark_mode",
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactSplitToggleCard(
                                        title = "Library Grid",
                                        subtitle = if (settings.libraryGridView) "Grid View" else "List View",
                                        checked = settings.libraryGridView,
                                        onCheckedChange = { onSettingsChange(settings.copy(libraryGridView = it)) },
                                        icon = if (settings.libraryGridView) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                                        darkTheme = settings.darkTheme,
                                        testTag = "settings_toggle_library_grid",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                ThemeSwatchStrip(compactTiles = false)
                            }
                        }
                    }
                    if (showExport) {
                        item(key = "s_export") {
                            SettingsSectionCard(
                                title = "Export & OCR",
                                subtitle = "${settings.defaultQuality.label} PDF · ${settings.pageSetup.pageSize.label}",
                                icon = Icons.Default.Description,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_section_export"
                            ) {
                                PageSetupContent()
                                EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                NamingContent()
                            }
                        }
                    }
                    if (showStorage) {
                        item(key = "s_storage") {
                            SettingsSectionCard(
                                title = "Storage & Cloud",
                                subtitle = if (storage?.isPublicStorage == true) "Public Folder" else "App Sandbox",
                                icon = Icons.Default.Storage,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_section_storage"
                            ) { StorageSwapContent() }
                        }
                    }
                    if (showSystem) {
                        item(key = "s_system") {
                            SettingsSectionCard(
                                title = "Updates & System",
                                subtitle = "$versionDisplay · ${crashLogs.size} logs",
                                icon = Icons.Default.Shield,
                                darkTheme = settings.darkTheme,
                                testTag = "settings_section_diagnostics"
                            ) { DiagnosticsSwapContent() }
                        }
                    }
                    if (!showScan && !showAppearance && !showExport && !showStorage && !showSystem) {
                        item(key = "no_matches") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("No settings match \"$searchQuery\"", style = MaterialTheme.typography.titleSmall)
                                    TextButton(onClick = { searchQuery = "" }) { Text("Clear search") }
                                }
                            }
                        }
                    }
                }
            } else {
                AnimatedContent(
                    targetState = openCategory,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "settingsGroupTransition"
                ) { activeGroup ->
                    if (activeGroup == null) {
                        // Clean 5-Group Priority Overview (Zero clutter, zero nested tabs!)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("settings_list"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "group_scan_ai") {
                                val dewarpText = if (!settings.flatbedDewarp) "Off (2D)" else settings.dewarpMode.shortLabel
                                val resText = activeCam?.mpShortLabel ?: "Auto"
                                SettingsGroupRowCard(
                                    title = SettingsCategory.SCAN_AI.fullTitle,
                                    summary = "${settings.defaultFilter.label} · $resText · $dewarpText",
                                    icon = Icons.Default.Psychology,
                                    accentTint = glossPalette.accent,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_group_scan_ai",
                                    onClick = { openCategoryName = SettingsCategory.SCAN_AI.name }
                                )
                            }
                            item(key = "group_appearance") {
                                SettingsGroupRowCard(
                                    title = SettingsCategory.APPEARANCE.fullTitle,
                                    summary = "${if (settings.darkTheme) "Dark Mode ON" else "Light Mode"} · $activeThemeShortLabel · ${if (settings.libraryGridView) "Grid" else "List"}",
                                    icon = Icons.Default.Palette,
                                    accentTint = glossPalette.secondaryGlow,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_group_appearance",
                                    onClick = { openCategoryName = SettingsCategory.APPEARANCE.name }
                                )
                            }
                            item(key = "group_export_ocr") {
                                SettingsGroupRowCard(
                                    title = SettingsCategory.EXPORT_OCR.fullTitle,
                                    summary = "${settings.defaultQuality.label} PDF · ${settings.pageSetup.pageSize.label} · ${settings.defaultDocPrefix.ifBlank { AppConstants.DEFAULT_DOC_PREFIX }}",
                                    icon = Icons.Default.Description,
                                    accentTint = glossPalette.accent,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_group_export_ocr",
                                    onClick = { openCategoryName = SettingsCategory.EXPORT_OCR.name }
                                )
                            }
                            item(key = "group_storage_cloud") {
                                val locSummary = if (storage?.isPublicStorage == true) "Public Folder" else "Sandbox"
                                val binSummary = if (settings.binValidityDays == 0) "Manual Bin" else "${settings.binValidityDays}d Bin"
                                val cloudSummary = if (connectedCloudCount == 0) "No cloud" else "$connectedCloudCount cloud"
                                SettingsGroupRowCard(
                                    title = SettingsCategory.STORAGE_CLOUD.fullTitle,
                                    summary = "$locSummary · $binSummary · $cloudSummary",
                                    icon = Icons.Default.Storage,
                                    accentTint = LumenEmerald,
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_group_storage_cloud",
                                    onClick = { openCategoryName = SettingsCategory.STORAGE_CLOUD.name }
                                )
                            }
                            item(key = "group_system") {
                                val lockText = if (settings.importantLockEnabled && deviceSecured) "Locked" else "Unlocked"
                                val logText = if (crashLogs.isEmpty()) "Healthy" else "${crashLogs.size} logs"
                                SettingsGroupRowCard(
                                    title = SettingsCategory.SYSTEM.fullTitle,
                                    summary = "${if (hasReadyUpdate) "Update Ready" else settings.updateChannel.label} · Vault $lockText · $logText",
                                    icon = Icons.Default.Shield,
                                    accentTint = if (hasReadyUpdate || fatalCount > 0) (if (fatalCount > 0) LumenRose else LumenEmerald) else LumenAmber,
                                    badgeText = when {
                                        hasReadyUpdate -> "NEW"
                                        crashLogs.isNotEmpty() -> "${crashLogs.size}"
                                        else -> null
                                    },
                                    darkTheme = settings.darkTheme,
                                    testTag = "settings_group_system",
                                    onClick = { openCategoryName = SettingsCategory.SYSTEM.name }
                                )
                            }
                            item(key = "settings_footer_info") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "On-Device Privacy · Zero Ads · Free Forever",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    } else {
                        // Clean Drilled-In Sub-Page (Zero nested swap tabs, strictly priority-ordered!)
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("settings_page_${activeGroup.name.lowercase()}"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (activeGroup) {
                                SettingsCategory.SCAN_AI -> {
                                    item(key = "sub_scan_ai") {
                                        SettingsSectionCard(
                                            title = "Scanner & AI Engine",
                                            subtitle = "Filter, resolution, confidence-gated dewarp & optional AI pack",
                                            icon = Icons.Default.Psychology,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_section_scan"
                                        ) {
                                            ScanDetailsContent(includeToggles = true)
                                        }
                                    }
                                }
                                SettingsCategory.APPEARANCE -> {
                                    item(key = "sub_appearance") {
                                        SettingsSectionCard(
                                            title = "Appearance",
                                            subtitle = activeThemeSubtitle,
                                            icon = Icons.Default.Palette,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_section_appearance"
                                        ) {
                                            // Priority 1: Dark Mode (Default: ON) & Gradient style
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                CompactSplitToggleCard(
                                                    title = "Dark Mode",
                                                    subtitle = if (settings.darkTheme) "On · Studio Dark" else "Off · Soft Light",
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
                                            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                            // Priority 2: Accent Color
                                            ThemeSwatchStrip(compactTiles = false)
                                            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                            // Priority 3: Library Layout
                                            CompactSplitToggleCard(
                                                title = "Library Layout",
                                                subtitle = if (settings.libraryGridView) "Grid View active" else "List View active",
                                                checked = settings.libraryGridView,
                                                onCheckedChange = { onSettingsChange(settings.copy(libraryGridView = it)) },
                                                icon = if (settings.libraryGridView) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                                                darkTheme = settings.darkTheme,
                                                testTag = "settings_toggle_library_grid",
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                            // Priority 4: Haptics (real system sound/vibration settings link)
                                            SettingsActionListRow(
                                                title = "Touch Haptics",
                                                subtitle = "Controlled by system touch feedback settings",
                                                icon = Icons.Default.Vibration,
                                                trailingText = "System",
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
                                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        )
                                                    }.onFailure {
                                                        onClearCacheFeedback("Open Android Settings → Sound & vibration")
                                                    }
                                                },
                                                testTag = "settings_haptics_link"
                                            )
                                        }
                                    }
                                }
                                SettingsCategory.EXPORT_OCR -> {
                                    item(key = "sub_export_ocr") {
                                        SettingsSectionCard(
                                            title = "Export & OCR",
                                            subtitle = "PDF quality, page setup, filename template & OCR",
                                            icon = Icons.Default.Description,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_section_export"
                                        ) {
                                            // Priority 1: PDF Quality
                                            SegmentedSwapBar(
                                                label = "Default PDF Quality",
                                                options = PdfQuality.entries,
                                                selected = settings.defaultQuality,
                                                itemLabel = { it.label },
                                                onSelect = { onSettingsChange(settings.copy(defaultQuality = it)) },
                                                darkTheme = settings.darkTheme,
                                                testTagPrefix = "settings_pdf_quality"
                                            )
                                            // Priority 2: Page Size, Orientation & Margins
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
                                            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                            // Priority 3: Filename Template & Watermark
                                            NamingContent()
                                            EmbeddedGrooveDivider(darkTheme = settings.darkTheme)
                                            // Priority 4: OCR Language info
                                            SettingsActionListRow(
                                                title = "OCR Engine & Language",
                                                subtitle = "On-device Latin OCR (English & numerals) with auto table-row sorting",
                                                icon = Icons.Default.TextFields,
                                                trailingText = "On-Device",
                                                onClick = {
                                                    onClearCacheFeedback("Runs 100% offline via built-in ML Kit Latin OCR")
                                                },
                                                testTag = "settings_ocr_info"
                                            )
                                        }
                                    }
                                }
                                SettingsCategory.STORAGE_CLOUD -> {
                                    item(key = "sub_storage_cloud") {
                                        SettingsSectionCard(
                                            title = "Storage & Cloud",
                                            subtitle = "Save folder, expiry bin, backup & Drive/MEGA",
                                            icon = Icons.Default.Storage,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_section_storage"
                                        ) {
                                            StorageSwapContent()
                                        }
                                    }
                                }
                                SettingsCategory.SYSTEM -> {
                                    item(key = "sub_system") {
                                        SettingsSectionCard(
                                            title = "Updates & System",
                                            subtitle = "App updates, biometric lock, health & crash logs",
                                            icon = Icons.Default.Shield,
                                            darkTheme = settings.darkTheme,
                                            testTag = "settings_section_diagnostics"
                                        ) {
                                            DiagnosticsSwapContent()
                                        }
                                    }
                                    item(key = "sub_changelog") {
                                        ExpandableSettingsCard(
                                            title = "What's New & Author's Note",
                                            summary = "$versionDisplay · Non-Profit Mission",
                                            icon = Icons.Default.Shield,
                                            darkTheme = settings.darkTheme,
                                            initialExpanded = false,
                                            testTag = "settings_section_creator_note"
                                        ) { ChangelogAndAuthorContent() }
                                    }
                                    item(key = "sub_utility") { UtilityActionsSheet() }
                                }
                            }
                            item(key = "sub_bottom_pad") {
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }

        // Bottom Thumb-Zone Floating 5-Tab Priority Dock (Back button inside sub-pages + exact 5 tabs)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .floatingGlassDock(
                    darkTheme = settings.darkTheme,
                    cornerRadius = 26.dp,
                    elevation = 10.dp
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (openCategory != null && !isSearching) {
                GlossyThumbBackButton(
                    onClick = { openCategoryName = null },
                    darkTheme = settings.darkTheme,
                    modifier = Modifier.testTag("settings_thumb_back")
                )
            }
            SettingsCategory.entries.forEach { cat ->
                val isSelected = openCategory == cat && !isSearching
                val icon = when (cat) {
                    SettingsCategory.SCAN_AI -> Icons.Default.Psychology
                    SettingsCategory.APPEARANCE -> Icons.Default.Palette
                    SettingsCategory.EXPORT_OCR -> Icons.Default.Description
                    SettingsCategory.STORAGE_CLOUD -> Icons.Default.Storage
                    SettingsCategory.SYSTEM -> Icons.Default.Shield
                }
                val shortLabel = when (cat) {
                    SettingsCategory.SCAN_AI -> "Scan"
                    SettingsCategory.APPEARANCE -> "Theme"
                    SettingsCategory.EXPORT_OCR -> "Export"
                    SettingsCategory.STORAGE_CLOUD -> "Storage"
                    SettingsCategory.SYSTEM -> "System"
                }
                val pillBg by animateColorAsState(
                    targetValue = if (isSelected) glossPalette.navPillFill else Color.Transparent,
                    animationSpec = tween(durationMillis = 160),
                    label = "settingsThumbBg_${cat.name}"
                )
                val tint by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (settings.darkTheme) glossPalette.accent else glossPalette.accentDeep
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "settingsThumbTint_${cat.name}"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillBg)
                        .clickable {
                            searchQuery = ""
                            openCategoryName = if (isSelected) null else cat.name
                        }
                        .testTag("settings_category_${cat.name.lowercase()}")
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = cat.fullTitle,
                        tint = tint,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = tint,
                        maxLines = 1
                    )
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

@Composable
private fun SettingsGroupRowCard(
    title: String,
    summary: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentTint: Color,
    darkTheme: Boolean,
    testTag: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val glossPalette = LocalGlossPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(glossPalette.surfaceBase.copy(alpha = if (darkTheme) 0.80f else 0.90f))
            .border(
                width = 0.8.dp,
                color = glossPalette.rimTop.copy(alpha = if (darkTheme) 0.30f else 0.68f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accentTint.copy(alpha = if (darkTheme) 0.18f else 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentTint,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentTint.copy(alpha = if (darkTheme) 0.24f else 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accentTint,
                    maxLines = 1
                )
            }
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = "Open $title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(20.dp)
        )
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
