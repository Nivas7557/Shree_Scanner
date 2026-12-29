package shree.lumenscan.utils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Manages the optional on-device "AI Brain Pack" (quantized .tflite / .onnx document unwarping
 * model file) stored privately inside app filesDir/ai_models/.
 *
 * Strictly zero fake downloads or mock models: users can either provide a verified HTTPS release
 * URL (e.g. a hosted UVDoc/DocTr-tiny .tflite or .onnx pack) or import a local model file directly.
 */
object AiBrainPackManager {
    private const val DIR_NAME = "ai_models"
    private const val MODEL_FILE_NAME = "dewarp_brain.bin"
    private const val TEMP_FILE_NAME = "dewarp_brain.part"
    private const val META_PREFS = "lumenscan_ai_pack"
    private const val KEY_SOURCE_LABEL = "sourceLabel"
    private const val KEY_SHA256 = "sha256"
    private const val KEY_FORMAT = "format"
    private const val KEY_INSTALLED_AT = "installedAt"
    private const val MIN_VALID_BYTES = 100L * 1024L // Reject HTML error pages (<100 KB)

    data class PackStatus(
        val installed: Boolean,
        val sizeBytes: Long,
        val formatLabel: String,
        val sourceLabel: String,
        val sha256Short: String,
        val installedAtMillis: Long
    )

    private fun packDir(context: Context): File = File(context.filesDir, DIR_NAME)
    fun modelFile(context: Context): File = File(packDir(context), MODEL_FILE_NAME)

    fun readStatus(context: Context): PackStatus {
        val file = modelFile(context)
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        val exists = file.exists() && file.length() >= MIN_VALID_BYTES
        return PackStatus(
            installed = exists,
            sizeBytes = if (exists) file.length() else 0L,
            formatLabel = if (exists) prefs.getString(KEY_FORMAT, "Model").orEmpty() else "",
            sourceLabel = if (exists) prefs.getString(KEY_SOURCE_LABEL, "Local").orEmpty() else "",
            sha256Short = if (exists) prefs.getString(KEY_SHA256, "").orEmpty().take(12) else "",
            installedAtMillis = if (exists) prefs.getLong(KEY_INSTALLED_AT, 0L) else 0L
        )
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
        else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }

    fun deletePack(context: Context): Boolean {
        val dir = packDir(context)
        val ok = runCatching {
            File(dir, MODEL_FILE_NAME).delete()
            File(dir, TEMP_FILE_NAME).delete()
            true
        }.getOrDefault(false)
        context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        return ok
    }

    /** Downloads a real model file over HTTPS with progress callbacks and SHA-256 checksum. */
    suspend fun downloadFromUrl(
        context: Context,
        rawUrl: String,
        onProgress: (Float) -> Unit
    ): Result<PackStatus> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only HTTPS model URLs are allowed."))
        }
        val dir = packDir(context).apply { mkdirs() }
        val tmpFile = File(dir, TEMP_FILE_NAME)
        val destFile = modelFile(context)
        var conn: HttpURLConnection? = null
        try {
            val url = URL(trimmed)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LumenScan-Android")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Server returned HTTP $code"))
            }
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        written += n
                        if (total > 0L) {
                            onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.fd.sync()
                }
            }
            if (written < MIN_VALID_BYTES) {
                tmpFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("File too small (${written / 1024} KB). Verify the direct model URL.")
                )
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val ext = trimmed.substringBefore('?').substringAfterLast('.', "").uppercase()
            val format = when (ext) {
                "TFLITE", "LITE" -> "TFLite"
                "ONNX" -> "ONNX"
                else -> "Pack"
            }
            val host = runCatching { URL(trimmed).host }.getOrDefault("HTTPS")
            context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_FORMAT, format)
                .putString(KEY_SOURCE_LABEL, host)
                .putString(KEY_SHA256, shaHex)
                .putLong(KEY_INSTALLED_AT, System.currentTimeMillis())
                .apply()
            Result.success(readStatus(context))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /** Imports a user-selected local .tflite or .onnx model file via zero-permission SAF URI. */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        displayName: String = "Local Model"
    ): Result<PackStatus> = withContext(Dispatchers.IO) {
        val dir = packDir(context).apply { mkdirs() }
        val tmpFile = File(dir, TEMP_FILE_NAME)
        val destFile = modelFile(context)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))
            input.use { src ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = src.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        written += n
                    }
                    out.fd.sync()
                }
            }
            if (written < MIN_VALID_BYTES) {
                tmpFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Selected file is too small to be a dewarp model.")
                )
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val ext = displayName.substringAfterLast('.', "").uppercase()
            val format = when (ext) {
                "TFLITE", "LITE" -> "TFLite"
                "ONNX" -> "ONNX"
                else -> "Local"
            }
            context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_FORMAT, format)
                .putString(KEY_SOURCE_LABEL, displayName.take(36))
                .putString(KEY_SHA256, shaHex)
                .putLong(KEY_INSTALLED_AT, System.currentTimeMillis())
                .apply()
            Result.success(readStatus(context))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        }
    }
}
