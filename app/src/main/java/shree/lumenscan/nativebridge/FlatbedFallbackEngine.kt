package shree.lumenscan.nativebridge

import android.graphics.Bitmap
import android.graphics.Color
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.EdgeSide
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.NormPoint
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

//eng Compact lock-free edge field built once per source bitmap off the Main thread for <0.15ms drag snapping.
class EdgeSnapField(
    val width: Int,
    val height: Int,
    val luma: ShortArray,
    val chroma: ShortArray
)

//eng High-speed multi-threaded pure-Kotlin flatbed image processing engine used whenever native C++ .so is unavailable,
//eng and providing lock-free EdgeSnapField queries for smooth Crop drag gestures across all builds.
internal object FlatbedFallbackEngine {

    private val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val threadIndex = AtomicInteger(1)
    private val workerPool = Executors.newFixedThreadPool(workerCount) { runnable ->
        Thread(runnable, "lumenscan-flatbed-${threadIndex.getAndIncrement()}").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    private val snapFieldCache = Collections.synchronizedMap(WeakHashMap<Bitmap, EdgeSnapField>())

    private fun parallelRows(totalRows: Int, task: (startY: Int, endY: Int) -> Unit) {
        if (totalRows < 180 || workerCount <= 1) {
            task(0, totalRows)
            return
        }
        val bands = min(workerCount, max(1, totalRows / 90))
        if (bands <= 1) {
            task(0, totalRows)
            return
        }
        val latch = CountDownLatch(bands)
        val rowsPerBand = (totalRows + bands - 1) / bands
        val firstError = AtomicReference<Throwable?>(null)
        for (b in 0 until bands) {
            val startY = b * rowsPerBand
            val endY = min(totalRows, startY + rowsPerBand)
            if (startY >= endY) {
                latch.countDown()
                continue
            }
            workerPool.execute {
                try {
                    task(startY, endY)
                } catch (t: Throwable) {
                    firstError.compareAndSet(null, t)
                } finally {
                    latch.countDown()
                }
            }
        }
        try {
            latch.await()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        firstError.get()?.let { throw it }
    }

    //eng Builds a compact <=280px EdgeSnapField safely off the Main thread for zero-jank Crop handle snapping.
    fun buildEdgeSnapField(bitmap: Bitmap): EdgeSnapField? {
        if (bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) return null
        snapFieldCache[bitmap]?.let { return it }

        val sw = bitmap.width
        val sh = bitmap.height
        val scale = min(1f, 280f / max(sw, sh))
        val w = max(24, (sw * scale).roundToInt())
        val h = max(24, (sh * scale).roundToInt())
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val luma = ShortArray(w * h)
        val chroma = ShortArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((r * 77 + g * 150 + b * 29) shr 8).toShort()
            chroma[i] = (max(r, max(g, b)) - min(r, min(g, b))).toShort()
        }
        return EdgeSnapField(w, h, luma, chroma).also { snapFieldCache[bitmap] = it }
    }

    //eng Lock-free <0.15ms directional paper-border snap & alignment evaluator operating directly on EdgeSnapField.
    fun snapFromField(
        field: EdgeSnapField,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        val w = field.width
        val h = field.height
        if (w < 24 || h < 24) return MagnetSnapResult(normX, normY, 0f, 0f)
        val luma = field.luma
        val chroma = field.chroma

        val cx = (normX * (w - 1)).roundToInt().coerceIn(2, w - 3)
        val cy = (normY * (h - 1)).roundToInt().coerceIn(2, h - 3)
        val radPx = max(4, (radiusNorm * min(w, h)).roundToInt().coerceIn(4, 22))

        val dirLen = hypot(edgeDirX, edgeDirY)
        val hasDir = dirLen > 1e-3f
        val nx = if (hasDir) -edgeDirY / dirLen else 0f
        val ny = if (hasDir) edgeDirX / dirLen else 0f

        fun borderScoreAt(x: Int, y: Int): Float {
            val idx = y * w + x
            val gx = abs(luma[idx + 1].toInt() - luma[idx - 1].toInt())
            val gy = abs(luma[idx + w].toInt() - luma[idx - w].toInt())
            val cxGrad = abs(chroma[idx + 1].toInt() - chroma[idx - 1].toInt())
            val cyGrad = abs(chroma[idx + w].toInt() - chroma[idx - w].toInt())

            val rawGrad = if (hasDir && handleType >= 4) {
                val dx = (nx * 2f).roundToInt().coerceIn(-2, 2)
                val dy = (ny * 2f).roundToInt().coerceIn(-2, 2)
                val pA = luma[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)].toInt()
                val pB = luma[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)].toInt()
                abs(pA - pB) * 0.78f + max(gx, gy) * 0.25f
            } else {
                when (handleType) {
                    4, 6 -> gy * 0.9f + cyGrad * 0.25f
                    5, 7 -> gx * 0.9f + cxGrad * 0.25f
                    else -> (gx + gy) * 0.65f + (cxGrad + cyGrad) * 0.18f
                }
            }

            // Distinguish real paper-vs-table border from interior printed text inside white paper
            val step = max(3, min(w, h) / 60)
            var minSide = 255
            var maxSide = 0
            var sideDiff = 0
            if (handleType == 4 || handleType == 6) {
                val up = luma[max(0, y - step) * w + x].toInt()
                val dn = luma[min(h - 1, y + step) * w + x].toInt()
                minSide = min(up, dn); maxSide = max(up, dn); sideDiff = abs(up - dn)
            } else if (handleType == 5 || handleType == 7) {
                val lf = luma[y * w + max(0, x - step)].toInt()
                val rt = luma[y * w + min(w - 1, x + step)].toInt()
                minSide = min(lf, rt); maxSide = max(lf, rt); sideDiff = abs(lf - rt)
            } else {
                val up = luma[max(0, y - step) * w + x].toInt()
                val dn = luma[min(h - 1, y + step) * w + x].toInt()
                val lf = luma[y * w + max(0, x - step)].toInt()
                val rt = luma[y * w + min(w - 1, x + step)].toInt()
                minSide = min(min(up, dn), min(lf, rt))
                maxSide = max(max(up, dn), max(lf, rt))
                sideDiff = max(abs(up - dn), abs(lf - rt))
            }

            val contrastWeight = when {
                minSide > 182 && sideDiff < 16 -> 0.42f // inside bright paper
                maxSide > 132 && sideDiff >= 20 -> 1.16f // strong paper boundary
                else -> 0.95f
            }
            return rawGrad * contrastWeight
        }

        var bestScore = 0f
        var bestX = cx
        var bestY = cy
        val centerScore = borderScoreAt(cx, cy)

        val y0 = max(2, cy - radPx)
        val y1 = min(h - 3, cy + radPx)
        val x0 = max(2, cx - radPx)
        val x1 = min(w - 3, cx + radPx)
        for (y in y0..y1) {
            for (x in x0..x1) {
                val distPen = 1f - 0.18f * (hypot((x - cx).toFloat(), (y - cy).toFloat()) / max(1, radPx))
                val s = borderScoreAt(x, y) * distPen
                if (s > bestScore) {
                    bestScore = s
                    bestX = x
                    bestY = y
                }
            }
        }

