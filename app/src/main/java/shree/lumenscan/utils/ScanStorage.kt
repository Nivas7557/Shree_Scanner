package shree.lumenscan.utils

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.BackupCompressionMode
import shree.lumenscan.model.BackupDatePreset
import shree.lumenscan.model.BackupOptions
import shree.lumenscan.model.BackupScope
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.GlossThemeStyle
import shree.lumenscan.model.NormPoint
import shree.lumenscan.model.PageMarginOption
import shree.lumenscan.model.PageOrientationOption
import shree.lumenscan.model.PageSizeOption
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.SavedDocument
import shree.lumenscan.model.ScanPage
import shree.lumenscan.model.SegmentCurveMode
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

data class StorageBreakdown(
    val scansBytes: Long,
    val exportCacheBytes: Long,
    val otherCacheBytes: Long,
    val crashLogBytes: Long,
    val rawBytes: Long = 0L,
    val processedBytes: Long = 0L,
    val isPublicStorage: Boolean = false,
    val storagePathLabel: String = "App Sandbox (Hidden)",
    val pendingSandboxBytes: Long = 0L
) {
    val totalBytes: Long
        get() = scansBytes + exportCacheBytes + otherCacheBytes + crashLogBytes

    val hasPendingSandboxData: Boolean
        get() = pendingSandboxBytes > 0L
}

data class StorageMigrationResult(
    val migrated: Boolean,
    val documentCount: Int = 0,
    val imageCount: Int = 0,
    val bytesMoved: Long = 0L
)

// Local JSON + file storage for scanned documents, auto-saved drafts, and reusable E-Signature.
// Stores files visibly in Internal Storage/DCIM/Camera/LumenScan (Raw/, Scans/, Index/, Cache/)
// whenever All-Files access is enabled (API 30+) or legacy write access is granted (API <= 28).
// Falls back safely to app-internal filesDir/scans until the user enables visible folder access.
object ScanStorage {

    private val libraryLock = Any()
    private val draftLock = Any()
    private const val MAX_BACKUP_EXTRACT_BYTES = 1_500_000_000L // 1.5 GB total limit
    private const val MAX_BACKUP_ENTRY_BYTES = 120_000_000L // 120 MB single-file limit
    private const val RAW_SUBDIR = "Raw"
    private const val SCANS_SUBDIR = "Scans"
    private const val INDEX_SUBDIR = "Index"
    private const val CACHE_SUBDIR = "Cache"

    private fun sandboxRoot(context: Context): File =
        File(context.filesDir, "scans")

    fun publicRelativePath(context: Context): String =
        "${Environment.DIRECTORY_DCIM}/Camera/${AppConstants.folderName(context)}"

    fun publicDisplayPath(context: Context): String =
        "Internal Storage/${publicRelativePath(context)}"

