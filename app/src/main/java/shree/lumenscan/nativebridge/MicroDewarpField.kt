package shree.lumenscan.nativebridge

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Zero-hardcode 3D Surface Depth Isometric Unroller + Intelligent Differential Skew Spline
 * + Confidence-Gated 2D Elastic Micro-Dewarp Grid.
 *
 * Key mathematical pillars:
 * 1. Immerkaer 3×3 Laplacian MAD noise estimation -> derives adaptive ink thresholds & smoothing gates.
 * 2. Differential Skew θ(v) across 5 overlapping vertical bands with orthogonal vertical-line cross-check
 *    and Tikhonov neighbor regularization -> fixes tilted regions without over-skewing straight areas.
 * 3. Arc-length isometric 3D unrolling S(u) = ∫ √(1 + (λ·Z'(t))²) dt -> flattens curved book gutters/rolls
 *    monotonically while preserving true character aspect ratio (identity on flat pages).
 * 4. Vertical perspective depth foreshortening compensation derived from surface elevation Z(u).
 * 5. Elastic damped-Laplacian micro-dewarp field for subtle ripples & wave distortion.
 */
class MicroDewarpField private constructor(
    val active: Boolean,
    val gridW: Int,
    val gridH: Int,
    val dx: FloatArray,
    val dy: FloatArray,
    val maxDisplacementPct: Float,
    val confidentCells: Int,
    val noiseSigma: Float = 2.0f,
    val bandSkewDeg: FloatArray = FloatArray(5),
    val bandSkewTanLut: FloatArray = FloatArray(0),
    val unrollULut: FloatArray = FloatArray(0),
    val depthScaleVLut: FloatArray = FloatArray(0),
    val hasDifferentialSkew: Boolean = false,
    val hasIsometricUnroll: Boolean = false,
    val archDepthCoeff: Float = 0f
) {
    /** Bilinearly samples local UV source offset (dx, dy) in normalized [0..1] page space. */
    fun sampleDx(u: Float, v: Float): Float {
        if (!active) return 0f
        return sampleBilinear(dx, u, v)
    }

    fun sampleDy(u: Float, v: Float): Float {
        if (!active) return 0f
        return sampleBilinear(dy, u, v)
    }

    /** Samples smooth C1 differential skew tangent (-tan(θ(v))) at normalized row [v]. */
    fun sampleBandSkewTan(v: Float): Float {
        if (!active || !hasDifferentialSkew || bandSkewTanLut.isEmpty()) return 0f
        return sampleLut1D(bandSkewTanLut, v)
    }

    /** Maps output horizontal coordinate [u] ∈ [0..1] via monotonic arc-length isometric unrolling S(u)/S(1). */
    fun sampleUnrolledU(u: Float): Float {
        val clamped = u.coerceIn(0f, 1f)
        if (!active || !hasIsometricUnroll || unrollULut.isEmpty()) return clamped
        return sampleLut1D(unrollULut, clamped)
    }

    /** Samples gentle vertical perspective scale compensation derived from estimated 3D surface depth Z(u). */
    fun sampleDepthScaleV(u: Float): Float {
        if (!active || !hasIsometricUnroll || depthScaleVLut.isEmpty()) return 1f
        return sampleLut1D(depthScaleVLut, u.coerceIn(0f, 1f))
    }

    private fun sampleLut1D(lut: FloatArray, t: Float): Float {
        if (lut.size == 1) return lut[0]
        val fx = t.coerceIn(0f, 1f) * (lut.size - 1)
        val i0 = fx.toInt().coerceIn(0, lut.size - 2)
        val f = fx - i0
        return lut[i0] + (lut[i0 + 1] - lut[i0]) * f
    }

    private fun sampleBilinear(arr: FloatArray, u: Float, v: Float): Float {
        val gx = u.coerceIn(0f, 1f) * (gridW - 1)
        val gy = v.coerceIn(0f, 1f) * (gridH - 1)
        val x0 = gx.toInt().coerceIn(0, gridW - 2)
        val y0 = gy.toInt().coerceIn(0, gridH - 2)
        val fx = gx - x0
        val fy = gy - y0
        val row0 = y0 * gridW
        val row1 = (y0 + 1) * gridW
        val top = arr[row0 + x0] + (arr[row0 + x0 + 1] - arr[row0 + x0]) * fx
        val bot = arr[row1 + x0] + (arr[row1 + x0 + 1] - arr[row1 + x0]) * fx
        return top + (bot - top) * fy
    }

    companion object {
        val INACTIVE = MicroDewarpField(
            active = false,
            gridW = 2,
            gridH = 2,
            dx = FloatArray(4),
            dy = FloatArray(4),
            maxDisplacementPct = 0f,
            confidentCells = 0
        )

        /**
         * #3: 3D Vanishing-Point Metric Aspect Ratio Recovery (Zhang / Zheng 3D Planar Quad Rectification).
         * Recovers focal length f from orthogonal edge vanishing points when genuine perspective exists,
         * solves projective corner scale factors [n2, n3, n4], and computes the true physical width/height
         * aspect ratio of the document sheet without squishing tilted/foreshortened captures.
         */
        fun estimateMetricOutputSize(
            tlX: Float, tlY: Float,
            trX: Float, trY: Float,
            brX: Float, brY: Float,
            blX: Float, blY: Float,
            srcWidth: Float,
            srcHeight: Float,
            maxOutputDim: Int
        ): Pair<Int, Int> {
            val sw = max(16f, srcWidth)
            val sh = max(16f, srcHeight)
            val topW = kotlin.math.hypot((trX - tlX) * sw, (trY - tlY) * sh)
            val botW = kotlin.math.hypot((brX - blX) * sw, (brY - blY) * sh)
            val leftH = kotlin.math.hypot((blX - tlX) * sw, (blY - tlY) * sh)
            val rightH = kotlin.math.hypot((brX - trX) * sw, (brY - trY) * sh)

            val avgW2D = max(1f, (topW + botW) * 0.5f)
            val avgH2D = max(1f, (leftH + rightH) * 0.5f)
            val aspect2D = avgW2D / avgH2D
            var targetAspect = aspect2D

            // Centered pixel coordinates (principal point at image center)
            val cx = sw * 0.5f
            val cy = sh * 0.5f
            val x1 = tlX * sw - cx; val y1 = tlY * sh - cy
            val x2 = trX * sw - cx; val y2 = trY * sh - cy
            val x3 = brX * sw - cx; val y3 = brY * sh - cy
            val x4 = blX * sw - cx; val y4 = blY * sh - cy

            // Compute 2D edge lines & vanishing points via projective cross products
            fun cross3(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double): Triple<Double, Double, Double> =
                Triple(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx)

            val lTop = cross3(x1.toDouble(), y1.toDouble(), 1.0, x2.toDouble(), y2.toDouble(), 1.0)
            val lBot = cross3(x4.toDouble(), y4.toDouble(), 1.0, x3.toDouble(), y3.toDouble(), 1.0)
            val lLeft = cross3(x1.toDouble(), y1.toDouble(), 1.0, x4.toDouble(), y4.toDouble(), 1.0)
            val lRight = cross3(x2.toDouble(), y2.toDouble(), 1.0, x3.toDouble(), y3.toDouble(), 1.0)

            val vpX = cross3(lTop.first, lTop.second, lTop.third, lBot.first, lBot.second, lBot.third)
            val vpY = cross3(lLeft.first, lLeft.second, lLeft.third, lRight.first, lRight.second, lRight.third)

            val maxDim = max(sw, sh).toDouble()
            var focal = 0.88 * kotlin.math.hypot(sw.toDouble(), sh.toDouble())
            if (abs(vpX.third) > 1e-4 && abs(vpY.third) > 1e-4) {
                val ux = vpX.first / vpX.third
                val vx = vpX.second / vpX.third
                val uy = vpY.first / vpY.third
                val vy = vpY.second / vpY.third
                val f2 = -(ux * uy + vx * vy)
                val fMin2 = (0.40 * maxDim) * (0.40 * maxDim)
                val fMax2 = (4.2 * maxDim) * (4.2 * maxDim)
                if (f2 in fMin2..fMax2) {
                    focal = sqrt(f2)
                }
            }

            // Solve Zhang 3D planar quad consistency: [m2 | -m3 | m4] * [n2, n3, n4]^T = m1
            fun dot3(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double): Double =
                ax * bx + ay * by + az * bz

            val m1x = x1.toDouble(); val m1y = y1.toDouble(); val m1z = focal
            val m2x = x2.toDouble(); val m2y = y2.toDouble(); val m2z = focal
            val m3x = -x3.toDouble(); val m3y = -y3.toDouble(); val m3z = -focal
            val m4x = x4.toDouble(); val m4y = y4.toDouble(); val m4z = focal

            val c1x2 = cross3(m3x, m3y, m3z, m4x, m4y, m4z)
            val det = dot3(m2x, m2y, m2z, c1x2.first, c1x2.second, c1x2.third)
            if (abs(det) > 1e-3) {
                val n2 = dot3(m1x, m1y, m1z, c1x2.first, c1x2.second, c1x2.third) / det
                val rhsx2 = cross3(m1x, m1y, m1z, m4x, m4y, m4z)
                val n3 = dot3(m2x, m2y, m2z, rhsx2.first, rhsx2.second, rhsx2.third) / det
                val c1xRhs = cross3(m3x, m3y, m3z, m1x, m1y, m1z)
                val n4 = dot3(m2x, m2y, m2z, c1xRhs.first, c1xRhs.second, c1xRhs.third) / det

                if (n2 in 0.25..4.0 && n3 in 0.25..4.0 && n4 in 0.25..4.0) {
                    val perspStrength = max(abs(n2 - 1.0), max(abs(n3 - 1.0), abs(n4 - 1.0)))
                    if (perspStrength >= 0.025) {
                        val ewX = n2 * m2x - m1x
                        val ewY = n2 * m2y - m1y
                        val ewZ = (n2 - 1.0) * focal
                        val ehX = n4 * m4x - m1x
                        val ehY = n4 * m4y - m1y
                        val ehZ = (n4 - 1.0) * focal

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

            // Preserve pixel density while adapting output aspect ratio to recovered 3D sheet metric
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

        /**
         * Estimates real image noise floor σ_n using the Immerkaer 3×3 Laplacian MAD operator
         * restricted to locally flat non-edge patches (zero hardcoded ISO assumptions).
         */
        fun estimateNoiseSigma(luma: FloatArray, width: Int, height: Int): Float {
            if (width < 20 || height < 20 || luma.size < width * height) return 2.0f
            val stepY = max(2, height / 64)
            val stepX = max(2, width / 64)
            val cap = ((height / stepY) + 1) * ((width / stepX) + 1)
            val residuals = FloatArray(max(32, cap))
            var count = 0

            // First estimate rough dynamic range so we skip true dark ink cores without hardcoded 90f
            var minL = 255f
            var maxL = 0f
            var sy = 2
            while (sy < height - 2) {
                val rOff = sy * width
                var sx = 2
                while (sx < width - 2) {
                    val v = luma[rOff + sx]
                    if (v < minL) minL = v
                    if (v > maxL) maxL = v
                    sx += stepX * 2
                }
                sy += stepY * 2
            }
            val rawSpan = maxL - minL
            val span = max(12f, rawSpan)
            // Only skip dark ink cores when real dynamic contrast exists (otherwise uniform/noisy sheets get skipped)
            val inkFloor = if (rawSpan < 16f) minL - 1f else minL + span * 0.25f
            val flatGradCap = max(8f, span * 0.14f)

            var y = 2
            while (y < height - 2) {
                val rPrev = (y - 1) * width
                val rCur = y * width
                val rNext = (y + 1) * width
                var x = 2
                while (x < width - 2) {
                    val c = luma[rCur + x]
                    if (c >= inkFloor) {
                        val gx = abs(luma[rCur + x + 1] - luma[rCur + x - 1])
                        val gy = abs(luma[rNext + x] - luma[rPrev + x])
                        if (gx <= flatGradCap && gy <= flatGradCap) {
                            val lap = abs(
                                4f * c -
                                    2f * (luma[rPrev + x] + luma[rNext + x] + luma[rCur + x - 1] + luma[rCur + x + 1]) +
                                    (luma[rPrev + x - 1] + luma[rPrev + x + 1] + luma[rNext + x - 1] + luma[rNext + x + 1])
                            ) / 6f
                            if (count < residuals.size) residuals[count++] = lap
                        }
                    }
                    x += stepX
                }
                y += stepY
            }
            if (count < 16) return 2.0f
            val slice = residuals.copyOf(count)
            slice.sort()
            val mad = slice[count / 2]
            return (mad * 1.65f).coerceIn(0.8f, 18f)
        }

        /**
         * Regularizes raw per-band tilt angles using confidence-weighted Tikhonov neighbor smoothing
         * so a tilted top band levels cleanly while a straight bottom band stays straight (zero over-skew).
         */
        fun regularizeDifferentialSkewBands(
            rawDeg: FloatArray,
            confidence: FloatArray,
            maxDeg: Float = 3.2f,
            smoothnessLambda: Float = 0.72f
        ): FloatArray {
            val n = rawDeg.size
            if (n == 0) return FloatArray(0)
            val obs = FloatArray(n) { i ->
                if (confidence[i] > 0f) rawDeg[i].coerceIn(-maxDeg, maxDeg) else 0f
            }
            val cur = obs.copyOf()
            val next = FloatArray(n)
            // Prior anchors low-confidence bands gently toward 0° (never invent skew in blank margins!)
            val zeroPrior = 0.35f
            repeat(10) {
                for (i in 0 until n) {
                    var sumN = 0f
                    var cnt = 0
                    if (i > 0) { sumN += cur[i - 1]; cnt++ }
                    if (i + 1 < n) { sumN += cur[i + 1]; cnt++ }
                    val w = confidence[i].coerceAtLeast(0f)
                    val neigh = if (cnt > 0) sumN / cnt else 0f
                    val num = w * obs[i] + smoothnessLambda * neigh
                    val den = w + smoothnessLambda + (if (w < 0.15f) zeroPrior else 0.08f)
                    next[i] = (num / max(1e-4f, den)).coerceIn(-maxDeg, maxDeg)
                }
                System.arraycopy(next, 0, cur, 0, n)
            }
            // Deadzone tiny residual wobble (< 0.18 deg) so straight regions stay bit-exact flat
            for (i in 0 until n) {
                if (abs(cur[i]) < 0.18f) cur[i] = 0f
            }
            return cur
        }

        /**
         * Builds a monotonic arc-length isometric unrolling LUT S(u)/S(1) ∈ [0..1] from a smooth
         * horizontal 3D surface elevation profile Z(u).
         *
         * On a flat page (Z'(u) ≡ 0), output is exact identity `lut[i] = i / (samples - 1)`.
         * On a curved book/rolled page, compressed edges stretch back to true physical arc length
         * while preserving endpoints [0, 1] and strict monotonicity (zero text tearing or fold-over).
         */
        fun buildIsometricArcLengthLut(
            depthProfileZ: FloatArray,
            samples: Int = 65,
            depthGain: Float = 1.0f
        ): FloatArray {
            val out = FloatArray(samples)
            val m = depthProfileZ.size
            if (m < 3 || samples < 2 || depthGain <= 1e-4f) {
                for (i in 0 until samples) out[i] = i.toFloat() / max(1, samples - 1)
                return out
            }
            val du = 1f / (samples - 1)
            fun sampleZ(u: Float): Float {
                val fx = u.coerceIn(0f, 1f) * (m - 1)
                val i0 = fx.toInt().coerceIn(0, m - 2)
                val t = fx - i0
                return depthProfileZ[i0] + (depthProfileZ[i0 + 1] - depthProfileZ[i0]) * t
            }
            var accum = 0.0
            out[0] = 0f
            for (i in 1 until samples) {
                val uMid = (i - 0.5f) * du
                val uA = max(0f, uMid - du * 0.5f)
                val uB = min(1f, uMid + du * 0.5f)
                val dZdu = ((sampleZ(uB) - sampleZ(uA)) / max(1e-5f, uB - uA)) * depthGain
                // Physical sheet arc element ds = sqrt(1 + (dZ/du)^2) * du
                accum += sqrt(1.0 + dZdu.toDouble() * dZdu.toDouble()) * du.toDouble()
                out[i] = accum.toFloat()
            }
            val totalLen = max(1e-6f, out[samples - 1])
            for (i in 0 until samples) {
                out[i] = (out[i] / totalLen).coerceIn(0f, 1f)
            }
            out[0] = 0f
            out[samples - 1] = 1f
            return out
        }

        /**
         * Derives gentle vertical perspective scale compensation from normalized 3D surface depth Z(u).
         * Regions bowed closer to the lens gently compress vertically; recessed book gutters slightly expand.
         */
        fun buildDepthScaleVLut(
            depthProfileZ: FloatArray,
            samples: Int = 65,
            perspectiveStrength: Float = 0.28f
        ): FloatArray {
            val out = FloatArray(samples) { 1f }
            val m = depthProfileZ.size
            if (m < 3 || samples < 2) return out
            var meanZ = 0f
            for (z in depthProfileZ) meanZ += z
            meanZ /= m
            for (i in 0 until samples) {
                val fx = (i.toFloat() / max(1, samples - 1)) * (m - 1)
                val i0 = fx.toInt().coerceIn(0, m - 2)
                val t = fx - i0
                val z = depthProfileZ[i0] + (depthProfileZ[i0 + 1] - depthProfileZ[i0]) * t
                // Inverse-sampling perspective scale: raised crest (z > meanZ) samples wider source span
                // (> 1.0) to un-magnify it; recessed gutter (z < meanZ) samples narrower (< 1.0) to expand it.
                out[i] = (1f + (z - meanZ) * perspectiveStrength).coerceIn(0.94f, 1.06f)
            }
            return out
        }

        /**
         * High-frequency vs low-frequency stroke separation gate (zero hardcoded dark thresholds).
         * Returns [0..1]: smooth dark corners/vignetting/shadows yield ~0, sharp faint ink strokes yield ~1.
         */
        fun computeHighFreqInkGate(
            strokeDeficit: Float,
            localGradMag: Float,
            noiseSigma: Float
        ): Float {
            val deficitGate = max(1.8f, noiseSigma * 0.72f)
            val gradGate = max(5.5f, noiseSigma * 2.15f)
            if (strokeDeficit <= deficitGate || localGradMag <= gradGate * 0.5f) return 0f
            val dT = ((strokeDeficit - deficitGate) / max(4f, noiseSigma * 2.4f)).coerceIn(0f, 1f)
            val gT = ((localGradMag - gradGate * 0.5f) / max(6f, gradGate * 1.4f)).coerceIn(0f, 1f)
            val dS = dT * dT * (3f - 2f * dT)
            val gS = gT * gT * (3f - 2f * gT)
            return dS * gS
        }

        /**
         * Smooth C1 Hermite interpolation across evenly spaced differential skew bands.
         */
        fun buildBandSkewTanLut(bandDeg: FloatArray, rows: Int = 129): FloatArray {
            val lut = FloatArray(rows)
            val bCount = bandDeg.size
            if (bCount == 0 || rows <= 0) return lut
            if (bandDeg.all { abs(it) < 0.05f }) return lut
            for (y in 0 until rows) {
                val v = if (rows > 1) y.toFloat() / (rows - 1) else 0f
                val deg = interpolateBandAngle(bandDeg, v)
                lut[y] = -tan(deg * PI.toFloat() / 180f)
            }
            return lut
        }

        private fun interpolateBandAngle(bandDeg: FloatArray, vNorm: Float): Float {
            val n = bandDeg.size
            if (n == 1) return bandDeg[0]
            val pos = vNorm.coerceIn(0f, 1f) * (n - 1)
            val i0 = pos.toInt().coerceIn(0, n - 2)
            val t = pos - i0
            val s = t * t * (3f - 2f * t)
            return bandDeg[i0] + (bandDeg[i0 + 1] - bandDeg[i0]) * s
        }

        /**
         * Estimates a zero-hardcode 3D Depth Isometric + Differential Skew + 2D Elastic Micro-Dewarp field
         * from a preview ARGB frame (already homography-rectified and globally deskewed).
         */
        fun estimateFromPreview(
            pixels: IntArray,
            width: Int,
            height: Int,
            maxShiftFrac: Float = 0.052f,
            gainThreshold: Float = 1.12f,
            enableHorizontal: Boolean = true,
            enableVertical: Boolean = true
        ): MicroDewarpField {
            if (width < 80 || height < 80 || pixels.size < width * height) return INACTIVE

            // Step 1: Extract luminance & chroma-enhanced RGB edge maps (zero hardcoded thresholds)
            val total = width * height
            val lum = FloatArray(total)
            val rCh = FloatArray(total)
            val gCh = FloatArray(total)
            val bCh = FloatArray(total)
            for (i in 0 until total) {
                val c = pixels[i]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                rCh[i] = r
                gCh[i] = g
                bCh[i] = b
                lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
            }
            val noiseSigma = estimateNoiseSigma(lum, width, height)

            val integW = width + 1
            val integ = DoubleArray(integW * (height + 1))
            for (y in 0 until height) {
                var rowSum = 0.0
                val rowOff = y * width
                val cur = (y + 1) * integW
                val prev = y * integW
                for (x in 0 until width) {
                    rowSum += lum[rowOff + x]
                    integ[cur + x + 1] = integ[prev + x + 1] + rowSum
                }
            }

            // Adaptive ink threshold scaled from empirical noise floor + HF gradient
            val rad = max(4, min(width, height) / 28)
            val ink = FloatArray(total)
            val inkGate = max(6.5f, noiseSigma * 2.6f)
            val inkNorm = max(24f, inkGate * 4.2f)
            val hPts = ArrayList<Float>(total / 10) // flat packed x,y pairs for band skew
            val vEdgeCountPerBand = IntArray(5)
            val hEdgeCountPerBand = IntArray(5)
            var totalVertStrong = 0

            for (y in 1 until height - 1) {
                val y0 = max(0, y - rad)
                val y1 = min(height - 1, y + rad)
                val rowOff = y * width
                val bandIdx = ((y * 5) / height).coerceIn(0, 4)
                for (x in 1 until width - 1) {
                    val x0 = max(0, x - rad)
                    val x1 = min(width - 1, x + rad)
                    val area = ((x1 - x0 + 1) * (y1 - y0 + 1)).toDouble()
                    val sum = integ[(y1 + 1) * integW + (x1 + 1)] -
                        integ[y0 * integW + (x1 + 1)] -
                        integ[(y1 + 1) * integW + x0] +
                        integ[y0 * integW + x0]
                    val mean = (sum / area).toFloat()
                    val diff = mean - lum[rowOff + x]
                    if (diff > inkGate) {
                        val gradH = abs(lum[rowOff + x + 1] - lum[rowOff + x - 1])
                        val gradV = abs(lum[(y + 1) * width + x] - lum[(y - 1) * width + x])
                        val hf = computeHighFreqInkGate(diff, gradH + gradV, noiseSigma)
                        val strength = (((diff - inkGate) / inkNorm) * (0.4f + 0.6f * hf)).coerceIn(0f, 1f)
                        ink[rowOff + x] = strength

                        // Record horizontal-stroke candidates for differential skew & vertical rules for orthogonal cross-check
                        if (strength > 0.25f && x > width * 0.06f && x < width * 0.94f && y > height * 0.05f && y < height * 0.95f) {
                            if (gradV >= gradH * 0.72f) {
                                hPts.add(x.toFloat())
                                hPts.add(y.toFloat())
                                hEdgeCountPerBand[bandIdx]++
                            } else if (gradH > gradV * 1.45f) {
                                vEdgeCountPerBand[bandIdx]++
                                totalVertStrong++
                            }
                        }
                    }
                }
            }

            // Step 2: Intelligent Differential Skew across 5 overlapping vertical bands with orthogonal cross-check
            val nSkewBands = 5
            val rawBandDeg = FloatArray(nSkewBands)
            val bandConf = FloatArray(nSkewBands)
            val strictVertical = totalVertStrong >= max(80, (hPts.size / 2) / 5)

            if (enableVertical && hPts.size >= 160) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val hist = IntArray(height)
                val bandCenters = floatArrayOf(0.14f, 0.32f, 0.50f, 0.68f, 0.86f)
                val bandHalfSpan = 0.16f

                for (b in 0 until nSkewBands) {
                    val yMin = (bandCenters[b] - bandHalfSpan) * height
                    val yMax = (bandCenters[b] + bandHalfSpan) * height
                    val bX = ArrayList<Float>(512)
                    val bY = ArrayList<Float>(512)
                    var i = 0
                    while (i + 1 < hPts.size) {
                        val py = hPts[i + 1]
                        if (py >= yMin && py <= yMax) {
                            bX.add(hPts[i] - cx)
                            bY.add(py - cy)
                        }
                        i += 2
                    }
                    if (bX.size < 45) continue

                    fun energyAt(deg: Float): Double {
                        val radA = deg * PI.toFloat() / 180f
                        val s = kotlin.math.sin(radA)
                        val c = kotlin.math.cos(radA)
                        hist.fill(0)
                        for (k in bX.indices) {
                            val ry = (bX[k] * s + bY[k] * c + cy + 0.5f).toInt()
                            if (ry in 0 until height) hist[ry]++
                        }
                        var e = 0.0
                        for (y in 1 until height) {
                            val d = (hist[y] - hist[y - 1]).toDouble()
                            e += d * d
                        }
                        return e
                    }

                    val zeroE = energyAt(0f)
                    if (zeroE < 10.0) continue
                    var bestDeg = 0f
                    var bestE = zeroE
                    var a = -3.2f
                    while (a <= 3.21f) {
                        val sc = energyAt(a)
                        if (sc > bestE) {
                            bestE = sc
                            bestDeg = a
                        }
                        a += 0.2f
                    }
                    val reqGain = if (strictVertical && vEdgeCountPerBand[b] > hEdgeCountPerBand[b] * 0.45f) 1.24 else 1.11
                    val gain = bestE / zeroE
                    if (abs(bestDeg) >= 0.30f && gain >= reqGain) {
                        val damp = if (strictVertical) 0.65f else 1.0f
                        rawBandDeg[b] = bestDeg * damp
                        bandConf[b] = ((gain - 1.0) * 3.0).toFloat().coerceIn(0.25f, 1.4f)
                    }
                }
            }
            val smoothBandDeg = regularizeDifferentialSkewBands(rawBandDeg, bandConf, maxDeg = 3.0f, smoothnessLambda = 0.72f)
            val hasDiffSkew = smoothBandDeg.any { abs(it) >= 0.22f }
            val bandSkewTanLut = if (hasDiffSkew) buildBandSkewTanLut(smoothBandDeg, rows = 129) else FloatArray(0)

            // Step 3: Estimate local vertical bow/wave dy(col, band) via adjacent column cross-correlation
            val gridW = 11
            val gridH = 15
            val obsDy = FloatArray(gridW * gridH)
            val confDy = FloatArray(gridW * gridH)
            val obsDx = FloatArray(gridW * gridH)
            val confDx = FloatArray(gridW * gridH)
            val colZSum = FloatArray(gridW)
            val colZW = FloatArray(gridW)
            var confidentDyCount = 0
            var confidentDxCount = 0

            if (enableVertical) {
                val nCols = 7
                val nBands = 8
                val maxStepPx = max(3, min(11, (height * 0.022f).roundToInt()))
                val bandH = (height * 0.88f) / nBands
                val colW = (width * 0.86f) / nCols
                val startX = width * 0.07f
                val startY = height * 0.06f

                for (b in 0 until nBands) {
                    val yLo = max(0, (startY + b * bandH - bandH * 0.18f).toInt())
                    val yHi = min(height, (startY + (b + 1) * bandH + bandH * 0.18f).toInt())
                    val pLen = yHi - yLo
                    if (pLen < 20) continue

                    val profiles = Array(nCols) { FloatArray(pLen) }
                    val energy = FloatArray(nCols)
                    for (c in 0 until nCols) {
                        val xLo = max(0, (startX + c * colW).toInt())
                        val xHi = min(width, (startX + (c + 1) * colW).toInt())
                        if (xHi <= xLo) continue
                        var sumE = 0f
                        for (yy in 0 until pLen) {
                            val rowOff = (yLo + yy) * width
                            var acc = 0f
                            for (xx in xLo until xHi) acc += ink[rowOff + xx]
                            val avg = acc / (xHi - xLo)
                            profiles[c][yy] = avg
                            sumE += avg
                        }
                        energy[c] = sumE
                    }

                    val midC = nCols / 2
                    val relShiftPx = FloatArray(nCols)
                    val pairConf = FloatArray(nCols)
                    var validBandPairs = 0

                    for (c in midC until nCols - 1) {
                        if (energy[c] < 0.7f || energy[c + 1] < 0.7f) continue
                        val match = findBestShift(profiles[c], profiles[c + 1], maxStepPx, gainThreshold)
                        if (match.confident) {
                            relShiftPx[c + 1] = relShiftPx[c] + match.shiftPx
                            pairConf[c + 1] = match.weight
                            validBandPairs++
                        } else {
                            relShiftPx[c + 1] = relShiftPx[c]
                        }
                    }
                    for (c in midC downTo 1) {
                        if (energy[c] < 0.7f || energy[c - 1] < 0.7f) continue
                        val match = findBestShift(profiles[c], profiles[c - 1], maxStepPx, gainThreshold)
                        if (match.confident) {
                            relShiftPx[c - 1] = relShiftPx[c] + match.shiftPx
                            pairConf[c - 1] = match.weight
                            validBandPairs++
                        } else {
                            relShiftPx[c - 1] = relShiftPx[c]
                        }
                    }

                    if (validBandPairs < 2) continue

                    var meanShift = 0f
                    var meanW = 0f
                    for (c in 0 until nCols) {
                        val w = if (c == midC) 1f else pairConf[c]
                        if (w > 0f) {
                            meanShift += relShiftPx[c] * w
                            meanW += w
                        }
                    }
                    if (meanW > 0f) meanShift /= meanW

                    val vNorm = ((yLo + yHi) * 0.5f) / height
                    val gy = (vNorm * (gridH - 1)).roundToInt().coerceIn(0, gridH - 1)
                    for (c in 0 until nCols) {
                        val w = if (c == midC && validBandPairs >= 2) 0.55f else pairConf[c]
                        if (w <= 0f) continue
                        val uNorm = (startX + (c + 0.5f) * colW) / width
                        val gx = (uNorm * (gridW - 1)).roundToInt().coerceIn(0, gridW - 1)
                        val idx = gy * gridW + gx
                        val shiftNorm = ((relShiftPx[c] - meanShift) / height).coerceIn(-maxShiftFrac, maxShiftFrac)
                        obsDy[idx] += shiftNorm * w
                        confDy[idx] += w
                        colZSum[gx] += shiftNorm * w
                        colZW[gx] += w
                        confidentDyCount++
                    }
                }
            }

            // Step 4: Derive 3D surface elevation profile Z(u) -> Arc-Length Isometric Horizontal Unrolling
            var archDepthCoeff = 0f
            val zProfile = FloatArray(gridW)
            var zPopulated = 0
            for (gx in 0 until gridW) {
                if (colZW[gx] > 0.25f) {
                    zProfile[gx] = colZSum[gx] / colZW[gx]
                    zPopulated++
                }
            }
            var hasIsometric = false
            var unrollULut = FloatArray(0)
            var depthScaleVLut = FloatArray(0)
            if (enableHorizontal && zPopulated >= 4) {
                // Smoothly fill unobserved edge columns & apply mild quadratic + neighbor smoothing
                val smoothZ = zProfile.copyOf()
                repeat(4) {
                    val tmp = smoothZ.copyOf()
                    for (gx in 0 until gridW) {
                        val l = if (gx > 0) smoothZ[gx - 1] else smoothZ[gx]
                        val r = if (gx + 1 < gridW) smoothZ[gx + 1] else smoothZ[gx]
                        val obsW = colZW[gx].coerceAtMost(2f)
                        tmp[gx] = (obsW * zProfile[gx] + 1.2f * (l + r) * 0.5f) / (obsW + 1.2f)
                    }
                    System.arraycopy(tmp, 0, smoothZ, 0, gridW)
                }
                var minZ = Float.POSITIVE_INFINITY
                var maxZ = Float.NEGATIVE_INFINITY
                for (z in smoothZ) {
                    if (z < minZ) minZ = z
                    if (z > maxZ) maxZ = z
                }
                val relief = maxZ - minZ
                if (relief >= 0.008f) {
                    hasIsometric = true
                    archDepthCoeff = relief.coerceIn(0f, 0.14f)
                    // Scale physical Z slope proportionally so gentle ripples unroll gently and stronger curls unroll deeper
                    val gain = (2.6f * (relief / 0.025f)).coerceIn(1.2f, 3.8f)
                    unrollULut = buildIsometricArcLengthLut(smoothZ, samples = 65, depthGain = gain)
                    depthScaleVLut = buildDepthScaleVLut(smoothZ, samples = 65, perspectiveStrength = 1.6f)
                }
            }

            // Step 5: Estimate local horizontal bend dx(band, col) on vertical rulings / column gutters
            if (enableHorizontal) {
                val nSlices = 6
                val nRowBands = 7
                val maxStepPx = max(2, min(9, (width * 0.018f).roundToInt()))
                val bandH = (height * 0.86f) / nRowBands
                val sliceW = (width * 0.88f) / nSlices
                val startX = width * 0.06f
                val startY = height * 0.07f

                for (s in 0 until nSlices) {
                    val xLo = max(0, (startX + s * sliceW - sliceW * 0.14f).toInt())
                    val xHi = min(width, (startX + (s + 1) * sliceW + sliceW * 0.14f).toInt())
                    val pLen = xHi - xLo
                    if (pLen < 20) continue

                    val profiles = Array(nRowBands) { FloatArray(pLen) }
                    val energy = FloatArray(nRowBands)
                    for (r in 0 until nRowBands) {
                        val yLo = max(0, (startY + r * bandH).toInt())
                        val yHi = min(height, (startY + (r + 1) * bandH).toInt())
                        if (yHi <= yLo) continue
                        var sumE = 0f
                        for (xx in 0 until pLen) {
                            var acc = 0f
                            for (yy in yLo until yHi) acc += ink[yy * width + xLo + xx]
                            val avg = acc / (yHi - yLo)
                            profiles[r][xx] = avg
                            sumE += avg
                        }
                        energy[r] = sumE
                    }

                    val midR = nRowBands / 2
                    val relShiftPx = FloatArray(nRowBands)
                    val pairConf = FloatArray(nRowBands)
                    var validSlicePairs = 0

                    for (r in midR until nRowBands - 1) {
                        if (energy[r] < 0.7f || energy[r + 1] < 0.7f) continue
                        val match = findBestShift(profiles[r], profiles[r + 1], maxStepPx, gainThreshold + 0.03f)
                        if (match.confident) {
                            relShiftPx[r + 1] = relShiftPx[r] + match.shiftPx
                            pairConf[r + 1] = match.weight
                            validSlicePairs++
                        } else {
                            relShiftPx[r + 1] = relShiftPx[r]
                        }
                    }
                    for (r in midR downTo 1) {
                        if (energy[r] < 0.7f || energy[r - 1] < 0.7f) continue
                        val match = findBestShift(profiles[r], profiles[r - 1], maxStepPx, gainThreshold + 0.03f)
                        if (match.confident) {
                            relShiftPx[r - 1] = relShiftPx[r] + match.shiftPx
                            pairConf[r - 1] = match.weight
                            validSlicePairs++
                        } else {
                            relShiftPx[r - 1] = relShiftPx[r]
                        }
                    }

                    if (validSlicePairs < 2) continue

                    var meanShift = 0f
                    var meanW = 0f
                    for (r in 0 until nRowBands) {
                        val w = if (r == midR) 1f else pairConf[r]
                        if (w > 0f) {
                            meanShift += relShiftPx[r] * w
                            meanW += w
                        }
                    }
                    if (meanW > 0f) meanShift /= meanW

                    val uNorm = ((xLo + xHi) * 0.5f) / width
                    val gx = (uNorm * (gridW - 1)).roundToInt().coerceIn(0, gridW - 1)
                    for (r in 0 until nRowBands) {
                        val w = if (r == midR && validSlicePairs >= 2) 0.5f else pairConf[r]
                        if (w <= 0f) continue
                        val vNorm = (startY + (r + 0.5f) * bandH) / height
                        val gy = (vNorm * (gridH - 1)).roundToInt().coerceIn(0, gridH - 1)
                        val idx = gy * gridW + gx
                        val shiftNorm = ((relShiftPx[r] - meanShift) / width).coerceIn(-maxShiftFrac * 0.85f, maxShiftFrac * 0.85f)
                        obsDx[idx] += shiftNorm * w
                        confDx[idx] += w
                        confidentDxCount++
                    }
                }
            }

            // Step 6: Direct Continuous Horizontal/Vertical Ruling & Border Curve Tracer + 2D ARAP Mesh Optimizer
            // Traces actual printed borders, colored headers (via RGB chroma gradient), table dividers, and textline ridges,
            // then solves a coupled 21x25 As-Rigid-As-Possible + Line-Straightness mesh energy problem across the full page.
            val rulingGridW = 21
            val rulingGridH = 25
            val totalConfident = confidentDyCount + confidentDxCount
            val hasElastic = totalConfident >= 6
            val dyGrid = if (hasElastic) solveElasticLattice(obsDy, confDy, gridW, gridH, maxShiftFrac) else FloatArray(gridW * gridH)
            val dxGrid = if (hasElastic) solveElasticLattice(obsDx, confDx, gridW, gridH, maxShiftFrac * 0.85f) else FloatArray(gridW * gridH)

            var maxElasticDisp = 0f
            for (i in dyGrid.indices) {
                maxElasticDisp = max(maxElasticDisp, max(abs(dyGrid[i]), abs(dxGrid[i])))
            }
            val elasticActive = hasElastic && maxElasticDisp >= 0.0045f

            val rulingMaxShift = maxShiftFrac.coerceAtLeast(0.062f)
            val rulingResult = traceRulingCurveSurface(
                lum = lum,
                rCh = rCh,
                gCh = gCh,
                bCh = bCh,
                ink = ink,
                width = width,
                height = height,
                noiseSigma = noiseSigma,
                maxShiftFrac = rulingMaxShift,
                enableHorizontal = enableHorizontal,
                enableVertical = enableVertical,
                outGridW = rulingGridW,
                outGridH = rulingGridH,
                elasticDx = if (elasticActive && enableHorizontal) dxGrid else null,
                elasticDy = if (elasticActive && enableVertical) dyGrid else null,
                elasticGridW = gridW,
                elasticGridH = gridH
            )

            if (rulingResult.active) {
                var maxRulingDisp = 0f
                for (i in rulingResult.dx.indices) {
                    maxRulingDisp = max(maxRulingDisp, max(abs(rulingResult.dx[i]), abs(rulingResult.dy[i])))
                }
                return MicroDewarpField(
                    active = true,
                    gridW = rulingGridW,
                    gridH = rulingGridH,
                    dx = rulingResult.dx,
                    dy = rulingResult.dy,
                    maxDisplacementPct = maxRulingDisp * 100f,
                    confidentCells = totalConfident + rulingResult.curveCount * 4,
                    noiseSigma = noiseSigma,
                    bandSkewDeg = smoothBandDeg,
                    bandSkewTanLut = bandSkewTanLut,
                    unrollULut = unrollULut,
                    depthScaleVLut = depthScaleVLut,
                    // Ruling + ARAP mesh already straightens every horizontal band non-linearly — avoid double-tilting!
                    hasDifferentialSkew = hasDiffSkew && !rulingResult.hasHorizontalCurves,
                    hasIsometricUnroll = hasIsometric,
                    archDepthCoeff = archDepthCoeff
                )
            }

            if (!elasticActive && !hasDiffSkew && !hasIsometric) {
                return INACTIVE
            }

            return MicroDewarpField(
                active = true,
                gridW = gridW,
                gridH = gridH,
                dx = if (elasticActive) dxGrid else FloatArray(gridW * gridH),
                dy = if (elasticActive) dyGrid else FloatArray(gridW * gridH),
                maxDisplacementPct = maxElasticDisp * 100f,
                confidentCells = totalConfident,
                noiseSigma = noiseSigma,
                bandSkewDeg = smoothBandDeg,
                bandSkewTanLut = bandSkewTanLut,
                unrollULut = unrollULut,
                depthScaleVLut = depthScaleVLut,
                hasDifferentialSkew = hasDiffSkew,
                hasIsometricUnroll = hasIsometric,
                archDepthCoeff = archDepthCoeff
            )
        }

        private data class RulingSurfaceResult(
            val active: Boolean,
            val dx: FloatArray,
            val dy: FloatArray,
            val hasHorizontalCurves: Boolean,
            val hasVerticalCurves: Boolean,
            val curveCount: Int
        )

        private data class TracedCurve(
            val meanCoord: Float,      // normalized [0..1] mean y (for horizontal) or mean x (for vertical)
            val offsets: FloatArray,   // normalized (actual - meanCoord) per strip sample
            val rawValid: BooleanArray,// directly observed peak confidence before gap-bridging
            val valid: BooleanArray,   // valid after bridging/filtering
            val strength: Float
        )

        private fun sampleGrid(arr: FloatArray, w: Int, h: Int, u: Float, v: Float): Float {
            val gx = u.coerceIn(0f, 1f) * (w - 1)
            val gy = v.coerceIn(0f, 1f) * (h - 1)
            val x0 = gx.toInt().coerceIn(0, w - 2)
            val y0 = gy.toInt().coerceIn(0, h - 2)
            val fx = gx - x0
            val fy = gy - y0
            val r0 = y0 * w
            val r1 = (y0 + 1) * w
            val t = arr[r0 + x0] + (arr[r0 + x0 + 1] - arr[r0 + x0]) * fx
            val b = arr[r1 + x0] + (arr[r1 + x0 + 1] - arr[r1 + x0]) * fx
            return t + (b - t) * fy
        }

        // Prevent text fold-over or tearing by guaranteeing coordinate map u + dx and v + dy stay strictly increasing
        private fun enforceMonotonicField(dx: FloatArray, dy: FloatArray, w: Int, h: Int) {
            if (h >= 2) {
                val maxDv = (0.45f / (h - 1)).coerceAtLeast(0.008f)
                for (x in 0 until w) {
                    for (y in 1 until h) {
                        val prev = dy[(y - 1) * w + x]
                        val cur = dy[y * w + x]
                        val diff = cur - prev
                        if (abs(diff) > maxDv) {
                            dy[y * w + x] = prev + diff.coerceIn(-maxDv, maxDv)
                        }
                    }
                }
            }
            if (w >= 2) {
                val maxDu = (0.45f / (w - 1)).coerceAtLeast(0.008f)
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 1 until w) {
                        val prev = dx[row + x - 1]
                        val cur = dx[row + x]
                        val diff = cur - prev
                        if (abs(diff) > maxDu) {
                            dx[row + x] = prev + diff.coerceIn(-maxDu, maxDu)
                        }
                    }
                }
            }
        }

        /**
         * Traces continuous horizontal & vertical printed borders / table rulings / textline ridges
         * using combined luminance + RGB chroma gradients so colored borders (green/red/orange receipts)
         * and wavy edges lock accurately across the entire page and flatten end-to-end.
         */
        private fun traceRulingCurveSurface(
            lum: FloatArray,
            rCh: FloatArray,
            gCh: FloatArray,
            bCh: FloatArray,
            ink: FloatArray,
            width: Int,
            height: Int,
            noiseSigma: Float,
            maxShiftFrac: Float,
            enableHorizontal: Boolean,
            enableVertical: Boolean,
            outGridW: Int,
            outGridH: Int,
            elasticDx: FloatArray? = null,
            elasticDy: FloatArray? = null,
            elasticGridW: Int = 0,
            elasticGridH: Int = 0
        ): RulingSurfaceResult {
            val emptyDx = FloatArray(outGridW * outGridH)
            val emptyDy = FloatArray(outGridW * outGridH)
            if (width < 80 || height < 80) {
                return RulingSurfaceResult(false, emptyDx, emptyDy, false, false, 0)
            }

            // Build combined luminance + chroma gradient maps (captures faint colored borders cleanly!)
            val hResp = FloatArray(width * height)
            val vResp = FloatArray(width * height)
            val gradFloor = max(7.0f, noiseSigma * 2.4f)
            for (y in 1 until height - 1) {
                val rUp = (y - 1) * width
                val rCur = y * width
                val rDn = (y + 1) * width
                for (x in 1 until width - 1) {
                    val dyL = abs(lum[rDn + x] - lum[rUp + x])
                    val dyC = (abs(rCh[rDn + x] - rCh[rUp + x]) +
                        abs(gCh[rDn + x] - gCh[rUp + x]) +
                        abs(bCh[rDn + x] - bCh[rUp + x])) * 0.35f
                    val dxL = abs(lum[rCur + x + 1] - lum[rCur + x - 1])
                    val dxC = (abs(rCh[rCur + x + 1] - rCh[rCur + x - 1]) +
                        abs(gCh[rCur + x + 1] - gCh[rCur + x - 1]) +
                        abs(bCh[rCur + x + 1] - bCh[rCur + x - 1])) * 0.35f

                    val gv = max(dyL, dyC)
                    val gh = max(dxL, dxC)
                    // Favor predominantly horizontal edges for hResp and vertical edges for vResp
                    if (gv > gradFloor && gv >= gh * 0.65f) {
                        hResp[rCur + x] = (gv - gradFloor).coerceAtMost(140f)
                    }
                    if (gh > gradFloor && gh >= gv * 0.65f) {
                        vResp[rCur + x] = (gh - gradFloor).coerceAtMost(140f)
                    }
                }
            }

            val rawHCurves = if (enableVertical) {
                traceHorizontalCurves(hResp, width, height, outGridW, maxShiftFrac)
            } else emptyList()
            // #2: Word-Box Baseline Spline Tracing captures sparse tabular receipts & borderless paragraph lines
            val wordCurves = if (enableVertical) {
                traceWordBoxBaselineCurves(ink, width, height, outGridW, maxShiftFrac)
            } else emptyList()
            val hCurves = when {
                rawHCurves.isEmpty() -> wordCurves
                wordCurves.isEmpty() -> rawHCurves
                else -> filterCoherentCurves((rawHCurves + wordCurves).sortedBy { it.meanCoord })
            }
            val vCurves = if (enableHorizontal) {
                traceVerticalCurves(vResp, width, height, outGridH, maxShiftFrac * 0.85f)
            } else emptyList()

            // Determine whether curves exhibit real coherent wave beyond flat-page threshold (0.40%)
            val hMaxWave = hCurves.maxOfOrNull { curveMaxAbs(it) } ?: 0f
            val vMaxWave = vCurves.maxOfOrNull { curveMaxAbs(it) } ?: 0f
            val hActive = hCurves.isNotEmpty() && hMaxWave >= 0.0040f
            val vActive = vCurves.isNotEmpty() && vMaxWave >= 0.0045f

            if (!hActive && !vActive) {
                return RulingSurfaceResult(false, emptyDx, emptyDy, false, false, 0)
            }

            val (solvedDx, solvedDy) = solveArapMesh2D(
                gridW = outGridW,
                gridH = outGridH,
                aspect = width.toFloat() / max(1, height),
                hCurves = if (hActive) hCurves else emptyList(),
                vCurves = if (vActive) vCurves else emptyList(),
                elasticDx = elasticDx,
                elasticDy = elasticDy,
                elasticGridW = elasticGridW,
                elasticGridH = elasticGridH,
                maxShiftDx = maxShiftFrac * 0.85f,
                maxShiftDy = maxShiftFrac
            )

            return RulingSurfaceResult(
                active = true,
                dx = solvedDx,
                dy = solvedDy,
                hasHorizontalCurves = hActive,
                hasVerticalCurves = vActive,
                curveCount = (if (hActive) hCurves.size else 0) + (if (vActive) vCurves.size else 0)
            )
        }

        private fun curveMaxAbs(c: TracedCurve): Float {
            var m = 0f
            for (i in c.offsets.indices) {
                if (c.valid[i]) {
                    val a = abs(c.offsets[i])
                    if (a > m) m = a
                }
            }
            return m
        }

        private fun traceHorizontalCurves(
            hResp: FloatArray,
            width: Int,
            height: Int,
            nCols: Int,
            maxShiftFrac: Float
        ): List<TracedCurve> {
            val marginX = max(2, (width * 0.02f).roundToInt())
            val availW = max(16, width - marginX * 2)
            val colW = availW.toFloat() / nCols
            // Build smoothed column-averaged vertical edge profile: strip[c][y]
            val strips = Array(nCols) { FloatArray(height) }
            for (c in 0 until nCols) {
                val x0 = (marginX + c * colW).toInt().coerceIn(1, width - 2)
                val x1 = (marginX + (c + 1) * colW).toInt().coerceIn(x0 + 1, width - 1)
                val invW = 1f / max(1, x1 - x0)
                for (y in 2 until height - 2) {
                    var sum = 0f
                    val rOff = y * width
                    for (x in x0 until x1) sum += hResp[rOff + x]
                    strips[c][y] = sum * invW
                }
                // 3-pass 3-tap smoothing merges double-edges of 2–5px printed borders into one crisp centered ridge
                val sm = FloatArray(height)
                repeat(3) {
                    System.arraycopy(strips[c], 0, sm, 0, height)
                    for (y in 2 until height - 2) {
                        strips[c][y] = sm[y - 1] * 0.25f + sm[y] * 0.5f + sm[y + 1] * 0.25f
                    }
                }
            }

            // Pick strong distinct ridge seeds across the center 3 columns spanning top..bottom
            val midC = nCols / 2
            val seedProfile = FloatArray(height)
            for (y in 2 until height - 2) {
                seedProfile[y] = (strips[max(0, midC - 1)][y] + strips[midC][y] + strips[min(nCols - 1, midC + 1)][y]) / 3f
            }
            var maxSeed = 0f
            for (y in 2 until height - 2) if (seedProfile[y] > maxSeed) maxSeed = seedProfile[y]
            if (maxSeed < 12f) return emptyList()

            val minGap = max(6, (height * 0.045f).roundToInt())
            val peakFloor = max(10f, maxSeed * 0.20f)
            val candidateYs = mutableListOf<Pair<Int, Float>>()
            for (y in 3 until height - 3) {
                val v = seedProfile[y]
                if (v >= peakFloor && v >= seedProfile[y - 1] && v >= seedProfile[y + 1]) {
                    candidateYs.add(y to v)
                }
            }
            candidateYs.sortByDescending { it.second }
            val chosenSeeds = mutableListOf<Int>()
            for ((sy, _) in candidateYs) {
                if (chosenSeeds.size >= 14) break
                if (chosenSeeds.none { abs(it - sy) < minGap }) {
                    chosenSeeds.add(sy)
                }
            }
            if (chosenSeeds.isEmpty()) return emptyList()

            val maxStep = max(3, min(10, (height * 0.028f).roundToInt()))
            val rawCurves = mutableListOf<TracedCurve>()
            for (seedY in chosenSeeds) {
                val ys = FloatArray(nCols)
                val valid = BooleanArray(nCols)
                val strengths = FloatArray(nCols)
                ys[midC] = seedY.toFloat()
                valid[midC] = true
                strengths[midC] = seedProfile[seedY]
                val trackFloor = max(6f, seedProfile[seedY] * 0.26f)

                fun followDir(dir: Int) {
                    var curY = seedY.toFloat()
                    var missed = 0
                    var c = midC + dir
                    while (c in 0 until nCols) {
                        val yc = curY.roundToInt().coerceIn(2, height - 3)
                        val yLo = max(2, yc - maxStep)
                        val yHi = min(height - 3, yc + maxStep)
                        var bestY = yc
                        var bestV = -1f
                        for (yy in yLo..yHi) {
                            val d = abs(yy - curY)
                            // Gentle preference for smooth continuation prevents jumping onto neighboring line
                            val sc = strips[c][yy] * (1f - 0.03f * d)
                            if (sc > bestV) {
                                bestV = sc
                                bestY = yy
                            }
                        }
                        val rawBest = strips[c][bestY]
                        if (rawBest >= trackFloor) {
                            // Weighted centroid refinement (±2px) locks onto exact line centerline even for thick borders
                            var wSum = 0f
                            var wySum = 0f
                            val cyLo = max(1, bestY - 2)
                            val cyHi = min(height - 2, bestY + 2)
                            for (yy in cyLo..cyHi) {
                                val w = strips[c][yy]
                                wSum += w
                                wySum += w * yy
                            }
                            val refined = if (wSum > 1e-4f) (wySum / wSum).coerceIn(1f, (height - 2).toFloat()) else bestY.toFloat()
                            ys[c] = refined
                            valid[c] = true
                            strengths[c] = rawBest
                            curY = refined
                            missed = 0
                        } else {
                            ys[c] = curY
                            missed++
                            if (missed > 2) break
                        }
                        c += dir
                    }
                }

                followDir(1)
                followDir(-1)

                val validCnt = valid.count { it }
                if (validCnt < (nCols * 0.62f).roundToInt()) continue

                // Compute mean horizontal target baseline (straight horizontal line at median height)
                val vals = ArrayList<Float>(validCnt)
                for (c in 0 until nCols) if (valid[c]) vals.add(ys[c])
                vals.sort()
                val targetY = vals[vals.size / 2]

                val offsets = FloatArray(nCols)
                var maxDevPx = 0f
                var avgStr = 0f
                var validUsed = 0
                var exceededLimit = false
                for (c in 0 until nCols) {
                    if (valid[c]) {
                        val devPx = abs(ys[c] - targetY)
                        if (devPx > maxDevPx) maxDevPx = devPx
                        val dy = (ys[c] - targetY) / height
                        if (abs(dy) > maxShiftFrac) {
                            valid[c] = false
                            exceededLimit = true
                            continue
                        }
                        offsets[c] = dy
                        avgStr += strengths[c]
                        validUsed++
                    }
                }
                val maxDevFrac = maxDevPx / height
                // Reject crazy jumps (> maxShiftFrac) or curves that lost too many valid samples
                if (exceededLimit || maxDevFrac > maxShiftFrac || validUsed < (nCols * 0.62f).roundToInt()) continue
                avgStr /= max(1, validUsed)

                val rawValid = valid.copyOf()
                // Fill small gaps linearly between valid samples and apply gentle 3-tap horizontal smoothing
                fillAndSmoothCurve(offsets, valid)
                rawCurves.add(
                    TracedCurve(
                        meanCoord = (targetY / height).coerceIn(0.01f, 0.99f),
                        offsets = offsets,
                        rawValid = rawValid,
                        valid = valid,
                        strength = avgStr
                    )
                )
            }

            if (rawCurves.isEmpty()) return emptyList()
            // Sort top-to-bottom and reject isolated outlier curves whose shape contradicts neighbors
            rawCurves.sortBy { it.meanCoord }
            return filterCoherentCurves(rawCurves)
        }

        private fun traceVerticalCurves(
            vResp: FloatArray,
            width: Int,
            height: Int,
            nRows: Int,
            maxShiftFrac: Float
        ): List<TracedCurve> {
            val marginY = max(2, (height * 0.02f).roundToInt())
            val availH = max(16, height - marginY * 2)
            val rowH = availH.toFloat() / nRows
            val strips = Array(nRows) { FloatArray(width) }
            for (r in 0 until nRows) {
                val y0 = (marginY + r * rowH).toInt().coerceIn(1, height - 2)
                val y1 = (marginY + (r + 1) * rowH).toInt().coerceIn(y0 + 1, height - 1)
                val invH = 1f / max(1, y1 - y0)
                for (x in 2 until width - 2) {
                    var sum = 0f
                    for (y in y0 until y1) sum += vResp[y * width + x]
                    strips[r][x] = sum * invH
                }
                // 3-pass 3-tap smoothing merges double-edges of 2–5px vertical borders into one centered ridge
                val sm = FloatArray(width)
                repeat(3) {
                    System.arraycopy(strips[r], 0, sm, 0, width)
                    for (x in 2 until width - 2) {
                        strips[r][x] = sm[x - 1] * 0.25f + sm[x] * 0.5f + sm[x + 1] * 0.25f
                    }
                }
            }

            val midR = nRows / 2
            val seedProfile = FloatArray(width)
            for (x in 2 until width - 2) {
                seedProfile[x] = (strips[max(0, midR - 1)][x] + strips[midR][x] + strips[min(nRows - 1, midR + 1)][x]) / 3f
            }
            var maxSeed = 0f
            for (x in 2 until width - 2) if (seedProfile[x] > maxSeed) maxSeed = seedProfile[x]
            if (maxSeed < 14f) return emptyList()

            val minGap = max(6, (width * 0.05f).roundToInt())
            val peakFloor = max(12f, maxSeed * 0.24f)
            val candidateXs = mutableListOf<Pair<Int, Float>>()
            for (x in 3 until width - 3) {
                val v = seedProfile[x]
                if (v >= peakFloor && v >= seedProfile[x - 1] && v >= seedProfile[x + 1]) {
                    candidateXs.add(x to v)
                }
            }
            candidateXs.sortByDescending { it.second }
            val chosenSeeds = mutableListOf<Int>()
            for ((sx, _) in candidateXs) {
                if (chosenSeeds.size >= 10) break
                if (chosenSeeds.none { abs(it - sx) < minGap }) {
                    chosenSeeds.add(sx)
                }
            }
            if (chosenSeeds.isEmpty()) return emptyList()

            val maxStep = max(3, min(9, (width * 0.025f).roundToInt()))
            val rawCurves = mutableListOf<TracedCurve>()
            for (seedX in chosenSeeds) {
                val xs = FloatArray(nRows)
                val valid = BooleanArray(nRows)
                val strengths = FloatArray(nRows)
                xs[midR] = seedX.toFloat()
                valid[midR] = true
                strengths[midR] = seedProfile[seedX]
                val trackFloor = max(7f, seedProfile[seedX] * 0.28f)

                fun followDir(dir: Int) {
                    var curX = seedX.toFloat()
                    var missed = 0
                    var r = midR + dir
                    while (r in 0 until nRows) {
                        val xc = curX.roundToInt().coerceIn(2, width - 3)
                        val xLo = max(2, xc - maxStep)
                        val xHi = min(width - 3, xc + maxStep)
                        var bestX = xc
                        var bestV = -1f
                        for (xx in xLo..xHi) {
                            val d = abs(xx - curX)
                            val sc = strips[r][xx] * (1f - 0.03f * d)
                            if (sc > bestV) {
                                bestV = sc
                                bestX = xx
                            }
                        }
                        val rawBest = strips[r][bestX]
                        if (rawBest >= trackFloor) {
                            // Weighted centroid refinement (±2px) locks onto exact line centerline even for thick borders
                            var wSum = 0f
                            var wxSum = 0f
                            val cxLo = max(1, bestX - 2)
                            val cxHi = min(width - 2, bestX + 2)
                            for (xx in cxLo..cxHi) {
                                val w = strips[r][xx]
                                wSum += w
                                wxSum += w * xx
                            }
                            val refined = if (wSum > 1e-4f) (wxSum / wSum).coerceIn(1f, (width - 2).toFloat()) else bestX.toFloat()
                            xs[r] = refined
                            valid[r] = true
                            strengths[r] = rawBest
                            curX = refined
                            missed = 0
                        } else {
                            xs[r] = curX
                            missed++
                            if (missed > 2) break
                        }
                        r += dir
                    }
                }

                followDir(1)
                followDir(-1)

                val validCnt = valid.count { it }
                if (validCnt < (nRows * 0.60f).roundToInt()) continue

                val vals = ArrayList<Float>(validCnt)
                for (r in 0 until nRows) if (valid[r]) vals.add(xs[r])
                vals.sort()
                val targetX = vals[vals.size / 2]

                val offsets = FloatArray(nRows)
                var maxDevPx = 0f
                var avgStr = 0f
                var validUsed = 0
                var exceededLimit = false
                for (r in 0 until nRows) {
                    if (valid[r]) {
                        val devPx = abs(xs[r] - targetX)
                        if (devPx > maxDevPx) maxDevPx = devPx
                        val dx = (xs[r] - targetX) / width
                        if (abs(dx) > maxShiftFrac) {
                            valid[r] = false
                            exceededLimit = true
                            continue
                        }
                        offsets[r] = dx
                        avgStr += strengths[r]
                        validUsed++
                    }
                }
                if (exceededLimit || maxDevPx / width > maxShiftFrac || validUsed < (nRows * 0.60f).roundToInt()) continue
                avgStr /= max(1, validUsed)

                val rawValid = valid.copyOf()
                fillAndSmoothCurve(offsets, valid)
                rawCurves.add(
                    TracedCurve(
                        meanCoord = (targetX / width).coerceIn(0.01f, 0.99f),
                        offsets = offsets,
                        rawValid = rawValid,
                        valid = valid,
                        strength = avgStr
                    )
                )
            }

            if (rawCurves.isEmpty()) return emptyList()
            rawCurves.sortBy { it.meanCoord }
            return filterCoherentCurves(rawCurves)
        }

        private data class WordBox(
            val cx: Float,
            val baseY: Float,
            val w: Int,
            val h: Int
        )

        /**
         * #2: Connected-Component / Word-Box Baseline Spline Tracer.
         * Applies horizontal RLSA smearing to merge characters into word blobs, runs fast 4-connected BFS,
         * filters out stamps/logos/borders by size, chains words into logical text lines, and samples smooth
         * bottom-baseline curves across grid columns (works on sparse tables & borderless book paragraphs).
         */
        private fun traceWordBoxBaselineCurves(
            ink: FloatArray,
            width: Int,
            height: Int,
            nCols: Int,
            maxShiftFrac: Float
        ): List<TracedCurve> {
            val total = width * height
            val mask = BooleanArray(total)
            val xLo = max(2, (width * 0.02f).roundToInt())
            val xHi = min(width - 3, (width * 0.98f).roundToInt())
            val yLo = max(2, (height * 0.02f).roundToInt())
            val yHi = min(height - 3, (height * 0.98f).roundToInt())

            for (y in yLo..yHi) {
                val rOff = y * width
                for (x in xLo..xHi) {
                    if (ink[rOff + x] > 0.22f) mask[rOff + x] = true
                }
            }

            // 1D horizontal RLSA smearing merges characters of the same word without merging lines vertically
            val rlsaGap = max(3, min(7, width / 56))
            for (y in yLo..yHi) {
                val rOff = y * width
                var lastOn = -999
                for (x in xLo..xHi) {
                    if (mask[rOff + x]) {
                        val gap = x - lastOn
                        if (gap in 2..(rlsaGap + 1)) {
                            for (fillX in (lastOn + 1) until x) mask[rOff + fillX] = true
                        }
                        lastOn = x
                    }
                }
            }

            val visited = BooleanArray(total)
            val queue = IntArray(total)
            val maxBoxH = max(10, (height * 0.055f).roundToInt())
            val minBoxW = max(4, (width * 0.014f).roundToInt())
            val maxBoxW = (width * 0.44f).roundToInt()

            val boxes = ArrayList<WordBox>(96)
            for (y in yLo..yHi) {
                val rOff = y * width
                for (x in xLo..xHi) {
                    val startIdx = rOff + x
                    if (!mask[startIdx] || visited[startIdx]) continue
                    var qHead = 0
                    var qTail = 0
                    queue[qTail++] = startIdx
                    visited[startIdx] = true

                    var minX = x; var maxX = x
                    var minY = y; var maxY = y
                    var area = 0
                    while (qHead < qTail) {
                        val cur = queue[qHead++]
                        val cy = cur / width
                        val cx = cur - cy * width
                        area++
                        if (cx < minX) minX = cx
                        if (cx > maxX) maxX = cx
                        if (cy < minY) minY = cy
                        if (cy > maxY) maxY = cy

                        if (cx > xLo && mask[cur - 1] && !visited[cur - 1]) {
                            visited[cur - 1] = true; queue[qTail++] = cur - 1
                        }
                        if (cx < xHi && mask[cur + 1] && !visited[cur + 1]) {
                            visited[cur + 1] = true; queue[qTail++] = cur + 1
                        }
                        if (cy > yLo && mask[cur - width] && !visited[cur - width]) {
                            visited[cur - width] = true; queue[qTail++] = cur - width
                        }
                        if (cy < yHi && mask[cur + width] && !visited[cur + width]) {
                            visited[cur + width] = true; queue[qTail++] = cur + width
                        }
                    }

                    val bw = maxX - minX + 1
                    val bh = maxY - minY + 1
                    if (bw in minBoxW..maxBoxW && bh in 2..maxBoxH && bw >= (bh * 0.72f).roundToInt() && area >= 6) {
                        boxes.add(
                            WordBox(
                                cx = (minX + maxX) * 0.5f,
                                baseY = minY + bh * 0.80f,
                                w = bw,
                                h = bh
                            )
                        )
                    }
                }
            }

            if (boxes.size < 4) return emptyList()
            boxes.sortBy { it.cx }

            // Compute median word height for adaptive baseline chaining tolerance
            val heights = IntArray(boxes.size) { boxes[it].h }
            heights.sort()
            val medianH = heights[heights.size / 2].toFloat().coerceAtLeast(3f)
            val dyTol = max(3.5f, medianH * 0.65f)
            val maxGapX = width * 0.30f

            val used = BooleanArray(boxes.size)
            val marginX = max(2, (width * 0.02f).roundToInt())
            val availW = max(16, width - marginX * 2)
            val colW = availW.toFloat() / nCols
            val minWordSpan = width * 0.38f
            val minValidCols = max(4, (nCols * 0.34f).roundToInt())
            val curves = ArrayList<TracedCurve>(12)

            for (seedIdx in boxes.indices) {
                if (used[seedIdx]) continue
                val seed = boxes[seedIdx]
                if (seed.cx > width * 0.62f) continue

                val chain = ArrayList<WordBox>(16)
                chain.add(seed)
                used[seedIdx] = true
                var curX = seed.cx
                var curY = seed.baseY

                while (true) {
                    var bestIdx = -1
                    var bestScore = Float.POSITIVE_INFINITY
                    for (j in seedIdx + 1 until boxes.size) {
                        if (used[j]) continue
                        val cand = boxes[j]
                        val dx = cand.cx - curX
                        if (dx <= 2f) continue
                        if (dx > maxGapX) break
                        val dy = abs(cand.baseY - curY)
                        if (dy <= dyTol && abs(cand.h - medianH) <= medianH * 0.85f) {
                            val score = dy + dx * 0.03f
                            if (score < bestScore) {
                                bestScore = score
                                bestIdx = j
                            }
                        }
                    }
                    if (bestIdx == -1) break
                    val nextBox = boxes[bestIdx]
                    used[bestIdx] = true
                    chain.add(nextBox)
                    curX = nextBox.cx
                    curY = nextBox.baseY
                }

                if (chain.size < 4 || (chain.last().cx - chain.first().cx) < minWordSpan) continue

                val sumY = FloatArray(nCols)
                val cnt = IntArray(nCols)
                for (wb in chain) {
                    val col = ((wb.cx - marginX) / colW).toInt().coerceIn(0, nCols - 1)
                    sumY[col] += wb.baseY
                    cnt[col]++
                }
                val valid = BooleanArray(nCols) { c -> cnt[c] > 0 }
                val validCols = valid.count { it }
                if (validCols < minValidCols) continue

                val ys = FloatArray(nCols)
                val vals = ArrayList<Float>(validCols)
                for (c in 0 until nCols) {
                    if (valid[c]) {
                        ys[c] = sumY[c] / cnt[c]
                        vals.add(ys[c])
                    }
                }
                vals.sort()
                val targetY = vals[vals.size / 2]

                val offsets = FloatArray(nCols)
                var exceeded = false
                for (c in 0 until nCols) {
                    if (valid[c]) {
                        val dy = (ys[c] - targetY) / height
                        if (abs(dy) > maxShiftFrac) {
                            exceeded = true
                            break
                        }
                        offsets[c] = dy
                    }
                }
                if (exceeded) continue

                val rawValid = valid.copyOf()
                fillAndSmoothCurve(offsets, valid)
                curves.add(
                    TracedCurve(
                        meanCoord = (targetY / height).coerceIn(0.01f, 0.99f),
                        offsets = offsets,
                        rawValid = rawValid,
                        valid = valid,
                        strength = 26f + chain.size * 2f
                    )
                )
            }

            if (curves.isEmpty()) return emptyList()
            curves.sortBy { it.meanCoord }
            return filterCoherentCurves(curves)
        }

        private fun fillAndSmoothCurve(offsets: FloatArray, valid: BooleanArray) {
            val n = offsets.size
            // Linearly bridge any interior missing sample; hold nearest valid sample at ends
            var firstValid = -1
            var lastValid = -1
            for (i in 0 until n) {
                if (valid[i]) {
                    if (firstValid == -1) firstValid = i
                    lastValid = i
                }
            }
            if (firstValid == -1) return
            for (i in 0 until firstValid) {
                offsets[i] = offsets[firstValid]
                valid[i] = true
            }
            for (i in lastValid + 1 until n) {
                offsets[i] = offsets[lastValid]
                valid[i] = true
            }
            var prev = firstValid
            for (i in firstValid + 1..lastValid) {
                if (valid[i]) {
                    if (i - prev > 1) {
                        val a = offsets[prev]
                        val b = offsets[i]
                        val span = (i - prev).toFloat()
                        for (k in prev + 1 until i) {
                            offsets[k] = a + (b - a) * ((k - prev) / span)
                            valid[k] = true
                        }
                    }
                    prev = i
                }
            }
            // Gentle 2-pass smoothing removes tiny sub-pixel stair-steps while preserving real waves
            repeat(2) {
                val copy = offsets.copyOf()
                for (i in 1 until n - 1) {
                    offsets[i] = copy[i - 1] * 0.22f + copy[i] * 0.56f + copy[i + 1] * 0.22f
                }
            }
        }

        private fun filterCoherentCurves(curves: List<TracedCurve>): List<TracedCurve> {
            if (curves.size < 3) return curves
            val n = curves[0].offsets.size
            // Compute element-wise median wave profile to drop stray curves jumping onto diagonal handwriting/logos
            val median = FloatArray(n)
            val buf = FloatArray(curves.size)
            for (i in 0 until n) {
                for (k in curves.indices) buf[k] = curves[k].offsets[i]
                buf.sort()
                median[i] = buf[curves.size / 2]
            }
            return curves.filter { c ->
                var sumDiff = 0f
                for (i in 0 until n) sumDiff += abs(c.offsets[i] - median[i])
                val avgDiff = sumDiff / n
                // Allow real gradual variation from top->bottom of page (e.g. top waves more than bottom)
                avgDiff <= 0.024f
            }
        }

        /**
         * Aspect-isotropic 2D ARAP (As-Rigid-As-Possible) + Line-Straightness + Elastic Mesh Energy Solver.
         * Solves alternating Local (closed-form 2D rigid rotation R_k) and Global (weighted Gauss-Seidel) steps
         * on a 21x25 UV lattice so wavy horizontal & bowed vertical cues flatten smoothly while preserving
         * local character proportions and strict monotonicity across blank/text interiors.
         */
        private fun solveArapMesh2D(
            gridW: Int,
            gridH: Int,
            aspect: Float,
            hCurves: List<TracedCurve>,
            vCurves: List<TracedCurve>,
            elasticDx: FloatArray?,
            elasticDy: FloatArray?,
            elasticGridW: Int,
            elasticGridH: Int,
            maxShiftDx: Float,
            maxShiftDy: Float
        ): Pair<FloatArray, FloatArray> {
            val n = gridW * gridH
            val safeAspect = aspect.coerceIn(0.35f, 3.0f)
            val restX = FloatArray(n)
            val restY = FloatArray(n)
            for (gy in 0 until gridH) {
                val v = gy.toFloat() / max(1, gridH - 1)
                val row = gy * gridW
                for (gx in 0 until gridW) {
                    val u = gx.toFloat() / max(1, gridW - 1)
                    restX[row + gx] = u * safeAspect
                    restY[row + gx] = v
                }
            }

            val dataX = FloatArray(n)
            val wX = FloatArray(n)
            val dataY = FloatArray(n)
            val wY = FloatArray(n)

            // 1. Horizontal line-straightness / border flattening constraints
            if (hCurves.isNotEmpty()) {
                for (c in hCurves) {
                    val gyF = c.meanCoord * (gridH - 1)
                    val j0 = gyF.toInt().coerceIn(0, gridH - 2)
                    val j1 = j0 + 1
                    val ty = (gyF - j0).coerceIn(0f, 1f)
                    val w0 = 1f - ty
                    val w1 = ty
                    for (gx in 0 until gridW) {
                        val obsW = if (c.rawValid[gx]) 4.2f else 0.70f
                        val dy = c.offsets[gx].coerceIn(-maxShiftDy, maxShiftDy)
                        val k0 = j0 * gridW + gx
                        val k1 = j1 * gridW + gx
                        dataY[k0] += (obsW * w0) * (restY[k0] + dy)
                        wY[k0] += obsW * w0
                        dataY[k1] += (obsW * w1) * (restY[k1] + dy)
                        wY[k1] += obsW * w1
                    }
                }
                // Gently carry outermost traced border curve to top (v=0) and bottom (v=1) margins
                val first = hCurves.first()
                val firstRow = (first.meanCoord * (gridH - 1)).toInt().coerceIn(0, gridH - 1)
                for (gy in 0 until firstRow) {
                    val falloff = (1f - (firstRow - gy) / max(1f, firstRow.toFloat()) * 0.25f)
                    val row = gy * gridW
                    for (gx in 0 until gridW) {
                        val extW = (if (first.rawValid[gx]) 1.15f else 0.30f) * falloff
                        val dy = first.offsets[gx].coerceIn(-maxShiftDy, maxShiftDy)
                        dataY[row + gx] += extW * (restY[row + gx] + dy)
                        wY[row + gx] += extW
                    }
                }
                val last = hCurves.last()
                val lastRow = (last.meanCoord * (gridH - 1)).roundToInt().coerceIn(0, gridH - 1)
                for (gy in lastRow + 1 until gridH) {
                    val falloff = (1f - (gy - lastRow) / max(1f, (gridH - 1 - lastRow).toFloat()) * 0.25f)
                    val row = gy * gridW
                    for (gx in 0 until gridW) {
                        val extW = (if (last.rawValid[gx]) 1.15f else 0.30f) * falloff
                        val dy = last.offsets[gx].coerceIn(-maxShiftDy, maxShiftDy)
                        dataY[row + gx] += extW * (restY[row + gx] + dy)
                        wY[row + gx] += extW
                    }
                }
            } else if (elasticDy != null && elasticGridW >= 2 && elasticGridH >= 2) {
                for (gy in 0 until gridH) {
                    val v = gy.toFloat() / max(1, gridH - 1)
                    val row = gy * gridW
                    for (gx in 0 until gridW) {
                        val u = gx.toFloat() / max(1, gridW - 1)
                        val dy = sampleGrid(elasticDy, elasticGridW, elasticGridH, u, v).coerceIn(-maxShiftDy, maxShiftDy)
                        val wE = 1.6f
                        dataY[row + gx] += wE * (restY[row + gx] + dy)
                        wY[row + gx] += wE
                    }
                }
            }

            // 2. Vertical border / column straightness constraints
            if (vCurves.isNotEmpty()) {
                for (c in vCurves) {
                    val gxF = c.meanCoord * (gridW - 1)
                    val i0 = gxF.toInt().coerceIn(0, gridW - 2)
                    val i1 = i0 + 1
                    val tx = (gxF - i0).coerceIn(0f, 1f)
                    val w0 = 1f - tx
                    val w1 = tx
                    for (gy in 0 until gridH) {
                        val obsW = if (c.rawValid[gy]) 4.2f else 0.70f
                        val dxScaled = c.offsets[gy].coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                        val row = gy * gridW
                        val k0 = row + i0
                        val k1 = row + i1
                        dataX[k0] += (obsW * w0) * (restX[k0] + dxScaled)
                        wX[k0] += obsW * w0
                        dataX[k1] += (obsW * w1) * (restX[k1] + dxScaled)
                        wX[k1] += obsW * w1
                    }
                }
                val first = vCurves.first()
                val firstCol = (first.meanCoord * (gridW - 1)).toInt().coerceIn(0, gridW - 1)
                for (gx in 0 until firstCol) {
                    val falloff = (1f - (firstCol - gx) / max(1f, firstCol.toFloat()) * 0.25f)
                    for (gy in 0 until gridH) {
                        val extW = (if (first.rawValid[gy]) 1.15f else 0.30f) * falloff
                        val dxScaled = first.offsets[gy].coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                        val idx = gy * gridW + gx
                        dataX[idx] += extW * (restX[idx] + dxScaled)
                        wX[idx] += extW
                    }
                }
                val last = vCurves.last()
                val lastCol = (last.meanCoord * (gridW - 1)).roundToInt().coerceIn(0, gridW - 1)
                for (gx in lastCol + 1 until gridW) {
                    val falloff = (1f - (gx - lastCol) / max(1f, (gridW - 1 - lastCol).toFloat()) * 0.25f)
                    for (gy in 0 until gridH) {
                        val extW = (if (last.rawValid[gy]) 1.15f else 0.30f) * falloff
                        val dxScaled = last.offsets[gy].coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                        val idx = gy * gridW + gx
                        dataX[idx] += extW * (restX[idx] + dxScaled)
                        wX[idx] += extW
                    }
                }
            } else if (elasticDx != null && elasticGridW >= 2 && elasticGridH >= 2) {
                for (gy in 0 until gridH) {
                    val v = gy.toFloat() / max(1, gridH - 1)
                    val row = gy * gridW
                    for (gx in 0 until gridW) {
                        val u = gx.toFloat() / max(1, gridW - 1)
                        val dxScaled = sampleGrid(elasticDx, elasticGridW, elasticGridH, u, v).coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                        val wE = 1.4f
                        dataX[row + gx] += wE * (restX[row + gx] + dxScaled)
                        wX[row + gx] += wE
                    }
                }
            }

            // Warm-start state via smooth curve interpolation so wide blank interiors start near true surface
            val curX = FloatArray(n) { i -> restX[i] }
            val curY = FloatArray(n) { i -> restY[i] }
            if (hCurves.isNotEmpty()) {
                for (gy in 0 until gridH) {
                    val v = gy.toFloat() / max(1, gridH - 1)
                    val row = gy * gridW
                    when {
                        v <= hCurves.first().meanCoord -> {
                            val c0 = hCurves.first()
                            for (gx in 0 until gridW) curY[row + gx] = restY[row + gx] + c0.offsets[gx].coerceIn(-maxShiftDy, maxShiftDy)
                        }
                        v >= hCurves.last().meanCoord -> {
                            val cLast = hCurves.last()
                            for (gx in 0 until gridW) curY[row + gx] = restY[row + gx] + cLast.offsets[gx].coerceIn(-maxShiftDy, maxShiftDy)
                        }
                        else -> {
                            var lo = 0
                            for (k in 0 until hCurves.lastIndex) {
                                if (v >= hCurves[k].meanCoord && v <= hCurves[k + 1].meanCoord) {
                                    lo = k
                                    break
                                }
                            }
                            val a = hCurves[lo]
                            val b = hCurves[lo + 1]
                            val t = ((v - a.meanCoord) / max(1e-4f, b.meanCoord - a.meanCoord)).coerceIn(0f, 1f)
                            val s = t * t * (3f - 2f * t)
                            for (gx in 0 until gridW) {
                                val dy = (a.offsets[gx] + (b.offsets[gx] - a.offsets[gx]) * s).coerceIn(-maxShiftDy, maxShiftDy)
                                curY[row + gx] = restY[row + gx] + dy
                            }
                        }
                    }
                }
            } else {
                for (i in 0 until n) if (wY[i] > 0.05f) curY[i] = dataY[i] / wY[i]
            }

            if (vCurves.isNotEmpty()) {
                for (gx in 0 until gridW) {
                    val u = gx.toFloat() / max(1, gridW - 1)
                    when {
                        u <= vCurves.first().meanCoord -> {
                            val c0 = vCurves.first()
                            for (gy in 0 until gridH) {
                                val idx = gy * gridW + gx
                                curX[idx] = restX[idx] + c0.offsets[gy].coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                            }
                        }
                        u >= vCurves.last().meanCoord -> {
                            val cLast = vCurves.last()
                            for (gy in 0 until gridH) {
                                val idx = gy * gridW + gx
                                curX[idx] = restX[idx] + cLast.offsets[gy].coerceIn(-maxShiftDx, maxShiftDx) * safeAspect
                            }
                        }
                        else -> {
                            var lo = 0
                            for (k in 0 until vCurves.lastIndex) {
                                if (u >= vCurves[k].meanCoord && u <= vCurves[k + 1].meanCoord) {
                                    lo = k
                                    break
                                }
                            }
                            val a = vCurves[lo]
                            val b = vCurves[lo + 1]
                            val t = ((u - a.meanCoord) / max(1e-4f, b.meanCoord - a.meanCoord)).coerceIn(0f, 1f)
                            val s = t * t * (3f - 2f * t)
                            for (gy in 0 until gridH) {
                                val idx = gy * gridW + gx
                                val dx = (a.offsets[gy] + (b.offsets[gy] - a.offsets[gy]) * s).coerceIn(-maxShiftDx, maxShiftDx)
                                curX[idx] = restX[idx] + dx * safeAspect
                            }
                        }
                    }
                }
            } else {
                for (i in 0 until n) if (wX[i] > 0.05f) curX[i] = dataX[i] / wX[i]
            }

            val initX = curX.copyOf()
            val initY = curY.copyOf()
            val cosR = FloatArray(n) { 1f }
            val sinR = FloatArray(n)

            val du = safeAspect / max(1, gridW - 1)
            val dv = 1f / max(1, gridH - 1)
            val regId = 0.08f * (du * du + dv * dv)
            val wArap = 1.45f
            val wAnchor = 0.002f
            val maxDxScaled = maxShiftDx * safeAspect

            // 3. Alternating Local-Global 2D ARAP Solver (20 outer iterations)
            repeat(20) {
                // Local Step: Closed-form 2D Polar Decomposition for per-vertex rigid rotation R_k
                for (gy in 0 until gridH) {
                    val row = gy * gridW
                    for (gx in 0 until gridW) {
                        val k = row + gx
                        var a = regId
                        var b = 0f
                        val xk = curX[k]
                        val yk = curY[k]
                        val rxk = restX[k]
                        val ryk = restY[k]
                        if (gx > 0) {
                            val nb = k - 1
                            val ex = restX[nb] - rxk; val ey = restY[nb] - ryk
                            val dxp = curX[nb] - xk; val dyp = curY[nb] - yk
                            a += dxp * ex + dyp * ey
                            b += dyp * ex - dxp * ey
                        }
                        if (gx + 1 < gridW) {
                            val nb = k + 1
                            val ex = restX[nb] - rxk; val ey = restY[nb] - ryk
                            val dxp = curX[nb] - xk; val dyp = curY[nb] - yk
                            a += dxp * ex + dyp * ey
                            b += dyp * ex - dxp * ey
                        }
                        if (gy > 0) {
                            val nb = k - gridW
                            val ex = restX[nb] - rxk; val ey = restY[nb] - ryk
                            val dxp = curX[nb] - xk; val dyp = curY[nb] - yk
                            a += dxp * ex + dyp * ey
                            b += dyp * ex - dxp * ey
                        }
                        if (gy + 1 < gridH) {
                            val nb = k + gridW
                            val ex = restX[nb] - rxk; val ey = restY[nb] - ryk
                            val dxp = curX[nb] - xk; val dyp = curY[nb] - yk
                            a += dxp * ex + dyp * ey
                            b += dyp * ex - dxp * ey
                        }
                        val len = sqrt(a * a + b * b)
                        if (len > 1e-6f) {
                            var cR = a / len
                            var sR = b / len
                            // Limit local rigid rotation within ±14° so noisy patches never twist
                            if (cR < 0.970f) {
                                sR = sR.coerceIn(-0.242f, 0.242f)
                                cR = sqrt(max(0f, 1f - sR * sR))
                            }
                            cosR[k] = cR
                            sinR[k] = sR
                        } else {
                            cosR[k] = 1f
                            sinR[k] = 0f
                        }
                    }
                }

                // Global Step: Two Gauss-Seidel passes coupling ARAP edge targets with data & sheet-surface constraints
                repeat(2) {
                    for (gy in 0 until gridH) {
                        val row = gy * gridW
                        for (gx in 0 until gridW) {
                            val k = row + gx
                            val rxk = restX[k]
                            val ryk = restY[k]
                            val ck = cosR[k]
                            val sk = sinR[k]
                            val wPriorX = if (wX[k] < 0.5f) 0.35f else 0f
                            val wPriorY = if (wY[k] < 0.5f) 0.35f else 0f

                            var rhsX = dataX[k] + wPriorX * initX[k] + wAnchor * rxk
                            var rhsY = dataY[k] + wPriorY * initY[k] + wAnchor * ryk
                            var denX = wX[k] + wPriorX + wAnchor
                            var denY = wY[k] + wPriorY + wAnchor

                            if (gx > 0) {
                                val nb = k - 1
                                val mc = 0.5f * (ck + cosR[nb])
                                val ms = 0.5f * (sk + sinR[nb])
                                val rx = rxk - restX[nb]; val ry = ryk - restY[nb]
                                rhsX += wArap * (curX[nb] + (mc * rx - ms * ry))
                                rhsY += wArap * (curY[nb] + (ms * rx + mc * ry))
                                denX += wArap; denY += wArap
                            }
                            if (gx + 1 < gridW) {
                                val nb = k + 1
                                val mc = 0.5f * (ck + cosR[nb])
                                val ms = 0.5f * (sk + sinR[nb])
                                val rx = rxk - restX[nb]; val ry = ryk - restY[nb]
                                rhsX += wArap * (curX[nb] + (mc * rx - ms * ry))
                                rhsY += wArap * (curY[nb] + (ms * rx + mc * ry))
                                denX += wArap; denY += wArap
                            }
                            if (gy > 0) {
                                val nb = k - gridW
                                val mc = 0.5f * (ck + cosR[nb])
                                val ms = 0.5f * (sk + sinR[nb])
                                val rx = rxk - restX[nb]; val ry = ryk - restY[nb]
                                rhsX += wArap * (curX[nb] + (mc * rx - ms * ry))
                                rhsY += wArap * (curY[nb] + (ms * rx + mc * ry))
                                denX += wArap; denY += wArap
                            }
                            if (gy + 1 < gridH) {
                                val nb = k + gridW
                                val mc = 0.5f * (ck + cosR[nb])
                                val ms = 0.5f * (sk + sinR[nb])
                                val rx = rxk - restX[nb]; val ry = ryk - restY[nb]
                                rhsX += wArap * (curX[nb] + (mc * rx - ms * ry))
                                rhsY += wArap * (curY[nb] + (ms * rx + mc * ry))
                                denX += wArap; denY += wArap
                            }

                            val nx = (rhsX / max(1e-5f, denX)).coerceIn(rxk - maxDxScaled * 1.15f, rxk + maxDxScaled * 1.15f)
                            val ny = (rhsY / max(1e-5f, denY)).coerceIn(ryk - maxShiftDy * 1.15f, ryk + maxShiftDy * 1.15f)
                            curX[k] = nx
                            curY[k] = ny
                        }
                    }
                }
            }

            val outDx = FloatArray(n)
            val outDy = FloatArray(n)
            for (i in 0 until n) {
                outDx[i] = ((curX[i] - restX[i]) / safeAspect).coerceIn(-maxShiftDx, maxShiftDx)
                outDy[i] = (curY[i] - restY[i]).coerceIn(-maxShiftDy, maxShiftDy)
            }
            enforceMonotonicField(outDx, outDy, gridW, gridH)
            return outDx to outDy
        }

        private data class ShiftMatch(val shiftPx: Float, val weight: Float, val confident: Boolean)

        private fun findBestShift(a: FloatArray, b: FloatArray, maxShift: Int, gainThreshold: Float): ShiftMatch {
            val n = min(a.size, b.size)
            if (n < 16) return ShiftMatch(0f, 0f, false)

            fun corr(shift: Int): Float {
                var dot = 0f
                var count = 0
                val iStart = max(0, -shift)
                val iEnd = min(n, n - shift)
                for (i in iStart until iEnd) {
                    dot += a[i] * b[i + shift]
                    count++
                }
                return if (count > 0) dot / count else 0f
            }

            val zeroScore = corr(0)
            var bestScore = zeroScore
            var bestShift = 0
            for (s in -maxShift..maxShift) {
                if (s == 0) continue
                val reg = 1f - 0.008f * (s * s) / max(1, maxShift * maxShift)
                val sc = corr(s) * reg
                if (sc > bestScore) {
                    bestScore = sc
                    bestShift = s
                }
            }

            if (bestShift == 0 || zeroScore < 0.001f) {
                return ShiftMatch(0f, 0f, false)
            }
            val gain = bestScore / zeroScore
            if (gain < gainThreshold) {
                return ShiftMatch(0f, 0f, false)
            }

            val sCenter = corr(bestShift)
            val sPrev = if (bestShift - 1 >= -maxShift) corr(bestShift - 1) else sCenter
            val sNext = if (bestShift + 1 <= maxShift) corr(bestShift + 1) else sCenter
            val denom = (sPrev - 2f * sCenter + sNext)
            val sub = if (abs(denom) > 1e-5f) {
                (0.5f * (sPrev - sNext) / denom).coerceIn(-0.45f, 0.45f)
            } else 0f
            val weight = ((gain - 1f) * 3.5f).coerceIn(0.25f, 1.0f)
            return ShiftMatch(bestShift + sub, weight, true)
        }

        private fun solveElasticLattice(
            obsWeighted: FloatArray,
            weights: FloatArray,
            w: Int,
            h: Int,
            clampMax: Float
        ): FloatArray {
            val out = FloatArray(w * h)
            val next = FloatArray(w * h)
            for (i in out.indices) {
                if (weights[i] > 0f) out[i] = (obsWeighted[i] / weights[i]).coerceIn(-clampMax, clampMax)
            }
            val stiffness = 0.65f
            repeat(12) {
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        var sumN = 0f
                        var cnt = 0
                        if (x > 0) { sumN += out[row + x - 1]; cnt++ }
                        if (x + 1 < w) { sumN += out[row + x + 1]; cnt++ }
                        if (y > 0) { sumN += out[(y - 1) * w + x]; cnt++ }
                        if (y + 1 < h) { sumN += out[(y + 1) * w + x]; cnt++ }
                        val neighborAvg = if (cnt > 0) sumN / cnt else 0f
                        val idx = row + x
                        val wk = weights[idx]
                        val blended = if (wk > 0f) {
                            (obsWeighted[idx] + stiffness * neighborAvg) / (wk + stiffness)
                        } else {
                            neighborAvg * 0.94f
                        }
                        next[idx] = blended.coerceIn(-clampMax, clampMax)
                    }
                }
                System.arraycopy(next, 0, out, 0, out.size)
            }
            return out
        }
    }
}