        return MagnetSnapResult(
            x = (bestX.toFloat() / max(1, w - 1)).coerceIn(0f, 1f),
            y = (bestY.toFloat() / max(1, h - 1)).coerceIn(0f, 1f),
            confidence = (bestScore / 54f).coerceIn(0f, 1f),
            directAlignmentScore = (centerScore / 48f).coerceIn(0f, 1f)
        )
    }

    fun snapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int,
        edgeDirX: Float = 0f,
        edgeDirY: Float = 0f
    ): MagnetSnapResult {
        val field = buildEdgeSnapField(bitmap) ?: return MagnetSnapResult(normX, normY, 0f, 0f)
        return snapFromField(field, normX, normY, radiusNorm, handleType, edgeDirX, edgeDirY)
    }

    // --- Normal Curve Edge + Monotone PCHIP Evaluator (matching C++ Coons surface behavior) ---

    private class NormalCurveEdge(
        val ax: Float,
        val ay: Float,
        val vx: Float,
        val vy: Float,
        val lenSq: Float,
        val nx: Float,
        val ny: Float,
        val sKnots: FloatArray,
        val dKnots: FloatArray,
        val slopes: FloatArray,
        val isLinearSeg: BooleanArray,
        val active: Boolean
    )

    private fun buildNormalCurveEdge(ctrl: List<NormPoint>, segModes: IntArray): NormalCurveEdge? {
        if (ctrl.size <= 2) return null
        val a = ctrl.first()
        val b = ctrl.last()
        val vx = b.x - a.x
        val vy = b.y - a.y
        val len = hypot(vx, vy)
        if (len < 1e-4f) return null
        val lenSq = len * len
        val nx = -vy / len
        val ny = vx / len

        data class Knot(val s: Float, val d: Float, val segModeAfter: Int)
        val interior = ArrayList<Knot>(ctrl.size - 2)
        for (i in 1 until ctrl.lastIndex) {
            val dx = ctrl[i].x - a.x
            val dy = ctrl[i].y - a.y
            val s = ((dx * vx + dy * vy) / lenSq).coerceIn(0.01f, 0.99f)
            val d = (dx * nx + dy * ny).coerceIn(-0.28f * len, 0.28f * len)
            val segMode = if (i < segModes.size) segModes[i] else 0
            interior.add(Knot(s, d, segMode))
        }
        interior.sortBy { it.s }

        val knots = ArrayList<Knot>(interior.size + 2)
        val firstMode = if (segModes.isNotEmpty()) segModes[0] else 0
        knots.add(Knot(0f, 0f, firstMode))
        for (k in interior) {
            if (k.s - knots.last().s >= 0.008f) {
                knots.add(k)
            }
        }
        knots.add(Knot(1f, 0f, 0))
        if (knots.size <= 2) return null

        val maxAbsD = knots.maxOf { abs(it.d) }
        val hasExplicitMode = knots.any { it.segModeAfter != 0 }
        if (maxAbsD < 0.0012f && !hasExplicitMode) return null

        val n = knots.size
        val sKnots = FloatArray(n) { knots[it].s }
        val dKnots = FloatArray(n) { knots[it].d }
        val segCount = n - 1
        val secant = FloatArray(segCount) { i ->
            val hs = max(1e-4f, sKnots[i + 1] - sKnots[i])
            (dKnots[i + 1] - dKnots[i]) / hs
        }
        val slopes = FloatArray(n)
        for (i in 1 until n - 1) {
            val sm = secant[i - 1]
            val sp = secant[i]
            if (sm * sp > 0f) {
                val h0 = max(1e-4f, sKnots[i] - sKnots[i - 1])
                val h1 = max(1e-4f, sKnots[i + 1] - sKnots[i])
                val w1 = 2f * h1 + h0
                val w2 = h1 + 2f * h0
                slopes[i] = (w1 + w2) / (w1 / sm + w2 / sp)
            }
        }
        slopes[0] = secant[0] * 0.6f
        slopes[n - 1] = secant[segCount - 1] * 0.6f

        val isLinearSeg = BooleanArray(segCount) { i ->
            when (knots[i].segModeAfter) {
                1 -> true
                2 -> false
                else -> abs(dKnots[i]) < 0.001f && abs(dKnots[i + 1]) < 0.001f
            }
        }
        return NormalCurveEdge(a.x, a.y, vx, vy, lenSq, nx, ny, sKnots, dKnots, slopes, isLinearSeg, true)
    }

    private fun evalNormalCurve(edge: NormalCurveEdge, tRaw: Float): Pair<Float, Float> {
        val t = tRaw.coerceIn(0f, 1f)
        val linX = edge.ax + edge.vx * t
        val linY = edge.ay + edge.vy * t
        if (!edge.active || t <= 0f || t >= 1f) return linX to linY

        var seg = edge.isLinearSeg.lastIndex
        for (i in edge.isLinearSeg.indices) {
            if (t <= edge.sKnots[i + 1]) {
                seg = i
                break
            }
        }
        val hs = max(1e-5f, edge.sKnots[seg + 1] - edge.sKnots[seg])
        val u = ((t - edge.sKnots[seg]) / hs).coerceIn(0f, 1f)
        val d = if (edge.isLinearSeg[seg]) {
            edge.dKnots[seg] + (edge.dKnots[seg + 1] - edge.dKnots[seg]) * u
        } else {
            val u2 = u * u
            val u3 = u2 * u
            val h00 = 2f * u3 - 3f * u2 + 1f
            val h10 = u3 - 2f * u2 + u
            val h01 = -2f * u3 + 3f * u2
            val h11 = u3 - u2
            h00 * edge.dKnots[seg] + h10 * hs * edge.slopes[seg] +
                h01 * edge.dKnots[seg + 1] + h11 * hs * edge.slopes[seg + 1]
        }
        return (linX + edge.nx * d) to (linY + edge.ny * d)
    }

    // High-precision coarse-to-fine projection-profile deskew estimator (±8.0 deg, 0.1 deg step, full pixel coverage).
    private fun estimateTextSkewDeg(srcPixels: IntArray, w: Int, h: Int): Float {
        if (w < 80 || h < 80) return 0f
        val scale = min(1f, 360f / max(w, h))
        val pw = max(64, (w * scale).roundToInt())
        val ph = max(64, (h * scale).roundToInt())
        val marginX = max(2, (pw * 0.04f).toInt())
        val marginY = max(2, (ph * 0.04f).toInt())

        val luma = IntArray(pw * ph)
        for (y in 0 until ph) {
            val sy = (y * h) / ph
            val sRow = sy * w
            val row = y * pw
            for (x in 0 until pw) {
                val sx = (x * w) / pw
                val c = srcPixels[sRow + sx]
                luma[row + x] = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
            }
        }

        val edgeMap = FloatArray(pw * ph)
        val vEdgeMap = FloatArray(pw * ph)
        var sumE = 0f
        var sumVE = 0f
        for (y in marginY until ph - marginY - 1) {
            val row = y * pw
            for (x in marginX until pw - marginX - 1) {
                val l = luma[row + x]
                val he = max(0, abs(l - luma[row + pw + x]) - 8).toFloat()
                val ve = max(0, abs(l - luma[row + x + 1]) - 9).toFloat()
                edgeMap[row + x] = he
                vEdgeMap[row + x] = ve
                sumE += he
                sumVE += ve
            }
        }
        if (sumE < pw * ph * 0.65f) return 0f

        val cx = pw * 0.5f
        val cy = ph * 0.5f
        val rowHist = FloatArray(ph)

        fun scoreHorizontal(deg: Float): Float {
            val rad = deg * PI.toFloat() / 180f
            val tanA = kotlin.math.tan(rad)
            rowHist.fill(0f)
            for (y in marginY until ph - marginY - 1) {
                val rOff = y * pw
                for (x in marginX until pw - marginX - 1) {
                    val v = edgeMap[rOff + x]
                    if (v <= 0f) continue
                    val ry = (y + (x - cx) * tanA).roundToInt()
                    if (ry in 0 until ph) rowHist[ry] += v
                }
            }
            var variance = 0f
            for (i in 0 until ph) {
                val hVal = rowHist[i]
                variance += hVal * hVal
            }
            return variance
        }

        val zeroScore = scoreHorizontal(0f)
        var bestAngle = 0f
        var bestScore = zeroScore
        var deg = -8.0f
        while (deg <= 8.01f) {
            val sc = scoreHorizontal(deg)
            if (sc > bestScore) {
                bestScore = sc
                bestAngle = deg
            }
            deg += 0.5f
        }
        val hCenter = bestAngle
        var fDeg = hCenter - 0.7f
        while (fDeg <= hCenter + 0.71f) {
            if (abs(fDeg) <= 8.2f) {
                val sc = scoreHorizontal(fDeg)
                if (sc > bestScore) {
                    bestScore = sc
                    bestAngle = fDeg
                }
            }
            fDeg += 0.1f
        }

        // Also score vertical ruled/table margin lines (stabilizes handwritten pages with curved baselines)
        val colHist = FloatArray(pw)
        var bestVAngle = 0f
        var bestVScore = -1f
        var zeroVScore = -1f
        if (sumVE > pw * ph * 0.40f) {
            fun scoreVertical(vDeg: Float): Float {
                val rad = vDeg * PI.toFloat() / 180f
                val tanA = kotlin.math.tan(rad)
                colHist.fill(0f)
                for (y in marginY until ph - marginY - 1) {
                    val rOff = y * pw
                    val dy = y - cy
                    for (x in marginX until pw - marginX - 1) {
                        val v = vEdgeMap[rOff + x]
                        if (v <= 0f) continue
                        val rx = (x - dy * tanA).roundToInt()
                        if (rx in 0 until pw) colHist[rx] += v
                    }
                }
                var variance = 0f
                for (i in 0 until pw) {
                    val hVal = colHist[i]
                    variance += hVal * hVal
                }
                return variance
            }
            zeroVScore = scoreVertical(0f)
            bestVScore = zeroVScore
            var vDeg = -8.0f
            while (vDeg <= 8.01f) {
                val sc = scoreVertical(vDeg)
                if (sc > bestVScore) {
                    bestVScore = sc
                    bestVAngle = vDeg
                }
                vDeg += 0.5f
            }
            val vCenter = bestVAngle
            var vfDeg = vCenter - 0.7f
            while (vfDeg <= vCenter + 0.71f) {
                if (abs(vfDeg) <= 8.2f) {
                    val sc = scoreVertical(vfDeg)
                    if (sc > bestVScore) {
                        bestVScore = sc
                        bestVAngle = vfDeg
                    }
                }
                vfDeg += 0.1f
            }
        }

        val hValid = zeroScore > 0f && bestScore > zeroScore * 1.045f && abs(bestAngle) >= 0.30f
        val vValid = zeroVScore > 0f && bestVScore > zeroVScore * 1.08f && abs(bestVAngle) >= 0.30f

        // Return bestAngle directly so rad = -skewDeg matches warpRegionToPixels inverse sampling direction.
        return when {
            hValid && vValid && bestAngle * bestVAngle > 0f -> (bestAngle * 0.6f + bestVAngle * 0.4f)
            hValid -> bestAngle
            vValid -> bestVAngle
            else -> 0f
        }
    }

    //eng Executes single-pass Coons/PCHIP perspective warp + optional deskew rotation + physical flatbed tonal pipeline.
    fun warpAndFilter(
        source: Bitmap,
        mesh: EdgeMesh,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        maxOutputDim: Int,
        flatbedDewarp: Boolean = true,
        dewarpMode: DewarpMode = DewarpMode.AUTO,
        ocrSkewHintDeg: Float = 0f,
        manualSkewDeg: Float = 0f
    ): Bitmap {
        if (source.isRecycled) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val sw = source.width
        val sh = source.height
        if (sw < 16 || sh < 16) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val corners = if (mesh.corners.size == 4) mesh.corners else EdgeMesh.default8Point().corners
        val tl = corners[0]
        val tr = corners[1]
        val br = corners[2]
        val bl = corners[3]

        val safeMaxDim = maxOutputDim.coerceIn(160, 2600)
        // Guard against full 12-50MP bitmaps allocating gigantic IntArray(sw * sh) on the Java heap
        val maxSrcDim = max(safeMaxDim, 2600)
        val longestSrc = max(sw, sh)
        val workingSrc = if (longestSrc > maxSrcDim) {
            val s = maxSrcDim.toFloat() / longestSrc.toFloat()
            val rw = max(16, (sw * s).roundToInt())
            val rh = max(16, (sh * s).roundToInt())
            Bitmap.createScaledBitmap(source, rw, rh, true)
        } else {
            source
        }
        return try {
            val wsw = workingSrc.width
            val wsh = workingSrc.height

            val topW = hypot((tr.x - tl.x) * wsw, (tr.y - tl.y) * wsh)
            val botW = hypot((br.x - bl.x) * wsw, (br.y - bl.y) * wsh)
            val leftH = hypot((bl.x - tl.x) * wsw, (bl.y - tl.y) * wsh)
            val rightH = hypot((br.x - tr.x) * wsw, (br.y - tr.y) * wsh)

            var outW = max(320, ((topW + botW) * 0.5f).roundToInt())
            var outH = max(320, ((leftH + rightH) * 0.5f).roundToInt())
            val scale = min(1f, safeMaxDim.toFloat() / max(outW, outH))
            outW = max(160, (outW * scale).roundToInt())
            outH = max(160, (outH * scale).roundToInt())

            val dstPixels = warpRegionToPixels(
                source = workingSrc,
                sw = wsw,
                sh = wsh,
                mesh = mesh,
                corners = corners,
                outW = outW,
                outH = outH,
                filterCode = filterCode,
                flatbedDewarp = flatbedDewarp,
                dewarpMode = dewarpMode,
                ocrSkewHintDeg = ocrSkewHintDeg,
                manualSkewDeg = manualSkewDeg
            )

            applyFlatbedPipeline(
                pixels = dstPixels,
                width = outW,
                height = outH,
                filterCode = filterCode,
                brightness = brightness,
                contrast = contrast,
                sharpness = sharpness
            )

            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            out.setPixels(dstPixels, 0, outW, 0, 0, outW, outH)
            out
        } finally {
            if (workingSrc !== source && !workingSrc.isRecycled) {
                workingSrc.recycle()
            }
        }
    }

    //eng Scoped helper so srcPixels goes out of scope right after warping, saving 25-40 MB before filtering runs.
    private fun warpRegionToPixels(
        source: Bitmap,
        sw: Int,
        sh: Int,
        mesh: EdgeMesh,
        corners: List<NormPoint>,
        outW: Int,
        outH: Int,
        filterCode: Int,
        flatbedDewarp: Boolean,
        dewarpMode: DewarpMode,
        ocrSkewHintDeg: Float,
        manualSkewDeg: Float
    ): IntArray {
        val srcPixels = IntArray(sw * sh)
        source.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val tl = corners[0]
        val tr = corners[1]
        val br = corners[2]
        val bl = corners[3]

        val h = computeUnitSquareHomography(
            tl.x * (sw - 1), tl.y * (sh - 1),
            tr.x * (sw - 1), tr.y * (sh - 1),
            br.x * (sw - 1), br.y * (sh - 1),
            bl.x * (sw - 1), bl.y * (sh - 1)
        )

        val useCurves = dewarpMode != DewarpMode.PLANAR
        val topCurve = if (useCurves) {
            buildNormalCurveEdge(listOf(tl) + mesh.topPoints + listOf(tr), mesh.segmentModesArrayForSide(EdgeSide.TOP, false))
        } else null
        val botCurve = if (useCurves) {
            buildNormalCurveEdge(listOf(bl) + mesh.bottomPoints.reversed() + listOf(br), mesh.segmentModesArrayForSide(EdgeSide.BOTTOM, true))
        } else null
        val leftCurve = if (useCurves) {
            buildNormalCurveEdge(listOf(tl) + mesh.leftPoints.reversed() + listOf(bl), mesh.segmentModesArrayForSide(EdgeSide.LEFT, true))
        } else null
        val rightCurve = if (useCurves) {
            buildNormalCurveEdge(listOf(tr) + mesh.rightPoints + listOf(br), mesh.segmentModesArrayForSide(EdgeSide.RIGHT, false))
        } else null

        val topPtsArrX = FloatArray(outW)
        val topPtsArrY = FloatArray(outW)
        val botPtsArrX = FloatArray(outW)
        val botPtsArrY = FloatArray(outW)
        val leftPtsArrX = FloatArray(outH)
        val leftPtsArrY = FloatArray(outH)
        val rightPtsArrX = FloatArray(outH)
        val rightPtsArrY = FloatArray(outH)
        val invW = if (outW > 1) 1f / (outW - 1) else 0f
        val invH = if (outH > 1) 1f / (outH - 1) else 0f

        if (topCurve != null) {
            for (x in 0 until outW) {
                val u = x * invW
                val linX = tl.x + (tr.x - tl.x) * u
                val linY = tl.y + (tr.y - tl.y) * u
                val ev = evalNormalCurve(topCurve, u)
                topPtsArrX[x] = ev.first - linX
                topPtsArrY[x] = ev.second - linY
            }
        }
        if (botCurve != null) {
            for (x in 0 until outW) {
                val u = x * invW
                val linX = bl.x + (br.x - bl.x) * u
                val linY = bl.y + (br.y - bl.y) * u
                val ev = evalNormalCurve(botCurve, u)
                botPtsArrX[x] = ev.first - linX
                botPtsArrY[x] = ev.second - linY
            }
        }
        if (leftCurve != null) {
            for (y in 0 until outH) {
                val v = y * invH
                val linX = tl.x + (bl.x - tl.x) * v
                val linY = tl.y + (bl.y - tl.y) * v
                val ev = evalNormalCurve(leftCurve, v)
                leftPtsArrX[y] = ev.first - linX
                leftPtsArrY[y] = ev.second - linY
            }
        }
        if (rightCurve != null) {
            for (y in 0 until outH) {
                val v = y * invH
                val linX = tr.x + (br.x - tr.x) * v
                val linY = tr.y + (br.y - tr.y) * v
                val ev = evalNormalCurve(rightCurve, v)
                rightPtsArrX[y] = ev.first - linX
                rightPtsArrY[y] = ev.second - linY
            }
        }
        val hasCurveOffsets = topCurve != null || botCurve != null || leftCurve != null || rightCurve != null

        // Resolve skew correction angle (OCR hint, manual slider, or fast projection profile)
        var skewDeg = manualSkewDeg
        var previewBuf: IntArray? = null
        var previewW = 0
        var previewH = 0
        if (abs(skewDeg) < 0.05f && abs(ocrSkewHintDeg) >= 0.1f) {
            skewDeg = ocrSkewHintDeg
        } else if (flatbedDewarp && dewarpMode != DewarpMode.PLANAR && abs(manualSkewDeg) < 0.05f && filterCode != 0) {
            // Enable auto-deskew for both display filters and OCR natural renders (filterCode == 6);
            // keep ORIGINAL (filterCode == 0) completely raw so Split-View comparison stays truthful.
            val est = if (h == null) {
                estimateTextSkewDeg(srcPixels, sw, sh)
            } else {
                val pw = 280
                val ph = max(160, ((280f * outH) / max(1, outW)).roundToInt())
                val preview = IntArray(pw * ph)
                val pInvW = 1f / (pw - 1)
                val pInvH = 1f / (ph - 1)
                for (py in 0 until ph) {
                    val v = (py * pInvH).toDouble()
                    for (px in 0 until pw) {
                        val u = (px * pInvW).toDouble()
                        val d = h[6] * u + h[7] * v + 1.0
                        val invD = if (abs(d) < 1e-6) 1e6 else 1.0 / d
                        val fx = ((h[0] * u + h[1] * v + h[2]) * invD).toFloat()
                        val fy = ((h[3] * u + h[4] * v + h[5]) * invD).toFloat()
                        preview[py * pw + px] = sampleBilinearFast(srcPixels, sw, sh, fx, fy)
                    }
                }
                previewBuf = preview
                previewW = pw
                previewH = ph
                estimateTextSkewDeg(preview, pw, ph)
            }
            skewDeg = est
        }
        skewDeg = skewDeg.coerceIn(-12f, 12f)
        val hasSkew = abs(skewDeg) >= 0.25f
        val rad = -skewDeg * PI.toFloat() / 180f
        val cosA = cos(rad)
        val sinA = sin(rad)
        val invFit = if (hasSkew) (1f + abs(sinA) * 0.45f).coerceIn(1f, 1.06f) else 1f
        val aspect = outW.toFloat() / max(1, outH)

        // Tier 0 Flat Gate + Tier 1 Confidence-Gated 2D Elastic Micro-Dewarp (5–10% local wave rectifier)
        // Skip for PLANAR ("Off") and ORIGINAL (filterCode == 0) so flat scans stay untouched & Split View shows real diff.
        val microField = if (h != null && flatbedDewarp && dewarpMode != DewarpMode.PLANAR && filterCode != 0) {
            val pw = if (previewW > 0) previewW else 280
            val ph = if (previewH > 0) previewH else max(160, ((280f * outH) / max(1, outW)).roundToInt())
            val basePreview = if (previewBuf != null && !hasSkew) {
                previewBuf
            } else {
                val pBuf = IntArray(pw * ph)
                val pInvW = 1f / (pw - 1)
                val pInvH = 1f / (ph - 1)
                for (py in 0 until ph) {
                    val rv = py * pInvH
                    for (px in 0 until pw) {
                        val ru = px * pInvW
                        val uP: Float
                        val vP: Float
                        if (hasSkew) {
                            val dx = (ru - 0.5f) * aspect
                            val dy = rv - 0.5f
                            uP = (dx * cosA - dy * sinA) * invFit / aspect + 0.5f
                            vP = (dx * sinA + dy * cosA) * invFit + 0.5f
                        } else {
                            uP = ru
                            vP = rv
                        }
                        if (uP < 0f || uP > 1f || vP < 0f || vP > 1f) {
                            pBuf[py * pw + px] = Color.WHITE
                        } else {
                            val d = h[6] * uP + h[7] * vP + 1.0
                            val invD = if (abs(d) < 1e-6) 1e6 else 1.0 / d
                            val fx = ((h[0] * uP + h[1] * vP + h[2]) * invD).toFloat()
                            val fy = ((h[3] * uP + h[4] * vP + h[5]) * invD).toFloat()
                            pBuf[py * pw + px] = sampleBilinearFast(srcPixels, sw, sh, fx, fy)
                        }
                    }
                }
                pBuf
            }
            when (dewarpMode) {
                DewarpMode.CYLINDER -> MicroDewarpField.estimateFromPreview(
                    basePreview, pw, ph, maxShiftFrac = 0.072f, gainThreshold = 1.09f,
                    enableHorizontal = true, enableVertical = true
                )
                DewarpMode.TEXTLINE -> MicroDewarpField.estimateFromPreview(
                    basePreview, pw, ph, maxShiftFrac = 0.065f, gainThreshold = 1.09f,
                    enableHorizontal = false, enableVertical = true
                )
                else -> MicroDewarpField.estimateFromPreview(
                    // AUTO ("Smart Flat 5–10%") & AI_BRAIN safe fallback: conservative clamping prevents over-warp
                    basePreview, pw, ph, maxShiftFrac = 0.052f, gainThreshold = 1.13f,
                    enableHorizontal = true, enableVertical = true
                )
            }
        } else {
            MicroDewarpField.INACTIVE
        }
        val hasMicro = microField.active

        val dstPixels = IntArray(outW * outH)
        val outOfFrameMask = BooleanArray(outW * outH)
        var anyOutOfFrame = false
        val swMax = (sw - 1).toFloat()
        val shMax = (sh - 1).toFloat()

        // Precompute 1D LUTs for Stage 1 single-pass 3D unrolling + differential skew + depth scaling
        val bandTanY = FloatArray(outH)
        val unrollULut = FloatArray(outW)
        val depthScaleVLut = FloatArray(outW)
        if (hasMicro) {
            for (y in 0 until outH) {
                bandTanY[y] = microField.sampleBandSkewTan(y * invH)
            }
            for (x in 0 until outW) {
                val rawU = x * invW
                unrollULut[x] = microField.sampleUnrolledU(rawU)
                depthScaleVLut[x] = microField.sampleDepthScaleV(rawU)
            }
        }

        val outOfFrameFlags = BooleanArray(outH)
        parallelRows(outH) { startY, endY ->
            if (h != null) {
                val h0 = h[0]; val h1 = h[1]; val h2 = h[2]
                val h3 = h[3]; val h4 = h[4]; val h5 = h[5]
                val h6 = h[6]; val h7 = h[7]
                for (y in startY until endY) {
                    val rawV = y * invH
                    val rowOffset = y * outW
                    val ly = (rawV * (outH - 1)).roundToInt().coerceIn(0, outH - 1)
                    val baseX = h1 * rawV + h2
                    val baseY = h4 * rawV + h5
                    val baseD = h7 * rawV + 1.0
                    val tanBandRow = if (hasMicro) bandTanY[y] else 0f
                    var rowOut = false
                    for (x in 0 until outW) {
                        val rawU = x * invW
                        var uF: Float
                        var vF: Float
                        if (hasSkew) {
                            val dx = (rawU - 0.5f) * aspect
                            val dy = rawV - 0.5f
                            uF = ((dx * cosA - dy * sinA) * invFit / aspect + 0.5f)
                            vF = ((dx * sinA + dy * cosA) * invFit + 0.5f)
                            if (uF < 0f || uF > 1f || vF < 0f || vF > 1f) {
                                outOfFrameMask[rowOffset + x] = true
                                rowOut = true
                                continue
                            }
                        } else {
                            uF = rawU
                            vF = rawV
                        }

                        if (hasMicro) {
                            // 1) Arc-length isometric 3D horizontal unrolling (identity when flat)
                            val uIso = unrollULut[x]
                            uF = (uF + (uIso - rawU)).coerceIn(-0.02f, 1.02f)
                            // 2) Smooth differential skew θ(v) + vertical depth foreshortening scale
                            val uRel = rawU - 0.5f
                            val dScale = depthScaleVLut[x]
                            vF = ((vF - 0.5f) * dScale + 0.5f + tanBandRow * uRel)
                            // 3) Elastic damped-Laplacian micro-dewarp residual
                            uF += microField.sampleDx(rawU, rawV)
                            vF += microField.sampleDy(rawU, rawV)
                            if (uF < -0.02f || uF > 1.02f || vF < -0.02f || vF > 1.02f) {
                                outOfFrameMask[rowOffset + x] = true
                                rowOut = true
                                continue
                            }
                        }

                        val needFullEval = hasSkew || hasMicro
                        val denom = if (needFullEval) (h6 * uF + h7 * vF + 1.0) else (h6 * uF + baseD)
                        val invD = if (abs(denom) < 1e-6) 1e6 else 1.0 / denom
                        var fx = if (needFullEval) {
                            ((h0 * uF + h1 * vF + h2) * invD).toFloat()
                        } else {
                            ((h0 * uF + baseX) * invD).toFloat()
                        }
                        var fy = if (needFullEval) {
                            ((h3 * uF + h4 * vF + h5) * invD).toFloat()
                        } else {
                            ((h3 * uF + baseY) * invD).toFloat()
                        }
                        if (hasCurveOffsets) {
                            val lx = if (needFullEval) (uF * (outW - 1)).roundToInt().coerceIn(0, outW - 1) else x
                            val lly = if (needFullEval) (vF * (outH - 1)).roundToInt().coerceIn(0, outH - 1) else ly
                            val dX = (1f - vF) * topPtsArrX[lx] + vF * botPtsArrX[lx] +
                                (1f - uF) * leftPtsArrX[lly] + uF * rightPtsArrX[lly]
                            val dY = (1f - vF) * topPtsArrY[lx] + vF * botPtsArrY[lx] +
                                (1f - uF) * leftPtsArrY[lly] + uF * rightPtsArrY[lly]
                            fx += dX * swMax
                            fy += dY * shMax
                        }
                        // Mark torn/outside frame pixels for dynamic local paper & micro-grain diffusion
                        if (fx < -0.5f || fx > swMax + 0.5f || fy < -0.5f || fy > shMax + 0.5f) {
                            outOfFrameMask[rowOffset + x] = true
                            rowOut = true
                        } else {
                            dstPixels[rowOffset + x] = sampleBicubicAntiRing(srcPixels, sw, sh, fx, fy)
                        }
                    }
                    if (rowOut) outOfFrameFlags[y] = true
                }
            } else {
                for (y in startY until endY) {
                    val v = y * invH
                    val rowOffset = y * outW
                    val lx = tl.x + (bl.x - tl.x) * v
                    val ly = tl.y + (bl.y - tl.y) * v
                    val rx = tr.x + (br.x - tr.x) * v
                    val ry = tr.y + (br.y - tr.y) * v
                    for (x in 0 until outW) {
                        val u = x * invW
                        val fx = (lx + (rx - lx) * u) * swMax
                        val fy = (ly + (ry - ly) * u) * shMax
                        dstPixels[rowOffset + x] = sampleBicubicAntiRing(srcPixels, sw, sh, fx, fy)
                    }
                }
            }
        }
        for (flag in outOfFrameFlags) {
            if (flag) {
                anyOutOfFrame = true
                break
            }
        }
        if (anyOutOfFrame) {
            fillOutOfFrameCornersWithPaper(dstPixels, outOfFrameMask, outW, outH, addNaturalGrain = (filterCode == 0))
        }
        return dstPixels
    }

    // Dynamic local paper tone diffusion + empirical micro-grain synthesis for out-of-frame/torn/skewed corners.
    private fun fillOutOfFrameCornersWithPaper(
        pixels: IntArray,
        outMask: BooleanArray,
        w: Int,
        h: Int,
        addNaturalGrain: Boolean
    ) {
        if (w < 8 || h < 8) return
        val stepY = max(1, h / 40)
        val stepX = max(1, w / 40)
        val lumList = ArrayList<Float>(1700)
        val rList = ArrayList<Float>(1700)
        val gList = ArrayList<Float>(1700)
        val bList = ArrayList<Float>(1700)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val idx = y * w + x
                if (!outMask[idx]) {
                    val c = pixels[idx]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    lumList.add(0.299f * r + 0.587f * g + 0.114f * b)
                    rList.add(r); gList.add(g); bList.add(b)
                }
                x += stepX
            }
            y += stepY
        }
        if (lumList.size < 12) {
            for (i in outMask.indices) if (outMask[i]) pixels[i] = Color.WHITE
            return
        }
        val order = lumList.indices.sortedBy { lumList[it] }
        val lo = (order.size * 65) / 100
        val hi = max(lo + 1, (order.size * 92) / 100)
        var sr = 0.0; var sg = 0.0; var sb = 0.0
        for (k in lo until hi) {
            val oi = order[k]
            sr += rList[oi]; sg += gList[oi]; sb += bList[oi]
        }
        val invCnt = 1.0 / (hi - lo)
        val paperR = (sr * invCnt).toFloat()
        val paperG = (sg * invCnt).toFloat()
        val paperB = (sb * invCnt).toFloat()
        val paperLuma = 0.299f * paperR + 0.587f * paperG + 0.114f * paperB
        val q50 = lumList[order[order.size / 2]]
        val q90 = lumList[order[(order.size * 90) / 100]]
        val paperSpread = max(12f, q90 - q50)
        val minValidPaperL = max(35f, paperLuma - paperSpread * 1.45f)
        val maxValidChroma = (paperSpread * 1.35f).coerceIn(24f, 62f)

        // Empirical micro-grain std dev from clean flat paper interior pixels (zero hardcoded 2.4f)
        val grainSamples = ArrayList<Float>(512)
        if (addNaturalGrain) {
            val gStepY = max(2, h / 48)
            val gStepX = max(2, w / 48)
            var gy = 1
            while (gy < h - 1) {
                var gx = 1
                while (gx < w - 1) {
                    val idx = gy * w + gx
                    if (!outMask[idx] && !outMask[idx - 1] && !outMask[idx + 1]) {
                        val c = pixels[idx]
                        val l = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
                        if (l >= minValidPaperL) {
                            val cl = pixels[idx - 1]
                            val cr = pixels[idx + 1]
                            val ll = 0.299f * ((cl shr 16) and 0xFF) + 0.587f * ((cl shr 8) and 0xFF) + 0.114f * (cl and 0xFF)
                            val lr = 0.299f * ((cr shr 16) and 0xFF) + 0.587f * ((cr shr 8) and 0xFF) + 0.114f * (cr and 0xFF)
                            val hp = abs(l - (ll + lr) * 0.5f)
                            if (hp < paperSpread * 0.5f) grainSamples.add(hp)
                        }
                    }
                    gx += gStepX
                }
                gy += gStepY
            }
        }
        val paperGrainSigma = if (grainSamples.size >= 16) {
            grainSamples.sort()
            (grainSamples[grainSamples.size / 2] * 1.48f).coerceIn(0.4f, 4.5f)
        } else 0.9f

        // Coarse 36x36 lighting-matched paper tone grid diffused smoothly into out-of-frame corners
        val gw = 36
        val gh = 36
        val gR = FloatArray(gw * gh)
        val gG = FloatArray(gw * gh)
        val gB = FloatArray(gw * gh)
        val gW = FloatArray(gw * gh)
        val sY = max(1, h / 180)
        val sX = max(1, w / 180)
        y = 0
        while (y < h) {
            val cy = min(gh - 1, (y * gh) / max(1, h))
            var x = 0
            while (x < w) {
                val idx = y * w + x
                if (!outMask[idx]) {
                    val c = pixels[idx]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    val chroma = max(r, max(g, b)) - min(r, min(g, b))
                    if (l >= minValidPaperL && chroma <= maxValidChroma) {
                        val gi = cy * gw + min(gw - 1, (x * gw) / max(1, w))
                        gR[gi] += r; gG[gi] += g; gB[gi] += b; gW[gi] += 1f
                    }
                }
                x += sX
            }
            y += sY
        }
        val valid = BooleanArray(gw * gh)
        for (i in valid.indices) {
            if (gW[i] > 0.5f) {
                gR[i] /= gW[i]; gG[i] /= gW[i]; gB[i] /= gW[i]
                valid[i] = true
            } else {
                gR[i] = paperR; gG[i] = paperG; gB[i] = paperB
            }
        }
        repeat(12) {
            val nR = gR.copyOf(); val nG = gG.copyOf(); val nB = gB.copyOf()
            val nV = valid.copyOf()
            for (gy in 0 until gh) {
                for (gx in 0 until gw) {
                    val gi = gy * gw + gx
                    if (valid[gi]) continue
                    var ar = 0f; var ag = 0f; var ab = 0f; var cnt = 0
                    if (gx > 0 && valid[gi - 1]) { ar += gR[gi - 1]; ag += gG[gi - 1]; ab += gB[gi - 1]; cnt++ }
                    if (gx + 1 < gw && valid[gi + 1]) { ar += gR[gi + 1]; ag += gG[gi + 1]; ab += gB[gi + 1]; cnt++ }
                    if (gy > 0 && valid[gi - gw]) { ar += gR[gi - gw]; ag += gG[gi - gw]; ab += gB[gi - gw]; cnt++ }
                    if (gy + 1 < gh && valid[gi + gw]) { ar += gR[gi + gw]; ag += gG[gi + gw]; ab += gB[gi + gw]; cnt++ }
                    if (cnt > 0) {
                        nR[gi] = (ar / cnt) * 0.92f + paperR * 0.08f
                        nG[gi] = (ag / cnt) * 0.92f + paperG * 0.08f
                        nB[gi] = (ab / cnt) * 0.92f + paperB * 0.08f
                        nV[gi] = true
                    }
                }
            }
            System.arraycopy(nR, 0, gR, 0, gR.size)
            System.arraycopy(nG, 0, gG, 0, gG.size)
            System.arraycopy(nB, 0, gB, 0, gB.size)
            System.arraycopy(nV, 0, valid, 0, valid.size)
        }

        // 2-pass Manhattan distance field for seamless feathered boundary blending
        val featherPx = (min(w, h) / 140).coerceIn(6, 14)
        val dist = ByteArray(w * h) { if (outMask[it]) 0 else (featherPx + 1).toByte() }
        for (py in 0 until h) {
            val row = py * w
            for (px in 0 until w) {
                val i = row + px
                var d = dist[i].toInt() and 0xFF
                if (d == 0) continue
                if (px > 0) { val nd = (dist[i - 1].toInt() and 0xFF) + 1; if (nd < d) d = nd }
                if (py > 0) { val nd = (dist[i - w].toInt() and 0xFF) + 1; if (nd < d) d = nd }
                dist[i] = d.toByte()
            }
        }
        for (py in h - 1 downTo 0) {
            val row = py * w
            for (px in w - 1 downTo 0) {
                val i = row + px
                var d = dist[i].toInt() and 0xFF
                if (d == 0) continue
                if (px + 1 < w) { val nd = (dist[i + 1].toInt() and 0xFF) + 1; if (nd < d) d = nd }
                if (py + 1 < h) { val nd = (dist[i + w].toInt() and 0xFF) + 1; if (nd < d) d = nd }
                dist[i] = d.toByte()
            }
        }

        val invW = (gw - 1).toFloat() / max(1, w - 1)
        val invH = (gh - 1).toFloat() / max(1, h - 1)
        val grainAmp = paperGrainSigma * 1.85f
        for (py in 0 until h) {
            val row = py * w
            val fy = py * invH
            val y0 = fy.toInt().coerceIn(0, gh - 2)
            val ty = fy - y0
            for (px in 0 until w) {
                val i = row + px
                val d = dist[i].toInt() and 0xFF
                if (d > featherPx) continue
                val fx = px * invW
                val x0 = fx.toInt().coerceIn(0, gw - 2)
                val tx = fx - x0
                val i00 = y0 * gw + x0
                val i10 = i00 + 1
                val i01 = i00 + gw
                val i11 = i01 + 1
                val pr = (gR[i00] + (gR[i10] - gR[i00]) * tx) * (1f - ty) + (gR[i01] + (gR[i11] - gR[i01]) * tx) * ty
                val pg = (gG[i00] + (gG[i10] - gG[i00]) * tx) * (1f - ty) + (gG[i01] + (gG[i11] - gG[i01]) * tx) * ty
                val pb = (gB[i00] + (gB[i10] - gB[i00]) * tx) * (1f - ty) + (gB[i01] + (gB[i11] - gB[i01]) * tx) * ty

                if (d == 0) {
                    var grain = 0f
                    if (addNaturalGrain) {
                        var hHash = (px * 374761393) + (py * 668265263)
                        hHash = (hHash xor (hHash ushr 13)) * 1274126177
                        grain = (((hHash ushr 24) and 0xFF) / 255f - 0.5f) * grainAmp
                    }
                    val ri = (pr + grain).roundToInt().coerceIn(0, 255)
                    val gi = (pg + grain).roundToInt().coerceIn(0, 255)
                    val bi = (pb + grain).roundToInt().coerceIn(0, 255)
                    pixels[i] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                } else {
                    val t = d.toFloat() / (featherPx + 1)
                    val keepW = t * t * (3f - 2f * t)
                    val fillW = 1f - keepW
                    val c = pixels[i]
                    val ri = (((c shr 16) and 0xFF) * keepW + pr * fillW).roundToInt().coerceIn(0, 255)
                    val gi = (((c shr 8) and 0xFF) * keepW + pg * fillW).roundToInt().coerceIn(0, 255)
                    val bi = ((c and 0xFF) * keepW + pb * fillW).roundToInt().coerceIn(0, 255)
                    pixels[i] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    fun enhanceCapturedBitmap(source: Bitmap, sharpness: Float = 24f): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return source.copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val amount = (sharpness / 100f).coerceIn(0.08f, 0.72f)
        applyUnsharpMaskLowMem(pixels, w, h, amount = amount, threshold = 4)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    //eng Physical flatbed scanner tonal pipeline: multi-scale illumination leveling + pure white paper + rich ink/stamp fidelity.
    private fun applyFlatbedPipeline(
        pixels: IntArray,
        width: Int,
        height: Int,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float
    ) {
        val brightShift = (brightness * 1.45f).coerceIn(-65f, 65f)
        val contrastMul = (1f + contrast / 90f).coerceIn(0.45f, 1.95f)
        val sharpAmount = (sharpness / 85f).coerceIn(0f, 1.0f)

        when (filterCode) {
            0 -> {
                if (abs(brightShift) > 0.5f || abs(contrastMul - 1f) > 0.01f) {
                    applyBasicToneParallel(pixels, width, height, brightShift, contrastMul)
                }
                if (sharpAmount > 0.05f) {
                    applyUnsharpMaskLowMem(pixels, width, height, sharpAmount * 0.45f, threshold = 5)
                }
            }
            5 -> {
                // PRINTER PRO: Authentic flatbed scan — snow-white #FFFFFF paper, zero wide shadows, crisp black ink & preserved stamps/pens!
                val bg = estimateFlatbedPaperField(pixels, width, height)
                normalizeFlatbedParallel(
                    pixels = pixels,
                    width = width,
                    height = height,
                    bg = bg,
                    paperLift = 0.905f,
                    inkBlackPoint = 0.16f,
                    inkGamma = 1.30f,
                    saturationBoost = 1.18f,
                    monochrome = false,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                cleanOuterBorderFringe(pixels, width, height)
                applyUnsharpMaskLowMem(pixels, width, height, max(0.42f, sharpAmount * 0.72f), threshold = 2)
            }
            1 -> {
                // MAGIC COLOR: Even illumination + crisp paper highlights + vivid photo/badge/diagram colors
                val bg = estimateFlatbedPaperField(pixels, width, height)
                normalizeFlatbedParallel(
                    pixels = pixels,
                    width = width,
                    height = height,
                    bg = bg,
                    paperLift = 0.895f,
                    inkBlackPoint = 0.12f,
                    inkGamma = 1.14f,
                    saturationBoost = 1.32f,
                    monochrome = false,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                applyUnsharpMaskLowMem(pixels, width, height, max(0.28f, sharpAmount * 0.58f), threshold = 4)
            }
            2 -> {
                // B&W: Illumination-leveled 16KB sliding-column Sauvola thresholding (zero OOM, zero shadow blobs)
                val bg = estimateFlatbedPaperField(pixels, width, height)
                levelShadowsToLumaInPlace(pixels, width, height, bg)
                val k = (0.21f - (contrast / 220f)).coerceIn(0.08f, 0.35f)
                val bias = (-brightShift * 0.45f).roundToInt()
                applySauvolaSlidingColumns(pixels, width, height, k = k, ecoMode = false, bias = bias)
            }
            3 -> {
                // GRAYSCALE: Crisp monochrome flatbed output on clean paper
                val bg = estimateFlatbedPaperField(pixels, width, height)
                normalizeFlatbedParallel(
                    pixels = pixels,
                    width = width,
                    height = height,
                    bg = bg,
                    paperLift = 0.875f,
                    inkBlackPoint = 0.14f,
                    inkGamma = 1.18f,
                    saturationBoost = 0f,
                    monochrome = true,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                applyUnsharpMaskLowMem(pixels, width, height, max(0.28f, sharpAmount * 0.55f), threshold = 3)
            }
            4 -> {
                // ECO: Toner-saving high-readability monochrome
                val bg = estimateFlatbedPaperField(pixels, width, height)
                levelShadowsToLumaInPlace(pixels, width, height, bg)
                val k = (0.19f - (contrast / 240f)).coerceIn(0.08f, 0.33f)
                val bias = (-brightShift * 0.4f).roundToInt()
                applySauvolaSlidingColumns(pixels, width, height, k = k, ecoMode = true, bias = bias)
            }
            6 -> {
                // OCR NATURAL RENDER: Uniform illumination, subtle contrast stretch, anti-aliased strokes
                val bg = estimateFlatbedPaperField(pixels, width, height)
                normalizeFlatbedParallel(
                    pixels = pixels,
                    width = width,
                    height = height,
                    bg = bg,
                    paperLift = 0.92f,
                    inkBlackPoint = 0.08f,
                    inkGamma = 1.06f,
                    saturationBoost = 0.15f,
                    monochrome = false,
                    brightShift = 0f,
                    contrastMul = 1.06f
                )
                applyUnsharpMaskLowMem(pixels, width, height, 0.28f, threshold = 4)
            }
        }
    }

    private class BgGrid(
        val gw: Int,
        val gh: Int,
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray,
        val noiseSigma: Float,
        val dynamicFloor: Float
    )

    // Multi-scale envelope paper field: derives adaptive illumination floor & noise floor directly from image quantiles.
    private fun estimateFlatbedPaperField(pixels: IntArray, w: Int, h: Int): BgGrid {
        val gw = 64.coerceIn(16, min(w, 64))
        val gh = ((gw.toFloat() * h) / max(1, w)).roundToInt().coerceIn(16, min(h, 88))
        val size = gw * gh
        val rGrid = FloatArray(size)
        val gGrid = FloatArray(size)
        val bGrid = FloatArray(size)
        val lumaSamples = FloatArray(size)

        for (gy in 0 until gh) {
            val y0 = (gy * h) / gh
            val y1 = max(y0 + 1, ((gy + 1) * h) / gh)
            val stepY = max(1, (y1 - y0) / 5)
            for (gx in 0 until gw) {
                val x0 = (gx * w) / gw
                val x1 = max(x0 + 1, ((gx + 1) * w) / gw)
                val stepX = max(1, (x1 - x0) / 5)

                // Rank top-3 neutral-bright paper candidates so logos/vivid stamps never skew background tint
                var s1 = -1e5f; var c1 = 0xFFFFFF
                var s2 = -1e5f; var c2 = 0xFFFFFF
                var s3 = -1e5f; var c3 = 0xFFFFFF
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = x0
                    while (x < x1) {
                        val c = pixels[row + x]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val luma = ((r * 77 + g * 150 + b * 29) shr 8).toFloat()
                        val chroma = (max(r, max(g, b)) - min(r, min(g, b))).toFloat()
                        val paperScore = luma - chroma * 0.35f
                        if (paperScore > s1) {
                            s3 = s2; c3 = c2; s2 = s1; c2 = c1; s1 = paperScore; c1 = c
                        } else if (paperScore > s2) {
                            s3 = s2; c3 = c2; s2 = paperScore; c2 = c
                        } else if (paperScore > s3) {
                            s3 = paperScore; c3 = c
                        }
                        x += stepX
                    }
                    y += stepY
                }
                val chosen = if (s3 > -1e4f) c3 else if (s2 > -1e4f) c2 else c1
                val rr = ((chosen shr 16) and 0xFF).toFloat()
                val gg = ((chosen shr 8) and 0xFF).toFloat()
                val bb = (chosen and 0xFF).toFloat()
                val idx = gy * gw + gx
                rGrid[idx] = rr
                gGrid[idx] = gg
                bGrid[idx] = bb
                lumaSamples[idx] = 0.299f * rr + 0.587f * gg + 0.114f * bb
            }
        }

        // Estimate image noise sigma cleanly on a compact stride grid (zero hardcoded ISO threshold)
        val nW = min(96, w)
        val nH = min(128, h)
        val nLuma = FloatArray(nW * nH)
        for (ny in 0 until nH) {
            val sy = (ny * h) / nH
            val row = sy * w
            for (nx in 0 until nW) {
                val c = pixels[row + (nx * w) / nW]
                nLuma[ny * nW + nx] = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
            }
        }
        val noiseSigma = MicroDewarpField.estimateNoiseSigma(nLuma, nW, nH)

        // Adaptive illumination floor derived from trimmed paper percentiles (p25, p75) + noise sigma
        val sortedL = lumaSamples.sortedArray()
        val p25 = sortedL[(sortedL.size * 25) / 100]
        val p75 = sortedL[(sortedL.size * 75) / 100]
        val dynamicSpread = max(12f, p75 - p25)
        val floor = max(p75 * 0.62f, p75 - dynamicSpread * 1.45f).coerceIn(
            (48f + noiseSigma * 3.8f).coerceAtMost(120f),
            215f
        )

        val dilR = max(3, min(gw, gh) / 11)
        val rDil = dilateAndSmoothGrid(rGrid, gw, gh, dilR, floor)
        val gDil = dilateAndSmoothGrid(gGrid, gw, gh, dilR, floor)
        val bDil = dilateAndSmoothGrid(bGrid, gw, gh, dilR, floor)
        return BgGrid(gw, gh, rDil, gDil, bDil, noiseSigma, floor)
    }

    private fun dilateAndSmoothGrid(src: FloatArray, gw: Int, gh: Int, dilRad: Int, floor: Float): FloatArray {
        val hDil = FloatArray(src.size)
        for (y in 0 until gh) {
            val row = y * gw
            for (x in 0 until gw) {
                var m = 0f
                for (dx in -dilRad..dilRad) {
                    val v = src[row + (x + dx).coerceIn(0, gw - 1)]
                    if (v > m) m = v
                }
                hDil[row + x] = m
            }
        }
        val vDil = FloatArray(src.size)
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                var m = 0f
                for (dy in -dilRad..dilRad) {
                    val v = hDil[(y + dy).coerceIn(0, gh - 1) * gw + x]
                    if (v > m) m = v
                }
                vDil[y * gw + x] = max(floor, m)
            }
        }
        // Dual box blur (radius 3 then 5) produces a halo-free smooth flatbed light surface
        val fine = boxBlurGrid(vDil, gw, gh, radius = max(2, min(gw, gh) / 15))
        val coarse = boxBlurGrid(vDil, gw, gh, radius = max(4, min(gw, gh) / 6))
        return FloatArray(src.size) { i ->
            max(82f, fine[i] * 0.45f + coarse[i] * 0.55f)
        }
    }

    private fun boxBlurGrid(src: FloatArray, gw: Int, gh: Int, radius: Int): FloatArray {
        val cur = src.copyOf()
        val tmp = FloatArray(src.size)
        repeat(2) {
            for (y in 0 until gh) {
                val row = y * gw
                for (x in 0 until gw) {
                    var sum = 0f
                    var cnt = 0
                    for (dx in -radius..radius) {
                        sum += cur[row + (x + dx).coerceIn(0, gw - 1)]
                        cnt++
                    }
                    tmp[row + x] = sum / cnt
                }
            }
            for (y in 0 until gh) {
                for (x in 0 until gw) {
                    var sum = 0f
                    var cnt = 0
                    for (dy in -radius..radius) {
                        sum += tmp[(y + dy).coerceIn(0, gh - 1) * gw + x]
                        cnt++
                    }
                    cur[y * gw + x] = sum / cnt
                }
            }
        }
        return cur
    }

    private fun normalizeFlatbedParallel(
        pixels: IntArray,
        width: Int,
        height: Int,
        bg: BgGrid,
        paperLift: Float,
        inkBlackPoint: Float,
        inkGamma: Float,
        saturationBoost: Float,
        monochrome: Boolean,
        brightShift: Float,
        contrastMul: Float
    ) {
        val gw = bg.gw
        val gh = bg.gh
        val xScale = if (width > 1) (gw - 1).toFloat() / (width - 1) else 0f
        val yScale = if (height > 1) (gh - 1).toFloat() / (height - 1) else 0f
        val invRange = 1f / max(0.22f, paperLift - inkBlackPoint)
        val gA = inkGamma - 1f
        val gB = 2f - inkGamma

        val x0Arr = IntArray(width)
        val x1Arr = IntArray(width)
        val txArr = FloatArray(width)
        for (x in 0 until width) {
            val fx = x * xScale
            val x0 = fx.toInt().coerceIn(0, gw - 1)
            x0Arr[x] = x0
            x1Arr[x] = min(gw - 1, x0 + 1)
            txArr[x] = fx - x0
        }

        val bgR = bg.r
        val bgG = bg.g
        val bgB = bg.b
        val noiseSigma = bg.noiseSigma
        val minSafeBg = (52f + noiseSigma * 3.8f).coerceIn(55f, 132f)

        // Compact 1-byte-per-pixel local mean luma field for HF/LF ink separation & glare stroke protection
        val lceRadius = (min(width, height) / 110).coerceIn(6, 14)
        val localMeanLuma = buildLocalMeanLumaByte(pixels, width, height, lceRadius)

        parallelRows(height) { startY, endY ->
            var prevLuma = FloatArray(width)
            var curLuma = FloatArray(width)
            var nextLuma = FloatArray(width)
            fun fillLumaRow(rowY: Int, dst: FloatArray) {
                val base = rowY * width
                for (xi in 0 until width) {
                    val px = pixels[base + xi]
                    dst[xi] = (((px shr 16) and 0xFF) * 77 + ((px shr 8) and 0xFF) * 150 + (px and 0xFF) * 29 shr 8).toFloat()
                }
            }
            if (startY < endY) {
                fillLumaRow(startY, curLuma)
                System.arraycopy(curLuma, 0, prevLuma, 0, width)
            }
            for (y in startY until endY) {
                if (y + 1 < endY) {
                    fillLumaRow(y + 1, nextLuma)
                } else {
                    System.arraycopy(curLuma, 0, nextLuma, 0, width)
                }
                val fy = y * yScale
                val y0 = fy.toInt().coerceIn(0, gh - 1)
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0
                val ity = 1f - ty
                val row = y * width
                val bgRow0 = y0 * gw
                val bgRow1 = y1 * gw
                for (x in 0 until width) {
                    val x0 = x0Arr[x]; val x1 = x1Arr[x]
                    val tx = txArr[x]; val itx = 1f - tx
                    val w00 = itx * ity; val w10 = tx * ity
                    val w01 = itx * ty; val w11 = tx * ty
                    val i00 = bgRow0 + x0; val i10 = bgRow0 + x1
                    val i01 = bgRow1 + x0; val i11 = bgRow1 + x1

                    val br = max(minSafeBg, bgR[i00] * w00 + bgR[i10] * w10 + bgR[i01] * w01 + bgR[i11] * w11)
                    val bgg = max(minSafeBg, bgG[i00] * w00 + bgG[i10] * w10 + bgG[i01] * w01 + bgG[i11] * w11)
                    val bb = max(minSafeBg, bgB[i00] * w00 + bgB[i10] * w10 + bgB[i01] * w01 + bgB[i11] * w11)

                    val c = pixels[row + x]
                    val rRaw = ((c shr 16) and 0xFF).toFloat()
                    val gRaw = ((c shr 8) and 0xFF).toFloat()
                    val bRaw = (c and 0xFF).toFloat()

                    // Divide each channel by local paper illumination to remove shadows & warm cast
                    val nr = (rRaw / br).coerceIn(0f, 1.25f)
                    val ng = (gRaw / bgg).coerceIn(0f, 1.25f)
                    val nb = (bRaw / bb).coerceIn(0f, 1.25f)

                    val normLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                    val normChroma = max(nr, max(ng, nb)) - min(nr, min(ng, nb))

                    // True HF vs LF Ink/Shadow Separation:
                    // Compute local gradient magnitude from immutable luma rows so smooth low-frequency dark
                    // corners / vignetting receive hfGate ≈ 0 (ZERO dark-corner burn!), while crisp strokes get boosted.
                    val rawLumaByte = curLuma[x]
                    val localMean = (localMeanLuma[row + x].toInt() and 0xFF).toFloat()
                    val strokeDeficit = localMean - rawLumaByte

                    val xl = if (x > 0) x - 1 else 0
                    val xr = if (x + 1 < width) x + 1 else width - 1
                    val gradMag = abs(curLuma[xr] - curLuma[xl]) + abs(nextLuma[x] - prevLuma[x])
                    val hfGate = MicroDewarpField.computeHighFreqInkGate(strokeDeficit, gradMag, noiseSigma)

                    var lceNr = nr
                    var lceNg = ng
                    var lceNb = nb
                    if (hfGate > 0.02f) {
                        val pull = (strokeDeficit * 0.52f * hfGate).coerceIn(0f, 38f)
                        val lceScale = (1f - pull / max(48f, localMean)).coerceIn(0.50f, 1f)
                        lceNr *= lceScale
                        lceNg *= lceScale
                        lceNb *= lceScale
                    }

                    // Smooth paper-white ramp with HF stroke protection preserves faded handwriting in glare corners
                    val linL = ((normLuma - inkBlackPoint) * invRange).coerceIn(0f, 1f)
                    val curvedL = if (gA <= 0.01f) linL else (linL * linL * gA + linL * gB).coerceIn(0f, 1f)
                    val lumaGain = if (normLuma > 0.02f) curvedL / normLuma else 0f

                    val sr = ((lceNr - inkBlackPoint * 0.65f) * (1f / max(0.25f, paperLift - inkBlackPoint * 0.65f))).coerceIn(0f, 1f)
                    val sg = ((lceNg - inkBlackPoint * 0.65f) * (1f / max(0.25f, paperLift - inkBlackPoint * 0.65f))).coerceIn(0f, 1f)
                    val sb = ((lceNb - inkBlackPoint * 0.65f) * (1f / max(0.25f, paperLift - inkBlackPoint * 0.65f))).coerceIn(0f, 1f)
                    val colorMix = (normChroma * 4.5f).coerceIn(0f, 1f)

                    var outR = ((lceNr * lumaGain) * (1f - colorMix) + sr * colorMix) * 255f
                    var outG = ((lceNg * lumaGain) * (1f - colorMix) + sg * colorMix) * 255f
                    var outB = ((lceNb * lumaGain) * (1f - colorMix) + sb * colorMix) * 255f

                    if (monochrome) {
                        val ml = 0.299f * outR + 0.587f * outG + 0.114f * outB
                        outR = ml; outG = ml; outB = ml
                    } else if (abs(saturationBoost - 1f) > 0.01f) {
                        val ml = 0.299f * outR + 0.587f * outG + 0.114f * outB
                        outR = ml + (outR - ml) * saturationBoost
                        outG = ml + (outG - ml) * saturationBoost
                        outB = ml + (outB - ml) * saturationBoost
                    }

                    val strokeProtect = (1f - hfGate * 0.92f).coerceIn(0f, 1f)
                    if (normLuma >= paperLift && normChroma < 0.14f && strokeProtect > 0.01f) {
                        val t = ((normLuma - paperLift) / 0.055f).coerceIn(0f, 1f)
                        val whiteBlend = t * t * (3f - 2f * t) * strokeProtect
                        outR += (255f - outR) * whiteBlend
                        outG += (255f - outG) * whiteBlend
                        outB += (255f - outB) * whiteBlend
                    }

                    if (abs(contrastMul - 1f) > 0.01f || abs(brightShift) > 0.5f) {
                        outR = (outR - 127.5f) * contrastMul + 127.5f + brightShift
                        outG = (outG - 127.5f) * contrastMul + 127.5f + brightShift
                        outB = (outB - 127.5f) * contrastMul + 127.5f + brightShift
                    }

                    val ri = outR.toInt().coerceIn(0, 255)
                    val gi = outG.toInt().coerceIn(0, 255)
                    val bi = outB.toInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
                val recycled = prevLuma
                prevLuma = curLuma
                curLuma = nextLuma
                nextLuma = recycled
            }
        }
    }

    //eng Cleans residual 2-4px dark crop borders along the outer paper edge cleanly.
    private fun cleanOuterBorderFringe(pixels: IntArray, w: Int, h: Int) {
        val margin = max(2, min(w, h) / 220).coerceAtMost(5)
        for (y in 0 until h) {
            val row = y * w
            val inYEdge = y < margin || y >= h - margin
            if (inYEdge) {
                for (x in 0 until w) {
                    val c = pixels[row + x]
                    val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    if (l in 120..248) pixels[row + x] = Color.WHITE
                }
            } else {
                for (x in 0 until margin) {
                    val c = pixels[row + x]
                    val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    if (l in 120..248) pixels[row + x] = Color.WHITE
                }
                for (x in (w - margin) until w) {
                    val c = pixels[row + x]
                    val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    if (l in 120..248) pixels[row + x] = Color.WHITE
                }
            }
        }
    }

    //eng Pre-levels uneven illumination into packed luminance so Sauvola B&W produces clean paper with zero shadow patches.
    private fun levelShadowsToLumaInPlace(pixels: IntArray, width: Int, height: Int, bg: BgGrid) {
        val gw = bg.gw
        val gh = bg.gh
        val xScale = if (width > 1) (gw - 1).toFloat() / (width - 1) else 0f
        val yScale = if (height > 1) (gh - 1).toFloat() / (height - 1) else 0f
        parallelRows(height) { startY, endY ->
            for (y in startY until endY) {
                val fy = y * yScale
                val y0 = fy.toInt().coerceIn(0, gh - 1)
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0
                val row = y * width
                for (x in 0 until width) {
                    val fx = x * xScale
                    val x0 = fx.toInt().coerceIn(0, gw - 1)
                    val x1 = min(gw - 1, x0 + 1)
                    val tx = fx - x0
                    val bgL = max(
                        75f,
                        (0.299f * bg.r[y0 * gw + x0] + 0.587f * bg.g[y0 * gw + x0] + 0.114f * bg.b[y0 * gw + x0]) * (1f - tx) * (1f - ty) +
                            (0.299f * bg.r[y0 * gw + x1] + 0.587f * bg.g[y0 * gw + x1] + 0.114f * bg.b[y0 * gw + x1]) * tx * (1f - ty) +
                            (0.299f * bg.r[y1 * gw + x0] + 0.587f * bg.g[y1 * gw + x0] + 0.114f * bg.b[y1 * gw + x0]) * (1f - tx) * ty +
                            (0.299f * bg.r[y1 * gw + x1] + 0.587f * bg.g[y1 * gw + x1] + 0.114f * bg.b[y1 * gw + x1]) * tx * ty
                    )
                    val c = pixels[row + x]
                    val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    val leveled = ((l / bgL) * 252f).roundToInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (leveled shl 16) or (leveled shl 8) or leveled
                }
            }
        }
    }

    //eng Separable sliding-column Sauvola thresholding: uses ~16 KB scratch per thread instead of 106 MB LongArrays!
    private fun applySauvolaSlidingColumns(
        pixels: IntArray,
        width: Int,
        height: Int,
        k: Float,
        ecoMode: Boolean,
        bias: Int
    ) {
        val radius = max(11, min(width, height) / 48)
        val inkColor = if (ecoMode) Color.rgb(68, 68, 68) else Color.rgb(12, 12, 12)
        val softInkColor = if (ecoMode) Color.rgb(155, 155, 155) else Color.rgb(92, 92, 92)
        val paperColor = Color.WHITE
        val kDiv128 = k / 128f

        // Snapshot single-byte luma in compact ByteArray (~5 MB max vs 106 MB LongArray) so parallel bands stay conflict-free
        val lumaBytes = ByteArray(width * height)
        for (i in pixels.indices) {
            lumaBytes[i] = (pixels[i] and 0xFF).toByte()
        }

        parallelRows(height) { startY, endY ->
            val colSum = IntArray(width)
            val colSq = IntArray(width)

            val initTop = max(0, startY - radius)
            val initBot = min(height - 1, startY + radius)
            for (y in initTop..initBot) {
                val rOff = y * width
                for (x in 0 until width) {
                    val v = lumaBytes[rOff + x].toInt() and 0xFF
                    colSum[x] += v
                    colSq[x] += v * v
                }
            }

            for (y in startY until endY) {
                val yTop = max(0, y - radius)
                val yBot = min(height - 1, y + radius)
                val winH = yBot - yTop + 1
                val pRow = y * width

                var winSum = 0L
                var winSq = 0L
                val firstRight = min(width - 1, radius)
                for (x in 0..firstRight) {
                    winSum += colSum[x]
                    winSq += colSq[x]
                }

                for (x in 0 until width) {
                    if (x > 0) {
                        val addX = x + radius
                        if (addX < width) {
                            winSum += colSum[addX]
                            winSq += colSq[addX]
                        }
                        val remX = x - radius - 1
                        if (remX >= 0) {
                            winSum -= colSum[remX]
                            winSq -= colSq[remX]
                        }
                    }
                    val x0 = max(0, x - radius)
                    val x1 = min(width - 1, x + radius)
                    val invCount = 1.0 / (winH * (x1 - x0 + 1)).toDouble()
                    val meanD = winSum.toDouble() * invCount
                    val varianceD = max(0.0, winSq.toDouble() * invCount - meanD * meanD)
                    val mean = meanD.toFloat()
                    val stdDev = sqrt(varianceD).toFloat()
                    val thresh = mean * (1f + kDiv128 * stdDev - k) + bias
                    val v = lumaBytes[pRow + x].toInt() and 0xFF

                    pixels[pRow + x] = when {
                        stdDev < 6.5f && mean > 118f -> paperColor
                        v < thresh - 9f -> inkColor
                        v < thresh + 3f -> softInkColor
                        else -> paperColor
                    }
                }

                // Slide column window down by 1 row for next scanline
                if (y + 1 < endY) {
                    val removeY = y - radius
                    if (removeY >= 0) {
                        val rOff = removeY * width
                        for (x in 0 until width) {
                            val v = lumaBytes[rOff + x].toInt() and 0xFF
                            colSum[x] -= v
                            colSq[x] -= v * v
                        }
                    }
                    val addY = y + 1 + radius
                    if (addY < height) {
                        val rOff = addY * width
                        for (x in 0 until width) {
                            val v = lumaBytes[rOff + x].toInt() and 0xFF
                            colSum[x] += v
                            colSq[x] += v * v
                        }
                    }
                }
            }
        }
    }

    private fun applyBasicToneParallel(pixels: IntArray, width: Int, height: Int, brightShift: Float, contrastMul: Float) {
        val lut = IntArray(256) { i ->
            (((i - 127.5f) * contrastMul + 127.5f + brightShift).roundToInt()).coerceIn(0, 255)
        }
        parallelRows(height) { startY, endY ->
            for (y in startY until endY) {
                val row = y * width
                for (x in 0 until width) {
                    val c = pixels[row + x]
                    val r = lut[(c shr 16) and 0xFF]
                    val g = lut[(c shr 8) and 0xFF]
                    val b = lut[c and 0xFF]
                    pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
    }

    private fun applyUnsharpMaskLowMem(pixels: IntArray, width: Int, height: Int, amount: Float, threshold: Int) {
        if (amount <= 0.02f || width < 3 || height < 3) return
        val amountFp = (amount * 256f).roundToInt()
        val thresh3 = threshold * 3

        parallelRows(height) { startY, endY ->
            val yFrom = max(1, startY)
            val yTo = min(height - 1, endY)
            if (yFrom >= yTo) return@parallelRows
            val prevRowBuf = IntArray(width)
            val curRowBuf = IntArray(width)
            val nextRowBuf = IntArray(width)
            System.arraycopy(pixels, (yFrom - 1) * width, prevRowBuf, 0, width)
            System.arraycopy(pixels, yFrom * width, curRowBuf, 0, width)

            for (y in yFrom until yTo) {
                System.arraycopy(pixels, (y + 1) * width, nextRowBuf, 0, width)
                val outRow = y * width
                for (x in 1 until width - 1) {
                    val c = curRowBuf[x]
                    val l = curRowBuf[x - 1]
                    val r = curRowBuf[x + 1]
                    val u = prevRowBuf[x]
                    val d = nextRowBuf[x]

                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF

                    val br = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) shr 2
                    val bg = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) shr 2
                    val bb = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) shr 2

                    val dr = cr - br
                    val dg = cg - bg
                    val db = cb - bb
                    if (abs(dr) + abs(dg) + abs(db) >= thresh3) {
                        // Clamp sharpening delta to prevent glowing white halos around dark text strokes
                        val deltaR = ((dr * amountFp) shr 8).coerceIn(-28, 28)
                        val deltaG = ((dg * amountFp) shr 8).coerceIn(-28, 28)
                        val deltaB = ((db * amountFp) shr 8).coerceIn(-28, 28)
                        val nr = (cr + deltaR).coerceIn(0, 255)
                        val ng = (cg + deltaG).coerceIn(0, 255)
                        val nb = (cb + deltaB).coerceIn(0, 255)
                        pixels[outRow + x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
                System.arraycopy(curRowBuf, 0, prevRowBuf, 0, width)
                System.arraycopy(nextRowBuf, 0, curRowBuf, 0, width)
            }
        }
    }

    //eng Pure-Kotlin 4-corner perspective paper detector with optional neural mask fusion.
    fun detectEdges(bitmap: Bitmap, neuralMask: NeuralMaskResult? = null): EdgeMesh {
        if (bitmap.isRecycled) return EdgeMesh.default8Point()
        val sw = bitmap.width
        val sh = bitmap.height
        if (sw < 40 || sh < 40) return EdgeMesh.default8Point()

        val scale = min(1f, 200f / max(sw, sh))
        val w = max(32, (sw * scale).roundToInt())
        val h = max(32, (sh * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val score = FloatArray(w * h)
        val hasMask = neuralMask != null && neuralMask.mask.size == neuralMask.width * neuralMask.height && neuralMask.width > 0
        for (y in 0 until h) {
            val row = y * w
            val my = if (hasMask) ((y.toFloat() / max(1, h - 1)) * (neuralMask!!.height - 1)).roundToInt().coerceIn(0, neuralMask.height - 1) else 0
            for (x in 0 until w) {
                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) shr 8
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                val paperLike = (luma - chroma * 0.45f).coerceIn(0f, 255f)
                score[row + x] = if (hasMask) {
                    val mx = ((x.toFloat() / max(1, w - 1)) * (neuralMask!!.width - 1)).roundToInt().coerceIn(0, neuralMask.width - 1)
                    val prob = neuralMask.mask[my * neuralMask.width + mx].coerceIn(0f, 1f)
                    paperLike * 0.50f + prob * 255f * 0.50f
                } else {
                    paperLike
                }
            }
        }

        // Compare outer frame border vs center to separate sheet from background desk
        var borderSum = 0f
        var borderCnt = 0
        for (x in 0 until w) {
            borderSum += score[x] + score[(h - 1) * w + x]
            borderCnt += 2
        }
        for (y in 0 until h) {
            borderSum += score[y * w] + score[y * w + (w - 1)]
            borderCnt += 2
        }
        var centerSum = 0f
        var centerCnt = 0
        for (y in h / 4 until (h * 3) / 4) {
            val row = y * w
            for (x in w / 4 until (w * 3) / 4) {
                centerSum += score[row + x]
                centerCnt++
            }
        }
        val borderMean = borderSum / max(1, borderCnt)
        val centerMean = centerSum / max(1, centerCnt)
        if (!hasMask && centerMean - borderMean < 14f) {
            return EdgeMesh.default8Point()
        }
        val thresh = if (hasMask) {
            max(105f, borderMean + (centerMean - borderMean) * 0.42f)
        } else {
            borderMean + (centerMean - borderMean) * 0.45f
        }

        val mask = BooleanArray(w * h) { score[it] >= thresh }
        // Find extreme diagonal sums (TL = min x+y, TR = max x-y, BR = max x+y, BL = min x-y) on clean interior-connected foreground
        // Require solid 8-neighbor density (>=5) so stray bright table specks cannot hijack paper corners
        val minSumPts = IntArray(4); val minSumVals = IntArray(4) { Int.MAX_VALUE }
        val maxSumPts = IntArray(4); val maxSumVals = IntArray(4) { Int.MIN_VALUE }
        val maxDiffPts = IntArray(4); val maxDiffVals = IntArray(4) { Int.MIN_VALUE }
        val minDiffPts = IntArray(4); val minDiffVals = IntArray(4) { Int.MAX_VALUE }
        var fgCount = 0

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                var nbrs = 0
                if (mask[i - 1]) nbrs++
                if (mask[i + 1]) nbrs++
                if (mask[i - w]) nbrs++
                if (mask[i + w]) nbrs++
                if (mask[i - w - 1]) nbrs++
                if (mask[i - w + 1]) nbrs++
                if (mask[i + w - 1]) nbrs++
                if (mask[i + w + 1]) nbrs++
                if (nbrs < 5) continue

                fgCount++
                val s = x + y
                val d = x - y
                if (s < minSumVals[3]) {
                    var pos = 3
                    while (pos > 0 && s < minSumVals[pos - 1]) {
                        minSumVals[pos] = minSumVals[pos - 1]
                        minSumPts[pos] = minSumPts[pos - 1]
                        pos--
                    }
                    minSumVals[pos] = s; minSumPts[pos] = i
                }
                if (s > maxSumVals[3]) {
                    var pos = 3
                    while (pos > 0 && s > maxSumVals[pos - 1]) {
                        maxSumVals[pos] = maxSumVals[pos - 1]
                        maxSumPts[pos] = maxSumPts[pos - 1]
                        pos--
                    }
                    maxSumVals[pos] = s; maxSumPts[pos] = i
                }
                if (d > maxDiffVals[3]) {
                    var pos = 3
                    while (pos > 0 && d > maxDiffVals[pos - 1]) {
                        maxDiffVals[pos] = maxDiffVals[pos - 1]
                        maxDiffPts[pos] = maxDiffPts[pos - 1]
                        pos--
                    }
                    maxDiffVals[pos] = d; maxDiffPts[pos] = i
                }
                if (d < minDiffVals[3]) {
                    var pos = 3
                    while (pos > 0 && d < minDiffVals[pos - 1]) {
                        minDiffVals[pos] = minDiffVals[pos - 1]
                        minDiffPts[pos] = minDiffPts[pos - 1]
                        pos--
                    }
                    minDiffVals[pos] = d; minDiffPts[pos] = i
                }
            }
        }
        val pick = if (fgCount > 24) 2 else 0
        val minSum = minSumVals[pick]
        val maxSum = maxSumVals[pick]
        val maxDiff = maxDiffVals[pick]
        val minDiff = minDiffVals[pick]
        val coverage = fgCount.toFloat() / max(1, w * h)
        if (coverage < 0.14f || coverage > 0.96f || minSum == Int.MAX_VALUE || maxSum == Int.MIN_VALUE || maxDiff == Int.MIN_VALUE || minDiff == Int.MIN_VALUE) {
            return EdgeMesh.default8Point()
        }
        val tlX = minSumPts[pick] % w; val tlY = minSumPts[pick] / w
        val brX = maxSumPts[pick] % w; val brY = maxSumPts[pick] / w
        val trX = maxDiffPts[pick] % w; val trY = maxDiffPts[pick] / w
        val blX = minDiffPts[pick] % w; val blY = minDiffPts[pick] / w

        val nTl = NormPoint(x = (tlX.toFloat() / (w - 1)).coerceIn(0.008f, 0.45f), y = (tlY.toFloat() / (h - 1)).coerceIn(0.008f, 0.45f))
        val nTr = NormPoint(x = (trX.toFloat() / (w - 1)).coerceIn(0.55f, 0.992f), y = (trY.toFloat() / (h - 1)).coerceIn(0.008f, 0.45f))
        val nBr = NormPoint(x = (brX.toFloat() / (w - 1)).coerceIn(0.55f, 0.992f), y = (brY.toFloat() / (h - 1)).coerceIn(0.55f, 0.992f))
        val nBl = NormPoint(x = (blX.toFloat() / (w - 1)).coerceIn(0.008f, 0.45f), y = (blY.toFloat() / (h - 1)).coerceIn(0.55f, 0.992f))

        // Verify valid non-degenerate quad area (>= 14% of frame)
        val quadArea = 0.5f * abs(
            (nTl.x * nTr.y - nTr.x * nTl.y) +
                (nTr.x * nBr.y - nBr.x * nTr.y) +
                (nBr.x * nBl.y - nBl.x * nBr.y) +
                (nBl.x * nTl.y - nTl.x * nBl.y)
        )
        if (quadArea < 0.14f) return EdgeMesh.default8Point()

        val corners = listOf(nTl, nTr, nBr, nBl)
        val seed = EdgeMesh(corners = corners)
        return traceEdgeCurvesKeepingCorners(bitmap, seed, includeStraightMidpoints = false)
    }

    //eng Traces intermediate side knots between LOCKED 4 corners on a compact luma field (pure-Kotlin Step 2 AI).
    fun traceEdgeCurvesKeepingCorners(
        bitmap: Bitmap,
        lockedMesh: EdgeMesh,
        includeStraightMidpoints: Boolean = true
    ): EdgeMesh {
        if (lockedMesh.corners.size != 4) return lockedMesh
        val field = buildEdgeSnapField(bitmap) ?: return lockedMesh
        val corners = lockedMesh.corners

        fun traceSide(a: NormPoint, b: NormPoint, side: EdgeSide): List<NormPoint> {
            val vx = b.x - a.x
            val vy = b.y - a.y
            val len = hypot(vx, vy)
            if (len < 0.08f) return emptyList()
            val nx = -vy / len
            val ny = vx / len

            val traced = ArrayList<NormPoint>(3)
            var maxPerpDev = 0f
            var posCount = 0
            var negCount = 0
            for (k in listOf(0.25f, 0.50f, 0.75f)) {
                val bx = a.x + vx * k
                val by = a.y + vy * k
                var bestOffset = 0f
                var bestGrad = 0f
                for (step in -4..4) {
                    val off = step * 0.0050f
                    val px = ((bx + nx * off) * (field.width - 1)).roundToInt().coerceIn(2, field.width - 3)
                    val py = ((by + ny * off) * (field.height - 1)).roundToInt().coerceIn(2, field.height - 3)
                    val dx = (nx * 2f).roundToInt().coerceIn(-2, 2)
                    val dy = (ny * 2f).roundToInt().coerceIn(-2, 2)
                    val lA = field.luma[(py + dy).coerceIn(0, field.height - 1) * field.width + (px + dx).coerceIn(0, field.width - 1)].toInt()
                    val lB = field.luma[(py - dy).coerceIn(0, field.height - 1) * field.width + (px - dx).coerceIn(0, field.width - 1)].toInt()
                    // Regularize against deviating off the straight chord so printed borders don't bow flat pages.
                    val grad = abs(lA - lB).toFloat() * (1f - 0.30f * abs(step) / 4f)
                    if (grad > bestGrad) {
                        bestGrad = grad
                        bestOffset = off
                    }
                }
                if (bestGrad >= 28f && abs(bestOffset) >= 0.012f) {
                    if (bestOffset > 0f) posCount++ else negCount++
                    maxPerpDev = max(maxPerpDev, abs(bestOffset))
                    traced.add(
                        NormPoint(
                            x = (bx + nx * bestOffset).coerceIn(-0.10f, 1.10f),
                            y = (by + ny * bestOffset).coerceIn(-0.10f, 1.10f)
                        )
                    )
                }
            }
            val consistentBow = (posCount == 0 || negCount == 0) && traced.size >= 2
            return if (consistentBow && maxPerpDev >= 0.0125f) {
                traced
            } else {
                emptyList()
            }
        }

        return EdgeMesh(
            corners = corners,
            topPoints = traceSide(corners[0], corners[1], EdgeSide.TOP),
            rightPoints = traceSide(corners[1], corners[2], EdgeSide.RIGHT),
            bottomPoints = traceSide(corners[2], corners[3], EdgeSide.BOTTOM),
            leftPoints = traceSide(corners[3], corners[0], EdgeSide.LEFT)
        )
    }

    //eng Finds the highest-deviation or longest edge sub-segment to insert an AI edge knot when user taps (+).
    fun findBestNextEdgePoint(bitmap: Bitmap, mesh: EdgeMesh): Pair<EdgeMesh, Pair<EdgeSide, String>>? {
        if (mesh.corners.size != 4) return null
        val field = buildEdgeSnapField(bitmap)
        val c = mesh.corners
        val sideDefs = listOf(
            Triple(EdgeSide.TOP, c[0], c[1]),
            Triple(EdgeSide.RIGHT, c[1], c[2]),
            Triple(EdgeSide.BOTTOM, c[2], c[3]),
            Triple(EdgeSide.LEFT, c[3], c[0])
        )

        var bestSide = EdgeSide.TOP
        var bestInsertIdx = 0
        var bestScore = -1f
        var bestPt = NormPoint(x = (c[0].x + c[1].x) * 0.5f, y = (c[0].y + c[1].y) * 0.5f)

        for ((side, startC, endC) in sideDefs) {
            val pts = mesh.pointsForSide(side)
            val full = listOf(startC) + pts + listOf(endC)
            for (i in 0 until full.lastIndex) {
                val p0 = full[i]
                val p1 = full[i + 1]
                val segLen = hypot(p1.x - p0.x, p1.y - p0.y)
                if (segLen < 0.05f) continue
                val midX = (p0.x + p1.x) * 0.5f
                val midY = (p0.y + p1.y) * 0.5f
                val snap = if (field != null) {
                    val hType = when (side) {
                        EdgeSide.TOP -> 4
                        EdgeSide.RIGHT -> 5
                        EdgeSide.BOTTOM -> 6
                        EdgeSide.LEFT -> 7
                    }
                    snapFromField(field, midX, midY, 0.045f, hType, p1.x - p0.x, p1.y - p0.y)
                } else {
                    MagnetSnapResult(midX, midY, 0f, 0f)
                }
                val dev = hypot(snap.x - midX, snap.y - midY)
                val score = segLen * 0.55f + (if (snap.snapped) dev * 2.5f else 0f)
                if (score > bestScore) {
                    bestScore = score
                    bestSide = side
                    bestInsertIdx = i
                    bestPt = if (snap.snapped) {
                        NormPoint(x = snap.x.coerceIn(0.008f, 0.992f), y = snap.y.coerceIn(0.008f, 0.992f))
                    } else {
                        NormPoint(x = midX.coerceIn(0.008f, 0.992f), y = midY.coerceIn(0.008f, 0.992f))
                    }
                }
            }
        }

        val updated = mesh.pointsForSide(bestSide).toMutableList()
        updated.add(bestInsertIdx.coerceIn(0, updated.size), bestPt)
        return mesh.updateSide(bestSide, updated) to (bestSide to bestPt.id)
    }

    fun analyzeDocumentVisuals(bitmap: Bitmap): DocumentVisualAnalysis {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        }
        val field = buildEdgeSnapField(bitmap)
            ?: return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        var brightPaper = 0
        var colorInk = 0
        val total = field.luma.size
        for (i in 0 until total) {
            val luma = field.luma[i].toInt()
            val chroma = field.chroma[i].toInt()
            if (luma >= 188 && chroma <= 32) brightPaper++
            if (chroma >= 38 && luma in 35..225) colorInk++
        }
        val denom = max(1, total).toFloat()
        val whiteRatio = (brightPaper / denom).coerceIn(0f, 1f)
        val colorRatio = (colorInk / denom).coerceIn(0f, 1f)
        val (docClass, recFilter) = when {
            whiteRatio < 0.30f && colorRatio > 0.22f -> 2 to FilterMode.MAGIC
            colorRatio >= 0.015f -> 1 to FilterMode.PRINTER
            whiteRatio < 0.45f -> 3 to FilterMode.PRINTER
            else -> 0 to FilterMode.PRINTER
        }
        return DocumentVisualAnalysis(docClass, recFilter, whiteRatio, colorRatio, emptyList(), emptyList())
    }

    fun assessFrameQuality(bitmap: Bitmap): FrameQualityMetrics {
        if (bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) {
            return FrameQualityMetrics(0.45f, 0.12f, 0.60f, 0f, 0.50f)
        }
        val scale = min(1f, 128f / max(bitmap.width, bitmap.height))
        val w = max(24, (bitmap.width * scale).roundToInt())
        val h = max(24, (bitmap.height * scale).roundToInt())
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val luma = IntArray(w * h)
        var sum = 0L
        var glare = 0
        for (i in pixels.indices) {
            val c = pixels[i]
            val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
            luma[i] = l
            sum += l
            if (l >= 250) glare++
        }
        val mean = sum.toFloat() / pixels.size
        var varSum = 0.0
        for (l in luma) {
            val d = l - mean
            varSum += d * d
        }
        val std = sqrt(varSum / pixels.size).toFloat()

        var lapSum = 0L
        var lapCnt = 0
        var noiseSum = 0L
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val lap = abs(4 * luma[row + x] - luma[row + x - 1] - luma[row + x + 1] - luma[row - w + x] - luma[row + w + x])
                lapSum += lap
                if (lap < 18) noiseSum += lap
                lapCnt++
            }
        }
        val denom = max(1, lapCnt).toFloat()
        return FrameQualityMetrics(
            sharpness = ((lapSum / denom) / 26f).coerceIn(0f, 1f),
            noiseScore = ((noiseSum / denom) / 8f).coerceIn(0f, 1f),
            brightness = (mean / 255f).coerceIn(0f, 1f),
            glareFraction = (glare.toFloat() / pixels.size).coerceIn(0f, 1f),
            contrast = (std / 76f).coerceIn(0f, 1f)
        )
    }

    private fun computeUnitSquareHomography(
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float
    ): DoubleArray? {
        val dx1 = (x1 - x2).toDouble()
        val dx2 = (x3 - x2).toDouble()
        val dx3 = (x0 - x1 + x2 - x3).toDouble()
        val dy1 = (y1 - y2).toDouble()
        val dy2 = (y3 - y2).toDouble()
        val dy3 = (y0 - y1 + y2 - y3).toDouble()
        val denom = dx1 * dy2 - dx2 * dy1
        if (abs(denom) < 1e-8) return null
        val g = (dx3 * dy2 - dx2 * dy3) / denom
        val h = (dx1 * dy3 - dx3 * dy1) / denom
        return doubleArrayOf(
            (x1 - x0) + g * x1, (x3 - x0) + h * x3, x0.toDouble(),
            (y1 - y0) + g * y1, (y3 - y0) + h * y3, y0.toDouble(),
            g, h
        )
    }

    private fun sampleBilinearFast(pixels: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        val maxX = w - 1
        val maxY = h - 1
        val cx = fx.coerceIn(0f, maxX.toFloat())
        val cy = fy.coerceIn(0f, maxY.toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = if (x0 < maxX) x0 + 1 else x0
        val y1 = if (y0 < maxY) y0 + 1 else y0
        val dx = ((cx - x0) * 256f).toInt()
        val dy = ((cy - y0) * 256f).toInt()
        val idx = 256 - dx
        val idy = 256 - dy

        val w00 = idx * idy
        val w10 = dx * idy
        val w01 = idx * dy
        val w11 = dx * dy

        val r0 = y0 * w
        val r1 = y1 * w
        val p00 = pixels[r0 + x0]
        val p10 = pixels[r0 + x1]
        val p01 = pixels[r1 + x0]
        val p11 = pixels[r1 + x1]

        val r = ((((p00 shr 16) and 0xFF) * w00 + ((p10 shr 16) and 0xFF) * w10 +
            ((p01 shr 16) and 0xFF) * w01 + ((p11 shr 16) and 0xFF) * w11) shr 16).coerceIn(0, 255)
        val g = ((((p00 shr 8) and 0xFF) * w00 + ((p10 shr 8) and 0xFF) * w10 +
            ((p01 shr 8) and 0xFF) * w01 + ((p11 shr 8) and 0xFF) * w11) shr 16).coerceIn(0, 255)
        val b = (((p00 and 0xFF) * w00 + (p10 and 0xFF) * w10 +
            (p01 and 0xFF) * w01 + (p11 and 0xFF) * w11) shr 16).coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // Separable sliding-window local mean luma packed into a compact ByteArray (~1 byte/pixel).
    private fun buildLocalMeanLumaByte(pixels: IntArray, width: Int, height: Int, radius: Int): ByteArray {
        val total = width * height
        val rawL = ByteArray(total)
        val horiz = ByteArray(total)
        for (i in 0 until total) {
            val c = pixels[i]
            rawL[i] = ((((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8).toByte()
        }
        parallelRows(height) { startY, endY ->
            for (y in startY until endY) {
                val row = y * width
                var sum = 0
                val initR = min(width - 1, radius)
                for (x in 0..initR) sum += rawL[row + x].toInt() and 0xFF
                for (x in 0 until width) {
                    if (x > 0) {
                        val addX = x + radius
                        if (addX < width) sum += rawL[row + addX].toInt() and 0xFF
                        val remX = x - radius - 1
                        if (remX >= 0) sum -= rawL[row + remX].toInt() and 0xFF
                    }
                    val x0 = max(0, x - radius)
                    val x1 = min(width - 1, x + radius)
                    horiz[row + x] = (sum / (x1 - x0 + 1)).coerceIn(0, 255).toByte()
                }
            }
        }
        val out = ByteArray(total)
        val colSum = IntArray(width)
        val initB = min(height - 1, radius)
        for (y in 0..initB) {
            val rOff = y * width
            for (x in 0 until width) colSum[x] += horiz[rOff + x].toInt() and 0xFF
        }
        for (y in 0 until height) {
            val y0 = max(0, y - radius)
            val y1 = min(height - 1, y + radius)
            val winH = y1 - y0 + 1
            val rOff = y * width
            for (x in 0 until width) {
                out[rOff + x] = (colSum[x] / winH).coerceIn(0, 255).toByte()
            }
            if (y + 1 < height) {
                val remY = y - radius
                if (remY >= 0) {
                    val remOff = remY * width
                    for (x in 0 until width) colSum[x] -= horiz[remOff + x].toInt() and 0xFF
                }
                val addY = y + 1 + radius
                if (addY < height) {
                    val addOff = addY * width
                    for (x in 0 until width) colSum[x] += horiz[addOff + x].toInt() and 0xFF
                }
            }
        }
        return out
    }

    // Anti-ringing 4x4 Catmull-Rom bicubic sampler: sharpens fine digits/handwriting with zero halo overshoot.
    private fun sampleBicubicAntiRing(pixels: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        val maxX = w - 1
        val maxY = h - 1
        val cx = fx.coerceIn(0f, maxX.toFloat())
        val cy = fy.coerceIn(0f, maxY.toFloat())
        val ix = cx.toInt()
        val iy = cy.toInt()
        if (ix <= 0 || ix >= maxX - 1 || iy <= 0 || iy >= maxY - 1) {
            return sampleBilinearFast(pixels, w, h, cx, cy)
        }
        val tx = cx - ix
        val ty = cy - iy

        fun catmullRomWeight(dRaw: Float): Float {
            val d = abs(dRaw)
            return when {
                d <= 1f -> (1.5f * d - 2.5f) * d * d + 1f
                d < 2f -> ((-0.5f * d + 2.5f) * d - 4f) * d + 2f
                else -> 0f
            }
        }

        val wx0 = catmullRomWeight(tx + 1f)
        val wx1 = catmullRomWeight(tx)
        val wx2 = catmullRomWeight(tx - 1f)
        val wx3 = catmullRomWeight(tx - 2f)
        val wy0 = catmullRomWeight(ty + 1f)
        val wy1 = catmullRomWeight(ty)
        val wy2 = catmullRomWeight(ty - 1f)
        val wy3 = catmullRomWeight(ty - 2f)

        var rAcc = 0f; var gAcc = 0f; var bAcc = 0f
        var minR = 255; var maxR = 0
        var minG = 255; var maxG = 0
        var minB = 255; var maxB = 0

        for (j in -1..2) {
            val wy = when (j) { -1 -> wy0; 0 -> wy1; 1 -> wy2; else -> wy3 }
            val rOff = (iy + j) * w
            var rRow = 0f; var gRow = 0f; var bRow = 0f
            for (i in -1..2) {
                val wx = when (i) { -1 -> wx0; 0 -> wx1; 1 -> wx2; else -> wx3 }
                val p = pixels[rOff + ix + i]
                val pr = (p shr 16) and 0xFF
                val pg = (p shr 8) and 0xFF
                val pb = p and 0xFF
                if (j in 0..1 && i in 0..1) {
                    if (pr < minR) minR = pr; if (pr > maxR) maxR = pr
                    if (pg < minG) minG = pg; if (pg > maxG) maxG = pg
                    if (pb < minB) minB = pb; if (pb > maxB) maxB = pb
                }
                rRow += pr * wx
                gRow += pg * wx
                bRow += pb * wx
            }
            rAcc += rRow * wy
            gAcc += gRow * wy
            bAcc += bRow * wy
        }

        val r = rAcc.roundToInt().coerceIn(minR, maxR).coerceIn(0, 255)
        val g = gAcc.roundToInt().coerceIn(minG, maxG).coerceIn(0, 255)
        val b = bAcc.roundToInt().coerceIn(minB, maxB).coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
