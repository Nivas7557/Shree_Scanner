package com.lumenscan.app

import com.lumenscan.app.drive.CloudAccessConfig
import com.lumenscan.app.drive.CloudFileCategory
import com.lumenscan.app.drive.SupportedCloudFiles
import com.lumenscan.app.model.CloudProvider
import com.lumenscan.app.model.DriveFileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudAccessSupportTest {

    @Test
    fun inferSupportedMimeType_allowsDocumentsSpreadsheetsImagesBackups() {
        val supported = listOf(
            "contract.pdf",
            "letter.doc",
            "proposal.docx",
            "notes.txt",
            "memo.rtf",
            "draft.odt",
            "budget.xls",
            "ledger.xlsx",
            "macro_sheet.xlsm",
            "export.csv",
            "table.ods",
            "scan.jpg",
            "page.jpeg",
            "receipt.png",
            "photo.webp",
            "iphone.heic",
            "backup.zip"
        )
        for (name in supported) {
            assertNotNull("Expected supported MIME for $name", SupportedCloudFiles.inferSupportedMimeType(name))
        }
    }

    @Test
    fun inferSupportedMimeType_blocksVideosAudioAndInstallers() {
        val blocked = listOf(
            "movie.mp4" to null,
            "clip.mkv" to "video/x-matroska",
            "recording.mov" to "video/quicktime",
            "song.mp3" to "audio/mpeg",
            "voice.wav" to null,
            "installer.apk" to "application/vnd.android.package-archive",
            "setup.exe" to null
        )
        for ((name, rawMime) in blocked) {
            assertNull("Expected blocked file for $name", SupportedCloudFiles.inferSupportedMimeType(name, rawMime))
            assertNull("Expected null category for $name", SupportedCloudFiles.classify(name, rawMime.orEmpty()))
        }
    }

    @Test
    fun classifyAndIsAllowed_respectsSelectedCategories() {
        val docx = DriveFileItem("1", "Report.docx", "application/octet-stream", 1024L, "", provider = CloudProvider.MEGA)
        val xlsm = DriveFileItem("2", "Macros.xlsm", "application/octet-stream", 2048L, "", provider = CloudProvider.MEGA)
        val video = DriveFileItem("3", "Trip.mp4", "video/mp4", 50_000_000L, "", provider = CloudProvider.MEGA)
        val img = DriveFileItem("4", "Scan.jpg", "image/jpeg", 512L, "", provider = CloudProvider.GOOGLE_DRIVE)

        assertEquals(CloudFileCategory.WORD, SupportedCloudFiles.classify(docx.name, docx.mimeType))
        assertEquals(CloudFileCategory.SPREADSHEET, SupportedCloudFiles.classify(xlsm.name, xlsm.mimeType))
        assertNull(SupportedCloudFiles.classify(video.name, video.mimeType))

        val docsOnly = setOf(CloudFileCategory.PDF, CloudFileCategory.WORD, CloudFileCategory.SPREADSHEET)
        assertTrue(SupportedCloudFiles.isAllowed(docx, docsOnly))
        assertTrue(SupportedCloudFiles.isAllowed(xlsm, docsOnly))
        assertFalse(SupportedCloudFiles.isAllowed(img, docsOnly))
        assertFalse(SupportedCloudFiles.isAllowed(video, CloudFileCategory.entries.toSet()))
    }

    @Test
    fun accessConfig_summaryLabelsReflectUserSelection() {
        val config = CloudAccessConfig(
            allowedCategories = setOf(CloudFileCategory.PDF, CloudFileCategory.SPREADSHEET),
            restrictToSelectedFolders = true,
            allowedFolderIds = setOf("f1", "f2"),
            allowedFolderNames = mapOf("f1" to "Work", "f2" to "Invoices")
        )
        assertEquals("2 Folders", config.folderSummaryLabel())
        assertEquals("PDF · XLSX/XLSM", config.typesSummaryLabel())
    }
}
