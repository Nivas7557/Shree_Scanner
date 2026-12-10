package com.lumenscan.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.BackupCompressionMode
import com.lumenscan.app.model.BackupDatePreset
import com.lumenscan.app.model.BackupOptions
import com.lumenscan.app.model.BackupScope
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.GlossThemeStyle
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.model.SegmentCurveMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupResult(
    val documentCount: Int,
    val imageCount: Int,
    val restoredSettings: AppSettings? = null
)

// Local JSON + file storage for scanned documents, auto-saved drafts, and reusable E-Signature
object ScanStorage {

    private fun scansRoot(context: Context): File =
        File(context.filesDir, "scans").apply { mkdirs() }

    private fun indexFile(context: Context): File =
        File(scansRoot(context), "library.json")

    private fun draftFile(context: Context): File =
        File(scansRoot(context), "active_draft.json")

    private fun signatureFile(context: Context): File =
        File(scansRoot(context), "saved_signature.png")

    // Saves a JPEG bitmap under internal app storage and returns its absolute file path
    fun saveBitmapFile(context: Context, prefix: String, bitmap: Bitmap, quality: Int = 92): String {
        val dir = File(scansRoot(context), "images").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}_${(1000..9999).random()}.jpg")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
        return file.absolutePath
    }

    // Decodes a file path downsampled safely to maxDim in ARGB_8888 format
    fun decodeSampledBitmap(path: String, maxDim: Int = 2000): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    // EXIF-aware sampled file decoder so imported cloud/gallery photos never OOM or appear sideways
    fun decodeSampledBitmapWithExif(path: String, maxDim: Int = 2400): Bitmap? {
        val decoded = decodeSampledBitmap(path, maxDim) ?: return null
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return decoded
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    // Safely purges unreferenced temp image JPEGs (older than 10 min) not used by Library or active draft
    fun cleanupOrphanedImages(context: Context): Int {
        val imgDir = File(scansRoot(context), "images")
        if (!imgDir.exists() || !imgDir.isDirectory) return 0
        val referenced = HashSet<String>()
        loadLibrary(context).forEach { doc ->
            doc.pages.forEach { p ->
                referenced.add(File(p.sourcePath).name)
                referenced.add(File(p.processedPath).name)
            }
        }
        loadDraft(context)?.pages?.forEach { p ->
            referenced.add(File(p.sourcePath).name)
            referenced.add(File(p.processedPath).name)
        }
        val safeCutoffMs = System.currentTimeMillis() - 10L * 60L * 1000L
        var deleted = 0
        imgDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < safeCutoffMs && file.name !in referenced) {
                if (file.delete()) deleted++
            }
        }
        return deleted
    }

    fun loadLibrary(context: Context): List<SavedDocument> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i -> parseDocument(arr.getJSONObject(i)) }
                .sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDocument(context: Context, doc: SavedDocument): List<SavedDocument> {
        val existing = loadLibrary(context).filterNot { it.id == doc.id }
        val updated = listOf(doc) + existing
        writeLibrary(context, updated)
        return updated
    }

    fun saveAllDocuments(context: Context, docs: List<SavedDocument>): List<SavedDocument> {
        val sorted = docs.sortedByDescending { it.updatedAt }
        writeLibrary(context, sorted)
        return sorted
    }

    // Moves selected scans to Expiry Bin (Trash) without deleting image files so Restore is instant
    fun moveDocumentsToTrash(context: Context, docIds: Collection<String>): List<SavedDocument> {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibrary(context)
        val now = System.currentTimeMillis()
        val updated = loadLibrary(context).map { doc ->
            if (doc.id in idSet && doc.deletedAt == null) doc.copy(deletedAt = now) else doc
        }
        writeLibrary(context, updated)
        return updated
    }

    // Restores trashed scans back to Library; if a restored Short-Term doc already expired, gives 7 fresh days
    fun restoreDocumentsFromTrash(context: Context, docIds: Collection<String>): List<SavedDocument> {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibrary(context)
        val now = System.currentTimeMillis()
        val updated = loadLibrary(context).map { doc ->
            if (doc.id in idSet && doc.deletedAt != null) {
                val safeExpiry = if (doc.expiresAt != null && doc.expiresAt <= now) {
                    now + 7L * 86_400_000L
                } else {
                    doc.expiresAt
                }
                doc.copy(deletedAt = null, expiresAt = safeExpiry)
            } else {
                doc
            }
        }
        writeLibrary(context, updated)
        return updated
    }

    // Permanently deletes documents and their image files from disk
    fun permanentlyDeleteDocuments(context: Context, docIds: Collection<String>): List<SavedDocument> {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibrary(context)
        val current = loadLibrary(context)
        current.filter { it.id in idSet }.forEach { removed ->
            removed.pages.forEach { page ->
                File(page.sourcePath).delete()
                File(page.processedPath).delete()
            }
        }
        val remaining = current.filterNot { it.id in idSet }
        writeLibrary(context, remaining)
        return remaining
    }

    fun deleteDocument(context: Context, docId: String): List<SavedDocument> =
        permanentlyDeleteDocuments(context, listOf(docId))

    // Runs automatic lifecycle rules:
    // 1. Expired Short-Term docs (non-important) move safely to Expiry Bin (Trash)
    // 2. Trashed docs exceeding binValidityDays (> 0) are permanently purged from disk
    fun runRetentionMaintenance(
        context: Context,
        binValidityDays: Int
    ): Pair<List<SavedDocument>, Pair<Int, Int>> {
        val now = System.currentTimeMillis()
        val current = loadLibrary(context)
        var movedToBin = 0
        val toPurge = mutableListOf<SavedDocument>()
        val kept = mutableListOf<SavedDocument>()
        val binLimitMs = if (binValidityDays > 0) binValidityDays.toLong() * 86_400_000L else Long.MAX_VALUE

        for (doc in current) {
            when {
                doc.deletedAt != null -> {
                    if (binValidityDays > 0 && (now - doc.deletedAt) >= binLimitMs) {
                        toPurge.add(doc)
                    } else {
                        kept.add(doc)
                    }
                }
                !doc.isImportant && doc.expiresAt != null && doc.expiresAt <= now -> {
                    movedToBin++
                    kept.add(doc.copy(deletedAt = now))
                }
                else -> kept.add(doc)
            }
        }

        if (movedToBin > 0 || toPurge.isNotEmpty()) {
            toPurge.forEach { removed ->
                removed.pages.forEach { page ->
                    File(page.sourcePath).delete()
                    File(page.processedPath).delete()
                }
            }
            writeLibrary(context, kept)
        }
        return kept to (movedToBin to toPurge.size)
    }

    // Re-compresses processed page JPEGs in place for 1-tap Storage Saver without losing readability
    fun recompressDocumentStorage(doc: SavedDocument, jpegQuality: Int = 66): Long {
        var bytesSaved = 0L
        for (page in doc.pages) {
            val file = File(page.processedPath)
            if (!file.exists()) continue
            val before = file.length()
            if (before < 180_000L) continue
            val bmp = decodeSampledBitmap(file.absolutePath, 1650) ?: continue
            val tmp = File(file.parentFile, "${file.name}.tmp")
            val ok = runCatching {
                FileOutputStream(tmp).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(52, 85), fos)
                }
                true
            }.getOrDefault(false)
            bmp.recycle()
            if (ok && tmp.exists() && tmp.length() in 10_000L until before) {
                bytesSaved += (before - tmp.length())
                tmp.renameTo(file)
            } else {
                tmp.delete()
            }
        }
        return bytesSaved
    }

    // Persists the current in-progress working scan so unsaved pages survive background process death
    fun saveDraft(context: Context, doc: SavedDocument?) {
        val file = draftFile(context)
        if (doc == null || doc.pages.isEmpty()) {
            if (file.exists()) file.delete()
            return
        }
        runCatching { file.writeText(serializeDocument(doc).toString()) }
    }

    // Restores an in-progress working scan draft if all referenced page files still exist
    fun loadDraft(context: Context): SavedDocument? {
        val file = draftFile(context)
        if (!file.exists()) return null
        return runCatching {
            val doc = parseDocument(JSONObject(file.readText()))
            val validPages = doc.pages.filter {
                File(it.sourcePath).exists() && File(it.processedPath).exists()
            }
            if (validPages.isEmpty()) null else doc.copy(pages = validPages)
        }.getOrNull()
    }

    // Saves the user's transparent E-Signature PNG for instant reuse on future documents
    fun saveSignatureBitmap(context: Context, bitmap: Bitmap) {
        FileOutputStream(signatureFile(context)).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }

    fun loadSignatureBitmap(context: Context): Bitmap? {
        val f = signatureFile(context)
        return if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    fun calculateStorageBytes(context: Context): Long {
        fun dirSize(f: File): Long = when {
            !f.exists() -> 0L
            f.isDirectory -> f.listFiles()?.sumOf { dirSize(it) } ?: 0L
            else -> f.length()
        }
        return dirSize(scansRoot(context)) + dirSize(context.cacheDir)
    }

    fun clearExportCache(context: Context): Long {
        val exports = File(context.cacheDir, "exports")
        fun dirBytes(f: File): Long = when {
            !f.exists() -> 0L
            f.isDirectory -> f.listFiles()?.sumOf { dirBytes(it) } ?: 0L
            else -> f.length()
        }
        val freed = if (exports.exists()) {
            val bytes = dirBytes(exports)
            exports.deleteRecursively()
            bytes
        } else 0L
        return freed
    }

    /** Automatically removes temporary exported PDFs/JPGs/ZIPs/DOCX older than maxAgeMs so phone storage stays lean. */
    fun cleanupStaleExports(
        context: Context,
        maxAgeMs: Long = 24L * 60L * 60L * 1000L
    ): Int {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var removed = 0
        fun pruneDir(dir: File) {
            if (!dir.exists() || !dir.isDirectory) return
            dir.listFiles()?.forEach { f ->
                if (f.isDirectory) {
                    pruneDir(f)
                } else if (f.lastModified() < cutoff) {
                    if (runCatching { f.delete() }.getOrDefault(false)) removed++
                }
            }
        }
        pruneDir(File(context.cacheDir, "exports"))
        // Also prune leftover temporary cloud preview / restore files in cacheDir root
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.isFile &&
                (f.name.startsWith("gdrive_") || f.name.startsWith("mega_") || f.name.startsWith("import_temp_")) &&
                f.lastModified() < cutoff
            ) {
                if (runCatching { f.delete() }.getOrDefault(false)) removed++
            }
        }
        return removed
    }

    // Filters library documents based on selective BackupOptions (All / Important / Custom Groups + Date Range + Expiry Bin)
    fun filterDocsForBackup(
        allDocs: List<SavedDocument>,
        options: BackupOptions,
        nowMillis: Long = System.currentTimeMillis()
    ): List<SavedDocument> {
        val dayMs = 86_400_000L
        return allDocs.filter { doc ->
            if (doc.isTrashed && !options.includeExpiryBin) return@filter false
            val matchesScope = when (options.scope) {
                BackupScope.ALL -> true
                BackupScope.IMPORTANT_ONLY -> doc.isImportant
                BackupScope.CUSTOM_GROUPS -> {
                    if (options.selectedGroups.isEmpty()) {
                        true
                    } else {
                        options.selectedGroups.any { grp ->
                            when {
                                grp == DocumentFolders.IMPORTANT -> doc.isImportant
                                grp == DocumentFolders.SHORT_TERM -> doc.isShortTerm
                                else -> doc.folder.equals(grp, ignoreCase = true)
                            }
                        }
                    }
                }
            }
            if (!matchesScope) return@filter false

            when (options.datePreset) {
                BackupDatePreset.ALL_TIME -> true
                BackupDatePreset.LAST_7_DAYS -> doc.updatedAt >= nowMillis - 7L * dayMs
                BackupDatePreset.LAST_30_DAYS -> doc.updatedAt >= nowMillis - 30L * dayMs
                BackupDatePreset.LAST_3_MONTHS -> doc.updatedAt >= nowMillis - 90L * dayMs
                BackupDatePreset.CUSTOM_RANGE -> {
                    val startOk = options.customStartMillis?.let { doc.updatedAt >= it } ?: true
                    val endOk = options.customEndMillis?.let { doc.updatedAt <= it + dayMs - 1L } ?: true
                    startOk && endOk
                }
            }
        }
    }

    // Fast live size estimator for the Selective Backup Builder popup
    fun estimateBackupBytes(
        filteredDocs: List<SavedDocument>,
        options: BackupOptions
    ): Long {
        val seen = HashSet<String>()
        var total = 4_096L // library.json + settings overhead
        for (doc in filteredDocs) {
            for (p in doc.pages) {
                if (options.compressionMode == BackupCompressionMode.SMART_COMPACT) {
                    val proc = File(p.processedPath)
                    if (proc.exists() && seen.add(proc.absolutePath)) {
                        // WebP 92% typically saves ~42% over high-quality JPEG without visible quality loss
                        total += (proc.length() * 0.58f).toLong().coerceAtLeast(12_000L)
                    }
                } else {
                    val src = File(p.sourcePath)
                    val proc = File(p.processedPath)
                    if (src.exists() && seen.add(src.absolutePath)) total += src.length()
                    if (proc.exists() && seen.add(proc.absolutePath)) total += proc.length()
                }
            }
        }
        return total
    }

    // Selective Offline Backup (.zip) with ZIP Level-9 deflation + Smart Compact (WebP 92%, default) or Lossless Full mode!
    fun exportBackupZip(
        context: Context,
        outputStream: OutputStream,
        settings: AppSettings,
        options: BackupOptions = BackupOptions()
    ): BackupResult {
        val docs = filterDocsForBackup(loadLibrary(context), options)
        val writtenImages = HashSet<String>()
        var imageCount = 0
        val compactMode = options.compressionMode == BackupCompressionMode.SMART_COMPACT

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            zos.setLevel(Deflater.BEST_COMPRESSION)

            // Build serialized docs (in Smart Compact mode, remap each page to its compressed .webp entry name)
            val docsToSerialize = mutableListOf<SavedDocument>()
            val compactJobs = LinkedHashMap<String, File>() // entryName -> sourceFile

            if (compactMode) {
                docs.forEach { doc ->
                    val mappedPages = doc.pages.map { p ->
                        val preferred = File(p.processedPath).takeIf { it.exists() && it.isFile }
                            ?: File(p.sourcePath).takeIf { it.exists() && it.isFile }
                        if (preferred != null) {
                            val stem = preferred.nameWithoutExtension
                            val webpName = "$stem.webp"
                            compactJobs[webpName] = preferred
                            p.copy(sourcePath = webpName, processedPath = webpName)
                        } else {
                            p
                        }
                    }
                    docsToSerialize.add(doc.copy(pages = mappedPages))
                }
            } else {
                docsToSerialize.addAll(docs)
            }

            // 1. Write library.json (heavily compressed with Deflater Level 9)
            val libArr = JSONArray()
            docsToSerialize.forEach { libArr.put(serializeDocument(it)) }
            zos.putNextEntry(ZipEntry("library.json"))
            zos.write(libArr.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 2. Write settings_backup.json (if enabled)
            if (options.includeSettings) {
                val settingsJson = JSONObject().apply {
                    put("darkTheme", settings.darkTheme)
                    put("glossThemeStyle", settings.glossThemeStyle.name)
                    put("defaultFilter", settings.defaultFilter.name)
                    put("defaultQuality", settings.defaultQuality.name)
                    put("flatbedDewarp", settings.flatbedDewarp)
                    put("autoDetectEdges", settings.autoDetectEdges)
                    put("magnetSnapEnabled", settings.magnetSnapEnabled)
                    put("defaultDocPrefix", settings.defaultDocPrefix)
                    put("defaultWatermark", settings.defaultWatermark)
                    put("binValidityDays", settings.binValidityDays)
                    put("libraryGridView", settings.libraryGridView)
                    put("importantLockEnabled", settings.importantLockEnabled)
                    put("captureResolutionId", settings.captureResolutionId)
                    put("pageSize", settings.pageSetup.pageSize.name)
                    put("orientation", settings.pageSetup.orientation.name)
                    put("margin", settings.pageSetup.margin.name)
                    put("customFolders", JSONArray().apply {
                        settings.customFolders.forEach { put(it) }
                    })
                }
                zos.putNextEntry(ZipEntry("settings_backup.json"))
                zos.write(settingsJson.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                // 3. Write saved E-Signature PNG if present
                val sigFile = signatureFile(context)
                if (sigFile.exists()) {
                    zos.putNextEntry(ZipEntry("saved_signature.png"))
                    FileInputStream(sigFile).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }

            // 4. Write active document images under images/<name>
            if (compactMode) {
                val webpFmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                for ((webpName, srcFile) in compactJobs) {
                    if (!writtenImages.add(webpName)) continue
                    val bmp = decodeSampledBitmap(srcFile.absolutePath, 3200)
                    if (bmp != null) {
                        val baos = ByteArrayOutputStream()
                        bmp.compress(webpFmt, 92, baos)
                        bmp.recycle()
                        val bytes = baos.toByteArray()
                        zos.putNextEntry(ZipEntry("images/$webpName"))
                        zos.write(bytes)
                        zos.closeEntry()
                        imageCount++
                    } else if (srcFile.exists()) {
                        zos.putNextEntry(ZipEntry("images/${srcFile.name}"))
                        FileInputStream(srcFile).use { it.copyTo(zos) }
                        zos.closeEntry()
                        imageCount++
                    }
                }
            } else {
                val candidateFiles = LinkedHashSet<File>()
                docs.forEach { doc ->
                    doc.pages.forEach { p ->
                        val s = File(p.sourcePath)
                        val o = File(p.processedPath)
                        if (s.exists() && s.isFile) candidateFiles.add(s)
                        if (o.exists() && o.isFile) candidateFiles.add(o)
                    }
                }
                for (imgFile in candidateFiles) {
                    val entryName = imgFile.name
                    if (writtenImages.add(entryName)) {
                        zos.putNextEntry(ZipEntry("images/$entryName"))
                        FileInputStream(imgFile).use { it.copyTo(zos) }
                        zos.closeEntry()
                        imageCount++
                    }
                }
            }
        }
        return BackupResult(documentCount = docs.size, imageCount = imageCount)
    }

    // 1-Tap Offline Full Restore (.zip): validates every zip entry against Zip-Slip path traversal,
    // remaps file paths to this device's internal storage, and merges documents & custom groups safely!
    fun restoreBackupZip(
        context: Context,
        inputStream: InputStream,
        currentSettings: AppSettings
    ): BackupResult {
        val stageDir = File(context.cacheDir, "restore_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        val stageCanonical = stageDir.canonicalPath + File.separator
        val imagesTargetDir = File(scansRoot(context), "images").apply { mkdirs() }
        val buffer = ByteArray(16 * 1024)

        try {
            var entryCount = 0
            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > 20_000) break
                    val rawName = entry.name.replace('\\', '/')
                    if (entry.isDirectory || rawName.isBlank()) {
                        zis.closeEntry()
                        continue
                    }
                    val target = File(stageDir, rawName)
                    // Zip-Slip path traversal guard
                    if (!target.canonicalPath.startsWith(stageCanonical)) {
                        zis.closeEntry()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            fos.write(buffer, 0, read)
                        }
                    }
                    zis.closeEntry()
                }
            }

            val stagedLib = File(stageDir, "library.json")
            if (!stagedLib.exists()) {
                throw IllegalArgumentException("Invalid backup archive: library.json not found")
            }

            // Copy extracted images into local scans/images directory
            var copiedImages = 0
            val stagedImagesDir = File(stageDir, "images")
            if (stagedImagesDir.exists() && stagedImagesDir.isDirectory) {
                stagedImagesDir.listFiles()?.forEach { img ->
                    if (img.isFile) {
                        val dest = File(imagesTargetDir, img.name)
                        img.copyTo(dest, overwrite = true)
                        copiedImages++
                    }
                }
            }

            // Restore E-Signature PNG if included
            val stagedSig = File(stageDir, "saved_signature.png")
            if (stagedSig.exists() && stagedSig.isFile) {
                stagedSig.copyTo(signatureFile(context), overwrite = true)
            }

            // Parse restored library and remap sourcePath / processedPath to this device's filesDir
            val libArr = JSONArray(stagedLib.readText())
            val restoredDocs = (0 until libArr.length()).mapNotNull { idx ->
                runCatching {
                    val parsed = parseDocument(libArr.getJSONObject(idx))
                    val remappedPages = parsed.pages.map { p ->
                        val srcName = File(p.sourcePath).name
                        val procName = File(p.processedPath).name
                        p.copy(
                            sourcePath = File(imagesTargetDir, srcName).absolutePath,
                            processedPath = File(imagesTargetDir, procName).absolutePath
                        )
                    }.filter { File(it.processedPath).exists() || File(it.sourcePath).exists() }
                    if (remappedPages.isEmpty()) null else parsed.copy(pages = remappedPages)
                }.getOrNull()
            }

            // Merge with any existing local scans (restored docs update matching IDs; non-conflicting local docs are preserved)
            val existingById = loadLibrary(context).associateBy { it.id }.toMutableMap()
            restoredDocs.forEach { existingById[it.id] = it }
            val mergedLibrary = existingById.values.sortedByDescending { it.updatedAt }
            writeLibrary(context, mergedLibrary)

            // Parse & merge settings_backup.json if present
            val stagedSettings = File(stageDir, "settings_backup.json")
            val mergedSettings = if (stagedSettings.exists()) {
                runCatching {
                    val o = JSONObject(stagedSettings.readText())
                    val restoredFolders = mutableListOf<String>()
                    val fArr = o.optJSONArray("customFolders")
                    if (fArr != null) {
                        for (i in 0 until fArr.length()) {
                            val name = fArr.optString(i).trim()
                            if (name.isNotEmpty() && !DocumentFolders.isSystemTab(name)) {
                                restoredFolders.add(name)
                            }
                        }
                    }
                    val combinedFolders = (currentSettings.customFolders + restoredFolders)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !DocumentFolders.isSystemTab(it) }
                        .distinctBy { it.lowercase() }

                    currentSettings.copy(
                        darkTheme = o.optBoolean("darkTheme", currentSettings.darkTheme),
                        glossThemeStyle = runCatching {
                            GlossThemeStyle.valueOf(o.optString("glossThemeStyle", currentSettings.glossThemeStyle.name))
                        }.getOrDefault(currentSettings.glossThemeStyle),
                        defaultFilter = runCatching {
                            FilterMode.valueOf(o.optString("defaultFilter", currentSettings.defaultFilter.name))
                        }.getOrDefault(currentSettings.defaultFilter),
                        defaultQuality = runCatching {
                            PdfQuality.valueOf(o.optString("defaultQuality", currentSettings.defaultQuality.name))
                        }.getOrDefault(currentSettings.defaultQuality),
                        flatbedDewarp = o.optBoolean("flatbedDewarp", currentSettings.flatbedDewarp),
                        autoDetectEdges = o.optBoolean("autoDetectEdges", currentSettings.autoDetectEdges),
                        magnetSnapEnabled = o.optBoolean("magnetSnapEnabled", currentSettings.magnetSnapEnabled),
                        defaultDocPrefix = o.optString("defaultDocPrefix", currentSettings.defaultDocPrefix),
                        defaultWatermark = o.optString("defaultWatermark", currentSettings.defaultWatermark),
                        binValidityDays = o.optInt("binValidityDays", currentSettings.binValidityDays),
                        libraryGridView = o.optBoolean("libraryGridView", currentSettings.libraryGridView),
                        importantLockEnabled = o.optBoolean("importantLockEnabled", currentSettings.importantLockEnabled),
                        captureResolutionId = o.optString("captureResolutionId", currentSettings.captureResolutionId),
                        pageSetup = currentSettings.pageSetup.copy(
                            pageSize = runCatching {
                                PageSizeOption.valueOf(o.optString("pageSize", currentSettings.pageSetup.pageSize.name))
                            }.getOrDefault(currentSettings.pageSetup.pageSize),
                            orientation = runCatching {
                                PageOrientationOption.valueOf(o.optString("orientation", currentSettings.pageSetup.orientation.name))
                            }.getOrDefault(currentSettings.pageSetup.orientation),
                            margin = runCatching {
                                PageMarginOption.valueOf(o.optString("margin", currentSettings.pageSetup.margin.name))
                            }.getOrDefault(currentSettings.pageSetup.margin)
                        ),
                        customFolders = combinedFolders
                    )
                }.getOrDefault(currentSettings)
            } else {
                currentSettings
            }

            return BackupResult(
                documentCount = restoredDocs.size,
                imageCount = copiedImages,
                restoredSettings = mergedSettings
            )
        } finally {
            stageDir.deleteRecursively()
        }
    }

    private fun writeLibrary(context: Context, docs: List<SavedDocument>) {
        val arr = JSONArray()
        docs.forEach { arr.put(serializeDocument(it)) }
        indexFile(context).writeText(arr.toString())
    }

    private fun serializePoints(pts: List<NormPoint>): JSONArray = JSONArray().apply {
        pts.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id)
                put("x", p.x.toDouble())
                put("y", p.y.toDouble())
            })
        }
    }

    private fun parsePoints(arr: JSONArray): List<NormPoint> =
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            NormPoint(
                id = o.optString("id"),
                x = o.getDouble("x").toFloat(),
                y = o.getDouble("y").toFloat()
            )
        }

    private fun serializeDocument(doc: SavedDocument): JSONObject = JSONObject().apply {
        put("id", doc.id)
        put("title", doc.title)
        put("updatedAt", doc.updatedAt)
        put("driveFileId", doc.driveFileId ?: "")
        put("folder", doc.folder)
        put("isImportant", doc.isImportant)
        put("expiresAt", doc.expiresAt ?: -1L)
        put("deletedAt", doc.deletedAt ?: -1L)
        put("ocrSearchText", doc.ocrSearchText.take(4000))
        put("pages", JSONArray().apply {
            doc.pages.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("sourcePath", p.sourcePath)
                    put("processedPath", p.processedPath)
                    put("rotation", p.rotation)
                    put("filter", p.filter.name)
                    put("brightness", p.brightness.toDouble())
                    put("contrast", p.contrast.toDouble())
                    put("sharpness", p.sharpness.toDouble())
                    put("flatbedDewarp", p.flatbedDewarp)
                    put("fineStraightenDeg", p.fineStraightenDeg.toDouble())
                    put("mesh", JSONObject().apply {
                        put("corners", serializePoints(p.mesh.corners))
                        put("top", serializePoints(p.mesh.topPoints))
                        put("right", serializePoints(p.mesh.rightPoints))
                        put("bottom", serializePoints(p.mesh.bottomPoints))
                        put("left", serializePoints(p.mesh.leftPoints))
                        if (p.mesh.segmentModes.isNotEmpty()) {
                            put("segmentModes", JSONObject().apply {
                                p.mesh.segmentModes.forEach { (k, v) -> put(k, v.name) }
                            })
                        }
                    })
                })
            }
        })
    }

    private fun parseDocument(obj: JSONObject): SavedDocument {
        val pagesArr = obj.getJSONArray("pages")
        val pages = (0 until pagesArr.length()).map { i ->
            val p = pagesArr.getJSONObject(i)
            val m = p.getJSONObject("mesh")
            val parsedModes = mutableMapOf<String, com.lumenscan.app.model.SegmentCurveMode>()
            val modesObj = m.optJSONObject("segmentModes")
            if (modesObj != null) {
                val keys = modesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = runCatching {
                        com.lumenscan.app.model.SegmentCurveMode.valueOf(modesObj.optString(k))
                    }.getOrNull()
                    if (v != null && v != com.lumenscan.app.model.SegmentCurveMode.AUTO) {
                        parsedModes[k] = v
                    }
                }
            }
            ScanPage(
                id = p.getString("id"),
                sourcePath = p.getString("sourcePath"),
                processedPath = p.getString("processedPath"),
                rotation = p.optInt("rotation", 0),
                filter = runCatching { FilterMode.valueOf(p.getString("filter")) }
                    .getOrDefault(FilterMode.PRINTER),
                brightness = p.optDouble("brightness", 0.0).toFloat(),
                contrast = p.optDouble("contrast", 0.0).toFloat(),
                sharpness = p.optDouble("sharpness", 28.0).toFloat(),
                flatbedDewarp = p.optBoolean("flatbedDewarp", true),
                fineStraightenDeg = p.optDouble("fineStraightenDeg", 0.0).toFloat(),
                mesh = EdgeMesh(
                    corners = parsePoints(m.getJSONArray("corners")),
                    topPoints = parsePoints(m.getJSONArray("top")),
                    rightPoints = parsePoints(m.getJSONArray("right")),
                    bottomPoints = parsePoints(m.getJSONArray("bottom")),
                    leftPoints = parsePoints(m.getJSONArray("left")),
                    segmentModes = parsedModes
                )
            )
        }
        val rawExpires = obj.optLong("expiresAt", -1L)
        val rawDeleted = obj.optLong("deletedAt", -1L)
        return SavedDocument(
            id = obj.getString("id"),
            title = obj.getString("title"),
            pages = pages,
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            driveFileId = obj.optString("driveFileId").ifBlank { null },
            folder = obj.optString("folder", DocumentFolders.UNASSIGNED).ifBlank { DocumentFolders.UNASSIGNED },
            isImportant = obj.optBoolean("isImportant", false),
            expiresAt = rawExpires.takeIf { it > 0L },
            deletedAt = rawDeleted.takeIf { it > 0L },
            ocrSearchText = obj.optString("ocrSearchText", "")
        )
    }
}
