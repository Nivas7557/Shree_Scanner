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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.EdgeSide
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenCyan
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

@Composable
fun CropMeshCanvas(
    sourceBitmap: Bitmap,
    mesh: EdgeMesh,
    darkTheme: Boolean,
    applying: Boolean,
    onMeshChange: (EdgeMesh) -> Unit,
    onAutoDetect: () -> Unit,
    onRotate: () -> Unit,
    onApply: () -> Unit
) {
    var addPointMode by remember { mutableStateOf(false) }
    var selectedNode by remember { mutableStateOf<Pair<EdgeSide, String>?>(null) }
    var activeHandle by remember { mutableStateOf<ActiveHandle?>(null) }
    var loupeNorm by remember { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }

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

    fun insertPointOnNearestEdge(norm: Offset) {
        val sides = EdgeSide.entries
        var bestSide = EdgeSide.TOP
        var bestDist = Float.MAX_VALUE
        for (side in sides) {
            val curve = sampleEdgeCurve(mesh, side, 20)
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
        val start = mesh.corners[startIdx]
        val end = mesh.corners[endIdx]
        val vx = end.x - start.x
        val vy = end.y - start.y
        val lenSq = max(1e-5f, vx * vx + vy * vy)
        fun projT(p: NormPoint) = ((p.x - start.x) * vx + (p.y - start.y) * vy) / lenSq

        val newPt = NormPoint(x = norm.x, y = norm.y)
        val updated = (mesh.pointsForSide(bestSide) + newPt).sortedBy { projT(it) }
        onMeshChange(mesh.updateSide(bestSide, updated))
        selectedNode = bestSide to newPt.id
        addPointMode = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onAutoDetect) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Auto Edges", maxLines = 1)
                    }
                    FilterChip(
                        selected = addPointMode,
                        onClick = { addPointMode = !addPointMode },
                        label = { Text(if (addPointMode) "Tap Edge…" else "Add Point", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    if (selectedNode != null) {
                        OutlinedButton(onClick = {
                            val (side, id) = selectedNode!!
                            onMeshChange(mesh.updateSide(side, mesh.pointsForSide(side).filterNot { it.id == id }))
                            selectedNode = null
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = LumenRose, modifier = Modifier.size(16.dp))
                            Text(" Remove", color = LumenRose, maxLines = 1)
                        }
                    }
                    OutlinedButton(onClick = {
                        selectedNode = null
                        onMeshChange(EdgeMesh.default4Point())
                    }) {
                        Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" 4-Corner", maxLines = 1)
                    }
                    OutlinedButton(onClick = onRotate) {
                        Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Rotate", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${mesh.totalPointCount} points · 4 corners, ${mesh.totalPointCount - 4} edge nodes",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onApply,
                        enabled = !applying,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (applying) " Processing…" else " Dewarp & Filter", maxLines = 1)
                    }
                }
            }
        }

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
                    .pointerInput(mesh, addPointMode, imageRect) {
                        detectTapGestures { tapOffset ->
                            val norm = toNorm(tapOffset)
                            if (addPointMode) {
                                insertPointOnNearestEdge(norm)
                                return@detectTapGestures
                            }
                            // Also allow tapping directly near any edge curve to add a custom point
                            for (side in EdgeSide.entries) {
                                val curve = sampleEdgeCurve(mesh, side, 20)
                                val minScreenDist = curve.minOf { pt ->
                                    val sp = toScreen(NormPoint(x = pt.x, y = pt.y))
                                    hypot(sp.x - tapOffset.x, sp.y - tapOffset.y)
                                }
                                if (minScreenDist < 28f) {
                                    insertPointOnNearestEdge(norm)
                                    return@detectTapGestures
                                }
                            }
                        }
                    }
                    .pointerInput(mesh, imageRect) {
                        detectDragGestures(
                            onDragStart = { start ->
                                var bestHandle: ActiveHandle? = null
                                var bestDist = 64f
                                mesh.corners.forEachIndexed { idx, pt ->
                                    val sp = toScreen(pt)
                                    val d = hypot(sp.x - start.x, sp.y - start.y)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestHandle = ActiveHandle.Corner(idx)
                                    }
                                }
                                for (side in EdgeSide.entries) {
                                    for (pt in mesh.pointsForSide(side)) {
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
                                    loupeNorm = toNorm(start)
                                }
                            },
                            onDragEnd = {
                                activeHandle = null
                                loupeNorm = null
                            },
                            onDragCancel = {
                                activeHandle = null
                                loupeNorm = null
                            },
                            onDrag = { change, _ ->
                                val handle = activeHandle ?: return@detectDragGestures
                                change.consume()
                                val norm = toNorm(change.position)
                                loupeNorm = norm
                                when (handle) {
                                    is ActiveHandle.Corner -> {
                                        val nextCorners = mesh.corners.toMutableList()
                                        nextCorners[handle.index] = nextCorners[handle.index].copy(
                                            x = norm.x,
                                            y = norm.y
                                        )
                                        onMeshChange(mesh.copy(corners = nextCorners))
                                    }
                                    is ActiveHandle.EdgeNode -> {
                                        val updated = mesh.pointsForSide(handle.side).map { p ->
                                            if (p.id == handle.id) p.copy(x = norm.x, y = norm.y) else p
                                        }
                                        onMeshChange(mesh.updateSide(handle.side, updated))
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

                drawPath(
                    path = polyPath,
                    color = LumenSky.copy(alpha = 0.14f)
                )
                drawPath(
                    path = polyPath,
                    color = LumenSky,
                    style = Stroke(width = 4f)
                )

                // Custom edge points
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
                    drawCircle(color = LumenSkyDeep, radius = 19f, center = sp)
                    drawCircle(color = Color.White, radius = 19f, center = sp, style = Stroke(width = 4f))
                    drawCircle(color = Color.White, radius = 5f, center = sp)
                }
            }

            // Live Zoom Magnifier Loupe
            val norm = loupeNorm
            if (norm != null) {
                val placeRight = norm.x < 0.35f && norm.y < 0.35f
                Box(
                    modifier = Modifier
                        .align(if (placeRight) Alignment.TopEnd else Alignment.TopStart)
                        .padding(14.dp)
                        .size(112.dp)
                        .clip(CircleShape)
                        .border(2.dp, LumenSky, CircleShape)
                        .background(Color.Black)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val zoomSample = (min(sourceBitmap.width, sourceBitmap.height) / 3.8f).roundToInt()
                            .coerceAtLeast(40)
                        val cx = (norm.x * sourceBitmap.width).roundToInt()
                        val cy = (norm.y * sourceBitmap.height).roundToInt()
                        val srcLeft = (cx - zoomSample / 2).coerceIn(0, max(0, sourceBitmap.width - zoomSample))
                        val srcTop = (cy - zoomSample / 2).coerceIn(0, max(0, sourceBitmap.height - zoomSample))

                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset(srcLeft, srcTop),
                            srcSize = IntSize(
                                min(zoomSample, sourceBitmap.width - srcLeft),
                                min(zoomSample, sourceBitmap.height - srcTop)
                            ),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        )

                        val midX = size.width * 0.5f
                        val midY = size.height * 0.5f
                        drawLine(
                            color = LumenSky,
                            start = Offset(midX - 18f, midY),
                            end = Offset(midX + 18f, midY),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                        )
                        drawLine(
                            color = LumenSky,
                            start = Offset(midX, midY - 18f),
                            end = Offset(midX, midY + 18f),
                            strokeWidth = 2.5f
                        )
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
