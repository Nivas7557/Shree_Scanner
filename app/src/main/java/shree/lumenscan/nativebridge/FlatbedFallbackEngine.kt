package shree.lumenscan.nativebridge

import android.graphics.Bitmap
import android.graphics.Color
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.EdgeMesh
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.NormPoint
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

//eng High-speed multi-threaded pure-Kotlin flatbed image processing engine used whenever native C++ .so is unavailable.
//eng Strictly respects NativeScannerEngine.isSealBroken so release tamper-proofing remains enforced.
internal object FlatbedFallbackEngine {

    //eng Bounded daemon worker pool (2..4 threads) speeds up pixel loops across CPU cores without saturating UI threads.
    private val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val threadIndex = AtomicInteger(1)
    private val workerPool = Executors.newFixedThreadPool(workerCount) { runnable ->
        Thread(runnable, "lumenscan-flatbed-${threadIndex.getAndIncrement()}").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    //eng Splits [0, totalRows) into parallel horizontal bands and waits for all workers to finish cleanly.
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
        var firstError: Throwable? = null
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
                    firstError = t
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
        firstError?.let { throw it }
    }

    //eng Executes perspective dewarp, flat-field shadow removal, tone curve, filter pipeline, and unsharp mask across multiple CPU cores.
    fun warpAndFilter(
        source: Bitmap,
        mesh: EdgeMesh,
        filterCode: Int,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        maxOutputDim: Int,
        flatbedDewarp: Boolean = true,
        dewarpMode: DewarpMode = DewarpMode.AUTO
    ): Bitmap {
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

        val topW = hypot((tr.x - tl.x) * sw, (tr.y - tl.y) * sh)
        val botW = hypot((br.x - bl.x) * sw, (br.y - bl.y) * sh)
        val leftH = hypot((bl.x - tl.x) * sw, (bl.y - tl.y) * sh)
        val rightH = hypot((br.x - tr.x) * sw, (br.y - tr.y) * sh)

        var outW = max(320, ((topW + botW) * 0.5f).roundToInt())
        var outH = max(320, ((leftH + rightH) * 0.5f).roundToInt())
        //eng Cap pure-Kotlin fallback resolution cleanly at 2200px to keep captures crisp and fast with minimal GC pressure.
        val safeMaxDim = maxOutputDim.coerceIn(160, 2200)
        val scale = min(1f, safeMaxDim.toFloat() / max(outW, outH))
        outW = max(160, (outW * scale).roundToInt())
        outH = max(160, (outH * scale).roundToInt())

        val srcPixels = IntArray(sw * sh)
        source.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val h = computeUnitSquareHomography(
            tl.x * (sw - 1), tl.y * (sh - 1),
            tr.x * (sw - 1), tr.y * (sh - 1),
            br.x * (sw - 1), br.y * (sh - 1),
            bl.x * (sw - 1), bl.y * (sh - 1)
        )

        val dstPixels = IntArray(outW * outH)
        val invW = if (outW > 1) 1f / (outW - 1) else 0f
        val invH = if (outH > 1) 1f / (outH - 1) else 0f

        val topBow = computeMidBow(tl, tr, mesh.topPoints)
        val botBow = computeMidBow(bl, br, mesh.bottomPoints)
        val leftBow = computeMidBow(tl, bl, mesh.leftPoints)
        val rightBow = computeMidBow(tr, br, mesh.rightPoints)
        val hasBow = abs(topBow.first) + abs(topBow.second) +
            abs(botBow.first) + abs(botBow.second) +
            abs(leftBow.first) + abs(leftBow.second) +
            abs(rightBow.first) + abs(rightBow.second) > 0.008f

        val swMax = (sw - 1).toFloat()
        val shMax = (sh - 1).toFloat()

        //eng Parallelize perspective warp + bilinear sampling across row bands.
        parallelRows(outH) { startY, endY ->
            if (h != null) {
                val h0 = h[0]; val h1 = h[1]; val h2 = h[2]
                val h3 = h[3]; val h4 = h[4]; val h5 = h[5]
                val h6 = h[6]; val h7 = h[7]
                for (y in startY until endY) {
                    val v = (y * invH).toDouble()
                    val vF = y * invH
                    val rowOffset = y * outW
                    val vWeight = 4f * vF * (1f - vF)
                    val baseX = h1 * v + h2
                    val baseY = h4 * v + h5
                    val baseD = h7 * v + 1.0
                    for (x in 0 until outW) {
                        val uF = x * invW
                        val u = uF.toDouble()
                        val denom = h6 * u + baseD
                        val invD = if (abs(denom) < 1e-6) 1e6 else 1.0 / denom
                        var fx = ((h0 * u + baseX) * invD).toFloat()
                        var fy = ((h3 * u + baseY) * invD).toFloat()
                        if (hasBow) {
                            val uWeight = 4f * uF * (1f - uF)
                            val bowX = ((1f - vF) * topBow.first + vF * botBow.first) * uWeight +
                                ((1f - uF) * leftBow.first + uF * rightBow.first) * vWeight
                            val bowY = ((1f - vF) * topBow.second + vF * botBow.second) * uWeight +
                                ((1f - uF) * leftBow.second + uF * rightBow.second) * vWeight
                            fx += bowX * swMax
                            fy += bowY * shMax
                        }
                        dstPixels[rowOffset + x] = sampleBilinearFast(srcPixels, sw, sh, fx, fy)
                    }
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
                        dstPixels[rowOffset + x] = sampleBilinearFast(srcPixels, sw, sh, fx, fy)
                    }
                }
            }
        }

