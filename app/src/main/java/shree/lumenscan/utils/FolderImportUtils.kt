package shree.lumenscan.utils

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.ContextCompat
import shree.lumenscan.model.DetectedScanFolder
import shree.lumenscan.model.ExternalImportFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

// Native Android Storage Access Framework (SAF) + smart public scanner-folder discovery utility.
// Zero extra dependencies: uses built-in DocumentsContract, Environment, and PdfRenderer.
object FolderImportUtils {

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif")
    private val thumbnailSemaphore = java.util.concurrent.Semaphore(2)

    // Strict ignore list to guarantee Camera photos, Screenshots, messaging media, and system junk never appear
    private val IGNORED_FOLDER_NAMES = setOf(
        "camera",
        "screenshots",
        "screenshot",
        "screenrecorder",
        "screenrecords",
        "screen_recordings",
        "restored",
        "whatsapp",
        "whatsapp images",
        "whatsapp documents",
        "whatsapp animated gifs",
        "telegram",
        "telegram images",
        "instagram",
        "facebook",
        "messenger",
        "snapchat",
        "twitter",
        "reddit",
        "movies",
        "music",
        "ringtones",
        "notifications",
        "alarms",
        "podcasts",
        "audiobooks",
        "android",
        "lumenscan",
        "thumbnails",
        "cache",
        "temp",
        "tmp",
        "miui",
        "coloros",
        "oneplus",
        "samsung",
        "recorded",
        "recordings",
        "voice recorder",
        "call",
        "stickers"
    )

    // Generic document/scan keywords matched against public folder names
    private val DOCUMENT_FOLDER_KEYWORDS = listOf(
        "scan",
        "doc",
        "pdf",
        "lens",
        "office",
        "cert",
        "paper",
        "receipt",
        "note",
        "form",
        "card",
        "sheet",
        "book",
        "archive",
        "export",
        "print",
        "fax",
        "sign",
        "id"
    )

    // Checks whether optional All-Files access is granted (used only for Auto-Detect Folders)
    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    // Builds the Android system intent to toggle optional All-Files access for LumenScan
    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    // Builds a stable duplicate-detection key for an external file (filename + size + lastModified)
    fun buildSourceKey(name: String, sizeBytes: Long, lastModified: Long): String {
        val cleanName = name.trim().lowercase(Locale.US)
        return "$cleanName|$sizeBytes|$lastModified"
    }

