package shree.lumenscan.engine

import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.EdgeSide
import shree.lumenscan.model.NormPoint
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure projective geometry, edge-curve evaluation, metric aspect recovery,
 * and anti-ringing Catmull-Rom bicubic sampling for LumenScan's rebuilt engine.
 *
 * Guarantees:
 * - User's 4 corners stay 100% locked with zero drift.
 * - Curve side offsets follow PCHIP interpolation strictly honoring STRAIGHT / CURVE / AUTO modes.
 * - Bicubic sampling clamps cubic overshoot against the local 2x2 texel envelope (zero ringing/glitter).
 */
internal object DocGeometry {

    data class NormalCurveEdge(
        val active: Boolean,
        val ax: Float = 0f,
        val ay: Float = 0f,
        val vx: Float = 0f,
        val vy: Float = 0f,
        val nx: Float = 0f,
        val ny: Float = 0f,
        val invLenSq: Float = 1f,
        val sKnots: FloatArray = FloatArray(0),
        val dKnots: FloatArray = FloatArray(0),
        val slopes: FloatArray = FloatArray(0),
        val isLinearSeg: BooleanArray = BooleanArray(0)
    )

    /**
     * Computes 3x3 normalized DLT homography mapping unit square [0..1]^2 -> quad [TL, TR, BR, BL].
     * Returns null if quad is degenerate.
     */
    fun computeUnitSquareHomography(corners: List<NormPoint>): DoubleArray? {
        if (corners.size != 4) return null
        val x0 = corners[0].x.toDouble(); val y0 = corners[0].y.toDouble()
        val x1 = corners[1].x.toDouble(); val y1 = corners[1].y.toDouble()
        val x2 = corners[2].x.toDouble(); val y2 = corners[2].y.toDouble()
        val x3 = corners[3].x.toDouble(); val y3 = corners[3].y.toDouble()

        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val dy3 = y0 - y1 + y2 - y3

        val det = dx1 * dy2 - dx2 * dy1
        if (abs(det) < 1e-8) return null

        val g = (dx3 * dy2 - dx2 * dy3) / det
        val h = (dx1 * dy3 - dx3 * dy1) / det

        val a = x1 - x0 + g * x1
        val b = x3 - x0 + h * x3
        val c = x0
        val d = y1 - y0 + g * y1
        val e = y3 - y0 + h * y3
        val f = y0

        return doubleArrayOf(a, b, c, d, e, f, g, h, 1.0)
    }

    /** Maps unit square (u, v) through 3x3 homography H. */
    fun applyHomography(h: DoubleArray, u: Double, v: Double): Pair<Float, Float> {
        val denom = h[6] * u + h[7] * v + 1.0
        val invD = if (abs(denom) < 1e-6) 1e6 else 1.0 / denom
        val x = ((h[0] * u + h[1] * v + h[2]) * invD).toFloat()
        val y = ((h[3] * u + h[4] * v + h[5]) * invD).toFloat()
        return x to y
    }

