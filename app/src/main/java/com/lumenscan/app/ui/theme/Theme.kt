package com.lumenscan.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lumenscan.app.R
import com.lumenscan.app.model.CustomThemePreset
import com.lumenscan.app.model.GlossThemeStyle

val OutfitFontFamily = FontFamily(
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold)
)

val JakartaFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val LumenTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp
    )
)

/**
 * 100% Dynamic Theme Engine Accents — automatically track the active GlossThemeStyle
 * (or DIY custom theme slot) and Dark/Light mode across every screen.
 */
val LumenSky: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalGlossPalette.current.accent

val LumenSkyDeep: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalGlossPalette.current.accentDeep

val LumenCyan = Color(0xFF0891B2)
val LumenRose = Color(0xFFE11D48)
val LumenEmerald = Color(0xFF059669)
val LumenAmber = Color(0xFFD97706)

@Immutable
data class GlossPalette(
    val accent: Color,
    val accentDeep: Color,
    val secondaryGlow: Color,
    val tertiaryGlow: Color,
    val bgBase: Color,
    val bgMid1: Color,
    val bgMid2: Color,
    val bgEnd: Color,
    val surfaceBase: Color,
    val surfaceVariant: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val specularTop: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val ambientPrimary: Color,
    val ambientSecondary: Color,
    val ambientTertiary: Color,
    val ambientQuaternary: Color = Color.Transparent,
    val chromeBgTop: Color,
    val chromeBgBottom: Color,
    val navPillFill: Color,
    val navPillBorder: Color,
    val onBgInk: Color = Color(0xFF142030),
    val onVariantInk: Color = Color(0xFF3E5066)
)

private fun mattePalette(
    accent: Color,
    accentDeep: Color,
    secondary: Color,
    tertiary: Color,
    bg: Color,
    surface: Color,
    variant: Color,
    rim: Color,
    chrome: Color,
    darkTheme: Boolean,
    onBg: Color,
    onVariant: Color
) = GlossPalette(
    accent = accent,
    accentDeep = accentDeep,
    secondaryGlow = secondary,
    tertiaryGlow = tertiary,
    bgBase = bg,
    bgMid1 = bg,
    bgMid2 = bg,
    bgEnd = bg,
    surfaceBase = surface,
    surfaceVariant = variant,
    panelTop = surface,
    panelBottom = surface,
    specularTop = Color.Transparent,
    rimTop = rim,
    rimBottom = rim,
    ambientPrimary = Color.Transparent,
    ambientSecondary = Color.Transparent,
    ambientTertiary = Color.Transparent,
    ambientQuaternary = Color.Transparent,
    chromeBgTop = chrome,
    chromeBgBottom = chrome,
    navPillFill = accent.copy(alpha = if (darkTheme) 0.22f else 0.14f),
    navPillBorder = accent.copy(alpha = if (darkTheme) 0.65f else 0.55f),
    onBgInk = onBg,
    onVariantInk = onVariant
)

