package shree.lumenscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import shree.lumenscan.model.ExternalImportFile
import shree.lumenscan.nativebridge.EdgeSnapField
import shree.lumenscan.utils.FolderImportUtils
import shree.lumenscan.utils.PdfEncryptedException

/**
 * Unit tests verifying flatbed EdgeSnapField structure, ExternalImportFile MIME/PDF checks,
 * filename cleaning, and encrypted PDF exception propagation.
 */
class FlatbedAndImportEngineTest {

    @Test
    fun edgeSnapField_preservesDimensionsAndBackingArrays() {
        val luma = ShortArray(20 * 10) { 128 }
        val chroma = ShortArray(20 * 10) { 0 }
        val field = EdgeSnapField(width = 20, height = 10, luma = luma, chroma = chroma)
        assertEquals(20, field.width)
        assertEquals(10, field.height)
        assertEquals(200, field.luma.size)
        assertEquals(200, field.chroma.size)
    }

    @Test
    fun externalImportFile_detectsPdfAndImageTypesCleanly() {
        val pdfByMime = ExternalImportFile(
            sourceKey = FolderImportUtils.buildSourceKey("invoice.bin", 1024L, 5000L),
            displayName = "invoice.bin",
            mimeType = "application/pdf",
            sizeBytes = 1024L,
            lastModified = 5000L
        )
        assertTrue(pdfByMime.isPdf)

        val pdfByExt = ExternalImportFile(
            sourceKey = FolderImportUtils.buildSourceKey("tax_return.PDF", 2048L, 6000L),
            displayName = "tax_return.PDF",
            mimeType = "application/octet-stream",
            sizeBytes = 2048L,
            lastModified = 6000L
        )
        assertTrue(pdfByExt.isPdf)

        val heicImage = ExternalImportFile(
            sourceKey = FolderImportUtils.buildSourceKey("scan_card.heic", 4096L, 7000L),
            displayName = "scan_card.heic",
            mimeType = "image/heic",
            sizeBytes = 4096L,
            lastModified = 7000L
        )
        assertFalse(heicImage.isPdf)
    }

    @Test
    fun cleanTitleFromFilename_stripsExtensionsSafely() {
        assertEquals(
            "Aadhaar Card 2026",
            FolderImportUtils.cleanTitleFromFilename("Aadhaar_Card_2026.pdf", "Fallback")
        )
        assertEquals(
            "Receipt.backup",
            FolderImportUtils.cleanTitleFromFilename("Receipt.backup.heic", "Fallback")
        )
        assertEquals(
            "Fallback",
            FolderImportUtils.cleanTitleFromFilename("   ", "Fallback")
        )
    }

    @Test
    fun pdfEncryptedException_preservesMessage() {
        val ex = PdfEncryptedException("Locked PDF")
        assertEquals("Locked PDF", ex.message)
    }
}