    /**
     * 3D Vanishing-Point Metric Aspect Ratio Recovery (Zhang planar quad rectification).
     * Recovers true physical page proportions on tilted captures while staying exact
     * on fronto-parallel quads and strictly clamping output inside [160..maxOutputDim].
     */
    fun estimateMetricOutputSize(
        tl: NormPoint,
        tr: NormPoint,
        br: NormPoint,
        bl: NormPoint,
        srcWidth: Float,
        srcHeight: Float,
        maxOutputDim: Int
    ): Pair<Int, Int> {
        val sw = max(16f, srcWidth)
        val sh = max(16f, srcHeight)
        val topW = hypot((tr.x - tl.x) * sw, (tr.y - tl.y) * sh)
        val botW = hypot((br.x - bl.x) * sw, (br.y - bl.y) * sh)
        val leftH = hypot((bl.x - tl.x) * sw, (bl.y - tl.y) * sh)
        val rightH = hypot((br.x - tr.x) * sw, (br.y - tr.y) * sh)

        val avgW2D = max(1f, (topW + botW) * 0.5f)
        val avgH2D = max(1f, (leftH + rightH) * 0.5f)
        val aspect2D = avgW2D / avgH2D
        var targetAspect = aspect2D

        val cx = sw * 0.5f
        val cy = sh * 0.5f
        val x1 = (tl.x * sw - cx).toDouble(); val y1 = (tl.y * sh - cy).toDouble()
        val x2 = (tr.x * sw - cx).toDouble(); val y2 = (tr.y * sh - cy).toDouble()
        val x3 = (br.x * sw - cx).toDouble(); val y3 = (br.y * sh - cy).toDouble()
        val x4 = (bl.x * sw - cx).toDouble(); val y4 = (bl.y * sh - cy).toDouble()

        fun cross(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double) =
            Triple(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx)

        fun dot(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double) =
            ax * bx + ay * by + az * bz

        val lTop = cross(x1, y1, 1.0, x2, y2, 1.0)
        val lBot = cross(x4, y4, 1.0, x3, y3, 1.0)
        val lLeft = cross(x1, y1, 1.0, x4, y4, 1.0)
        val lRight = cross(x2, y2, 1.0, x3, y3, 1.0)
        val vpX = cross(lTop.first, lTop.second, lTop.third, lBot.first, lBot.second, lBot.third)
        val vpY = cross(lLeft.first, lLeft.second, lLeft.third, lRight.first, lRight.second, lRight.third)

        val maxDim = max(sw, sh).toDouble()
        var focal = 0.88 * hypot(sw.toDouble(), sh.toDouble())
        if (abs(vpX.third) > 1e-4 && abs(vpY.third) > 1e-4) {
            val ux = vpX.first / vpX.third
            val vx = vpX.second / vpX.third
            val uy = vpY.first / vpY.third
            val vy = vpY.second / vpY.third
            val f2 = -(ux * uy + vx * vy)
            val fMin2 = (0.40 * maxDim) * (0.40 * maxDim)
            val fMax2 = (4.2 * maxDim) * (4.2 * maxDim)
            if (f2 in fMin2..fMax2) focal = sqrt(f2)
        }

        val m1x = x1; val m1y = y1; val m1z = focal
        val m2x = x2; val m2y = y2; val m2z = focal
        val m3x = -x3; val m3y = -y3; val m3z = -focal
        val m4x = x4; val m4y = y4; val m4z = focal

        val c1x2 = cross(m3x, m3y, m3z, m4x, m4y, m4z)
        val det = dot(m2x, m2y, m2z, c1x2.first, c1x2.second, c1x2.third)
        if (abs(det) > 1e-3) {
            val n2 = dot(m1x, m1y, m1z, c1x2.first, c1x2.second, c1x2.third) / det
            val rhsx2 = cross(m1x, m1y, m1z, m4x, m4y, m4z)
            val n3 = dot(m2x, m2y, m2z, rhsx2.first, rhsx2.second, rhsx2.third) / det
            val c1xRhs = cross(m3x, m3y, m3z, m1x, m1y, m1z)
            val n4 = dot(m2x, m2y, m2z, c1xRhs.first, c1xRhs.second, c1xRhs.third) / det

            if (n2 in 0.25..4.0 && n3 in 0.25..4.0 && n4 in 0.25..4.0) {
                val perspStrength = max(abs(n2 - 1.0), max(abs(n3 - 1.0), abs(n4 - 1.0)))
                if (perspStrength >= 0.025) {
                    val ewX = n2 * m2x - m1x; val ewY = n2 * m2y - m1y; val ewZ = (n2 - 1.0) * focal
                    val ehX = n4 * m4x - m1x; val ehY = n4 * m4y - m1y; val ehZ = (n4 - 1.0) * focal
                    val lenW = sqrt(ewX * ewX + ewY * ewY + ewZ * ewZ)
                    val lenH = sqrt(ehX * ehX + ehY * ehY + ehZ * ehZ)
                    if (lenW > 1.0 && lenH > 1.0) {
                        val metricAspect = (lenW / lenH).toFloat()
                        val ratioDelta = (metricAspect / max(1e-4f, aspect2D)).coerceIn(0.68f, 1.46f)
                        targetAspect = (aspect2D * ratioDelta).coerceIn(0.25f, 4.0f)
                    }
                }
            }
        }

        val area = avgW2D * avgH2D
        val metricW = sqrt(area * targetAspect)
        val metricH = sqrt(area / max(1e-4f, targetAspect))
        val longestRaw = max(avgW2D, avgH2D)
        val longestMetric = max(metricW, metricH)
        val crispBoost = if (longestMetric > 1f) (longestRaw / longestMetric).coerceIn(1.0f, 1.18f) else 1.0f

        var outW = max(320, (metricW * crispBoost).roundToInt())
        var outH = max(320, (metricH * crispBoost).roundToInt())
        val safeMaxDim = maxOutputDim.coerceIn(160, 3000)
        val scale = min(1.0f, safeMaxDim.toFloat() / max(outW, outH))
        outW = max(160, (outW * scale).roundToInt())
        outH = max(160, (outH * scale).roundToInt())
        return outW to outH
    }

