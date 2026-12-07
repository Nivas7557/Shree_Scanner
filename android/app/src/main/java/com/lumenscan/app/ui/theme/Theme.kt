package com.lumenscan.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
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
    val chromeBgTop: Color,
    val chromeBgBottom: Color,
    val navPillFill: Color,
    val navPillBorder: Color
)

fun resolveGlossPalette(style: GlossThemeStyle, darkTheme: Boolean): GlossPalette {
    return if (darkTheme) {
        when (style) {
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = SeedLiquidSky,
                accentDeep = SeedLiquidSkyDeep,
                secondaryGlow = LumenCyan,
                bgBase = Color(0xFF060A12),
                surfaceBase = Color(0xFF0E1626),
                surfaceVariant = Color(0xFF162238),
                panelTop = Color(0xDE1B2942),
                panelBottom = Color(0xEC0C1322),
                specularTop = Color(0x28FFFFFF),
                rimTop = Color(0x47FFFFFF),
                rimBottom = Color(0x1438BDF8),
                ambientPrimary = Color(0x2E0EA5E9),
                ambientSecondary = Color(0x1F22D3EE),
                chromeBgTop = Color(0xE8131E32),
                chromeBgBottom = Color(0xF509101D),
                navPillFill = Color(0x3338BDF8),
                navPillBorder = Color(0x7038BDF8)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF00E5FF),
                accentDeep = Color(0xFF0091EA),
                secondaryGlow = Color(0xFF38BDF8),
                bgBase = Color(0xFF040811),
                surfaceBase = Color(0xFF0B1424),
                surfaceVariant = Color(0xFF11213B),
                panelTop = Color(0xE2122642),
                panelBottom = Color(0xF008111F),
                specularTop = Color(0x3400E5FF),
                rimTop = Color(0x7500E5FF),
                rimBottom = Color(0x260284C7),
                ambientPrimary = Color(0x3B00E5FF),
                ambientSecondary = Color(0x293B82F6),
                chromeBgTop = Color(0xEC0E1E36),
                chromeBgBottom = Color(0xF8060D1A),
                navPillFill = Color(0x3D00E5FF),
                navPillBorder = Color(0x9900E5FF)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF34D399),
                accentDeep = Color(0xFF059669),
                secondaryGlow = Color(0xFF2DD4BF),
                bgBase = Color(0xFF050D0E),
                surfaceBase = Color(0xFF0D1D1E),
                surfaceVariant = Color(0xFF152C2E),
                panelTop = Color(0xDE163434),
                panelBottom = Color(0xEE0B1718),
                specularTop = Color(0x2C6EE7B7),
                rimTop = Color(0x5A34D399),
                rimBottom = Color(0x182DD4BF),
                ambientPrimary = Color(0x3310B981),
                ambientSecondary = Color(0x222DD4BF),
                chromeBgTop = Color(0xE8112627),
                chromeBgBottom = Color(0xF6071314),
                navPillFill = Color(0x3434D399),
                navPillBorder = Color(0x7834D399)
            )
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = LumenAmethyst,
                accentDeep = LumenAmethystDeep,
                secondaryGlow = Color(0xFF60A5FA),
                bgBase = Color(0xFF080714),
                surfaceBase = Color(0xFF141229),
                surfaceVariant = Color(0xFF201D3D),
                panelTop = Color(0xDF242047),
                panelBottom = Color(0xEE100E22),
                specularTop = Color(0x2EC4B5FD),
                rimTop = Color(0x5CA78BFA),
                rimBottom = Color(0x1E60A5FA),
                ambientPrimary = Color(0x368B5CF6),
                ambientSecondary = Color(0x2438BDF8),
                chromeBgTop = Color(0xEA1B1836),
                chromeBgBottom = Color(0xF60C0B1C),
                navPillFill = Color(0x36A78BFA),
                navPillBorder = Color(0x7FA78BFA)
            )
        }
    } else {
        // Eye-comfort tinted glossy light palettes (zero harsh pure-white glare, rich frosted depth)
        when (style) {
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = SeedLiquidSkyDeep,
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = SeedLiquidSky,
                bgBase = Color(0xFFDCE9F5),
                surfaceBase = Color(0xFFEAF2FA),
                surfaceVariant = Color(0xFFD0E3F4),
                panelTop = Color(0xF0F1F7FD),
                panelBottom = Color(0xE8D8E8F7),
                specularTop = Color(0xA8FFFFFF),
                rimTop = Color(0xCCFFFFFF),
                rimBottom = Color(0x886EA6D4),
                ambientPrimary = Color(0x4A0EA5E9),
                ambientSecondary = Color(0x3A38BDF8),
                chromeBgTop = Color(0xF2E5F0FA),
                chromeBgBottom = Color(0xECD4E5F5),
                navPillFill = Color(0x2E0284C7),
                navPillBorder = Color(0x780284C7)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF0284C7),
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = Color(0xFF06B6D4),
                bgBase = Color(0xFFD4ECF5),
                surfaceBase = Color(0xFFE4F4FA),
                surfaceVariant = Color(0xFFC3E6F4),
                panelTop = Color(0xF0ECF8FD),
                panelBottom = Color(0xE8CBEAF6),
                specularTop = Color(0xB4FFFFFF),
                rimTop = Color(0xB806B6D4),
                rimBottom = Color(0x780284C7),
                ambientPrimary = Color(0x5206B6D4),
                ambientSecondary = Color(0x3E38BDF8),
                chromeBgTop = Color(0xF2DFEFF7),
                chromeBgBottom = Color(0xECC8E7F4),
                navPillFill = Color(0x3206B6D4),
                navPillBorder = Color(0x9406B6D4)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF059669),
                accentDeep = Color(0xFF047857),
                secondaryGlow = Color(0xFF14B8A6),
                bgBase = Color(0xFFD5EDE4),
                surfaceBase = Color(0xFFE6F5EF),
                surfaceVariant = Color(0xFFC5E7DA),
                panelTop = Color(0xF0EEF9F5),
                panelBottom = Color(0xE8CEEBE0),
                specularTop = Color(0xACFFFFFF),
                rimTop = Color(0xA610B981),
                rimBottom = Color(0x70059669),
                ambientPrimary = Color(0x4C10B981),
                ambientSecondary = Color(0x3814B8A6),
                chromeBgTop = Color(0xF2E0F2EB),
                chromeBgBottom = Color(0xECCDE8DE),
                navPillFill = Color(0x2E059669),
                navPillBorder = Color(0x88059669)
            )
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = LumenAmethystDeep,
                accentDeep = Color(0xFF6D28D9),
                secondaryGlow = Color(0xFF6366F1),
                bgBase = Color(0xFFE2DCF5),
                surfaceBase = Color(0xFFEEEAFA),
                surfaceVariant = Color(0xFFD6CCF2),
                panelTop = Color(0xF0F4F1FC),
                panelBottom = Color(0xE8DDD5F5),
                specularTop = Color(0xACFFFFFF),
                rimTop = Color(0xA88B5CF6),
                rimBottom = Color(0x727C3AED),
                ambientPrimary = Color(0x4A8B5CF6),
                ambientSecondary = Color(0x386366F1),
                chromeBgTop = Color(0xF2EAE5F8),
                chromeBgBottom = Color(0xECDAD2F3),
                navPillFill = Color(0x2C7C3AED),
                navPillBorder = Color(0x857C3AED)
            )
        }
    }
}

