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

            // Step 1: Extract luminance & estimate true image noise sigma (zero hardcoded thresholds)
            val total = width * height
            val lum = FloatArray(total)
            for (i in 0 until total) {
                val c = pixels[i]
                lum[i] = 0.299f * ((c shr 16) and 0xFF) +
                    0.587f * ((c shr 8) and 0xFF) +
                    0.114f * (c and 0xFF)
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
                    // Scale physical Z slope gently so arc-length unrolling stays natural & avoids over-stretch
                    val gain = (2.6f * (relief / max(0.015f, relief))).coerceIn(1.2f, 3.8f)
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

            val totalConfident = confidentDyCount + confidentDxCount
            val hasElastic = totalConfident >= 6
            val dyGrid = if (hasElastic) solveElasticLattice(obsDy, confDy, gridW, gridH, maxShiftFrac) else FloatArray(gridW * gridH)
            val dxGrid = if (hasElastic) solveElasticLattice(obsDx, confDx, gridW, gridH, maxShiftFrac * 0.85f) else FloatArray(gridW * gridH)

            var maxDisp = 0f
            for (i in dyGrid.indices) {
                maxDisp = max(maxDisp, max(abs(dyGrid[i]), abs(dxGrid[i])))
            }
            val elasticActive = hasElastic && maxDisp >= 0.0045f

            if (!elasticActive && !hasDiffSkew && !hasIsometric) {
                return INACTIVE
            }

            return MicroDewarpField(
                active = true,
                gridW = gridW,
                gridH = gridH,
                dx = if (elasticActive) dxGrid else FloatArray(gridW * gridH),
                dy = if (elasticActive) dyGrid else FloatArray(gridW * gridH),
                maxDisplacementPct = maxDisp * 100f,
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