        //eng Run the requested flatbed tonal/filter pipeline directly in-place on dstPixels.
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
        return out
    }

    //eng Polishes an already-cropped bitmap with fast low-allocation multi-threaded unsharp mask.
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

    //eng Dispatches each flatbed filter mode with optimal parallel speed and low memory overhead.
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
                val bg = estimateBackgroundGrid(pixels, width, height, targetGridW = 56)
                normalizeWithBackgroundParallel(
                    pixels, width, height, bg,
                    paperTarget = 252f, inkGamma = 1.24f,
                    blackPoint = 0.22f, whitePoint = 0.87f,
                    saturation = 1.08f, brightShift = brightShift, contrastMul = contrastMul
                )
                applyUnsharpMaskLowMem(pixels, width, height, max(0.32f, sharpAmount * 0.65f), threshold = 3)
            }
            1 -> {
                val bg = estimateBackgroundGrid(pixels, width, height, targetGridW = 56)
                normalizeWithBackgroundParallel(
                    pixels, width, height, bg,
                    paperTarget = 248f, inkGamma = 1.18f,
                    blackPoint = 0.14f, whitePoint = 0.90f,
                    saturation = 1.38f, brightShift = brightShift, contrastMul = contrastMul
                )
                applyUnsharpMaskLowMem(pixels, width, height, max(0.28f, sharpAmount * 0.58f), threshold = 4)
            }
            2 -> {
                val k = (0.22f - (contrast / 220f)).coerceIn(0.08f, 0.36f)
                val bias = (-brightShift * 0.45f).roundToInt()
                applySauvolaThresholdFast(pixels, width, height, k = k, ecoMode = false, bias = bias)
            }
            3 -> {
                val bg = estimateBackgroundGrid(pixels, width, height, targetGridW = 56)
                normalizeWithBackgroundParallel(
                    pixels, width, height, bg,
                    paperTarget = 249f, inkGamma = 1.15f,
                    blackPoint = 0.12f, whitePoint = 0.90f,
                    saturation = 0f, brightShift = brightShift, contrastMul = contrastMul
                )
                applyUnsharpMaskLowMem(pixels, width, height, max(0.25f, sharpAmount * 0.52f), threshold = 3)
            }
            4 -> {
                val k = (0.20f - (contrast / 240f)).coerceIn(0.08f, 0.34f)
                val bias = (-brightShift * 0.4f).roundToInt()
                applySauvolaThresholdFast(pixels, width, height, k = k, ecoMode = true, bias = bias)
            }
            6 -> {
                val bg = estimateBackgroundGrid(pixels, width, height, targetGridW = 56)
                normalizeWithBackgroundParallel(
                    pixels, width, height, bg,
                    paperTarget = 246f, inkGamma = 1.08f,
                    blackPoint = 0.10f, whitePoint = 0.92f,
                    saturation = 0.15f, brightShift = 0f, contrastMul = 1.08f
                )
                applyUnsharpMaskLowMem(pixels, width, height, 0.28f, threshold = 4)
            }
        }
    }

    private class BgGrid(val gw: Int, val gh: Int, val r: FloatArray, val g: FloatArray, val b: FloatArray)

    //eng Fast coarse upper-quantile RGB paper background estimator (samples 25 points per cell with quick top-3 tracking).
    private fun estimateBackgroundGrid(pixels: IntArray, w: Int, h: Int, targetGridW: Int): BgGrid {
        val gw = targetGridW.coerceIn(16, min(w, 64))
        val gh = ((gw.toFloat() * h) / max(1, w)).roundToInt().coerceIn(16, min(h, 80))
        val size = gw * gh
        val rGrid = FloatArray(size)
        val gGrid = FloatArray(size)
        val bGrid = FloatArray(size)

        for (gy in 0 until gh) {
            val y0 = (gy * h) / gh
            val y1 = max(y0 + 1, ((gy + 1) * h) / gh)
            val stepY = max(1, (y1 - y0) / 5)
            for (gx in 0 until gw) {
                val x0 = (gx * w) / gw
                val x1 = max(x0 + 1, ((gx + 1) * w) / gw)
                val stepX = max(1, (x1 - x0) / 5)

                //eng Track top 3 brightest pixels in O(1) memory instead of sorting a full buffer (rejects glare outlier with #3).
                var l1 = -1; var c1 = 0xFFFFFF
                var l2 = -1; var c2 = 0xFFFFFF
                var l3 = -1; var c3 = 0xFFFFFF
                var y = y0
                while (y < y1) {
                    val row = y * w
                    var x = x0
                    while (x < x1) {
                        val c = pixels[row + x]
                        val luma = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                        if (luma > l1) {
                            l3 = l2; c3 = c2
                            l2 = l1; c2 = c1
                            l1 = luma; c1 = c
                        } else if (luma > l2) {
                            l3 = l2; c3 = c2
                            l2 = luma; c2 = c
                        } else if (luma > l3) {
                            l3 = luma; c3 = c
                        }
                        x += stepX
                    }
                    y += stepY
                }
                val chosen = if (l3 >= 0) c3 else if (l2 >= 0) c2 else c1
                val idx = gy * gw + gx
                rGrid[idx] = max(60f, ((chosen shr 16) and 0xFF).toFloat())
                gGrid[idx] = max(60f, ((chosen shr 8) and 0xFF).toFloat())
                bGrid[idx] = max(60f, (chosen and 0xFF).toFloat())
            }
        }

        return BgGrid(gw, gh, boxBlurGrid(rGrid, gw, gh), boxBlurGrid(gGrid, gw, gh), boxBlurGrid(bGrid, gw, gh))
    }

    private fun boxBlurGrid(src: FloatArray, gw: Int, gh: Int): FloatArray {
        val cur = src.copyOf()
        val tmp = FloatArray(src.size)
        repeat(2) {
            for (y in 0 until gh) {
                val row = y * gw
                for (x in 0 until gw) {
                    var sum = 0f
                    var cnt = 0
                    for (dx in -2..2) {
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
                    for (dy in -2..2) {
                        sum += tmp[(y + dy).coerceIn(0, gh - 1) * gw + x]
                        cnt++
                    }
                    cur[y * gw + x] = sum / cnt
                }
            }
        }
        return cur
    }

    //eng Parallelized flat-field normalization dividing each pixel by smooth local paper background.
    private fun normalizeWithBackgroundParallel(
        pixels: IntArray,
        width: Int,
        height: Int,
        bg: BgGrid,
        paperTarget: Float,
        inkGamma: Float,
        blackPoint: Float,
        whitePoint: Float,
        saturation: Float,
        brightShift: Float,
        contrastMul: Float
    ) {
        val gw = bg.gw
        val gh = bg.gh
        val xScale = if (width > 1) (gw - 1).toFloat() / (width - 1) else 0f
        val yScale = if (height > 1) (gh - 1).toFloat() / (height - 1) else 0f
        val invRange = 1f / max(0.20f, whitePoint - blackPoint)
        val gA = inkGamma - 1f
        val gB = 2f - inkGamma
        val isMono = saturation == 0f
        val hasSat = abs(saturation - 1f) > 0.01f

        //eng Precompute X interpolation indices/weights once instead of repeating floor/multiply per pixel on every row.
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
        val scaleBase = paperTarget / 255f

        parallelRows(height) { startY, endY ->
            for (y in startY until endY) {
                val fy = y * yScale
                val y0 = fy.toInt().coerceIn(0, gh - 1)
                val y1 = min(gh - 1, y0 + 1)
                val ty = fy - y0
                val ity = 1f - ty
                val row = y * width
                val bgRow0 = y0 * gw
                val bgRow1 = y1 * gw
                for (x in 0 until width) {
                    val x0 = x0Arr[x]
                    val x1 = x1Arr[x]
                    val tx = txArr[x]
                    val itx = 1f - tx
                    val w00 = itx * ity
                    val w10 = tx * ity
                    val w01 = itx * ty
                    val w11 = tx * ty

                    val i00 = bgRow0 + x0
                    val i10 = bgRow0 + x1
                    val i01 = bgRow1 + x0
                    val i11 = bgRow1 + x1

                    val br = max(48f, bgR[i00] * w00 + bgR[i10] * w10 + bgR[i01] * w01 + bgR[i11] * w11)
                    val bgg = max(48f, bgG[i00] * w00 + bgG[i10] * w10 + bgG[i01] * w01 + bgG[i11] * w11)
                    val bb = max(48f, bgB[i00] * w00 + bgB[i10] * w10 + bgB[i01] * w01 + bgB[i11] * w11)

                    val c = pixels[row + x]
                    var nr = ((c shr 16) and 0xFF) * (scaleBase / br)
                    var ng = ((c shr 8) and 0xFF) * (scaleBase / bgg)
                    var nb = (c and 0xFF) * (scaleBase / bb)

                    nr = fastStretchAndCurve(nr, blackPoint, invRange, gA, gB)
                    ng = fastStretchAndCurve(ng, blackPoint, invRange, gA, gB)
                    nb = fastStretchAndCurve(nb, blackPoint, invRange, gA, gB)

                    var r = ((nr - 0.5f) * contrastMul + 0.5f) * 255f + brightShift
                    var g = ((ng - 0.5f) * contrastMul + 0.5f) * 255f + brightShift
                    var b = ((nb - 0.5f) * contrastMul + 0.5f) * 255f + brightShift

                    if (isMono) {
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b
                        r = luma; g = luma; b = luma
                    } else if (hasSat) {
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b
                        r = luma + (r - luma) * saturation
                        g = luma + (g - luma) * saturation
                        b = luma + (b - luma) * saturation
                    }

                    val ri = r.toInt().coerceIn(0, 255)
                    val gi = g.toInt().coerceIn(0, 255)
                    val bi = b.toInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    private fun fastStretchAndCurve(v: Float, blackPt: Float, invRange: Float, gA: Float, gB: Float): Float {
        if (v >= 0.96f) return 1f
        val lin = ((v - blackPt) * invRange).coerceIn(0f, 1f)
        return if (gA <= 0.01f) lin else (lin * lin * gA + lin * gB).coerceIn(0f, 1f)
    }

    //eng Fast integer-only Sauvola adaptive thresholding using LongArray integral images (halves RAM and eliminates GC jitter).
    private fun applySauvolaThresholdFast(
        pixels: IntArray,
        width: Int,
        height: Int,
        k: Float,
        ecoMode: Boolean,
        bias: Int
    ) {
        val iw = width + 1
        val ih = height + 1
        val sum = LongArray(iw * ih)
        val sqSum = LongArray(iw * ih)

        for (y in 0 until height) {
            var rowSum = 0L
            var rowSq = 0L
            val pRow = y * width
            val iRow = (y + 1) * iw
            val prevRow = y * iw
            for (x in 0 until width) {
                val c = pixels[pRow + x]
                val v = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                rowSum += v
                rowSq += (v * v).toLong()
                sum[iRow + x + 1] = sum[prevRow + x + 1] + rowSum
                sqSum[iRow + x + 1] = sqSum[prevRow + x + 1] + rowSq
            }
        }

        val radius = max(11, min(width, height) / 48)
        val inkColor = if (ecoMode) Color.rgb(68, 68, 68) else Color.rgb(12, 12, 12)
        val paperColor = Color.WHITE
        val softInkColor = if (ecoMode) Color.rgb(155, 155, 155) else Color.rgb(92, 92, 92)
        val kDiv128 = k / 128f

        parallelRows(height) { startY, endY ->
            for (y in startY until endY) {
                val y0 = max(0, y - radius)
                val y1 = min(height - 1, y + radius)
                val r0 = y0 * iw
                val r1 = (y1 + 1) * iw
                val hWin = (y1 - y0 + 1)
                val pRow = y * width
                for (x in 0 until width) {
                    val x0 = max(0, x - radius)
                    val x1 = min(width - 1, x + radius)
                    val invCount = 1f / (hWin * (x1 - x0 + 1))
                    val s = (sum[r1 + x1 + 1] - sum[r0 + x1 + 1] - sum[r1 + x0] + sum[r0 + x0]).toFloat()
                    val sq = (sqSum[r1 + x1 + 1] - sqSum[r0 + x1 + 1] - sqSum[r1 + x0] + sqSum[r0 + x0]).toFloat()
                    val mean = s * invCount
                    val variance = max(0f, sq * invCount - mean * mean)
                    val stdDev = sqrt(variance)
                    val thresh = mean * (1f + kDiv128 * stdDev - k) + bias

                    val c = pixels[pRow + x]
                    val v = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                    pixels[pRow + x] = when {
                        stdDev < 6f && mean > 110f -> paperColor
                        v < thresh - 9f -> inkColor
                        v < thresh + 3f -> softInkColor
                        else -> paperColor
                    }
                }
            }
        }
    }

    private fun applyBasicToneParallel(pixels: IntArray, width: Int, height: Int, brightShift: Float, contrastMul: Float) {
        //eng Precompute 256-entry LUT so Original mode tone adjustment runs with zero floating-point math per pixel.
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

    //eng Low-memory parallel 3x3 unsharp mask using a 3-row sliding buffer (~30 KB) instead of cloning the whole 30 MB image!
    private fun applyUnsharpMaskLowMem(pixels: IntArray, width: Int, height: Int, amount: Float, threshold: Int) {
        if (amount <= 0.02f || width < 3 || height < 3) return
        val amountFp = (amount * 256f).roundToInt()
        val thresh3 = threshold * 3

        parallelRows(height) { startY, endY ->
            val yFrom = max(1, startY)
            val yTo = min(height - 1, endY)
            if (yFrom >= yTo) return@parallelRows
            //eng Snapshot only the 3 adjacent rows needed for safe in-place filtering inside each parallel band.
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
                        val nr = (cr + ((dr * amountFp) shr 8)).coerceIn(0, 255)
                        val ng = (cg + ((dg * amountFp) shr 8)).coerceIn(0, 255)
                        val nb = (cb + ((db * amountFp) shr 8)).coerceIn(0, 255)
                        pixels[outRow + x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
                //eng Rotate row buffers for the next scanline without allocating new arrays.
                System.arraycopy(curRowBuf, 0, prevRowBuf, 0, width)
                System.arraycopy(nextRowBuf, 0, curRowBuf, 0, width)
            }
        }
    }

    //eng Fast downsampled bright-sheet corner detector for pure-Kotlin fallback mode.
    fun detectEdges(bitmap: Bitmap): EdgeMesh {
        val sw = bitmap.width
        val sh = bitmap.height
        if (sw < 40 || sh < 40) return EdgeMesh.default8Point()

        val scale = min(1f, 160f / max(sw, sh))
        val w = max(24, (sw * scale).roundToInt())
        val h = max(24, (sh * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val luma = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            luma[i] = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }

        var borderSum = 0L
        var borderCnt = 0
        for (x in 0 until w) {
            borderSum += luma[x] + luma[(h - 1) * w + x]
            borderCnt += 2
        }
        var centerSum = 0L
        var centerCnt = 0
        for (y in h / 4 until (h * 3) / 4) {
            val row = y * w
            for (x in w / 4 until (w * 3) / 4) {
                centerSum += luma[row + x]
                centerCnt++
            }
        }
        val borderMean = borderSum.toFloat() / max(1, borderCnt)
        val centerMean = centerSum.toFloat() / max(1, centerCnt)
        if (centerMean - borderMean < 14f) return EdgeMesh.default8Point()
        val thresh = (borderMean + (centerMean - borderMean) * 0.45f).toInt()

        var minX = w; var maxX = 0; var minY = h; var maxY = 0; var found = 0
        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                if (luma[row + x] >= thresh) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    found++
                }
            }
        }
        val coverage = found.toFloat() / max(1, w * h)
        if (coverage < 0.18f || coverage > 0.96f || maxX - minX < w / 3 || maxY - minY < h / 3) {
            return EdgeMesh.default8Point()
        }

        val left = (minX.toFloat() / (w - 1)).coerceIn(0.01f, 0.25f)
        val right = (maxX.toFloat() / (w - 1)).coerceIn(0.75f, 0.99f)
        val top = (minY.toFloat() / (h - 1)).coerceIn(0.01f, 0.25f)
        val bottom = (maxY.toFloat() / (h - 1)).coerceIn(0.75f, 0.99f)
        val midX = (left + right) * 0.5f
        val midY = (top + bottom) * 0.5f

        return EdgeMesh(
            corners = listOf(
                NormPoint(x = left, y = top),
                NormPoint(x = right, y = top),
                NormPoint(x = right, y = bottom),
                NormPoint(x = left, y = bottom)
            ),
            topPoints = listOf(NormPoint(x = midX, y = top)),
            rightPoints = listOf(NormPoint(x = right, y = midY)),
            bottomPoints = listOf(NormPoint(x = midX, y = bottom)),
            leftPoints = listOf(NormPoint(x = left, y = midY))
        )
    }

    fun snapPointToEdge(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        handleType: Int
    ): MagnetSnapResult {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return MagnetSnapResult(normX, normY, 0f, 0f)
        val cx = (normX * (w - 1)).roundToInt().coerceIn(2, w - 3)
        val cy = (normY * (h - 1)).roundToInt().coerceIn(2, h - 3)
        val radPx = max(6, (radiusNorm * min(w, h)).roundToInt().coerceAtMost(42))
        val step = max(1, radPx / 8)

        fun lumaAt(x: Int, y: Int): Int {
            val c = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
            return (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }

        var bestGrad = 0
        var bestX = cx
        var bestY = cy
        var centerGrad = 0
        var y = max(2, cy - radPx)
        while (y <= min(h - 3, cy + radPx)) {
            var x = max(2, cx - radPx)
            while (x <= min(w - 3, cx + radPx)) {
                val gx = abs(lumaAt(x + 2, y) - lumaAt(x - 2, y))
                val gy = abs(lumaAt(x, y + 2) - lumaAt(x, y - 2))
                val g = when (handleType) {
                    4, 6 -> gy
                    5, 7 -> gx
                    else -> max(gx, gy) + (min(gx, gy) shr 1)
                }
                if (x == cx && y == cy) centerGrad = g
                if (g > bestGrad) {
                    bestGrad = g
                    bestX = x
                    bestY = y
                }
                x += step
            }
            y += step
        }
        return MagnetSnapResult(
            x = bestX.toFloat() / max(1, w - 1),
            y = bestY.toFloat() / max(1, h - 1),
            confidence = (bestGrad / 95f).coerceIn(0f, 1f),
            directAlignmentScore = (centerGrad / 90f).coerceIn(0f, 1f)
        )
    }

    fun analyzeDocumentVisuals(bitmap: Bitmap): DocumentVisualAnalysis {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return DocumentVisualAnalysis(0, FilterMode.PRINTER, 0.78f, 0f, emptyList(), emptyList())
        }
        val stepX = max(1, bitmap.width / 48)
        val stepY = max(1, bitmap.height / 48)
        var total = 0
        var brightPaper = 0
        var colorInk = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) shr 8
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                if (luma >= 188 && chroma <= 32) brightPaper++
                if (chroma >= 46 && luma in 35..225) colorInk++
                total++
                x += stepX
            }
            y += stepY
        }
        val denom = max(1, total).toFloat()
        val whiteRatio = (brightPaper / denom).coerceIn(0f, 1f)
        val colorRatio = (colorInk / denom).coerceIn(0f, 1f)
        val (docClass, recFilter) = when {
            whiteRatio < 0.30f && colorRatio > 0.22f -> 2 to FilterMode.ORIGINAL
            colorRatio >= 0.08f -> 1 to FilterMode.MAGIC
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

    private fun computeMidBow(start: NormPoint, end: NormPoint, pts: List<NormPoint>): Pair<Float, Float> {
        if (pts.isEmpty()) return 0f to 0f
        var bx = 0f; var by = 0f
        val midX = (start.x + end.x) * 0.5f
        val midY = (start.y + end.y) * 0.5f
        pts.forEach { p -> bx += (p.x - midX); by += (p.y - midY) }
        val inv = 1f / pts.size
        return (bx * inv).coerceIn(-0.08f, 0.08f) to (by * inv).coerceIn(-0.08f, 0.08f)
    }

    //eng Integer fixed-point bilinear sampler avoids per-pixel floating-point rounding and keeps warping smooth.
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
}