fun resolveGlossPalette(
    style: GlossThemeStyle,
    darkTheme: Boolean,
    gradientThemes: Boolean = true
): GlossPalette {
    if (!gradientThemes) {
        return if (darkTheme) {
            when (style) {
                GlossThemeStyle.ROYAL_AMETHYST -> mattePalette(
                    Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFFF472B6), Color(0xFFF59E0B),
                    Color(0xFF161017), Color(0xFF211722), Color(0xFF2D1F2F), Color(0xFF422E44),
                    Color(0xFF1B131C), true, Color(0xFFFBF2F5), Color(0xFFD5B7C5)
                )
                GlossThemeStyle.LIQUID_GLASS -> mattePalette(
                    Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF2DD4BF), Color(0xFF60A5FA),
                    Color(0xFF0E151E), Color(0xFF17212E), Color(0xFF212E3F), Color(0xFF2E3F54),
                    Color(0xFF121B26), true, Color(0xFFF2F7FC), Color(0xFFB4C6DB)
                )
                GlossThemeStyle.NEON_CYBER -> mattePalette(
                    Color(0xFF22D3EE), Color(0xFF0891B2), Color(0xFF60A5FA), Color(0xFFA78BFA),
                    Color(0xFF0B121D), Color(0xFF131E30), Color(0xFF1D2C44), Color(0xFF2B3F5E),
                    Color(0xFF0E1725), true, Color(0xFFF0F8FC), Color(0xFFB0C4DE)
                )
                GlossThemeStyle.AURORA_EMERALD -> mattePalette(
                    Color(0xFF34D399), Color(0xFF059669), Color(0xFF2DD4BF), Color(0xFFFBBF24),
                    Color(0xFF0D1614), Color(0xFF152320), Color(0xFF1F322E), Color(0xFF2C443F),
                    Color(0xFF111C1A), true, Color(0xFFF0F9F6), Color(0xFFB2CFC6)
                )
                GlossThemeStyle.SAND_LINEN -> mattePalette(
                    Color(0xFFE08B67), Color(0xFFC25E3A), Color(0xFFD4A373), Color(0xFF8AA899),
                    Color(0xFF171310), Color(0xFF231D18), Color(0xFF312821), Color(0xFF473A30),
                    Color(0xFF1D1713), true, Color(0xFFFAF3EC), Color(0xFFD5C2B2)
                )
                GlossThemeStyle.LAVENDER_MIST -> mattePalette(
                    Color(0xFFA78BFA), Color(0xFF7C3AED), Color(0xFF93C5FD), Color(0xFFF472B6),
                    Color(0xFF12111B), Color(0xFF1B1929), Color(0xFF262339), Color(0xFF383452),
                    Color(0xFF161522), true, Color(0xFFF5F3FC), Color(0xFFC6C0DE)
                )
                GlossThemeStyle.SUNSET_APRICOT -> mattePalette(
                    Color(0xFFFB923C), Color(0xFFEA580C), Color(0xFFF472B6), Color(0xFFFACC15),
                    Color(0xFF171110), Color(0xFF241A18), Color(0xFF332421), Color(0xFF493430),
                    Color(0xFF1D1513), true, Color(0xFFFCF4EF), Color(0xFFD9BFAE)
                )
                GlossThemeStyle.MATCHA_STONE -> mattePalette(
                    Color(0xFF86EFAC), Color(0xFF16A34A), Color(0xFF99F6E4), Color(0xFFD6B88A),
                    Color(0xFF101511), Color(0xFF19211B), Color(0xFF243027), Color(0xFF344438),
                    Color(0xFF141B16), true, Color(0xFFF2F8F3), Color(0xFFB9CCB9)
                )
            }
        } else {
            when (style) {
                GlossThemeStyle.ROYAL_AMETHYST -> mattePalette(
                    Color(0xFFBE123C), Color(0xFF9F1239), Color(0xFFDB2777), Color(0xFFD97706),
                    Color(0xFFFAF2F4), Color(0xFFFFFBFC), Color(0xFFF3E2E8), Color(0xFFE7CBD6),
                    Color(0xFFFBF5F7), false, Color(0xFF24101B), Color(0xFF5A3749)
                )
                GlossThemeStyle.LIQUID_GLASS -> mattePalette(
                    Color(0xFF0369A1), Color(0xFF075985), Color(0xFF0F766E), Color(0xFF1D4ED8),
                    Color(0xFFEFF4F9), Color(0xFFFBFDFE), Color(0xFFDEE9F4), Color(0xFFC8D7E6),
                    Color(0xFFF5F9FC), false, Color(0xFF0E1D2D), Color(0xFF3A5067)
                )
                GlossThemeStyle.NEON_CYBER -> mattePalette(
                    Color(0xFF0E7490), Color(0xFF155E75), Color(0xFF1D4ED8), Color(0xFF6D28D9),
                    Color(0xFFEDF5F8), Color(0xFFFAFDFE), Color(0xFFDCEBF2), Color(0xFFC1DBE7),
                    Color(0xFFF4F9FC), false, Color(0xFF0D1E2E), Color(0xFF395066)
                )
                GlossThemeStyle.AURORA_EMERALD -> mattePalette(
                    Color(0xFF047857), Color(0xFF065F46), Color(0xFF0F766E), Color(0xFFB45309),
                    Color(0xFFEEF6F2), Color(0xFFFAFDFB), Color(0xFFDCECE5), Color(0xFFC2DDD1),
                    Color(0xFFF4FAF7), false, Color(0xFF0E231D), Color(0xFF37544A)
                )
                GlossThemeStyle.SAND_LINEN -> mattePalette(
                    Color(0xFFA84A28), Color(0xFF8C3B1E), Color(0xFFB4783E), Color(0xFF4F7265),
                    Color(0xFFF7F2EA), Color(0xFFFDFBF7), Color(0xFFEBE1D2), Color(0xFFD9CBB6),
                    Color(0xFFFAF6F0), false, Color(0xFF281D15), Color(0xFF5D4C3E)
                )
                GlossThemeStyle.LAVENDER_MIST -> mattePalette(
                    Color(0xFF6D28D9), Color(0xFF5B21B6), Color(0xFF2563EB), Color(0xFFBE185D),
                    Color(0xFFF3F1FA), Color(0xFFFCFBFE), Color(0xFFE4DFF3), Color(0xFFD1C9E8),
                    Color(0xFFF7F5FC), false, Color(0xFF1D1730), Color(0xFF4C4366)
                )
                GlossThemeStyle.SUNSET_APRICOT -> mattePalette(
                    Color(0xFFC2410C), Color(0xFF9A3412), Color(0xFFBE185D), Color(0xFFB45309),
                    Color(0xFFFAF1EA), Color(0xFFFFFCF9), Color(0xFFF2E0D2), Color(0xFFE5C9B6),
                    Color(0xFFFCF6F1), false, Color(0xFF2A150E), Color(0xFF614034)
                )
                GlossThemeStyle.MATCHA_STONE -> mattePalette(
                    Color(0xFF2E6F40), Color(0xFF215430), Color(0xFF0F766E), Color(0xFF8C6D46),
                    Color(0xFFF0F4EE), Color(0xFFFBFDF9), Color(0xFFDFE8DC), Color(0xFFC8D5C3),
                    Color(0xFFF5F8F3), false, Color(0xFF182419), Color(0xFF435544)
                )
            }
        }
    }

    if (darkTheme) {
        return when (style) {
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = Color(0xFFFB8498),
                accentDeep = Color(0xFFE11D48),
                secondaryGlow = Color(0xFFE879F9),
                tertiaryGlow = Color(0xFFFBBF24),
                bgBase = Color(0xFF160B14),
                bgMid1 = Color(0xFF241222),
                bgMid2 = Color(0xFF1F112A),
                bgEnd = Color(0xFF191018),
                surfaceBase = Color(0xFF241522),
                surfaceVariant = Color(0xFF331E30),
                panelTop = Color(0xDF371F34),
                panelBottom = Color(0xEC1B101C),
                specularTop = Color(0x2EFDA4AF),
                rimTop = Color(0x52FB7185),
                rimBottom = Color(0x24F472B6),
                ambientPrimary = Color(0x36E11D48),
                ambientSecondary = Color(0x2EA855F7),
                ambientTertiary = Color(0x20F59E0B),
                ambientQuaternary = Color(0x22EC4899),
                chromeBgTop = Color(0xEC261524),
                chromeBgBottom = Color(0xF6150B14),
                navPillFill = Color(0x36FB7185),
                navPillBorder = Color(0x88FB8498),
                onBgInk = Color(0xFFFCF3F6),
                onVariantInk = Color(0xFFD8B8C7)
            )
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = Color(0xFF60C8FA),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF38D9C0),
                tertiaryGlow = Color(0xFF818CF8),
                bgBase = Color(0xFF08101C),
                bgMid1 = Color(0xFF0D1E34),
                bgMid2 = Color(0xFF0B2536),
                bgEnd = Color(0xFF091426),
                surfaceBase = Color(0xFF112034),
                surfaceVariant = Color(0xFF192D47),
                panelTop = Color(0xDF1B314E),
                panelBottom = Color(0xEC0C1728),
                specularTop = Color(0x2AFFFFFF),
                rimTop = Color(0x4C7DD3FC),
                rimBottom = Color(0x202DD4BF),
                ambientPrimary = Color(0x3638BDF8),
                ambientSecondary = Color(0x2A2DD4BF),
                ambientTertiary = Color(0x246366F1),
                ambientQuaternary = Color(0x200284C7),
                chromeBgTop = Color(0xEC12233A),
                chromeBgBottom = Color(0xF608111F),
                navPillFill = Color(0x3438BDF8),
                navPillBorder = Color(0x8060C8FA),
                onBgInk = Color(0xFFF3F8FD),
                onVariantInk = Color(0xFFB5C9DF)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF47E1F5),
                accentDeep = Color(0xFF0891B2),
                secondaryGlow = Color(0xFF60A5FA),
                tertiaryGlow = Color(0xFFB187F9),
                bgBase = Color(0xFF060C1A),
                bgMid1 = Color(0xFF0B1C38),
                bgMid2 = Color(0xFF15183C),
                bgEnd = Color(0xFF091228),
                surfaceBase = Color(0xFF0E1B33),
                surfaceVariant = Color(0xFF162849),
                panelTop = Color(0xE0162B50),
                panelBottom = Color(0xEE0A1428),
                specularTop = Color(0x2E22D3EE),
                rimTop = Color(0x6222D3EE),
                rimBottom = Color(0x2A6366F1),
                ambientPrimary = Color(0x3A06B6D4),
                ambientSecondary = Color(0x2E3B82F6),
                ambientTertiary = Color(0x288B5CF6),
                ambientQuaternary = Color(0x1E14B8A6),
                chromeBgTop = Color(0xEE0F203E),
                chromeBgBottom = Color(0xF6060E1F),
                navPillFill = Color(0x3822D3EE),
                navPillBorder = Color(0x9047E1F5),
                onBgInk = Color(0xFFF2FAFD),
                onVariantInk = Color(0xFFB2C7DF)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF56DFA8),
                accentDeep = Color(0xFF059669),
                secondaryGlow = Color(0xFF38D9C0),
                tertiaryGlow = Color(0xFFFBBF24),
                bgBase = Color(0xFF071211),
                bgMid1 = Color(0xFF0C2420),
                bgMid2 = Color(0xFF102821),
                bgEnd = Color(0xFF0B1914),
                surfaceBase = Color(0xFF102320),
                surfaceVariant = Color(0xFF18342F),
                panelTop = Color(0xDF183A35),
                panelBottom = Color(0xEC0A1B18),
                specularTop = Color(0x2A6EE7B7),
                rimTop = Color(0x5234D399),
                rimBottom = Color(0x202DD4BF),
                ambientPrimary = Color(0x3410B981),
                ambientSecondary = Color(0x2A14B8A6),
                ambientTertiary = Color(0x20F59E0B),
                ambientQuaternary = Color(0x1E34D399),
                chromeBgTop = Color(0xEC112A26),
                chromeBgBottom = Color(0xF6071513),
                navPillFill = Color(0x3434D399),
                navPillBorder = Color(0x8056DFA8),
                onBgInk = Color(0xFFF1FAF6),
                onVariantInk = Color(0xFFB3D0C6)
            )
            GlossThemeStyle.SAND_LINEN -> GlossPalette(
                accent = Color(0xFFEBA07E),
                accentDeep = Color(0xFFC25E3A),
                secondaryGlow = Color(0xFFE2B886),
                tertiaryGlow = Color(0xFF8AB5A3),
                bgBase = Color(0xFF16110D),
                bgMid1 = Color(0xFF231A14),
                bgMid2 = Color(0xFF1E1B16),
                bgEnd = Color(0xFF1A1410),
                surfaceBase = Color(0xFF241C16),
                surfaceVariant = Color(0xFF332820),
                panelTop = Color(0xDF382B22),
                panelBottom = Color(0xEC1B1510),
                specularTop = Color(0x26FDE68A),
                rimTop = Color(0x4AD4A373),
                rimBottom = Color(0x208AA899),
                ambientPrimary = Color(0x30D97742),
                ambientSecondary = Color(0x26D4A373),
                ambientTertiary = Color(0x226F9D8C),
                ambientQuaternary = Color(0x1CB45309),
                chromeBgTop = Color(0xEC261E18),
                chromeBgBottom = Color(0xF616110D),
                navPillFill = Color(0x30E08B67),
                navPillBorder = Color(0x80EBA07E),
                onBgInk = Color(0xFFFAF3EB),
                onVariantInk = Color(0xFFD5C1AF)
            )
            GlossThemeStyle.LAVENDER_MIST -> GlossPalette(
                accent = Color(0xFFBDA6FD),
                accentDeep = Color(0xFF7C3AED),
                secondaryGlow = Color(0xFF93C5FD),
                tertiaryGlow = Color(0xFFF9A8D4),
                bgBase = Color(0xFF100E1B),
                bgMid1 = Color(0xFF1C1732),
                bgMid2 = Color(0xFF181C36),
                bgEnd = Color(0xFF1A1228),
                surfaceBase = Color(0xFF1D1930),
                surfaceVariant = Color(0xFF2A2444),
                panelTop = Color(0xDF2D2649),
                panelBottom = Color(0xEC151224),
                specularTop = Color(0x2CDDD6FE),
                rimTop = Color(0x52A78BFA),
                rimBottom = Color(0x2493C5FD),
                ambientPrimary = Color(0x348B5CF6),
                ambientSecondary = Color(0x2C60A5FA),
                ambientTertiary = Color(0x22F472B6),
                ambientQuaternary = Color(0x20A78BFA),
                chromeBgTop = Color(0xEC201B34),
                chromeBgBottom = Color(0xF6100E1C),
                navPillFill = Color(0x32A78BFA),
                navPillBorder = Color(0x84BDA6FD),
                onBgInk = Color(0xFFF6F3FD),
                onVariantInk = Color(0xFFC8C1E0)
            )
            GlossThemeStyle.SUNSET_APRICOT -> GlossPalette(
                accent = Color(0xFFFDB074),
                accentDeep = Color(0xFFEA580C),
                secondaryGlow = Color(0xFFFB7185),
                tertiaryGlow = Color(0xFFFCD34D),
                bgBase = Color(0xFF170F0D),
                bgMid1 = Color(0xFF281815),
                bgMid2 = Color(0xFF26141F),
                bgEnd = Color(0xFF1C140F),
                surfaceBase = Color(0xFF261A17),
                surfaceVariant = Color(0xFF362420),
                panelTop = Color(0xDF3B2621),
                panelBottom = Color(0xEC1D1311),
                specularTop = Color(0x2CFDBA74),
                rimTop = Color(0x50FB923C),
                rimBottom = Color(0x24FB7185),
                ambientPrimary = Color(0x34F97316),
                ambientSecondary = Color(0x2CE11D48),
                ambientTertiary = Color(0x22FBBF24),
                ambientQuaternary = Color(0x20FB923C),
                chromeBgTop = Color(0xEC2A1B18),
                chromeBgBottom = Color(0xF6170F0D),
                navPillFill = Color(0x32FB923C),
                navPillBorder = Color(0x84FDB074),
                onBgInk = Color(0xFFFDF5EE),
                onVariantInk = Color(0xFFDAC0AF)
            )
            GlossThemeStyle.MATCHA_STONE -> GlossPalette(
                accent = Color(0xFF8BE2A4),
                accentDeep = Color(0xFF16A34A),
                secondaryGlow = Color(0xFF7BE5D6),
                tertiaryGlow = Color(0xFFE0C596),
                bgBase = Color(0xFF0E140F),
                bgMid1 = Color(0xFF17231A),
                bgMid2 = Color(0xFF152321),
                bgEnd = Color(0xFF171A14),
                surfaceBase = Color(0xFF19231B),
                surfaceVariant = Color(0xFF243328),
                panelTop = Color(0xDF26362A),
                panelBottom = Color(0xEC131B15),
                specularTop = Color(0x26BBF7D0),
                rimTop = Color(0x4C86EFAC),
                rimBottom = Color(0x20D6B88A),
                ambientPrimary = Color(0x2E22C55E),
                ambientSecondary = Color(0x2614B8A6),
                ambientTertiary = Color(0x20D6B88A),
                ambientQuaternary = Color(0x1E4ADE80),
                chromeBgTop = Color(0xEC1C271E),
                chromeBgBottom = Color(0xF60E140F),
                navPillFill = Color(0x3086EFAC),
                navPillBorder = Color(0x7C8BE2A4),
                onBgInk = Color(0xFFF3F9F4),
                onVariantInk = Color(0xFFBBCDBB)
            )
        }
    }

    // Soft Light Multi-Gradient Themes — zero eye strain, lush layered color harmony, razor-sharp dark ink contrast
    return when (style) {
        GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
            accent = Color(0xFFBE123C),
            accentDeep = Color(0xFF9F1239),
            secondaryGlow = Color(0xFFDB2777),
            tertiaryGlow = Color(0xFFD97706),
            bgBase = Color(0xFFFBF0F4),
            bgMid1 = Color(0xFFF8E1EB),
            bgMid2 = Color(0xFFF2E3F8),
            bgEnd = Color(0xFFFBF0E4),
            surfaceBase = Color(0xFFFFFAFC),
            surfaceVariant = Color(0xFFF3DCE7),
            panelTop = Color(0xECFFFBFD),
            panelBottom = Color(0xE0F6E4EE),
            specularTop = Color(0x64FFFFFF),
            rimTop = Color(0x88FFFFFF),
            rimBottom = Color(0x40E11D48),
            ambientPrimary = Color(0x32F43F5E),
            ambientSecondary = Color(0x28D946EF),
            ambientTertiary = Color(0x26F59E0B),
            ambientQuaternary = Color(0x24EC4899),
            chromeBgTop = Color(0xF2FDF0F4),
            chromeBgBottom = Color(0xECF4DCE8),
            navPillFill = Color(0x22BE123C),
            navPillBorder = Color(0x74BE123C),
            onBgInk = Color(0xFF230F1A),
            onVariantInk = Color(0xFF5A3447)
        )
        GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
            accent = Color(0xFF0369A1),
            accentDeep = Color(0xFF075985),
            secondaryGlow = Color(0xFF0F766E),
            tertiaryGlow = Color(0xFF4F46E5),
            bgBase = Color(0xFFECF4FC),
            bgMid1 = Color(0xFFDCECF9),
            bgMid2 = Color(0xFFD9F0F0),
            bgEnd = Color(0xFFE4EAFA),
            surfaceBase = Color(0xFFF8FBFF),
            surfaceVariant = Color(0xFFD5E6F5),
            panelTop = Color(0xECF9FCFF),
            panelBottom = Color(0xE0E0EEF9),
            specularTop = Color(0x62FFFFFF),
            rimTop = Color(0x88FFFFFF),
            rimBottom = Color(0x400284C7),
            ambientPrimary = Color(0x3438BDF8),
            ambientSecondary = Color(0x2C2DD4BF),
            ambientTertiary = Color(0x206366F1),
            ambientQuaternary = Color(0x220EA5E9),
            chromeBgTop = Color(0xF2EAF3FB),
            chromeBgBottom = Color(0xECD8E9F6),
            navPillFill = Color(0x220369A1),
            navPillBorder = Color(0x740369A1),
            onBgInk = Color(0xFF0C1C2C),
            onVariantInk = Color(0xFF354C64)
        )
        GlossThemeStyle.NEON_CYBER -> GlossPalette(
            accent = Color(0xFF0E7490),
            accentDeep = Color(0xFF155E75),
            secondaryGlow = Color(0xFF2563EB),
            tertiaryGlow = Color(0xFF6D28D9),
            bgBase = Color(0xFFE8F5F9),
            bgMid1 = Color(0xFFD4ECF6),
            bgMid2 = Color(0xFFDCE5FA),
            bgEnd = Color(0xFFE8DFF8),
            surfaceBase = Color(0xFFF6FCFE),
            surfaceVariant = Color(0xFFCDE6F3),
            panelTop = Color(0xECF6FCFF),
            panelBottom = Color(0xE0DCEEF8),
            specularTop = Color(0x60FFFFFF),
            rimTop = Color(0x82FFFFFF),
            rimBottom = Color(0x420891B2),
            ambientPrimary = Color(0x3406B6D4),
            ambientSecondary = Color(0x2C3B82F6),
            ambientTertiary = Color(0x248B5CF6),
            ambientQuaternary = Color(0x2014B8A6),
            chromeBgTop = Color(0xF2E4F3FA),
            chromeBgBottom = Color(0xECD2E9F5),
            navPillFill = Color(0x240E7490),
            navPillBorder = Color(0x7A0E7490),
            onBgInk = Color(0xFF0B1C2B),
            onVariantInk = Color(0xFF344B63)
        )
        GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
            accent = Color(0xFF047857),
            accentDeep = Color(0xFF065F46),
            secondaryGlow = Color(0xFF0F766E),
            tertiaryGlow = Color(0xFFB45309),
            bgBase = Color(0xFFEAF6F1),
            bgMid1 = Color(0xFFD3EEE3),
            bgMid2 = Color(0xFFDCEFEA),
            bgEnd = Color(0xFFF3EFE0),
            surfaceBase = Color(0xFFF7FCF9),
            surfaceVariant = Color(0xFFCCE8DD),
            panelTop = Color(0xECF6FCF9),
            panelBottom = Color(0xE0DDEFE7),
            specularTop = Color(0x60FFFFFF),
            rimTop = Color(0x84FFFFFF),
            rimBottom = Color(0x3C059669),
            ambientPrimary = Color(0x3210B981),
            ambientSecondary = Color(0x2A14B8A6),
            ambientTertiary = Color(0x24F59E0B),
            ambientQuaternary = Color(0x1E34D399),
            chromeBgTop = Color(0xF2E6F4EE),
            chromeBgBottom = Color(0xECD4EBE1),
            navPillFill = Color(0x22047857),
            navPillBorder = Color(0x74047857),
            onBgInk = Color(0xFF0C211A),
            onVariantInk = Color(0xFF335045)
        )
        GlossThemeStyle.SAND_LINEN -> GlossPalette(
            accent = Color(0xFFA84A28),
            accentDeep = Color(0xFF8C3B1E),
            secondaryGlow = Color(0xFFB4783E),
            tertiaryGlow = Color(0xFF4F7265),
            bgBase = Color(0xFFF8F3EC),
            bgMid1 = Color(0xFFF2E6D7),
            bgMid2 = Color(0xFFEBECE2),
            bgEnd = Color(0xFFF4E4D8),
            surfaceBase = Color(0xFFFDFBF8),
            surfaceVariant = Color(0xFFEBE0D1),
            panelTop = Color(0xECFFFCF8),
            panelBottom = Color(0xE0F1E7D9),
            specularTop = Color(0x64FFFFFF),
            rimTop = Color(0x88FFFFFF),
            rimBottom = Color(0x3CA84A28),
            ambientPrimary = Color(0x2AE07A5F),
            ambientSecondary = Color(0x24D4A373),
            ambientTertiary = Color(0x2281B29A),
            ambientQuaternary = Color(0x1EF2CC8F),
            chromeBgTop = Color(0xF2F8F1E7),
            chromeBgBottom = Color(0xECECE0CF),
            navPillFill = Color(0x20A84A28),
            navPillBorder = Color(0x70A84A28),
            onBgInk = Color(0xFF261A12),
            onVariantInk = Color(0xFF5A483A)
        )
        GlossThemeStyle.LAVENDER_MIST -> GlossPalette(
            accent = Color(0xFF6D28D9),
            accentDeep = Color(0xFF5B21B6),
            secondaryGlow = Color(0xFF2563EB),
            tertiaryGlow = Color(0xFFBE185D),
            bgBase = Color(0xFFF4F1FC),
            bgMid1 = Color(0xFFE6DFF8),
            bgMid2 = Color(0xFFE1EBFA),
            bgEnd = Color(0xFFF5E3F3),
            surfaceBase = Color(0xFFFCFBFF),
            surfaceVariant = Color(0xFFE1DAF4),
            panelTop = Color(0xECFCFAFF),
            panelBottom = Color(0xE0E9E2F8),
            specularTop = Color(0x64FFFFFF),
            rimTop = Color(0x88FFFFFF),
            rimBottom = Color(0x407C3AED),
            ambientPrimary = Color(0x2E8B5CF6),
            ambientSecondary = Color(0x2660A5FA),
            ambientTertiary = Color(0x20EC4899),
            ambientQuaternary = Color(0x206366F1),
            chromeBgTop = Color(0xF2F0ECFA),
            chromeBgBottom = Color(0xECE2DBF4),
            navPillFill = Color(0x226D28D9),
            navPillBorder = Color(0x746D28D9),
            onBgInk = Color(0xFF1B142E),
            onVariantInk = Color(0xFF4B4068)
        )
        GlossThemeStyle.SUNSET_APRICOT -> GlossPalette(
            accent = Color(0xFFC2410C),
            accentDeep = Color(0xFF9A3412),
            secondaryGlow = Color(0xFFBE185D),
            tertiaryGlow = Color(0xFFB45309),
            bgBase = Color(0xFFFDF2E9),
            bgMid1 = Color(0xFFFCE2CF),
            bgMid2 = Color(0xFFF9E0EA),
            bgEnd = Color(0xFFFBF0D5),
            surfaceBase = Color(0xFFFFFCF8),
            surfaceVariant = Color(0xFFF4DDCC),
            panelTop = Color(0xECFFFCFA),
            panelBottom = Color(0xE0F9E4D4),
            specularTop = Color(0x64FFFFFF),
            rimTop = Color(0x88FFFFFF),
            rimBottom = Color(0x40EA580C),
            ambientPrimary = Color(0x30FB923C),
            ambientSecondary = Color(0x26F43F5E),
            ambientTertiary = Color(0x26FBBF24),
            ambientQuaternary = Color(0x20FB7185),
            chromeBgTop = Color(0xF2FBF0E6),
            chromeBgBottom = Color(0xECF6DEC9),
            navPillFill = Color(0x22C2410C),
            navPillBorder = Color(0x74C2410C),
            onBgInk = Color(0xFF29140C),
            onVariantInk = Color(0xFF613D2F)
        )
        GlossThemeStyle.MATCHA_STONE -> GlossPalette(
            accent = Color(0xFF2A6B3C),
            accentDeep = Color(0xFF1E522D),
            secondaryGlow = Color(0xFF0F766E),
            tertiaryGlow = Color(0xFF8C6D46),
            bgBase = Color(0xFFF0F5EE),
            bgMid1 = Color(0xFFDFECE0),
            bgMid2 = Color(0xFFE0ECEA),
            bgEnd = Color(0xFFF1EDE1),
            surfaceBase = Color(0xFFFAFDF9),
            surfaceVariant = Color(0xFFD7E5D4),
            panelTop = Color(0xECFAFDF9),
            panelBottom = Color(0xE0E3ECE1),
            specularTop = Color(0x62FFFFFF),
            rimTop = Color(0x86FFFFFF),
            rimBottom = Color(0x3A2E6F40),
            ambientPrimary = Color(0x2A22C55E),
            ambientSecondary = Color(0x2414B8A6),
            ambientTertiary = Color(0x22D6B88A),
            ambientQuaternary = Color(0x1E86EFAC),
            chromeBgTop = Color(0xF2ECF3EA),
            chromeBgBottom = Color(0xE0DAE7D9),
            navPillFill = Color(0x202A6B3C),
            navPillBorder = Color(0x702A6B3C),
            onBgInk = Color(0xFF152216),
            onVariantInk = Color(0xFF3E5240)
        )
    }
}

