package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CropDin
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.EdgeSide
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenCyan
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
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
    onMagnetToggle: (Boolean) -> Unit,
    onMeshChange: (EdgeMesh) -> Unit,
    onRecordCheckpoint: (String) -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onAutoDetect: () -> Unit,
    onRotate: () -> Unit,
    onApply: () -> Unit
) {
    var addPointMode by remember { mutableStateOf(false) }
    var isFullFrame by remember { mutableStateOf(false) }
    var selectedNode by remember { mutableStateOf<Pair<EdgeSide, String>?>(null) }
    var activeHandle by remember { mutableStateOf<ActiveHandle?>(null) }
    var loupeNorm by remember { mutableStateOf<Offset?>(null) }
    var pointerScreenPos by remember { mutableStateOf<Offset?>(null) }
    var edgeAlignedNow by remember { mutableStateOf(false) }
    var lastLockedMagnetPos by remember { mutableStateOf<Offset?>(null) }
    var lastSnapTickTime by remember { mutableLongStateOf(0L) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var justCompletedAiScan by remember { mutableStateOf(false) }
    var wasScanning by remember { mutableStateOf(false) }
    var steppingPoint by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Tracks which corners (0..3) are verified aligned on a true paper edge so they stay glowing green
    var alignedCorners by remember(sourceBitmap) { mutableStateOf<Set<Int>>(emptySet()) }

    // Keep latest state references inside pointerInput without interrupting active drag gestures
    val currentMesh by rememberUpdatedState(mesh)
    val currentOnMeshChange by rememberUpdatedState(onMeshChange)
    val currentOnRecordCheckpoint by rememberUpdatedState(onRecordCheckpoint)
    val currentAddMode by rememberUpdatedState(addPointMode)
    val currentMagnetEnabled by rememberUpdatedState(magnetEnabled)

    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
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

    val imageRect = remember(canvasSize, sourceBitmap.width, sourceBitmap.height) {
        if (canvasSize.width == 0 || canvasSize.height == 0) {
            Rect.Zero
        } else {
            val scale = min(
                canvasSize.width.toFloat() / sourceBitmap.width,
                canvasSize.height.toFloat() / sourceBitmap.height
            )
            val drawW = sourceBitmap.width * scale
            val drawH = sourceBitmap.height * scale
            val left = (canvasSize.width - drawW) * 0.5f
            val top = (canvasSize.height - drawH) * 0.5f
            Rect(left, top, left + drawW, top + drawH)
        }
    }

    fun toNorm(pos: Offset): Offset {
        if (imageRect.width <= 1f || imageRect.height <= 1f) return Offset(0.5f, 0.5f)
        val nx = ((pos.x - imageRect.left) / imageRect.width).coerceIn(0.005f, 0.995f)
        val ny = ((pos.y - imageRect.top) / imageRect.height).coerceIn(0.005f, 0.995f)
        return Offset(nx, ny)
    }

    fun toScreen(pt: NormPoint): Offset = Offset(
        imageRect.left + pt.x * imageRect.width,
        imageRect.top + pt.y * imageRect.height
    )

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
                    x = (p.x + dx * weight).coerceIn(0.005f, 0.995f),
                    y = (p.y + dy * weight).coerceIn(0.005f, 0.995f)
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
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(imageRect) {
                        detectTapGestures { tapOffset ->
                            val norm = toNorm(tapOffset)
                            if (currentAddMode) {
                                insertPointOnNearestEdge(norm)
                                return@detectTapGestures
                            }
                            val m = currentMesh
                            var found: Pair<EdgeSide, String>? = null
                            for (side in EdgeSide.entries) {
                                for (pt in m.pointsForSide(side)) {
                                    val sp = toScreen(pt)
                                    if (hypot(sp.x - tapOffset.x, sp.y - tapOffset.y) < 44f) {
                                        found = side to pt.id
                                        break
                                    }
                                }
                                if (found != null) break
                            }
                            selectedNode = found
                        }
                    }
                    .pointerInput(imageRect, sourceBitmap) {
                        detectDragGestures(
                            onDragStart = { start ->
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
                                if (bestHandle is ActiveHandle.EdgeNode) {
                                    val node = bestHandle as ActiveHandle.EdgeNode
                                    selectedNode = node.side to node.id
                                } else if (bestHandle is ActiveHandle.Corner) {
                                    selectedNode = null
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
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                                lastLockedMagnetPos = null
                            },
                            onDragCancel = {
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                                lastLockedMagnetPos = null
                            },
                            onDrag = { change, _ ->
                                val handle = activeHandle ?: return@detectDragGestures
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

                                // Query orientation-aware paper-contrast Magnet Engine for BOTH Magnet ON and Manual OFF modes!
                                val snap = NativeScannerEngine.snapPointToEdge(
                                    bitmap = sourceBitmap,
                                    normX = rawNorm.x,
                                    normY = rawNorm.y,
                                    handleType = handleTypeFor(handle),
                                    radiusNorm = if (currentMagnetEnabled) 0.064f else 0.028f,
                                    edgeDirX = edgeDirX,
                                    edgeDirY = edgeDirY
                                )

                                val isLockedOnEdge: Boolean
                                val rawTargetNorm: Offset
                                if (currentMagnetEnabled) {
                                    val prevLocked = lastLockedMagnetPos
                                    if (snap.snapped) {
                                        isLockedOnEdge = true
                                        val candidate = Offset(snap.x, snap.y)
                                        // Smooth hysteresis damping avoids micro-jitter when locked along an edge
                                        rawTargetNorm = if (prevLocked != null &&
                                            hypot(candidate.x - prevLocked.x, candidate.y - prevLocked.y) < 0.012f
                                        ) {
                                            Offset(
                                                x = (prevLocked.x * 0.45f + candidate.x * 0.55f).coerceIn(0.005f, 0.995f),
                                                y = (prevLocked.y * 0.45f + candidate.y * 0.55f).coerceIn(0.005f, 0.995f)
                                            )
                                        } else {
                                            candidate
                                        }
                                        lastLockedMagnetPos = rawTargetNorm
                                    } else if (prevLocked != null &&
                                        hypot(rawNorm.x - prevLocked.x, rawNorm.y - prevLocked.y) < 0.018f
                                    ) {
                                        // Sticky magnetic hold inside release threshold prevents snap <-> unsnap flicker
                                        isLockedOnEdge = true
                                        rawTargetNorm = prevLocked
                                    } else {
                                        isLockedOnEdge = false
                                        rawTargetNorm = rawNorm
                                        lastLockedMagnetPos = null
                                    }
                                } else {
                                    // Manual Mode (Magnet OFF): never pull the user's finger,
                                    // but highlight GREEN whenever manual placement hits a true paper edge!
                                    rawTargetNorm = rawNorm
                                    isLockedOnEdge = snap.alignedOnEdge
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
                                        // Project snap onto perpendicular line through user's drag progress along segment
                                        val nx = -dy / segLen
                                        val ny = dx / segLen
                                        val userT = (((rawNorm.x - prevPt.x) * dx + (rawNorm.y - prevPt.y) * dy) / (segLen * segLen))
                                            .coerceIn(0.12f, 0.88f)
                                        val baseX = prevPt.x + dx * userT
                                        val baseY = prevPt.y + dy * userT
                                        val perpDist = (rawTargetNorm.x - baseX) * nx + (rawTargetNorm.y - baseY) * ny
                                        val projX = (baseX + nx * perpDist).coerceIn(0.005f, 0.995f)
                                        val projY = (baseY + ny * perpDist).coerceIn(0.005f, 0.995f)
                                        Offset(
                                            x = (projX * 0.72f + rawTargetNorm.x * 0.28f).coerceIn(0.005f, 0.995f),
                                            y = (projY * 0.72f + rawTargetNorm.y * 0.28f).coerceIn(0.005f, 0.995f)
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
                if (imageRect.width <= 0f) return@Canvas
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(imageRect.left.roundToInt(), imageRect.top.roundToInt()),
                    dstSize = IntSize(imageRect.width.roundToInt(), imageRect.height.roundToInt())
                )

                val polyPath = Path()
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

                // Soft outside-crop dimming (deepens smoothly during Dewarp & Next to highlight the cropped page)
                val outsideAlpha = if (applying) 0.74f else 0.34f
                clipPath(polyPath, clipOp = ClipOp.Difference) {
                    drawRect(
                        color = Color(0xFF04070D).copy(alpha = outsideAlpha),
                        topLeft = Offset(imageRect.left, imageRect.top),
                        size = Size(imageRect.width, imageRect.height)
                    )
                }

                drawPath(
                    path = polyPath,
                    color = animatedBorderColor.copy(alpha = if (applying) 0.22f else 0.11f)
                )
                drawPath(
                    path = polyPath,
                    color = animatedBorderColor,
                    style = Stroke(width = if (applying) 5.5f else 4.2f)
                )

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

            // Live Top Status Pill: AI Scanning Sweep / AI Dewarping / Emerald Edge Lock Confirmation
            val statusVisible = isBusyScanning || edgeAlignedNow || justCompletedAiScan || alignedCorners.size == 4
            val statusColor = when {
                applying -> LumenEmerald.copy(alpha = 0.94f)
                scanningEdges -> glossPalette.accentDeep.copy(alpha = 0.94f)
                else -> LumenEmerald.copy(alpha = 0.92f)
            }
            val statusText = when {
                applying -> "AI Dewarping & Enhancing…"
                scanningEdges -> "AI Scanning Paper Contours…"
                justCompletedAiScan -> "AI Locked · ${mesh.totalPointCount} pts"
                magnetEnabled -> "Edge Snapped"
                else -> "Edge Aligned"
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = statusVisible,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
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
                            drawImage(
                                image = imageBitmap,
                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
                            )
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
        }

        // Ergonomic Glossy Bottom Thumb-Zone Control Deck
        var showModePopup by remember { mutableStateOf(false) }
        val isPure4Flat = currentMesh.totalPointCount == 4
        val activeModeLabel = when {
            isFullFrame -> "Full"
            isPure4Flat -> "4-Pt"
            else -> "Smart"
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
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Zero-Clipping Primary Bar: AI Scan | Mode ▴ (Crop Modes) | + Pt | Magnet | Rotate | Del
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. AI Scan
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(glossPalette.accent.copy(alpha = if (darkTheme) 0.14f else 0.10f))
                            .border(1.dp, glossPalette.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .clickable(enabled = !isBusyScanning) {
                                selectedNode = null
                                alignedCorners = emptySet()
                                isFullFrame = false
                                addPointMode = false
                                onAutoDetect()
                            }
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = "AI Scan",
                            tint = glossPalette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "AI",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    // 2. Crop Mode List-Up Popup (ONLY Crop Geometry Modes: AI Auto Curve / 4-Point Flat / Full Frame)
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (showModePopup) glossPalette.navPillFill
                                    else glossPalette.accent.copy(alpha = if (darkTheme) 0.10f else 0.08f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showModePopup) glossPalette.navPillBorder
                                    else glossPalette.rimTop.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable(enabled = !isBusyScanning) { showModePopup = true }
                                .padding(horizontal = 9.dp, vertical = 7.dp),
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
                            modifier = Modifier.width(236.dp)
                        ) {
                            CropModePopupItem(
                                icon = Icons.Default.AutoFixHigh,
                                title = "AI Smart Fit",
                                subtitle = "Straight on flat edges · curves only where bent",
                                selected = !isFullFrame && !isPure4Flat,
                                accent = glossPalette.accent,
                                onClick = {
                                    showModePopup = false
                                    selectedNode = null
                                    alignedCorners = emptySet()
                                    isFullFrame = false
                                    addPointMode = false
                                    onAutoDetect()
                                }
                            )
                            CropModePopupItem(
                                icon = Icons.Default.CropDin,
                                title = "4-Point Flat",
                                subtitle = "Straight 4 corners for flat sheets",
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

                    // 3. Add Point (Outside right on the main bar!)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (addPointMode) LumenEmerald.copy(alpha = 0.22f)
                                else Color.Transparent
                            )
                            .border(
                                width = 1.dp,
                                color = if (addPointMode) LumenEmerald
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable(enabled = !isBusyScanning) { addPointMode = !addPointMode }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Add Point",
                            tint = if (addPointMode) LumenEmerald else glossPalette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (addPointMode) "Tap" else "Pt",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (addPointMode) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    // 4. Edge Magnet Toggle (Outside right on the main bar!)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (magnetEnabled) LumenEmerald.copy(alpha = 0.18f)
                                else Color.Transparent
                            )
                            .border(
                                width = 1.dp,
                                color = if (magnetEnabled) LumenEmerald.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable(enabled = !isBusyScanning) { onMagnetToggle(!magnetEnabled) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.GpsFixed,
                            contentDescription = if (magnetEnabled) "Magnet On" else "Magnet Off",
                            tint = if (magnetEnabled) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Mag",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (magnetEnabled) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (magnetEnabled) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    // 5. Rotate (Always visible, zero clipping!)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable(enabled = !isBusyScanning) { onRotate() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.RotateRight,
                            contentDescription = "Rotate 90°",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // 6. Contextual Delete when a curve point is selected
                    if (selectedNode != null) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(LumenRose.copy(alpha = 0.16f))
                                .border(1.dp, LumenRose.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val (side, id) = selectedNode!!
                                    currentOnRecordCheckpoint("Delete Crop Point")
                                    currentOnMeshChange(
                                        currentMesh.updateSide(
                                            side,
                                            currentMesh.pointsForSide(side).filterNot { it.id == id }
                                        )
                                    )
                                    selectedNode = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete point", tint = LumenRose, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Bottom Action Row: Undo / Redo / [- N pts +] AI Stepper + Dewarp & Next
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            enabled = canUndo && !isBusyScanning && !steppingPoint,
                            onClick = {
                                selectedNode = null
                                alignedCorners = emptySet()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUndo()
                            },
                            modifier = Modifier.size(32.dp)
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
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                        }
                        val hasCurvedBends = remember(mesh) {
                            val c = mesh.corners
                            if (c.size != 4) false else {
                                EdgeSide.entries.any { side ->
                                    val pts = mesh.pointsForSide(side)
                                    if (pts.size > 1) true
                                    else if (pts.size == 1) {
                                        val (a, b) = when (side) {
                                            EdgeSide.TOP -> c[0] to c[1]
                                            EdgeSide.RIGHT -> c[1] to c[2]
                                            EdgeSide.BOTTOM -> c[2] to c[3]
                                            EdgeSide.LEFT -> c[3] to c[0]
                                        }
                                        val vx = b.x - a.x
                                        val vy = b.y - a.y
                                        val len = max(1e-4f, hypot(vx, vy))
                                        val p = pts[0]
                                        kotlin.math.abs((p.x - a.x) * vy - (p.y - a.y) * vx) / len > 0.004f
                                    } else false
                                }
                            }
                        }
                        val modeTag = when {
                            mesh.totalPointCount > 20 -> "Manual"
                            hasCurvedBends -> "AI Curve"
                            mesh.totalPointCount >= 8 -> "AI Smart"
                            else -> "Flat"
                        }
                        val canRemovePt = !isBusyScanning && !steppingPoint && currentMesh.totalPointCount > 4
                        val canAddPt = !isBusyScanning && !steppingPoint && currentMesh.totalPointCount < 28
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(start = 2.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (darkTheme) Color.White.copy(alpha = 0.08f)
                                    else Color.Black.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (hasCurvedBends) LumenEmerald.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(50)
                                )
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        ) {
                            IconButton(
                                enabled = canRemovePt,
                                onClick = {
                                    val updated = NativeScannerEngine.removeLeastImportantEdgePoint(currentMesh)
                                    if (updated != currentMesh) {
                                        currentOnRecordCheckpoint("Remove AI Point")
                                        selectedNode = null
                                        isFullFrame = false
                                        currentOnMeshChange(updated)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Remove,
                                    contentDescription = "Decrease AI edge point",
                                    tint = if (canRemovePt) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = "${mesh.totalPointCount} pts",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = modeTag,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = if (hasCurvedBends) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                enabled = canAddPt,
                                onClick = {
                                    val snapshot = currentMesh
                                    steppingPoint = true
                                    scope.launch {
                                        val result = withContext(Dispatchers.Default) {
                                            NativeScannerEngine.addSmartAiEdgePoint(sourceBitmap, snapshot)
                                        }
                                        steppingPoint = false
                                        if (result != null) {
                                            currentOnRecordCheckpoint("Add AI Point")
                                            isFullFrame = false
                                            currentOnMeshChange(result.first)
                                            selectedNode = result.second
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Add smart AI edge point",
                                    tint = if (canAddPt) glossPalette.accent
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onApply,
                        enabled = !isBusyScanning && !steppingPoint,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (applying) " Processing…" else " Dewarp & Next", color = Color.White, maxLines = 1)
                    }
                }
            }
        }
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

// Per-Segment Hybrid Straight/Curve Hermite matching C++ NormalCurveEdge & evalBoundaryCurve pixel-for-pixel:
// Curved arcs (e.g. TL->1->2->3) render silky PCHIP Hermite while long unsubdivided inclined runs (e.g. 3->TR)
// render as exact razor-straight lines with zero spline wave or overshoot.
private fun sampleEdgeCurve(mesh: EdgeMesh, side: EdgeSide, samples: Int): List<Offset> {
    val c = mesh.corners
    val ctrl = when (side) {
        EdgeSide.TOP -> listOf(c[0]) + mesh.topPoints + listOf(c[1])
        EdgeSide.RIGHT -> listOf(c[1]) + mesh.rightPoints + listOf(c[2])
        EdgeSide.BOTTOM -> listOf(c[2]) + mesh.bottomPoints + listOf(c[3])
        EdgeSide.LEFT -> listOf(c[3]) + mesh.leftPoints + listOf(c[0])
    }
    val n = ctrl.size
    if (n <= 2) return ctrl.map { Offset(it.x, it.y) }

    val segCount = n - 1
    val ds = FloatArray(segCount)
    var totalLen = 0f
    for (i in 0 until segCount) {
        val len = max(1e-5f, hypot(ctrl[i + 1].x - ctrl[i].x, ctrl[i + 1].y - ctrl[i].y))
        ds[i] = len
        totalLen += len
    }
    if (totalLen < 1e-5f) return ctrl.map { Offset(it.x, it.y) }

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

    // Identify straight sub-segments matching C++ NormalCurveEdge (long unsubdivided runs stay 100% straight!)
    val isLinear = BooleanArray(segCount)
    if (n >= 4) {
        for (i in 0 until segCount) {
            var minAdjH = 1f
            if (i > 0) minAdjH = min(minAdjH, h[i - 1])
            if (i + 1 < segCount) minAdjH = min(minAdjH, h[i + 1])
            if (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdjH)) {
                isLinear[i] = true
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

    return (0..samples).map { step ->
        val t = (step.toFloat() / samples).coerceIn(0f, 1f)
        var seg = segCount - 1
        for (i in 0 until segCount) {
            if (t <= s[i + 1]) {
                seg = i
                break
            }
        }
        val span = max(1e-5f, s[seg + 1] - s[seg])
        val u = ((t - s[seg]) / span).coerceIn(0f, 1f)

        if (isLinear[seg]) {
            Offset(
                x = ctrl[seg].x + (ctrl[seg + 1].x - ctrl[seg].x) * u,
                y = ctrl[seg].y + (ctrl[seg + 1].y - ctrl[seg].y) * u
            )
        } else {
            val u2 = u * u
            val u3 = u2 * u
            val h00 = 2f * u3 - 3f * u2 + 1f
            val h10 = (u3 - 2f * u2 + u) * span
            val h01 = -2f * u3 + 3f * u2
            val h11 = (u3 - u2) * span
            val x = h00 * ctrl[seg].x + h10 * tx[seg] + h01 * ctrl[seg + 1].x + h11 * tx[seg + 1]
            val y = h00 * ctrl[seg].y + h10 * ty[seg] + h01 * ctrl[seg + 1].y + h11 * ty[seg + 1]
            Offset(x, y)
        }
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

