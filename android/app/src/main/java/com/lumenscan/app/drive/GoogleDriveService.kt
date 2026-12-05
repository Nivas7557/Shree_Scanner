package com.lumenscan.app.drive

import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.common.api.Scope
import com.lumenscan.app.model.DriveFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GoogleDriveService {
    private const val DRIVE_API = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_API = "https://www.googleapis.com/upload/drive/v3"
    private const val FOLDER_NAME = "LumenScan"

    val SCOPES = listOf(
        Scope("https://www.googleapis.com/auth/drive.file"),
        Scope("https://www.googleapis.com/auth/drive.readonly")
    )

    fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(SCOPES)
            .build()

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

    suspend fun listFiles(
        token: String,
        folderOnly: Boolean,
        folderId: String?,
        searchQuery: String
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val filters = mutableListOf(
            "trashed=false",
            "(mimeType='application/pdf' or mimeType contains 'image/')"
        )
        if (folderOnly && folderId != null) {
            filters.add("'$folderId' in parents")
        }
        if (searchQuery.isNotBlank()) {
            val safe = searchQuery.trim().replace("'", "\\'")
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
        folderId: String?
    ): DriveFileItem = withContext(Dispatchers.IO) {
        val boundary = "LumenBoundary${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", displayName)
            put("mimeType", "application/pdf")
            if (folderId != null) {
                put("parents", org.json.JSONArray().put(folderId))
            }
        }.toString()

        val fields = URLEncoder.encode("id,name,mimeType,size,modifiedTime,webViewLink", "UTF-8")
        val conn = (URL("$DRIVE_UPLOAD_API/files?uploadType=multipart&fields=$fields")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }

        DataOutputStream(conn.outputStream).use { out ->
            out.writeBytes("--$boundary\r\n")
            out.writeBytes("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            out.write(metadata.toByteArray(Charsets.UTF_8))
            out.writeBytes("\r\n--$boundary\r\n")
            out.writeBytes("Content-Type: application/pdf\r\n\r\n")
            out.write(file.readBytes())
            out.writeBytes("\r\n--$boundary--\r\n")
            out.flush()
        }

        val code = conn.responseCode
        if (code == 401) throw AuthExpiredException()
        val text = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
        if (code !in 200..299) throw RuntimeException("Drive upload failed ($code): $text")

        val o = JSONObject(text)
        DriveFileItem(
            id = o.getString("id"),
            name = o.getString("name"),
            mimeType = o.optString("mimeType", "application/pdf"),
            sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
            modifiedTime = o.optString("modifiedTime", ""),
            webViewLink = o.optString("webViewLink").ifBlank { null }
        )
    }

    suspend fun downloadFile(token: String, fileId: String, targetFile: File): File =
        withContext(Dispatchers.IO) {
            val conn = (URL("$DRIVE_API/files/$fileId?alt=media").openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer $token")
                }
            val code = conn.responseCode
            if (code == 401) throw AuthExpiredException()
            if (code !in 200..299) {
                throw RuntimeException("Drive download failed ($code)")
            }
            conn.inputStream.use { input ->
                targetFile.outputStream().use { output -> input.copyTo(output) }
            }
            targetFile
        }

    suspend fun deleteFile(token: String, fileId: String) = withContext(Dispatchers.IO) {
        val conn = (URL("$DRIVE_API/files/$fileId").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            setRequestProperty("Authorization", "Bearer $token")
        }
        val code = conn.responseCode
        if (code == 401) throw AuthExpiredException()
        if (code !in 200..299) throw RuntimeException("Drive delete failed ($code)")
    }

    private fun requestJson(
        url: String,
        token: String,
        method: String,
        jsonBody: String? = null
    ): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        if (jsonBody != null) {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        if (code == 401) throw AuthExpiredException()
        val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
        if (code !in 200..299) throw RuntimeException("Drive error ($code): $body")
        return JSONObject(body)
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    class AuthExpiredException : RuntimeException("Google Drive authorization expired")
}
