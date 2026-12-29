package shree.lumenscan.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Output format modes for displaying and copying recognized document text.
 */
enum class OcrOutputFormat(val label: String) {
    LAYOUT("Pad Layout"),
    PLAIN("Plain Text"),
    MARKDOWN("Structured")
}

/**
 * Result bundle produced by [OcrHelper.extractWithLayout].
 */
data class OcrLayoutResult(
    val layoutText: String,
    val plainText: String,
    val markdownText: String,
    val lineCount: Int,
    val blockCount: Int,
    val detectedColumns: Int
) {
    val isEmpty: Boolean get() = plainText.isBlank()

    fun textFor(format: OcrOutputFormat): String = when (format) {
        OcrOutputFormat.LAYOUT -> layoutText
        OcrOutputFormat.PLAIN -> plainText
        OcrOutputFormat.MARKDOWN -> markdownText
    }
}

/**
 * On-device ML Kit OCR helper that reconstructs original page/pad layout formatting.
 * Preserves indentation, column spacing, aligned headers/totals, table rows, and paragraph gaps.
 */
object OcrHelper {

    private data class PositionedElement(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val height: Int
    ) {
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private data class LayoutRow(
        val elements: MutableList<PositionedElement>,
        val avgCenterY: Float,
        val avgHeight: Float
    )

    // Runs ML Kit Latin OCR on a bitmap and builds layout-preserving, plain, and structured outputs,
    // automatically falling back to an ink-contrast pass if the raw scan yields sparse text.
    suspend fun extractWithLayout(bitmap: Bitmap): Result<OcrLayoutResult> =
        withContext(Dispatchers.Default) {
            runCatching {
                if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                    return@runCatching emptyResult()
                }
                val ocrBmp = upscaleIfNeeded(bitmap)
                try {
                    val first = runLayoutPass(ocrBmp)
                    val firstChars = first.plainText.count { it.isLetterOrDigit() }
                    if (firstChars >= 18) return@runCatching first

                    val enhanced = OcrUtils.buildInkContrastBitmap(ocrBmp)
                    val second = try {
                        runLayoutPass(enhanced)
                    } finally {
                        if (enhanced !== ocrBmp && !enhanced.isRecycled) enhanced.recycle()
                    }
                    if (second.plainText.count { it.isLetterOrDigit() } > firstChars) second else first
                } finally {
                    if (ocrBmp !== bitmap && !ocrBmp.isRecycled) {
                        ocrBmp.recycle()
                    }
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                CrashLogger.recordNonFatal("OcrHelper.extractWithLayout", err)
            }
        }

    //eng Lazily initialized shared ML Kit TextRecognizer avoids repeated native model teardown overhead.
    private val sharedRecognizer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    //eng Executes one ML Kit OCR pass using the shared recognizer and converts blocks into structured layout output.
    private suspend fun runLayoutPass(ocrBmp: Bitmap): OcrLayoutResult {
        val safeBmp = if (ocrBmp.config == Bitmap.Config.HARDWARE) {
            ocrBmp.copy(Bitmap.Config.ARGB_8888, false)
        } else ocrBmp
        return try {
            val image = InputImage.fromBitmap(safeBmp, 0)
            withTimeoutOrNull(18_000L) {
                suspendCancellableCoroutine { cont ->
                    sharedRecognizer.process(image)
                        .addOnSuccessListener { result ->
                            val structured = buildLayoutResult(result)
                            if (cont.isActive) cont.resume(structured)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(emptyResult())
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume(emptyResult())
                        }
                }
            } ?: emptyResult()
        } finally {
            if (safeBmp !== ocrBmp && !safeBmp.isRecycled) safeBmp.recycle()
        }
    }

    // Copies text to the Android system clipboard using a dynamic app label.
    fun copyTextToClipboard(
        context: Context,
        text: String,
        label: String? = null
    ): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            val clipLabel = label?.takeIf { it.isNotBlank() }
                ?: "${AppConstants.appName(context)} OCR"
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(clipLabel, text))
            true
        }.getOrDefault(false)
    }

    // Launches the system share sheet for extracted OCR text.
    fun shareText(
        context: Context,
        text: String,
        chooserTitle: String = "Share Extracted Text"
    ): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
            true
        }.getOrDefault(false)
    }

    // Upscales small captures so tiny receipt and certificate characters remain crisp for ML Kit.
    private fun upscaleIfNeeded(bitmap: Bitmap): Bitmap {
        val maxDim = max(bitmap.width, bitmap.height)
        if (maxDim !in 1..1799) return bitmap
        val scale = 2000f / maxDim
        return Bitmap.createScaledBitmap(
            bitmap,
            max(1, (bitmap.width * scale).roundToInt()),
            max(1, (bitmap.height * scale).roundToInt()),
            true
        )
    }

    private fun emptyResult() = OcrLayoutResult(
        layoutText = "",
        plainText = "",
        markdownText = "",
        lineCount = 0,
        blockCount = 0,
        detectedColumns = 0
    )

    // Reconstructs spatial rows, proportional indentation, tabular column spacing, and paragraph breaks.
    private fun buildLayoutResult(result: Text): OcrLayoutResult {
        val elements = mutableListOf<PositionedElement>()
        val charWidths = mutableListOf<Float>()
        val lineHeights = mutableListOf<Float>()

        for (block in result.textBlocks) {
            for (line in block.lines) {
                line.boundingBox?.height()?.takeIf { it > 4 }?.let {
                    lineHeights.add(it.toFloat())
                }
                if (line.elements.isNotEmpty()) {
                    for (el in line.elements) {
                        val box = el.boundingBox ?: continue
                        val token = el.text.trim()
                        if (token.isEmpty()) continue
                        val w = box.width().coerceAtLeast(1)
                        val h = box.height().coerceAtLeast(1)
                        elements.add(
                            PositionedElement(
                                text = token,
                                left = box.left,
                                top = box.top,
                                right = box.right,
                                bottom = box.bottom,
                                height = h
                            )
                        )
                        if (token.length >= 2) {
                            charWidths.add(w.toFloat() / token.length.toFloat())
                        }
                    }
                } else {
                    val box = line.boundingBox ?: continue
                    val token = line.text.trim()
                    if (token.isNotEmpty()) {
                        elements.add(
                            PositionedElement(
                                text = token,
                                left = box.left,
                                top = box.top,
                                right = box.right,
                                bottom = box.bottom,
                                height = box.height().coerceAtLeast(1)
                            )
                        )
                    }
                }
            }
        }

        if (elements.isEmpty()) {
            val raw = result.text.trim()
            return OcrLayoutResult(
                layoutText = raw,
                plainText = raw,
                markdownText = raw,
                lineCount = if (raw.isEmpty()) 0 else raw.lines().size,
                blockCount = result.textBlocks.size,
                detectedColumns = if (raw.isEmpty()) 0 else 1
            )
        }

        // Estimate robust median character width & line height so outliers do not distort the page grid.
        val avgCharWidth = median(charWidths).takeIf { it > 1f }
            ?: (median(lineHeights).coerceAtLeast(14f) * 0.52f)
        val medianLineHeight = median(lineHeights).coerceAtLeast(14f)

        val pageMinLeft = elements.minOf { it.left }
        val pageMaxRight = elements.maxOf { it.right }
        val rawPageCols = ((pageMaxRight - pageMinLeft) / avgCharWidth).roundToInt().coerceIn(24, 140)
        // Scale down extreme widths gently so monospace pad layout stays readable on phones.
        val gridScale = if (rawPageCols > 96) 96f / rawPageCols.toFloat() else 1f
        val effectiveCharWidth = avgCharWidth / gridScale

        // Group elements into horizontal visual rows using vertical center tolerance.
        val sortedByY = elements.sortedWith(
            compareBy<PositionedElement>({ it.centerY }, { it.left })
        )
        val rows = mutableListOf<LayoutRow>()
        for (el in sortedByY) {
            val targetIdx = rows.indexOfLast { row ->
                val tol = max(el.height, row.avgHeight.roundToInt()) * 0.52f
                abs(el.centerY - row.avgCenterY) <= tol
            }
            if (targetIdx >= 0) {
                val existing = rows[targetIdx]
                existing.elements.add(el)
                val count = existing.elements.size.toFloat()
                val nextCy = ((existing.avgCenterY * (count - 1f)) + el.centerY) / count
                val nextH = ((existing.avgHeight * (count - 1f)) + el.height.toFloat()) / count
                rows[targetIdx] = existing.copy(avgCenterY = nextCy, avgHeight = nextH)
            } else {
                rows.add(
                    LayoutRow(
                        elements = mutableListOf(el),
                        avgCenterY = el.centerY,
                        avgHeight = el.height.toFloat()
                    )
                )
            }
        }

        rows.sortBy { it.avgCenterY }

        val layoutSb = StringBuilder()
        val plainSb = StringBuilder()
        val markdownSb = StringBuilder()

        var prevBottom = -1
        var maxColumnClusters = 1

        for ((rowIdx, row) in rows.withIndex()) {
            val ordered = row.elements.sortedBy { it.left }
            val rowTop = ordered.minOf { it.top }
            val rowBottom = ordered.maxOf { it.bottom }

            // Insert proportional blank lines when a visible vertical section gap exists.
            if (prevBottom > 0) {
                val gap = rowTop - prevBottom
                when {
                    gap > medianLineHeight * 2.4f -> {
                        layoutSb.append("\n\n")
                        plainSb.append("\n")
                        markdownSb.append("\n")
                    }
                    gap > medianLineHeight * 0.95f -> {
                        layoutSb.append('\n')
                        plainSb.append('\n')
                        markdownSb.append('\n')
                    }
                }
            }

            // Build exact monospace pad-layout row preserving left indent and wide column gaps.
            val rowLayout = StringBuilder()
            val rowPlain = StringBuilder()
            val firstIndent = ((ordered.first().left - pageMinLeft) / effectiveCharWidth)
                .roundToInt()
                .coerceIn(0, 48)
            repeat(firstIndent) { rowLayout.append(' ') }

            var cursorCol = firstIndent
            var rowColumns = 1
            var prevRight = ordered.first().left

            for ((elIdx, el) in ordered.withIndex()) {
                val targetCol = ((el.left - pageMinLeft) / effectiveCharWidth)
                    .roundToInt()
                    .coerceAtLeast(cursorCol)
                val pixelGap = el.left - prevRight

                if (elIdx == 0) {
                    rowLayout.append(el.text)
                    rowPlain.append(el.text)
                    cursorCol += el.text.length
                } else {
                    val colGap = targetCol - cursorCol
                    val isColumnBreak = pixelGap > effectiveCharWidth * 2.6f
                    val spacesToInsert = when {
                        isColumnBreak -> colGap.coerceIn(3, 40)
                        colGap >= 1 -> colGap.coerceIn(1, 3)
                        else -> 1
                    }
                    if (isColumnBreak) {
                        rowColumns++
                        rowPlain.append("   ")
                    } else {
                        rowPlain.append(' ')
                    }
                    repeat(spacesToInsert) { rowLayout.append(' ') }
                    rowLayout.append(el.text)
                    rowPlain.append(el.text)
                    cursorCol += spacesToInsert + el.text.length
                }
                prevRight = max(prevRight, el.right)
            }

            maxColumnClusters = max(maxColumnClusters, rowColumns)

            val finalLayoutRow = rowLayout.toString().trimEnd()
            val finalPlainRow = rowPlain.toString().trim()

            if (finalPlainRow.isNotEmpty()) {
                layoutSb.append(finalLayoutRow).append('\n')
                plainSb.append(finalPlainRow).append('\n')

                // Produce lightweight structured Markdown for notes/docs export.
                val isHeading = row.avgHeight >= medianLineHeight * 1.28f &&
                    finalPlainRow.length in 3..80 &&
                    rowColumns == 1
                val isListItem = finalPlainRow.startsWith("•") ||
                    finalPlainRow.startsWith("- ") ||
                    finalPlainRow.startsWith("* ")
                val isTopTitle = rowIdx == 0 && finalPlainRow.length in 4..64 && rowColumns == 1

                when {
                    isTopTitle -> markdownSb.append("# ").append(finalPlainRow).append('\n')
                    isHeading -> markdownSb.append("## ").append(finalPlainRow).append('\n')
                    isListItem -> {
                        val cleaned = finalPlainRow.removePrefix("•").trimStart('-', '*', ' ')
                        markdownSb.append("- ").append(cleaned).append('\n')
                    }
                    rowColumns >= 2 -> {
                        // Separate multi-column rows cleanly with pipes for structured readability.
                        val segments = splitIntoColumnSegments(ordered, effectiveCharWidth)
                        markdownSb.append(segments.joinToString(" | ")).append('\n')
                    }
                    else -> markdownSb.append(finalPlainRow).append('\n')
                }
                prevBottom = rowBottom
            }
        }

        return OcrLayoutResult(
            layoutText = layoutSb.toString().trimEnd(),
            plainText = plainSb.toString().trim(),
            markdownText = markdownSb.toString().trim(),
            lineCount = rows.size,
            blockCount = result.textBlocks.size,
            detectedColumns = maxColumnClusters
        )
    }

    // Groups nearby words on the same row into logical column cells for structured output.
    private fun splitIntoColumnSegments(
        ordered: List<PositionedElement>,
        effectiveCharWidth: Float
    ): List<String> {
        if (ordered.isEmpty()) return emptyList()
        val cells = mutableListOf<StringBuilder>()
        var current = StringBuilder(ordered.first().text)
        var prevRight = ordered.first().right
        for (i in 1 until ordered.size) {
            val el = ordered[i]
            val gap = el.left - prevRight
            if (gap > effectiveCharWidth * 2.6f) {
                cells.add(current)
                current = StringBuilder(el.text)
            } else {
                current.append(' ').append(el.text)
            }
            prevRight = max(prevRight, el.right)
        }
        cells.add(current)
        return cells.map { it.toString().trim() }.filter { it.isNotEmpty() }
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[mid - 1] + sorted[mid]) * 0.5f
        } else {
            sorted[mid]
        }
    }
}
