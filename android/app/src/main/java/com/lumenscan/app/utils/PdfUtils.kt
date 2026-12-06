package com.lumenscan.app.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.model.TargetPdfSize
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// PDF generation, target-size compression, watermark rendering, EXIF decoding, Gallery/Downloads saving, and Printing
object PdfUtils {

    // Decodes an image URI with full EXIF orientation correction so gallery/shared photos never import sideways
    fun decodeUriWithExif(context: Context, uri: Uri, maxDim: Int = 2200): Bitmap? {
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

    // Exports scanned pages to a PDF file, optionally applying a watermark and target file size limit
    fun exportPagesToPdfFile(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        pageSetup: PageSetupConfig = PageSetupConfig(),
        targetSize: TargetPdfSize = TargetPdfSize.NONE,
        watermarkText: String = ""
    ): File {
        if (targetSize == TargetPdfSize.NONE) {
            return buildPdfWithParams(
                context = context,
                pages = pages,
                title = title,
                jpegQuality = quality.jpegQuality,
                scaleFactor = quality.scaleFactor,
                pageSetup = pageSetup,
                watermarkText = watermarkText
            )
        }

        // Iteratively step down JPEG quality & resolution until PDF fits cleanly under targetSize.maxBytes
        val presets = listOf(
            88 to 0.95f,
            78 to 0.85f,
            66 to 0.75f,
            56 to 0.65f,
            46 to 0.56f,
            38 to 0.48f,
            30 to 0.40f,
            24 to 0.34f
        )

        var lastFile = buildPdfWithParams(
            context = context,
            pages = pages,
            title = title,
            jpegQuality = quality.jpegQuality,
            scaleFactor = quality.scaleFactor,
            pageSetup = pageSetup,
            watermarkText = watermarkText
        )
        if (lastFile.length() <= targetSize.maxBytes) return lastFile

        for ((q, scale) in presets) {
            lastFile = buildPdfWithParams(
                context = context,
                pages = pages,
                title = title,
                jpegQuality = q,
                scaleFactor = scale,
                pageSetup = pageSetup,
                watermarkText = watermarkText
            )
            if (lastFile.length() <= targetSize.maxBytes) {
                return lastFile
            }
        }
        return lastFile
    }

    private fun buildPdfWithParams(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        jpegQuality: Int,
        scaleFactor: Float,
        pageSetup: PageSetupConfig,
        watermarkText: String
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = sanitizeFilename(title, "LumenScan-Document")
        val outFile = File(outDir, "$safeName.pdf")

        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val raw = BitmapFactory.decodeFile(page.processedPath) ?: return@forEachIndexed
                val scaledW = max(120, (raw.width * scaleFactor).roundToInt())
                val scaledH = max(120, (raw.height * scaleFactor).roundToInt())

                val compressedBytes = ByteArrayOutputStream().use { baos ->
                    val scaled = if (scaledW != raw.width || scaledH != raw.height) {
                        Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
                    } else {
                        raw
                    }
                    scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                    if (scaled !== raw) scaled.recycle()
                    baos.toByteArray()
                }
                raw.recycle()

                val decoded = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.size)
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
                val availW = max(40f, pageW - margin * 2f)
                val availH = max(40f, pageH - margin * 2f)

                val destRect = if (pageSetup.pageSize == PageSizeOption.AUTO && margin == 0f) {
                    RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                } else {
                    val fitScale = min(availW / decoded.width, availH / decoded.height)
                    val drawW = decoded.width * fitScale
                    val drawH = decoded.height * fitScale
                    val left = (pageW - drawW) * 0.5f
                    val top = (pageH - drawH) * 0.5f
                    RectF(left, top, left + drawW, top + drawH)
                }

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val pdfPage = pdf.startPage(pageInfo)
                pdfPage.canvas.drawColor(Color.WHITE)
                pdfPage.canvas.drawBitmap(
                    decoded,
                    null,
                    destRect,
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
                if (watermarkText.isNotBlank()) {
                    drawDiagonalWatermark(pdfPage.canvas, pageW.toFloat(), pageH.toFloat(), watermarkText)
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

    // Renders each requested ScanPage into high-resolution shareable JPEG files (with optional watermark)
    fun exportPagesToJpegFiles(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        watermarkText: String = ""
    ): List<File> {
        val outDir = File(context.cacheDir, "exports/jpg").apply { mkdirs() }
        val safeName = sanitizeFilename(title, "LumenScan")
        val files = mutableListOf<File>()

        pages.forEachIndexed { idx, page ->
            val raw = BitmapFactory.decodeFile(page.processedPath) ?: return@forEachIndexed
            val outBmp = if (watermarkText.isNotBlank()) {
                val copy = raw.copy(Bitmap.Config.ARGB_8888, true)
                raw.recycle()
                drawDiagonalWatermark(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), watermarkText)
                copy
            } else {
                raw
            }
            val suffix = if (pages.size > 1) "_p${idx + 1}" else ""
            val target = File(outDir, "${safeName}${suffix}.jpg")
            FileOutputStream(target).use { fos ->
                outBmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, fos)
            }
            outBmp.recycle()
            files.add(target)
        }
        return files
    }

    // Saves scanned pages directly into the phone Gallery (Pictures/LumenScan) via MediaStore
    fun savePagesToGallery(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        watermarkText: String = ""
    ): Int {
        val safeName = sanitizeFilename(title, "LumenScan")
        var savedCount = 0

        pages.forEachIndexed { idx, page ->
            val raw = BitmapFactory.decodeFile(page.processedPath) ?: return@forEachIndexed
            val outBmp = if (watermarkText.isNotBlank()) {
                val copy = raw.copy(Bitmap.Config.ARGB_8888, true)
                raw.recycle()
                drawDiagonalWatermark(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), watermarkText)
                copy
            } else {
                raw
            }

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
                        outBmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, out)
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
                    FileOutputStream(file).use { out ->
                        outBmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, out)
                    }
                    true
                }
            }.getOrDefault(false)

            outBmp.recycle()
            if (written) savedCount++
        }
        return savedCount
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

    // Places front and back ID card scans centered on a clean portrait A4 sheet
    fun mergeIdCardBitmaps(front: Bitmap, back: Bitmap): Bitmap {
        val pageW = 1240
        val pageH = 1754
        val out = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        fun drawCentered(bmp: Bitmap, centerY: Float) {
            val scale = min(860f / bmp.width, 560f / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (pageW - dw) * 0.5f
            val top = centerY - dh * 0.5f
            val rect = RectF(left, top, left + dw, top + dh)
            canvas.drawBitmap(bmp, null, rect, imgPaint)
            canvas.drawRect(rect, borderPaint)
        }

        drawCentered(front, pageH * 0.31f)
        drawCentered(back, pageH * 0.69f)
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