val LocalGlossStyle = staticCompositionLocalOf { GlossThemeStyle.LIQUID_GLASS }
val LocalGlossPalette = staticCompositionLocalOf {
    resolveGlossPalette(GlossThemeStyle.LIQUID_GLASS, true)
}

@Composable
fun LumenScanTheme(
    darkTheme: Boolean = true,
    glossStyle: GlossThemeStyle = GlossThemeStyle.LIQUID_GLASS,
    content: @Composable () -> Unit
) {
    val palette = resolveGlossPalette(glossStyle, darkTheme)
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
            onPrimary = Color.White,
            secondary = animatedSecondary,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimary,
            background = animatedBg,
            onBackground = Color(0xFF0F172A),
            surface = animatedSurface,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = animatedVariant,
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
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
 * Ambient liquid-glass backdrop with soft radial corner illumination so screens have
 * luminous depth instead of flat solid fills.
 */
@Composable
fun LumenGlossBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(palette.bgBase, palette.surfaceVariant, palette.bgBase)
                )
            )
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPrimary, Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.08f),
                        radius = size.width * 0.92f
                    ),
                    radius = size.width * 0.92f,
                    center = Offset(size.width * 0.86f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientSecondary, Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.88f),
                        radius = size.width * 0.88f
                    ),
                    radius = size.width * 0.88f,
                    center = Offset(size.width * 0.14f, size.height * 0.88f)
                )
            },
        content = content
    )
}

/**
 * Specular liquid-glass surface panel with diagonal frosted depth, top-edge shine highlight,
 * and gradient glass bevel border.
 */
@Composable
fun GlossPanel(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val bodyBrush = Brush.linearGradient(
        colors = listOf(palette.panelTop, palette.panelBottom)
    )
    val rimBrush = Brush.linearGradient(
        colors = listOf(palette.rimTop, palette.accent.copy(alpha = if (darkTheme) 0.28f else 0.22f), palette.rimBottom)
    )
    val specularBrush = Brush.verticalGradient(
        colors = listOf(palette.specularTop, Color.Transparent)
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, rimBrush),
        shadowElevation = if (darkTheme) 6.dp else 4.dp
    ) {
        Box(modifier = Modifier.background(bodyBrush)) {
            // Subtle top-edge specular glass reflection
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(26.dp)
                    .background(specularBrush)
            )
            content()
        }
    }
}
