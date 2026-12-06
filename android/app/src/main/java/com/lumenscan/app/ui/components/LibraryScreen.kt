package com.lumenscan.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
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
import androidx.compose.ui.layout.ContentScale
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
// - Thumb-zone Group Pills strip docked cleanly at the bottom right above Search + Scan/Import
// - Create/Delete Custom Groups + Manual Move/Add Scans into any group in 1 tap
@Composable
fun LibraryScreen(
    documents: List<SavedDocument>,
    customFolders: List<String>,
    darkTheme: Boolean,
    defaultQuality: PdfQuality,
    pageSetup: PageSetupConfig,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenExportHub: (SavedDocument) -> Unit,
    onSharePdfFile: (File) -> Unit,
    onShareDocument: (SavedDocument) -> Unit,
    onUploadDocumentToDrive: (SavedDocument, PdfQuality) -> Unit,
    onMergeDocuments: (List<SavedDocument>) -> Unit,
    onDeleteDocument: (String) -> Unit,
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

    var deletingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var previewingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var movingDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var addingToGroup by remember { mutableStateOf<String?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    // Multi-document selection state for merging 2+ scans into a single PDF
    var mergeMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    // Keep bottom thumb-zone group pill synced & visible whenever user swipes left/right
    LaunchedEffect(pagerState.currentPage, allGroups.size) {
        val safeIdx = pagerState.currentPage.coerceIn(0, (allGroups.size - 1).coerceAtLeast(0))
        groupStripState.animateScrollToItem(safeIdx)
    }

    val currentGroup = allGroups.getOrElse(pagerState.currentPage) { "All" }
    val activeTargetFolder = if (currentGroup == "All") "General" else currentGroup

    val cardBg = if (darkTheme) Color(0xFF101724) else Color(0xFFFFFFFF)
    val cardBorder = if (darkTheme) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val subtleFill = if (darkTheme) Color(0xFF161F30) else Color(0xFFF1F5F9)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Slim optional Merge bar (only shown when Merge mode is active)
        if (mergeMode) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = LumenEmerald.copy(alpha = if (darkTheme) 0.14f else 0.10f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LumenEmerald.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Select 2+ scans (${selectedIds.size} picked)",
                        style = MaterialTheme.typography.labelMedium,
                        color = LumenEmerald
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    mergeMode = false
                                    selectedIds.clear()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selectedIds.size >= 2) LumenEmerald else subtleFill)
                                .clickable(enabled = selectedIds.size >= 2) {
                                    val chosen = selectedIds.mapNotNull { id -> documents.firstOrNull { it.id == id } }
                                    mergeMode = false
                                    selectedIds.clear()
                                    if (chosen.size >= 2) onMergeDocuments(chosen)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Merge PDF",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selectedIds.size >= 2) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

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
                                color = cardBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isPicked) 1.5.dp else 1.dp,
                                        color = if (isPicked) LumenEmerald else cardBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (mergeMode) {
                                            if (isPicked) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                        } else {
                                            previewingDoc = doc
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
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
                                        if (isPicked) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = LumenEmerald,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(3.dp)
                                                    .size(18.dp)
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
                                            // Tap group pill directly on any card to move scan to another group!
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(LumenSky.copy(alpha = 0.13f))
                                                    .clickable { movingDoc = doc }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "${doc.folder} ▾",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = LumenSky,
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

        // Sleek, low-height Bottom Dock combining Search bar + Scan / Import / Merge right above NavigationBar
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

                // Slim 37dp Scan / Import / Merge row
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

                    if (documents.size >= 2) {
                        Box(
                            modifier = Modifier
                                .size(37.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (mergeMode) LumenEmerald.copy(alpha = 0.2f) else subtleFill
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (mergeMode) LumenEmerald else cardBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    mergeMode = !mergeMode
                                    selectedIds.clear()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.MergeType,
                                contentDescription = "Merge scans",
                                tint = if (mergeMode) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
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

    // Dialog 2: Delete Custom Group (moves any documents safely back to General)
    val delGrp = deletingGroup
    if (delGrp != null) {
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("Delete group \"$delGrp\"?") },
            text = { Text("Scans inside \"$delGrp\" will not be deleted — they will simply move back to General.") },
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

    // Dialog 3: Move Single Document to Any Group (or Create New Group on the spot)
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
                                Text(
                                    text = "Currently: ${doc.folder} · ${doc.pages.size} pg",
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
                        if (toRemove.isNotEmpty()) onMoveDocumentsToFolder(toRemove, "General")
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
            onSharePdfFile = onSharePdfFile,
            onUploadToDrive = onUploadDocumentToDrive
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
