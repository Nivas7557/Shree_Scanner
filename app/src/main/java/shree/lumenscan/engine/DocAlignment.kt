package shree.lumenscan.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ultra-conservative, zero-over-rotation document alignment estimator.
 *
 * Core design rules (rebuilt from scratch after diagnosing unwanted clockwise tilt in receipts):
 * 1. The user's 4 corners & curve points define the exact document orientation.
 *    If the page is already straight (within ~0.8°) or ambiguous, output MUST stay 0.0°.
 * 2. Auto-deskew is strictly capped at ±2.5° (manual Straighten slider handles larger rotations).
 * 3. Top and bottom halves must independently agree on the SAME sign and angle within 0.6°,
 *    AND vertical edges must NOT contradict the rotation.
 * 4. External OCR skew hints are NEVER applied blindly (dot-matrix/handwritten receipts frequently
 *    produce spurious OCR block angles).
 * 5. No hidden shear bands or stacked double-warps — keeps Split-View Compare pixel-aligned!
 */
internal object DocAlignment {

    data class AlignmentResult(
        val deskewDeg: Float,
        val active: Boolean
    ) {
        companion object {
            val IDENTITY = AlignmentResult(deskewDeg = 0f, active = false)
        }
    }

    /**
     * Resolves the safe rotation angle in degrees.
     * - Manual slider always wins (clamped ±12°).
     * - Original (filterCode == 0) always stays 0° (truthful raw comparison).
     * - Auto-deskew is strictly gated so straight receipts/forms NEVER pick up bogus rotation.
     */
    fun resolveDeskew(
        previewPixels: IntArray?,
        pw: Int,
        ph: Int,
        filterCode: Int,
        autoAlignEnabled: Boolean,
        manualSkewDeg: Float
    ): AlignmentResult {
        if (abs(manualSkewDeg) >= 0.05f) {
            val clamped = manualSkewDeg.coerceIn(-12f, 12f)
            return AlignmentResult(deskewDeg = clamped, active = abs(clamped) >= 0.15f)
        }
        if (filterCode == 0 || !autoAlignEnabled || previewPixels == null || pw < 64 || ph < 64) {
            return AlignmentResult.IDENTITY
        }
        val autoDeg = estimateStrictMicroSkewDeg(previewPixels, pw, ph)
        return AlignmentResult(deskewDeg = autoDeg, active = abs(autoDeg) >= 0.85f)
    }