    // Converts a raw filename like "Caste_Certificate_2026.pdf" into a clean document title
    fun cleanTitleFromFilename(rawName: String, fallback: String = "Imported Document"): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return fallback
        val withoutExt = trimmed.substringBeforeLast('.', trimmed)
        val spaced = withoutExt
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return spaced.ifEmpty { fallback }
    }

    // Extracts human-readable folder name from an Android SAF tree URI
    fun resolveTreeDisplayName(context: Context, treeUri: Uri): String {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (treeDocId != null) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val queried = runCatching {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0)?.trim() else null
                }
            }.getOrNull()
            if (!queried.isNullOrEmpty()) return queried

            // Fallback: parse "primary:DCIM/Scans" -> "Scans"
            val tail = treeDocId.substringAfter(':', treeDocId)
                .trimEnd('/')
                .substringAfterLast('/')
                .trim()
            if (tail.isNotEmpty()) return tail
        }
        return treeUri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty().ifEmpty { "Linked Folder" }
    }

    private const val SHARE_INBOX_DIR = "share_inbox"
    private const val SHARE_INBOX_MAX_AGE_MS = 6L * 60L * 60L * 1000L
    private const val MAX_SHARE_COPY_BYTES = 200L * 1024L * 1024L

    // Extracts display name, MIME type, size, and last-modified from content:// or file:// URIs
    fun resolveUriImportFile(
        context: Context,
        uri: Uri,
        mimeHint: String? = null
    ): ExternalImportFile {
        var displayName = ""
        var sizeBytes = 0L
        var lastModified = System.currentTimeMillis()
        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val localFile = File(uri.path!!)
            displayName = localFile.name
            if (localFile.exists() && localFile.isFile) {
                sizeBytes = localFile.length()
                if (localFile.lastModified() > 0L) lastModified = localFile.lastModified()
            }
        } else {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        // Resolve fallback name BEFORE guessing MIME so file:///.../doc.pdf is never misclassified as JPEG
        if (displayName.isEmpty()) {
            val seg = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
            if (seg.isNotEmpty()) displayName = seg
        }
        val rawMime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val mime = resolveBestMime(
            headerMime = null,
            providerMime = rawMime,
            displayName = displayName,
            mimeHint = mimeHint
        )
        if (displayName.isEmpty() || !displayName.contains('.')) {
            val ext = extensionForMime(mime)
            val base = displayName.ifEmpty { "Shared_Document" }
            displayName = "$base.$ext"
        }
        return ExternalImportFile(
            sourceKey = buildSourceKey(displayName, sizeBytes, lastModified / 1000L),
            displayName = displayName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            lastModified = lastModified,
            contentUriString = uri.toString()
        )
    }

    // Immediately copies an incoming Open-With / Share-In URI into app cache while the temporary grant is alive.
    // Sniffs file header magic bytes so mis-typed WhatsApp/file-manager PDFs and images always open properly.
    fun stageIncomingUri(
        context: Context,
        uri: Uri,
        mimeHint: String? = null
    ): ExternalImportFile? {
        val inboxDir = File(context.cacheDir, SHARE_INBOX_DIR)
        runCatching {
            if (!inboxDir.exists()) inboxDir.mkdirs()
            val cutoff = System.currentTimeMillis() - SHARE_INBOX_MAX_AGE_MS
            inboxDir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff) f.delete()
            }
        }
        if (!inboxDir.exists()) return null

        var displayName = ""
        var sizeBytes = 0L
        var lastModified = System.currentTimeMillis()
        val isFileScheme = uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()
        if (isFileScheme) {
            val localFile = File(uri.path!!)
            if (!localFile.exists() || !localFile.isFile) return null
            displayName = localFile.name
            sizeBytes = localFile.length()
            if (localFile.lastModified() > 0L) lastModified = localFile.lastModified()
        } else {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        if (displayName.isEmpty()) {
            val seg = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
            if (seg.isNotEmpty()) displayName = seg
        }

        val tempFile = File(inboxDir, "share_${UUID.randomUUID()}.part")
        var copiedBytes = 0L
        val copiedOk = runCatching {
            val inputStream = if (isFileScheme) {
                FileInputStream(File(uri.path!!))
            } else {
                context.contentResolver.openInputStream(uri)
            } ?: return@runCatching false
            inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        copiedBytes += read
                        if (copiedBytes > MAX_SHARE_COPY_BYTES) return@runCatching false
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            }
            copiedBytes > 0L
        }.getOrDefault(false)

        if (!copiedOk || !tempFile.exists() || tempFile.length() <= 0L) {
            tempFile.delete()
            return null
        }

        val headerMime = sniffMimeFromFile(tempFile)
        val providerMime = if (isFileScheme) "" else runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val finalMime = resolveBestMime(
            headerMime = headerMime,
            providerMime = providerMime,
            displayName = displayName,
            mimeHint = mimeHint
        )
        val ext = extensionForMime(finalMime)
        val finalFile = File(inboxDir, "share_${UUID.randomUUID()}.$ext")
        val stagedFile = if (tempFile.renameTo(finalFile)) finalFile else tempFile

        val safeName = displayName
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
        val finalDisplayName = when {
            safeName.isEmpty() -> "Shared_Document.$ext"
            safeName.contains('.') -> safeName
            else -> "$safeName.$ext"
        }
        val finalSize = stagedFile.length().coerceAtLeast(sizeBytes)
        return ExternalImportFile(
            sourceKey = buildSourceKey(finalDisplayName, finalSize, lastModified / 1000L),
            displayName = finalDisplayName,
            mimeType = finalMime,
            sizeBytes = finalSize,
            lastModified = lastModified,
            filePath = stagedFile.absolutePath,
            contentUriString = null
        )
    }

    // Checks the first 5 bytes of a content:// or file:// URI for the "%PDF-" magic header
    fun hasPdfMagicHeader(context: Context, uri: Uri): Boolean {
        return runCatching {
            val stream = if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                FileInputStream(File(uri.path!!))
            } else {
                context.contentResolver.openInputStream(uri)
            } ?: return@runCatching false
            stream.use { input ->
                val header = ByteArray(5)
                var offset = 0
                while (offset < header.size) {
                    val read = input.read(header, offset, header.size - offset)
                    if (read <= 0) break
                    offset += read
                }
                offset == 5 &&
                    header[0] == 0x25.toByte() && // '%'
                    header[1] == 0x50.toByte() && // 'P'
                    header[2] == 0x44.toByte() && // 'D'
                    header[3] == 0x46.toByte() && // 'F'
                    header[4] == 0x2D.toByte()    // '-'
            }
        }.getOrDefault(false)
    }

    private fun sniffMimeFromFile(file: File): String? {
        return runCatching {
            val header = ByteArray(16)
            val count = FileInputStream(file).use { input ->
                var offset = 0
                while (offset < header.size) {
                    val read = input.read(header, offset, header.size - offset)
                    if (read <= 0) break
                    offset += read
                }
                offset
            }
            if (count >= 5 &&
                header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x44.toByte() && header[3] == 0x46.toByte() &&
                header[4] == 0x2D.toByte()
            ) {
                return@runCatching "application/pdf"
            }
            if (count >= 3 &&
                header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
            ) {
                return@runCatching "image/jpeg"
            }
            if (count >= 8 &&
                header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() &&
                header[4] == 0x0D.toByte() && header[5] == 0x0A.toByte() &&
                header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte()
            ) {
                return@runCatching "image/png"
            }
            if (count >= 12 &&
                header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
                header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
            ) {
                return@runCatching "image/webp"
            }
            if (count >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) {
                return@runCatching "image/bmp"
            }
            if (count >= 12 &&
                header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
                if (brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1")) {
                    return@runCatching "image/heic"
                }
            }
            null
        }.getOrNull()
    }

    private fun isConcreteSupportedMime(mime: String?): Boolean {
        val clean = mime?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean.isEmpty() || clean == "*/*" || clean == "application/octet-stream" || clean.endsWith("/*")) {
            return false
        }
        return clean == "application/pdf" || clean == "application/x-pdf" || clean.startsWith("image/")
    }

    private fun resolveBestMime(
        headerMime: String?,
        providerMime: String?,
        displayName: String,
        mimeHint: String?
    ): String {
        if (!headerMime.isNullOrBlank()) return headerMime
        if (isConcreteSupportedMime(providerMime)) {
            val clean = providerMime!!.trim().lowercase(Locale.US)
            return if (clean == "application/x-pdf") "application/pdf" else clean
        }
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext == "pdf" || ext in IMAGE_EXTENSIONS) {
            return guessMimeFromName(displayName)
        }
        if (isConcreteSupportedMime(mimeHint)) {
            val clean = mimeHint!!.trim().lowercase(Locale.US)
            return if (clean == "application/x-pdf") "application/pdf" else clean
        }
        return "image/jpeg"
    }

    private fun extensionForMime(mime: String): String {
        return when (mime.lowercase(Locale.US)) {
            "application/pdf", "application/x-pdf" -> "pdf"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/bmp" -> "bmp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> "jpg"
        }
    }

    // Recursively lists all PDF & image files inside a user-linked SAF folder tree (up to maxDepth)
    fun listFilesInTreeUri(
        context: Context,
        treeUri: Uri,
        maxDepth: Int = 3,
        maxFiles: Int = 500
    ): List<ExternalImportFile> {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()
        val results = mutableListOf<ExternalImportFile>()

        fun walk(parentDocId: String, subfolderLabel: String, depth: Int) {
            if (depth > maxDepth || results.size >= maxFiles) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && results.size < maxFiles) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        if (name.isEmpty() || name.startsWith(".")) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val nextLabel = if (subfolderLabel.isEmpty()) name else "$subfolderLabel/$name"
                            walk(docId, nextLabel, depth + 1)
                        } else if (isSupportedDocumentFile(name, mime)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            results.add(
                                ExternalImportFile(
                                    sourceKey = buildSourceKey(name, size, mod),
                                    displayName = name,
                                    mimeType = mime.ifEmpty { guessMimeFromName(name) },
                                    sizeBytes = size,
                                    lastModified = mod,
                                    subfolderLabel = subfolderLabel,
                                    contentUriString = docUri.toString()
                                )
                            )
                        }
                    }
                }
            }
        }

        walk(rootDocId, "", 0)
        return results.sortedByDescending { it.lastModified }
    }

    // Smartly auto-detects public scanner & PDF folders while strictly skipping Camera, Screenshots, and chat media.
    // Scans DCIM (excluding Camera/Screenshots), Documents, Download, Pictures, and internal storage root.
    fun detectScannerFolders(hiddenPaths: Set<String>): List<DetectedScanFolder> {
        val extRoot = Environment.getExternalStorageDirectory() ?: return emptyList()
        if (!extRoot.exists() || !extRoot.canRead()) return emptyList()

        val found = LinkedHashMap<String, DetectedScanFolder>()
        val rootPath = extRoot.absolutePath.trimEnd('/')

        fun isIgnoredFolder(dir: File): Boolean {
            val lower = dir.name.lowercase(Locale.US).trim()
            if (lower.isEmpty() || lower.startsWith(".")) return true
            if (lower in IGNORED_FOLDER_NAMES) return true
            if (lower.contains("whatsapp") || lower.contains("screenshot") || lower.contains("thumbnail")) return true
            return false
        }

        fun matchesDocumentKeyword(name: String): Boolean {
            val lower = name.lowercase(Locale.US)
            return DOCUMENT_FOLDER_KEYWORDS.any { kw -> lower.contains(kw) }
        }

        fun countDirectAndSubFiles(dir: File): Triple<Int, Int, Long> {
            var pdfs = 0
            var imgs = 0
            var latest = 0L
            fun inspect(d: File, depth: Int) {
                val children = d.listFiles() ?: return
                for (child in children) {
                    if (child.name.startsWith(".")) continue
                    if (child.isFile) {
                        val ext = child.extension.lowercase(Locale.US)
                        if (ext == "pdf") {
                            pdfs++
                            if (child.lastModified() > latest) latest = child.lastModified()
                        } else if (ext in IMAGE_EXTENSIONS) {
                            imgs++
                            if (child.lastModified() > latest) latest = child.lastModified()
                        }
                    } else if (child.isDirectory && depth < 1 && !isIgnoredFolder(child)) {
                        inspect(child, depth + 1)
                    }
                }
            }
            inspect(dir, 0)
            return Triple(pdfs, imgs, latest)
        }

        fun considerCandidate(dir: File, allowPdfOnlyMatch: Boolean, allowAnyNonIgnoredSubfolder: Boolean = false) {
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return
            if (isIgnoredFolder(dir)) return
            val abs = dir.absolutePath
            if (abs in hiddenPaths || found.containsKey(abs)) return

            val keywordMatch = matchesDocumentKeyword(dir.name)
            val (pdfs, imgs, latest) = countDirectAndSubFiles(dir)
            if (pdfs == 0 && imgs == 0) return

            val accepted = when {
                keywordMatch -> true
                allowPdfOnlyMatch && pdfs > 0 -> true
                allowAnyNonIgnoredSubfolder && pdfs > 0 -> true
                else -> false
            }
            if (!accepted) return

            val rel = abs.removePrefix(rootPath).trimStart('/')
            val parentRel = rel.substringBeforeLast('/', "")
            found[abs] = DetectedScanFolder(
                absolutePath = abs,
                displayName = dir.name,
                relativeLocation = if (parentRel.isEmpty()) "Internal Storage" else parentRel,
                pdfCount = pdfs,
                imageCount = imgs,
                latestModified = latest
            )
        }

        // 1. Scan DCIM subfolders (strictly skipping Camera, Screenshots, ScreenRecorder, etc.)
        val dcimDir = File(extRoot, Environment.DIRECTORY_DCIM)
        dcimDir.listFiles()?.forEach { sub ->
            if (sub.isDirectory) {
                considerCandidate(sub, allowPdfOnlyMatch = true, allowAnyNonIgnoredSubfolder = false)
            }
        }

        // 2. Scan Documents root (PDFs) and all its subfolders
        val docsDir = File(extRoot, Environment.DIRECTORY_DOCUMENTS)
        if (docsDir.exists() && docsDir.isDirectory) {
            // Check direct PDFs inside Documents/ itself
            val directPdfs = docsDir.listFiles()?.count { it.isFile && it.extension.equals("pdf", true) } ?: 0
            if (directPdfs > 0 && docsDir.absolutePath !in hiddenPaths) {
                val directImgs = docsDir.listFiles()?.count {
                    it.isFile && it.extension.lowercase(Locale.US) in IMAGE_EXTENSIONS
                } ?: 0
                val latest = docsDir.listFiles()?.maxOfOrNull { if (it.isFile) it.lastModified() else 0L } ?: 0L
                found[docsDir.absolutePath] = DetectedScanFolder(
                    absolutePath = docsDir.absolutePath,
                    displayName = "Documents",
                    relativeLocation = "Internal Storage",
                    pdfCount = directPdfs,
                    imageCount = directImgs,
                    latestModified = latest
                )
            }
            docsDir.listFiles()?.forEach { sub ->
                if (sub.isDirectory) considerCandidate(sub, allowPdfOnlyMatch = true)
            }
        }

        // 3. Scan Download root (PDFs) and its subfolders
        val downloadDir = File(extRoot, Environment.DIRECTORY_DOWNLOADS)
        if (downloadDir.exists() && downloadDir.isDirectory) {
            val directPdfs = downloadDir.listFiles()?.count { it.isFile && it.extension.equals("pdf", true) } ?: 0
            if (directPdfs > 0 && downloadDir.absolutePath !in hiddenPaths) {
                val latest = downloadDir.listFiles()?.maxOfOrNull {
                    if (it.isFile && it.extension.equals("pdf", true)) it.lastModified() else 0L
                } ?: 0L
                found[downloadDir.absolutePath] = DetectedScanFolder(
                    absolutePath = downloadDir.absolutePath,
                    displayName = "Downloads (PDFs)",
                    relativeLocation = "Internal Storage",
                    pdfCount = directPdfs,
                    imageCount = 0,
                    latestModified = latest
                )
            }
            downloadDir.listFiles()?.forEach { sub ->
                if (sub.isDirectory) considerCandidate(sub, allowPdfOnlyMatch = true)
            }
        }

        // 4. Scan Pictures subfolders matching scan/doc/pdf keywords (skipping Screenshots/WhatsApp/LumenScan)
        val picturesDir = File(extRoot, Environment.DIRECTORY_PICTURES)
        picturesDir.listFiles()?.forEach { sub ->
            if (sub.isDirectory) considerCandidate(sub, allowPdfOnlyMatch = true)
        }

        // 5. Scan top-level Internal Storage folders matching scan/doc/pdf keywords
        val standardRoots = setOf(
            Environment.DIRECTORY_DCIM.lowercase(Locale.US),
            Environment.DIRECTORY_DOCUMENTS.lowercase(Locale.US),
            Environment.DIRECTORY_DOWNLOADS.lowercase(Locale.US),
            Environment.DIRECTORY_PICTURES.lowercase(Locale.US)
        )
        extRoot.listFiles()?.forEach { topDir ->
            if (topDir.isDirectory && topDir.name.lowercase(Locale.US) !in standardRoots) {
                considerCandidate(topDir, allowPdfOnlyMatch = false)
            }
        }

        return found.values.sortedWith(
            compareByDescending<DetectedScanFolder> { it.pdfCount > 0 }
                .thenByDescending { it.latestModified }
        )
    }

    // Lists all PDF & image files inside an auto-detected local folder (and 1 level of subfolders)
    fun listFilesInDirectory(
        dirPath: String,
        pdfOnlyAtRoot: Boolean = false,
        maxDepth: Int = 2,
        maxFiles: Int = 500
    ): List<ExternalImportFile> {
        val rootDir = File(dirPath)
        if (!rootDir.exists() || !rootDir.isDirectory || !rootDir.canRead()) return emptyList()
        val results = mutableListOf<ExternalImportFile>()

        fun walk(dir: File, subfolderLabel: String, depth: Int) {
            if (depth > maxDepth || results.size >= maxFiles) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (results.size >= maxFiles) break
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    val lower = name.lowercase(Locale.US)
                    if (lower !in IGNORED_FOLDER_NAMES && !lower.contains("thumbnail")) {
                        val nextLabel = if (subfolderLabel.isEmpty()) name else "$subfolderLabel/$name"
                        walk(child, nextLabel, depth + 1)
                    }
                } else if (child.isFile) {
                    val ext = child.extension.lowercase(Locale.US)
                    val isPdf = ext == "pdf"
                    val isImg = ext in IMAGE_EXTENSIONS
                    if (isPdf || (isImg && !(pdfOnlyAtRoot && depth == 0))) {
                        val size = child.length()
                        val mod = child.lastModified()
                        results.add(
                            ExternalImportFile(
                                sourceKey = buildSourceKey(name, size, mod),
                                displayName = name,
                                mimeType = guessMimeFromName(name),
                                sizeBytes = size,
                                lastModified = mod,
                                subfolderLabel = subfolderLabel,
                                filePath = child.absolutePath
                            )
                        )
                    }
                }
            }
        }

        walk(rootDir, "", 0)
        return results.sortedByDescending { it.lastModified }
    }

    // Decodes an ExternalImportFile (SAF content URI or local file path) into crisp HD bitmaps
    fun decodeExternalItemToBitmaps(
        context: Context,
        item: ExternalImportFile,
        maxPdfPages: Int = 24,
        maxDim: Int = 2600
    ): List<Bitmap> {
        val uriStr = item.contentUriString
        if (!uriStr.isNullOrEmpty()) {
            val uri = Uri.parse(uriStr)
            return if (item.isPdf) {
                PdfUtils.renderPdfUriToBitmaps(context, uri, maxPdfPages)
            } else {
                listOfNotNull(PdfUtils.decodeUriWithExif(context, uri, maxDim))
            }
        }
        val path = item.filePath
        if (!path.isNullOrEmpty()) {
            val file = File(path)
            if (!file.exists()) return emptyList()
            return if (item.isPdf) {
                PdfUtils.renderPdfFileToBitmaps(file, maxPdfPages)
            } else {
                val fileUri = Uri.fromFile(file)
                listOfNotNull(PdfUtils.decodeUriWithExif(context, fileUri, maxDim))
            }
        }
        return emptyList()
    }

    // Loads a lightweight thumbnail preview for an ExternalImportFile (supports both images and PDFs)
    fun loadExternalItemThumbnail(
        context: Context,
        item: ExternalImportFile,
        targetPx: Int = 160
    ): Bitmap? {
        thumbnailSemaphore.acquire()
        return try {
            runCatching {
                if (item.isPdf) {
                    val pfd: ParcelFileDescriptor? = when {
                        !item.contentUriString.isNullOrEmpty() ->
                            context.contentResolver.openFileDescriptor(Uri.parse(item.contentUriString), "r")
                        !item.filePath.isNullOrEmpty() ->
                            ParcelFileDescriptor.open(File(item.filePath), ParcelFileDescriptor.MODE_READ_ONLY)
                        else -> null
                    }
                    pfd?.use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            if (renderer.pageCount <= 0) return@runCatching null
                            renderer.openPage(0).use { page ->
                                val scale = (targetPx.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1))
                                    .coerceIn(0.15f, 1.5f)
                                val w = (page.width * scale).toInt().coerceAtLeast(48)
                                val h = (page.height * scale).toInt().coerceAtLeast(48)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                try {
                                    val canvas = Canvas(bmp)
                                    canvas.drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bmp
                                } catch (t: Throwable) {
                                    bmp.recycle()
                                    throw t
                                }
                            }
                        }
                    }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                when {
                    !item.contentUriString.isNullOrEmpty() ->
                        context.contentResolver.openInputStream(Uri.parse(item.contentUriString))?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                    !item.filePath.isNullOrEmpty() ->
                        BitmapFactory.decodeFile(item.filePath, bounds)
                }
                val longest = maxOf(bounds.outWidth, bounds.outHeight)
                if (longest <= 0) return@runCatching null
                var sample = 1
                while (longest / (sample * 2) >= targetPx) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                when {
                    !item.contentUriString.isNullOrEmpty() ->
                        context.contentResolver.openInputStream(Uri.parse(item.contentUriString))?.use {
                            BitmapFactory.decodeStream(it, null, opts)
                        }
                    !item.filePath.isNullOrEmpty() ->
                        BitmapFactory.decodeFile(item.filePath, opts)
                    else -> null
                }
            }
        }.getOrNull()
        } finally {
            thumbnailSemaphore.release()
        }
    }

    private fun isSupportedDocumentFile(name: String, mime: String): Boolean {
        if (mime.equals("application/pdf", ignoreCase = true)) return true
        if (mime.startsWith("image/", ignoreCase = true) && !mime.contains("gif", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext == "pdf" || ext in IMAGE_EXTENSIONS
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            else -> "image/jpeg"
        }
    }
}
