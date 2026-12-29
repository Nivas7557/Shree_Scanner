package shree.lumenscan.nativebridge

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.EdgeSide
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.NormPoint
import shree.lumenscan.utils.CrashLogger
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
    val snapped: Boolean get() = confidence > 0.34f
    val alignedOnEdge: Boolean get() = directAlignmentScore > 0.28f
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

// Fast native optical quality & sensor noise metrics from C++ engine
data class FrameQualityMetrics(
    val sharpness: Float,
    val noiseScore: Float,
    val brightness: Float,
    val glareFraction: Float,
    val contrast: Float
) {
    // Weighted optical quality score: favors razor-sharp ink edges and penalizes ISO noise/glare
    val overallBurstScore: Float
        get() {
            val glarePenalty = glareFraction * 1.45f
            val noisePenalty = noiseScore * 0.45f
            val darkPenalty = if (brightness < 0.20f) (0.20f - brightness) * 0.60f else 0f
            return sharpness * 1.15f + contrast * 0.22f - noisePenalty - glarePenalty - darkPenalty
        }
}

object NativeScannerEngine {
    val isLoaded: Boolean = try {
        System.loadLibrary("lumenscan_native")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    @Volatile
    var isSealBroken: Boolean = false
        internal set

    // Detects adaptive 8-20 point document contour by fusing optional ML Kit neural mask with C++ RGB contour engine
    external fun nativeDetectEdges(
        bitmap: Bitmap,
        neuralMask: FloatArray?,
        maskW: Int,
        maskH: Int
    ): FloatArray

    // Keeps user's 4 corners 100% locked and traces ONLY intermediate side curve points between them
    external fun nativeTraceEdgeCurvesFromCorners(
        bitmap: Bitmap,
        corners: FloatArray
    ): FloatArray

    // Evaluates nearby paper border gradient for orientation-aware magnetic snapping & manual green-alignment feedback
    // handleType: 0=TL, 1=TR, 2=BR, 3=BL, 4=Top, 5=Right, 6=Bottom, 7=Left
    // edgeDirX/edgeDirY: normalized tangent vector of the tilted edge (0,0 = auto axis-aligned fallback)
    external fun nativeSnapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int,
        edgeDirX: Float,
        edgeDirY: Float
    ): FloatArray

    // Analyzes raw CameraX Y-plane bytes directly in C++ for live polygon overlay & focus sharpness guard
    external fun nativeAnalyzeLiveYuv(
        yPlane: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDeg: Int
    ): FloatArray

