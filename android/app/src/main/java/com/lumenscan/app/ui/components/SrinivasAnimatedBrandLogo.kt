package com.lumenscan.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lumenscan.app.R
import com.lumenscan.app.ui.theme.LocalGlossPalette
import kotlin.math.roundToInt

/**
 * Embedded rose-gold calligraphic "Srinivas" signature logo with a slow-reverb diagonal
 * specular light beam masked strictly onto the letter strokes via Offscreen SrcAtop compositing.
 */
@Composable
fun SrinivasAnimatedBrandLogo(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    logoHeight: Dp = 40.dp
) {
    val context = LocalContext.current
    val gloss = LocalGlossPalette.current

    val logoBitmap = remember(context) {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        BitmapFactory.decodeResource(context.resources, R.drawable.srinivas_brand_logo, opts)
            ?.asImageBitmap()
    }

    val aspectRatio = remember(logoBitmap) {
        if (logoBitmap != null && logoBitmap.height > 0) {
            logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
        } else {
            3.67f
        }
    }
    val logoWidth = logoHeight * aspectRatio

    // Smooth living entrance bloom
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val enterScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "brandLogoEnterScale"
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 520, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)),
        label = "brandLogoEnterAlpha"
    )

    // Slow-reverb cinematic diagonal light beam cycle (4.4s smooth glide + gentle echo + pause)
    val infinite = rememberInfiniteTransition(label = "srinivasLightBeam")
    val rawPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "srinivasBeamPhase"
    )
    val ambientPulse by infinite.animateFloat(
        initialValue = 0.0f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "srinivasAmbientPulse"
    )

    // Smooth cubic ease-in-out during the first 64% of the cycle, then tranquil breathing rest
    val sweepEasing = remember { CubicBezierEasing(0.32f, 0.04f, 0.24f, 0.98f) }
    val primaryT = if (rawPhase <= 0.64f) {
        sweepEasing.transform((rawPhase / 0.64f).coerceIn(0f, 1f))
    } else {
        1.15f
    }
    // Secondary trailing "slow reverb" echo beam delayed slightly behind the main gleam
    val echoT = if (rawPhase in 0.10f..0.82f) {
        sweepEasing.transform(((rawPhase - 0.10f) / 0.72f).coerceIn(0f, 1f))
    } else {
        -0.5f
    }

    val accentGlow = gloss.accent

    Box(
        modifier = modifier
            .width(logoWidth)
            .height(logoHeight)
            .graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
            },
        contentAlignment = Alignment.CenterStart
    ) {
        if (logoBitmap != null) {
            // Layer 1: Soft contact shadow underneath (excluded from light beam!)
            Canvas(
                modifier = Modifier
                    .width(logoWidth)
                    .height(logoHeight)
            ) {
                val dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)
                )
                val shadowDx = (0.8.dp.toPx()).roundToInt()
                val shadowDy = (1.1.dp.toPx()).roundToInt()
                drawImage(
                    image = logoBitmap,
                    dstOffset = IntOffset(shadowDx, shadowDy),
                    dstSize = dstSize,
                    alpha = if (darkTheme) 0.42f else 0.30f,
                    colorFilter = ColorFilter.tint(
                        color = if (darkTheme) Color(0xFF000000) else Color(0xFF3E1F14),
                        blendMode = BlendMode.SrcIn
                    ),
                    filterQuality = FilterQuality.High
                )
            }

            // Layer 2: Offscreen letter-only layer so SrcAtop diagonal light beams hit STRICTLY the letters!
            Canvas(
                modifier = Modifier
                    .width(logoWidth)
                    .height(logoHeight)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
            ) {
                val dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)
                )

                // Original embedded rose-gold metallic calligraphy logo
                drawImage(
                    image = logoBitmap,
                    dstOffset = IntOffset.Zero,
                    dstSize = dstSize,
                    alpha = 1f,
                    filterQuality = FilterQuality.High
                )

                // In Light Mode, softly deepen copper richness so delicate curves stay jewel-crisp
                if (!darkTheme) {
                    drawRect(
                        color = Color(0x285A2616),
                        blendMode = BlendMode.SrcAtop
                    )
                }

                // Subtle living metallic shimmer breath strictly on the letters
                drawRect(
                    color = Color(0xFFFFE7D1).copy(alpha = (if (darkTheme) 0.06f else 0.04f) * ambientPulse),
                    blendMode = BlendMode.SrcAtop
                )

                // Primary Diagonal Specular Light Beam (slow-reverb glide strictly inside letter strokes)
                if (primaryT in -0.05f..1.05f) {
                    val beamW = size.width * 0.24f
                    val slantX = size.height * 0.58f
                    val centerX = -beamW + primaryT * (size.width + beamW * 2.2f)
                    val primaryBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFFFFD8B0).copy(alpha = if (darkTheme) 0.40f else 0.32f),
                            Color(0xFFFFFFFF).copy(alpha = if (darkTheme) 0.94f else 0.86f),
                            Color(0xFFFFE5C8).copy(alpha = if (darkTheme) 0.46f else 0.36f),
                            Color.Transparent
                        ),
                        start = Offset(centerX - beamW * 0.5f, 0f),
                        end = Offset(centerX + beamW * 0.5f + slantX, size.height)
                    )
                    drawRect(
                        brush = primaryBrush,
                        blendMode = BlendMode.SrcAtop
                    )
                }

                // Secondary Trailing "Slow Reverb" Echo Sheen
                if (echoT in 0.0f..1.0f) {
                    val echoW = size.width * 0.34f
                    val slantX = size.height * 0.62f
                    val echoX = -echoW + echoT * (size.width + echoW * 2.0f)
                    val echoBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentGlow.copy(alpha = if (darkTheme) 0.22f else 0.16f),
                            Color(0xFFFFF0DD).copy(alpha = if (darkTheme) 0.48f else 0.38f),
                            accentGlow.copy(alpha = if (darkTheme) 0.16f else 0.12f),
                            Color.Transparent
                        ),
                        start = Offset(echoX - echoW * 0.5f, 0f),
                        end = Offset(echoX + echoW * 0.5f + slantX, size.height)
                    )
                    drawRect(
                        brush = echoBrush,
                        blendMode = BlendMode.SrcAtop
                    )
                }
            }
        }
    }
}
