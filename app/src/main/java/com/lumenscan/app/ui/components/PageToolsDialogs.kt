package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.OcrHelper
import com.lumenscan.app.utils.OcrLayoutResult
import com.lumenscan.app.utils.OcrOutputFormat
import com.lumenscan.app.utils.OcrScript
import com.lumenscan.app.utils.ScanStorage
import com.lumenscan.app.utils.SmartAutoProfile
import com.lumenscan.app.utils.TeluguTesseractEngine
import kotlinx.coroutines.launch
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.Download
import kotlin.math.min
import kotlin.math.roundToInt

private data class DrawStroke(
    val points: List<Offset>,
    val isBlackMask: Boolean,
    val radiusNorm: Float
)

// E-Signature Tool: lets user draw/reuse a transparent signature and drag+scale it onto the scan
@Composable
fun SignatureStampDialog(
    pageBitmap: Bitmap,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onApplyStampedBitmap: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    var savedSig by remember { mutableStateOf(ScanStorage.loadSignatureBitmap(context)) }
    var drawingNewSig by remember { mutableStateOf(savedSig == null) }
    var useBlueInk by remember { mutableStateOf(true) }

    // Stroke lists stored in normalized 0..1 signature pad coordinates
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    // Placement coordinates on the target page (normalized 0..1)
    var sigCenterX by remember { mutableFloatStateOf(0.72f) }
    var sigCenterY by remember { mutableFloatStateOf(0.82f) }
    var sigWidthFrac by remember { mutableFloatStateOf(0.32f) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    val pageImg = remember(pageBitmap) { pageBitmap.asImageBitmap() }

    // Renders drawn finger strokes into a crisp transparent PNG bitmap and saves for future reuse
    fun buildSignatureFromStrokes(): Bitmap? {
        if (strokes.isEmpty()) return null
        val w = 720
        val h = 280
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = if (useBlueInk) AndroidColor.rgb(18, 52, 168) else AndroidColor.rgb(18, 22, 30)
            style = AndroidPaint.Style.STROKE
            strokeWidth = 9f
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
        }
        for (pts in strokes) {
            if (pts.size < 2) continue
            val path = AndroidPath()
            path.moveTo(pts.first().x * w, pts.first().y * h)
            for (i in 1 until pts.size) {
                path.lineTo(pts[i].x * w, pts[i].y * h)
            }
            canvas.drawPath(path, paint)
        }
        ScanStorage.saveSignatureBitmap(context, bmp)
        return bmp
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (drawingNewSig) "Draw E-Signature" else "Place Signature on Page",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    if (drawingNewSig) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = useBlueInk,
                                onClick = { useBlueInk = true },
                                label = { Text("Blue Ink") }
                            )
                            FilterChip(
                                selected = !useBlueInk,
                                onClick = { useBlueInk = false },
                                label = { Text("Black Ink") }
                            )
                            OutlinedButton(onClick = { strokes.clear() }) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Clear")
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .border(2.dp, LumenSky, RoundedCornerShape(16.dp))
                                .onSizeChanged { padSize = it }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            if (padSize.width > 0 && padSize.height > 0) {
                                                activeStroke = listOf(Offset(start.x / padSize.width, start.y / padSize.height))
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            if (padSize.width > 0 && padSize.height > 0) {
                                                val p = Offset(
                                                    (change.position.x / padSize.width).coerceIn(0f, 1f),
                                                    (change.position.y / padSize.height).coerceIn(0f, 1f)
                                                )
                                                activeStroke = activeStroke + p
                                            }
                                        },
                                        onDragEnd = {
                                            if (activeStroke.size >= 2) strokes.add(activeStroke)
                                            activeStroke = emptyList()
                                        },
                                        onDragCancel = { activeStroke = emptyList() }
                                    )
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val inkColor = if (useBlueInk) Color(0xFF1234A8) else Color(0xFF12161E)
                                val all = strokes + if (activeStroke.isNotEmpty()) listOf(activeStroke) else emptyList()
                                for (pts in all) {
                                    if (pts.size < 2) continue
                                    val path = Path()
                                    path.moveTo(pts.first().x * size.width, pts.first().y * size.height)
                                    for (i in 1 until pts.size) {
                                        path.lineTo(pts[i].x * size.width, pts[i].y * size.height)
                                    }
                                    drawPath(
                                        path = path,
                                        color = inkColor,
                                        style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                            if (strokes.isEmpty() && activeStroke.isEmpty()) {
                                Text(
                                    text = "Sign here with your finger",
                                    color = Color(0xFF94A3B8),
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (savedSig != null) {
                                OutlinedButton(
                                    onClick = { drawingNewSig = false },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Use Saved")
                                }
                            }
                            Button(
                                enabled = strokes.isNotEmpty(),
                                onClick = {
                                    val built = buildSignatureFromStrokes()
                                    if (built != null) {
                                        savedSig = built
                                        drawingNewSig = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Save & Place", color = Color.White)
                            }
                        }
                    } else {
                        val sigBmp = savedSig
                        val sigImg = remember(sigBmp) { sigBmp?.asImageBitmap() }

                        Text(
                            text = "Drag on the document to position your signature.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (darkTheme) Color(0xFF05070C) else Color(0xFFE2E8F0))
                                .onSizeChanged { previewSize = it }
                                .pointerInput(previewSize) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        if (previewSize.width > 0 && previewSize.height > 0) {
                                            sigCenterX = (sigCenterX + drag.x / previewSize.width).coerceIn(0.1f, 0.9f)
                                            sigCenterY = (sigCenterY + drag.y / previewSize.height).coerceIn(0.1f, 0.9f)
                                        }
                                    }
                                }
                        ) {
                            val stampAccent = LumenSky
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val scale = min(size.width / pageBitmap.width, size.height / pageBitmap.height)
                                val drawW = pageBitmap.width * scale
                                val drawH = pageBitmap.height * scale
                                val left = (size.width - drawW) * 0.5f
                                val top = (size.height - drawH) * 0.5f
                                drawImage(
                                    image = pageImg,
                                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                    dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt())
                                )
                                if (sigImg != null && sigBmp != null) {
                                    val sw = drawW * sigWidthFrac
                                    val sh = sw * (sigBmp.height.toFloat() / sigBmp.width.toFloat())
                                    val sx = left + sigCenterX * drawW - sw * 0.5f
                                    val sy = top + sigCenterY * drawH - sh * 0.5f
                                    drawImage(
                                        image = sigImg,
                                        dstOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
                                        dstSize = IntSize(sw.roundToInt(), sh.roundToInt())
                                    )
                                    drawRect(
                                        color = stampAccent,
                                        topLeft = Offset(sx, sy),
                                        size = androidx.compose.ui.geometry.Size(sw, sh),
                                        style = Stroke(width = 2.5f)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Size", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = sigWidthFrac,
                                onValueChange = { sigWidthFrac = it },
                                valueRange = 0.14f..0.60f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    strokes.clear()
                                    drawingNewSig = true
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Redraw")
                            }
                            Button(
                                enabled = sigBmp != null,
                                onClick = {
                                    val sig = sigBmp ?: return@Button
                                    val out = pageBitmap.copy(Bitmap.Config.ARGB_8888, true)
                                    val canvas = AndroidCanvas(out)
                                    val sw = out.width * sigWidthFrac
                                    val sh = sw * (sig.height.toFloat() / sig.width.toFloat())
                                    val left = sigCenterX * out.width - sw * 0.5f
                                    val top = sigCenterY * out.height - sh * 0.5f
                                    canvas.drawBitmap(
                                        sig,
                                        null,
                                        RectF(left, top, left + sw, top + sh),
                                        AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)
                                    )
                                    onApplyStampedBitmap(out)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Stamp Page", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Whiteout / Redact Brush Tool: cleanly erases stray edge smudges (white) or masks private numbers (black)
@Composable
fun WhiteoutRedactDialog(
    pageBitmap: Bitmap,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onApplyEditedBitmap: (Bitmap) -> Unit
) {
    var isBlackMask by remember { mutableStateOf(false) }
    var brushRadiusNorm by remember { mutableFloatStateOf(0.025f) }
    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var activePts by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val pageImg = remember(pageBitmap) { pageBitmap.asImageBitmap() }

    val imgRect = remember(canvasSize, pageBitmap.width, pageBitmap.height) {
        if (canvasSize.width == 0 || canvasSize.height == 0) Rect.Zero
        else {
            val scale = min(canvasSize.width.toFloat() / pageBitmap.width, canvasSize.height.toFloat() / pageBitmap.height)
            val dw = pageBitmap.width * scale
            val dh = pageBitmap.height * scale
            val left = (canvasSize.width - dw) * 0.5f
            val top = (canvasSize.height - dh) * 0.5f
            Rect(left, top, left + dw, top + dh)
        }
    }

    fun toNorm(pos: Offset): Offset {
        if (imgRect.width <= 1f || imgRect.height <= 1f) return Offset(0.5f, 0.5f)
        return Offset(
            ((pos.x - imgRect.left) / imgRect.width).coerceIn(0f, 1f),
            ((pos.y - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Whiteout & Privacy Redact",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !isBlackMask,
                            onClick = { isBlackMask = false },
                            label = { Text("Whiteout") }
                        )
                        FilterChip(
                            selected = isBlackMask,
                            onClick = { isBlackMask = true },
                            label = { Text("Black Mask") }
                        )
                        IconButton(
                            enabled = strokes.isNotEmpty(),
                            onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (darkTheme) Color(0xFF05070C) else Color(0xFFE2E8F0))
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(imgRect) {
                                    detectDragGestures(
                                        onDragStart = { start -> activePts = listOf(toNorm(start)) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            activePts = activePts + toNorm(change.position)
                                        },
                                        onDragEnd = {
                                            if (activePts.isNotEmpty()) {
                                                strokes.add(DrawStroke(activePts, isBlackMask, brushRadiusNorm))
                                            }
                                            activePts = emptyList()
                                        },
                                        onDragCancel = { activePts = emptyList() }
                                    )
                                }
                        ) {
                            if (imgRect.width <= 0f) return@Canvas
                            drawImage(
                                image = pageImg,
                                dstOffset = IntOffset(imgRect.left.roundToInt(), imgRect.top.roundToInt()),
                                dstSize = IntSize(imgRect.width.roundToInt(), imgRect.height.roundToInt())
                            )

                            val all = strokes + if (activePts.isNotEmpty()) {
                                listOf(DrawStroke(activePts, isBlackMask, brushRadiusNorm))
                            } else emptyList()

                            for (st in all) {
                                val strokePx = st.radiusNorm * min(imgRect.width, imgRect.height) * 2f
                                val tint = if (st.isBlackMask) Color.Black else Color.White
                                if (st.points.size == 1) {
                                    val p = st.points.first()
                                    drawCircle(
                                        color = tint,
                                        radius = strokePx * 0.5f,
                                        center = Offset(imgRect.left + p.x * imgRect.width, imgRect.top + p.y * imgRect.height)
                                    )
                                } else if (st.points.size > 1) {
                                    val path = Path()
                                    val first = st.points.first()
                                    path.moveTo(imgRect.left + first.x * imgRect.width, imgRect.top + first.y * imgRect.height)
                                    for (i in 1 until st.points.size) {
                                        val p = st.points[i]
                                        path.lineTo(imgRect.left + p.x * imgRect.width, imgRect.top + p.y * imgRect.height)
                                    }
                                    drawPath(
                                        path = path,
                                        color = tint,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Brush", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = brushRadiusNorm,
                            onValueChange = { brushRadiusNorm = it },
                            valueRange = 0.01f..0.06f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        enabled = strokes.isNotEmpty(),
                        onClick = {
                            val out = pageBitmap.copy(Bitmap.Config.ARGB_8888, true)
                            val canvas = AndroidCanvas(out)
                            val minDim = min(out.width, out.height).toFloat()
                            for (st in strokes) {
                                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    color = if (st.isBlackMask) AndroidColor.BLACK else AndroidColor.WHITE
                                    style = AndroidPaint.Style.STROKE
                                    strokeWidth = st.radiusNorm * minDim * 2f
                                    strokeCap = AndroidPaint.Cap.ROUND
                                    strokeJoin = AndroidPaint.Join.ROUND
                                }
                                if (st.points.size == 1) {
                                    paint.style = AndroidPaint.Style.FILL
                                    val p = st.points.first()
                                    canvas.drawCircle(p.x * out.width, p.y * out.height, st.radiusNorm * minDim, paint)
                                } else if (st.points.size > 1) {
                                    val path = AndroidPath()
                                    path.moveTo(st.points.first().x * out.width, st.points.first().y * out.height)
                                    for (i in 1 until st.points.size) {
                                        path.lineTo(st.points[i].x * out.width, st.points[i].y * out.height)
                                    }
                                    canvas.drawPath(path, paint)
                                }
                            }
                            onApplyEditedBitmap(out)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Apply Cleanup", color = Color.White)
                    }
                }
            }
        }
    }
}

// OCR Text Result Dialog: displays extracted text preserving original pad layout, plain, or structured modes.
@Composable
fun OcrTextResultDialog(
    loading: Boolean,
    extractedText: String?,
    layoutResult: OcrLayoutResult? = null,
    selectedScript: OcrScript = OcrScript.AUTO,
    onChangeScript: (OcrScript) -> Unit = {},
    onDismiss: () -> Unit,
    onCopiedFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedFormat by remember { mutableStateOf(OcrOutputFormat.LAYOUT) }
    val activeSourceText = remember(layoutResult, extractedText, selectedFormat) {
        layoutResult?.textFor(selectedFormat) ?: extractedText.orEmpty()
    }
    var editableText by remember(activeSourceText, selectedScript) { mutableStateOf(activeSourceText) }
    val horizontalScroll = rememberScrollState()
    val dialogScope = androidx.compose.runtime.rememberCoroutineScope()
    var downloadingTelugu by remember { mutableStateOf(false) }
    var teluguDownloadPct by remember { mutableStateOf(0) }
    var teluguDownloadStatus by remember { mutableStateOf("") }
    var teluguDownloadError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Recognized Text (OCR)")
                if (!loading && layoutResult != null && !layoutResult.isEmpty) {
                    val colText = if (layoutResult.detectedColumns > 1) {
                        " · ${layoutResult.detectedColumns} columns"
                    } else {
                        ""
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${layoutResult.lineCount} lines$colText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(LumenSky.copy(alpha = 0.14f))
                                .border(0.8.dp, LumenSky.copy(alpha = 0.42f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = layoutResult.detectedScriptLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = LumenSky,
                                maxLines = 1
                            )
                        }
                        if (layoutResult.usedInkRecovery) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF10B981).copy(alpha = 0.16f))
                                    .border(0.8.dp, Color(0xFF10B981).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "C++ Ink Boost",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFF10B981),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Focused 100% On-Device Indian Script Selector: Auto, EN, తెలుగు, हिन्दी
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OcrScript.entries.forEach { scriptOption ->
                        FilterChip(
                            selected = selectedScript == scriptOption,
                            enabled = !loading && !downloadingTelugu,
                            onClick = {
                                if (selectedScript != scriptOption) {
                                    teluguDownloadError = null
                                    onChangeScript(scriptOption)
                                }
                            },
                            label = { Text(scriptOption.chipLabel, maxLines = 1) },
                            modifier = Modifier.testTag("ocr_script_${scriptOption.name.lowercase()}")
                        )
                    }
                }

                if (loading || downloadingTelugu) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (downloadingTelugu) {
                            LinearProgressIndicator(
                                progress = { (teluguDownloadPct / 100f).coerceIn(0f, 1f) },
                                color = LumenSky,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = teluguDownloadStatus.ifBlank { "Downloading తెలుగు offline pack…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            CircularProgressIndicator(color = LumenSky)
                            Text(
                                text = when (selectedScript) {
                                    OcrScript.AUTO -> "Running C++ Ink Recovery (EN · తెలుగు · हिन्दी)…"
                                    OcrScript.TELUGU -> "Reading తెలుగు + English offline…"
                                    OcrScript.HINDI -> "Reading हिन्दी offline…"
                                    OcrScript.ENGLISH -> "Reading English offline…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (layoutResult?.needsTeluguModelDownload == true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(LumenSky.copy(alpha = 0.08f))
                            .border(1.dp, LumenSky.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Offline తెలుగు (Telugu) Pack Required",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Download once (~6.7 MB for bilingual తెలుగు + English). After saving locally, Telugu OCR works 100% offline with zero cloud APIs or costs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        teluguDownloadError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = {
                                downloadingTelugu = true
                                teluguDownloadError = null
                                teluguDownloadPct = 0
                                dialogScope.launch {
                                    val res = TeluguTesseractEngine.downloadTeluguPack(context) { pct, msg ->
                                        teluguDownloadPct = pct
                                        teluguDownloadStatus = msg
                                    }
                                    downloadingTelugu = false
                                    if (res.isSuccess) {
                                        onCopiedFeedback("Telugu offline pack installed")
                                        onChangeScript(OcrScript.TELUGU)
                                    } else {
                                        teluguDownloadError = res.exceptionOrNull()?.localizedMessage
                                            ?: "Could not download Telugu model. Check internet and try again."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                            modifier = Modifier.fillMaxWidth().testTag("ocr_download_telugu_pack_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Text("  Download (~6.7 MB)", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (activeSourceText.isBlank() && extractedText.isNullOrBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when (selectedScript) {
                                OcrScript.TELUGU -> "No Telugu text detected on this page. Try adjusting lighting/crop or tap Auto."
                                OcrScript.HINDI -> "No हिन्दी text detected. First use may still be downloading the Hindi offline pack via Play Services."
                                else -> "No printed text detected. Tap తెలుగు or हिन्दी above if the page is in an Indian script."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedScript == OcrScript.AUTO && !TeluguTesseractEngine.isTeluguPackReady(context)) {
                            OutlinedButton(
                                onClick = { onChangeScript(OcrScript.TELUGU) },
                                modifier = Modifier.fillMaxWidth().testTag("ocr_prompt_telugu_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("  Enable Offline తెలుగు OCR (~6.7 MB)")
                            }
                        }
                    }
                } else {
                    // Display detected multilingual script & smart document tags above OCR text
                    val detectedTags = remember(activeSourceText) {
                        SmartAutoProfile.extractMultilingualTags(ocrText = activeSourceText)
                    }
                    if (detectedTags.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            detectedTags.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(LumenSky.copy(alpha = 0.14f))
                                        .border(0.8.dp, LumenSky.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                                        color = LumenSky,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (layoutResult != null && !layoutResult.isEmpty) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OcrOutputFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = selectedFormat == fmt,
                                    onClick = { selectedFormat = fmt },
                                    label = { Text(fmt.label, maxLines = 1) },
                                    modifier = Modifier.testTag("ocr_format_${fmt.name.lowercase()}")
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = selectedFormat,
                        transitionSpec = {
                            fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                        },
                        label = "ocrFormatSwitch"
                    ) { format ->
                        val isMonospace = format == OcrOutputFormat.LAYOUT
                        val fieldModifier = if (isMonospace) {
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(horizontalScroll)
                                .heightIn(min = 180.dp, max = 360.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 360.dp)
                        }
                        androidx.compose.material3.OutlinedTextField(
                            value = editableText,
                            onValueChange = { editableText = it },
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                                fontSize = if (isMonospace) 11.5.sp else 13.sp,
                                lineHeight = if (isMonospace) 16.sp else 19.sp
                            ),
                            modifier = fieldModifier.testTag("ocr_result_text_field")
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!loading && editableText.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val copied = OcrHelper.copyTextToClipboard(context, editableText)
                            onCopiedFeedback(
                                if (copied) "Copied ${selectedFormat.label} text" else "Could not copy text"
                            )
                        },
                        modifier = Modifier.testTag("ocr_copy_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(" Copy")
                    }
                    Button(
                        onClick = {
                            OcrHelper.shareText(context, editableText)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.testTag("ocr_share_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(" Share", color = Color.White)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("ocr_close_button")
            ) {
                Text("Close")
            }
        }
    )
}
