package com.lumenscan.app.nativebridge

import android.graphics.Bitmap
import android.graphics.Matrix
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.NormPoint
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object NativeScannerEngine {
    init {
        System.loadLibrary("lumenscan_native")
    }

    external fun nativeDetectEdges(bitmap: Bitmap): FloatArray

    external fun nativeWarpAndFilter(
        srcBitmap: Bitmap,
        topPts: FloatArray,
        rightPts: FloatArray,
        bottomPts: FloatArray,
        leftPts: FloatArray,
        filterMode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean,
        outBitmap: Bitmap
    )

    fun detectEdges(bitmap: Bitmap): EdgeMesh {
        val rgba = ensureArgb8888(bitmap)
        val raw = nativeDetectEdges(rgba)
        if (rgba !== bitmap) rgba.recycle()
        if (raw.size < 16) return EdgeMesh.default8Point()
        return EdgeMesh(
            corners = listOf(
                NormPoint(x = raw[0], y = raw[1]),
                NormPoint(x = raw[2], y = raw[3]),
                NormPoint(x = raw[4], y = raw[5]),
                NormPoint(x = raw[6], y = raw[7])
            ),
            topPoints = listOf(NormPoint(x = raw[8], y = raw[9])),
            rightPoints = listOf(NormPoint(x = raw[10], y = raw[11])),
            bottomPoints = listOf(NormPoint(x = raw[12], y = raw[13])),
            leftPoints = listOf(NormPoint(x = raw[14], y = raw[15]))
        )
    }

    fun warpAndFilter(
        source: Bitmap,
        mesh: EdgeMesh,
        filter: FilterMode,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean = true,
        maxOutputDim: Int = 1800
    ): Bitmap {
        val rgba = ensureArgb8888(source)
        val sw = rgba.width.toFloat()
        val sh = rgba.height.toFloat()

        val tl = mesh.corners[0]
        val tr = mesh.corners[1]
        val br = mesh.corners[2]
        val bl = mesh.corners[3]

        val topW = hypot((tr.x - tl.x) * sw, (tr.y - tl.y) * sh)
        val botW = hypot((br.x - bl.x) * sw, (br.y - bl.y) * sh)
        val leftH = hypot((bl.x - tl.x) * sw, (bl.y - tl.y) * sh)
        val rightH = hypot((br.x - tr.x) * sw, (br.y - tr.y) * sh)

        var outW = max(240, ((topW + botW) * 0.5f).roundToInt())
        var outH = max(240, ((leftH + rightH) * 0.5f).roundToInt())
        val scale = min(1.0f, maxOutputDim.toFloat() / max(outW, outH))
        outW = max(120, (outW * scale).roundToInt())
        outH = max(120, (outH * scale).roundToInt())

        val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)

        val topCtrl = packPoints(listOf(tl) + mesh.topPoints + listOf(tr))
        val rightCtrl = packPoints(listOf(tr) + mesh.rightPoints + listOf(br))
        val bottomCtrl = packPoints(listOf(bl) + mesh.bottomPoints.reversed() + listOf(br))
        val leftCtrl = packPoints(listOf(tl) + mesh.leftPoints.reversed() + listOf(bl))

        nativeWarpAndFilter(
            srcBitmap = rgba,
            topPts = topCtrl,
            rightPts = rightCtrl,
            bottomPts = bottomCtrl,
            leftPts = leftCtrl,
            filterMode = filter.code,
            brightness = brightness,
            contrast = contrast,
            sharpness = sharpness,
            flatbedDewarp = flatbedDewarp,
            outBitmap = outBitmap
        )
        if (rgba !== source) rgba.recycle()
        return outBitmap
    }

    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun ensureArgb8888(bitmap: Bitmap): Bitmap {
        return if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
        else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun packPoints(pts: List<NormPoint>): FloatArray {
        val arr = FloatArray(pts.size * 2)
        pts.forEachIndexed { idx, p ->
            arr[idx * 2] = p.x
            arr[idx * 2 + 1] = p.y
        }
        return arr
    }
}
