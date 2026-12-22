package com.lumenscan.app.ui.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Zero-RAM 3D Embedded Depth Design System.
 *
 * All bevels, inner shadows, specular highlights, and carved grooves are painted purely via
 * cached vector gradients in [drawWithCache] — zero offscreen bitmaps, zero BlurMaskFilter,
 * zero RenderEffect layers, zero per-frame allocations inside scrolling lists.
 */

/**
 * Recessed / carved-in 3D well (for search inputs, segmented tracks, storage gauges, icon wells,
 * and inset detail containers). Gives unmistakable physical depth with almost zero GPU/RAM cost.
 */
fun Modifier.embeddedWell(
    darkTheme: Boolean,
    cornerRadius: Dp = 12.dp,
    tint: Color? = null,
    accentBorder: Color? = null,
    strokeWidth: Dp = 0.85.dp
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val insetTop = (2.2.dp.toPx()).coerceAtMost(size.height * 0.25f)
        val insetSide = (1.dp.toPx()).coerceAtMost(size.width * 0.08f)

        val baseTop = tint?.copy(alpha = if (darkTheme) 0.22f else 0.16f)
            ?: if (darkTheme) Color(0x8A03060C) else Color(0x2830475E)
        val baseBottom = tint?.copy(alpha = if (darkTheme) 0.14f else 0.10f)
            ?: if (darkTheme) Color(0x5A0A1220) else Color(0x1647617A)

        val fillBrush = Brush.verticalGradient(listOf(baseTop, baseBottom))

        // Top ambient shadow pooling inside the recessed cavity
        val innerShadowBrush = Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = if (darkTheme) 0.56f else 0.20f),
                Color.Black.copy(alpha = if (darkTheme) 0.18f else 0.05f),
                Color.Transparent
            ),
            startY = 0f,
            endY = (r * 0.85f).coerceAtLeast(8.dp.toPx())
        )

        // Subtle lower catch-light on the bottom inner lip
        val bottomCatchLight = Color.White.copy(alpha = if (darkTheme) 0.11f else 0.55f)
        val borderBrush = if (accentBorder != null) {
            Brush.verticalGradient(
                listOf(
                    accentBorder.copy(alpha = 0.65f),
                    accentBorder.copy(alpha = 0.35f)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color.Black.copy(alpha = if (darkTheme) 0.62f else 0.24f),
                    Color.White.copy(alpha = if (darkTheme) 0.10f else 0.52f)
                )
            )
        }
        val strokePx = strokeWidth.toPx()

        onDrawBehind {
            drawRoundRect(brush = fillBrush, cornerRadius = cr)
            drawRoundRect(
                brush = innerShadowBrush,
                topLeft = Offset(0f, 0f),
                size = Size(size.width, (r * 0.9f).coerceAtLeast(10.dp.toPx()).coerceAtMost(size.height)),
                cornerRadius = cr
            )
            // Bottom outer lip specular catch-light
            drawLine(
                color = bottomCatchLight,
                start = Offset(r * 0.55f, size.height - strokePx * 0.5f),
                end = Offset((size.width - r * 0.55f).coerceAtLeast(r * 0.55f), size.height - strokePx * 0.5f),
                strokeWidth = strokePx.coerceAtLeast(1f)
            )
            drawRoundRect(
                brush = borderBrush,
                topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                size = Size(
                    (size.width - strokePx).coerceAtLeast(0f),
                    (size.height - strokePx).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius((r - strokePx * 0.5f).coerceAtLeast(0f)),
                style = Stroke(width = strokePx)
            )
            // Tiny top inner crease reinforcement
            if (size.width > insetSide * 4f) {
                drawLine(
                    color = Color.Black.copy(alpha = if (darkTheme) 0.35f else 0.12f),
                    start = Offset(r * 0.5f, insetTop * 0.45f),
                    end = Offset((size.width - r * 0.5f).coerceAtLeast(r * 0.5f), insetTop * 0.45f),
                    strokeWidth = 0.75.dp.toPx()
                )
            }
        }
    }

/**
 * Tactile extruded / raised 3D bevel surface (for cards, active pills, docks, and keycap buttons).
 * Simulates physical elevation with a top specular edge, directional body gradient, and a
 * darker bottom thickness lip — zero shadow layers or offscreen GPU allocations.
 */
