package shree.lumenscan.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import shree.lumenscan.model.ExportOptions
import shree.lumenscan.model.PageSetupConfig
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.SavedDocument
import shree.lumenscan.ui.theme.GlossPanel
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.utils.PdfUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memory-safe, thread-safe on-demand PDF page renderer with bounded LRU caching.
 * Prevents OutOfMemoryError on large multi-page documents (renders only visible pages).
 */
private class LazyPdfRenderSession(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageCount: Int,
    val pageAspects: List<Float>
) {
    private val lock = Mutex()
    private val cache = LruCache<Int, Bitmap>(6)
    @Volatile
    private var closed = false

    fun getCached(index: Int): Bitmap? = if (closed) null else cache.get(index)

    suspend fun renderPage(index: Int): Bitmap? {
        if (closed || index !in 0 until pageCount) return null
        cache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                if (closed || index !in 0 until pageCount) return@withLock null
                cache.get(index)?.let { return@withLock it }
                runCatching {
                    renderer.openPage(index).use { page ->
                        val maxSide = max(1, max(page.width, page.height))
                        val scale = min(1.55f, 1380f / maxSide.toFloat()).coerceAtLeast(0.5f)
                        val w = max(200, (page.width * scale).roundToInt())
                        val h = max(200, (page.height * scale).roundToInt())
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        if (!closed) {
                            cache.put(index, bmp)
                        }
                        bmp
                    }
                }.getOrNull()
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        fun open(file: File): LazyPdfRenderSession {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try {
                PdfRenderer(pfd)
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
            val count = renderer.pageCount
            val aspects = ArrayList<Float>(count)
            for (i in 0 until count) {
                val aspect = runCatching {
                    renderer.openPage(i).use { p ->
                        (p.width.toFloat() / max(1, p.height).toFloat()).coerceIn(0.45f, 2.2f)
                    }
                }.getOrDefault(0.707f)
                aspects.add(aspect)
            }
            return LazyPdfRenderSession(pfd, renderer, count, aspects)
        }
    }
}

@Composable
fun BuiltInPdfViewerDialog(
    document: SavedDocument,
    darkTheme: Boolean,
    initialQuality: PdfQuality = PdfQuality.HIGH,
    pageSetup: PageSetupConfig = PageSetupConfig(),
    exportOptions: ExportOptions? = null,
    showLibraryActions: Boolean = true,
    onDismiss: () -> Unit,
    onEditDocument: (SavedDocument) -> Unit = {},
    onConvertToWord: (SavedDocument) -> Unit = {},
    onSavePdfFile: ((File) -> Unit)? = null,
    onSharePdfFile: (File) -> Unit,
    onUploadToDrive: (SavedDocument, PdfQuality) -> Unit
) {
    val context = LocalContext.current
    var quality by remember(initialQuality) { mutableStateOf(initialQuality) }
    var userPickedQualityChip by remember(exportOptions) { mutableStateOf(false) }
    var renderSession by remember { mutableStateOf<LazyPdfRenderSession?>(null) }
    var pdfFile by remember { mutableStateOf<File?>(null) }
    var fileSizeBytes by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(document.id, document.updatedAt, document.pages.size, quality, userPickedQualityChip, pageSetup, exportOptions) {
        loading = true
        errorText = null
        val prevSession = renderSession
        renderSession = null
        prevSession?.close()
        var openedInJob: LazyPdfRenderSession? = null
        try {
            val (generatedFile, newSession) = withContext(Dispatchers.IO) {
                val file = if (exportOptions != null) {
                    val previewOptions = if (userPickedQualityChip) {
                        exportOptions.copy(
                            qualityPercent = quality.jpegQuality,
                            targetMaxBytes = 0L,
                            pdfPassword = ""
                        )
                    } else {
                        exportOptions.copy(pdfPassword = "")
                    }
                    PdfUtils.exportPagesToPdfWithOptions(
                        context = context,
                        pages = document.pages,
                        title = document.title,
                        options = previewOptions,
                        pageSetup = pageSetup
                    )
                } else {
                    PdfUtils.exportPagesToPdfFile(
                        context = context,
                        pages = document.pages,
                        title = document.title,
                        quality = quality,
                        pageSetup = pageSetup
                    )
                }
                val session = LazyPdfRenderSession.open(file)
                openedInJob = session
                file to session
            }
            pdfFile = generatedFile
            fileSizeBytes = generatedFile.length()
            renderSession = newSession
            openedInJob = null
        } catch (ce: CancellationException) {
            openedInJob?.close()
            throw ce
        } catch (e: Exception) {
            openedInJob?.close()
            errorText = e.message ?: "Unable to render PDF preview."
        } finally {
            loading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            renderSession?.close()
            renderSession = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.96f)
                    .fillMaxHeight(0.88f),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = LumenSky,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${document.title}.pdf",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val activeCount = renderSession?.pageCount ?: document.pages.size
                                Text(
                                    text = if (loading) "Preparing PDF preview…"
                                    else "$activeCount pg · ${PdfUtils.formatBytes(fileSizeBytes)} · ${pageSetup.pageSize.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { zoomScale = if (zoomScale > 1.1f) 1f else 1.8f },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (zoomScale > 1.1f) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                                    contentDescription = "Toggle zoom"
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close PDF viewer")
                            }
                        }
                    }

                    // Quality Preview Switcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quality:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PdfQuality.entries.forEach { q ->
                            FilterChip(
                                selected = quality == q,
                                onClick = {
                                    userPickedQualityChip = true
                                    quality = q
                                },
                                label = { Text(q.label, maxLines = 1) }
                            )
                        }
                    }

                    val glossPalette = LocalGlossPalette.current
                    // Lazy On-Demand Rendered PDF Pages Viewport (Zero OOM even on 100+ pages!)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(if (darkTheme) glossPalette.bgBase else glossPalette.bgMid1)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        zoomScale = if (zoomScale > 1.1f) 1f else 2.0f
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val activeErr = errorText
                        val activeSession = renderSession
                        when {
                            loading -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(color = LumenSky)
                                    Text(
                                        text = "Preparing crisp PDF preview…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            activeErr != null -> {
                                Text(
                                    text = activeErr,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                            activeSession != null -> {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(
                                            scaleX = zoomScale,
                                            scaleY = zoomScale
                                        ),
                                    contentPadding = PaddingValues(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(
                                        count = activeSession.pageCount,
                                        key = { idx -> "${activeSession.hashCode()}_$idx" }
                                    ) { index ->
                                        val pageAspect = activeSession.pageAspects.getOrElse(index) { 0.707f }
                                        val pageBmp by produceState<Bitmap?>(
                                            initialValue = activeSession.getCached(index),
                                            key1 = activeSession,
                                            key2 = index
                                        ) {
                                            if (value == null) {
                                                value = activeSession.renderPage(index)
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(pageAspect)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.White)
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outline,
                                                        RoundedCornerShape(10.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                val bmp = pageBmp
                                                if (bmp != null && !bmp.isRecycled) {
                                                    val pageImg = remember(bmp) { bmp.asImageBitmap() }
                                                    Image(
                                                        bitmap = pageImg,
                                                        contentDescription = "PDF Page ${index + 1}",
                                                        contentScale = ContentScale.FillBounds,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    CircularProgressIndicator(
                                                        color = LumenSky,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "Page ${index + 1} of ${activeSession.pageCount}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.align(Alignment.CenterHorizontally)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Action Bar (Always safe-drawing padded, never clipped)
                    GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (showLibraryActions) {
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onEditDocument(document)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(0.9f)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text(" Edit", maxLines = 1, softWrap = false)
                                }

                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onConvertToWord(document)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(0.98f)
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text(" Word", maxLines = 1, softWrap = false)
                                }

                                OutlinedButton(
                                    enabled = pdfFile != null && !loading,
                                    onClick = { pdfFile?.let(onSharePdfFile) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(0.98f)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text(" Share", maxLines = 1, softWrap = false)
                                }

                                Button(
                                    enabled = !loading,
                                    onClick = { onUploadToDrive(document, quality) },
                                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1.05f)
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text(" Drive", color = Color.White, maxLines = 1, softWrap = false)
                                }
                            } else {
                                if (onSavePdfFile != null) {
                                    Button(
                                        enabled = pdfFile != null && !loading,
                                        onClick = { pdfFile?.let(onSavePdfFile) },
                                        colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
                                        modifier = Modifier.weight(1.15f)
                                    ) {
                                        Icon(
                                            Icons.Default.Download,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(" Save PDF", color = Color.White, maxLines = 1, softWrap = false)
                                    }
                                }

                                OutlinedButton(
                                    enabled = pdfFile != null && !loading,
                                    onClick = { pdfFile?.let(onSharePdfFile) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
                                    modifier = Modifier.weight(1.1f)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Share PDF", maxLines = 1, softWrap = false)
                                }

                                Button(
                                    enabled = !loading,
                                    onClick = { onUploadToDrive(document, quality) },
                                    colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 11.dp),
                                    modifier = Modifier.weight(0.9f)
                                ) {
                                    Icon(
                                        Icons.Default.CloudUpload,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(" Drive", color = Color.White, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