fun resolveActivePalette(
    style: GlossThemeStyle,
    darkTheme: Boolean,
    gradientThemes: Boolean,
    activeCustomThemeSlot: Int?,
    customThemes: List<CustomThemePreset>
): GlossPalette {
    val custom = activeCustomThemeSlot?.let { slot ->
        customThemes.firstOrNull { it.slotIndex == slot }
    }
    return if (custom != null) {
        ThemePaletteEngine.resolveCustomGlossPalette(custom, darkTheme, gradientThemes)
    } else {
        resolveGlossPalette(style, darkTheme, gradientThemes)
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
    activeCustomThemeSlot: Int? = null,
    customThemes: List<CustomThemePreset> = emptyList(),
    content: @Composable () -> Unit
) {
    val palette = resolveActivePalette(
        style = glossStyle,
        darkTheme = darkTheme,
        gradientThemes = gradientThemes,
        activeCustomThemeSlot = activeCustomThemeSlot,
        customThemes = customThemes
    )
    val animatedPrimary by animateColorAsState(palette.accent, tween(280), label = "themePrimary")
    val animatedPrimaryDeep by animateColorAsState(palette.accentDeep, tween(280), label = "themePrimaryDeep")
    val animatedSecondary by animateColorAsState(palette.secondaryGlow, tween(280), label = "themeSecondary")
    val animatedTertiary by animateColorAsState(palette.tertiaryGlow, tween(280), label = "themeTertiary")
    val animatedBg by animateColorAsState(palette.bgBase, tween(280), label = "themeBg")
    val animatedSurface by animateColorAsState(palette.surfaceBase, tween(280), label = "themeSurface")
    val animatedVariant by animateColorAsState(palette.surfaceVariant, tween(280), label = "themeVariant")
    val animatedChromeTop by animateColorAsState(palette.chromeBgTop, tween(280), label = "themeChromeTop")
    val animatedOnBg by animateColorAsState(palette.onBgInk, tween(280), label = "themeOnBg")
    val animatedOnVariant by animateColorAsState(palette.onVariantInk, tween(280), label = "themeOnVariant")

    val onPrimaryInk = ThemePaletteEngine.bestOnColor(animatedPrimary)
    val onSecondaryInk = ThemePaletteEngine.bestOnColor(animatedSecondary)
    val onTertiaryInk = ThemePaletteEngine.bestOnColor(animatedTertiary)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryInk,
            primaryContainer = animatedPrimaryDeep.copy(alpha = 0.34f),
            onPrimaryContainer = Color(0xFFF8FAFC),
            secondary = animatedSecondary,
            onSecondary = onSecondaryInk,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimary,
            tertiary = animatedTertiary,
            onTertiary = onTertiaryInk,
            tertiaryContainer = animatedTertiary.copy(alpha = 0.22f),
            onTertiaryContainer = animatedTertiary,
            background = animatedBg,
            onBackground = animatedOnBg,
            surface = animatedSurface,
            onSurface = animatedOnBg,
            surfaceVariant = animatedVariant,
            onSurfaceVariant = animatedOnVariant,
            surfaceContainerLowest = animatedBg,
            surfaceContainerLow = animatedChromeTop.copy(alpha = 1f),
            surfaceContainer = animatedSurface,
            surfaceContainerHigh = animatedVariant,
            surfaceContainerHighest = animatedVariant.copy(alpha = 0.94f),
            outline = palette.rimTop.copy(alpha = 0.50f),
            outlineVariant = palette.rimBottom.copy(alpha = 0.34f),
            error = LumenRose,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryInk,
            primaryContainer = animatedVariant,
            onPrimaryContainer = animatedPrimaryDeep,
            secondary = animatedSecondary,
            onSecondary = onSecondaryInk,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimaryDeep,
            tertiary = animatedTertiary,
            onTertiary = onTertiaryInk,
            tertiaryContainer = animatedTertiary.copy(alpha = 0.16f),
            onTertiaryContainer = animatedOnBg,
            background = animatedBg,
            onBackground = animatedOnBg,
            surface = animatedSurface,
            onSurface = animatedOnBg,
            surfaceVariant = animatedVariant,
            onSurfaceVariant = animatedOnVariant,
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = animatedSurface,
            surfaceContainer = animatedSurface,
            surfaceContainerHigh = animatedVariant,
            surfaceContainerHighest = animatedVariant,
            outline = animatedPrimary.copy(alpha = 0.28f),
            outlineVariant = animatedPrimary.copy(alpha = 0.14f),
            error = LumenRose,
            onError = Color.White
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
            colorScheme = colorScheme,
            typography = LumenTypography
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onBackground,
                content = content
            )
        }
    }
}

