package com.lumenscan.app.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.lumenscan.app.utils.PdfUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

data class RecentPdfEntry(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val localFilePath: String,
    val sizeBytes: Long,
    val pageCount: Int = 0,
    val lastPage: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val bookmarkedPages: List<Int> = emptyList()
)

enum class ReaderColorTheme(val label: String) {
    DAY("Day"),
    SEPIA("Sepia"),
    NIGHT("Night")
}

/**
 * Manages the Reader tab's Recent PDFs, per-document reading progress (last page), bookmarks,
 * pinned favorites, safe URI ingestion into private storage, and Verified Green Tick print generation.
 */
object PdfReaderRepository {
    private const val PREFS = "lumenscan_pdf_reader_store"
    private const val KEY_RECENTS = "recent_pdfs_v1"
    private const val MAX_RECENTS = 25

    private fun docsDir(context: Context): File =
        File(context.filesDir, "reader_pdfs").apply { mkdirs() }

    fun loadRecents(context: Context): List<RecentPdfEntry> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RECENTS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val path = o.optString("path").trim()
            if (path.isEmpty() || !File(path).exists()) return@mapNotNull null
            val bmArr = o.optJSONArray("bookmarks")
            val bms = if (bmArr != null) {
                (0 until bmArr.length()).map { bmArr.optInt(it) }.distinct().sorted()
            } else {
                emptyList()
            }
            RecentPdfEntry(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                displayName = o.optString("name", "Document.pdf"),
                localFilePath = path,
                sizeBytes = o.optLong("size", File(path).length()),
                pageCount = o.optInt("pages", 0),
                lastPage = o.optInt("lastPage", 0),
                lastOpenedAt = o.optLong("openedAt", 0L),
                isPinned = o.optBoolean("pinned", false),
                bookmarkedPages = bms
            )
        }.sortedWith(compareByDescending<RecentPdfEntry> { it.isPinned }.thenByDescending { it.lastOpenedAt })
    }.getOrDefault(emptyList())

    fun saveRecents(context: Context, list: List<RecentPdfEntry>) {
        val trimmed = list
            .sortedWith(compareByDescending<RecentPdfEntry> { it.isPinned }.thenByDescending { it.lastOpenedAt })
            .take(MAX_RECENTS)
        val keepPaths = trimmed.map { it.localFilePath }.toSet()

        // Clean up evicted cached copies inside private reader_pdfs folder
        docsDir(context).listFiles()?.forEach { f ->
            if (f.isFile && !keepPaths.contains(f.absolutePath)) {
                runCatching { f.delete() }
            }
        }

        val arr = JSONArray()
        trimmed.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("name", e.displayName)
                    put("path", e.localFilePath)
                    put("size", e.sizeBytes)
                    put("pages", e.pageCount)
                    put("lastPage", e.lastPage)
                    put("openedAt", e.lastOpenedAt)
                    put("pinned", e.isPinned)
                    put("bookmarks", JSONArray().apply { e.bookmarkedPages.forEach { put(it) } })
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENTS, arr.toString())
            .apply()
    }

    /**
     * Copies an external content:// or file:// PDF URI safely into private reader storage so
     * it remains accessible across restarts even after temporary OS URI grants expire.
     */
    suspend fun ingestPdfUri(context: Context, uri: Uri): RecentPdfEntry? = withContext(Dispatchers.IO) {
        val rawName = resolveDisplayName(context, uri)
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifEmpty { "Document_${System.currentTimeMillis()}.pdf" }
        val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"

        val id = UUID.randomUUID().toString()
        val destFile = File(docsDir(context), "pdf_${id.take(12)}.pdf")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching false
            destFile.length() > 0L
        }.getOrDefault(false)

        if (!copied) {
            runCatching { destFile.delete() }
            return@withContext null
        }

        val entry = RecentPdfEntry(
            id = id,
            displayName = finalName,
            localFilePath = destFile.absolutePath,
            sizeBytes = destFile.length(),
            lastOpenedAt = System.currentTimeMillis()
        )
        val updated = listOf(entry) + loadRecents(context)
        saveRecents(context, updated)
        entry
    }

    /**
     * Registers an existing local PDF file (e.g., exported from Library) into Reader recents.
     */
    suspend fun ingestLocalFile(context: Context, sourceFile: File, displayName: String): RecentPdfEntry? =
        withContext(Dispatchers.IO) {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext null
            val cleanName = displayName.trim().ifEmpty { sourceFile.name }.let {
                if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf"
            }
            val existing = loadRecents(context).firstOrNull {
                it.displayName.equals(cleanName, ignoreCase = true) && it.sizeBytes == sourceFile.length()
            }
            if (existing != null && File(existing.localFilePath).exists()) {
                val bumped = existing.copy(lastOpenedAt = System.currentTimeMillis())
                val updated = listOf(bumped) + loadRecents(context).filterNot { it.id == existing.id }
                saveRecents(context, updated)
                return@withContext bumped
            }

            val id = UUID.randomUUID().toString()
            val destFile = File(docsDir(context), "pdf_${id.take(12)}.pdf")
            runCatching { sourceFile.copyTo(destFile, overwrite = true) }.getOrNull() ?: return@withContext null

            val entry = RecentPdfEntry(
                id = id,
                displayName = cleanName,
                localFilePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                lastOpenedAt = System.currentTimeMillis()
            )
            val updated = listOf(entry) + loadRecents(context)
            saveRecents(context, updated)
            entry
        }

    fun updateEntryProgress(
        context: Context,
        entryId: String,
        lastPage: Int,
        pageCount: Int,
        bookmarkedPages: List<Int>? = null
    ): List<RecentPdfEntry> {
        val current = loadRecents(context)
        val next = current.map { e ->
            if (e.id == entryId) {
                e.copy(
                    lastPage = lastPage.coerceAtLeast(0),
                    pageCount = pageCount.coerceAtLeast(e.pageCount),
                    lastOpenedAt = System.currentTimeMillis(),
                    bookmarkedPages = bookmarkedPages ?: e.bookmarkedPages
                )
            } else e
        }
        saveRecents(context, next)
        return loadRecents(context)
    }

    fun togglePin(context: Context, entryId: String): List<RecentPdfEntry> {
        val next = loadRecents(context).map { e ->
            if (e.id == entryId) e.copy(isPinned = !e.isPinned) else e
        }
        saveRecents(context, next)
        return loadRecents(context)
    }

    fun deleteEntry(context: Context, entryId: String): List<RecentPdfEntry> {
        val current = loadRecents(context)
        current.firstOrNull { it.id == entryId }?.let { entry ->
            runCatching { File(entry.localFilePath).delete() }
        }
        val next = current.filterNot { it.id == entryId }
        saveRecents(context, next)
        return loadRecents(context)
    }

    /**
     * Produces a printable/shareable PDF file. When verified Green Tick stamping is requested and
     * at least one cryptographically valid & trusted signature has a visual widget, each page is
     * rasterized cleanly at print-grade resolution with the verified Green Tick ✓ baked onto the
     * signature box (replacing the default '?' appearance) for crisp printing or Save-as-PDF.
     */
    suspend fun buildPrintablePdfFile(
        context: Context,
        renderFile: File,
        signatures: List<PdfDigitalSignatureInfo>,
        includeVerifiedGreenTick: Boolean
    ): File = withContext(Dispatchers.IO) {
        val trustedWidgets = if (includeVerifiedGreenTick) {
            signatures.filter {
                it.status == SignatureTrustStatus.VALID_TRUSTED &&
                    it.pageIndex >= 0 &&
                    it.widgetRect != null
            }
        } else {
            emptyList()
        }

        // Fast zero-loss vector pass-through when no Green Tick overlay needs baking
        if (trustedWidgets.isEmpty()) {
            return@withContext renderFile
        }

        val outDir = File(context.cacheDir, "reader_print").apply { mkdirs() }
        val outFile = File(outDir, "verified_print_${System.currentTimeMillis()}.pdf")
        val pfd = ParcelFileDescriptor.open(renderFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val outDoc = PdfDocument()

        try {
            val scale = 2.4f // ~173–220 DPI crisp print clarity without excessive memory
            for (pageIdx in 0 until renderer.pageCount) {
                val page = renderer.openPage(pageIdx)
                val ptW = page.width.coerceAtLeast(1)
                val ptH = page.height.coerceAtLeast(1)
                val bmpW = (ptW * scale).roundToInt().coerceIn(300, 2200)
                val bmpH = (ptH * scale).roundToInt().coerceIn(300, 3100)

                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                page.close()

                // Bake crisp Green Tick ✓ onto every verified trusted signature box on this page
                val pageSigs = trustedWidgets.filter { it.pageIndex == pageIdx }
                if (pageSigs.isNotEmpty()) {
                    val bmpCanvas = Canvas(bmp)
                    pageSigs.forEach { sig ->
                        PdfSecurityEngine.drawVerifiedGreenTickOnCanvas(
                            canvas = bmpCanvas,
                            pageWidthPx = bmpW.toFloat(),
                            pageHeightPx = bmpH.toFloat(),
                            sig = sig
                        )
                    }
                }

                val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, pageIdx + 1).create()
                val outPage = outDoc.startPage(pageInfo)
                val destRect = android.graphics.Rect(0, 0, ptW, ptH)
                outPage.canvas.drawBitmap(bmp, null, destRect, null)
                outDoc.finishPage(outPage)
                bmp.recycle()
            }
            outFile.outputStream().use { outDoc.writeTo(it) }
            outFile
        } finally {
            runCatching { outDoc.close() }
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    /**
     * Triggers Android's native PrintManager dialog (supports Wi-Fi/USB Printers + Save as PDF).
     */
    suspend fun printDocument(
        context: Context,
        renderFile: File,
        jobTitle: String,
        signatures: List<PdfDigitalSignatureInfo>,
        includeVerifiedGreenTick: Boolean
    ) {
        val printable = buildPrintablePdfFile(context, renderFile, signatures, includeVerifiedGreenTick)
        withContext(Dispatchers.Main) {
            PdfUtils.printPdfFile(context, printable, jobTitle.substringBeforeLast('.'))
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Document.pdf" } ?: "Document.pdf"
    }
}
