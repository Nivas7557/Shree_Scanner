package com.lumenscan.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ToastTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    UNDO,
    REDO
}

@Immutable
data class LumenToastMessage(
    val id: Long,
    val text: String,
    val tone: ToastTone = ToastTone.NEUTRAL,
    val durationMs: Long = 2400L,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

//eng Non-queueing floating toast controller: replaces active message immediately and auto-dismisses cleanly.
@Stable
class LumenToastController(
    private val scope: CoroutineScope
) {
    var currentToast by mutableStateOf<LumenToastMessage?>(null)
        private set

    private var dismissJob: Job? = null
    private var nextId: Long = 1L

    fun show(
        text: String,
        durationMs: Long = 2400L,
        tone: ToastTone = inferTone(text),
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        dismissJob?.cancel()
        val msg = LumenToastMessage(
            id = nextId++,
            text = text,
            tone = tone,
            durationMs = durationMs.coerceAtLeast(800L),
            actionLabel = actionLabel,
            onAction = onAction
        )
        currentToast = msg
        dismissJob = scope.launch {
            delay(msg.durationMs)
            if (currentToast?.id == msg.id) {
                currentToast = null
            }
        }
    }

    fun dismiss() {
        dismissJob?.cancel()
        dismissJob = null
        currentToast = null
    }

    //eng Clears passive status toasts when leaving a screen while preserving actionable Undo prompts.
    fun dismissPassive() {
        val active = currentToast ?: return
        if (active.actionLabel == null) {
            dismiss()
        }
    }

    companion object {
        private fun inferTone(text: String): ToastTone {
            val lower = text.lowercase()
            return when {
                lower.startsWith("undid ") -> ToastTone.UNDO
                lower.startsWith("redid ") -> ToastTone.REDO
                lower.contains("failed") || lower.contains("could not") || lower.contains("expired") ||
                    lower.contains("unavailable") || lower.contains("cancelled") -> ToastTone.WARNING
                lower.contains("saved") || lower.contains("restored") || lower.contains("applied") ||
                    lower.contains("uploaded") || lower.contains("merged") || lower.contains("imported") ||
                    lower.contains("created") || lower.contains("renamed") || lower.contains("verified") -> ToastTone.SUCCESS
                else -> ToastTone.NEUTRAL
            }
        }
    }
}

@Composable
fun rememberLumenToastController(): LumenToastController {
    val scope = rememberCoroutineScope()
    return remember(scope) { LumenToastController(scope) }
}

//eng Centered non-interactive transparent glossy pill toast.
//eng Passive toasts NEVER attach clickable/pointer handlers so every tap passes straight through
//eng to UI elements underneath. Only 5-10% theme tint fills the body, framed by a clear glowing white rim.
@Composable
fun LumenFloatingSnackbarOverlay(
    controller: LumenToastController,
    darkTheme: Boolean,
    @Suppress("UNUSED_PARAMETER") bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val glossPalette = LocalGlossPalette.current
    val active = controller.currentToast
    var lastRendered by remember { mutableStateOf<LumenToastMessage?>(null) }
    if (active != null) {
        lastRendered = active
    }

    Box(
        modifier = modifier.padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = active != null,
            enter = fadeIn(tween(150)) +
                scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            exit = fadeOut(tween(150)) +
                scaleOut(targetScale = 0.94f, animationSpec = tween(130)),
            label = "lumenFloatingSnackbar"
        ) {
            val shown = active ?: lastRendered ?: return@AnimatedVisibility
            val accentColor = when (shown.tone) {
                ToastTone.SUCCESS -> LumenEmerald
                ToastTone.WARNING -> LumenRose
                ToastTone.UNDO, ToastTone.REDO -> glossPalette.accent
                ToastTone.NEUTRAL -> glossPalette.accent
            }
            val icon: ImageVector = when (shown.tone) {
                ToastTone.SUCCESS -> Icons.Default.CheckCircle
                ToastTone.WARNING -> Icons.Default.ErrorOutline
                ToastTone.UNDO -> Icons.AutoMirrored.Filled.Undo
                ToastTone.REDO -> Icons.AutoMirrored.Filled.Redo
                ToastTone.NEUTRAL -> Icons.Default.Info
            }

            //eng Keep pill fill ultra-transparent with only 5-10% theme-based tint + delicate white top sheen.
            val tintTop = if (darkTheme) {
                glossPalette.accent.copy(alpha = 0.10f)
            } else {
                glossPalette.accent.copy(alpha = 0.08f)
            }
            val tintBottom = if (darkTheme) {
                glossPalette.accentDeep.copy(alpha = 0.06f)
            } else {
                glossPalette.accentDeep.copy(alpha = 0.05f)
            }
            val glassFill = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to tintTop,
                    0.45f to Color.White.copy(alpha = if (darkTheme) 0.05f else 0.09f),
                    1.0f to tintBottom
                )
            )
            //eng Clear glowing white rim stroke wrapping the entire glossy pill edge.
            val glowingWhiteRim = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.96f),
                    Color.White.copy(alpha = 0.62f),
                    Color.White.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.58f)
                )
            )
            val cornerRadius = 28.dp
            val shape = RoundedCornerShape(cornerRadius)

            //eng Subtle text shadow ensures readability on ultra-transparent glass over any background.
            val textColor = if (darkTheme) Color.White else Color(0xFF0F172A)
            val textShadow = Shadow(
                color = if (darkTheme) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.92f),
                offset = Offset(0f, 1f),
                blurRadius = 6f
            )

            //eng Use plain Box instead of Material3 Surface because non-clickable Surface adds pointerInput
            //eng that silently eats taps meant for UI underneath. This Box lets every touch pass straight through.
            Box(
                modifier = Modifier
                    .widthIn(min = 140.dp, max = 320.dp)
                    .drawBehind {
                        //eng Soft concentric white outer glow hugging the crystal pill edge.
                        val radiusPx = cornerRadius.toPx()
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (darkTheme) 0.16f else 0.28f),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(width = 4.dp.toPx())
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (darkTheme) 0.08f else 0.14f),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(width = 8.dp.toPx())
                        )
                    }
                    .clip(shape)
                    .background(glassFill)
                    .border(BorderStroke(1.25.dp, glowingWhiteRim), shape)
            ) {
                Column {
                    AnimatedContent(
                        targetState = shown,
                        transitionSpec = {
                            fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                        },
                        contentKey = { it.id },
                        label = "lumenSnackbarTextSwap"
                    ) { msg ->
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (shown.tone == ToastTone.NEUTRAL) {
                                        if (darkTheme) Color.White else glossPalette.accentDeep
                                    } else {
                                        accentColor
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                            }

                            Text(
                                text = msg.text,
                                color = textColor,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.5.sp,
                                    shadow = textShadow
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            val actionText = msg.actionLabel
                            val actionCallback = msg.onAction
                            if (actionText != null && actionCallback != null) {
                                //eng Keep ONLY the optional explicit action chip (e.g. UNDO) interactive.
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = if (darkTheme) 0.16f else 0.42f))
                                        .clickable {
                                            controller.dismiss()
                                            actionCallback()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = actionText,
                                        color = if (darkTheme) Color.White else glossPalette.accentDeep,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            shadow = textShadow
                                        )
                                    )
                                }
                            }
                        }
                    }

                    //eng Delicate translucent white countdown hairline along the bottom rim.
                    val progress = remember(shown.id) { Animatable(1f) }
                    LaunchedEffect(shown.id) {
                        progress.snapTo(1f)
                        progress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = shown.durationMs.toInt(),
                                easing = LinearEasing
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp)
                            .padding(bottom = 3.dp)
                            .height(1.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                                .height(1.5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.78f))
                        )
                    }
                }
            }
        }
    }
}
