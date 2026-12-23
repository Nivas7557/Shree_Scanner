package com.lumenscan.app.ui.components

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LocalGradientThemesEnabled
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Immutable
data class BatchJobState(
    val id: Long,
    val title: String,
    val subtitle: String,
    val current: Int,
    val total: Int,
    val minimized: Boolean = false,
    val notifyWhenDone: Boolean = false,
    val canMinimize: Boolean = true,
    val completionHeadline: String = "",
    val completionSubtext: String = "",
    val success: Boolean = true,
    val autoCloseMs: Long = 4500L
) {
    val safeTotal: Int get() = total.coerceAtLeast(1)
    val clampedCurrent: Int get() = current.coerceIn(0, safeTotal)
    val fraction: Float get() = (clampedCurrent.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

/**
 * Mirrors minimized/notified batch processing jobs into a quiet Android notification
 * and posts a clean completion alert when the user asked to be notified.
 */
object BatchNotificationHelper {
    private const val CHANNEL_ID = "lumenscan_batch_jobs"
    private const val CHANNEL_NAME = "Batch Processing"
    private const val NOTIF_ID = 42_100

    fun hasPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Notifies you when minimized multi-page enhancements or exports finish."
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    fun showProgress(context: Context, job: BatchJobState) {
        if (!hasPermission(context)) return
        ensureChannel(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("${job.title} (${job.clampedCurrent}/${job.safeTotal})")
            .setContentText(job.subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(job.safeTotal, job.clampedCurrent, job.total <= 1)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, notif) }
    }

    fun showCompleted(context: Context, headline: String, subtext: String, success: Boolean) {
        if (!hasPermission(context)) return
        ensureChannel(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(headline)
            .setContentText(subtext.ifBlank { "Open LumenScan to review your pages." })
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setProgress(0, 0, false)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, notif) }
    }

    fun dismiss(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID) }
    }
}

/**
 * Shared workspace controller for ANY multi-page / batch / remaking operation:
 * - Shows live `Processing X / N` progress in a centered interactive card
 * - Lets user tap "Minimize & Notify" to shrink into a floating top-right workspace bubble
 * - Clicking the top-right bubble maximizes back to the full progress card
 * - Shows a non-blocking, auto-closing + X-dismissible completion popup when done
 */
