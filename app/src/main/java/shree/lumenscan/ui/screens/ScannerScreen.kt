package shree.lumenscan.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CaptureResult
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2Interop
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import shree.lumenscan.camera.Camera2HardwareManager
import shree.lumenscan.camera.LiveCameraTelemetry
import shree.lumenscan.model.NormPoint
import shree.lumenscan.nativebridge.FrameQualityMetrics
import shree.lumenscan.nativebridge.LiveFrameAnalysis
import shree.lumenscan.nativebridge.NativeScannerEngine
import shree.lumenscan.nativebridge.NeuralDocumentSegmenter
import shree.lumenscan.nativebridge.OnnxAiBrainEngine
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.utils.CameraResolutionCatalog
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class UnifiedFlashMode { OFF, AUTO, TORCH }

private enum class UnifiedCaptureMode(val label: String) {
    SINGLE("Single"),
    BATCH("Batch"),
    ID_CARD("ID Card"),
    BOOK_SPLIT("Book 2-in-1")
}

private data class BatchQueueEntry(
    val id: String = UUID.randomUUID().toString(),
    val filePath: String,
    val thumbnail: Bitmap,
    val detectedCorners: List<NormPoint>
)

/**
 * Unified CameraX scanner viewfinder combining all capture workflows into a single lightweight screen:
 * - Single, Batch (with thumbnail queue, tap-to-preview & reorder), ID Card (Front+Back), and Book 2-in-1 Split.
 * - Balanced ML Kit Subject Segmentation (every 850ms) fused with zero-allocation YUV edge analysis.
 * - Smooth spring-animated polygon corners, manual capture default, dynamic Camera2 MP picker, and safe memory cleanup.
 */