    /** Builds normal-offset PCHIP edge curve for one side of the user's EdgeMesh. */
    fun buildNormalCurveEdge(
        ctrlPts: List<NormPoint>,
        segModes: IntArray
    ): NormalCurveEdge {
        if (ctrlPts.size <= 2) return NormalCurveEdge(active = false)
        val a = ctrlPts.first()
        val b = ctrlPts.last()
        val vx = b.x - a.x
        val vy = b.y - a.y
        val lenSq = vx * vx + vy * vy
        val len = sqrt(lenSq)
        if (len < 1e-4f) return NormalCurveEdge(active = false)
        val nx = -vy / len
        val ny = vx / len

        data class Knot(val s: Float, val d: Float, val segModeAfter: Int)
        val raw = ArrayList<Knot>(ctrlPts.size)
        raw.add(Knot(0f, 0f, if (segModes.isNotEmpty()) segModes[0] else 0))
        var maxAbsD = 0f
        for (i in 1 until ctrlPts.size - 1) {
            val dx = ctrlPts[i].x - a.x
            val dy = ctrlPts[i].y - a.y
            val s = ((dx * vx + dy * vy) / lenSq).coerceIn(0.01f, 0.99f)
            val d = dx * nx + dy * ny
            if (abs(d) > maxAbsD) maxAbsD = abs(d)
            val modeAfter = if (i < segModes.size) segModes[i] else 0
            raw.add(Knot(s, d, modeAfter))
        }
        raw.add(Knot(1f, 0f, 0))
        if (maxAbsD < 0.0015f) return NormalCurveEdge(active = false)

        raw.sortBy { it.s }
        val sList = ArrayList<Float>(raw.size)
        val dList = ArrayList<Float>(raw.size)
        val mList = ArrayList<Int>(raw.size)
        for (k in raw) {
            if (sList.isNotEmpty() && abs(k.s - sList.last()) < 0.008f) {
                if (abs(k.d) > abs(dList.last())) dList[dList.lastIndex] = k.d
                if (k.segModeAfter != 0) mList[mList.lastIndex] = k.segModeAfter
            } else {
                sList.add(k.s)
                dList.add(k.d)
                mList.add(k.segModeAfter)
            }
        }
        if (sList.size <= 2) return NormalCurveEdge(active = false)
        sList[0] = 0f; dList[0] = 0f
        sList[sList.lastIndex] = 1f; dList[dList.lastIndex] = 0f

        val n = sList.size
        val segCount = n - 1
        val h = FloatArray(segCount) { i -> max(1e-4f, sList[i + 1] - sList[i]) }
        val delta = FloatArray(segCount) { i -> (dList[i + 1] - dList[i]) / h[i] }
        val isLinear = BooleanArray(segCount)
        for (i in 0 until segCount) {
            val mode = mList[i]
            isLinear[i] = when (mode) {
                1 -> true
                2 -> false
                else -> {
                    val flat = abs(dList[i]) < 0.0018f && abs(dList[i + 1]) < 0.0018f
                    var minAdj = 1f
                    if (i > 0) minAdj = min(minAdj, h[i - 1])
                    if (i + 1 < segCount) minAdj = min(minAdj, h[i + 1])
                    val longStraight = n >= 4 && (h[i] >= 0.36f || (h[i] >= 0.26f && h[i] >= 2.15f * minAdj))
                    flat || longStraight
                }
            }
        }

        val slopes = computePchipSlopes(h, delta)
        return NormalCurveEdge(
            active = true,
            ax = a.x, ay = a.y,
            vx = vx, vy = vy,
            nx = nx, ny = ny,
            invLenSq = 1f / lenSq,
            sKnots = sList.toFloatArray(),
            dKnots = dList.toFloatArray(),
            slopes = slopes,
            isLinearSeg = isLinear
        )
    }

