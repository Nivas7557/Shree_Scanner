package com.lumenscan.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.lumenscan.app.model.CustomThemePreset
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin HSV & WCAG contrast math for building zero-eye-strain,
 * high-contrast multi-gradient palettes from user-created DIY color wheel picks.
 */
object ThemePaletteEngine {

    fun hsvToColor(hueDeg: Float, saturation: Float, value: Float, alpha: Float = 1f): Color {
        val h = ((hueDeg % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }

    fun colorToHsv(color: Color): FloatArray {
        val r = color.red
        val g = color.green
        val b = color.blue
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val h = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (maxC < 1e-5f) 0f else delta / maxC
        return floatArrayOf(h, s, maxC)
    }

    fun contrastRatio(foreground: Color, background: Color): Float {
        val l1 = foreground.luminance()
        val l2 = background.luminance()
        val bright = max(l1, l2)
        val dark = min(l1, l2)
        return (bright + 0.05f) / (dark + 0.05f)
    }

    fun bestOnColor(background: Color): Color {
        val darkInk = Color(0xFF141820)
        val lightInk = Color(0xFFFDFDFE)
        return if (contrastRatio(darkInk, background) >= contrastRatio(lightInk, background)) darkInk else lightInk
    }

    fun deriveAccentDeep(primary: Color, darkTheme: Boolean): Color {
        val hsv = colorToHsv(primary)
        return if (darkTheme) {
            hsvToColor(hsv[0], (hsv[1] * 0.92f).coerceIn(0.45f, 0.92f), hsv[2].coerceIn(0.42f, 0.62f))
        } else {
            hsvToColor(hsv[0], (hsv[1] * 1.05f).coerceIn(0.55f, 0.95f), hsv[2].coerceIn(0.38f, 0.56f))
        }
    }

    fun deriveAccentReadable(primary: Color, darkTheme: Boolean): Color {
        val hsv = colorToHsv(primary)
        return if (darkTheme) {
            hsvToColor(hsv[0], (hsv[1] * 0.72f).coerceIn(0.32f, 0.78f), 0.92f)
        } else {
            hsvToColor(hsv[0], (hsv[1] * 0.95f).coerceIn(0.48f, 0.92f), hsv[2].coerceIn(0.46f, 0.68f))
        }
    }

    fun suggestThemeName(primaryHue: Float): String {
        val h = ((primaryHue % 360f) + 360f) % 360f
        return when {
            h < 18f -> "Coral Silk"
            h < 42f -> "Amber Mist"
            h < 68f -> "Honey Dew"
            h < 110f -> "Sage Leaf"
            h < 155f -> "Jade Breeze"
            h < 192f -> "Seafoam Sky"
            h < 228f -> "Azure Calm"
            h < 262f -> "Twilight Blue"
            h < 298f -> "Wisteria Dusk"
            h < 332f -> "Orchid Blush"
            else -> "Berry Velvet"
        }
    }

    fun resolveCustomGlossPalette(
        preset: CustomThemePreset,
        darkTheme: Boolean,
        gradientThemes: Boolean
    ): GlossPalette {
        val pRaw = Color(preset.primaryArgb.toInt())
        val sRaw = Color(preset.secondaryArgb.toInt())
        val tRaw = Color(preset.tertiaryArgb.toInt())
        val softness = preset.softness.coerceIn(0.15f, 0.90f)

        val pHsv = colorToHsv(pRaw)
        val sHsv = colorToHsv(sRaw)
        val tHsv = colorToHsv(tRaw)

        val accent = deriveAccentReadable(pRaw, darkTheme)
        val accentDeep = deriveAccentDeep(pRaw, darkTheme)
        val secondary = if (darkTheme) {
            hsvToColor(sHsv[0], (sHsv[1] * 0.68f).coerceIn(0.28f, 0.75f), 0.88f)
        } else {
            hsvToColor(sHsv[0], (sHsv[1] * 0.88f).coerceIn(0.42f, 0.86f), sHsv[2].coerceIn(0.44f, 0.70f))
        }
        val tertiary = if (darkTheme) {
            hsvToColor(tHsv[0], (tHsv[1] * 0.66f).coerceIn(0.28f, 0.74f), 0.88f)
        } else {
            hsvToColor(tHsv[0], (tHsv[1] * 0.85f).coerceIn(0.38f, 0.84f), tHsv[2].coerceIn(0.48f, 0.74f))
        }

        val softFactor = (1f - softness) // 0.10 (ultra soft) .. 0.85 (richer chroma)

        return if (!gradientThemes) {
            if (darkTheme) {
                val bg = hsvToColor(pHsv[0], 0.22f + softFactor * 0.10f, 0.10f)
                val surf = hsvToColor(pHsv[0], 0.20f + softFactor * 0.08f, 0.15f)
                val surfVar = hsvToColor(pHsv[0], 0.22f + softFactor * 0.08f, 0.21f)
                val rim = hsvToColor(pHsv[0], 0.22f, 0.30f)
                GlossPalette(
                    accent = accent,
                    accentDeep = accentDeep,
                    secondaryGlow = secondary,
                    tertiaryGlow = tertiary,
                    bgBase = bg,
                    bgMid1 = bg,
                    bgMid2 = bg,
                    bgEnd = bg,
                    surfaceBase = surf,
                    surfaceVariant = surfVar,
                    panelTop = surf,
                    panelBottom = surf,
                    specularTop = Color.Transparent,
                    rimTop = rim,
                    rimBottom = rim,
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    ambientQuaternary = Color.Transparent,
                    chromeBgTop = lerp(bg, surf, 0.55f),
                    chromeBgBottom = lerp(bg, surf, 0.55f),
                    navPillFill = accent.copy(alpha = 0.22f),
                    navPillBorder = accent.copy(alpha = 0.65f),
                    onBgInk = hsvToColor(pHsv[0], 0.08f, 0.96f),
                    onVariantInk = hsvToColor(pHsv[0], 0.14f, 0.78f)
                )
            } else {
                val bg = hsvToColor(pHsv[0], 0.05f + softFactor * 0.06f, 0.96f)
                val surf = hsvToColor(pHsv[0], 0.03f + softFactor * 0.04f, 0.99f)
                val surfVar = hsvToColor(pHsv[0], 0.10f + softFactor * 0.06f, 0.92f)
                val rim = hsvToColor(pHsv[0], 0.16f, 0.84f)
                GlossPalette(
                    accent = accent,
                    accentDeep = accentDeep,
                    secondaryGlow = secondary,
                    tertiaryGlow = tertiary,
                    bgBase = bg,
                    bgMid1 = bg,
                    bgMid2 = bg,
                    bgEnd = bg,
                    surfaceBase = surf,
                    surfaceVariant = surfVar,
                    panelTop = surf,
                    panelBottom = surf,
                    specularTop = Color.Transparent,
                    rimTop = rim,
                    rimBottom = rim,
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    ambientQuaternary = Color.Transparent,
                    chromeBgTop = lerp(bg, surf, 0.65f),
                    chromeBgBottom = lerp(bg, surf, 0.65f),
                    navPillFill = accent.copy(alpha = 0.16f),
                    navPillBorder = accent.copy(alpha = 0.60f),
                    onBgInk = hsvToColor(pHsv[0], 0.45f, 0.16f),
                    onVariantInk = hsvToColor(pHsv[0], 0.30f, 0.34f)
                )
            }
        } else if (darkTheme) {
            val bgBase = hsvToColor(pHsv[0], 0.34f + softFactor * 0.12f, 0.09f)
            val bgMid1 = hsvToColor(sHsv[0], 0.30f + softFactor * 0.14f, 0.13f)
            val bgMid2 = hsvToColor(tHsv[0], 0.28f + softFactor * 0.14f, 0.12f)
            val bgEnd = hsvToColor(pHsv[0], 0.32f + softFactor * 0.10f, 0.10f)
            val surf = hsvToColor(pHsv[0], 0.24f + softFactor * 0.08f, 0.15f)
            val surfVar = hsvToColor(pHsv[0], 0.26f + softFactor * 0.08f, 0.22f)
            val glowAlpha = 0.22f + softFactor * 0.16f
            GlossPalette(
                accent = accent,
                accentDeep = accentDeep,
                secondaryGlow = secondary,
                tertiaryGlow = tertiary,
                bgBase = bgBase,
                bgMid1 = bgMid1,
                bgMid2 = bgMid2,
                bgEnd = bgEnd,
                surfaceBase = surf,
                surfaceVariant = surfVar,
                panelTop = lerp(surf, surfVar, 0.55f).copy(alpha = 0.86f),
                panelBottom = lerp(bgBase, surf, 0.65f).copy(alpha = 0.88f),
                specularTop = accent.copy(alpha = 0.20f),
                rimTop = accent.copy(alpha = 0.36f),
                rimBottom = secondary.copy(alpha = 0.18f),
                ambientPrimary = pRaw.copy(alpha = glowAlpha),
                ambientSecondary = sRaw.copy(alpha = glowAlpha * 0.82f),
                ambientTertiary = tRaw.copy(alpha = glowAlpha * 0.68f),
                ambientQuaternary = lerp(accent, secondary, 0.5f).copy(alpha = glowAlpha * 0.56f),
                chromeBgTop = lerp(bgMid1, surf, 0.6f).copy(alpha = 0.90f),
                chromeBgBottom = bgBase.copy(alpha = 0.94f),
                navPillFill = accent.copy(alpha = 0.24f),
                navPillBorder = accent.copy(alpha = 0.56f),
                onBgInk = hsvToColor(pHsv[0], 0.08f, 0.96f),
                onVariantInk = hsvToColor(pHsv[0], 0.14f, 0.80f)
            )
        } else {
            val tintSat = 0.07f + softFactor * 0.09f
            val bgBase = hsvToColor(pHsv[0], tintSat, 0.97f)
            val bgMid1 = hsvToColor(sHsv[0], tintSat * 1.15f, 0.95f)
            val bgMid2 = hsvToColor(tHsv[0], tintSat * 1.10f, 0.96f)
            val bgEnd = hsvToColor(pHsv[0], tintSat * 0.92f, 0.95f)
            val surf = hsvToColor(pHsv[0], tintSat * 0.50f, 0.99f)
            val surfVar = hsvToColor(pHsv[0], tintSat * 1.45f, 0.91f)
            val glowAlpha = 0.16f + softFactor * 0.16f
            GlossPalette(
                accent = accent,
                accentDeep = accentDeep,
                secondaryGlow = secondary,
                tertiaryGlow = tertiary,
                bgBase = bgBase,
                bgMid1 = bgMid1,
                bgMid2 = bgMid2,
                bgEnd = bgEnd,
                surfaceBase = surf,
                surfaceVariant = surfVar,
                panelTop = surf.copy(alpha = 0.90f),
                panelBottom = lerp(surf, bgMid1, 0.45f).copy(alpha = 0.82f),
                specularTop = Color.White.copy(alpha = 0.62f),
                rimTop = Color.White.copy(alpha = 0.82f),
                rimBottom = accent.copy(alpha = 0.22f),
                ambientPrimary = pRaw.copy(alpha = glowAlpha),
                ambientSecondary = sRaw.copy(alpha = glowAlpha * 0.84f),
                ambientTertiary = tRaw.copy(alpha = glowAlpha * 0.72f),
                ambientQuaternary = lerp(secondary, tertiary, 0.5f).copy(alpha = glowAlpha * 0.62f),
                chromeBgTop = lerp(bgBase, Color.White, 0.48f).copy(alpha = 0.92f),
                chromeBgBottom = bgMid1.copy(alpha = 0.88f),
                navPillFill = accent.copy(alpha = 0.16f),
                navPillBorder = accent.copy(alpha = 0.52f),
                onBgInk = hsvToColor(pHsv[0], 0.48f, 0.15f),
                onVariantInk = hsvToColor(pHsv[0], 0.30f, 0.32f)
            )
        }
    }
}