/**
 * Rich layered multi-gradient atmospheric canvas:
 * 5-stop sweeping linear wash + 4 soft radial aurora orbs + whisper diagonal silk sheen
 * when Gradient Themes is enabled, or a soothing distraction-free matte canvas when turned off.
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
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            palette.bgBase,
                            palette.bgMid1,
                            palette.bgMid2,
                            palette.bgEnd,
                            palette.bgMid1
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
                val maxDim = size.maxDimension
                //eng Soften ambient aurora orbs (~72%) so scanned paper previews remain crisp and distraction-free.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPrimary.copy(alpha = palette.ambientPrimary.alpha * 0.72f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.08f),
                        radius = maxDim * 0.64f
                    ),
                    radius = maxDim * 0.64f,
                    center = Offset(size.width * 0.88f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientSecondary.copy(alpha = palette.ambientSecondary.alpha * 0.70f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.86f),
                        radius = maxDim * 0.62f
                    ),
                    radius = maxDim * 0.62f,
                    center = Offset(size.width * 0.12f, size.height * 0.86f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientTertiary.copy(alpha = palette.ambientTertiary.alpha * 0.68f), Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.24f),
                        radius = maxDim * 0.52f
                    ),
                    radius = maxDim * 0.52f,
                    center = Offset(size.width * 0.18f, size.height * 0.24f)
                )
                if (palette.ambientQuaternary.alpha > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.ambientQuaternary.copy(alpha = palette.ambientQuaternary.alpha * 0.68f), Color.Transparent),
                            center = Offset(size.width * 0.84f, size.height * 0.72f),
                            radius = maxDim * 0.54f
                        ),
                        radius = maxDim * 0.54f,
                        center = Offset(size.width * 0.84f, size.height * 0.72f)
                    )
                }
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.specularTop.copy(alpha = palette.specularTop.alpha * 0.14f),
                            Color.Transparent
                        ),
                        start = Offset(0f, size.height * 0.20f),
                        end = Offset(size.width, size.height * 0.68f)
                    )
                )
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
 * Adaptive surface panel: soft translucent borderless sheet in Gradient mode,
 * or crisp flat matte surface in Solid mode.
 */