fun Modifier.raisedBevel(
    darkTheme: Boolean,
    cornerRadius: Dp = 14.dp,
    topColor: Color? = null,
    bottomColor: Color? = null,
    accentRim: Color? = null,
    borderWidth: Dp = 1.dp,
    lipDepth: Dp = 1.8.dp
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val lipPx = lipDepth.toPx().coerceAtMost(size.height * 0.2f)
        val strokePx = borderWidth.toPx()

        val bodyTop = topColor ?: if (darkTheme) Color(0xFF19263D) else Color(0xFFE7EEF5)
        val bodyBottom = bottomColor ?: if (darkTheme) Color(0xFF0E1728) else Color(0xFFD2DFEC)

        val bodyBrush = Brush.verticalGradient(listOf(bodyTop, bodyBottom))

        // Top specular sheen inside the upper bevel
        val sheenHeight = (size.height * 0.42f).coerceAtMost(24.dp.toPx()).coerceAtLeast(6.dp.toPx())
        val sheenBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (darkTheme) 0.14f else 0.55f),
                Color.Transparent
            ),
            startY = 0f,
            endY = sheenHeight
        )

        // Bottom thickness lip (gives machined keycap depth)
        val lipColor = if (darkTheme) Color.Black.copy(alpha = 0.46f) else Color(0x36243B53)

        val rimTopColor = accentRim?.copy(alpha = if (darkTheme) 0.80f else 0.72f)
            ?: Color.White.copy(alpha = if (darkTheme) 0.26f else 0.82f)
        val rimMidColor = accentRim?.copy(alpha = if (darkTheme) 0.34f else 0.30f)
            ?: Color.White.copy(alpha = if (darkTheme) 0.08f else 0.26f)
        val rimBottomColor = accentRim?.copy(alpha = if (darkTheme) 0.50f else 0.48f)
            ?: Color.Black.copy(alpha = if (darkTheme) 0.50f else 0.24f)

        val rimBrush = Brush.verticalGradient(
            colors = listOf(rimTopColor, rimMidColor, rimBottomColor)
        )

        onDrawBehind {
            drawRoundRect(brush = bodyBrush, cornerRadius = cr)
            // Upper specular highlight
            drawRoundRect(
                brush = sheenBrush,
                topLeft = Offset(strokePx, strokePx),
                size = Size(
                    (size.width - strokePx * 2f).coerceAtLeast(0f),
                    sheenHeight.coerceAtMost(size.height)
                ),
                cornerRadius = CornerRadius((r - strokePx).coerceAtLeast(0f))
            )
            // Lower machined thickness lip
            if (lipPx > 0f && size.height > lipPx * 2f) {
                drawLine(
                    color = lipColor,
                    start = Offset(r * 0.45f, size.height - lipPx * 0.55f),
                    end = Offset((size.width - r * 0.45f).coerceAtLeast(r * 0.45f), size.height - lipPx * 0.55f),
                    strokeWidth = lipPx
                )
            }
            // Directional bevel rim border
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
 * Tactile 3D extruded solid accent button (e.g. Scan, Connect, Resume, Apply).
 */
fun Modifier.raisedAccentButton(
    accentDeep: Color,
    accentBright: Color,
    cornerRadius: Dp = 12.dp
): Modifier = raisedBevel(
    darkTheme = true,
    cornerRadius = cornerRadius,
    topColor = accentBright,
    bottomColor = accentDeep,
    accentRim = Color.White.copy(alpha = 0.55f),
    borderWidth = 0.9.dp,
    lipDepth = 2.dp
)

/**
 * Carved 3D groove separator line for compact lists (dark upper groove + subtle bright lower lip).
 */
@Composable
fun EmbeddedGrooveDivider(
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .drawWithCache {
                val topLine = Color.Black.copy(alpha = if (darkTheme) 0.48f else 0.14f)
                val bottomLip = Color.White.copy(alpha = if (darkTheme) 0.08f else 0.58f)
                onDrawBehind {
                    drawLine(
                        color = topLine,
                        start = Offset(0f, 0.25f * size.height),
                        end = Offset(size.width, 0.25f * size.height),
                        strokeWidth = size.height * 0.5f
                    )
                    drawLine(
                        color = bottomLip,
                        start = Offset(0f, 0.78f * size.height),
                        end = Offset(size.width, 0.78f * size.height),
                        strokeWidth = size.height * 0.45f
                    )
                }
            }
    )
}
