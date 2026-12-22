package com.lumenscan.app.drive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import com.lumenscan.app.model.CloudProvider
import com.lumenscan.app.model.DriveFileItem
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

enum class CloudFileCategory(
    val title: String,
    val shortLabel: String,
    val extensions: Set<String>
) {
    PDF(
        title = "PDF Documents",
        shortLabel = "PDF",
        extensions = setOf("pdf")
    ),
    WORD(
        title = "Word & Text",
        shortLabel = "DOC/DOCX",
        extensions = setOf("doc", "docx", "rtf", "txt", "odt")
    ),
    SPREADSHEET(
        title = "Excel & Sheets",
        shortLabel = "XLSX/XLSM",
        extensions = setOf("xls", "xlsx", "xlsm", "csv", "ods")
    ),
    IMAGE(
        title = "Images & Scans",
        shortLabel = "JPG/PNG",
        extensions = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif", "tif", "tiff")
    ),
    BACKUP(
        title = "Backup Archives",
        shortLabel = "ZIP",
        extensions = setOf("zip")
    )
}

data class CloudAccessConfig(
    val allowedCategories: Set<CloudFileCategory> = CloudFileCategory.entries.toSet(),
    val restrictToSelectedFolders: Boolean = false,
    val allowedFolderIds: Set<String> = emptySet(),
    val allowedFolderNames: Map<String, String> = emptyMap(),
    val hideEmptyOrMediaFolders: Boolean = true
) {
    val activeTypeCount: Int get() = allowedCategories.size
    val allTypesSelected: Boolean get() = allowedCategories.size == CloudFileCategory.entries.size

    fun folderSummaryLabel(): String = when {
        !restrictToSelectedFolders || allowedFolderIds.isEmpty() -> "All Folders"
        allowedFolderIds.size == 1 -> {
            val id = allowedFolderIds.first()
            allowedFolderNames[id] ?: "1 Folder"
        }
        else -> "${allowedFolderIds.size} Folders"
    }

    fun typesSummaryLabel(): String = when {
        allTypesSelected -> "All Supported"
        allowedCategories.isEmpty() -> "No Types"
        else -> allowedCategories.joinToString(" · ") { it.shortLabel }
    }
}

object CloudAccessPrefs {
    private const val PREFS_NAME = "lumenscan_cloud_access_prefs_v1"

    fun load(context: Context, provider: CloudProvider): CloudAccessConfig {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(provider.name, null) ?: return CloudAccessConfig()
        return runCatching {
            val obj = JSONObject(raw)
            val catsArr = obj.optJSONArray("categories")
            val cats = if (catsArr != null) {
                val parsed = linkedSetOf<CloudFileCategory>()
                for (i in 0 until catsArr.length()) {
                    runCatching { CloudFileCategory.valueOf(catsArr.getString(i)) }.getOrNull()?.let { parsed.add(it) }
                }
                parsed
            } else {
                CloudFileCategory.entries.toSet()
            }
            val restrict = obj.optBoolean("restrictFolders", false)
            val folderIdsArr = obj.optJSONArray("folderIds")
            val folderIds = linkedSetOf<String>()
            if (folderIdsArr != null) {
                for (i in 0 until folderIdsArr.length()) {
                    val id = folderIdsArr.optString(i).trim()
                    if (id.isNotEmpty()) folderIds.add(id)
                }
            }
            val namesObj = obj.optJSONObject("folderNames")
            val folderNames = linkedMapOf<String, String>()
            if (namesObj != null) {
                val keys = namesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = namesObj.optString(k)
                    if (k.isNotBlank() && v.isNotBlank()) folderNames[k] = v
                }
            }
            val hideEmpty = obj.optBoolean("hideEmpty", true)
            CloudAccessConfig(
                allowedCategories = cats,
                restrictToSelectedFolders = restrict,
                allowedFolderIds = folderIds,
                allowedFolderNames = folderNames,
                hideEmptyOrMediaFolders = hideEmpty
            )
        }.getOrDefault(CloudAccessConfig())
    }

    fun save(context: Context, provider: CloudProvider, config: CloudAccessConfig) {
        runCatching {
            val obj = JSONObject().apply {
                put("categories", JSONArray().apply { config.allowedCategories.forEach { put(it.name) } })
                put("restrictFolders", config.restrictToSelectedFolders)
                put("folderIds", JSONArray().apply { config.allowedFolderIds.forEach { put(it) } })
                put("folderNames", JSONObject().apply {
                    config.allowedFolderNames.forEach { (k, v) -> put(k, v) }
                })
                put("hideEmpty", config.hideEmptyOrMediaFolders)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(provider.name, obj.toString())
                .apply()
        }
    }
}

