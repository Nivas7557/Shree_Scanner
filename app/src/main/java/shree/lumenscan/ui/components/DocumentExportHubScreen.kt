package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.ExportOptions
import shree.lumenscan.model.PageMarginOption
import shree.lumenscan.model.PageSetupConfig
import shree.lumenscan.model.PageSizeOption
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.SavedDocument
import shree.lumenscan.model.ScanPage
import shree.lumenscan.model.TargetPdfSize
import shree.lumenscan.ui.theme.GlossyStagePill
import shree.lumenscan.ui.theme.GlossyThumbBackButton
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.utils.BitmapPreviewCache
import shree.lumenscan.utils.ExportSizeEstimate
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private enum class ExportSheetMode {
    NONE,
    OPTIONS,
    SAVE_JPG,
    SHARE,
    DRIVE,
    FOLDER
}

// Redesigned Zero-Scroll Document Export Hub:
// - Compact 1-line title/folder header + live PDF/JPG size summary strip
// - Clean 2-column visual page grid (tap any page to re-edit, plus inline Add Page tile)
// - Fixed bottom bar with 5 balanced medium action tiles (Save JPG, Save PDF, Share, Drive, Size/PDF)
// - On-demand translucent overlay sheet featuring 50..100% live Quality Slider, real-time KB readout,
//   Preset + Custom KB/MB target size optimizer, Searchable PDF toggle, Page Setup, and Privacy Watermark
@Composable
fun DocumentExportHubScreen(
    pages: List<ScanPage>,
    documentId: String = "",
    documentTitle: String,
    documentFolder: String,
    customFolders: List<String>,
    isImportant: Boolean = false,
    expiresAt: Long? = null,
    darkTheme: Boolean,
    defaultQuality: PdfQuality,
    defaultWatermark: String,
    pageSetup: PageSetupConfig,
    driveUploading: Boolean,
    exportingAction: String? = null,
    customSaveFolderLabel: String = "",
    isDriveConnected: Boolean,
    isMegaConnected: Boolean = false,
    onTitleChange: (String) -> Unit,
    onFolderChange: (String) -> Unit,
    onRetentionChange: (Boolean, Long?) -> Unit = { _, _ -> },
    onPageSetupChange: (PageSetupConfig) -> Unit,
    onEditPageInStudio: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit = { _, _ -> },
    onDeletePage: (Int) -> Unit = {},
    onAddMorePages: () -> Unit,
    onSaveToGalleryJpg: (ExportOptions) -> Unit,
    onSaveJpgZip: (ExportOptions) -> Unit = {},
    onSavePdfToDownloads: (ExportOptions) -> Unit,
    onShareJpg: (ExportOptions) -> Unit,
    onShareJpgZip: (ExportOptions) -> Unit = {},
    onSharePdf: (ExportOptions) -> Unit,
    onSaveViaSystemPicker: (ExportOptions) -> Unit,
    onUploadDirectDrive: (ExportOptions) -> Unit,
    onUploadDirectMega: (ExportOptions) -> Unit = {},
    onPrintPdf: (ExportOptions) -> Unit,
    onSaveRenderedPdfFile: ((File) -> Unit)? = null,
    onShareRenderedPdfFile: ((File) -> Unit)? = null,
    onBack: () -> Unit = {},
    onDoneToHome: () -> Unit = {}
) {
    // Unified export state (50..100% slider, preset or custom KB target, watermark, searchable OCR PDF)
    var qualitySlider by remember(defaultQuality) {
        mutableFloatStateOf(defaultQuality.jpegQuality.coerceIn(50, 100).toFloat())
    }
    var targetMaxBytes by remember { mutableStateOf(0L) }
    var targetLabel by remember { mutableStateOf("No Limit") }
    var isCustomTargetOpen by remember { mutableStateOf(false) }
    var customSizeText by remember { mutableStateOf("150") }
    var customUnitIsMb by remember { mutableStateOf(false) }
    var watermarkText by remember(defaultWatermark) { mutableStateOf(defaultWatermark) }
    var searchablePdf by remember { mutableStateOf(false) }
    var includePageNumbers by remember { mutableStateOf(false) }
    var pdfPassword by remember { mutableStateOf("") }
    var showPdfPassword by remember { mutableStateOf(false) }

    var activeSheet by remember { mutableStateOf(ExportSheetMode.NONE) }
    var showPdfViewer by remember { mutableStateOf(false) }
    var estimating by remember { mutableStateOf(false) }
    var sizeEstimate by remember { mutableStateOf<ExportSizeEstimate?>(null) }

    val currentOptions = remember(
        qualitySlider,
        targetMaxBytes,
        targetLabel,
        watermarkText,
        searchablePdf,
        includePageNumbers,
        pdfPassword
    ) {
        ExportOptions(
            qualityPercent = qualitySlider.roundToInt().coerceIn(50, 100),
            targetMaxBytes = targetMaxBytes,
            targetLabel = targetLabel,
            watermarkText = watermarkText,
            searchablePdf = searchablePdf,
            includePageNumbers = includePageNumbers,
            pdfPassword = pdfPassword.trim()
        )
    }

    // Live debounced real-time file size calculation whenever slider, target KB, or watermark changes
    LaunchedEffect(pages, currentOptions) {
        if (pages.isEmpty()) {
            sizeEstimate = null
            return@LaunchedEffect
        }
        estimating = true
        delay(120L)
        val est = withContext(Dispatchers.Default) {
            runCatching { PdfUtils.estimateExportSizes(pages, currentOptions) }.getOrNull()
        }
        sizeEstimate = est
        estimating = false
    }

    val glossPalette = LocalGlossPalette.current
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    val currentPages by rememberUpdatedState(pages)
    val currentOnMovePage by rememberUpdatedState(onMovePage)

    var draggingPageId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var deletingPageIndex by remember { mutableStateOf<Int?>(null) }
    var shreddingPage by remember { mutableStateOf<Pair<Int, Bitmap>?>(null) }
    val scope = rememberCoroutineScope()

    val cardBg = glossPalette.panelTop
    val sheetBg = glossPalette.panelBottom.copy(alpha = 0.96f)
    val subtleFill = if (darkTheme) glossPalette.panelBottom.copy(alpha = 0.85f) else glossPalette.surfaceVariant.copy(alpha = 0.72f)
    val borderCol = glossPalette.rimTop

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // 1. Theme-Tinted Tonal Document Title + Folder Pill
            val openPillBrush = Brush.verticalGradient(
                listOf(
                    glossPalette.panelTop.copy(alpha = if (darkTheme) 0.76f else 0.84f),
                    glossPalette.panelBottom.copy(alpha = if (darkTheme) 0.66f else 0.72f)
                )
            )
            val pillRim = glossPalette.rimTop.copy(alpha = if (darkTheme) 0.34f else 0.74f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(openPillBrush)
                    .border(0.7.dp, pillRim, RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    tint = LumenSky,
                    modifier = Modifier.size(16.dp)
                )
                BasicTextField(
                    value = documentTitle,
                    onValueChange = onTitleChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    ),
                    cursorBrush = SolidColor(LumenSky),
                    modifier = Modifier
                        .weight(1f)
                        .lumenSharedBounds("doc-title-$documentId", enabled = documentId.isNotEmpty())
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(LumenSky.copy(alpha = if (darkTheme) 0.18f else 0.13f))
                        .clickable {
                            activeSheet = if (activeSheet == ExportSheetMode.FOLDER) ExportSheetMode.NONE else ExportSheetMode.FOLDER
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$documentFolder ▾",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = LumenSky,
                        maxLines = 1
                    )
                }
            }

            // 1b. Inline Keep/Retention Strip (Permanent | Short-Term with expiry | Important)
            DocumentRetentionStrip(
                isImportant = isImportant,
                expiresAt = expiresAt,
                darkTheme = darkTheme,
                onRetentionChange = onRetentionChange
            )

            // 2. Live Export Size & Quality Summary Pill (tap to open 50..100% Quality Slider & Custom KB sheet)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(openPillBrush)
                    .border(0.7.dp, pillRim, CircleShape)
                    .clickable {
                        activeSheet = if (activeSheet == ExportSheetMode.OPTIONS) ExportSheetMode.NONE else ExportSheetMode.OPTIONS
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${pageSetup.pageSize.label} · ${
                            if (targetMaxBytes > 0L) targetLabel else "Q ${currentOptions.qualityPercent}%"
                        }",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    sizeEstimate?.let { est ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(LumenEmerald.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = est.clarityLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = LumenEmerald
                            )
                        }
                    }
                    if (pdfPassword.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(LumenSky.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "🔒 PDF",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = LumenSky
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (estimating) {
                        CircularProgressIndicator(
                            color = LumenSky,
                            strokeWidth = 1.8.dp,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    val est = sizeEstimate
                    Text(
                        text = if (est != null && est.pdfBytes > 0L) {
                            "PDF ${PdfUtils.formatBytes(est.pdfBytes)} · JPG ${PdfUtils.formatBytes(est.jpgBytes)} ▾"
                        } else {
                            "Size & Quality ▾"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = LumenSky,
                        maxLines = 1
                    )
                }
            }

            // 3. Clean 2-Column Visual Page Grid (Long-press + drag to reorder, bottom-left page #, bottom-right Delete)
            if (pages.size > 1) {
                Text(
                    text = if (draggingPageId != null) "Drop onto any position to reorder page" else "Long-press & drag any page to reorder · Tap page to edit",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = if (draggingPageId != null) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { downPos ->
                                val hitItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                    info.index in currentPages.indices &&
                                        downPos.x >= info.offset.x &&
                                        downPos.x <= info.offset.x + info.size.width &&
                                        downPos.y >= info.offset.y &&
                                        downPos.y <= info.offset.y + info.size.height
                                }
                                if (hitItem != null) {
                                    draggingPageId = currentPages[hitItem.index].id
                                    dragOffset = Offset.Zero
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDragEnd = {
                                draggingPageId = null
                                dragOffset = Offset.Zero
                            },
                            onDragCancel = {
                                draggingPageId = null
                                dragOffset = Offset.Zero
                            },
                            onDrag = { change, dragAmount ->
                                val activeId = draggingPageId ?: return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragOffset += dragAmount

                                val curIdx = currentPages.indexOfFirst { it.id == activeId }
                                if (curIdx < 0) return@detectDragGesturesAfterLongPress
                                val draggedInfo = gridState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.index == curIdx } ?: return@detectDragGesturesAfterLongPress

                                val centerX = draggedInfo.offset.x + draggedInfo.size.width * 0.5f + dragOffset.x
                                val centerY = draggedInfo.offset.y + draggedInfo.size.height * 0.5f + dragOffset.y

                                val targetInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                    info.index in currentPages.indices &&
                                        info.index != curIdx &&
                                        centerX >= info.offset.x &&
                                        centerX <= info.offset.x + info.size.width &&
                                        centerY >= info.offset.y &&
                                        centerY <= info.offset.y + info.size.height
                                }

                                if (targetInfo != null) {
                                    val shiftX = (targetInfo.offset.x - draggedInfo.offset.x).toFloat()
                                    val shiftY = (targetInfo.offset.y - draggedInfo.offset.y).toFloat()
                                    currentOnMovePage(curIdx, targetInfo.index)
                                    dragOffset = Offset(dragOffset.x - shiftX, dragOffset.y - shiftY)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    },
                contentPadding = PaddingValues(top = 2.dp, bottom = 50.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
                    val isDraggingThis = draggingPageId == page.id
                    val liftScale by animateFloatAsState(
                        targetValue = if (isDraggingThis) 1.05f else 1f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                        label = "exportPageLift"
                    )
                    val thumb by produceState<Bitmap?>(initialValue = BitmapPreviewCache.getCachedThumb(page.processedPath, 540), page.processedPath) {
                        value = withContext(Dispatchers.IO) {
                            BitmapPreviewCache.getOrDecodeThumb(page.processedPath, 540)
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .then(if (!isDraggingThis) Modifier.animateItem() else Modifier)
                            .zIndex(if (isDraggingThis) 12f else 0f)
                            .graphicsLayer {
                                if (isDraggingThis) {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                }
                                scaleX = liftScale
                                scaleY = liftScale
                            }
                            .shadow(
                                elevation = if (isDraggingThis) 18.dp else 0.dp,
                                shape = RoundedCornerShape(12.dp),
                                ambientColor = glossPalette.accent.copy(alpha = 0.35f),
                                spotColor = glossPalette.accent.copy(alpha = 0.45f)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = draggingPageId == null) { onEditPageInStudio(index) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.74f)
                                .shadow(
                                    elevation = if (isDraggingThis) 18.dp else 8.dp,
                                    shape = RoundedCornerShape(16.dp),
                                    ambientColor = if (isDraggingThis) glossPalette.accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.18f),
                                    spotColor = if (isDraggingThis) glossPalette.accent.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.22f)
                                )
                                .lumenSharedElement(
                                    key = "doc-cover-$documentId",
                                    enabled = documentId.isNotEmpty() && index == 0 && !isDraggingThis
                                )
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .then(
                                    if (isDraggingThis) {
                                        Modifier.border(2.2.dp, glossPalette.accent, RoundedCornerShape(16.dp))
                                    } else Modifier
                                )
                        ) {
                            val thumbBmp = thumb
                            if (thumbBmp != null && !thumbBmp.isRecycled) {
                                val thumbImg = remember(thumbBmp) { thumbBmp.asImageBitmap() }
                                Image(
                                    bitmap = thumbImg,
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            // Subtle Top-Right Edit pill (tap anywhere on card also opens Filter Studio)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xA6080D16))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Edit",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                                    color = Color.White
                                )
                            }
                            // Bottom-Left (lb): Page Number Badge
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC080D16))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = String.format(java.util.Locale.US, "%02d", index + 1),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                            // Bottom-Right (rb): Quick Delete Page Icon (with >=48dp touch area)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        deletingPageIndex = index
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xCC160B12)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete page ${index + 1}",
                                        tint = LumenRose,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Inline "+ Add Pages" floating tonal sheet right beside scanned pages
                item(key = "add_more_pages_tile") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.74f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(LumenSky.copy(alpha = if (darkTheme) 0.12f else 0.08f))
                            .clickable(onClick = onAddMorePages),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(LumenSky.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Add pages",
                                    tint = LumenSky,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Text(
                                text = "Add Pages",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = LumenSky
                            )
                        }
                    }
                }
            }

            // Floating High-Contrast Smoked-Glass Thumb-Zone Strip:
            // Left: Thumb-Zone Back Button | Center: "Export Document" | Right: Smoked-Emerald "✓ Done"
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                GlossyThumbBackButton(
                    onClick = onBack,
                    darkTheme = darkTheme,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                GlossyStagePill(
                    title = "Export Document",
                    darkTheme = darkTheme,
                    modifier = Modifier.align(Alignment.Center)
                )

                val doneRim = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.58f),
                        LumenEmerald.copy(alpha = 0.92f),
                        LumenEmerald.copy(alpha = 0.48f)
                    )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .shadow(
                            elevation = 8.dp,
                            shape = RoundedCornerShape(50),
                            ambientColor = Color.Black.copy(alpha = 0.45f),
                            spotColor = Color.Black.copy(alpha = 0.55f)
                        )
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xE80A3A2B),
                                    Color(0xDC06231A)
                                )
                            )
                        )
                        .border(1.15.dp, doneRim, RoundedCornerShape(50))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDoneToHome()
                        }
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Done",
                        tint = LumenEmerald,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
            }

            // Live inline export status strip when Save PDF / Save JPG / Pack ZIP is running
            if (exportingAction != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(LumenSky.copy(alpha = 0.14f))
                        .border(1.dp, LumenSky.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = LumenSky
                    )
                    Text(
                        text = exportingAction,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = LumenSky,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 4. Floating Glass 6-Action Capsule Dock (Save JPG · View PDF · Save PDF · Share · Drive · Size)
            val isExportBusy = exportingAction != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 26.dp, elevation = 12.dp)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tileAccentPrimary = if (darkTheme) glossPalette.accent else glossPalette.accentDeep
                val tileAccentSecondary = glossPalette.secondaryGlow
                CompactExportTile(
                    icon = Icons.Default.PhotoLibrary,
                    label = "Save JPG",
                    accent = tileAccentSecondary,
                    active = activeSheet == ExportSheetMode.SAVE_JPG,
                    onClick = {
                        if (isExportBusy) return@CompactExportTile
                        if (pages.size > 1) {
                            activeSheet = if (activeSheet == ExportSheetMode.SAVE_JPG) ExportSheetMode.NONE else ExportSheetMode.SAVE_JPG
                        } else {
                            activeSheet = ExportSheetMode.NONE
                            onSaveToGalleryJpg(currentOptions)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactExportTile(
                    icon = Icons.Default.PictureAsPdf,
                    label = "View PDF",
                    accent = tileAccentPrimary,
                    active = showPdfViewer,
                    onClick = {
                        if (isExportBusy || pages.isEmpty()) return@CompactExportTile
                        activeSheet = ExportSheetMode.NONE
                        showPdfViewer = true
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactExportTile(
                    icon = Icons.Default.Download,
                    label = "Save PDF",
                    accent = tileAccentPrimary,
                    active = false,
                    onClick = {
                        if (isExportBusy) return@CompactExportTile
                        activeSheet = ExportSheetMode.NONE
                        onSavePdfToDownloads(currentOptions)
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactExportTile(
                    icon = Icons.Default.Share,
                    label = "Share",
                    accent = tileAccentPrimary,
                    active = activeSheet == ExportSheetMode.SHARE,
                    onClick = {
                        if (isExportBusy) return@CompactExportTile
                        activeSheet = if (activeSheet == ExportSheetMode.SHARE) ExportSheetMode.NONE else ExportSheetMode.SHARE
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactExportTile(
                    icon = Icons.Default.CloudUpload,
                    label = "Drive",
                    accent = tileAccentSecondary,
                    active = activeSheet == ExportSheetMode.DRIVE,
                    onClick = {
                        if (isExportBusy) return@CompactExportTile
                        activeSheet = if (activeSheet == ExportSheetMode.DRIVE) ExportSheetMode.NONE else ExportSheetMode.DRIVE
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactExportTile(
                    icon = Icons.Default.Tune,
                    label = "Size",
                    accent = tileAccentPrimary,
                    active = activeSheet == ExportSheetMode.OPTIONS,
                    onClick = {
                        activeSheet = if (activeSheet == ExportSheetMode.OPTIONS) ExportSheetMode.NONE else ExportSheetMode.OPTIONS
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Scrim behind open bottom overlay sheet so tapping outside dismisses cleanly
        if (activeSheet != ExportSheetMode.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable { activeSheet = ExportSheetMode.NONE }
            )
        }

        // 5. Floating On-Demand Bottom Sheet (Quality 50..100% Slider + Custom KB / Share / Drive / Folder)
        androidx.compose.animation.AnimatedVisibility(
            visible = activeSheet != ExportSheetMode.NONE,
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 26.dp, elevation = 16.dp)
            ) {
                when (activeSheet) {
                    ExportSheetMode.OPTIONS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Sheet Header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Quality, File Size & PDF Setup",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                IconButton(onClick = { activeSheet = ExportSheetMode.NONE }) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Close",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Continuous 50..100% Quality Slider + Real-Time Exact PDF & JPG Size Badge
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(subtleFill)
                                    .border(0.75.dp, borderCol, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (targetMaxBytes > 0L) "Auto Quality (${sizeEstimate?.appliedQuality ?: currentOptions.qualityPercent}%)"
                                            else "Quality: ${currentOptions.qualityPercent}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        sizeEstimate?.let { est ->
                                            Text(
                                                text = "· ${est.clarityLabel}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LumenEmerald
                                            )
                                        }
                                    }

                                    val est = sizeEstimate
                                    Text(
                                        text = when {
                                            estimating -> "Calculating…"
                                            est != null -> "PDF ${PdfUtils.formatBytes(est.pdfBytes)} | JPG ${PdfUtils.formatBytes(est.jpgBytes)}"
                                            else -> ""
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = LumenSky
                                    )
                                }

                                Slider(
                                    value = qualitySlider,
                                    onValueChange = { v ->
                                        qualitySlider = v
                                        // Dragging slider manually switches cleanly from fixed KB target to manual quality
                                        if (targetMaxBytes > 0L) {
                                            targetMaxBytes = 0L
                                            targetLabel = "No Limit"
                                            isCustomTargetOpen = false
                                        }
                                    },
                                    valueRange = 50f..100f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = LumenSky,
                                        activeTrackColor = LumenSkyDeep
                                    ),
                                    modifier = Modifier.height(30.dp)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("50% Compact", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("75% Sharp", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("100% Max HD", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            // Redesigned Modern Target File Size Optimizer (PDF & JPG Max-Clarity Fit)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(subtleFill)
                                    .border(1.dp, borderCol, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Tune,
                                            contentDescription = null,
                                            tint = LumenSky,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Target File Size Optimizer",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (targetMaxBytes > 0L) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = LumenEmerald.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, LumenEmerald.copy(alpha = 0.4f)),
                                            modifier = Modifier.clickable {
                                                targetMaxBytes = 0L
                                                targetLabel = "No Limit"
                                                isCustomTargetOpen = false
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(targetLabel, fontSize = 11.sp, color = LumenEmerald, fontWeight = FontWeight.Bold)
                                                Icon(Icons.Default.Close, contentDescription = "Clear limit", tint = LumenEmerald, modifier = Modifier.size(12.dp))
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = "Guarantees your exported PDF or JPG stays under official KYC / exam portal upload limits without sacrificing text sharpness.",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // Preset Pills Grid
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TargetPdfSize.entries.forEach { preset ->
                                        val sel = !isCustomTargetOpen && targetMaxBytes == preset.maxBytes && targetLabel == preset.label
                                        SlimOptionChip(
                                            text = preset.label,
                                            selected = sel,
                                            darkTheme = darkTheme,
                                            borderCol = borderCol,
                                            subtleFill = subtleFill
                                        ) {
                                            isCustomTargetOpen = false
                                            targetMaxBytes = preset.maxBytes
                                            targetLabel = preset.label
                                        }
                                    }
                                    val customSel = isCustomTargetOpen || (targetMaxBytes > 0L && TargetPdfSize.entries.none { it.label == targetLabel })
                                    SlimOptionChip(
                                        text = if (customSel && !isCustomTargetOpen) targetLabel else "Custom Size…",
                                        selected = customSel,
                                        darkTheme = darkTheme,
                                        borderCol = borderCol,
                                        subtleFill = subtleFill
                                    ) {
                                        isCustomTargetOpen = !isCustomTargetOpen
                                    }
                                }

                                // Sleek Dedicated Custom Size Card
                                AnimatedVisibility(
                                    visible = isCustomTargetOpen,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(cardBg)
                                            .border(1.dp, LumenSky.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Enter Exact Target Ceiling:",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            BasicTextField(
                                                value = customSizeText,
                                                onValueChange = { raw ->
                                                    val clean = raw.filter { it.isDigit() || it == '.' }.take(6)
                                                    customSizeText = clean
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                cursorBrush = SolidColor(LumenSky),
                                                decorationBox = { innerTextField ->
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(subtleFill)
                                                            .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    ) {
                                                        if (customSizeText.isEmpty()) {
                                                            Text(
                                                                "e.g. 150",
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                                style = MaterialTheme.typography.bodyMedium
                                                            )
                                                        }
                                                        innerTextField()
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )

                                            // Unit switch: KB vs MB
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(subtleFill)
                                                    .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                                                    .padding(2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                listOf(false to "KB", true to "MB").forEach { (isMb, label) ->
                                                    val active = customUnitIsMb == isMb
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(if (active) LumenSky else Color.Transparent)
                                                            .clickable { customUnitIsMb = isMb }
                                                            .padding(horizontal = 9.dp, vertical = 6.dp)
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }

                                            // Apply button
                                            Button(
                                                onClick = {
                                                    val parsed = customSizeText.toDoubleOrNull()
                                                    if (parsed != null && parsed > 0.0) {
                                                        val bytes = if (customUnitIsMb) {
                                                            (parsed * 1024.0 * 1024.0).toLong().coerceAtLeast(30_000L)
                                                        } else {
                                                            (parsed * 1024.0).toLong().coerceAtLeast(30_000L)
                                                        }
                                                        val unitStr = if (customUnitIsMb) "MB" else "KB"
                                                        targetMaxBytes = bytes
                                                        targetLabel = "≤ ${customSizeText.trim()} $unitStr"
                                                        isCustomTargetOpen = false
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text("Apply", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                            }
                                        }

                                        // Quick portal shortcuts
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Portals:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            listOf(50, 150, 250, 300, 750).forEach { kb ->
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = subtleFill,
                                                    border = BorderStroke(0.75.dp, borderCol),
                                                    modifier = Modifier.clickable {
                                                        customSizeText = kb.toString()
                                                        customUnitIsMb = false
                                                    }
                                                ) {
                                                    Text(
                                                        "$kb KB",
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Page Size & Margin Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Page:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                PageSizeOption.entries.forEach { sz ->
                                    SlimOptionChip(
                                        text = sz.label,
                                        selected = pageSetup.pageSize == sz,
                                        darkTheme = darkTheme,
                                        borderCol = borderCol,
                                        subtleFill = subtleFill
                                    ) {
                                        onPageSetupChange(pageSetup.copy(pageSize = sz))
                                    }
                                }
                                PageMarginOption.entries.forEach { mg ->
                                    SlimOptionChip(
                                        text = "Margin ${mg.label}",
                                        selected = pageSetup.margin == mg,
                                        darkTheme = darkTheme,
                                        borderCol = borderCol,
                                        subtleFill = subtleFill
                                    ) {
                                        onPageSetupChange(pageSetup.copy(margin = mg))
                                    }
                                }
                            }

                            // Searchable PDF (Invisible OCR Layer) Toggle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Searchable PDF (OCR Text Layer)", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = "Embeds selectable text inside exported PDF",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = searchablePdf,
                                    onCheckedChange = { searchablePdf = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                                )
                            }

                            // Multi-Page PDF Page Numbers & Date Footer Toggle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Page Numbers & Date Footer", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = "Adds subtle \"Page 1 of ${pages.size.coerceAtLeast(1)} · Date\" at bottom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = includePageNumbers,
                                    onCheckedChange = { includePageNumbers = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                                )
                            }

                            // Export-Time PDF Password Protection (Standard 128-bit RC4 Encryption)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .border(
                                        0.75.dp,
                                        if (pdfPassword.isNotBlank()) LumenSky.copy(alpha = 0.55f) else borderCol,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (pdfPassword.isNotBlank()) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Protect Exported PDF with Password (Optional)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cardBg)
                                        .border(0.75.dp, borderCol, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (pdfPassword.isEmpty()) {
                                            Text(
                                                text = "Leave blank for unlocked PDF (e.g. bank/KYC share)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        BasicTextField(
                                            value = pdfPassword,
                                            onValueChange = { raw -> pdfPassword = raw.take(32) },
                                            singleLine = true,
                                            visualTransformation = if (showPdfPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                            textStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                            cursorBrush = SolidColor(LumenSky),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (pdfPassword.isNotEmpty()) {
                                        Icon(
                                            imageVector = if (showPdfPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (showPdfPassword) "Hide password" else "Show password",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { showPdfPassword = !showPdfPassword }
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear password",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .clickable { pdfPassword = "" }
                                        )
                                    }
                                }
                                if (pdfPassword.isNotBlank() && !shree.lumenscan.utils.PdfEncryptor.isValidPassword(pdfPassword)) {
                                    Text(
                                        text = "Use English letters, numbers, or symbols only for PDF passwords.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            // Compact Privacy Watermark Field + Presets
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(subtleFill)
                                        .border(0.75.dp, borderCol, RoundedCornerShape(9.dp))
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (watermarkText.isEmpty()) {
                                            Text(
                                                text = "Optional watermark (e.g. FOR VERIFICATION ONLY)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        BasicTextField(
                                            value = watermarkText,
                                            onValueChange = { watermarkText = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                            cursorBrush = SolidColor(LumenSky),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (watermarkText.isNotEmpty()) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Clear",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp).clickable { watermarkText = "" }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    listOf("None", "FOR VERIFICATION ONLY", "KYC PURPOSE ONLY", "CONFIDENTIAL").forEach { preset ->
                                        val v = if (preset == "None") "" else preset
                                        SlimOptionChip(
                                            text = preset,
                                            selected = watermarkText == v,
                                            darkTheme = darkTheme,
                                            borderCol = borderCol,
                                            subtleFill = subtleFill
                                        ) { watermarkText = v }
                                    }
                                }
                            }
                        }
                    }

                    ExportSheetMode.SAVE_JPG -> {
                        val est = sizeEstimate
                        val jpgTargetLoc = customSaveFolderLabel.ifBlank { "Pictures/LumenScan" }
                        val zipTargetLoc = customSaveFolderLabel.ifBlank { "Downloads/LumenScan" }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Save ${pages.size} JPG Pages", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp).clickable { activeSheet = ExportSheetMode.NONE }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SheetActionCard(
                                    icon = Icons.Default.PhotoLibrary,
                                    title = "Individual JPGs",
                                    subtitle = "${pages.size} files · $jpgTargetLoc",
                                    accent = LumenEmerald,
                                    onClick = {
                                        activeSheet = ExportSheetMode.NONE
                                        onSaveToGalleryJpg(currentOptions)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                SheetActionCard(
                                    icon = Icons.Default.Archive,
                                    title = "Batch ZIP",
                                    subtitle = (est?.let { "~${PdfUtils.formatBytes(it.jpgBytes)} · " } ?: "") + zipTargetLoc,
                                    accent = LumenSky,
                                    onClick = {
                                        activeSheet = ExportSheetMode.NONE
                                        onSaveJpgZip(currentOptions)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    ExportSheetMode.SHARE -> {
                        val est = sizeEstimate
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Share or Print", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp).clickable { activeSheet = ExportSheetMode.NONE }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SheetActionCard(
                                    icon = Icons.Default.PictureAsPdf,
                                    title = "Share PDF",
                                    subtitle = est?.let { PdfUtils.formatBytes(it.pdfBytes) } ?: "Ready",
                                    accent = LumenSky,
                                    onClick = {
                                        activeSheet = ExportSheetMode.NONE
                                        onSharePdf(currentOptions)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                SheetActionCard(
                                    icon = Icons.Default.Image,
                                    title = if (pages.size > 1) "JPGs (${pages.size})" else "Share JPG",
                                    subtitle = if (pages.size > 1) "Individual images" else (est?.let { PdfUtils.formatBytes(it.jpgBytes) } ?: "1 img"),
                                    accent = LumenEmerald,
                                    onClick = {
                                        activeSheet = ExportSheetMode.NONE
                                        onShareJpg(currentOptions)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                if (pages.size > 1) {
                                    SheetActionCard(
                                        icon = Icons.Default.Archive,
                                        title = "JPG ZIP",
                                        subtitle = "1 batch archive",
                                        accent = LumenSky,
                                        onClick = {
                                            activeSheet = ExportSheetMode.NONE
                                            onShareJpgZip(currentOptions)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .clickable {
                                        activeSheet = ExportSheetMode.NONE
                                        onPrintPdf(currentOptions)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Print,
                                    contentDescription = null,
                                    tint = LumenSky,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Print PDF (${pageSetup.pageSize.label})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    ExportSheetMode.DRIVE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Upload to Cloud Drive", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp).clickable { activeSheet = ExportSheetMode.NONE }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SheetActionCard(
                                    icon = Icons.Default.CloudUpload,
                                    title = if (driveUploading) "Uploading…" else "Google Drive",
                                    subtitle = if (isDriveConnected) "Connected · Direct" else "Sign in & upload",
                                    accent = LumenSky,
                                    onClick = {
                                        if (!driveUploading) {
                                            activeSheet = ExportSheetMode.NONE
                                            onUploadDirectDrive(currentOptions)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                SheetActionCard(
                                    icon = Icons.Default.CloudUpload,
                                    title = if (driveUploading) "Uploading…" else "MEGA Cloud",
                                    subtitle = if (isMegaConnected) "Connected · Direct" else "20 GB · Direct",
                                    accent = Color(0xFFD9272E),
                                    onClick = {
                                        if (!driveUploading) {
                                            activeSheet = ExportSheetMode.NONE
                                            onUploadDirectMega(currentOptions)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(subtleFill)
                                    .clickable {
                                        activeSheet = ExportSheetMode.NONE
                                        onSaveViaSystemPicker(currentOptions)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = LumenEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Or save via Phone File Picker",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    ExportSheetMode.FOLDER -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Select Folder Category", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp).clickable { activeSheet = ExportSheetMode.NONE }
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                (listOf(DocumentFolders.ALL) + DocumentFolders.allAssignableGroups(customFolders)).forEach { folder ->
                                    SlimOptionChip(
                                        text = folder,
                                        selected = documentFolder == folder,
                                        darkTheme = darkTheme,
                                        borderCol = borderCol,
                                        subtleFill = subtleFill
                                    ) {
                                        onFolderChange(folder)
                                        activeSheet = ExportSheetMode.NONE
                                    }
                                }
                            }
                        }
                    }

                    ExportSheetMode.NONE -> Unit
                }
            }
        }
    }

    // Liquid-Glass Confirmation Dialog + Paper Shredder before deleting a page from Export Hub grid
    deletingPageIndex?.let { delIdx ->
        val isLastPage = pages.size <= 1
        ShredDeleteConfirmDialog(
            title = "Delete Page ${delIdx + 1}?",
            message = if (isLastPage) {
                "This is the only page in \"$documentTitle\". Shredding it will move this scan to Expiry Bin."
            } else {
                "Shred & remove page ${delIdx + 1} of ${pages.size} from \"$documentTitle\"?"
            },
            darkTheme = darkTheme,
            onConfirmShred = {
                deletingPageIndex = null
                val targetPath = pages.getOrNull(delIdx)?.processedPath
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) {
                        targetPath?.let { ScanStorage.decodeSampledBitmap(it, 1100) }
                    } ?: createSyntheticPaperBitmap(
                        title = documentTitle,
                        subtitle = "Page ${delIdx + 1} of ${pages.size}",
                        badge = "EXPORT HUB"
                    )
                    shreddingPage = delIdx to bmp
                }
            },
            onDismiss = { deletingPageIndex = null }
        )
    }

    val activeShred = shreddingPage
    if (activeShred != null) {
        FullscreenShredderModal(
            bitmap = activeShred.second,
            onFinished = {
                val idx = activeShred.first
                shreddingPage = null
                onDeletePage(idx)
            }
        )
    }

    if (showPdfViewer && pages.isNotEmpty()) {
        val viewerInitialQuality = remember(qualitySlider) {
            when {
                qualitySlider >= 82f -> PdfQuality.HIGH
                qualitySlider >= 65f -> PdfQuality.MEDIUM
                else -> PdfQuality.COMPACT
            }
        }
        val previewDoc = remember(documentId, documentTitle, documentFolder, pages, isImportant, expiresAt) {
            SavedDocument(
                id = documentId.ifBlank { "export_preview" },
                title = documentTitle.ifBlank { "Scanned Document" },
                pages = pages,
                folder = documentFolder,
                isImportant = isImportant,
                expiresAt = expiresAt
            )
        }
        BuiltInPdfViewerDialog(
            document = previewDoc,
            darkTheme = darkTheme,
            initialQuality = viewerInitialQuality,
            pageSetup = pageSetup,
            exportOptions = currentOptions,
            showLibraryActions = false,
            onDismiss = { showPdfViewer = false },
            onSavePdfFile = { renderedFile ->
                if (currentOptions.pdfPassword.isNotBlank() || onSaveRenderedPdfFile == null) {
                    showPdfViewer = false
                    onSavePdfToDownloads(currentOptions)
                } else {
                    onSaveRenderedPdfFile(renderedFile)
                }
            },
            onSharePdfFile = { renderedFile ->
                if (currentOptions.pdfPassword.isNotBlank() || onShareRenderedPdfFile == null) {
                    showPdfViewer = false
                    onSharePdf(currentOptions)
                } else {
                    onShareRenderedPdfFile(renderedFile)
                }
            },
            onUploadToDrive = { _, pickedQuality ->
                showPdfViewer = false
                onUploadDirectDrive(currentOptions.copy(qualityPercent = pickedQuality.jpegQuality))
            }
        )
    }
}

@Composable
private fun CompactExportTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 9.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SheetActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(accent.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SlimOptionChip(
    text: String,
    selected: Boolean,
    darkTheme: Boolean,
    borderCol: Color,
    subtleFill: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) LumenSky.copy(alpha = if (darkTheme) 0.24f else 0.16f) else subtleFill)
            .border(
                width = 1.dp,
                color = if (selected) LumenSky else borderCol,
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 11.5.sp
            ),
            color = if (selected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
