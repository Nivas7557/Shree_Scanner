package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.ScanPage
import shree.lumenscan.nativebridge.NativeScannerEngine
import shree.lumenscan.nativebridge.OnnxAiBrainEngine
import shree.lumenscan.ui.theme.GlossyStagePill
import shree.lumenscan.ui.theme.GlossyThumbBackButton
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.ui.theme.raisedAccentButton
import shree.lumenscan.utils.BitmapPreviewCache
import shree.lumenscan.utils.DocumentAutoProfile
import shree.lumenscan.utils.RealtimeFilterMatrices
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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

private enum class StudioAdjustMetric(val label: String) {
    STRAIGHTEN("Angle"),
    CONTRAST("Contrast"),
    BRIGHTNESS("Bright"),
    SHARPNESS("Sharp")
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
    hasActiveBatchOverlay: Boolean = false,
    isBatchMinimized: Boolean = false,
    enableSharedTransition: Boolean = true,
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
    onApplyFilter: (FilterMode, Float, Float, Float, Boolean, Float, DewarpMode) -> Unit,
    onApplyFilterToAll: (FilterMode, Float, Float, Float, Boolean, Float, DewarpMode) -> Unit,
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
    var selectedAdjustMetric by remember { mutableStateOf(StudioAdjustMetric.CONTRAST) }

