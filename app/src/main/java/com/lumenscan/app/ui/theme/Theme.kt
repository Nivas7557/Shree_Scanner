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
        // Eye-comfort low-glare soft frosted light palettes (zero harsh pure-white glare, crisp ink contrast)
        when (style) {
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = SeedLiquidSkyDeep,
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = SeedLiquidSky,
                bgBase = Color(0xFFCAD7E4),
                surfaceBase = Color(0xFFD9E3EC),
                surfaceVariant = Color(0xFFBFD0DF),
                panelTop = Color(0xF0DFE7EF),
                panelBottom = Color(0xE8CCD9E6),
                specularTop = Color(0x42FFFFFF),
                rimTop = Color(0x72FFFFFF),
                rimBottom = Color(0x886492BA),
                ambientPrimary = Color(0x340EA5E9),
                ambientSecondary = Color(0x2838BDF8),
                chromeBgTop = Color(0xF4D5E1EC),
                chromeBgBottom = Color(0xF0C7D6E5),
                navPillFill = Color(0x2E0284C7),
                navPillBorder = Color(0x780284C7)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF0284C7),
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = Color(0xFF0891B2),
                bgBase = Color(0xFFC2DBE5),
                surfaceBase = Color(0xFFD4E6EE),
                surfaceVariant = Color(0xFFB5D4E1),
                panelTop = Color(0xF0DBEAF1),
                panelBottom = Color(0xE8C3DDE8),
                specularTop = Color(0x42FFFFFF),
                rimTop = Color(0x8206B6D4),
                rimBottom = Color(0x720284C7),
                ambientPrimary = Color(0x3806B6D4),
                ambientSecondary = Color(0x2A38BDF8),
                chromeBgTop = Color(0xF4CFE3EC),
                chromeBgBottom = Color(0xF0BED7E4),
                navPillFill = Color(0x3006B6D4),
                navPillBorder = Color(0x8A06B6D4)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF047857),
                accentDeep = Color(0xFF065F46),
                secondaryGlow = Color(0xFF0D9488),
                bgBase = Color(0xFFC5DDD4),
                surfaceBase = Color(0xFFD6E8E1),
                surfaceVariant = Color(0xFFB6D4C9),
                panelTop = Color(0xF0DDECE6),
                panelBottom = Color(0xE8C6DFD5),
                specularTop = Color(0x42FFFFFF),
                rimTop = Color(0x7A10B981),
                rimBottom = Color(0x6E059669),
                ambientPrimary = Color(0x3410B981),
                ambientSecondary = Color(0x2614B8A6),
                chromeBgTop = Color(0xF4D0E4DC),
                chromeBgBottom = Color(0xF0C0D9CF),
                navPillFill = Color(0x2C059669),
                navPillBorder = Color(0x84059669)
            )
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = LumenAmethystDeep,
                accentDeep = Color(0xFF6D28D9),
                secondaryGlow = Color(0xFF6366F1),
                bgBase = Color(0xFFD0C9E2),
                surfaceBase = Color(0xFFDFDAEC),
                surfaceVariant = Color(0xFFC4BBD9),
                panelTop = Color(0xF0E4DFF0),
                panelBottom = Color(0xE8CFC7E3),
                specularTop = Color(0x42FFFFFF),
                rimTop = Color(0x7E8B5CF6),
                rimBottom = Color(0x707C3AED),
                ambientPrimary = Color(0x348B5CF6),
                ambientSecondary = Color(0x266366F1),
                chromeBgTop = Color(0xF4DAD4EA),
                chromeBgBottom = Color(0xF0CBC3E0),
                navPillFill = Color(0x2C7C3AED),
                navPillBorder = Color(0x827C3AED)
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


