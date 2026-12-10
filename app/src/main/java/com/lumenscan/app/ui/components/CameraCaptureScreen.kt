package com.lumenscan.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.nativebridge.LiveFrameAnalysis
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.CameraResolutionCatalog
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private enum class CaptureMode(val label: String) {
    SINGLE("Single"),
    BATCH("Batch"),
    ID_CARD("ID Card"),
    BOOK_SPLIT("Book 2-in-1")
}

private enum class FlashState {
    OFF,
    AUTO,
    TORCH
}

private data class BatchQueuedShot(
    val filePath: String,
    val thumb: Bitmap
)

@Composable
fun CameraCaptureScreen(
    darkTheme: Boolean,
    selectedResolutionId: String = "",
    onSelectResolution: (String) -> Unit = {},
    onCapturedBitmap: (Bitmap) -> Unit,
    onBatchFinishedPaths: (List<String>) -> Unit,
    onIdCardCaptured: (Bitmap, Bitmap) -> Unit,
    onBookSpreadCaptured: (List<Bitmap>) -> Unit,
    onPickFilesClick: () -> Unit,
    onLaunchAiQuickScan: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val glossPalette = LocalGlossPalette.current

    // Dynamic Camera2 sensor resolution tiers for THIS device (defaults to Top 2nd resolution)
    val resolutionOptions = remember(context) {
        CameraResolutionCatalog.queryBackCameraOptions(context)
    }
    val activeResolution = remember(resolutionOptions, selectedResolutionId) {
        CameraResolutionCatalog.resolveSelectedOption(resolutionOptions, selectedResolutionId)
    }
    var showResolutionMenu by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashState by remember { mutableStateOf(FlashState.OFF) }
    var showGrid by remember { mutableStateOf(true) }
    // Default Auto-Capture OFF so user stays in full control during Single & Batch framing
    var autoCaptureEnabled by remember { mutableStateOf(false) }
    var captureMode by remember { mutableStateOf(CaptureMode.SINGLE) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val ioScope = androidx.compose.runtime.rememberCoroutineScope()

    val batchQueue = remember { mutableStateListOf<BatchQueuedShot>() }
    val batchFilmstripScroll = rememberScrollState()
    var idFrontBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var shutterFlashNonce by remember { mutableIntStateOf(0) }
    var showShutterFlash by remember { mutableStateOf(false) }

    // Clean up any abandoned batch temp files if user leaves Camera without hitting Done
    DisposableEffect(Unit) {
        onDispose {
            batchQueue.forEach { shot -> runCatching { File(shot.filePath).delete() } }
            batchQueue.clear()
        }
    }

    // Inline Camera Toast for instant ON/OFF & mode shift confirmation
    var cameraToastText by remember { mutableStateOf<String?>(null) }
    var cameraToastToneEmerald by remember { mutableStateOf(false) }
    var cameraToastNonce by remember { mutableIntStateOf(0) }
    fun showCameraToast(message: String, emeraldAccent: Boolean = false) {
        cameraToastText = message
        cameraToastToneEmerald = emeraldAccent
        cameraToastNonce++
    }
    LaunchedEffect(cameraToastNonce) {
        if (cameraToastNonce > 0) {
            delay(1850L)
            cameraToastText = null
        }
    }

    fun selectCaptureMode(next: CaptureMode) {
        if (captureMode == next) return
        captureMode = next
        if (next != CaptureMode.ID_CARD) {
            idFrontBitmap = null
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val hint = when (next) {
            CaptureMode.SINGLE -> "Single Page Mode"
            CaptureMode.BATCH -> "Batch Mode · Multi-Page Scan"
            CaptureMode.ID_CARD -> "ID Card · Front + Back"
            CaptureMode.BOOK_SPLIT -> "Book Mode · 2-Page Auto Split"
        }
        showCameraToast(hint, emeraldAccent = false)
    }

    LaunchedEffect(shutterFlashNonce) {
        if (shutterFlashNonce > 0) {
            showShutterFlash = true
            delay(115L)
            showShutterFlash = false
        }
    }

    LaunchedEffect(batchQueue.size) {
        if (batchQueue.isNotEmpty()) {
            delay(40L)
            batchFilmstripScroll.animateScrollTo(batchFilmstripScroll.maxValue)
        }
    }

    // Live neural edge detection & auto-capture state
    var liveAnalysis by remember { mutableStateOf<LiveFrameAnalysis?>(null) }
    var prevStableCorners by remember { mutableStateOf<List<NormPoint>>(emptyList()) }
    var stabilityCount by remember { mutableIntStateOf(0) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastAutoTriggerMs by remember { mutableLongStateOf(0L) }

    // Shared high-resolution capture routine for both manual Shutter and Smart Auto-Capture
    fun performHighResCapture() {
        val cap = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true
        cap.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val decodedBitmap: Bitmap? = try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (decoded != null) {
                            val rotated = NativeScannerEngine.rotateBitmap(
                                decoded,
                                image.imageInfo.rotationDegrees
                            )
                            if (rotated !== decoded) decoded.recycle()
                            rotated
                        } else {
                            null
                        }
                    } finally {
                        image.close()
                    }
                    isCapturing = false
                    if (decodedBitmap == null) return

                    // Sync capture dimension cleanly with the user's selected MP tier (zero secret downscaling!)
                    val targetCap = activeResolution.maxProcessingDim.coerceIn(1600, 3800)
                    val maxDim = max(decodedBitmap.width, decodedBitmap.height)
                    val finalBmp = if (maxDim > targetCap) {
                        val s = targetCap.toFloat() / maxDim
                        val scaled = Bitmap.createScaledBitmap(
                            decodedBitmap,
                            (decodedBitmap.width * s).roundToInt(),
                            (decodedBitmap.height * s).roundToInt(),
                            true
                        )
                        decodedBitmap.recycle()
                        scaled
                    } else {
                        decodedBitmap
                    }

                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    shutterFlashNonce++

                    when (captureMode) {
                        CaptureMode.SINGLE -> onCapturedBitmap(finalBmp)
                        CaptureMode.BATCH -> {
                            ioScope.launch {
                                val queued = withContext(Dispatchers.IO) {
                                    val savedPath = ScanStorage.saveBitmapFile(context, "src", finalBmp, 96)
                                    val thumbScale = 180f / max(1, max(finalBmp.width, finalBmp.height))
                                    val thumb = Bitmap.createScaledBitmap(
                                        finalBmp,
                                        max(48, (finalBmp.width * thumbScale).roundToInt()),
                                        max(48, (finalBmp.height * thumbScale).roundToInt()),
                                        true
                                    )
                                    finalBmp.recycle()
                                    BatchQueuedShot(filePath = savedPath, thumb = thumb)
                                }
                                batchQueue.add(queued)
                            }
                        }
                        CaptureMode.ID_CARD -> {
                            val front = idFrontBitmap
                            if (front == null) {
                                idFrontBitmap = finalBmp
                            } else {
                                idFrontBitmap = null
                                onIdCardCaptured(front, finalBmp)
                            }
                        }
                        CaptureMode.BOOK_SPLIT -> {
                            val splitPages = NativeScannerEngine.splitBookSpreadBitmap(finalBmp)
                            finalBmp.recycle()
                            onBookSpreadCaptured(splitPages)
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                }
            }
        )
    }

    // Auto-hide the tap-to-focus ring after 1.1 seconds
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1100)
            focusPoint = null
        }
    }

    // Bind CameraX Preview + Resolution-Synced ImageCapture + real-time zero-allocation Y-plane ImageAnalysis
    LaunchedEffect(hasCameraPermission, lensFacing, lifecycleOwner, activeResolution.id) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExec = ContextCompat.getMainExecutor(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProviderRef = provider
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val resSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        activeResolution.size,
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()
            val captureModeFlag = if (activeResolution.megapixels >= 7.0) {
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            } else {
                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(captureModeFlag)
                .setResolutionSelector(resSelector)
                .build()
            imageCapture = capture

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            var lastFrameMs = 0L
            var reusableYBuf = ByteArray(0)
            analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                try {
                    val now = System.currentTimeMillis()
                    if (lensFacing != CameraSelector.LENS_FACING_BACK || now - lastFrameMs < 130L) {
                        if (lensFacing != CameraSelector.LENS_FACING_BACK) {
                            mainExec.execute { liveAnalysis = null }
                        }
                        return@setAnalyzer
                    }
                    lastFrameMs = now

                    val yPlane = imageProxy.planes.firstOrNull() ?: return@setAnalyzer
                    val buf = yPlane.buffer
                    val needed = buf.remaining()
                    if (reusableYBuf.size < needed) {
                        reusableYBuf = ByteArray(needed)
                    }
                    buf.rewind()
                    buf.get(reusableYBuf, 0, needed)

                    val result = NativeScannerEngine.analyzeLiveYuv(
                        yPlane = reusableYBuf,
                        width = imageProxy.width,
                        height = imageProxy.height,
                        rowStride = yPlane.rowStride,
                        rotationDeg = imageProxy.imageInfo.rotationDegrees
                    )
                    mainExec.execute { liveAnalysis = result }
                } finally {
                    imageProxy.close()
                }
            }

            val selector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()
            runCatching {
                provider.unbindAll()
                cameraRef = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    capture,
                    analyzer
                )
            }
        }, mainExec)
    }

    // Track document quad stability & focus sharpness -> trigger Smart Auto-Capture when locked
    LaunchedEffect(liveAnalysis, autoCaptureEnabled, isCapturing) {
        val current = liveAnalysis
        if (current == null || !current.hasDocument || isCapturing ||
            lensFacing != CameraSelector.LENS_FACING_BACK
        ) {
            stabilityCount = 0
            prevStableCorners = emptyList()
            return@LaunchedEffect
        }

        if (current.sharpness < 0.24f) {
            // Focus is blurry — wait for camera AF to settle before counting stability
            stabilityCount = 0
            prevStableCorners = current.corners
            return@LaunchedEffect
        }

        val prev = prevStableCorners
        if (prev.size == 4 && current.corners.size == 4) {
            val maxDrift = (0 until 4).maxOf { idx ->
                max(
                    abs(current.corners[idx].x - prev[idx].x),
                    abs(current.corners[idx].y - prev[idx].y)
                )
            }
            if (maxDrift <= 0.026f) {
                stabilityCount = (stabilityCount + 1).coerceAtMost(6)
            } else {
                stabilityCount = 0
            }
        } else {
            stabilityCount = 1
        }
        prevStableCorners = current.corners

        val now = System.currentTimeMillis()
        if (autoCaptureEnabled && stabilityCount >= 5 && now - lastAutoTriggerMs > 2600L) {
            lastAutoTriggerMs = now
            stabilityCount = 0
            performHighResCapture()
        }
    }

    // Apply flash/torch setting immediately to the bound camera controller
    LaunchedEffect(flashState, cameraRef, imageCapture) {
        val cam = cameraRef ?: return@LaunchedEffect
        val cap = imageCapture
        runCatching {
            when (flashState) {
                FlashState.OFF -> {
                    cam.cameraControl.enableTorch(false)
                    cap?.flashMode = ImageCapture.FLASH_MODE_OFF
                }
                FlashState.AUTO -> {
                    cam.cameraControl.enableTorch(false)
                    cap?.flashMode = ImageCapture.FLASH_MODE_AUTO
                }
                FlashState.TORCH -> {
                    cam.cameraControl.enableTorch(true)
                    cap?.flashMode = ImageCapture.FLASH_MODE_ON
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                cameraRef?.cameraControl?.enableTorch(false)
                cameraProviderRef?.unbindAll()
                cameraProviderRef = null
                analysisExecutor.shutdown()
            }
        }
    }

    // Smooth animated corner coordinates for the real-time viewfinder polygon
    val targetCorners = liveAnalysis?.takeIf { it.hasDocument }?.corners
    val c0x by animateFloatAsState(targetCorners?.getOrNull(0)?.x ?: 0.08f, tween(140), label = "c0x")
    val c0y by animateFloatAsState(targetCorners?.getOrNull(0)?.y ?: 0.08f, tween(140), label = "c0y")
    val c1x by animateFloatAsState(targetCorners?.getOrNull(1)?.x ?: 0.92f, tween(140), label = "c1x")
    val c1y by animateFloatAsState(targetCorners?.getOrNull(1)?.y ?: 0.08f, tween(140), label = "c1y")
    val c2x by animateFloatAsState(targetCorners?.getOrNull(2)?.x ?: 0.92f, tween(140), label = "c2x")
    val c2y by animateFloatAsState(targetCorners?.getOrNull(2)?.y ?: 0.92f, tween(140), label = "c2y")
    val c3x by animateFloatAsState(targetCorners?.getOrNull(3)?.x ?: 0.08f, tween(140), label = "c3x")
    val c3y by animateFloatAsState(targetCorners?.getOrNull(3)?.y ?: 0.92f, tween(140), label = "c3y")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Full-height Camera Viewfinder with top floating Flash, Grid & Auto-Capture controls
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, LumenSky.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
        ) {
            if (hasCameraPermission) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(cameraRef) {
                            detectTapGestures { offset ->
                                // Trigger CameraX touch auto-focus and exposure metering at tap coordinates
                                val cam = cameraRef ?: return@detectTapGestures
                                focusPoint = offset
                                val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                                val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                runCatching { cam.cameraControl.startFocusAndMetering(action) }
                            }
                        }
                        .pointerInput(captureMode) {
                            var swipeDx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { swipeDx = 0f },
                                onHorizontalDrag = { _, dragAmount -> swipeDx += dragAmount },
                                onDragEnd = {
                                    val modes = CaptureMode.entries
                                    val idx = modes.indexOf(captureMode)
                                    if (swipeDx < -72f && idx < modes.lastIndex) {
                                        selectCaptureMode(modes[idx + 1])
                                    } else if (swipeDx > 72f && idx > 0) {
                                        selectCaptureMode(modes[idx - 1])
                                    }
                                    swipeDx = 0f
                                }
                            )
                        },
                    factory = { previewView }
                )

                // Live Neural Document Edge Polygon + Optional 3x3 alignment grid + Book Split divider
                val activeLive = liveAnalysis
                val hasDoc = activeLive?.hasDocument == true
                val isLockedReady = hasDoc && stabilityCount >= 2 && (activeLive?.sharpness ?: 0f) >= 0.24f
                if (showGrid || captureMode == CaptureMode.BOOK_SPLIT || hasDoc) {
                    val liveAccent = LumenSky
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridColor = Color.White.copy(alpha = 0.24f)
                        if (showGrid) {
                            drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.5f)
                            drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.5f)
                            drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.5f)
                            drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.5f)
                        }
                        if (captureMode == CaptureMode.BOOK_SPLIT) {
                            drawLine(liveAccent, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 3f)
                        }
                        if (activeLive != null && activeLive.hasDocument) {
                            // Map frame normalized [0,1] coords to PreviewView FILL_CENTER box coordinates
                            val boxAspect = if (size.height > 0f) size.width / size.height else 0.6f
                            val camAspect = activeLive.frameAspect.coerceIn(0.4f, 2.2f)
                            val dispW: Float
                            val dispH: Float
                            if (boxAspect < camAspect) {
                                dispH = size.height
                                dispW = dispH * camAspect
                            } else {
                                dispW = size.width
                                dispH = dispW / camAspect
                            }
                            val offX = (size.width - dispW) * 0.5f
                            val offY = (size.height - dispH) * 0.5f

                            fun mapPt(nx: Float, ny: Float) = Offset(
                                x = (offX + nx * dispW).coerceIn(6f, size.width - 6f),
                                y = (offY + ny * dispH).coerceIn(6f, size.height - 6f)
                            )

                            val p0 = mapPt(c0x, c0y)
                            val p1 = mapPt(c1x, c1y)
                            val p2 = mapPt(c2x, c2y)
                            val p3 = mapPt(c3x, c3y)

                            val polyColor = if (isLockedReady) LumenEmerald else liveAccent
                            val path = Path().apply {
                                moveTo(p0.x, p0.y)
                                lineTo(p1.x, p1.y)
                                lineTo(p2.x, p2.y)
                                lineTo(p3.x, p3.y)
                                close()
                            }
                            drawPath(path = path, color = polyColor.copy(alpha = 0.12f))
                            drawPath(
                                path = path,
                                color = polyColor,
                                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )

                            // Crisp corner marker dots
                            listOf(p0, p1, p2, p3).forEach { corner ->
                                drawCircle(color = polyColor, radius = 6.dp.toPx(), center = corner)
                                drawCircle(color = Color.White, radius = 2.6.dp.toPx(), center = corner)
                            }
                        }
                    }
                }

                // Subtle framing guide for ID Card vs general documents (dimmed when live edge locks)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = 24.dp,
                            vertical = if (captureMode == CaptureMode.ID_CARD) 110.dp else 24.dp
                        )
                        .border(
                            1.2.dp,
                            when {
                                captureMode == CaptureMode.ID_CARD -> LumenEmerald.copy(alpha = 0.7f)
                                hasDoc -> Color.Transparent
                                else -> LumenSky.copy(alpha = 0.38f)
                            },
                            RoundedCornerShape(16.dp)
                        )
                )

                // Clean Top-Right AI Stabilization & Mode Status Pill (Flash / Grid / Auto / MP moved down to Thumb Zone!)
                val badgeText = when {
                    isCapturing -> "Capturing ${activeResolution.mpShortLabel}…"
                    hasDoc && (activeLive?.sharpness ?: 0f) < 0.24f -> "Focusing… hold steady"
                    hasDoc && autoCaptureEnabled && stabilityCount >= 2 -> "Hold still · Locking…"
                    captureMode == CaptureMode.BATCH -> if (batchQueue.isEmpty()) "Non-Stop Batch Ready" else "Batch: ${batchQueue.size} pages"
                    captureMode == CaptureMode.ID_CARD -> if (idFrontBitmap == null) "ID 1/2: Front (85.6×54mm)" else "ID 2/2: Back (85.6×54mm)"
                    captureMode == CaptureMode.BOOK_SPLIT -> "Align book spine on line"
                    hasDoc -> "Document Ready"
                    else -> "Align sheet in frame"
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xB8070A10))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isCapturing || (hasDoc && autoCaptureEnabled && stabilityCount >= 2)) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = LumenEmerald,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            isLockedReady -> LumenEmerald
                            hasDoc -> LumenSky
                            else -> Color.White
                        }
                    )
                }

                // Captured ID Card Front mini-preview while waiting for Back capture
                val capturedFront = idFrontBitmap
                if (captureMode == CaptureMode.ID_CARD && capturedFront != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC070A10))
                            .border(1.dp, LumenEmerald.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = capturedFront.asImageBitmap(),
                            contentDescription = "ID Front captured",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 48.dp, height = 30.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Column {
                            Text(
                                text = "Front Saved ✓",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = LumenEmerald
                            )
                            Text(
                                text = "Now scan Back side",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(
                            onClick = {
                                idFrontBitmap = null
                            },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Retake Front", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                // Crisp shutter flash pulse when a scan snaps (instant feedback for Non-Stop Batch mode)
                if (showShutterFlash) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.42f))
                    )
                }

                // Animated Tap-to-Focus Ring
                val fp = focusPoint
                if (fp != null) {
                    val ringPx = with(density) { 58.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (fp.x - ringPx * 0.5f).roundToInt(),
                                    (fp.y - ringPx * 0.5f).roundToInt()
                                )
                            }
                            .size(58.dp)
                            .border(2.dp, LumenSky, CircleShape)
                    )
                }

                // Sleek Inline Camera Toast (confirms Auto-Capture ON/OFF, Grid, Flash, MP & Mode shifts)
                androidx.compose.animation.AnimatedVisibility(
                    visible = cameraToastText != null,
                    enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 3 },
                    exit = fadeOut(tween(200)) + slideOutVertically(tween(180)) { it / 3 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
                ) {
                    val dotColor = if (cameraToastToneEmerald) LumenEmerald else glossPalette.accent
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xDE080E18))
                            .border(1.dp, dotColor.copy(alpha = 0.65f), RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = cameraToastText.orEmpty(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            } else {
                GlossPanel(
                    darkTheme = darkTheme,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Camera permission enables instant document scanning.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                        ) {
                            Text("Grant Camera Access")
                        }
                    }
                }
            }
        }

        // Non-Stop Batch Queue Filmstrip with auto-scroll, 1-tap Undo Last Shot & instant Process button
        if (captureMode == CaptureMode.BATCH && batchQueue.isNotEmpty()) {
            GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(batchFilmstripScroll),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        batchQueue.forEachIndexed { index, shot ->
                            Box(
                                modifier = Modifier
                                    .size(width = 46.dp, height = 60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (index == batchQueue.lastIndex) 1.5.dp else 1.dp,
                                        color = if (index == batchQueue.lastIndex) LumenEmerald else LumenSky.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                            ) {
                                Image(
                                    bitmap = shot.thumb.asImageBitmap(),
                                    contentDescription = "Queued page ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(Color(0xB3070A10))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text("${index + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                                IconButton(
                                    onClick = {
                                        if (index in batchQueue.indices) {
                                            val removed = batchQueue.removeAt(index)
                                            ioScope.launch(Dispatchers.IO) {
                                                runCatching { File(removed.filePath).delete() }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(20.dp)
                                        .background(Color(0xB3070A10), CircleShape)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Discard", tint = Color.White, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (batchQueue.isNotEmpty()) {
                                val last = batchQueue.removeAt(batchQueue.lastIndex)
                                ioScope.launch(Dispatchers.IO) {
                                    runCatching { File(last.filePath).delete() }
                                }
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo last page",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Button(
                        onClick = {
                            val pathsToProcess = batchQueue.map { it.filePath }
                            batchQueue.clear()
                            onBatchFinishedPaths(pathsToProcess)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Done (${batchQueue.size})", color = Color.White, maxLines = 1)
                    }
                }
            }
        }

        // Bottom Ergonomic Thumb-Zone Deck: Quick Controls (Flash / Grid / Auto / Dynamic MP) + Capture Modes + Shutter
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Thumb-Zone Camera Controls Strip: Flash ⚡ | Grid # | Auto | Real Device MP ▾
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Flash Cycle
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (flashState != FlashState.OFF) glossPalette.accent.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                            .border(
                                1.dp,
                                if (flashState != FlashState.OFF) glossPalette.accent.copy(alpha = 0.55f)
                                else glossPalette.rimTop.copy(alpha = 0.6f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                flashState = when (flashState) {
                                    FlashState.OFF -> FlashState.AUTO
                                    FlashState.AUTO -> FlashState.TORCH
                                    FlashState.TORCH -> FlashState.OFF
                                }
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCameraToast(
                                    when (flashState) {
                                        FlashState.OFF -> "Flash OFF"
                                        FlashState.AUTO -> "Flash Auto"
                                        FlashState.TORCH -> "Flash Torch ON"
                                    }
                                )
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = when (flashState) {
                                FlashState.OFF -> Icons.Default.FlashOff
                                FlashState.AUTO -> Icons.Default.FlashAuto
                                FlashState.TORCH -> Icons.Default.FlashOn
                            },
                            contentDescription = "Toggle flash",
                            tint = if (flashState != FlashState.OFF) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when (flashState) {
                                FlashState.OFF -> "Off"
                                FlashState.AUTO -> "Auto"
                                FlashState.TORCH -> "On"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (flashState != FlashState.OFF) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    // Grid Toggle
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (showGrid) glossPalette.accent.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
                            )
                            .border(
                                1.dp,
                                if (showGrid) glossPalette.accent.copy(alpha = 0.55f)
                                else glossPalette.rimTop.copy(alpha = 0.5f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                showGrid = !showGrid
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCameraToast(if (showGrid) "Alignment Grid ON" else "Alignment Grid OFF")
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                            contentDescription = "Toggle grid",
                            tint = if (showGrid) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Grid",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (showGrid) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    // Smart Auto-Capture Toggle (Unmistakable Solid Emerald ON vs Muted OFF + Instant Toast)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (autoCaptureEnabled) LumenEmerald
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .border(
                                1.dp,
                                if (autoCaptureEnabled) LumenEmerald
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                autoCaptureEnabled = !autoCaptureEnabled
                                stabilityCount = 0
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCameraToast(
                                    message = if (autoCaptureEnabled) {
                                        "Auto-Capture ON · Hold steady to scan"
                                    } else {
                                        "Auto-Capture OFF · Manual shutter"
                                    },
                                    emeraldAccent = autoCaptureEnabled
                                )
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (autoCaptureEnabled) Icons.Default.CenterFocusStrong else Icons.Default.CenterFocusWeak,
                            contentDescription = "Toggle Auto-Capture",
                            tint = if (autoCaptureEnabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (autoCaptureEnabled) "Auto ON" else "Auto OFF",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (autoCaptureEnabled) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (autoCaptureEnabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            maxLines = 1
                        )
                    }

                    // Dynamic Real Device MP Resolution Selector (Top 2nd Resolution default + exact px & approx size)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (showResolutionMenu) glossPalette.navPillFill
                                    else glossPalette.accent.copy(alpha = 0.15f)
                                )
                                .border(
                                    1.dp,
                                    if (showResolutionMenu) glossPalette.navPillBorder
                                    else glossPalette.accent.copy(alpha = 0.5f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { showResolutionMenu = true }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HighQuality,
                                contentDescription = "Capture resolution",
                                tint = glossPalette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = activeResolution.mpShortLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = null,
                                tint = glossPalette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showResolutionMenu,
                            onDismissRequest = { showResolutionMenu = false },
                            offset = DpOffset(x = 0.dp, y = (-8).dp),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = glossPalette.panelBottom.copy(alpha = 0.98f),
                            border = BorderStroke(1.dp, glossPalette.rimTop),
                            modifier = Modifier.width(268.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Camera Resolution (Device Sensor)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = glossPalette.accent,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                                resolutionOptions.forEach { opt ->
                                    val isSelected = opt.id == activeResolution.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) glossPalette.accent.copy(alpha = 0.16f)
                                                else Color.Transparent
                                            )
                                            .border(
                                                width = if (isSelected) 1.dp else 0.dp,
                                                color = if (isSelected) glossPalette.accent.copy(alpha = 0.55f) else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                showResolutionMenu = false
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectResolution(opt.id)
                                                showCameraToast("Camera: ${opt.mpShortLabel} · ${opt.tierLabel}")
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "${opt.mpShortLabel} · ${opt.tierLabel}",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isSelected) glossPalette.accent else MaterialTheme.colorScheme.onSurface
                                                )
                                                if (opt.isRecommendedDefault) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(LumenEmerald.copy(alpha = 0.18f))
                                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = "Default",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                                                            color = LumenEmerald
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "${opt.dimensionsLabel} · ${opt.approxFileSizeLabel}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = opt.hint,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = glossPalette.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Capture mode selector strip (Tap pill OR swipe left/right on viewfinder/shutter like CamScanner)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptureMode.entries.forEach { mode ->
                        val active = captureMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) LumenSkyDeep else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (active) LumenSky else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { selectCaptureMode(mode) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Optional On-Device AI Document Scanner Pill (auto-capture & shadow cleanup)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumenEmerald.copy(alpha = 0.16f))
                            .border(1.dp, LumenEmerald.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onLaunchAiQuickScan)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Scan",
                            tint = LumenEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "AI Scan",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = LumenEmerald
                        )
                    }
                }

                // Shutter Row (also supports CamScanner-style left/right swipe to shift capture modes!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(captureMode) {
                            var swipeDx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { swipeDx = 0f },
                                onHorizontalDrag = { _, dragAmount -> swipeDx += dragAmount },
                                onDragEnd = {
                                    val modes = CaptureMode.entries
                                    val idx = modes.indexOf(captureMode)
                                    if (swipeDx < -56f && idx < modes.lastIndex) {
                                        selectCaptureMode(modes[idx + 1])
                                    } else if (swipeDx > 56f && idx > 0) {
                                        selectCaptureMode(modes[idx - 1])
                                    }
                                    swipeDx = 0f
                                }
                            )
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onPickFilesClick) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Photo / PDF", maxLines = 1)
                    }

                    Box(contentAlignment = Alignment.Center) {
                        IconButton(
                            onClick = { performHighResCapture() },
                            enabled = !isCapturing,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(
                                    3.dp,
                                    when (captureMode) {
                                        CaptureMode.ID_CARD -> LumenEmerald
                                        CaptureMode.BATCH -> LumenSky
                                        else -> Color.White
                                    },
                                    CircleShape
                                )
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = "Capture Document",
                                tint = LumenSky,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        if (captureMode == CaptureMode.BATCH && batchQueue.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(LumenEmerald)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "${batchQueue.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    IconButton(onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    }) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera")
                    }
                }
            }
        }
    }
}
