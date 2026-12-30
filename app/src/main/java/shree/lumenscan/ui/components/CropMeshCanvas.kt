package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropDin
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.EdgeSide
import shree.lumenscan.model.NormPoint
import shree.lumenscan.model.SegmentCurveMode
import shree.lumenscan.nativebridge.NativeScannerEngine
import shree.lumenscan.ui.theme.GlossPanel
import shree.lumenscan.ui.theme.GlossyStagePill
import shree.lumenscan.ui.theme.GlossyThumbBackButton
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenCyan
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private sealed class ActiveHandle {
    data class Corner(val index: Int) : ActiveHandle()
    data class EdgeNode(val side: EdgeSide, val id: String) : ActiveHandle()
}

// Precision Multi-Point Crop Editor:
// - Bottom thumb-zone controls
// - Directional paper-border Magnetic Snap (when ON)
// - Live Emerald Green edge-alignment highlight & haptic tick in BOTH Magnet ON and Manual (Magnet OFF) modes
@Composable
fun CropMeshCanvas(
    sourceBitmap: Bitmap,
    mesh: EdgeMesh,
    darkTheme: Boolean,
    magnetEnabled: Boolean,
    applying: Boolean,
    scanningEdges: Boolean = false,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    pageIndex: Int = 0,
    totalPages: Int = 1,
    isIdCardPair: Boolean = false,
    cornersReadyForCurveAi: Boolean = false,
    onCornerManuallyAdjusted: () -> Unit = {},
    onSelectPage: (Int) -> Unit = {},
    onSkipAll: () -> Unit = {},
    onDeleteCurrentPage: () -> Unit = {},
    onRetakeCurrentPage: () -> Unit = {},
    onBack: () -> Unit = {},
    onMagnetToggle: (Boolean) -> Unit,
    onMeshChange: (EdgeMesh) -> Unit,
    onRecordCheckpoint: (String) -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onAutoDetect: () -> Unit,
    onAutoDetectCurvesOnly: () -> Unit = onAutoDetect,
    onAiRedetectCorners: () -> Unit = onAutoDetect,
    onRotateLeft: () -> Unit = {},
    onRotateRight: () -> Unit,
    onApply: () -> Unit
) {
    var addPointMode by remember { mutableStateOf(false) }
    var isFullFrame by remember(pageIndex) { mutableStateOf(false) }
    var selectedNode by remember(pageIndex) { mutableStateOf<Pair<EdgeSide, String>?>(null) }
    var selectedSegment by remember(pageIndex) { mutableStateOf<Pair<EdgeSide, Int>?>(null) }
    var activeHandle by remember { mutableStateOf<ActiveHandle?>(null) }
    var loupeNorm by remember { mutableStateOf<Offset?>(null) }
    var pointerScreenPos by remember { mutableStateOf<Offset?>(null) }
    var edgeAlignedNow by remember { mutableStateOf(false) }
    var lastLockedMagnetPos by remember { mutableStateOf<Offset?>(null) }
    var lastSnapTickTime by remember { mutableLongStateOf(0L) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomScale by remember(pageIndex, sourceBitmap) { mutableFloatStateOf(1f) }
    var panOffset by remember(pageIndex, sourceBitmap) { mutableStateOf(Offset.Zero) }
    var justCompletedAiScan by remember { mutableStateOf(false) }
    var wasScanning by remember { mutableStateOf(false) }
    var steppingPoint by remember { mutableStateOf(false) }
    var confirmDeleteBatchPage by remember { mutableStateOf(false) }
    var shreddingActive by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Tracks which corners (0..3) are verified aligned on a true paper edge so they stay glowing green
    var alignedCorners by remember(sourceBitmap) { mutableStateOf<Set<Int>>(emptySet()) }

    // Keep latest state references inside pointerInput without interrupting active drag gestures
    val currentMesh by rememberUpdatedState(mesh)
    val currentOnMeshChange by rememberUpdatedState(onMeshChange)
    val currentOnRecordCheckpoint by rememberUpdatedState(onRecordCheckpoint)
    val currentAddMode by rememberUpdatedState(addPointMode)
    val currentMagnetEnabled by rememberUpdatedState(magnetEnabled)
    val currentOnCornerAdjusted by rememberUpdatedState(onCornerManuallyAdjusted)
    val currentPageIndex by rememberUpdatedState(pageIndex)
    val currentTotalPages by rememberUpdatedState(totalPages)
    val currentOnSelectPage by rememberUpdatedState(onSelectPage)
    val currentIsBusy by rememberUpdatedState(scanningEdges || applying)
    val currentZoomScale by rememberUpdatedState(zoomScale)
    val currentPanOffset by rememberUpdatedState(panOffset)
    val currentCanvasSize by rememberUpdatedState(canvasSize)

    val imageBitmap = remember(sourceBitmap) {
        if (!sourceBitmap.isRecycled) sourceBitmap.asImageBitmap() else null
    }
    var snapField by remember(sourceBitmap) { mutableStateOf<shree.lumenscan.nativebridge.EdgeSnapField?>(null) }
    LaunchedEffect(sourceBitmap) {
        snapField = withContext(Dispatchers.Default) {
            runCatching { NativeScannerEngine.buildEdgeSnapField(sourceBitmap) }.getOrNull()
        }
    }
    val currentSnapField by rememberUpdatedState(snapField)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val glossPalette = LocalGlossPalette.current

    val animatedBorderColor by animateColorAsState(
        targetValue = if (edgeAlignedNow || justCompletedAiScan || alignedCorners.size == 4) LumenEmerald else glossPalette.accent,
        animationSpec = tween(durationMillis = 180),
        label = "cropBorderAccent"
    )

    // Brief emerald lock confirmation + haptic tick right as the AI scan sweep finishes
    LaunchedEffect(scanningEdges) {
        if (scanningEdges) {
            wasScanning = true
            justCompletedAiScan = false
        } else if (wasScanning) {
            wasScanning = false
            justCompletedAiScan = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            kotlinx.coroutines.delay(1450L)
            justCompletedAiScan = false
        }
    }

    val isBusyScanning = scanningEdges || applying
    val laserProgress = if (isBusyScanning) {
        val scanTransition = rememberInfiniteTransition(label = "aiLaserSweep")
        val animVal by scanTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "laserBeamY"
        )
        animVal
    } else {
        0f
    }

    // Inset photo preview with a ~6.5% dark outer workspace margin so torn/cut corners can be dragged outside [0..1]
    val baseImageRect = remember(canvasSize, sourceBitmap.width, sourceBitmap.height) {
        if (canvasSize.width == 0 || canvasSize.height == 0) {
            Rect.Zero
        } else {
            val padX = canvasSize.width * 0.065f
            val padY = canvasSize.height * 0.065f
            val availW = max(1f, canvasSize.width - padX * 2f)
            val availH = max(1f, canvasSize.height - padY * 2f)
            val scale = min(
                availW / sourceBitmap.width,
                availH / sourceBitmap.height
            )
            val drawW = sourceBitmap.width * scale
            val drawH = sourceBitmap.height * scale
            val left = (canvasSize.width - drawW) * 0.5f
            val top = (canvasSize.height - drawH) * 0.5f
            Rect(left, top, left + drawW, top + drawH)
        }
    }

    fun clampCropPan(offset: Offset, scale: Float, size: IntSize): Offset {
        if (scale <= 1.01f || size.width <= 0 || size.height <= 0) return Offset.Zero
        val maxX = size.width * (scale - 1f) * 0.55f + size.width * 0.12f
        val maxY = size.height * (scale - 1f) * 0.55f + size.height * 0.12f
        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    val imageRect = remember(baseImageRect, zoomScale, panOffset, canvasSize) {
        if (baseImageRect == Rect.Zero) {
            Rect.Zero
        } else {
            val cx = canvasSize.width * 0.5f
            val cy = canvasSize.height * 0.5f
            val left = (baseImageRect.left - cx) * zoomScale + cx + panOffset.x
            val top = (baseImageRect.top - cy) * zoomScale + cy + panOffset.y
            val drawW = baseImageRect.width * zoomScale
            val drawH = baseImageRect.height * zoomScale
            Rect(left, top, left + drawW, top + drawH)
        }
    }
    val currentImageRect by rememberUpdatedState(imageRect)
    val isCropZoomedOutOfDefault = zoomScale > 1.02f ||
        kotlin.math.abs(panOffset.x) > 4f ||
        kotlin.math.abs(panOffset.y) > 4f

    // Allow extending corners/points slightly outside the photo frame (-0.12..1.12) to reconstruct torn or cut corners
    fun toNorm(pos: Offset): Offset {
        val r = currentImageRect
        if (r.width <= 1f || r.height <= 1f) return Offset(0.5f, 0.5f)
        val nx = ((pos.x - r.left) / r.width).coerceIn(-0.12f, 1.12f)
        val ny = ((pos.y - r.top) / r.height).coerceIn(-0.12f, 1.12f)
        return Offset(nx, ny)
    }

    fun toScreen(pt: NormPoint): Offset {
        val r = currentImageRect
        return Offset(r.left + pt.x * r.width, r.top + pt.y * r.height)
    }

    fun handleTypeFor(handle: ActiveHandle): Int = when (handle) {
        is ActiveHandle.Corner -> handle.index
        is ActiveHandle.EdgeNode -> when (handle.side) {
            EdgeSide.TOP -> 4
            EdgeSide.RIGHT -> 5
            EdgeSide.BOTTOM -> 6
            EdgeSide.LEFT -> 7
        }
    }

    // Proportionally translates edge curve points when an adjacent primary corner is dragged,
    // preserving asymmetric straight+curved shapes instead of snapping knots back to midpoints.
    fun updateCornerKeepingMidpointsClean(m: EdgeMesh, cornerIdx: Int, newPos: Offset): EdgeMesh {
        val oldCorner = m.corners[cornerIdx]
        val dx = newPos.x - oldCorner.x
        val dy = newPos.y - oldCorner.y
        val nextCorners = m.corners.toMutableList()
        nextCorners[cornerIdx] = oldCorner.copy(x = newPos.x, y = newPos.y)
        var res = m.copy(corners = nextCorners)

        fun deformSide(side: EdgeSide, aOld: NormPoint, bOld: NormPoint, movedIsStart: Boolean) {
            val pts = res.pointsForSide(side)
            if (pts.isEmpty()) return
            val edgeVx = bOld.x - aOld.x
            val edgeVy = bOld.y - aOld.y
            val lenSq = max(1e-5f, edgeVx * edgeVx + edgeVy * edgeVy)
            val updated = pts.map { p ->
                val t = (((p.x - aOld.x) * edgeVx + (p.y - aOld.y) * edgeVy) / lenSq).coerceIn(0.02f, 0.98f)
                val weight = if (movedIsStart) (1f - t) else t
                p.copy(
                    x = (p.x + dx * weight).coerceIn(-0.12f, 1.12f),
                    y = (p.y + dy * weight).coerceIn(-0.12f, 1.12f)
                )
            }
            res = res.updateSide(side, updated)
        }
        when (cornerIdx) {
            0 -> {
                deformSide(EdgeSide.TOP, oldCorner, m.corners[1], movedIsStart = true)
                deformSide(EdgeSide.LEFT, m.corners[3], oldCorner, movedIsStart = false)
            }
            1 -> {
                deformSide(EdgeSide.TOP, m.corners[0], oldCorner, movedIsStart = false)
                deformSide(EdgeSide.RIGHT, oldCorner, m.corners[2], movedIsStart = true)
            }
            2 -> {
                deformSide(EdgeSide.RIGHT, m.corners[1], oldCorner, movedIsStart = false)
                deformSide(EdgeSide.BOTTOM, oldCorner, m.corners[3], movedIsStart = true)
            }
            3 -> {
                deformSide(EdgeSide.BOTTOM, m.corners[2], oldCorner, movedIsStart = false)
                deformSide(EdgeSide.LEFT, oldCorner, m.corners[0], movedIsStart = true)
            }
        }
        return res
    }

    // Inserts a new curve control point on the nearest edge side sorted along that edge
    fun insertPointOnNearestEdge(norm: Offset) {
        val m = currentMesh
        currentOnRecordCheckpoint("Add Crop Point")
        val sides = EdgeSide.entries
        var bestSide = EdgeSide.TOP
        var bestDist = Float.MAX_VALUE
        for (side in sides) {
            val curve = sampleEdgeCurve(m, side, 36)
            for (p in curve) {
                val d = hypot(p.x - norm.x, p.y - norm.y)
                if (d < bestDist) {
                    bestDist = d
                    bestSide = side
                }
            }
        }
        val (startIdx, endIdx) = when (bestSide) {
            EdgeSide.TOP -> 0 to 1
            EdgeSide.RIGHT -> 1 to 2
            EdgeSide.BOTTOM -> 2 to 3
            EdgeSide.LEFT -> 3 to 0
        }
        val start = m.corners[startIdx]
        val end = m.corners[endIdx]
        val vx = end.x - start.x
        val vy = end.y - start.y
        val lenSq = max(1e-5f, vx * vx + vy * vy)
        fun projT(p: NormPoint) = ((p.x - start.x) * vx + (p.y - start.y) * vy) / lenSq

        val newPt = NormPoint(x = norm.x, y = norm.y)
        val updated = (m.pointsForSide(bestSide) + newPt).sortedBy { projT(it) }
        currentOnMeshChange(m.updateSide(bestSide, updated))
        selectedNode = bestSide to newPt.id
        addPointMode = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Interactive Crop Canvas taking maximum vertical screen height above bottom thumb controls
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF05070C))
        ) {
            // Smooth silky page-glide animation synced to sourceBitmap arrival (zero shutter jump-back!)
            var liveSwipeOffsetX by remember { mutableFloatStateOf(0f) }
            var lastRenderedPageIdx by remember { mutableIntStateOf(pageIndex) }
            var pendingSlideDir by remember { mutableIntStateOf(0) }
            val pageSlideAnim = remember { Animatable(0f) }
            LaunchedEffect(pageIndex) {
                if (pageIndex != lastRenderedPageIdx) {
                    pendingSlideDir = if (pageIndex > lastRenderedPageIdx) 1 else -1
                    lastRenderedPageIdx = pageIndex
                }
            }
            LaunchedEffect(sourceBitmap) {
                if (pendingSlideDir != 0) {
                    val dir = pendingSlideDir
                    pendingSlideDir = 0
                    liveSwipeOffsetX = 0f
                    pageSlideAnim.snapTo(dir * 165f)
                    pageSlideAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                    )
                }
            }

            val reusablePolyPath = remember { Path() }
            val reusableSegPath = remember { Path() }
            val reusableOutFrameDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
            val thirdsFractions = remember { floatArrayOf(1f / 3f, 2f / 3f) }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val tx = liveSwipeOffsetX + pageSlideAnim.value
                        translationX = tx
                        val frac = (kotlin.math.abs(tx) / 820f).coerceIn(0f, 0.05f)
                        scaleX = 1f - frac
                        scaleY = 1f - frac
                        alpha = if (shreddingActive) 0f else (1f - frac * 2.6f).coerceIn(0.82f, 1f)
                    }
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(sourceBitmap) {
                        // Two-finger pinch-to-zoom around centroid for pinpoint corner/edge placement
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var wasPinching = false
                            do {
                                val event = awaitPointerEvent()
                                val activeCount = event.changes.count { it.pressed }
                                if (activeCount >= 2) {
                                    wasPinching = true
                                    activeHandle = null
                                    loupeNorm = null
                                    pointerScreenPos = null
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val cSize = currentCanvasSize
                                    if ((zoomChange != 1f || panChange != Offset.Zero) && cSize.width > 0 && cSize.height > 0) {
                                        val prevZoom = currentZoomScale
                                        val nextZoom = (prevZoom * zoomChange).coerceIn(1f, 5f)
                                        val ratio = if (prevZoom > 0.001f) nextZoom / prevZoom else 1f
                                        val center = Offset(cSize.width * 0.5f, cSize.height * 0.5f)
                                        val nextPan = (currentPanOffset + center - centroid) * ratio + centroid - center + panChange
                                        zoomScale = nextZoom
                                        panOffset = if (nextZoom <= 1.01f) Offset.Zero else clampCropPan(nextPan, nextZoom, cSize)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            if (wasPinching && currentZoomScale < 1.03f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                        }
                    }
                    .pointerInput(sourceBitmap) {
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                val cSize = currentCanvasSize
                                if (cSize.width <= 0 || cSize.height <= 0) return@detectTapGestures
                                if (currentZoomScale > 1.08f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    val targetZoom = 2.6f
                                    val center = Offset(cSize.width * 0.5f, cSize.height * 0.5f)
                                    val nextPan = (center - tapOffset) * (targetZoom - 1f)
                                    zoomScale = targetZoom
                                    panOffset = clampCropPan(nextPan, targetZoom, cSize)
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onTap = { tapOffset ->
                                val norm = toNorm(tapOffset)
                                if (currentAddMode) {
                                    selectedSegment = null
                                    insertPointOnNearestEdge(norm)
                                    return@detectTapGestures
                                }
                                val m = currentMesh
                                // 1. Check tap on an interior edge point handle
                                var foundNode: Pair<EdgeSide, String>? = null
                                for (side in EdgeSide.entries) {
                                    for (pt in m.pointsForSide(side)) {
                                        val sp = toScreen(pt)
                                        if (hypot(sp.x - tapOffset.x, sp.y - tapOffset.y) < 44f) {
                                            foundNode = side to pt.id
                                            break
                                        }
                                    }
                                    if (foundNode != null) break
                                }
                                if (foundNode != null) {
                                    selectedNode = foundNode
                                    selectedSegment = null
                                    return@detectTapGestures
                                }
                                // Ignore taps directly on primary corners so corner drags feel clean
                                val hitCorner = m.corners.any { c ->
                                    val sp = toScreen(c)
                                    hypot(sp.x - tapOffset.x, sp.y - tapOffset.y) < 44f
                                }
                                if (hitCorner) {
                                    selectedNode = null
                                    selectedSegment = null
                                    return@detectTapGestures
                                }
                                // 2. Check tap on any edge segment line -> open contextual Straight / Curve / Split / Snap bar!
                                var bestSeg: Pair<EdgeSide, Int>? = null
                                var bestSegDist = 40f
                                for (side in EdgeSide.entries) {
                                    val segCount = m.segmentCountForSide(side)
                                    for (segIdx in 0 until segCount) {
                                        val segPts = sampleSingleSegmentCurve(m, side, segIdx, 14)
                                        for (spNorm in segPts) {
                                            val sp = toScreen(NormPoint(x = spNorm.x, y = spNorm.y))
                                            val d = hypot(sp.x - tapOffset.x, sp.y - tapOffset.y)
                                            if (d < bestSegDist) {
                                                bestSegDist = d
                                                bestSeg = side to segIdx
                                            }
                                        }
                                    }
                                }
                                selectedNode = null
                                selectedSegment = bestSeg
                                if (bestSeg != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    }
                    .pointerInput(sourceBitmap) {
                        var swipeAccumX = 0f
                        var swipeAccumY = 0f
                        detectDragGestures(
                            onDragStart = { start ->
                                swipeAccumX = 0f
                                swipeAccumY = 0f
                                val m = currentMesh
                                var bestHandle: ActiveHandle? = null
                                var bestDist = 80f
                                m.corners.forEachIndexed { idx, pt ->
                                    val sp = toScreen(pt)
                                    val d = hypot(sp.x - start.x, sp.y - start.y)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestHandle = ActiveHandle.Corner(idx)
                                    }
                                }
                                for (side in EdgeSide.entries) {
                                    for (pt in m.pointsForSide(side)) {
                                        val sp = toScreen(pt)
                                        val d = hypot(sp.x - start.x, sp.y - start.y)
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestHandle = ActiveHandle.EdgeNode(side, pt.id)
                                        }
                                    }
                                }
                                activeHandle = bestHandle
                                if (bestHandle != null) {
                                    selectedSegment = null
                                }
                                if (bestHandle is ActiveHandle.EdgeNode) {
                                    val node = bestHandle as ActiveHandle.EdgeNode
                                    selectedNode = node.side to node.id
                                } else if (bestHandle is ActiveHandle.Corner) {
                                    selectedNode = null
                                    currentOnCornerAdjusted()
                                }
                                if (bestHandle != null) {
                                    currentOnRecordCheckpoint("Adjust Crop")
                                    val norm = toNorm(start)
                                    loupeNorm = norm
                                    pointerScreenPos = start
                                    edgeAlignedNow = false
                                    lastLockedMagnetPos = null
                                }
                            },
                            onDragEnd = {
                                var flipped = false
                                if (activeHandle == null && !currentIsBusy && currentTotalPages > 1 && currentZoomScale <= 1.02f) {
                                    if (kotlin.math.abs(swipeAccumX) > 90f &&
                                        kotlin.math.abs(swipeAccumX) > kotlin.math.abs(swipeAccumY) * 1.3f
                                    ) {
                                        if (swipeAccumX < 0f && currentPageIndex < currentTotalPages - 1) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            flipped = true
                                            currentOnSelectPage(currentPageIndex + 1)
                                        } else if (swipeAccumX > 0f && currentPageIndex > 0) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            flipped = true
                                            currentOnSelectPage(currentPageIndex - 1)
                                        }
                                    }
                                }
                                val leftoverDrag = liveSwipeOffsetX
                                swipeAccumX = 0f
                                swipeAccumY = 0f
                                liveSwipeOffsetX = 0f
                                if (!flipped && kotlin.math.abs(leftoverDrag) > 2f) {
                                    scope.launch {
                                        pageSlideAnim.snapTo(leftoverDrag)
                                        pageSlideAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                                        )
                                    }
                                }
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                                lastLockedMagnetPos = null
                            },
                            onDragCancel = {
                                val leftoverDrag = liveSwipeOffsetX
                                swipeAccumX = 0f
                                swipeAccumY = 0f
                                liveSwipeOffsetX = 0f
                                if (kotlin.math.abs(leftoverDrag) > 2f) {
                                    scope.launch {
                                        pageSlideAnim.snapTo(leftoverDrag)
                                        pageSlideAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                                        )
                                    }
                                }
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                                lastLockedMagnetPos = null
                            },
                            onDrag = { change, dragAmount ->
                                val handle = activeHandle
                                if (handle == null) {
                                    if (currentZoomScale > 1.02f) {
                                        change.consume()
                                        panOffset = clampCropPan(currentPanOffset + dragAmount, currentZoomScale, currentCanvasSize)
                                        return@detectDragGestures
                                    }
                                    // Non-handle drag in multi-page batch crop -> live finger-following Card Slide!
                                    if (currentTotalPages > 1 && !currentIsBusy) {
                                        swipeAccumX += dragAmount.x
                                        swipeAccumY += dragAmount.y
                                        if (kotlin.math.abs(swipeAccumX) > kotlin.math.abs(swipeAccumY) * 1.1f) {
                                            val canGoPrev = currentPageIndex > 0
                                            val canGoNext = currentPageIndex < currentTotalPages - 1
                                            val damp = when {
                                                swipeAccumX > 0f && !canGoPrev -> 0.16f
                                                swipeAccumX < 0f && !canGoNext -> 0.16f
                                                else -> 0.55f
                                            }
                                            liveSwipeOffsetX = (swipeAccumX * damp).coerceIn(-180f, 180f)
                                        }
                                    }
                                    return@detectDragGestures
                                }
                                change.consume()
                                val pos = change.position
                                val rawNorm = toNorm(pos)
                                val m = currentMesh

                                // Compute REAL local tilted edge direction (edgeDirX, edgeDirY) for orientation-aware C++ magnet!
                                var edgeDirX = 0f
                                var edgeDirY = 0f
                                if (handle is ActiveHandle.EdgeNode && m.corners.size == 4) {
                                    val sidePts = m.pointsForSide(handle.side)
                                    val idx = sidePts.indexOfFirst { it.id == handle.id }
                                    val (startC, endC) = when (handle.side) {
                                        EdgeSide.TOP -> m.corners[0] to m.corners[1]
                                        EdgeSide.RIGHT -> m.corners[1] to m.corners[2]
                                        EdgeSide.BOTTOM -> m.corners[2] to m.corners[3]
                                        EdgeSide.LEFT -> m.corners[3] to m.corners[0]
                                    }
                                    val prevPt = if (idx <= 0) startC else sidePts[idx - 1]
                                    val nextPt = if (idx < 0 || idx == sidePts.lastIndex) endC else sidePts[idx + 1]
                                    edgeDirX = nextPt.x - prevPt.x
                                    edgeDirY = nextPt.y - prevPt.y
                                }

                                // Query gentle orientation-aware paper-contrast Magnet Engine:
                                // Magnet ON uses tight 2.6% radius (never jumps aggressively); Magnet OFF applies 0% coordinate pull.
                                val isOutsidePhoto = rawNorm.x < 0.008f || rawNorm.x > 0.992f ||
                                    rawNorm.y < 0.008f || rawNorm.y > 0.992f
                                val snap = if (isOutsidePhoto) {
                                    shree.lumenscan.nativebridge.MagnetSnapResult(rawNorm.x, rawNorm.y, 0f, 0f)
                                } else {
                                    NativeScannerEngine.snapPointFromField(
                                        field = currentSnapField,
                                        bitmap = sourceBitmap,
                                        normX = rawNorm.x,
                                        normY = rawNorm.y,
                                        handleType = handleTypeFor(handle),
                                        radiusNorm = if (currentMagnetEnabled) 0.026f else 0.014f,
                                        edgeDirX = edgeDirX,
                                        edgeDirY = edgeDirY
                                    )
                                }

                                val isLockedOnEdge: Boolean
                                val rawTargetNorm: Offset
                                if (currentMagnetEnabled && !isOutsidePhoto) {
                                    val prevLocked = lastLockedMagnetPos
                                    if (snap.snapped) {
                                        isLockedOnEdge = true
                                        val candidate = Offset(snap.x, snap.y)
                                        // Smooth hysteresis damping avoids micro-jitter when locked along an edge
                                        rawTargetNorm = if (prevLocked != null &&
                                            hypot(candidate.x - prevLocked.x, candidate.y - prevLocked.y) < 0.010f
                                        ) {
                                            Offset(
                                                x = (prevLocked.x * 0.45f + candidate.x * 0.55f).coerceIn(-0.12f, 1.12f),
                                                y = (prevLocked.y * 0.45f + candidate.y * 0.55f).coerceIn(-0.12f, 1.12f)
                                            )
                                        } else {
                                            candidate
                                        }
                                        lastLockedMagnetPos = rawTargetNorm
                                    } else if (prevLocked != null &&
                                        hypot(rawNorm.x - prevLocked.x, rawNorm.y - prevLocked.y) < 0.011f
                                    ) {
                                        // Gentle sticky hold inside tight release threshold prevents snap <-> unsnap flicker
                                        isLockedOnEdge = true
                                        rawTargetNorm = prevLocked
                                    } else {
                                        isLockedOnEdge = false
                                        rawTargetNorm = rawNorm
                                        lastLockedMagnetPos = null
                                    }
                                } else {
                                    // Manual Mode (Magnet OFF) or Out-of-Frame Torn Corner: 0% magnetic pull!
                                    rawTargetNorm = rawNorm
                                    isLockedOnEdge = !isOutsidePhoto && snap.alignedOnEdge
                                    lastLockedMagnetPos = null
                                }

                                // Stabilize locked magnetic positions to eliminate micro-jitter and keep edge knots smooth
                                val finalNorm: Offset = if (currentMagnetEnabled && isLockedOnEdge && handle is ActiveHandle.EdgeNode) {
                                    val sidePts = m.pointsForSide(handle.side)
                                    val idx = sidePts.indexOfFirst { it.id == handle.id }
                                    if (idx >= 0 && m.corners.size == 4) {
                                        val (startC, endC) = when (handle.side) {
                                            EdgeSide.TOP -> m.corners[0] to m.corners[1]
                                            EdgeSide.RIGHT -> m.corners[1] to m.corners[2]
                                            EdgeSide.BOTTOM -> m.corners[2] to m.corners[3]
                                            EdgeSide.LEFT -> m.corners[3] to m.corners[0]
                                        }
                                        val prevPt = if (idx == 0) startC else sidePts[idx - 1]
                                        val nextPt = if (idx == sidePts.lastIndex) endC else sidePts[idx + 1]
                                        val dx = nextPt.x - prevPt.x
                                        val dy = nextPt.y - prevPt.y
                                        val segLen = hypot(dx, dy).coerceAtLeast(1e-4f)
                                        val nx = -dy / segLen
                                        val ny = dx / segLen
                                        val userT = (((rawNorm.x - prevPt.x) * dx + (rawNorm.y - prevPt.y) * dy) / (segLen * segLen))
                                            .coerceIn(0.12f, 0.88f)
                                        val baseX = prevPt.x + dx * userT
                                        val baseY = prevPt.y + dy * userT
                                        val perpDist = (rawTargetNorm.x - baseX) * nx + (rawTargetNorm.y - baseY) * ny
                                        val projX = (baseX + nx * perpDist).coerceIn(-0.12f, 1.12f)
                                        val projY = (baseY + ny * perpDist).coerceIn(-0.12f, 1.12f)
                                        Offset(
                                            x = (projX * 0.72f + rawTargetNorm.x * 0.28f).coerceIn(-0.12f, 1.12f),
                                            y = (projY * 0.72f + rawTargetNorm.y * 0.28f).coerceIn(-0.12f, 1.12f)
                                        )
                                    } else rawTargetNorm
                                } else {
                                    rawTargetNorm
                                }

                                if (isLockedOnEdge) {
                                    val now = System.currentTimeMillis()
                                    if (!edgeAlignedNow && now - lastSnapTickTime > 220L) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        lastSnapTickTime = now
                                    }
                                }
                                edgeAlignedNow = isLockedOnEdge

                                if (handle is ActiveHandle.Corner) {
                                    alignedCorners = if (isLockedOnEdge) {
                                        alignedCorners + handle.index
                                    } else {
                                        alignedCorners - handle.index
                                    }
                                }

                                loupeNorm = finalNorm
                                pointerScreenPos = pos
                                isFullFrame = false

                                when (handle) {
                                    is ActiveHandle.Corner -> {
                                        currentOnMeshChange(
                                            updateCornerKeepingMidpointsClean(m, handle.index, finalNorm)
                                        )
                                    }
                                    is ActiveHandle.EdgeNode -> {
                                        val updated = m.pointsForSide(handle.side).map { p ->
                                            if (p.id == handle.id) p.copy(x = finalNorm.x, y = finalNorm.y) else p
                                        }
                                        currentOnMeshChange(m.updateSide(handle.side, updated))
                                    }
                                }
                            }
                        )
                    }
            ) {
                if (imageRect.width <= 0f || imageBitmap == null || sourceBitmap.isRecycled) return@Canvas
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(imageRect.left.roundToInt(), imageRect.top.roundToInt()),
                    dstSize = IntSize(imageRect.width.roundToInt(), imageRect.height.roundToInt())
                )

                val polyPath = reusablePolyPath
                polyPath.reset()
                var started = false
                for (side in EdgeSide.entries) {
                    val pts = sampleEdgeCurve(mesh, side, 36)
                    pts.forEachIndexed { idx, pt ->
                        val sp = toScreen(NormPoint(x = pt.x, y = pt.y))
                        if (!started) {
                            polyPath.moveTo(sp.x, sp.y)
                            started = true
                        } else if (idx > 0) {
                            polyPath.lineTo(sp.x, sp.y)
                        }
                    }
                }
                polyPath.close()

                // Soft outside-crop dimming over the photo frame
                val outsideAlpha = if (applying) 0.74f else 0.34f
                clipPath(polyPath, clipOp = ClipOp.Difference) {
                    drawRect(
                        color = Color(0xFF04070D).copy(alpha = outsideAlpha),
                        topLeft = Offset(imageRect.left, imageRect.top),
                        size = Size(imageRect.width, imageRect.height)
                    )
                }

                // Subtle dashed photo boundary when any corner extends outside frame (torn-corner smart paper fill)
                val hasOutOfFrameCorner = mesh.corners.any { it.x < 0f || it.x > 1f || it.y < 0f || it.y > 1f } ||
                    EdgeSide.entries.any { s -> mesh.pointsForSide(s).any { it.x < 0f || it.x > 1f || it.y < 0f || it.y > 1f } }
                if (hasOutOfFrameCorner) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.36f),
                        topLeft = Offset(imageRect.left, imageRect.top),
                        size = Size(imageRect.width, imageRect.height),
                        style = Stroke(
                            width = 2f,
                            pathEffect = reusableOutFrameDashEffect
                        )
                    )
                }

                drawPath(
                    path = polyPath,
                    color = animatedBorderColor.copy(alpha = if (applying) 0.22f else 0.11f)
                )
                // Bilinear perspective alignment grid (3x3) helps level skewed text rows inside the quad.
                if (mesh.corners.size == 4 && !applying) {
                    val tl = toScreen(mesh.corners[0])
                    val tr = toScreen(mesh.corners[1])
                    val br = toScreen(mesh.corners[2])
                    val bl = toScreen(mesh.corners[3])
                    val gridColor = Color.White.copy(alpha = if (activeHandle != null) 0.42f else 0.20f)
                    for (t in thirdsFractions) {
                        val topPt = Offset(tl.x + (tr.x - tl.x) * t, tl.y + (tr.y - tl.y) * t)
                        val botPt = Offset(bl.x + (br.x - bl.x) * t, bl.y + (br.y - bl.y) * t)
                        drawLine(color = gridColor, start = topPt, end = botPt, strokeWidth = 1.2f)

                        val leftPt = Offset(tl.x + (bl.x - tl.x) * t, tl.y + (bl.y - tl.y) * t)
                        val rightPt = Offset(tr.x + (br.x - tr.x) * t, tr.y + (br.y - tr.y) * t)
                        drawLine(color = gridColor, start = leftPt, end = rightPt, strokeWidth = 1.2f)
                    }
                }
                drawPath(
                    path = polyPath,
                    color = animatedBorderColor,
                    style = Stroke(width = if (applying) 5.5f else 4.2f)
                )

                // Highlight tapped/selected edge segment so user clearly sees which segment is being controlled
                selectedSegment?.let { (selSide, selSegIdx) ->
                    val segPts = sampleSingleSegmentCurve(mesh, selSide, selSegIdx, 20)
                    if (segPts.size >= 2) {
                        val segPath = reusableSegPath
                        segPath.reset()
                        segPts.forEachIndexed { i, pt ->
                            val sp = toScreen(NormPoint(x = pt.x, y = pt.y))
                            if (i == 0) segPath.moveTo(sp.x, sp.y) else segPath.lineTo(sp.x, sp.y)
                        }
                        drawPath(
                            path = segPath,
                            color = Color(0xFFF59E0B).copy(alpha = 0.35f),
                            style = Stroke(width = 14f)
                        )
                        drawPath(
                            path = segPath,
                            color = Color(0xFFF59E0B),
                            style = Stroke(width = 5.5f)
                        )
                        val midSp = toScreen(NormPoint(x = segPts[segPts.size / 2].x, y = segPts[segPts.size / 2].y))
                        drawCircle(color = Color(0xFFF59E0B), radius = 9f, center = midSp)
                        drawCircle(color = Color.White, radius = 9f, center = midSp, style = Stroke(width = 2.5f))
                    }
                }

                // Custom edge curve handles
                for (side in EdgeSide.entries) {
                    for (pt in mesh.pointsForSide(side)) {
                        val sp = toScreen(pt)
                        val isSelected = selectedNode?.first == side && selectedNode?.second == pt.id
                        val isDraggingThis = activeHandle is ActiveHandle.EdgeNode &&
                            (activeHandle as ActiveHandle.EdgeNode).id == pt.id
                        val nodeColor = when {
                            isDraggingThis && edgeAlignedNow -> LumenEmerald
                            isSelected -> LumenRose
                            else -> LumenCyan
                        }
                        if (isDraggingThis && edgeAlignedNow) {
                            drawCircle(color = LumenEmerald.copy(alpha = 0.28f), radius = 26f, center = sp)
                        }
                        drawCircle(color = nodeColor, radius = if (isSelected || isDraggingThis) 16f else 13f, center = sp)
                        drawCircle(
                            color = Color.White,
                            radius = if (isSelected || isDraggingThis) 16f else 13f,
                            center = sp,
                            style = Stroke(width = 3f)
                        )
                    }
                }

                // 4 Primary Corners (glow Emerald Green when snapped or manually aligned onto paper corners!)
                mesh.corners.forEachIndexed { idx, pt ->
                    val sp = toScreen(pt)
                    val isDraggingCorner = activeHandle is ActiveHandle.Corner &&
                        (activeHandle as ActiveHandle.Corner).index == idx
                    val isGreen = (isDraggingCorner && edgeAlignedNow) || alignedCorners.contains(idx)
                    val fillColor = if (isGreen) LumenEmerald else glossPalette.accentDeep
                    if (isGreen) {
                        drawCircle(
                            color = LumenEmerald.copy(alpha = if (isDraggingCorner) 0.34f else 0.18f),
                            radius = if (isDraggingCorner) 32f else 25f,
                            center = sp
                        )
                    }
                    drawCircle(color = fillColor, radius = 19f, center = sp)
                    drawCircle(color = Color.White, radius = 19f, center = sp, style = Stroke(width = 4f))
                    drawCircle(color = Color.White, radius = 5f, center = sp)
                }

                // CamScanner-style Live AI Scanning Laser & Neural Detection Grid Overlay
                if (isBusyScanning && imageRect.width > 10f && imageRect.height > 10f) {
                    val beamAccent = if (applying) LumenEmerald else LumenCyan
                    val beamY = imageRect.top + imageRect.height * laserProgress
                    val trailH = (imageRect.height * 0.20f).coerceIn(48f, 160f)

                    // Subtle neural analysis mesh grid across the document frame
                    val gridCols = 6
                    val gridRows = 8
                    val gridLineColor = beamAccent.copy(alpha = 0.14f)
                    for (cIdx in 1 until gridCols) {
                        val gx = imageRect.left + imageRect.width * (cIdx.toFloat() / gridCols)
                        drawLine(gridLineColor, Offset(gx, imageRect.top), Offset(gx, imageRect.bottom), 1.2f)
                    }
                    for (rIdx in 1 until gridRows) {
                        val gy = imageRect.top + imageRect.height * (rIdx.toFloat() / gridRows)
                        drawLine(gridLineColor, Offset(imageRect.left, gy), Offset(imageRect.right, gy), 1.2f)
                    }

                    // Translucent scanning light trail + razor-sharp glowing laser bar
                    clipRect(
                        left = imageRect.left,
                        top = imageRect.top,
                        right = imageRect.right,
                        bottom = imageRect.bottom
                    ) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    beamAccent.copy(alpha = 0.16f),
                                    beamAccent.copy(alpha = 0.42f),
                                    beamAccent.copy(alpha = 0.16f),
                                    Color.Transparent
                                ),
                                startY = beamY - trailH * 0.5f,
                                endY = beamY + trailH * 0.5f
                            ),
                            topLeft = Offset(imageRect.left, beamY - trailH * 0.5f),
                            size = Size(imageRect.width, trailH)
                        )
                        drawLine(
                            color = beamAccent.copy(alpha = 0.55f),
                            start = Offset(imageRect.left, beamY),
                            end = Offset(imageRect.right, beamY),
                            strokeWidth = 9f
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(imageRect.left, beamY),
                            end = Offset(imageRect.right, beamY),
                            strokeWidth = 2.8f
                        )
                    }

                    // Pulsing AI targeting corner brackets around the page
                    val brLen = min(imageRect.width, imageRect.height) * 0.08f
                    val pad = 10f
                    val l = imageRect.left + pad
                    val t = imageRect.top + pad
                    val r = imageRect.right - pad
                    val b = imageRect.bottom - pad
                    val bracketStroke = 5f
                    drawLine(beamAccent, Offset(l, t), Offset(l + brLen, t), bracketStroke)
                    drawLine(beamAccent, Offset(l, t), Offset(l, t + brLen), bracketStroke)
                    drawLine(beamAccent, Offset(r, t), Offset(r - brLen, t), bracketStroke)
                    drawLine(beamAccent, Offset(r, t), Offset(r, t + brLen), bracketStroke)
                    drawLine(beamAccent, Offset(r, b), Offset(r - brLen, b), bracketStroke)
                    drawLine(beamAccent, Offset(r, b), Offset(r, b - brLen), bracketStroke)
                    drawLine(beamAccent, Offset(l, b), Offset(l + brLen, b), bracketStroke)
                    drawLine(beamAccent, Offset(l, b), Offset(l, b - brLen), bracketStroke)
                }
            }

            // Paper Shredder & Dissolve Into Thin Air Animation Overlay (runs when user confirms Delete!)
            if (shreddingActive) {
                PaperShredderOverlay(
                    bitmap = sourceBitmap,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    onFinished = {
                        shreddingActive = false
                        onDeleteCurrentPage()
                    }
                )
            }

            // Top-Left Auto-Reset 100% Zoom Pill (appears automatically when zoomed in or panned off-center)
            androidx.compose.animation.AnimatedVisibility(
                visible = isCropZoomedOutOfDefault && !isBusyScanning && !shreddingActive,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.88f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 6.dp, top = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("crop_zoom_reset_button")
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xDC08101C))
                            .border(1.dp, glossPalette.accent.copy(alpha = 0.78f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomOut,
                            contentDescription = "Reset zoom to 100%",
                            tint = glossPalette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${(zoomScale * 100f).roundToInt()}% · 100%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }

            // Top-Right Bigger Glossy Red Delete Page Button (consistent with Filter Studio — always asks confirmation & shreds!)
            if (!isIdCardPair && !isBusyScanning && !shreddingActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 6.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("crop_delete_button")
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            confirmDeleteBatchPage = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(glossPalette.surfaceBase.copy(alpha = 0.88f))
                            .background(LumenRose.copy(alpha = if (darkTheme) 0.24f else 0.14f))
                            .border(
                                width = 1.15.dp,
                                color = LumenRose.copy(alpha = 0.78f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete page",
                            tint = LumenRose,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Multi-Page Batch Crop Strip: Center-aligned < Page 1 / N > pill (swipeable, full 48dp hit targets)
            if (totalPages > 1) {
                var barDragX = 0f
                val pagePillRim = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.58f),
                        glossPalette.accent.copy(alpha = 0.62f),
                        Color.White.copy(alpha = 0.22f)
                    )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .pointerInput(pageIndex, totalPages, isBusyScanning) {
                            detectHorizontalDragGestures(
                                onDragStart = { barDragX = 0f },
                                onDragEnd = {
                                    if (!isBusyScanning && kotlin.math.abs(barDragX) > 60f) {
                                        if (barDragX < 0f && pageIndex < totalPages - 1) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectPage(pageIndex + 1)
                                        } else if (barDragX > 0f && pageIndex > 0) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectPage(pageIndex - 1)
                                        }
                                    }
                                    barDragX = 0f
                                },
                                onHorizontalDrag = { _, dragAmount -> barDragX += dragAmount }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xB808101C))
                            .border(1.1.dp, pagePillRim, RoundedCornerShape(50))
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = pageIndex > 0 && !isBusyScanning,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectPage(pageIndex - 1)
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous page",
                                tint = if (pageIndex > 0) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = if (isIdCardPair && totalPages == 2) {
                                if (pageIndex == 0) "ID Front · 1/2" else "ID Back · 2/2"
                            } else {
                                "Page ${pageIndex + 1} / $totalPages"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        IconButton(
                            enabled = pageIndex < totalPages - 1 && !isBusyScanning,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectPage(pageIndex + 1)
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next page",
                                tint = if (pageIndex < totalPages - 1) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Live Top Status Pill: AI Scanning Sweep / AI Dewarping / Out-of-Frame Smart Fill / Emerald Edge Lock
            val hasExtendedCorner = remember(mesh) {
                mesh.corners.any { it.x < -0.002f || it.x > 1.002f || it.y < -0.002f || it.y > 1.002f }
            }
            val statusVisible = isBusyScanning || edgeAlignedNow || justCompletedAiScan || alignedCorners.size == 4 || hasExtendedCorner
            val statusColor = when {
                applying -> LumenEmerald.copy(alpha = 0.94f)
                scanningEdges -> glossPalette.accentDeep.copy(alpha = 0.94f)
                hasExtendedCorner && !edgeAlignedNow -> Color(0xFF0284C7).copy(alpha = 0.92f)
                else -> LumenEmerald.copy(alpha = 0.92f)
            }
            val statusText = when {
                applying -> "AI Dewarping & Enhancing…"
                scanningEdges -> if (cornersReadyForCurveAi) "AI Fitting Edge Curves…" else "AI Detecting 4 Corners…"
                justCompletedAiScan -> "AI Locked · ${mesh.totalPointCount} pts"
                edgeAlignedNow && magnetEnabled -> "Edge Snapped"
                edgeAlignedNow -> "Edge Aligned"
                hasExtendedCorner -> "Extended Corner · Smart Paper Fill"
                else -> "Edges Locked"
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = statusVisible,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 58.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(statusColor)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        if (isBusyScanning) Icons.Default.DocumentScanner else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }

            // Floating Precision Magnifier Loupe (green crosshair + ring when aligned on a paper edge)
            val norm = loupeNorm
            val finger = pointerScreenPos
            if (norm != null && finger != null && canvasSize.width > 0 && canvasSize.height > 0) {
                val loupeSizeDp = 128.dp
                val loupeSizePx = with(density) { loupeSizeDp.toPx() }
                val gapPx = with(density) { 66.dp.toPx() }
                val padPx = with(density) { 12.dp.toPx() }

                val rawX = (finger.x - loupeSizePx * 0.5f)
                    .coerceIn(padPx, max(padPx, canvasSize.width - loupeSizePx - padPx))
                val aboveY = finger.y - loupeSizePx - gapPx
                val rawY = if (aboveY >= padPx) {
                    aboveY
                } else {
                    (finger.y + gapPx).coerceAtMost(max(padPx, canvasSize.height - loupeSizePx - padPx))
                }

                val loupeAccent = if (edgeAlignedNow) LumenEmerald else glossPalette.accent

                Box(
                    modifier = Modifier
                        .offset { IntOffset(rawX.roundToInt(), rawY.roundToInt()) }
                        .size(loupeSizeDp)
                        .shadow(16.dp, CircleShape)
                        .clip(CircleShape)
                        .border(3.5.dp, loupeAccent, CircleShape)
                        .background(Color(0xFF070A10))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val zoom = 2.9f
                        val scaleToLoupe = (size.width / min(sourceBitmap.width, sourceBitmap.height).toFloat()) * zoom
                        val drawW = sourceBitmap.width * scaleToLoupe
                        val drawH = sourceBitmap.height * scaleToLoupe
                        val cx = norm.x * drawW
                        val cy = norm.y * drawH
                        val left = size.width * 0.5f - cx
                        val top = size.height * 0.5f - cy

                        clipRect {
                            if (imageBitmap != null && !sourceBitmap.isRecycled) {
                                drawImage(
                                    image = imageBitmap,
                                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                    dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
                                )
                            }
                        }

                        val midX = size.width * 0.5f
                        val midY = size.height * 0.5f
                        drawCircle(
                            color = loupeAccent.copy(alpha = 0.45f),
                            radius = 12f,
                            center = Offset(midX, midY),
                            style = Stroke(width = 2.2f)
                        )
                        drawLine(loupeAccent, Offset(midX - 22f, midY), Offset(midX + 22f, midY), 2.5f)
                        drawLine(loupeAccent, Offset(midX, midY - 22f), Offset(midX, midY + 22f), 2.5f)
                    }
                }
            }

            // Contextual Tap-on-Segment Control Bar: Auto / Straight / Curve / + Split / Snap
            val activeSeg = selectedSegment
            androidx.compose.animation.AnimatedVisibility(
                visible = activeSeg != null && !isBusyScanning,
                enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.94f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                activeSeg?.let { (segSide, segIdx) ->
                    val currentSegMode = currentMesh.segmentMode(segSide, segIdx)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xF00B1320))
                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SegActionChip(
                            label = "Auto",
                            active = currentSegMode == SegmentCurveMode.AUTO,
                            accentColor = LumenCyan
                        ) {
                            currentOnRecordCheckpoint("Segment Auto Mode")
                            currentOnMeshChange(currentMesh.withSegmentMode(segSide, segIdx, SegmentCurveMode.AUTO))
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        SegActionChip(
                            label = "Straight",
                            active = currentSegMode == SegmentCurveMode.STRAIGHT,
                            accentColor = Color(0xFFF59E0B)
                        ) {
                            currentOnRecordCheckpoint("Segment Straight")
                            currentOnMeshChange(currentMesh.withSegmentMode(segSide, segIdx, SegmentCurveMode.STRAIGHT))
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        SegActionChip(
                            label = "Curve",
                            active = currentSegMode == SegmentCurveMode.CURVE,
                            accentColor = LumenEmerald
                        ) {
                            val m = currentMesh
                            val ctrl = controlPointsForSide(m, segSide)
                            currentOnRecordCheckpoint("Segment Curve")
                            // If side only has 2 corners (no interior knot yet), auto-insert a midpoint knot so Curve is immediately bendable!
                            if (ctrl.size <= 2 && segIdx == 0) {
                                val mid = NormPoint(
                                    x = (ctrl[0].x + ctrl[1].x) * 0.5f,
                                    y = (ctrl[0].y + ctrl[1].y) * 0.5f
                                )
                                val updatedMesh = m.updateSide(segSide, listOf(mid))
                                    .withSegmentMode(segSide, 0, SegmentCurveMode.CURVE)
                                    .withSegmentMode(segSide, 1, SegmentCurveMode.CURVE)
                                currentOnMeshChange(updatedMesh)
                                selectedNode = segSide to mid.id
                                selectedSegment = null
                            } else {
                                currentOnMeshChange(m.withSegmentMode(segSide, segIdx, SegmentCurveMode.CURVE))
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        SegActionChip(
                            label = "+ Split",
                            active = false,
                            accentColor = LumenCyan
                        ) {
                            val m = currentMesh
                            val ctrl = controlPointsForSide(m, segSide)
                            if (segIdx in 0 until ctrl.lastIndex && m.totalPointCount < 28) {
                                val a = ctrl[segIdx]
                                val b = ctrl[segIdx + 1]
                                val newPt = NormPoint(x = (a.x + b.x) * 0.5f, y = (a.y + b.y) * 0.5f)
                                val list = m.pointsForSide(segSide).toMutableList()
                                list.add(segIdx.coerceIn(0, list.size), newPt)
                                currentOnRecordCheckpoint("Split Segment")
                                currentOnMeshChange(m.updateSide(segSide, list))
                                selectedNode = segSide to newPt.id
                                selectedSegment = null
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        SegActionChip(
                            label = "Snap",
                            active = false,
                            accentColor = LumenEmerald
                        ) {
                            val m = currentMesh
                            val ctrl = controlPointsForSide(m, segSide)
                            if (segIdx in 0 until ctrl.lastIndex) {
                                val a = ctrl[segIdx]
                                val b = ctrl[segIdx + 1]
                                val midX = (a.x + b.x) * 0.5f
                                val midY = (a.y + b.y) * 0.5f
                                val hType = when (segSide) {
                                    EdgeSide.TOP -> 4
                                    EdgeSide.RIGHT -> 5
                                    EdgeSide.BOTTOM -> 6
                                    EdgeSide.LEFT -> 7
                                }
                                scope.launch {
                                    val snap = withContext(Dispatchers.Default) {
                                        NativeScannerEngine.snapPointFromField(
                                            field = currentSnapField,
                                            bitmap = sourceBitmap,
                                            normX = midX,
                                            normY = midY,
                                            handleType = hType,
                                            radiusNorm = 0.036f,
                                            edgeDirX = b.x - a.x,
                                            edgeDirY = b.y - a.y
                                        )
                                    }
                                    if (snap.snapped) {
                                        val dx = b.x - a.x
                                        val dy = b.y - a.y
                                        val segLen = max(1e-4f, hypot(dx, dy))
                                        val perpDev = kotlin.math.abs((snap.x - a.x) * dy - (snap.y - a.y) * dx) / segLen
                                        currentOnRecordCheckpoint("Snap Segment")
                                        if (perpDev >= 0.006f && m.totalPointCount < 28) {
                                            val snappedPt = NormPoint(x = snap.x, y = snap.y)
                                            val list = m.pointsForSide(segSide).toMutableList()
                                            list.add(segIdx.coerceIn(0, list.size), snappedPt)
                                            currentOnMeshChange(m.updateSide(segSide, list))
                                            selectedNode = segSide to snappedPt.id
                                            selectedSegment = null
                                        } else {
                                            currentOnMeshChange(m.withSegmentMode(segSide, segIdx, SegmentCurveMode.STRAIGHT))
                                        }
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable { selectedSegment = null },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Dismiss segment controls",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

        }

        // Redesigned Calm, Balanced 2-Row Glass Control Deck (no duplicate mode labels, no dead badges, 48dp touch targets)
        var showModePopup by remember { mutableStateOf(false) }
        val isPure4Flat = currentMesh.totalPointCount == 4
        val activeModeLabel = when {
            isFullFrame -> "Full"
            isPure4Flat -> "4-Pt"
            else -> "${currentMesh.totalPointCount}-Pt"
        }
        val activeModeIcon: ImageVector = when {
            isFullFrame -> Icons.Default.CropFree
            isPure4Flat -> Icons.Default.CropDin
            else -> Icons.Default.AutoFixHigh
        }
        val popupArrowScale by animateFloatAsState(
            targetValue = if (showModePopup) 1.15f else 1f,
            animationSpec = tween(160),
            label = "modeArrowScale"
        )

        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Row 1: Smart Tools — [AI / AI+]  [Mode ▾]  [+ Pt / ✕ Pt]  [Magnet]  [Undo]  [Redo]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Smart 2-Step AI button
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (cornersReadyForCurveAi) LumenEmerald.copy(alpha = if (darkTheme) 0.18f else 0.12f)
                                else glossPalette.accent.copy(alpha = if (darkTheme) 0.16f else 0.11f)
                            )
                            .border(
                                1.dp,
                                if (cornersReadyForCurveAi) LumenEmerald.copy(alpha = 0.65f)
                                else glossPalette.accent.copy(alpha = 0.45f),
                                RoundedCornerShape(14.dp)
                            )
                            .testTag("crop_ai_button")
                            .clickable(enabled = !isBusyScanning) {
                                selectedNode = null
                                alignedCorners = emptySet()
                                isFullFrame = false
                                addPointMode = false
                                if (cornersReadyForCurveAi) {
                                    onAutoDetectCurvesOnly()
                                } else {
                                    onAutoDetect()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = if (cornersReadyForCurveAi) "AI Fit Curves" else "AI Find 4 Corners",
                            tint = if (cornersReadyForCurveAi) LumenEmerald else glossPalette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (cornersReadyForCurveAi) "AI+" else "AI",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (cornersReadyForCurveAi) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    // 2. Unified Crop Mode & Point Count Selector
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (showModePopup) glossPalette.navPillFill
                                    else glossPalette.accent.copy(alpha = if (darkTheme) 0.10f else 0.08f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showModePopup) glossPalette.navPillBorder
                                    else glossPalette.rimTop.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .testTag("crop_mode_button")
                                .clickable(enabled = !isBusyScanning) { showModePopup = true }
                                .padding(horizontal = 9.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = activeModeIcon,
                                    contentDescription = null,
                                    tint = glossPalette.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = activeModeLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = "Crop modes",
                                tint = glossPalette.accent,
                                modifier = Modifier.size((15 * popupArrowScale).dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showModePopup,
                            onDismissRequest = { showModePopup = false },
                            offset = DpOffset(x = 0.dp, y = (-8).dp),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = glossPalette.panelBottom.copy(alpha = 0.98f),
                            border = BorderStroke(1.dp, glossPalette.rimTop),
                            modifier = Modifier.width(248.dp)
                        ) {
                            CropModePopupItem(
                                icon = Icons.Default.Timeline,
                                title = "AI Fit Curves (Lock Corners)",
                                subtitle = "Keeps 4 corners fixed · fits real bends",
                                selected = !isFullFrame && !isPure4Flat,
                                accent = LumenEmerald,
                                onClick = {
                                    showModePopup = false
                                    selectedNode = null
                                    alignedCorners = emptySet()
                                    isFullFrame = false
                                    addPointMode = false
                                    onAutoDetectCurvesOnly()
                                }
                            )
                            CropModePopupItem(
                                icon = Icons.Default.AutoFixHigh,
                                title = "AI Re-detect 4 Corners",
                                subtitle = "Find fresh 4 paper corners from scratch",
                                selected = false,
                                accent = glossPalette.accent,
                                onClick = {
                                    showModePopup = false
                                    selectedNode = null
                                    alignedCorners = emptySet()
                                    isFullFrame = false
                                    addPointMode = false
                                    onAiRedetectCorners()
                                }
                            )
                            CropModePopupItem(
                                icon = Icons.Default.CropDin,
                                title = "4-Point Flat",
                                subtitle = "Crisp straight corners for flat sheets",
                                selected = !isFullFrame && isPure4Flat,
                                accent = glossPalette.accent,
                                onClick = {
                                    showModePopup = false
                                    selectedNode = null
                                    isFullFrame = false
                                    addPointMode = false
                                    currentOnRecordCheckpoint("4-Point Flat Crop")
                                    currentOnMeshChange(
                                        currentMesh.copy(
                                            topPoints = emptyList(),
                                            rightPoints = emptyList(),
                                            bottomPoints = emptyList(),
                                            leftPoints = emptyList()
                                        )
                                    )
                                }
                            )
                            CropModePopupItem(
                                icon = Icons.Default.CropFree,
                                title = "Full Frame (All)",
                                subtitle = "Keep full photo without cropping",
                                selected = isFullFrame,
                                accent = glossPalette.accent,
                                onClick = {
                                    showModePopup = false
                                    selectedNode = null
                                    alignedCorners = emptySet()
                                    addPointMode = false
                                    isFullFrame = true
                                    currentOnRecordCheckpoint("Full Frame Crop")
                                    currentOnMeshChange(EdgeMesh.fullFrame())
                                }
                            )
                        }
                    }

                    // 3. Contextual Add / Remove Curve Point chip
                    val activeSelectedNode = selectedNode
                    if (activeSelectedNode != null) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(LumenRose.copy(alpha = 0.16f))
                                .border(1.dp, LumenRose.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val (side, id) = activeSelectedNode
                                    currentOnRecordCheckpoint("Remove Crop Point")
                                    currentOnMeshChange(
                                        currentMesh.updateSide(
                                            side,
                                            currentMesh.pointsForSide(side).filterNot { it.id == id }
                                        )
                                    )
                                    selectedNode = null
                                }
                                .padding(horizontal = 9.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remove point", tint = LumenRose, modifier = Modifier.size(14.dp))
                            Text("Pt", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = LumenRose, maxLines = 1)
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (addPointMode) LumenEmerald.copy(alpha = 0.22f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (addPointMode) LumenEmerald
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !isBusyScanning) { addPointMode = !addPointMode }
                                .padding(horizontal = 9.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add curve point",
                                tint = if (addPointMode) LumenEmerald else glossPalette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (addPointMode) "Tap" else "Pt",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (addPointMode) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    // 4. Edge Magnet Toggle (48dp touch area wrapping crisp U-magnet icon)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (magnetEnabled) LumenEmerald.copy(alpha = 0.18f)
                                else Color.Transparent
                            )
                            .border(
                                width = 1.dp,
                                color = if (magnetEnabled) LumenEmerald.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = !isBusyScanning) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMagnetToggle(!magnetEnabled)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        UMagnetVectorIcon(
                            active = magnetEnabled,
                            activeColor = LumenEmerald,
                            inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // 5. Undo / Redo (full accessible M3 IconButton touch targets)
                    IconButton(
                        enabled = canUndo && !isBusyScanning && !steppingPoint,
                        onClick = {
                            selectedNode = null
                            alignedCorners = emptySet()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUndo()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        enabled = canRedo && !isBusyScanning && !steppingPoint,
                        onClick = {
                            selectedNode = null
                            alignedCorners = emptySet()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRedo()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                    }
                }

                // Row 2 (Thumb Zone): [←]  [↺ | ↻]  [Retake]  ...  [Skip]  [Next / Done]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Back button right in the bottom-left thumb zone (never near corner drag handles!)
                        Box(modifier = Modifier.testTag("crop_back_button")) {
                            GlossyThumbBackButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onBack()
                                },
                                darkTheme = darkTheme
                            )
                        }

                        // Unified Rotate Left & Right pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (darkTheme) Color.White.copy(alpha = 0.08f)
                                    else Color.Black.copy(alpha = 0.05f)
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(34.dp)
                                    .clickable(enabled = !isBusyScanning && !steppingPoint) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRotateLeft()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.RotateLeft,
                                    contentDescription = "Rotate Left 90°",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(34.dp)
                                    .clickable(enabled = !isBusyScanning && !steppingPoint) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRotateRight()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.RotateRight,
                                    contentDescription = "Rotate Right 90°",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        // Safely placed Retake button (impossible to mis-tap while dragging corners!)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (darkTheme) Color.White.copy(alpha = 0.08f)
                                    else Color.Black.copy(alpha = 0.05f)
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .testTag("crop_retake_button")
                                .clickable(enabled = !isBusyScanning && !steppingPoint) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRetakeCurrentPage()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = "Retake photo",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    val primaryLabel = when {
                        totalPages > 1 && pageIndex < totalPages - 1 -> "Next ${pageIndex + 1}/$totalPages"
                        totalPages > 1 && isIdCardPair -> "Merge ID"
                        totalPages > 1 -> "Done"
                        else -> "Apply"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (totalPages > 1 && pageIndex < totalPages - 1) {
                            val skipRim = Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = if (darkTheme) 0.52f else 0.78f),
                                    glossPalette.accent.copy(alpha = 0.55f)
                                )
                            )
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (darkTheme) Color.White.copy(alpha = 0.06f)
                                        else Color.White.copy(alpha = 0.25f)
                                    )
                                    .border(1.dp, skipRim, RoundedCornerShape(50))
                                    .testTag("crop_skip_button")
                                    .clickable(enabled = !isBusyScanning && !steppingPoint) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSkipAll()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Default.SkipNext,
                                    contentDescription = "Skip All",
                                    tint = glossPalette.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Skip",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }

                        Button(
                            onClick = onApply,
                            enabled = !isBusyScanning && !steppingPoint,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                            modifier = Modifier.testTag("crop_apply_button")
                        ) {
                            if (applying) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp)
                                )
                            } else {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = if (applying) "  Processing" else "  $primaryLabel",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDeleteBatchPage) {
        ShredDeleteConfirmDialog(
            title = if (totalPages > 1) "Delete Page ${pageIndex + 1}?" else "Discard Photo?",
            message = if (totalPages > 1) {
                "Shred & remove photo ${pageIndex + 1} of $totalPages from this batch?"
            } else {
                "Shred & discard this captured photo and return to camera?"
            },
            darkTheme = darkTheme,
            onConfirmShred = {
                confirmDeleteBatchPage = false
                shreddingActive = true
            },
            onDismiss = { confirmDeleteBatchPage = false }
        )
    }
}

private fun computePchipSlopes1D(h: FloatArray, delta: FloatArray): FloatArray {
    val segCount = delta.size
    val n = segCount + 1
    val slope = FloatArray(n)
    if (segCount <= 0) return slope
    if (segCount == 1) {
        slope[0] = delta[0]
        slope[1] = delta[0]
        return slope
    }
    for (k in 1 until n - 1) {
        val d0 = delta[k - 1]
        val d1 = delta[k]
        if (d0 * d1 <= 1e-12f) {
            slope[k] = 0f
        } else {
            val w1 = 2f * h[k] + h[k - 1]
            val w2 = h[k] + 2f * h[k - 1]
            slope[k] = (w1 + w2) / (w1 / d0 + w2 / d1)
        }
    }
    fun endSlope(h0: Float, h1: Float, d0: Float, d1: Float): Float {
        val v = ((2f * h0 + h1) * d0 - h0 * d1) / max(1e-5f, h0 + h1)
        if (v * d0 <= 0f) return 0f
        if (d0 * d1 <= 0f && kotlin.math.abs(v) > 2.4f * kotlin.math.abs(d0)) {
            return 2.4f * d0
        }
        val cap = 2.4f * kotlin.math.abs(d0)
        return v.coerceIn(-cap, cap)
    }
    slope[0] = endSlope(h[0], h[1], delta[0], delta[1])
    slope[n - 1] = endSlope(h[segCount - 1], h[segCount - 2], delta[segCount - 1], delta[segCount - 2])
    return slope
}

private fun controlPointsForSide(mesh: EdgeMesh, side: EdgeSide): List<NormPoint> {
    val c = mesh.corners
    if (c.size != 4) return emptyList()
    return when (side) {
        EdgeSide.TOP -> listOf(c[0]) + mesh.topPoints + listOf(c[1])
        EdgeSide.RIGHT -> listOf(c[1]) + mesh.rightPoints + listOf(c[2])
        EdgeSide.BOTTOM -> listOf(c[2]) + mesh.bottomPoints + listOf(c[3])
        EdgeSide.LEFT -> listOf(c[3]) + mesh.leftPoints + listOf(c[0])
    }
}

private data class SideCurveSolver(
    val ctrl: List<NormPoint>,
    val s: FloatArray,
    val tx: FloatArray,
    val ty: FloatArray,
    val isLinear: BooleanArray
)

private fun buildSideCurveSolver(mesh: EdgeMesh, side: EdgeSide): SideCurveSolver? {
    val ctrl = controlPointsForSide(mesh, side)
    val n = ctrl.size
    if (n < 2) return null
    val segCount = n - 1
    if (n == 2) {
        return SideCurveSolver(
            ctrl = ctrl,
            s = floatArrayOf(0f, 1f),
            tx = floatArrayOf(0f, 0f),
            ty = floatArrayOf(0f, 0f),
            isLinear = booleanArrayOf(true)
        )
    }

    val ds = FloatArray(segCount)
    var totalLen = 0f
    for (i in 0 until segCount) {
        val len = max(1e-5f, hypot(ctrl[i + 1].x - ctrl[i].x, ctrl[i + 1].y - ctrl[i].y))
        ds[i] = len
        totalLen += len
    }
    if (totalLen < 1e-5f) return null

    val s = FloatArray(n)
    val h = FloatArray(segCount)
    val vx = FloatArray(segCount)
    val vy = FloatArray(segCount)
    val ux = FloatArray(segCount)
    val uy = FloatArray(segCount)
    for (i in 0 until segCount) {
        h[i] = max(1e-5f, ds[i] / totalLen)
        s[i + 1] = s[i] + h[i]
        val dx = ctrl[i + 1].x - ctrl[i].x
        val dy = ctrl[i + 1].y - ctrl[i].y
        vx[i] = dx / h[i]
        vy[i] = dy / h[i]
        ux[i] = dx / ds[i]
        uy[i] = dy / ds[i]
    }
    s[n - 1] = 1f

    // Per-segment Straight vs Curve classification honoring explicit user overrides first,
    // then falling back to AI Auto heuristic matching C++ NormalCurveEdge pixel-for-pixel!
    val isLinear = BooleanArray(segCount)
    for (i in 0 until segCount) {
        when (mesh.segmentMode(side, i)) {
            SegmentCurveMode.STRAIGHT -> isLinear[i] = true
            SegmentCurveMode.CURVE -> isLinear[i] = false
            SegmentCurveMode.AUTO -> {
                if (n >= 4) {
                    var minAdjH = 1f
                    if (i > 0) minAdjH = min(minAdjH, h[i - 1])
                    if (i + 1 < segCount) minAdjH = min(minAdjH, h[i + 1])
                    if (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdjH)) {
                        isLinear[i] = true
                    }
                }
            }
        }
    }

    val tx = computePchipSlopes1D(h, vx)
    val ty = computePchipSlopes1D(h, vy)

    for (k in 1 until n - 1) {
        val dot = ux[k - 1] * ux[k] + uy[k - 1] * uy[k]
        if (dot > 0.9986f) {
            tx[k] = 0.5f * (vx[k - 1] + vx[k])
            ty[k] = 0.5f * (vy[k - 1] + vy[k])
        } else if (isLinear[k - 1] != isLinear[k]) {
            val linSeg = if (isLinear[k]) k else (k - 1)
            tx[k] = vx[linSeg]
            ty[k] = vy[linSeg]
        }
    }
    if (segCount >= 2 && (ux[0] * ux[1] + uy[0] * uy[1]) > 0.9986f) {
        tx[0] = vx[0]
        ty[0] = vy[0]
    }
    if (segCount >= 2 && (ux[segCount - 2] * ux[segCount - 1] + uy[segCount - 2] * uy[segCount - 1]) > 0.9986f) {
        tx[n - 1] = vx[segCount - 1]
        ty[n - 1] = vy[segCount - 1]
    }

    return SideCurveSolver(ctrl, s, tx, ty, isLinear)
}

private fun evalSolverSegment(solver: SideCurveSolver, seg: Int, u: Float): Offset {
    val ctrl = solver.ctrl
    if (solver.isLinear[seg]) {
        return Offset(
            x = ctrl[seg].x + (ctrl[seg + 1].x - ctrl[seg].x) * u,
            y = ctrl[seg].y + (ctrl[seg + 1].y - ctrl[seg].y) * u
        )
    }
    val span = max(1e-5f, solver.s[seg + 1] - solver.s[seg])
    val u2 = u * u
    val u3 = u2 * u
    val h00 = 2f * u3 - 3f * u2 + 1f
    val h10 = (u3 - 2f * u2 + u) * span
    val h01 = -2f * u3 + 3f * u2
    val h11 = (u3 - u2) * span
    val x = h00 * ctrl[seg].x + h10 * solver.tx[seg] + h01 * ctrl[seg + 1].x + h11 * solver.tx[seg + 1]
    val y = h00 * ctrl[seg].y + h10 * solver.ty[seg] + h01 * ctrl[seg + 1].y + h11 * solver.ty[seg + 1]
    return Offset(x, y)
}

private fun sampleSingleSegmentCurve(mesh: EdgeMesh, side: EdgeSide, segIdx: Int, samples: Int): List<Offset> {
    val solver = buildSideCurveSolver(mesh, side) ?: return emptyList()
    if (segIdx !in 0 until solver.isLinear.size) return emptyList()
    return (0..samples).map { step ->
        val u = (step.toFloat() / samples).coerceIn(0f, 1f)
        evalSolverSegment(solver, segIdx, u)
    }
}

// Per-Segment Hybrid Straight/Curve Hermite matching C++ NormalCurveEdge pixel-for-pixel
private fun sampleEdgeCurve(mesh: EdgeMesh, side: EdgeSide, samples: Int): List<Offset> {
    val solver = buildSideCurveSolver(mesh, side) ?: return controlPointsForSide(mesh, side).map { Offset(it.x, it.y) }
    val segCount = solver.isLinear.size
    if (segCount == 1 && solver.isLinear[0]) {
        return solver.ctrl.map { Offset(it.x, it.y) }
    }
    return (0..samples).map { step ->
        val t = (step.toFloat() / samples).coerceIn(0f, 1f)
        var seg = segCount - 1
        for (i in 0 until segCount) {
            if (t <= solver.s[i + 1]) {
                seg = i
                break
            }
        }
        val span = max(1e-5f, solver.s[seg + 1] - solver.s[seg])
        val u = ((t - solver.s[seg]) / span).coerceIn(0f, 1f)
        evalSolverSegment(solver, seg, u)
    }
}

@Composable
private fun CropModePopupItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun SegActionChip(
    label: String,
    active: Boolean = false,
    accentColor: Color = Color(0xFFF59E0B),
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) accentColor.copy(alpha = 0.24f)
                else Color.White.copy(alpha = 0.08f)
            )
            .border(
                width = 1.dp,
                color = if (active) accentColor else Color.White.copy(alpha = 0.18f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accentColor else Color.White,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

// Custom crisp U-shaped Horseshoe Magnet vector icon (clean magnetic pole tips, zero emoji/text clutter!)
@Composable
private fun UMagnetVectorIcon(
    active: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    val bodyColor = if (active) activeColor else inactiveColor
    val tipColor = if (active) Color.White else inactiveColor.copy(alpha = 0.65f)
    val uPath = remember { Path() }
    val sparkPath = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = (w * 0.19f).coerceAtLeast(2.2f)
        val halfS = strokeW * 0.5f
        val leftX = w * 0.22f
        val rightX = w * 0.78f
        val topY = h * 0.16f
        val arcTopY = h * 0.36f
        val arcBottomY = h * 0.88f

        // Horseshoe U-arch body
        uPath.reset()
        uPath.moveTo(leftX, topY + h * 0.16f)
        uPath.lineTo(leftX, arcTopY + (arcBottomY - arcTopY) * 0.38f)
        uPath.cubicTo(
            leftX, arcBottomY,
            rightX, arcBottomY,
            rightX, arcTopY + (arcBottomY - arcTopY) * 0.38f
        )
        uPath.lineTo(rightX, topY + h * 0.16f)
        drawPath(
            path = uPath,
            color = bodyColor,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
        )
        // Metallic magnetic pole tips at top left & top right
        drawLine(
            color = tipColor,
            start = Offset(leftX, topY),
            end = Offset(leftX, topY + h * 0.15f),
            strokeWidth = strokeW,
            cap = StrokeCap.Butt
        )
        drawLine(
            color = tipColor,
            start = Offset(rightX, topY),
            end = Offset(rightX, topY + h * 0.15f),
            strokeWidth = strokeW,
            cap = StrokeCap.Butt
        )
        // Subtle magnetic field spark arc above poles when Magnet is ON
        if (active) {
            sparkPath.reset()
            sparkPath.moveTo(w * 0.38f, h * 0.08f)
            sparkPath.quadraticTo(w * 0.50f, h * 0.01f, w * 0.62f, h * 0.08f)
            drawPath(
                path = sparkPath,
                color = activeColor.copy(alpha = 0.85f),
                style = Stroke(width = (halfS * 0.7f).coerceAtLeast(1.3f), cap = StrokeCap.Round)
            )
        }
    }
}

