package com.lumenscan.app.nativebridge

import android.graphics.Bitmap
import android.graphics.Matrix
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.EdgeSide
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.NormPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Result from native paper-border magnet & alignment engine:
// - snapped: true when a confident paper boundary is nearby (used for magnetic pull)
// - alignedOnEdge: true when the user's current position sits directly on a detected paper edge
//   (lights up green in BOTH Magnet ON and manual Magnet OFF modes!)
data class MagnetSnapResult(
    val x: Float,
    val y: Float,
    val confidence: Float,
    val directAlignmentScore: Float
) {
    val snapped: Boolean get() = confidence > 0.25f
    val alignedOnEdge: Boolean get() = directAlignmentScore > 0.22f
}

// Result from zero-allocation live CameraX YUV frame analyzer
data class LiveFrameAnalysis(
    val corners: List<NormPoint>,
    val confidence: Float,
    val sharpness: Float,
    val frameAspect: Float
) {
    val hasDocument: Boolean get() = corners.size == 4 && confidence >= 0.34f
}

data class NormBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

// Fast native visual AI analysis of a cropped document page (< 10ms, 100% offline):
// docClass: 0 = Printed Text, 1 = Color Certificate / Signed Form, 2 = Photo / ID, 3 = Low-Contrast Receipt
data class DocumentVisualAnalysis(
    val docClass: Int,
    val recommendedFilter: FilterMode,
    val whitePaperRatio: Float,
    val colorInkRatio: Float,
    val ruledTableBoxes: List<NormBox>,
    val graphicStampBoxes: List<NormBox>
) {
    val isCleanDocumentPaper: Boolean get() = docClass != 2 && whitePaperRatio >= 0.58f
}

object NativeScannerEngine {
    init {
        System.loadLibrary("lumenscan_native")
    }

    // Detects adaptive 8-20 point document contour by fusing optional ML Kit neural mask with C++ RGB contour engine
    external fun nativeDetectEdges(
        bitmap: Bitmap,
        neuralMask: FloatArray?,
        maskW: Int,
        maskH: Int
    ): FloatArray

