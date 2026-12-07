package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.reader.PdfDigitalSignatureInfo
import com.lumenscan.app.reader.PdfReaderRepository
import com.lumenscan.app.reader.PdfSecurityEngine
import com.lumenscan.app.reader.PdfUnlockResult
import com.lumenscan.app.reader.ReaderColorTheme
import com.lumenscan.app.reader.RecentPdfEntry
import com.lumenscan.app.reader.SignatureTrustStatus
import com.lumenscan.app.reader.TrustedCertificateEntry
import com.lumenscan.app.reader.TrustedCertificateStore
import com.lumenscan.app.ui.theme.GlossPanel
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.OcrUtils
import com.lumenscan.app.utils.PdfUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private val SigAmber = Color(0xFFF59E0B)
private val SepiaMatrix = ColorMatrix(
    floatArrayOf(
        0.95f, 0.04f, 0.01f, 0f, 8f,
        0.02f, 0.90f, 0.02f, 0f, 4f,
        0.00f, 0.03f, 0.78f, 0f, -6f,
        0f, 0f, 0f, 1f, 0f
    )
)
private val NightInvertMatrix = ColorMatrix(
    floatArrayOf(
        -0.86f, 0f, 0f, 0f, 232f,
        0f, -0.86f, 0f, 0f, 236f,
        0f, 0f, -0.84f, 0f, 242f,
        0f, 0f, 0f, 1f, 0f
    )
)

/**
 * Inbuilt Lightweight Pro PDF Reader:
 * - Reader Hub (Recent & Pinned PDFs with reading progress + Library quick access + Trusted Certificates Manager)
 * - Universal Password Unlock (e-Aadhaar, Bank Statements, e-PAN across Android 7–15)
 * - Real PKCS#7 Digital Signature Verification (? -> Green Tick ✓ via Adobe/Foxit-style Trust Manager)
 * - On-demand LRU native PdfRenderer (Day / Sepia / Night + Scroll / Book mode + Pinch/Double-tap Zoom + Bookmarks)
 * - 1-Tap OCR Copy, Edit Page in Scanner, and Native Print / Save-as-PDF with optional Verified Green Tick ✓
 */
@Composable
fun PdfReaderScreen(
    activeEntry: RecentPdfEntry?,
    recentPdfs: List<RecentPdfEntry>,
    libraryDocs: List<SavedDocument>,
    darkTheme: Boolean,
    onPickPdfFromPhone: () -> Unit,
    onOpenRecentEntry: (RecentPdfEntry) -> Unit,
    onOpenLibraryDocAsPdf: (SavedDocument) -> Unit,
    onCloseActiveEntry: () -> Unit,
    onRecentsUpdated: (List<RecentPdfEntry>) -> Unit,
    onSendPageToScanner: (String, Bitmap) -> Unit,
    onSharePdfFile: (File, String) -> Unit,
    onFeedback: (String) -> Unit
) {
    if (activeEntry == null) {
        PdfReaderHubView(
            recentPdfs = recentPdfs,
            libraryDocs = libraryDocs,
            darkTheme = darkTheme,
            onPickPdfFromPhone = onPickPdfFromPhone,
            onOpenRecentEntry = onOpenRecentEntry,
            onOpenLibraryDocAsPdf = onOpenLibraryDocAsPdf,
            onRecentsUpdated = onRecentsUpdated,
            onFeedback = onFeedback
        )
    } else {
        PdfActiveDocumentViewer(
            entry = activeEntry,
            darkTheme = darkTheme,
            onClose = onCloseActiveEntry,
            onRecentsUpdated = onRecentsUpdated,
            onSendPageToScanner = onSendPageToScanner,
            onSharePdfFile = onSharePdfFile,
            onFeedback = onFeedback
        )
    }
}

