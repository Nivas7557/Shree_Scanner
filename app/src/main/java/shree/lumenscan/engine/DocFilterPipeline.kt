package shree.lumenscan.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Rebuilt zero-glitter, formatting-preserving flatbed document filter pipeline.
 *
 * Key improvements over the legacy pipeline:
 * 1. Luminance-anchored illumination leveling: removes uneven shadows & flashlight falloff
 *    while preserving tinted headers (mint green, cream, yellow forms), colored borders,
 *    red/orange artwork, faint pink watermarks, and blue pen signatures.
 * 2. Gentle global white-balance cast removal (capped at 32%) instead of destructive per-channel
 *    local RGB division that bleached colored banners into neon blotches.
 * 3. Noise-adaptive 3x3 edge-preserving bilateral denoise on flat areas BEFORE tonal curve.
 * 4. NO pixel-level LCE speckling & NO double sharpening! Single-pass noise-cored unsharp mask
 *    with positive-overshoot cap eliminates shimmering "glitter" on dot-matrix receipts & paper grain.
 */
internal object DocFilterPipeline {

    class IlluminationField(
        val gw: Int,
        val gh: Int,
        val luma: FloatArray,
        val castR: Float,
        val castG: Float,
        val castB: Float
    )

    fun apply(
        pixels: IntArray,
        width: Int,
        height: Int,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float
    ) {
        if (width < 8 || height < 8 || pixels.size < width * height) return

        val brightShift = (brightness * 1.30f).coerceIn(-60f, 60f)
        val contrastMul = (1f + contrast / 95f).coerceIn(0.45f, 1.90f)
        val normSharp = (sharpness / 100f).coerceIn(0f, 1f)

        // ORIGINAL: keep 100% pure rectified image (only honor explicit user brightness/contrast/sharpness)
        if (filterCode == 0) {
            if (abs(brightShift) > 0.5f || abs(contrastMul - 1f) > 0.01f) {
                applyBasicTone(pixels, width, height, brightShift, contrastMul)
            }
            if (normSharp > 0.08f) {
                val sigma = estimateNoiseSigma(pixels, width, height)
                applyGentleUnsharpMask(
                    pixels, width, height,
                    amount = normSharp * 0.25f,
                    coring = max(3.5f, sigma * 1.4f),
                    maxBrightHalo = 6f,
                    maxDarkBoost = 16f
                )
            }
            return
        }

        // Step 1: Measure empirical sensor noise floor
        val noiseSigma = estimateNoiseSigma(pixels, width, height)

        // Step 2: Light edge-preserving denoise on flat paper areas (removes grain before leveling)
        if (noiseSigma >= 2.0f && filterCode != 2 && filterCode != 4) {
            denoiseFlatPaperOnly(pixels, width, height, noiseSigma)
        }

        // Step 3: Smooth luminance-anchored illumination surface + gentle global cast ratio
        val illum = estimateIlluminationField(pixels, width, height)

        when (filterCode) {
            5 -> {
                // PRINTER PRO (Rebuilt): clean white paper + rich ink + preserved headers/watermarks + zero glitter
                applyIlluminationLeveledColor(
                    pixels = pixels,
                    width = width,
                    height = height,
                    illum = illum,
                    wbStrength = 0.34f,
                    paperLift = 0.87f,
                    inkBlackPoint = 0.07f,
                    curveStrength = 0.42f,
                    saturationBoost = 1.06f,
                    monochrome = false,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                applyGentleUnsharpMask(
                    pixels = pixels, w = width, h = height,
                    amount = 0.14f + normSharp * 0.22f,
                    coring = max(4.2f, noiseSigma * 1.55f),
                    maxBrightHalo = 7f,
                    maxDarkBoost = 18f
                )
            }
            1 -> {
                // MAGIC COLOR: even lighting, crisp white background, rich natural banners & stamps
                applyIlluminationLeveledColor(
                    pixels = pixels,
                    width = width,
                    height = height,
                    illum = illum,
                    wbStrength = 0.38f,
                    paperLift = 0.88f,
                    inkBlackPoint = 0.05f,
                    curveStrength = 0.36f,
                    saturationBoost = 1.15f,
                    monochrome = false,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                applyGentleUnsharpMask(
                    pixels = pixels, w = width, h = height,
                    amount = 0.12f + normSharp * 0.20f,
                    coring = max(4.2f, noiseSigma * 1.55f),
                    maxBrightHalo = 7f,
                    maxDarkBoost = 16f
                )
            }
            3 -> {
                // GRAYSCALE: balanced clean monochrome preserving watermarks & tonal depth
                applyIlluminationLeveledColor(
                    pixels = pixels,
                    width = width,
                    height = height,
                    illum = illum,
                    wbStrength = 0f,
                    paperLift = 0.87f,
                    inkBlackPoint = 0.08f,
                    curveStrength = 0.40f,
                    saturationBoost = 0f,
                    monochrome = true,
                    brightShift = brightShift,
                    contrastMul = contrastMul
                )
                applyGentleUnsharpMask(
                    pixels = pixels, w = width, h = height,
                    amount = 0.12f + normSharp * 0.20f,
                    coring = max(3.8f, noiseSigma * 1.45f),
                    maxBrightHalo = 6f,
                    maxDarkBoost = 16f
                )
            }
            6 -> {
                // OCR NATURAL: uniform shadow-free anti-aliased grayscale preserving faint dot-matrix strokes
                applyIlluminationLeveledColor(
                    pixels = pixels,
                    width = width,
                    height = height,
                    illum = illum,
                    wbStrength = 0.20f,
                    paperLift = 0.90f,
                    inkBlackPoint = 0.06f,
                    curveStrength = 0.32f,
                    saturationBoost = 0f,
                    monochrome = true,
                    brightShift = 0f,
                    contrastMul = 1.05f
                )
                applyGentleUnsharpMask(
                    pixels = pixels, w = width, h = height,
                    amount = 0.16f,
                    coring = max(3.5f, noiseSigma * 1.35f),
                    maxBrightHalo = 6f,
                    maxDarkBoost = 16f
                )
            }
            2 -> {
                // B&W CRISP: illumination-leveled soft anti-aliased Sauvola monochrome + dust cleanup
                levelLuminanceInPlace(pixels, width, height, illum)
                val k = (0.20f - contrast / 230f).coerceIn(0.08f, 0.34f)
                val bias = (-brightShift * 0.42f).roundToInt()
                applySauvolaMonochrome(pixels, width, height, k = k, ecoMode = false, bias = bias)
                removeIsolatedSpecks(pixels, width, height)
            }
            4 -> {
                // INK SAVER (ECO): lightened crisp readable monochrome on pure white paper
                levelLuminanceInPlace(pixels, width, height, illum)
                val k = (0.18f - contrast / 245f).coerceIn(0.08f, 0.32f)
                val bias = (-brightShift * 0.38f).roundToInt()
                applySauvolaMonochrome(pixels, width, height, k = k, ecoMode = true, bias = bias)
                removeIsolatedSpecks(pixels, width, height)
            }
        }
    }

    /** Immerkaer 3x3 Laplacian MAD noise estimator restricted to flat non-ink patches. */
    fun estimateNoiseSigma(pixels: IntArray, w: Int, h: Int): Float {
        if (w < 24 || h < 24) return 2.0f
        val stepY = max(2, h / 56)
        val stepX = max(2, w / 56)
        val cap = ((h / stepY) + 1) * ((w / stepX) + 1)
        val residuals = FloatArray(max(32, cap))
        var count = 0

        fun lumaAt(idx: Int): Float {
            val c = pixels[idx]
            return 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
        }

        var y = 2
        while (y < h - 2) {
            val rPrev = (y - 1) * w
            val rCur = y * w
            val rNext = (y + 1) * w
            var x = 2
            while (x < w - 2) {
                val c = lumaAt(rCur + x)
                if (c >= 90f) {
                    val l = lumaAt(rCur + x - 1); val r = lumaAt(rCur + x + 1)
                    val u = lumaAt(rPrev + x); val d = lumaAt(rNext + x)
                    if (abs(r - l) <= 18f && abs(d - u) <= 18f) {
                        val ul = lumaAt(rPrev + x - 1); val ur = lumaAt(rPrev + x + 1)
                        val dl = lumaAt(rNext + x - 1); val dr = lumaAt(rNext + x + 1)
                        val lap = abs(4f * c - 2f * (u + d + l + r) + (ul + ur + dl + dr)) / 6f
                        if (count < residuals.size) residuals[count++] = lap
                    }
                }
                x += stepX
            }
            y += stepY
        }
        if (count < 20) return 2.0f
        val slice = residuals.copyOf(count)
        slice.sort()
        return (slice[count / 2] * 1.65f).coerceIn(0.8f, 16f)
    }

    /**
     * Smooth luminance-anchored illumination estimator.
     * Uses the bright neutral paper candidates inside each grid cell to build a smooth shading
     * surface WITHOUT latching onto colored headers, stamps, or logos.
     * Also returns a single gentle global RGB white-balance reference.
     */
    fun estimateIlluminationField(pixels: IntArray, w: Int, h: Int): IlluminationField {
        val gw = 48.coerceIn(16, min(w, 48))
        val gh = ((gw.toFloat() * h) / max(1, w)).roundToInt().coerceIn(16, min(h, 64))
        val size = gw * gh
        val rawL = FloatArray(size)
        val sortedL = FloatArray(size)

        // Accumulate global paper tint from clean low-chroma bright pixels
        var sumR = 0.0; var sumG = 0.0; var sumB = 0.0; var paperCnt = 0

        for (gy in 0 until gh) {
            val y0 = (gy * h) / gh
            val y1 = max(y0 + 1, ((gy + 1) * h) / gh)
            val sy = max(1, (y1 - y0) / 5)
            for (gx in 0 until gw) {
                val x0 = (gx * w) / gw
                val x1 = max(x0 + 1, ((gx + 1) * w) / gw)
                val sx = max(1, (x1 - x0) / 5)

                var s1 = -1e5f; var l1 = 240f; var c1 = 0xFFFFFFFF.toInt()
                var s2 = -1e5f; var l2 = 240f; var c2 = 0xFFFFFFFF.toInt()
                var s3 = -1e5f; var l3 = 240f; var c3 = 0xFFFFFFFF.toInt()

                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = x0
                    while (x < x1) {
                        val c = pixels[row + x]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b
                        val chroma = (max(r, max(g, b)) - min(r, min(g, b))).toFloat()
                        // Prefer bright low-chroma neutral paper over colored banners/logos
                        val score = luma - chroma * 0.55f
                        if (score > s1) {
                            s3 = s2; l3 = l2; c3 = c2
                            s2 = s1; l2 = l1; c2 = c1
                            s1 = score; l1 = luma; c1 = c
                        } else if (score > s2) {
                            s3 = s2; l3 = l2; c3 = c2
                            s2 = score; l2 = luma; c2 = c
                        } else if (score > s3) {
                            s3 = score; l3 = luma; c3 = c
                        }
                        x += sx
                    }
                    y += sy
                }
                val chosenL = if (s3 > -1e4f) l3 else if (s2 > -1e4f) l2 else l1
                val chosenC = if (s3 > -1e4f) c3 else if (s2 > -1e4f) c2 else c1
                val idx = gy * gw + gx
                rawL[idx] = chosenL
                sortedL[idx] = chosenL

                val cr = (chosenC shr 16) and 0xFF
                val cg = (chosenC shr 8) and 0xFF
                val cb = chosenC and 0xFF
                val chr = max(cr, max(cg, cb)) - min(cr, min(cg, cb))
                if (chosenL >= 115f && chr <= 26) {
                    sumR += cr; sumG += cg; sumB += cb; paperCnt++
                }
            }
        }

        sortedL.sort()
        val p75 = sortedL[(size * 75) / 100]
        val floor = (p75 * 0.62f).coerceIn(78f, 200f)

        // Morphological max-closing fills over large dark ink blocks/stamps/colored banners
        val dilR = max(3, min(gw, gh) / 9)
        val hDil = FloatArray(size)
        for (y in 0 until gh) {
            val row = y * gw
            for (x in 0 until gw) {
                var m = 0f
                for (dx in -dilR..dilR) {
                    val v = rawL[row + (x + dx).coerceIn(0, gw - 1)]
                    if (v > m) m = v
                }
                hDil[row + x] = m
            }
        }
        val vDil = FloatArray(size)
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                var m = 0f
                for (dy in -dilR..dilR) {
                    val v = hDil[(y + dy).coerceIn(0, gh - 1) * gw + x]
                    if (v > m) m = v
                }
                vDil[y * gw + x] = max(floor, m)
            }
        }

