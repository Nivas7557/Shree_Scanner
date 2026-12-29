package shree.lumenscan.filemanager

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import shree.lumenscan.utils.FolderImportUtils
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ScanStorage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

//eng Filter tabs matching Google Drive & MEGA browser conventions.
enum class LocalFileFilter(val label: String) {
    ALL("All"),
    SCANS("Scans & Docs"),
    PDF("PDF"),
    IMAGES("Images")
}

//eng Sort modes for local directories and files.
enum class LocalFileSort(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Largest")
}

//eng Represents an item (folder or file) inside the in-built LumenScan File Manager.
data class LocalFsItem(
    val file: File,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
    val isPdf: Boolean,
    val isImage: Boolean,
    val childCount: Int = 0
) {
    val isImportableToScanner: Boolean
        get() = !isDirectory && (isPdf || isImage)
}

//eng Breadcrumb node for hierarchical folder jumping.
data class LocalBreadcrumb(
    val dir: File,
    val label: String
)

//eng Quick-jump shortcut pill for common scanner & device directories.
data class QuickLocationShortcut(
    val id: String,
    val label: String,
    val dir: File,
    val isPrimaryScannerRoot: Boolean = false
)

//eng Pure local filesystem engine for LumenScan's in-built GDrive/MEGA-style File Manager.
object LocalFileManagerEngine {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif")
    private val docExtensions = setOf("pdf", "txt", "csv", "json", "doc", "docx", "xls", "xlsx", "zip")

    //eng Bounded thumbnail cache (~12 MB max) for butter-smooth scrolling across 500+ files.
    private val thumbCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    //eng Resolves the best starting directory (DCIM/Camera/LumenScan if public, else app scans/sandbox).
    fun defaultStartDirectory(context: Context): File {
        if (ScanStorage.isUsingPublicStorage(context)) {
            val publicRoot = ScanStorage.publicStorageRoot(context)
            runCatching { if (!publicRoot.exists()) publicRoot.mkdirs() }
            if (publicRoot.exists() && publicRoot.isDirectory && publicRoot.canRead()) {
                return publicRoot
            }
        }
        val sandboxScans = File(context.filesDir, "scans").apply { mkdirs() }
        if (sandboxScans.exists() && sandboxScans.canRead()) {
            return sandboxScans
        }
        return Environment.getExternalStorageDirectory()
    }

    //eng Provides the safe ceiling root so Up/Breadcrumb cannot climb into unreadable Android system partitions.
    fun safeStorageCeiling(context: Context, currentDir: File): File {
        val extRoot = Environment.getExternalStorageDirectory()
        val extPath = runCatching { extRoot.canonicalPath }.getOrDefault(extRoot.absolutePath)
        val curPath = runCatching { currentDir.canonicalPath }.getOrDefault(currentDir.absolutePath)
        return if (curPath.startsWith(extPath)) {
            extRoot
        } else {
            File(context.filesDir, "scans").apply { mkdirs() }
        }
    }