    // Executes single-pass bicubic perspective + Coons warp, per-segment curve modes, torn-corner paper fill, flatbed deskew, and clarity filtering
    external fun nativeWarpAndFilter(
        srcBitmap: Bitmap,
        topPts: FloatArray,
        rightPts: FloatArray,
        bottomPts: FloatArray,
        leftPts: FloatArray,
        topSegModes: IntArray,
        rightSegModes: IntArray,
        bottomSegModes: IntArray,
        leftSegModes: IntArray,
        filterMode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean,
        dewarpMode: Int,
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

    // Measures optical text-edge acutance, Immerkaer sensor noise floor, brightness, glare & contrast (< 4ms)
    external fun nativeAssessFrameQuality(bitmap: Bitmap): FloatArray

    // Multi-threaded C++ edge-preserving denoiser & stroke enhancer for pre-cropped / AI-scanned bitmaps
    external fun nativeEnhanceCapturedBitmap(
        srcBitmap: Bitmap,
        sharpness: Float,
        outBitmap: Bitmap
    )

    // Verifies live APK package identity & signing certificate against C++-embedded release hash
    external fun nativeCheckBuildSeal(
        certSha256: String,
        packageName: String
    ): Boolean

    //eng Scores a single bitmap using C++ native optical quality metrics, or pure-Kotlin fallback when .so is unavailable.
    fun assessFrameQuality(bitmap: Bitmap): FrameQualityMetrics {
        if (bitmap.isRecycled) {
            return FrameQualityMetrics(0.45f, 0.12f, 0.60f, 0f, 0.50f)
        }
        if (!isLoaded) {
            return FlatbedFallbackEngine.assessFrameQuality(bitmap)
        }
        val rgba = ensureArgb8888(bitmap)
        val raw = try {
            nativeAssessFrameQuality(rgba)
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
        if (raw.size < 5) {
            return FrameQualityMetrics(0.45f, 0.12f, 0.60f, 0f, 0.50f)
        }
        return FrameQualityMetrics(
            sharpness = raw[0].coerceIn(0f, 1f),
            noiseScore = raw[1].coerceIn(0f, 1f),
            brightness = raw[2].coerceIn(0f, 1f),
            glareFraction = raw[3].coerceIn(0f, 1f),
            contrast = raw[4].coerceIn(0f, 1f)
        )
    }

    // Evaluates burst frames in C++, keeps the sharpest lowest-noise winner, and recycles all loser bitmaps
    fun selectBestBurstFrame(frames: List<Bitmap>): Pair<Bitmap, FrameQualityMetrics>? {
        val valid = frames.filter { !it.isRecycled }
        if (valid.isEmpty()) return null
        if (valid.size == 1) {
            val single = valid.first()
            return single to assessFrameQuality(single)
        }
        var bestBmp = valid.first()
        var bestMetrics = assessFrameQuality(bestBmp)
        var bestScore = bestMetrics.overallBurstScore
        for (i in 1 until valid.size) {
            val candidate = valid[i]
            val metrics = assessFrameQuality(candidate)
            val score = metrics.overallBurstScore
            if (score > bestScore) {
                bestScore = score
                bestBmp = candidate
                bestMetrics = metrics
            }
        }
        valid.forEach { bmp ->
            if (bmp !== bestBmp && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
        return bestBmp to bestMetrics
    }

    //eng Runs multi-threaded C++ denoising & stroke crispness polish (or pure-Kotlin unsharp fallback when .so is absent).
    fun enhanceCapturedBitmap(source: Bitmap, sharpness: Float = 24f): Bitmap {
        if (source.isRecycled) return source
        //eng Preserve release integrity seal check even in pure-Kotlin fallback mode.
        if (isSealBroken) return source.copy(Bitmap.Config.ARGB_8888, false)
        val rgba = ensureArgb8888(source)
        return try {
            if (!isLoaded) {
                return FlatbedFallbackEngine.enhanceCapturedBitmap(rgba, sharpness)
            }
            val out = Bitmap.createBitmap(rgba.width, rgba.height, Bitmap.Config.ARGB_8888)
            nativeEnhanceCapturedBitmap(rgba, sharpness, out)
            out
        } finally {
            if (rgba !== source) rgba.recycle()
        }
    }

    // Inserts ONE AI-guided knot at the exact spot where the physical paper edge bends/deviates most (+ button)
    fun addSmartAiEdgePoint(bitmap: Bitmap, mesh: EdgeMesh): Pair<EdgeMesh, Pair<EdgeSide, String>>? {
        if (bitmap.isRecycled || mesh.corners.size != 4) return null
        val tl = mesh.corners[0]
        val tr = mesh.corners[1]
        val br = mesh.corners[2]
        val bl = mesh.corners[3]

        val topAll = packPoints(listOf(tl) + mesh.topPoints + listOf(tr))
        val rightAll = packPoints(listOf(tr) + mesh.rightPoints + listOf(br))
        val botAll = packPoints(listOf(br) + mesh.bottomPoints + listOf(bl))
        val leftAll = packPoints(listOf(bl) + mesh.leftPoints + listOf(tl))

        if (!isLoaded) {
            return FlatbedFallbackEngine.findBestNextEdgePoint(bitmap, mesh)
        }
        val rgba = ensureArgb8888(bitmap)
        val raw = try {
            nativeFindBestNextEdgePoint(rgba, topAll, rightAll, botAll, leftAll)
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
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

    //eng Runs fast native visual document analysis (or pure-Kotlin paper/ink classifier when .so is absent).
    fun analyzeDocumentVisuals(bitmap: Bitmap): DocumentVisualAnalysis {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        }
        if (!isLoaded) {
            return FlatbedFallbackEngine.analyzeDocumentVisuals(bitmap)
        }
        val rgba = ensureArgb8888(bitmap)
        val raw = try {
            nativeAnalyzeDocumentVisuals(rgba)
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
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

        if (!isLoaded) {
            return LiveFrameAnalysis(emptyList(), 0f, 0f, aspect)
        }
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

    // Runs on-device ML Kit Neural Subject Segmentation + C++ Mask-First Contour Tracer.
    // Independently analyzes each of the 4 sides: straight edges stay crisp 2-corner straight lines,
    // while genuinely bowed/curved edges receive clean RDP-pruned adaptive curve knots.
    suspend fun detectEdgesWithAi(bitmap: Bitmap): EdgeMesh {
        val neuralMask = NeuralDocumentSegmenter.segmentDocumentMask(bitmap)
        return detectEdges(bitmap, neuralMask)
    }

    // Step 1 of 2-Step AI: Detects clean 4 primary paper corners FIRST (no intermediate clutter)
    suspend fun detect4CornersWithAi(bitmap: Bitmap): EdgeMesh {
        val full = detectEdgesWithAi(bitmap)
        return EdgeMesh(corners = full.corners)
    }

    // Step 2 of 2-Step AI: Keeps the user's 4 corners 100% LOCKED and runs C++ Viterbi edge tracing
    // ONLY along the 4 sides between those exact fixed corners to place remaining curve/edge points!
    fun traceEdgeCurvesKeepingCorners(bitmap: Bitmap, lockedMesh: EdgeMesh): EdgeMesh {
        if (bitmap.isRecycled || lockedMesh.corners.size != 4) return lockedMesh
        if (!isLoaded) {
            return FlatbedFallbackEngine.traceEdgeCurvesKeepingCorners(bitmap, lockedMesh)
        }
        val rgba = ensureArgb8888(bitmap)
        val cArr = FloatArray(8)
        for (i in 0 until 4) {
            cArr[i * 2] = lockedMesh.corners[i].x
            cArr[i * 2 + 1] = lockedMesh.corners[i].y
        }
        val raw = try {
            nativeTraceEdgeCurvesFromCorners(rgba, cArr)
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
        if (raw.size < 12) return lockedMesh

        // Always keep original locked corner NormPoint instances (preserving IDs & exact floats)
        val corners = lockedMesh.corners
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

        val rawTop = readSide()
        val rawRight = readSide()
        val rawBottom = readSide()
        val rawLeft = readSide()

        // Keep genuinely straight sides clean (zero clutter knots); only place curve knots on real bends.
        fun keepRealCurvesOnly(a: NormPoint, b: NormPoint, traced: List<NormPoint>): List<NormPoint> {
            return refineEdgeStraightOrCurve(a, b, traced)
        }

        return EdgeMesh(
            corners = corners,
            topPoints = keepRealCurvesOnly(corners[0], corners[1], rawTop),
            rightPoints = keepRealCurvesOnly(corners[1], corners[2], rawRight),
            bottomPoints = keepRealCurvesOnly(corners[2], corners[3], rawBottom),
            leftPoints = keepRealCurvesOnly(corners[3], corners[0], rawLeft)
        )
    }

    //eng Runs C++ hybrid AI paper detection (or pure-Kotlin bright-sheet edge fallback when .so is absent).
    fun detectEdges(bitmap: Bitmap, neuralMask: NeuralMaskResult? = null): EdgeMesh {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) return EdgeMesh.default8Point()
        if (!isLoaded) return FlatbedFallbackEngine.detectEdges(bitmap, neuralMask)
        val rgba = ensureArgb8888(bitmap)
        val raw = try {
            nativeDetectEdges(
                bitmap = rgba,
                neuralMask = neuralMask?.mask,
                maskW = neuralMask?.width ?: 0,
                maskH = neuralMask?.height ?: 0
            )
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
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

        val rawTop = readSide()
        val rawRight = readSide()
        val rawBottom = readSide()
        val rawLeft = readSide()

        // Smart per-side Straight vs Curve classification:
        // Straight sides become pure 0-knot straight segments; curved sides retain smooth RDP knots.
        val topPts = refineEdgeStraightOrCurve(corners[0], corners[1], rawTop)
        val rightPts = refineEdgeStraightOrCurve(corners[1], corners[2], rawRight)
        val bottomPts = refineEdgeStraightOrCurve(corners[2], corners[3], rawBottom)
        val leftPts = refineEdgeStraightOrCurve(corners[3], corners[0], rawLeft)

        return EdgeMesh(
            corners = corners,
            topPoints = topPts,
            rightPoints = rightPts,
            bottomPoints = bottomPts,
            leftPoints = leftPts
        )
    }

    // Evaluates whether a detected edge between startCorner and endCorner is genuinely curved or straight.
    // Returns emptyList() for straight or noisy-flat edges so flat sheets never suffer wavy dewarp distortion.
    private fun refineEdgeStraightOrCurve(
        startCorner: NormPoint,
        endCorner: NormPoint,
        rawInterior: List<NormPoint>
    ): List<NormPoint> {
        if (rawInterior.isEmpty()) return emptyList()
        val vx = endCorner.x - startCorner.x
        val vy = endCorner.y - startCorner.y
        val chordLen = hypot(vx, vy)
        if (chordLen < 0.04f) return emptyList()
        val chordLenSq = chordLen * chordLen

        // Order interior points monotonically along chord parameter t in (0.06..0.94)
        val ordered = rawInterior
            .mapNotNull { pt ->
                val dx = pt.x - startCorner.x
                val dy = pt.y - startCorner.y
                val t = (dx * vx + dy * vy) / chordLenSq
                if (t in 0.06f..0.94f) {
                    val signedPerp = (dx * vy - dy * vx) / chordLen
                    Triple(t, signedPerp, pt)
                } else null
            }
            .sortedBy { it.first }

        if (ordered.isEmpty()) return emptyList()

        var maxAbsDev = 0f
        var signFlips = 0
        var prevSign = 0
        for ((_, signedPerp, _) in ordered) {
            val a = abs(signedPerp)
            if (a > maxAbsDev) maxAbsDev = a
            if (a >= 0.0045f) {
                val s = if (signedPerp > 0f) 1 else -1
                if (prevSign != 0 && s != prevSign) signFlips++
                prevSign = s
            }
        }

        val relativeBow = maxAbsDev / chordLen
        // 1. Straight edge check (< 1.2% of frame or < 1.8% of side length) -> snap pure straight!
        if (maxAbsDev < 0.012f || relativeBow < 0.018f) return emptyList()
        // 2. Reject noisy zig-zagging edges or single outlier spikes jumping onto nearby grout/borders.
        if (signFlips >= 2 && maxAbsDev < 0.028f) return emptyList()
        if (maxAbsDev > 0.055f && relativeBow > 0.075f) return emptyList()
        if (ordered.count { abs(it.second) >= 0.008f } < 2 && ordered.size >= 3) return emptyList()

        // 3. Genuine bend detected -> Ramer-Douglas-Peucker simplification keeping only true curve knots
        val polyline = ArrayList<NormPoint>(ordered.size + 2).apply {
            add(startCorner)
            ordered.forEach { add(it.third) }
            add(endCorner)
        }
        val simplified = rdpSimplify(polyline, epsilon = 0.0038f)
        val interior = if (simplified.size > 2) simplified.subList(1, simplified.size - 1) else emptyList()
        if (interior.size <= 4) return interior

        // Cap to 4 highest-significance knots per side while preserving chord order
        val ranked = interior.mapIndexed { idx, pt ->
            val prev = if (idx == 0) startCorner else interior[idx - 1]
            val next = if (idx == interior.lastIndex) endCorner else interior[idx + 1]
            val sx = next.x - prev.x
            val sy = next.y - prev.y
            val segLen = max(1e-4f, hypot(sx, sy))
            val dev = abs((pt.x - prev.x) * sy - (pt.y - prev.y) * sx) / segLen
            idx to dev
        }.sortedByDescending { it.second }.take(4).map { it.first }.toSet()

        return interior.filterIndexed { idx, _ -> ranked.contains(idx) }
    }

    private fun rdpSimplify(points: List<NormPoint>, epsilon: Float): List<NormPoint> {
        if (points.size <= 2) return points
        val start = points.first()
        val end = points.last()
        val vx = end.x - start.x
        val vy = end.y - start.y
        val len = max(1e-5f, hypot(vx, vy))

        var maxDist = -1f
        var maxIdx = 0
        for (i in 1 until points.lastIndex) {
            val p = points[i]
            val d = abs((p.x - start.x) * vy - (p.y - start.y) * vx) / len
            if (d > maxDist) {
                maxDist = d
                maxIdx = i
            }
        }

        return if (maxDist > epsilon) {
            val left = rdpSimplify(points.subList(0, maxIdx + 1), epsilon)
            val right = rdpSimplify(points.subList(maxIdx, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    //eng Precomputes a lightweight downsampled edge field off the Main thread so Crop drags snap in <0.15ms.
    fun buildEdgeSnapField(bitmap: Bitmap): EdgeSnapField? =
        FlatbedFallbackEngine.buildEdgeSnapField(bitmap)

    //eng Fast lock-free edge snap query against a precomputed EdgeSnapField (safe to call on every pointer move).
    fun snapPointFromField(
        field: EdgeSnapField?,
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        handleType: Int,
        radiusNorm: Float = 0.026f,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        if (normX < 0.01f || normX > 0.99f || normY < 0.01f || normY > 0.99f) {
            return MagnetSnapResult(normX, normY, 0f, 0f)
        }
        if (field != null) {
            return FlatbedFallbackEngine.snapFromField(
                field = field,
                normX = normX,
                normY = normY,
                radiusNorm = radiusNorm.coerceIn(0.012f, 0.038f),
                handleType = handleType,
                edgeDirX = edgeDirX,
                edgeDirY = edgeDirY
            )
        }
        return snapPointToEdge(bitmap, normX, normY, handleType, radiusNorm, edgeDirX, edgeDirY)
    }

    // Precision Dual-Stage Magnetic Edge Snap Engine:
    // Stage 1: Controlled tight search captures nearby paper border without aggressively jumping across text.
    // Stage 2: Sub-pixel refinement locks onto exact edge peak without jitter.
    // Stage 3: Paper-vs-background contrast guard rejects dark text lines inside white paper.
    fun snapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        handleType: Int,
        radiusNorm: Float = 0.026f,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        if (bitmap.isRecycled || normX < 0.01f || normX > 0.99f || normY < 0.01f || normY > 0.99f) {
            return MagnetSnapResult(normX, normY, 0f, 0f)
        }
        //eng Use pure-Kotlin gradient peak snapping when the native .so library is not loaded.
        if (!isLoaded) {
            return FlatbedFallbackEngine.snapPointToEdge(bitmap, normX, normY, radiusNorm, handleType, edgeDirX, edgeDirY)
        }
        val rgba = ensureArgb8888(bitmap)
        try {
            val clampedRadius = radiusNorm.coerceIn(0.012f, 0.038f)
            val isMagnetPullMode = clampedRadius >= 0.020f
            val raw1 = nativeSnapPointToEdge(rgba, normX, normY, clampedRadius, handleType, edgeDirX, edgeDirY)
            if (raw1.size < 4) return MagnetSnapResult(normX, normY, 0f, 0f)

            var bestX = raw1[0]
            var bestY = raw1[1]
            var bestConf = raw1[2]
            var bestDirect = raw1[3]

            // Stage 2: Tight sub-pixel precision refinement around confident lock
            if (isMagnetPullMode && bestConf >= 0.34f) {
                val raw2 = nativeSnapPointToEdge(rgba, bestX, bestY, 0.011f, handleType, edgeDirX, edgeDirY)
                if (raw2.size >= 4 && raw2[2] >= bestConf * 0.85f) {
                    bestX = raw2[0]
                    bestY = raw2[1]
                    bestConf = max(bestConf, raw2[2])
                    bestDirect = max(bestDirect, raw2[3])
                }
            }

            // Stage 3: Paper-vs-Background boundary contrast verification (ignores interior text strokes!)
            if (bestConf > 0.18f || bestDirect > 0.18f) {
                val contrastFactor = evaluatePaperBorderContrast(rgba, bestX, bestY, handleType)
                bestConf = (bestConf * contrastFactor).coerceIn(0f, 1f)
                if (contrastFactor < 0.6f) {
                    bestDirect *= contrastFactor
                } else if (contrastFactor > 1.08f && bestConf >= 0.34f) {
                    bestDirect = max(bestDirect, 0.32f)
                }
            }

            return MagnetSnapResult(bestX, bestY, bestConf, bestDirect)
        } finally {
            if (rgba !== bitmap) rgba.recycle()
        }
    }

    // Samples opposite sides of candidate point in <0.04ms to distinguish true paper-to-table borders
    // from dark printed text lines inside bright paper.
    private fun evaluatePaperBorderContrast(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        handleType: Int
    ): Float {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 40 || h < 40) return 1f
        val cx = (normX * (w - 1)).roundToInt().coerceIn(0, w - 1)
        val cy = (normY * (h - 1)).roundToInt().coerceIn(0, h - 1)
        val step = max(4, min(w, h) / 140)

        fun avgSide(dx: Int, dy: Int): FloatArray {
            var rSum = 0f
            var gSum = 0f
            var bSum = 0f
            var count = 0
            for (k in 1..3) {
                val px = (cx + dx * step * k).coerceIn(0, w - 1)
                val py = (cy + dy * step * k).coerceIn(0, h - 1)
                val c = bitmap.getPixel(px, py)
                rSum += Color.red(c)
                gSum += Color.green(c)
                bSum += Color.blue(c)
                count++
            }
            val inv = 1f / max(1, count)
            val r = rSum * inv
            val g = gSum * inv
            val b = bSum * inv
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            return floatArrayOf(luma, r, g, b)
        }

        // Determine cross-edge normal direction(s) based on handle type
        val pairs = when (handleType) {
            4, 6 -> listOf(Pair(0 to -1, 0 to 1)) // Top / Bottom horizontal border -> sample Up vs Down
            5, 7 -> listOf(Pair(-1 to 0, 1 to 0)) // Left / Right vertical border -> sample Left vs Right
            else -> listOf(Pair(0 to -1, 0 to 1), Pair(-1 to 0, 1 to 0)) // Corners -> check both axes
        }

        var maxLumaStep = 0f
        var maxChromaStep = 0f
        var maxSideLuma = 0f
        var minSideLuma = 255f

        for ((dirA, dirB) in pairs) {
            val sideA = avgSide(dirA.first, dirA.second)
            val sideB = avgSide(dirB.first, dirB.second)
            val lumaDiff = abs(sideA[0] - sideB[0])
            val chromaDiff = (abs(sideA[1] - sideB[1]) + abs(sideA[2] - sideB[2]) + abs(sideA[3] - sideB[3])) / 3f
            if (lumaDiff > maxLumaStep) maxLumaStep = lumaDiff
            if (chromaDiff > maxChromaStep) maxChromaStep = chromaDiff
            maxSideLuma = max(maxSideLuma, max(sideA[0], sideB[0]))
            minSideLuma = min(minSideLuma, min(sideA[0], sideB[0]))
        }

        // Both sides are uniformly bright white paper -> likely interior text stroke or table line!
        if (minSideLuma > 182f && maxLumaStep < 17f && maxChromaStep < 17f) {
            return 0.42f
        }
        // Genuine bright paper meeting darker or differently-colored background surface
        if (maxSideLuma > 130f && (maxLumaStep >= 22f || maxChromaStep >= 24f)) {
            return 1.16f
        }
        return 1.0f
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
        dewarpMode: DewarpMode = DewarpMode.AUTO,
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
        dewarpMode = dewarpMode,
        ocrSkewHintDeg = ocrSkewHintDeg,
        manualSkewDeg = manualSkewDeg,
        maxOutputDim = maxOutputDim
    )

    // Produces an OCR-optimized high-resolution render with natural anti-aliased strokes (filterCode = 6)
    fun renderForOcr(
        source: Bitmap,
        mesh: EdgeMesh,
        flatbedDewarp: Boolean = true,
        dewarpMode: DewarpMode = DewarpMode.AUTO,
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
        dewarpMode = dewarpMode,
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
        dewarpMode: DewarpMode,
        ocrSkewHintDeg: Float,
        manualSkewDeg: Float,
        maxOutputDim: Int
    ): Bitmap {
        if (source.isRecycled) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val safeMesh = if (mesh.corners.size == 4) mesh else EdgeMesh.default8Point()
        val safeOutDim = maxOutputDim.coerceIn(160, 3000)
        val rgba = ensureArgb8888(source)
        return try {
            //eng Keep tamper-proof seal enforcement active for both native C++ and Kotlin fallback pipelines.
            if (isSealBroken) {
                return rgba.copy(Bitmap.Config.ARGB_8888, false)
            }
            if (!isLoaded) {
                return try {
                    FlatbedFallbackEngine.warpAndFilter(
                        source = rgba,
                        mesh = safeMesh,
                        filterCode = filterCode,
                        brightness = brightness,
                        contrast = contrast,
                        sharpness = sharpness,
                        maxOutputDim = safeOutDim,
                        flatbedDewarp = flatbedDewarp,
                        dewarpMode = dewarpMode,
                        ocrSkewHintDeg = ocrSkewHintDeg,
                        manualSkewDeg = manualSkewDeg
                    )
                } catch (oom: OutOfMemoryError) {
                    CrashLogger.recordNonFatal("NativeScannerEngine.fallbackWarp.OOM", oom)
                    FlatbedFallbackEngine.warpAndFilter(
                        source = rgba,
                        mesh = safeMesh,
                        filterCode = filterCode,
                        brightness = brightness,
                        contrast = contrast,
                        sharpness = sharpness,
                        maxOutputDim = min(safeOutDim, 1600),
                        flatbedDewarp = false,
                        dewarpMode = DewarpMode.PLANAR,
                        ocrSkewHintDeg = ocrSkewHintDeg,
                        manualSkewDeg = manualSkewDeg
                    )
                }
            }
            val sw = rgba.width.toFloat()
            val sh = rgba.height.toFloat()

            val tl = safeMesh.corners[0]
            val tr = safeMesh.corners[1]
            val br = safeMesh.corners[2]
            val bl = safeMesh.corners[3]

            val topW = hypot((tr.x - tl.x) * sw, (tr.y - tl.y) * sh)
            val botW = hypot((br.x - bl.x) * sw, (br.y - bl.y) * sh)
            val leftH = hypot((bl.x - tl.x) * sw, (bl.y - tl.y) * sh)
            val rightH = hypot((br.x - tr.x) * sw, (br.y - tr.y) * sh)

            var outW = max(320, ((topW + botW) * 0.5f).roundToInt())
            var outH = max(320, ((leftH + rightH) * 0.5f).roundToInt())
            val scale = min(1.0f, safeOutDim.toFloat() / max(outW, outH))
            outW = max(160, (outW * scale).roundToInt())
            outH = max(160, (outH * scale).roundToInt())

            val topCtrl = packPoints(listOf(tl) + safeMesh.topPoints + listOf(tr))
            val rightCtrl = packPoints(listOf(tr) + safeMesh.rightPoints + listOf(br))
            val bottomCtrl = packPoints(listOf(bl) + safeMesh.bottomPoints.reversed() + listOf(br))
            val leftCtrl = packPoints(listOf(tl) + safeMesh.leftPoints.reversed() + listOf(bl))

            val topSegModes = safeMesh.segmentModesArrayForSide(EdgeSide.TOP, reversed = false)
            val rightSegModes = safeMesh.segmentModesArrayForSide(EdgeSide.RIGHT, reversed = false)
            val bottomSegModes = safeMesh.segmentModesArrayForSide(EdgeSide.BOTTOM, reversed = true)
            val leftSegModes = safeMesh.segmentModesArrayForSide(EdgeSide.LEFT, reversed = true)

            try {
                val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                nativeWarpAndFilter(
                    srcBitmap = rgba,
                    topPts = topCtrl,
                    rightPts = rightCtrl,
                    bottomPts = bottomCtrl,
                    leftPts = leftCtrl,
                    topSegModes = topSegModes,
                    rightSegModes = rightSegModes,
                    bottomSegModes = bottomSegModes,
                    leftSegModes = leftSegModes,
                    filterMode = filterCode,
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness,
                    flatbedDewarp = flatbedDewarp,
                    dewarpMode = dewarpMode.code,
                    ocrSkewHintDeg = ocrSkewHintDeg,
                    manualSkewDeg = manualSkewDeg,
                    outBitmap = outBitmap
                )
                outBitmap
            } catch (oom: OutOfMemoryError) {
                CrashLogger.recordNonFatal("NativeScannerEngine.nativeWarp.OOM", oom)
                val retryScale = min(1.0f, 1600f / max(outW, outH))
                val rw = max(160, (outW * retryScale).roundToInt())
                val rh = max(160, (outH * retryScale).roundToInt())
                val retryOut = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                nativeWarpAndFilter(
                    srcBitmap = rgba,
                    topPts = topCtrl,
                    rightPts = rightCtrl,
                    bottomPts = bottomCtrl,
                    leftPts = leftCtrl,
                    topSegModes = topSegModes,
                    rightSegModes = rightSegModes,
                    bottomSegModes = bottomSegModes,
                    leftSegModes = leftSegModes,
                    filterMode = filterCode,
                    brightness = brightness,
                    contrast = contrast,
                    sharpness = sharpness,
                    flatbedDewarp = false,
                    dewarpMode = DewarpMode.PLANAR.code,
                    ocrSkewHintDeg = ocrSkewHintDeg,
                    manualSkewDeg = manualSkewDeg,
                    outBitmap = retryOut
                )
                retryOut
            }
        } catch (t: Throwable) {
            CrashLogger.recordNonFatal("NativeScannerEngine.warpInternal", t)
            throw t
        } finally {
            if (rgba !== source && !rgba.isRecycled) rgba.recycle()
        }
    }

    // Splits a two-page book spread along the longer axis into two sequential pages
    fun splitBookSpreadBitmap(bitmap: Bitmap): List<Bitmap> {
        if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) return emptyList()
        return try {
            if (bitmap.width >= bitmap.height) {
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
        } catch (oom: OutOfMemoryError) {
            CrashLogger.recordNonFatal("NativeScannerEngine.splitBookSpreadBitmap.OOM", oom)
            emptyList()
        }
    }

    // Rotates bitmap clockwise by multiples of 90 degrees
    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        if (bitmap.isRecycled || degrees % 360 == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (oom: OutOfMemoryError) {
            CrashLogger.recordNonFatal("NativeScannerEngine.rotateBitmap.OOM", oom)
            bitmap
        }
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