    /** Evaluates normal displacement (dx, dy) from a straight chord point at normalized position q. */
    fun evalNormalEdgeDelta(edge: NormalCurveEdge, qx: Float, qy: Float): Pair<Float, Float> {
        if (!edge.active) return 0f to 0f
        val s = (((qx - edge.ax) * edge.vx + (qy - edge.ay) * edge.vy) * edge.invLenSq).coerceIn(0f, 1f)
        val n = edge.sKnots.size
        var seg = 0
        while (seg < n - 2 && s > edge.sKnots[seg + 1]) seg++
        val span = max(1e-4f, edge.sKnots[seg + 1] - edge.sKnots[seg])
        val u = ((s - edge.sKnots[seg]) / span).coerceIn(0f, 1f)
        val d = if (edge.isLinearSeg[seg]) {
            edge.dKnots[seg] + (edge.dKnots[seg + 1] - edge.dKnots[seg]) * u
        } else {
            val u2 = u * u
            val u3 = u2 * u
            (2f * u3 - 3f * u2 + 1f) * edge.dKnots[seg] +
                (u3 - 2f * u2 + u) * span * edge.slopes[seg] +
                (-2f * u3 + 3f * u2) * edge.dKnots[seg + 1] +
                (u3 - u2) * span * edge.slopes[seg + 1]
        }
        return (edge.nx * d) to (edge.ny * d)
    }

    fun buildMeshCurves(mesh: EdgeMesh): Array<NormalCurveEdge> {
        val corners = mesh.corners
        if (corners.size != 4) return Array(4) { NormalCurveEdge(false) }
        val tl = corners[0]; val tr = corners[1]; val br = corners[2]; val bl = corners[3]
        return arrayOf(
            buildNormalCurveEdge(listOf(tl) + mesh.topPoints + listOf(tr), mesh.segmentModesArrayForSide(EdgeSide.TOP, false)),
            buildNormalCurveEdge(listOf(tr) + mesh.rightPoints + listOf(br), mesh.segmentModesArrayForSide(EdgeSide.RIGHT, false)),
            buildNormalCurveEdge(listOf(bl) + mesh.bottomPoints.reversed() + listOf(br), mesh.segmentModesArrayForSide(EdgeSide.BOTTOM, true)),
            buildNormalCurveEdge(listOf(tl) + mesh.leftPoints.reversed() + listOf(bl), mesh.segmentModesArrayForSide(EdgeSide.LEFT, true))
        )
    }

    private fun computePchipSlopes(h: FloatArray, delta: FloatArray): FloatArray {
        val segCount = h.size
        val n = segCount + 1
        val slopes = FloatArray(n)
        if (segCount == 1) {
            slopes[0] = delta[0]
            slopes[1] = delta[0]
            return slopes
        }
        for (i in 1 until n - 1) {
            val dPrev = delta[i - 1]
            val dNext = delta[i]
            if (dPrev * dNext > 0f) {
                val w1 = 2f * h[i] + h[i - 1]
                val w2 = h[i] + 2f * h[i - 1]
                slopes[i] = (w1 + w2) / (w1 / dPrev + w2 / dNext)
            } else {
                slopes[i] = 0f
            }
        }
        slopes[0] = ((2f * h[0] + h[1]) * delta[0] - h[0] * delta[1]) / (h[0] + h[1])
        if (slopes[0] * delta[0] <= 0f) slopes[0] = 0f
        else if (abs(slopes[0]) > 3f * abs(delta[0])) slopes[0] = 3f * delta[0]

        val last = segCount - 1
        slopes[n - 1] = ((2f * h[last] + h[last - 1]) * delta[last] - h[last] * delta[last - 1]) / (h[last] + h[last - 1])
        if (slopes[n - 1] * delta[last] <= 0f) slopes[n - 1] = 0f
        else if (abs(slopes[n - 1]) > 3f * abs(delta[last])) slopes[n - 1] = 3f * delta[last]
        return slopes
    }