object SupportedCloudFiles {
    private val EXTENSION_TO_MIME = mapOf(
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "rtf" to "application/rtf",
        "txt" to "text/plain",
        "odt" to "application/vnd.oasis.opendocument.text",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xlsm" to "application/vnd.ms-excel.sheet.macroEnabled.12",
        "csv" to "text/csv",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "zip" to "application/zip"
    )

    private val BLOCKED_MEDIA_EXTENSIONS = setOf(
        "mp4", "mkv", "mov", "avi", "wmv", "flv", "webm", "m4v", "3gp",
        "mp3", "wav", "aac", "flac", "ogg", "m4a", "wma",
        "apk", "exe", "dmg", "iso", "msi", "deb"
    )

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").trim().lowercase(Locale.US)

    fun inferSupportedMimeType(fileName: String, rawMime: String? = null): String? {
        val ext = extensionOf(fileName)
        if (ext in BLOCKED_MEDIA_EXTENSIONS) return null
        EXTENSION_TO_MIME[ext]?.let { return it }

        val mime = rawMime.orEmpty().lowercase(Locale.US)
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return null
        return when {
            mime == "application/pdf" -> mime
            mime == "application/msword" -> mime
            mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> mime
            mime == "application/vnd.ms-excel" -> mime
            mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> mime
            mime == "application/vnd.ms-excel.sheet.macroEnabled.12" ||
                mime == "application/vnd.ms-excel.sheet.macroenabled.12" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
            mime == "text/csv" || mime == "text/comma-separated-values" -> "text/csv"
            mime == "text/plain" -> "text/plain"
            mime == "application/rtf" || mime == "text/rtf" -> "application/rtf"
            mime == "application/vnd.oasis.opendocument.text" -> mime
            mime == "application/vnd.oasis.opendocument.spreadsheet" -> mime
            mime.startsWith("image/") -> mime
            mime == "application/zip" || mime == "application/x-zip-compressed" -> "application/zip"
            else -> null
        }
    }

    fun classify(fileName: String, mimeType: String): CloudFileCategory? {
        val ext = extensionOf(fileName)
        if (ext in BLOCKED_MEDIA_EXTENSIONS) return null
        for (cat in CloudFileCategory.entries) {
            if (ext in cat.extensions) return cat
        }
        val mime = mimeType.lowercase(Locale.US)
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return null
        return when {
            mime == "application/pdf" -> CloudFileCategory.PDF
            mime == "application/msword" ||
                mime.contains("wordprocessingml") ||
                mime.contains("opendocument.text") ||
                mime == "text/plain" ||
                mime.endsWith("/rtf") -> CloudFileCategory.WORD
            mime == "application/vnd.ms-excel" ||
                mime.contains("spreadsheetml") ||
                mime.contains("macroenabled") ||
                mime.contains("opendocument.spreadsheet") ||
                mime == "text/csv" ||
                mime == "text/comma-separated-values" -> CloudFileCategory.SPREADSHEET
            mime.startsWith("image/") -> CloudFileCategory.IMAGE
            mime == "application/zip" || mime == "application/x-zip-compressed" -> CloudFileCategory.BACKUP
            else -> null
        }
    }

