package com.lumenscan.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

// Ergonomic Home / Document Library Screen:
// - Full left/right HorizontalPager swipe between groups (All, General, Certificates, ..., Custom Groups)
// - Long-press Multi-Select with checkboxes + Bulk Share (Individual PDFs or 1 Combined PDF), Move, Merge & Delete
// - Thumb-zone Group Pills strip docked cleanly at the bottom right above Search + Scan/Import
@OptIn(ExperimentalFoundationApi::class)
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
    onDeleteCustomFolder: (String) -> Unit,
    onStartNewScan: (String) -> Unit,
    onImportFiles: (String) -> Unit
) {
    val allGroups = remember(customFolders) { DocumentFolders.allFilterGroups(customFolders) }
    val assignableGroups = remember(customFolders) { DocumentFolders.allAssignableGroups(customFolders) }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { allGroups.size })
    val groupStripState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var movingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var addingToGroup by remember { mutableStateOf<String?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    // Unified Long-Press Multi-Select state (Bulk Share, Delete, Move, Merge)
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBulkShareChoice by remember { mutableStateOf(false) }
    var showBulkMoveDialog by remember { mutableStateOf(false) }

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

    // Keep bottom thumb-zone group pill synced & visible whenever user swipes left/right
    LaunchedEffect(pagerState.currentPage, allGroups.size) {
        val safeIdx = pagerState.currentPage.coerceIn(0, (allGroups.size - 1).coerceAtLeast(0))
        groupStripState.animateScrollToItem(safeIdx)
    }

    val currentGroup = allGroups.getOrElse(pagerState.currentPage) { "All" }
    val activeTargetFolder = if (currentGroup == "All") DocumentFolders.UNASSIGNED else currentGroup
    val currentVisibleDocs = remember(documents, searchQuery, currentGroup) {
        documents.filter { doc ->
            val folderMatch = currentGroup == "All" || doc.folder.equals(currentGroup, ignoreCase = true)
            val queryMatch = searchQuery.isBlank() || doc.title.contains(searchQuery.trim(), ignoreCase = true)
            folderMatch && queryMatch
        }
    }

    val cardBg = if (darkTheme) Color(0xFF101724) else Color(0xFFFFFFFF)
    val cardBorder = if (darkTheme) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val subtleFill = if (darkTheme) Color(0xFF161F30) else Color(0xFFF1F5F9)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {

        // Swipeable HorizontalPager across ALL Groups (Left/Right swipe switches groups smoothly!)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIdx ->
            val groupName = allGroups.getOrElse(pageIdx) { "All" }
            val pageDocs = remember(documents, searchQuery, groupName) {
                documents.filter { doc ->
                    val folderMatch = groupName == "All" || doc.folder.equals(groupName, ignoreCase = true)
                    val queryMatch = searchQuery.isBlank() || doc.title.contains(searchQuery.trim(), ignoreCase = true)
                    folderMatch && queryMatch
                }
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Minimal subtle group sub-header with quick "+ Add Scans" button for non-All groups
                if (groupName != "All" && documents.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$groupName · ${pageDocs.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(LumenSky.copy(alpha = 0.14f))
                                .clickable { addingToGroup = groupName }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = LumenSky, modifier = Modifier.size(14.dp))
                            Text(
                                text = "Add Scans",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = LumenSky
                            )
                        }
                    }
                }

                if (documents.isEmpty()) {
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
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(LumenSky.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = LumenSky,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = "No Scans Yet",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Tap Scan or Import below to capture crisp documents. Swipe left/right to switch groups.",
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
                                text = if (searchQuery.isNotBlank()) {
                                    "No matches in \"$groupName\""
                                } else {
                                    "No scans in \"$groupName\" yet"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (groupName != "All" && searchQuery.isBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(pageDocs, key = { it.id }) { doc ->
                            val cover = remember(doc.pages.firstOrNull()?.processedPath) {
                                doc.pages.firstOrNull()?.processedPath?.let { ScanStorage.decodeSampledBitmap(it, 320) }
                            }
                            val sizeText = remember(doc.id, doc.updatedAt, doc.pages.size) {
                                PdfUtils.formatBytes(PdfUtils.scannedSizeBytes(doc.pages))
                            }
                            val dateStr = remember(doc.updatedAt) {
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt))
                            }
                            val isPicked = selectedIds.contains(doc.id)

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isPicked) LumenSky.copy(alpha = if (darkTheme) 0.14f else 0.08f) else cardBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isPicked) 1.5.dp else 1.dp,
                                        color = if (isPicked) LumenSky else cardBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                if (isPicked) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                            } else {
                                                previewingDoc = doc
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (!selectionMode) {
                                                selectionMode = true
                                                selectedIds.clear()
                                                selectedIds.add(doc.id)
                                            } else {
                                                if (isPicked) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                            }
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Visible selection checkbox when Multi-Select mode is active
                                    if (selectionMode) {
                                        Icon(
                                            imageVector = if (isPicked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = if (isPicked) "Selected" else "Not selected",
                                            tint = if (isPicked) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(56.dp)
                                            .aspectRatio(0.75f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (darkTheme) Color(0xFF0A0F1A) else Color(0xFFE2E8F0))
                                            .border(0.75.dp, cardBorder, RoundedCornerShape(8.dp))
                                    ) {
                                        if (cover != null) {
                                            Image(
                                                bitmap = cover.asImageBitmap(),
                                                contentDescription = doc.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        if (doc.pages.size > 1) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(3.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(Color(0xCC070A10))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "${doc.pages.size}P",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = doc.title,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            // Tap group pill directly on any card to move scan to a group!
                                            val hasCustomGroup = assignableGroups.any { it.equals(doc.folder, ignoreCase = true) }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(
                                                        if (hasCustomGroup) LumenSky.copy(alpha = 0.13f)
                                                        else subtleFill
                                                    )
                                                    .clickable { movingDoc = doc }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = if (hasCustomGroup) "${doc.folder} ▾" else "+ Group",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = if (hasCustomGroup) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }

                                        val pageLabel = if (doc.pages.size == 1) "1 pg" else "${doc.pages.size} pgs"
                                        Text(
                                            text = "$sizeText · $pageLabel · $dateStr",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(onClick = { previewingDoc = doc }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF", tint = LumenSky, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onOpenExportHub(doc) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Outbox, contentDescription = "Export JPG / PDF Hub", tint = LumenEmerald, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onOpenDocument(doc) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit Filters", modifier = Modifier.size(17.dp))
                                            }
                                            IconButton(onClick = { movingDoc = doc }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Move to Group", tint = LumenSky, modifier = Modifier.size(17.dp))
                                            }
                                            IconButton(onClick = { onShareDocument(doc) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Share, contentDescription = "Quick Share PDF", modifier = Modifier.size(17.dp))
                                            }
                                            IconButton(onClick = { deletingDoc = doc }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LumenRose, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Thumb-Zone Group Filter Strip (Synced with Left/Right Swipe + Custom "+ Group" creation!)
        LazyRow(
            state = groupStripState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(allGroups) { idx, group ->
                val isSelected = pagerState.currentPage == idx
                val isCustom = DocumentFolders.PRESETS.none { it.equals(group, ignoreCase = true) }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) LumenSky.copy(alpha = if (darkTheme) 0.24f else 0.16f)
                            else subtleFill
                        )
                        .border(
                            width = 1.dp,
                            color = if (isSelected) LumenSky.copy(alpha = 0.72f) else cardBorder,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = group,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.sp
                        ),
                        color = if (isSelected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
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

            // "+ Group" Custom Group creator pill right inside thumb reach
            item {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(LumenEmerald.copy(alpha = if (darkTheme) 0.16f else 0.12f))
                        .border(1.dp, LumenEmerald.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable {
                            newGroupName = ""
                            showCreateGroupDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Group",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = LumenEmerald,
                        maxLines = 1
                    )
                }
            }
        }

        // Bottom Dock: switches cleanly between Multi-Select Bulk Action Bar and Search + Scan/Import Dock
        if (selectionMode) {
            val allVisibleSelected = currentVisibleDocs.isNotEmpty() &&
                currentVisibleDocs.all { it.id in selectedIds }
            val hasSelection = selectedIds.isNotEmpty()
            val canMerge = selectedIds.size >= 2

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, LumenSky.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Selection count + Select All / Cancel row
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
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable {
                                        if (allVisibleSelected) {
                                            selectedIds.removeAll(currentVisibleDocs.map { it.id }.toSet())
                                        } else {
                                            currentVisibleDocs.forEach { d ->
                                                if (!selectedIds.contains(d.id)) selectedIds.add(d.id)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable {
                                        selectionMode = false
                                        selectedIds.clear()
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // 4 Balanced Bulk Actions: Share (Individual or Single), Move, Merge, Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // 1. Bulk Share (opens Individual vs Single Combined PDF dialog when 2+ picked)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (hasSelection) LumenSky.copy(alpha = 0.16f) else subtleFill)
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
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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

                        // 2. Bulk Move to Group
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (hasSelection) subtleFill else subtleFill.copy(alpha = 0.5f))
                                .clickable(enabled = hasSelection) { showBulkMoveDialog = true }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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

                        // 3. Merge into 1 Library Document
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (canMerge) LumenEmerald.copy(alpha = 0.16f) else subtleFill.copy(alpha = 0.5f))
                                .clickable(enabled = canMerge) {
                                    val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                    selectionMode = false
                                    selectedIds.clear()
                                    if (chosen.size >= 2) onMergeDocuments(chosen)
                                }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (hasSelection) LumenRose.copy(alpha = 0.15f) else subtleFill.copy(alpha = 0.5f))
                                .clickable(enabled = hasSelection) { showBulkDeleteConfirm = true }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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
            // Sleek, low-height Bottom Dock combining Search bar + Scan / Import / Multi-Select right above NavigationBar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Compact 35dp Search field
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(35.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(subtleFill)
                            .border(0.75.dp, cardBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (currentGroup == "All") "Search documents…" else "Search in $currentGroup…",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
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
                                cursorBrush = SolidColor(LumenSky),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { searchQuery = "" }
                            )
                        }
                    }

                    // Slim 37dp Scan / Import / Multi-Select row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1.1f)
                                .height(37.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenSkyDeep)
                                .clickable { onStartNewScan(activeTargetFolder) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Scan",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(37.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(subtleFill)
                                .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
                                .clickable { onImportFiles(activeTargetFolder) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                tint = LumenSky,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Import",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }

                        if (documents.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(37.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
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
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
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
                    enabled = newGroupName.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    onClick = {
                        val cleaned = newGroupName.trim()
                        if (cleaned.isNotEmpty()) {
                            onCreateCustomFolder(cleaned)
                            showCreateGroupDialog = false
                            // Jump directly to the newly created group tab
                            val targetIdx = (allGroups.indexOfFirst { it.equals(cleaned, ignoreCase = true) })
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

    // Dialog 2: Delete Custom Group (moves any documents safely back to All)
    val delGrp = deletingGroup
    if (delGrp != null) {
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("Delete group \"$delGrp\"?") },
            text = { Text("Scans inside \"$delGrp\" will not be deleted — they will stay safely in All.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        onDeleteCustomFolder(delGrp)
                        deletingGroup = null
                        scope.launch { pagerState.animateScrollToPage(0) }
                    }
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGroup = null }) { Text("Cancel") }
            }
        )
    }

    // Dialog 3: Move Single Document to Any Group (or remove back to All / create New Group)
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
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (checked) pickedForGroup.remove(doc.id) else pickedForGroup.add(doc.id)
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChk ->
                                    if (isChk) {
                                        if (!pickedForGroup.contains(doc.id)) pickedForGroup.add(doc.id)
                                    } else {
                                        pickedForGroup.remove(doc.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val curLabel = if (assignableGroups.any { it.equals(doc.folder, ignoreCase = true) }) doc.folder else "All"
                                Text(
                                    text = "Currently: $curLabel · ${doc.pages.size} pg",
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
                        val toRemove = documents
                            .filter { it.folder.equals(targetGrpForAdd, ignoreCase = true) && !pickedForGroup.contains(it.id) }
                            .map { it.id }
                        if (toAdd.isNotEmpty()) onMoveDocumentsToFolder(toAdd, targetGrpForAdd)
                        if (toRemove.isNotEmpty()) onMoveDocumentsToFolder(toRemove, DocumentFolders.UNASSIGNED)
                        addingToGroup = null
                    }
                ) {
                    Text("Save Group", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { addingToGroup = null }) { Text("Cancel") }
            }
        )
    }

    val viewing = previewingDoc
    if (viewing != null) {
        BuiltInPdfViewerDialog(
            document = viewing,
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

    // Dialog 5: Bulk Share Choice (Individual Separate PDFs vs Combined Single PDF)
    if (showBulkShareChoice) {
        val chosenDocs = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
        AlertDialog(
            onDismissRequest = { showBulkShareChoice = false },
            title = { Text("Share ${chosenDocs.size} Documents") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Option A: Individual separate PDF files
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

                    // Option B: Combine into 1 single PDF file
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

    // Dialog 6: Bulk Move Selected Documents to Group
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

    // Dialog 7: Bulk Delete Confirmation
    if (showBulkDeleteConfirm) {
        val idsToDelete = selectedIds.toList()
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Delete ${idsToDelete.size} selected scan(s)?") },
            text = { Text("Remove all ${idsToDelete.size} selected documents from your device? Files already exported to Cloud Drive stay intact.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        onDeleteDocuments(idsToDelete)
                        showBulkDeleteConfirm = false
                        selectionMode = false
                        selectedIds.clear()
                    }
                ) {
                    Text("Delete All", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    val target = deletingDoc
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deletingDoc = null },
            title = { Text("Delete saved scan?") },
            text = { Text("Remove \"${target.title}\" from your device? Files already exported to Cloud Drive stay intact.") },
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
                TextButton(onClick = { deletingDoc = null }) { Text("Cancel") }
            }
        )
    }
}
