package com.lumenscan.app.ui.components

import android.graphics.Bitmap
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
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

// Precision Multi-Point Crop Editor with bottom thumb-zone controls and magnetic edge snapping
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
    var magnetSnappedNow by remember { mutableStateOf(false) }
    var lastSnapTickTime by remember { mutableStateOf(0L) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val undoStack = remember { mutableStateListOf<EdgeMesh>() }
    val redoStack = remember { mutableStateListOf<EdgeMesh>() }

    // Keep latest state references inside pointerInput without resetting ongoing drag gestures
    val currentMesh by rememberUpdatedState(mesh)
    val currentOnMeshChange by rememberUpdatedState(onMeshChange)
    val currentAddMode by rememberUpdatedState(addPointMode)
    val currentMagnetEnabled by rememberUpdatedState(magnetEnabled)

    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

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
        val nx = ((pos.x - imageRect.left) / imageRect.width).coerceIn(0.01f, 0.99f)
        val ny = ((pos.y - imageRect.top) / imageRect.height).coerceIn(0.01f, 0.99f)
        return Offset(nx, ny)
    }

    fun toScreen(pt: NormPoint): Offset = Offset(
        imageRect.left + pt.x * imageRect.width,
        imageRect.top + pt.y * imageRect.height
    )

    // Inserts a new curve control point on the nearest edge side sorted along that edge
    fun insertPointOnNearestEdge(norm: Offset) {
        val m = currentMesh
        pushUndoSnapshot(m)
        val sides = EdgeSide.entries
        var bestSide = EdgeSide.TOP
        var bestDist = Float.MAX_VALUE
        for (side in sides) {
            val curve = sampleEdgeCurve(m, side, 20)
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
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Large Top Interactive Crop Canvas (takes full remaining height above thumb controls)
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
                                    if (hypot(sp.x - tapOffset.x, sp.y - tapOffset.y) < 42f) {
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
                                var bestDist = 76f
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
                                    magnetSnappedNow = false
                                }
                            },
                            onDragEnd = {
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                magnetSnappedNow = false
                            },
                            onDragCancel = {
                                activeHandle = null
                                loupeNorm = null
                                pointerScreenPos = null
                                magnetSnappedNow = false
                            },
                            onDrag = { change, _ ->
                                val handle = activeHandle ?: return@detectDragGestures
                                change.consume()
                                val pos = change.position
                                val rawNorm = toNorm(pos)

                                // Apply native magnetic edge snap when Magnet mode is active
                                val finalNorm = if (currentMagnetEnabled) {
                                    val snap = NativeScannerEngine.snapPointToEdge(
                                        bitmap = sourceBitmap,
                                        normX = rawNorm.x,
                                        normY = rawNorm.y,
                                        radiusNorm = 0.042f
                                    )
                                    if (snap.snapped) {
                                        val now = System.currentTimeMillis()
                                        if (!magnetSnappedNow && now - lastSnapTickTime > 260L) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            lastSnapTickTime = now
                                        }
                                        magnetSnappedNow = true
                                        Offset(snap.x, snap.y)
                                    } else {
                                        magnetSnappedNow = false
                                        rawNorm
                                    }
                                } else {
                                    magnetSnappedNow = false
                                    rawNorm
                                }

                                loupeNorm = finalNorm
                                pointerScreenPos = pos
                                isFullFrame = false

                                val m = currentMesh
                                when (handle) {
                                    is ActiveHandle.Corner -> {
                                        val nextCorners = m.corners.toMutableList()
                                        nextCorners[handle.index] = nextCorners[handle.index].copy(
                                            x = finalNorm.x,
                                            y = finalNorm.y
                                        )
                                        currentOnMeshChange(m.copy(corners = nextCorners))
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
                    val pts = sampleEdgeCurve(mesh, side, 20)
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

                val borderTint = if (magnetSnappedNow) LumenEmerald else LumenSky
                drawPath(path = polyPath, color = borderTint.copy(alpha = 0.14f))
                drawPath(path = polyPath, color = borderTint, style = Stroke(width = 4f))

                // Custom edge nodes
                for (side in EdgeSide.entries) {
                    for (pt in mesh.pointsForSide(side)) {
                        val sp = toScreen(pt)
                        val isSelected = selectedNode?.first == side && selectedNode?.second == pt.id
                        drawCircle(
                            color = if (isSelected) LumenRose else LumenCyan,
                            radius = if (isSelected) 16f else 13f,
                            center = sp
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isSelected) 16f else 13f,
                            center = sp,
                            style = Stroke(width = 3f)
                        )
                    }
                }

                // 4 Primary Corners
                mesh.corners.forEach { pt ->
                    val sp = toScreen(pt)
                    drawCircle(color = if (magnetSnappedNow) LumenEmerald else LumenSkyDeep, radius = 19f, center = sp)
                    drawCircle(color = Color.White, radius = 19f, center = sp, style = Stroke(width = 4f))
                    drawCircle(color = Color.White, radius = 5f, center = sp)
                }
            }

            // Floating Zoom Magnifier Loupe (green ring indicates magnetic edge lock)
            val norm = loupeNorm
            val finger = pointerScreenPos
            if (norm != null && finger != null && canvasSize.width > 0 && canvasSize.height > 0) {
                val loupeSizeDp = 124.dp
                val loupeSizePx = with(density) { loupeSizeDp.toPx() }
                val gapPx = with(density) { 64.dp.toPx() }
                val padPx = with(density) { 12.dp.toPx() }

                val rawX = (finger.x - loupeSizePx * 0.5f)
                    .coerceIn(padPx, max(padPx, canvasSize.width - loupeSizePx - padPx))
                val aboveY = finger.y - loupeSizePx - gapPx
                val rawY = if (aboveY >= padPx) {
                    aboveY
                } else {
                    (finger.y + gapPx).coerceAtMost(max(padPx, canvasSize.height - loupeSizePx - padPx))
                }

                val loupeAccent = if (magnetSnappedNow) LumenEmerald else LumenSky

                Box(
                    modifier = Modifier
                        .offset { IntOffset(rawX.roundToInt(), rawY.roundToInt()) }
                        .size(loupeSizeDp)
                        .shadow(14.dp, CircleShape)
                        .clip(CircleShape)
                        .border(3.dp, loupeAccent, CircleShape)
                        .background(Color(0xFF070A10))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val zoom = 2.7f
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
                            color = loupeAccent.copy(alpha = 0.4f),
                            radius = 12f,
                            center = Offset(midX, midY),
                            style = Stroke(width = 2f)
                        )
                        drawLine(loupeAccent, Offset(midX - 20f, midY), Offset(midX + 20f, midY), 2.5f)
                        drawLine(loupeAccent, Offset(midX, midY - 20f), Offset(midX, midY + 20f), 2.5f)
                    }
                }
            }
        }

        // Ergonomic Bottom Thumb-Zone Control Deck
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Scrollable tool chips row
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Magnet Edge Snap Toggle
                    FilterChip(
                        selected = magnetEnabled,
                        onClick = { onMagnetToggle(!magnetEnabled) },
                        label = { Text(if (magnetEnabled) "Magnet On" else "Magnet Off", maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.GpsFixed,
                                contentDescription = null,
                                tint = if (magnetEnabled) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )

                    // 1-Tap All / Auto Edge Toggle
                    OutlinedButton(
                        onClick = {
                            pushUndoSnapshot(currentMesh)
                            selectedNode = null
                            if (!isFullFrame) {
                                isFullFrame = true
                                currentOnMeshChange(EdgeMesh.fullFrame())
                            } else {
                                isFullFrame = false
                                onAutoDetect()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            if (isFullFrame) Icons.Default.DocumentScanner else Icons.Default.CropFree,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(if (isFullFrame) " Auto" else " All", maxLines = 1)
                    }

                    // Explicit Auto Detect Re-run
                    OutlinedButton(
                        onClick = {
                            pushUndoSnapshot(currentMesh)
                            selectedNode = null
                            isFullFrame = false
                            onAutoDetect()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Auto Edges", maxLines = 1)
                    }

                    // Add Custom Edge Curve Point
                    FilterChip(
                        selected = addPointMode,
                        onClick = { addPointMode = !addPointMode },
                        label = { Text(if (addPointMode) "Tap Edge…" else "Add Point", maxLines = 1) },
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
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose, modifier = Modifier.size(16.dp))
                            Text(" Remove", color = LumenRose, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onRotate,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Rotate", maxLines = 1)
                    }
                }

                // Bottom Action Row: Undo / Redo / Points count + Primary Next/Dewarp CTA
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
                        Text(
                            text = "${mesh.totalPointCount} pts",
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

private fun sampleEdgeCurve(mesh: EdgeMesh, side: EdgeSide, samples: Int): List<Offset> {
    val c = mesh.corners
    val ctrl = when (side) {
        EdgeSide.TOP -> listOf(c[0]) + mesh.topPoints + listOf(c[1])
        EdgeSide.RIGHT -> listOf(c[1]) + mesh.rightPoints + listOf(c[2])
        EdgeSide.BOTTOM -> listOf(c[2]) + mesh.bottomPoints + listOf(c[3])
        EdgeSide.LEFT -> listOf(c[3]) + mesh.leftPoints + listOf(c[0])
    }
    if (ctrl.size <= 2) return ctrl.map { Offset(it.x, it.y) }

    val segLens = MutableList(ctrl.size) { 0f }
    var totalLen = 0f
    for (i in 1 until ctrl.size) {
        totalLen += hypot(ctrl[i].x - ctrl[i - 1].x, ctrl[i].y - ctrl[i - 1].y)
        segLens[i] = totalLen
    }
    if (totalLen < 1e-5f) return ctrl.map { Offset(it.x, it.y) }

    return (0..samples).map { step ->
        val target = (step.toFloat() / samples) * totalLen
        var idx = 0
        for (i in 0 until segLens.size - 1) {
            if (target >= segLens[i] && target <= segLens[i + 1]) {
                idx = i
                break
            }
        }
        val span = segLens[idx + 1] - segLens[idx]
        val t = if (span > 1e-5f) (target - segLens[idx]) / span else 0f
        val p0 = ctrl[max(0, idx - 1)]
        val p1 = ctrl[idx]
        val p2 = ctrl[min(ctrl.size - 1, idx + 1)]
        val p3 = ctrl[min(ctrl.size - 1, idx + 2)]
        val t2 = t * t
        val t3 = t2 * t
        val x = 0.5f * (2f * p1.x + (-p0.x + p2.x) * t + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3)
        val y = 0.5f * (2f * p1.y + (-p0.y + p2.y) * t + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3)
        Offset(x, y)
    }
}
