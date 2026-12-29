package shree.lumenscan.drive

import android.accounts.Account
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.common.api.Scope
import shree.lumenscan.model.DriveFileItem
import shree.lumenscan.utils.AppConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

data class DriveAccountInfo(
    val email: String,
    val displayName: String? = null
)

object GoogleDriveService {
    private const val DRIVE_API = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_API = "https://www.googleapis.com/upload/drive/v3"
    private const val FOLDER_NAME = AppConstants.DEFAULT_FALLBACK_NAME

    // Non-sensitive drive.file scope only: 100% free for unlimited public users (zero CASA security audit)
    const val OAUTH_SCOPE_STRING = "oauth2:https://www.googleapis.com/auth/drive.file"

    val SCOPES = listOf(
        Scope("https://www.googleapis.com/auth/drive.file")
    )

    fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(SCOPES)
            .build()

    /**
     * Requests a Google Drive OAuth2 access token for a specific Google account email.
     * Must be called on a background thread. Throws UserRecoverableAuthException when user consent UI is needed.
     */
    suspend fun getTokenForEmail(context: Context, email: String): String = withContext(Dispatchers.IO) {
        val account = Account(email.trim(), "com.google")
        GoogleAuthUtil.getToken(context, account, OAUTH_SCOPE_STRING)
    }

    /**
     * Silently refreshes an expired Google Drive OAuth2 token for a remembered account without forcing re-login.
     * Returns null if interactive consent is required again.
     */
    suspend fun silentRefreshToken(
        context: Context,
        email: String,
        staleToken: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@")) return@withContext null
        runCatching {
            if (!staleToken.isNullOrBlank()) {
                runCatching { GoogleAuthUtil.clearToken(context, staleToken) }
            }
            val account = Account(cleanEmail, "com.google")
            GoogleAuthUtil.getToken(context, account, OAUTH_SCOPE_STRING)
        }.getOrNull()
    }

    /**
     * Verifies an access token and fetches the connected Google account email and display name.
     */
    suspend fun fetchAccountInfo(token: String): DriveAccountInfo = withContext(Dispatchers.IO) {
        val fields = URLEncoder.encode("user(emailAddress,displayName)", "UTF-8")
        val json = requestJson(
            url = "$DRIVE_API/about?fields=$fields",
            token = token,
            method = "GET"
        )
        val user = json.optJSONObject("user")
        val email = user?.optString("emailAddress").orEmpty().ifBlank { "Google Drive Account" }
        val name = user?.optString("displayName").orEmpty().ifBlank { null }
        DriveAccountInfo(email = email, displayName = name)
    }

