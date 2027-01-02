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

    @Test
    fun combinedWavyAndBowedReceipt_arapMeshSolvesBothAndStaysStrictlyMonotonic() {
        val w = 360
        val h = 250
        val px = renderColoredReceipt(
            w = w,
            h = h,
            hWaveFn = { u -> 6.5f * sin((u - 0.10f) * 2.1f * Math.PI.toFloat()) },
            vBowFn = { v -> 7.0f * sin(Math.PI.toFloat() * v) }
        )
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertTrue("Expected combined wavy+bowed receipt to activate ARAP mesh", field.active)
        assertTrue("Expected 21x25 ARAP mesh dimensions", field.gridW == 21 && field.gridH == 25)

        val dyDip = field.sampleDy(0.32f, 0.34f)
        val dyPeak = field.sampleDy(0.76f, 0.34f)
        assertTrue("Expected horizontal S-wave straightening ($dyDip vs $dyPeak)", dyDip - dyPeak > 0.018f)

        val dxMid = field.sampleDx(0.06f, 0.50f)
        val dxOuter = (field.sampleDx(0.06f, 0.0f) + field.sampleDx(0.06f, 1.0f)) * 0.5f
        assertTrue("Expected vertical bow straightening ($dxMid vs $dxOuter)", dxMid - dxOuter > 0.008f)

        // Verify strict UV monotonicity everywhere on the 21x25 mesh (zero fold-over/tearing)
        val gw = field.gridW
        val gh = field.gridH
        for (gy in 0 until gh) {
            for (gx in 1 until gw) {
                val uPrev = (gx - 1).toFloat() / (gw - 1) + field.dx[gy * gw + (gx - 1)]
                val uCur = gx.toFloat() / (gw - 1) + field.dx[gy * gw + gx]
                assertTrue("Horizontal mesh fold-over at ($gx,$gy): $uPrev >= $uCur", uCur > uPrev)
            }
        }
        for (gx in 0 until gw) {
            for (gy in 1 until gh) {
                val vPrev = (gy - 1).toFloat() / (gh - 1) + field.dy[(gy - 1) * gw + gx]
                val vCur = gy.toFloat() / (gh - 1) + field.dy[gy * gw + gx]
                assertTrue("Vertical mesh fold-over at ($gx,$gy): $vPrev >= $vCur", vCur > vPrev)
            }
        }
    }

    @Test
    fun outerBorderWave_arapPropagatesSmoothlyAcrossBlankInterior() {
        val w = 340
        val h = 240
        val px = IntArray(w * h) { white }
        val greenBorder = 0xFF1F8A4C.toInt()
        for (x in 12 until w - 12) {
            val u = x.toFloat() / (w - 1)
            val wy = 7.0f * sin(Math.PI.toFloat() * u)
            for (vFrac in listOf(0.07f, 0.92f)) {
                val y = (vFrac * h + wy).roundToInt()
                for (t in 0..2) {
                    if (y + t in 1 until h - 1) px[(y + t) * w + x] = greenBorder
                }
            }
        }
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertTrue("Expected outer border wave to activate ARAP propagation", field.active)
        val centerMidDy = field.sampleDy(0.50f, 0.50f)
        val edgeMidDy = (field.sampleDy(0.08f, 0.50f) + field.sampleDy(0.92f, 0.50f)) * 0.5f
        assertTrue(
            "Expected ARAP to propagate outer bow smoothly across blank interior ($centerMidDy vs $edgeMidDy)",
            centerMidDy - edgeMidDy > 0.010f
        )
    }

    private fun renderWordParagraph(
        w: Int,
        h: Int,
        bowAmpPx: Float
    ): IntArray {
        val px = IntArray(w * h) { white }
        val rowYs = (28 until h - 28 step 32).toList()
        val wordWidths = intArrayOf(18, 22, 14, 24, 16, 20, 15, 21)
        val wordGap = 11
        for (baseY in rowYs) {
            var x = 18
            var wi = 0
            while (x + 18 < w - 18) {
                val ww = wordWidths[wi % wordWidths.size]
                val endX = (x + ww).coerceAtMost(w - 18)
                for (pxX in x until endX) {
                    val u = pxX.toFloat() / (w - 1)
                    val wy = bowAmpPx * sin(Math.PI.toFloat() * u)
                    val y0 = (baseY + wy).roundToInt()
                    for (t in 0..4) {
                        val yy = y0 + t
                        if (yy in 2 until h - 2) {
                            px[yy * w + pxX] = ink
                        }
                    }
                }
                x = endX + wordGap
                wi++
            }
        }
        return px
    }

    @Test
    fun borderlessCurvedWordParagraph_wordBoxTracerActivatesAndStraightens() {
        val w = 320
        val h = 260
        val px = renderWordParagraph(w = w, h = h, bowAmpPx = 6.5f)
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertTrue("Expected borderless curved word paragraph to activate Word-Box spline tracer", field.active)
        val centerDy = field.sampleDy(0.50f, 0.50f)
        val edgeDy = (field.sampleDy(0.08f, 0.50f) + field.sampleDy(0.92f, 0.50f)) * 0.5f
        assertTrue(
            "Expected center word baseline offset ($centerDy) to exceed edge offset ($edgeDy)",
            centerDy - edgeDy > 0.010f
        )
    }

    @Test
    fun borderlessFlatWordParagraph_staysInactive() {
        val w = 320
        val h = 260
        val px = renderWordParagraph(w = w, h = h, bowAmpPx = 0f)
        val field = MicroDewarpField.estimateFromPreview(px, w, h, maxShiftFrac = 0.062f, gainThreshold = 1.12f)
        assertFalse("Expected flat borderless word paragraph to stay inactive", field.active)
    }

    @Test
    fun estimateMetricOutputSize_recoversTrueAspectUnder3DPerspectiveTilt() {
        // Simulate a 3:4 upright page tilted ~35 deg away at the top edge under pinhole camera f=1100
        val sw = 1000f
        val sh = 1000f
        val f = 1100.0
        val halfW = 300.0
        val halfH = 400.0
        val tiltRad = Math.toRadians(35.0)
        val sinT = sin(tiltRad)
        val cosT = kotlin.math.cos(tiltRad)

        fun project(x3: Double, y3: Double): Pair<Float, Float> {
            val z3 = f - y3 * sinT
            val py3 = y3 * cosT
            val u = ((x3 * f / z3) + sw * 0.5) / sw
            val v = ((py3 * f / z3) + sh * 0.5) / sh
            return u.toFloat() to v.toFloat()
        }

        val (tlX, tlY) = project(-halfW, -halfH)
        val (trX, trY) = project(+halfW, -halfH)
        val (brX, brY) = project(+halfW, +halfH)
        val (blX, blY) = project(-halfW, +halfH)

        val (outW, outH) = MicroDewarpField.estimateMetricOutputSize(
            tlX = tlX, tlY = tlY,
            trX = trX, trY = trY,
            brX = brX, brY = brY,
            blX = blX, blY = blY,
            srcWidth = sw,
            srcHeight = sh,
            maxOutputDim = 2000
        )

        val topW = kotlin.math.hypot((trX - tlX) * sw, (trY - tlY) * sh)
        val botW = kotlin.math.hypot((brX - blX) * sw, (brY - blY) * sh)
        val leftH = kotlin.math.hypot((blX - tlX) * sw, (blY - tlY) * sh)
        val rightH = kotlin.math.hypot((brX - trX) * sw, (brY - trY) * sh)
        val naiveAspect = ((topW + botW) * 0.5f) / ((leftH + rightH) * 0.5f)
        val recoveredAspect = outW.toFloat() / outH.toFloat()
        val trueAspect = (halfW / halfH).toFloat() // 0.75

        assertTrue("Expected output within maxOutputDim: $outW x $outH", kotlin.math.max(outW, outH) <= 2000)
        assertTrue(
            "Expected recovered 3D metric aspect ($recoveredAspect) closer to true ($trueAspect) than naive 2D ($naiveAspect)",
            abs(recoveredAspect - trueAspect) < abs(naiveAspect - trueAspect) * 0.55f
        )
    }

    @Test
    fun estimateMetricOutputSize_preservesFrontoParallelAspect() {
        val sw = 1200f
        val sh = 1600f
        val (outW, outH) = MicroDewarpField.estimateMetricOutputSize(
            tlX = 0.10f, tlY = 0.10f,
            trX = 0.90f, trY = 0.10f,
            brX = 0.90f, brY = 0.90f,
            blX = 0.10f, blY = 0.90f,
            srcWidth = sw,
            srcHeight = sh,
            maxOutputDim = 2000
        )
        val aspect = outW.toFloat() / outH.toFloat()
        assertTrue("Expected fronto-parallel 3:4 aspect preserved ($aspect)", abs(aspect - 0.75f) < 0.01f)
    }
}

