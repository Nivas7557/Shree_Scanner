package com.lumenscan.app

import com.lumenscan.app.utils.ExcelDocumentConverter
import com.lumenscan.app.utils.StructuredWordDocument
import com.lumenscan.app.utils.WordBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

class ExcelDocumentConverterTest {

    @Test
    fun excelWorkbookStructureIsValidZip() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "excel_test_${System.currentTimeMillis()}").apply { mkdirs() }
        val dummyContext = DummyTestContext(tempDir)

        val doc = StructuredWordDocument(
            title = "Fee Receipt 2026",
            pageCount = 1,
            blocks = listOf(
                WordBlock.Heading("h1", "College Fee Details"),
                WordBlock.Table(
                    id = "t1",
                    rows = listOf(
                        listOf("S.No", "Particulars", "Amount (INR)"),
                        listOf("1", "Tuition Fee", "45000"),
                        listOf("2", "Library Fee", "2500"),
                        listOf("3", "Total", "47500")
                    )
                )
            )
        )

        val sheetData = ExcelDocumentConverter.ExcelSheetData(
            sheetName = "Fee Details",
            rows = listOf(
                ExcelDocumentConverter.ExcelRow(
                    cells = listOf(
                        ExcelDocumentConverter.ExcelCell("S.No", isHeader = true),
                        ExcelDocumentConverter.ExcelCell("Particulars", isHeader = true),
                        ExcelDocumentConverter.ExcelCell("Amount", isHeader = true)
                    ),
                    isHeader = true
                ),
                ExcelDocumentConverter.ExcelRow(
                    cells = listOf(
                        ExcelDocumentConverter.ExcelCell("1", isNumeric = true),
                        ExcelDocumentConverter.ExcelCell("Tuition Fee", isNumeric = false),
                        ExcelDocumentConverter.ExcelCell("45000", isNumeric = true)
                    )
                )
            )
        )

        val xlsxFile = ExcelDocumentConverter.buildXlsxFile(dummyContext, "Fee_Receipt", sheetData)
        assertNotNull(xlsxFile)
        assertTrue(xlsxFile.exists())
        assertTrue(xlsxFile.length() > 500)

        // Verify OpenXML Zip entries
        val entryNames = mutableSetOf<String>()
        ZipInputStream(FileInputStream(xlsxFile)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zip.nextEntry
            }
        }

        assertTrue("Missing [Content_Types].xml", entryNames.contains("[Content_Types].xml"))
        assertTrue("Missing _rels/.rels", entryNames.contains("_rels/.rels"))
        assertTrue("Missing xl/_rels/workbook.xml.rels", entryNames.contains("xl/_rels/workbook.xml.rels"))
        assertTrue("Missing xl/workbook.xml", entryNames.contains("xl/workbook.xml"))
        assertTrue("Missing xl/styles.xml", entryNames.contains("xl/styles.xml"))
        assertTrue("Missing xl/worksheets/sheet1.xml", entryNames.contains("xl/worksheets/sheet1.xml"))

        xlsxFile.delete()
        tempDir.deleteRecursively()
    }

    private class DummyTestContext(private val baseDir: File) : android.content.ContextWrapper(null) {
        override fun getCacheDir(): File = baseDir
    }
}
