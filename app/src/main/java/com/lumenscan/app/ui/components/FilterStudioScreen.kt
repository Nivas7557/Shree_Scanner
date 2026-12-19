package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossyStagePill
import com.lumenscan.app.ui.theme.GlossyThumbBackButton
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.DocumentAutoProfile
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class StudioOverlayPanel {
    NONE,
    FILTERS,
    ADJUST,
    TOOLS,
    PAGES
}

// LumenScan Fixed-Preview Filter Studio:
// Keeps the dewarped document preview locked full-screen so switching between Filters,
// Adjust, Tools, or Pages floats a translucent overlay bar without shifting or shrinking the preview.
@Composable
fun FilterStudioScreen(
    pages: List<ScanPage>,
    activeIndex: Int,
    documentId: String = "",
    documentTitle: String,
    isImportant: Boolean = false,
    expiresAt: Long? = null,
    darkTheme: Boolean,
    processingFilter: Boolean,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onTitleChange: (String) -> Unit,
    onRetentionChange: (Boolean, Long?) -> Unit = { _, _ -> },
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onEditCrop: (Int) -> Unit,
    onRotatePageLeft: (Int) -> Unit = {},
    onRotatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onMergeIdCards: () -> Unit,
    onSplitCurrentPage: () -> Unit,
    onExtractOcrText: () -> Unit,
    onOpenWordView: () -> Unit,
    onOpenSignatureTool: () -> Unit,
    onOpenRedactTool: () -> Unit,
    onApplyFilter: (FilterMode, Float, Float, Float, Boolean, Float) -> Unit,
    onApplyFilterToAll: (FilterMode, Float, Float, Float, Boolean, Float) -> Unit,
    onAutoSmartFilter: () -> Unit = {},
    onRetakeCurrentPage: (Int) -> Unit = {},
    suggestedProfile: DocumentAutoProfile? = null,
    onApplySuggestedProfile: (DocumentAutoProfile) -> Unit = {},
    onDismissSuggestedProfile: () -> Unit = {},
    onBack: () -> Unit = {},
    onFinishToExportHub: () -> Unit
) {
    val activePage = pages.getOrNull(activeIndex) ?: return
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var activeOverlay by remember { mutableStateOf(StudioOverlayPanel.FILTERS) }

    // Interactive preview zoom/pan + Before/After split-curtain compare + Delete confirmation state
    var zoomScale by remember(activePage.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(activePage.id) { mutableStateOf(Offset.Zero) }
    var splitCompareMode by remember(activePage.id) { mutableStateOf(false) }
    var splitRatio by remember(activePage.id) { mutableFloatStateOf(0.5f) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var confirmDeletePageIndex by remember { mutableStateOf<Int?>(null) }
    var shreddingPage by remember { mutableStateOf<Pair<Int, Bitmap>?>(null) }
    val scope = rememberCoroutineScope()

    // Async background bitmap decoding eliminates UI frame drops when swiping between pages!
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activePage.processedPath) {
        val decoded = withContext(Dispatchers.IO) {
            ScanStorage.decodeSampledBitmap(activePage.processedPath, 2200)
        }
        previewBitmap = decoded
    }
    var originalBitmap by remember(activePage.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activePage.sourcePath, activePage.rotation) {
        val decoded = withContext(Dispatchers.IO) {
            ScanStorage.decodeSampledBitmap(activePage.sourcePath, 1400)?.let { raw ->
                val rot = NativeScannerEngine.rotateBitmap(raw, activePage.rotation)
                if (rot !== raw) raw.recycle()
                rot
            }
        }
        originalBitmap = decoded
    }
    val currentActiveIndex by androidx.compose.runtime.rememberUpdatedState(activeIndex)
    val currentPageCount by androidx.compose.runtime.rememberUpdatedState(pages.size)
    val currentOnSelectPage by androidx.compose.runtime.rememberUpdatedState(onSelectPage)
    val currentSplitCompare by androidx.compose.runtime.rememberUpdatedState(splitCompareMode)
    val currentProcessing by androidx.compose.runtime.rememberUpdatedState(processingFilter)
    // Pixel-aligned warped Original bitmap generated on-demand for Split-Curtain Compare
    var alignedOriginalBitmap by remember(activePage.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(splitCompareMode, activePage.id, activePage.mesh, activePage.rotation, activePage.flatbedDewarp, activePage.fineStraightenDeg, originalBitmap) {
        val origBmp = originalBitmap
        if (splitCompareMode && origBmp != null) {
            alignedOriginalBitmap = withContext(Dispatchers.Default) {
                NativeScannerEngine.warpAndFilter(
                    source = origBmp,
                    mesh = activePage.mesh,
                    filter = FilterMode.ORIGINAL,
                    brightness = 0f,
                    contrast = 0f,
                    sharpness = 0f,
                    flatbedDewarp = activePage.flatbedDewarp,
                    manualSkewDeg = activePage.fineStraightenDeg,
                    maxOutputDim = 1400
                )
            }
        }
    }

    // Generate compact filter thumbnails off the main thread
    var filterThumbs by remember { mutableStateOf<Map<FilterMode, Bitmap>>(emptyMap()) }
    LaunchedEffect(activePage.id, activePage.sourcePath, activePage.rotation, activePage.mesh, activePage.flatbedDewarp) {
        val thumbs = withContext(Dispatchers.Default) {
            val smallSrc = ScanStorage.decodeSampledBitmap(activePage.sourcePath, 420)
                ?: return@withContext emptyMap()
            val rotated = NativeScannerEngine.rotateBitmap(smallSrc, activePage.rotation)
            val map = mutableMapOf<FilterMode, Bitmap>()
            for (mode in FilterMode.entries) {
                map[mode] = NativeScannerEngine.warpAndFilter(
                    source = rotated,
                    mesh = activePage.mesh,
                    filter = mode,
                    brightness = 0f,
                    contrast = 0f,
                    sharpness = 20f,
                    flatbedDewarp = activePage.flatbedDewarp,
                    ocrSkewHintDeg = 0f,
                    maxOutputDim = 180
                )
            }
            if (rotated !== smallSrc) rotated.recycle()
            smallSrc.recycle()
            map
        }
        filterThumbs = thumbs
    }

    var brightness by remember(activePage.id, activePage.brightness) { mutableFloatStateOf(activePage.brightness) }
    var contrast by remember(activePage.id, activePage.contrast) { mutableFloatStateOf(activePage.contrast) }
    var sharpness by remember(activePage.id, activePage.sharpness) { mutableFloatStateOf(activePage.sharpness) }
    var flatbedDewarp by remember(activePage.id, activePage.flatbedDewarp) { mutableStateOf(activePage.flatbedDewarp) }
    var fineStraighten by remember(activePage.id, activePage.fineStraightenDeg) { mutableFloatStateOf(activePage.fineStraightenDeg) }

    // Per-filter realtime intensity slider state (0f..1f) driven directly via GPU ColorMatrix for zero-lag preview.
    var filterIntensity by remember(activePage.id, activePage.filter) {
        mutableFloatStateOf(
            when (activePage.filter) {
                FilterMode.MAGIC, FilterMode.BW, FilterMode.GRAYSCALE ->
                    ((activePage.contrast + 20f) / 48f).coerceIn(0.1f, 1f)
                else -> 0.65f
            }
        )
    }
    var intensityDragging by remember { mutableStateOf(false) }

    val supportsIntensitySlider = activePage.filter == FilterMode.MAGIC ||
        activePage.filter == FilterMode.BW ||
        activePage.filter == FilterMode.GRAYSCALE

    // Builds an instant GPU ColorFilter preview matching the selected filter's live intensity slider.
    val liveIntensityColorFilter = remember(activePage.filter, filterIntensity, intensityDragging) {
        if (!supportsIntensitySlider || !intensityDragging) {
            null
        } else {
            val delta = filterIntensity - 0.5f // -0.5..+0.5 relative to balanced midpoint
            when (activePage.filter) {
                FilterMode.MAGIC -> {
                    val sat = (1f + delta * 0.9f).coerceIn(0.55f, 1.5f)
                    val c = (1f + delta * 0.42f).coerceIn(0.8f, 1.3f)
                    val t = (-0.5f * c + 0.5f) * 255f + delta * 18f
                    val satMatrix = ColorMatrix().apply { setToSaturation(sat) }
                    val contrastMatrix = ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    satMatrix.timesAssign(contrastMatrix)
                    ColorFilter.colorMatrix(satMatrix)
                }
                FilterMode.BW -> {
                    val c = (1f + delta * 1.1f).coerceIn(0.65f, 1.75f)
                    val t = (-0.5f * c + 0.5f) * 255f + delta * 26f
                    val matrix = ColorMatrix().apply {
                        setToSaturation(0f)
                        timesAssign(
                            ColorMatrix(
                                floatArrayOf(
                                    c, 0f, 0f, 0f, t,
                                    0f, c, 0f, 0f, t,
                                    0f, 0f, c, 0f, t,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                        )
                    }
                    ColorFilter.colorMatrix(matrix)
                }
                FilterMode.GRAYSCALE -> {
                    val c = (1f + delta * 0.65f).coerceIn(0.72f, 1.4f)
                    val t = (-0.5f * c + 0.5f) * 255f + delta * 14f
                    val matrix = ColorMatrix().apply {
                        setToSaturation((1f - filterIntensity).coerceIn(0f, 0.35f))
                        timesAssign(
                            ColorMatrix(
                                floatArrayOf(
                                    c, 0f, 0f, 0f, t,
                                    0f, c, 0f, 0f, t,
                                    0f, 0f, c, 0f, t,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                        )
                    }
                    ColorFilter.colorMatrix(matrix)
                }
                else -> null
            }
        }
    }

    val overlayBg = if (darkTheme) Color(0xC8090D16) else Color(0xDCF8FAFC)
    val dockBg = if (darkTheme) Color(0xF00D1320) else Color(0xF5FFFFFF)
    val overlayBorder = if (darkTheme) Color(0x2EFFFFFF) else Color(0x330F172A)

    Column(modifier = Modifier.fillMaxSize()) {
        // Native 60/120fps HorizontalPager for silky, zero-shutter card sliding between pages!
        val pagerState = rememberPagerState(
            initialPage = activeIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
            pageCount = { pages.size }
        )
        LaunchedEffect(activeIndex, pages.size) {
            val clamped = activeIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            if (pagerState.currentPage != clamped && !pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(clamped)
            }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect { settled ->
                if (settled != currentActiveIndex && settled in 0 until currentPageCount) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnSelectPage(settled)
                }
            }
        }

        // Fixed Full-Screen Preview Stage — NEVER shifts or shrinks when overlay tabs change!
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (darkTheme) Color(0xFF05070C) else Color(0xFFE2E8F0))
                .pointerInput(Unit) {
                    // 2-finger pinch zoom & zoomed pan (1-finger horizontal swipe handled natively by HorizontalPager!)
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var wasMultiTouch = false
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2) {
                                wasMultiTouch = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val nextZoom = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                    zoomScale = nextZoom
                                    panOffset = if (nextZoom <= 1.02f) Offset.Zero else panOffset + panChange
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (activePointers == 1 && !wasMultiTouch && zoomScale > 1.03f) {
                                val panChange = event.calculatePan()
                                panOffset += panChange
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            // Tapping preview collapses any open overlay for unobstructed viewing
                            if (activeOverlay != StudioOverlayPanel.NONE) {
                                activeOverlay = StudioOverlayPanel.NONE
                            }
                        },
                        onDoubleTap = {
                            if (zoomScale > 1.1f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 2.2f
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val glossPalette = LocalGlossPalette.current
            val previewScale by animateFloatAsState(
                targetValue = if (processingFilter) 0.985f else 1f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
                label = "studioProcessingScale"
            )
            val displayedBmp = previewBitmap
            val previewKey = "${activePage.id}_${activePage.processedPath}"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 6.dp, top = 48.dp, bottom = 10.dp)
                    .onSizeChanged { stageSize = it }
                    .graphicsLayer(scaleX = previewScale, scaleY = previewScale)
                    .lumenSharedElement(
                        key = "doc-cover-$documentId",
                        enabled = documentId.isNotEmpty() && activeIndex == 0
                    ),
                contentAlignment = Alignment.Center
            ) {
                val activeShred = shreddingPage
                val beforeBmp = alignedOriginalBitmap ?: originalBitmap
                val afterBmp = previewBitmap
                if (activeShred != null) {
                    PaperShredderOverlay(
                        bitmap = activeShred.second,
                        modifier = Modifier.fillMaxSize(),
                        onFinished = {
                            val delIdx = activeShred.first
                            shreddingPage = null
                            onDeletePage(delIdx)
                        }
                    )
                } else if (splitCompareMode && afterBmp != null && beforeBmp != null) {
                    // Pixel-aligned Before / After Split-Curtain Compare with draggable vertical slider
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(stageSize) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val w = stageSize.width.coerceAtLeast(1).toFloat()
                                    splitRatio = (change.position.x / w).coerceIn(0.06f, 0.94f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Right side: Enhanced (applies live GPU intensity filter during slider drags)
                        Image(
                            bitmap = afterBmp.asImageBitmap(),
                            contentDescription = "Enhanced",
                            contentScale = ContentScale.Fit,
                            colorFilter = liveIntensityColorFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Left side: Pixel-aligned Original clipped to splitRatio
                        Image(
                            bitmap = beforeBmp.asImageBitmap(),
                            contentDescription = "Original",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(right = size.width * splitRatio) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                        )
                        // Glowing vertical divider curtain + thumb handle
                        val accentLine = glossPalette.accent
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * splitRatio
                            drawLine(
                                color = Color.Black.copy(alpha = 0.45f),
                                start = Offset(cx, 0f),
                                end = Offset(cx, size.height),
                                strokeWidth = 5.dp.toPx()
                            )
                            drawLine(
                                color = accentLine,
                                start = Offset(cx, 0f),
                                end = Offset(cx, size.height),
                                strokeWidth = 2.2.dp.toPx()
                            )
                        }
                        if (stageSize.width > 0) {
                            val handleHalfPx = with(density) { 18.dp.roundToPx() }
                            val handleX = (stageSize.width * splitRatio).roundToInt() - handleHalfPx
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset { IntOffset(handleX, 0) }
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xE80A111F))
                                    .border(1.5.dp, accentLine, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Compare,
                                    contentDescription = "Slide to compare",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        // Micro-labels: Original (left) & Enhanced (right)
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xB8090D16))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Original",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(glossPalette.accent.copy(alpha = 0.88f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = activePage.filter.label,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                } else {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        pageSpacing = 12.dp,
                        userScrollEnabled = zoomScale <= 1.03f && !splitCompareMode && !processingFilter && pages.size > 1,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIdx ->
                        val slotPage = pages.getOrNull(pageIdx)
                        val slotBmp by produceState<Bitmap?>(
                            initialValue = if (pageIdx == activeIndex) previewBitmap else null,
                            slotPage?.processedPath
                        ) {
                            val path = slotPage?.processedPath ?: return@produceState
                            value = withContext(Dispatchers.IO) {
                                ScanStorage.decodeSampledBitmap(path, 2200)
                            }
                        }
                        val bmpToDraw = slotBmp ?: if (pageIdx == activeIndex) previewBitmap else null
                        val pageOffset = kotlin.math.abs(
                            (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                        ).coerceIn(0f, 1f)
                        val cardScale = 1f - (pageOffset * 0.06f)
                        val cardAlpha = 1f - (pageOffset * 0.22f)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = (if (pageIdx == activeIndex) zoomScale else 1f) * cardScale
                                    scaleY = (if (pageIdx == activeIndex) zoomScale else 1f) * cardScale
                                    translationX = if (pageIdx == activeIndex) panOffset.x else 0f
                                    translationY = if (pageIdx == activeIndex) panOffset.y else 0f
                                    alpha = cardAlpha
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (bmpToDraw != null) {
                                Image(
                                    bitmap = bmpToDraw.asImageBitmap(),
                                    contentDescription = documentTitle,
                                    contentScale = ContentScale.Fit,
                                    colorFilter = if (pageIdx == activeIndex) liveIntensityColorFilter else null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Luminous diagonal glass shimmer wave during image enhancement
                androidx.compose.animation.AnimatedVisibility(
                    visible = processingFilter,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val shimmerTransition = rememberInfiniteTransition(label = "enhanceShimmer")
                    val waveProgress by shimmerTransition.animateFloat(
                        initialValue = -0.35f,
                        targetValue = 1.35f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 950, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "enhanceWavePos"
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val bandWidth = size.width * 0.42f
                        val startX = waveProgress * (size.width + bandWidth) - bandWidth
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    glossPalette.accent.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.24f),
                                    glossPalette.accent.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                start = Offset(startX, 0f),
                                end = Offset(startX + bandWidth, size.height * 0.45f)
                            )
                        )
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = processingFilter,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = tween(160)),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xD80A111F),
                    border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.48f)),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = glossPalette.accent,
                            strokeWidth = 2.4.dp,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Enhancing scan…",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }

            // 1-tap Smart Auto-Profile suggestion chip (never silently overwrites user preferences).
            val activeSuggestion = suggestedProfile
            androidx.compose.animation.AnimatedVisibility(
                visible = activeSuggestion != null && !processingFilter && !splitCompareMode && shreddingPage == null,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
                exit = fadeOut(tween(140)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 52.dp, start = 12.dp, end = 64.dp)
            ) {
                if (activeSuggestion != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xE80A1222),
                        border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.65f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.testTag("smart_profile_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = glossPalette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Apply ${activeSuggestion.profileLabel} · ${activeSuggestion.suggestedFilter.label}",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable { onApplySuggestedProfile(activeSuggestion) }
                                    .padding(vertical = 6.dp)
                            )
                            IconButton(
                                onClick = onDismissSuggestedProfile,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss suggestion",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Top-Right Floating Bigger Glossy Red Delete Page Button (clean single delete button!)
            androidx.compose.animation.AnimatedVisibility(
                visible = !processingFilter && !splitCompareMode && shreddingPage == null,
                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.88f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 12.dp, top = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(LumenRose.copy(alpha = 0.24f), Color(0x400A0E16))
                            )
                        )
                        .border(
                            width = 1.25.dp,
                            brush = Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.60f), LumenRose.copy(alpha = 0.88f))
                            ),
                            shape = CircleShape
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            confirmDeletePageIndex = activeIndex
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete page",
                        tint = LumenRose,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Thumb-Zone Bottom Stage Strip: ← Back + 📷 Retake (left) + Centered "Filter Studio" pill
            androidx.compose.animation.AnimatedVisibility(
                visible = activeOverlay == StudioOverlayPanel.NONE && !processingFilter && !splitCompareMode && shreddingPage == null,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterStart),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GlossyThumbBackButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBack()
                            },
                            darkTheme = darkTheme
                        )
                        Row(
                            modifier = Modifier
                                .shadow(elevation = 8.dp, shape = RoundedCornerShape(50), clip = false)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xD90A1424), Color(0xC6060C17))
                                    )
                                )
                                .border(
                                    width = 1.15.dp,
                                    brush = Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0.75f), glossPalette.accent.copy(alpha = 0.72f))
                                    ),
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRetakeCurrentPage(activeIndex)
                                }
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = "Retake photo",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Retake",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    Box(modifier = Modifier.align(Alignment.Center)) {
                        GlossyStagePill(
                            title = "Filter Studio",
                            darkTheme = darkTheme
                        )
                    }
                }
            }

            // Floating Semi-Transparent Overlay Panel with smooth slide+fade (floats ABOVE preview without shifting it!)
            androidx.compose.animation.AnimatedVisibility(
                visible = activeOverlay != StudioOverlayPanel.NONE,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = overlayBg,
                    border = BorderStroke(1.dp, overlayBorder)
                ) {
                    AnimatedContent(
                        targetState = activeOverlay,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                        label = "studioOverlaySwitch"
                    ) { panel ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (panel) {
                            StudioOverlayPanel.FILTERS -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Clarity Filter · Tap Compare for Before / After",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (pages.size > 1) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(LumenSky.copy(alpha = 0.18f))
                                                .clickable {
                                                    onApplyFilterToAll(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.DoneAll, contentDescription = null, tint = LumenSky, modifier = Modifier.size(14.dp))
                                            Text("Apply All", style = MaterialTheme.typography.labelSmall, color = LumenSky)
                                        }
                                    }
                                }

                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    // 1-Tap AI Smart Auto Filter tile
                                    item(key = "auto_smart_filter") {
                                        val autoBg = Brush.linearGradient(
                                            listOf(
                                                LumenSkyDeep.copy(alpha = 0.24f),
                                                LumenSky.copy(alpha = 0.14f)
                                            )
                                        )
                                        Column(
                                            modifier = Modifier
                                                .width(68.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(autoBg)
                                                .border(1.2.dp, LumenSky.copy(alpha = 0.62f), RoundedCornerShape(12.dp))
                                                .clickable(enabled = !processingFilter) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onAutoSmartFilter()
                                                }
                                                .padding(vertical = 5.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 56.dp, height = 56.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(LumenSkyDeep.copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = "Auto Smart Filter",
                                                    tint = LumenSky,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                            Text(
                                                text = "Auto AI",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = LumenSky,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    items(FilterMode.entries) { mode ->
                                        val selected = activePage.filter == mode
                                        val tileScale by animateFloatAsState(
                                            targetValue = if (selected) 1.04f else 0.96f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            ),
                                            label = "filterTileScale"
                                        )
                                        val thumb = filterThumbs[mode] ?: previewBitmap
                                        Column(
                                            modifier = Modifier
                                                .graphicsLayer {
                                                    scaleX = tileScale
                                                    scaleY = tileScale
                                                }
                                                .width(76.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (selected) LumenSky.copy(alpha = 0.22f) else Color.Transparent)
                                                .border(
                                                    width = if (selected) 2.dp else 1.dp,
                                                    color = if (selected) LumenSky else overlayBorder,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable {
                                                    onApplyFilter(mode, brightness, contrast, sharpness, flatbedDewarp, fineStraighten)
                                                }
                                                .padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            if (thumb != null) {
                                                Image(
                                                    bitmap = thumb.asImageBitmap(),
                                                    contentDescription = mode.label,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(width = 66.dp, height = 56.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                            }
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                                color = if (selected) LumenSky else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }

                                // Realtime filter intensity slider shown for Magic Color, B&W Crisp, and Grayscale.
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = supportsIntensitySlider,
                                    enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 3 },
                                    exit = fadeOut(tween(120))
                                ) {
                                    val sliderLabel = when (activePage.filter) {
                                        FilterMode.MAGIC -> "Magic Color Intensity"
                                        FilterMode.BW -> "B&W Crisp Intensity"
                                        FilterMode.GRAYSCALE -> "Grayscale Intensity"
                                        else -> "Filter Intensity"
                                    }
                                    CompactOverlaySlider(
                                        label = sliderLabel,
                                        value = filterIntensity,
                                        valueText = "${(filterIntensity * 100f).roundToInt()}%",
                                        range = 0f..1f,
                                        onValueChange = { next ->
                                            intensityDragging = true
                                            filterIntensity = next
                                        },
                                        onFinished = {
                                            intensityDragging = false
                                            // Map intensity (0..1) into native contrast, brightness, and sharpness targets.
                                            val delta = filterIntensity - 0.5f
                                            val nextContrast = when (activePage.filter) {
                                                FilterMode.MAGIC -> (delta * 38f).coerceIn(-30f, 35f)
                                                FilterMode.BW -> (delta * 56f).coerceIn(-30f, 35f)
                                                FilterMode.GRAYSCALE -> (delta * 42f).coerceIn(-30f, 35f)
                                                else -> contrast
                                            }
                                            val nextBrightness = when (activePage.filter) {
                                                FilterMode.MAGIC -> (delta * 16f).coerceIn(-25f, 25f)
                                                FilterMode.BW -> (delta * 20f).coerceIn(-25f, 25f)
                                                FilterMode.GRAYSCALE -> (delta * 10f).coerceIn(-25f, 25f)
                                                else -> brightness
                                            }
                                            val nextSharpness = (15f + filterIntensity * 65f).coerceIn(0f, 100f)
                                            contrast = nextContrast
                                            brightness = nextBrightness
                                            sharpness = nextSharpness
                                            onApplyFilter(
                                                activePage.filter,
                                                nextBrightness,
                                                nextContrast,
                                                nextSharpness,
                                                flatbedDewarp,
                                                fineStraighten
                                            )
                                        }
                                    )
                                }
                            }

                            StudioOverlayPanel.ADJUST -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Flatbed Deskew & Straighten", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            "Levels tilted rows & flattens paper waves",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = flatbedDewarp,
                                        onCheckedChange = { checked ->
                                            flatbedDewarp = checked
                                            onApplyFilter(activePage.filter, brightness, contrast, sharpness, checked, fineStraighten)
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenSkyDeep)
                                    )
                                }

                                CompactOverlaySlider(
                                    label = "Fine Straighten",
                                    value = fineStraighten,
                                    valueText = if (kotlin.math.abs(fineStraighten) < 0.05f) "Auto (0.0°)" else String.format(java.util.Locale.US, "%+.1f°", fineStraighten),
                                    range = -3.0f..3.0f,
                                    onValueChange = { fineStraighten = it },
                                    onFinished = {
                                        val snapped = if (kotlin.math.abs(fineStraighten) < 0.08f) 0f else fineStraighten
                                        fineStraighten = snapped
                                        onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, snapped)
                                    }
                                )
                                CompactOverlaySlider(
                                    label = "Contrast",
                                    value = contrast,
                                    valueText = "${contrast.roundToInt()}",
                                    range = -35f..35f,
                                    onValueChange = { contrast = it },
                                    onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten) }
                                )
                                CompactOverlaySlider(
                                    label = "Brightness",
                                    value = brightness,
                                    valueText = "${brightness.roundToInt()}",
                                    range = -35f..35f,
                                    onValueChange = { brightness = it },
                                    onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten) }
                                )
                                CompactOverlaySlider(
                                    label = "Sharpness",
                                    value = sharpness,
                                    valueText = "${sharpness.roundToInt()}%",
                                    range = 0f..100f,
                                    onValueChange = { sharpness = it },
                                    onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten) }
                                )

                                if (pages.size > 1) {
                                    OutlinedButton(
                                        onClick = { onApplyFilterToAll(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten) },
                                        modifier = Modifier.fillMaxWidth().height(36.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(" Apply Adjustments to All ${pages.size} Pages", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            StudioOverlayPanel.TOOLS -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OverlayToolTile(Icons.Default.Crop, "Crop") { onEditCrop(activeIndex) }
                                    OverlayToolTile(Icons.Default.CameraAlt, "Retake") { onRetakeCurrentPage(activeIndex) }
                                    OverlayToolTile(Icons.AutoMirrored.Filled.RotateLeft, "Rotate L") { onRotatePageLeft(activeIndex) }
                                    OverlayToolTile(Icons.AutoMirrored.Filled.RotateRight, "Rotate R") { onRotatePage(activeIndex) }
                                    OverlayToolTile(Icons.Default.Description, "Word View") { onOpenWordView() }
                                    OverlayToolTile(Icons.Default.TextFields, "OCR Text") { onExtractOcrText() }
                                    OverlayToolTile(Icons.Default.Draw, "Sign") { onOpenSignatureTool() }
                                    OverlayToolTile(Icons.Default.Brush, "Erase/Mask") { onOpenRedactTool() }
                                    OverlayToolTile(Icons.Default.ContentCut, "Split 2P") { onSplitCurrentPage() }
                                    if (pages.size == 2) {
                                        OverlayToolTile(Icons.Default.ViewColumn, "ID Merge") { onMergeIdCards() }
                                    }
                                }
                            }

                            StudioOverlayPanel.PAGES -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    pages.forEachIndexed { idx, _ ->
                                        val selected = idx == activeIndex
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) LumenSkyDeep else Color(0x28FFFFFF))
                                                .clickable { onSelectPage(idx) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = "Page ${idx + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onAddPage,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(" Add Page", style = MaterialTheme.typography.labelMedium)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            enabled = activeIndex > 0,
                                            onClick = { onMovePage(activeIndex, activeIndex - 1) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Text(" Move Left", style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            enabled = activeIndex < pages.lastIndex,
                                            onClick = { onMovePage(activeIndex, activeIndex + 1) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Move Right ", style = MaterialTheme.typography.labelSmall)
                                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                                        }
                                    }

                                    IconButton(
                                        onClick = { confirmDeletePageIndex = activeIndex },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete page", tint = LumenRose, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }

                            StudioOverlayPanel.NONE -> Unit
                        }
                    }
                    }
                }
            }
        }

        // Ergonomic Thumb-Zone Title & Controls Bar (Moved down right ABOVE Permanent | Short-Term | Important ribbon!)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp),
            shape = RoundedCornerShape(13.dp),
            color = overlayBg,
            border = BorderStroke(1.dp, overlayBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = documentTitle,
                    onValueChange = onTitleChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(LumenSky),
                    modifier = Modifier
                        .weight(1f)
                        .lumenSharedBounds("doc-title-$documentId", enabled = documentId.isNotEmpty())
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(LumenSky.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "P${activeIndex + 1}/${pages.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = LumenSky
                    )
                }

                IconButton(
                    enabled = canUndo && !processingFilter,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUndo()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo transformation",
                        tint = if (canUndo && !processingFilter) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    enabled = canRedo && !processingFilter,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRedo()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo transformation",
                        tint = if (canRedo && !processingFilter) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        splitCompareMode = !splitCompareMode
                        if (splitCompareMode) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                            activeOverlay = StudioOverlayPanel.NONE
                        }
                    },
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (splitCompareMode) LumenSky.copy(alpha = 0.22f) else Color.Transparent)
                ) {
                    Icon(
                        imageVector = Icons.Default.Compare,
                        contentDescription = "Before / After split compare",
                        tint = if (splitCompareMode) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { onEditCrop(activeIndex) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = "Re-edit crop", tint = LumenSky, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Compact Retention Strip right before Done: Permanent | Short-Term (with expiry) | Important
        DocumentRetentionStrip(
            isImportant = isImportant,
            expiresAt = expiresAt,
            darkTheme = darkTheme,
            onRetentionChange = onRetentionChange,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )

        // Fixed Slim Bottom Dock Bar (normal crisp icons + text, never shifts preview)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = dockBg,
            border = BorderStroke(1.dp, overlayBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomDockItem(
                    icon = Icons.Default.Palette,
                    label = "Filters",
                    active = activeOverlay == StudioOverlayPanel.FILTERS,
                    onClick = {
                        activeOverlay = if (activeOverlay == StudioOverlayPanel.FILTERS) StudioOverlayPanel.NONE else StudioOverlayPanel.FILTERS
                    },
                    modifier = Modifier.weight(1f)
                )
                BottomDockItem(
                    icon = Icons.Default.Tune,
                    label = "Adjust",
                    active = activeOverlay == StudioOverlayPanel.ADJUST,
                    onClick = {
                        activeOverlay = if (activeOverlay == StudioOverlayPanel.ADJUST) StudioOverlayPanel.NONE else StudioOverlayPanel.ADJUST
                    },
                    modifier = Modifier.weight(1f)
                )
                BottomDockItem(
                    icon = Icons.Default.Build,
                    label = "Tools",
                    active = activeOverlay == StudioOverlayPanel.TOOLS,
                    onClick = {
                        activeOverlay = if (activeOverlay == StudioOverlayPanel.TOOLS) StudioOverlayPanel.NONE else StudioOverlayPanel.TOOLS
                    },
                    modifier = Modifier.weight(1f)
                )
                BottomDockItem(
                    icon = Icons.Default.Layers,
                    label = "Pages (${pages.size})",
                    active = activeOverlay == StudioOverlayPanel.PAGES,
                    onClick = {
                        activeOverlay = if (activeOverlay == StudioOverlayPanel.PAGES) StudioOverlayPanel.NONE else StudioOverlayPanel.PAGES
                    },
                    modifier = Modifier.weight(1f)
                )

                Button(
                    onClick = onFinishToExportHub,
                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Done", color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }

    // Liquid-Glass Confirmation Dialog before shredding & deleting an unwanted page
    confirmDeletePageIndex?.let { delIdx ->
        val isLastPage = pages.size <= 1
        ShredDeleteConfirmDialog(
            title = "Delete Page ${delIdx + 1}?",
            message = if (isLastPage) {
                "This is the only page in \"$documentTitle\". Shredding it will discard this scan."
            } else {
                "Shred & remove page ${delIdx + 1} of ${pages.size} from \"$documentTitle\"?"
            },
            darkTheme = darkTheme,
            onConfirmShred = {
                confirmDeletePageIndex = null
                activeOverlay = StudioOverlayPanel.NONE
                val curPreview = previewBitmap
                if (delIdx == activeIndex && curPreview != null) {
                    shreddingPage = delIdx to curPreview
                } else {
                    val targetPath = pages.getOrNull(delIdx)?.processedPath
                    scope.launch {
                        val bmp = withContext(Dispatchers.IO) {
                            targetPath?.let { ScanStorage.decodeSampledBitmap(it, 1200) }
                        } ?: createSyntheticPaperBitmap(
                            title = documentTitle,
                            subtitle = "Page ${delIdx + 1} of ${pages.size}",
                            badge = "FILTER STUDIO"
                        )
                        shreddingPage = delIdx to bmp
                    }
                }
            },
            onDismiss = { confirmDeletePageIndex = null }
        )
    }
}

@Composable
private fun BottomDockItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OverlayToolTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LumenSky.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = LumenSky, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactOverlaySlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = LumenSky)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.height(30.dp)
        )
    }
}
