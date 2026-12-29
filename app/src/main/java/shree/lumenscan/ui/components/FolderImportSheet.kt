package shree.lumenscan.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import shree.lumenscan.model.DetectedScanFolder
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.ExternalImportFile
import shree.lumenscan.model.LinkedImportFolder
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.utils.FolderImportUtils
import shree.lumenscan.utils.PdfUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private enum class FolderFileFilter(val label: String) {
    ALL("All"),
    PDF("PDFs"),
    IMAGES("Images")
}

private data class ActiveFolderSource(
    val title: String,
    val subtitle: String,
    val treeUri: String? = null,
    val dirPath: String? = null,
    val pdfOnlyAtRoot: Boolean = false
)

// Clean entry dialog when tapping "Import" from Home: choose Quick Pick or Folder Import Hub
@Composable
fun ImportEntryDialog(
    targetGroup: String,
    linkedFolderCount: Int,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onQuickFilePicker: () -> Unit,
    onOpenFolderHub: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val cardBg = palette.surfaceBase
    val tileBg = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.72f else 0.56f)
    val borderColor = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.80f)
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Import Documents",
                            color = textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "Target group: $targetGroup",
                            color = LumenSky,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = textSecondary)
                    }
                }

                // Option 1: Quick Gallery & PDF Picker
                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = tileBg,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onQuickFilePicker()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(LumenSky.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = LumenSky)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gallery & PDF Files",
                                color = textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Pick photos or PDFs to crop & enhance",
                                color = textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                // Option 2: Smart Folder Import Hub (Pinned Folders + Auto-Detect Scanner Folders)
                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = tileBg,
                    border = BorderStroke(1.dp, LumenEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onOpenFolderHub()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(LumenEmerald.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = LumenEmerald)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Import from Folders",
                                    color = textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                if (linkedFolderCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(LumenEmerald.copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "$linkedFolderCount pinned",
                                            color = LumenEmerald,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Browse scanner & PDF folders by filename, bulk import as-is",
                                color = textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// Full Smart Folder Import Hub:
// - Pinned Folders (SAF OpenDocumentTree — zero extra permissions, permanent access)
// - Optional Auto-Detected Scan Folders (DCIM minus Camera/Screenshots, Documents, Download, Pictures, root)
// - Rich File Checklist with thumbnails, exact filenames, duplicate "Imported ✓" badges, Select New,
//   Direct Original Import vs Re-Enhance, and Target Group / Auto-Create Group from Folder Name.
@Composable
fun FolderImportHubDialog(
    initialTargetGroup: String,
    customFolders: List<String>,
    linkedFolders: List<LinkedImportFolder>,
    hiddenAutoFolders: List<String>,
    importedSourceKeys: Set<String>,
    hasAllFilesAccess: Boolean,
    refreshNonce: Int,
    importingBusy: Boolean,
    importProgressText: String,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onLinkNewFolder: () -> Unit,
    onUnlinkFolder: (String) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onHideAutoFolder: (String) -> Unit,
    onRestoreHiddenAutoFolders: () -> Unit,
    onImportSelectedFiles: (
        items: List<ExternalImportFile>,
        targetGroup: String,
        createGroupIfMissing: Boolean,
        directOriginalMode: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalGlossPalette.current
    val surfaceBg = palette.bgBase
    val cardBg = palette.surfaceBase
    val borderColor = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.80f)
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

    var activeFolder by remember { mutableStateOf<ActiveFolderSource?>(null) }
    var localRefresh by remember { mutableStateOf(0) }

    // Dashboard state: counts for linked folders + auto-detected folders
    val linkedCounts = remember { mutableStateMapOf<String, Triple<Int, Int, Int>>() } // uri -> (pdfs, imgs, newCount)
    var detectedFolders by remember { mutableStateOf<List<DetectedScanFolder>>(emptyList()) }
    var scanningFolders by remember { mutableStateOf(false) }

    // File browser state
    var folderFiles by remember { mutableStateOf<List<ExternalImportFile>>(emptyList()) }
    var loadingFiles by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFileFilter by remember { mutableStateOf(FolderFileFilter.ALL) }
    val selectedKeys = remember { mutableStateListOf<String>() }
    var directOriginalMode by remember { mutableStateOf(true) }
    val assignableGroups = remember(customFolders) { DocumentFolders.allAssignableGroups(customFolders) }
    var chosenGroup by remember(initialTargetGroup, assignableGroups) {
        val preferred = if (initialTargetGroup != "All" && assignableGroups.any { it.equals(initialTargetGroup, ignoreCase = true) }) {
            initialTargetGroup
        } else {
            assignableGroups.firstOrNull { it.equals("Imports", ignoreCase = true) } ?: DocumentFolders.UNASSIGNED
        }
        mutableStateOf(preferred)
    }

    // Load dashboard counts & auto-detected folders whenever permissions, linked folders, or refresh change
    LaunchedEffect(linkedFolders, hiddenAutoFolders, hasAllFilesAccess, refreshNonce, localRefresh, importedSourceKeys) {
        scanningFolders = true
        val (nextCounts, nextDetected) = withContext(Dispatchers.IO) {
            val countsMap = mutableMapOf<String, Triple<Int, Int, Int>>()
            for (lf in linkedFolders) {
                val items = FolderImportUtils.listFilesInTreeUri(context, Uri.parse(lf.treeUri))
                val pdfs = items.count { it.isPdf }
                val imgs = items.size - pdfs
                val newCnt = items.count { it.sourceKey !in importedSourceKeys }
                countsMap[lf.treeUri] = Triple(pdfs, imgs, newCnt)
            }
            val detected = if (hasAllFilesAccess) {
                FolderImportUtils.detectScannerFolders(hiddenAutoFolders.toSet())
            } else {
                emptyList()
            }
            countsMap to detected
        }
        linkedCounts.clear()
        linkedCounts.putAll(nextCounts)
        detectedFolders = nextDetected
        scanningFolders = false
    }

    // Load file list when a folder is opened
    LaunchedEffect(activeFolder, localRefresh) {
        val src = activeFolder ?: return@LaunchedEffect
        loadingFiles = true
        selectedKeys.clear()
        searchQuery = ""
        activeFileFilter = FolderFileFilter.ALL
        folderFiles = withContext(Dispatchers.IO) {
            when {
                src.treeUri != null -> FolderImportUtils.listFilesInTreeUri(context, Uri.parse(src.treeUri))
                src.dirPath != null -> FolderImportUtils.listFilesInDirectory(src.dirPath, src.pdfOnlyAtRoot)
                else -> emptyList()
            }
        }
        loadingFiles = false
    }

    Dialog(
        onDismissRequest = { if (!importingBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = surfaceBg,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 14.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cardBg)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeFolder != null) {
                        IconButton(
                            onClick = { if (!importingBusy) activeFolder = null },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to folders",
                                tint = textPrimary
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenEmerald.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderSpecial,
                                contentDescription = null,
                                tint = LumenEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeFolder?.title ?: "Folder Import Hub",
                            color = textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeFolder?.let {
                                if (loadingFiles) "Scanning files…"
                                else "${folderFiles.size} file(s) · ${it.subtitle}"
                            } ?: "Pinned & auto-detected document folders",
                            color = textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { if (!importingBusy) localRefresh++ },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = { if (!importingBusy) onDismiss() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(borderColor)
                )

                val currentOpenFolder = activeFolder
                if (currentOpenFolder == null) {
                    // ==================== VIEW 1: FOLDERS DASHBOARD ====================
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Section 1 Header: Pinned Folders (Zero extra permissions!)
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Pinned Folders",
                                        color = textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Pick any scanner folder once — stays saved here",
                                        color = textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LumenSkyDeep,
                                    modifier = Modifier.clickable { onLinkNewFolder() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CreateNewFolder,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Link Folder",
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (linkedFolders.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, borderColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onLinkNewFolder() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.FolderOpen,
                                            contentDescription = null,
                                            tint = LumenSky,
                                            modifier = Modifier.size(26.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "No pinned folders yet",
                                                color = textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "Tap \"Link Folder\" to pick any folder in DCIM, Documents, Downloads, or SD card.",
                                                color = textSecondary,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(linkedFolders, key = { it.treeUri }) { lf ->
                                val stats = linkedCounts[lf.treeUri]
                                FolderSourceCard(
                                    title = lf.displayName,
                                    subtitle = if (stats != null) {
                                        "${stats.first} PDFs · ${stats.second} Images"
                                    } else {
                                        "Pinned folder"
                                    },
                                    newBadgeCount = stats?.third ?: 0,
                                    accentColor = LumenSky,
                                    cardBg = cardBg,
                                    borderColor = borderColor,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    actionIcon = Icons.Default.Close,
                                    actionDesc = "Unlink folder",
                                    onActionClick = { onUnlinkFolder(lf.treeUri) },
                                    onOpen = {
                                        activeFolder = ActiveFolderSource(
                                            title = lf.displayName,
                                            subtitle = "Pinned folder",
                                            treeUri = lf.treeUri
                                        )
                                    }
                                )
                            }
                        }

                        // Section 2 Header: Smart Auto-Detected Scan Folders
                        item {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-Detected Scan Folders",
                                        color = textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "DCIM (minus Camera/Screenshots), Documents, Downloads & Pictures",
                                        color = textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                if (hiddenAutoFolders.isNotEmpty() && hasAllFilesAccess) {
                                    TextButton(
                                        onClick = onRestoreHiddenAutoFolders,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Unhide (${hiddenAutoFolders.size})",
                                            color = LumenSky,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (!hasAllFilesAccess) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, LumenEmerald.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(LumenEmerald.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.Security,
                                                    contentDescription = null,
                                                    tint = LumenEmerald,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Optional: Enable Auto-Detect",
                                                    color = textPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.5.sp
                                                )
                                                Text(
                                                    text = "Finds public scanner & PDF folders automatically while strictly skipping Camera, Screenshots & chat media.",
                                                    color = textSecondary,
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = onRequestAllFilesAccess,
                                            colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                                            shape = RoundedCornerShape(11.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Grant Storage Access for Auto-Detect",
                                                color = Color(0xFF062016),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (scanningFolders && detectedFolders.isEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = LumenEmerald
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Scanning document folders…",
                                        color = textSecondary,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        } else if (detectedFolders.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, borderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No scanner or PDF folders detected yet. Use \"Link Folder\" above to pick any custom folder directly.",
                                        color = textSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(detectedFolders, key = { it.absolutePath }) { folder ->
                                val isDownloadsRoot = folder.displayName == "Downloads (PDFs)"
                                FolderSourceCard(
                                    title = folder.displayName,
                                    subtitle = "${folder.relativeLocation} · ${folder.pdfCount} PDFs · ${folder.imageCount} Images",
                                    newBadgeCount = 0,
                                    accentColor = LumenEmerald,
                                    cardBg = cardBg,
                                    borderColor = borderColor,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    actionIcon = Icons.Default.VisibilityOff,
                                    actionDesc = "Hide folder",
                                    onActionClick = { onHideAutoFolder(folder.absolutePath) },
                                    onOpen = {
                                        activeFolder = ActiveFolderSource(
                                            title = folder.displayName,
                                            subtitle = folder.relativeLocation,
                                            dirPath = folder.absolutePath,
                                            pdfOnlyAtRoot = isDownloadsRoot
                                        )
                                    }
                                )
                            }
                        }
                    }
                } else {
                    // ==================== VIEW 2: FILE BROWSER & BULK IMPORT ====================
                    val filteredFiles = remember(folderFiles, searchQuery, activeFileFilter) {
                        val q = searchQuery.trim().lowercase()
                        folderFiles.filter { item ->
                            val filterOk = when (activeFileFilter) {
                                FolderFileFilter.ALL -> true
                                FolderFileFilter.PDF -> item.isPdf
                                FolderFileFilter.IMAGES -> !item.isPdf
                            }
                            val queryOk = q.isEmpty() ||
                                item.displayName.lowercase().contains(q) ||
                                item.subfolderLabel.lowercase().contains(q)
                            filterOk && queryOk
                        }
                    }
                    val newFilteredKeys = remember(filteredFiles, importedSourceKeys) {
                        filteredFiles.filter { it.sourceKey !in importedSourceKeys }.map { it.sourceKey }
                    }

                    // Search + Filter + Quick Select Strip
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        // Compact Search Box
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(surfaceBg)
                                .border(1.dp, borderColor, RoundedCornerShape(11.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search by filename…",
                                        color = textSecondary,
                                        fontSize = 12.5.sp
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        color = textPrimary,
                                        fontSize = 12.5.sp
                                    ),
                                    cursorBrush = SolidColor(LumenSky),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = textSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { searchQuery = "" }
                                )
                            }
                        }

                        // Filter Chips + Select New / All / Clear
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FolderFileFilter.entries.forEach { f ->
                                    val selected = activeFileFilter == f
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) LumenSkyDeep else surfaceBg,
                                        border = BorderStroke(1.dp, if (selected) LumenSky else borderColor),
                                        modifier = Modifier.clickable { activeFileFilter = f }
                                    ) {
                                        Text(
                                            text = f.label,
                                            color = if (selected) Color.White else textSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (newFilteredKeys.isNotEmpty()) {
                                    Text(
                                        text = "Select New (${newFilteredKeys.size})",
                                        color = LumenEmerald,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                selectedKeys.clear()
                                                selectedKeys.addAll(newFilteredKeys)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = if (selectedKeys.size == filteredFiles.size && filteredFiles.isNotEmpty()) "Clear" else "All",
                                    color = LumenSky,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            if (selectedKeys.size == filteredFiles.size) {
                                                selectedKeys.clear()
                                            } else {
                                                selectedKeys.clear()
                                                selectedKeys.addAll(filteredFiles.map { it.sourceKey })
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(borderColor)
                    )

                    // Scrollable File Checklist
                    if (loadingFiles) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = LumenSky, strokeWidth = 2.5.dp)
                                Text("Reading folder contents…", color = textSecondary, fontSize = 12.5.sp)
                            }
                        }
                    } else if (filteredFiles.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (folderFiles.isEmpty()) "No PDF or image files found in this folder."
                                else "No files match your filter.",
                                color = textSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredFiles, key = { it.sourceKey }) { item ->
                                val isSelected = item.sourceKey in selectedKeys
                                val alreadyImported = item.sourceKey in importedSourceKeys
                                ExternalImportFileRow(
                                    item = item,
                                    selected = isSelected,
                                    alreadyImported = alreadyImported,
                                    cardBg = cardBg,
                                    borderColor = borderColor,
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    onToggle = {
                                        if (isSelected) selectedKeys.remove(item.sourceKey)
                                        else selectedKeys.add(item.sourceKey)
                                    }
                                )
                            }
                        }
                    }

                    // Bottom Import Configuration & Action Dock
                    val folderGroupName = remember(currentOpenFolder.title) {
                        currentOpenFolder.title.replace(" (PDFs)", "").trim().take(24)
                    }
                    val folderGroupExists = remember(folderGroupName, assignableGroups) {
                        assignableGroups.any { it.equals(folderGroupName, ignoreCase = true) }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardBg)
                            .border(BorderStroke(1.dp, borderColor))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Row 1: Direct Original Quality vs Re-Enhance Mode
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (directOriginalMode) LumenEmerald.copy(alpha = 0.18f) else surfaceBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (directOriginalMode) LumenEmerald else borderColor
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { directOriginalMode = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (directOriginalMode) LumenEmerald else textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Direct (Original)",
                                        color = if (directOriginalMode) LumenEmerald else textSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (!directOriginalMode) LumenSky.copy(alpha = 0.18f) else surfaceBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (!directOriginalMode) LumenSky else borderColor
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { directOriginalMode = false }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (!directOriginalMode) LumenSky else textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Re-Enhance",
                                        color = if (!directOriginalMode) LumenSky else textSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Row 2: Target Group Chips (including auto-create group from folder name!)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                Text(
                                    text = "Group:",
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (!folderGroupExists && folderGroupName.isNotEmpty()) {
                                item {
                                    val selected = chosenGroup.equals(folderGroupName, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) LumenEmerald else surfaceBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) LumenEmerald else LumenEmerald.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier.clickable { chosenGroup = folderGroupName }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Add,
                                                contentDescription = null,
                                                tint = if (selected) Color(0xFF062016) else LumenEmerald,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = folderGroupName,
                                                color = if (selected) Color(0xFF062016) else LumenEmerald,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                            item {
                                val selectedAll = chosenGroup.equals("All", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedAll) LumenSkyDeep else surfaceBg,
                                    border = BorderStroke(1.dp, if (selectedAll) LumenSky else borderColor),
                                    modifier = Modifier.clickable { chosenGroup = DocumentFolders.UNASSIGNED }
                                ) {
                                    Text(
                                        text = "All",
                                        color = if (selectedAll) Color.White else textSecondary,
                                        fontWeight = if (selectedAll) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            items(assignableGroups, key = { it }) { group ->
                                val selected = chosenGroup.equals(group, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) LumenSkyDeep else surfaceBg,
                                    border = BorderStroke(1.dp, if (selected) LumenSky else borderColor),
                                    modifier = Modifier.clickable { chosenGroup = group }
                                ) {
                                    Text(
                                        text = group,
                                        color = if (selected) Color.White else textSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Row 3: Import CTA Button
                        val chosenItems = folderFiles.filter { it.sourceKey in selectedKeys }
                        Button(
                            onClick = {
                                if (chosenItems.isNotEmpty() && !importingBusy) {
                                    val shouldCreate = !chosenGroup.equals("All", ignoreCase = true) &&
                                        !assignableGroups.any {
                                            it.equals(chosenGroup, ignoreCase = true)
                                        }
                                    onImportSelectedFiles(
                                        chosenItems,
                                        chosenGroup,
                                        shouldCreate,
                                        directOriginalMode
                                    )
                                }
                            },
                            enabled = chosenItems.isNotEmpty() && !importingBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                            shape = RoundedCornerShape(13.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            if (importingBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = importProgressText.ifEmpty { "Importing…" },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            } else {
                                Text(
                                    text = if (chosenItems.isEmpty()) "Select files to import"
                                    else "Import ${chosenItems.size} File(s) → $chosenGroup",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Upgraded Share-In Dialog: when PDFs or images are shared from another scanner/messaging app,
// lets the user keep original filenames, pick a Target Group, and choose Direct As-Is or Edit in Studio.
@Composable
fun ShareInImportDialog(
    sharedItems: List<ExternalImportFile>,
    customFolders: List<String>,
    initialGroup: String,
    importingBusy: Boolean,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onDirectImport: (targetGroup: String) -> Unit,
    onOpenInStudio: (targetGroup: String) -> Unit
) {
    val palette = LocalGlossPalette.current
    val cardBg = palette.surfaceBase
    val tileBg = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.72f else 0.56f)
    val borderColor = palette.rimTop.copy(alpha = if (darkTheme) 0.45f else 0.80f)
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

    val assignableGroups = remember(customFolders) { DocumentFolders.allAssignableGroups(customFolders) }
    var targetGroup by remember(initialGroup, assignableGroups) {
        val preferred = if (initialGroup != "All" && assignableGroups.any { it.equals(initialGroup, ignoreCase = true) }) {
            initialGroup
        } else {
            assignableGroups.firstOrNull { it.equals("Imports", ignoreCase = true) } ?: DocumentFolders.UNASSIGNED
        }
        mutableStateOf(preferred)
    }

    Dialog(onDismissRequest = { if (!importingBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Received ${sharedItems.size} Shared File(s)",
                            color = textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Original filenames will be preserved",
                            color = LumenEmerald,
                            fontSize = 11.5.sp
                        )
                    }
                    IconButton(
                        onClick = { if (!importingBusy) onDismiss() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel", tint = textSecondary)
                    }
                }

                // Preview of incoming filenames (up to 4)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tileBg,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        sharedItems.take(4).forEach { item ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isPdf) Icons.Default.Description else Icons.Default.Image,
                                    contentDescription = null,
                                    tint = if (item.isPdf) LumenRose else LumenSky,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = item.displayName,
                                    color = textPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (item.sizeBytes > 0L) {
                                    Text(
                                        text = PdfUtils.formatBytes(item.sizeBytes),
                                        color = textSecondary,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                        }
                        if (sharedItems.size > 4) {
                            Text(
                                text = "+ ${sharedItems.size - 4} more file(s)",
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Target Group Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Save to Group",
                        color = textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            val selectedAll = targetGroup.equals("All", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (selectedAll) LumenSkyDeep else tileBg,
                                border = BorderStroke(1.dp, if (selectedAll) LumenSky else borderColor),
                                modifier = Modifier.clickable { targetGroup = DocumentFolders.UNASSIGNED }
                            ) {
                                Text(
                                    text = "All",
                                    color = if (selectedAll) Color.White else textSecondary,
                                    fontWeight = if (selectedAll) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        items(assignableGroups, key = { it }) { group ->
                            val selected = targetGroup == group
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) LumenSkyDeep else tileBg,
                                border = BorderStroke(1.dp, if (selected) LumenSky else borderColor),
                                modifier = Modifier.clickable { targetGroup = group }
                            ) {
                                Text(
                                    text = group,
                                    color = if (selected) Color.White else textSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Primary: Direct Import (Original Quality, no re-crop)
                Button(
                    onClick = { onDirectImport(targetGroup) },
                    enabled = !importingBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    if (importingBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF062016)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = if (importingBusy) "Importing…" else "Direct Import (Original Quality)",
                        color = Color(0xFF062016),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                // Secondary: Open in Crop / Enhance Studio
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tileBg,
                    border = BorderStroke(1.dp, LumenSky.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !importingBusy) { onOpenInStudio(targetGroup) }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = LumenSky,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Open in Studio (Crop & Enhance)",
                            color = LumenSky,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderSourceCard(
    title: String,
    subtitle: String,
    newBadgeCount: Int,
    accentColor: Color,
    cardBg: Color,
    borderColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    actionDesc: String,
    onActionClick: () -> Unit,
    onOpen: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(15.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        color = textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (newBadgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(LumenEmerald.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "$newBadgeCount new",
                                color = LumenEmerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    color = textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onActionClick, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = actionIcon,
                    contentDescription = actionDesc,
                    tint = textSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun ExternalImportFileRow(
    item: ExternalImportFile,
    selected: Boolean,
    alreadyImported: Boolean,
    cardBg: Color,
    borderColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onToggle: () -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.sourceKey) {
        value = withContext(Dispatchers.IO) {
            FolderImportUtils.loadExternalItemThumbnail(context, item, 150)
        }
    }
    val dateLabel = remember(item.lastModified) {
        if (item.lastModified > 0L) {
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.lastModified))
        } else {
            ""
        }
    }

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = if (selected) LumenSky.copy(alpha = 0.11f) else cardBg,
        border = BorderStroke(1.dp, if (selected) LumenSky else borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Thumbnail Preview (PDF page 1 or Image)
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (item.isPdf) LumenRose.copy(alpha = 0.12f) else LumenSky.copy(alpha = 0.12f))
                    .border(1.dp, borderColor, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                val loadedThumb = thumb
                if (loadedThumb != null && !loadedThumb.isRecycled) {
                    val thumbImg = remember(loadedThumb) { loadedThumb.asImageBitmap() }
                    Image(
                        bitmap = thumbImg,
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (item.isPdf) Icons.Default.Description else Icons.Default.Image,
                        contentDescription = null,
                        tint = if (item.isPdf) LumenRose else LumenSky,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.displayName,
                    color = textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (item.isPdf) LumenRose.copy(alpha = 0.18f)
                                else LumenSky.copy(alpha = 0.18f)
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = if (item.isPdf) "PDF" else "IMG",
                            color = if (item.isPdf) LumenRose else LumenSky,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (alreadyImported) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(LumenEmerald.copy(alpha = 0.18f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "Imported ✓",
                                color = LumenEmerald,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (item.subfolderLabel.isNotEmpty()) {
                        Text(
                            text = item.subfolderLabel,
                            color = textSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val metaLine = buildString {
                    if (item.sizeBytes > 0L) append(PdfUtils.formatBytes(item.sizeBytes))
                    if (dateLabel.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(dateLabel)
                    }
                }
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        color = textSecondary,
                        fontSize = 10.5.sp
                    )
                }
            }

            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
