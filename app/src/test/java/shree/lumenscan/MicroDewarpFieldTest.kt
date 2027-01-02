package shree.lumenscan

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import shree.lumenscan.nativebridge.MicroDewarpField

class MicroDewarpFieldTest {

    private val white = 0xFFFFFFFF.toInt()
    private val ink = 0xFF181818.toInt()

    private fun renderLines(
        w: Int,
        h: Int,
        bowAmpPx: Float
    ): IntArray {
        val px = IntArray(w * h) { white }
        val rowYs = (24 until h - 24 step 26).toList()
        for (x in 16 until w - 16) {
            val u = x.toFloat() / (w - 1)
            val bow = bowAmpPx * sin(Math.PI.toFloat() * u)
            for (baseY in rowYs) {
                val y = (baseY + bow).roundToInt()
                if (y in 1 until h - 1) {
                    px[y * w + x] = ink
                    px[(y + 1) * w + x] = ink
                }
            }
        }
        return px
    }

    @Test
    fun flatStraightDocument_staysInactiveUnderTier0Gate() {
        val px = renderLines(w = 280, h = 380, bowAmpPx = 0f)
        val field = MicroDewarpField.estimateFromPreview(px, 280, 380)
        assertFalse("Expected flat ruled document to stay inactive", field.active)
    }

