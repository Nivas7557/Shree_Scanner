package com.lumenscan.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.lumenscan.app.model.GlossThemeStyle

private val SeedLiquidSky = Color(0xFF38BDF8)
private val SeedLiquidSkyDeep = Color(0xFF0284C7)

/**
 * 100% Dynamic Theme Engine Accents — automatically track the active GlossThemeStyle
 * and Dark/Light mode across every screen, button, icon, chip, switch, and dialog from one place.
 */
val LumenSky: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalGlossPalette.current.accent

val LumenSkyDeep: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalGlossPalette.current.accentDeep

val LumenCyan = Color(0xFF22D3EE)
val LumenRose = Color(0xFFF43F5E)
val LumenEmerald = Color(0xFF10B981)
val LumenAmber = Color(0xFFF59E0B)
val LumenAmethyst = Color(0xFFA78BFA)
val LumenAmethystDeep = Color(0xFF7C3AED)

@Immutable
data class GlossPalette(
    val accent: Color,
    val accentDeep: Color,
    val secondaryGlow: Color,
    val tertiaryGlow: Color = secondaryGlow,
    val bgBase: Color,
    val surfaceBase: Color,
    val surfaceVariant: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val specularTop: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val ambientPrimary: Color,
    val ambientSecondary: Color,
    val ambientTertiary: Color = Color.Transparent,
    val chromeBgTop: Color,
    val chromeBgBottom: Color,
    val navPillFill: Color,
    val navPillBorder: Color
)

