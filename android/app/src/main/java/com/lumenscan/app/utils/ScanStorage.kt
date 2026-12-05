package com.lumenscan.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.model.ScanPage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ScanStorage {

    private fun scansRoot(context: Context): File =
        File(context.filesDir, "scans").apply { mkdirs() }

    private fun indexFile(context: Context): File =
        File(scansRoot(context), "library.json")

    fun saveBitmapFile(context: Context, prefix: String, bitmap: Bitmap, quality: Int = 92): String {
        val dir = File(scansRoot(context), "images").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}_${(1000..9999).random()}.jpg")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
        return file.absolutePath
    }

    fun decodeSampledBitmap(path: String, maxDim: Int = 1800): Bitmap? {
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

    fun deleteDocument(context: Context, docId: String): List<SavedDocument> {
        val current = loadLibrary(context)
        val removed = current.firstOrNull { it.id == docId }
        removed?.pages?.forEach { page ->
            File(page.sourcePath).delete()
            File(page.processedPath).delete()
        }
        val remaining = current.filterNot { it.id == docId }
        writeLibrary(context, remaining)
        return remaining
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
        val freed = if (exports.exists()) {
            val bytes = exports.listFiles()?.sumOf { it.length() } ?: 0L
            exports.deleteRecursively()
            bytes
        } else 0L
        return freed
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
                    put("mesh", JSONObject().apply {
                        put("corners", serializePoints(p.mesh.corners))
                        put("top", serializePoints(p.mesh.topPoints))
                        put("right", serializePoints(p.mesh.rightPoints))
                        put("bottom", serializePoints(p.mesh.bottomPoints))
                        put("left", serializePoints(p.mesh.leftPoints))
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
                mesh = EdgeMesh(
                    corners = parsePoints(m.getJSONArray("corners")),
                    topPoints = parsePoints(m.getJSONArray("top")),
                    rightPoints = parsePoints(m.getJSONArray("right")),
                    bottomPoints = parsePoints(m.getJSONArray("bottom")),
                    leftPoints = parsePoints(m.getJSONArray("left"))
                )
            )
        }
        return SavedDocument(
            id = obj.getString("id"),
            title = obj.getString("title"),
            pages = pages,
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            driveFileId = obj.optString("driveFileId").ifBlank { null }
        )
    }
}
