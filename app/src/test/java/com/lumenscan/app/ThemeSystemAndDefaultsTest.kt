package com.lumenscan.app

import com.lumenscan.app.model.CustomThemePreset
import com.lumenscan.app.model.GlossThemeStyle
import com.lumenscan.app.ui.theme.ThemePaletteEngine
import com.lumenscan.app.ui.theme.resolveGlossPalette
import com.lumenscan.app.utils.AppDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSystemAndDefaultsTest {

    @Test
    fun builtInThemes_hasExactlyEightZeroEyeStrainHighContrastThemes() {
        assertEquals(8, GlossThemeStyle.entries.size)
        for (style in GlossThemeStyle.entries) {
            for (dark in listOf(false, true)) {
                for (grad in listOf(false, true)) {
                    val palette = resolveGlossPalette(style, dark, grad)
                    val ratio = ThemePaletteEngine.contrastRatio(palette.onBgInk, palette.bgBase)
                    assertTrue(
                        "Contrast too low for $style dark=$dark grad=$grad: $ratio",
                        ratio >= 7.0f
                    )
                    val secondaryRatio = ThemePaletteEngine.contrastRatio(palette.onVariantInk, palette.bgBase)
                    assertTrue(
                        "Secondary contrast too low for $style dark=$dark grad=$grad: $secondaryRatio",
                        secondaryRatio >= 4.5f
                    )
                }
            }
        }
    }

    @Test
    fun customThemeGenerator_maintainsReadableContrastForArbitraryHues() {
        val sample = CustomThemePreset(
            slotIndex = 0,
            name = "Ocean Peach",
            primaryArgb = 0xFF0D9488L,
            secondaryArgb = 0xFFF59E0BL,
            tertiaryArgb = 0xFFEC4899L,
            softness = 0.55f
        )
        for (dark in listOf(false, true)) {
            val palette = ThemePaletteEngine.resolveCustomGlossPalette(sample, dark, gradientThemes = true)
            val ratio = ThemePaletteEngine.contrastRatio(palette.onBgInk, palette.bgBase)
            assertTrue("Custom contrast too low for dark=$dark: $ratio", ratio >= 7.0f)
        }
    }

    @Test
    fun appDefaults_parsesPackedCustomThemeString() {
        val parsed = AppDefaults.parsePackedCustomTheme(1, "Sunset Mint|#0D9488|#F59E0B|#EC4899|0.62")
        assertNotNull(parsed)
        assertEquals(1, parsed!!.slotIndex)
        assertEquals("Sunset Mint", parsed.name)
        assertEquals(0xFF0D9488L, parsed.primaryArgb)
        assertEquals(0.62f, parsed.softness, 0.001f)
    }
}