    /**
     * Reads this installed APK's signing certificate SHA-1 fingerprint (useful for Android OAuth setup).
     */
    fun getAppSigningSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            if (signingInfo == null) null
            else if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { byte -> String.format(Locale.US, "%02X", byte) }
    }.getOrNull()

    suspend fun ensureLumenScanFolder(token: String): String = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(
            "name='$FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false",
            "UTF-8"
        )
        val searchJson = requestJson(
            url = "$DRIVE_API/files?q=$query&fields=files(id,name)&spaces=drive",
            token = token,
            method = "GET"
        )
        val files = searchJson.optJSONArray("files")
        if (files != null && files.length() > 0) {
            return@withContext files.getJSONObject(0).getString("id")
        }

        val body = JSONObject().apply {
            put("name", FOLDER_NAME)
            put("mimeType", "application/vnd.google-apps.folder")
        }.toString()

        val created = requestJson(
            url = "$DRIVE_API/files?fields=id,name",
            token = token,
            method = "POST",
            jsonBody = body
        )
        created.getString("id")
    }

    const val BACKUPS_FOLDER_NAME = "Backups"

    private const val FOLDER_MIME = "application/vnd.google-apps.folder"

    suspend fun ensureBackupsFolder(token: String): String = withContext(Dispatchers.IO) {
        val parentId = ensureLumenScanFolder(token)
        val query = URLEncoder.encode(
            "name='$BACKUPS_FOLDER_NAME' and mimeType='$FOLDER_MIME' and '$parentId' in parents and trashed=false",
            "UTF-8"
        )
        val searchJson = requestJson(
            url = "$DRIVE_API/files?q=$query&fields=files(id,name)&spaces=drive",
            token = token,
            method = "GET"
        )
        val files = searchJson.optJSONArray("files")
        if (files != null && files.length() > 0) {
            return@withContext files.getJSONObject(0).getString("id")
        }

        val body = JSONObject().apply {
            put("name", BACKUPS_FOLDER_NAME)
            put("mimeType", FOLDER_MIME)
            put("parents", org.json.JSONArray().put(parentId))
        }.toString()

        val created = requestJson(
            url = "$DRIVE_API/files?fields=id,name",
            token = token,
            method = "POST",
            jsonBody = body
        )
        created.getString("id")
    }

    suspend fun listBackupZips(token: String): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val lumenId = ensureLumenScanFolder(token)
        val backupsQuery = URLEncoder.encode(
            "name='$BACKUPS_FOLDER_NAME' and mimeType='$FOLDER_MIME' and '$lumenId' in parents and trashed=false",
            "UTF-8"
        )
        val backupsRes = requestJson(
            url = "$DRIVE_API/files?q=$backupsQuery&fields=files(id,name)&spaces=drive",
            token = token,
            method = "GET"
        )
        val backupsId = backupsRes.optJSONArray("files")
            ?.takeIf { it.length() > 0 }
            ?.getJSONObject(0)
            ?.getString("id")

        val parentFilter = if (backupsId != null) {
            "('$backupsId' in parents or '$lumenId' in parents)"
        } else {
            "'$lumenId' in parents"
        }
        val q = URLEncoder.encode(
            "trashed=false and $parentFilter and (mimeType='application/zip' or mimeType='application/x-zip-compressed' or name contains '.zip')",
            "UTF-8"
        )
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime,webViewLink)", "UTF-8")
        val res = requestJson(
            url = "$DRIVE_API/files?q=$q&orderBy=modifiedTime%20desc&pageSize=30&fields=$fields",
            token = token,
            method = "GET"
        )
        val arr = res.optJSONArray("files") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val name = o.getString("name")
            if (!name.lowercase(Locale.US).endsWith(".zip")) return@mapNotNull null
            DriveFileItem(
                id = o.getString("id"),
                name = name,
                mimeType = o.optString("mimeType", "application/zip"),
                sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                modifiedTime = o.optString("modifiedTime", ""),
                webViewLink = o.optString("webViewLink").ifBlank { null }
            )
        }
    }

    suspend fun listFolderContents(
        token: String,
        parentId: String?,
        searchQuery: String
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val filters = mutableListOf("trashed=false")
        if (searchQuery.isNotBlank()) {
            val safe = searchQuery.trim().replace("\\", "\\\\").replace("'", "\\'")
            filters.add("name contains '$safe'")
        } else if (!parentId.isNullOrBlank()) {
            filters.add("'$parentId' in parents")
        } else {
            filters.add("'root' in parents")
        }

        val q = URLEncoder.encode(filters.joinToString(" and "), "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime,webViewLink)", "UTF-8")
        val res = requestJson(
            url = "$DRIVE_API/files?q=$q&orderBy=folder,modifiedTime%20desc&pageSize=120&fields=$fields",
            token = token,
            method = "GET"
        )
        val arr = res.optJSONArray("files") ?: return@withContext emptyList()
        val results = mutableListOf<DriveFileItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.getString("name")
            val rawMime = o.optString("mimeType", "application/octet-stream")
            if (rawMime == FOLDER_MIME) {
                results.add(
                    DriveFileItem(
                        id = o.getString("id"),
                        name = name,
                        mimeType = FOLDER_MIME,
                        sizeBytes = 0L,
                        modifiedTime = o.optString("modifiedTime", ""),
                        webViewLink = o.optString("webViewLink").ifBlank { null }
                    )
                )
            } else {
                val supportedMime = SupportedCloudFiles.inferSupportedMimeType(name, rawMime) ?: continue
                results.add(
                    DriveFileItem(
                        id = o.getString("id"),
                        name = name,
                        mimeType = supportedMime,
                        sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                        modifiedTime = o.optString("modifiedTime", ""),
                        webViewLink = o.optString("webViewLink").ifBlank { null }
                    )
                )
            }
        }
        results
    }

    suspend fun listTopLevelFolders(token: String): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(
            "trashed=false and mimeType='$FOLDER_MIME' and 'root' in parents",
            "UTF-8"
        )
        val fields = URLEncoder.encode("files(id,name,mimeType,modifiedTime)", "UTF-8")
        val res = requestJson(
            url = "$DRIVE_API/files?q=$q&orderBy=name&pageSize=100&fields=$fields",
            token = token,
            method = "GET"
        )
        val arr = res.optJSONArray("files") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DriveFileItem(
                id = o.getString("id"),
                name = o.getString("name"),
                mimeType = FOLDER_MIME,
                sizeBytes = 0L,
                modifiedTime = o.optString("modifiedTime", "")
            )
        }
    }

    suspend fun listFiles(
        token: String,
        folderOnly: Boolean,
        folderId: String?,
        searchQuery: String
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val filters = mutableListOf(
            "trashed=false",
            "(mimeType='application/pdf' or mimeType contains 'image/' or mimeType='application/zip' or mimeType='application/x-zip-compressed')"
        )
        if (folderOnly && folderId != null) {
            filters.add("'$folderId' in parents")
        }
        if (searchQuery.isNotBlank()) {
            val safe = searchQuery.trim().replace("\\", "\\\\").replace("'", "\\'")
            filters.add("name contains '$safe'")
        }

        val q = URLEncoder.encode(filters.joinToString(" and "), "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime,webViewLink)", "UTF-8")
        val res = requestJson(
            url = "$DRIVE_API/files?q=$q&orderBy=modifiedTime%20desc&pageSize=30&fields=$fields",
            token = token,
            method = "GET"
        )
        val arr = res.optJSONArray("files") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DriveFileItem(
                id = o.getString("id"),
                name = o.getString("name"),
                mimeType = o.optString("mimeType", "application/octet-stream"),
                sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                modifiedTime = o.optString("modifiedTime", ""),
                webViewLink = o.optString("webViewLink").ifBlank { null }
            )
        }
    }

    suspend fun uploadPdf(
        token: String,
        file: File,
        displayName: String,
        folderId: String?,
        mimeType: String = "application/pdf",
        onProgress: ((bytesSent: Long, totalBytes: Long) -> Unit)? = null
    ): DriveFileItem = withContext(Dispatchers.IO) {
        val boundary = "LumenBoundary${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", displayName)
            put("mimeType", mimeType)
            if (folderId != null) {
                put("parents", org.json.JSONArray().put(folderId))
            }
        }.toString()
        val totalBytes = file.length().coerceAtLeast(1L)

        val fields = URLEncoder.encode("id,name,mimeType,size,modifiedTime,webViewLink", "UTF-8")
        val conn = (URL("$DRIVE_UPLOAD_API/files?uploadType=multipart&fields=$fields")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setChunkedStreamingMode(64 * 1024)
            connectTimeout = 25_000
            readTimeout = 120_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }

        try {
            DataOutputStream(conn.outputStream).use { out ->
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                out.write(metadata.toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n--$boundary\r\n")
                out.writeBytes("Content-Type: $mimeType\r\n\r\n")
                val buffer = ByteArray(32 * 1024)
                var sent = 0L
                var lastReported = -1L
                val step = (totalBytes / 100L).coerceAtLeast(64L * 1024L)
                file.inputStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        sent += read
                        if (onProgress != null && (sent - lastReported >= step || sent >= totalBytes)) {
                            lastReported = sent
                            onProgress(sent.coerceAtMost(totalBytes), totalBytes)
                        }
                    }
                }
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }

            currentCoroutineContext().ensureActive()
            val code = conn.responseCode
            if (code == 401) throw AuthExpiredException()
            val text = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                if (code >= 500) {
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "Google Drive Upload",
                        httpCode = code,
                        detail = "Upload failed (HTTP $code)"
                    )
                }
                throw RuntimeException("Drive upload failed ($code)")
            }

            val o = JSONObject(text)
            DriveFileItem(
                id = o.getString("id"),
                name = o.getString("name"),
                mimeType = o.optString("mimeType", mimeType),
                sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                modifiedTime = o.optString("modifiedTime", ""),
                webViewLink = o.optString("webViewLink").ifBlank { null }
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadFile(
        token: String,
        fileId: String,
        targetFile: File,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null
    ): File =
        withContext(Dispatchers.IO) {
            val conn = (URL("$DRIVE_API/files/$fileId?alt=media").openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "GET"
                    connectTimeout = 20_000
                    readTimeout = 90_000
                    setRequestProperty("Authorization", "Bearer $token")
                }
            try {
                val code = conn.responseCode
                if (code == 401) throw AuthExpiredException()
                if (code !in 200..299) {
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "Google Drive Download",
                        httpCode = code,
                        detail = "Media download failed"
                    )
                    throw RuntimeException("Drive download failed ($code)")
                }
                targetFile.parentFile?.mkdirs()
                val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
                runCatching { if (tempFile.exists()) tempFile.delete() }
                var committed = false
                try {
                    val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: 0L
                    val buf = ByteArray(32 * 1024)
                    var readTotal = 0L
                    var lastReport = -1L
                    val step = if (totalBytes > 0L) (totalBytes / 100L).coerceAtLeast(64L * 1024L) else 128L * 1024L
                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                readTotal += n
                                if (onProgress != null && (readTotal - lastReport >= step || (totalBytes > 0L && readTotal >= totalBytes))) {
                                    lastReport = readTotal
                                    onProgress(readTotal, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }
                    if (totalBytes > 0L && tempFile.length() != totalBytes) {
                        throw RuntimeException("Incomplete Drive download (${tempFile.length()} / $totalBytes bytes)")
                    }
                    if (targetFile.exists()) runCatching { targetFile.delete() }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    committed = true
                    targetFile
                } finally {
                    if (!committed) runCatching { tempFile.delete() }
                }
            } finally {
                conn.disconnect()
            }
        }

    suspend fun deleteFile(token: String, fileId: String) = withContext(Dispatchers.IO) {
        val conn = (URL("$DRIVE_API/files/$fileId").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = conn.responseCode
            if (code == 401) throw AuthExpiredException()
            if (code !in 200..299) {
                shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                    source = "Google Drive Delete",
                    httpCode = code,
                    detail = "Delete request failed"
                )
                throw RuntimeException("Drive delete failed ($code)")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun requestJson(
        url: String,
        token: String,
        method: String,
        jsonBody: String? = null
    ): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code == 401) throw AuthExpiredException()
            val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                if (code >= 500) {
                    shree.lumenscan.utils.CrashLogger.recordAdminHttpError(
                        source = "Google Drive API",
                        httpCode = code,
                        detail = "Drive API request failed (HTTP $code)"
                    )
                }
                throw DriveApiException(code, "Drive error ($code)")
            }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    class AuthExpiredException : RuntimeException("Google Drive authorization expired")

    class DriveApiException(
        val httpCode: Int,
        message: String
    ) : RuntimeException(message)
}
