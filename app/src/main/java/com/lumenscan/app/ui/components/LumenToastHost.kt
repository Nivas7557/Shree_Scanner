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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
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
    val durationMs: Long = 2000L,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

/**
 * Non-queueing global floating snackbar controller:
 * - Replaces any active message immediately so rapid taps (e.g. Undo/Redo) never pile up.
 * - Defaults to a crisp 2-second duration (and auto-dismisses stale passive notices on navigation).
 */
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
        durationMs: Long = 2000L,
        tone: ToastTone = inferTone(text),
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        dismissJob?.cancel()
        val msg = LumenToastMessage(
            id = nextId++,
            text = text,
            tone = tone,
            durationMs = durationMs.coerceAtLeast(600L),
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

    /** Clears passive status toasts when leaving a screen while preserving active Undo prompts. */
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

/**
 * Compact, translucent, non-blocking floating Snackbar overlay anchored near the bottom
 * without occupying full screen width/height or intercepting touches outside the pill.
 */
@Composable
fun LumenFloatingSnackbarOverlay(
    controller: LumenToastController,
    darkTheme: Boolean,
    bottomPadding: Dp = 92.dp,
    modifier: Modifier = Modifier
) {
    val active = controller.currentToast
    var lastRendered by remember { mutableStateOf<LumenToastMessage?>(null) }
    if (active != null) {
        lastRendered = active
    }

    Box(
        modifier = modifier
            .padding(start = 20.dp, end = 20.dp, bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = active != null,
            enter = fadeIn(tween(150)) +
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { it / 2 } +
                scaleIn(initialScale = 0.93f, animationSpec = tween(170)),
            exit = fadeOut(tween(130)) +
                slideOutVertically(tween(140)) { it / 3 } +
                scaleOut(targetScale = 0.94f, animationSpec = tween(130)),
            label = "lumenFloatingSnackbar"
        ) {
            val shown = active ?: lastRendered ?: return@AnimatedVisibility
            val accentColor = when (shown.tone) {
                ToastTone.SUCCESS -> LumenEmerald
                ToastTone.WARNING -> LumenRose
                ToastTone.UNDO, ToastTone.REDO -> LumenSky
                ToastTone.NEUTRAL -> LumenAmber
            }
            val icon: ImageVector = when (shown.tone) {
                ToastTone.SUCCESS -> Icons.Default.CheckCircle
                ToastTone.WARNING -> Icons.Default.ErrorOutline
                ToastTone.UNDO -> Icons.AutoMirrored.Filled.Undo
                ToastTone.REDO -> Icons.AutoMirrored.Filled.Redo
                ToastTone.NEUTRAL -> Icons.Default.Info
            }

            val containerBg = if (darkTheme) {
                Color(0xD90E1726)
            } else {
                Color(0xDB111C2D)
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = containerBg,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.34f)),
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(min = 120.dp, max = 340.dp)
            ) {
                Column {
                    AnimatedContent(
                        targetState = shown,
                        transitionSpec = {
                            fadeIn(tween(120)) togetherWith fadeOut(tween(90))
                        },
                        contentKey = { it.id },
                        label = "lumenSnackbarTextSwap"
                    ) { msg ->
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = if (msg.actionLabel != null) 10.dp else 9.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }

                            Text(
                                text = msg.text,
                                color = Color(0xFFF4F8FF),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 16.sp
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            val actionText = msg.actionLabel
                            val actionCallback = msg.onAction
                            if (actionText != null && actionCallback != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(LumenSky.copy(alpha = 0.22f))
                                        .clickable {
                                            controller.dismiss()
                                            actionCallback()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = actionText,
                                        color = LumenSky,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Slim countdown progress bar for actionable snackbars (e.g., Undo)
                    if (shown.actionLabel != null) {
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
                                .height(2.5.dp)
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                                    .height(2.5.dp)
                                    .background(LumenSky)
                            )
                        }
                    }
                }
            }
        }
    }
}
