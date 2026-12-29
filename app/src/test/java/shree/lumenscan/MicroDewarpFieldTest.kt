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
}
