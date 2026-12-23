package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenRose
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Sleek liquid-glass confirmation dialog shown before shredding & deleting a scanned page.
 */
@Composable
fun ShredDeleteConfirmDialog(
    title: String,
    message: String,
    darkTheme: Boolean,
    confirmLabel: String = "Shred & Delete",
    onConfirmShred: () -> Unit,
    onDismiss: () -> Unit
) {
    val gloss = LocalGlossPalette.current
    val shape = RoundedCornerShape(24.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = shape,
            color = gloss.panelTop,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (darkTheme) 0.34f else 0.72f),
                        LumenRose.copy(alpha = 0.65f)
                    )
                )
            ),
            shadowElevation = 22.dp
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.verticalGradient(listOf(gloss.panelTop, gloss.panelBottom)))
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(LumenRose.copy(alpha = 0.16f))
                        .border(1.2.dp, LumenRose.copy(alpha = 0.62f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = LumenRose,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Cancel",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onConfirmShred,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LumenRose),
                        modifier = Modifier
                            .weight(1.25f)
                            .height(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = confirmLabel,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Generates a crisp, physical-looking off-white paper document sheet bitmap for non-image items
 * (Cloud Drive / MEGA files, multi-doc batch deletes, or Expiry Bin stacks) so every delete in the app
 * shreds genuine paper ribbons and dissolves cleanly into thin air.
 */
fun createSyntheticPaperBitmap(
    title: String,
    subtitle: String,
    badge: String? = null
): Bitmap {
    val w = 640
    val h = 840
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)

    // Crisp off-white paper background with subtle warm cream gradient
    val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            0xFFFCFDF9.toInt(),
            0xFFEFF3F8.toInt(),
            android.graphics.Shader.TileMode.CLAMP
        )
    }
    val rect = android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat())
    c.drawRoundRect(rect, 28f, 28f, bgPaint)

    // Top document accent header strip
    val headerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE11D48.toInt()
    }
    c.drawRect(0f, 0f, w.toFloat(), 14f, headerPaint)

    // Optional badge pill (e.g. "GOOGLE DRIVE", "EXPIRY BIN", "BATCH DELETE")
    var curY = 76f
    if (!badge.isNullOrBlank()) {
        val pillBg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x1FE11D48
        }
        val pillText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBE123C.toInt()
            textSize = 22f
            isFakeBoldText = true
        }
        val tw = pillText.measureText(badge)
        c.drawRoundRect(android.graphics.RectF(48f, curY - 30f, 48f + tw + 36f, curY + 12f), 20f, 20f, pillBg)
        c.drawText(badge, 66f, curY - 1f, pillText)
        curY += 54f
    }

    // Document title
    val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0F172A.toInt()
        textSize = 36f
        isFakeBoldText = true
    }
    val safeTitle = if (title.length > 26) title.take(25) + "…" else title
    c.drawText(safeTitle, 48f, curY, titlePaint)
    curY += 42f

    // Subtitle
    val subPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF475569.toInt()
        textSize = 24f
    }
    val safeSub = if (subtitle.length > 38) subtitle.take(37) + "…" else subtitle
    c.drawText(safeSub, 48f, curY, subPaint)
    curY += 44f

    // Divider line
    val divPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFCBD5E1.toInt()
        strokeWidth = 2f
    }
    c.drawLine(48f, curY, w - 48f, curY, divPaint)
    curY += 46f

    // Realistic ruled paper text skeleton bars so the shredded vertical ribbons show crisp printed lines
    val linePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFCBD5E1.toInt()
    }
    val widths = floatArrayOf(0.84f, 0.72f, 0.90f, 0.64f, 0.88f, 0.76f, 0.92f, 0.58f, 0.80f, 0.68f, 0.85f)
    for (wf in widths) {
        if (curY > h - 72f) break
        c.drawRoundRect(
            android.graphics.RectF(48f, curY, 48f + (w - 96f) * wf, curY + 14f),
            7f, 7f, linePaint
        )
        curY += 42f
    }

    return bmp
}

/**
 * Full-screen transparent modal host for [PaperShredderOverlay] so deleting files from
 * Library cards, Cloud Drive/MEGA lists, Export Hub grid, or the Expiry Bin bottom sheet
 * always plays the exact same 60/120fps shredder & dissolve-into-thin-air animation cleanly on top.
 */
