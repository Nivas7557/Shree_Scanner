package com.lumenscan.app.utils

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

/**
 * Pure-Kotlin, Zero-External-Dependency Microsoft Excel (.xlsx) Generator v1:
 * - Emits 100% compliant Office Open XML SpreadsheetML (.xlsx) archives (+0 KB external libraries).
 * - Converts scanned receipts, marks memos, bills, ledgers, and tabular forms into real Excel spreadsheets.
 * - Formats table headers (bold + light-slate fill), data cells, thin borders, and auto-computes column widths.
 * - Supports multilingual content (English, Telugu, Hindi) and numbers/currency without data loss.
 */
object ExcelDocumentConverter {

    data class ExcelSheetData(
        val sheetName: String,
        val rows: List<ExcelRow>
    )

    data class ExcelRow(
        val cells: List<ExcelCell>,
        val isHeader: Boolean = false
    )

    data class ExcelCell(
        val text: String,
        val isNumeric: Boolean = false,
        val isHeader: Boolean = false
    )

    // Converts a StructuredWordDocument into an Excel (.xlsx) file
    suspend fun exportXlsxFromDocument(
        context: Context,
        doc: StructuredWordDocument
    ): File = withContext(Dispatchers.IO) {
        val sheetRows = mutableListOf<ExcelRow>()

        // Document Title Banner Row
        val titleText = doc.title.trim().ifEmpty { "Converted Spreadsheet" }
        sheetRows.add(
            ExcelRow(
                cells = listOf(ExcelCell(text = titleText, isHeader = true)),
                isHeader = true
            )
        )
        // Blank separator row
        sheetRows.add(ExcelRow(cells = emptyList()))

        var tableCount = 0
        for (block in doc.blocks) {
            when (block) {
                is WordBlock.Heading -> {
                    sheetRows.add(
                        ExcelRow(
                            cells = listOf(ExcelCell(text = block.text, isHeader = true)),
                            isHeader = true
                        )
                    )
                }
                is WordBlock.Table -> {
                    tableCount++
                    block.rows.forEachIndexed { rowIdx, rowCells ->
                        val isHeaderRow = (rowIdx == 0)
                        val cells = rowCells.map { raw ->
                            val trimmed = raw.trim()
                            val num = trimmed.replace(",", "").toDoubleOrNull()
                            ExcelCell(
                                text = trimmed,
                                isNumeric = num != null && trimmed.length <= 16 && !trimmed.startsWith("00"),
                                isHeader = isHeaderRow
                            )
                        }
                        sheetRows.add(ExcelRow(cells = cells, isHeader = isHeaderRow))
                    }
                    sheetRows.add(ExcelRow(cells = emptyList()))
                }
                is WordBlock.FormColumns -> {
                    for (rowCells in block.rows) {
                        val cells = rowCells.map { raw ->
                            val trimmed = raw.trim()
                            ExcelCell(text = trimmed, isNumeric = false, isHeader = false)
                        }
                        sheetRows.add(ExcelRow(cells = cells, isHeader = false))
                    }
                }
                is WordBlock.Paragraph -> {
                    sheetRows.add(
                        ExcelRow(
                            cells = listOf(ExcelCell(text = block.text, isNumeric = false, isHeader = false)),
                            isHeader = false
                        )
                    )
                }
                is WordBlock.PageBreak -> {
                    sheetRows.add(
                        ExcelRow(
                            cells = listOf(ExcelCell(text = "--- Page ${block.pageNumber} ---", isHeader = true)),
                            isHeader = true
                        )
                    )
                }
                is WordBlock.VisualGraphic -> {
                    // Graphics omitted from plain grid spreadsheet
                }
            }
        }

        val sheetData = ExcelSheetData(
            sheetName = "Scanned Data",
            rows = sheetRows
        )

        buildXlsxFile(context, titleText, sheetData)
    }

