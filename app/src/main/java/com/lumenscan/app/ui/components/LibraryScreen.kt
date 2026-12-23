package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.lumenscan.app.model.DateFilterPreset
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.LibraryFilterState
import com.lumenscan.app.model.LibrarySortMode
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.EmbeddedGrooveDivider
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.ui.theme.floatingGlassDock
import com.lumenscan.app.ui.theme.raisedAccentButton
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DAY_MS_LIB = 86_400_000L

// Ergonomic Home / Document Library Screen:
// - Smart Tab Order: [ ⭐ Important ]  [ All (Default) ]  [ ⏳ Short-Term ]  [ Custom Groups... ]
// - Full-Text OCR Search + Date Range / Older-Files / Size / Duplicate / Expiry Filters & Sort
// - Month-Wise Timeline Headers + Spring Micro-Animations + Asymmetric Safety (Android Screen Lock for ⭐ Important)
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    documents: List<SavedDocument>,
    customFolders: List<String>,
    darkTheme: Boolean,
    defaultQuality: PdfQuality,
    pageSetup: PageSetupConfig,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenExportHub: (SavedDocument) -> Unit,
    onConvertToWord: (SavedDocument) -> Unit,
    onSharePdfFile: (File) -> Unit,
    onShareDocument: (SavedDocument) -> Unit,
    onShareMultipleIndividual: (List<SavedDocument>) -> Unit,
    onShareMultipleCombined: (List<SavedDocument>) -> Unit,
    onUploadDocumentToDrive: (SavedDocument, PdfQuality) -> Unit,
    onMergeDocuments: (List<SavedDocument>) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onDeleteDocuments: (List<String>) -> Unit,
    onMoveDocumentsToFolder: (List<String>, String) -> Unit,
    onCreateCustomFolder: (String) -> Unit,
    onDeleteCustomFolder: (String, Boolean) -> Unit,
    onStartNewScan: (String) -> Unit,
    onImportFiles: (String) -> Unit,
    onToggleImportant: (SavedDocument, Boolean) -> Unit,
    onUpdateDocExpiry: (SavedDocument, Long?) -> Unit,
    onRequestImportantDelete: (SavedDocument) -> Unit,
    onCompressLargeDoc: (SavedDocument) -> Unit,
    isGridView: Boolean = false,
    onToggleGridView: (Boolean) -> Unit = {},
    onBatchRenameDocuments: (Map<String, String>) -> Unit = {},
    requestedTabTarget: String? = null,
    onTabTargetConsumed: () -> Unit = {},
    importantLockEnabled: Boolean = false,
    importantUnlocked: Boolean = true,
    onRequestUnlockImportant: () -> Unit = {},
    onRelockImportant: () -> Unit = {},
    onToggleImportantLock: (Boolean) -> Unit = {},
    hasConnectedCloud: Boolean = false,
    onUploadPendingDocs: () -> Unit = {},
    expiryRemindersEnabled: Boolean = false,
    onToggleExpiryReminders: (Boolean) -> Unit = {}
) {
    val glossPalette = LocalGlossPalette.current
    val isImportantLockedNow = importantLockEnabled && !importantUnlocked
    val allGroups = remember(customFolders) { DocumentFolders.allFilterGroups(customFolders) }
    val assignableGroups = remember(customFolders) { DocumentFolders.allAssignableGroups(customFolders) }
    val allTabIndex = remember(allGroups) {
        allGroups.indexOfFirst { it == DocumentFolders.ALL }.coerceAtLeast(0)
    }

    // Default landing page is ALWAYS "All" (index 1: left is ⭐ Important, right is ⏳ Short-Term & Custom Groups)
    val pagerState = rememberPagerState(initialPage = allTabIndex, pageCount = { allGroups.size })
    val groupStripState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var pendingShredTask by remember { mutableStateOf<Pair<Bitmap, () -> Unit>?>(null) }
    var unstarringDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var expiryEditingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var customExpiryPickerDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var movingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var addingToGroup by remember { mutableStateOf<String?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<String?>(null) }
    var confirmingDeleteGroupWithFiles by remember { mutableStateOf<String?>(null) }

    // Search + Filter & Sort state
    var searchQuery by remember { mutableStateOf("") }
    var filterState by remember { mutableStateOf(LibraryFilterState()) }
    var showFilterSheet by remember { mutableStateOf(false) }

    // Unified Long-Press Multi-Select state (Bulk Share, Rename, Delete, Move, Merge)
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBulkShareChoice by remember { mutableStateOf(false) }
    var showBulkMoveDialog by remember { mutableStateOf(false) }
    var showBulkRenameDialog by remember { mutableStateOf(false) }

    // Precompute duplicate IDs, live clock ticker & short-term expiring-today flag
    var liveNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(documents) {
        liveNowMillis = System.currentTimeMillis()
        while (isActive) {
            val cur = System.currentTimeMillis()
            val nearestRemaining = documents
                .asSequence()
                .filter { !it.isImportant && it.expiresAt != null }
                .mapNotNull { it.expiresAt?.minus(cur) }
                .filter { it > 0L }
                .minOrNull() ?: break
            val waitMs = if (nearestRemaining <= 120_000L) 1_000L else 30_000L
            delay(waitMs)
            liveNowMillis = System.currentTimeMillis()
        }
    }
    val now = liveNowMillis
    val duplicateIds = remember(documents) { findDuplicateDocIds(documents) }
    val hasShortTermExpiringToday = remember(documents, now) {
        documents.any { d -> d.expiresAt != null && (d.expiresAt - now) <= DAY_MS_LIB }
    }

    // Android Back exits multi-select mode cleanly before leaving screen
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds.clear()
    }

    // Drop stale selected IDs if documents list changes
    LaunchedEffect(documents) {
        val validIds = documents.map { it.id }.toSet()
        selectedIds.removeAll { it !in validIds }
        if (selectionMode && selectedIds.isEmpty() && documents.isEmpty()) {
            selectionMode = false
        }
    }

    // Jump smoothly to a requested tab (e.g. from Android App Icon Long-Press "⭐ Important" shortcut)
    LaunchedEffect(requestedTabTarget, allGroups) {
        val target = requestedTabTarget ?: return@LaunchedEffect
        val idx = allGroups.indexOfFirst { it.equals(target, ignoreCase = true) }
        if (idx >= 0) {
            pagerState.animateScrollToPage(idx)
        }
        onTabTargetConsumed()
    }

    // Keep bottom thumb-zone group pill synced while keeping ⭐ Important (index 0) visible on default "All" focus
    LaunchedEffect(pagerState.currentPage, allGroups.size, allTabIndex) {
        val safeIdx = pagerState.currentPage.coerceIn(0, (allGroups.size - 1).coerceAtLeast(0))
        val targetScrollIdx = if (safeIdx <= allTabIndex) 0 else (safeIdx - 1).coerceAtLeast(0)
        groupStripState.animateScrollToItem(targetScrollIdx)
    }

    fun filterAndSortForGroup(groupName: String): List<SavedDocument> {
        val q = searchQuery.trim()
        val filtered = documents.filter { doc ->
            // When Important vault lock is active & locked, keep important docs private outside the Important tab too
            if (isImportantLockedNow && doc.isImportant && groupName != DocumentFolders.IMPORTANT) {
                return@filter false
            }
            val tabMatch = when (groupName) {
                DocumentFolders.IMPORTANT -> doc.isImportant
                DocumentFolders.ALL -> true
                DocumentFolders.SHORT_TERM -> doc.isShortTerm
                else -> doc.folder.equals(groupName, ignoreCase = true)
            }
            if (!tabMatch) return@filter false

            val queryMatch = q.isBlank() ||
                doc.title.contains(q, ignoreCase = true) ||
                doc.tags.any { it.contains(q, ignoreCase = true) } ||
                (doc.ocrSearchText.isNotBlank() && doc.ocrSearchText.contains(q, ignoreCase = true))
            if (!queryMatch) return@filter false

            if (!matchesDatePreset(doc.updatedAt, filterState.datePreset, filterState.customStartMillis, filterState.customEndMillis, now)) {
                return@filter false
            }
            if (filterState.onlyNotOnDrive && !doc.driveFileId.isNullOrBlank()) return@filter false
            if (filterState.onlyLargeFiles && PdfUtils.scannedSizeBytes(doc.pages) < 5L * 1024L * 1024L) return@filter false
            if (filterState.onlyExpiringSoon && (doc.expiresAt == null || (doc.expiresAt - now) > 30L * DAY_MS_LIB)) return@filter false
            if (filterState.onlyDuplicates && doc.id !in duplicateIds) return@filter false
            true
        }

        return when (filterState.sortMode) {
            LibrarySortMode.NEWEST -> filtered.sortedByDescending { it.updatedAt }
            LibrarySortMode.OLDEST -> filtered.sortedBy { it.updatedAt }
            LibrarySortMode.NAME_AZ -> filtered.sortedBy { it.title.lowercase() }
            LibrarySortMode.LARGEST -> filtered.sortedByDescending { PdfUtils.scannedSizeBytes(it.pages) }
            LibrarySortMode.MOST_PAGES -> filtered.sortedByDescending { it.pages.size }
        }
    }

    val currentGroup = allGroups.getOrElse(pagerState.currentPage) { DocumentFolders.ALL }
    val activeTargetFolder = if (DocumentFolders.isSystemTab(currentGroup)) DocumentFolders.UNASSIGNED else currentGroup
    val currentVisibleDocs = remember(documents, searchQuery, filterState, currentGroup, duplicateIds) {
        filterAndSortForGroup(currentGroup)
    }

    val gradientEnabled = com.lumenscan.app.ui.theme.LocalGradientThemesEnabled.current
    val cardBg = if (gradientEnabled) glossPalette.panelTop else glossPalette.surfaceBase
    val cardBorder = glossPalette.rimTop.copy(alpha = if (darkTheme) 0.34f else 0.70f)
    val subtleFill = glossPalette.surfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 0.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Active Filter / Older-Cleanup Summary Strip (animates in smoothly ONLY when a filter/sort is active)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            if (filterState.hasNonDefaultState) {
                val visibleBytes = remember(currentVisibleDocs) {
                    currentVisibleDocs.sumOf { PdfUtils.scannedSizeBytes(it.pages) }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quick Select All Filtered button for effortless Older-Files / Duplicate cleanup!
                    if (currentVisibleDocs.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(LumenAmber.copy(alpha = 0.16f))
                                .border(0.8.dp, LumenAmber.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .clickable {
                                    selectionMode = true
                                    selectedIds.clear()
                                    currentVisibleDocs.forEach { selectedIds.add(it.id) }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.CheckBox, contentDescription = null, tint = LumenAmber, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Select ${currentVisibleDocs.size} (${PdfUtils.formatBytes(visibleBytes)})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                                color = LumenAmber
                            )
                        }
                    }

                    if (filterState.datePreset != DateFilterPreset.ALL) {
                        val cStart = filterState.customStartMillis
                        val cEnd = filterState.customEndMillis
                        val dateChipText = if (filterState.datePreset == DateFilterPreset.CUSTOM &&
                            cStart != null && cEnd != null
                        ) {
                            val fmt = SimpleDateFormat("dd MMM", Locale.getDefault())
                            "${fmt.format(Date(cStart))}–${fmt.format(Date(cEnd))}"
                        } else filterState.datePreset.label
                        ActiveFilterBadge(label = dateChipText, accent = LumenSky) {
                            filterState = filterState.copy(datePreset = DateFilterPreset.ALL)
                        }
                    }
                    if (filterState.sortMode != LibrarySortMode.NEWEST) {
                        ActiveFilterBadge(label = "Sort: ${filterState.sortMode.label}", accent = LumenEmerald) {
                            filterState = filterState.copy(sortMode = LibrarySortMode.NEWEST)
                        }
                    }
                    if (filterState.onlyNotOnDrive) {
                        ActiveFilterBadge(label = "Not on Drive", accent = LumenSky) {
                            filterState = filterState.copy(onlyNotOnDrive = false)
                        }
                    }
                    if (filterState.onlyLargeFiles) {
                        ActiveFilterBadge(label = "Large > 5 MB", accent = LumenAmber) {
                            filterState = filterState.copy(onlyLargeFiles = false)
                        }
                    }
                    if (filterState.onlyExpiringSoon) {
                        ActiveFilterBadge(label = "Expiring Soon", accent = LumenRose) {
                            filterState = filterState.copy(onlyExpiringSoon = false)
                        }
                    }
                    if (filterState.onlyDuplicates) {
                        ActiveFilterBadge(label = "Duplicates", accent = LumenAmber) {
                            filterState = filterState.copy(onlyDuplicates = false)
                        }
                    }
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = LumenRose,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable { filterState = LibraryFilterState() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Swipeable HorizontalPager: [ ⭐ Important ] | [ All (Default) ] | [ ⏳ Short-Term ] | [ Custom Groups... ]
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIdx ->
            val groupName = allGroups.getOrElse(pageIdx) { DocumentFolders.ALL }
            val isImportantTab = groupName == DocumentFolders.IMPORTANT
            val isShortTermTab = groupName == DocumentFolders.SHORT_TERM
            val isCustomTab = !DocumentFolders.isSystemTab(groupName)

            val pageDocs = remember(documents, searchQuery, filterState, groupName, duplicateIds, isImportantLockedNow) {
                filterAndSortForGroup(groupName)
            }
            val showTimeline = filterState.sortMode == LibrarySortMode.NEWEST || filterState.sortMode == LibrarySortMode.OLDEST
            val groupedTimeline = remember(pageDocs, showTimeline) {
                if (!showTimeline) emptyList()
                else {
                    val order = linkedMapOf<String, MutableList<SavedDocument>>()
                    pageDocs.forEach { d ->
                        val bucket = formatTimelineBucket(d.updatedAt, now)
                        order.getOrPut(bucket) { mutableListOf() }.add(d)
                    }
                    order.entries.map { it.key to it.value.toList() }
                }
            }

            var tabBoxSize by remember { mutableStateOf(IntSize.Zero) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { tabBoxSize = it }
            ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Contextual sub-header for Important / Short-Term / Custom Groups
                if (groupName != DocumentFolders.ALL && (documents.isNotEmpty() || isImportantTab || isShortTermTab)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isImportantTab) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = LumenAmber, modifier = Modifier.size(14.dp))
                            } else if (isShortTermTab) {
                                Icon(Icons.Default.AccessTime, contentDescription = null, tint = glossPalette.accent, modifier = Modifier.size(14.dp))
                            }
                            Text(
                                text = when {
                                    isImportantTab -> "Important · ${pageDocs.size} · ${if (importantLockEnabled) "Vault" else "Protected"}"
                                    isShortTermTab -> "Short-Term · ${pageDocs.size} · Auto-Expiry"
                                    else -> "$groupName · ${pageDocs.size}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = when {
                                    isImportantTab -> LumenAmber
                                    isShortTermTab -> glossPalette.accent
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        // Subtle Disable option in header only when Vault Lock is active & unlocked;
                        // primary Lock/Unlock interaction lives in the large draggable thumb-zone orb below.
                        if (isImportantTab && importantLockEnabled && importantUnlocked) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .clickable { onToggleImportantLock(false) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.LockOpen, contentDescription = "Turn off lock", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                                Text(
                                    text = "Disable Lock",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (isShortTermTab) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (expiryRemindersEnabled) glossPalette.accent.copy(alpha = 0.18f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                    )
                                    .border(
                                        1.dp,
                                        if (expiryRemindersEnabled) glossPalette.accent.copy(alpha = 0.6f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onToggleExpiryReminders(!expiryRemindersEnabled) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = "Expiry alerts",
                                    tint = if (expiryRemindersEnabled) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (expiryRemindersEnabled) "Alerts ON" else "Alerts OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (expiryRemindersEnabled) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (isCustomTab) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(glossPalette.accent.copy(alpha = 0.14f))
                                    .clickable { addingToGroup = groupName }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = glossPalette.accent, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Add Scans",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = glossPalette.accent
                                )
                            }
                        }
                    }
                }

                // 1-tap "Upload Pending" banner when cloud is connected and unsynced documents exist.
                val pendingCloudCount = remember(pageDocs, hasConnectedCloud) {
                    if (!hasConnectedCloud) 0 else pageDocs.count { it.driveFileId.isNullOrBlank() }
                }
                if (hasConnectedCloud && pendingCloudCount > 0 && !isImportantLockedNow && groupName == DocumentFolders.ALL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(glossPalette.accent.copy(alpha = 0.12f))
                            .border(1.dp, glossPalette.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onUploadPendingDocs)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(LumenAmber)
                            )
                            Text(
                                text = "$pendingCloudCount scan(s) pending cloud backup",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Upload Pending",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = glossPalette.accent
                        )
                    }
                }

                if (isImportantTab && isImportantLockedNow) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(CircleShape)
                                        .background(glossPalette.navPillFill)
                                        .border(1.5.dp, glossPalette.navPillBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Lock,
                                        contentDescription = "Vault locked",
                                        tint = glossPalette.accent,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Text(
                                    text = "⭐ Important Vault Locked",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Verify with Fingerprint, Face, or Phone PIN to access ${pageDocs.size} protected document(s).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = onRequestUnlockImportant,
                                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Fingerprint, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Text(" Unlock Important", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else if (documents.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(LumenSky.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = LumenSky,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = "No Scans Yet",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Tap Scan or Import below to capture crisp documents. Swipe right for ⭐ Important or left for ⏳ Short-Term & Custom Groups.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (pageDocs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() || filterState.hasNonDefaultState ->
                                        "No matching scans in \"$groupName\""
                                    isImportantTab ->
                                        "No ⭐ Important scans yet. Tap the star on any scan to protect it here."
                                    isShortTermTab ->
                                        "No ⏳ Short-Term scans. Choose Short-Term before saving temporary bills or forms."
                                    else ->
                                        "No scans in \"$groupName\" yet"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (filterState.hasNonDefaultState) {
                                OutlinedButton(onClick = { filterState = LibraryFilterState() }) {
                                    Text("Clear Filters")
                                }
                            } else if (isCustomTab && searchQuery.isBlank()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(LumenSky.copy(alpha = 0.16f))
                                        .border(1.dp, LumenSky.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        .clickable { addingToGroup = groupName }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = LumenSky, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Add Existing Scans",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LumenSky
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = if (isImportantTab) 76.dp else 2.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isGridView) 6.dp else 4.dp)
                    ) {
                        if (showTimeline) {
                            groupedTimeline.forEach { (bucketTitle, bucketDocs) ->
                                item(key = "hdr_${groupName}_$bucketTitle") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 1.dp, bottom = 0.dp, start = 4.dp, end = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = bucketTitle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                letterSpacing = 0.2.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${bucketDocs.size}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                                if (isGridView) {
                                    val gridRows = bucketDocs.chunked(2)
                                    items(gridRows, key = { row -> "grid_${bucketTitle}_${row.joinToString("_") { it.id }}" }) { rowDocs ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowDocs.forEach { doc ->
                                                LibraryDocGridCard(
                                                    doc = doc,
                                                    selectionMode = selectionMode,
                                                    isPicked = selectedIds.contains(doc.id),
                                                    cardBg = cardBg,
                                                    cardBorder = cardBorder,
                                                    subtleFill = subtleFill,
                                                    darkTheme = darkTheme,
                                                    onCardClick = {
                                                        if (selectionMode) {
                                                            if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                        } else {
                                                            onOpenExportHub(doc)
                                                        }
                                                    },
                                                    onCardLongClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        if (!selectionMode) {
                                                            selectionMode = true
                                                            selectedIds.clear()
                                                            selectedIds.add(doc.id)
                                                        } else {
                                                            if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                        }
                                                    },
                                                    onStarClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        if (doc.isImportant) unstarringDoc = doc else onToggleImportant(doc, true)
                                                    },
                                                    onExpiryBadgeClick = { expiryEditingDoc = doc },
                                                    onExportHubClick = { onOpenExportHub(doc) },
                                                    onShareClick = { onShareDocument(doc) },
                                                    onDeleteClick = { deletingDoc = doc },
                                                    enableSharedElement = pageIdx == pagerState.currentPage,
                                                    nowMillis = liveNowMillis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (rowDocs.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    items(bucketDocs, key = { it.id }) { doc ->
                                        Box(modifier = Modifier.animateItem()) {
                                            LibraryDocCard(
                                                doc = doc,
                                                searchQuery = searchQuery,
                                                assignableGroups = assignableGroups,
                                                selectionMode = selectionMode,
                                                isPicked = selectedIds.contains(doc.id),
                                                darkTheme = darkTheme,
                                                cardBg = cardBg,
                                                cardBorder = cardBorder,
                                                subtleFill = subtleFill,
                                                showCloudDot = hasConnectedCloud,
                                                onCardClick = {
                                                    if (selectionMode) {
                                                        if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                    } else {
                                                        onOpenExportHub(doc)
                                                    }
                                                },
                                                onCardLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedIds.clear()
                                                        selectedIds.add(doc.id)
                                                    } else {
                                                        if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                    }
                                                },
                                                onStarClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    if (doc.isImportant) {
                                                        unstarringDoc = doc
                                                    } else {
                                                        onToggleImportant(doc, true)
                                                    }
                                                },
                                                onExpiryBadgeClick = { expiryEditingDoc = doc },
                                                onMoveClick = { movingDoc = doc },
                                                onPreviewClick = { previewingDoc = doc },
                                                onExportHubClick = { onOpenExportHub(doc) },
                                                onEditClick = { onOpenDocument(doc) },
                                                onShareClick = { onShareDocument(doc) },
                                                onCompressClick = { onCompressLargeDoc(doc) },
                                                onDeleteClick = { deletingDoc = doc },
                                                enableSharedElement = pageIdx == pagerState.currentPage,
                                                nowMillis = liveNowMillis
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (isGridView) {
                            val gridRows = pageDocs.chunked(2)
                            items(gridRows, key = { row -> "flat_grid_${row.joinToString("_") { it.id }}" }) { rowDocs ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rowDocs.forEach { doc ->
                                        LibraryDocGridCard(
                                            doc = doc,
                                            selectionMode = selectionMode,
                                            isPicked = selectedIds.contains(doc.id),
                                            cardBg = cardBg,
                                            cardBorder = cardBorder,
                                            subtleFill = subtleFill,
                                            darkTheme = darkTheme,
                                            onCardClick = {
                                                if (selectionMode) {
                                                    if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                } else {
                                                    onOpenExportHub(doc)
                                                }
                                            },
                                            onCardLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!selectionMode) {
                                                    selectionMode = true
                                                    selectedIds.clear()
                                                    selectedIds.add(doc.id)
                                                } else {
                                                    if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                                }
                                            },
                                            onStarClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                if (doc.isImportant) unstarringDoc = doc else onToggleImportant(doc, true)
                                            },
                                            onExpiryBadgeClick = { expiryEditingDoc = doc },
                                            onExportHubClick = { onOpenExportHub(doc) },
                                            onShareClick = { onShareDocument(doc) },
                                            onDeleteClick = { deletingDoc = doc },
                                            enableSharedElement = pageIdx == pagerState.currentPage,
                                            nowMillis = liveNowMillis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowDocs.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(pageDocs, key = { it.id }) { doc ->
                                Box(modifier = Modifier.animateItem()) {
                                    LibraryDocCard(
                                        doc = doc,
                                        searchQuery = searchQuery,
                                        assignableGroups = assignableGroups,
                                        selectionMode = selectionMode,
                                        isPicked = selectedIds.contains(doc.id),
                                        darkTheme = darkTheme,
                                        cardBg = cardBg,
                                        cardBorder = cardBorder,
                                        subtleFill = subtleFill,
                                        showCloudDot = hasConnectedCloud,
                                        onCardClick = {
                                            if (selectionMode) {
                                                if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                            } else {
                                                onOpenExportHub(doc)
                                            }
                                        },
                                        onCardLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (!selectionMode) {
                                                selectionMode = true
                                                selectedIds.clear()
                                                selectedIds.add(doc.id)
                                            } else {
                                                if (selectedIds.contains(doc.id)) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                            }
                                        },
                                        onStarClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (doc.isImportant) {
                                                unstarringDoc = doc
                                            } else {
                                                onToggleImportant(doc, true)
                                            }
                                        },
                                        onExpiryBadgeClick = { expiryEditingDoc = doc },
                                        onMoveClick = { movingDoc = doc },
                                        onPreviewClick = { previewingDoc = doc },
                                        onExportHubClick = { onOpenExportHub(doc) },
                                        onEditClick = { onOpenDocument(doc) },
                                        onShareClick = { onShareDocument(doc) },
                                        onCompressClick = { onCompressLargeDoc(doc) },
                                        onDeleteClick = { deletingDoc = doc },
                                        enableSharedElement = pageIdx == pagerState.currentPage,
                                        nowMillis = liveNowMillis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Large Draggable Floating Animated Thumb-Zone Lock Orb inside ⭐ Important Tab
            if (isImportantTab) {
                val density = LocalDensity.current
                val orbSizeDp = 66.dp
                val marginDp = 12.dp
                val orbSizePx = with(density) { orbSizeDp.toPx() }
                val marginPx = with(density) { marginDp.toPx() }

                var dragOffsetX by remember { mutableFloatStateOf(0f) }
                var dragOffsetY by remember { mutableFloatStateOf(0f) }
                var isDraggingOrb by remember { mutableStateOf(false) }

                val orbScale by animateFloatAsState(
                    targetValue = if (isDraggingOrb) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                    label = "lockOrbScale"
                )
                val lockRotation by animateFloatAsState(
                    targetValue = when {
                        isImportantLockedNow -> 0f
                        importantLockEnabled -> -10f
                        else -> 8f
                    },
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
                    label = "lockOrbTilt"
                )
                val pulseTransition = rememberInfiniteTransition(label = "lockOrbPulse")
                val haloScale by pulseTransition.animateFloat(
                    initialValue = 0.96f,
                    targetValue = 1.16f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1400),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "lockHaloScale"
                )
                val haloAlpha by pulseTransition.animateFloat(
                    initialValue = 0.34f,
                    targetValue = 0.08f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1400),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "lockHaloAlpha"
                )

                val orbBaseColor by animateColorAsState(
                    targetValue = when {
                        isImportantLockedNow -> LumenAmber
                        importantLockEnabled -> glossPalette.accentDeep
                        else -> glossPalette.panelTop
                    },
                    animationSpec = tween(240),
                    label = "lockOrbBaseColor"
                )
                val orbAccentColor by animateColorAsState(
                    targetValue = when {
                        isImportantLockedNow -> Color(0xFFD97706)
                        importantLockEnabled -> glossPalette.accent
                        else -> glossPalette.panelBottom
                    },
                    animationSpec = tween(240),
                    label = "lockOrbAccentColor"
                )
                val orbContentColor = when {
                    importantLockEnabled -> Color.White
                    else -> glossPalette.accent
                }
                val orbBorderColor = when {
                    isImportantLockedNow -> Color(0xFFFDE68A).copy(alpha = 0.85f)
                    importantLockEnabled -> glossPalette.rimTop.copy(alpha = 0.9f)
                    else -> glossPalette.accent.copy(alpha = 0.58f)
                }
                val orbLabel = when {
                    !importantLockEnabled -> "Lock"
                    importantUnlocked -> "Lock"
                    else -> "Unlock"
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = marginDp, bottom = marginDp)
                        .offset { IntOffset(dragOffsetX.roundToInt(), dragOffsetY.roundToInt()) }
                        .pointerInput(tabBoxSize) {
                            detectDragGestures(
                                onDragStart = {
                                    isDraggingOrb = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onDragEnd = { isDraggingOrb = false },
                                onDragCancel = { isDraggingOrb = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val minX = -((tabBoxSize.width - orbSizePx - marginPx * 2f).coerceAtLeast(0f))
                                    val minY = -((tabBoxSize.height - orbSizePx - marginPx * 2f).coerceAtLeast(0f))
                                    dragOffsetX = (dragOffsetX + dragAmount.x).coerceIn(minX, 0f)
                                    dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(minY, 0f)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Animated pulsing halo ring when vault lock is active
                    if (importantLockEnabled) {
                        Box(
                            modifier = Modifier
                                .size(orbSizeDp)
                                .graphicsLayer {
                                    scaleX = haloScale
                                    scaleY = haloScale
                                }
                                .clip(CircleShape)
                                .background(
                                    (if (isImportantLockedNow) LumenAmber else glossPalette.accent)
                                        .copy(alpha = haloAlpha)
                                )
                        )
                    }

                    // Main Draggable Glossy Floating Lock/Unlock Orb
                    Box(
                        modifier = Modifier
                            .size(orbSizeDp)
                            .graphicsLayer {
                                scaleX = orbScale
                                scaleY = orbScale
                            }
                            .shadow(
                                elevation = if (isDraggingOrb) 18.dp else 10.dp,
                                shape = CircleShape,
                                ambientColor = orbBaseColor.copy(alpha = 0.45f),
                                spotColor = orbBaseColor.copy(alpha = 0.55f)
                            )
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(orbBaseColor, orbAccentColor)
                                )
                            )
                            .border(1.5.dp, orbBorderColor, CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when {
                                    !importantLockEnabled -> onToggleImportantLock(true)
                                    importantUnlocked -> onRelockImportant()
                                    else -> onRequestUnlockImportant()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = Triple(importantLockEnabled, importantUnlocked, isImportantLockedNow),
                            transitionSpec = {
                                (scaleIn(initialScale = 0.72f, animationSpec = tween(220)) + fadeIn(tween(180))) togetherWith
                                    (scaleOut(targetScale = 0.72f, animationSpec = tween(160)) + fadeOut(tween(140)))
                            },
                            label = "lockOrbIconMorph"
                        ) { (enabled, unlocked, lockedNow) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        lockedNow -> Icons.Default.Lock
                                        enabled && unlocked -> Icons.Default.Lock
                                        else -> Icons.Default.LockOpen
                                    },
                                    contentDescription = orbLabel,
                                    tint = orbContentColor,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .graphicsLayer { rotationZ = lockRotation }
                                )
                                Text(
                                    text = orbLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = orbContentColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Open Editorial Capsule Group Filter Pills resting directly on canvas (zero track cage)
        LazyRow(
            state = groupStripState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(allGroups) { idx, group ->
                val isSelected = pagerState.currentPage == idx
                val isImportantTab = group == DocumentFolders.IMPORTANT
                val isShortTermTab = group == DocumentFolders.SHORT_TERM
                val isCustom = !DocumentFolders.isSystemTab(group)

                val tabAccent = when {
                    isImportantTab -> LumenAmber
                    else -> if (darkTheme) glossPalette.accent else glossPalette.accentDeep
                }

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                if (isImportantTab) LumenAmber.copy(alpha = if (darkTheme) 0.24f else 0.16f)
                                else glossPalette.navPillFill
                            } else {
                                glossPalette.surfaceBase.copy(alpha = if (darkTheme) 0.70f else 0.74f)
                            }
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.65.dp,
                            color = if (isSelected) {
                                if (isImportantTab) LumenAmber.copy(alpha = 0.55f) else glossPalette.navPillBorder.copy(alpha = 0.65f)
                            } else {
                                glossPalette.rimTop.copy(alpha = if (darkTheme) 0.26f else 0.65f)
                            },
                            shape = CircleShape
                        )
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = group,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp
                        ),
                        color = if (isSelected) tabAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (isShortTermTab && hasShortTermExpiringToday) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(LumenRose)
                        )
                    }
                    if (isCustom && isSelected) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Delete custom group",
                            tint = LumenRose,
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { deletingGroup = group }
                        )
                    }
                }
            }

            // "+ Group" Custom Group capsule pill
            item {
                val addTint = if (darkTheme) glossPalette.accent else glossPalette.accentDeep
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(glossPalette.navPillFill)
                        .border(0.75.dp, glossPalette.navPillBorder.copy(alpha = 0.45f), CircleShape)
                        .clickable {
                            newGroupName = ""
                            showCreateGroupDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = addTint, modifier = Modifier.size(13.dp))
                    Text(
                        text = "Group",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        color = addTint,
                        maxLines = 1
                    )
                }
            }
        }

        // Animated Bottom Dock: Floating Stadium Search + Action Capsules OR Multi-Select Floating Dock
        AnimatedContent(
            targetState = selectionMode,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                ) { it / 4 }) togetherWith
                    (fadeOut(tween(130)) + slideOutVertically(tween(130)) { it / 5 })
            },
            label = "bottomDockSwitch"
        ) { inSelection ->
            if (inSelection) {
                val allVisibleSelected = currentVisibleDocs.isNotEmpty() &&
                    currentVisibleDocs.all { it.id in selectedIds }
                val hasSelection = selectedIds.isNotEmpty()
                val canMerge = selectedIds.size >= 2

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .floatingGlassDock(
                            darkTheme = darkTheme,
                            cornerRadius = 24.dp,
                            accentRim = LumenSky,
                            elevation = 8.dp
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                ),
                                color = LumenSky
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (allVisibleSelected) "Clear All" else "Select All (${currentVisibleDocs.size})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = LumenEmerald,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            if (allVisibleSelected) {
                                                selectedIds.removeAll(currentVisibleDocs.map { it.id }.toSet())
                                            } else {
                                                currentVisibleDocs.forEach { d ->
                                                    if (!selectedIds.contains(d.id)) selectedIds.add(d.id)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "Done",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            selectionMode = false
                                            selectedIds.clear()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 1. Bulk Share
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (hasSelection) LumenSky.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable(enabled = hasSelection) {
                                        val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                        if (chosen.size == 1) {
                                            onShareDocument(chosen.first())
                                            selectionMode = false
                                            selectedIds.clear()
                                        } else if (chosen.size >= 2) {
                                            showBulkShareChoice = true
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "Share selected",
                                    tint = if (hasSelection) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Share",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasSelection) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                            }

                            // 1b. Batch Rename
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (hasSelection) LumenAmber.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable(enabled = hasSelection) { showBulkRenameDialog = true }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Default.DriveFileRenameOutline,
                                    contentDescription = "Batch rename selected",
                                    tint = if (hasSelection) LumenAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Rename",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasSelection) LumenAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    maxLines = 1
                                )
                            }

                            // 2. Bulk Move
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (hasSelection) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f) else Color.Transparent)
                                    .clickable(enabled = hasSelection) { showBulkMoveDialog = true }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Default.CreateNewFolder,
                                    contentDescription = "Move selected",
                                    tint = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Move",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                            }

                            // 3. Merge
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (canMerge) LumenEmerald.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable(enabled = canMerge) {
                                        val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                        selectionMode = false
                                        selectedIds.clear()
                                        if (chosen.size >= 2) onMergeDocuments(chosen)
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.MergeType,
                                    contentDescription = "Merge selected",
                                    tint = if (canMerge) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Merge",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (canMerge) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                            }

                            // 4. Bulk Delete
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (hasSelection) LumenRose.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable(enabled = hasSelection) { showBulkDeleteConfirm = true }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete selected",
                                    tint = if (hasSelection) LumenRose else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Delete",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasSelection) LumenRose else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }
                }
            } else {
                // Open floating controls directly on canvas (no giant rectangular dock wrapper!)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Floating Stadium Search Capsule (searches Titles + Inside-Document OCR Text)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .floatingGlassDock(
                                darkTheme = darkTheme,
                                cornerRadius = 24.dp,
                                accentRim = if (filterState.hasNonDefaultState) LumenSky else glossPalette.accent,
                                elevation = 6.dp
                            )
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search titles or text inside scans…",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(LumenSky),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { searchQuery = "" }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        // Filter / Date Range trigger pill
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(
                                    if (filterState.hasNonDefaultState) LumenSky.copy(alpha = 0.20f)
                                    else Color.Transparent
                                )
                                .clickable { showFilterSheet = true }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Filter by date, age, size, sort",
                                tint = if (filterState.hasNonDefaultState) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            if (filterState.activeFilterCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(LumenSkyDeep)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "${filterState.activeFilterCount}",
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Grid / List View Toggle
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(
                                    if (isGridView) LumenSky.copy(alpha = 0.20f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleGridView(!isGridView)
                                }
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = if (isGridView) "Switch to List View" else "Switch to Grid View",
                                tint = if (isGridView) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // Ergonomic Stadium Action Pills floating directly on canvas
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1.15f)
                                .height(48.dp)
                                .raisedAccentButton(
                                    accentDeep = LumenSkyDeep,
                                    accentBright = LumenSky,
                                    cornerRadius = 24.dp
                                )
                                .clickable { onStartNewScan(activeTargetFolder) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Scan",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .floatingGlassDock(
                                    darkTheme = darkTheme,
                                    cornerRadius = 24.dp,
                                    accentRim = LumenSky,
                                    elevation = 6.dp
                                )
                                .clickable { onImportFiles(activeTargetFolder) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                tint = LumenSky,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Import",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }

                        if (documents.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .floatingGlassDock(
                                        darkTheme = darkTheme,
                                        cornerRadius = 24.dp,
                                        accentRim = LumenSky,
                                        elevation = 6.dp
                                    )
                                    .clickable {
                                        selectionMode = true
                                        selectedIds.clear()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.CheckBox,
                                    contentDescription = "Select multiple documents",
                                    tint = LumenSky,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheet: Date Range / Older-Files / Smart Filters / Sort
    if (showFilterSheet) {
        LibraryFilterSheet(
            allActiveDocs = documents,
            filterState = filterState,
            darkTheme = darkTheme,
            onFilterChange = { filterState = it },
            onDismiss = { showFilterSheet = false }
        )
    }

    // Dialog: Confirm Un-Starring an Important Document (followed by 5-sec Undo snackbar!)
    val unstarTarget = unstarringDoc
    if (unstarTarget != null) {
        AlertDialog(
            onDismissRequest = { unstarringDoc = null },
            title = { Text("Remove from ⭐ Important?") },
            text = {
                Text("\"${unstarTarget.title}\" will be removed from ⭐ Important protection, but stays safely in All.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenAmber),
                    onClick = {
                        unstarringDoc = null
                        onToggleImportant(unstarTarget, false)
                    }
                ) {
                    Text("Remove Star", color = Color.Black, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { unstarringDoc = null }) { Text("Keep Important") }
            }
        )
    }

    // Dialog: Quick Short-Term / Permanent Retention Editor for any existing document
    val expTarget = expiryEditingDoc
    if (expTarget != null) {
        AlertDialog(
            onDismissRequest = { expiryEditingDoc = null },
            title = { Text("Retention · ${expTarget.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val expTargetAt = expTarget.expiresAt
                    Text(
                        text = if (expTarget.isShortTerm && expTargetAt != null) {
                            val (lbl, _) = formatShortTermBadge(expTargetAt, liveNowMillis)
                            "Currently Short-Term ($lbl). When it expires, it moves safely to Expiry Bin."
                        } else {
                            "Currently Permanent. Set a Short-Term timer to auto-move to Expiry Bin after use."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1 to "24h", 3 to "3 Days", 7 to "7 Days", 15 to "15 Days", 30 to "30 Days").forEach { (d, lbl) ->
                            OutlinedButton(
                                onClick = {
                                    onUpdateDocExpiry(expTarget, System.currentTimeMillis() + d.toLong() * DAY_MS_LIB)
                                    expiryEditingDoc = null
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text(lbl, maxLines = 1) }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            expiryEditingDoc = null
                            customExpiryPickerDoc = expTarget
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Pick Custom Expiry Date…")
                    }
                    if (expTarget.isShortTerm) {
                        Button(
                            onClick = {
                                onUpdateDocExpiry(expTarget, null)
                                expiryEditingDoc = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AllInclusive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Keep Permanent", color = Color.White)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expiryEditingDoc = null }) { Text("Close") }
            }
        )
    }

    val pickerDoc = customExpiryPickerDoc
    if (pickerDoc != null) {
        val dpState = rememberDatePickerState(
            initialSelectedDateMillis = pickerDoc.expiresAt ?: (System.currentTimeMillis() + 7L * DAY_MS_LIB)
        )
        DatePickerDialog(
            onDismissRequest = { customExpiryPickerDoc = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = dpState.selectedDateMillis
                        if (picked != null) {
                            val targetMs = maxOf(picked + DAY_MS_LIB - 60_000L, System.currentTimeMillis() + 3_600_000L)
                            onUpdateDocExpiry(pickerDoc, targetMs)
                        }
                        customExpiryPickerDoc = null
                    }
                ) { Text("Set Expiry") }
            },
            dismissButton = {
                TextButton(onClick = { customExpiryPickerDoc = null }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = dpState)
        }
    }

    // Dialog 1: Create Custom Group
    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text("Create Custom Group") },
            text = {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { if (it.length <= 24) newGroupName = it },
                    placeholder = { Text("e.g. College, Bank KYC, Tax 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newGroupName.trim().isNotEmpty() && !DocumentFolders.isSystemTab(newGroupName.trim()),
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    onClick = {
                        val cleaned = newGroupName.trim()
                        if (cleaned.isNotEmpty() && !DocumentFolders.isSystemTab(cleaned)) {
                            onCreateCustomFolder(cleaned)
                            showCreateGroupDialog = false
                            val targetIdx = allGroups.indexOfFirst { it.equals(cleaned, ignoreCase = true) }
                                .takeIf { it >= 0 } ?: allGroups.size
                            scope.launch {
                                pagerState.animateScrollToPage(targetIdx.coerceAtMost(allGroups.size))
                            }
                        }
                    }
                ) {
                    Text("Create", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Dialog 2A: Delete Custom Group — 2 Clear Options (Delete Group Only vs Delete Group + Files)
    val delGrp = deletingGroup
    if (delGrp != null) {
        val docsInGrp = documents.filter { it.folder.equals(delGrp, ignoreCase = true) }
        val importantInGrp = docsInGrp.count { it.isImportant }
        val normalInGrp = docsInGrp.size - importantInGrp
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("Delete group \"$delGrp\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (docsInGrp.isEmpty()) {
                            "This group is currently empty."
                        } else {
                            "This group contains ${docsInGrp.size} scan(s). Choose how you want to delete it:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Option 1: Delete Group Only (files stay safe in All)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(LumenSky.copy(alpha = 0.14f))
                            .border(1.dp, LumenSky.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                            .clickable {
                                onDeleteCustomFolder(delGrp, false)
                                deletingGroup = null
                                scope.launch { pagerState.animateScrollToPage(allTabIndex) }
                            }
                            .padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Delete Group Only", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Text(
                                text = "Removes tab only — all scans remain safely in All.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Option 2: Delete Group + Files inside (asks Reconfirmation — no password needed; ⭐ Important files auto-protected!)
                    if (docsInGrp.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(LumenRose.copy(alpha = 0.13f))
                                .border(1.dp, LumenRose.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                                .clickable {
                                    deletingGroup = null
                                    confirmingDeleteGroupWithFiles = delGrp
                                }
                                .padding(11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Delete Group + Files ($normalInGrp)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = LumenRose
                                )
                                Text(
                                    text = if (importantInGrp > 0) {
                                        "Moves $normalInGrp scan(s) to Expiry Bin · $importantInGrp ⭐ Important scan(s) auto-protected."
                                    } else {
                                        "Moves all ${docsInGrp.size} scan(s) in this group to Expiry Bin."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { deletingGroup = null }) { Text("Cancel") }
            }
        )
    }

    // Dialog 2B: Reconfirmation for Delete Group + Files (NO password needed for normal files!)
    val delGrpWithFiles = confirmingDeleteGroupWithFiles
    if (delGrpWithFiles != null) {
        val docsInGrp = documents.filter { it.folder.equals(delGrpWithFiles, ignoreCase = true) }
        val importantInGrp = docsInGrp.count { it.isImportant }
        val normalInGrp = docsInGrp.size - importantInGrp
        AlertDialog(
            onDismissRequest = { confirmingDeleteGroupWithFiles = null },
            title = { Text("Reconfirm Group & Files Delete") },
            text = {
                Text(
                    if (importantInGrp > 0) {
                        "Delete group \"$delGrpWithFiles\" and move $normalInGrp scan(s) to Expiry Bin?\n\n$importantInGrp ⭐ Important scan(s) will stay protected in All & ⭐ Important."
                    } else {
                        "Are you sure you want to delete \"$delGrpWithFiles\" and move all $normalInGrp scan(s) inside it to the Expiry Bin?"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        onDeleteCustomFolder(delGrpWithFiles, true)
                        confirmingDeleteGroupWithFiles = null
                        scope.launch { pagerState.animateScrollToPage(allTabIndex) }
                    }
                ) {
                    Text("Confirm Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDeleteGroupWithFiles = null }) { Text("Cancel") }
            }
        )
    }

    // Dialog 3: Move Single Document to Any Group
    val docToMove = movingDoc
    if (docToMove != null) {
        AlertDialog(
            onDismissRequest = { movingDoc = null },
            title = { Text("Move \"${docToMove.title}\"") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isUnassigned = assignableGroups.none { it.equals(docToMove.folder, ignoreCase = true) }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isUnassigned) LumenSky.copy(alpha = 0.16f) else subtleFill)
                                .clickable {
                                    onMoveDocumentsToFolder(listOf(docToMove.id), DocumentFolders.UNASSIGNED)
                                    movingDoc = null
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "All (No Group)",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isUnassigned) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isUnassigned) LumenSky else MaterialTheme.colorScheme.onSurface
                            )
                            if (isUnassigned) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = LumenSky, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    items(assignableGroups) { grp ->
                        val isCurrent = docToMove.folder.equals(grp, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) LumenSky.copy(alpha = 0.16f) else subtleFill)
                                .clickable {
                                    onMoveDocumentsToFolder(listOf(docToMove.id), grp)
                                    movingDoc = null
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = grp,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isCurrent) LumenSky else MaterialTheme.colorScheme.onSurface
                            )
                            if (isCurrent) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = LumenSky, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenEmerald.copy(alpha = 0.14f))
                                .clickable {
                                    movingDoc = null
                                    newGroupName = ""
                                    showCreateGroupDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(18.dp))
                            Text("Create New Group…", style = MaterialTheme.typography.labelLarge, color = LumenEmerald)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingDoc = null }) { Text("Close") }
            }
        )
    }

    // Dialog 4: Manually Pick & Add Existing Scans into the Active Group
    val targetGrpForAdd = addingToGroup
    if (targetGrpForAdd != null) {
        val pickedForGroup = remember(targetGrpForAdd, documents) {
            mutableStateListOf<String>().apply {
                documents.filter { it.folder.equals(targetGrpForAdd, ignoreCase = true) }.forEach { add(it.id) }
            }
        }
        AlertDialog(
            onDismissRequest = { addingToGroup = null },
            title = { Text("Add Scans to \"$targetGrpForAdd\"") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(documents, key = { it.id }) { doc ->
                        val checked = pickedForGroup.contains(doc.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (checked) LumenSky.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable {
                                    if (checked) pickedForGroup.remove(doc.id) else pickedForGroup.add(doc.id)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { nowChecked ->
                                    if (nowChecked) {
                                        if (!pickedForGroup.contains(doc.id)) pickedForGroup.add(doc.id)
                                    } else {
                                        pickedForGroup.remove(doc.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${doc.pages.size} pg · ${doc.folder}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    onClick = {
                        val toAdd = pickedForGroup.toList()
                        val toUnassign = documents
                            .filter { it.folder.equals(targetGrpForAdd, ignoreCase = true) && it.id !in toAdd }
                            .map { it.id }
                        if (toAdd.isNotEmpty()) onMoveDocumentsToFolder(toAdd, targetGrpForAdd)
                        if (toUnassign.isNotEmpty()) onMoveDocumentsToFolder(toUnassign, DocumentFolders.UNASSIGNED)
                        addingToGroup = null
                    }
                ) {
                    Text("Save (${pickedForGroup.size})", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { addingToGroup = null }) { Text("Cancel") }
            }
        )
    }

    val previewTarget = previewingDoc
    if (previewTarget != null) {
        BuiltInPdfViewerDialog(
            document = previewTarget,
            darkTheme = darkTheme,
            initialQuality = defaultQuality,
            pageSetup = pageSetup,
            onDismiss = { previewingDoc = null },
            onEditDocument = onOpenDocument,
            onConvertToWord = { targetDoc ->
                previewingDoc = null
                onConvertToWord(targetDoc)
            },
            onSharePdfFile = onSharePdfFile,
            onUploadToDrive = onUploadDocumentToDrive
        )
    }

    // Dialog 5: Bulk Share Choice
    if (showBulkShareChoice) {
        val chosenDocs = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
        AlertDialog(
            onDismissRequest = { showBulkShareChoice = false },
            title = { Text("Share ${chosenDocs.size} Documents") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(LumenSky.copy(alpha = 0.14f))
                            .border(1.dp, LumenSky.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable {
                                showBulkShareChoice = false
                                selectionMode = false
                                selectedIds.clear()
                                if (chosenDocs.isNotEmpty()) onShareMultipleIndividual(chosenDocs)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = LumenSky, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Individual Files (${chosenDocs.size} PDFs)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Share each document separately with its own filename",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(LumenEmerald.copy(alpha = 0.14f))
                            .border(1.dp, LumenEmerald.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable {
                                showBulkShareChoice = false
                                selectionMode = false
                                selectedIds.clear()
                                if (chosenDocs.isNotEmpty()) onShareMultipleCombined(chosenDocs)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val totalPgs = chosenDocs.sumOf { it.pages.size }
                            Text(
                                text = "Single Combined PDF ($totalPgs pgs)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Merge all selected documents into 1 PDF file and share",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBulkShareChoice = false }) { Text("Cancel") }
            }
        )
    }

    // Dialog 5b: Batch Rename Selected Documents (with Date & Index Suffix Pattern + Live Preview)
    if (showBulkRenameDialog) {
        val chosenDocs = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
        BatchRenameDialog(
            selectedDocs = chosenDocs,
            darkTheme = darkTheme,
            onDismiss = { showBulkRenameDialog = false },
            onApplyRenames = { renameMap ->
                showBulkRenameDialog = false
                selectionMode = false
                selectedIds.clear()
                if (renameMap.isNotEmpty()) {
                    onBatchRenameDocuments(renameMap)
                }
            }
        )
    }

    // Dialog 6: Bulk Move
    if (showBulkMoveDialog) {
        val idsToMove = selectedIds.toList()
        AlertDialog(
            onDismissRequest = { showBulkMoveDialog = false },
            title = { Text("Move ${idsToMove.size} Scan(s) to Group") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(subtleFill)
                                .clickable {
                                    onMoveDocumentsToFolder(idsToMove, DocumentFolders.UNASSIGNED)
                                    showBulkMoveDialog = false
                                    selectionMode = false
                                    selectedIds.clear()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("All (No Group)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    items(assignableGroups) { grp ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(subtleFill)
                                .clickable {
                                    onMoveDocumentsToFolder(idsToMove, grp)
                                    showBulkMoveDialog = false
                                    selectionMode = false
                                    selectedIds.clear()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(grp, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenEmerald.copy(alpha = 0.14f))
                                .clickable {
                                    showBulkMoveDialog = false
                                    newGroupName = ""
                                    showCreateGroupDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(18.dp))
                            Text("Create New Group…", style = MaterialTheme.typography.labelLarge, color = LumenEmerald)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBulkMoveDialog = false }) { Text("Close") }
            }
        )
    }

    // Dialog 7: Bulk Delete Confirmation (Auto-Protects ⭐ Important files & shreds confirmed docs!)
    if (showBulkDeleteConfirm) {
        val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
        val protectedImportant = chosen.filter { it.isImportant }
        val deletableNormal = chosen.filterNot { it.isImportant }
        if (deletableNormal.isEmpty()) {
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                title = { Text("⭐ Important Scans Protected") },
                text = {
                    Text("All ${protectedImportant.size} selected scan(s) are marked ⭐ Important. Important files must be deleted individually with Android Screen Lock verification.")
                },
                confirmButton = {
                    TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("Got It") }
                }
            )
        } else {
            ShredDeleteConfirmDialog(
                title = "Shred & Move ${deletableNormal.size} scan(s) to Bin?",
                message = if (protectedImportant.isNotEmpty()) {
                    "Shred & move ${deletableNormal.size} scan(s) to Expiry Bin?\n\n${protectedImportant.size} ⭐ Important scan(s) will be skipped and kept safe."
                } else {
                    "Shred & move ${deletableNormal.size} selected scan(s) to the Expiry Bin? You can restore them anytime before expiry."
                },
                darkTheme = darkTheme,
                confirmLabel = "Shred & Delete",
                onConfirmShred = {
                    val idsToDelete = deletableNormal.map { it.id }
                    val firstCoverPath = deletableNormal.firstOrNull()?.pages?.firstOrNull()?.processedPath
                    showBulkDeleteConfirm = false
                    selectionMode = false
                    selectedIds.clear()
                    scope.launch {
                        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            if (idsToDelete.size == 1 && !firstCoverPath.isNullOrBlank()) {
                                ScanStorage.decodeSampledBitmap(firstCoverPath, 1000)
                            } else {
                                null
                            }
                        } ?: createSyntheticPaperBitmap(
                            title = "${idsToDelete.size} Scanned Documents",
                            subtitle = deletableNormal.take(2).joinToString(" · ") { it.title },
                            badge = "MOVE TO BIN"
                        )
                        pendingShredTask = bmp to { onDeleteDocuments(idsToDelete) }
                    }
                },
                onDismiss = { showBulkDeleteConfirm = false }
            )
        }
    }

    // Dialog 8: Single Document Delete (⭐ Important requires Reconfirmation + Android Screen Lock!)
    val target = deletingDoc
    if (target != null) {
        ShredDeleteConfirmDialog(
            title = if (target.isImportant) "Delete ⭐ Important Scan?" else "Move scan to Expiry Bin?",
            message = if (target.isImportant) {
                "\"${target.title}\" is protected in ⭐ Important. Shredding it requires your Android Screen Lock (Fingerprint / PIN / Pattern) verification."
            } else {
                "Shred & move \"${target.title}\" to the Expiry Bin? You can restore it anytime before bin expiry."
            },
            darkTheme = darkTheme,
            confirmLabel = if (target.isImportant) "Verify & Shred" else "Shred & Delete",
            onConfirmShred = {
                deletingDoc = null
                if (target.isImportant) {
                    onRequestImportantDelete(target)
                } else {
                    val coverPath = target.pages.firstOrNull()?.processedPath
                    scope.launch {
                        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            coverPath?.let { ScanStorage.decodeSampledBitmap(it, 1000) }
                        } ?: createSyntheticPaperBitmap(
                            title = target.title,
                            subtitle = "${target.pages.size} page(s) · Expiry Bin",
                            badge = "LUMENSCAN"
                        )
                        pendingShredTask = bmp to { onDeleteDocument(target.id) }
                    }
                }
            },
            onDismiss = { deletingDoc = null }
        )
    }

    val activeShred = pendingShredTask
    if (activeShred != null) {
        FullscreenShredderModal(
            bitmap = activeShred.first,
            onFinished = {
                val action = activeShred.second
                pendingShredTask = null
                action()
            }
        )
    }
}

@Composable
private fun ActiveFilterBadge(
    label: String,
    accent: Color,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(0.8.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .clickable(onClick = onRemove)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = accent,
            maxLines = 1
        )
        Icon(Icons.Default.Close, contentDescription = "Remove filter", tint = accent, modifier = Modifier.size(12.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryDocCard(
    doc: SavedDocument,
    searchQuery: String,
    assignableGroups: List<String>,
    selectionMode: Boolean,
    isPicked: Boolean,
    darkTheme: Boolean,
    cardBg: Color,
    cardBorder: Color,
    subtleFill: Color,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onStarClick: () -> Unit,
    onExpiryBadgeClick: () -> Unit,
    onMoveClick: () -> Unit,
    onPreviewClick: () -> Unit,
    onExportHubClick: () -> Unit,
    onEditClick: () -> Unit,
    onShareClick: () -> Unit,
    onCompressClick: () -> Unit,
    onDeleteClick: () -> Unit,
    enableSharedElement: Boolean = false,
    showCloudDot: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
    modifier: Modifier = Modifier
) {
    val coverPath = doc.pages.firstOrNull()?.processedPath
    val cover by androidx.compose.runtime.produceState<Bitmap?>(initialValue = null, coverPath) {
        value = if (coverPath != null) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ScanStorage.decodeSampledBitmap(coverPath, 320)
            }
        } else null
    }
    val sizeBytes = remember(doc.id, doc.updatedAt, doc.pages.size) {
        PdfUtils.scannedSizeBytes(doc.pages)
    }
    val sizeText = remember(sizeBytes) { PdfUtils.formatBytes(sizeBytes) }
    val isLarge = sizeBytes >= 5L * 1024L * 1024L
    val dateStr = remember(doc.updatedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt))
    }
    val q = searchQuery.trim()
    val matchedInOcrOnly = q.isNotBlank() &&
        !doc.title.contains(q, ignoreCase = true) &&
        (doc.ocrSearchText.contains(q, ignoreCase = true) || doc.tags.any { it.contains(q, ignoreCase = true) })

    // Spring bounce animation when starring / unstarring
    val starScale by animateFloatAsState(
        targetValue = if (doc.isImportant) 1.15f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "starBounce"
    )
    val animatedBorder by animateColorAsState(
        targetValue = when {
            isPicked -> LumenSky
            doc.isImportant -> LumenAmber.copy(alpha = 0.55f)
            else -> cardBorder
        },
        animationSpec = tween(180),
        label = "docCardBorder"
    )

    val docPalette = LocalGlossPalette.current
    val gradientEnabled = com.lumenscan.app.ui.theme.LocalGradientThemesEnabled.current
    val cardShape = RoundedCornerShape(16.dp)
    val coverShape = RoundedCornerShape(10.dp)
    val hasCustomGroup = assignableGroups.any { it.equals(doc.folder, ignoreCase = true) }
    val cardBrush = Brush.verticalGradient(
        colors = when {
            isPicked -> listOf(
                docPalette.accent.copy(alpha = if (darkTheme) 0.28f else 0.20f),
                docPalette.accentDeep.copy(alpha = if (darkTheme) 0.18f else 0.12f)
            )
            doc.isImportant -> listOf(
                LumenAmber.copy(alpha = if (darkTheme) 0.16f else 0.12f),
                docPalette.panelBottom.copy(alpha = if (darkTheme) 0.72f else 0.80f)
            )
            gradientEnabled -> listOf(
                docPalette.panelTop.copy(alpha = if (darkTheme) 0.84f else 0.88f),
                docPalette.panelBottom.copy(alpha = if (darkTheme) 0.74f else 0.76f)
            )
            else -> listOf(cardBg.copy(alpha = 0.94f), cardBg.copy(alpha = 0.94f))
        }
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBrush)
            .border(
                width = if (isPicked) 1.25.dp else 0.7.dp,
                color = animatedBorder.copy(alpha = if (isPicked) 0.92f else if (darkTheme) 0.42f else 0.78f),
                shape = cardShape
            )
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onCardLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (isPicked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (isPicked) "Selected" else "Not selected",
                    tint = if (isPicked) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(18.dp)
                )
            }

            // Compact floating paper cover centered cleanly beside Title + Meta + Single Action Strip
            Box(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .width(44.dp)
                    .aspectRatio(0.74f)
                    .lumenSharedElement("doc-cover-${doc.id}", enabled = enableSharedElement)
                    .shadow(
                        elevation = if (darkTheme) 4.dp else 5.dp,
                        shape = coverShape,
                        ambientColor = docPalette.accent.copy(alpha = 0.22f),
                        clip = false
                    )
                    .clip(coverShape)
                    .background(if (darkTheme) docPalette.surfaceVariant else Color.White)
                    .border(
                        width = 0.7.dp,
                        color = if (doc.isImportant) LumenAmber.copy(alpha = 0.65f)
                        else docPalette.rimTop.copy(alpha = if (darkTheme) 0.35f else 0.88f),
                        shape = coverShape
                    )
            ) {
                val coverBmp = cover
                if (coverBmp != null) {
                    Image(
                        bitmap = coverBmp.asImageBitmap(),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (doc.pages.size > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC070A10))
                            .padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                    ) {
                        Text(
                            text = "${doc.pages.size}P",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            color = Color.White
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                // Line 1: Crisp Title + Cloud Sync Dot + Compact Group / Expiry status badges
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            lineHeight = 16.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .lumenSharedBounds("doc-title-${doc.id}", enabled = enableSharedElement)
                    )
                    if (showCloudDot) {
                        val isSynced = !doc.driveFileId.isNullOrBlank()
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isSynced) LumenEmerald else LumenAmber)
                        )
                    }
                    if (hasCustomGroup) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(LumenSky.copy(alpha = 0.14f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = doc.folder,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
                                color = LumenSky,
                                maxLines = 1
                            )
                        }
                    }
                    val docExpiresAt = doc.expiresAt
                    if (doc.isShortTerm && docExpiresAt != null) {
                        val (expText, urgent) = formatShortTermBadge(docExpiresAt, nowMillis)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background((if (urgent) LumenRose else LumenSky).copy(alpha = 0.15f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "⏳ $expText",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                                color = if (urgent) LumenRose else LumenSky,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Line 2: Compact Metadata + OCR / Smart Tag pills
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 1.dp, end = 6.dp)
                ) {
                    val pageLabel = if (doc.pages.size == 1) "1 pg" else "${doc.pages.size} pgs"
                    Text(
                        text = "$sizeText · $pageLabel · $dateStr",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (matchedInOcrOnly) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(LumenEmerald.copy(alpha = 0.16f))
                                .padding(horizontal = 4.dp, vertical = 0.5.dp)
                        ) {
                            Text(
                                text = "OCR",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                                color = LumenEmerald
                            )
                        }
                    }
                    doc.tags.take(2).forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(LumenSky.copy(alpha = 0.13f))
                                .padding(horizontal = 4.dp, vertical = 0.5.dp)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Medium),
                                color = LumenSky,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Line 3: Unified single 48dp quick-action bar (eliminates stacked 48dp rows for ~32% height reduction)
                val primaryActionTint = if (darkTheme) docPalette.accent else docPalette.accentDeep
                val subtleActionTint = MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onStarClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (doc.isImportant) Icons.Default.Star else Icons.Default.StarOutline,
                            contentDescription = if (doc.isImportant) "Important scan" else "Mark Important",
                            tint = if (doc.isImportant) LumenAmber else subtleActionTint.copy(alpha = 0.65f),
                            modifier = Modifier
                                .size(16.dp)
                                .scale(starScale)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onMoveClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (hasCustomGroup) Icons.Default.FolderOpen else Icons.Default.CreateNewFolder,
                            contentDescription = if (hasCustomGroup) "Group: ${doc.folder}" else "Move to Group",
                            tint = if (hasCustomGroup) LumenSky else subtleActionTint.copy(alpha = 0.78f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onPreviewClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF", tint = primaryActionTint, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onExportHubClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Outbox, contentDescription = "Export JPG / PDF Hub", tint = primaryActionTint, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onEditClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Filters", tint = subtleActionTint, modifier = Modifier.size(15.dp))
                    }
                    if (isLarge) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onCompressClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Compress, contentDescription = "Storage Saver Compress", tint = LumenAmber, modifier = Modifier.size(15.dp))
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onExpiryBadgeClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.AccessTime,
                                contentDescription = "Set Short-Term / Permanent",
                                tint = if (doc.isShortTerm) primaryActionTint else subtleActionTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onShareClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Quick Share PDF", tint = subtleActionTint, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onDeleteClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}