    private fun cubicWeight(t: Float): Float {
        val a = abs(t)
        return when {
            a < 1f -> (1.5f * a - 2.5f) * a * a + 1f
            a < 2f -> ((-0.5f * a + 2.5f) * a - 4f) * a + 2f
            else -> 0f
        }
    }

    /**
     * Anti-ringing 4x4 Catmull-Rom bicubic sampling.
     * Clamps cubic overshoot strictly to the local 2x2 texel envelope so ink edges stay
     * razor-crisp with zero bright halos or shimmering glitter.
     */
    fun sampleBicubicAntiRing(pixels: IntArray, sw: Int, sh: Int, fx: Float, fy: Float): Int {
        val ix = floor(fx).toInt()
        val iy = floor(fy).toInt()
        val tx = fx - ix
        val ty = fy - iy

        val wx0 = cubicWeight(tx + 1f); val wx1 = cubicWeight(tx)
        val wx2 = cubicWeight(tx - 1f); val wx3 = cubicWeight(tx - 2f)
        val wy0 = cubicWeight(ty + 1f); val wy1 = cubicWeight(ty)
        val wy2 = cubicWeight(ty - 1f); val wy3 = cubicWeight(ty - 2f)

        var r = 0f; var g = 0f; var b = 0f
        var minR = 255; var maxR = 0
        var minG = 255; var maxG = 0
        var minB = 255; var maxB = 0

        for (j in 0 until 4) {
            val py = (iy + j - 1).coerceIn(0, sh - 1)
            val wy = when (j) { 0 -> wy0; 1 -> wy1; 2 -> wy2; else -> wy3 }
            val rowOff = py * sw
            var rr = 0f; var gg = 0f; var bb = 0f
            for (i in 0 until 4) {
                val px = (ix + i - 1).coerceIn(0, sw - 1)
                val wx = when (i) { 0 -> wx0; 1 -> wx1; 2 -> wx2; else -> wx3 }
                val c = pixels[rowOff + px]
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF
                if ((j == 1 || j == 2) && (i == 1 || i == 2)) {
                    if (cr < minR) minR = cr; if (cr > maxR) maxR = cr
                    if (cg < minG) minG = cg; if (cg > maxG) maxG = cg
                    if (cb < minB) minB = cb; if (cb > maxB) maxB = cb
                }
                rr += cr * wx
                gg += cg * wx
                bb += cb * wx
            }
            r += rr * wy
            g += gg * wy
            b += bb * wy
        }

        val ri = r.roundToInt().coerceIn(minR, maxR).coerceIn(0, 255)
        val gi = g.roundToInt().coerceIn(minG, maxG).coerceIn(0, 255)
        val bi = b.roundToInt().coerceIn(minB, maxB).coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /** Fast bilinear pixel sampler for low-res alignment probes. */
    fun sampleBilinear(pixels: IntArray, sw: Int, sh: Int, fx: Float, fy: Float): Int {
        val x = fx.coerceIn(0f, (sw - 1).toFloat())
        val y = fy.coerceIn(0f, (sh - 1).toFloat())
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(sw - 1, x0 + 1)
        val y1 = min(sh - 1, y0 + 1)
        val tx = x - x0
        val ty = y - y0
        val itx = 1f - tx
        val ity = 1f - ty
        val w00 = itx * ity; val w10 = tx * ity
        val w01 = itx * ty; val w11 = tx * ty

        val c00 = pixels[y0 * sw + x0]; val c10 = pixels[y0 * sw + x1]
        val c01 = pixels[y1 * sw + x0]; val c11 = pixels[y1 * sw + x1]
        val r = (((c00 shr 16) and 0xFF) * w00 + ((c10 shr 16) and 0xFF) * w10 +
            ((c01 shr 16) and 0xFF) * w01 + ((c11 shr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = (((c00 shr 8) and 0xFF) * w00 + ((c10 shr 8) and 0xFF) * w10 +
            ((c01 shr 8) and 0xFF) * w01 + ((c11 shr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
            (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
