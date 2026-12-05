package com.lumenscan.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.ScanPage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PdfUtils {

    fun exportPagesToPdfFile(
        context: Context,
        pages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        pageSetup: PageSetupConfig = PageSetupConfig()
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = title.trim().ifEmpty { "LumenScan-Document" }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outFile = File(outDir, "$safeName.pdf")

        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val raw = BitmapFactory.decodeFile(page.processedPath) ?: return@forEachIndexed
                val scaledW = max(100, (raw.width * quality.scaleFactor).roundToInt())
                val scaledH = max(100, (raw.height * quality.scaleFactor).roundToInt())

                val compressedBytes = ByteArrayOutputStream().use { baos ->
                    val scaled = if (scaledW != raw.width || scaledH != raw.height) {
                        Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
                    } else {
                        raw
                    }
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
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

    fun renderPdfFileToBitmaps(file: File, maxPages: Int = 12): List<Bitmap> {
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

    fun renderPdfUriToBitmaps(context: Context, uri: Uri, maxPages: Int = 12): List<Bitmap> {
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

    fun scannedSizeBytes(pages: List<ScanPage>): Long {
        return pages.sumOf { page ->
            val f = File(page.processedPath)
            if (f.exists()) f.length() else 0L
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        if (bytes < 1024L) return "$bytes B"
        if (bytes < 1024L * 1024L) return "${bytes / 1024L} KB"
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
