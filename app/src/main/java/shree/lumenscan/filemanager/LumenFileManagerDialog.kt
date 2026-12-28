package shree.lumenscan.filemanager

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenGlossBackdrop
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.utils.FolderImportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PendingTransferClipboard(
    val entries: List<File>,
    val isMove: Boolean
)

private val fmItemDateFmt: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
}

//eng Full-screen in-built local File Manager matching LumenScan's GDrive/MEGA liquid-glass design.
//eng Supports browsing, GDrive/MEGA filter tabs, search, sort, built-in preview, folder/file ops, and direct import.
@Composable
fun LumenFileManagerDialog(
    darkTheme: Boolean,
    initialDirectory: File? = null,
    onDismiss: () -> Unit,
    onStatusMessage: (String) -> Unit = {},
    onImportFiles: ((List<File>) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glossPalette = LocalGlossPalette.current

    val quickLocations = remember(context) { LocalFileManagerEngine.buildQuickLocations(context) }
    var currentDir by remember {
        mutableStateOf(initialDirectory ?: LocalFileManagerEngine.defaultStartDirectory(context))
    }
    var activeFilter by remember { mutableStateOf(LocalFileFilter.ALL) }
    var sortMode by remember { mutableStateOf(LocalFileSort.DATE_DESC) }
    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var loading by remember { mutableStateOf(true) }
    var folders by remember { mutableStateOf<List<LocalFsItem>>(emptyList()) }
    var files by remember { mutableStateOf<List<LocalFsItem>>(emptyList()) }
    var inlineFeedback by remember { mutableStateOf<String?>(null) }

    //eng Selection state driven directly by tapping the default dots beside items.
    val selectedPaths = remember { mutableStateListOf<String>() }
    val inSelectionMode = selectedPaths.isNotEmpty()

    //eng Operation dialogs & pending transfer state.
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderInput by remember { mutableStateOf("") }
    var renamingItem by remember { mutableStateOf<LocalFsItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteConfirmFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var pendingTransfer by remember { mutableStateOf<PendingTransferClipboard?>(null) }
    var previewingFile by remember { mutableStateOf<LocalFsItem?>(null) }

    fun notify(msg: String) {
        inlineFeedback = msg
        onStatusMessage(msg)
    }

    fun toggleSelect(path: String) {
        if (selectedPaths.contains(path)) {
            selectedPaths.remove(path)
        } else {
            selectedPaths.add(path)
        }
    }

    fun navigateTo(dir: File) {
        currentDir = dir
        selectedPaths.clear()
        searchQuery = ""
    }

    fun directImport(chosen: List<File>) {
        val importable = chosen.filter {
            val ext = it.extension.lowercase(Locale.US)
            it.isFile && (ext == "pdf" || ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif"))
        }
        if (importable.isEmpty()) {
            notify("Select PDF or image files to import")
            return
        }
        if (onImportFiles != null) {
            onImportFiles.invoke(importable)
            onDismiss()
            return
        }
        val launched = LocalFileManagerEngine.importFilesIntoLumenScan(context, importable)
        if (launched) {
            onDismiss()
        } else {
            notify("Could not prepare selected file(s) for import")
        }
    }

    LaunchedEffect(currentDir, activeFilter, searchQuery, sortMode, showHidden, refreshNonce) {
        loading = true
        val (loadedFolders, loadedFiles) = withContext(Dispatchers.IO) {
            LocalFileManagerEngine.listDirectory(
                dir = currentDir,
                filter = activeFilter,
                query = searchQuery,
                sort = sortMode,
                showHidden = showHidden
            )
        }
        folders = loadedFolders
        files = loadedFiles
        loading = false
    }

    val breadcrumbs = remember(currentDir) {
        LocalFileManagerEngine.buildBreadcrumbs(context, currentDir)
    }
    val needsStorageBanner = remember(currentDir, refreshNonce) {
        LocalFileManagerEngine.needsAllFilesBanner(context, currentDir)
    }

    BackHandler {
        when {
            previewingFile != null -> previewingFile = null
            inSelectionMode -> selectedPaths.clear()
            breadcrumbs.size > 1 -> navigateTo(breadcrumbs[breadcrumbs.lastIndex - 1].dir)
            else -> onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        LumenGlossBackdrop(
            modifier = Modifier.fillMaxSize()
        ) {

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                //eng Top Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (breadcrumbs.size > 1) {
                                navigateTo(breadcrumbs[breadcrumbs.lastIndex - 1].dir)
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("fm_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lumen File Manager",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val totalBytes = remember(files) { files.sumOf { it.sizeBytes } }
                        Text(
                            text = "${folders.size} folder(s) · ${files.size} file(s) · ${LocalFileManagerEngine.formatBytesCompact(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.testTag("fm_toggle_view")
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = if (isGridView) "List View" else "Grid View",
                            tint = LumenSky
                        )
                    }

                    IconButton(
                        onClick = {
                            newFolderInput = ""
                            showCreateFolderDialog = true
                        },
                        modifier = Modifier.testTag("fm_new_folder")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = "New Folder",
                            tint = glossPalette.accent
                        )
                    }

                    IconButton(
                        onClick = { refreshNonce++ },
                        modifier = Modifier.testTag("fm_refresh")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("fm_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close File Manager",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                //eng Quick Location Jump Pills (matching GDrive/MEGA workspace navigation)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(quickLocations, key = { it.id }) { loc ->
                        val active = runCatching {
                            currentDir.canonicalPath == loc.dir.canonicalPath
                        }.getOrDefault(currentDir.absolutePath == loc.dir.absolutePath)
                        val pillAccent = if (loc.isPrimaryScannerRoot) LumenEmerald else LumenSky
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (active) pillAccent.copy(alpha = if (darkTheme) 0.24f else 0.16f)
                                    else Color.White.copy(alpha = if (darkTheme) 0.06f else 0.56f)
                                )
                                .border(
                                    1.dp,
                                    if (active) pillAccent.copy(alpha = 0.72f) else Color.White.copy(alpha = if (darkTheme) 0.14f else 0.48f),
                                    CircleShape
                                )
                                .clickable { navigateTo(loc.dir) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (loc.isPrimaryScannerRoot) Icons.Default.FolderOpen else Icons.Default.Folder,
                                contentDescription = null,
                                tint = if (active) pillAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = loc.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (active) pillAccent else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                //eng Breadcrumb Navigation Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (darkTheme) 0.06f else 0.56f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        breadcrumbs.forEachIndexed { idx, crumb ->
                            val isLast = idx == breadcrumbs.lastIndex
                            Text(
                                text = crumb.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (isLast) MaterialTheme.colorScheme.onSurface else LumenSky,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = !isLast) { navigateTo(crumb.dir) }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                maxLines = 1
                            )
                            if (!isLast) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    //eng Tap to toggle hidden dotfiles
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { showHidden = !showHidden }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (showHidden) "Hide dotfiles" else "Show hidden files",
                            tint = if (showHidden) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                //eng GDrive / MEGA Style Filter Chips + Sort Control
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LocalFileFilter.entries.forEach { filter ->
                        val selected = activeFilter == filter
                        Surface(
                            shape = CircleShape,
                            color = if (selected) LumenSky.copy(alpha = if (darkTheme) 0.24f else 0.18f)
                            else Color.White.copy(alpha = if (darkTheme) 0.05f else 0.50f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) LumenSky else Color.White.copy(alpha = if (darkTheme) 0.12f else 0.45f)
                            ),
                            modifier = Modifier.clickable { activeFilter = filter }
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (selected) LumenSky else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = if (darkTheme) 0.06f else 0.55f),
                        border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.42f)),
                        modifier = Modifier.clickable {
                            val entries = LocalFileSort.entries
                            sortMode = entries[(entries.indexOf(sortMode) + 1) % entries.size]
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sort",
                                tint = glossPalette.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = sortMode.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                //eng Pending Move / Copy Clipboard Banner so user can browse to any folder and paste cleanly
                val clipboard = pendingTransfer
                if (clipboard != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(LumenAmber.copy(alpha = if (darkTheme) 0.16f else 0.12f))
                            .border(1.dp, LumenAmber.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (clipboard.isMove) Icons.AutoMirrored.Filled.DriveFileMove else Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = LumenAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${if (clipboard.isMove) "Move" else "Copy"} ${clipboard.entries.size} item(s) → ${currentDir.name}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { pendingTransfer = null }) {
                            Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = {
                                val task = clipboard
                                pendingTransfer = null
                                scope.launch {
                                    val done = withContext(Dispatchers.IO) {
                                        LocalFileManagerEngine.transferEntries(task.entries, currentDir, task.isMove)
                                    }
                                    refreshNonce++
                                    notify(
                                        if (done > 0) "${if (task.isMove) "Moved" else "Copied"} $done item(s)"
                                        else "Could not transfer item(s) here"
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(if (clipboard.isMove) "Move Here" else "Copy Here", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }

                //eng Optional permission banner if browsing device root without All-Files access
                if (needsStorageBanner) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(LumenAmber.copy(alpha = if (darkTheme) 0.14f else 0.10f))
                            .border(1.dp, LumenAmber.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = null, tint = LumenAmber, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Grant All-Files Access to manage folders across Downloads & DCIM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(FolderImportUtils.buildAllFilesAccessIntent(context))
                                }
                            }
                        ) {
                            Text("Enable", color = LumenAmber, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                inlineFeedback?.let { note ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(LumenEmerald.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { inlineFeedback = null }
                        )
                    }
                }

                //eng Directory Content (Folders + Files)
                Box(modifier = Modifier.weight(1f)) {
                    val allEntries = remember(folders, files) { folders + files }
                    if (loading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = LumenSky)
                        }
                    } else if (allEntries.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = LumenSky.copy(alpha = 0.7f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matches for \"$searchQuery\"" else "No files match this filter",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (isGridView) {
                        val rows = remember(allEntries) { allEntries.chunked(2) }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(rows, key = { row -> row.joinToString("_") { it.path } }) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        FileManagerGridCard(
                                            item = item,
                                            isSelected = selectedPaths.contains(item.path),
                                            darkTheme = darkTheme,
                                            onDotToggle = { toggleSelect(item.path) },
                                            onClick = {
                                                when {
                                                    inSelectionMode -> toggleSelect(item.path)
                                                    item.isDirectory -> navigateTo(item.file)
                                                    item.isImportableToScanner -> directImport(listOf(item.file))
                                                    else -> previewingFile = item
                                                }
                                            },
                                            onPreview = { previewingFile = item },
                                            onImport = { directImport(listOf(item.file)) },
                                            onShare = { LocalFileManagerEngine.shareFiles(context, listOf(item.file)) },
                                            onRename = {
                                                renamingItem = item
                                                renameInput = item.name
                                            },
                                            onMove = {
                                                pendingTransfer = PendingTransferClipboard(listOf(item.file), isMove = true)
                                            },
                                            onCopy = {
                                                pendingTransfer = PendingTransferClipboard(listOf(item.file), isMove = false)
                                            },
                                            onDelete = { deleteConfirmFiles = listOf(item.file) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(allEntries, key = { it.path }) { item ->
                                FileManagerListRow(
                                    item = item,
                                    isSelected = selectedPaths.contains(item.path),
                                    darkTheme = darkTheme,
                                    onDotToggle = { toggleSelect(item.path) },
                                    onClick = {
                                        when {
                                            inSelectionMode -> toggleSelect(item.path)
                                            item.isDirectory -> navigateTo(item.file)
                                            item.isImportableToScanner -> directImport(listOf(item.file))
                                            else -> previewingFile = item
                                        }
                                    },
                                    onPreview = { previewingFile = item },
                                    onImport = { directImport(listOf(item.file)) },
                                    onShare = { LocalFileManagerEngine.shareFiles(context, listOf(item.file)) },
                                    onRename = {
                                        renamingItem = item
                                        renameInput = item.name
                                    },
                                    onMove = {
                                        pendingTransfer = PendingTransferClipboard(listOf(item.file), isMove = true)
                                    },
                                    onCopy = {
                                        pendingTransfer = PendingTransferClipboard(listOf(item.file), isMove = false)
                                    },
                                    onDelete = { deleteConfirmFiles = listOf(item.file) }
                                )
                            }
                        }
                    }
                }

                //eng Smooth Bottom Floating Dock: swaps cleanly between Search bar and Compact Operations bar
                AnimatedContent(
                    targetState = inSelectionMode,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                    label = "fmBottomDock"
                ) { selecting ->
                    if (selecting) {
                        val pickedEntries = remember(selectedPaths.size, folders, files) {
                            val map = (folders + files).associateBy { it.path }
                            selectedPaths.mapNotNull { map[it] }
                        }
                        val importableCount = pickedEntries.count { it.isImportableToScanner }
                        val singleItem = pickedEntries.singleOrNull()
                        val allItems = folders + files
                        val allSelected = allItems.isNotEmpty() && allItems.all { it.path in selectedPaths }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            //eng Compact Selection Header Pill
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 20.dp, accentRim = LumenSky, elevation = 4.dp)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${selectedPaths.size} selected",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = LumenSky
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (allSelected) "Clear" else "Select All",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = LumenEmerald,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                if (allSelected) selectedPaths.clear()
                                                else allItems.forEach { if (!selectedPaths.contains(it.path)) selectedPaths.add(it.path) }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Text(
                                        text = "Done",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { selectedPaths.clear() }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            //eng Single-Row Compact Operations Bar (matching 48.dp height so zero screen jump!)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 24.dp, accentRim = glossPalette.accent, elevation = 6.dp)
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactFmActionButton(
                                    icon = Icons.Default.Download,
                                    label = if (importableCount > 0) "Import ($importableCount)" else "Import",
                                    tint = LumenEmerald,
                                    enabled = importableCount > 0,
                                    onClick = {
                                        directImport(pickedEntries.filter { it.isImportableToScanner }.map { it.file })
                                    },
                                    modifier = Modifier.weight(1.2f)
                                )
                                CompactFmActionButton(
                                    icon = Icons.Default.Share,
                                    label = "Share",
                                    tint = LumenSky,
                                    enabled = pickedEntries.any { !it.isDirectory },
                                    onClick = {
                                        LocalFileManagerEngine.shareFiles(
                                            context,
                                            pickedEntries.filter { !it.isDirectory }.map { it.file }
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                CompactFmActionButton(
                                    icon = Icons.Default.DriveFileRenameOutline,
                                    label = "Rename",
                                    tint = LumenAmber,
                                    enabled = singleItem != null,
                                    onClick = {
                                        singleItem?.let {
                                            renamingItem = it
                                            renameInput = it.name
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                CompactFmActionButton(
                                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                                    label = "Move",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    enabled = pickedEntries.isNotEmpty(),
                                    onClick = {
                                        pendingTransfer = PendingTransferClipboard(pickedEntries.map { it.file }, isMove = true)
                                        selectedPaths.clear()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                CompactFmActionButton(
                                    icon = Icons.Default.Delete,
                                    label = "Delete",
                                    tint = LumenRose,
                                    enabled = pickedEntries.isNotEmpty(),
                                    onClick = { deleteConfirmFiles = pickedEntries.map { it.file } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        //eng Floating Search Capsule matching Library & GDrive dock height
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 24.dp, accentRim = LumenSky, elevation = 6.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search files or tap any PDF/photo to import…",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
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
                                        fontSize = 13.sp,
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
                        }
                    }
                }
            }
        }
    }

    //eng In-Built File Preview Dialog (images & multi-page PDFs with instant 1-tap Import)
    val activePreview = previewingFile
    if (activePreview != null) {
        LocalFilePreviewModal(
            item = activePreview,
            darkTheme = darkTheme,
            onDismiss = { previewingFile = null },
            onImport = {
                previewingFile = null
                directImport(listOf(activePreview.file))
            },
            onShare = { LocalFileManagerEngine.shareFiles(context, listOf(activePreview.file)) }
        )
    }

    //eng Create Folder Dialog
    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Create New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderInput,
                    onValueChange = { newFolderInput = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val res = LocalFileManagerEngine.createFolder(currentDir, newFolderInput)
                        showCreateFolderDialog = false
                        res.onSuccess {
                            refreshNonce++
                            notify("Created folder \"${it.name}\"")
                        }.onFailure {
                            notify(it.message ?: "Could not create folder")
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    //eng Rename File / Folder Dialog
    val renameTarget = renamingItem
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renamingItem = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val res = LocalFileManagerEngine.renameEntry(renameTarget.file, renameInput)
                        renamingItem = null
                        selectedPaths.clear()
                        res.onSuccess {
                            refreshNonce++
                            notify("Renamed to \"${it.name}\"")
                        }.onFailure {
                            notify(it.message ?: "Rename failed")
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingItem = null }) { Text("Cancel") }
            }
        )
    }

    //eng Delete Confirmation Dialog
    if (deleteConfirmFiles.isNotEmpty()) {
        val count = deleteConfirmFiles.size
        AlertDialog(
            onDismissRequest = { deleteConfirmFiles = emptyList() },
            title = { Text(if (count == 1) "Delete \"${deleteConfirmFiles.first().name}\"?" else "Delete $count item(s)?") },
            text = { Text("Selected local files/folders will be permanently removed from device storage.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                    onClick = {
                        val targets = deleteConfirmFiles
                        deleteConfirmFiles = emptyList()
                        selectedPaths.clear()
                        scope.launch {
                            val removed = withContext(Dispatchers.IO) {
                                LocalFileManagerEngine.deleteEntries(context, targets)
                            }
                            refreshNonce++
                            notify(if (removed > 0) "Deleted $removed item(s)" else "Could not delete selected item(s)")
                        }
                    }
                ) { Text("Delete", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmFiles = emptyList() }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FileManagerListRow(
    item: LocalFsItem,
    isSelected: Boolean,
    darkTheme: Boolean,
    onDotToggle: () -> Unit,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumb by produceState<Bitmap?>(initialValue = null, item.path, item.lastModified) {
        value = if (item.isImportableToScanner) {
            withContext(Dispatchers.IO) { LocalFileManagerEngine.loadThumbnail(item.file, 160) }
        } else null
    }
    val dateLabel = remember(item.lastModified) {
        fmItemDateFmt.get()!!.format(Date(item.lastModified))
    }

    val rowBg = when {
        isSelected -> LumenSky.copy(alpha = if (darkTheme) 0.22f else 0.14f)
        darkTheme -> Color.White.copy(alpha = 0.05f)
        else -> Color.White.copy(alpha = 0.68f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(rowBg)
            .border(
                width = 0.9.dp,
                color = if (isSelected) LumenSky.copy(alpha = 0.72f)
                else Color.White.copy(alpha = if (darkTheme) 0.10f else 0.55f),
                shape = RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick)
            .padding(start = 2.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        //eng Default subtle selection dot (48.dp touch target) for effortless multi-select without extra toolbar buttons.
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(onClick = onDotToggle)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Select item",
                tint = if (isSelected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(19.dp)
            )
        }

        //eng Thumbnail or File-Type Icon Badge
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        item.isDirectory -> LumenAmber.copy(alpha = 0.16f)
                        item.isPdf -> LumenRose.copy(alpha = 0.14f)
                        else -> LumenSky.copy(alpha = 0.14f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            if (bmp != null && !bmp.isRecycled) {
                val thumbImg = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = thumbImg,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = when {
                        item.isDirectory -> Icons.Default.Folder
                        item.isPdf -> Icons.Default.PictureAsPdf
                        item.isImage -> Icons.Default.Image
                        else -> Icons.Default.Description
                    },
                    contentDescription = null,
                    tint = when {
                        item.isDirectory -> LumenAmber
                        item.isPdf -> LumenRose
                        else -> LumenSky
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = if (item.isDirectory) {
                if (item.childCount >= 0) "${item.childCount} item(s) · $dateLabel" else "Folder · $dateLabel"
            } else {
                "${LocalFileManagerEngine.formatBytesCompact(item.sizeBytes)} · $dateLabel"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        if (item.isImportableToScanner) {
            IconButton(onClick = onPreview) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = "Preview",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (item.isImportableToScanner) {
                    DropdownMenuItem(
                        text = { Text("Import to Scanner") },
                        leadingIcon = { Icon(Icons.Default.Download, null, tint = LumenEmerald) },
                        onClick = { menuOpen = false; onImport() }
                    )
                    DropdownMenuItem(
                        text = { Text("Preview") },
                        leadingIcon = { Icon(Icons.Default.Visibility, null) },
                        onClick = { menuOpen = false; onPreview() }
                    )
                }
                if (!item.isDirectory) {
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Default.Share, null, tint = LumenSky) },
                        onClick = { menuOpen = false; onShare() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                    onClick = { menuOpen = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Move to Folder") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
                    onClick = { menuOpen = false; onMove() }
                )
                DropdownMenuItem(
                    text = { Text("Copy to Folder") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                    onClick = { menuOpen = false; onCopy() }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = LumenRose) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = LumenRose) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun FileManagerGridCard(
    item: LocalFsItem,
    isSelected: Boolean,
    darkTheme: Boolean,
    onDotToggle: () -> Unit,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumb by produceState<Bitmap?>(initialValue = null, item.path, item.lastModified) {
        value = if (item.isImportableToScanner) {
            withContext(Dispatchers.IO) { LocalFileManagerEngine.loadThumbnail(item.file, 260) }
        } else null
    }
    val cardBg = when {
        isSelected -> LumenSky.copy(alpha = if (darkTheme) 0.24f else 0.16f)
        darkTheme -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.72f)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(
                width = 1.dp,
                color = if (isSelected) LumenSky else Color.White.copy(alpha = if (darkTheme) 0.12f else 0.55f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.1f)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    when {
                        item.isDirectory -> LumenAmber.copy(alpha = 0.14f)
                        item.isPdf -> LumenRose.copy(alpha = 0.12f)
                        else -> LumenSky.copy(alpha = 0.12f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            if (bmp != null && !bmp.isRecycled) {
                val thumbImg = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = thumbImg,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = when {
                        item.isDirectory -> Icons.Default.Folder
                        item.isPdf -> Icons.Default.PictureAsPdf
                        item.isImage -> Icons.Default.Image
                        else -> Icons.Default.Description
                    },
                    contentDescription = null,
                    tint = when {
                        item.isDirectory -> LumenAmber
                        item.isPdf -> LumenRose
                        else -> LumenSky
                    },
                    modifier = Modifier.size(34.dp)
                )
            }

            //eng Always-available selection dot in TopStart with 48.dp touch area
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onDotToggle)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0xA6070B14)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Select item",
                    tint = if (isSelected) LumenSky else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }

            //eng Compact overflow menu on TopEnd
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { menuOpen = true }
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xA6070B14)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Actions",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (item.isImportableToScanner) {
                        DropdownMenuItem(
                            text = { Text("Import to Scanner") },
                            onClick = { menuOpen = false; onImport() }
                        )
                        DropdownMenuItem(
                            text = { Text("Preview") },
                            onClick = { menuOpen = false; onPreview() }
                        )
                    }
                    if (!item.isDirectory) {
                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                    }
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Move") }, onClick = { menuOpen = false; onMove() })
                    DropdownMenuItem(text = { Text("Copy") }, onClick = { menuOpen = false; onCopy() })
                    DropdownMenuItem(text = { Text("Delete", color = LumenRose) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }

        Text(
            text = item.name,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (item.isDirectory) {
                if (item.childCount >= 0) "${item.childCount} item(s)" else "Folder"
            } else {
                LocalFileManagerEngine.formatBytesCompact(item.sizeBytes)
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactFmActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = activeTint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = activeTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

//eng Built-in PDF/Image preview modal with pinch-to-zoom and instant Import to LumenScan action.
@Composable
private fun LocalFilePreviewModal(
    item: LocalFsItem,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit
) {
    var scale by remember(item.path) { mutableStateOf(1f) }
    val pageCount by produceState(initialValue = if (item.isPdf) 0 else 1, item.path) {
        value = if (item.isPdf) withContext(Dispatchers.IO) { LocalFileManagerEngine.getPdfPageCount(item.file) } else 1
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (darkTheme) Color(0xFF070B14) else Color(0xFFF3F6FC))
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close preview")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (item.isPdf && pageCount > 0) "$pageCount page(s) · ${LocalFileManagerEngine.formatBytesCompact(item.sizeBytes)}"
                            else LocalFileManagerEngine.formatBytesCompact(item.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = LumenSky)
                    }
                    if (item.isImportableToScanner) {
                        Button(
                            onClick = onImport,
                            colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                if (item.isPdf) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        items(pageCount, key = { it }) { pageIndex ->
                            val pageBmp by produceState<Bitmap?>(initialValue = null, item.path, pageIndex) {
                                value = withContext(Dispatchers.IO) {
                                    LocalFileManagerEngine.renderPdfPage(item.file, pageIndex, 1400)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                val bmp = pageBmp
                                if (bmp != null && !bmp.isRecycled) {
                                    val pageImg = remember(bmp) { bmp.asImageBitmap() }
                                    Image(
                                        bitmap = pageImg,
                                        contentDescription = "Page ${pageIndex + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Box(modifier = Modifier.height(260.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = LumenSky)
                                    }
                                }
                            }
                        }
                    }
                } else if (item.isImage) {
                    val imgBmp by produceState<Bitmap?>(initialValue = null, item.path) {
                        value = withContext(Dispatchers.IO) {
                            LocalFileManagerEngine.decodeSampledImageWithExif(item.file, 2000)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 4f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = imgBmp
                        if (bmp != null && !bmp.isRecycled) {
                            val previewImg = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = previewImg,
                                contentDescription = item.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                            )
                        } else {
                            CircularProgressIndicator(color = LumenSky)
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = onShare) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Share / Open with Another App")
                        }
                    }
                }
            }
        }
    }
}
