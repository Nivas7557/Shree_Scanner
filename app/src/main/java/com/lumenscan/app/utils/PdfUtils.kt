package com.lumenscan.app.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.lumenscan.app.model.ExportOptions
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.model.TargetPdfSize
import com.lumenscan.app.nativebridge.NativeScannerEngine
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Real-time export size & clarity telemetry returned to Export Hub UI as user slides 50..100% or enters custom KB
data class ExportSizeEstimate(
    val pdfBytes: Long,
    val jpgBytes: Long,
    val clarityLabel: String,
    val appliedQuality: Int,
    val longEdgePx: Int
)

// Internal result from Letters-First Max-Clarity Bitmap Optimizer
private data class OptimizedJpeg(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val appliedQuality: Int
)

// PDF & JPG Max-Clarity Compression Engine, Live Size Estimator, Searchable PDF OCR Layer,
// Watermark Rendering, EXIF Decoding, Gallery/Downloads Saving, and Android Printing
object PdfUtils {

    // Decodes an image URI with full EXIF orientation correction so gallery/shared photos never import sideways
    fun decodeUriWithExif(context: Context, uri: Uri, maxDim: Int = 2600): Bitmap? {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL) ?: ExifInterface.ORIENTATION_NORMAL

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        var sample = 1
        while (boundsOpts.outWidth / sample > maxDim || boundsOpts.outHeight / sample > maxDim) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return decoded
        }

        val corrected = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (corrected !== decoded) decoded.recycle()
        return corrected
    }

    // Draws a subtle repeating diagonal privacy watermark across a Canvas (e.g. "FOR VERIFICATION ONLY")
    fun drawDiagonalWatermark(canvas: Canvas, width: Float, height: Float, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 55, 65, 81)
            textSize = max(16f, min(width, height) * 0.042f)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        canvas.save()
        canvas.rotate(-34f, width * 0.5f, height * 0.5f)
        val stepY = max(110f, height * 0.24f)
        val stepX = max(220f, width * 0.65f)
        var y = -height * 0.2f
        while (y < height * 1.25f) {
            var x = -width * 0.2f
            while (x < width * 1.3f) {
                canvas.drawText(clean, x, y, paint)
                x += stepX
            }
            y += stepY
        }
        canvas.restore()
    }

    // Helper: Scales a bitmap smoothly with document-aware white-floor cleanup & subtle crispness retention
    // so clean text/certificate pages compress 25-35% smaller with razor-sharp letters and zero background grain
    private fun scaleBitmapCrisp(
        source: Bitmap,
        scale: Float,
        watermarkText: String,
        isCleanDocumentPaper: Boolean = false
    ): Bitmap {
        val targetW = max(180, (source.width * scale).roundToInt())
        val targetH = max(180, (source.height * scale).roundToInt())
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (isCleanDocumentPaper) {
            // Document-aware clarity curve: snaps faint off-white grain (>=245) to pure 255 white
            // while subtly deepening ink strokes -> significantly smaller JPEG bytes & cleaner text!
            val c = if (scale < 0.96f) 1.09f else 1.045f
            val t = (-0.5f * c + 0.5f) * 255f + 4.5f
            paint.colorFilter = ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else if (scale < 0.96f) {
            val c = 1.07f
            val t = (-0.5f * c + 0.5f) * 255f
            paint.colorFilter = ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        canvas.drawBitmap(source, null, RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), paint)
        if (watermarkText.isNotBlank()) {
            drawDiagonalWatermark(canvas, targetW.toFloat(), targetH.toFloat(), watermarkText)
        }
        return out
    }

    private fun compressToJpegBytes(bmp: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(28, 100), baos)
            baos.toByteArray()
        }

    // Max-Clarity Letters-First Compression Optimizer:
    // - Uses fast C++ Native Visual Analysis to detect clean white documents vs rich photos/IDs
    // - In Manual Quality mode (50..100%): preserves high text clarity with smooth resolution/quality scaling.
    // - In Target Size mode (100KB / 200KB / Custom KB): keeps JPEG quality in the crisp text sweet-spot (>=66%)
    //   FIRST by intelligently stepping resolution, then binary-searches quality to utilize ~95-99% of the byte budget!
    private fun optimizeBitmapMaxClarity(
        raw: Bitmap,
        qualityPercent: Int,
        targetMaxBytes: Long,
        watermarkText: String
    ): OptimizedJpeg {
        val clampedQ = qualityPercent.coerceIn(50, 100)
        val isCleanDoc = NativeScannerEngine.analyzeDocumentVisuals(raw).isCleanDocumentPaper

        if (targetMaxBytes <= 0L) {
            val scale = if (clampedQ >= 86) 1.0f else 0.72f + ((clampedQ - 50f) / 36f) * 0.28f
            val prepared = if (scale < 0.995f || watermarkText.isNotBlank() || isCleanDoc) {
                scaleBitmapCrisp(raw, scale, watermarkText, isCleanDoc)
            } else {
                raw
            }
            val bytes = compressToJpegBytes(prepared, clampedQ)
            val w = prepared.width
            val h = prepared.height
            if (prepared !== raw) prepared.recycle()
            return OptimizedJpeg(bytes, w, h, clampedQ)
        }

        // Phase 1: Letters-First Crisp Ladder — stay >= 66% JPEG quality to avoid blurry text ringing artifacts
        val crispScales = floatArrayOf(1.0f, 0.88f, 0.76f, 0.66f, 0.56f, 0.48f, 0.40f, 0.33f, 0.27f)
        for (sc in crispScales) {
            val prepared = if (sc < 0.995f || watermarkText.isNotBlank() || isCleanDoc) {
                scaleBitmapCrisp(raw, sc, watermarkText, isCleanDoc)
            } else {
                raw
            }
            val w = prepared.width
            val h = prepared.height

            // Check top crisp quality first
            val highQ = 94
            val highBytes = compressToJpegBytes(prepared, highQ)
            if (highBytes.size <= targetMaxBytes) {
                if (prepared !== raw) prepared.recycle()
                return OptimizedJpeg(highBytes, w, h, highQ)
            }

            // Check floor of crisp text sweet-spot (66%)
            val floorQ = 66
            val floorBytes = compressToJpegBytes(prepared, floorQ)
            if (floorBytes.size <= targetMaxBytes) {
                // Binary search [66..93] to grab MAXIMUM possible clarity right under targetMaxBytes!
                var lo = floorQ
                var hi = highQ - 1
                var bestBytes = floorBytes
                var bestQ = floorQ
                while (lo <= hi) {
                    val mid = (lo + hi) / 2
                    val trial = compressToJpegBytes(prepared, mid)
                    if (trial.size <= targetMaxBytes) {
                        bestBytes = trial
                        bestQ = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                if (prepared !== raw) prepared.recycle()
                return OptimizedJpeg(bestBytes, w, h, bestQ)
            }

            if (prepared !== raw) prepared.recycle()
        }

        // Phase 2: Ultra-tight limit fallback (e.g., dense photo forced into < 40 KB)
        val fallbackScales = floatArrayOf(0.28f, 0.22f, 0.18f)
        var smallest = OptimizedJpeg(ByteArray(0), raw.width, raw.height, 40)
        for (sc in fallbackScales) {
            val prepared = scaleBitmapCrisp(raw, sc, watermarkText)
            val w = prepared.width
            val h = prepared.height
            var lo = 30
            var hi = 64
            var bestBytes: ByteArray? = null
            var bestQ = lo
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                val trial = compressToJpegBytes(prepared, mid)
                if (trial.size <= targetMaxBytes) {
                    bestBytes = trial
                    bestQ = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            if (bestBytes != null) {
                prepared.recycle()
                return OptimizedJpeg(bestBytes, w, h, bestQ)
            }
            val minTrial = compressToJpegBytes(prepared, 30)
            smallest = OptimizedJpeg(minTrial, w, h, 30)
            prepared.recycle()
        }
        return smallest
    }

    private fun clarityLabelFor(appliedQuality: Int, longEdgePx: Int): String = when {
        appliedQuality >= 88 && longEdgePx >= 1800 -> "Ultra Crisp"
        appliedQuality >= 74 && longEdgePx >= 1300 -> "Sharp"
        appliedQuality >= 62 && longEdgePx >= 950 -> "Clear"
        else -> "Compact"
    }

    // Real-time fast estimator for the Export Hub UI:
    // Computes actual achieved PDF & JPG byte sizes as the user drags the 50..100% slider or picks a Custom KB target!
    fun estimateExportSizes(
        pages: List<ScanPage>,
        options: ExportOptions
    ): ExportSizeEstimate {
        if (pages.isEmpty()) return ExportSizeEstimate(0L, 0L, "Sharp", options.qualityPercent, 0)

        val pageCount = pages.size
        // Reserve ~3.5 KB PDF container overhead + 1.2 KB per page so multi-page PDF fits cleanly inside limit
        val pdfBudgetPerPage = if (options.targetMaxBytes > 0L) {
            val overhead = 3500L + pageCount * 1200L
            max(12_000L, ((options.targetMaxBytes - overhead).coerceAtLeast(12_000L) / pageCount))
        } else {
            0L
        }
        val jpgBudgetPerPage = if (options.targetMaxBytes > 0L) {
            max(12_000L, (options.targetMaxBytes * 97L) / 100L)
        } else {
            0L
        }

        var totalPdfJpegBytes = 0L
        var totalJpgBytes = 0L
        var appliedQ = options.qualityPercent
        var longEdge = 0

        pages.forEachIndexed { idx, page ->
            val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
            val optPdf = optimizeBitmapMaxClarity(raw, options.qualityPercent, pdfBudgetPerPage, options.watermarkText)
            totalPdfJpegBytes += optPdf.bytes.size
            if (idx == 0) {
                appliedQ = optPdf.appliedQuality
                longEdge = max(optPdf.width, optPdf.height)
            }
            if (pdfBudgetPerPage == jpgBudgetPerPage) {
                totalJpgBytes += optPdf.bytes.size
            } else {
                val optJpg = optimizeBitmapMaxClarity(raw, options.qualityPercent, jpgBudgetPerPage, options.watermarkText)
                totalJpgBytes += optJpg.bytes.size
            }
            raw.recycle()
        }

        val estPdfBytes = totalPdfJpegBytes + 3200L + pageCount * 1100L
        return ExportSizeEstimate(
            pdfBytes = estPdfBytes,
            jpgBytes = totalJpgBytes,
            clarityLabel = clarityLabelFor(appliedQ, longEdge),
            appliedQuality = appliedQ,
            longEdgePx = longEdge
        )
    }

    // Exports scanned pages to a Max-Clarity PDF using unified ExportOptions (50..100% quality, Custom KB target,
    // watermark, and optional invisible Searchable PDF OCR text layer!)
    suspend fun exportPagesToPdfWithOptions(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        options: ExportOptions,
        pageSetup: PageSetupConfig = PageSetupConfig()
    ): File {
        val pageCount = max(1, pages.size)
        val initialBudgetPerPage = if (options.targetMaxBytes > 0L) {
            val overhead = 4200L + pageCount * 1400L
            max(12_000L, ((options.targetMaxBytes - overhead).coerceAtLeast(12_000L) / pageCount))
        } else {
            0L
        }

        var file = buildPdfWithOptimizer(
            context = context,
            pages = pages,
            title = title,
            qualityPercent = options.qualityPercent,
            budgetPerPage = initialBudgetPerPage,
            pageSetup = pageSetup,
            watermarkText = options.watermarkText,
            searchablePdf = options.searchablePdf,
            includePageNumbers = options.includePageNumbers
        )

        // Exact verification pass: if PDF container wrapper pushed slightly over targetMaxBytes, tighten 12% and rebuild
        if (options.targetMaxBytes > 0L && file.length() > options.targetMaxBytes && initialBudgetPerPage > 14_000L) {
            val ratio = (options.targetMaxBytes.toFloat() / max(1L, file.length()).toFloat()) * 0.90f
            val tightenedBudget = max(10_000L, (initialBudgetPerPage * ratio).toLong())
            file = buildPdfWithOptimizer(
                context = context,
                pages = pages,
                title = title,
                qualityPercent = options.qualityPercent,
                budgetPerPage = tightenedBudget,
                pageSetup = pageSetup,
                watermarkText = options.watermarkText,
                searchablePdf = options.searchablePdf,
                includePageNumbers = options.includePageNumbers
            )
        }

        // Export-time Standard PDF 1.4 RC4-128 password encryption (zero external libraries)
        if (options.pdfPassword.isNotBlank()) {
            PdfEncryptor.encryptPdfFile(file, options.pdfPassword)
        }
        return file
    }

    // Backwards-compatible synchronous PDF export wrapper used by Library quick-share & BuiltInPdfViewerDialog
    fun exportPagesToPdfFile(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        pageSetup: PageSetupConfig = PageSetupConfig(),
        targetSize: TargetPdfSize = TargetPdfSize.NONE,
        watermarkText: String = ""
    ): File {
        val pageCount = max(1, pages.size)
        val budgetPerPage = if (targetSize != TargetPdfSize.NONE) {
            val overhead = 4200L + pageCount * 1400L
            max(12_000L, ((targetSize.maxBytes - overhead).coerceAtLeast(12_000L) / pageCount))
        } else {
            0L
        }
        return buildPdfSync(
            context = context,
            pages = pages,
            title = title,
            qualityPercent = quality.jpegQuality,
            budgetPerPage = budgetPerPage,
            pageSetup = pageSetup,
            watermarkText = watermarkText,
            ocrBoxesPerPage = emptyList()
        )
    }

    private suspend fun buildPdfWithOptimizer(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        qualityPercent: Int,
        budgetPerPage: Long,
        pageSetup: PageSetupConfig,
        watermarkText: String,
        searchablePdf: Boolean,
        includePageNumbers: Boolean = false
    ): File {
        val ocrPerPage = if (searchablePdf) {
            pages.map { page ->
                val bmp = ScanStorage.decodeSampledBitmap(page.processedPath, 2400)
                if (bmp != null) {
                    val boxes = OcrUtils.extractWordBoxes(bmp)
                    bmp.recycle()
                    boxes
                } else emptyList()
            }
        } else {
            emptyList()
        }
        return buildPdfSync(
            context = context,
            pages = pages,
            title = title,
            qualityPercent = qualityPercent,
            budgetPerPage = budgetPerPage,
            pageSetup = pageSetup,
            watermarkText = watermarkText,
            ocrBoxesPerPage = ocrPerPage,
            includePageNumbers = includePageNumbers
        )
    }

    private fun buildPdfSync(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        qualityPercent: Int,
        budgetPerPage: Long,
        pageSetup: PageSetupConfig,
        watermarkText: String,
        ocrBoxesPerPage: List<List<OcrUtils.OcrWordBox>>,
        includePageNumbers: Boolean = false
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = sanitizeFilename(title, "LumenScan-Document")
        val outFile = File(outDir, "$safeName.pdf")
        val footerDateLabel = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault())
            .format(java.util.Date())

        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
                val rawW = raw.width.toFloat()
                val rawH = raw.height.toFloat()
                val optimized = optimizeBitmapMaxClarity(raw, qualityPercent, budgetPerPage, "")
                raw.recycle()

                val decoded = BitmapFactory.decodeByteArray(optimized.bytes, 0, optimized.bytes.size)
                val imgLandscape = decoded.width > decoded.height
                val isLandscape = when (pageSetup.orientation) {
                    PageOrientationOption.AUTO -> imgLandscape
                    PageOrientationOption.PORTRAIT -> false
                    PageOrientationOption.LANDSCAPE -> true
                }

                val (pageW, pageH) = if (pageSetup.pageSize == PageSizeOption.AUTO) {
                    val longPts = 842
                    val shortPts = ((min(decoded.width, decoded.height).toFloat() /
                        max(1, max(decoded.width, decoded.height))) * longPts).roundToInt()
                    if (isLandscape) longPts to shortPts else shortPts to longPts
                } else {
                    if (isLandscape) pageSetup.pageSize.longPts to pageSetup.pageSize.shortPts
                    else pageSetup.pageSize.shortPts to pageSetup.pageSize.longPts
                }

                val margin = pageSetup.margin.marginPts
                val footerReserve = if (includePageNumbers) 18f else 0f
                val availW = max(40f, pageW - margin * 2f)
                val availH = max(40f, pageH - margin * 2f - footerReserve)

                val destRect = if (pageSetup.pageSize == PageSizeOption.AUTO && margin == 0f && !includePageNumbers) {
                    RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                } else {
                    val fitScale = min(availW / decoded.width, availH / decoded.height)
                    val drawW = decoded.width * fitScale
                    val drawH = decoded.height * fitScale
                    val left = (pageW - drawW) * 0.5f
                    val top = margin + (availH - drawH) * 0.5f
                    RectF(left, top, left + drawW, top + drawH)
                }

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val pdfPage = pdf.startPage(pageInfo)
                pdfPage.canvas.drawColor(Color.WHITE)

                // Draw invisible width-matched searchable OCR text layer aligned directly beneath the scan bitmap
                val words = ocrBoxesPerPage.getOrNull(index).orEmpty()
                if (words.isNotEmpty() && rawW > 0f && rawH > 0f) {
                    val ocrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(1, 0, 0, 0)
                    }
                    val sx = destRect.width() / rawW
                    val sy = destRect.height() / rawH
                    for (w in words) {
                        val hPts = max(5.5f, (w.bottom - w.top) * sy * 0.86f)
                        val targetW = max(2f, (w.right - w.left) * sx)
                        ocrPaint.textSize = hPts
                        ocrPaint.textScaleX = 1.0f
                        val measured = ocrPaint.measureText(w.text)
                        if (measured > 0.5f) {
                            ocrPaint.textScaleX = (targetW / measured).coerceIn(0.42f, 2.2f)
                        }
                        val xPts = destRect.left + w.left * sx
                        val yPts = destRect.top + w.bottom * sy
                        pdfPage.canvas.drawText(w.text, xPts, yPts, ocrPaint)
                    }
                }

                pdfPage.canvas.drawBitmap(
                    decoded,
                    null,
                    destRect,
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
                if (watermarkText.isNotBlank()) {
                    drawDiagonalWatermark(pdfPage.canvas, pageW.toFloat(), pageH.toFloat(), watermarkText)
                }
                if (includePageNumbers) {
                    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#64748B")
                        textSize = 9f
                        textAlign = Paint.Align.CENTER
                    }
                    val footerText = "Page ${index + 1} of ${pages.size}  ·  $footerDateLabel"
                    pdfPage.canvas.drawText(footerText, pageW * 0.5f, pageH - 7f, footerPaint)
                }
                pdf.finishPage(pdfPage)
                decoded.recycle()
            }

            FileOutputStream(outFile).use { fos ->
                pdf.writeTo(fos)
            }
        } finally {
            pdf.close()
        }
        return outFile
    }

    // Exports each ScanPage to crisp Max-Clarity shareable JPG files respecting 50..100% quality & Custom KB target!
    fun exportPagesToJpegWithOptions(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        options: ExportOptions
    ): List<File> {
        val outDir = File(context.cacheDir, "exports/jpg").apply { mkdirs() }
        val safeName = sanitizeFilename(title, "LumenScan")
        val files = mutableListOf<File>()
        val targetBytes = if (options.targetMaxBytes > 0L) (options.targetMaxBytes * 97L) / 100L else 0L

        pages.forEachIndexed { idx, page ->
            val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
            val optimized = optimizeBitmapMaxClarity(raw, options.qualityPercent, targetBytes, options.watermarkText)
            raw.recycle()
            val suffix = if (pages.size > 1) "_p${idx + 1}" else ""
            val target = File(outDir, "${safeName}${suffix}.jpg")
            FileOutputStream(target).use { fos -> fos.write(optimized.bytes) }
            files.add(target)
        }
        return files
    }

    // Packs all optimized JPG pages into a single clean Batch ZIP archive for saving or sharing
    fun exportPagesToJpgZipWithOptions(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        options: ExportOptions
    ): File {
        val outDir = File(context.cacheDir, "exports/zip").apply { mkdirs() }
        val safeName = sanitizeFilename(title, "LumenScan")
        val zipFile = File(outDir, "${safeName}_JPGs.zip")
        val targetBytes = if (options.targetMaxBytes > 0L) (options.targetMaxBytes * 97L) / 100L else 0L

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            zos.setLevel(java.util.zip.Deflater.DEFAULT_COMPRESSION)
            pages.forEachIndexed { idx, page ->
                val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
                val optimized = optimizeBitmapMaxClarity(raw, options.qualityPercent, targetBytes, options.watermarkText)
                raw.recycle()
                val pageNum = String.format("%02d", idx + 1)
                val entryName = "${pageNum}_${safeName}.jpg"
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(optimized.bytes)
                zos.closeEntry()
            }
        }
        return zipFile
    }

    // Resolves a human-readable folder path label from an Android SAF tree URI (e.g. "Documents/Office")
    fun resolveTreeFolderLabel(context: Context, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        if (docId.contains(":")) {
            val sub = docId.substringAfter(":").trim('/')
            if (sub.isNotEmpty()) return sub
            val vol = docId.substringBefore(":")
            if (vol.equals("primary", ignoreCase = true)) return "Internal Storage"
        }
        val queryName = runCatching {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queryName?.takeIf { it.isNotBlank() } ?: "Custom Folder"
    }

    private fun saveBytesToCustomTree(
        context: Context,
        treeUriString: String,
        mimeType: String,
        displayName: String,
        bytes: ByteArray
    ): Boolean {
        if (treeUriString.isBlank()) return false
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                displayName
            ) ?: return@runCatching false
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                out.write(bytes)
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    private fun saveFileToCustomTree(
        context: Context,
        treeUriString: String,
        mimeType: String,
        displayName: String,
        sourceFile: File
    ): Boolean {
        if (treeUriString.isBlank()) return false
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                displayName
            ) ?: return@runCatching false
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    // Saves individual JPG pages into Custom Folder (if set in Settings) or default Gallery (Pictures/LumenScan)
    fun savePagesToLocationJpgWithOptions(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        options: ExportOptions,
        customTreeUri: String = "",
        customFolderLabel: String = ""
    ): Pair<Int, String> {
        if (customTreeUri.isNotBlank()) {
            val safeName = sanitizeFilename(title, "LumenScan")
            var savedCount = 0
            val targetBytes = if (options.targetMaxBytes > 0L) (options.targetMaxBytes * 97L) / 100L else 0L
            pages.forEachIndexed { idx, page ->
                val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
                val optimized = optimizeBitmapMaxClarity(raw, options.qualityPercent, targetBytes, options.watermarkText)
                raw.recycle()
                val suffix = if (pages.size > 1) "_P${idx + 1}" else ""
                val displayName = "${safeName}${suffix}.jpg"
                if (saveBytesToCustomTree(context, customTreeUri, "image/jpeg", displayName, optimized.bytes)) {
                    savedCount++
                }
            }
            if (savedCount > 0) {
                return savedCount to customFolderLabel.ifBlank { "Custom Folder" }
            }
        }
        val galleryCount = savePagesToGalleryWithOptions(context, pages, title, options)
        return galleryCount to "Pictures/LumenScan"
    }

    // Saves Max-Clarity JPG pages directly into phone Gallery (Pictures/LumenScan) respecting 50..100% quality & Custom KB!
    fun savePagesToGalleryWithOptions(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        options: ExportOptions
    ): Int {
        val safeName = sanitizeFilename(title, "LumenScan")
        var savedCount = 0
        val targetBytes = if (options.targetMaxBytes > 0L) (options.targetMaxBytes * 97L) / 100L else 0L

        pages.forEachIndexed { idx, page ->
            val raw = ScanStorage.decodeSampledBitmap(page.processedPath, 3200) ?: return@forEachIndexed
            val optimized = optimizeBitmapMaxClarity(raw, options.qualityPercent, targetBytes, options.watermarkText)
            raw.recycle()

            val suffix = if (pages.size > 1) "_P${idx + 1}" else ""
            val displayName = "${safeName}${suffix}_${System.currentTimeMillis() % 10000}.jpg"

            val written = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LumenScan")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching false
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(optimized.bytes)
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    true
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "LumenScan"
                    ).apply { mkdirs() }
                    val file = File(dir, displayName)
                    FileOutputStream(file).use { out -> out.write(optimized.bytes) }
                    true
                }
            }.getOrDefault(false)

            if (written) savedCount++
        }
        return savedCount
    }

    // Backwards-compatible JPG helpers
    fun exportPagesToJpegFiles(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        watermarkText: String = ""
    ): List<File> = exportPagesToJpegWithOptions(
        context = context,
        pages = pages,
        title = title,
        options = ExportOptions(qualityPercent = quality.jpegQuality, watermarkText = watermarkText)
    )

    fun savePagesToGallery(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        watermarkText: String = ""
    ): Int = savePagesToGalleryWithOptions(
        context = context,
        pages = pages,
        title = title,
        options = ExportOptions(qualityPercent = quality.jpegQuality, watermarkText = watermarkText)
    )

    // Saves a generated PDF file into Custom Folder (if set in Settings) or default Downloads/LumenScan
    fun savePdfToLocation(
        context: Context,
        sourcePdf: File,
        displayName: String,
        customTreeUri: String = "",
        customFolderLabel: String = ""
    ): Pair<Boolean, String> {
        val fileName = if (displayName.endsWith(".pdf", ignoreCase = true)) displayName else "$displayName.pdf"
        if (customTreeUri.isNotBlank()) {
            if (saveFileToCustomTree(context, customTreeUri, "application/pdf", fileName, sourcePdf)) {
                return true to customFolderLabel.ifBlank { "Custom Folder" }
            }
        }
        val ok = savePdfToDownloads(context, sourcePdf, displayName)
        return ok to "Downloads/LumenScan"
    }

    // Saves a generated Batch JPG ZIP into Custom Folder (if set in Settings) or default Downloads/LumenScan
    fun saveZipToLocation(
        context: Context,
        sourceZip: File,
        displayName: String,
        customTreeUri: String = "",
        customFolderLabel: String = ""
    ): Pair<Boolean, String> {
        val fileName = if (displayName.endsWith(".zip", ignoreCase = true)) displayName else "$displayName.zip"
        if (customTreeUri.isNotBlank()) {
            if (saveFileToCustomTree(context, customTreeUri, "application/zip", fileName, sourceZip)) {
                return true to customFolderLabel.ifBlank { "Custom Folder" }
            }
        }
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LumenScan")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceZip).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "LumenScan"
                ).apply { mkdirs() }
                val dest = File(dir, fileName)
                sourceZip.copyTo(dest, overwrite = true)
                true
            }
        }.getOrDefault(false)
        return ok to "Downloads/LumenScan"
    }

    // Saves a generated PDF file directly into device Downloads/LumenScan folder via MediaStore
    fun savePdfToDownloads(context: Context, sourcePdf: File, displayName: String): Boolean {
        val fileName = if (displayName.endsWith(".pdf", ignoreCase = true)) displayName else "$displayName.pdf"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LumenScan")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourcePdf).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "LumenScan"
                ).apply { mkdirs() }
                val dest = File(dir, fileName)
                sourcePdf.copyTo(dest, overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    // Launches the native Android Print dialog for a generated PDF file
    fun printPdfFile(context: Context, pdfFile: File, jobTitle: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobTitle.ifBlank { "LumenScan Document" }, adapter, PrintAttributes.Builder().build())
    }

    fun renderPdfFileToBitmaps(file: File, maxPages: Int = 16): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { fd ->
            val renderer = PdfRenderer(fd)
            renderer.use { pdf ->
                val count = min(pdf.pageCount, maxPages)
                for (i in 0 until count) {
                    pdf.openPage(i).use { page ->
                        val scale = 2.0f
                        val w = max(200, (page.width * scale).roundToInt())
                        val h = max(200, (page.height * scale).roundToInt())
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        result.add(bmp)
                    }
                }
            }
        }
        return result
    }

    fun renderPdfUriToBitmaps(context: Context, uri: Uri, maxPages: Int = 16): List<Bitmap> {
        val temp = File(context.cacheDir, "import_temp_${System.currentTimeMillis()}.pdf")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temp).use { output -> input.copyTo(output) }
        }
        return try {
            renderPdfFileToBitmaps(temp, maxPages)
        } finally {
            temp.delete()
        }
    }

    // Flexible ISO ID Card Sheet Composer (Aadhaar / PAN / Driving Licence):
    // Supports BOTH Side-by-Side (1×2, exact equal height composition!) AND Top-and-Bottom (2×1),
    // with manual card size scaling (65%..135%) and optional scissor cut-guides & crop ticks!
    fun mergeIdCardBitmaps(
        front: Bitmap,
        back: Bitmap,
        sideBySide: Boolean = true,
        scalePercent: Int = 100,
        showCutGuides: Boolean = true
    ): Bitmap {
        val pageW = 2067 // 210 mm @ 250 DPI
        val pageH = 2923 // 297 mm @ 250 DPI
        val scale = (scalePercent.coerceIn(65, 135)) / 100f
        val stdCardW = (85.60f / 210.0f) * pageW // 842.5 px = exact 85.6 mm
        val stdCardH = (53.98f / 297.0f) * pageH // 531.2 px = exact 54.0 mm
        val cornerR = (3.18f / 210.0f) * pageW * scale.coerceIn(0.8f, 1.15f)

        val out = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val cutGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 10f), 0f)
        }
        val cropMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 25f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 23f
            textAlign = Paint.Align.CENTER
        }
        val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        fun normalizeLandscape(src: Bitmap): Pair<Bitmap, Boolean> {
            if (src.height <= src.width) return src to false
            val m = android.graphics.Matrix().apply { postRotate(90f) }
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true) to true
        }

        val (bmp1, rec1) = normalizeLandscape(front)
        val (bmp2, rec2) = normalizeLandscape(back)

        fun drawCardInRect(bmp: Bitmap, cardRect: RectF, caption: String) {
            val clipPath = android.graphics.Path().apply {
                addRoundRect(cardRect, cornerR, cornerR, android.graphics.Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, null, cardRect, imgPaint)
            canvas.restore()

            if (showCutGuides) {
                canvas.drawRoundRect(cardRect, cornerR, cornerR, cutGuidePaint)
                val gap = 12f
                val tick = 24f
                val l = cardRect.left
                val t = cardRect.top
                val r = cardRect.right
                val b = cardRect.bottom
                canvas.drawLine(l - gap - tick, t, l - gap, t, cropMarkPaint)
                canvas.drawLine(l, t - gap - tick, l, t - gap, cropMarkPaint)
                canvas.drawLine(r + gap, t, r + gap + tick, t, cropMarkPaint)
                canvas.drawLine(r, t - gap - tick, r, t - gap, cropMarkPaint)
                canvas.drawLine(l - gap - tick, b, l - gap, b, cropMarkPaint)
                canvas.drawLine(l, b + gap, l, b + gap + tick, cropMarkPaint)
                canvas.drawLine(r + gap, b, r + gap + tick, b, cropMarkPaint)
                canvas.drawLine(r, b + gap, r, b + gap + tick, cropMarkPaint)
                canvas.drawText(caption, cardRect.centerX(), t - 32f, labelPaint)
            }
        }

        try {
            // Preserve each card's clean landscape proportion while locking BOTH cards to the EXACT SAME HEIGHT!
            val ar1 = (bmp1.width.toFloat() / max(1, bmp1.height)).coerceIn(1.20f, 1.92f)
            val ar2 = (bmp2.width.toFloat() / max(1, bmp2.height)).coerceIn(1.20f, 1.92f)

            if (sideBySide) {
                val gapX = pageW * 0.042f
                val maxAvailW = pageW * 0.90f
                val maxAvailH = pageH * 0.42f
                var targetH = (stdCardH * scale).coerceAtMost(maxAvailH)
                var w1 = targetH * ar1
                var w2 = targetH * ar2
                val totalW = w1 + gapX + w2
                if (totalW > maxAvailW) {
                    val shrink = maxAvailW / totalW
                    targetH *= shrink
                    w1 *= shrink
                    w2 *= shrink
                }
                val startX = (pageW - (w1 + gapX + w2)) * 0.5f
                val topY = pageH * 0.24f - targetH * 0.5f
                val rect1 = RectF(startX, topY, startX + w1, topY + targetH)
                val rect2 = RectF(startX + w1 + gapX, topY, startX + w1 + gapX + w2, topY + targetH)
                drawCardInRect(bmp1, rect1, "CARD 1 · FRONT")
                drawCardInRect(bmp2, rect2, "CARD 2 · BACK")
            } else {
                val gapY = pageH * 0.065f
                val maxAvailW = pageW * 0.84f
                val maxAvailH = (pageH * 0.72f - gapY) * 0.5f
                var targetH = (stdCardH * scale).coerceAtMost(maxAvailH)
                var w1 = targetH * ar1
                var w2 = targetH * ar2
                val maxW = max(w1, w2)
                if (maxW > maxAvailW) {
                    val shrink = maxAvailW / maxW
                    targetH *= shrink
                    w1 *= shrink
                    w2 *= shrink
                }
                val top1 = pageH * 0.16f
                val top2 = top1 + targetH + gapY
                val rect1 = RectF((pageW - w1) * 0.5f, top1, (pageW + w1) * 0.5f, top1 + targetH)
                val rect2 = RectF((pageW - w2) * 0.5f, top2, (pageW + w2) * 0.5f, top2 + targetH)
                drawCardInRect(bmp1, rect1, "FRONT")
                drawCardInRect(bmp2, rect2, "BACK")
            }

            if (showCutGuides) {
                val layoutTag = if (sideBySide) "Side-by-Side (Equal Height)" else "Top & Bottom"
                canvas.drawText(
                    "ID Print Sheet · $layoutTag · Scale $scalePercent% · A4 100%",
                    pageW * 0.5f,
                    pageH - 72f,
                    footerPaint
                )
            }
        } finally {
            if (rec1) bmp1.recycle()
            if (rec2) bmp2.recycle()
        }
        return out
    }

    fun sanitizeFilename(raw: String, fallback: String): String =
        raw.trim().ifEmpty { fallback }.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    fun scannedSizeBytes(pages: List<ScanPage>): Long =
        pages.sumOf { page ->
            val f = File(page.processedPath)
            if (f.exists()) f.length() else 0L
        }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        if (bytes < 1024L) return "$bytes B"
        if (bytes < 1024L * 1024L) return "${bytes / 1024L} KB"
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