        // Dual separable blur creates a silky-smooth shadow surface with zero haloing around banners
        val fine = boxBlurGrid(vDil, gw, gh, max(2, min(gw, gh) / 12))
        val coarse = boxBlurGrid(vDil, gw, gh, max(4, min(gw, gh) / 5))
        val smoothL = FloatArray(size) { i ->
            max(80f, fine[i] * 0.35f + coarse[i] * 0.65f)
        }

        var castR = 1f; var castG = 1f; var castB = 1f
        if (paperCnt >= 8) {
            val mr = (sumR / paperCnt).toFloat()
            val mg = (sumG / paperCnt).toFloat()
            val mb = (sumB / paperCnt).toFloat()
            val avg = (mr + mg + mb) / 3f
            if (avg >= 80f) {
                castR = (avg / max(40f, mr)).coerceIn(0.84f, 1.18f)
                castG = (avg / max(40f, mg)).coerceIn(0.84f, 1.18f)
                castB = (avg / max(40f, mb)).coerceIn(0.84f, 1.18f)
            }
        }

        return IlluminationField(gw, gh, smoothL, castR, castG, castB)
    }

    private fun boxBlurGrid(src: FloatArray, gw: Int, gh: Int, radius: Int): FloatArray {
        val cur = src.copyOf()
        val tmp = FloatArray(src.size)
        repeat(2) {
            for (y in 0 until gh) {
                val row = y * gw
                for (x in 0 until gw) {
                    var sum = 0f; var cnt = 0
                    for (dx in -radius..radius) {
                        sum += cur[row + (x + dx).coerceIn(0, gw - 1)]
                        cnt++
                    }
                    tmp[row + x] = sum / cnt
                }
            }
            for (y in 0 until gh) {
                for (x in 0 until gw) {
                    var sum = 0f; var cnt = 0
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

    private fun applyIlluminationLeveledColor(
        pixels: IntArray,
        width: Int,
        height: Int,
        illum: IlluminationField,
        wbStrength: Float,
        paperLift: Float,
        inkBlackPoint: Float,
        curveStrength: Float,
        saturationBoost: Float,
        monochrome: Boolean,
        brightShift: Float,
        contrastMul: Float
    ) {
        val gw = illum.gw
        val gh = illum.gh
        val bg = illum.luma
        val xScale = if (width > 1) (gw - 1).toFloat() / (width - 1) else 0f
        val yScale = if (height > 1) (gh - 1).toFloat() / (height - 1) else 0f

        val gR = 1f + (illum.castR - 1f) * wbStrength
        val gG = 1f + (illum.castG - 1f) * wbStrength
        val gB = 1f + (illum.castB - 1f) * wbStrength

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

        val invSpan = 1f / max(0.30f, 1f - inkBlackPoint)

        DocParallel.forRows(height) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val fy = y * yScale
                val y0 = fy.toInt().coerceIn(0, gh - 1)
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0
                val ity = 1f - ty
                val row = y * width
                val b0 = y0 * gw
                val b1 = y1 * gw
                for (x in 0 until width) {
                    val x0 = x0Arr[x]; val x1 = x1Arr[x]
                    val tx = txArr[x]; val itx = 1f - tx
                    val bgL = max(
                        82f,
                        bg[b0 + x0] * itx * ity + bg[b0 + x1] * tx * ity +
                            bg[b1 + x0] * itx * ty + bg[b1 + x1] * tx * ty
                    )

                    val c = pixels[row + x]
                    val rRaw = ((c shr 16) and 0xFF).toFloat()
                    val gRaw = ((c shr 8) and 0xFF).toFloat()
                    val bRaw = (c and 0xFF).toFloat()

                    // Single luminance-anchored shading gain preserves exact hue & relative banner tint!
                    val gain = (252f / bgL).coerceIn(0.88f, 2.35f)
                    var r = (rRaw * gain * gR).coerceIn(0f, 255f)
                    var g = (gRaw * gain * gG).coerceIn(0f, 255f)
                    var b = (bRaw * gain * gB).coerceIn(0f, 255f)

                    if (monochrome) {
                        val m = 0.299f * r + 0.587f * g + 0.114f * b
                        r = m; g = m; b = m
                    }

                    // Gentle smooth S-curve deepens ink while leaving pastel banners/watermarks legible
                    val normL = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val stretched = ((normL - inkBlackPoint) * invSpan).coerceIn(0f, 1f)
                    val sCurve = stretched * stretched * (3f - 2f * stretched)
                    val targetL = stretched * (1f - curveStrength) + sCurve * curveStrength
                    val lumaScale = if (normL > 0.02f) targetL / normL else 0f

                    r = (r * lumaScale).coerceIn(0f, 255f)
                    g = (g * lumaScale).coerceIn(0f, 255f)
                    b = (b * lumaScale).coerceIn(0f, 255f)

                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    val chroma = maxC - minC

                    // Mild natural saturation lift ONLY on genuinely colored ink/graphics (never flat gray noise!)
                    if (!monochrome && abs(saturationBoost - 1f) > 0.01f && chroma > 14f) {
                        val satMask = ((chroma - 14f) / 24f).coerceIn(0f, 1f)
                        val sat = 1f + (saturationBoost - 1f) * satMask
                        val ml = 0.299f * r + 0.587f * g + 0.114f * b
                        r = (ml + (r - ml) * sat).coerceIn(0f, 255f)
                        g = (ml + (g - ml) * sat).coerceIn(0f, 255f)
                        b = (ml + (b - ml) * sat).coerceIn(0f, 255f)
                    }

                    // Soft paper-white polish strictly gated to neutral low-chroma light paper
                    // (preserves mint green headers, red/orange artwork, and faint pink truck watermarks!)
                    val postLuma = 0.299f * r + 0.587f * g + 0.114f * b
                    val liftStart = paperLift * 255f
                    if (postLuma > liftStart && chroma < 16f) {
                        val tL = ((postLuma - liftStart) / max(12f, 255f - liftStart)).coerceIn(0f, 1f)
                        val tC = ((16f - chroma) / 10f).coerceIn(0f, 1f)
                        val w = tL * tL * (3f - 2f * tL) * tC
                        r += (255f - r) * w
                        g += (255f - g) * w
                        b += (255f - b) * w
                    }

                    if (abs(contrastMul - 1f) > 0.01f || abs(brightShift) > 0.5f) {
                        r = (r - 127.5f) * contrastMul + 127.5f + brightShift
                        g = (g - 127.5f) * contrastMul + 127.5f + brightShift
                        b = (b - 127.5f) * contrastMul + 127.5f + brightShift
                    }

                    val ri = r.roundToInt().coerceIn(0, 255)
                    val gi = g.roundToInt().coerceIn(0, 255)
                    val bi = b.roundToInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    /** Edge-preserving 3x3 bilateral smoother that cleans flat ISO grain without softening text edges. */
    fun denoiseFlatPaperOnly(pixels: IntArray, w: Int, h: Int, noiseSigma: Float) {
        val src = pixels.copyOf()
        val rangeSigma = (noiseSigma * 2.4f).coerceIn(5.0f, 22.0f)
        val invRangeSq = 1f / (rangeSigma * rangeSigma)
        val blend = ((noiseSigma - 1.8f) / 8.0f).coerceIn(0.22f, 0.72f)

        DocParallel.forRows(h) { yStart, yEnd ->
            val ys = max(1, yStart)
            val ye = min(h - 1, yEnd)
            for (y in ys until ye) {
                val rOff = y * w
                for (x in 1 until w - 1) {
                    val idx = rOff + x
                    val c = src[idx]
                    val cr = ((c shr 16) and 0xFF).toFloat()
                    val cg = ((c shr 8) and 0xFF).toFloat()
                    val cb = (c and 0xFF).toFloat()
                    val cl = 0.299f * cr + 0.587f * cg + 0.114f * cb

                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (dy in -1..1) {
                        val nRow = (y + dy) * w
                        val syW = if (dy == 0) 1.0f else 0.75f
                        for (dx in -1..1) {
                            val sxW = if (dx == 0) 1.0f else 0.75f
                            val nc = src[nRow + x + dx]
                            val nr = ((nc shr 16) and 0xFF).toFloat()
                            val ng = ((nc shr 8) and 0xFF).toFloat()
                            val nb = (nc and 0xFF).toFloat()
                            val nl = 0.299f * nr + 0.587f * ng + 0.114f * nb
                            val d = nl - cl
                            val weight = (syW * sxW) / (1f + d * d * invRangeSq)
                            sr += nr * weight
                            sg += ng * weight
                            sb += nb * weight
                            sw += weight
                        }
                    }
                    if (sw > 1e-4f) {
                        val fr = cr + (sr / sw - cr) * blend
                        val fg = cg + (sg / sw - cg) * blend
                        val fb = cb + (sb / sw - cb) * blend
                        val ri = fr.roundToInt().coerceIn(0, 255)
                        val gi = fg.roundToInt().coerceIn(0, 255)
                        val bi = fb.roundToInt().coerceIn(0, 255)
                        pixels[idx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                    }
                }
            }
        }
    }

    /**
     * Gentle single-pass noise-cored unsharp mask.
     * Caps positive bright halo overshoot (maxBrightHalo) so dot-matrix text & paper grain
     * NEVER sparkle or glitter!
     */
    fun applyGentleUnsharpMask(
        pixels: IntArray,
        w: Int,
        h: Int,
        amount: Float,
        coring: Float,
        maxBrightHalo: Float = 7f,
        maxDarkBoost: Float = 18f
    ) {
        if (amount <= 0.02f || w < 8 || h < 8) return
        val src = pixels.copyOf()

        DocParallel.forRows(h) { yStart, yEnd ->
            val ys = max(1, yStart)
            val ye = min(h - 1, yEnd)
            for (y in ys until ye) {
                val rPrev = (y - 1) * w
                val rCur = y * w
                val rNext = (y + 1) * w
                for (x in 1 until w - 1) {
                    val idx = rCur + x
                    val c = src[idx]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF

                    val u = src[rPrev + x]; val d = src[rNext + x]
                    val l = src[idx - 1]; val r = src[idx + 1]
                    val ul = src[rPrev + x - 1]; val ur = src[rPrev + x + 1]
                    val dl = src[rNext + x - 1]; val dr = src[rNext + x + 1]

                    val br = (4 * cr + 2 * (((u shr 16) and 0xFF) + ((d shr 16) and 0xFF) + ((l shr 16) and 0xFF) + ((r shr 16) and 0xFF)) +
                        ((ul shr 16) and 0xFF) + ((ur shr 16) and 0xFF) + ((dl shr 16) and 0xFF) + ((dr shr 16) and 0xFF)) * 0.0625f
                    val bg = (4 * cg + 2 * (((u shr 8) and 0xFF) + ((d shr 8) and 0xFF) + ((l shr 8) and 0xFF) + ((r shr 8) and 0xFF)) +
                        ((ul shr 8) and 0xFF) + ((ur shr 8) and 0xFF) + ((dl shr 8) and 0xFF) + ((dr shr 8) and 0xFF)) * 0.0625f
                    val bb = (4 * cb + 2 * ((u and 0xFF) + (d and 0xFF) + (l and 0xFF) + (r and 0xFF)) +
                        (ul and 0xFF) + (ur and 0xFF) + (dl and 0xFF) + (dr and 0xFF)) * 0.0625f

                    val detL = 0.299f * (cr - br) + 0.587f * (cg - bg) + 0.114f * (cb - bb)
                    val absDet = abs(detL)
                    if (absDet <= coring) continue

                    val cored = if (detL > 0f) absDet - coring else -(absDet - coring)
                    val delta = (cored * amount).coerceIn(-maxDarkBoost, maxBrightHalo)
                    val ri = (cr + delta).roundToInt().coerceIn(0, 255)
                    val gi = (cg + delta).roundToInt().coerceIn(0, 255)
                    val bi = (cb + delta).roundToInt().coerceIn(0, 255)
                    pixels[idx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    private fun applyBasicTone(pixels: IntArray, w: Int, h: Int, brightShift: Float, contrastMul: Float) {
        DocParallel.forRows(h) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val row = y * w
                for (x in 0 until w) {
                    val c = pixels[row + x]
                    val r = ((((c shr 16) and 0xFF) - 127.5f) * contrastMul + 127.5f + brightShift).roundToInt().coerceIn(0, 255)
                    val g = ((((c shr 8) and 0xFF) - 127.5f) * contrastMul + 127.5f + brightShift).roundToInt().coerceIn(0, 255)
                    val b = (((c and 0xFF) - 127.5f) * contrastMul + 127.5f + brightShift).roundToInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
    }

    private fun levelLuminanceInPlace(pixels: IntArray, w: Int, h: Int, illum: IlluminationField) {
        val gw = illum.gw; val gh = illum.gh; val bg = illum.luma
        val xScale = if (w > 1) (gw - 1).toFloat() / (w - 1) else 0f
        val yScale = if (h > 1) (gh - 1).toFloat() / (h - 1) else 0f
        DocParallel.forRows(h) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val fy = y * yScale
                val y0 = fy.toInt().coerceIn(0, gh - 1)
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0; val ity = 1f - ty
                val row = y * w
                for (x in 0 until w) {
                    val fx = x * xScale
                    val x0 = fx.toInt().coerceIn(0, gw - 1)
                    val x1 = min(gw - 1, x0 + 1)
                    val tx = fx - x0; val itx = 1f - tx
                    val bgL = max(
                        80f,
                        bg[y0 * gw + x0] * itx * ity + bg[y0 * gw + x1] * tx * ity +
                            bg[y1 * gw + x0] * itx * ty + bg[y1 * gw + x1] * tx * ty
                    )
                    val c = pixels[row + x]
                    val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    val leveled = ((l / bgL) * 250f).roundToInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (leveled shl 16) or (leveled shl 8) or leveled
                }
            }
        }
    }

    /** Memory-safe sliding-column Sauvola thresholding with smooth anti-aliased stroke edges. */
    private fun applySauvolaMonochrome(
        pixels: IntArray,
        w: Int,
        h: Int,
        k: Float,
        ecoMode: Boolean,
        bias: Int
    ) {
        val radius = max(11, min(w, h) / 48)
        val srcLuma = ByteArray(w * h) { i -> (pixels[i] and 0xFF).toByte() }
        val inkVal = if (ecoMode) 68 else 14

        val colSum = LongArray(w)
        val colSumSq = LongArray(w)
        for (y in 0..min(h - 1, radius)) {
            val row = y * w
            for (x in 0 until w) {
                val v = (srcLuma[row + x].toInt() and 0xFF).toLong()
                colSum[x] += v
                colSumSq[x] += v * v
            }
        }

        for (y in 0 until h) {
            if (y > 0) {
                val addY = y + radius
                if (addY < h) {
                    val row = addY * w
                    for (x in 0 until w) {
                        val v = (srcLuma[row + x].toInt() and 0xFF).toLong()
                        colSum[x] += v
                        colSumSq[x] += v * v
                    }
                }
                val remY = y - radius - 1
                if (remY >= 0) {
                    val row = remY * w
                    for (x in 0 until w) {
                        val v = (srcLuma[row + x].toInt() and 0xFF).toLong()
                        colSum[x] -= v
                        colSumSq[x] -= v * v
                    }
                }
            }
            val yCnt = (min(h - 1, y + radius) - max(0, y - radius) + 1).toLong()
            var winSum = 0L; var winSq = 0L
            for (x in 0..min(w - 1, radius)) {
                winSum += colSum[x]; winSq += colSumSq[x]
            }
            val row = y * w
            for (x in 0 until w) {
                if (x > 0) {
                    val ax = x + radius
                    if (ax < w) { winSum += colSum[ax]; winSq += colSumSq[ax] }
                    val rx = x - radius - 1
                    if (rx >= 0) { winSum -= colSum[rx]; winSq -= colSumSq[rx] }
                }
                val xCnt = (min(w - 1, x + radius) - max(0, x - radius) + 1).toLong()
                val area = max(1L, xCnt * yCnt).toFloat()
                val mean = winSum / area
                val variance = max(0f, (winSq / area) - mean * mean)
                val stdDev = sqrt(variance)
                val thresh = min(mean * (1f + k * ((stdDev / 128f) - 1f)), mean - 10f) + bias
                val l = (srcLuma[row + x].toInt() and 0xFF).toFloat()
                val t = ((thresh - l + 4f) / 11f).coerceIn(0f, 1f)
                val s = t * t * (3f - 2f * t)
                val out = (255f - (255f - inkVal) * s).roundToInt().coerceIn(0, 255)
                pixels[row + x] = (0xFF shl 24) or (out shl 16) or (out shl 8) or out
            }
        }
    }

    /** Removes tiny isolated 1–2px dark noise specks in B&W / Eco output while keeping all punctuation. */
    private fun removeIsolatedSpecks(pixels: IntArray, w: Int, h: Int) {
        if (w < 20 || h < 20) return
        val r = 4
        val copy = pixels.copyOf()
        for (y in r until h - r) {
            for (x in r until w - r) {
                val c = copy[y * w + x] and 0xFF
                if (c >= 230) continue
                var cleanRing = true
                for (dx in -r..r) {
                    if ((copy[(y - r) * w + (x + dx)] and 0xFF) < 235 ||
                        (copy[(y + r) * w + (x + dx)] and 0xFF) < 235
                    ) { cleanRing = false; break }
                }
                if (!cleanRing) continue
                for (dy in (-r + 1) until r) {
                    if ((copy[(y + dy) * w + (x - r)] and 0xFF) < 235 ||
                        (copy[(y + dy) * w + (x + r)] and 0xFF) < 235
                    ) { cleanRing = false; break }
                }
                if (cleanRing) {
                    var dark = 0
                    for (dy in (-r + 1) until r) {
                        for (dx in (-r + 1) until r) {
                            if ((copy[(y + dy) * w + (x + dx)] and 0xFF) < 230) dark++
                        }
                    }
                    if (dark <= 10) pixels[y * w + x] = 0xFFFFFFFF.toInt()
                }
            }
        }
    }
}