    fun isAllowed(item: DriveFileItem, allowedCategories: Set<CloudFileCategory>): Boolean {
        val category = classify(item.name, item.mimeType) ?: return false
        return category in allowedCategories
    }

    fun resolvedMimeType(item: DriveFileItem): String =
        inferSupportedMimeType(item.name, item.mimeType) ?: item.mimeType

    fun extensionBadge(item: DriveFileItem): String {
        val ext = extensionOf(item.name).uppercase(Locale.US)
        if (ext.isNotEmpty() && ext.length <= 5) return ext
        return when (classify(item.name, item.mimeType)) {
            CloudFileCategory.PDF -> "PDF"
            CloudFileCategory.WORD -> "DOC"
            CloudFileCategory.SPREADSHEET -> "XLS"
            CloudFileCategory.IMAGE -> "IMG"
            CloudFileCategory.BACKUP -> "ZIP"
            null -> "FILE"
        }
    }
}

data class ParsedCloudDocumentPreview(
    val title: String,
    val badge: String,
    val lines: List<String>,
    val note: String? = null
)

/**
 * Pure-Kotlin reader for .docx, .xlsx, .xlsm, .csv, and .txt cloud files so users can inspect
 * Word & Excel files right inside the app or convert them into LumenScan pages.
 */
object CloudDocumentReader {
    fun readPreview(file: File, displayName: String, mimeType: String): ParsedCloudDocumentPreview {
        val ext = SupportedCloudFiles.extensionOf(displayName)
        val badge = ext.uppercase(Locale.US).ifBlank { "DOC" }
        return runCatching {
            when (ext) {
                "docx" -> {
                    val lines = extractDocxLines(file)
                    ParsedCloudDocumentPreview(
                        title = displayName,
                        badge = badge,
                        lines = lines.ifEmpty { listOf("Document contains no readable text paragraphs.") }
                    )
                }
                "xlsx", "xlsm" -> {
                    val lines = extractSpreadsheetLines(file)
                    ParsedCloudDocumentPreview(
                        title = displayName,
                        badge = badge,
                        lines = lines.ifEmpty { listOf("Workbook contains no readable cell values.") }
                    )
                }
                "csv", "txt", "rtf" -> {
                    val raw = file.readText(Charsets.UTF_8)
                    val lines = raw.lineSequence()
                        .map { it.trimEnd() }
                        .filter { it.isNotBlank() }
                        .take(300)
                        .toList()
                    ParsedCloudDocumentPreview(
                        title = displayName,
                        badge = badge,
                        lines = lines.ifEmpty { listOf("File is empty.") }
                    )
                }
                else -> {
                    ParsedCloudDocumentPreview(
                        title = displayName,
                        badge = badge,
                        lines = emptyList(),
                        note = "Legacy binary $badge format cannot be rendered directly inline. Tap 'Open in App' below to open it with Word, Excel, or WPS Office."
                    )
                }
            }
        }.getOrElse {
            ParsedCloudDocumentPreview(
                title = displayName,
                badge = badge,
                lines = emptyList(),
                note = "Use 'Open in App' below to view this $badge file with an installed office viewer."
            )
        }
    }

