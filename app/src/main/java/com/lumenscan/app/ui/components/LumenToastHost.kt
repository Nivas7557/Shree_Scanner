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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenAmber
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

/**
 * Non-queueing global floating snackbar controller:
 * - Replaces any active message immediately so rapid taps (e.g. Undo/Redo) never pile up.
 * - Defaults to a crisp 2.4-second duration (and auto-dismisses stale passive notices on navigation).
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
 * Luminous liquid-glass floating toast anchored cleanly above the bottom dock.
 * Features a glossy specular rim, up to 3 crisp readable lines (so full save paths never truncate),
 * a smooth live countdown bar, and instant tap-to-dismiss.
 */
@Composable
fun LumenFloatingSnackbarOverlay(
    controller: LumenToastController,
    darkTheme: Boolean,
    bottomPadding: Dp = 92.dp,
    modifier: Modifier = Modifier
) {
    val glossPalette = LocalGlossPalette.current
    val active = controller.currentToast
    var lastRendered by remember { mutableStateOf<LumenToastMessage?>(null) }
    if (active != null) {
        lastRendered = active
    }

    Box(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding),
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
                scaleIn(initialScale = 0.94f, animationSpec = tween(170)),
            exit = fadeOut(tween(140)) +
                slideOutVertically(tween(140)) { it / 3 } +
                scaleOut(targetScale = 0.95f, animationSpec = tween(130)),
            label = "lumenFloatingSnackbar"
        ) {
            val shown = active ?: lastRendered ?: return@AnimatedVisibility
            val accentColor = when (shown.tone) {
                ToastTone.SUCCESS -> LumenEmerald
                ToastTone.WARNING -> LumenRose
                ToastTone.UNDO, ToastTone.REDO -> glossPalette.accent
                ToastTone.NEUTRAL -> LumenAmber
            }
            val icon: ImageVector = when (shown.tone) {
                ToastTone.SUCCESS -> Icons.Default.CheckCircle
                ToastTone.WARNING -> Icons.Default.ErrorOutline
                ToastTone.UNDO -> Icons.AutoMirrored.Filled.Undo
                ToastTone.REDO -> Icons.AutoMirrored.Filled.Redo
                ToastTone.NEUTRAL -> Icons.Default.Info
            }

            val glassBg = Brush.verticalGradient(
                listOf(
                    glossPalette.chromeBgTop.copy(alpha = if (darkTheme) 0.94f else 0.96f),
                    glossPalette.chromeBgBottom.copy(alpha = if (darkTheme) 0.96f else 0.93f)
                )
            )
            val rimBrush = Brush.linearGradient(
                listOf(
                    if (darkTheme) glossPalette.rimTop.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.92f),
                    accentColor.copy(alpha = 0.72f),
                    glossPalette.rimBottom.copy(alpha = 0.35f)
                )
            )
            val shape = RoundedCornerShape(18.dp)

            Surface(
                shape = shape,
                color = Color.Transparent,
                border = BorderStroke(1.1.dp, rimBrush),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 360.dp)
                    .clip(shape)
                    .clickable { controller.dismiss() }
            ) {
                Column(modifier = Modifier.background(glassBg)) {
                    AnimatedContent(
                        targetState = shown,
                        transitionSpec = {
                            fadeIn(tween(130)) togetherWith fadeOut(tween(90))
                        },
                        contentKey = { it.id },
                        label = "lumenSnackbarTextSwap"
                    ) { msg ->
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 10.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = if (darkTheme) 0.22f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Text(
                                text = msg.text,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            val actionText = msg.actionLabel
                            val actionCallback = msg.onAction
                            if (actionText != null && actionCallback != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(glossPalette.navPillFill)
                                        .clickable {
                                            controller.dismiss()
                                            actionCallback()
                                        }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = actionText,
                                        color = if (darkTheme) glossPalette.accent else glossPalette.accentDeep,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Smooth thin countdown progress accent bar along the bottom edge of every toast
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
                            .height(2.2.dp)
                            .background(glossPalette.rimBottom.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                                .height(2.2.dp)
                                .background(accentColor.copy(alpha = 0.85f))
                        )
                    }
                }
            }
        }
    }
}