    // Evaluates nearby paper border gradient for magnetic snapping & manual green-alignment feedback
    // handleType: 0=TL, 1=TR, 2=BR, 3=BL, 4=Top, 5=Right, 6=Bottom, 7=Left
    external fun nativeSnapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int
    ): FloatArray

    // Analyzes raw CameraX Y-plane bytes directly in C++ for live polygon overlay & focus sharpness guard
    external fun nativeAnalyzeLiveYuv(
        yPlane: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDeg: Int
    ): FloatArray

    // Executes single-pass bicubic perspective + Coons warp, flatbed deskew, and clarity filtering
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
        ocrSkewHintDeg: Float,
        manualSkewDeg: Float,
        outBitmap: Bitmap
    )

    // Analyzes document class, clean paper fraction, real ruled table grids, and stamp/signature regions in C++
    external fun nativeAnalyzeDocumentVisuals(bitmap: Bitmap): FloatArray

    // Scans current clockwise 4 sides and finds the exact highest-bend / highest-edge-error spot for the next AI knot
    external fun nativeFindBestNextEdgePoint(
        bitmap: Bitmap,
        topPts: FloatArray,
        rightPts: FloatArray,
        bottomPts: FloatArray,
        leftPts: FloatArray
    ): FloatArray

    // Inserts ONE AI-guided knot at the exact spot where the physical paper edge bends/deviates most (+ button)
    fun addSmartAiEdgePoint(bitmap: Bitmap, mesh: EdgeMesh): Pair<EdgeMesh, Pair<EdgeSide, String>>? {
        if (mesh.corners.size != 4) return null
        val tl = mesh.corners[0]
        val tr = mesh.corners[1]
        val br = mesh.corners[2]
        val bl = mesh.corners[3]

        val topAll = packPoints(listOf(tl) + mesh.topPoints + listOf(tr))
        val rightAll = packPoints(listOf(tr) + mesh.rightPoints + listOf(br))
        val botAll = packPoints(listOf(br) + mesh.bottomPoints + listOf(bl))
        val leftAll = packPoints(listOf(bl) + mesh.leftPoints + listOf(tl))

        val rgba = ensureArgb8888(bitmap)
        val raw = nativeFindBestNextEdgePoint(rgba, topAll, rightAll, botAll, leftAll)
        if (rgba !== bitmap) rgba.recycle()
        if (raw.size < 4) return null

        val sideIdx = raw[0].roundToInt().coerceIn(0, 3)
        val side = when (sideIdx) {
            0 -> EdgeSide.TOP
            1 -> EdgeSide.RIGHT
            2 -> EdgeSide.BOTTOM
            else -> EdgeSide.LEFT
        }
        val existing = mesh.pointsForSide(side).toMutableList()
        val insertIdx = raw[1].roundToInt().coerceIn(0, existing.size)
        val newPt = NormPoint(
            x = raw[2].coerceIn(0.008f, 0.992f),
            y = raw[3].coerceIn(0.008f, 0.992f)
        )
        existing.add(insertIdx, newPt)
        return mesh.updateSide(side, existing) to (side to newPt.id)
    }

    // Removes ONE least-important (flattest/most redundant) interior knot via reverse-RDP priority (- button)
    fun removeLeastImportantEdgePoint(mesh: EdgeMesh): EdgeMesh {
        if (mesh.corners.size != 4 || mesh.totalPointCount <= 4) return mesh
        val c = mesh.corners
        var bestSide: EdgeSide? = null
        var bestIdx = -1
        var lowestScore = Float.MAX_VALUE

        for (side in EdgeSide.entries) {
            val pts = mesh.pointsForSide(side)
            if (pts.isEmpty()) continue
            val (startCorner, endCorner) = when (side) {
                EdgeSide.TOP -> c[0] to c[1]
                EdgeSide.RIGHT -> c[1] to c[2]
                EdgeSide.BOTTOM -> c[2] to c[3]
                EdgeSide.LEFT -> c[3] to c[0]
            }
            val full = listOf(startCorner) + pts + listOf(endCorner)
            for (i in pts.indices) {
                val prev = full[i]
                val curr = full[i + 1]
                val next = full[i + 2]
                val vx = next.x - prev.x
                val vy = next.y - prev.y
                val len = max(1e-4f, hypot(vx, vy))
                val perpDev = abs((curr.x - prev.x) * vy - (curr.y - prev.y) * vx) / len
                // Slight tie-breaker removes redundant points from denser sides first while preserving sharp curves
                val score = perpDev - pts.size * 0.00025f
                if (score < lowestScore) {
                    lowestScore = score
                    bestSide = side
                    bestIdx = i
                }
            }
        }

        val targetSide = bestSide ?: return mesh
        val updated = mesh.pointsForSide(targetSide).toMutableList()
        if (bestIdx in updated.indices) {
            updated.removeAt(bestIdx)
            return mesh.updateSide(targetSide, updated)
        }
        return mesh
    }

    // Runs fast native visual document analysis (ruled grid tables, official stamps/seals, document class)
    fun analyzeDocumentVisuals(bitmap: Bitmap): DocumentVisualAnalysis {
        val rgba = ensureArgb8888(bitmap)
        val raw = nativeAnalyzeDocumentVisuals(rgba)
        if (rgba !== bitmap) rgba.recycle()
        if (raw.size < 6) {
            return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        }
        val docClass = raw[0].roundToInt().coerceIn(0, 3)
        val recFilterCode = raw[1].roundToInt()
        val recFilter = FilterMode.entries.firstOrNull { it.code == recFilterCode } ?: FilterMode.PRINTER
        val whitePaperRatio = raw[2].coerceIn(0f, 1f)
        val colorInkRatio = raw[3].coerceIn(0f, 1f)

        var cursor = 4
        fun readBoxes(): List<NormBox> {
            if (cursor >= raw.size) return emptyList()
            val cnt = raw[cursor++].roundToInt().coerceIn(0, 8)
            val list = ArrayList<NormBox>(cnt)
            for (i in 0 until cnt) {
                if (cursor + 3 >= raw.size) break
                list.add(
                    NormBox(
                        left = raw[cursor].coerceIn(0f, 1f),
                        top = raw[cursor + 1].coerceIn(0f, 1f),
                        right = raw[cursor + 2].coerceIn(0f, 1f),
                        bottom = raw[cursor + 3].coerceIn(0f, 1f)
                    )
                )
                cursor += 4
            }
            return list
        }

        val tables = readBoxes()
        val graphics = readBoxes()
        return DocumentVisualAnalysis(
            docClass = docClass,
            recommendedFilter = recFilter,
            whitePaperRatio = whitePaperRatio,
            colorInkRatio = colorInkRatio,
            ruledTableBoxes = tables,
            graphicStampBoxes = graphics
        )
    }

    // Runs fast Y-plane edge & sharpness detection for live viewfinder guidance & smart auto-capture
    fun analyzeLiveYuv(
        yPlane: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDeg: Int
    ): LiveFrameAnalysis {
        val rot = ((rotationDeg % 360) + 360) % 360
        val swapped = (rot == 90 || rot == 270)
        val upW = if (swapped) height else width
        val upH = if (swapped) width else height
        val aspect = if (upH > 0) upW.toFloat() / upH.toFloat() else 0.75f

        val raw = nativeAnalyzeLiveYuv(yPlane, width, height, rowStride, rotationDeg)
        if (raw.size < 10) {
            return LiveFrameAnalysis(emptyList(), 0f, 0f, aspect)
        }
        return LiveFrameAnalysis(
            corners = listOf(
                NormPoint(x = raw[0], y = raw[1]),
                NormPoint(x = raw[2], y = raw[3]),
                NormPoint(x = raw[4], y = raw[5]),
                NormPoint(x = raw[6], y = raw[7])
            ),
            confidence = raw[8],
            sharpness = raw[9],
            frameAspect = aspect
        )
    }

    // Runs on-device ML Kit Neural Subject Segmentation + C++ Mask-First Contour Tracer (Min 8 .. Max 20 points).
    // Straight edges receive 1 exact collinear midpoint (0px PCHIP distortion); curved segments receive adaptive knots.
    suspend fun detectEdgesWithAi(bitmap: Bitmap): EdgeMesh {
        val neuralMask = NeuralDocumentSegmenter.segmentDocumentMask(bitmap)
        return detectEdges(bitmap, neuralMask)
    }

    // Runs C++ hybrid AI paper detection (with optional precomputed neural foreground mask) -> Min 8..Max 20 EdgeMesh
    fun detectEdges(bitmap: Bitmap, neuralMask: NeuralMaskResult? = null): EdgeMesh {
        val rgba = ensureArgb8888(bitmap)
        val raw = nativeDetectEdges(
            bitmap = rgba,
            neuralMask = neuralMask?.mask,
            maskW = neuralMask?.width ?: 0,
            maskH = neuralMask?.height ?: 0
        )
        if (rgba !== bitmap) rgba.recycle()
        if (raw.size < 12) return EdgeMesh.default8Point()

        val corners = listOf(
            NormPoint(x = raw[0], y = raw[1]),
            NormPoint(x = raw[2], y = raw[3]),
            NormPoint(x = raw[4], y = raw[5]),
            NormPoint(x = raw[6], y = raw[7])
        )

        var cursor = 8
        fun readSide(): List<NormPoint> {
            if (cursor >= raw.size) return emptyList()
            val count = raw[cursor++].roundToInt().coerceIn(0, 16)
            val pts = ArrayList<NormPoint>(count)
            for (i in 0 until count) {
                if (cursor + 1 >= raw.size) break
                pts.add(NormPoint(x = raw[cursor], y = raw[cursor + 1]))
                cursor += 2
            }
            return pts
        }

        val topPts = readSide()
        val rightPts = readSide()
        val bottomPts = readSide()
        val leftPts = readSide()

        return EdgeMesh(
            corners = corners,
            topPoints = topPts,
            rightPoints = rightPts,
            bottomPoints = bottomPts,
            leftPoints = leftPts
        )
    }

    // Queries native gradient engine for magnetic edge pull & manual green alignment feedback
    fun snapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        handleType: Int,
        radiusNorm: Float = 0.055f
    ): MagnetSnapResult {
        val rgba = ensureArgb8888(bitmap)
        val raw = nativeSnapPointToEdge(rgba, normX, normY, radiusNorm, handleType)
        if (rgba !== bitmap) rgba.recycle()
        if (raw.size < 4) return MagnetSnapResult(normX, normY, 0f, 0f)
        return MagnetSnapResult(raw[0], raw[1], raw[2], raw[3])
    }

    // Warps source image in a single bicubic pass and applies flatbed deskew + optical clarity filter
    fun warpAndFilter(
        source: Bitmap,
        mesh: EdgeMesh,
        filter: FilterMode,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean = true,
        ocrSkewHintDeg: Float = 0f,
        manualSkewDeg: Float = 0f,
        maxOutputDim: Int = 2400
    ): Bitmap = warpInternal(
        source = source,
        mesh = mesh,
        filterCode = filter.code,
        brightness = brightness,
        contrast = contrast,
        sharpness = sharpness,
        flatbedDewarp = flatbedDewarp,
        ocrSkewHintDeg = ocrSkewHintDeg,
        manualSkewDeg = manualSkewDeg,
        maxOutputDim = maxOutputDim
    )

    // Produces an OCR-optimized high-resolution render with natural anti-aliased strokes (filterCode = 6)
    fun renderForOcr(
        source: Bitmap,
        mesh: EdgeMesh,
        flatbedDewarp: Boolean = true,
        manualSkewDeg: Float = 0f,
        maxOutputDim: Int = 2400
    ): Bitmap = warpInternal(
        source = source,
        mesh = mesh,
        filterCode = 6,
        brightness = 0f,
        contrast = 0f,
        sharpness = 18f,
        flatbedDewarp = flatbedDewarp,
        ocrSkewHintDeg = 0f,
        manualSkewDeg = manualSkewDeg,
        maxOutputDim = maxOutputDim
    )

    private fun warpInternal(
        source: Bitmap,
        mesh: EdgeMesh,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean,
        ocrSkewHintDeg: Float,
        manualSkewDeg: Float,
        maxOutputDim: Int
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

        var outW = max(320, ((topW + botW) * 0.5f).roundToInt())
        var outH = max(320, ((leftH + rightH) * 0.5f).roundToInt())
        val scale = min(1.0f, maxOutputDim.toFloat() / max(outW, outH))
        outW = max(160, (outW * scale).roundToInt())
        outH = max(160, (outH * scale).roundToInt())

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
            filterMode = filterCode,
            brightness = brightness,
            contrast = contrast,
            sharpness = sharpness,
            flatbedDewarp = flatbedDewarp,
            ocrSkewHintDeg = ocrSkewHintDeg,
            manualSkewDeg = manualSkewDeg,
            outBitmap = outBitmap
        )
        if (rgba !== source) rgba.recycle()
        return outBitmap
    }

    // Splits a two-page book spread along the longer axis into two sequential pages
    fun splitBookSpreadBitmap(bitmap: Bitmap): List<Bitmap> {
        return if (bitmap.width >= bitmap.height) {
            val mid = bitmap.width / 2
            val left = Bitmap.createBitmap(bitmap, 0, 0, mid, bitmap.height)
            val right = Bitmap.createBitmap(bitmap, mid, 0, bitmap.width - mid, bitmap.height)
            listOf(left, right)
        } else {
            val mid = bitmap.height / 2
            val top = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, mid)
            val bottom = Bitmap.createBitmap(bitmap, 0, mid, bitmap.width, bitmap.height - mid)
            listOf(top, bottom)
        }
    }

    // Rotates bitmap clockwise by multiples of 90 degrees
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