@Composable
fun FullscreenShredderModal(
    bitmap: Bitmap,
    onFinished: () -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99040812))
                .padding(horizontal = 24.dp, vertical = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            PaperShredderOverlay(
                bitmap = bitmap,
                modifier = Modifier.fillMaxSize(),
                onFinished = onFinished
            )
        }
    }
}

private class ShredPhysicsSeeds(stripCount: Int, particleCount: Int) {
    val stripStagger = FloatArray(stripCount)
    val stripDriftX = FloatArray(stripCount)
    val stripRotationDeg = FloatArray(stripCount)
    val stripFallBoost = FloatArray(stripCount)
    val stripCurlPhase = FloatArray(stripCount)

    val pNormX = FloatArray(particleCount)
    val pStartDelay = FloatArray(particleCount)
    val pDriftX = FloatArray(particleCount)
    val pLiftY = FloatArray(particleCount)
    val pSize = FloatArray(particleCount)
    val pSpin = FloatArray(particleCount)
    val pWarmTint = FloatArray(particleCount)

    init {
        // Deterministic pseudo-random generator for organic yet jitter-free 60/120fps motion
        var state = 0x5EED1234L
        fun nextFloat(): Float {
            state = (state * 1103515245L + 12345L) and 0x7FFFFFFFL
            return state.toFloat() / 0x7FFFFFFFL.toFloat()
        }

        for (i in 0 until stripCount) {
            val centered = (i.toFloat() / (stripCount - 1).coerceAtLeast(1)) * 2f - 1f
            stripStagger[i] = (0.012f * (i % 4)) + nextFloat() * 0.045f
            stripDriftX[i] = centered * 46f + (nextFloat() - 0.5f) * 32f
            stripRotationDeg[i] = centered * 14f + (nextFloat() - 0.5f) * 16f
            stripFallBoost[i] = 0.88f + nextFloat() * 0.34f
            stripCurlPhase[i] = nextFloat() * (2f * PI.toFloat())
        }

        for (i in 0 until particleCount) {
            pNormX[i] = 0.03f + nextFloat() * 0.94f
            pStartDelay[i] = 0.14f + nextFloat() * 0.42f
            pDriftX[i] = (nextFloat() - 0.5f) * 130f
            pLiftY[i] = 45f + nextFloat() * 145f
            pSize[i] = 2.6f + nextFloat() * 6.4f
            pSpin[i] = (nextFloat() - 0.5f) * 5.5f
            pWarmTint[i] = nextFloat()
        }
    }
}

/**
 * Physical Paper-Shredder + Dissolve-Into-Thin-Air Canvas animation overlay.
 *
 * Slices the target page bitmap into 18 vertical paper ribbons passing through a glowing
 * laser shredder slot, fans them downward, and evaporates the ribbons into floating mist
 * specks before invoking [onFinished].
 */
