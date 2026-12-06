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
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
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

@Composable
fun CameraCaptureScreen(
    darkTheme: Boolean,
    onCapturedBitmap: (Bitmap) -> Unit,
    onBatchFinished: (List<Bitmap>) -> Unit,
    onIdCardCaptured: (Bitmap, Bitmap) -> Unit,
    onBookSpreadCaptured: (List<Bitmap>) -> Unit,
    onPickFilesClick: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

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
    var captureMode by remember { mutableStateOf(CaptureMode.SINGLE) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val previewView = remember { PreviewView(context) }

    val batchQueue = remember { mutableStateListOf<Bitmap>() }
    var idFrontBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Auto-hide the tap-to-focus ring after 1.1 seconds
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1100)
            focusPoint = null
        }
    }

    // Bind CameraX lifecycle safely whenever permission or lens changes
    LaunchedEffect(hasCameraPermission, lensFacing, lifecycleOwner) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            imageCapture = capture
            val selector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()
            runCatching {
                provider.unbindAll()
                cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            }
        }, ContextCompat.getMainExecutor(context))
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
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Full-height Camera Viewfinder with top floating Flash & Grid controls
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
                        },
                    factory = { previewView }
                )

                // Optional 3x3 alignment grid + Book Split center divider
                if (showGrid || captureMode == CaptureMode.BOOK_SPLIT) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridColor = Color.White.copy(alpha = 0.28f)
                        if (showGrid) {
                            drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.5f)
                            drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.5f)
                            drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.5f)
                            drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.5f)
                        }
                        if (captureMode == CaptureMode.BOOK_SPLIT) {
                            drawLine(LumenSky, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 3f)
                        }
                    }
                }

                // Subtle framing guide for ID Card vs general documents
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = 24.dp,
                            vertical = if (captureMode == CaptureMode.ID_CARD) 110.dp else 24.dp
                        )
                        .border(
                            1.5.dp,
                            if (captureMode == CaptureMode.ID_CARD) LumenEmerald.copy(alpha = 0.7f) else LumenSky.copy(alpha = 0.45f),
                            RoundedCornerShape(16.dp)
                        )
                )

                // Floating Top Toolbar (Flash / Grid / Mode hint)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xA6070A10))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                flashState = when (flashState) {
                                    FlashState.OFF -> FlashState.AUTO
                                    FlashState.AUTO -> FlashState.TORCH
                                    FlashState.TORCH -> FlashState.OFF
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = when (flashState) {
                                    FlashState.OFF -> Icons.Default.FlashOff
                                    FlashState.AUTO -> Icons.Default.FlashAuto
                                    FlashState.TORCH -> Icons.Default.FlashOn
                                },
                                contentDescription = "Toggle flash",
                                tint = if (flashState == FlashState.TORCH) LumenSky else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showGrid = !showGrid },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                                contentDescription = "Toggle grid",
                                tint = if (showGrid) LumenSky else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Contextual mode badge
                    val badgeText = when (captureMode) {
                        CaptureMode.SINGLE -> "Tap anywhere to focus"
                        CaptureMode.BATCH -> "Batch: ${batchQueue.size} queued"
                        CaptureMode.ID_CARD -> if (idFrontBitmap == null) "ID Step 1/2: Front Side" else "ID Step 2/2: Back Side"
                        CaptureMode.BOOK_SPLIT -> "Align book spine on center line"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xB3070A10))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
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

        // Batch Queue Filmstrip when Batch Mode has captured pages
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
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        batchQueue.forEachIndexed { index, bmp ->
                            Box(
                                modifier = Modifier
                                    .size(width = 46.dp, height = 60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, LumenSky.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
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
                                        val removed = batchQueue.removeAt(index)
                                        removed.recycle()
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

                    Button(
                        onClick = {
                            val pagesToProcess = batchQueue.toList()
                            batchQueue.clear()
                            onBatchFinished(pagesToProcess)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Process (${batchQueue.size})", color = Color.White, maxLines = 1)
                    }
                }
            }
        }

        // Bottom Capture Mode Selector + Shutter Deck
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Capture mode selector strip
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
                                .clickable {
                                    captureMode = mode
                                    if (mode != CaptureMode.ID_CARD) {
                                        idFrontBitmap = null
                                    }
                                }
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
                }

                // Shutter Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onPickFilesClick) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Photo / PDF", maxLines = 1)
                    }

                    IconButton(
                        onClick = {
                            val cap = imageCapture ?: return@IconButton
                            cap.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val buffer = image.planes[0].buffer
                                        val bytes = ByteArray(buffer.remaining())
                                        buffer.get(bytes)
                                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        val rotated = NativeScannerEngine.rotateBitmap(
                                            decoded,
                                            image.imageInfo.rotationDegrees
                                        )
                                        if (rotated !== decoded) decoded.recycle()
                                        image.close()

                                        // Cap capture dimension at 2600px for 300-DPI-class crisp text & accurate OCR
                                        val maxDim = max(rotated.width, rotated.height)
                                        val finalBmp = if (maxDim > 2600) {
                                            val s = 2600f / maxDim
                                            val scaled = Bitmap.createScaledBitmap(
                                                rotated,
                                                (rotated.width * s).roundToInt(),
                                                (rotated.height * s).roundToInt(),
                                                true
                                            )
                                            rotated.recycle()
                                            scaled
                                        } else {
                                            rotated
                                        }

                                        when (captureMode) {
                                            CaptureMode.SINGLE -> onCapturedBitmap(finalBmp)
                                            CaptureMode.BATCH -> batchQueue.add(finalBmp)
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
                                        // User can retry capture or import from gallery
                                    }
                                }
                            )
                        },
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