    fun renderLinesToA4Bitmaps(title: String, lines: List<String>, maxPages: Int = 6): List<Bitmap> {
        val safeLines = if (lines.isEmpty()) listOf(title) else lines
        val width = 1240
        val height = 1754
        val marginX = 88f
        val topY = 120f
        val bottomY = height - 96f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 24, 38)
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 42, 58)
            textSize = 25f
        }
        val lineHeight = 36f
        val maxTextWidth = width - marginX * 2f

        val wrappedLines = mutableListOf<String>()
        for (raw in safeLines) {
            var remaining = raw.trim()
            if (remaining.isEmpty()) {
                wrappedLines.add("")
                continue
            }
            while (remaining.isNotEmpty() && wrappedLines.size < 400) {
                val count = bodyPaint.breakText(remaining, true, maxTextWidth, null).coerceAtLeast(1)
                val splitAt = if (count < remaining.length) {
                    val lastSpace = remaining.lastIndexOf(' ', count)
                    if (lastSpace > 0) lastSpace else count
                } else {
                    count
                }
                wrappedLines.add(remaining.substring(0, splitAt).trimEnd())
                remaining = remaining.substring(splitAt).trimStart()
            }
        }

        val bitmaps = mutableListOf<Bitmap>()
        var idx = 0
        var page = 0
        while (idx < wrappedLines.size && page < maxPages) {
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            var y = topY
            if (page == 0) {
                canvas.drawText(title.take(48), marginX, y, titlePaint)
                y += 56f
            }
            while (idx < wrappedLines.size && y <= bottomY) {
                val line = wrappedLines[idx++]
                if (line.isNotEmpty()) {
                    canvas.drawText(line, marginX, y, bodyPaint)
                }
                y += lineHeight
            }
            bitmaps.add(bmp)
            page++
        }
        return bitmaps
    }

    private fun extractDocxLines(file: File): List<String> {
        val out = mutableListOf<String>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
                        setInput(zip, "UTF-8")
                    }
                    val para = StringBuilder()
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT && out.size < 350) {
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                when (localTag(parser.name)) {
                                    "t" -> para.append(parser.nextText())
                                    "tab" -> para.append("    ")
                                    "br" -> para.append('\n')
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                if (localTag(parser.name) == "p") {
                                    val line = para.toString().trim()
                                    if (line.isNotEmpty()) out.add(line)
                                    para.clear()
                                }
                            }
                        }
                        event = parser.next()
                    }
                    break
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    private fun extractSpreadsheetLines(file: File): List<String> {
        val sharedStrings = mutableListOf<String>()
        val sheetXmlBytes = mutableMapOf<String, ByteArray>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml" ||
                    (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
                ) {
                    sheetXmlBytes[name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        sheetXmlBytes["xl/sharedStrings.xml"]?.let { ssBytes ->
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(ssBytes.inputStream(), "UTF-8")
            }
            var inSi = false
            val sb = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localTag(parser.name)) {
                            "si" -> {
                                inSi = true
                                sb.clear()
                            }
                            "t" -> if (inSi) sb.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (localTag(parser.name) == "si" && inSi) {
                            sharedStrings.add(sb.toString())
                            inSi = false
                        }
                    }
                }
                event = parser.next()
            }
        }

        val firstSheetKey = sheetXmlBytes.keys
            .filter { it.startsWith("xl/worksheets/sheet") }
            .sorted()
            .firstOrNull() ?: return emptyList()

        val rows = mutableListOf<String>()
        val sheetBytes = sheetXmlBytes[firstSheetKey] ?: return emptyList()
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setInput(sheetBytes.inputStream(), "UTF-8")
        }
        val currentRow = mutableListOf<String>()
        var cellType = ""
        var inCell = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < 250) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localTag(parser.name)) {
                        "row" -> currentRow.clear()
                        "c" -> {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                        }
                        "v" -> if (inCell) {
                            val raw = parser.nextText().trim()
                            val value = if (cellType == "s") {
                                val idx = raw.toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                            } else {
                                raw
                            }
                            if (value.isNotBlank()) currentRow.add(value)
                        }
                        "t" -> if (inCell && cellType == "inlineStr") {
                            val value = parser.nextText().trim()
                            if (value.isNotBlank()) currentRow.add(value)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localTag(parser.name)) {
                        "c" -> inCell = false
                        "row" -> if (currentRow.isNotEmpty()) {
                            rows.add(currentRow.joinToString("  |  "))
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun localTag(rawName: String?): String =
        rawName?.substringAfter(':').orEmpty()
}