@Composable
fun GlossPanel(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val panelShape = RoundedCornerShape(cornerRadius)
    val panelModifier = if (gradientEnabled) {
        //eng Higher panel opacity and crisp subtle accent border eliminate muddy translucency behind cards & controls.
        modifier.raisedBevel(
            darkTheme = darkTheme,
            cornerRadius = cornerRadius,
            topColor = palette.panelTop.copy(alpha = if (darkTheme) 0.93f else 0.97f),
            bottomColor = palette.panelBottom.copy(alpha = if (darkTheme) 0.88f else 0.93f),
            accentRim = if (darkTheme) palette.rimTop.copy(alpha = 0.34f) else palette.accent.copy(alpha = 0.18f),
            borderWidth = 0.8.dp,
            lipDepth = 0.dp
        )
    } else {
        modifier
            .clip(panelShape)
            .background(palette.surfaceBase.copy(alpha = 0.99f))
            .border(
                width = 0.8.dp,
                color = if (darkTheme) palette.rimTop.copy(alpha = 0.30f) else palette.accent.copy(alpha = 0.16f),
                shape = panelShape
            )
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
 * High-contrast theme-tinted crystal-glass pill floating screen action titles cleanly above the bottom dock.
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
            if (darkTheme) palette.rimTop.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.90f),
            accent.copy(alpha = 0.58f),
            palette.rimBottom.copy(alpha = 0.32f)
        )
    )
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            palette.chromeBgTop.copy(alpha = if (darkTheme) 0.92f else 0.95f),
            palette.chromeBgBottom.copy(alpha = if (darkTheme) 0.95f else 0.91f)
        )
    )
    val inkColor = if (darkTheme) Color.White else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = shape, ambientColor = accent.copy(alpha = 0.22f), clip = false)
            .clip(shape)
            .background(glassBg)
            .border(width = 0.9.dp, brush = rimBrush, shape = shape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = inkColor,
            maxLines = 1
        )
    }
}

/**
 * Ergonomic thumb-zone theme-tinted crystal-glass Back button.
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
            if (darkTheme) palette.rimTop.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.90f),
            palette.accent.copy(alpha = 0.62f),
            palette.rimBottom.copy(alpha = 0.30f)
        )
    )
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            palette.chromeBgTop.copy(alpha = if (darkTheme) 0.92f else 0.95f),
            palette.chromeBgBottom.copy(alpha = if (darkTheme) 0.95f else 0.91f)
        )
    )
    val inkColor = if (darkTheme) Color.White else palette.accentDeep

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .shadow(elevation = 8.dp, shape = CircleShape, ambientColor = palette.accent.copy(alpha = 0.22f), clip = false)
                .clip(CircleShape)
                .background(glassBg)
                .border(width = 0.9.dp, brush = rimBrush, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = inkColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
