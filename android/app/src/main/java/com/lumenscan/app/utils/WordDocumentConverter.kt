package com.lumenscan.app.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Layout-Aware Advanced OCR -> Structured Word Document (.docx) Engine.
// Zero extra dependencies: clusters spatial bounding boxes into Headings, Tables, and Paragraphs,
// and emits compliant Office Open XML (.docx) archives readable by Microsoft Word, Google Docs & LibreOffice.

sealed class WordBlock {
    abstract val id: String

    data class Heading(
        override val id: String,
        val text: String,
        val level: Int = 1 // 1 = Document Title, 2 = Section Header
    ) : WordBlock()

    data class Paragraph(
        override val id: String,
        val text: String
    ) : WordBlock()

    data class Table(
        override val id: String,
        val rows: List<List<String>>
    ) : WordBlock()

    data class PageBreak(
        override val id: String,
        val pageNumber: Int
    ) : WordBlock()
}

data class StructuredWordDocument(
    val title: String,
    val pageCount: Int,
    val blocks: List<WordBlock>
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
                is WordBlock.Table -> {
                    for (row in block.rows) {
                        sb.append(row.joinToString("\t|\t") { it.trim() }).append('\n')
                    }
                    sb.append('\n')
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

    // Recognizes structured blocks (Headings, Multi-Column Tables, Paragraphs) across one or more page bitmaps
    suspend fun convertBitmapsToWordDocument(
        title: String,
        bitmaps: List<Bitmap>,
        onProgress: ((Int, Int) -> Unit)? = null
    ): StructuredWordDocument = withContext(Dispatchers.Default) {
        val allBlocks = mutableListOf<WordBlock>()
        var blockSeq = 0

        for ((pageIdx, srcBmp) in bitmaps.withIndex()) {
            onProgress?.invoke(pageIdx + 1, bitmaps.size)
            if (pageIdx > 0) {
                allBlocks.add(WordBlock.PageBreak(id = "pb_$pageIdx", pageNumber = pageIdx + 1))
            }

            // Upscale sub-HD scans so tiny table text / decimal digits are recognized cleanly
            val maxDim = max(srcBmp.width, srcBmp.height)
            val ocrBmp = if (maxDim in 1..1850) {
                val scale = 2000f / maxDim
                Bitmap.createScaledBitmap(
                    srcBmp,
                    (srcBmp.width * scale).roundToInt(),
                    (srcBmp.height * scale).roundToInt(),
                    true
                )
            } else {
                srcBmp
            }

            val mlResult = runMlKitTextRecognition(ocrBmp)
            val pageW = ocrBmp.width.coerceAtLeast(100)
            if (ocrBmp !== srcBmp) ocrBmp.recycle()

            if (mlResult != null) {
                val parsed = buildStructuredBlocksFromPage(
                    result = mlResult,
                    pageW = pageW,
                    seqProvider = { blockSeq++ }
                )
                allBlocks.addAll(parsed)
            }
        }

        StructuredWordDocument(
            title = title.trim().ifEmpty { "Converted Document" },
            pageCount = bitmaps.size,
            blocks = allBlocks
        )
    }

    private suspend fun runMlKitTextRecognition(bitmap: Bitmap): Text? {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { res ->
                        if (cont.isActive) cont.resume(res)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        } finally {
            recognizer.close()
        }
    }

    // Spatial Layout Analyzer v2:
    // - Uses median word height per row (immune to tall cursive loops/stamps skewing font size)
    // - Verifies strict vertical column gutter alignment & prose-sentence rejection before emitting Tables
    // - Preserves numbered clauses (1), 2)...), form Key:Value pairs, and line breaks faithfully
    private fun buildStructuredBlocksFromPage(
        result: Text,
        pageW: Int,
        seqProvider: () -> Int
    ): List<WordBlock> {
        val words = mutableListOf<WordSpan>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                if (line.elements.isNotEmpty()) {
                    for (el in line.elements) {
                        val b = el.boundingBox ?: continue
                        val t = el.text.trim()
                        if (t.isNotEmpty()) {
                            words.add(WordSpan(t, b.left, b.top, b.right, b.bottom))
                        }
                    }
                } else {
                    val b = line.boundingBox ?: continue
                    val t = line.text.trim()
                    if (t.isNotEmpty()) {
                        words.add(WordSpan(t, b.left, b.top, b.right, b.bottom))
                    }
                }
            }
        }
        if (words.isEmpty()) return emptyList()

        // Compute baseline median word height from alphanumeric tokens only (skip tiny dots/underscores)
        val alphaHeights = words
            .filter { w -> w.text.any { it.isLetterOrDigit() } }
            .map { it.height }
            .sorted()
        val heightPool = if (alphaHeights.isNotEmpty()) alphaHeights else words.map { it.height }.sorted()
        val medianH = heightPool[heightPool.size / 2].toFloat().coerceAtLeast(12f)

        // Sort top-to-bottom then cluster vertically overlapping spans into visual horizontal rows
        val sortedByTop = words.sortedWith(compareBy<WordSpan>({ it.top }, { it.left }))
        val rawRows = mutableListOf<MutableList<WordSpan>>()

        for (w in sortedByTop) {
            val matchedRow = rawRows.lastOrNull { row ->
                val refY = row.map { it.centerY }.average().toFloat()
                val refH = row.map { it.height }.average().toFloat().coerceAtLeast(10f)
                abs(w.centerY - refY) <= max(refH, w.height.toFloat()) * 0.54f
            }
            if (matchedRow != null) {
                matchedRow.add(w)
            } else {
                rawRows.add(mutableListOf(w))
            }
        }

        // Convert each raw row into spatial chunks split ONLY on real column gutters (>= 5.2% width)
        val gapThreshold = max(medianH * 2.30f, pageW * 0.052f)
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
                    chunks.add(
                        CellChunk(
                            left = curLeft,
                            right = curRight,
                            text = curWords.joinToString(" ") { it.text }
                        )
                    )
                    curWords = mutableListOf(w)
                    curLeft = w.left
                    curRight = w.right
                } else {
                    curWords.add(w)
                    curRight = max(curRight, w.right)
                }
            }
            chunks.add(
                CellChunk(
                    left = curLeft,
                    right = curRight,
                    text = curWords.joinToString(" ") { it.text }
                )
            )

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

        val proseConnectors = setOf(
            "of", "is", "to", "the", "a", "an", "in", "on", "for", "and", "or",
            "that", "which", "belongs", "state", "certified", "native", "place",
            "birth", "son", "daughter", "district", "mandal", "village", "town", "sri"
        )
        val clauseStartRegex = Regex("""^(\d+[).\]\s]|\([a-zA-Z0-9]{1,3}\)\s|\*\s|•\s|-\s)""")
        val formLabelRegex = Regex("""^[A-Za-z][A-Za-z0-9 /().]{1,26}:\s*""")

        // Strictly validates whether multi-cell rows represent a genuine columnar table vs fill-in form prose
        fun isGenuineTableBlock(tableRows: List<VisualRow>, alignedGrid: List<List<String>>): Boolean {
            if (tableRows.size < 2 || alignedGrid.isEmpty()) return false
            val colCount = alignedGrid.maxOfOrNull { it.size } ?: 0
            if (colCount < 2) return false

            // Count how many columns actually contain vertical repetition across >= 2 rows
            val colHits = IntArray(colCount)
            var totalCells = 0
            var proseConnectorHits = 0
            var numericOrCodeCells = 0
            for (row in alignedGrid) {
                row.forEachIndexed { c, rawCell ->
                    val cell = rawCell.trim()
                    if (cell.isNotEmpty()) {
                        colHits[c]++
                        totalCells++
                        val wordsInCell = cell.lowercase().split(Regex("""[\s/.,;:()]+""")).filter { it.isNotEmpty() }
                        if (wordsInCell.any { it in proseConnectors }) {
                            proseConnectorHits++
                        }
                        if (wordsInCell.any { tok -> tok.any { it.isDigit() } || tok.endsWith("%") }) {
                            numericOrCodeCells++
                        }
                    }
                }
            }

            // Require at least 2 shared vertical columns that align across multiple rows
            val repeatingCols = colHits.count { it >= 2 }
            if (repeatingCols < 2) return false

            // Reject natural-language fill-in-the-blank prose split by wide handwritten gaps
            if (tableRows.size <= 3 && colCount <= 4 && proseConnectorHits >= 2 && numericOrCodeCells == 0) {
                return false
            }
            if (totalCells > 0 && proseConnectorHits.toFloat() / totalCells > 0.42f && numericOrCodeCells <= 1) {
                return false
            }
            // Genuine tables either span >= 3 aligned rows or >= 3 clean repeating columns
            return (tableRows.size >= 3 && repeatingCols >= 2) || (colCount >= 3 && repeatingCols >= 3)
        }

        val blocks = mutableListOf<WordBlock>()
        val paraBuf = StringBuilder()
        var lastParaBottom = -1
        var lastParaH = medianH
        var lastLineEndedSentence = true
        var lastRowWasMultiCell = false

        fun flushParagraph() {
            val txt = paraBuf.toString().trim()
            if (txt.isNotEmpty()) {
                blocks.add(WordBlock.Paragraph(id = "p_${seqProvider()}", text = txt))
            }
            paraBuf.clear()
        }

        var idx = 0
        while (idx < visualRows.size) {
            val row = visualRows[idx]

            // Check if this starts a contiguous multi-column Table region (2+ consecutive multi-cell rows)
            if (row.cells.size >= 2) {
                var endIdx = idx
                while (endIdx + 1 < visualRows.size) {
                    val nextRow = visualRows[endIdx + 1]
                    val verticalDist = nextRow.top - visualRows[endIdx].bottom
                    if (nextRow.cells.size >= 2 && verticalDist <= medianH * 3.4f) {
                        endIdx++
                    } else {
                        break
                    }
                }

                if (endIdx > idx) {
                    val tableRows = visualRows.subList(idx, endIdx + 1)
                    val alignedGrid = alignCellsIntoTableColumns(tableRows, pageW)
                    if (isGenuineTableBlock(tableRows, alignedGrid)) {
                        flushParagraph()
                        blocks.add(WordBlock.Table(id = "t_${seqProvider()}", rows = alignedGrid))
                        lastParaBottom = visualRows[endIdx].bottom
                        lastParaH = visualRows[endIdx].avgHeight
                        lastLineEndedSentence = true
                        lastRowWasMultiCell = false
                        idx = endIdx + 1
                        continue
                    }
                }
            }

            // Reconstruct natural spacing (keep wide gap inside paired Key:Value lines, single space inside prose)
            val isMultiCellFormRow = row.cells.size >= 2
            val fullLineText = if (isMultiCellFormRow) {
                row.cells.joinToString("    ") { it.text }.trim()
            } else {
                row.cells.joinToString(" ") { it.text }.trim()
            }

            val rowLeft = row.cells.first().left
            val rowRight = row.cells.last().right
            val rowCenter = (rowLeft + rowRight) * 0.5f
            val verticalGap = if (lastParaBottom > 0) (row.top - lastParaBottom).toFloat() else medianH * 2f

            val hasLowerProseFlow = fullLineText.lowercase()
                .split(Regex("""\s+"""))
                .count { it.trimEnd('.', ',', ':') in proseConnectors } >= 2
            val startsClause = clauseStartRegex.containsMatchIn(fullLineText)
            val startsFormLabel = formLabelRegex.containsMatchIn(fullLineText)
            val startsLowercase = fullLineText.firstOrNull()?.isLowerCase() == true

            val isAllCapsHeader = fullLineText.length in 4..74 &&
                fullLineText.count { it.isLetter() } >= 4 &&
                fullLineText == fullLineText.uppercase() &&
                !startsClause
            val isCenteredBlock = rowLeft >= pageW * 0.12f &&
                rowRight <= pageW * 0.88f &&
                abs(rowCenter - pageW * 0.5f) <= pageW * 0.085f &&
                fullLineText.length <= 68 &&
                !startsLowercase &&
                !startsClause &&
                !hasLowerProseFlow
            val prevWasHeading = blocks.lastOrNull() is WordBlock.Heading && paraBuf.isEmpty()
            val isolatedVertically = (idx == 0) || verticalGap >= medianH * 0.68f || lastLineEndedSentence || prevWasHeading

            val isTallHeader = row.avgHeight >= medianH * 1.38f &&
                fullLineText.length <= 72 &&
                !startsLowercase &&
                !startsClause &&
                !hasLowerProseFlow &&
                isolatedVertically

            val isHeading = (isAllCapsHeader && (isolatedVertically || isCenteredBlock)) ||
                isTallHeader ||
                (isCenteredBlock && isolatedVertically && !fullLineText.contains(':'))

            if (isHeading) {
                flushParagraph()
                val lvl = if (isAllCapsHeader || isCenteredBlock || row.avgHeight >= medianH * 1.48f) 1 else 2
                // Merge consecutive centered Title lines into a single clean Title Heading block
                val prevBlock = blocks.lastOrNull()
                if (prevBlock is WordBlock.Heading && prevBlock.level == lvl && verticalGap <= medianH * 1.5f) {
                    blocks[blocks.lastIndex] = prevBlock.copy(text = "${prevBlock.text}\n$fullLineText")
                } else {
                    blocks.add(WordBlock.Heading(id = "h_${seqProvider()}", text = fullLineText, level = lvl))
                }
                lastParaBottom = row.bottom
                lastParaH = row.avgHeight
                lastLineEndedSentence = fullLineText.endsWith('.') || isAllCapsHeader
                lastRowWasMultiCell = false
            } else {
                // Separate paragraphs at numbered clauses (1), 2)...), form Key:Value labels, or blank vertical gaps
                val isShortPairedFormLine = isMultiCellFormRow &&
                    row.cells.first().text.length <= 34 &&
                    (fullLineText.contains(':') || fullLineText.contains("No."))
                val keepSameBlockLineBreak = isShortPairedFormLine || (lastRowWasMultiCell && startsFormLabel) || startsFormLabel
                val startsNewPara = paraBuf.isNotEmpty() && (
                    verticalGap > max(medianH, lastParaH) * 1.22f ||
                        startsClause ||
                        (lastLineEndedSentence && verticalGap > medianH * 0.55f)
                    )
                if (startsNewPara) {
                    flushParagraph()
                } else if (paraBuf.isNotEmpty()) {
                    paraBuf.append(if (keepSameBlockLineBreak) '\n' else ' ')
                }
                paraBuf.append(fullLineText)
                lastParaBottom = row.bottom
                lastParaH = row.avgHeight
                lastLineEndedSentence = fullLineText.endsWith('.') || fullLineText.endsWith(':')
                lastRowWasMultiCell = isShortPairedFormLine
            }
            idx++
        }
        flushParagraph()

        return blocks
    }

    // Maps jagged X-coordinates across table rows into aligned grid columns
    private fun alignCellsIntoTableColumns(rows: List<VisualRow>, pageW: Int): List<List<String>> {
        val allStarts = rows.flatMap { r -> r.cells.map { it.left } }.sorted()
        if (allStarts.isEmpty()) return emptyList()

        val colSnapTol = max(22f, pageW * 0.065f)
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

        return rows.map { row ->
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
    }

    // Generates a compliant Microsoft Word (.docx) Office Open XML file inside app cache using ZipOutputStream (+0 KB deps!)
    fun exportDocxFile(
        context: Context,
        doc: StructuredWordDocument
    ): File {
        val cleanName = PdfUtils.sanitizeFilename(doc.title, "LumenScan_Word")
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(exportDir, "$cleanName.docx")

        fun encodeMultiLineRuns(rawText: String, rPrXml: String): String {
            val lines = rawText.split('\n')
            return buildString {
                lines.forEachIndexed { lineIdx, lineStr ->
                    if (lineIdx > 0) append("<w:r><w:br/></w:r>")
                    append("<w:r>$rPrXml<w:t xml:space=\"preserve\">${escapeXml(lineStr)}</w:t></w:r>")
                }
            }
        }

        val bodyXml = buildString {
            for (block in doc.blocks) {
                when (block) {
                    is WordBlock.Heading -> {
                        val sizeHalfPts = if (block.level == 1) 28 else 23
                        val jc = if (block.level == 1) "<w:jc w:val=\"center\"/>" else ""
                        val rPr = "<w:rPr><w:b/><w:color w:val=\"0F172A\"/><w:sz w:val=\"$sizeHalfPts\"/><w:szCs w:val=\"$sizeHalfPts\"/></w:rPr>"
                        append(
                            """
                            <w:p>
                              <w:pPr>$jc<w:spacing w:before="140" w:after="90"/></w:pPr>
                              ${encodeMultiLineRuns(block.text, rPr)}
                            </w:p>
                            """.trimIndent()
                        )
                    }
                    is WordBlock.Paragraph -> {
                        val rPr = "<w:rPr><w:sz w:val=\"21\"/><w:szCs w:val=\"21\"/></w:rPr>"
                        append(
                            """
                            <w:p>
                              <w:pPr><w:spacing w:before="40" w:after="100" w:line="264" w:lineRule="auto"/></w:pPr>
                              ${encodeMultiLineRuns(block.text, rPr)}
                            </w:p>
                            """.trimIndent()
                        )
                    }
                    is WordBlock.Table -> {
                        val colCount = (block.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                        val colWidthTwips = (9600 / colCount).coerceAtLeast(800)
                        append("<w:tbl>")
                        append(
                            """
                            <w:tblPr>
                              <w:tblW w:w="9600" w:type="dxa"/>
                              <w:tblBorders>
                                <w:top w:val="single" w:sz="6" w:space="0" w:color="CBD5E1"/>
                                <w:left w:val="single" w:sz="6" w:space="0" w:color="CBD5E1"/>
                                <w:bottom w:val="single" w:sz="6" w:space="0" w:color="CBD5E1"/>
                                <w:right w:val="single" w:sz="6" w:space="0" w:color="CBD5E1"/>
                                <w:insideH w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
                                <w:insideV w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
                              </w:tblBorders>
                              <w:tblCellMar>
                                <w:top w:w="70" w:type="dxa"/>
                                <w:left w:w="100" w:type="dxa"/>
                                <w:bottom w:w="70" w:type="dxa"/>
                                <w:right w:w="100" w:type="dxa"/>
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
                    is WordBlock.PageBreak -> {
                        append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                    }
                }
            }
        }

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val wordRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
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
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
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
                    // Strip invalid XML 1.0 control characters cleanly
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
