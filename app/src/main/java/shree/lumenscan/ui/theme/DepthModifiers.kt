package shree.lumenscan.ui.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Fluid Editorial Surface System.
 *
 * Uses LocalGlossPalette and LocalGradientThemesEnabled so every floating dock,
 * translucent surface, tonal well, and hairline divider mirrors the active theme automatically.
 */

/**
 * Soft theme-tinted tonal container wash for search tracks, chips, and subtle inset strips.
 */
@Composable
fun Modifier.embeddedWell(
    darkTheme: Boolean,
    cornerRadius: Dp = 16.dp,
    tint: Color? = null,
    accentBorder: Color? = null,
    strokeWidth: Dp = 0.65.dp
): Modifier {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    return this
        .clip(RoundedCornerShape(cornerRadius))
        .drawWithCache {
            val r = cornerRadius.toPx()
            val cr = CornerRadius(r, r)

            val fillTop = tint?.copy(alpha = if (darkTheme) 0.22f else 0.14f)
                ?: if (gradientEnabled) {
                    palette.surfaceVariant.copy(alpha = if (darkTheme) 0.72f else 0.76f)
                } else {
                    palette.surfaceVariant.copy(alpha = if (darkTheme) 0.84f else 0.88f)
                }
            val fillBottom = tint?.copy(alpha = if (darkTheme) 0.14f else 0.08f)
                ?: if (gradientEnabled) {
                    palette.surfaceBase.copy(alpha = if (darkTheme) 0.62f else 0.68f)
                } else {
                    palette.surfaceVariant.copy(alpha = if (darkTheme) 0.84f else 0.88f)
                }

            val fillBrush = Brush.verticalGradient(listOf(fillTop, fillBottom))
            //eng Use subtle accent-tinted hairline border on light themes so inset inputs read cleanly.
            val borderColor = accentBorder?.copy(alpha = if (darkTheme) 0.46f else 0.38f)
                ?: if (darkTheme) palette.rimTop.copy(alpha = 0.22f) else palette.accent.copy(alpha = 0.16f)
            val strokePx = strokeWidth.toPx()

            onDrawBehind {
                drawRoundRect(brush = fillBrush, cornerRadius = cr)
                if (strokePx > 0f) {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                        size = Size(
                            (size.width - strokePx).coerceAtLeast(0f),
                            (size.height - strokePx).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius((r - strokePx * 0.5f).coerceAtLeast(0f)),
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
}

/**
 * Airy frosted translucent surface powered by LocalGlossPalette.
 */
@Composable
fun Modifier.raisedBevel(
    darkTheme: Boolean,
    cornerRadius: Dp = 18.dp,
    topColor: Color? = null,
    bottomColor: Color? = null,
    accentRim: Color? = null,
    borderWidth: Dp = 0.7.dp,
    @Suppress("UNUSED_PARAMETER") lipDepth: Dp = 0.dp
): Modifier {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    return this
        .clip(RoundedCornerShape(cornerRadius))
        .drawWithCache {
            val r = cornerRadius.toPx()
            val cr = CornerRadius(r, r)
            val strokePx = borderWidth.toPx()

            //eng Higher surface opacity and sharper hairline border give cards crisp flatbed-studio definition.
            val bodyTop = topColor?.copy(alpha = topColor.alpha.coerceAtMost(if (darkTheme) 0.94f else 0.97f))
                ?: if (gradientEnabled) {
                    palette.panelTop.copy(alpha = if (darkTheme) 0.92f else 0.96f)
                } else {
                    palette.surfaceBase.copy(alpha = 0.98f)
                }
            val bodyBottom = bottomColor?.copy(alpha = bottomColor.alpha.coerceAtMost(if (darkTheme) 0.90f else 0.94f))
                ?: if (gradientEnabled) {
                    palette.panelBottom.copy(alpha = if (darkTheme) 0.87f else 0.91f)
                } else {
                    palette.surfaceBase.copy(alpha = 0.98f)
                }

            val bodyBrush = Brush.verticalGradient(listOf(bodyTop, bodyBottom))

            val rimTopColor = accentRim?.copy(alpha = if (darkTheme) 0.38f else 0.24f)
                ?: if (darkTheme) palette.rimTop.copy(alpha = 0.28f) else palette.accent.copy(alpha = 0.16f)
            val rimBottomColor = accentRim?.copy(alpha = if (darkTheme) 0.16f else 0.14f)
                ?: if (darkTheme) palette.rimBottom.copy(alpha = 0.16f) else palette.accent.copy(alpha = 0.12f)
            val rimBrush = Brush.verticalGradient(listOf(rimTopColor, rimBottomColor))

            onDrawBehind {
                drawRoundRect(brush = bodyBrush, cornerRadius = cr)
                if (strokePx > 0f) {
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                        size = Size(
                            (size.width - strokePx).coerceAtLeast(0f),
                            (size.height - strokePx).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius((r - strokePx * 0.5f).coerceAtLeast(0f)),
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
}

/**
 * Luminous fluid gradient pill/button without boxy bevel edges.
 */
fun Modifier.raisedAccentButton(
    accentDeep: Color,
    accentBright: Color,
    cornerRadius: Dp = 24.dp
): Modifier = this
    .shadow(
        elevation = 8.dp,
        shape = RoundedCornerShape(cornerRadius),
        ambientColor = accentBright.copy(alpha = 0.35f),
        spotColor = accentDeep.copy(alpha = 0.45f),
        clip = false
    )
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val bodyBrush = Brush.linearGradient(
            colors = listOf(accentBright, accentDeep),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val rimBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.08f))
        )
        val strokePx = 0.75.dp.toPx()
        onDrawBehind {
            drawRoundRect(brush = bodyBrush, cornerRadius = cr)
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                size = Size(
                    (size.width - strokePx).coerceAtLeast(0f),
                    (size.height - strokePx).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius((r - strokePx * 0.5f).coerceAtLeast(0f)),
                style = Stroke(width = strokePx)
            )
        }
    }

/**
 * Theme-driven floating translucent glass pill / dock surface with gentle ambient shadow and soft rim.
 */
@Composable
fun Modifier.floatingGlassDock(
    darkTheme: Boolean,
    cornerRadius: Dp = 28.dp,
    fillTop: Color? = null,
    fillBottom: Color? = null,
    accentRim: Color? = null,
    elevation: Dp = 10.dp
): Modifier {
    val palette = LocalGlossPalette.current
    val gradientEnabled = LocalGradientThemesEnabled.current
    val resolvedAccent = accentRim ?: palette.accent
    return this
        .shadow(
            elevation = elevation,
            shape = RoundedCornerShape(cornerRadius),
            ambientColor = resolvedAccent.copy(alpha = if (darkTheme) 0.30f else 0.16f),
            spotColor = resolvedAccent.copy(alpha = if (darkTheme) 0.38f else 0.20f),
            clip = false
        )
        .clip(RoundedCornerShape(cornerRadius))
        .drawWithCache {
            val r = cornerRadius.toPx()
            val cr = CornerRadius(r, r)
            val baseColor = palette.surfaceBase.copy(alpha = if (darkTheme) 0.96f else 0.98f)
            val top = fillTop ?: if (gradientEnabled) {
                palette.panelTop.copy(alpha = if (darkTheme) 0.62f else 0.45f)
            } else {
                baseColor
            }
            val bottom = fillBottom ?: if (gradientEnabled) {
                palette.panelBottom.copy(alpha = if (darkTheme) 0.52f else 0.35f)
            } else {
                baseColor
            }
            val fillBrush = Brush.verticalGradient(listOf(top, bottom))
            val rimBrush = Brush.verticalGradient(
                listOf(
                    if (darkTheme) palette.rimTop.copy(alpha = 0.50f) else resolvedAccent.copy(alpha = 0.32f),
                    resolvedAccent.copy(alpha = if (darkTheme) 0.28f else 0.20f)
                )
            )
            val strokePx = 0.9.dp.toPx()
            onDrawBehind {
                if (fillTop == null) {
                    drawRoundRect(color = baseColor, cornerRadius = cr)
                }
                drawRoundRect(brush = fillBrush, cornerRadius = cr)
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                    size = Size(
                        (size.width - strokePx).coerceAtLeast(0f),
                        (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius((r - strokePx * 0.5f).coerceAtLeast(0f)),
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Whisper-thin theme-tinted hairline divider separating editorial items cleanly.
 */
@Composable
fun EmbeddedGrooveDivider(
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .drawWithCache {
                val color = palette.accent.copy(alpha = if (darkTheme) 0.22f else 0.18f)
                val fadeBrush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, color, color, Color.Transparent)
                )
                onDrawBehind {
                    drawRect(brush = fadeBrush)
                }
            }
    )
}