    /**
     * Measures genuine tiny horizontal page tilt (0.85°..2.5°).
     * Returns 0f whenever:
     * - Vertical borders/columns are already straight (within 0.6° of 0°),
     * - Top half and bottom half disagree on direction or angle (> 0.6° apart),
     * - Or the projection sharpness gain is not decisively stronger (>= 1.35x) than 0°.
     */
    fun estimateStrictMicroSkewDeg(pixels: IntArray, w: Int, h: Int): Float {
        if (w < 64 || h < 64 || pixels.size < w * h) return 0f

        val luma = FloatArray(w * h) { i ->
            val c = pixels[i]
            0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
        }

        // Build integral image for fast local adaptive ink detection (ignores shadows & tinted headers)
        val iw = w + 1
        val integ = DoubleArray(iw * (h + 1))
        for (y in 0 until h) {
            var rSum = 0.0
            val rOff = y * w
            val cur = (y + 1) * iw
            val prev = y * iw
            for (x in 0 until w) {
                rSum += luma[rOff + x]
                integ[cur + x + 1] = integ[prev + x + 1] + rSum
            }
        }

        val rad = max(4, min(w, h) / 28)
        val xLo = (w * 0.08f).toInt()
        val xHi = (w * 0.92f).toInt()
        val yLo = (h * 0.08f).toInt()
        val yHi = (h * 0.92f).toInt()
        val cx = w * 0.5f
        val cy = h * 0.5f

        val topPtsX = ArrayList<Float>(1024)
        val topPtsY = ArrayList<Float>(1024)
        val botPtsX = ArrayList<Float>(1024)
        val botPtsY = ArrayList<Float>(1024)
        val vertPtsX = ArrayList<Float>(512)
        val vertPtsY = ArrayList<Float>(512)

        for (y in yLo until yHi) {
            val ya = max(0, y - rad)
            val yb = min(h - 1, y + rad)
            val rOff = y * w
            for (x in xLo until xHi) {
                val xa = max(0, x - rad)
                val xb = min(w - 1, x + rad)
                val area = ((xb - xa + 1) * (yb - ya + 1)).toDouble()
                val sum = integ[(yb + 1) * iw + (xb + 1)] - integ[ya * iw + (xb + 1)] -
                    integ[(yb + 1) * iw + xa] + integ[ya * iw + xa]
                val mean = (sum / area).toFloat()
                val diff = mean - luma[rOff + x]
                if (diff < 14f) continue

                val gx = abs(luma[rOff + x + 1] - luma[rOff + x - 1])
                val gy = abs(luma[(y + 1) * w + x] - luma[(y - 1) * w + x])

                if (gy > 10f && gy >= gx * 1.15f) {
                    val px = x - cx
                    val py = y - cy
                    if (y < h / 2) {
                        topPtsX.add(px); topPtsY.add(py)
                    } else {
                        botPtsX.add(px); botPtsY.add(py)
                    }
                } else if (gx > 14f && gx >= gy * 1.85f) {
                    vertPtsX.add(x - cx)
                    vertPtsY.add(y - cy)
                }
            }
        }

        if (topPtsX.size < 120 || botPtsX.size < 120) return 0f

        val hist = IntArray(max(w, h))

        fun scoreHorizontal(px: List<Float>, py: List<Float>, deg: Float): Double {
            val r = deg * PI.toFloat() / 180f
            val s = sin(r)
            val c = cos(r)
            hist.fill(0, 0, h)
            for (i in px.indices) {
                val ry = (px[i] * s + py[i] * c + cy + 0.5f).toInt()
                if (ry in 0 until h) hist[ry]++
            }
            var e = 0.0
            for (y in 1 until h) {
                val d = (hist[y] - hist[y - 1]).toDouble()
                e += d * d
            }
            return e
        }

        fun scoreVertical(deg: Float): Double {
            val r = deg * PI.toFloat() / 180f
            val s = sin(r)
            val c = cos(r)
            hist.fill(0, 0, w)
            for (i in vertPtsX.indices) {
                val rx = (vertPtsX[i] * c - vertPtsY[i] * s + cx + 0.5f).toInt()
                if (rx in 0 until w) hist[rx]++
            }
            var e = 0.0
            for (x in 1 until w) {
                val d = (hist[x] - hist[x - 1]).toDouble()
                e += d * d
            }
            return e
        }

        // Sweep tight range ±2.5° at 0.25° steps (never swings wildly to ±8°!)
        fun bestAngleFor(px: List<Float>, py: List<Float>): Pair<Float, Double> {
            val zeroE = scoreHorizontal(px, py, 0f)
            var bestA = 0f
            var bestE = zeroE
            var deg = -2.5f
            while (deg <= 2.51f) {
                val e = scoreHorizontal(px, py, deg)
                if (e > bestE) {
                    bestE = e
                    bestA = deg
                }
                deg += 0.25f
            }
            return bestA to (if (zeroE > 1.0) bestE / zeroE else 1.0)
        }

        val (topDeg, topGain) = bestAngleFor(topPtsX, topPtsY)
        val (botDeg, botGain) = bestAngleFor(botPtsX, botPtsY)

        // Both halves must be clearly tilted, same direction, and close in magnitude
        if (abs(topDeg) < 0.85f || abs(botDeg) < 0.85f) return 0f
        if (topDeg * botDeg <= 0f) return 0f
        if (abs(topDeg - botDeg) > 0.65f) return 0f
        if (topGain < 1.35 || botGain < 1.35) return 0f

        val candidate = ((topDeg + botDeg) * 0.5f).coerceIn(-2.5f, 2.5f)

        // Vertical border veto: if crisp vertical lines/borders exist, they must ALSO improve by rotating!
        if (vertPtsX.size >= 90) {
            val vZero = scoreVertical(0f)
            val vCand = scoreVertical(candidate)
            if (vZero > 1.0 && vCand < vZero * 1.15) {
                return 0f
            }
        }

        // Snap to 0.05° precision around the consensus angle
        val topZero = scoreHorizontal(topPtsX, topPtsY, 0f)
        val botZero = scoreHorizontal(botPtsX, botPtsY, 0f)
        var bestFine = candidate
        var bestFineScore = scoreHorizontal(topPtsX, topPtsY, candidate) + scoreHorizontal(botPtsX, botPtsY, candidate)
        var d = candidate - 0.25f
        while (d <= candidate + 0.26f) {
            val sc = scoreHorizontal(topPtsX, topPtsY, d) + scoreHorizontal(botPtsX, botPtsY, d)
            if (sc > bestFineScore) {
                bestFineScore = sc
                bestFine = d
            }
            d += 0.05f
        }
        val fineGain = if (topZero + botZero > 1.0) bestFineScore / (topZero + botZero) else 1.0
        if (fineGain < 1.35 || abs(bestFine) < 0.85f) return 0f
        return bestFine.coerceIn(-2.5f, 2.5f)
    }

    /** Computes aspect-aware fit scale so rotated corners stay inside [0..1] without clipping edges. */
    fun computeFitScale(deskewDeg: Float, aspect: Float): Float {
        if (abs(deskewDeg) < 0.15f) return 1f
        val rad = -deskewDeg * PI.toFloat() / 180f
        val c = abs(cos(rad))
        val s = abs(sin(rad))
        val fitW = c + s / max(0.25f, aspect)
        val fitH = c + s * min(4f, aspect)
        return max(fitW, fitH).coerceIn(1f, 1.18f)
    }
}