    // Builds a valid OpenXML .xlsx file from ExcelSheetData
    fun buildXlsxFile(
        context: Context,
        displayName: String,
        sheetData: ExcelSheetData
    ): File {
        val safeName = PdfUtils.sanitizeFilename(displayName, "LumenScan_Excel")
        val outFile = File(context.cacheDir, "${safeName}_${System.currentTimeMillis()}.xlsx")

        // 1. Compute max column count and max length per column for auto-sizing
        var maxCols = 1
        val colWidths = mutableMapOf<Int, Int>()
        for (r in sheetData.rows) {
            if (r.cells.size > maxCols) maxCols = r.cells.size
            r.cells.forEachIndexed { colIdx, cell ->
                val len = cell.text.length
                val curMax = colWidths.getOrDefault(colIdx, 10)
                colWidths[colIdx] = max(curMax, minOf(len + 4, 48))
            }
        }

        // 2. Build xl/worksheets/sheet1.xml
        val sheetSb = StringBuilder()
        sheetSb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sheetSb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // Column widths
        if (maxCols > 0) {
            sheetSb.append("<cols>")
            for (c in 0 until maxCols) {
                val colNum = c + 1
                val w = colWidths.getOrDefault(c, 14)
                sheetSb.append("""<col min="$colNum" max="$colNum" width="$w" customWidth="1"/>""")
            }
            sheetSb.append("</cols>")
        }

        sheetSb.append("<sheetData>")
        sheetData.rows.forEachIndexed { rowIdx, row ->
            val rowNum = rowIdx + 1
            if (row.cells.isEmpty()) {
                sheetSb.append("""<row r="$rowNum"/>""")
            } else {
                sheetSb.append("""<row r="$rowNum">""")
                row.cells.forEachIndexed { colIdx, cell ->
                    val cellRef = "${columnLetter(colIdx)}$rowNum"
                    val styleId = when {
                        cell.isHeader -> 1 // bold, gray fill, border
                        cell.isNumeric -> 3 // right-aligned, border
                        else -> 2 // normal text, border
                    }

                    if (cell.isNumeric) {
                        val numVal = cell.text.replace(",", "").toDoubleOrNull() ?: 0.0
                        sheetSb.append("""<c r="$cellRef" s="$styleId"><v>$numVal</v></c>""")
                    } else {
                        val escaped = escapeXml(cell.text)
                        sheetSb.append("""<c r="$cellRef" s="$styleId" t="inlineStr"><is><t xml:space="preserve">$escaped</t></is></c>""")
                    }
                }
                sheetSb.append("</row>")
            }
        }
        sheetSb.append("</sheetData>")
        sheetSb.append("</worksheet>")

        // 3. Package relationships and XML content
        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbookRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="${escapeXml(sheetData.sheetName)}" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE2E8F0"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
    </border>
  </borders>
  <cellXfs count="4">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" applyFont="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" applyFont="1" applyBorder="1"><alignment horizontal="right"/></xf>
  </cellXfs>
</styleSheet>"""

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml)
            writeZipEntry(zip, "_rels/.rels", rootRelsXml)
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml)
            writeZipEntry(zip, "xl/styles.xml", stylesXml)
            writeZipEntry(zip, "xl/workbook.xml", workbookXml)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetSb.toString())
        }
        return outFile
    }

    // Saves a generated .xlsx Excel file directly into Downloads/LumenScan via MediaStore
    fun saveXlsxToDownloads(context: Context, sourceXlsx: File, displayName: String): Boolean {
        val clean = PdfUtils.sanitizeFilename(displayName, "LumenScan_Excel")
        val fileName = if (clean.endsWith(".xlsx", ignoreCase = true)) clean else "$clean.xlsx"
        val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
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
                    FileInputStream(sourceXlsx).use { input -> input.copyTo(out) }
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
                sourceXlsx.copyTo(dest, overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    private fun columnLetter(index: Int): String {
        var num = index
        val sb = StringBuilder()
        while (num >= 0) {
            sb.insert(0, ('A'.code + (num % 26)).toChar())
            num = (num / 26) - 1
        }
        return sb.toString()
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
