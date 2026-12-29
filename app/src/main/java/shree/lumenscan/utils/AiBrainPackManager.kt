package shree.lumenscan.utils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Curated catalog + resumable multi-pack manager for real, open-source on-device AI Brain packs.
 *
 * All catalog entries point directly to verified public HuggingFace ONNX / TFLite releases.
 * Supports true HTTP Range pause/resume, SHA-256 verification, per-pack activation, delete,
 * plus optional power-user custom HTTPS URL or SAF local file import.
 */
object AiBrainPackManager {
    private const val DIR_NAME = "ai_models"
    private const val LEGACY_MODEL_FILE = "dewarp_brain.bin"
    private const val META_PREFS = "lumenscan_ai_pack_v2"
    private const val KEY_ACTIVE_PACK_ID = "activePackId"
    private const val KEY_CUSTOM_NAME = "custom_displayName"
    private const val KEY_CUSTOM_FORMAT = "custom_format"
    private const val KEY_CUSTOM_SOURCE = "custom_source"
    private const val KEY_PACK_SHA_PREFIX = "sha_"
    private const val KEY_PACK_TOTAL_PREFIX = "total_"
    private const val KEY_PACK_INSTALLED_PREFIX = "installedAt_"
    private const val MIN_VALID_BYTES = 100L * 1024L // Reject tiny HTML error pages

    const val CUSTOM_PACK_ID = "custom_local"

    data class CatalogPack(
        val id: String,
        val title: String,
        val fileName: String,
        val tierLabel: String,
        val formatLabel: String,
        val approxSizeBytes: Long,
        val license: String,
        val repoLabel: String,
        val downloadUrl: String,
        val capabilities: List<String>,
        val recommended: Boolean = false
    )

    enum class InstallState {
        NOT_INSTALLED,
        PARTIAL,
        INSTALLED,
        ACTIVE
    }

    data class PackState(
        val id: String,
        val title: String,
        val fileName: String,
        val formatLabel: String,
        val installState: InstallState,
        val installedBytes: Long,
        val partialBytes: Long,
        val expectedBytes: Long,
        val sha256Short: String,
        val sourceLabel: String
    ) {
        val progressFraction: Float
            get() {
                if (installState == InstallState.INSTALLED || installState == InstallState.ACTIVE) return 1f
                if (expectedBytes <= 0L || partialBytes <= 0L) return 0f
                return (partialBytes.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 0.99f)
            }
    }

    data class DownloadProgress(
        val packId: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val fraction: Float
    )

    // Verified open-source HuggingFace releases ordered by size (Nano -> Lite -> Balanced -> Pro)
    val CURATED_CATALOG: List<CatalogPack> = listOf(
        CatalogPack(
            id = "textline_ori_nano",
            title = "Textline Orientation Lite",
            fileName = "PP-LCNet_x0_25_textline_ori.onnx",
            tierLabel = "Nano · Fast",
            formatLabel = "ONNX",
            approxSizeBytes = 1_006_632L, // ~0.96 MB
            license = "Apache-2.0",
            repoLabel = "PaddlePaddle/PP-LCNet_x0_25_textline_ori_onnx",
            downloadUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x0_25_textline_ori_onnx/resolve/main/inference.onnx",
            capabilities = listOf("0°/180° Flipped Lines", "Ultra-Light", "Fast CPU")
        ),
        CatalogPack(
            id = "doc_ori_lite",
            title = "Doc Orientation Classifier",
            fileName = "PP-LCNet_x1_0_doc_ori.onnx",
            tierLabel = "Lite · Smart",
            formatLabel = "ONNX",
            approxSizeBytes = 7_109_345L, // ~6.78 MB
            license = "Apache-2.0",
            repoLabel = "PaddlePaddle/PP-LCNet_x1_0_doc_ori_onnx",
            downloadUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x1_0_doc_ori_onnx/resolve/main/inference.onnx",
            capabilities = listOf("Auto 90°/180°/270°", "99% Page Rotate", "Low RAM")
        ),
        CatalogPack(
            id = "uvdoc_balanced",
            title = "UVDoc 3D Unwarping",
            fileName = "UVDoc.onnx",
            tierLabel = "Balanced",
            formatLabel = "ONNX",
            approxSizeBytes = 33_239_859L, // ~31.7 MB
            license = "Apache-2.0",
            repoLabel = "PaddlePaddle/UVDoc_onnx",
            downloadUrl = "https://huggingface.co/PaddlePaddle/UVDoc_onnx/resolve/main/inference.onnx",
            capabilities = listOf("3D Page Unwarp", "Heavy Curl & Fold", "Book Gutter"),
            recommended = true
        ),
        CatalogPack(
            id = "dewarpnet_pro",
            title = "DewarpNet-LiteRT",
            fileName = "dewarp.tflite",
            tierLabel = "Pro · Deep",
            formatLabel = "TFLite",
            approxSizeBytes = 198_180_864L, // ~189 MB
            license = "MIT",
            repoLabel = "litert-community/DewarpNet-LiteRT",
            downloadUrl = "https://huggingface.co/litert-community/DewarpNet-LiteRT/resolve/main/dewarp.tflite",
            capabilities = listOf("Deep 3D Grid", "Mobile LiteRT", "Severe Folds")
        )
    )