@Stable
class BatchProgressController(
    private val scope: CoroutineScope,
    private val context: Context
) {
    var activeJob by mutableStateOf<BatchJobState?>(null)
        private set

    var completionNotice by mutableStateOf<BatchJobState?>(null)
        private set

    val isExpandedBlocking: Boolean
        get() = activeJob != null && activeJob?.minimized == false

    val isMinimizedBubbleVisible: Boolean
        get() = activeJob != null && activeJob?.minimized == true

    private var completionTimerJob: Job? = null
    private var nextId: Long = 1L
    private var lastNotifUpdateMs: Long = 0L

    fun start(
        title: String,
        total: Int,
        subtitle: String = "Processing 1 / ${total.coerceAtLeast(1)}…",
        startMinimized: Boolean = false
    ): Long {
        val safeTotal = total.coerceAtLeast(1)
        val id = nextId++
        completionTimerJob?.cancel()
        completionNotice = null
        val job = BatchJobState(
            id = id,
            title = title,
            subtitle = subtitle,
            current = if (safeTotal > 1) 1 else 0,
            total = safeTotal,
            minimized = startMinimized,
            notifyWhenDone = startMinimized
        )
        activeJob = job
        lastNotifUpdateMs = 0L
        if (startMinimized) {
            BatchNotificationHelper.showProgress(context, job)
        }
        return id
    }

    fun update(
        jobId: Long,
        current: Int,
        total: Int? = null,
        subtitle: String? = null
    ) {
        val cur = activeJob ?: return
        if (cur.id != jobId) return
        val nextTotal = (total ?: cur.total).coerceAtLeast(1)
        val nextCurrent = current.coerceIn(0, nextTotal)
        val updated = cur.copy(
            current = nextCurrent,
            total = nextTotal,
            subtitle = subtitle ?: "Processing $nextCurrent / $nextTotal…"
        )
        activeJob = updated
        if (updated.notifyWhenDone) {
            val now = System.currentTimeMillis()
            if (now - lastNotifUpdateMs >= 320L || nextCurrent == nextTotal) {
                lastNotifUpdateMs = now
                BatchNotificationHelper.showProgress(context, updated)
            }
        }
    }

    fun minimizeAndNotify() {
        val cur = activeJob ?: return
        val updated = cur.copy(minimized = true, notifyWhenDone = true)
        activeJob = updated
        lastNotifUpdateMs = System.currentTimeMillis()
        BatchNotificationHelper.showProgress(context, updated)
    }

    fun maximize() {
        val cur = activeJob ?: return
        activeJob = cur.copy(minimized = false)
    }

    fun finish(
        jobId: Long,
        headline: String,
        subtext: String = "Ready in workspace",
        success: Boolean = true,
        autoCloseMs: Long = 4500L
    ) {
        val cur = activeJob ?: return
        if (cur.id != jobId) return
        val shouldNotifySystem = cur.notifyWhenDone
        activeJob = null

        if (shouldNotifySystem) {
            BatchNotificationHelper.showCompleted(
                context = context,
                headline = headline,
                subtext = subtext,
                success = success
            )
        } else {
            BatchNotificationHelper.dismiss(context)
        }

        val doneState = cur.copy(
            current = cur.safeTotal,
            minimized = false,
            completionHeadline = headline,
            completionSubtext = subtext,
            success = success,
            autoCloseMs = autoCloseMs.coerceAtLeast(2200L)
        )
        completionNotice = doneState
        completionTimerJob?.cancel()
        completionTimerJob = scope.launch {
            delay(doneState.autoCloseMs)
            if (completionNotice?.id == doneState.id) {
                completionNotice = null
            }
        }
    }

    fun dismissCompletion() {
        completionTimerJob?.cancel()
        completionTimerJob = null
        completionNotice = null
    }

    fun cancelQuietly(jobId: Long) {
        if (activeJob?.id == jobId) {
            activeJob = null
            BatchNotificationHelper.dismiss(context)
        }
    }
}

@Composable
fun rememberBatchProgressController(context: Context): BatchProgressController {
    val scope = rememberCoroutineScope()
    return remember(scope, context) { BatchProgressController(scope, context) }
}

/**
 * Renders the universal Batch Progress UI inside the workspace:
 * 1) Centered glass/matte progress card with live `X / N` progress + "Minimize & Notify" CTA
 * 2) Minimized floating Top-Right progress bubble (tap to maximize back!)
 * 3) Non-interactive completion popup with `X` close & automatic timed dismiss
 */