@Composable
private fun PdfReaderHubView(
    recentPdfs: List<RecentPdfEntry>,
    libraryDocs: List<SavedDocument>,
    darkTheme: Boolean,
    onPickPdfFromPhone: () -> Unit,
    onOpenRecentEntry: (RecentPdfEntry) -> Unit,
    onOpenLibraryDocAsPdf: (SavedDocument) -> Unit,
    onRecentsUpdated: (List<RecentPdfEntry>) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val gloss = LocalGlossPalette.current
    var showTrustManager by remember { mutableStateOf(false) }
    var trustedCerts by remember { mutableStateOf(TrustedCertificateStore.loadAll(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Hero Open PDF & Trusted Identities Card
        GlossPanel(darkTheme = darkTheme, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PDF Reader & Verifier",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Open normal, password-locked & digitally signed PDFs (e-Aadhaar, Certificates)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LumenRose.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = LumenRose,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickPdfFromPhone,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(" Open PDF", color = Color.White, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            trustedCerts = TrustedCertificateStore.loadAll(context)
                            showTrustManager = true
                        }
                    ) {
                        Icon(
                            Icons.Default.VerifiedUser,
                            contentDescription = "Trusted Certificates",
                            tint = LumenEmerald,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(" Trusted (${trustedCerts.size})", maxLines = 1)
                    }
                }
            }
        }

        // Quick Shelf: Your Scanned Library Docs -> Open in Reader
        if (libraryDocs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Your Scans (Quick Read)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    libraryDocs.take(10).forEach { doc ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(gloss.panelTop)
                                .border(1.dp, gloss.rimTop, RoundedCornerShape(12.dp))
                                .clickable { onOpenLibraryDocAsPdf(doc) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = LumenSky,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = doc.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(110.dp)
                            )
                            Text(
                                text = "${doc.pages.size}p",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Recent & Pinned PDFs List
        Text(
            text = "Recent & Pinned PDFs",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (recentPdfs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = gloss.accent.copy(alpha = 0.7f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "No PDFs opened yet",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Tap \"Open PDF\" above or open any PDF from WhatsApp, Downloads, or Files using this app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(recentPdfs, key = { it.id }) { entry ->
                    GlossPanel(
                        darkTheme = darkTheme,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRecentEntry(entry) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(LumenRose.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.PictureAsPdf,
                                        contentDescription = null,
                                        tint = LumenRose,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val pageProgress = if (entry.pageCount > 0) {
                                        "Page ${entry.lastPage + 1}/${entry.pageCount}"
                                    } else {
                                        "Ready to read"
                                    }
                                    val bmInfo = if (entry.bookmarkedPages.isNotEmpty()) {
                                        " · ${entry.bookmarkedPages.size} ★"
                                    } else ""
                                    Text(
                                        text = "$pageProgress · ${PdfUtils.formatBytes(entry.sizeBytes)}$bmInfo",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onRecentsUpdated(PdfReaderRepository.togglePin(context, entry.id))
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PushPin,
                                        contentDescription = if (entry.isPinned) "Unpin" else "Pin",
                                        tint = if (entry.isPinned) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onRecentsUpdated(PdfReaderRepository.deleteEntry(context, entry.id))
                                        onFeedback("Removed from Recent PDFs")
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remove",
                                        tint = LumenRose.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (entry.pageCount > 1) {
                                val frac = ((entry.lastPage + 1).toFloat() / entry.pageCount.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = gloss.accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Trusted Certificates Manager Dialog (Adobe/Foxit Trusted Identities equivalent)
    if (showTrustManager) {
        AlertDialog(
            onDismissRequest = { showTrustManager = false },
            title = { Text("Trusted Signer Certificates") },
            text = {
                if (trustedCerts.isEmpty()) {
                    Text(
                        text = "No trusted certificates added yet.\n\nWhen you open a digitally signed PDF (like e-Aadhaar or MeeSeva Certificate), tap the Signature banner and choose \"Trust Certificate & Verify\" to show a Green Tick ✓ automatically.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        trustedCerts.forEach { cert: TrustedCertificateEntry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cert.signerName,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (cert.issuerName.isNotBlank()) {
                                        Text(
                                            text = "Issuer: ${cert.issuerName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        TrustedCertificateStore.removeCertificate(context, cert.sha256Fingerprint)
                                        trustedCerts = TrustedCertificateStore.loadAll(context)
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove trust", tint = LumenRose)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTrustManager = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun PdfActiveDocumentViewer(
    entry: RecentPdfEntry,
    darkTheme: Boolean,
    onClose: () -> Unit,
    onRecentsUpdated: (List<RecentPdfEntry>) -> Unit,
    onSendPageToScanner: (String, Bitmap) -> Unit,
    onSharePdfFile: (File, String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gloss = LocalGlossPalette.current

    // Security / Unlock / Signature state
    var loadingDoc by remember(entry.id) { mutableStateOf(true) }
    var errorMessage by remember(entry.id) { mutableStateOf<String?>(null) }
    var passwordPromptVisible by remember(entry.id) { mutableStateOf(false) }
    var wrongPasswordFlag by remember(entry.id) { mutableStateOf(false) }
    var passwordInput by remember(entry.id) { mutableStateOf("") }
    var showPasswordChars by remember(entry.id) { mutableStateOf(false) }

    var renderFile by remember(entry.id) { mutableStateOf<File?>(null) }
    var isTempUnlocked by remember(entry.id) { mutableStateOf(false) }
    var wasEncrypted by remember(entry.id) { mutableStateOf(false) }
    var signatures by remember(entry.id) { mutableStateOf<List<PdfDigitalSignatureInfo>>(emptyList()) }
    var trustVersion by remember(entry.id) { mutableIntStateOf(0) }

    // PdfRenderer + Thread-safe LRU cache
    var renderer by remember(entry.id) { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember(entry.id) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pageCount by remember(entry.id) { mutableIntStateOf(0) }
    val renderMutex = remember(entry.id) { Mutex() }
    val pageCache = remember(entry.id) {
        object : LruCache<Int, Bitmap>(6) {
            override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
                // Let Compose drop reference cleanly before GC
            }
        }
    }

    // Reader UX state — default to Day (authentic original document colors for e-Aadhaar/IDs/PDFs)
    var colorTheme by remember { mutableStateOf(ReaderColorTheme.DAY) }
    var bookPageMode by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomScale by remember(entry.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(entry.id) { mutableStateOf(Offset.Zero) }
    var bookmarks by remember(entry.id) { mutableStateOf(entry.bookmarkedPages) }
    var checkingSignatures by remember(entry.id) { mutableStateOf(false) }
    var activePasswordInMemory by remember(entry.id) { mutableStateOf<String?>(null) }
    var pendingScrollPage by remember(entry.id) { mutableStateOf<Int?>(null) }

    // Interactive dialogs
    var showSignatureSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showPrintSheet by remember { mutableStateOf(false) }
    var stampGreenTickOnPrint by remember { mutableStateOf(true) }
    var printBusy by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrResultText by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = entry.lastPage.coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = entry.lastPage.coerceAtLeast(0),
        pageCount = { pageCount.coerceAtLeast(1) }
    )

    val currentPageIndex by remember(bookPageMode, pageCount) {
        derivedStateOf {
            if (pageCount <= 0) 0
            else if (bookPageMode) pagerState.currentPage.coerceIn(0, pageCount - 1)
            else listState.firstVisibleItemIndex.coerceIn(0, pageCount - 1)
        }
    }

    fun openPdfWithOptionalPassword(pw: String?) {
        scope.launch {
            loadingDoc = true
            errorMessage = null
            signatures = emptyList()
            checkingSignatures = false

            // Phase 1: Unlock & open immediately so the PDF renders right away without blocking!
            when (val res = PdfSecurityEngine.unlockAndPreparePdf(context, File(entry.localFilePath), pw)) {
                is PdfUnlockResult.PasswordRequired -> {
                    loadingDoc = false
                    wrongPasswordFlag = res.wrongPassword
                    passwordPromptVisible = true
                }
                is PdfUnlockResult.Failed -> {
                    loadingDoc = false
                    passwordPromptVisible = false
                    errorMessage = res.message
                }
                is PdfUnlockResult.Ready -> {
                    passwordPromptVisible = false
                    wrongPasswordFlag = false
                    wasEncrypted = res.wasPasswordProtected
                    isTempUnlocked = res.isTempUnlockedCopy
                    renderFile = res.renderFile
                    try {
                        val opened = withContext(Dispatchers.IO) {
                            val fd = ParcelFileDescriptor.open(res.renderFile, ParcelFileDescriptor.MODE_READ_ONLY)
                            val r = PdfRenderer(fd)
                            fd to r
                        }
                        runCatching { renderer?.close() }
                        runCatching { pfd?.close() }
                        pfd = opened.first
                        renderer = opened.second
                        pageCount = opened.second.pageCount
                        pageCache.evictAll()
                        trustVersion++

                        val clampedStart = entry.lastPage.coerceIn(0, (opened.second.pageCount - 1).coerceAtLeast(0))
                        if (clampedStart > 0) {
                            pendingScrollPage = clampedStart
                        }
                        onRecentsUpdated(
                            PdfReaderRepository.updateEntryProgress(
                                context = context,
                                entryId = entry.id,
                                lastPage = clampedStart,
                                pageCount = opened.second.pageCount
                            )
                        )
                    } catch (t: Throwable) {
                        errorMessage = t.localizedMessage ?: "Unable to render PDF pages."
                    } finally {
                        // ALWAYS stop loading immediately — never await scrollToItem/scrollToPage here!
                        loadingDoc = false
                    }

                    // Phase 2: Run PKCS#7 digital signature inspection in the background while PDF is already visible
                    activePasswordInMemory = pw
                    if (errorMessage == null && pageCount > 0) {
                        checkingSignatures = true
                        scope.launch {
                            try {
                                val detected = PdfSecurityEngine.verifySignaturesInBackground(
                                    context = context,
                                    sourceFile = File(entry.localFilePath),
                                    password = pw
                                )
                                signatures = detected
                                if (detected.any { it.status == SignatureTrustStatus.VALID_TRUSTED }) {
                                    // Already trusted earlier -> auto-refresh page to show crisp Green Tick ✓!
                                    pageCache.evictAll()
                                    trustVersion++
                                }
                            } finally {
                                checkingSignatures = false
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(entry.id) {
        openPdfWithOptionalPassword(null)
    }

    // Safely apply requested page jumps ONLY after the active viewport (Scroll or Book) is actually composed
    LaunchedEffect(pendingScrollPage, bookPageMode, pageCount, loadingDoc) {
        val target = pendingScrollPage ?: return@LaunchedEffect
        if (loadingDoc || pageCount <= 0) return@LaunchedEffect
        val clamped = target.coerceIn(0, pageCount - 1)
        pendingScrollPage = null
        if (bookPageMode) {
            pagerState.scrollToPage(clamped)
        } else {
            listState.scrollToItem(clamped)
        }
    }

    // Persist last-read page cleanly whenever page changes
    LaunchedEffect(currentPageIndex, pageCount) {
        if (pageCount > 0) {
            onRecentsUpdated(
                PdfReaderRepository.updateEntryProgress(
                    context = context,
                    entryId = entry.id,
                    lastPage = currentPageIndex,
                    pageCount = pageCount,
                    bookmarkedPages = bookmarks
                )
            )
        }
    }

    // Cleanly release PdfRenderer & delete temporary decrypted PDF file on exit
    DisposableEffect(entry.id) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            pageCache.evictAll()
            if (isTempUnlocked) {
                renderFile?.let { runCatching { it.delete() } }
            }
        }
    }

    suspend fun renderPageBitmap(pageIdx: Int, targetWidthPx: Int = 1440): Bitmap? {
        val activeRenderer = renderer ?: return null
        if (pageIdx !in 0 until pageCount) return null
        return renderMutex.withLock {
            withContext(Dispatchers.IO) {
                val cached = pageCache.get(pageIdx)
                if (cached != null && !cached.isRecycled && cached.width >= targetWidthPx - 80) {
                    return@withContext cached
                }
                val page = activeRenderer.openPage(pageIdx)
                val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val bmpW = targetWidthPx.coerceIn(720, 2000)
                val bmpH = (bmpW * aspect).roundToInt().coerceIn(720, 3200)
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(AndroidColor.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                // Bake crisp Green Tick ✓ onto verified trusted signature boxes directly on the page!
                val pageVerifiedSigs = signatures.filter {
                    it.pageIndex == pageIdx &&
                        it.status == SignatureTrustStatus.VALID_TRUSTED &&
                        it.widgetRect != null
                }
                if (pageVerifiedSigs.isNotEmpty()) {
                    val canvas = Canvas(bmp)
                    pageVerifiedSigs.forEach { sig ->
                        PdfSecurityEngine.drawVerifiedGreenTickOnCanvas(
                            canvas = canvas,
                            pageWidthPx = bmpW.toFloat(),
                            pageHeightPx = bmpH.toFloat(),
                            sig = sig
                        )
                    }
                }
                pageCache.put(pageIdx, bmp)
                bmp
            }
        }
    }

    val colorFilter = remember(colorTheme) {
        when (colorTheme) {
            ReaderColorTheme.DAY -> null
            ReaderColorTheme.SEPIA -> ColorFilter.colorMatrix(SepiaMatrix)
            ReaderColorTheme.NIGHT -> ColorFilter.colorMatrix(NightInvertMatrix)
        }
    }
    val canvasBackdrop = when (colorTheme) {
        ReaderColorTheme.DAY -> Color(0xFFE2E8F0)
        ReaderColorTheme.SEPIA -> Color(0xFFE7DEC8)
        ReaderColorTheme.NIGHT -> Color(0xFF0B1120)
    }

    val isCurrentBookmarked = bookmarks.contains(currentPageIndex)
    val hasTrustedSig = signatures.any { it.status == SignatureTrustStatus.VALID_TRUSTED }
    val sigShieldTint = when {
        signatures.any { it.status == SignatureTrustStatus.VALID_TRUSTED } -> LumenEmerald
        signatures.any { it.status == SignatureTrustStatus.VALID_UNTRUSTED } -> SigAmber
        signatures.any { it.status == SignatureTrustStatus.INVALID } -> LumenRose
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBackdrop)
    ) {
        // Compact Top Reader Bar (steady — only hides if user explicitly taps Fullscreen icon)
        if (chromeVisible) {
            Surface(
                color = gloss.chromeBgTop.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Reader Hub")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pageCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Page ${currentPageIndex + 1} of $pageCount" +
                                        (if (wasEncrypted) " · Unlocked" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = gloss.accent
                                )
                                if (zoomScale > 1.05f) {
                                    Text(
                                        text = "${(zoomScale * 100).roundToInt()}% ✕",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = LumenRose,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(LumenRose.copy(alpha = 0.14f))
                                            .clickable {
                                                zoomScale = 1f
                                                panOffset = Offset.Zero
                                            }
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (pageCount > 0) {
                        // Always-available Digital Signature Verify & Trust button
                        IconButton(
                            onClick = { showSignatureSheet = true },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = "Verify digital signatures",
                                tint = sigShieldTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        // Tap Page Pill -> Jump to Page
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(gloss.accent.copy(alpha = 0.16f))
                                .clickable {
                                    jumpInput = "${currentPageIndex + 1}"
                                    showJumpDialog = true
                                }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${currentPageIndex + 1}/$pageCount",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = gloss.accent
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = if (isCurrentBookmarked) {
                                    bookmarks - currentPageIndex
                                } else {
                                    (bookmarks + currentPageIndex).distinct().sorted()
                                }
                                bookmarks = next
                                onRecentsUpdated(
                                    PdfReaderRepository.updateEntryProgress(
                                        context = context,
                                        entryId = entry.id,
                                        lastPage = currentPageIndex,
                                        pageCount = pageCount,
                                        bookmarkedPages = next
                                    )
                                )
                                onFeedback(
                                    if (isCurrentBookmarked) "Removed bookmark (Page ${currentPageIndex + 1})"
                                    else "Bookmarked Page ${currentPageIndex + 1}"
                                )
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Bookmark page",
                                tint = if (isCurrentBookmarked) SigAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        // Explicit Fullscreen control (no accidental 1-tap shifting!)
                        IconButton(
                            onClick = { chromeVisible = false },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Fullscreen mode",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Non-blocking Digital Signature Status Banner (Adobe / Foxit style: Green ✓ / Yellow ? / Red ✗)
        if (checkingSignatures && signatures.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(gloss.accent.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = gloss.accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Checking digital signatures…",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (colorTheme == ReaderColorTheme.NIGHT) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        } else if (signatures.isNotEmpty() && chromeVisible) {
            val primarySig = signatures.first()
            val bannerColor = when (primarySig.status) {
                SignatureTrustStatus.VALID_TRUSTED -> LumenEmerald
                SignatureTrustStatus.VALID_UNTRUSTED -> SigAmber
                SignatureTrustStatus.INVALID -> LumenRose
            }
            val bannerIcon = when (primarySig.status) {
                SignatureTrustStatus.VALID_TRUSTED -> Icons.Default.CheckCircle
                SignatureTrustStatus.VALID_UNTRUSTED -> Icons.Default.Warning
                SignatureTrustStatus.INVALID -> Icons.Default.Error
            }
            val bannerTitle = when (primarySig.status) {
                SignatureTrustStatus.VALID_TRUSTED -> "Signature Valid ✓ · ${primarySig.signerName}"
                SignatureTrustStatus.VALID_UNTRUSTED -> "Signed by ${primarySig.signerName} · Tap to Trust & Verify (?)"
                SignatureTrustStatus.INVALID -> "Signature Check Failed · Tap for Details"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bannerColor.copy(alpha = 0.16f))
                    .clickable { showSignatureSheet = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = bannerIcon,
                    contentDescription = null,
                    tint = bannerColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = bannerTitle,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (colorTheme == ReaderColorTheme.NIGHT) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (primarySig.status == SignatureTrustStatus.VALID_UNTRUSTED) "Verify ▸" else "Details ▸",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = bannerColor
                )
            }
        }

        // Main PDF Page Viewport — steady controls (NO 1-tap fullscreen toggle, NO double-tap auto-zoom; smooth 2-finger pinch zoom!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextZoom = (zoomScale * zoomChange).coerceIn(1f, 3.8f)
                                zoomScale = nextZoom
                                panOffset = if (nextZoom > 1.02f) {
                                    Offset(
                                        x = (panOffset.x + panChange.x).coerceIn(-680f, 680f),
                                        y = (panOffset.y + panChange.y).coerceIn(-900f, 900f)
                                    )
                                } else {
                                    Offset.Zero
                                }
                                event.changes.forEach { it.consume() }
                            } else if (pressedCount == 1 && zoomScale > 1.04f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    panOffset = Offset(
                                        x = (panOffset.x + panChange.x).coerceIn(-680f, 680f),
                                        y = (panOffset.y + panChange.y).coerceIn(-900f, 900f)
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            when {
                loadingDoc -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = gloss.accent)
                        Text(
                            text = "Opening PDF…",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (colorTheme == ReaderColorTheme.NIGHT) Color.White else Color(0xFF334155)
                        )
                    }
                }
                errorMessage != null -> {
                    GlossPanel(
                        darkTheme = darkTheme,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(errorMessage!!, color = LumenRose, style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = onClose) { Text("Back to Reader") }
                        }
                    }
                }
                pageCount > 0 -> {
                    val zoomMod = Modifier.graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }

                    if (bookPageMode) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(zoomMod)
                        ) { pageIdx ->
                            val pageSigs = signatures.filter { it.pageIndex == pageIdx && it.widgetRect != null }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                RenderedPdfPageCard(
                                    pageIndex = pageIdx,
                                    trustVersion = trustVersion,
                                    colorFilter = colorFilter,
                                    pageSignatures = pageSigs,
                                    onTapSignatureWidget = { showSignatureSheet = true },
                                    renderBitmap = { renderPageBitmap(pageIdx) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(zoomMod),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(pageCount, key = { it }) { pageIdx ->
                                val pageSigs = signatures.filter { it.pageIndex == pageIdx && it.widgetRect != null }
                                RenderedPdfPageCard(
                                    pageIndex = pageIdx,
                                    trustVersion = trustVersion,
                                    colorFilter = colorFilter,
                                    pageSignatures = pageSigs,
                                    onTapSignatureWidget = { showSignatureSheet = true },
                                    renderBitmap = { renderPageBitmap(pageIdx) }
                                )
                            }
                        }
                    }
                }
            }

            if (!chromeVisible && pageCount > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clickable { chromeVisible = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Default.FullscreenExit,
                            contentDescription = "Exit Fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Exit Fullscreen",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Compact Bottom Pro Reader Action Bar
        if (chromeVisible && pageCount > 0) {
            Surface(
                color = gloss.chromeBgTop.copy(alpha = 0.96f),
                border = BorderStroke(0.75.dp, gloss.rimTop.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderToolbarAction(
                        icon = Icons.Default.Visibility,
                        label = colorTheme.label,
                        accent = gloss.accent,
                        onClick = {
                            colorTheme = when (colorTheme) {
                                ReaderColorTheme.DAY -> ReaderColorTheme.SEPIA
                                ReaderColorTheme.SEPIA -> ReaderColorTheme.NIGHT
                                ReaderColorTheme.NIGHT -> ReaderColorTheme.DAY
                            }
                            onFeedback("Reading theme: ${colorTheme.label}")
                        }
                    )
                    ReaderToolbarAction(
                        icon = if (bookPageMode) Icons.Default.MenuBook else Icons.Default.ViewAgenda,
                        label = if (bookPageMode) "Book" else "Scroll",
                        accent = gloss.accent,
                        onClick = {
                            val targetPage = currentPageIndex
                            bookPageMode = !bookPageMode
                            zoomScale = 1f
                            panOffset = Offset.Zero
                            pendingScrollPage = targetPage
                        }
                    )
                    ReaderToolbarAction(
                        icon = Icons.Default.TextSnippet,
                        label = if (ocrBusy) "OCR…" else "OCR Copy",
                        accent = LumenEmerald,
                        onClick = {
                            if (ocrBusy) return@ReaderToolbarAction
                            scope.launch {
                                ocrBusy = true
                                try {
                                    val bmp = renderPageBitmap(currentPageIndex, 1600)
                                    if (bmp != null) {
                                        val extracted = OcrUtils.extractText(bmp).getOrNull().orEmpty()
                                        if (extracted.isBlank()) {
                                            onFeedback("No readable text detected on Page ${currentPageIndex + 1}")
                                        } else {
                                            ocrResultText = extracted
                                        }
                                    }
                                } catch (e: Exception) {
                                    onFeedback(e.message ?: "OCR failed")
                                } finally {
                                    ocrBusy = false
                                }
                            }
                        }
                    )
                    ReaderToolbarAction(
                        icon = Icons.Default.Edit,
                        label = "Scan Edit",
                        accent = LumenSky,
                        onClick = {
                            scope.launch {
                                val bmp = renderPageBitmap(currentPageIndex, 1800)
                                if (bmp != null) {
                                    val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                                    onSendPageToScanner(
                                        "${entry.displayName.substringBeforeLast('.')}_P${currentPageIndex + 1}",
                                        copy
                                    )
                                }
                            }
                        }
                    )
                    ReaderToolbarAction(
                        icon = Icons.Default.Print,
                        label = if (printBusy) "Print…" else "Print/PDF",
                        accent = LumenRose,
                        onClick = { showPrintSheet = true }
                    )
                }
            }
        }
    }

    // Password Prompt Dialog (for e-Aadhaar, Bank Statements, e-PAN, etc.)
    if (passwordPromptVisible) {
        AlertDialog(
            onDismissRequest = {
                passwordPromptVisible = false
                onClose()
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = LumenSky)
                    Text("Password Protected PDF")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the password to unlock \"${entry.displayName}\" (e.g. e-Aadhaar, Bank Statement, e-PAN).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("PDF Password") },
                        singleLine = true,
                        visualTransformation = if (showPasswordChars) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPasswordChars = !showPasswordChars }) {
                                Icon(
                                    imageVector = if (showPasswordChars) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle password visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (wrongPasswordFlag) {
                        Text(
                            text = "Incorrect password. Please try again.",
                            color = LumenRose,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = passwordInput.isNotEmpty(),
                    onClick = { openPdfWithOptionalPassword(passwordInput) }
                ) {
                    Text("Unlock PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    passwordPromptVisible = false
                    onClose()
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Adobe/Foxit-style Digital Signature Properties & Trust Verification Dialog (always openable via top Shield icon)
    if (showSignatureSheet) {
        AlertDialog(
            onDismissRequest = { showSignatureSheet = false },
            title = { Text("Digital Signature Verification") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (checkingSignatures) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Text("Inspecting PKCS#7 digital signatures…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (signatures.isEmpty()) {
                        Text(
                            text = "No embedded PKCS#7 digital signature was found in this PDF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                checkingSignatures = true
                                scope.launch {
                                    try {
                                        val detected = PdfSecurityEngine.verifySignaturesInBackground(
                                            context = context,
                                            sourceFile = File(entry.localFilePath),
                                            password = activePasswordInMemory
                                        )
                                        signatures = detected
                                        if (detected.any { it.status == SignatureTrustStatus.VALID_TRUSTED }) {
                                            pageCache.evictAll()
                                            trustVersion++
                                        }
                                    } finally {
                                        checkingSignatures = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Re-check Digital Signatures")
                        }
                    } else {
                        signatures.forEach { sig ->
                            val statusColor = when (sig.status) {
                                SignatureTrustStatus.VALID_TRUSTED -> LumenEmerald
                                SignatureTrustStatus.VALID_UNTRUSTED -> SigAmber
                                SignatureTrustStatus.INVALID -> LumenRose
                            }
                            val statusLabel = when (sig.status) {
                                SignatureTrustStatus.VALID_TRUSTED -> "Signature Valid ✓ (Trusted)"
                                SignatureTrustStatus.VALID_UNTRUSTED -> "Integrity Verified · Certificate Not Yet Trusted (?)"
                                SignatureTrustStatus.INVALID -> "Signature Check Failed ✗"
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(statusColor.copy(alpha = 0.12f))
                                    .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = statusColor
                                )
                                Text("Signer: ${sig.signerName}", style = MaterialTheme.typography.bodySmall)
                                if (sig.signerOrganization.isNotBlank()) {
                                    Text("Organization: ${sig.signerOrganization}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (sig.issuerName.isNotBlank()) {
                                    Text("Issuer / Detail: ${sig.issuerName}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (sig.signedDateLabel.isNotBlank()) {
                                    Text("Signed On: ${sig.signedDateLabel}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (sig.reason.isNotBlank()) {
                                    Text("Reason: ${sig.reason}", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    text = "Integrity (${sig.digestAlgorithm}): ${if (sig.integrityValid) "PASS · Unmodified" else "FAILED"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sig.integrityValid) LumenEmerald else LumenRose
                                )
                                if (sig.sha256Fingerprint.isNotBlank()) {
                                    Text(
                                        text = "SHA-256: ${sig.sha256Fingerprint.take(35)}…",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (sig.integrityValid && !sig.trustedByUser && !sig.trustedBySystem) {
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = {
                                            TrustedCertificateStore.trustCertificate(context, sig)
                                            signatures = PdfSecurityEngine.refreshTrustStatus(context, signatures)
                                            pageCache.evictAll()
                                            trustVersion++
                                            onFeedback("Certificate trusted! Verified Green Tick ✓ applied.")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                        Text(" Trust Certificate & Verify ✓", color = Color.White)
                                    }
                                } else if (sig.trustedByUser) {
                                    TextButton(
                                        onClick = {
                                            TrustedCertificateStore.removeCertificate(context, sig.sha256Fingerprint)
                                            signatures = PdfSecurityEngine.refreshTrustStatus(context, signatures)
                                            pageCache.evictAll()
                                            trustVersion++
                                            onFeedback("Removed certificate from Trusted list")
                                        }
                                    ) {
                                        Text("Remove from Trusted Certificates", color = LumenRose)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSignatureSheet = false }) { Text("Close") }
            }
        )
    }

    // Print / Save-as-PDF / Share Dialog (supports Verified Green Tick ✓ stamping!)
    if (showPrintSheet) {
        AlertDialog(
            onDismissRequest = { if (!printBusy) showPrintSheet = false },
            title = { Text("Print, Save as PDF & Share") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Android Print lets you send directly to any Wi-Fi/USB printer OR choose \"Save as PDF\" to save a printable file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hasTrustedSig) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenEmerald.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include Verified Green Tick ✓",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = LumenEmerald
                                )
                                Text(
                                    text = "Replaces '?' with verified Green Tick on printout / PDF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = stampGreenTickOnPrint,
                                onCheckedChange = { stampGreenTickOnPrint = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = LumenEmerald)
                            )
                        }
                    }
                    if (bookmarks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                showPrintSheet = false
                                showBookmarksDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = SigAmber, modifier = Modifier.size(17.dp))
                            Text(" View Bookmarks (${bookmarks.size})")
                        }
                    }
                    Button(
                        enabled = !printBusy && renderFile != null,
                        onClick = {
                            val file = renderFile ?: return@Button
                            scope.launch {
                                printBusy = true
                                try {
                                    PdfReaderRepository.printDocument(
                                        context = context,
                                        renderFile = file,
                                        jobTitle = entry.displayName,
                                        signatures = signatures,
                                        includeVerifiedGreenTick = stampGreenTickOnPrint
                                    )
                                    showPrintSheet = false
                                } catch (e: Exception) {
                                    onFeedback(e.message ?: "Print failed")
                                } finally {
                                    printBusy = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(if (printBusy) " Preparing PDF…" else " Print / Save as PDF", color = Color.White)
                    }
                    OutlinedButton(
                        enabled = !printBusy && renderFile != null,
                        onClick = {
                            val file = renderFile ?: return@OutlinedButton
                            scope.launch {
                                printBusy = true
                                try {
                                    val shareReady = PdfReaderRepository.buildPrintablePdfFile(
                                        context = context,
                                        renderFile = file,
                                        signatures = signatures,
                                        includeVerifiedGreenTick = stampGreenTickOnPrint
                                    )
                                    showPrintSheet = false
                                    onSharePdfFile(shareReady, entry.displayName)
                                } catch (e: Exception) {
                                    onFeedback(e.message ?: "Could not prepare PDF for sharing")
                                } finally {
                                    printBusy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            if (wasEncrypted || (hasTrustedSig && stampGreenTickOnPrint)) " Share Unlocked / Verified PDF"
                            else " Share PDF"
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !printBusy, onClick = { showPrintSheet = false }) { Text("Close") }
            }
        )
    }

    // Jump to Page Dialog
    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to Page (1 – $pageCount)") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { raw -> jumpInput = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("Page Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = (jumpInput.toIntOrNull() ?: 1).coerceIn(1, pageCount.coerceAtLeast(1)) - 1
                    showJumpDialog = false
                    scope.launch {
                        if (bookPageMode) pagerState.scrollToPage(target)
                        else listState.scrollToItem(target)
                    }
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Bookmarks Jump List Dialog
    if (showBookmarksDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarksDialog = false },
            title = { Text("Bookmarked Pages") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bookmarks.forEach { pg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .clickable {
                                    showBookmarksDialog = false
                                    scope.launch {
                                        if (bookPageMode) pagerState.scrollToPage(pg)
                                        else listState.scrollToItem(pg)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Page ${pg + 1}", style = MaterialTheme.typography.titleSmall)
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = SigAmber, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBookmarksDialog = false }) { Text("Close") }
            }
        )
    }

    // OCR Extracted Text Copy Dialog
    ocrResultText?.let { text ->
        AlertDialog(
            onDismissRequest = { ocrResultText = null },
            title = { Text("Page ${currentPageIndex + 1} · Extracted Text") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(text = text, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("PDF OCR Text", text))
                    ocrResultText = null
                    onFeedback("Copied text from Page ${currentPageIndex + 1}")
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Copy All")
                }
            },
            dismissButton = {
                TextButton(onClick = { ocrResultText = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun RenderedPdfPageCard(
    pageIndex: Int,
    trustVersion: Int,
    colorFilter: ColorFilter?,
    pageSignatures: List<PdfDigitalSignatureInfo>,
    onTapSignatureWidget: () -> Unit,
    renderBitmap: suspend () -> Bitmap?
) {
    var bmp by remember(pageIndex, trustVersion) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pageIndex, trustVersion) {
        bmp = renderBitmap()
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        val ready = bmp
        if (ready != null && !ready.isRecycled) {
            val ratio = (ready.width.toFloat() / ready.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
            ) {
                val pageW = maxWidth
                val pageH = maxHeight
                Image(
                    bitmap = ready.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.FillWidth,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )
                // Make every embedded signature widget (? or ✓) directly tappable right on the PDF page!
                pageSignatures.forEach { sig ->
                    val rect = sig.widgetRect ?: return@forEach
                    if (rect.width >= 0.02f && rect.height >= 0.01f) {
                        val isUntrusted = sig.status == SignatureTrustStatus.VALID_UNTRUSTED
                        Box(
                            modifier = Modifier
                                .offset(x = pageW * rect.left, y = pageH * rect.top)
                                .size(width = pageW * rect.width, height = pageH * rect.height)
                                .clip(RoundedCornerShape(4.dp))
                                .then(
                                    if (isUntrusted) {
                                        Modifier
                                            .background(SigAmber.copy(alpha = 0.12f))
                                            .border(1.2.dp, SigAmber.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onTapSignatureWidget() }
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.71f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = LumenSky, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun ReaderToolbarAction(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