fun resolveGlossPalette(
    style: GlossThemeStyle,
    darkTheme: Boolean,
    gradientThemes: Boolean = true
): GlossPalette {
    return if (!gradientThemes) {
        if (darkTheme) {
            when (style) {
                GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                    accent = Color(0xFFFB7185),
                    accentDeep = Color(0xFFE11D48),
                    secondaryGlow = Color(0xFFF472B6),
                    tertiaryGlow = Color(0xFFA78BFA),
                    bgBase = Color(0xFF140813),
                    surfaceBase = Color(0xFF1E0E1F),
                    surfaceVariant = Color(0xFF2C152E),
                    panelTop = Color(0xFF1E0E1F),
                    panelBottom = Color(0xFF1E0E1F),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFF4A1F4C),
                    rimBottom = Color(0xFF4A1F4C),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFF1A0B1A),
                    chromeBgBottom = Color(0xFF1A0B1A),
                    navPillFill = Color(0x2BE11D48),
                    navPillBorder = Color(0xFFE11D48)
                )
                GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                    accent = Color(0xFF38BDF8),
                    accentDeep = Color(0xFF0284C7),
                    secondaryGlow = Color(0xFF38BDF8),
                    tertiaryGlow = Color(0xFF818CF8),
                    bgBase = Color(0xFF0F141D),
                    surfaceBase = Color(0xFF17202D),
                    surfaceVariant = Color(0xFF212D3E),
                    panelTop = Color(0xFF17202D),
                    panelBottom = Color(0xFF17202D),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFF2C3A4E),
                    rimBottom = Color(0xFF2C3A4E),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFF121924),
                    chromeBgBottom = Color(0xFF121924),
                    navPillFill = Color(0x2B38BDF8),
                    navPillBorder = Color(0xFF38BDF8)
                )
                GlossThemeStyle.NEON_CYBER -> GlossPalette(
                    accent = Color(0xFF22D3EE),
                    accentDeep = Color(0xFF0891B2),
                    secondaryGlow = Color(0xFF22D3EE),
                    tertiaryGlow = Color(0xFFA78BFA),
                    bgBase = Color(0xFF0B111C),
                    surfaceBase = Color(0xFF131D2D),
                    surfaceVariant = Color(0xFF1C2A40),
                    panelTop = Color(0xFF131D2D),
                    panelBottom = Color(0xFF131D2D),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFF243854),
                    rimBottom = Color(0xFF243854),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFF0E1624),
                    chromeBgBottom = Color(0xFF0E1624),
                    navPillFill = Color(0x2E22D3EE),
                    navPillBorder = Color(0xFF22D3EE)
                )
                GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                    accent = Color(0xFF34D399),
                    accentDeep = Color(0xFF059669),
                    secondaryGlow = Color(0xFF34D399),
                    tertiaryGlow = Color(0xFFFDE047),
                    bgBase = Color(0xFF0C1514),
                    surfaceBase = Color(0xFF14211F),
                    surfaceVariant = Color(0xFF1E302D),
                    panelTop = Color(0xFF14211F),
                    panelBottom = Color(0xFF14211F),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFF273F3B),
                    rimBottom = Color(0xFF273F3B),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFF0F1A18),
                    chromeBgBottom = Color(0xFF0F1A18),
                    navPillFill = Color(0x2B34D399),
                    navPillBorder = Color(0xFF34D399)
                )
            }
        } else {
            when (style) {
                GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                    accent = Color(0xFFE11D48),
                    accentDeep = Color(0xFFBE123C),
                    secondaryGlow = Color(0xFFDB2777),
                    tertiaryGlow = Color(0xFF9333EA),
                    bgBase = Color(0xFFFDF2F4),
                    surfaceBase = Color(0xFFFFF7F9),
                    surfaceVariant = Color(0xFFFCE4EB),
                    panelTop = Color(0xFFFFF7F9),
                    panelBottom = Color(0xFFFFF7F9),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFFFBCFE8),
                    rimBottom = Color(0xFFFBCFE8),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFFFFF1F4),
                    chromeBgBottom = Color(0xFFFFF1F4),
                    navPillFill = Color(0x22E11D48),
                    navPillBorder = Color(0xFFE11D48)
                )
                GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                    accent = Color(0xFF0284C7),
                    accentDeep = Color(0xFF0369A1),
                    secondaryGlow = Color(0xFF0284C7),
                    tertiaryGlow = Color(0xFF6366F1),
                    bgBase = Color(0xFFEEF3F8),
                    surfaceBase = Color(0xFFFAFBFD),
                    surfaceVariant = Color(0xFFE1E9F2),
                    panelTop = Color(0xFFFAFBFD),
                    panelBottom = Color(0xFFFAFBFD),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFFCBD8E6),
                    rimBottom = Color(0xFFCBD8E6),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFFF6F9FC),
                    chromeBgBottom = Color(0xFFF6F9FC),
                    navPillFill = Color(0x220284C7),
                    navPillBorder = Color(0xFF0284C7)
                )
                GlossThemeStyle.NEON_CYBER -> GlossPalette(
                    accent = Color(0xFF0891B2),
                    accentDeep = Color(0xFF0E7490),
                    secondaryGlow = Color(0xFF0891B2),
                    tertiaryGlow = Color(0xFF7C3AED),
                    bgBase = Color(0xFFEBF5F8),
                    surfaceBase = Color(0xFFF9FCFD),
                    surfaceVariant = Color(0xFFDCECF2),
                    panelTop = Color(0xFFF9FCFD),
                    panelBottom = Color(0xFFF9FCFD),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFFC2DDE6),
                    rimBottom = Color(0xFFC2DDE6),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFFF4FAFC),
                    chromeBgBottom = Color(0xFFF4FAFC),
                    navPillFill = Color(0x220891B2),
                    navPillBorder = Color(0xFF0891B2)
                )
                GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                    accent = Color(0xFF059669),
                    accentDeep = Color(0xFF047857),
                    secondaryGlow = Color(0xFF059669),
                    tertiaryGlow = Color(0xFFEAB308),
                    bgBase = Color(0xFFECF5F1),
                    surfaceBase = Color(0xFFF9FCFA),
                    surfaceVariant = Color(0xFFDBEBE4),
                    panelTop = Color(0xFFF9FCFA),
                    panelBottom = Color(0xFFF9FCFA),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFFC2DDD1),
                    rimBottom = Color(0xFFC2DDD1),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFFF4FAF7),
                    chromeBgBottom = Color(0xFFF4FAF7),
                    navPillFill = Color(0x22059669),
                    navPillBorder = Color(0xFF059669)
                )
            }
        }
    } else if (darkTheme) {
        when (style) {
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = Color(0xFFFB7185),
                accentDeep = Color(0xFFE11D48),
                secondaryGlow = Color(0xFFF472B6),
                tertiaryGlow = Color(0xFFA78BFA),
                bgBase = Color(0xFF130814),
                surfaceBase = Color(0xFF1E0E20),
                surfaceVariant = Color(0xFF2E152E),
                panelTop = Color(0xE43A1B3D),
                panelBottom = Color(0xF218081A),
                specularTop = Color(0x38FDA4AF),
                rimTop = Color(0x7AF43F5E),
                rimBottom = Color(0x38C026D3),
                ambientPrimary = Color(0x42E11D48),
                ambientSecondary = Color(0x349333EA),
                ambientTertiary = Color(0x24FB7185),
                chromeBgTop = Color(0xEE2A1227),
                chromeBgBottom = Color(0xF8140613),
                navPillFill = Color(0x3DF43F5E),
                navPillBorder = Color(0x99F43F5E)
            )
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = Color(0xFF38BDF8),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF2DD4BF),
                tertiaryGlow = Color(0xFF818CF8),
                bgBase = Color(0xFF060C18),
                surfaceBase = Color(0xFF0F1B30),
                surfaceVariant = Color(0xFF172844),
                panelTop = Color(0xE01C2E4B),
                panelBottom = Color(0xEE0C1628),
                specularTop = Color(0x2EFFFFFF),
                rimTop = Color(0x527DD3FC),
                rimBottom = Color(0x1E2DD4BF),
                ambientPrimary = Color(0x360EA5E9),
                ambientSecondary = Color(0x262DD4BF),
                ambientTertiary = Color(0x24818CF8),
                chromeBgTop = Color(0xEA122038),
                chromeBgBottom = Color(0xF608101E),
                navPillFill = Color(0x3638BDF8),
                navPillBorder = Color(0x7A38BDF8)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF22D3EE),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF60A5FA),
                tertiaryGlow = Color(0xFFA78BFA),
                bgBase = Color(0xFF040916),
                surfaceBase = Color(0xFF0B162D),
                surfaceVariant = Color(0xFF122346),
                panelTop = Color(0xE413284D),
                panelBottom = Color(0xF2081226),
                specularTop = Color(0x3622D3EE),
                rimTop = Color(0x7A22D3EE),
                rimBottom = Color(0x2E3B82F6),
                ambientPrimary = Color(0x3D06B6D4),
                ambientSecondary = Color(0x2E3B82F6),
                ambientTertiary = Color(0x2A8B5CF6),
                chromeBgTop = Color(0xEE0D1E3D),
                chromeBgBottom = Color(0xF8060E1F),
                navPillFill = Color(0x3B22D3EE),
                navPillBorder = Color(0x9922D3EE)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF34D399),
                accentDeep = Color(0xFF059669),
                secondaryGlow = Color(0xFF2DD4BF),
                tertiaryGlow = Color(0xFFFDE047),
                bgBase = Color(0xFF04100F),
                surfaceBase = Color(0xFF0C201E),
                surfaceVariant = Color(0xFF14312E),
                panelTop = Color(0xDF163733),
                panelBottom = Color(0xEF091A18),
                specularTop = Color(0x306EE7B7),
                rimTop = Color(0x6034D399),
                rimBottom = Color(0x202DD4BF),
                ambientPrimary = Color(0x3810B981),
                ambientSecondary = Color(0x2814B8A6),
                ambientTertiary = Color(0x26FDE047),
                chromeBgTop = Color(0xEA102825),
                chromeBgBottom = Color(0xF6061412),
                navPillFill = Color(0x3634D399),
                navPillBorder = Color(0x8034D399)
            )
        }
    } else {
        // Fresh, airy frosted light gradients with rich multi-stop atmospheric glows
        when (style) {
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = Color(0xFFE11D48), // Warm Rose Velvet ("feels loved")
                accentDeep = Color(0xFF9F1239), // Deep Crimson Velvet
                secondaryGlow = Color(0xFFDB2777), // Blush Orchid
                tertiaryGlow = Color(0xFF8B5CF6), // Velvet Amethyst
                bgBase = Color(0xFFFDF2F4), // Velvet Rose Silk
                surfaceBase = Color(0xFFFFF7F9),
                surfaceVariant = Color(0xFFFCE4EC),
                panelTop = Color(0xF9FFFBFD),
                panelBottom = Color(0xEDFCE7EF),
                specularTop = Color(0x65FFFFFF),
                rimTop = Color(0x99FDA4AF),
                rimBottom = Color(0x80C084FC),
                ambientPrimary = Color(0x4AFE8498), // Warm luminous rose aura
                ambientSecondary = Color(0x35C084FC), // Velvet purple ambient glow
                ambientTertiary = Color(0x28FDE047), // Soft champagne warmth
                chromeBgTop = Color(0xF7FDF2F5),
                chromeBgBottom = Color(0xF2FCE6EC),
                navPillFill = Color(0x2BE11D48),
                navPillBorder = Color(0x88E11D48)
            )
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = Color(0xFF0284C7),
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = Color(0xFF0D9488),
                tertiaryGlow = Color(0xFF6366F1),
                bgBase = Color(0xFFD6E6F4),
                surfaceBase = Color(0xFFE7F0F9),
                surfaceVariant = Color(0xFFC8DCF0),
                panelTop = Color(0xF2EFF6FC),
                panelBottom = Color(0xEAD8E7F5),
                specularTop = Color(0x4CFFFFFF),
                rimTop = Color(0x88FFFFFF),
                rimBottom = Color(0x786096C8),
                ambientPrimary = Color(0x3A38BDF8),
                ambientSecondary = Color(0x2B2DD4BF),
                ambientTertiary = Color(0x24818CF8),
                chromeBgTop = Color(0xF5E2EEF9),
                chromeBgBottom = Color(0xF0D2E4F4),
                navPillFill = Color(0x2E0284C7),
                navPillBorder = Color(0x800284C7)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF0891B2),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF2563EB),
                tertiaryGlow = Color(0xFF7C3AED),
                bgBase = Color(0xFFCFEBF4),
                surfaceBase = Color(0xFFE4F4FA),
                surfaceVariant = Color(0xFFBEE3F0),
                panelTop = Color(0xF2ECF8FC),
                panelBottom = Color(0xEAD2ECF6),
                specularTop = Color(0x4CFFFFFF),
                rimTop = Color(0x8822D3EE),
                rimBottom = Color(0x720284C7),
                ambientPrimary = Color(0x3C06B6D4),
                ambientSecondary = Color(0x2C3B82F6),
                ambientTertiary = Color(0x2A8B5CF6),
                chromeBgTop = Color(0xF5DCF0F8),
                chromeBgBottom = Color(0xF0CAE7F3),
                navPillFill = Color(0x3006B6D4),
                navPillBorder = Color(0x8C0891B2)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF059669),
                accentDeep = Color(0xFF047857),
                secondaryGlow = Color(0xFF0D9488),
                tertiaryGlow = Color(0xFFEAB308),
                bgBase = Color(0xFFD2ECE3),
                surfaceBase = Color(0xFFE6F5EF),
                surfaceVariant = Color(0xFFC0E3D7),
                panelTop = Color(0xF2EEF9F4),
                panelBottom = Color(0xEAD5ECE3),
                specularTop = Color(0x4CFFFFFF),
                rimTop = Color(0x8234D399),
                rimBottom = Color(0x6E059669),
                ambientPrimary = Color(0x3810B981),
                ambientSecondary = Color(0x2814B8A6),
                ambientTertiary = Color(0x28FACC15),
                chromeBgTop = Color(0xF5DFF1EA),
                chromeBgBottom = Color(0xF0CDE8DE),
                navPillFill = Color(0x2E059669),
                navPillBorder = Color(0x86059669)
            )
        }
    }
}

