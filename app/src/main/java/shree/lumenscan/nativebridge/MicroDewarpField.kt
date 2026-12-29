package shree.lumenscan.nativebridge

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Confidence-gated 2D Elastic Micro-Dewarp Grid (Tier 0 Flat Gate + Tier 1 5–10% Rectifier).
 *
 * Uses cross-correlation of local horizontal ink/ruling profiles across columns (for dy)
 * and vertical ruling/gutter profiles across rows (for dx), then regularizes onto a smooth
 * elastic lattice via damped Laplacian iterations with strict clamping.
 *
 * - Flat pages (< ~0.45% local wave) immediately return [inactive] -> ZERO unwanted skew.
 * - Gentle 5–10% fan flutter, curl, or slight table bow smoothly flattens without tearing text.
 */
class MicroDewarpField private constructor(
    val active: Boolean,
    val gridW: Int,
    val gridH: Int,
    val dx: FloatArray,
    val dy: FloatArray,
    val maxDisplacementPct: Float,
    val confidentCells: Int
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
         * Estimates a confidence-gated 2D elastic micro-dewarp field from a preview ARGB frame
         * (already homography-rectified and globally deskewed).
         *
         * @param maxShiftFrac maximum clamped normalized displacement (e.g. 0.055f for Smart 5–10%)
         * @param gainThreshold minimum correlation energy ratio over zero-shift required per patch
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

            // Step 1: Extract luminance and adaptive dark-ink map via fast integral image
            val lum = FloatArray(width * height)
            for (i in 0 until width * height) {
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
            }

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

            val rad = max(4, min(width, height) / 28)
            val ink = FloatArray(width * height)
            for (y in 0 until height) {
                val y0 = max(0, y - rad)
                val y1 = min(height - 1, y + rad)
                val rowOff = y * width
                for (x in 0 until width) {
                    val x0 = max(0, x - rad)
                    val x1 = min(width - 1, x + rad)
                    val area = ((x1 - x0 + 1) * (y1 - y0 + 1)).toDouble()
                    val sum = integ[(y1 + 1) * integW + (x1 + 1)] -
                        integ[y0 * integW + (x1 + 1)] -
                        integ[(y1 + 1) * integW + x0] +
                        integ[y0 * integW + x0]
                    val mean = (sum / area).toFloat()
                    val diff = mean - lum[rowOff + x]
                    // Clamp strong ink strokes/table lines cleanly in [0..1]
                    ink[rowOff + x] = if (diff > 10f) ((diff - 10f) / 48f).coerceAtMost(1f) else 0f
                }
            }

            // Step 2: Estimate local vertical bow/wave dy(col, band) via adjacent column cross-correlation
            val gridW = 11
            val gridH = 15
            val obsDy = FloatArray(gridW * gridH)
            val confDy = FloatArray(gridW * gridH)
            val obsDx = FloatArray(gridW * gridH)
            val confDx = FloatArray(gridW * gridH)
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

                    // Build vertical ink profiles for each horizontal column slice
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

                    // Reference shift chain anchored symmetrically around the middle column
                    val midC = nCols / 2
                    val relShiftPx = FloatArray(nCols)
                    val pairConf = FloatArray(nCols)
                    var validBandPairs = 0

                    // Sweep right from center
                    for (c in midC until nCols - 1) {
                        if (energy[c] < 0.8f || energy[c + 1] < 0.8f) continue
                        val match = findBestShift(profiles[c], profiles[c + 1], maxStepPx, gainThreshold)
                        if (match.confident) {
                            relShiftPx[c + 1] = relShiftPx[c] + match.shiftPx
                            pairConf[c + 1] = match.weight
                            validBandPairs++
                        } else {
                            relShiftPx[c + 1] = relShiftPx[c]
                        }
                    }
                    // Sweep left from center
                    for (c in midC downTo 1) {
                        if (energy[c] < 0.8f || energy[c - 1] < 0.8f) continue
                        val match = findBestShift(profiles[c], profiles[c - 1], maxStepPx, gainThreshold)
                        if (match.confident) {
                            relShiftPx[c - 1] = relShiftPx[c] + match.shiftPx
                            pairConf[c - 1] = match.weight
                            validBandPairs++
                        } else {
                            relShiftPx[c - 1] = relShiftPx[c]
                        }
                    }

                    // Ignore isolated noisy bands with < 2 confident pairs (prevents fan-flutter false skew)
                    if (validBandPairs < 2) continue

                    // Re-center band mean shift so global vertical position never drifts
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
                        confidentDyCount++
                    }
                }
            }

            // Step 3: Estimate local horizontal bend dx(band, col) on vertical rulings / column gutters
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
            // Tier 0 Flat Gate: require enough consistent observations across the page
            if (totalConfident < 6) return INACTIVE

            val dyGrid = solveElasticLattice(obsDy, confDy, gridW, gridH, maxShiftFrac)
            val dxGrid = solveElasticLattice(obsDx, confDx, gridW, gridH, maxShiftFrac * 0.85f)

            var maxDisp = 0f
            for (i in dyGrid.indices) {
                maxDisp = max(maxDisp, max(abs(dyGrid[i]), abs(dxGrid[i])))
            }

            // Tier 0 Flat Gate: skip tiny noise (< 0.45%) so genuinely flat scans stay untouched
            if (maxDisp < 0.0045f) return INACTIVE

            return MicroDewarpField(
                active = true,
                gridW = gridW,
                gridH = gridH,
                dx = dxGrid,
                dy = dyGrid,
                maxDisplacementPct = maxDisp * 100f,
                confidentCells = totalConfident
            )
        }

        private data class ShiftMatch(val shiftPx: Float, val weight: Float, val confident: Boolean)

        /**
         * Finds shift `s` such that `b[i + s]` best aligns with `a[i]`.
         * Applies a gentle zero-shift regularization penalty so flat regions never jump onto noise.
         */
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
                // Slight quadratic preference for small shifts avoids jumping across table rows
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

            // Sub-pixel parabolic refinement around best integer shift using unregularized correlation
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

        /**
         * Regularizes sparse confidence-weighted observations onto a smooth elastic grid
         * via damped Jacobi Laplacian relaxation (high stiffness = no torn/stretched text!).
         */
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
                            neighborAvg * 0.94f // gently decay toward 0 in far unobserved corners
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