    fun publicStorageRoot(context: Context): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
        "Camera/${AppConstants.folderName(context)}"
    )

    fun canUsePublicStorage(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @Volatile
    private var cachedPublicStorageWritable: Boolean = false

    @Volatile
    private var lastPublicStorageCheckMs: Long = 0L

    //eng Cache public storage writability for 2 seconds to avoid repeated mkdirs/canWrite disk I/O during listing or saves.
    fun isUsingPublicStorage(context: Context): Boolean {
        if (!canUsePublicStorage(context)) {
            cachedPublicStorageWritable = false
            return false
        }
        val now = System.currentTimeMillis()
        if (now - lastPublicStorageCheckMs < 2000L) {
            return cachedPublicStorageWritable
        }
        val root = publicStorageRoot(context)
        val writable = runCatching {
            if (!root.exists()) root.mkdirs()
            root.exists() && root.isDirectory && root.canWrite()
        }.getOrDefault(false)
        cachedPublicStorageWritable = writable
        lastPublicStorageCheckMs = now
        return writable
    }

    private fun indexRoot(context: Context): File =
        if (isUsingPublicStorage(context)) {
            File(publicStorageRoot(context), INDEX_SUBDIR).apply { mkdirs() }
        } else {
            sandboxRoot(context).apply { mkdirs() }
        }

    fun rawImagesDir(context: Context): File =
        if (isUsingPublicStorage(context)) {
            File(publicStorageRoot(context), RAW_SUBDIR).apply { mkdirs() }
        } else {
            File(sandboxRoot(context), "images").apply { mkdirs() }
        }

    fun processedImagesDir(context: Context): File =
        if (isUsingPublicStorage(context)) {
            File(publicStorageRoot(context), SCANS_SUBDIR).apply { mkdirs() }
        } else {
            File(sandboxRoot(context), "images").apply { mkdirs() }
        }

    fun exportCacheDir(context: Context): File =
        if (isUsingPublicStorage(context)) {
            File(publicStorageRoot(context), "$CACHE_SUBDIR/exports").apply { mkdirs() }
        } else {
            File(context.cacheDir, "exports").apply { mkdirs() }
        }

    private fun isRawFileName(nameOrPrefix: String): Boolean {
        val lower = nameOrPrefix.lowercase()
        return lower.startsWith("src") || lower.startsWith("raw")
    }

    private fun indexFile(context: Context): File =
        File(indexRoot(context), "library.json")

    private fun indexBackupFile(context: Context): File =
        File(indexRoot(context), "library.json.bak")

    private fun draftFile(context: Context): File =
        File(indexRoot(context), "active_draft.json")

    private fun signatureFile(context: Context): File =
        File(indexRoot(context), "saved_signature.png")

    internal fun notifyMediaScanner(context: Context, paths: List<String>, forcePublicScan: Boolean = false) {
        if (paths.isEmpty() || (!forcePublicScan && !isUsingPublicStorage(context))) return
        runCatching {
            MediaScannerConnection.scanFile(
                context.applicationContext,
                paths.toTypedArray(),
                null,
                null
            )
        }
    }

    //eng Describes how the visible LumenScan folder launch completed so the UI can show accurate feedback.
    enum class FolderOpenResult {
        OPENED_EXACT,
        OPENED_FILE_MANAGER_FALLBACK,
        FAILED
    }

    //eng Known system DocumentsUI and OEM File Manager packages (declared in AndroidManifest <queries>).
    private val knownFileManagerPackages = listOf(
        "com.google.android.documentsui",
        "com.android.documentsui",
        "com.google.android.apps.nbu.files",
        "com.coloros.filemanager",
        "com.oplus.filemanager",
        "com.oneplus.filemanager",
        "com.sec.android.app.myfiles",
        "com.mi.android.globalFileexplorer",
        "com.android.fileexplorer",
        "com.vivo.filemanager",
        "com.huawei.filemanager"
    )

    //eng Builds the primary Intent to open DCIM/Camera/LumenScan using DocumentsContract (without
    //eng attaching FLAG_GRANT_READ_URI_PERMISSION to a provider this app does not own).
    fun buildOpenStorageFolderIntent(context: Context): Intent? {
        return runCatching {
            val docUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:${publicRelativePath(context)}"
            )
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    //eng Opens DCIM/Camera/LumenScan using a multi-step safe cascade that works across Pixel/AOSP,
    //eng ColorOS/OxygenOS, Samsung One UI, Xiaomi MIUI/HyperOS, and Files by Google.
    fun openStorageFolder(context: Context): FolderOpenResult {
        val dir = publicStorageRoot(context)
        runCatching { if (!dir.exists()) dir.mkdirs() }

        val relPath = publicRelativePath(context)
        val displayPath = publicDisplayPath(context)
        val docId = "primary:$relPath"
        val docUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
        val treeUri = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", docId)
        val treeDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val rootUri = DocumentsContract.buildRootUri("com.android.externalstorage.documents", "primary")
        val dirMime = DocumentsContract.Document.MIME_TYPE_DIR
        val browseAction = "android.provider.action.BROWSE"

        fun tryStart(intent: Intent): Boolean {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        //eng 1) Standard ACTION_VIEW and official DocumentsUI BROWSE action with the folder document URI.
        val primaryCandidates = mutableListOf(
            Intent(Intent.ACTION_VIEW).setDataAndType(docUri, dirMime),
            Intent(browseAction).setDataAndType(docUri, dirMime),
            Intent(Intent.ACTION_VIEW).setDataAndType(treeDocUri, dirMime),
            Intent(browseAction).setDataAndType(treeDocUri, dirMime),
            Intent(Intent.ACTION_VIEW).setDataAndType(treeUri, dirMime)
        )

        //eng 2) Explicitly target known system Files/DocumentsUI packages in case implicit lookup is blocked.
        knownFileManagerPackages.forEach { pkg ->
            primaryCandidates += Intent(browseAction).setDataAndType(docUri, dirMime).setPackage(pkg)
            primaryCandidates += Intent(Intent.ACTION_VIEW).setDataAndType(docUri, dirMime).setPackage(pkg)
        }

        //eng 3) Samsung My Files supports jumping straight to a directory path via its START_PATH extra.
        primaryCandidates += Intent("samsung.myfiles.intent.action.LAUNCH_MY_FILES").apply {
            putExtra("samsung.myfiles.intent.extra.START_PATH", dir.absolutePath)
            setPackage("com.sec.android.app.myfiles")
        }

        //eng 4) Fallback to primary storage root with EXTRA_INITIAL_URI pointing at our folder.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            primaryCandidates += Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(rootUri, dirMime)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri)
            }
        }

        for (candidate in primaryCandidates) {
            if (tryStart(candidate)) return FolderOpenResult.OPENED_EXACT
        }

        //eng 5) Copy the visible folder path to clipboard so the user can jump straight there if OEM ROM blocks deep-links.
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("LumenScan Folder", displayPath))
        }

        //eng 6) Launch the user's installed File Manager app directly instead of doing nothing.
        val pm = context.packageManager
        val fallbackPackages = listOf(
            "com.coloros.filemanager",
            "com.oplus.filemanager",
            "com.oneplus.filemanager",
            "com.sec.android.app.myfiles",
            "com.google.android.apps.nbu.files",
            "com.mi.android.globalFileexplorer",
            "com.android.fileexplorer",
            "com.vivo.filemanager",
            "com.huawei.filemanager",
            "com.google.android.documentsui",
            "com.android.documentsui"
        )
        for (pkg in fallbackPackages) {
            val launchIntent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() ?: continue
            if (tryStart(launchIntent)) return FolderOpenResult.OPENED_FILE_MANAGER_FALLBACK
        }

        return FolderOpenResult.FAILED
    }

    /**
     * Saves a lossless PNG bitmap into DCIM/Camera/LumenScan/Raw (for raw src captures) or Scans/ (processed pages)
     * when visible public storage is active, otherwise falls back to app-internal storage.
     * Final exports/shares encode to optimized JPEG on demand via PdfUtils so intermediate edits never suffer JPEG loss.
     */
    //eng Save as lossless PNG only when quality >= 100; honor quality < 100 as fast high-clarity JPEG for snappy captures.
    fun saveBitmapFile(context: Context, prefix: String, bitmap: Bitmap, quality: Int = 100): String {
        if (bitmap.isRecycled) return ""
        val isRaw = isRawFileName(prefix)
        val usePng = quality >= 100
        val ext = if (usePng) "png" else "jpg"
        val dir = if (isRaw) rawImagesDir(context) else processedImagesDir(context)
        dir.mkdirs()
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}_${(1000..9999).random()}.$ext")
        val safeBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return ""
        } else bitmap
        val ok = try {
            FileOutputStream(file).use { fos ->
                val compressed = if (usePng) {
                    safeBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                } else {
                    safeBmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 99), fos)
                }
                fos.flush()
                compressed
            }
        } catch (t: Throwable) {
            CrashLogger.recordNonFatal("ScanStorage.saveBitmapFile", t)
            false
        } finally {
            if (safeBmp !== bitmap && !safeBmp.isRecycled) safeBmp.recycle()
        }
        if (!ok || !file.exists() || file.length() <= 0L) {
            runCatching { file.delete() }
            return ""
        }
        if (isUsingPublicStorage(context)) {
            notifyMediaScanner(context, listOf(file.absolutePath))
        }
        return file.absolutePath
    }

    /**
     * Decodes an image file safely downsampled to maxDim in ARGB_8888 pixel format.
     * Validates image dimensions and guards maxDim to prevent infinite loops or integer overflow.
     * Returns null if the file cannot be decoded or has non-positive dimensions.
     */
    fun decodeSampledBitmap(path: String, maxDim: Int = 2000): Bitmap? {
        // Guard maxDim to at least 64px to prevent division-by-zero or infinite loop
        val targetDim = maxDim.coerceAtLeast(64)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        var sample = 1
        while (sample < 64 && (opts.outWidth / sample > targetDim || opts.outHeight / sample > targetDim)) {
            sample *= 2
        }
        var attempt = 0
        while (attempt < 4) {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = try {
                BitmapFactory.decodeFile(path, decodeOpts)
            } catch (oom: OutOfMemoryError) {
                CrashLogger.recordNonFatal("ScanStorage.decodeSampledBitmap.OOM(sample=$sample)", oom)
                sample = (sample * 2).coerceAtMost(64)
                attempt++
                continue
            }
            if (decoded != null) return decoded
            return null
        }
        return null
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
        //eng Support all 8 EXIF orientations including transpose and transverse.
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return decoded
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    // Safely purges unreferenced temp image JPEGs (older than 10 min) not used by Library or active draft
    fun cleanupOrphanedImages(context: Context): Int =
        cleanupOrphanedImagesWithBytes(context).first

    //eng Normalize file paths for reliable reference matching across Raw/, Scans/, and sandbox directories.
    private fun normalizedPathKey(path: String): String {
        if (path.isBlank()) return ""
        return runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }
    }

    fun cleanupOrphanedImagesWithBytes(context: Context): Pair<Int, Long> {
        val candidateDirs = if (isUsingPublicStorage(context)) {
            listOf(rawImagesDir(context), processedImagesDir(context))
        } else {
            listOf(File(sandboxRoot(context), "images"))
        }
        val referenced = HashSet<String>()
        loadLibrary(context).forEach { doc ->
            doc.pages.forEach { p ->
                normalizedPathKey(p.sourcePath).takeIf { it.isNotEmpty() }?.let(referenced::add)
                normalizedPathKey(p.processedPath).takeIf { it.isNotEmpty() }?.let(referenced::add)
            }
        }
        loadDraft(context)?.pages?.forEach { p ->
            normalizedPathKey(p.sourcePath).takeIf { it.isNotEmpty() }?.let(referenced::add)
            normalizedPathKey(p.processedPath).takeIf { it.isNotEmpty() }?.let(referenced::add)
        }
        val safeCutoffMs = System.currentTimeMillis() - 10L * 60L * 1000L
        var deleted = 0
        var freedBytes = 0L
        candidateDirs.forEach { imgDir ->
            if (!imgDir.exists() || !imgDir.isDirectory) return@forEach
            imgDir.listFiles()?.forEach { file ->
                val key = normalizedPathKey(file.absolutePath)
                if (file.isFile && file.lastModified() < safeCutoffMs && key !in referenced) {
                    val size = file.length()
                    if (file.delete()) {
                        deleted++
                        freedBytes += size
                    }
                }
            }
        }
        return deleted to freedBytes
    }

    /**
     * Losslessly moves all existing scans, draft, and signature from the hidden app sandbox
     * (filesDir/scans) into the user-visible folder (DCIM/Camera/LumenScan/{Raw,Scans,Index}).
     * Every copied file is verified on disk before removing the sandbox copy.
     */
    fun migrateSandboxToPublic(context: Context): StorageMigrationResult = synchronized(libraryLock) {
        if (!isUsingPublicStorage(context)) {
            return StorageMigrationResult(migrated = false)
        }
        val oldRoot = sandboxRoot(context)
        if (!oldRoot.exists() || !oldRoot.isDirectory) {
            return StorageMigrationResult(migrated = false)
        }
        val oldLibFile = File(oldRoot, "library.json")
        val oldBakFile = File(oldRoot, "library.json.bak")
        val oldDraftFile = File(oldRoot, "active_draft.json")
        val oldSigFile = File(oldRoot, "saved_signature.png")
        val oldImgDir = File(oldRoot, "images")
        val hasAnything = oldLibFile.exists() || oldBakFile.exists() || oldDraftFile.exists() ||
            oldSigFile.exists() || (oldImgDir.exists() && oldImgDir.listFiles()?.isNotEmpty() == true)
        if (!hasAnything) {
            return StorageMigrationResult(migrated = false)
        }

        val targetRawDir = rawImagesDir(context)
        val targetScansDir = processedImagesDir(context)
        val targetIndexDir = indexRoot(context)
        val pathMap = HashMap<String, String>()
        val nameToNewPath = HashMap<String, String>()
        val scannedPaths = mutableListOf<String>()
        var bytesMoved = 0L
        var copiedImages = 0
        var allCopiesVerified = true

        // 1. Copy every image from sandbox/images -> Raw/ or Scans/
        if (oldImgDir.exists() && oldImgDir.isDirectory) {
            oldImgDir.listFiles()?.forEach { src ->
                if (!src.isFile) return@forEach
                val destDir = if (isRawFileName(src.name)) targetRawDir else targetScansDir
                val dest = File(destDir, src.name)
                val ok = runCatching {
                    if (!dest.exists() || dest.length() != src.length()) {
                        src.copyTo(dest, overwrite = true)
                    }
                    dest.exists() && dest.length() == src.length()
                }.getOrDefault(false)
                if (ok) {
                    pathMap[src.absolutePath] = dest.absolutePath
                    nameToNewPath[src.name] = dest.absolutePath
                    scannedPaths.add(dest.absolutePath)
                    bytesMoved += dest.length()
                    copiedImages++
                } else {
                    allCopiesVerified = false
                }
            }
        }

        fun remapPath(rawPath: String): String {
            pathMap[rawPath]?.let { return it }
            val name = File(rawPath).name
            nameToNewPath[name]?.let { return it }
            val expectedDir = if (isRawFileName(name)) targetRawDir else targetScansDir
            val candidate = File(expectedDir, name)
            return if (candidate.exists()) candidate.absolutePath else rawPath
        }

        fun remapDocument(doc: SavedDocument): SavedDocument = doc.copy(
            pages = doc.pages.map { p ->
                p.copy(
                    sourcePath = remapPath(p.sourcePath),
                    processedPath = remapPath(p.processedPath)
                )
            }
        )

        // 2. Merge sandbox library into public Index/library.json
        val oldDocs = parseLibraryFile(oldLibFile) ?: parseLibraryFile(oldBakFile) ?: emptyList()
        val existingPublic = parseLibraryFile(indexFile(context)) ?: parseLibraryFile(indexBackupFile(context)) ?: emptyList()
        val mergedById = LinkedHashMap<String, SavedDocument>()
        existingPublic.forEach { mergedById[it.id] = it }
        oldDocs.forEach { oldDoc ->
            val remapped = remapDocument(oldDoc)
            val current = mergedById[remapped.id]
            if (current == null || remapped.updatedAt >= current.updatedAt) {
                mergedById[remapped.id] = remapped
            }
        }
        val mergedDocs = mergedById.values.sortedByDescending { it.updatedAt }
        if (mergedDocs.isNotEmpty() || oldLibFile.exists()) {
            val writeOk = runCatching {
                writeTextAtomically(indexFile(context), serializeLibrary(mergedDocs), indexBackupFile(context))
                true
            }.getOrDefault(false)
            if (!writeOk) allCopiesVerified = false
        }

        // 3. Migrate active draft if present and no newer draft exists in public Index/
        val publicDraft = File(targetIndexDir, "active_draft.json")
        if (oldDraftFile.exists() && !publicDraft.exists()) {
            runCatching {
                val parsed = parseDocument(JSONObject(oldDraftFile.readText(Charsets.UTF_8)))
                writeTextAtomically(publicDraft, serializeDocument(remapDocument(parsed)).toString(), null)
            }.onFailure { allCopiesVerified = false }
        }

        // 4. Migrate reusable signature PNG
        val publicSig = File(targetIndexDir, "saved_signature.png")
        if (oldSigFile.exists() && !publicSig.exists()) {
            runCatching {
                oldSigFile.copyTo(publicSig, overwrite = true)
            }.onFailure { allCopiesVerified = false }
        }

        // 5. Only delete old hidden sandbox copies after every file is verified in DCIM/Camera/LumenScan
        if (allCopiesVerified) {
            runCatching { oldRoot.deleteRecursively() }
        }
        notifyMediaScanner(context, scannedPaths)
        return StorageMigrationResult(
            migrated = copiedImages > 0 || oldDocs.isNotEmpty(),
            documentCount = oldDocs.size,
            imageCount = copiedImages,
            bytesMoved = bytesMoved
        )
    }

    fun loadLibrary(context: Context): List<SavedDocument> = synchronized(libraryLock) {
        loadLibraryUnlocked(context)
    }

    private fun loadLibraryUnlocked(context: Context): List<SavedDocument> {
        val file = indexFile(context)
        val backup = indexBackupFile(context)
        parseLibraryFile(file)?.let { return it }
        if (backup.exists()) {
            parseLibraryFile(backup)?.let { recovered ->
                runCatching { writeTextAtomically(file, serializeLibrary(recovered), backup) }
                return recovered
            }
        }
        // Seamless fallback: if public storage was just unlocked and hasn't migrated yet, read sandbox library
        if (isUsingPublicStorage(context)) {
            val oldRoot = sandboxRoot(context)
            parseLibraryFile(File(oldRoot, "library.json"))?.let { return it }
            parseLibraryFile(File(oldRoot, "library.json.bak"))?.let { return it }
        }
        return emptyList()
    }

    private fun parseLibraryFile(file: File): List<SavedDocument>? {
        if (!file.exists()) return null
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i -> parseDocument(arr.getJSONObject(i)) }
                .sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            null
        }
    }

    fun saveDocument(context: Context, doc: SavedDocument): List<SavedDocument> = synchronized(libraryLock) {
        val existing = loadLibraryUnlocked(context).filterNot { it.id == doc.id }
        val updated = listOf(doc) + existing
        writeLibraryUnlocked(context, updated)
        updated
    }

    fun saveAllDocuments(context: Context, docs: List<SavedDocument>): List<SavedDocument> = synchronized(libraryLock) {
        val sorted = docs.sortedByDescending { it.updatedAt }
        writeLibraryUnlocked(context, sorted)
        sorted
    }

    /**
     * Atomically updates a single document if it still exists in the library.
     * Prevents background workers (like OCR indexing) from overwriting concurrent edits or resurrecting deleted scans.
     */
    fun updateDocumentIfPresent(
        context: Context,
        docId: String,
        transform: (SavedDocument) -> SavedDocument
    ): List<SavedDocument>? = synchronized(libraryLock) {
        val current = loadLibraryUnlocked(context)
        val idx = current.indexOfFirst { it.id == docId }
        if (idx < 0) return null
        val mutable = current.toMutableList()
        mutable[idx] = transform(current[idx])
        val sorted = mutable.sortedByDescending { it.updatedAt }
        writeLibraryUnlocked(context, sorted)
        sorted
    }

    // Moves selected scans to Expiry Bin (Trash) without deleting image files so Restore is instant
    fun moveDocumentsToTrash(context: Context, docIds: Collection<String>): List<SavedDocument> = synchronized(libraryLock) {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibraryUnlocked(context)
        val now = System.currentTimeMillis()
        val updated = loadLibraryUnlocked(context).map { doc ->
            if (doc.id in idSet && doc.deletedAt == null) doc.copy(deletedAt = now) else doc
        }
        writeLibraryUnlocked(context, updated)
        updated
    }

    // Restores trashed scans back to Library; if a restored Short-Term doc already expired, gives 7 fresh days
    fun restoreDocumentsFromTrash(context: Context, docIds: Collection<String>): List<SavedDocument> = synchronized(libraryLock) {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibraryUnlocked(context)
        val now = System.currentTimeMillis()
        val updated = loadLibraryUnlocked(context).map { doc ->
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
        writeLibraryUnlocked(context, updated)
        updated
    }

    // Permanently deletes documents and only removes image files that are no longer referenced by any remaining doc or draft
    fun permanentlyDeleteDocuments(context: Context, docIds: Collection<String>): List<SavedDocument> = synchronized(libraryLock) {
        val idSet = docIds.toSet()
        if (idSet.isEmpty()) return loadLibraryUnlocked(context)
        val current = loadLibraryUnlocked(context)
        val removedDocs = current.filter { it.id in idSet }
        val remaining = current.filterNot { it.id in idSet }
        writeLibraryUnlocked(context, remaining)
        deleteUnreferencedPageFiles(context, removedDocs, remaining)
        remaining
    }

    private fun deleteUnreferencedPageFiles(
        context: Context,
        removedDocs: List<SavedDocument>,
        remainingDocs: List<SavedDocument>
    ) {
        if (removedDocs.isEmpty()) return
        //eng Compare full canonical paths rather than bare filenames to avoid false matches across folders.
        val stillReferenced = HashSet<String>()
        remainingDocs.forEach { doc ->
            doc.pages.forEach { p ->
                normalizedPathKey(p.sourcePath).takeIf { it.isNotEmpty() }?.let(stillReferenced::add)
                normalizedPathKey(p.processedPath).takeIf { it.isNotEmpty() }?.let(stillReferenced::add)
            }
        }
        loadDraft(context)?.pages?.forEach { p ->
            normalizedPathKey(p.sourcePath).takeIf { it.isNotEmpty() }?.let(stillReferenced::add)
            normalizedPathKey(p.processedPath).takeIf { it.isNotEmpty() }?.let(stillReferenced::add)
        }
        removedDocs.forEach { removed ->
            removed.pages.forEach { page ->
                val src = File(page.sourcePath)
                val proc = File(page.processedPath)
                if (normalizedPathKey(src.absolutePath) !in stillReferenced) runCatching { src.delete() }
                if (normalizedPathKey(proc.absolutePath) !in stillReferenced) runCatching { proc.delete() }
            }
        }
    }

    // Runs automatic lifecycle rules:
    // 1. Expired Short-Term docs (non-important) move safely to Expiry Bin (Trash)
    // 2. Trashed docs exceeding binValidityDays (> 0) are permanently purged from disk
    fun runRetentionMaintenance(
        context: Context,
        binValidityDays: Int
    ): Pair<List<SavedDocument>, Pair<Int, Int>> = synchronized(libraryLock) {
        val now = System.currentTimeMillis()
        val current = loadLibraryUnlocked(context)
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
            writeLibraryUnlocked(context, kept)
            deleteUnreferencedPageFiles(context, toPurge, kept)
        }
        kept to (movedToBin to toPurge.size)
    }

    // Re-compresses large processed pages into space-saving JPEGs for 1-tap Storage Saver without losing readability
    fun recompressDocumentStorage(
        context: Context,
        doc: SavedDocument,
        jpegQuality: Int = 72,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Long {
        var bytesSaved = 0L
        val total = doc.pages.size.coerceAtLeast(1)
        val pathUpdates = HashMap<String, String>()
        for ((idx, page) in doc.pages.withIndex()) {
            onProgress?.invoke(idx + 1, total)
            val file = File(page.processedPath)
            if (!file.exists()) continue
            val before = file.length()
            if (before < 180_000L) continue
            val bmp = decodeSampledBitmap(file.absolutePath, 1800) ?: continue
            val targetJpg = if (file.extension.equals("jpg", ignoreCase = true) ||
                file.extension.equals("jpeg", ignoreCase = true)
            ) {
                file
            } else {
                File(file.parentFile, "${file.nameWithoutExtension}.jpg")
            }
            val tmp = File(file.parentFile, "${targetJpg.name}.tmp")
            val ok = try {
                FileOutputStream(tmp).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(58, 88), fos)
                }
            } catch (_: Exception) {
                false
            } finally {
                bmp.recycle()
            }
            if (ok && tmp.exists() && tmp.length() in 10_000L until before) {
                bytesSaved += (before - tmp.length())
                val moved = if (tmp.renameTo(targetJpg)) {
                    true
                } else {
                    runCatching { tmp.copyTo(targetJpg, overwrite = true); true }.getOrDefault(false)
                        .also { tmp.delete() }
                }
                if (moved && targetJpg.absolutePath != file.absolutePath) {
                    if (page.sourcePath != page.processedPath) {
                        runCatching { file.delete() }
                    }
                    pathUpdates[page.id] = targetJpg.absolutePath
                }
            } else {
                tmp.delete()
            }
        }
        if (pathUpdates.isNotEmpty()) {
            updateDocumentIfPresent(context, doc.id) { currentDoc ->
                currentDoc.copy(
                    pages = currentDoc.pages.map { p ->
                        val nextPath = pathUpdates[p.id]
                        if (nextPath != null) p.copy(processedPath = nextPath) else p
                    }
                )
            }
        }
        return bytesSaved
    }

    // Persists the current in-progress working scan atomically so unsaved pages survive background process death
    fun saveDraft(context: Context, doc: SavedDocument?) {
        synchronized(draftLock) {
            val file = draftFile(context)
            if (doc == null || doc.pages.isEmpty()) {
                if (file.exists()) file.delete()
                return
            }
            runCatching { writeTextAtomically(file, serializeDocument(doc).toString(), null) }
        }
    }

    // Restores an in-progress working scan draft if all referenced page files still exist
    fun loadDraft(context: Context): SavedDocument? = synchronized(draftLock) {
        val file = draftFile(context)
        if (!file.exists()) return null
        return runCatching {
            val doc = parseDocument(JSONObject(file.readText(Charsets.UTF_8)))
            val validPages = doc.pages.filter {
                File(it.sourcePath).exists() && File(it.processedPath).exists()
            }
            if (validPages.isEmpty()) null else doc.copy(pages = validPages)
        }.getOrNull()
    }

    /**
     * Saves the user's transparent E-Signature PNG for instant reuse on future documents.
     * Validates that the bitmap is not recycled before writing atomically via a temporary file.
     */
    fun saveSignatureBitmap(context: Context, bitmap: Bitmap) {
        // Guard against writing from an already recycled bitmap
        if (bitmap.isRecycled) return
        val dest = signatureFile(context)
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        val ok = try {
            FileOutputStream(tmp).use { fos ->
                val compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                fos.flush()
                compressed
            }
        } catch (_: Throwable) {
            false
        }
        if (!ok || !tmp.exists() || tmp.length() <= 0L) {
            runCatching { tmp.delete() }
            return
        }
        if (!tmp.renameTo(dest)) {
            runCatching { tmp.copyTo(dest, overwrite = true) }
            tmp.delete()
        }
    }

    fun loadSignatureBitmap(context: Context): Bitmap? {
        val f = signatureFile(context)
        if (!f.exists()) return null
        return runCatching { decodeSampledBitmap(f.absolutePath, 1200) }.getOrNull()
    }

    fun calculateStorageBreakdown(context: Context): StorageBreakdown {
        fun dirSize(f: File): Long = when {
            !f.exists() -> 0L
            f.isDirectory -> f.listFiles()?.sumOf { dirSize(it) } ?: 0L
            else -> f.length()
        }
        val publicActive = isUsingPublicStorage(context)
        val rawBytes: Long
        val processedBytes: Long
        val scansTotal: Long
        val pendingSandbox: Long

        if (publicActive) {
            val pubRoot = publicStorageRoot(context)
            rawBytes = dirSize(File(pubRoot, RAW_SUBDIR))
            processedBytes = dirSize(File(pubRoot, SCANS_SUBDIR))
            val indexBytes = dirSize(File(pubRoot, INDEX_SUBDIR))
            scansTotal = rawBytes + processedBytes + indexBytes
            pendingSandbox = dirSize(sandboxRoot(context))
        } else {
            val sbRoot = sandboxRoot(context)
            val imgDir = File(sbRoot, "images")
            var rSum = 0L
            var pSum = 0L
            imgDir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    if (isRawFileName(f.name)) rSum += f.length() else pSum += f.length()
                }
            }
            rawBytes = rSum
            processedBytes = pSum
            scansTotal = dirSize(sbRoot)
            pendingSandbox = scansTotal
        }

        val publicCacheBytes = if (publicActive) dirSize(File(publicStorageRoot(context), CACHE_SUBDIR)) else 0L
        val internalExportsBytes = dirSize(File(context.cacheDir, "exports"))
        val exports = publicCacheBytes + internalExportsBytes
        val totalInternalCache = dirSize(context.cacheDir)
        val otherCache = (totalInternalCache - internalExportsBytes).coerceAtLeast(0L)
        val crashLogs = CrashLogger.calculateLogBytes(context)
        return StorageBreakdown(
            scansBytes = scansTotal,
            exportCacheBytes = exports,
            otherCacheBytes = otherCache,
            crashLogBytes = crashLogs,
            rawBytes = rawBytes,
            processedBytes = processedBytes,
            isPublicStorage = publicActive,
            storagePathLabel = if (publicActive) publicDisplayPath(context) else "App Sandbox (Hidden)",
            pendingSandboxBytes = pendingSandbox
        )
    }

    fun clearExportCache(context: Context): Long {
        fun dirBytes(f: File): Long = when {
            !f.exists() -> 0L
            f.isDirectory -> f.listFiles()?.sumOf { dirBytes(it) } ?: 0L
            else -> f.length()
        }
        var freed = 0L
        val targets = buildList {
            add(File(context.cacheDir, "exports"))
            if (isUsingPublicStorage(context)) {
                add(File(publicStorageRoot(context), CACHE_SUBDIR))
            }
        }
        targets.forEach { dir ->
            if (dir.exists()) {
                freed += dirBytes(dir)
                dir.deleteRecursively()
            }
        }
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
        if (isUsingPublicStorage(context)) {
            pruneDir(File(publicStorageRoot(context), CACHE_SUBDIR))
        }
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

            val docsToSerialize = mutableListOf<SavedDocument>()
            if (compactMode) {
                val webpFmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val encodedPathToEntry = HashMap<String, String>()
                docs.forEach { doc ->
                    val mappedPages = doc.pages.map { p ->
                        val preferred = File(p.processedPath).takeIf { it.exists() && it.isFile }
                            ?: File(p.sourcePath).takeIf { it.exists() && it.isFile }
                        if (preferred != null) {
                            val actualEntry = encodedPathToEntry.getOrPut(preferred.absolutePath) {
                                val stem = preferred.nameWithoutExtension
                                val webpName = "$stem.webp"
                                val bmp = decodeSampledBitmap(preferred.absolutePath, 3200)
                                if (bmp != null) {
                                    val bytes = try {
                                        ByteArrayOutputStream().use { baos ->
                                            bmp.compress(webpFmt, 92, baos)
                                            baos.toByteArray()
                                        }
                                    } finally {
                                        bmp.recycle()
                                    }
                                    if (writtenImages.add(webpName)) {
                                        zos.putNextEntry(ZipEntry("images/$webpName"))
                                        zos.write(bytes)
                                        zos.closeEntry()
                                        imageCount++
                                    }
                                    webpName
                                } else {
                                    if (writtenImages.add(preferred.name)) {
                                        zos.putNextEntry(ZipEntry("images/${preferred.name}"))
                                        FileInputStream(preferred).use { it.copyTo(zos) }
                                        zos.closeEntry()
                                        imageCount++
                                    }
                                    preferred.name
                                }
                            }
                            p.copy(sourcePath = actualEntry, processedPath = actualEntry)
                        } else {
                            p
                        }
                    }
                    docsToSerialize.add(doc.copy(pages = mappedPages))
                }
            } else {
                docsToSerialize.addAll(docs)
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

            // 1. Write library.json (guaranteed to match actual written image entry names)
            val libArr = JSONArray()
            docsToSerialize.forEach { libArr.put(serializeDocument(it)) }
            zos.putNextEntry(ZipEntry("library.json"))
            zos.write(libArr.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 2. Write settings_backup.json (if enabled)
            if (options.includeSettings) {
                val settingsJson = JSONObject().apply {
                    put("darkTheme", settings.darkTheme)
                    put("gradientThemesEnabled", settings.gradientThemesEnabled)
                    put("glossThemeStyle", settings.glossThemeStyle.name)
                    put("defaultFilter", settings.defaultFilter.name)
                    put("defaultQuality", settings.defaultQuality.name)
                    put("flatbedDewarp", settings.flatbedDewarp)
                    put("dewarpMode", settings.dewarpMode.name)
                    put("aiBrainModelUrl", settings.aiBrainModelUrl)
                    put("aiBrainAutoUse", settings.aiBrainAutoUse)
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
                    put("activeCustomThemeSlot", settings.activeCustomThemeSlot ?: -1)
                    put("customThemes", AppDefaults.serializeCustomThemes(settings.customThemes))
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
        val rawTargetDir = rawImagesDir(context)
        val processedTargetDir = processedImagesDir(context)
        val restoredNameToPath = HashMap<String, String>()
        val scannedPaths = mutableListOf<String>()
        val buffer = ByteArray(16 * 1024)

        try {
            var entryCount = 0
            var totalExtractedBytes = 0L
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
                    var entryBytes = 0L
                    FileOutputStream(target).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            entryBytes += read
                            totalExtractedBytes += read
                            if (entryBytes > MAX_BACKUP_ENTRY_BYTES || totalExtractedBytes > MAX_BACKUP_EXTRACT_BYTES) {
                                throw IllegalStateException("Backup archive exceeds safe size limit.")
                            }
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

            // Copy extracted images into visible Raw/ vs Scans/ folders (or sandbox images/ fallback)
            var copiedImages = 0
            val stagedImagesDir = File(stageDir, "images")
            if (stagedImagesDir.exists() && stagedImagesDir.isDirectory) {
                stagedImagesDir.listFiles()?.forEach { img ->
                    if (img.isFile) {
                        val destDir = if (isRawFileName(img.name)) rawTargetDir else processedTargetDir
                        val dest = File(destDir, img.name)
                        img.copyTo(dest, overwrite = true)
                        restoredNameToPath[img.name] = dest.absolutePath
                        scannedPaths.add(dest.absolutePath)
                        copiedImages++
                    }
                }
            }
            notifyMediaScanner(context, scannedPaths)

            // Restore E-Signature PNG if included
            val stagedSig = File(stageDir, "saved_signature.png")
            if (stagedSig.exists() && stagedSig.isFile) {
                stagedSig.copyTo(signatureFile(context), overwrite = true)
            }

            // Parse restored library and remap sourcePath / processedPath to this device's active storage folders
            val libArr = JSONArray(stagedLib.readText())
            val restoredDocs = (0 until libArr.length()).mapNotNull { idx ->
                runCatching {
                    val parsed = parseDocument(libArr.getJSONObject(idx))
                    val remappedPages = parsed.pages.map { p ->
                        val srcName = File(p.sourcePath).name
                        val procName = File(p.processedPath).name
                        val srcDest = restoredNameToPath[srcName]
                            ?: File(if (isRawFileName(srcName)) rawTargetDir else processedTargetDir, srcName).absolutePath
                        val procDest = restoredNameToPath[procName]
                            ?: File(if (isRawFileName(procName)) rawTargetDir else processedTargetDir, procName).absolutePath
                        p.copy(
                            sourcePath = srcDest,
                            processedPath = procDest
                        )
                    }.filter { File(it.processedPath).exists() || File(it.sourcePath).exists() }
                    if (remappedPages.isEmpty()) null else parsed.copy(pages = remappedPages)
                }.getOrNull()
            }

            // Merge with any existing local scans atomically under libraryLock
            synchronized(libraryLock) {
                val existingById = loadLibraryUnlocked(context).associateBy { it.id }.toMutableMap()
                restoredDocs.forEach { existingById[it.id] = it }
                val mergedLibrary = existingById.values.sortedByDescending { it.updatedAt }
                writeLibraryUnlocked(context, mergedLibrary)
            }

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
                        gradientThemesEnabled = o.optBoolean("gradientThemesEnabled", currentSettings.gradientThemesEnabled),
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
                        dewarpMode = runCatching {
                            DewarpMode.valueOf(o.optString("dewarpMode", currentSettings.dewarpMode.name))
                        }.getOrDefault(currentSettings.dewarpMode),
                        aiBrainModelUrl = o.optString("aiBrainModelUrl", currentSettings.aiBrainModelUrl),
                        aiBrainAutoUse = o.optBoolean("aiBrainAutoUse", currentSettings.aiBrainAutoUse),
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
                        customFolders = combinedFolders,
                        customThemes = if (o.has("customThemes")) {
                            AppDefaults.deserializeCustomThemes(o.optJSONArray("customThemes"))
                                .ifEmpty { currentSettings.customThemes }
                        } else {
                            currentSettings.customThemes
                        },
                        activeCustomThemeSlot = o.optInt("activeCustomThemeSlot", currentSettings.activeCustomThemeSlot ?: -1)
                            .takeIf { it in 0 until shree.lumenscan.model.CustomThemePreset.MAX_SLOTS }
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

    private fun serializeLibrary(docs: List<SavedDocument>): String {
        val arr = JSONArray()
        docs.forEach { arr.put(serializeDocument(it)) }
        return arr.toString()
    }

    private fun writeLibraryUnlocked(context: Context, docs: List<SavedDocument>) {
        writeTextAtomically(indexFile(context), serializeLibrary(docs), indexBackupFile(context))
    }

    private fun writeTextAtomically(target: File, content: String, backup: File?) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (backup != null && target.exists() && target.length() > 0L) {
            runCatching { target.copyTo(backup, overwrite = true) }
        }
        if (!tmp.renameTo(target)) {
            runCatching {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }.onFailure { err ->
                tmp.delete()
                throw err
            }
        }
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
        put("tags", JSONArray().apply {
            doc.tags.take(8).forEach { tag ->
                if (tag.isNotBlank()) put(tag.trim())
            }
        })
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
                    put("dewarpMode", p.dewarpMode.name)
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
            val parsedModes = mutableMapOf<String, shree.lumenscan.model.SegmentCurveMode>()
            val modesObj = m.optJSONObject("segmentModes")
            if (modesObj != null) {
                val keys = modesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = runCatching {
                        shree.lumenscan.model.SegmentCurveMode.valueOf(modesObj.optString(k))
                    }.getOrNull()
                    if (v != null && v != shree.lumenscan.model.SegmentCurveMode.AUTO) {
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
                dewarpMode = runCatching {
                    DewarpMode.valueOf(p.optString("dewarpMode", DewarpMode.AUTO.name))
                }.getOrDefault(DewarpMode.AUTO),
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
        val parsedTags = mutableListOf<String>()
        val tagsArr = obj.optJSONArray("tags")
        if (tagsArr != null) {
            for (ti in 0 until tagsArr.length()) {
                val t = tagsArr.optString(ti).trim()
                if (t.isNotEmpty()) parsedTags.add(t)
            }
        }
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
            ocrSearchText = obj.optString("ocrSearchText", ""),
            tags = parsedTags
        )
    }
}