val LocalGlossStyle = staticCompositionLocalOf { GlossThemeStyle.ROYAL_AMETHYST }
val LocalGradientThemesEnabled = staticCompositionLocalOf { true }
val LocalGlossPalette = staticCompositionLocalOf {
    resolveGlossPalette(GlossThemeStyle.ROYAL_AMETHYST, false, true)
}

@Composable
fun LumenScanTheme(
    darkTheme: Boolean = false,
    glossStyle: GlossThemeStyle = GlossThemeStyle.ROYAL_AMETHYST,
    gradientThemes: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = resolveGlossPalette(glossStyle, darkTheme, gradientThemes)
    val animatedPrimary by animateColorAsState(palette.accent, tween(280), label = "themePrimary")
    val animatedSecondary by animateColorAsState(palette.secondaryGlow, tween(280), label = "themeSecondary")
    val animatedBg by animateColorAsState(palette.bgBase, tween(280), label = "themeBg")
    val animatedSurface by animateColorAsState(palette.surfaceBase, tween(280), label = "themeSurface")
    val animatedVariant by animateColorAsState(palette.surfaceVariant, tween(280), label = "themeVariant")

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = animatedPrimary,
            onPrimary = Color(0xFF04101B),
            secondary = animatedSecondary,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimary,
            background = animatedBg,
            onBackground = Color(0xFFF1F5F9),
            surface = animatedSurface,
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = animatedVariant,
            onSurfaceVariant = Color(0xFF9FB0C8),
            outline = Color(0x30FFFFFF),
            error = LumenRose
        )
    } else {
        lightColorScheme(
            primary = animatedPrimary,
            onPrimary = Color(0xFFF3F6FA),
            secondary = animatedSecondary,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimary,
            background = animatedBg,
            onBackground = Color(0xFF132030),
            surface = animatedSurface,
            onSurface = Color(0xFF132030),
            surfaceVariant = animatedVariant,
            onSurfaceVariant = Color(0xFF3B4D63),
            outline = Color(0xFF9FB1C5),
            error = LumenRose
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalGlossStyle provides glossStyle,
        LocalGradientThemesEnabled provides gradientThemes,
        LocalGlossPalette provides palette
    ) {
        MaterialTheme(
            colorScheme = colorScheme
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onBackground,
                content = content
            )
        }
    }
}