    // Interactive preview zoom/pan + Before/After split-curtain compare + Delete confirmation state
    var zoomScale by remember(activePage.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(activePage.id) { mutableStateOf(Offset.Zero) }
    var splitCompareMode by remember(activePage.id) { mutableStateOf(false) }
    var splitRatio by remember(activePage.id) { mutableFloatStateOf(0.5f) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var confirmDeletePageIndex by remember { mutableStateOf<Int?>(null) }
    var shreddingPage by remember { mutableStateOf<Pair<Int, Bitmap>?>(null) }
    val scope = rememberCoroutineScope()
    val currentZoomScale by rememberUpdatedState(zoomScale)
    val currentPanOffset by rememberUpdatedState(panOffset)
    val currentStageSize by rememberUpdatedState(stageSize)
    val currentSplitCompareMode by rememberUpdatedState(splitCompareMode)
    val currentSplitRatio by rememberUpdatedState(splitRatio)

    fun clampStudioPan(offset: Offset, scale: Float, size: IntSize): Offset {
        if (scale <= 1.01f || size.width <= 0 || size.height <= 0) return Offset.Zero
        val maxX = size.width * (scale - 1f) * 0.55f + size.width * 0.08f
        val maxY = size.height * (scale - 1f) * 0.55f + size.height * 0.08f
        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }
    val isZoomedOutOfDefault = zoomScale > 1.02f ||
        kotlin.math.abs(panOffset.x) > 4f ||
        kotlin.math.abs(panOffset.y) > 4f

    //eng Initialize synchronously from BitmapPreviewCache so Frame 1 of Filter Studio never flashes empty.
    var previewBitmap by remember(activePage.processedPath) {
        mutableStateOf(BitmapPreviewCache.get(activePage.processedPath, 0))
    }
    LaunchedEffect(activePage.processedPath) {
        val cached = BitmapPreviewCache.get(activePage.processedPath, 0)
        if (cached != null) {
            previewBitmap = cached
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            ScanStorage.decodeSampledBitmap(activePage.processedPath, 2400)?.also {
                BitmapPreviewCache.putDisplayBitmap(activePage.processedPath, 0, it)
            }
        }
        previewBitmap = decoded
    }
    var originalBitmap by remember(activePage.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(splitCompareMode, activePage.sourcePath, activePage.rotation) {
        if (!splitCompareMode) {
            originalBitmap = null
            return@LaunchedEffect
        }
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
    LaunchedEffect(splitCompareMode, activePage.id, activePage.mesh, activePage.rotation, originalBitmap) {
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
                    flatbedDewarp = false,
                    dewarpMode = DewarpMode.PLANAR,
                    manualSkewDeg = 0f,
                    maxOutputDim = 1400
                )
            }
        } else {
            alignedOriginalBitmap = null
        }
    }

    // Generate compact filter thumbnails off the main thread
    var filterThumbs by remember { mutableStateOf<Map<FilterMode, Bitmap>>(emptyMap()) }
    LaunchedEffect(activePage.id, activePage.sourcePath, activePage.rotation, activePage.mesh, activePage.flatbedDewarp, activePage.dewarpMode) {
        //eng Yield 180ms so Studio entrance transition completes cleanly before 6-filter thumbnail rendering begins.
        delay(180L)
        val thumbs = withContext(Dispatchers.Default) {
            val smallSrc = ScanStorage.decodeSampledBitmap(activePage.sourcePath, 420)
                ?: return@withContext emptyMap()
            val rotated = NativeScannerEngine.rotateBitmap(smallSrc, activePage.rotation)
            val map = mutableMapOf<FilterMode, Bitmap>()
            try {
                for (mode in FilterMode.entries) {
                    currentCoroutineContext().ensureActive()
                    map[mode] = NativeScannerEngine.warpAndFilter(
                        source = rotated,
                        mesh = activePage.mesh,
                        filter = mode,
                        brightness = 0f,
                        contrast = 0f,
                        sharpness = 20f,
                        flatbedDewarp = activePage.flatbedDewarp,
                        dewarpMode = activePage.dewarpMode,
                        ocrSkewHintDeg = 0f,
                        maxOutputDim = 180
                    )
                }
                map
            } catch (e: CancellationException) {
                map.values.forEach { if (!it.isRecycled) it.recycle() }
                throw e
            } finally {
                if (rotated !== smallSrc && !rotated.isRecycled) rotated.recycle()
                if (!smallSrc.isRecycled) smallSrc.recycle()
            }
        }
        filterThumbs = thumbs
    }

    DisposableEffect(Unit) {
        onDispose {
            originalBitmap = null
            alignedOriginalBitmap = null
            filterThumbs = emptyMap()
        }
    }

    var brightness by remember(activePage.id, activePage.brightness) { mutableFloatStateOf(activePage.brightness) }
    var contrast by remember(activePage.id, activePage.contrast) { mutableFloatStateOf(activePage.contrast) }
    var sharpness by remember(activePage.id, activePage.sharpness) { mutableFloatStateOf(activePage.sharpness) }
    var flatbedDewarp by remember(activePage.id, activePage.flatbedDewarp) { mutableStateOf(activePage.flatbedDewarp) }
    var dewarpMode by remember(activePage.id, activePage.dewarpMode) { mutableStateOf(activePage.dewarpMode) }
    var fineStraighten by remember(activePage.id, activePage.fineStraightenDeg) { mutableFloatStateOf(activePage.fineStraightenDeg) }

    // Per-filter realtime intensity slider state (0f..1f) driven directly via shared GPU ColorMatrix helper.
    var filterIntensity by remember(activePage.id, activePage.filter) {
        mutableFloatStateOf(
            RealtimeFilterMatrices.initialIntensityFor(activePage.filter, activePage.contrast)
        )
    }
    var intensityDragging by remember { mutableStateOf(false) }

    val supportsIntensitySlider = RealtimeFilterMatrices.supportsIntensity(activePage.filter)

    // Builds an instant GPU ColorFilter preview matching the selected filter's live intensity slider.
    val liveIntensityColorFilter = remember(activePage.filter, filterIntensity, intensityDragging) {
        if (!supportsIntensitySlider || !intensityDragging) {
            null
        } else {
            RealtimeFilterMatrices.buildColorFilter(activePage.filter, filterIntensity)
        }
    }

    val glossPalette = LocalGlossPalette.current
    //eng High-opacity surfaceBase backing keeps dark scanned ink from bleeding through floating overlays.
    val overlayBg = glossPalette.surfaceBase.copy(alpha = if (darkTheme) 0.97f else 0.98f)
    val overlayBorder = if (darkTheme) glossPalette.rimTop.copy(alpha = 0.44f) else glossPalette.accent.copy(alpha = 0.24f)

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
                .background(if (darkTheme) glossPalette.bgBase else glossPalette.bgMid1)
                .pointerInput(activePage.id) {
                    // 2-finger pinch zoom around centroid & clamped zoomed pan (works in both normal preview & Split Compare!)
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
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val sSize = currentStageSize
                                if ((zoomChange != 1f || panChange != Offset.Zero) && sSize.width > 0 && sSize.height > 0) {
                                    val prevZoom = currentZoomScale
                                    val nextZoom = (prevZoom * zoomChange).coerceIn(1f, 5f)
                                    val ratio = if (prevZoom > 0.001f) nextZoom / prevZoom else 1f
                                    val center = Offset(sSize.width * 0.5f, sSize.height * 0.5f)
                                    val nextPan = (currentPanOffset + center - centroid) * ratio + centroid - center + panChange
                                    zoomScale = nextZoom
                                    panOffset = if (nextZoom <= 1.01f) Offset.Zero else clampStudioPan(nextPan, nextZoom, sSize)
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (activePointers == 1 && !wasMultiTouch && currentZoomScale > 1.02f && !currentSplitCompareMode) {
                                val panChange = event.calculatePan()
                                panOffset = clampStudioPan(currentPanOffset + panChange, currentZoomScale, currentStageSize)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (wasMultiTouch && currentZoomScale < 1.03f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        }
                    }
                }
                .pointerInput(activePage.id) {
                    detectTapGestures(
                        onTap = {
                            // Tapping preview collapses any open overlay for unobstructed viewing
                            if (activeOverlay != StudioOverlayPanel.NONE) {
                                activeOverlay = StudioOverlayPanel.NONE
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            val sSize = currentStageSize
                            if (currentZoomScale > 1.08f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else if (sSize.width > 0 && sSize.height > 0) {
                                val targetZoom = 2.4f
                                val center = Offset(sSize.width * 0.5f, sSize.height * 0.5f)
                                val nextPan = (center - tapOffset) * (targetZoom - 1f)
                                zoomScale = targetZoom
                                panOffset = clampStudioPan(nextPan, targetZoom, sSize)
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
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
                        enabled = enableSharedTransition && documentId.isNotEmpty() && activeIndex == 0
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
                    // Pixel-aligned Before / After Split-Curtain Compare with zoom/pan + draggable vertical slider
                    val dividerHitHalfPx = with(density) { 42.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .pointerInput(activePage.id, dividerHitHalfPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val w = currentStageSize.width.coerceAtLeast(1).toFloat()
                                    val dividerX = w * currentSplitRatio
                                    val draggingDivider = currentZoomScale <= 1.03f ||
                                        kotlin.math.abs(down.position.x - dividerX) <= dividerHitHalfPx
                                    var prevPos = down.position
                                    var movedMulti = false
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            movedMulti = true
                                        } else if (pressed.size == 1 && !movedMulti) {
                                            val ch = pressed.first()
                                            val delta = ch.position - prevPos
                                            prevPos = ch.position
                                            if (draggingDivider) {
                                                if (kotlin.math.abs(delta.x) > 0.5f) {
                                                    ch.consume()
                                                    val curW = currentStageSize.width.coerceAtLeast(1).toFloat()
                                                    splitRatio = (ch.position.x / curW).coerceIn(0.06f, 0.94f)
                                                }
                                            } else if (currentZoomScale > 1.02f && delta != Offset.Zero) {
                                                ch.consume()
                                                panOffset = clampStudioPan(
                                                    currentPanOffset + delta,
                                                    currentZoomScale,
                                                    currentStageSize
                                                )
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Right side: Enhanced (applies live GPU intensity filter during slider drags)
                        val afterImg = remember(afterBmp) { afterBmp.asImageBitmap() }
                        Image(
                            bitmap = afterImg,
                            contentDescription = "Enhanced",
                            contentScale = ContentScale.Fit,
                            colorFilter = liveIntensityColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                        )
                        // Left side: Pixel-aligned Original clipped in screen space at splitRatio
                        val beforeImg = remember(beforeBmp) { beforeBmp.asImageBitmap() }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(right = size.width * splitRatio) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                        ) {
                            Image(
                                bitmap = beforeImg,
                                contentDescription = "Original",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                        translationX = panOffset.x
                                        translationY = panOffset.y
                                    }
                            )
                        }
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
                                    .background(glossPalette.chromeBgTop)
                                    .border(1.5.dp, accentLine, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Compare,
                                    contentDescription = "Slide to compare",
                                    tint = MaterialTheme.colorScheme.onSurface,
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
                                    .background(glossPalette.chromeBgTop.copy(alpha = 0.90f))
                                    .border(0.6.dp, glossPalette.rimTop.copy(alpha = 0.6f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Raw Original",
                                    color = MaterialTheme.colorScheme.onSurface,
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
                        userScrollEnabled = zoomScale <= 1.03f && !splitCompareMode && (!processingFilter || isBatchMinimized) && pages.size > 1,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIdx ->
                        val slotPage = pages.getOrNull(pageIdx)
                        val slotPath = slotPage?.processedPath.orEmpty()
                        val slotBmp by produceState<Bitmap?>(
                            initialValue = BitmapPreviewCache.get(slotPath, 0)
                                ?: if (pageIdx == activeIndex) previewBitmap else null,
                            slotPath
                        ) {
                            if (slotPath.isBlank()) return@produceState
                            val cached = BitmapPreviewCache.get(slotPath, 0)
                            if (cached != null) {
                                value = cached
                                return@produceState
                            }
                            value = withContext(Dispatchers.IO) {
                                ScanStorage.decodeSampledBitmap(slotPath, 1600)?.also {
                                    BitmapPreviewCache.putDisplayBitmap(slotPath, 0, it)
                                }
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
                                val pageImg = remember(bmpToDraw) { bmpToDraw.asImageBitmap() }
                                Image(
                                    bitmap = pageImg,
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
                    visible = processingFilter && !hasActiveBatchOverlay,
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
                visible = processingFilter && !hasActiveBatchOverlay,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = tween(160)),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = overlayBg,
                    border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.62f)),
                    shadowElevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = glossPalette.accent,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Enhancing scan…",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }

            val topRightOffset by animateDpAsState(
                targetValue = if (isBatchMinimized) 64.dp else 10.dp,
                label = "studioTopRightOffset"
            )

            // Floating Auto-Reset 100% Zoom Pill (visible in both Preview and Split Compare whenever zoomed or panned)
            androidx.compose.animation.AnimatedVisibility(
                visible = isZoomedOutOfDefault && !processingFilter && shreddingPage == null,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.88f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = overlayBg,
                    border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.72f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("studio_zoom_reset_button")
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomOut,
                            contentDescription = "Reset zoom to 100%",
                            tint = glossPalette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${(zoomScale * 100f).roundToInt()}% · 100%",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            // Live ONNX AI Brain status pill (hidden when running the untouched inbuilt engine)
            val onnxStatus by OnnxAiBrainEngine.lastRunStatus.collectAsState()
            androidx.compose.animation.AnimatedVisibility(
                visible = onnxStatus.phase != OnnxAiBrainEngine.RunPhase.IDLE_BUILTIN &&
                    suggestedProfile == null && !processingFilter && !splitCompareMode && shreddingPage == null,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = topRightOffset)
            ) {
                val badgeColor = when (onnxStatus.phase) {
                    OnnxAiBrainEngine.RunPhase.WARMING_UP, OnnxAiBrainEngine.RunPhase.STANDBY -> LumenAmber
                    OnnxAiBrainEngine.RunPhase.PROCESSING -> glossPalette.accent
                    OnnxAiBrainEngine.RunPhase.READY, OnnxAiBrainEngine.RunPhase.COMPLETED -> LumenEmerald
                    OnnxAiBrainEngine.RunPhase.ERROR -> LumenRose
                    OnnxAiBrainEngine.RunPhase.IDLE_BUILTIN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = overlayBg,
                    border = BorderStroke(0.85.dp, badgeColor.copy(alpha = 0.58f)),
                    modifier = Modifier.testTag("studio_onnx_status_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (onnxStatus.isBusy) {
                            CircularProgressIndicator(
                                color = badgeColor,
                                strokeWidth = 1.6.dp,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Text(
                            text = onnxStatus.badgeText,
                            color = badgeColor,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                    .padding(top = topRightOffset, start = 12.dp, end = 68.dp)
            ) {
                if (activeSuggestion != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = overlayBg,
                            border = BorderStroke(1.dp, glossPalette.accent.copy(alpha = 0.65f)),
                            shadowElevation = 8.dp,
                            modifier = Modifier.testTag("smart_profile_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 1.dp, bottom = 1.dp),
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
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clickable { onApplySuggestedProfile(activeSuggestion) }
                                        .padding(vertical = 8.dp)
                                )
                                IconButton(onClick = onDismissSuggestedProfile) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss suggestion",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        if (activeSuggestion.suggestedTags.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeSuggestion.suggestedTags.take(4).forEach { tag ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(overlayBg)
                                            .border(0.8.dp, LumenSky.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = tag,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Top-Right Floating Glossy Red Delete Page Button (48dp touch target, shifts cleanly below minimized batch pill)
            androidx.compose.animation.AnimatedVisibility(
                visible = !processingFilter && !splitCompareMode && shreddingPage == null,
                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.88f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 10.dp, top = topRightOffset)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            confirmDeletePageIndex = activeIndex
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(glossPalette.surfaceBase.copy(alpha = 0.90f))
                            .background(LumenRose.copy(alpha = if (darkTheme) 0.24f else 0.14f))
                            .border(
                                width = 1.15.dp,
                                color = LumenRose.copy(alpha = 0.78f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete page",
                            tint = LumenRose,
                            modifier = Modifier.size(19.dp)
                        )
                    }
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
                                .minimumInteractiveComponentSize()
                                .shadow(elevation = 8.dp, shape = RoundedCornerShape(50), clip = false)
                                .clip(RoundedCornerShape(50))
                                .background(overlayBg)
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        listOf(glossPalette.rimTop, glossPalette.accent.copy(alpha = 0.72f))
                                    ),
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRetakeCurrentPage(activeIndex)
                                }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = "Retake photo",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Retake",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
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

            // Compact High-Contrast Floating Overlay Panel (floats ABOVE preview without shifting it!)
            androidx.compose.animation.AnimatedVisibility(
                visible = activeOverlay != StudioOverlayPanel.NONE,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 22.dp, elevation = 12.dp)
                ) {
                    AnimatedContent(
                        targetState = activeOverlay,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                        label = "studioOverlaySwitch"
                    ) { panel ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when (panel) {
                            StudioOverlayPanel.FILTERS -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Clarity Filter",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = activePage.filter.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = glossPalette.accent
                                        )
                                        if (pages.size > 1) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(glossPalette.accent.copy(alpha = if (darkTheme) 0.22f else 0.14f))
                                                    .border(0.8.dp, glossPalette.accent.copy(alpha = 0.45f), CircleShape)
                                                    .clickable {
                                                        onApplyFilterToAll(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode)
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.DoneAll, contentDescription = null, tint = glossPalette.accent, modifier = Modifier.size(13.dp))
                                                Text("Apply All", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = glossPalette.accent)
                                            }
                                        }
                                    }
                                }

                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 1.dp),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    // 1-Tap AI Smart Auto Filter tile
                                    item(key = "auto_smart_filter") {
                                        val autoBg = glossPalette.accent.copy(alpha = if (darkTheme) 0.22f else 0.12f)
                                        Column(
                                            modifier = Modifier
                                                .width(58.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(autoBg)
                                                .border(1.dp, glossPalette.accent.copy(alpha = 0.62f), RoundedCornerShape(11.dp))
                                                .clickable(enabled = !processingFilter) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onAutoSmartFilter()
                                                }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 48.dp, height = 42.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(glossPalette.accentDeep.copy(alpha = if (darkTheme) 0.28f else 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = "Auto Smart Filter",
                                                    tint = glossPalette.accent,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }
                                            Text(
                                                text = "Auto AI",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                color = glossPalette.accent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    items(FilterMode.entries, key = { it.name }) { mode ->
                                        val selected = activePage.filter == mode
                                        val tileScale by animateFloatAsState(
                                            targetValue = if (selected) 1.03f else 0.98f,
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
                                                .width(66.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(
                                                    if (selected) glossPalette.accent.copy(alpha = if (darkTheme) 0.24f else 0.14f)
                                                    else glossPalette.surfaceVariant.copy(alpha = if (darkTheme) 0.65f else 0.72f)
                                                )
                                                .border(
                                                    width = if (selected) 1.6.dp else 0.8.dp,
                                                    color = if (selected) glossPalette.accent else overlayBorder,
                                                    shape = RoundedCornerShape(11.dp)
                                                )
                                                .clickable {
                                                    onApplyFilter(mode, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode)
                                                }
                                                .padding(3.5.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.5.dp)
                                        ) {
                                            if (thumb != null) {
                                                val thumbImg = remember(mode, thumb) { thumb.asImageBitmap() }
                                                Image(
                                                    bitmap = thumbImg,
                                                    contentDescription = mode.label,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(width = 58.dp, height = 42.dp)
                                                        .clip(RoundedCornerShape(7.dp))
                                                )
                                            }
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                                color = if (selected) glossPalette.accent else MaterialTheme.colorScheme.onSurface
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
                                    CompactOverlaySlider(
                                        label = RealtimeFilterMatrices.sliderLabelFor(activePage.filter),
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
                                            val params = RealtimeFilterMatrices.toNativeParams(
                                                mode = activePage.filter,
                                                intensity = filterIntensity,
                                                fallbackBrightness = brightness,
                                                fallbackContrast = contrast
                                            )
                                            contrast = params.contrast
                                            brightness = params.brightness
                                            sharpness = params.sharpness
                                            onApplyFilter(
                                                activePage.filter,
                                                params.brightness,
                                                params.contrast,
                                                params.sharpness,
                                                flatbedDewarp,
                                                fineStraighten,
                                                dewarpMode
                                            )
                                        }
                                    )
                                }
                            }

                            StudioOverlayPanel.ADJUST -> {
                                //eng Compact tabbed Adjust controls with Dewarp Mode selector (Auto 3D, Pro 1 Roll, Pro 2 Lines, Planar 2D).
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (flatbedDewarp) glossPalette.accent.copy(alpha = if (darkTheme) 0.24f else 0.14f)
                                                else glossPalette.surfaceVariant.copy(alpha = 0.72f)
                                            )
                                            .border(
                                                0.9.dp,
                                                if (flatbedDewarp) glossPalette.accent.copy(alpha = 0.65f) else overlayBorder,
                                                CircleShape
                                            )
                                            .clickable {
                                                val checked = !flatbedDewarp
                                                flatbedDewarp = checked
                                                onApplyFilter(activePage.filter, brightness, contrast, sharpness, checked, fineStraighten, dewarpMode)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tune,
                                            contentDescription = null,
                                            tint = if (flatbedDewarp) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (flatbedDewarp) "Flatbed Dewarp: On" else "Flatbed Dewarp: Off",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (flatbedDewarp) glossPalette.accent else MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val hasEdits = kotlin.math.abs(fineStraighten) > 0.05f ||
                                            kotlin.math.abs(contrast) > 0.5f ||
                                            kotlin.math.abs(brightness) > 0.5f ||
                                            kotlin.math.abs(sharpness - 20f) > 1f
                                        if (hasEdits) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(glossPalette.surfaceVariant.copy(alpha = 0.85f))
                                                    .border(0.8.dp, overlayBorder, CircleShape)
                                                    .clickable {
                                                        fineStraighten = 0f
                                                        contrast = 0f
                                                        brightness = 0f
                                                        sharpness = 20f
                                                        onApplyFilter(activePage.filter, 0f, 0f, 20f, flatbedDewarp, 0f, dewarpMode)
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = "Reset",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                        if (pages.size > 1) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(glossPalette.accent.copy(alpha = if (darkTheme) 0.22f else 0.14f))
                                                    .border(0.8.dp, glossPalette.accent.copy(alpha = 0.48f), CircleShape)
                                                    .clickable {
                                                        onApplyFilterToAll(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode)
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = "Apply All",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = glossPalette.accent
                                                )
                                            }
                                        }
                                    }
                                }

                                if (flatbedDewarp) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        DewarpMode.entries.forEach { mode ->
                                            val isModeActive = dewarpMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(
                                                        if (isModeActive) glossPalette.accent.copy(alpha = if (darkTheme) 0.32f else 0.20f)
                                                        else glossPalette.surfaceVariant.copy(alpha = 0.50f)
                                                    )
                                                    .border(
                                                        0.8.dp,
                                                        if (isModeActive) glossPalette.accent.copy(alpha = 0.85f)
                                                        else overlayBorder.copy(alpha = 0.45f),
                                                        RoundedCornerShape(8.dp)
                                                    )
                                                    .clickable {
                                                        dewarpMode = mode
                                                        onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, mode)
                                                    }
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (mode == DewarpMode.AI_BRAIN) "AI" else mode.shortLabel,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = if (isModeActive) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 10.sp
                                                    ),
                                                    color = if (isModeActive) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    StudioAdjustMetric.entries.forEach { metric ->
                                        val isActive = selectedAdjustMetric == metric
                                        val liveVal = when (metric) {
                                            StudioAdjustMetric.STRAIGHTEN -> if (kotlin.math.abs(fineStraighten) < 0.05f) "Auto" else String.format(java.util.Locale.US, "%+.1f°", fineStraighten)
                                            StudioAdjustMetric.CONTRAST -> "${contrast.roundToInt()}"
                                            StudioAdjustMetric.BRIGHTNESS -> "${brightness.roundToInt()}"
                                            StudioAdjustMetric.SHARPNESS -> "${sharpness.roundToInt()}%"
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isActive) glossPalette.accent.copy(alpha = if (darkTheme) 0.22f else 0.14f)
                                                    else glossPalette.surfaceVariant.copy(alpha = if (darkTheme) 0.60f else 0.68f)
                                                )
                                                .border(
                                                    width = if (isActive) 1.2.dp else 0.7.dp,
                                                    color = if (isActive) glossPalette.accent else overlayBorder,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable { selectedAdjustMetric = metric }
                                                .padding(horizontal = 4.dp, vertical = 5.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = metric.label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.sp,
                                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (isActive) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = liveVal,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                when (selectedAdjustMetric) {
                                    StudioAdjustMetric.STRAIGHTEN -> CompactOverlaySlider(
                                        label = "Straighten",
                                        value = fineStraighten,
                                        valueText = if (kotlin.math.abs(fineStraighten) < 0.05f) "Auto" else String.format(java.util.Locale.US, "%+.1f°", fineStraighten),
                                        range = -3.0f..3.0f,
                                        onValueChange = { fineStraighten = it },
                                        onFinished = {
                                            val snapped = if (kotlin.math.abs(fineStraighten) < 0.08f) 0f else fineStraighten
                                            fineStraighten = snapped
                                            onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, snapped, dewarpMode)
                                        }
                                    )
                                    StudioAdjustMetric.CONTRAST -> CompactOverlaySlider(
                                        label = "Contrast",
                                        value = contrast,
                                        valueText = "${contrast.roundToInt()}",
                                        range = -35f..35f,
                                        onValueChange = { contrast = it },
                                        onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode) }
                                    )
                                    StudioAdjustMetric.BRIGHTNESS -> CompactOverlaySlider(
                                        label = "Brightness",
                                        value = brightness,
                                        valueText = "${brightness.roundToInt()}",
                                        range = -35f..35f,
                                        onValueChange = { brightness = it },
                                        onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode) }
                                    )
                                    StudioAdjustMetric.SHARPNESS -> CompactOverlaySlider(
                                        label = "Sharpness",
                                        value = sharpness,
                                        valueText = "${sharpness.roundToInt()}%",
                                        range = 0f..100f,
                                        onValueChange = { sharpness = it },
                                        onFinished = { onApplyFilter(activePage.filter, brightness, contrast, sharpness, flatbedDewarp, fineStraighten, dewarpMode) }
                                    )
                                }
                            }

                            StudioOverlayPanel.TOOLS -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    pages.forEachIndexed { idx, _ ->
                                        val selected = idx == activeIndex
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) glossPalette.accentDeep else glossPalette.surfaceVariant)
                                                .border(0.75.dp, if (selected) glossPalette.accent else overlayBorder, RoundedCornerShape(10.dp))
                                                .clickable { onSelectPage(idx) }
                                                .padding(horizontal = 11.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "Page ${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onAddPage,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Text(" Add", style = MaterialTheme.typography.labelSmall)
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
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Text(" Left", style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            enabled = activeIndex < pages.lastIndex,
                                            onClick = { onMovePage(activeIndex, activeIndex + 1) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("Right ", style = MaterialTheme.typography.labelSmall)
                                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
                                        }
                                    }

                                    IconButton(
                                        onClick = { confirmDeletePageIndex = activeIndex }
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

        // Ergonomic Thumb-Zone Title & Controls Floating Capsule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 24.dp, elevation = 6.dp)
                .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                    .lumenSharedBounds("doc-title-$documentId", enabled = enableSharedTransition && documentId.isNotEmpty())
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LumenSky.copy(alpha = 0.16f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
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
                }
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo transformation",
                    tint = if (canUndo && !processingFilter) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                enabled = canRedo && !processingFilter,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRedo()
                }
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo transformation",
                    tint = if (canRedo && !processingFilter) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    splitCompareMode = !splitCompareMode
                    if (splitCompareMode) {
                        activeOverlay = StudioOverlayPanel.NONE
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (splitCompareMode) LumenSky.copy(alpha = 0.22f) else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Compare,
                        contentDescription = "Before / After split compare",
                        tint = if (splitCompareMode) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = { onEditCrop(activeIndex) }
            ) {
                Icon(Icons.Default.Crop, contentDescription = "Re-edit crop", tint = LumenSky, modifier = Modifier.size(18.dp))
            }
        }

        // Compact Retention Strip right before Done: Permanent | Short-Term (with expiry) | Important
        DocumentRetentionStrip(
            isImportant = isImportant,
            expiresAt = expiresAt,
            darkTheme = darkTheme,
            onRetentionChange = onRetentionChange,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
        )

        // Floating Glass Capsule Bottom Dock Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 8.dp, top = 2.dp)
                .floatingGlassDock(darkTheme = darkTheme, cornerRadius = 28.dp, elevation = 12.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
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

            Row(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .raisedAccentButton(
                        accentDeep = LumenSkyDeep,
                        accentBright = LumenSky,
                        cornerRadius = 24.dp
                    )
                    .clickable(onClick = onFinishToExportHub)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text("Done", color = Color.White, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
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
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) LumenSky.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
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
    val palette = LocalGlossPalette.current
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.surfaceVariant.copy(alpha = 0.86f))
            .border(0.75.dp, palette.accent.copy(alpha = 0.24f), RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = label, tint = palette.accent, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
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
    val palette = LocalGlossPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(68.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.accent.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = palette.accent,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(44.dp)
        )
    }
}
