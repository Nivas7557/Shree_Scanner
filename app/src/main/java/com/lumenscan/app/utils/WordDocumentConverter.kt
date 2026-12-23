package com.lumenscan.app.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.mlkit.vision.text.Text
import com.lumenscan.app.nativebridge.DocumentVisualAnalysis
import com.lumenscan.app.nativebridge.NativeScannerEngine
import com.lumenscan.app.nativebridge.NormBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Exact-Original-Layout Offline AI Word (.docx) Engine v3:
// - Fuses C++ Native Visual Layout Analysis (real ruled table grids, official seals/signatures, doc class)
//   with Ink-Preserving OCR spatial reconstruction
// - Zero fake bordered tables on certificates/letters: uses Borderless FormColumns for paired form headers
// - Preserves original margins, indentation, alignment, numbered clauses & embedded official Seals/Signatures
// - Emits 100% compliant Office Open XML (.docx) archives with embedded PNG graphics (+0 KB external deps!)

enum class WordTextAlign { LEFT, CENTER, RIGHT }

data class WordPageInput(
    val ocrBitmap: Bitmap,
    val visualBitmap: Bitmap = ocrBitmap
)

sealed class WordBlock {
    abstract val id: String

    data class Heading(
        override val id: String,
        val text: String,
        val level: Int = 1, // 1 = Document Title, 2 = Section Header
        val align: WordTextAlign = WordTextAlign.CENTER
    ) : WordBlock()

    data class Paragraph(
        override val id: String,
        val text: String,
        val align: WordTextAlign = WordTextAlign.LEFT,
        val indentRatio: Float = 0f
    ) : WordBlock()

    // Borderless aligned multi-column block (e.g., "Serial No. ___    District Code: ___")
    data class FormColumns(
        override val id: String,
        val rows: List<List<String>>,
        val columnWeights: List<Float> = emptyList()
    ) : WordBlock()

    // Genuine bordered multi-column table (confirmed via C++ ruled grid lines or dense numeric columns)
    data class Table(
        override val id: String,
        val rows: List<List<String>>
    ) : WordBlock()

    // Auto-extracted Official Seal, Stamp, or Handwritten Signature cropped cleanly from the page
    data class VisualGraphic(
        override val id: String,
        val pngBytes: ByteArray,
        val aspectRatio: Float,
        val widthRatio: Float,
        val align: WordTextAlign = WordTextAlign.RIGHT,
        val label: String = "Seal / Signature"
    ) : WordBlock() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VisualGraphic) return false
            return id == other.id &&
                aspectRatio == other.aspectRatio &&
                widthRatio == other.widthRatio &&
                align == other.align &&
                label == other.label &&
                pngBytes.contentEquals(other.pngBytes)
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + pngBytes.contentHashCode()
            result = 31 * result + aspectRatio.hashCode()
            result = 31 * result + widthRatio.hashCode()
            result = 31 * result + align.hashCode()
            result = 31 * result + label.hashCode()
            return result
        }
    }

    data class PageBreak(
        override val id: String,
        val pageNumber: Int
    ) : WordBlock()
}

data class StructuredWordDocument(
    val title: String,
    val pageCount: Int,
    val blocks: List<WordBlock>,
    val detectedDocType: String = "Document"
) {
    fun toPlainFormattedText(): String {
        val sb = StringBuilder()
        for (block in blocks) {
            when (block) {
                is WordBlock.Heading -> {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(block.text.trim()).append("\n\n")
                }
                is WordBlock.Paragraph -> {
                    sb.append(block.text.trim()).append("\n\n")
                }
                is WordBlock.FormColumns -> {
                    for (row in block.rows) {
                        sb.append(row.joinToString("    ") { it.trim() }.trim()).append('\n')
                    }
                    sb.append('\n')
                }
                is WordBlock.Table -> {
                    for (row in block.rows) {
                        sb.append(row.joinToString("\t|\t") { it.trim() }).append('\n')
                    }
                    sb.append('\n')
                }
                is WordBlock.VisualGraphic -> {
                    // Omit binary graphics from clipboard plain text copy
                }
                is WordBlock.PageBreak -> {
                    sb.append("\n--- Page ${block.pageNumber} ---\n\n")
                }
            }
        }
        return sb.toString().trim()
    }
}

object WordDocumentConverter {