/**
 * Adaptive backdrop: silky multi-stop radial-lit gradient when Gradient Themes is enabled,
 * or a crisp distraction-free solid matte canvas when Gradient Themes is turned off.
 */
@Composable
fun LumenGlossBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val bgModifier = if (gradientEnabled) {
        modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.bgBase,
                        palette.chromeBgTop.copy(alpha = 0.88f),
                        palette.surfaceVariant,
                        palette.bgBase
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
            .drawBehind {
                // Primary ambient glow (top-right)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPrimary, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.06f),
                        radius = size.width * 0.95f
                    ),
                    radius = size.width * 0.95f,
                    center = Offset(size.width * 0.88f, size.height * 0.06f)
                )
                // Secondary ambient glow (bottom-left)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientSecondary, Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.92f),
                        radius = size.width * 0.90f
                    ),
                    radius = size.width * 0.90f,
                    center = Offset(size.width * 0.12f, size.height * 0.92f)
                )
                // Tertiary ambient atmospheric aura (center-right multi-gradient shimmer)
                if (palette.ambientTertiary != Color.Transparent) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.ambientTertiary, Color.Transparent),
                            center = Offset(size.width * 0.70f, size.height * 0.45f),
                            radius = size.width * 0.75f
                        ),
                        radius = size.width * 0.75f,
                        center = Offset(size.width * 0.70f, size.height * 0.45f)
                    )
                }
            }
    } else {
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    }

    Box(
        modifier = bgModifier,
        content = content
    )
}