    @Test
    fun gentleBowedDocument_activatesClampedMicroDewarpField() {
        val w = 280
        val h = 380
        val px = renderLines(w = w, h = h, bowAmpPx = 12f)
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.055f, gainThreshold = 1.12f)
        assertTrue("Expected gently bowed lines to activate MicroDewarpField", field.active)
        assertTrue("Displacement must remain clamped", field.maxDisplacementPct <= 5.6f)
        val centerDy = field.sampleDy(0.5f, 0.5f)
        val edgeDy = (field.sampleDy(0.12f, 0.5f) + field.sampleDy(0.88f, 0.5f)) * 0.5f
        assertTrue(
            "Expected center bow dy ($centerDy) to be higher than edge dy ($edgeDy)",
            centerDy - edgeDy > 0.008f && abs(centerDy) < 0.06f
        )
    }

    @Test
    fun estimateNoiseSigma_distinguishesCleanFromNoisySheet() {
        val w = 64
        val h = 64
        val clean = FloatArray(w * h) { 235f }
        val noisy = FloatArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val ripple = if ((x + y) % 2 == 0) 9f else -9f
            (225f + ripple).coerceIn(0f, 255f)
        }
        val cleanSigma = MicroDewarpField.estimateNoiseSigma(clean, w, h)
        val noisySigma = MicroDewarpField.estimateNoiseSigma(noisy, w, h)
        assertTrue("Clean sheet sigma ($cleanSigma) should stay low", cleanSigma <= 2.2f)
        assertTrue("Noisy sheet sigma ($noisySigma) should exceed clean ($cleanSigma)", noisySigma > cleanSigma * 2.5f)
    }

    @Test
    fun regularizeDifferentialSkewBands_straightensTiltedBandWithoutOverSkewingFlatBand() {
        val raw = floatArrayOf(2.4f, 0.0f, 0.0f, 0.0f, 0.0f)
        val conf = floatArrayOf(1.0f, 0.9f, 0.9f, 0.9f, 0.9f)
        val reg = MicroDewarpField.regularizeDifferentialSkewBands(raw, conf, maxDeg = 3.0f, smoothnessLambda = 0.65f)
        assertTrue("Tilted top band (${reg[0]}) should retain significant correction", reg[0] > 0.7f)
        assertTrue("Flat bottom band (${reg[4]}) should remain near zero without over-skew", abs(reg[4]) < 0.25f)
        assertTrue("Correction should decay monotonically from tilted top to flat bottom", reg[0] > reg[1] && reg[1] >= reg[4])
    }

    @Test
    fun buildIsometricArcLengthLut_identityOnFlatAndMonotonicOnCurved() {
        val samples = 64
        val flatZ = FloatArray(samples) { 0f }
        val flatLut = MicroDewarpField.buildIsometricArcLengthLut(flatZ, samples, depthGain = 1.6f)
        for (i in 0 until samples) {
            val expected = i.toFloat() / (samples - 1)
            assertTrue("Flat LUT at $i should be identity ($expected vs ${flatLut[i]})", abs(flatLut[i] - expected) < 1e-4f)
        }

        val curvedZ = FloatArray(samples) { i ->
            val u = i.toFloat() / (samples - 1)
            0.22f * sin(Math.PI.toFloat() * u)
        }
        val curvedLut = MicroDewarpField.buildIsometricArcLengthLut(curvedZ, samples, depthGain = 1.6f)
        assertTrue("Start endpoint must stay locked at 0", abs(curvedLut.first()) < 1e-5f)
        assertTrue("End endpoint must stay locked at 1", abs(curvedLut.last() - 1f) < 1e-5f)
        for (i in 1 until samples) {
            assertTrue("Arc-length LUT must remain strictly monotonic at $i", curvedLut[i] > curvedLut[i - 1])
        }
    }

    @Test
    fun buildDepthScaleVLut_flatIsOneAndCurvedIsBounded() {
        val samples = 32
        val flatZ = FloatArray(samples) { 0f }
        val flatScale = MicroDewarpField.buildDepthScaleVLut(flatZ, samples, perspectiveStrength = 0.22f)
        for (v in flatScale) {
            assertTrue("Flat page depth scale must remain 1.0 ($v)", abs(v - 1f) < 1e-4f)
        }

        val curvedZ = FloatArray(samples) { i ->
            val u = i.toFloat() / (samples - 1)
            0.40f * sin(Math.PI.toFloat() * u)
        }
        val curvedScale = MicroDewarpField.buildDepthScaleVLut(curvedZ, samples, perspectiveStrength = 0.22f)
        for (v in curvedScale) {
            assertTrue("Depth scale must stay clamped inside [0.94, 1.06] ($v)", v in 0.94f..1.06f)
        }
        assertTrue(
            "Raised center (${curvedScale[samples / 2]}) should differ from depressed edge (${curvedScale.first()})",
            curvedScale[samples / 2] > curvedScale.first() + 0.02f
        )
    }

    @Test
    fun computeHighFreqInkGate_rejectsSmoothShadowAndAcceptsSharpStroke() {
        val shadowCornerGate = MicroDewarpField.computeHighFreqInkGate(
            strokeDeficit = 28f,
            localGradMag = 1.5f,
            noiseSigma = 2.0f
        )
        val sharpInkGate = MicroDewarpField.computeHighFreqInkGate(
            strokeDeficit = 42f,
            localGradMag = 48f,
            noiseSigma = 2.0f
        )
        assertTrue("Smooth dark shadow corner ($shadowCornerGate) must not be amplified as ink", shadowCornerGate < 0.05f)
        assertTrue("Sharp ink stroke edge ($sharpInkGate) must receive strong HF boost", sharpInkGate > 0.7f)
    }

    private fun renderColoredReceipt(
        w: Int,
        h: Int,
        hWaveFn: (Float) -> Float,
        vBowFn: (Float) -> Float
    ): IntArray {
        val px = IntArray(w * h) { white }
        val greenBorder = 0xFF1F8A4C.toInt()
        val redBorder = 0xFFD94A2B.toInt()
        val borderRows = listOf(0.06f to greenBorder, 0.34f to redBorder, 0.74f to redBorder, 0.93f to greenBorder)
        for (x in 14 until w - 14) {
            val u = x.toFloat() / (w - 1)
            val wy = hWaveFn(u)
            for ((vFrac, color) in borderRows) {
                val y = (vFrac * h + wy).roundToInt()
                for (t in 0..2) {
                    if (y + t in 1 until h - 1) px[(y + t) * w + x] = color
                }
            }
        }
        val borderCols = listOf(0.06f, 0.94f)
        for (y in 20 until h - 20) {
            val v = y.toFloat() / (h - 1)
            val bx = vBowFn(v)
            for (uFrac in borderCols) {
                val x = (uFrac * w + bx).roundToInt()
                for (t in 0..2) {
                    if (x + t in 1 until w - 1) px[y * w + (x + t)] = greenBorder
                }
            }
        }
        return px
    }

    @Test
    fun wavyColoredBorderReceipt_flattensTopMiddleAndBottomWaves() {
        val w = 360
        val h = 240
        // Asymmetric dip-peak-dip wave resembling the weigh-bridge receipt (sags at u≈0.28, peaks at u≈0.68)
        val px = renderColoredReceipt(
            w = w,
            h = h,
            hWaveFn = { u -> 6.5f * sin((u - 0.10f) * 2.1f * Math.PI.toFloat()) },
            vBowFn = { 0f }
        )
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertTrue("Expected wavy colored-border receipt to activate ruling curve dewarp", field.active)
        val dyDip = field.sampleDy(0.32f, 0.34f)
        val dyPeak = field.sampleDy(0.76f, 0.34f)
        assertTrue(
            "Expected dip ($dyDip) > 0 and peak ($dyPeak) < 0 with clear wave span",
            dyDip > 0.006f && dyPeak < -0.006f && (dyDip - dyPeak) > 0.020f
        )
        val topSpan = abs(field.sampleDy(0.32f, 0.06f) - field.sampleDy(0.76f, 0.06f))
        val botSpan = abs(field.sampleDy(0.32f, 0.93f) - field.sampleDy(0.76f, 0.93f))
        assertTrue("Top border wave span ($topSpan) should be flattened end-to-end", topSpan > 0.015f)
        assertTrue("Bottom border wave span ($botSpan) should be flattened end-to-end", botSpan > 0.015f)
    }

    @Test
    fun bowedVerticalBorders_straightensHorizontalCurvature() {
        val w = 320
        val h = 260
        val px = renderColoredReceipt(
            w = w,
            h = h,
            hWaveFn = { 0f },
            vBowFn = { v -> 7.0f * sin(Math.PI.toFloat() * v) }
        )
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertTrue("Expected bowed vertical borders to activate horizontal straightening", field.active)
        val dxCenter = field.sampleDx(0.06f, 0.50f)
        val dxInnerEnds = (field.sampleDx(0.06f, 0.12f) + field.sampleDx(0.06f, 0.88f)) * 0.5f
        val dxOuterEnds = (field.sampleDx(0.06f, 0.0f) + field.sampleDx(0.06f, 1.0f)) * 0.5f
        assertTrue(
            "Expected center horizontal offset ($dxCenter) to exceed inner end average ($dxInnerEnds)",
            dxCenter - dxInnerEnds > 0.005f
        )
        assertTrue(
            "Expected full bow span from center ($dxCenter) to outer ends ($dxOuterEnds) to reflect 7px curvature",
            dxCenter - dxOuterEnds > 0.008f
        )
    }

    @Test
    fun flatRuledReceiptWithVerticalBorders_staysInactive() {
        val w = 340
        val h = 240
        val px = renderColoredReceipt(
            w = w,
            h = h,
            hWaveFn = { 0f },
            vBowFn = { 0f }
        )
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertFalse("Expected perfectly flat ruled receipt to stay inactive", field.active)
    }
}
