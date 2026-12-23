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
                GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                    accent = Color(0xFF38BDF8),
                    accentDeep = Color(0xFF0284C7),
                    secondaryGlow = Color(0xFF2DD4BF),
                    tertiaryGlow = Color(0xFF3B82F6),
                    bgBase = Color(0xFF0F141D),
                    bgMid1 = Color(0xFF0F141D),
                    bgMid2 = Color(0xFF0F141D),
                    bgEnd = Color(0xFF0F141D),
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
                    secondaryGlow = Color(0xFF3B82F6),
                    tertiaryGlow = Color(0xFFA855F7),
                    bgBase = Color(0xFF0B111C),
                    bgMid1 = Color(0xFF0B111C),
                    bgMid2 = Color(0xFF0B111C),
                    bgEnd = Color(0xFF0B111C),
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
                    secondaryGlow = Color(0xFF2DD4BF),
                    tertiaryGlow = Color(0xFFFBBF24),
                    bgBase = Color(0xFF0C1514),
                    bgMid1 = Color(0xFF0C1514),
                    bgMid2 = Color(0xFF0C1514),
                    bgEnd = Color(0xFF0C1514),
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
                GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                    accent = Color(0xFFFB7185),
                    accentDeep = Color(0xFFE11D48),
                    secondaryGlow = Color(0xFFF472B6),
                    tertiaryGlow = Color(0xFFFBBF24),
                    bgBase = Color(0xFF160D16),
                    bgMid1 = Color(0xFF160D16),
                    bgMid2 = Color(0xFF160D16),
                    bgEnd = Color(0xFF160D16),
                    surfaceBase = Color(0xFF221522),
                    surfaceVariant = Color(0xFF311E31),
                    panelTop = Color(0xFF221522),
                    panelBottom = Color(0xFF221522),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFF472B44),
                    rimBottom = Color(0xFF472B44),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFF1B101B),
                    chromeBgBottom = Color(0xFF1B101B),
                    navPillFill = Color(0x2BFB7185),
                    navPillBorder = Color(0xFFFB7185)
                )
            }
        } else {
            when (style) {
                GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                    accent = Color(0xFF0284C7),
                    accentDeep = Color(0xFF0369A1),
                    secondaryGlow = Color(0xFF0D9488),
                    tertiaryGlow = Color(0xFF1D4ED8),
                    bgBase = Color(0xFFEEF3F8),
                    bgMid1 = Color(0xFFEEF3F8),
                    bgMid2 = Color(0xFFEEF3F8),
                    bgEnd = Color(0xFFEEF3F8),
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
                    secondaryGlow = Color(0xFF2563EB),
                    tertiaryGlow = Color(0xFF7C3AED),
                    bgBase = Color(0xFFEBF5F8),
                    bgMid1 = Color(0xFFEBF5F8),
                    bgMid2 = Color(0xFFEBF5F8),
                    bgEnd = Color(0xFFEBF5F8),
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
                    secondaryGlow = Color(0xFF0D9488),
                    tertiaryGlow = Color(0xFFD97706),
                    bgBase = Color(0xFFECF5F1),
                    bgMid1 = Color(0xFFECF5F1),
                    bgMid2 = Color(0xFFECF5F1),
                    bgEnd = Color(0xFFECF5F1),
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
                GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                    accent = Color(0xFFE11D48),
                    accentDeep = Color(0xFFBE123C),
                    secondaryGlow = Color(0xFFDB2777),
                    tertiaryGlow = Color(0xFF9333EA),
                    bgBase = Color(0xFFFCF2F5),
                    bgMid1 = Color(0xFFFCF2F5),
                    bgMid2 = Color(0xFFFCF2F5),
                    bgEnd = Color(0xFFFCF2F5),
                    surfaceBase = Color(0xFFFFF8FA),
                    surfaceVariant = Color(0xFFF6E2EA),
                    panelTop = Color(0xFFFFF8FA),
                    panelBottom = Color(0xFFFFF8FA),
                    specularTop = Color.Transparent,
                    rimTop = Color(0xFFEBC8D6),
                    rimBottom = Color(0xFFEBC8D6),
                    ambientPrimary = Color.Transparent,
                    ambientSecondary = Color.Transparent,
                    ambientTertiary = Color.Transparent,
                    chromeBgTop = Color(0xFFFDF5F8),
                    chromeBgBottom = Color(0xFFFDF5F8),
                    navPillFill = Color(0x22E11D48),
                    navPillBorder = Color(0xFFE11D48)
                )
            }
        }
    } else if (darkTheme) {
        when (style) {
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = Color(0xFF38BDF8),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF2DD4BF),
                tertiaryGlow = Color(0xFF3B82F6),
                bgBase = Color(0xFF050C1B),
                bgMid1 = Color(0xFF0A1A33),
                bgMid2 = Color(0xFF082438),
                bgEnd = Color(0xFF061126),
                surfaceBase = Color(0xFF0F1B30),
                surfaceVariant = Color(0xFF172844),
                panelTop = Color(0xE01C2E4B),
                panelBottom = Color(0xEE0C1628),
                specularTop = Color(0x2EFFFFFF),
                rimTop = Color(0x527DD3FC),
                rimBottom = Color(0x1E2DD4BF),
                ambientPrimary = Color(0x4238BDF8),
                ambientSecondary = Color(0x302DD4BF),
                ambientTertiary = Color(0x281D4ED8),
                chromeBgTop = Color(0xEA122038),
                chromeBgBottom = Color(0xF608101E),
                navPillFill = Color(0x3638BDF8),
                navPillBorder = Color(0x7A38BDF8)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF22D3EE),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF60A5FA),
                tertiaryGlow = Color(0xFFA855F7),
                bgBase = Color(0xFF040918),
                bgMid1 = Color(0xFF081936),
                bgMid2 = Color(0xFF11153A),
                bgEnd = Color(0xFF060E24),
                surfaceBase = Color(0xFF0B162D),
                surfaceVariant = Color(0xFF122346),
                panelTop = Color(0xE413284D),
                panelBottom = Color(0xF2081226),
                specularTop = Color(0x3622D3EE),
                rimTop = Color(0x7A22D3EE),
                rimBottom = Color(0x2E3B82F6),
                ambientPrimary = Color(0x4606B6D4),
                ambientSecondary = Color(0x343B82F6),
                ambientTertiary = Color(0x2CA855F7),
                chromeBgTop = Color(0xEE0D1E3D),
                chromeBgBottom = Color(0xF8060E1F),
                navPillFill = Color(0x3B22D3EE),
                navPillBorder = Color(0x9922D3EE)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF34D399),
                accentDeep = Color(0xFF059669),
                secondaryGlow = Color(0xFF2DD4BF),
                tertiaryGlow = Color(0xFFFBBF24),
                bgBase = Color(0xFF04100F),
                bgMid1 = Color(0xFF092320),
                bgMid2 = Color(0xFF0D2821),
                bgEnd = Color(0xFF061613),
                surfaceBase = Color(0xFF0C201E),
                surfaceVariant = Color(0xFF14312E),
                panelTop = Color(0xDF163733),
                panelBottom = Color(0xEF091A18),
                specularTop = Color(0x306EE7B7),
                rimTop = Color(0x6034D399),
                rimBottom = Color(0x202DD4BF),
                ambientPrimary = Color(0x4010B981),
                ambientSecondary = Color(0x3014B8A6),
                ambientTertiary = Color(0x24F59E0B),
                chromeBgTop = Color(0xEA102825),
                chromeBgBottom = Color(0xF6061412),
                navPillFill = Color(0x3634D399),
                navPillBorder = Color(0x8034D399)
            )
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = Color(0xFFFB7185),
                accentDeep = Color(0xFFE11D48),
                secondaryGlow = Color(0xFFF472B6),
                tertiaryGlow = Color(0xFFFBBF24),
                bgBase = Color(0xFF140813),
                bgMid1 = Color(0xFF261025),
                bgMid2 = Color(0xFF2A1230),
                bgEnd = Color(0xFF180A19),
                surfaceBase = Color(0xFF231124),
                surfaceVariant = Color(0xFF341A36),
                panelTop = Color(0xE23A1C3B),
                panelBottom = Color(0xF01C0D1E),
                specularTop = Color(0x32FDA4AF),
                rimTop = Color(0x68FB7185),
                rimBottom = Color(0x2CF472B6),
                ambientPrimary = Color(0x42E11D48),
                ambientSecondary = Color(0x32A855F7),
                ambientTertiary = Color(0x24F59E0B),
                chromeBgTop = Color(0xEA2B142C),
                chromeBgBottom = Color(0xF6140915),
                navPillFill = Color(0x38FB7185),
                navPillBorder = Color(0x88FB7185)
            )
        }
    } else {
        // Fresh, airy frosted light multi-gradients — luminous color washes with crisp dark-ink legibility
        when (style) {
            GlossThemeStyle.LIQUID_GLASS -> GlossPalette(
                accent = Color(0xFF0284C7),
                accentDeep = Color(0xFF0369A1),
                secondaryGlow = Color(0xFF0D9488),
                tertiaryGlow = Color(0xFF2563EB),
                bgBase = Color(0xFFE4F0FC),
                bgMid1 = Color(0xFFD5E9FA),
                bgMid2 = Color(0xFFD3EFEF),
                bgEnd = Color(0xFFDCE8FA),
                surfaceBase = Color(0xFFECF4FC),
                surfaceVariant = Color(0xFFCDE2F4),
                panelTop = Color(0xF4F3F9FF),
                panelBottom = Color(0xECDDEBF8),
                specularTop = Color(0x55FFFFFF),
                rimTop = Color(0x94FFFFFF),
                rimBottom = Color(0x785692C8),
                ambientPrimary = Color(0x4638BDF8),
                ambientSecondary = Color(0x342DD4BF),
                ambientTertiary = Color(0x241D4ED8),
                chromeBgTop = Color(0xF5E5F1FB),
                chromeBgBottom = Color(0xF0D4E6F6),
                navPillFill = Color(0x2E0284C7),
                navPillBorder = Color(0x860284C7)
            )
            GlossThemeStyle.NEON_CYBER -> GlossPalette(
                accent = Color(0xFF0891B2),
                accentDeep = Color(0xFF0284C7),
                secondaryGlow = Color(0xFF2563EB),
                tertiaryGlow = Color(0xFF7C3AED),
                bgBase = Color(0xFFE0F5FB),
                bgMid1 = Color(0xFFCBEBF8),
                bgMid2 = Color(0xFFD8E4FA),
                bgEnd = Color(0xFFE4DCF8),
                surfaceBase = Color(0xFFE9F6FB),
                surfaceVariant = Color(0xFFC4E5F4),
                panelTop = Color(0xF4EFFAFF),
                panelBottom = Color(0xECD6ECF8),
                specularTop = Color(0x55FFFFFF),
                rimTop = Color(0x9022D3EE),
                rimBottom = Color(0x726366F1),
                ambientPrimary = Color(0x4606B6D4),
                ambientSecondary = Color(0x343B82F6),
                ambientTertiary = Color(0x268B5CF6),
                chromeBgTop = Color(0xF5DFF2FA),
                chromeBgBottom = Color(0xF0CDE8F5),
                navPillFill = Color(0x3006B6D4),
                navPillBorder = Color(0x8C0891B2)
            )
            GlossThemeStyle.AURORA_EMERALD -> GlossPalette(
                accent = Color(0xFF059669),
                accentDeep = Color(0xFF047857),
                secondaryGlow = Color(0xFF0D9488),
                tertiaryGlow = Color(0xFFD97706),
                bgBase = Color(0xFFE2F6EE),
                bgMid1 = Color(0xFFCBEFE2),
                bgMid2 = Color(0xFFD6F0E9),
                bgEnd = Color(0xFFF3F0DC),
                surfaceBase = Color(0xFFEBF7F2),
                surfaceVariant = Color(0xFFC4E7DA),
                panelTop = Color(0xF4F2FBF7),
                panelBottom = Color(0xECD7EFE6),
                specularTop = Color(0x55FFFFFF),
                rimTop = Color(0x8834D399),
                rimBottom = Color(0x6E14B8A6),
                ambientPrimary = Color(0x4210B981),
                ambientSecondary = Color(0x3014B8A6),
                ambientTertiary = Color(0x2AFBBF24),
                chromeBgTop = Color(0xF5E1F3EC),
                chromeBgBottom = Color(0xF0CFEADF),
                navPillFill = Color(0x2E059669),
                navPillBorder = Color(0x86059669)
            )
            GlossThemeStyle.ROYAL_AMETHYST -> GlossPalette(
                accent = Color(0xFFE11D48),
                accentDeep = Color(0xFFBE123C),
                secondaryGlow = Color(0xFFEC4899),
                tertiaryGlow = Color(0xFFF59E0B),
                bgBase = Color(0xFFFFEFF4),
                bgMid1 = Color(0xFFFCE0EC),
                bgMid2 = Color(0xFFF4E2FA),
                bgEnd = Color(0xFFFFF1E4),
                surfaceBase = Color(0xFFFFF6F9),
                surfaceVariant = Color(0xFFF7D8E6),
                panelTop = Color(0xF5FFF9FB),
                panelBottom = Color(0xEDF8E2EC),
                specularTop = Color(0x60FFFFFF),
                rimTop = Color(0x94FFFFFF),
                rimBottom = Color(0x74F472B6),
                ambientPrimary = Color(0x40FB7185),
                ambientSecondary = Color(0x30EC4899),
                ambientTertiary = Color(0x2EFDE68A),
                chromeBgTop = Color(0xF6FDECF2),
                chromeBgBottom = Color(0xF2F6DCE8),
                navPillFill = Color(0x2EE11D48),
                navPillBorder = Color(0x88E11D48)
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
    val animatedPrimaryDeep by animateColorAsState(palette.accentDeep, tween(280), label = "themePrimaryDeep")
    val animatedSecondary by animateColorAsState(palette.secondaryGlow, tween(280), label = "themeSecondary")
    val animatedTertiary by animateColorAsState(palette.tertiaryGlow, tween(280), label = "themeTertiary")
    val animatedBg by animateColorAsState(palette.bgBase, tween(280), label = "themeBg")
    val animatedSurface by animateColorAsState(palette.surfaceBase, tween(280), label = "themeSurface")
    val animatedVariant by animateColorAsState(palette.surfaceVariant, tween(280), label = "themeVariant")
    val animatedChromeTop by animateColorAsState(palette.chromeBgTop, tween(280), label = "themeChromeTop")

    val colorScheme = if (darkTheme) {
        val isRoseVelvet = glossStyle == GlossThemeStyle.ROYAL_AMETHYST
        val onPrimaryInk = if (isRoseVelvet) Color(0xFF1F0610) else Color(0xFF04101B)
        darkColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryInk,
            primaryContainer = animatedPrimaryDeep.copy(alpha = 0.34f),
            onPrimaryContainer = Color(0xFFF8FAFC),
            secondary = animatedSecondary,
            onSecondary = Color(0xFF07131E),
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimary,
            tertiary = animatedTertiary,
            onTertiary = Color(0xFF160E04),
            tertiaryContainer = animatedTertiary.copy(alpha = 0.22f),
            onTertiaryContainer = animatedTertiary,
            background = animatedBg,
            onBackground = Color(0xFFF4F6FA),
            surface = animatedSurface,
            onSurface = Color(0xFFF4F6FA),
            surfaceVariant = animatedVariant,
            onSurfaceVariant = if (isRoseVelvet) Color(0xFFD6B4C6) else Color(0xFFA7B8D0),
            surfaceContainerLowest = animatedBg,
            surfaceContainerLow = animatedChromeTop.copy(alpha = 1f),
            surfaceContainer = animatedSurface,
            surfaceContainerHigh = animatedVariant,
            surfaceContainerHighest = animatedVariant.copy(alpha = 0.92f),
            outline = palette.rimTop.copy(alpha = 0.55f),
            outlineVariant = palette.rimBottom.copy(alpha = 0.38f),
            error = LumenRose,
            onError = Color.White
        )
    } else {
        val isRoseVelvet = glossStyle == GlossThemeStyle.ROYAL_AMETHYST
        val onBgInk = if (isRoseVelvet) Color(0xFF2B1220) else Color(0xFF102132)
        val onVariantInk = if (isRoseVelvet) Color(0xFF6B4257) else Color(0xFF3E5269)
        lightColorScheme(
            primary = animatedPrimary,
            onPrimary = Color.White,
            primaryContainer = animatedVariant,
            onPrimaryContainer = animatedPrimaryDeep,
            secondary = animatedSecondary,
            onSecondary = Color.White,
            secondaryContainer = palette.navPillFill,
            onSecondaryContainer = animatedPrimaryDeep,
            tertiary = animatedTertiary,
            onTertiary = Color.White,
            tertiaryContainer = animatedTertiary.copy(alpha = 0.16f),
            onTertiaryContainer = onBgInk,
            background = animatedBg,
            onBackground = onBgInk,
            surface = animatedSurface,
            onSurface = onBgInk,
            surfaceVariant = animatedVariant,
            onSurfaceVariant = onVariantInk,
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = animatedSurface,
            surfaceContainer = animatedSurface,
            surfaceContainerHigh = animatedVariant,
            surfaceContainerHighest = animatedVariant,
            outline = animatedPrimary.copy(alpha = 0.34f),
            outlineVariant = animatedPrimary.copy(alpha = 0.18f),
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
 * Adaptive backdrop: 4-stop diagonal multi-gradient with 3 radial ambient light orbs
 * (Primary, Secondary, and Tertiary Aura) when Gradient Themes is enabled,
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
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            palette.bgBase,
                            palette.bgMid1,
                            palette.bgMid2,
                            palette.bgEnd
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
                val maxDim = size.maxDimension
                // 1. Primary ambient glow orb (top-right aurora)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPrimary, Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.08f),
                        radius = maxDim * 0.68f
                    ),
                    radius = maxDim * 0.68f,
                    center = Offset(size.width * 0.86f, size.height * 0.08f)
                )
                // 2. Secondary ambient glow orb (bottom-left velvet)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientSecondary, Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.88f),
                        radius = maxDim * 0.66f
                    ),
                    radius = maxDim * 0.66f,
                    center = Offset(size.width * 0.14f, size.height * 0.88f)
                )
                // 3. Tertiary aura shimmer orb (mid-horizon harmonic blend)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientTertiary, Color.Transparent),
                        center = Offset(size.width * 0.24f, size.height * 0.28f),
                        radius = maxDim * 0.56f
                    ),
                    radius = maxDim * 0.56f,
                    center = Offset(size.width * 0.24f, size.height * 0.28f)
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
 * Adaptive surface panel: raised theme-tinted liquid-glass bevel in Gradient mode,
 * or crisp flat matte surface with a clean hairline border in Solid mode.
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
        modifier.raisedBevel(
            darkTheme = darkTheme,
            cornerRadius = cornerRadius,
            topColor = palette.panelTop.copy(alpha = if (darkTheme) 0.78f else 0.86f),
            bottomColor = palette.panelBottom.copy(alpha = if (darkTheme) 0.68f else 0.74f),
            accentRim = palette.rimTop.copy(alpha = if (darkTheme) 0.38f else 0.72f),
            borderWidth = 0.75.dp,
            lipDepth = 0.dp
        )
    } else {
        modifier
            .clip(panelShape)
            .background(palette.surfaceBase.copy(alpha = 0.94f))
            .border(
                width = 0.7.dp,
                color = palette.rimTop.copy(alpha = 0.55f),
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
 * High-contrast theme-tinted crystal-glass pill with a luminous glossy rim border,
 * designed to float screen action titles ("Adjust Crop", "Filter Studio", "Export Document")
 * cleanly above the bottom dock and stay 100% legible over scanned pages.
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
            if (darkTheme) palette.rimTop.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.92f),
            accent.copy(alpha = 0.75f),
            palette.rimBottom.copy(alpha = 0.42f)
        )
    )
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            palette.chromeBgTop.copy(alpha = if (darkTheme) 0.92f else 0.94f),
            palette.chromeBgBottom.copy(alpha = if (darkTheme) 0.95f else 0.90f)
        )
    )
    val inkColor = if (darkTheme) Color.White else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = shape, ambientColor = accent.copy(alpha = 0.25f), clip = false)
            .clip(shape)
            .background(glassBg)
            .border(
                width = 1.15.dp,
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
            color = inkColor,
            maxLines = 1
        )
    }
}

/**
 * Ergonomic thumb-zone theme-tinted crystal-glass Back button sitting on the left of the stage title pill line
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
            if (darkTheme) palette.rimTop.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.92f),
            palette.accent.copy(alpha = 0.75f),
            palette.rimBottom.copy(alpha = 0.38f)
        )
    )
    val glassBg = Brush.verticalGradient(
        colors = listOf(
            palette.chromeBgTop.copy(alpha = if (darkTheme) 0.92f else 0.94f),
            palette.chromeBgBottom.copy(alpha = if (darkTheme) 0.95f else 0.90f)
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
                .shadow(elevation = 8.dp, shape = CircleShape, ambientColor = palette.accent.copy(alpha = 0.25f), clip = false)
                .clip(CircleShape)
                .background(glassBg)
                .border(width = 1.15.dp, brush = rimBrush, shape = CircleShape),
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


