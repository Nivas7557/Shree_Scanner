package shree.lumenscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import shree.lumenscan.engine.DocAlignment
import shree.lumenscan.engine.DocFilterPipeline
import shree.lumenscan.engine.DocGeometry
import shree.lumenscan.model.NormPoint
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DocProcessingEngineTest {

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r.coerceIn(0, 255)) shl 16) or ((g.coerceIn(0, 255)) shl 8) or b.coerceIn(0, 255)

    private fun chR(c: Int) = (c shr 16) and 0xFF
    private fun chG(c: Int) = (c shr 8) and 0xFF
    private fun chB(c: Int) = c and 0xFF
    private fun luma(c: Int) = 0.299f * chR(c) + 0.587f * chG(c) + 0.114f * chB(c)

    private fun laplacianVariance(pixels: IntArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var sum = 0.0
        var sumSq = 0.0
        var cnt = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val c = luma(pixels[y * w + x])
                val lap = 4f * c - luma(pixels[y * w + x - 1]) - luma(pixels[y * w + x + 1]) -
                    luma(pixels[(y - 1) * w + x]) - luma(pixels[(y + 1) * w + x])
                sum += lap
                sumSq += lap * lap
                cnt++
            }
        }
        val mean = sum / cnt
        return sumSq / cnt - mean * mean
    }

    private fun pt(x: Float, y: Float, id: String = "p") = NormPoint(id = id, x = x, y = y)

    // ---- DocGeometry Tests ----

    @Test
    fun homographyMapsAllFourCornersExactly() {
        val corners = listOf(
            pt(0.10f, 0.12f, "tl"),
            pt(0.92f, 0.08f, "tr"),
            pt(0.88f, 0.91f, "br"),
            pt(0.06f, 0.87f, "bl")
        )
        val h = DocGeometry.computeUnitSquareHomography(corners)
        assertNotNull(h)
        h!!
        val samples = listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0)
        for (i in corners.indices) {
            val (mx, my) = DocGeometry.applyHomography(h, samples[i].first, samples[i].second)
            assertEquals(corners[i].x, mx, 1e-4f)
            assertEquals(corners[i].y, my, 1e-4f)
        }
    }

    @Test
    fun metricOutputSizePreservesFrontoParallelAspect() {
        val (outW, outH) = DocGeometry.estimateMetricOutputSize(
            tl = pt(0.1f, 0.2f, "tl"),
            tr = pt(0.9f, 0.2f, "tr"),
            br = pt(0.9f, 0.8f, "br"),
            bl = pt(0.1f, 0.8f, "bl"),
            srcWidth = 2000f,
            srcHeight = 1000f,
            maxOutputDim = 1800
        )
        val aspect = outW.toFloat() / outH.toFloat()
        assertEquals(1600f / 600f, aspect, 0.05f)
    }

    @Test
    fun metricOutputSizeClampsWithinMaxDim() {
        val (outW, outH) = DocGeometry.estimateMetricOutputSize(
            tl = pt(0.05f, 0.05f, "tl"),
            tr = pt(0.95f, 0.08f, "tr"),
            br = pt(0.98f, 0.94f, "br"),
            bl = pt(0.02f, 0.92f, "bl"),
            srcWidth = 4000f,
            srcHeight = 3000f,
            maxOutputDim = 1400
        )
        assertTrue(outW <= 1400 && outH <= 1400)
        assertTrue(outW >= 160 && outH >= 160)
    }

    @Test
    fun normalCurveEdgeHonorsStraightAndCurveModes() {
        val pts = listOf(
            pt(0f, 0f, "a"),
            pt(0.5f, 0.1f, "m"),
            pt(1f, 0f, "b")
        )
        val straight = DocGeometry.buildNormalCurveEdge(pts, intArrayOf(1, 1))
        assertTrue(straight.active)
        val dMid = DocGeometry.evalNormalEdgeDelta(straight, 0.25f, 0f)
        // Pure linear segment from (0,0) to (0.5,0.1): at s=0.25 -> dy = 0.05 exactly
        assertEquals(0.05f, dMid.second, 0.002f)

        val curved = DocGeometry.buildNormalCurveEdge(pts, intArrayOf(2, 2))
        assertTrue(curved.active)
        val dCurved = DocGeometry.evalNormalEdgeDelta(curved, 0.25f, 0f)
        assertTrue("Curved PCHIP should bow smoothly above linear chord", dCurved.second > 0.05f)
    }

    // ---- DocAlignment Tests ----

    private fun renderSyntheticLines(
        w: Int,
        h: Int,
        topDeg: Float,
        botDeg: Float,
        addStraightVerticalBorder: Boolean = false
    ): IntArray {
        val pixels = IntArray(w * h) { argb(245, 245, 245) }
        val cx = w * 0.5f
        val cy = h * 0.5f
        for (y in 0 until h) {
            val deg = if (y < h / 2) topDeg else botDeg
            val rad = -deg * PI.toFloat() / 180f
            val tanA = sin(rad) / cos(rad)
            for (x in (w * 0.12f).toInt() until (w * 0.88f).toInt()) {
                val baseY = (y - cy) + (x - cx) * tanA + cy
                val band = ((baseY.toInt() % 18) + 18) % 18
                if (band in 2..4 && y in (h * 0.10f).toInt() until (h * 0.90f).toInt()) {
                    pixels[y * w + x] = argb(30, 30, 30)
                }
            }
        }
        if (addStraightVerticalBorder) {
            for (y in (h * 0.09f).toInt() until (h * 0.91f).toInt()) {
                for (dx in 0..2) {
                    pixels[y * w + (w * 0.10f).toInt() + dx] = argb(25, 25, 25)
                    pixels[y * w + (w * 0.90f).toInt() - dx] = argb(25, 25, 25)
                }
            }
        }
        return pixels
    }

    @Test
    fun alignmentReturnsZeroForOriginalFilter() {
        val tilted = renderSyntheticLines(280, 200, 1.8f, 1.8f)
        val res = DocAlignment.resolveDeskew(tilted, 280, 200, filterCode = 0, autoAlignEnabled = true, manualSkewDeg = 0f)
        assertFalse(res.active)
        assertEquals(0f, res.deskewDeg, 0f)
    }

    @Test
    fun alignmentReturnsZeroOnStraightReceipt() {
        val flat = renderSyntheticLines(280, 200, 0f, 0f, addStraightVerticalBorder = true)
        val deg = DocAlignment.estimateStrictMicroSkewDeg(flat, 280, 200)
        assertEquals(0f, deg, 0.001f)
    }

    @Test
    fun alignmentVetoesConflictingTopAndBottomAngles() {
        val conflict = renderSyntheticLines(280, 200, 2.0f, -2.0f)
        val deg = DocAlignment.estimateStrictMicroSkewDeg(conflict, 280, 200)
        assertEquals(0f, deg, 0.001f)
    }

    @Test
    fun alignmentVetoesRotationWhenVerticalBordersAreStraight() {
        val mixed = renderSyntheticLines(280, 200, 1.8f, 1.8f, addStraightVerticalBorder = true)
        val deg = DocAlignment.estimateStrictMicroSkewDeg(mixed, 280, 200)
        assertEquals(0f, deg, 0.001f)
    }

    @Test
    fun alignmentDetectsConsistentGentleTiltWithinCap() {
        // Lines rendered with topDeg=botDeg=1.75 slope down-right (+1.75°);
        // DocAlignment returns the exact inverse deskew angle (-deg) consumed by DocProcessingEngine.
        val tilted = renderSyntheticLines(280, 200, 1.75f, 1.75f, addStraightVerticalBorder = false)
        val res = DocAlignment.resolveDeskew(tilted, 280, 200, filterCode = 5, autoAlignEnabled = true, manualSkewDeg = 0f)
        assertTrue("Expected detected tilt active, got $res", res.active)
        assertTrue("Tilt must be negative correction capped within -2.5..-0.85 deg, got ${res.deskewDeg}", res.deskewDeg in -2.5f..-0.85f)
    }

    @Test
    fun alignmentClampsManualSliderToSafeRange() {
        val res = DocAlignment.resolveDeskew(null, 0, 0, filterCode = 5, autoAlignEnabled = false, manualSkewDeg = 25f)
        assertTrue(res.active)
        assertEquals(12f, res.deskewDeg, 0.001f)
    }

    // ---- DocFilterPipeline Tests ----

    @Test
    fun originalFilterLeavesPixelsBitExact() {
        val w = 80; val h = 80
        val src = IntArray(w * h) { i -> argb((i * 3) % 256, (i * 5) % 256, (i * 7) % 256) }
        val copy = src.copyOf()
        DocFilterPipeline.apply(copy, w, h, filterCode = 0, brightness = 0f, contrast = 0f, sharpness = 0f)
        assertTrue(src.contentEquals(copy))
    }

    @Test
    fun printerProPreservesMintHeaderAndFaintPinkWatermarkWhileLevelingShadow() {
        val w = 160; val h = 160
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            // Simulate mild uneven shadow toward bottom-right
            val shade = 1f - 0.28f * (x.toFloat() / w) * (y.toFloat() / h)
            when {
                // Top mint-green receipt header banner
                y in 10..38 && x in 12..148 -> argb((170 * shade).toInt(), (225 * shade).toInt(), (188 * shade).toInt())
                // Faint pink truck watermark in middle
                y in 70..105 && x in 55..105 -> argb((240 * shade).toInt(), (208 * shade).toInt(), (212 * shade).toInt())
                // Dark receipt text bar
                y in 120..128 && x in 20..110 -> argb((45 * shade).toInt(), (45 * shade).toInt(), (45 * shade).toInt())
                // Neutral white paper with shadow gradient
                else -> argb((235 * shade).toInt(), (235 * shade).toInt(), (235 * shade).toInt())
            }
        }

        val shadowPaperBefore = luma(pixels[148 * w + 148])
        DocFilterPipeline.apply(pixels, w, h, filterCode = 5, brightness = 0f, contrast = 0f, sharpness = 20f)

        // 1. Shadowed neutral white paper gets cleanly leveled up
        val shadowPaperAfter = luma(pixels[148 * w + 148])
        assertTrue("Shadow paper should lift significantly ($shadowPaperBefore -> $shadowPaperAfter)", shadowPaperAfter > 238f)

        // 2. Mint-green header stays distinctly green (not bleached white or blotchy!)
        val mintPx = pixels[24 * w + 80]
        assertTrue("Mint header must stay greener than red/blue: R=${chR(mintPx)} G=${chG(mintPx)} B=${chB(mintPx)}",
            chG(mintPx) - chR(mintPx) >= 25 && chG(mintPx) - chB(mintPx) >= 15)

        // 3. Faint pink watermark preserves its red-over-green tint instead of getting erased
        val pinkPx = pixels[88 * w + 80]
        assertTrue("Pink watermark must remain visibly tinted: R=${chR(pinkPx)} G=${chG(pinkPx)} B=${chB(pinkPx)}",
            chR(pinkPx) - chG(pinkPx) >= 12)

        // 4. Ink stays dark and crisp
        val inkPx = pixels[124 * w + 65]
        assertTrue("Ink stroke must remain dark, got luma=${luma(inkPx)}", luma(inkPx) < 70f)
    }

    @Test
    fun printerProReducesNoiseWithoutGlitterOnFlatNoisyPaper() {
        val w = 120; val h = 120
        val rng = Random(42L)
        val pixels = IntArray(w * h) {
            val n = rng.nextInt(15) - 7 // ±7 sensor grain on flat paper
            val v = (224 + n).coerceIn(0, 255)
            argb(v, v, v)
        }
        val varBefore = laplacianVariance(pixels, w, h, 10, 10, w - 10, h - 10)
        DocFilterPipeline.apply(pixels, w, h, filterCode = 5, brightness = 0f, contrast = 0f, sharpness = 24f)
        val varAfter = laplacianVariance(pixels, w, h, 10, 10, w - 10, h - 10)
        assertTrue(
            "Printer Pro must suppress paper grain rather than amplify glitter (before=$varBefore, after=$varAfter)",
            varAfter < varBefore
        )
    }

    @Test
    fun grayscaleAndOcrProducePureMonochrome() {
        val w = 64; val h = 64
        for (code in listOf(3, 6)) {
            val pixels = IntArray(w * h) { i ->
                val x = i % w
                if (x < 32) argb(180, 90, 60) else argb(230, 232, 235)
            }
            DocFilterPipeline.apply(pixels, w, h, filterCode = code, brightness = 0f, contrast = 0f, sharpness = 20f)
            val c = pixels[32 * w + 16]
            assertTrue("Filter $code must be monochrome (R=${chR(c)} G=${chG(c)} B=${chB(c)})",
                abs(chR(c) - chG(c)) <= 1 && abs(chG(c) - chB(c)) <= 1)
        }
    }

    @Test
    fun bwRemovesIsolatedSinglePixelSpeck() {
        val w = 80; val h = 80
        val pixels = IntArray(w * h) { argb(248, 248, 248) }
        // Single isolated noise pixel
        pixels[40 * w + 40] = argb(20, 20, 20)
        // Real dark text block nearby
        for (y in 12..22) {
            for (x in 12..50) pixels[y * w + x] = argb(20, 20, 20)
        }
        DocFilterPipeline.apply(pixels, w, h, filterCode = 2, brightness = 0f, contrast = 0f, sharpness = 0f)
        assertTrue("Isolated dust speck should be cleaned", chR(pixels[40 * w + 40]) > 235)
        assertTrue("Real text stroke must survive", chR(pixels[17 * w + 30]) < 80)
    }
}