    //eng Builds quick-access location pills matching GDrive/MEGA workspace navigation.
    fun buildQuickLocations(context: Context): List<QuickLocationShortcut> {
        val list = mutableListOf<QuickLocationShortcut>()
        val lumenDir = if (ScanStorage.isUsingPublicStorage(context)) {
            ScanStorage.publicStorageRoot(context)
        } else {
            File(context.filesDir, "scans").apply { mkdirs() }
        }
        list += QuickLocationShortcut(
            id = "lumenscan",
            label = "LumenScan",
            dir = lumenDir,
            isPrimaryScannerRoot = true
        )

        val extRoot = Environment.getExternalStorageDirectory()
        if (extRoot.exists() && extRoot.canRead()) {
            list += QuickLocationShortcut("internal", "Internal", extRoot)
        }
        val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        if (dcim.exists() && dcim.canRead()) {
            list += QuickLocationShortcut("dcim", "DCIM", dcim)
        }
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloads.exists() && downloads.canRead()) {
            list += QuickLocationShortcut("downloads", "Downloads", downloads)
        }
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        if (docs.exists() && docs.canRead()) {
            list += QuickLocationShortcut("documents", "Documents", docs)
        }
        val pics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (pics.exists() && pics.canRead()) {
            list += QuickLocationShortcut("pictures", "Pictures", pics)
        }
        return list
    }

    //eng Builds clickable breadcrumbs from storage ceiling down to currentDir.
    fun buildBreadcrumbs(context: Context, currentDir: File): List<LocalBreadcrumb> {
        val ceiling = safeStorageCeiling(context, currentDir)
        val ceilingPath = runCatching { ceiling.canonicalPath }.getOrDefault(ceiling.absolutePath)
        val ceilingLabel = if (ceilingPath == Environment.getExternalStorageDirectory().absolutePath) {
            "Internal"
        } else {
            "Sandbox"
        }
        val curPath = runCatching { currentDir.canonicalPath }.getOrDefault(currentDir.absolutePath)
        if (curPath == ceilingPath) {
            return listOf(LocalBreadcrumb(ceiling, ceilingLabel))
        }
        val rel = curPath.removePrefix(ceilingPath).trimStart(File.separatorChar)
        if (rel.isEmpty()) return listOf(LocalBreadcrumb(ceiling, ceilingLabel))

        val crumbs = mutableListOf(LocalBreadcrumb(ceiling, ceilingLabel))
        var running = ceiling
        rel.split(File.separatorChar).filter { it.isNotEmpty() }.forEach { part ->
            running = File(running, part)
            crumbs += LocalBreadcrumb(running, part)
        }
        return crumbs
    }

    //eng Lists directory entries filtered by type/query and sorted cleanly with folders first.
    fun listDirectory(
        dir: File,
        filter: LocalFileFilter,
        query: String,
        sort: LocalFileSort,
        showHidden: Boolean
    ): Pair<List<LocalFsItem>, List<LocalFsItem>> {
        val children = runCatching { dir.listFiles() }.getOrNull()?.toList().orEmpty()
        val q = query.trim().lowercase(Locale.US)

        val folders = mutableListOf<LocalFsItem>()
        val files = mutableListOf<LocalFsItem>()

        for (child in children) {
            val name = child.name
            if (!showHidden && name.startsWith(".")) continue
            if (q.isNotEmpty() && !name.lowercase(Locale.US).contains(q)) continue

            if (child.isDirectory) {
                folders += LocalFsItem(
                    file = child,
                    name = name,
                    path = child.absolutePath,
                    isDirectory = true,
                    sizeBytes = 0L,
                    lastModified = child.lastModified(),
                    extension = "",
                    isPdf = false,
                    isImage = false,
                    childCount = -1
                )
            } else if (child.isFile) {
                val ext = child.extension.lowercase(Locale.US)
                val isPdf = ext == "pdf"
                val isImg = ext in imageExtensions
                val isDoc = isPdf || isImg || ext in docExtensions

                val matchesFilter = when (filter) {
                    LocalFileFilter.ALL -> true
                    LocalFileFilter.SCANS -> isDoc
                    LocalFileFilter.PDF -> isPdf
                    LocalFileFilter.IMAGES -> isImg
                }
                if (!matchesFilter) continue

                files += LocalFsItem(
                    file = child,
                    name = name,
                    path = child.absolutePath,
                    isDirectory = false,
                    sizeBytes = child.length(),
                    lastModified = child.lastModified(),
                    extension = ext,
                    isPdf = isPdf,
                    isImage = isImg
                )
            }
        }

        val sortedFolders = when (sort) {
            LocalFileSort.DATE_DESC -> folders.sortedByDescending { it.lastModified }
            LocalFileSort.NAME_ASC -> folders.sortedBy { it.name.lowercase(Locale.US) }
            LocalFileSort.SIZE_DESC -> folders.sortedByDescending { it.childCount }
        }
        val sortedFiles = when (sort) {
            LocalFileSort.DATE_DESC -> files.sortedByDescending { it.lastModified }
            LocalFileSort.NAME_ASC -> files.sortedBy { it.name.lowercase(Locale.US) }
            LocalFileSort.SIZE_DESC -> files.sortedByDescending { it.sizeBytes }
        }
        return sortedFolders to sortedFiles
    }

    private val thumbnailSemaphore = java.util.concurrent.Semaphore(2)

    //eng Loads cached image or first-page PDF thumbnail off the main thread with bounded concurrency.
    fun loadThumbnail(file: File, targetPx: Int = 200): Bitmap? {
        if (!file.exists() || !file.isFile) return null
        val key = "${file.absolutePath}_${file.lastModified()}_$targetPx"
        thumbCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
            thumbCache.remove(key)
        }
        val ext = file.extension.lowercase(Locale.US)
        thumbnailSemaphore.acquire()
        val bmp = try {
            thumbCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return cached
            }
            runCatching {
                when {
                    ext == "pdf" -> renderPdfPage(file, 0, targetPx)
                    ext in imageExtensions -> decodeSampledImageWithExif(file, targetPx)
                    else -> null
                }
            }.getOrNull()
        } finally {
            thumbnailSemaphore.release()
        }
        if (bmp != null) {
            thumbCache.put(key, bmp)
        }
        return bmp
    }

    //eng Renders a PDF page safely into a crisp bitmap for thumbnails or built-in preview.
    fun renderPdfPage(file: File, pageIndex: Int, targetLongestPx: Int = 1400): Bitmap? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@runCatching null
                    renderer.openPage(pageIndex).use { page ->
                        val longest = maxOf(page.width, page.height).coerceAtLeast(1)
                        val scale = (targetLongestPx.toFloat() / longest).coerceIn(0.2f, 2.5f)
                        val w = (page.width * scale).toInt().coerceAtLeast(48)
                        val h = (page.height * scale).toInt().coerceAtLeast(48)
                        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(out)
                            canvas.drawColor(Color.WHITE)
                            page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out
                        } catch (t: Throwable) {
                            out.recycle()
                            throw t
                        }
                    }
                }
            }
        }.getOrNull()
    }

    fun getPdfPageCount(file: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(0)
    }

    //eng Decodes an image thumbnail or preview with full 8-state EXIF orientation normalization.
    fun decodeSampledImageWithExif(file: File, targetLongestPx: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val longest = maxOf(opts.outWidth, opts.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (sample < 64 && longest / (sample * 2) >= targetLongestPx) sample *= 2
        var raw: Bitmap? = null
        var attempt = 0
        while (raw == null && attempt < 4) {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            raw = try {
                BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            } catch (_: OutOfMemoryError) {
                sample = (sample * 2).coerceAtMost(64)
                null
            }
            attempt++
        }
        if (raw == null) return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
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
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return raw
        }
        return try {
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            raw
        }
    }

    //eng Creates a new subfolder safely without overwriting an existing folder or escaping the parent.
    fun createFolder(parentDir: File, rawName: String): Result<File> {
        val clean = sanitizeFileName(rawName)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Enter a valid folder name"))
        val target = File(parentDir, clean)
        if (target.exists()) return Result.failure(IllegalStateException("\"$clean\" already exists"))
        return if (target.mkdirs()) Result.success(target)
        else Result.failure(IllegalStateException("Storage write permission required here"))
    }

    //eng Renames a file or folder safely with validation.
    fun renameEntry(target: File, rawNewName: String): Result<File> {
        val clean = sanitizeFileName(rawNewName)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Enter a valid name"))
        val parent = target.parentFile ?: return Result.failure(IllegalStateException("Invalid parent folder"))
        val dest = File(parent, clean)
        if (dest.absolutePath == target.absolutePath) return Result.success(target)
        if (dest.exists()) return Result.failure(IllegalStateException("\"$clean\" already exists"))
        return if (target.renameTo(dest)) Result.success(dest)
        else Result.failure(IllegalStateException("Could not rename \"${target.name}\""))
    }

    //eng Deletes files or folders safely (supports recursive folder delete while protecting storage root).
    fun deleteEntries(context: Context, entries: List<File>): Int {
        val extRoot = runCatching { Environment.getExternalStorageDirectory().canonicalPath }.getOrDefault("")
        val sandboxRoot = runCatching { File(context.filesDir, "scans").canonicalPath }.getOrDefault("")
        var deleted = 0
        for (entry in entries) {
            val canon = runCatching { entry.canonicalPath }.getOrDefault(entry.absolutePath)
            if (canon == extRoot || canon == sandboxRoot || canon == "/") continue
            val ok = if (entry.isDirectory) entry.deleteRecursively() else entry.delete()
            if (ok) deleted++
        }
        return deleted
    }

    //eng Moves or copies selected files/folders into targetDir with collision-safe naming.
    fun transferEntries(entries: List<File>, targetDir: File, isMove: Boolean): Int {
        if (!targetDir.exists() || !targetDir.isDirectory) return 0
        val targetCanon = runCatching { targetDir.canonicalPath }.getOrDefault(targetDir.absolutePath)
        var count = 0
        for (src in entries) {
            val srcCanon = runCatching { src.canonicalPath }.getOrDefault(src.absolutePath)
            if (src.isDirectory && (targetCanon == srcCanon || targetCanon.startsWith("$srcCanon/"))) continue
            if (src.parentFile?.let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) } == targetCanon && isMove) {
                continue
            }
            val dest = uniqueDestFile(targetDir, src.name)
            val ok = if (isMove) {
                src.renameTo(dest) || (copyRecursively(src, dest) && src.deleteRecursively())
            } else {
                copyRecursively(src, dest)
            }
            if (ok) count++
        }
        return count
    }

    private fun copyRecursively(src: File, dest: File): Boolean {
        return runCatching {
            if (src.isDirectory) {
                dest.mkdirs()
                src.listFiles()?.forEach { child ->
                    if (!copyRecursively(child, File(dest, child.name))) return false
                }
                true
            } else {
                FileInputStream(src).use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun uniqueDestFile(dir: File, originalName: String): File {
        var candidate = File(dir, originalName)
        if (!candidate.exists()) return candidate
        val base = originalName.substringBeforeLast('.', originalName)
        val ext = originalName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty() && base != originalName) "${base}_$idx.$ext" else "${originalName}_$idx"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }

    //eng Resolves a FileProvider content:// URI (copying into cache/exports if file sits outside FileProvider roots).
    fun toShareableContentUri(context: Context, file: File): Uri? {
        val authority = "${context.packageName}.fileprovider"
        runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull()?.let { return it }
        return runCatching {
            val bridgeDir = File(ScanStorage.exportCacheDir(context), "fm_bridge").apply { mkdirs() }
            val staged = File(bridgeDir, file.name)
            FileInputStream(file).use { input ->
                FileOutputStream(staged).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            FileProvider.getUriForFile(context, authority, staged)
        }.getOrNull()
    }

    //eng Shares one or more files using Android's system share sheet.
    fun shareFiles(context: Context, files: List<File>): Boolean {
        val valid = files.filter { it.exists() && it.isFile }
        if (valid.isEmpty()) return false
        val uris = ArrayList<Uri>(valid.size)
        valid.forEach { file -> toShareableContentUri(context, file)?.let(uris::add) }
        if (uris.isEmpty()) return false

        val intent = if (uris.size == 1) {
            val mime = guessMime(valid.first().name)
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Share ${valid.size} file(s)"))
            true
        }.getOrDefault(false)
    }

    //eng Imports selected PDF/image files directly into LumenScan via MainActivity.onNewIntent (zero edits to MainActivity.kt!).
    fun importFilesIntoLumenScan(context: Context, files: List<File>): Boolean {
        val importable = files.filter {
            it.exists() && it.isFile && (it.extension.equals("pdf", true) || it.extension.lowercase(Locale.US) in imageExtensions)
        }
        if (importable.isEmpty()) return false

        val uris = ArrayList<Uri>(importable.size)
        importable.forEach { file -> toShareableContentUri(context, file)?.let(uris::add) }
        if (uris.isEmpty()) return false

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = guessMime(importable.first().name)
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.setClassName(context.packageName, "shree.lumenscan.MainActivity")
        intent.addFlags(
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    //eng Checks if the user currently has All-Files access when navigating outside the app sandbox.
    fun needsAllFilesBanner(context: Context, currentDir: File): Boolean {
        val extRoot = Environment.getExternalStorageDirectory().absolutePath
        return currentDir.absolutePath.startsWith(extRoot) && !FolderImportUtils.hasAllFilesAccess(context)
    }

    fun formatBytesCompact(bytes: Long): String = PdfUtils.formatBytes(bytes)

    fun guessMime(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "jpg", "jpeg" -> "image/jpeg"
            "txt" -> "text/plain"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.trim().replace(Regex("[/\\\\:*?\"<>|\\n\\r]"), "").trim()
    }
}