@Composable
fun PaperShredderOverlay(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    onFinished: () -> Unit
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val stripCount = 18
    val particleCount = 54
    val seeds = remember(bitmap) { ShredPhysicsSeeds(stripCount, particleCount) }
    val progress = remember(bitmap) { Animatable(0f) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(bitmap) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        progress.snapTo(0f)
        // Stage 1: Anticipation & smooth glide into shredder slot (0f -> 0.30f)
        progress.animateTo(
            targetValue = 0.30f,
            animationSpec = tween(durationMillis = 420, easing = androidx.compose.animation.core.CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f))
        )
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        // Stage 2: Blade engagement with elastic crunch & rubber-band ribbon stretch (0.30f -> 0.68f)
        progress.animateTo(
            targetValue = 0.68f,
            animationSpec = tween(durationMillis = 480, easing = androidx.compose.animation.core.CubicBezierEasing(0.68f, -0.45f, 0.265f, 1.45f))
        )
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

        // Stage 3: Graceful fluttering fall and vaporization into thin air (0.68f -> 1.0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
        )
        delay(60L)
        onFinished()
    }

    val p = progress.value

    Canvas(modifier = modifier.fillMaxSize()) {
        val canvasW = size.width
        val canvasH = size.height
        if (canvasW <= 4f || canvasH <= 4f || imageBitmap.width <= 0 || imageBitmap.height <= 0) {
            return@Canvas
        }

        // Fit the page cleanly inside the preview stage (identical geometry to ContentScale.Fit)
        val scale = min(canvasW / imageBitmap.width.toFloat(), canvasH / imageBitmap.height.toFloat())
        val drawW = imageBitmap.width * scale
        val drawH = imageBitmap.height * scale
        val baseLeft = (canvasW - drawW) * 0.5f
        val baseTop = (canvasH - drawH) * 0.5f

        // Shredder cut line sits smoothly across the lower-middle of the stage
        val slotY = baseTop + drawH * 0.56f
        val slotAppear = (p / 0.14f).coerceIn(0f, 1f)
        val slotFadeOut = (1f - ((p - 0.72f) / 0.24f).coerceIn(0f, 1f))
        val slotAlpha = slotAppear * slotFadeOut

        // Vertical feed travel: the document glides steadily downward through the shredder slot
        val feedFraction = ((p - 0.06f) / 0.64f).coerceIn(0f, 1f)
        val feedOffsetY = feedFraction * (drawH + 24f)

        // 1) UPPER UN-SHREDDED DOCUMENT (clipped strictly above the shredder blade slot)
        val upperTop = baseTop + feedOffsetY
        val upperBottom = upperTop + drawH
        if (upperTop < slotY && upperBottom > 0f && feedFraction < 0.99f) {
            val upperAlpha = (1f - ((feedFraction - 0.82f) / 0.18f).coerceIn(0f, 1f))
            clipRect(
                left = 0f,
                top = 0f,
                right = canvasW,
                bottom = slotY
            ) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                    dstOffset = IntOffset(baseLeft.roundToInt(), upperTop.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                    alpha = upperAlpha
                )
            }
        }

        // 2) SHREDDED VERTICAL RIBBONS EMERGING BELOW THE SLOT & DISSOLVING INTO THIN AIR
        val srcStripW = (imageBitmap.width.toFloat() / stripCount).coerceAtLeast(1f)
        val dstStripW = (drawW / stripCount).coerceAtLeast(1f)
        val seamGap = 1.6f * ((p - 0.08f) / 0.22f).coerceIn(0f, 1f)

        clipRect(
            left = 0f,
            top = slotY,
            right = canvasW,
            bottom = canvasH
        ) {
            for (i in 0 until stripCount) {
                val localP = ((p - 0.06f - seeds.stripStagger[i]) / 0.78f).coerceIn(0f, 1f)
                if (localP <= 0f || localP >= 1f) continue

                val fallExtra = localP * localP * (drawH * 0.42f) * seeds.stripFallBoost[i]
                val stripTopY = baseTop + feedOffsetY + fallExtra
                // Dissolve ribbon smoothly as it separates and falls into thin air
                val dissolveAlpha = (1f - ((localP - 0.28f) / 0.68f).coerceIn(0f, 1f))
                if (dissolveAlpha <= 0.01f) continue

                val swayX = seeds.stripDriftX[i] * localP * localP +
                    sin(localP * 6.5f + seeds.stripCurlPhase[i]) * 5.5f * localP
                val rotDeg = seeds.stripRotationDeg[i] * localP * localP

                val srcX = (i * srcStripW).roundToInt().coerceIn(0, (imageBitmap.width - 1).coerceAtLeast(0))
                val nextSrcX = ((i + 1) * srcStripW).roundToInt().coerceIn(srcX + 1, imageBitmap.width)
                val sliceSrcW = (nextSrcX - srcX).coerceAtLeast(1)

                val dstX = baseLeft + i * dstStripW + seamGap * 0.5f
                val sliceDstW = (dstStripW - seamGap).coerceAtLeast(1.5f)
                val pivot = Offset(dstX + sliceDstW * 0.5f, slotY + 28f)

                // Slight width taper as ribbon evaporates into thin air
                val vaporScaleX = 1f - (localP * localP * 0.26f)

                withTransform({
                    translate(left = swayX, top = 0f)
                    rotate(degrees = rotDeg, pivot = pivot)
                    scale(scaleX = vaporScaleX, scaleY = 1f, pivot = pivot)
                }) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(srcX, 0),
                        srcSize = IntSize(sliceSrcW, imageBitmap.height),
                        dstOffset = IntOffset(dstX.roundToInt(), stripTopY.roundToInt()),
                        dstSize = IntSize(sliceDstW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                        alpha = dissolveAlpha
                    )
                    // Subtle dark shadow edge on each paper ribbon for crisp physical depth
                    drawRect(
                        color = Color.Black.copy(alpha = 0.22f * dissolveAlpha),
                        topLeft = Offset(dstX, stripTopY),
                        size = Size(1.3f, drawH)
                    )
                }
            }
        }

        // 3) DISSOLVE-INTO-THIN-AIR PAPER SPECKS & LUMINOUS MIST PARTICLES
        for (i in 0 until particleCount) {
            val lp = ((p - seeds.pStartDelay[i]) / 0.58f).coerceIn(0f, 1f)
            if (lp <= 0f || lp >= 1f) continue

            val fadeIn = (lp / 0.16f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((lp - 0.35f) / 0.65f).coerceIn(0f, 1f))
            val alpha = fadeIn * fadeOut * 0.90f
            if (alpha <= 0.01f) continue

            val startX = baseLeft + seeds.pNormX[i] * drawW
            val startY = slotY + 12f + (seeds.pStartDelay[i] * drawH * 0.32f)
            val px = startX + seeds.pDriftX[i] * lp + cos(lp * 7f + i) * 10f * lp
            val py = startY + (lp * 42f) - seeds.pLiftY[i] * lp * lp
            val r = seeds.pSize[i] * (1f - lp * 0.55f).coerceAtLeast(0.6f)

            val particleColor = when {
                seeds.pWarmTint[i] < 0.25f -> Color(0xFFFDA4AF).copy(alpha = alpha) // soft rose spark
                seeds.pWarmTint[i] < 0.50f -> Color(0xFFBAE6FD).copy(alpha = alpha) // crisp cyan mist
                else -> Color(0xFFF8FAFC).copy(alpha = alpha) // paper dust speck
            }

            withTransform({
                rotate(degrees = lp * 180f * seeds.pSpin[i], pivot = Offset(px, py))
            }) {
                drawRoundRect(
                    color = particleColor,
                    topLeft = Offset(px - r, py - r * 0.65f),
                    size = Size(r * 2f, r * 1.3f),
                    cornerRadius = CornerRadius(r * 0.5f, r * 0.5f)
                )
            }
        }

        // 4) SLEEK METALLIC SHREDDER BLADE BAR & GLOWING LASER CUT LINE
        if (slotAlpha > 0.01f) {
            val barLeft = (baseLeft - 14f).coerceAtLeast(8f)
            val barRight = (baseLeft + drawW + 14f).coerceAtMost(canvasW - 8f)
            val barWidth = (barRight - barLeft).coerceAtLeast(24f)

            // Outer soft crimson aura around the shredder cut line
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        LumenRose.copy(alpha = 0.34f * slotAlpha),
                        Color.Transparent
                    ),
                    startY = slotY - 14f,
                    endY = slotY + 14f
                ),
                topLeft = Offset(barLeft, slotY - 14f),
                size = Size(barWidth, 28f),
                cornerRadius = CornerRadius(14f, 14f)
            )

            // Sleek dark metallic shredder slit housing
            drawRoundRect(
                color = Color(0xE60B111E).copy(alpha = slotAlpha),
                topLeft = Offset(barLeft, slotY - 3.5f),
                size = Size(barWidth, 7f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            // Razor-sharp glowing cut beam
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(
                        LumenRose.copy(alpha = 0.25f * slotAlpha),
                        LumenRose.copy(alpha = 0.95f * slotAlpha),
                        Color.White.copy(alpha = 0.96f * slotAlpha),
                        LumenRose.copy(alpha = 0.95f * slotAlpha),
                        LumenRose.copy(alpha = 0.25f * slotAlpha)
                    ),
                    startX = barLeft,
                    endX = barRight
                ),
                start = Offset(barLeft + 4f, slotY),
                end = Offset(barRight - 4f, slotY),
                strokeWidth = 2.2f
            )

            // Tiny metallic blade teeth ticks along the shredder slit
            for (i in 1 until stripCount) {
                val tx = baseLeft + i * dstStripW
                drawLine(
                    color = Color.White.copy(alpha = 0.55f * slotAlpha),
                    start = Offset(tx, slotY - 3.2f),
                    end = Offset(tx, slotY + 3.2f),
                    strokeWidth = 1.1f
                )
            }
        }
    }
}