@Composable
fun WorkspaceBatchProgressOverlay(
    controller: BatchProgressController,
    darkTheme: Boolean,
    onRequestNotifyPermissionIfNeeded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    val gradientThemes = LocalGradientThemesEnabled.current
    val active = controller.activeJob
    val done = controller.completionNotice

    val animatedProgress by animateFloatAsState(
        targetValue = active?.fraction ?: 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "batchProgressFraction"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Expanded Centered Batch Progress Card (when running and not minimized)
        AnimatedVisibility(
            visible = active != null && !active.minimized,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.88f, animationSpec = tween(170)),
            modifier = Modifier.fillMaxSize()
        ) {
            val job = active ?: return@AnimatedVisibility
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (darkTheme) 0.36f else 0.24f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                val cardShape = RoundedCornerShape(24.dp)
                val cardBrush = if (gradientThemes) {
                    Brush.verticalGradient(
                        if (darkTheme) {
                            listOf(Color(0xF5111E32), Color(0xF709111E))
                        } else {
                            listOf(Color(0xFCFFFFFF), Color(0xF7F1F6FD))
                        }
                    )
                } else {
                    val solid = if (darkTheme) Color(0xF8101824) else Color(0xFCFFFFFF)
                    Brush.verticalGradient(listOf(solid, solid))
                }
                val rimBorder = BorderStroke(
                    width = 1.15.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (darkTheme) 0.42f else 0.85f),
                            palette.accent.copy(alpha = 0.72f),
                            palette.accent.copy(alpha = 0.25f)
                        )
                    )
                )
                val titleColor = if (darkTheme) Color(0xFFF8FAFC) else Color(0xFF0F172A)
                val subColor = if (darkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)

                Surface(
                    shape = cardShape,
                    color = Color.Transparent,
                    border = rimBorder,
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(min = 276.dp, max = 360.dp)
                        .clip(cardShape)
                        .testTag("batch_progress_expanded_card")
                ) {
                    Column(
                        modifier = Modifier
                            .background(cardBrush)
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (job.total > 1) {
                                    CircularProgressIndicator(
                                        progress = { animatedProgress },
                                        modifier = Modifier.size(44.dp),
                                        strokeWidth = 3.4.dp,
                                        color = palette.accent,
                                        trackColor = palette.accent.copy(alpha = 0.18f),
                                        strokeCap = StrokeCap.Round
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(44.dp),
                                        strokeWidth = 3.2.dp,
                                        color = palette.accent,
                                        trackColor = palette.accent.copy(alpha = 0.18f)
                                    )
                                }
                                Text(
                                    text = "${job.percent}%",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.accent
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = job.title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp
                                        ),
                                        color = titleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(palette.accent.copy(alpha = if (darkTheme) 0.22f else 0.14f))
                                            .border(
                                                0.8.dp,
                                                palette.accent.copy(alpha = 0.45f),
                                                RoundedCornerShape(50)
                                            )
                                            .padding(horizontal = 9.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "${job.clampedCurrent} / ${job.safeTotal}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = palette.accent,
                                            maxLines = 1
                                        )
                                    }
                                }

                                AnimatedContent(
                                    targetState = job.subtitle,
                                    transitionSpec = {
                                        fadeIn(tween(110)) togetherWith fadeOut(tween(90))
                                    },
                                    label = "batchSubtitleAnim"
                                ) { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = subColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (job.total > 1) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = palette.accent,
                                trackColor = palette.accent.copy(alpha = 0.16f),
                                strokeCap = StrokeCap.Round
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = palette.accent,
                                trackColor = palette.accent.copy(alpha = 0.16f),
                                strokeCap = StrokeCap.Round
                            )
                        }

                        if (job.canMinimize) {
                            val btnBg = if (gradientThemes) {
                                Brush.horizontalGradient(
                                    listOf(
                                        palette.accent.copy(alpha = if (darkTheme) 0.28f else 0.18f),
                                        LumenEmerald.copy(alpha = if (darkTheme) 0.20f else 0.14f)
                                    )
                                )
                            } else {
                                val c = palette.accent.copy(alpha = if (darkTheme) 0.22f else 0.13f)
                                Brush.horizontalGradient(listOf(c, c))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(btnBg)
                                    .border(
                                        width = 1.dp,
                                        color = palette.accent.copy(alpha = 0.48f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onRequestNotifyPermissionIfNeeded()
                                        controller.minimizeAndNotify()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("batch_minimize_notify_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloseFullscreen,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = LumenEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Minimize & Notify when done",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    ),
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Minimized Top-Right Floating Workspace Bubble (tap anywhere on bubble to maximize)
        AnimatedVisibility(
            visible = active != null && active.minimized,
            enter = fadeIn(tween(180)) +
                scaleIn(
                    initialScale = 0.68f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.72f, animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 12.dp)
        ) {
            val job = active ?: return@AnimatedVisibility
            val infinite = rememberInfiniteTransition(label = "minimizedBubblePulse")
            val iconAlpha by infinite.animateFloat(
                initialValue = 0.7f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bubbleSparkAlpha"
            )
            val bubbleShape = RoundedCornerShape(50)
            val bubbleBrush = if (gradientThemes) {
                Brush.linearGradient(
                    if (darkTheme) {
                        listOf(Color(0xF212233A), Color(0xF5091423))
                    } else {
                        listOf(Color(0xFAFFFFFF), Color(0xF4EBF3FF))
                    }
                )
            } else {
                val c = if (darkTheme) Color(0xF6111B2B) else Color(0xFAFFFFFF)
                Brush.linearGradient(listOf(c, c))
            }
            val bubbleBorder = BorderStroke(
                1.1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (darkTheme) 0.45f else 0.9f),
                        palette.accent.copy(alpha = 0.85f)
                    )
                )
            )
            val labelColor = if (darkTheme) Color(0xFFF8FAFC) else Color(0xFF0F172A)

            Surface(
                shape = bubbleShape,
                color = Color.Transparent,
                border = bubbleBorder,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(bubbleShape)
                    .clickable { controller.maximize() }
                    .testTag("batch_minimized_bubble")
            ) {
                Row(
                    modifier = Modifier
                        .background(bubbleBrush)
                        .padding(start = 7.dp, end = 11.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier.size(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (job.total > 1) {
                            CircularProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.6.dp,
                                color = palette.accent,
                                trackColor = palette.accent.copy(alpha = 0.22f),
                                strokeCap = StrokeCap.Round
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp,
                                color = palette.accent,
                                trackColor = palette.accent.copy(alpha = 0.22f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Expand batch progress",
                            tint = palette.accent.copy(alpha = iconAlpha),
                            modifier = Modifier.size(13.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "${job.clampedCurrent}/${job.safeTotal}",
                            fontSize = 11.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = labelColor,
                            maxLines = 1
                        )
                        Text(
                            text = "${job.percent}%",
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            maxLines = 1
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = "Maximize progress",
                        tint = palette.accent.copy(alpha = 0.85f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        // 3. Non-Interactive Auto-Closing + X-Dismissible Completion Popup (Top-Right / Top Workspace)
        var lastDone by remember { mutableStateOf<BatchJobState?>(null) }
        if (done != null) {
            lastDone = done
        }
        AnimatedVisibility(
            visible = done != null,
            enter = fadeIn(tween(180)) +
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { -it / 2 } +
                scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
            exit = fadeOut(tween(220)) +
                slideOutVertically(tween(200)) { -it / 3 } +
                scaleOut(targetScale = 0.94f, animationSpec = tween(180)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, start = 16.dp, end = 12.dp)
        ) {
            val completed = done ?: lastDone ?: return@AnimatedVisibility
            val toneColor = if (completed.success) LumenEmerald else LumenRose
            val popupShape = RoundedCornerShape(18.dp)
            val popupBg = if (gradientThemes) {
                Brush.verticalGradient(
                    if (darkTheme) {
                        listOf(Color(0xEE0F1D2E), Color(0xF508111E))
                    } else {
                        listOf(Color(0xF8FFFFFF), Color(0xF4F2F8FF))
                    }
                )
            } else {
                val c = if (darkTheme) Color(0xF5101A28) else Color(0xFAFFFFFF)
                Brush.verticalGradient(listOf(c, c))
            }
            val border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (darkTheme) 0.42f else 0.88f),
                        toneColor.copy(alpha = 0.78f),
                        toneColor.copy(alpha = 0.30f)
                    )
                )
            )
            val textPrimary = if (darkTheme) Color(0xFFF8FAFC) else Color(0xFF0F172A)
            val textSecondary = if (darkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)

            // Non-interactive body (no action/navigation on body tap); only dedicated 'X' dismisses early,
            // otherwise the slim bottom bar counts down and auto-closes cleanly.
            Surface(
                shape = popupShape,
                color = Color.Transparent,
                border = border,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(min = 210.dp, max = 330.dp)
                    .clip(popupShape)
                    .testTag("batch_completion_popup")
            ) {
                Column(modifier = Modifier.background(popupBg)) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(toneColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (completed.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = toneColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = completed.completionHeadline,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                ),
                                color = textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (completed.completionSubtext.isNotBlank()) {
                                Text(
                                    text = completed.completionSubtext,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { controller.dismissCompletion() }
                                .testTag("batch_completion_close_x"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss notification",
                                tint = textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    val countdown = remember(completed.id) { Animatable(1f) }
                    LaunchedEffect(completed.id) {
                        countdown.snapTo(1f)
                        countdown.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = completed.autoCloseMs.toInt(),
                                easing = LinearEasing
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.4.dp)
                            .background(toneColor.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(countdown.value.coerceIn(0f, 1f))
                                .height(2.4.dp)
                                .background(toneColor.copy(alpha = 0.90f))
                        )
                    }
                }
            }
        }
    }
}
