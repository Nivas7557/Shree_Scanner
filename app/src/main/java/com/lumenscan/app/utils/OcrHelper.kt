package com.lumenscan.app.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.google.mlkit.vision.text.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val detectedColumns: Int,
    val detectedScriptLabel: String = "English",
    val resolvedScript: OcrScript = OcrScript.ENGLISH,
    val usedInkRecovery: Boolean = false,
    val needsTeluguModelDownload: Boolean = false
) {
    val isEmpty: Boolean get() = plainText.isBlank()

    fun textFor(format: OcrOutputFormat): String = when (format) {
        OcrOutputFormat.LAYOUT -> layoutText
        OcrOutputFormat.PLAIN -> plainText
        OcrOutputFormat.MARKDOWN -> markdownText
    }
}

/**
 * 100% On-Device Indian OCR helper powered by LumenScan C++ Ink Recovery,
 * ML Kit (English + Hindi/Devanagari), and Tesseract4Android OpenMP (తెలుగు + English).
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

    // Extracts layout-preserving, plain, and structured text across English, Telugu, and Hindi.
    // Pass [context] to enable 100% offline Telugu (tel+eng) recognition via Tesseract4Android.
    suspend fun extractWithLayout(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO,
        context: Context? = null
    ): Result<OcrLayoutResult> =
        withContext(Dispatchers.Default) {
            runCatching {
                if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                    return@runCatching emptyResult(script)
                }

                // Explicit Telugu mode: prompt one-time local offline download (~6.7 MB) if missing
                if (script == OcrScript.TELUGU) {
                    if (context == null || !TeluguTesseractEngine.isTeluguPackReady(context)) {
                        return@runCatching emptyResult(
                            script = OcrScript.TELUGU,
                            needsTeluguModelDownload = true
                        )
                    }
                    val telRes = TeluguTesseractEngine.recognize(context, bitmap)
                        ?: return@runCatching emptyResult(OcrScript.TELUGU)
                    return@runCatching buildLayoutFromTelugu(telRes)
                }

                // English / Hindi / Auto via ML Kit + C++ Ink Recovery
                val pass = OcrUtils.recognizeBestPass(
                    bitmap = bitmap,
                    script = script,
                    preserveExactDimensions = false
                )
                var bestLayout = pass.result?.let {
                    buildLayoutResult(
                        result = it,
                        resolvedScript = pass.script,
                        usedInkRecovery = pass.usedInkRecovery
                    )
                } ?: emptyResult(pass.script)
                var bestScore = pass.score

                // In AUTO mode, probe offline Telugu Tesseract when installed
                if (script == OcrScript.AUTO && context != null && TeluguTesseractEngine.isTeluguPackReady(context)) {
                    val hasHindi = OcrUtils.hasScriptChars(bestLayout.plainText, OcrScript.HINDI)
                    if (!hasHindi) {
                        val telRes = TeluguTesseractEngine.recognize(context, bitmap)
                        if (telRes != null && OcrUtils.hasScriptChars(telRes.plainText, OcrScript.TELUGU)) {
                            bestLayout = buildLayoutFromTelugu(telRes)
                        }
                    }
                }
                bestLayout
            }
        }

    suspend fun extractFormattedText(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO,
        context: Context? = null
    ): Result<String> = extractWithLayout(bitmap, script, context).map { it.layoutText }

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

    private fun emptyResult(
        script: OcrScript = OcrScript.ENGLISH,
        needsTeluguModelDownload: Boolean = false
    ) = OcrLayoutResult(
        layoutText = "",
        plainText = "",
        markdownText = "",
        lineCount = 0,
        blockCount = 0,
        detectedColumns = 0,
        detectedScriptLabel = script.label,
        resolvedScript = script,
        usedInkRecovery = false,
        needsTeluguModelDownload = needsTeluguModelDownload
    )

    private fun buildLayoutFromTelugu(telRes: TeluguTesseractEngine.TeluguOcrResult): OcrLayoutResult {
        val elements = telRes.lines.map { line ->
            PositionedElement(
                text = line.text,
                left = line.left,
                top = line.top,
                right = line.right,
                bottom = line.bottom,
                height = line.height
            )
        }
        return assembleLayoutFromElements(
            elements = elements,
            fallbackRaw = telRes.plainText,
            blockCount = max(1, telRes.lines.size / 3),
            resolvedScript = OcrScript.TELUGU,
            usedInkRecovery = telRes.usedInkRecovery,
            hasIndic = true
        )
    }

    private fun buildLayoutResult(
        result: Text,
        resolvedScript: OcrScript,
        usedInkRecovery: Boolean
    ): OcrLayoutResult {
        val elements = mutableListOf<PositionedElement>()
        val hasIndic = OcrUtils.containsIndicScript(result.text)

        for (block in result.textBlocks) {
            for (line in block.lines) {
                if (!hasIndic && line.elements.isNotEmpty()) {
                    for (el in line.elements) {
                        val box = el.boundingBox ?: continue
                        val token = el.text.trim()
                        if (token.isEmpty()) continue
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
                } else {
                    val box = line.boundingBox ?: continue
                    val token = OcrUtils.formatLineTextPreservingScript(line)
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

        return assembleLayoutFromElements(
            elements = elements,
            fallbackRaw = result.text.trim(),
            blockCount = result.textBlocks.size,
            resolvedScript = resolvedScript,
            usedInkRecovery = usedInkRecovery,
            hasIndic = hasIndic
        )
    }

    private fun assembleLayoutFromElements(
        elements: List<PositionedElement>,
        fallbackRaw: String,
        blockCount: Int,
        resolvedScript: OcrScript,
        usedInkRecovery: Boolean,
        hasIndic: Boolean
    ): OcrLayoutResult {
        val detectedLabel = OcrUtils.detectPrimaryScriptLabel(fallbackRaw, resolvedScript)
        if (elements.isEmpty()) {
            return OcrLayoutResult(
                layoutText = fallbackRaw,
                plainText = fallbackRaw,
                markdownText = fallbackRaw,
                lineCount = if (fallbackRaw.isEmpty()) 0 else fallbackRaw.lines().size,
                blockCount = blockCount,
                detectedColumns = if (fallbackRaw.isEmpty()) 0 else 1,
                detectedScriptLabel = detectedLabel,
                resolvedScript = resolvedScript,
                usedInkRecovery = usedInkRecovery
            )
        }

        val charWidths = elements
            .filter { it.text.length >= 2 }
            .map { (it.right - it.left).coerceAtLeast(1).toFloat() / it.text.length.toFloat() }
        val lineHeights = elements.map { it.height.toFloat() }.filter { it > 4f }

        val avgCharWidth = median(charWidths).takeIf { it > 1f }
            ?: (median(lineHeights).coerceAtLeast(14f) * (if (hasIndic) 0.65f else 0.52f))
        val medianLineHeight = median(lineHeights).coerceAtLeast(14f)

        val pageMinLeft = elements.minOf { it.left }
        val pageMaxRight = elements.maxOf { it.right }
        val rawPageCols = ((pageMaxRight - pageMinLeft) / avgCharWidth).roundToInt().coerceIn(24, 140)
        val gridScale = if (rawPageCols > 96) 96f / rawPageCols.toFloat() else 1f
        val effectiveCharWidth = avgCharWidth / gridScale

        val sortedByY = elements.sortedWith(compareBy<PositionedElement>({ it.centerY }, { it.left }))
        val rowTolFactor = if (hasIndic) 0.62f else 0.52f
        val rows = mutableListOf<LayoutRow>()
        for (el in sortedByY) {
            val targetIdx = rows.indexOfLast { row ->
                val tol = max(el.height, row.avgHeight.roundToInt()) * rowTolFactor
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
                        val segments = splitIntoColumnSegments(ordered, effectiveCharWidth)
                        markdownSb.append(segments.joinToString(" | ")).append('\n')
                    }
                    else -> markdownSb.append(finalPlainRow).append('\n')
                }
                prevBottom = rowBottom
            }
        }

        val finalPlain = plainSb.toString().trim()
        val scriptLabel = OcrUtils.detectPrimaryScriptLabel(finalPlain, resolvedScript)

        return OcrLayoutResult(
            layoutText = layoutSb.toString().trimEnd(),
            plainText = finalPlain,
            markdownText = markdownSb.toString().trim(),
            lineCount = rows.size,
            blockCount = blockCount,
            detectedColumns = maxColumnClusters,
            detectedScriptLabel = scriptLabel,
            resolvedScript = resolvedScript,
            usedInkRecovery = usedInkRecovery
        )
    }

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