    private data class WordSpan(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val height: Int get() = max(8, bottom - top)
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private data class VisualRow(
        val spans: List<WordSpan>,
        val avgHeight: Float,
        val top: Int,
        val bottom: Int,
        val centerY: Float,
        val cells: List<CellChunk>
    )

    private data class CellChunk(
        val left: Int,
        val right: Int,
        val text: String
    )

    private data class PositionedBlock(
        val normY: Float,
        val block: WordBlock
    )

    // Backwards-compatible wrapper accepting single bitmaps per page
    suspend fun convertBitmapsToWordDocument(
        title: String,
        bitmaps: List<Bitmap>,
        context: Context? = null,
        script: OcrScript = OcrScript.AUTO,
        onProgress: ((Int, Int) -> Unit)? = null
    ): StructuredWordDocument = convertPageInputsToWordDocument(
        title = title,
        pages = bitmaps.map { WordPageInput(ocrBitmap = it, visualBitmap = it) },
        context = context,
        script = script,
        onProgress = onProgress
    )

    // Dual-Channel AI Layout & Multilingual OCR Converter:
    // Uses Ink-Preserving OCR bitmap for maximum handwriting + print recognition (English, Telugu, Hindi),
    // and Printer Pro Visual bitmap for C++ ruled table detection & official Seal/Signature cropping!
    suspend fun convertPageInputsToWordDocument(
        title: String,
        pages: List<WordPageInput>,
        context: Context? = null,
        script: OcrScript = OcrScript.AUTO,
        onProgress: ((Int, Int) -> Unit)? = null
    ): StructuredWordDocument = withContext(Dispatchers.Default) {
        val allBlocks = mutableListOf<WordBlock>()
        var blockSeq = 0
        var firstDocType = "Document"

        for ((pageIdx, pageInput) in pages.withIndex()) {
            onProgress?.invoke(pageIdx + 1, pages.size)
            if (pageIdx > 0) {
                allBlocks.add(WordBlock.PageBreak(id = "pb_$pageIdx", pageNumber = pageIdx + 1))
            }

            // 1. Run fast C++ Native Visual Analyzer (ruled grid tables, official seals/stamps, doc class)
            val visuals = NativeScannerEngine.analyzeDocumentVisuals(pageInput.visualBitmap)
            if (pageIdx == 0) {
                firstDocType = when (visuals.docClass) {
                    1 -> "Signed Form / Certificate"
                    2 -> "Photo / Card"
                    3 -> "Receipt / Copy"
                    else -> if (visuals.ruledTableBoxes.isNotEmpty()) "Tabular Document" else "Document"
                }
            }

            // 2. Upscale sub-HD OCR render so cursive handwriting & small print stay crisp
            val srcOcr = pageInput.ocrBitmap
            val maxDim = max(srcOcr.width, srcOcr.height)
            val ocrBmp = if (maxDim in 1..1900) {
                val scale = 2100f / maxDim
                Bitmap.createScaledBitmap(
                    srcOcr,
                    (srcOcr.width * scale).roundToInt(),
                    (srcOcr.height * scale).roundToInt(),
                    true
                )
            } else {
                srcOcr
            }

            val pageW: Int = ocrBmp.width.coerceAtLeast(100)
            val pageH: Int = ocrBmp.height.coerceAtLeast(100)
            val wordSpans = mutableListOf<WordSpan>()

            try {
                // If Telugu is requested or auto-probed with ready pack
                var usedTelugu = false
                if (context != null && (script == OcrScript.TELUGU || (script == OcrScript.AUTO && TeluguTesseractEngine.isTeluguPackReady(context)))) {
                    val telRes = TeluguTesseractEngine.recognize(context, ocrBmp, preserveExactDimensions = true)
                    if (telRes != null && (script == OcrScript.TELUGU || OcrUtils.hasScriptChars(telRes.plainText, OcrScript.TELUGU))) {
                        usedTelugu = true
                        if (telRes.wordBoxes.isNotEmpty()) {
                            for (wb in telRes.wordBoxes) {
                                wordSpans.add(WordSpan(wb.text, wb.left, wb.top, wb.right, wb.bottom))
                            }
                        } else {
                            for (l in telRes.lines) {
                                wordSpans.add(WordSpan(l.text, l.left, l.top, l.right, l.bottom))
                            }
                        }
                    }
                }

                if (!usedTelugu) {
                    val mlPass = OcrUtils.recognizeBestPass(
                        bitmap = ocrBmp,
                        script = script,
                        preserveExactDimensions = true
                    )
                    val mlResult = mlPass.result
                    if (mlResult != null) {
                        val hasIndic = OcrUtils.containsIndicScript(mlResult.text)
                        for (block in mlResult.textBlocks) {
                            for (line in block.lines) {
                                if (!hasIndic && line.elements.isNotEmpty()) {
                                    for (el in line.elements) {
                                        val b = el.boundingBox ?: continue
                                        val t = el.text.trim()
                                        if (t.isNotEmpty()) {
                                            wordSpans.add(WordSpan(t, b.left, b.top, b.right, b.bottom))
                                        }
                                    }
                                } else {
                                    val b = line.boundingBox ?: continue
                                    val t = OcrUtils.formatLineTextPreservingScript(line)
                                    if (t.isNotEmpty()) {
                                        wordSpans.add(WordSpan(t, b.left, b.top, b.right, b.bottom))
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                if (ocrBmp !== srcOcr && !ocrBmp.isRecycled) ocrBmp.recycle()
            }

            val positioned = mutableListOf<PositionedBlock>()
            if (wordSpans.isNotEmpty()) {
                positioned.addAll(
                    buildStructuredBlocksFromSpans(
                        words = wordSpans,
                        pageW = pageW,
                        pageH = pageH,
                        visuals = visuals,
                        seqProvider = { blockSeq++ }
                    )
                )
            }

            // 3. Crop & insert detected Official Seals / Stamps / Signatures at their true vertical position!
            for (gBox in visuals.graphicStampBoxes) {
                val graphic = cropVisualGraphic(
                    visualBitmap = pageInput.visualBitmap,
                    box = gBox,
                    id = "g_${blockSeq++}"
                )
                if (graphic != null) {
                    positioned.add(PositionedBlock(normY = gBox.top, block = graphic))
                }
            }

            positioned.sortBy { it.normY }
            allBlocks.addAll(positioned.map { it.block })
        }

        StructuredWordDocument(
            title = title.trim().ifEmpty { "Converted Document" },
            pageCount = pages.size,
            blocks = allBlocks,
            detectedDocType = firstDocType
        )
    }

    private fun cropVisualGraphic(
        visualBitmap: Bitmap,
        box: NormBox,
        id: String
    ): WordBlock.VisualGraphic? {
        val bw = visualBitmap.width
        val bh = visualBitmap.height
        if (bw < 64 || bh < 64) return null

        val x = (box.left * bw).roundToInt().coerceIn(0, bw - 2)
        val y = (box.top * bh).roundToInt().coerceIn(0, bh - 2)
        val w = ((box.right - box.left) * bw).roundToInt().coerceIn(16, bw - x)
        val h = ((box.bottom - box.top) * bh).roundToInt().coerceIn(16, bh - y)
        if (w < 24 || h < 24) return null

        return runCatching {
            val rawCrop = Bitmap.createBitmap(visualBitmap, x, y, w, h)
            val maxCropSide = 440
            val finalCrop = if (max(w, h) > maxCropSide) {
                val sc = maxCropSide.toFloat() / max(w, h)
                try {
                    Bitmap.createScaledBitmap(
                        rawCrop,
                        max(24, (w * sc).roundToInt()),
                        max(24, (h * sc).roundToInt()),
                        true
                    )
                } finally {
                    rawCrop.recycle()
                }
            } else {
                rawCrop
            }

            val pngBytes: ByteArray
            val aspect: Float
            try {
                pngBytes = ByteArrayOutputStream().use { baos ->
                    finalCrop.compress(Bitmap.CompressFormat.PNG, 95, baos)
                    baos.toByteArray()
                }
                aspect = finalCrop.width.toFloat() / max(1, finalCrop.height).toFloat()
            } finally {
                finalCrop.recycle()
            }

            val align = when {
                box.centerX < 0.36f -> WordTextAlign.LEFT
                box.centerX > 0.64f -> WordTextAlign.RIGHT
                else -> WordTextAlign.CENTER
            }
            val label = if (aspect in 0.65f..1.45f) "Official Seal / Stamp" else "Signature"
            WordBlock.VisualGraphic(
                id = id,
                pngBytes = pngBytes,
                aspectRatio = aspect.coerceIn(0.4f, 4.5f),
                widthRatio = box.width.coerceIn(0.18f, 0.44f),
                align = align,
                label = label
            )
        }.getOrNull()
    }

    // Multilingual & C++ Ink Recovery OCR is now centralized in OcrUtils.recognizeBestPass

    // Cleans minor OCR punctuation/blank artifacts while preserving authentic content
    private fun cleanOcrLineText(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return s
        // Normalize noisy OCR dotted fill-in blanks into clean underscores
        s = s.replace(Regex("""[.·•_]{5,}"""), " ________ ")
        // Fix common slash spacing inside Indian form templates ("Sri / Smt / Kum" -> "Sri/Smt/Kum")
        s = s.replace(Regex("""\s*/\s*"""), "/")
        // Collapse repeated spaces inside single chunks
        s = s.replace(Regex(""" {2,}"""), " ")
        return s.trim()
    }

    // Visual-Guided Exact-Layout Spatial Analyzer v3:
    // - Uses C++ ruled table boxes to separate REAL bordered tables from borderless form columns & prose
    // - Works seamlessly across ML Kit (Latin / Devanagari) and Tesseract (Telugu) WordSpan tokens
    // - Eliminates cursive-height false Headings (only true titles/all-caps headers become Headings)
    // - Preserves original left indentation, right-aligned metadata, and numbered clauses faithfully
    private fun buildStructuredBlocksFromSpans(
        words: List<WordSpan>,
        pageW: Int,
        pageH: Int,
        visuals: DocumentVisualAnalysis,
        seqProvider: () -> Int
    ): List<PositionedBlock> {
        if (words.isEmpty()) return emptyList()

        // Filter out stray garbled tokens sitting deep inside a circular official stamp seal
        // (since the crisp visual seal image itself is embedded cleanly at that position!)
        val sealBoxes = visuals.graphicStampBoxes.filter { box ->
            val asp = box.width / max(0.01f, box.height)
            asp in 0.60f..1.55f
        }
        val filteredWords = if (sealBoxes.isNotEmpty()) {
            words.filterNot { w ->
                val nx = w.centerX / pageW
                val ny = w.centerY / pageH
                val insideSeal = sealBoxes.any { sb ->
                    nx in (sb.left + sb.width * 0.12f)..(sb.right - sb.width * 0.12f) &&
                        ny in (sb.top + sb.height * 0.12f)..(sb.bottom - sb.height * 0.12f)
                }
                // Only filter short/curved stamp fragments (keep long readable printed form lines overlapping stamp edge)
                insideSeal && w.text.length <= 10 && !w.text.contains(':')
            }
        } else {
            words
        }
        if (filteredWords.isEmpty()) return emptyList()

        val alphaHeights = filteredWords
            .filter { w -> w.text.any { it.isLetterOrDigit() } }
            .map { it.height }
            .sorted()
        val heightPool = if (alphaHeights.isNotEmpty()) alphaHeights else filteredWords.map { it.height }.sorted()
        val medianH = heightPool[heightPool.size / 2].toFloat().coerceAtLeast(12f)

        // Cluster vertically overlapping word spans into visual horizontal rows
        val sortedByTop = filteredWords.sortedWith(compareBy<WordSpan>({ it.top }, { it.left }))
        val rawRows = mutableListOf<MutableList<WordSpan>>()

        for (w in sortedByTop) {
            val matchedRow = rawRows.lastOrNull { row ->
                val refY = row.map { it.centerY }.average().toFloat()
                val refH = row.map { it.height }.average().toFloat().coerceAtLeast(10f)
                abs(w.centerY - refY) <= max(refH, w.height.toFloat()) * 0.56f
            }
            if (matchedRow != null) {
                matchedRow.add(w)
            } else {
                rawRows.add(mutableListOf(w))
            }
        }

        // Split rows into column chunks on genuine horizontal gutters (adjusted for dense Indian marksheets & bills)
        val gapThreshold = max(medianH * 1.85f, pageW * 0.034f)
        val visualRows = rawRows.mapNotNull { row ->
            val ordered = row.sortedBy { it.left }
            if (ordered.isEmpty()) return@mapNotNull null

            val chunks = mutableListOf<CellChunk>()
            var curWords = mutableListOf(ordered.first())
            var curLeft = ordered.first().left
            var curRight = ordered.first().right

            for (i in 1 until ordered.size) {
                val w = ordered[i]
                val gap = w.left - curRight
                if (gap > gapThreshold) {
                    val txt = cleanOcrLineText(curWords.joinToString(" ") { it.text })
                    if (txt.isNotEmpty()) {
                        chunks.add(CellChunk(curLeft, curRight, txt))
                    }
                    curWords = mutableListOf(w)
                    curLeft = w.left
                    curRight = w.right
                } else {
                    curWords.add(w)
                    curRight = max(curRight, w.right)
                }
            }
            val lastTxt = cleanOcrLineText(curWords.joinToString(" ") { it.text })
            if (lastTxt.isNotEmpty()) {
                chunks.add(CellChunk(curLeft, curRight, lastTxt))
            }
            if (chunks.isEmpty()) return@mapNotNull null

            val alphaRowH = ordered.filter { s -> s.text.any { it.isLetterOrDigit() } }.map { it.height }.sorted()
            val rowMedH = if (alphaRowH.isNotEmpty()) {
                alphaRowH[alphaRowH.size / 2].toFloat()
            } else {
                ordered.map { it.height }.average().toFloat()
            }
            val top = ordered.minOf { it.top }
            val bottom = ordered.maxOf { it.bottom }
            VisualRow(
                spans = ordered,
                avgHeight = rowMedH,
                top = top,
                bottom = bottom,
                centerY = (top + bottom) * 0.5f,
                cells = chunks
            )
        }
        if (visualRows.isEmpty()) return emptyList()

        // Estimate the document's primary left body margin (15th percentile of row left edges)
        val leftEdges = visualRows.map { it.cells.first().left }.sorted()
        val bodyLeftMargin = leftEdges[(leftEdges.size * 0.15f).toInt().coerceIn(0, leftEdges.lastIndex)].toFloat()

        val proseConnectors = setOf(
            "of", "is", "to", "the", "a", "an", "in", "on", "for", "and", "or",
            "that", "which", "belongs", "state", "certified", "certify", "native", "place",
            "birth", "son", "daughter", "district", "mandal", "village", "town", "sri",
            "does", "not", "belong", "recognized", "community", "government", "andhra", "pradesh"
        )
        val clauseStartRegex = Regex("""^(\d+[).\]\s]|\([a-zA-Z0-9]{1,3}\)\s|\*\s|•\s|-\s)""")
        val formLabelRegex = Regex("""^[A-Za-z][A-Za-z0-9 /().-]{1,28}(:|\sNo\.?|\sCode\.?|\sDate)""")

        fun rowOverlapsRuledTable(row: VisualRow): Boolean {
            if (visuals.ruledTableBoxes.isEmpty()) return false
            val rTop = row.top.toFloat() / pageH
            val rBot = row.bottom.toFloat() / pageH
            val rMidY = (rTop + rBot) * 0.5f
            return visuals.ruledTableBoxes.any { tb ->
                rMidY >= tb.top - 0.015f && rMidY <= tb.bottom + 0.015f
            }
        }

        // Strict classifier for multi-column bands:
        // Returns 2 = Bordered Table, 1 = Borderless FormColumns, 0 = Natural Prose (join as Paragraph!)
        fun classifyMultiColumnBand(bandRows: List<VisualRow>, alignedGrid: List<List<String>>): Int {
            if (bandRows.isEmpty() || alignedGrid.isEmpty()) return 0
            val colCount = alignedGrid.maxOfOrNull { it.size } ?: 0
            if (colCount < 2) return 0

            val overlapsRuledGrid = bandRows.count { rowOverlapsRuledTable(it) } >= max(1, (bandRows.size + 1) / 2)

            val colHits = IntArray(colCount)
            var totalCells = 0
            var proseHits = 0
            var numericOrCodeCells = 0
            var formLabelCells = 0
            var maxCellLen = 0

            for (row in alignedGrid) {
                row.forEachIndexed { c, rawCell ->
                    val cell = rawCell.trim()
                    if (cell.isNotEmpty()) {
                        colHits[c]++
                        totalCells++
                        if (cell.length > maxCellLen) maxCellLen = cell.length
                        val toks = cell.lowercase().split(Regex("""[\s/.,;:()]+""")).filter { it.isNotEmpty() }
                        if (toks.any { it in proseConnectors }) proseHits++
                        if (toks.any { tok -> tok.any { it.isDigit() } || tok.endsWith("%") }) numericOrCodeCells++
                        if (formLabelRegex.containsMatchIn(cell) || cell.endsWith(":") || cell.contains("No.")) {
                            formLabelCells++
                        }
                    }
                }
            }

            // 1. Confirmed by C++ actual drawn horizontal+vertical ruled grid lines -> Real Bordered Table!
            if (overlapsRuledGrid && bandRows.size >= 2) {
                return 2
            }

            // 2. Paired Form Key-Value header/footer rows (e.g., "Serial No.  |  District Code:", "Mandal Code:  |  Village Code:")
            // Render cleanly as BORDERLESS FormColumns (zero ugly gray table boxes!)
            if (colCount in 2..3 && formLabelCells >= max(2, bandRows.size) && proseHits <= 1 && maxCellLen <= 44) {
                return 1
            }

            // 3. Reject fill-in-the-blank prose sentences split by handwriting spacing!
            val proseFrac = if (totalCells > 0) proseHits.toFloat() / totalCells else 0f
            if (proseFrac > 0.25f) return 0

            // 4. Unruled data table (e.g., invoice / receipt / marksheet with >= 4 rows & numeric columns)
            val repeatingCols = colHits.count { it >= 3 }
            if (bandRows.size >= 4 && repeatingCols >= 2 && numericOrCodeCells >= bandRows.size) {
                return 2
            }

            // 5. Compact 2-column non-prose aligned list (e.g., Signature / Designation pairs) -> Borderless FormColumns
            if (colCount == 2 && bandRows.size >= 2 && colHits.count { it >= 2 } == 2 && maxCellLen <= 38 && proseHits == 0) {
                return 1
            }

            return 0
        }

        val blocks = mutableListOf<PositionedBlock>()
        val paraBuf = StringBuilder()
        var paraStartNormY = 0f
        var paraIndentRatio = 0f
        var paraAlign = WordTextAlign.LEFT
        var lastParaBottom = -1
        var lastParaH = medianH
        var lastLineEndedSentence = true
        var lastRowWasFormLabel = false

        fun flushParagraph() {
            val txt = paraBuf.toString().trim()
            if (txt.isNotEmpty()) {
                blocks.add(
                    PositionedBlock(
                        normY = paraStartNormY,
                        block = WordBlock.Paragraph(
                            id = "p_${seqProvider()}",
                            text = txt,
                            align = paraAlign,
                            indentRatio = paraIndentRatio
                        )
                    )
                )
            }
            paraBuf.clear()
        }

        var idx = 0
        while (idx < visualRows.size) {
            val row = visualRows[idx]
            val rowNormY = row.top.toFloat() / pageH

            // Check for multi-column regions (either Real Bordered Tables OR Borderless FormColumns)
            if (row.cells.size >= 2 || rowOverlapsRuledTable(row)) {
                var endIdx = idx
                val inRuled = rowOverlapsRuledTable(row)
                while (endIdx + 1 < visualRows.size) {
                    val nextRow = visualRows[endIdx + 1]
                    val verticalDist = nextRow.top - visualRows[endIdx].bottom
                    val nextQualifies = if (inRuled) {
                        rowOverlapsRuledTable(nextRow) && verticalDist <= medianH * 4.0f
                    } else {
                        nextRow.cells.size >= 2 && verticalDist <= medianH * 3.0f
                    }
                    if (nextQualifies) {
                        endIdx++
                    } else {
                        break
                    }
                }

                val bandRows = visualRows.subList(idx, endIdx + 1)
                val (alignedGrid, colWeights) = alignCellsIntoTableColumns(bandRows, pageW)
                val bandKind = classifyMultiColumnBand(bandRows, alignedGrid)

                if (bandKind == 2) {
                    flushParagraph()
                    blocks.add(
                        PositionedBlock(
                            normY = rowNormY,
                            block = WordBlock.Table(id = "t_${seqProvider()}", rows = alignedGrid)
                        )
                    )
                    lastParaBottom = visualRows[endIdx].bottom
                    lastParaH = visualRows[endIdx].avgHeight
                    lastLineEndedSentence = true
                    lastRowWasFormLabel = false
                    idx = endIdx + 1
                    continue
                } else if (bandKind == 1) {
                    flushParagraph()
                    blocks.add(
                        PositionedBlock(
                            normY = rowNormY,
                            block = WordBlock.FormColumns(
                                id = "fc_${seqProvider()}",
                                rows = alignedGrid,
                                columnWeights = colWeights
                            )
                        )
                    )
                    lastParaBottom = visualRows[endIdx].bottom
                    lastParaH = visualRows[endIdx].avgHeight
                    lastLineEndedSentence = true
                    lastRowWasFormLabel = false
                    idx = endIdx + 1
                    continue
                }
            }

            // Single-row text reconstruction
            val fullLineText = cleanOcrLineText(row.cells.joinToString(" ") { it.text })
            if (fullLineText.isEmpty()) {
                idx++
                continue
            }

            val rowLeft = row.cells.first().left
            val rowRight = row.cells.last().right
            val rowCenter = (rowLeft + rowRight) * 0.5f
            val rowWidthFrac = (rowRight - rowLeft).toFloat() / pageW
            val verticalGap = if (lastParaBottom > 0) (row.top - lastParaBottom).toFloat() else medianH * 2.5f

            val wordsLower = fullLineText.lowercase().split(Regex("""[\s/.,;:()]+""")).filter { it.isNotEmpty() }
            val proseCount = wordsLower.count { it in proseConnectors }
            val startsClause = clauseStartRegex.containsMatchIn(fullLineText)
            val startsFormLabel = formLabelRegex.containsMatchIn(fullLineText)
            val startsLowercase = fullLineText.firstOrNull()?.isLowerCase() == true

            val letters = fullLineText.filter { it.isLetter() }
            val upperRatio = if (letters.isNotEmpty()) {
                letters.count { it.isUpperCase() }.toFloat() / letters.length
            } else 0f

            // Strict Heading Detection (immune to cursive handwriting height spikes!)
            val isAllCapsHeader = letters.length >= 6 &&
                upperRatio >= 0.85f &&
                fullLineText.length in 6..84 &&
                !startsClause &&
                !fullLineText.contains(':')
            val isCenteredLine = rowLeft >= pageW * 0.10f &&
                rowRight <= pageW * 0.90f &&
                abs(rowCenter - pageW * 0.5f) <= pageW * 0.085f &&
                rowWidthFrac <= 0.82f
            val isRightAlignedLine = rowLeft >= pageW * 0.44f &&
                rowRight >= pageW * 0.72f &&
                rowWidthFrac <= 0.54f

            val prevWasHeading = blocks.lastOrNull()?.block is WordBlock.Heading && paraBuf.isEmpty()
            val isolatedVertically = (idx == 0) || verticalGap >= medianH * 0.85f || prevWasHeading

            val isTrueTitleHeading = (isAllCapsHeader && (isCenteredLine || isolatedVertically)) ||
                (isCenteredLine && isolatedVertically && fullLineText.length <= 54 &&
                    !startsLowercase && !startsClause && proseCount == 0 &&
                    !fullLineText.contains(':') && row.avgHeight >= medianH * 1.12f) ||
                (row.avgHeight >= medianH * 1.58f && isolatedVertically &&
                    fullLineText.length <= 46 && !startsLowercase && !startsClause &&
                    proseCount == 0 && !fullLineText.contains(':'))

            if (isTrueTitleHeading) {
                flushParagraph()
                val lvl = if (isAllCapsHeader || isCenteredLine || row.avgHeight >= medianH * 1.55f) 1 else 2
                val headingAlign = if (isCenteredLine || lvl == 1) WordTextAlign.CENTER else WordTextAlign.LEFT
                val prevPos = blocks.lastOrNull()
                val prevBlock = prevPos?.block
                if (prevBlock is WordBlock.Heading && prevBlock.level == lvl && verticalGap <= medianH * 1.65f) {
                    blocks[blocks.lastIndex] = prevPos.copy(
                        block = prevBlock.copy(text = "${prevBlock.text}\n$fullLineText")
                    )
                } else {
                    blocks.add(
                        PositionedBlock(
                            normY = rowNormY,
                            block = WordBlock.Heading(
                                id = "h_${seqProvider()}",
                                text = fullLineText,
                                level = lvl,
                                align = headingAlign
                            )
                        )
                    )
                }
                lastParaBottom = row.bottom
                lastParaH = row.avgHeight
                lastLineEndedSentence = fullLineText.endsWith('.') || isAllCapsHeader
                lastRowWasFormLabel = false
            } else {
                val lineAlign = when {
                    isRightAlignedLine && (startsFormLabel || fullLineText.length <= 42) -> WordTextAlign.RIGHT
                    isCenteredLine && fullLineText.length <= 54 && verticalGap > medianH * 1.3f && proseCount == 0 -> WordTextAlign.CENTER
                    else -> WordTextAlign.LEFT
                }
                val indentRel = ((rowLeft - bodyLeftMargin) / pageW).coerceIn(0f, 0.52f)
                val lineIndent = if (lineAlign == WordTextAlign.LEFT && indentRel >= 0.045f) indentRel else 0f

                val keepLineBreak = startsFormLabel || lastRowWasFormLabel || lineAlign != WordTextAlign.LEFT
                val alignmentChanged = paraBuf.isNotEmpty() && (lineAlign != paraAlign)
                val startsNewPara = paraBuf.isNotEmpty() && (
                    verticalGap > max(medianH, lastParaH) * 1.18f ||
                        startsClause ||
                        alignmentChanged ||
                        (startsFormLabel && !lastRowWasFormLabel) ||
                        (lastLineEndedSentence && verticalGap > medianH * 0.58f)
                    )

                if (startsNewPara) {
                    flushParagraph()
                }
                if (paraBuf.isEmpty()) {
                    paraStartNormY = rowNormY
                    paraAlign = lineAlign
                    paraIndentRatio = lineIndent
                } else {
                    paraBuf.append(if (keepLineBreak) '\n' else ' ')
                }
                paraBuf.append(fullLineText)
                lastParaBottom = row.bottom
                lastParaH = row.avgHeight
                lastLineEndedSentence = fullLineText.endsWith('.') || fullLineText.endsWith(':')
                lastRowWasFormLabel = startsFormLabel
            }
            idx++
        }
        flushParagraph()

        return blocks
    }

    // Maps jagged X-coordinates across table/form rows into aligned columns + proportional widths
    private fun alignCellsIntoTableColumns(
        rows: List<VisualRow>,
        pageW: Int
    ): Pair<List<List<String>>, List<Float>> {
        val allStarts = rows.flatMap { r -> r.cells.map { it.left } }.sorted()
        if (allStarts.isEmpty()) return emptyList<List<String>>() to emptyList()

        val colSnapTol = max(24f, pageW * 0.072f)
        val colAnchors = mutableListOf<Int>()
        for (x in allStarts) {
            val matchIdx = colAnchors.indexOfFirst { abs(it - x) <= colSnapTol }
            if (matchIdx < 0) {
                colAnchors.add(x)
            }
        }
        colAnchors.sort()

        val numCols = colAnchors.size.coerceIn(2, 10)
        val anchors = if (colAnchors.size > numCols) {
            val merged = colAnchors.toMutableList()
            while (merged.size > numCols) {
                var minGap = Int.MAX_VALUE
                var bestI = 0
                for (i in 0 until merged.size - 1) {
                    val g = merged[i + 1] - merged[i]
                    if (g < minGap) {
                        minGap = g
                        bestI = i
                    }
                }
                val avg = (merged[bestI] + merged[bestI + 1]) / 2
                merged[bestI] = avg
                merged.removeAt(bestI + 1)
            }
            merged
        } else {
            colAnchors
        }

        // Compute proportional column widths from anchor spans
        val weights = mutableListOf<Float>()
        for (c in anchors.indices) {
            val startX = anchors[c]
            val endX = if (c + 1 < anchors.size) anchors[c + 1] else pageW
            weights.add(max(0.12f, (endX - startX).toFloat() / max(1, pageW)))
        }
        val wSum = weights.sum().coerceAtLeast(0.01f)
        val normWeights = weights.map { it / wSum }

        val grid = rows.map { row ->
            val gridRow = MutableList(anchors.size) { "" }
            for (cell in row.cells) {
                var bestCol = 0
                var bestDist = Int.MAX_VALUE
                for (cIdx in anchors.indices) {
                    val d = abs(cell.left - anchors[cIdx])
                    if (d < bestDist) {
                        bestDist = d
                        bestCol = cIdx
                    }
                }
                gridRow[bestCol] = if (gridRow[bestCol].isEmpty()) {
                    cell.text.trim()
                } else {
                    "${gridRow[bestCol]} ${cell.text.trim()}"
                }
            }
            gridRow
        }
        return grid to normWeights
    }

    // Generates a compliant Microsoft Word (.docx) Office Open XML file with:
    // - Centered/left/right alignment + authentic left indentation
    // - Borderless FormColumns for official certificates/forms
    // - Bordered Tables ONLY for true tabular grids
    // - Embedded PNG Official Seals & Signatures (word/media/img_N.png) when includeGraphics = true!
    fun exportDocxFile(
        context: Context,
        doc: StructuredWordDocument,
        includeGraphics: Boolean = true
    ): File {
        val cleanName = PdfUtils.sanitizeFilename(doc.title, "LumenScan_Word")
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(exportDir, "$cleanName.docx")

        val embeddedImages = mutableListOf<Pair<String, ByteArray>>() // (mediaFilename, pngBytes)
        val imageRels = mutableListOf<Pair<String, String>>() // (rId, media/img_N.png)
        var docPrId = 1

        fun alignXml(align: WordTextAlign): String = when (align) {
            WordTextAlign.CENTER -> "<w:jc w:val=\"center\"/>"
            WordTextAlign.RIGHT -> "<w:jc w:val=\"right\"/>"
            WordTextAlign.LEFT -> ""
        }

        fun encodeMultiLineRuns(rawText: String, rPrXml: String): String {
            val lines = rawText.split('\n')
            return buildString {
                lines.forEachIndexed { lineIdx, lineStr ->
                    if (lineIdx > 0) append("<w:r><w:br/></w:r>")
                    append("<w:r>$rPrXml<w:t xml:space=\"preserve\">${escapeXml(lineStr)}</w:t></w:r>")
                }
            }
        }

        val contentWidthTwips = 10466 // A4 width (11906) - 2 * 720 margins

        val bodyXml = buildString {
            for (block in doc.blocks) {
                when (block) {
                    is WordBlock.Heading -> {
                        val sizeHalfPts = if (block.level == 1) 26 else 23
                        val jc = alignXml(block.align)
                        val rPr = "<w:rPr><w:b/><w:color w:val=\"0F172A\"/><w:sz w:val=\"$sizeHalfPts\"/><w:szCs w:val=\"$sizeHalfPts\"/></w:rPr>"
                        append(
                            """
                            <w:p>
                              <w:pPr>$jc<w:spacing w:before="130" w:after="80"/></w:pPr>
                              ${encodeMultiLineRuns(block.text, rPr)}
                            </w:p>
                            """.trimIndent()
                        )
                    }
                    is WordBlock.Paragraph -> {
                        val jc = alignXml(block.align)
                        val leftTwips = if (block.align == WordTextAlign.LEFT && block.indentRatio > 0.03f) {
                            (block.indentRatio * contentWidthTwips).roundToInt().coerceIn(0, 5200)
                        } else 0
                        val indXml = if (leftTwips > 0) "<w:ind w:left=\"$leftTwips\"/>" else ""
                        val rPr = "<w:rPr><w:sz w:val=\"21\"/><w:szCs w:val=\"21\"/></w:rPr>"
                        append(
                            """
                            <w:p>
                              <w:pPr>$jc$indXml<w:spacing w:before="35" w:after="95" w:line="264" w:lineRule="auto"/></w:pPr>
                              ${encodeMultiLineRuns(block.text, rPr)}
                            </w:p>
                            """.trimIndent()
                        )
                    }
                    is WordBlock.FormColumns -> {
                        val colCount = (block.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                        val colTwips = if (block.columnWeights.size == colCount) {
                            block.columnWeights.map { w -> (w * contentWidthTwips).roundToInt().coerceAtLeast(900) }
                        } else {
                            List(colCount) { (contentWidthTwips / colCount).coerceAtLeast(900) }
                        }
                        append("<w:tbl>")
                        append(
                            """
                            <w:tblPr>
                              <w:tblW w:w="$contentWidthTwips" w:type="dxa"/>
                              <w:tblBorders>
                                <w:top w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                                <w:left w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                                <w:bottom w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                                <w:right w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                                <w:insideH w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                                <w:insideV w:val="none" w:sz="0" w:space="0" w:color="auto"/>
                              </w:tblBorders>
                              <w:tblCellMar>
                                <w:top w:w="35" w:type="dxa"/>
                                <w:left w:w="40" w:type="dxa"/>
                                <w:bottom w:w="35" w:type="dxa"/>
                                <w:right w:w="60" w:type="dxa"/>
                              </w:tblCellMar>
                            </w:tblPr>
                            """.trimIndent()
                        )
                        append("<w:tblGrid>")
                        colTwips.forEach { w -> append("<w:gridCol w:w=\"$w\"/>") }
                        append("</w:tblGrid>")

                        for (row in block.rows) {
                            append("<w:tr>")
                            for (c in 0 until colCount) {
                                val cellText = row.getOrElse(c) { "" }
                                val w = colTwips[c]
                                append(
                                    """
                                    <w:tc>
                                      <w:tcPr><w:tcW w:w="$w" w:type="dxa"/></w:tcPr>
                                      <w:p>
                                        <w:pPr><w:spacing w:before="20" w:after="25"/></w:pPr>
                                        <w:r>
                                          <w:rPr><w:sz w:val="20"/><w:szCs w:val="20"/></w:rPr>
                                          <w:t xml:space="preserve">${escapeXml(cellText)}</w:t>
                                        </w:r>
                                      </w:p>
                                    </w:tc>
                                    """.trimIndent()
                                )
                            }
                            append("</w:tr>")
                        }
                        append("</w:tbl>")
                        append("<w:p><w:pPr><w:spacing w:after=\"60\"/></w:pPr></w:p>")
                    }
                    is WordBlock.Table -> {
                        val colCount = (block.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                        val colWidthTwips = (contentWidthTwips / colCount).coerceAtLeast(800)
                        append("<w:tbl>")
                        append(
                            """
                            <w:tblPr>
                              <w:tblW w:w="$contentWidthTwips" w:type="dxa"/>
                              <w:tblBorders>
                                <w:top w:val="single" w:sz="6" w:space="0" w:color="94A3B8"/>
                                <w:left w:val="single" w:sz="6" w:space="0" w:color="94A3B8"/>
                                <w:bottom w:val="single" w:sz="6" w:space="0" w:color="94A3B8"/>
                                <w:right w:val="single" w:sz="6" w:space="0" w:color="94A3B8"/>
                                <w:insideH w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
                                <w:insideV w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
                              </w:tblBorders>
                              <w:tblCellMar>
                                <w:top w:w="65" w:type="dxa"/>
                                <w:left w:w="95" w:type="dxa"/>
                                <w:bottom w:w="65" w:type="dxa"/>
                                <w:right w:w="95" w:type="dxa"/>
                              </w:tblCellMar>
                            </w:tblPr>
                            """.trimIndent()
                        )
                        append("<w:tblGrid>")
                        repeat(colCount) { append("<w:gridCol w:w=\"$colWidthTwips\"/>") }
                        append("</w:tblGrid>")

                        block.rows.forEachIndexed { rowIdx, row ->
                            append("<w:tr>")
                            val isHeader = rowIdx == 0
                            for (c in 0 until colCount) {
                                val cellText = row.getOrElse(c) { "" }
                                val shading = if (isHeader) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EEF2F7\"/>" else ""
                                val boldTag = if (isHeader) "<w:b/>" else ""
                                append(
                                    """
                                    <w:tc>
                                      <w:tcPr><w:tcW w:w="$colWidthTwips" w:type="dxa"/>$shading</w:tcPr>
                                      <w:p>
                                        <w:pPr><w:spacing w:before="20" w:after="20"/></w:pPr>
                                        <w:r>
                                          <w:rPr>$boldTag<w:sz w:val="19"/><w:szCs w:val="19"/></w:rPr>
                                          <w:t xml:space="preserve">${escapeXml(cellText)}</w:t>
                                        </w:r>
                                      </w:p>
                                    </w:tc>
                                    """.trimIndent()
                                )
                            }
                            append("</w:tr>")
                        }
                        append("</w:tbl>")
                        append("<w:p><w:pPr><w:spacing w:after=\"80\"/></w:pPr></w:p>")
                    }
                    is WordBlock.VisualGraphic -> {
                        if (includeGraphics && block.pngBytes.isNotEmpty()) {
                            val imgIdx = embeddedImages.size + 1
                            val mediaFile = "img_$imgIdx.png"
                            val rId = "rIdImg$imgIdx"
                            embeddedImages.add(mediaFile to block.pngBytes)
                            imageRels.add(rId to "media/$mediaFile")

                            // Printable A4 content width = ~6.85 inches -> 6,263,640 EMU
                            val cxEmu = (block.widthRatio.coerceIn(0.16f, 0.48f) * 6_100_000f).toLong()
                            val cyEmu = (cxEmu.toFloat() / block.aspectRatio.coerceIn(0.4f, 4.5f)).toLong().coerceIn(320_000L, 2_900_000L)
                            val prId = docPrId++
                            val jc = alignXml(block.align)
                            append(
                                """
                                <w:p>
                                  <w:pPr>$jc<w:spacing w:before="60" w:after="60"/></w:pPr>
                                  <w:r>
                                    <w:drawing>
                                      <wp:inline distT="0" distB="0" distL="0" distR="0" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
                                        <wp:extent cx="$cxEmu" cy="$cyEmu"/>
                                        <wp:docPr id="$prId" name="Graphic $prId"/>
                                        <wp:cNvGraphicFramePr/>
                                        <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                                          <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                                            <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
                                              <pic:nvPicPr>
                                                <pic:cNvPr id="$prId" name="$mediaFile"/>
                                                <pic:cNvPicPr/>
                                              </pic:nvPicPr>
                                              <pic:blipFill>
                                                <a:blip r:embed="$rId"/>
                                                <a:stretch><a:fillRect/></a:stretch>
                                              </pic:blipFill>
                                              <pic:spPr>
                                                <a:xfrm><a:off x="0" y="0"/><a:ext cx="$cxEmu" cy="$cyEmu"/></a:xfrm>
                                                <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                                              </pic:spPr>
                                            </pic:pic>
                                          </a:graphicData>
                                        </a:graphic>
                                      </wp:inline>
                                    </w:drawing>
                                  </w:r>
                                </w:p>
                                """.trimIndent()
                            )
                        }
                    }
                    is WordBlock.PageBreak -> {
                        append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                    }
                }
            }
        }

        val pngTypeLine = if (embeddedImages.isNotEmpty()) {
            """  <Default Extension="png" ContentType="image/png"/>"""
        } else ""

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
$pngTypeLine
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val extraImgRelsXml = imageRels.joinToString("\n") { (rId, target) ->
            """  <Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$target"/>"""
        }

        val wordRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
$extraImgRelsXml
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr>
      <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>
      <w:sz w:val="21"/>
      <w:szCs w:val="21"/>
    </w:rPr>
  </w:style>
</w:styles>"""

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <w:body>
    $bodyXml
    <w:sectPr>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="720" w:right="720" w:bottom="720" w:left="720" w:header="450" w:footer="450" w:gutter="0"/>
    </w:sectPr>
  </w:body>
</w:document>"""

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml)
            writeZipEntry(zip, "_rels/.rels", rootRelsXml)
            writeZipEntry(zip, "word/_rels/document.xml.rels", wordRelsXml)
            writeZipEntry(zip, "word/styles.xml", stylesXml)
            writeZipEntry(zip, "word/document.xml", documentXml)
            for ((mediaFile, bytes) in embeddedImages) {
                zip.putNextEntry(ZipEntry("word/media/$mediaFile"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return outFile
    }

    // Saves a generated .docx Word file directly into Downloads/LumenScan via MediaStore
    fun saveDocxToDownloads(context: Context, sourceDocx: File, displayName: String): Boolean {
        val clean = PdfUtils.sanitizeFilename(displayName, "LumenScan_Word")
        val fileName = if (clean.endsWith(".docx", ignoreCase = true)) clean else "$clean.docx"
        val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LumenScan")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceDocx).use { input -> input.copyTo(out) }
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
                sourceDocx.copyTo(dest, overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t' -> sb.append("    ")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
