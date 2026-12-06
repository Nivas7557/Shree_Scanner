package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.EdgeSide
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenCyan
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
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
    onMagnetToggle: (Boolean) -> Unit,
    onMeshChange: (EdgeMesh) -> Unit,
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
    var lastSnapTickTime by remember { mutableLongStateOf(0L) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    // Tracks which corners (0..3) are verified aligned on a true paper edge so they stay glowing green
    var alignedCorners by remember(sourceBitmap) { mutableStateOf<Set<Int>>(emptySet()) }

    val undoStack = remember { mutableStateListOf<EdgeMesh>() }
    val redoStack = remember { mutableStateListOf<EdgeMesh>() }

    // Keep latest state references inside pointerInput without interrupting active drag gestures
    val currentMesh by rememberUpdatedState(mesh)
    val currentOnMeshChange by rememberUpdatedState(onMeshChange)
    val currentAddMode by rememberUpdatedState(addPointMode)
    val currentMagnetEnabled by rememberUpdatedState(magnetEnabled)

    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val animatedBorderColor by animateColorAsState(
        targetValue = if (edgeAlignedNow || alignedCorners.size == 4) LumenEmerald else LumenSky,
        animationSpec = tween(durationMillis = 180),
        label = "cropBorderAccent"
    )

    fun pushUndoSnapshot(snapshot: EdgeMesh) {
        undoStack.add(snapshot)
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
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
        pushUndoSnapshot(m)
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
                                    pushUndoSnapshot(m)
                                    val norm = toNorm(start)
                                    loupeNorm = norm
                                    pointerScreenPos = start
                                    edgeAlignedNow = false
                                }
                            },
                            onDragEnd = {
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                            },
                            onDragCancel = {
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                edgeAlignedNow = false
                            },
                            onDrag = { change, _ ->
                                val handle = activeHandle ?: return@detectDragGestures
                                change.consume()
                                val pos = change.position
                                val rawNorm = toNorm(pos)

                                // Query native directional paper-border engine for BOTH Magnet ON and Manual OFF modes!
                                val snap = NativeScannerEngine.snapPointToEdge(
                                    bitmap = sourceBitmap,
                                    normX = rawNorm.x,
                                    normY = rawNorm.y,
                                    handleType = handleTypeFor(handle),
                                    radiusNorm = if (currentMagnetEnabled) 0.052f else 0.028f
                                )

                                val isLockedOnEdge: Boolean
                                val finalNorm: Offset
                                if (currentMagnetEnabled) {
                                    if (snap.snapped) {
                                        isLockedOnEdge = true
                                        finalNorm = Offset(snap.x, snap.y)
                                    } else {
                                        isLockedOnEdge = false
                                        finalNorm = rawNorm
                                    }
                                } else {
                                    // Manual Mode (Magnet OFF): never pull the user's finger,
                                    // but highlight GREEN whenever manual placement hits a true paper edge!
                                    finalNorm = rawNorm
                                    isLockedOnEdge = snap.alignedOnEdge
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

                                val m = currentMesh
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

                drawPath(path = polyPath, color = animatedBorderColor.copy(alpha = 0.14f))
                drawPath(path = polyPath, color = animatedBorderColor, style = Stroke(width = 4.5f))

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
                    val fillColor = if (isGreen) LumenEmerald else LumenSkyDeep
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
            }

            // Live Top Status Pill: confirms green edge alignment in BOTH Magnet ON & Manual OFF modes
            androidx.compose.animation.AnimatedVisibility(
                visible = edgeAlignedNow || alignedCorners.size == 4,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(LumenEmerald.copy(alpha = 0.92f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (magnetEnabled) "Edge Snapped" else "Edge Aligned",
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

                val loupeAccent = if (edgeAlignedNow) LumenEmerald else LumenSky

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

        // Ergonomic Bottom Thumb-Zone Control Deck
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Clean horizontally scrollable tool strip (zero clipped labels)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = magnetEnabled,
                        onClick = { onMagnetToggle(!magnetEnabled) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LumenEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = LumenEmerald
                        ),
                        label = { Text(if (magnetEnabled) "Magnet On" else "Manual", maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.GpsFixed,
                                contentDescription = null,
                                tint = if (magnetEnabled) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )

                    OutlinedButton(
                        onClick = {
                            pushUndoSnapshot(currentMesh)
                            selectedNode = null
                            alignedCorners = emptySet()
                            if (!isFullFrame) {
                                isFullFrame = true
                                currentOnMeshChange(EdgeMesh.fullFrame())
                            } else {
                                isFullFrame = false
                                onAutoDetect()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            if (isFullFrame) Icons.Default.DocumentScanner else Icons.Default.CropFree,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(if (isFullFrame) " Auto" else " All", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            pushUndoSnapshot(currentMesh)
                            selectedNode = null
                            alignedCorners = emptySet()
                            isFullFrame = false
                            onAutoDetect()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(" Detect", maxLines = 1)
                    }

                    val hasCurves = currentMesh.totalPointCount > 4
                    FilterChip(
                        selected = hasCurves,
                        onClick = {
                            pushUndoSnapshot(currentMesh)
                            selectedNode = null
                            val c = currentMesh.corners
                            if (hasCurves) {
                                currentOnMeshChange(
                                    currentMesh.copy(
                                        topPoints = emptyList(),
                                        rightPoints = emptyList(),
                                        bottomPoints = emptyList(),
                                        leftPoints = emptyList()
                                    )
                                )
                            } else if (c.size == 4) {
                                currentOnMeshChange(
                                    currentMesh.copy(
                                        topPoints = listOf(NormPoint(x = (c[0].x + c[1].x) * 0.5f, y = (c[0].y + c[1].y) * 0.5f)),
                                        rightPoints = listOf(NormPoint(x = (c[1].x + c[2].x) * 0.5f, y = (c[1].y + c[2].y) * 0.5f)),
                                        bottomPoints = listOf(NormPoint(x = (c[2].x + c[3].x) * 0.5f, y = (c[2].y + c[3].y) * 0.5f)),
                                        leftPoints = listOf(NormPoint(x = (c[3].x + c[0].x) * 0.5f, y = (c[3].y + c[0].y) * 0.5f))
                                    )
                                )
                            }
                        },
                        label = { Text(if (hasCurves) "Straight" else "Curves", maxLines = 1) }
                    )

                    FilterChip(
                        selected = addPointMode,
                        onClick = { addPointMode = !addPointMode },
                        label = { Text(if (addPointMode) "Tap Edge…" else "Add Pt", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )

                    if (selectedNode != null) {
                        OutlinedButton(
                            onClick = {
                                val (side, id) = selectedNode!!
                                pushUndoSnapshot(currentMesh)
                                currentOnMeshChange(
                                    currentMesh.updateSide(
                                        side,
                                        currentMesh.pointsForSide(side).filterNot { it.id == id }
                                    )
                                )
                                selectedNode = null
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose, modifier = Modifier.size(15.dp))
                            Text(" Del", color = LumenRose, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onRotate,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(" Rotate", maxLines = 1)
                    }
                }

                // Bottom Action Row: Undo / Redo / Points count + Dewarp & Next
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
                            enabled = undoStack.isNotEmpty(),
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(currentMesh)
                                    val prev = undoStack.removeAt(undoStack.lastIndex)
                                    selectedNode = null
                                    currentOnMeshChange(prev)
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            enabled = redoStack.isNotEmpty(),
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(currentMesh)
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    selectedNode = null
                                    currentOnMeshChange(next)
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                        }
                        val ptTag = when {
                            mesh.totalPointCount > 20 -> "${mesh.totalPointCount} pts · Manual"
                            mesh.totalPointCount > 4 -> "${mesh.totalPointCount} pts · Hybrid"
                            else -> "4 pts · Flat"
                        }
                        Text(
                            text = ptTag,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    Button(
                        onClick = onApply,
                        enabled = !applying,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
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

// Arc-Length PCHIP-2D Hermite curve matching C++ evalBoundaryCurve pixel-for-pixel:
// Smoothly blends curved segments into straight sub-segments on the SAME edge without wave overshoot.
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

    val tx = computePchipSlopes1D(h, vx)
    val ty = computePchipSlopes1D(h, vy)

    for (k in 1 until n - 1) {
        val dot = ux[k - 1] * ux[k] + uy[k - 1] * uy[k]
        if (dot > 0.9986f) {
            tx[k] = 0.5f * (vx[k - 1] + vx[k])
            ty[k] = 0.5f * (vy[k - 1] + vy[k])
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