/**
 * Adaptive surface panel: raised liquid-glass bevel in Gradient mode,
 * or crisp flat matte surface with a clean hairline border in Solid mode.
 */
@Composable
fun GlossPanel(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val panelShape = RoundedCornerShape(cornerRadius)
    val panelModifier = if (gradientEnabled) {
        modifier.raisedBevel(
            darkTheme = darkTheme,
            cornerRadius = cornerRadius,
            topColor = palette.panelTop,
            bottomColor = palette.panelBottom,
            accentRim = palette.rimTop,
            borderWidth = 0.95.dp,
            lipDepth = 2.dp
        )
    } else {
        modifier
            .clip(panelShape)
            .background(palette.surfaceBase)
            .border(width = 1.dp, color = palette.rimTop, shape = panelShape)
    }

    Box(modifier = panelModifier) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface
        ) {
            content()
        }
    }
}

/**
 * High-contrast smoked crystal-glass pill with a luminous glossy rim border,
 * designed to float screen action titles ("Adjust Crop", "Filter Studio", "Export Document")
 * cleanly above the bottom dock and stay 100% legible even over bright white scanned pages.
 */
@Composable
fun GlossyStagePill(
    title: String,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    accentOverride: Color? = null
) {
    val palette = LocalGlossPalette.current
    val accent = accentOverride ?: palette.accent
    val shape = RoundedCornerShape(50)
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.78f),
            accent.copy(alpha = 0.72f),
            Color.White.copy(alpha = 0.30f)
        )
    )
    // Smoked obsidian liquid glass ensures crisp contrast over both pure white paper & dark canvases
    val smokedGlassBg = Brush.verticalGradient(
        colors = if (darkTheme) {
            listOf(palette.chromeBgTop.copy(alpha = 0.90f), palette.chromeBgBottom.copy(alpha = 0.94f))
        } else {
            listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.86f))
        }
    )

    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = shape, clip = false)
            .clip(shape)
            .background(smokedGlassBg)
            .border(
                width = 1.2.dp,
                brush = rimBrush,
                shape = shape
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1
        )
    }
}

/**
 * Ergonomic thumb-zone smoked crystal-glass Back button sitting on the left of the stage title pill line
 * across Adjust Crop, Filter Studio, and Export Document.
 */
@Composable
fun GlossyThumbBackButton(
    onClick: () -> Unit,
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.78f),
            palette.accent.copy(alpha = 0.72f),
            Color.White.copy(alpha = 0.28f)
        )
    )
    val smokedBg = Brush.verticalGradient(
        colors = if (darkTheme) {
            listOf(palette.chromeBgTop.copy(alpha = 0.90f), palette.chromeBgBottom.copy(alpha = 0.94f))
        } else {
            listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.86f))
        }
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .shadow(elevation = 8.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(smokedBg)
                .border(width = 1.15.dp, brush = rimBrush, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}


