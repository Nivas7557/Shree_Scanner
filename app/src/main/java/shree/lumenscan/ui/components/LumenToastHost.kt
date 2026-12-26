package shree.lumenscan.ui.components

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
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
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

            //eng Compact frosted high-contrast pill backed by surfaceBase so text never washes out on bright scans.
            val baseFill = glossPalette.surfaceBase.copy(alpha = if (darkTheme) 0.94f else 0.96f)
            val sheenFill = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to accentColor.copy(alpha = if (darkTheme) 0.15f else 0.09f),
                    0.55f to Color.Transparent,
                    1.0f to accentColor.copy(alpha = if (darkTheme) 0.08f else 0.04f)
                )
            )
            val rimBrush = Brush.linearGradient(
                listOf(
                    glossPalette.rimTop.copy(alpha = if (darkTheme) 0.58f else 0.92f),
                    accentColor.copy(alpha = if (darkTheme) 0.55f else 0.42f)
                )
            )
            val cornerRadius = 22.dp
            val shape = RoundedCornerShape(cornerRadius)
            val textColor = MaterialTheme.colorScheme.onSurface

            //eng Use plain Box instead of Material3 Surface so passive touches pass straight through to UI underneath.
            Box(
                modifier = Modifier
                    .widthIn(min = 140.dp, max = 310.dp)
                    .clip(shape)
                    .background(baseFill)
                    .background(sheenFill)
                    .border(BorderStroke(1.dp, rimBrush), shape)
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
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = if (darkTheme) 0.22f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (shown.tone == ToastTone.NEUTRAL) {
                                        if (darkTheme) glossPalette.accent else glossPalette.accentDeep
                                    } else {
                                        accentColor
                                    },
                                    modifier = Modifier.size(13.dp)
                                )
                            }

                            Text(
                                text = msg.text,
                                color = textColor,
                                textAlign = TextAlign.Start,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                ),
                                maxLines = 2,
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
                                        .background(accentColor.copy(alpha = if (darkTheme) 0.22f else 0.14f))
                                        .clickable {
                                            controller.dismiss()
                                            actionCallback()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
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

                    //eng Delicate accent countdown hairline along the bottom rim.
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
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 3.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.85f))
                        )
                    }
                }
            }
        }
    }
}