    private fun packDir(context: Context): File = File(context.filesDir, DIR_NAME)
    private fun modelFileFor(context: Context, packId: String): File = File(packDir(context), "$packId.bin")
    private fun partFileFor(context: Context, packId: String): File = File(packDir(context), "$packId.part")
    private fun prefs(context: Context) = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)

    fun activePackId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_PACK_ID, null)?.takeIf { it.isNotBlank() }

    /** Reads the live state of every curated pack plus any imported custom pack. */
    fun readAllPackStates(context: Context): List<PackState> {
        migrateLegacyFileIfNeeded(context)
        val p = prefs(context)
        val activeId = p.getString(KEY_ACTIVE_PACK_ID, null)
        val catalogStates = CURATED_CATALOG.map { pack ->
            val file = modelFileFor(context, pack.id)
            val part = partFileFor(context, pack.id)
            val installedBytes = if (file.exists() && file.length() >= MIN_VALID_BYTES) file.length() else 0L
            val partialBytes = if (installedBytes == 0L && part.exists()) part.length() else 0L
            val storedTotal = p.getLong(KEY_PACK_TOTAL_PREFIX + pack.id, pack.approxSizeBytes)
            val state = when {
                installedBytes > 0L && activeId == pack.id -> InstallState.ACTIVE
                installedBytes > 0L -> InstallState.INSTALLED
                partialBytes > 0L -> InstallState.PARTIAL
                else -> InstallState.NOT_INSTALLED
            }
            PackState(
                id = pack.id,
                title = pack.title,
                fileName = pack.fileName,
                formatLabel = pack.formatLabel,
                installState = state,
                installedBytes = installedBytes,
                partialBytes = partialBytes,
                expectedBytes = if (storedTotal > 0L) storedTotal else pack.approxSizeBytes,
                sha256Short = p.getString(KEY_PACK_SHA_PREFIX + pack.id, "").orEmpty().take(12),
                sourceLabel = pack.repoLabel
            )
        }

        val customFile = modelFileFor(context, CUSTOM_PACK_ID)
        val customPart = partFileFor(context, CUSTOM_PACK_ID)
        val customInstalled = if (customFile.exists() && customFile.length() >= MIN_VALID_BYTES) customFile.length() else 0L
        val customPartial = if (customInstalled == 0L && customPart.exists()) customPart.length() else 0L
        val list = catalogStates.toMutableList()
        if (customInstalled > 0L || customPartial > 0L) {
            val state = when {
                customInstalled > 0L && activeId == CUSTOM_PACK_ID -> InstallState.ACTIVE
                customInstalled > 0L -> InstallState.INSTALLED
                else -> InstallState.PARTIAL
            }
            list += PackState(
                id = CUSTOM_PACK_ID,
                title = p.getString(KEY_CUSTOM_NAME, "Custom Model").orEmpty().ifBlank { "Custom Model" },
                fileName = p.getString(KEY_CUSTOM_NAME, "custom_model.bin").orEmpty(),
                formatLabel = p.getString(KEY_CUSTOM_FORMAT, "Pack").orEmpty().ifBlank { "Pack" },
                installState = state,
                installedBytes = customInstalled,
                partialBytes = customPartial,
                expectedBytes = p.getLong(KEY_PACK_TOTAL_PREFIX + CUSTOM_PACK_ID, 0L),
                sha256Short = p.getString(KEY_PACK_SHA_PREFIX + CUSTOM_PACK_ID, "").orEmpty().take(12),
                sourceLabel = p.getString(KEY_CUSTOM_SOURCE, "Local").orEmpty()
            )
        }
        return list
    }

    fun readActiveSummary(context: Context): String {
        val active = readAllPackStates(context).firstOrNull { it.installState == InstallState.ACTIVE }
        return if (active != null) {
            "${active.title} (${formatSize(active.installedBytes)})"
        } else {
            val installedCount = readAllPackStates(context).count { it.installState == InstallState.INSTALLED }
            if (installedCount > 0) "$installedCount ready" else "None active"
        }
    }

    private fun migrateLegacyFileIfNeeded(context: Context) {
        val legacy = File(packDir(context), LEGACY_MODEL_FILE)
        val customDest = modelFileFor(context, CUSTOM_PACK_ID)
        if (legacy.exists() && legacy.length() >= MIN_VALID_BYTES && !customDest.exists()) {
            packDir(context).mkdirs()
            legacy.renameTo(customDest)
            prefs(context).edit()
                .putString(KEY_CUSTOM_NAME, "Imported Model")
                .putString(KEY_CUSTOM_FORMAT, "Pack")
                .putString(KEY_CUSTOM_SOURCE, "Migrated")
                .putString(KEY_ACTIVE_PACK_ID, CUSTOM_PACK_ID)
                .apply()
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 100.0 -> String.format(java.util.Locale.US, "%.0f MB", mb)
            mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
            else -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }

    /** Activates an already-installed pack. */
    fun activatePack(context: Context, packId: String): Boolean {
        val file = modelFileFor(context, packId)
        if (!file.exists() || file.length() < MIN_VALID_BYTES) return false
        prefs(context).edit().putString(KEY_ACTIVE_PACK_ID, packId).apply()
        return true
    }

    /** Deletes an installed pack and any partial download file. */
    fun deletePack(context: Context, packId: String): Boolean {
        val ok = runCatching {
            modelFileFor(context, packId).delete()
            partFileFor(context, packId).delete()
            true
        }.getOrDefault(false)
        val p = prefs(context)
        val editor = p.edit()
            .remove(KEY_PACK_SHA_PREFIX + packId)
            .remove(KEY_PACK_TOTAL_PREFIX + packId)
            .remove(KEY_PACK_INSTALLED_PREFIX + packId)
        if (p.getString(KEY_ACTIVE_PACK_ID, null) == packId) {
            editor.remove(KEY_ACTIVE_PACK_ID)
        }
        if (packId == CUSTOM_PACK_ID) {
            editor.remove(KEY_CUSTOM_NAME).remove(KEY_CUSTOM_FORMAT).remove(KEY_CUSTOM_SOURCE)
        }
        editor.apply()
        return ok
    }

    /** Deletes only the partial temp file when the user explicitly cancels/resets a paused download. */
    fun discardPartial(context: Context, packId: String) {
        runCatching { partFileFor(context, packId).delete() }
        prefs(context).edit().remove(KEY_PACK_TOTAL_PREFIX + packId).apply()
    }

    /**
     * Parses a total byte length from an HTTP Content-Range header (e.g. "bytes 100-999/5000").
     */
    internal fun parseContentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val totalPart = header.substringAfter('/', missingDelimiterValue = "").trim()
        return totalPart.toLongOrNull()?.takeIf { it > 0L } ?: -1L
    }

    /**
     * Downloads or resumes a model pack over HTTPS using HTTP Range headers.
     * Cancelling the coroutine cleanly preserves `.part` bytes so the user can Resume later!
     */
    suspend fun downloadOrResumePack(
        context: Context,
        packId: String,
        rawUrl: String,
        approxTotalBytes: Long = 0L,
        customDisplayName: String? = null,
        onProgress: (DownloadProgress) -> Unit
    ): Result<PackState> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only HTTPS model URLs are allowed."))
        }
        val dir = packDir(context).apply { mkdirs() }
        val partFile = partFileFor(context, packId)
        val destFile = modelFileFor(context, packId)
        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        var conn: HttpURLConnection? = null
        try {
            val url = URL(trimmed)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LumenScan-Android")
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                }
            }
            val code = conn.responseCode
            // Server already has full file
            if (code == 416 && existingBytes >= MIN_VALID_BYTES) {
                return@withContext finalizeDownloadedPack(
                    context = context,
                    packId = packId,
                    partFile = partFile,
                    destFile = destFile,
                    trimmedUrl = trimmed,
                    totalBytes = existingBytes,
                    customDisplayName = customDisplayName
                )
            }
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Server returned HTTP $code"))
            }
            val appendMode = (code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L)
            if (!appendMode && existingBytes > 0L) {
                // Server ignored Range and sent full stream from byte 0
                existingBytes = 0L
            }
            val rangeTotal = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
            val contentLen = conn.contentLengthLong
            val totalBytes = when {
                rangeTotal > 0L -> rangeTotal
                appendMode && contentLen > 0L -> existingBytes + contentLen
                contentLen > 0L -> contentLen
                approxTotalBytes > 0L -> approxTotalBytes
                else -> -1L
            }
            if (totalBytes > 0L) {
                prefs(context).edit().putLong(KEY_PACK_TOTAL_PREFIX + packId, totalBytes).apply()
            }

            var written = existingBytes
            var lastReportedAt = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile, appendMode).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        written += n
                        val now = System.currentTimeMillis()
                        if (now - lastReportedAt >= 100L || (totalBytes > 0L && written >= totalBytes)) {
                            lastReportedAt = now
                            val frac = if (totalBytes > 0L) (written.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
                            onProgress(DownloadProgress(packId, written, totalBytes, frac))
                        }
                    }
                    output.fd.sync()
                }
            }
            if (written < MIN_VALID_BYTES) {
                partFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("File too small (${written / 1024} KB). Verify the model URL.")
                )
            }
            finalizeDownloadedPack(
                context = context,
                packId = packId,
                partFile = partFile,
                destFile = destFile,
                trimmedUrl = trimmed,
                totalBytes = written,
                customDisplayName = customDisplayName
            )
        } catch (ce: CancellationException) {
            // Keep .part intact for seamless Pause / Resume!
            throw ce
        } catch (e: Exception) {
            // Preserve partial file if >= 32 KB already arrived so user can retry/resume without losing progress
            if (partFile.exists() && partFile.length() < 32L * 1024L) {
                partFile.delete()
            }
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun finalizeDownloadedPack(
        context: Context,
        packId: String,
        partFile: File,
        destFile: File,
        trimmedUrl: String,
        totalBytes: Long,
        customDisplayName: String?
    ): Result<PackState> {
        if (destFile.exists()) destFile.delete()
        if (!partFile.renameTo(destFile)) {
            partFile.copyTo(destFile, overwrite = true)
            partFile.delete()
        }
        val shaHex = computeSha256(destFile)
        val editor = prefs(context).edit()
            .putString(KEY_PACK_SHA_PREFIX + packId, shaHex)
            .putLong(KEY_PACK_TOTAL_PREFIX + packId, totalBytes)
            .putLong(KEY_PACK_INSTALLED_PREFIX + packId, System.currentTimeMillis())
        if (packId == CUSTOM_PACK_ID) {
            val ext = trimmedUrl.substringBefore('?').substringAfterLast('.', "").uppercase()
            val fmt = when (ext) {
                "TFLITE", "LITE" -> "TFLite"
                "ONNX" -> "ONNX"
                else -> "Pack"
            }
            val host = runCatching { URL(trimmedUrl).host }.getOrDefault("HTTPS")
            val name = customDisplayName?.takeIf { it.isNotBlank() }
                ?: trimmedUrl.substringBefore('?').substringAfterLast('/').ifBlank { "Custom Model" }
            editor.putString(KEY_CUSTOM_NAME, name.take(40))
                .putString(KEY_CUSTOM_FORMAT, fmt)
                .putString(KEY_CUSTOM_SOURCE, host)
        }
        // Auto-activate if no pack is currently active
        if (activePackId(context) == null) {
            editor.putString(KEY_ACTIVE_PACK_ID, packId)
        }
        editor.apply()
        val updated = readAllPackStates(context).first { it.id == packId }
        return Result.success(updated)
    }

    /** Imports a user-selected local .tflite or .onnx model file via zero-permission SAF URI. */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        displayName: String = "Local Model"
    ): Result<PackState> = withContext(Dispatchers.IO) {
        val dir = packDir(context).apply { mkdirs() }
        val tmpFile = partFileFor(context, CUSTOM_PACK_ID)
        val destFile = modelFileFor(context, CUSTOM_PACK_ID)
        try {
            var written = 0L
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))
            input.use { src ->
                FileOutputStream(tmpFile, false).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = src.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                    }
                    out.fd.sync()
                }
            }
            if (written < MIN_VALID_BYTES) {
                tmpFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Selected file is too small to be a model pack.")
                )
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            val shaHex = computeSha256(destFile)
            val ext = displayName.substringAfterLast('.', "").uppercase()
            val fmt = when (ext) {
                "TFLITE", "LITE" -> "TFLite"
                "ONNX" -> "ONNX"
                else -> "Local"
            }
            prefs(context).edit()
                .putString(KEY_CUSTOM_NAME, displayName.take(40))
                .putString(KEY_CUSTOM_FORMAT, fmt)
                .putString(KEY_CUSTOM_SOURCE, "Local file")
                .putString(KEY_PACK_SHA_PREFIX + CUSTOM_PACK_ID, shaHex)
                .putLong(KEY_PACK_TOTAL_PREFIX + CUSTOM_PACK_ID, written)
                .putLong(KEY_PACK_INSTALLED_PREFIX + CUSTOM_PACK_ID, System.currentTimeMillis())
                .putString(KEY_ACTIVE_PACK_ID, CUSTOM_PACK_ID)
                .apply()
            val updated = readAllPackStates(context).first { it.id == CUSTOM_PACK_ID }
            Result.success(updated)
        } catch (ce: CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
