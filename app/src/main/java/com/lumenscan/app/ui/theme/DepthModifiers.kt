package com.lumenscan.app.ui.theme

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
 * Replaces heavy boxed 3D bevels and sunken wells with airy, translucent tonal washes,
 * whisper-thin hairlines, and soft diffused elevation — zero per-frame allocations.
 */

/**
 * Soft tonal container wash (replaces heavy carved wells).
 * Works cleanly for search pills, segmented tracks, and subtle background washes without dark inner boxes.
 */
fun Modifier.embeddedWell(
    darkTheme: Boolean,
    cornerRadius: Dp = 16.dp,
    tint: Color? = null,
    accentBorder: Color? = null,
    strokeWidth: Dp = 0.65.dp
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)

        val fillTop = tint?.copy(alpha = if (darkTheme) 0.16f else 0.11f)
            ?: if (darkTheme) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.62f)
        val fillBottom = tint?.copy(alpha = if (darkTheme) 0.10f else 0.07f)
            ?: if (darkTheme) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.44f)

        val fillBrush = Brush.verticalGradient(listOf(fillTop, fillBottom))
        val borderColor = accentBorder?.copy(alpha = if (darkTheme) 0.50f else 0.42f)
            ?: if (darkTheme) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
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

/**
 * Airy frosted translucent surface (replaces heavy 3D keycap bevels).
 */
fun Modifier.raisedBevel(
    darkTheme: Boolean,
    cornerRadius: Dp = 18.dp,
    topColor: Color? = null,
    bottomColor: Color? = null,
    accentRim: Color? = null,
    borderWidth: Dp = 0.65.dp,
    @Suppress("UNUSED_PARAMETER") lipDepth: Dp = 0.dp
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val strokePx = borderWidth.toPx()

        val bodyTop = topColor?.copy(alpha = topColor.alpha.coerceAtMost(if (darkTheme) 0.80f else 0.82f))
            ?: if (darkTheme) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.72f)
        val bodyBottom = bottomColor?.copy(alpha = bottomColor.alpha.coerceAtMost(if (darkTheme) 0.72f else 0.68f))
            ?: if (darkTheme) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.52f)

        val bodyBrush = Brush.verticalGradient(listOf(bodyTop, bodyBottom))

        val rimTopColor = accentRim?.copy(alpha = if (darkTheme) 0.55f else 0.45f)
            ?: Color.White.copy(alpha = if (darkTheme) 0.14f else 0.70f)
        val rimBottomColor = accentRim?.copy(alpha = if (darkTheme) 0.25f else 0.22f)
            ?: Color.Black.copy(alpha = if (darkTheme) 0.12f else 0.05f)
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
 * Floating translucent glass pill / dock surface with gentle ambient shadow and soft rim.
 */
fun Modifier.floatingGlassDock(
    darkTheme: Boolean,
    cornerRadius: Dp = 28.dp,
    fillTop: Color? = null,
    fillBottom: Color? = null,
    accentRim: Color? = null,
    elevation: Dp = 10.dp
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = RoundedCornerShape(cornerRadius),
        ambientColor = (accentRim ?: Color.Black).copy(alpha = if (darkTheme) 0.38f else 0.14f),
        spotColor = (accentRim ?: Color.Black).copy(alpha = if (darkTheme) 0.45f else 0.16f),
        clip = false
    )
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val top = fillTop ?: if (darkTheme) Color(0xE8131B2B) else Color(0xECFFFFFF)
        val bottom = fillBottom ?: if (darkTheme) Color(0xEE0D1422) else Color(0xE2FFF8FA)
        val fillBrush = Brush.verticalGradient(listOf(top, bottom))
        val rimBrush = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (darkTheme) 0.18f else 0.88f),
                (accentRim ?: Color.Black).copy(alpha = if (darkTheme) 0.16f else 0.08f)
            )
        )
        val strokePx = 0.75.dp.toPx()
        onDrawBehind {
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

/**
 * Whisper-thin hairline divider that separates editorial list items cleanly without boxy frames.
 */
@Composable
fun EmbeddedGrooveDivider(
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .drawWithCache {
                val color = if (darkTheme) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.Black.copy(alpha = 0.065f)
                }
                val fadeBrush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, color, color, Color.Transparent)
                )
                onDrawBehind {
                    drawRect(brush = fadeBrush)
                }
            }
    )
}