@Composable
fun ScannerScreen(
    darkTheme: Boolean = true,
    selectedResolutionId: String = "",
    initialBatchMode: Boolean = false,
    onSelectResolution: (String) -> Unit = {},
    onDocumentCaptured: (Bitmap, List<NormPoint>) -> Unit = { _, _ -> },
    onBatchCapturedPaths: (List<String>) -> Unit = {},
    onIdCardCaptured: (Bitmap, Bitmap) -> Unit = { _, _ -> },
    onBookSpreadCaptured: (List<Bitmap>) -> Unit = {},
    onImportGalleryClick: () -> Unit = {},
    onLaunchAiQuickScan: (() -> Unit)? = null,
    onCaptureError: (String) -> Unit = {},
    onCloseClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val glossPalette = LocalGlossPalette.current
    val scope = rememberCoroutineScope()

    val resolutionOptions = remember(context) {
        CameraResolutionCatalog.queryBackCameraOptions(context)
    }
    val activeResolution = remember(resolutionOptions, selectedResolutionId) {
        CameraResolutionCatalog.resolveSelectedOption(resolutionOptions, selectedResolutionId)
    }
    var showResolutionMenu by remember { mutableStateOf(false) }

    // Pre-warm any active downloaded ONNX AI Brain pack on IO thread so the live indicator reflects real readiness.
    val onnxStatus by OnnxAiBrainEngine.lastRunStatus.collectAsState()
    LaunchedEffect(Unit) {
        OnnxAiBrainEngine.warmUpActivePack(context)
    }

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

    // Permission is requested explicitly when user taps "Allow Camera" so denied users are never nagged by forced popups.

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableStateOf(UnifiedFlashMode.OFF) }
    var captureMode by remember(initialBatchMode) {
        mutableStateOf(if (initialBatchMode) UnifiedCaptureMode.BATCH else UnifiedCaptureMode.SINGLE)
    }
    var showGrid by remember { mutableStateOf(true) }
    // AI HQ+ multi-frame burst sharpness selection & C++ edge-preserving noise polish (ON by default)
    var aiHqBurstEnabled by remember { mutableStateOf(true) }
    // Manual default keeps framing under explicit user control; users can toggle Auto ON anytime.
    var autoCaptureEnabled by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isScreenDisposed by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    //eng Use TextureView (COMPATIBLE) so Compose AnimatedContent slides/fades cleanly without SurfaceView ghosting.
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    val capturingAtomic = remember { AtomicBoolean(false) }
    val mlKitBusyAtomic = remember { AtomicBoolean(false) }
    val neuralFrameChannel = remember {
        Channel<Pair<Bitmap, Float>>(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    }

    // Inspects Camera2 HAL2/HAL3 characteristics, OIS availability, and picks the sharpest main optical lens.
    val hardwareProfile = remember(context, lensFacing) {
        Camera2HardwareManager.selectBestCameraProfile(
            context = context,
            isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
        )
    }
    var liveTelemetry by remember { mutableStateOf(LiveCameraTelemetry()) }
    var liveFrameMetrics by remember { mutableStateOf<FrameQualityMetrics?>(null) }

    // Batch mode state with low-RAM thumbnail queue + tap-to-preview dialog.
    val batchQueue = remember { mutableStateListOf<BatchQueueEntry>() }
    val queueListState = rememberLazyListState()
    var previewingBatchIndex by remember { mutableStateOf<Int?>(null) }
    var idFrontBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Live contour state from native YUV detector refined by background neural segmentation passes.
    var liveAnalysis by remember { mutableStateOf<LiveFrameAnalysis?>(null) }
    var mlKitCorners by remember { mutableStateOf<List<NormPoint>>(emptyList()) }
    var mlKitConfidenceActive by remember { mutableStateOf(false) }
    var mlKitMissStreak by remember { mutableIntStateOf(0) }
    var neuralFrameAspect by remember { mutableFloatStateOf(0.75f) }
    var mlKitPulseNonce by remember { mutableIntStateOf(0) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    val mlKitRippleProgress = remember { Animatable(1f) }

    // Live inertial hand-shake intensity measured via gyroscope (with accelerometer delta fallback).
    var gyroMotionLevel by remember { mutableFloatStateOf(0f) }
    var prevStableCorners by remember { mutableStateOf<List<NormPoint>>(emptyList()) }
    var stabilityCount by remember { mutableIntStateOf(0) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastAutoTriggerMs by remember { mutableLongStateOf(0L) }
    var showShutterPulse by remember { mutableStateOf(false) }
    var shutterNonce by remember { mutableIntStateOf(0) }

    // Monitors device hand stability via gyroscope/accelerometer so capture waits out micro-shake.
    DisposableEffect(hasCameraPermission) {
        if (!hasCameraPermission) return@DisposableEffect onDispose {}
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val accelSensor = if (gyroSensor == null) sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val activeSensor = gyroSensor ?: accelSensor
        if (sensorManager == null || activeSensor == null) {
            return@DisposableEffect onDispose {}
        }

        val lastAccel = FloatArray(3)
        var hasLastAccel = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawMotion = if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
                    hypot(
                        hypot(event.values[0].toDouble(), event.values[1].toDouble()),
                        event.values[2].toDouble()
                    ).toFloat()
                } else {
                    if (!hasLastAccel) {
                        lastAccel[0] = event.values[0]
                        lastAccel[1] = event.values[1]
                        lastAccel[2] = event.values[2]
                        hasLastAccel = true
                        0f
                    } else {
                        val dx = event.values[0] - lastAccel[0]
                        val dy = event.values[1] - lastAccel[1]
                        val dz = event.values[2] - lastAccel[2]
                        lastAccel[0] = event.values[0]
                        lastAccel[1] = event.values[1]
                        lastAccel[2] = event.values[2]
                        (hypot(hypot(dx.toDouble(), dy.toDouble()), dz.toDouble()) * 0.35).toFloat()
                    }
                }
                gyroMotionLevel = (gyroMotionLevel * 0.70f + rawMotion * 0.30f).coerceIn(0f, 5f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sensorManager.registerListener(listener, activeSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    // Triggers a brief optical shutter flash when a capture completes.
    LaunchedEffect(shutterNonce) {
        if (shutterNonce > 0) {
            showShutterPulse = true
            delay(105L)
            showShutterPulse = false
        }
    }

    // Auto-scrolls the batch queue strip to reveal newly snapped pages.
    LaunchedEffect(batchQueue.size) {
        if (batchQueue.isNotEmpty()) {
            queueListState.animateScrollToItem(batchQueue.lastIndex)
        }
    }

    // Automatically hides the tap-to-focus ring after metering settles.
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1100L)
            focusPoint = null
        }
    }

    //eng Consume downscaled background frames from ImageAnalysis so ML Kit runs 100% off the main thread without UI jitter.
    LaunchedEffect(hasCameraPermission, lensFacing) {
        if (!hasCameraPermission || lensFacing != CameraSelector.LENS_FACING_BACK) {
            mlKitCorners = emptyList()
            mlKitConfidenceActive = false
            mlKitMissStreak = 0
            liveFrameMetrics = null
            return@LaunchedEffect
        }
        for ((workBmp, aspect) in neuralFrameChannel) {
            if (isScreenDisposed || capturingAtomic.get()) {
                if (!workBmp.isRecycled) workBmp.recycle()
                continue
            }
            mlKitBusyAtomic.set(true)
            val (refinedCorners, metrics) = withContext(Dispatchers.Default) {
                try {
                    val qMetrics = NativeScannerEngine.assessFrameQuality(workBmp)
                    val mask = NeuralDocumentSegmenter.segmentDocumentMask(workBmp)
                    val corners = if (mask != null) {
                        val mesh = NativeScannerEngine.detectEdges(workBmp, mask)
                        if (mesh.corners.size == 4) mesh.corners else emptyList()
                    } else {
                        emptyList()
                    }
                    corners to qMetrics
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    emptyList<NormPoint>() to null
                } finally {
                    if (!workBmp.isRecycled) workBmp.recycle()
                }
            }
            mlKitBusyAtomic.set(false)
            if (capturingAtomic.get() || isScreenDisposed) continue
            if (metrics != null) {
                liveFrameMetrics = metrics
            }
            if (refinedCorners.size == 4) {
                //eng Smooth polygon corners with deadband + EMA so the contour guide glides without jitter.
                val prev = mlKitCorners
                val smoothed = if (mlKitConfidenceActive && prev.size == 4) {
                    val maxDelta = (0 until 4).maxOf { i ->
                        max(abs(refinedCorners[i].x - prev[i].x), abs(refinedCorners[i].y - prev[i].y))
                    }
                    if (maxDelta < 0.009f) {
                        prev
                    } else if (maxDelta < 0.16f) {
                        (0 until 4).map { i ->
                            NormPoint(
                                x = prev[i].x * 0.52f + refinedCorners[i].x * 0.48f,
                                y = prev[i].y * 0.52f + refinedCorners[i].y * 0.48f
                            )
                        }
                    } else {
                        refinedCorners
                    }
                } else {
                    refinedCorners
                }
                mlKitCorners = smoothed
                neuralFrameAspect = aspect
                mlKitConfidenceActive = true
                mlKitMissStreak = 0
                mlKitPulseNonce++
            } else {
                //eng Hold active contour across 1 missed neural frame to prevent snapping back to resting brackets.
                mlKitMissStreak++
                if (mlKitMissStreak >= 2) {
                    mlKitConfidenceActive = false
                }
            }
        }
    }

    // Plays a soft expanding corner ripple each time the 850ms ML Kit contour pass refines the quad.
    LaunchedEffect(mlKitPulseNonce) {
        if (mlKitPulseNonce > 0) {
            mlKitRippleProgress.snapTo(0f)
            mlKitRippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
            )
        }
    }

    val activeDetectedCorners = remember(mlKitConfidenceActive, mlKitCorners, liveAnalysis) {
        when {
            mlKitConfidenceActive && mlKitCorners.size == 4 -> mlKitCorners
            liveAnalysis?.hasDocument == true -> liveAnalysis?.corners.orEmpty()
            else -> emptyList()
        }
    }

    fun selectCaptureMode(next: UnifiedCaptureMode) {
        if (captureMode == next) return
        captureMode = next
        if (next != UnifiedCaptureMode.ID_CARD) {
            // Let Compose drop references safely before GC reclaims pixel memory.
            idFrontBitmap = null
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    val isHandSteady = gyroMotionLevel < 0.26f

    // Captures a single full-resolution decoded ARGB_8888 bitmap off the main thread without bilinear blur.
    suspend fun captureSingleDecodedBitmap(
        cap: ImageCapture,
        safetyMaxDim: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            try {
                cap.takePicture(
                    captureExecutor,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val resultBmp: Bitmap? = try {
                                val buffer = image.planes.firstOrNull()?.buffer
                                if (buffer == null) {
                                    null
                                } else {
                                    val bytes = ByteArray(buffer.remaining())
                                    buffer.get(bytes)
                                    //eng Read JPEG bounds first and apply inSampleSize so 50MP+ sensors never spike RAM or trigger GC freezes.
                                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                                    var sample = 1
                                    while (sample < 64 && (bounds.outWidth / sample > safetyMaxDim || bounds.outHeight / sample > safetyMaxDim)) {
                                        sample *= 2
                                    }
                                    var decoded: Bitmap? = null
                                    var attempt = 0
                                    while (decoded == null && attempt < 4) {
                                        val decodeOpts = BitmapFactory.Options().apply {
                                            inSampleSize = sample
                                            inPreferredConfig = Bitmap.Config.ARGB_8888
                                        }
                                        decoded = try {
                                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                                        } catch (oom: OutOfMemoryError) {
                                            shree.lumenscan.utils.CrashLogger.recordNonFatal("ScannerScreen.decodeCapture.OOM(sample=$sample)", oom)
                                            sample = (sample * 2).coerceAtMost(64)
                                            null
                                        }
                                        attempt++
                                    }
                                    val rotated = if (decoded != null) {
                                        NativeScannerEngine.rotateBitmap(
                                            decoded,
                                            image.imageInfo.rotationDegrees
                                        ).also { if (it !== decoded && !decoded.isRecycled) decoded.recycle() }
                                    } else {
                                        null
                                    }
                                    if (rotated == null) {
                                        null
                                    } else {
                                        val maxDim = max(rotated.width, rotated.height)
                                        if (maxDim > safetyMaxDim) {
                                            val scale = safetyMaxDim.toFloat() / maxDim.toFloat()
                                            try {
                                                val scaled = Bitmap.createScaledBitmap(
                                                    rotated,
                                                    max(1, (rotated.width * scale).roundToInt()),
                                                    max(1, (rotated.height * scale).roundToInt()),
                                                    true
                                                )
                                                if (scaled !== rotated && !rotated.isRecycled) rotated.recycle()
                                                scaled
                                            } catch (oom: OutOfMemoryError) {
                                                shree.lumenscan.utils.CrashLogger.recordNonFatal("ScannerScreen.scaleCapture.OOM", oom)
                                                rotated
                                            }
                                        } else {
                                            rotated
                                        }
                                    }
                                }
                            } catch (t: Throwable) {
                                shree.lumenscan.utils.CrashLogger.recordNonFatal("ScannerScreen.onCaptureSuccess", t)
                                null
                            } finally {
                                runCatching { image.close() }
                            }
                            if (cont.isActive) {
                                cont.resume(resultBmp)
                            } else {
                                resultBmp?.recycle()
                            }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            shree.lumenscan.utils.CrashLogger.recordNonFatal("ScannerScreen.onCaptureError(${exception.imageCaptureError})", exception)
                            if (cont.isActive) {
                                cont.resume(null)
                            }
                        }
                    }
                )
            } catch (t: Throwable) {
                shree.lumenscan.utils.CrashLogger.recordNonFatal("ScannerScreen.takePicture", t)
                if (cont.isActive) {
                    cont.resume(null)
                }
            }
        }
    }

    //eng Capture crisp optical frame quickly without forcing AF re-hunt or unbounded burst stalls.
    fun captureFrame() {
        val cap = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true
        capturingAtomic.set(true)
        val lockedCorners = activeDetectedCorners
        val safetyCap = activeResolution.maxProcessingDim.coerceIn(2400, 3200)
        val currentMode = captureMode

        scope.launch {
            try {
                //eng Continuous AF stays locked; only wait briefly if AF is actively scanning or hand shake is high.
                if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    val afActiveScan = liveTelemetry.afState == CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN ||
                        liveTelemetry.afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_SCAN
                    if (afActiveScan) {
                        var afWaited = 0L
                        while (afWaited < 140L && !liveTelemetry.isAfSettled) {
                            delay(35L)
                            afWaited += 35L
                        }
                    }
                    var shakeWaited = 0L
                    while (shakeWaited < 90L && gyroMotionLevel >= 0.45f) {
                        delay(30L)
                        shakeWaited += 30L
                    }
                }

                //eng Only take 2-frame burst in genuine low light with bounded timeout so daylight captures fire instantaneously.
                val useBurst = aiHqBurstEnabled &&
                    NativeScannerEngine.isLoaded &&
                    currentMode == UnifiedCaptureMode.SINGLE &&
                    lensFacing == CameraSelector.LENS_FACING_BACK &&
                    liveTelemetry.isLowLight
                val finalBmp: Bitmap? = if (useBurst) {
                    val frame1 = withTimeoutOrNull(4200L) {
                        captureSingleDecodedBitmap(cap, safetyCap)
                    }
                    if (frame1 == null) {
                        null
                    } else {
                        val frame2 = withTimeoutOrNull(1400L) {
                            delay(45L)
                            captureSingleDecodedBitmap(cap, safetyCap)
                        }
                        if (frame2 != null) {
                            withContext(Dispatchers.Default) {
                                NativeScannerEngine.selectBestBurstFrame(listOf(frame1, frame2))?.first
                            }
                        } else {
                            frame1
                        }
                    }
                } else {
                    withTimeoutOrNull(4500L) {
                        captureSingleDecodedBitmap(cap, safetyCap)
                    }
                }

                if (finalBmp == null) {
                    onCaptureError("Camera capture timed out — please tap shutter again")
                    return@launch
                }
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                shutterNonce++

                when (currentMode) {
                    UnifiedCaptureMode.SINGLE -> onDocumentCaptured(finalBmp, lockedCorners)
                    UnifiedCaptureMode.BATCH -> {
                        val queued = withContext(Dispatchers.IO) {
                            //eng Save raw batch page as fast 97% JPEG so batch shutter resets smoothly in ~90ms.
                            val savedPath = ScanStorage.saveBitmapFile(context, "src", finalBmp, 97)
                            val scale = 160f / max(1, max(finalBmp.width, finalBmp.height)).toFloat()
                            val thumb = Bitmap.createScaledBitmap(
                                finalBmp,
                                max(48, (finalBmp.width * scale).roundToInt()),
                                max(48, (finalBmp.height * scale).roundToInt()),
                                true
                            )
                            finalBmp.recycle()
                            BatchQueueEntry(
                                filePath = savedPath,
                                thumbnail = thumb,
                                detectedCorners = lockedCorners
                            )
                        }
                        batchQueue.add(queued)
                    }
                    UnifiedCaptureMode.ID_CARD -> {
                        val front = idFrontBitmap
                        if (front == null) {
                            idFrontBitmap = finalBmp
                        } else {
                            idFrontBitmap = null
                            onIdCardCaptured(front, finalBmp)
                        }
                    }
                    UnifiedCaptureMode.BOOK_SPLIT -> {
                        val splitPages = withContext(Dispatchers.Default) {
                            NativeScannerEngine.splitBookSpreadBitmap(finalBmp).also {
                                finalBmp.recycle()
                            }
                        }
                        onBookSpreadCaptured(splitPages)
                    }
                }
            } finally {
                capturingAtomic.set(false)
                isCapturing = false
            }
        }
    }

    fun removeBatchItemAt(index: Int) {
        if (index !in batchQueue.indices) return
        val removed = batchQueue.removeAt(index)
        scope.launch(Dispatchers.IO) {
            runCatching { File(removed.filePath).delete() }
        }
        val curPreview = previewingBatchIndex
        if (curPreview != null) {
            previewingBatchIndex = when {
                batchQueue.isEmpty() -> null
                curPreview >= batchQueue.size -> batchQueue.lastIndex
                else -> curPreview
            }
        }
    }

    fun swapBatchItems(fromIdx: Int, toIdx: Int) {
        if (fromIdx !in batchQueue.indices || toIdx !in batchQueue.indices || fromIdx == toIdx) return
        val item = batchQueue.removeAt(fromIdx)
        batchQueue.add(toIdx, item)
        previewingBatchIndex = toIdx
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Binds CameraX preview using the HAL3/OIS hardware profile, noise-clean ISP capture, and YUV analyzer.
    LaunchedEffect(hasCameraPermission, lensFacing, lifecycleOwner, activeResolution.id, hardwareProfile.cameraId) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        providerFuture.addListener({
            if (isScreenDisposed) return@addListener
            val provider = runCatching { providerFuture.get() }.getOrNull() ?: return@addListener
            cameraProviderRef = provider

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        activeResolution.size,
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            // High-DPI 4:3 document preview stream with OIS, continuous AF, and TotalCaptureResult telemetry
            val previewResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        android.util.Size(1920, 1440),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val telemetryCallback = Camera2HardwareManager.createCaptureCallback { telemetry ->
                //eng Skip main-thread recomposition when AF state, OIS, and ISO range haven't meaningfully changed.
                val prev = liveTelemetry
                val changed = prev.afState != telemetry.afState ||
                    prev.oisActive != telemetry.oisActive ||
                    prev.isLowLight != telemetry.isLowLight ||
                    abs(prev.iso - telemetry.iso) >= 50
                if (changed && !isScreenDisposed) {
                    mainExecutor.execute { if (!isScreenDisposed) liveTelemetry = telemetry }
                }
            }
            val previewBuilder = Preview.Builder()
                .setResolutionSelector(previewResolutionSelector)
            Camera2HardwareManager.applyHalCaptureOptions(
                extender = Camera2Interop.Extender(previewBuilder),
                profile = hardwareProfile,
                isStillCapture = false,
                captureCallback = telemetryCallback
            )
            val preview = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            //eng Minimize shutter latency while maintaining crisp 96-quality JPEG capture for smooth fast scanning.
            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setJpegQuality(96)
                .setResolutionSelector(resolutionSelector)
            Camera2HardwareManager.applyHalCaptureOptions(
                extender = Camera2Interop.Extender(captureBuilder),
                profile = hardwareProfile,
                isStillCapture = true
            )
            val capture = captureBuilder.build()
            imageCapture = capture

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            var lastFrameMs = 0L
            var lastNeuralSampleMs = 0L
            // Single reusable byte buffer eliminates per-frame GC churn on low-RAM devices.
            var reusableYBuf = ByteArray(0)
            analyzer.setAnalyzer(analysisExecutor) { proxy ->
                try {
                    //eng Yield all analysis CPU/ISP cycles immediately while a capture is in flight.
                    if (capturingAtomic.get() || isScreenDisposed) return@setAnalyzer
                    val now = System.currentTimeMillis()
                    if (lensFacing != CameraSelector.LENS_FACING_BACK) {
                        if (now - lastFrameMs >= 200L) {
                            lastFrameMs = now
                            mainExecutor.execute { if (!isScreenDisposed) liveAnalysis = null }
                        }
                        return@setAnalyzer
                    }

                    //eng Periodically convert & downscale one background frame for ML Kit segmentation without blocking main thread.
                    val neuralIntervalMs = if (NativeScannerEngine.isLoaded) 900L else 1200L
                    if (!mlKitBusyAtomic.get() && now - lastNeuralSampleMs >= neuralIntervalMs) {
                        lastNeuralSampleMs = now
                        runCatching {
                            val rawBmp = proxy.toBitmap()
                            val rotDeg = proxy.imageInfo.rotationDegrees
                            val oriented = if (rotDeg != 0) {
                                NativeScannerEngine.rotateBitmap(rawBmp, rotDeg).also {
                                    if (it !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
                                }
                            } else {
                                rawBmp
                            }
                            val maxSide = max(oriented.width, oriented.height)
                            val workBmp = if (maxSide > 420) {
                                val s = 420f / maxSide.toFloat()
                                Bitmap.createScaledBitmap(
                                    oriented,
                                    max(64, (oriented.width * s).roundToInt()),
                                    max(64, (oriented.height * s).roundToInt()),
                                    true
                                ).also { if (!oriented.isRecycled) oriented.recycle() }
                            } else {
                                oriented
                            }
                            val aspect = workBmp.width.toFloat() / workBmp.height.toFloat().coerceAtLeast(1f)
                            if (neuralFrameChannel.trySend(workBmp to aspect).isFailure) {
                                if (!workBmp.isRecycled) workBmp.recycle()
                            }
                        }
                    }

                    if (now - lastFrameMs < 95L) return@setAnalyzer
                    //eng Skip Y-plane memory copy completely when native analyzer library is absent (eliminates wasted 1-2MB/frame churn).
                    if (!NativeScannerEngine.isLoaded) return@setAnalyzer
                    lastFrameMs = now
                    val yPlane = proxy.planes.firstOrNull() ?: return@setAnalyzer
                    val buf = yPlane.buffer
                    val needed = buf.remaining()
                    if (reusableYBuf.size < needed) reusableYBuf = ByteArray(needed)
                    buf.rewind()
                    buf.get(reusableYBuf, 0, needed)

                    val result = NativeScannerEngine.analyzeLiveYuv(
                        yPlane = reusableYBuf,
                        width = proxy.width,
                        height = proxy.height,
                        rowStride = yPlane.rowStride,
                        rotationDeg = proxy.imageInfo.rotationDegrees
                    )
                    //eng Guard main-thread state update against updates arriving after composable disposal.
                    mainExecutor.execute { if (!isScreenDisposed) liveAnalysis = result }
                } finally {
                    proxy.close()
                }
            }

            val selector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .addCameraFilter(Camera2HardwareManager.createCameraFilter(hardwareProfile.cameraId))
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
        }, mainExecutor)
    }

    // Evaluates document quad stability and sharpness for optional Auto-Capture.
    LaunchedEffect(activeDetectedCorners, liveAnalysis, autoCaptureEnabled, isCapturing) {
        val sharpness = liveAnalysis?.sharpness ?: 0.35f
        if (activeDetectedCorners.size != 4 || isCapturing ||
            lensFacing != CameraSelector.LENS_FACING_BACK
        ) {
            stabilityCount = 0
            prevStableCorners = emptyList()
            return@LaunchedEffect
        }
        if (sharpness < 0.24f) {
            stabilityCount = 0
            prevStableCorners = activeDetectedCorners
            return@LaunchedEffect
        }
        val prev = prevStableCorners
        if (prev.size == 4) {
            val maxDrift = (0 until 4).maxOf { i ->
                max(
                    abs(activeDetectedCorners[i].x - prev[i].x),
                    abs(activeDetectedCorners[i].y - prev[i].y)
                )
            }
            stabilityCount = if (maxDrift <= 0.028f) {
                (stabilityCount + 1).coerceAtMost(6)
            } else {
                0
            }
        } else {
            stabilityCount = 1
        }
        prevStableCorners = activeDetectedCorners

        val now = System.currentTimeMillis()
        if (autoCaptureEnabled && stabilityCount >= 5 && now - lastAutoTriggerMs > 2800L) {
            lastAutoTriggerMs = now
            stabilityCount = 0
            captureFrame()
        }
    }

    // Applies flash and torch mode immediately to the bound camera controller.
    LaunchedEffect(flashMode, cameraRef, imageCapture) {
        val cam = cameraRef ?: return@LaunchedEffect
        val cap = imageCapture
        runCatching {
            when (flashMode) {
                UnifiedFlashMode.OFF -> {
                    cam.cameraControl.enableTorch(false)
                    cap?.flashMode = ImageCapture.FLASH_MODE_OFF
                }
                UnifiedFlashMode.AUTO -> {
                    cam.cameraControl.enableTorch(false)
                    cap?.flashMode = ImageCapture.FLASH_MODE_AUTO
                }
                UnifiedFlashMode.TORCH -> {
                    cam.cameraControl.enableTorch(true)
                    cap?.flashMode = ImageCapture.FLASH_MODE_ON
                }
            }
        }
    }

    // Cleans up CameraX bindings, background executors, ID front bitmap, and temp batch files.
    DisposableEffect(Unit) {
        onDispose {
            isScreenDisposed = true
            runCatching {
                cameraRef?.cameraControl?.enableTorch(false)
                cameraProviderRef?.unbindAll()
                cameraProviderRef = null
                analysisExecutor.shutdown()
                captureExecutor.shutdown()
            }
            // Clear references without recycling bitmaps Compose may still draw during exit transition.
            idFrontBitmap = null
            val stalePaths = batchQueue.map { it.filePath }
            if (stalePaths.isNotEmpty()) {
                Thread({
                    stalePaths.forEach { path -> runCatching { File(path).delete() } }
                }, "lumenscan-batch-cleanup").apply {
                    isDaemon = true
                    start()
                }
            }
            neuralFrameChannel.close()
            batchQueue.clear()
        }
    }

    val hasDoc = activeDetectedCorners.size == 4
    val isSharp = (liveAnalysis?.sharpness ?: 0.35f) >= 0.24f
    val isLocked = hasDoc && isSharp && isHandSteady && stabilityCount >= 2

    val edgeColor by animateColorAsState(
        targetValue = when {
            isLocked -> LumenEmerald
            hasDoc -> glossPalette.accent
            captureMode == UnifiedCaptureMode.ID_CARD -> LumenEmerald.copy(alpha = 0.72f)
            else -> Color.White.copy(alpha = 0.55f)
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "edgeColor"
    )

    // Pre-projects raw contour corners into unified view-space normalized coords (0..1)
    // before animating, eliminating jumps between resting brackets, YUV frames, and neural passes.
    val targetViewCorners = remember(hasDoc, activeDetectedCorners, mlKitConfidenceActive, neuralFrameAspect, liveAnalysis, overlaySize) {
        val defaultRect = listOf(
            Offset(0.12f, 0.14f),
            Offset(0.88f, 0.14f),
            Offset(0.88f, 0.84f),
            Offset(0.12f, 0.84f)
        )
        if (!hasDoc || overlaySize.width <= 0 || overlaySize.height <= 0) {
            return@remember defaultRect
        }
        val boxW = overlaySize.width.toFloat()
        val boxH = overlaySize.height.toFloat()
        val boxAspect = boxW / boxH
        val camAspect = if (mlKitConfidenceActive) {
            neuralFrameAspect.coerceIn(0.4f, 2.2f)
        } else {
            (liveAnalysis?.frameAspect ?: boxAspect).coerceIn(0.4f, 2.2f)
        }
        val dispW: Float
        val dispH: Float
        if (boxAspect < camAspect) {
            dispH = boxH
            dispW = dispH * camAspect
        } else {
            dispW = boxW
            dispH = dispW / camAspect
        }
        val offX = (boxW - dispW) * 0.5f
        val offY = (boxH - dispH) * 0.5f
        activeDetectedCorners.map { pt ->
            val vx = (offX + pt.x * dispW) / boxW
            val vy = (offY + pt.y * dispH) / boxH
            Offset(vx.coerceIn(0.015f, 0.985f), vy.coerceIn(0.015f, 0.985f))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
            .testTag("scanner_viewfinder_screen")
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(cameraRef) {
                        detectTapGestures { offset ->
                            val cam = cameraRef ?: return@detectTapGestures
                            focusPoint = offset
                            val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                            val action = FocusMeteringAction.Builder(
                                point,
                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                            ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                            runCatching { cam.cameraControl.startFocusAndMetering(action) }
                        }
                    }
                    .pointerInput(captureMode) {
                        var swipeDx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { swipeDx = 0f },
                            onHorizontalDrag = { _, dragAmount -> swipeDx += dragAmount },
                            onDragEnd = {
                                val modes = UnifiedCaptureMode.entries
                                val idx = modes.indexOf(captureMode)
                                if (swipeDx < -72f && idx < modes.lastIndex) {
                                    selectCaptureMode(modes[idx + 1])
                                } else if (swipeDx > 72f && idx > 0) {
                                    selectCaptureMode(modes[idx - 1])
                                }
                                swipeDx = 0f
                            }
                        )
                    }
            )

            ScannerLiveOverlay(
                hasDoc = hasDoc,
                isLocked = isLocked,
                edgeColor = edgeColor,
                mlKitConfidenceActive = mlKitConfidenceActive,
                showGrid = showGrid,
                captureMode = captureMode,
                targetViewCorners = targetViewCorners,
                glossAccent = glossPalette.accent,
                mlKitRippleProgress = mlKitRippleProgress,
                onOverlaySizeChanged = { overlaySize = it }
            )

            // ID Card Front mini-preview while capturing Back side.
            val capturedFront = idFrontBitmap
            if (captureMode == UnifiedCaptureMode.ID_CARD && capturedFront != null && !capturedFront.isRecycled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 64.dp, start = 14.dp)
                        .border(1.dp, LumenEmerald.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val capturedFrontImg = remember(capturedFront) { capturedFront.asImageBitmap() }
                        Image(
                            bitmap = capturedFrontImg,
                            contentDescription = "ID Front captured",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 48.dp, height = 30.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Column {
                            Text("Front Saved", color = LumenEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("Scan Back side", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                        }
                        IconButton(
                            onClick = {
                                //eng Clear state first so Compose drops the ImageBitmap reference cleanly instead of throwing recycled-bitmap crash.
                                idFrontBitmap = null
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Retake front", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Optical shutter pulse.
            AnimatedVisibility(
                visible = showShutterPulse,
                enter = fadeIn(tween(40)),
                exit = fadeOut(tween(140))
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.42f)))
            }

            // Tap-to-focus metering ring.
            val fp = focusPoint
            if (fp != null) {
                val ringSizePx = with(density) { 62.dp.toPx() }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (fp.x - ringSizePx * 0.5f).roundToInt(),
                                (fp.y - ringSizePx * 0.5f).roundToInt()
                            )
                        }
                        .size(62.dp)
                        .border(2.dp, glossPalette.accent, CircleShape)
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 6.dp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Camera required",
                        tint = glossPalette.accent,
                        modifier = Modifier.size(40.dp)
                    )
                    Text("Camera Access Needed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Allow camera permission to detect document edges and capture crisp scans.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accent),
                        modifier = Modifier.testTag("scanner_grant_camera_button")
                    ) {
                        Text("Allow Camera")
                    }
                }
            }
        }

        // Top translucent bar: Back, Live Status Pill, MP Picker & Grid toggle.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onCloseClick,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
            }

            val halPrefix = if (hardwareProfile.oisSupported) {
                "${hardwareProfile.halBadgeLabel}·OIS · "
            } else {
                "${hardwareProfile.halBadgeLabel} · "
            }
            val glareWarning = (liveFrameMetrics?.glareFraction ?: 0f) > 0.14f
            val statusLabel = when {
                isCapturing -> if (aiHqBurstEnabled && captureMode == UnifiedCaptureMode.SINGLE && liveTelemetry.isLowLight) {
                    "AI HQ+ Burst ${activeResolution.mpShortLabel}…"
                } else {
                    "Capturing ${activeResolution.mpShortLabel}…"
                }
                !isHandSteady -> "Hold steady…"
                hasDoc && !isSharp -> "Focusing… hold steady"
                glareWarning -> "Tilt slightly · Glare"
                isLocked && autoCaptureEnabled -> "Locked · Capturing"
                captureMode == UnifiedCaptureMode.ID_CARD -> if (idFrontBitmap == null) "ID 1/2: Front" else "ID 2/2: Back"
                captureMode == UnifiedCaptureMode.BOOK_SPLIT -> "Align book spine"
                liveTelemetry.isLowLight && flashMode == UnifiedFlashMode.OFF -> "${halPrefix}Low light"
                hasDoc && mlKitConfidenceActive -> "${halPrefix}Contour ready"
                hasDoc -> "${halPrefix}Document ready"
                captureMode == UnifiedCaptureMode.BATCH -> "Batch: ${batchQueue.size} queued"
                else -> "${halPrefix}Align document"
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.58f),
                modifier = Modifier.border(1.dp, edgeColor.copy(alpha = 0.65f), RoundedCornerShape(50))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isCapturing || (isLocked && autoCaptureEnabled)) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = LumenEmerald, modifier = Modifier.size(12.dp))
                    } else {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(edgeColor))
                    }
                    AnimatedContent(
                        targetState = statusLabel,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.96f)) togetherWith
                                (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.96f))
                        },
                        label = "scannerStatusLabel"
                    ) { label ->
                        Text(label, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.52f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { showResolutionMenu = true }
                            .testTag("scanner_resolution_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.HighQuality, contentDescription = "Resolution", tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(activeResolution.mpShortLabel, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    DropdownMenu(
                        expanded = showResolutionMenu,
                        onDismissRequest = { showResolutionMenu = false }
                    ) {
                        resolutionOptions.forEach { opt ->
                            val picked = opt.id == activeResolution.id
                            DropdownMenuItem(
                                text = { Text("${opt.tierLabel} · ${opt.mpShortLabel}") },
                                leadingIcon = if (picked) {
                                    { Icon(Icons.Default.Check, contentDescription = null, tint = LumenEmerald) }
                                } else null,
                                onClick = {
                                    showResolutionMenu = false
                                    onSelectResolution(opt.id)
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { showGrid = !showGrid },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_grid_toggle")
                ) {
                    Icon(
                        imageVector = if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                        contentDescription = if (showGrid) "Hide grid" else "Show grid",
                        tint = if (showGrid) glossPalette.accent else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Live visual indicator for downloaded ONNX AI Brain packs (hidden when running the untouched inbuilt engine).
        val showOnnxPill = onnxStatus.phase != OnnxAiBrainEngine.RunPhase.IDLE_BUILTIN
        AnimatedVisibility(
            visible = showOnnxPill,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp)
        ) {
            val pillAccent = when (onnxStatus.phase) {
                OnnxAiBrainEngine.RunPhase.WARMING_UP -> LumenAmber
                OnnxAiBrainEngine.RunPhase.PROCESSING -> glossPalette.accent
                OnnxAiBrainEngine.RunPhase.READY, OnnxAiBrainEngine.RunPhase.COMPLETED -> LumenEmerald
                OnnxAiBrainEngine.RunPhase.STANDBY -> LumenAmber
                OnnxAiBrainEngine.RunPhase.ERROR -> LumenRose
                OnnxAiBrainEngine.RunPhase.IDLE_BUILTIN -> Color.White
            }
            val pulseTransition = rememberInfiniteTransition(label = "onnxBrainPulse")
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "onnxPulseAlpha"
            )
            val borderAlpha = if (onnxStatus.isBusy) pulseAlpha else 0.62f

            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .border(1.1.dp, pillAccent.copy(alpha = borderAlpha), RoundedCornerShape(50))
                    .testTag("scanner_onnx_status_indicator")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onnxStatus.isBusy) {
                        CircularProgressIndicator(
                            color = pillAccent,
                            strokeWidth = 1.8.dp,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = "ONNX AI Brain status",
                            tint = pillAccent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    AnimatedContent(
                        targetState = onnxStatus.badgeText,
                        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(110)) },
                        label = "scannerOnnxBadge"
                    ) { label ->
                        Text(
                            text = label,
                            color = if (onnxStatus.isBusy) pillAccent else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    if (!onnxStatus.isBusy && (onnxStatus.phase == OnnxAiBrainEngine.RunPhase.READY || onnxStatus.phase == OnnxAiBrainEngine.RunPhase.COMPLETED)) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(LumenEmerald)
                        )
                    }
                }
            }
        }

        // Bottom ergonomic thumb-zone deck: Batch Queue, Capture Modes, Flash/Auto, Shutter.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))))
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Animated Batch Queue Thumbnail Preview Strip with tap-to-preview & reorder/remove.
            AnimatedVisibility(
                visible = captureMode == UnifiedCaptureMode.BATCH && batchQueue.isNotEmpty(),
                enter = fadeIn(tween(180)) + slideInVertically(spring(dampingRatio = 0.84f, stiffness = 360f)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 }
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.74f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                        .testTag("scanner_batch_queue_strip")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LazyRow(
                            state = queueListState,
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            itemsIndexed(batchQueue, key = { _, item -> item.id }) { index, item ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 50.dp, height = 64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (index == batchQueue.lastIndex) 1.8.dp else 1.dp,
                                            color = if (index == batchQueue.lastIndex) LumenEmerald else Color.White.copy(alpha = 0.42f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { previewingBatchIndex = index }
                                        .animateItem()
                                        .testTag("batch_thumb_$index")
                                ) {
                                    if (!item.thumbnail.isRecycled) {
                                        val thumbImg = remember(item.id, item.thumbnail) { item.thumbnail.asImageBitmap() }
                                        Image(
                                            bitmap = thumbImg,
                                            contentDescription = "Preview page ${index + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .background(Color.Black.copy(alpha = 0.75f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text("${index + 1}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .minimumInteractiveComponentSize()
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .clickable { removeBatchItemAt(index) }
                                            .testTag("batch_remove_item_$index")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove page ${index + 1}", tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = { if (batchQueue.isNotEmpty()) removeBatchItemAt(batchQueue.lastIndex) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .testTag("scanner_batch_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo last page", tint = Color.White, modifier = Modifier.size(20.dp))
                        }

                        Button(
                            onClick = {
                                val paths = batchQueue.map { it.filePath }
                                batchQueue.clear()
                                onBatchCapturedPaths(paths)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("scanner_batch_done_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Done (${batchQueue.size})", color = Color.Black, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            // Capture mode selector strip (swipe or tap): Single, Batch, ID Card, Book 2-in-1.
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(UnifiedCaptureMode.entries, key = { _, mode -> mode.name }) { _, mode ->
                    val selected = captureMode == mode
                    val bg by animateColorAsState(
                        targetValue = if (selected) glossPalette.accent else Color.White.copy(alpha = 0.12f),
                        animationSpec = tween(180),
                        label = "modeBg_${mode.name}"
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = bg,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { selectCaptureMode(mode) }
                            .testTag("scanner_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Quick utility pills: Flash, Auto-Capture (OFF default), optional AI Quick Scan.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (flashMode != UnifiedFlashMode.OFF) glossPalette.accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            flashMode = when (flashMode) {
                                UnifiedFlashMode.OFF -> UnifiedFlashMode.AUTO
                                UnifiedFlashMode.AUTO -> UnifiedFlashMode.TORCH
                                UnifiedFlashMode.TORCH -> UnifiedFlashMode.OFF
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .testTag("scanner_flash_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = when (flashMode) {
                                UnifiedFlashMode.OFF -> Icons.Default.FlashOff
                                UnifiedFlashMode.AUTO -> Icons.Default.FlashAuto
                                UnifiedFlashMode.TORCH -> Icons.Default.FlashOn
                            },
                            contentDescription = "Flash mode",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(flashMode.name, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (aiHqBurstEnabled) LumenEmerald.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            aiHqBurstEnabled = !aiHqBurstEnabled
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .testTag("scanner_ai_hq_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HighQuality,
                            contentDescription = "AI HQ+ multi-frame burst sharpness toggle",
                            tint = if (aiHqBurstEnabled) LumenEmerald else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (aiHqBurstEnabled) "HQ+" else "1x",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (autoCaptureEnabled) LumenEmerald.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            autoCaptureEnabled = !autoCaptureEnabled
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .testTag("scanner_auto_capture_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (autoCaptureEnabled) Icons.Default.AutoAwesome else Icons.Default.CenterFocusStrong,
                            contentDescription = "Auto capture toggle",
                            tint = if (autoCaptureEnabled) LumenEmerald else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(if (autoCaptureEnabled) "Auto ON" else "Manual", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (onLaunchAiQuickScan != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = glossPalette.accent.copy(alpha = 0.22f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onLaunchAiQuickScan)
                            .testTag("scanner_ai_quick_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "AI Quick Scan", tint = glossPalette.accent, modifier = Modifier.size(15.dp))
                            Text("AI Scan", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Shutter row: Gallery import, Shutter button, Lens switch.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onImportGalleryClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .testTag("scanner_gallery_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Import files", tint = Color.White, modifier = Modifier.size(23.dp))
                }

                val shutterInteraction = remember { MutableInteractionSource() }
                val shutterPressed by shutterInteraction.collectIsPressedAsState()
                val ringScale by animateFloatAsState(
                    targetValue = when {
                        shutterPressed -> 0.9f
                        isLocked -> 1.06f
                        else -> 1f
                    },
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "shutterScale"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(74.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                        }
                        .clip(CircleShape)
                        .border(3.dp, if (isLocked) LumenEmerald else Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isLocked) LumenEmerald else Color.White)
                        .clickable(
                            interactionSource = shutterInteraction,
                            indication = null,
                            enabled = hasCameraPermission && !isCapturing,
                            onClick = { captureFrame() }
                        )
                        .testTag("scanner_shutter_button")
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(strokeWidth = 3.dp, color = Color.Black, modifier = Modifier.size(24.dp))
                    } else if (captureMode == UnifiedCaptureMode.BATCH && batchQueue.isNotEmpty()) {
                        Text("${batchQueue.size}", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .testTag("scanner_switch_camera_button")
                ) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White, modifier = Modifier.size(23.dp))
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }

    // Tap-to-Preview modal for inspecting, reordering, or deleting a queued Batch page.
    val previewIdx = previewingBatchIndex
    if (previewIdx != null && previewIdx in batchQueue.indices) {
        val entry = batchQueue[previewIdx]
        val fullBmp by produceState<Bitmap?>(initialValue = null, entry.filePath) {
            value = withContext(Dispatchers.IO) {
                ScanStorage.decodeSampledBitmap(entry.filePath, 1600)
            }
        }
        Dialog(
            onDismissRequest = { previewingBatchIndex = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = if (darkTheme) Color(0xF5070B14) else Color(0xFA111827),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Page ${previewIdx + 1} of ${batchQueue.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { previewingBatchIndex = null },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_preview_close")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close preview", tint = Color.White)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = fullBmp ?: entry.thumbnail
                        if (!bmp.isRecycled) {
                            val previewImg = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = previewImg,
                                contentDescription = "Batch page ${previewIdx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { swapBatchItems(previewIdx, previewIdx - 1) },
                            enabled = previewIdx > 0,
                            modifier = Modifier.weight(1f).testTag("batch_move_left")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Earlier")
                        }
                        OutlinedButton(
                            onClick = { swapBatchItems(previewIdx, previewIdx + 1) },
                            enabled = previewIdx < batchQueue.lastIndex,
                            modifier = Modifier.weight(1f).testTag("batch_move_right")
                        ) {
                            Text("Later")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { removeBatchItemAt(previewIdx) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(LumenRose.copy(alpha = 0.22f))
                                .testTag("batch_preview_delete")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete page", tint = LumenRose)
                        }
                    }
                }
            }
        }
    }
}

//eng Isolated 60fps overlay scope so contour springs, beam sweeps, and corner ripples never trigger parent ScannerScreen recomposition.
@Composable
private fun ScannerLiveOverlay(
    hasDoc: Boolean,
    isLocked: Boolean,
    edgeColor: Color,
    mlKitConfidenceActive: Boolean,
    showGrid: Boolean,
    captureMode: UnifiedCaptureMode,
    targetViewCorners: List<Offset>,
    glossAccent: Color,
    mlKitRippleProgress: Animatable<Float, *>,
    onOverlaySizeChanged: (IntSize) -> Unit
) {
    val density = LocalDensity.current
    val cornerSpring = remember {
        spring<Offset>(dampingRatio = 0.90f, stiffness = 210f)
    }
    val animC0 by animateOffsetAsState(targetViewCorners[0], cornerSpring, label = "polyC0")
    val animC1 by animateOffsetAsState(targetViewCorners[1], cornerSpring, label = "polyC1")
    val animC2 by animateOffsetAsState(targetViewCorners[2], cornerSpring, label = "polyC2")
    val animC3 by animateOffsetAsState(targetViewCorners[3], cornerSpring, label = "polyC3")
    val overlayFillAlpha by animateFloatAsState(
        targetValue = when {
            isLocked -> 0.17f
            hasDoc && mlKitConfidenceActive -> 0.13f
            hasDoc -> 0.09f
            else -> 0f
        },
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "overlayFillAlpha"
    )

    //eng Only run infinite sweep/pulse transitions while actually needed so locked or idle frames consume 0 GPU/UI wakes.
    val sweepProgress = if (!hasDoc) {
        val sweepTransition = rememberInfiniteTransition(label = "scannerSweep")
        val anim by sweepTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sweepProgress"
        )
        anim
    } else {
        0f
    }

    val cornerPulse = if (hasDoc && isLocked) {
        val pulseTransition = rememberInfiniteTransition(label = "scannerCornerPulse")
        val anim by pulseTransition.animateFloat(
            initialValue = 0.86f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "cornerPulse"
        )
        anim
    } else {
        1f
    }

    val reusableQuadPath = remember { Path() }
    val reusableBracePath = remember { Path() }
    val reusableBracketPath = remember { Path() }
    val thirdsFractions = remember { floatArrayOf(1f / 3f, 2f / 3f) }
    val roundedCornerPx = with(density) { 14.dp.toPx() }
    val reusableRoundedEffect = remember(roundedCornerPx) { PathEffect.cornerPathEffect(roundedCornerPx) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged(onOverlaySizeChanged)
    ) {
        if (showGrid) {
            val gridTint = Color.White.copy(alpha = 0.16f)
            val strokePx = 1.dp.toPx()
            drawLine(gridTint, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), strokePx)
            drawLine(gridTint, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), strokePx)
            drawLine(gridTint, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), strokePx)
            drawLine(gridTint, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), strokePx)
        }
        if (captureMode == UnifiedCaptureMode.BOOK_SPLIT) {
            drawLine(
                color = glossAccent,
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 2.5.dp.toPx()
            )
        }

        val p0 = Offset(animC0.x * size.width, animC0.y * size.height)
        val p1 = Offset(animC1.x * size.width, animC1.y * size.height)
        val p2 = Offset(animC2.x * size.width, animC2.y * size.height)
        val p3 = Offset(animC3.x * size.width, animC3.y * size.height)

        reusableQuadPath.reset()
        reusableQuadPath.moveTo(p0.x, p0.y)
        reusableQuadPath.lineTo(p1.x, p1.y)
        reusableQuadPath.lineTo(p2.x, p2.y)
        reusableQuadPath.lineTo(p3.x, p3.y)
        reusableQuadPath.close()

        if (hasDoc) {
            drawPath(reusableQuadPath, color = edgeColor.copy(alpha = overlayFillAlpha))

            if (isLocked || mlKitConfidenceActive) {
                val sheenColor = edgeColor.copy(alpha = if (isLocked) 0.28f else 0.16f)
                val strokeW = 1.dp.toPx()
                for (t in thirdsFractions) {
                    val top = Offset(p0.x + (p1.x - p0.x) * t, p0.y + (p1.y - p0.y) * t)
                    val bot = Offset(p3.x + (p2.x - p3.x) * t, p3.y + (p2.y - p3.y) * t)
                    val left = Offset(p0.x + (p3.x - p0.x) * t, p0.y + (p3.y - p0.y) * t)
                    val right = Offset(p1.x + (p2.x - p1.x) * t, p1.y + (p2.y - p1.y) * t)
                    drawLine(sheenColor, top, bot, strokeWidth = strokeW)
                    drawLine(sheenColor, left, right, strokeWidth = strokeW)
                }
            }

            drawPath(
                reusableQuadPath,
                color = edgeColor.copy(alpha = 0.26f),
                style = Stroke(
                    width = 7.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = reusableRoundedEffect
                )
            )
            drawPath(
                reusableQuadPath,
                color = edgeColor,
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = reusableRoundedEffect
                )
            )

            val braceLen = 22.dp.toPx()
            val braceStroke = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun drawEdgeBrace(origin: Offset, prev: Offset, next: Offset) {
                val dPrev = hypot(prev.x - origin.x, prev.y - origin.y).coerceAtLeast(1f)
                val dNext = hypot(next.x - origin.x, next.y - origin.y).coerceAtLeast(1f)
                val lenPrev = min(braceLen, dPrev * 0.30f)
                val lenNext = min(braceLen, dNext * 0.30f)
                reusableBracePath.reset()
                reusableBracePath.moveTo(origin.x + (prev.x - origin.x) / dPrev * lenPrev, origin.y + (prev.y - origin.y) / dPrev * lenPrev)
                reusableBracePath.lineTo(origin.x, origin.y)
                reusableBracePath.lineTo(origin.x + (next.x - origin.x) / dNext * lenNext, origin.y + (next.y - origin.y) / dNext * lenNext)
                drawPath(
                    reusableBracePath,
                    color = Color.White.copy(alpha = 0.92f),
                    style = braceStroke
                )
            }
            drawEdgeBrace(p0, p3, p1)
            drawEdgeBrace(p1, p0, p2)
            drawEdgeBrace(p2, p1, p3)
            drawEdgeBrace(p3, p2, p0)

            // Corner beacons plus expanding ML Kit confirmation ripple triggered every 850ms refresh.
            val pulseR = if (isLocked) 11.5.dp.toPx() * cornerPulse else 8.5.dp.toPx()
            val haloColor = edgeColor.copy(alpha = if (isLocked) 0.28f else 0.18f)
            val coreR = 6.dp.toPx()
            val centerDotR = 2.5.dp.toPx()
            val rippleT = mlKitRippleProgress.value
            val hasRipple = mlKitConfidenceActive && rippleT < 1f
            val rippleRadius = if (hasRipple) (10.dp.toPx() + 24.dp.toPx() * rippleT) else 0f
            val rippleColor = if (hasRipple) edgeColor.copy(alpha = (1f - rippleT) * 0.55f) else Color.Transparent
            val rippleStroke = Stroke(width = 2.dp.toPx())

            fun drawCornerBeacon(corner: Offset) {
                if (hasRipple) {
                    drawCircle(color = rippleColor, radius = rippleRadius, center = corner, style = rippleStroke)
                }
                drawCircle(color = haloColor, radius = pulseR, center = corner)
                drawCircle(color = edgeColor, radius = coreR, center = corner)
                drawCircle(color = Color.White, radius = centerDotR, center = corner)
            }
            drawCornerBeacon(p0)
            drawCornerBeacon(p1)
            drawCornerBeacon(p2)
            drawCornerBeacon(p3)
        } else {
            val bracketLen = min(size.width, size.height) * 0.085f
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            reusableBracketPath.reset()
            reusableBracketPath.moveTo(p0.x, p0.y + bracketLen)
            reusableBracketPath.lineTo(p0.x, p0.y)
            reusableBracketPath.lineTo(p0.x + bracketLen, p0.y)
            reusableBracketPath.moveTo(p1.x - bracketLen, p1.y)
            reusableBracketPath.lineTo(p1.x, p1.y)
            reusableBracketPath.lineTo(p1.x, p1.y + bracketLen)
            reusableBracketPath.moveTo(p2.x, p2.y - bracketLen)
            reusableBracketPath.lineTo(p2.x, p2.y)
            reusableBracketPath.lineTo(p2.x - bracketLen, p2.y)
            reusableBracketPath.moveTo(p3.x + bracketLen, p3.y)
            reusableBracketPath.lineTo(p3.x, p3.y)
            reusableBracketPath.lineTo(p3.x, p3.y - bracketLen)
            drawPath(reusableBracketPath, color = edgeColor, style = stroke)

            val beamY = p0.y + (p3.y - p0.y) * sweepProgress
            val spanW = (p1.x - p0.x).coerceAtLeast(1f)
            val edgeFade = spanW * 0.18f
            drawLine(
                color = glossAccent.copy(alpha = 0.28f),
                start = Offset(p0.x, beamY),
                end = Offset(p1.x, beamY),
                strokeWidth = 2.dp.toPx()
            )
            drawLine(
                color = glossAccent.copy(alpha = 0.68f),
                start = Offset(p0.x + edgeFade, beamY),
                end = Offset(p1.x - edgeFade, beamY),
                strokeWidth = 2.2.dp.toPx()
            )
        }
    }
}
