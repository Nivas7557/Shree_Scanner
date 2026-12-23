package com.lumenscan.app.ui.components

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.utils.PdfUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Mirrors active background transfers (uploads, local backup saves, restores)
 * into a quiet, low-importance Android notification bar entry when permitted.
 */
object TransferNotificationHelper {
    private const val CHANNEL_ID = "lumenscan_transfers"
    private const val CHANNEL_NAME = "Uploads & Backups"

    private fun canPost(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows progress for cloud uploads, local backups, and restores."
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    fun showProgress(context: Context, notifId: Int, title: String, subtitle: String, progress01: Float) {
        if (!canPost(context)) return
        ensureChannel(context)
        val indeterminate = progress01 < 0f
        val pct = if (indeterminate) 0 else (progress01 * 100f).toInt().coerceIn(0, 100)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, pct, indeterminate)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId, notif) }
    }

    fun showFinished(context: Context, notifId: Int, title: String, subtitle: String, success: Boolean) {
        if (!canPost(context)) return
        ensureChannel(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_upload_done else android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(false)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(0, 0, false)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId, notif) }
    }

    fun dismiss(context: Context, notifId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
    }
}

enum class TransferStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class TransferItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val progress: Float = -1f, // 0f..1f determinate, -1f indeterminate
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val status: TransferStatus = TransferStatus.RUNNING,
    val errorMessage: String? = null,
    val canPauseResume: Boolean = true
)

private class TransferEntry(
    val runner: suspend (onProgress: (progress: Float, bytesSent: Long, statusNote: String?) -> Unit) -> Unit,
    val onCancelCleanup: (() -> Unit)?
)

/**
 * Lightweight background transfer manager for uploads & backup ZIP creation.
 * Supports live byte progress, cooperative Pause/Resume, and instant Cancel without blocking the UI.
 */
class TransferController(
    private val scope: CoroutineScope,
    private val notificationContext: Context? = null
) {
    val items = mutableStateListOf<TransferItem>()
    private val jobs = mutableMapOf<String, Job>()
    private val entries = mutableMapOf<String, TransferEntry>()
    private val stopReasons = mutableMapOf<String, TransferStatus>()
    private val lastNotifMs = mutableMapOf<String, Long>()

    private fun notifId(id: String): Int = 40_000 + (id.hashCode() and 0x3FFF)

    private fun mirrorProgress(item: TransferItem, force: Boolean = false) {
        val ctx = notificationContext ?: return
        val now = System.currentTimeMillis()
        if (!force && now - (lastNotifMs[item.id] ?: 0L) < 350L) return
        lastNotifMs[item.id] = now
        val text = if (item.totalBytes > 0L && item.progress >= 0f) {
            val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
            "${PdfUtils.formatBytes(item.bytesTransferred)} / ${PdfUtils.formatBytes(item.totalBytes)} · $pct%"
        } else {
            item.subtitle
        }
        TransferNotificationHelper.showProgress(ctx, notifId(item.id), item.title, text, item.progress)
    }

    private fun mirrorFinish(item: TransferItem, text: String, success: Boolean) {
        val ctx = notificationContext ?: return
        lastNotifMs.remove(item.id)
        TransferNotificationHelper.showFinished(ctx, notifId(item.id), item.title, text, success)
    }

    private fun mirrorDismiss(id: String) {
        val ctx = notificationContext ?: return
        lastNotifMs.remove(id)
        TransferNotificationHelper.dismiss(ctx, notifId(id))
    }

    val runningCount: Int
        get() = items.count { it.status == TransferStatus.RUNNING }

    val pausedCount: Int
        get() = items.count { it.status == TransferStatus.PAUSED }

    val failedCount: Int
        get() = items.count { it.status == TransferStatus.FAILED }

    val overallProgress: Float
        get() {
            val active = items.filter { it.status == TransferStatus.RUNNING || it.status == TransferStatus.PAUSED }
            if (active.isEmpty()) return 1f
            val determinate = active.filter { it.progress >= 0f }
            if (determinate.isEmpty()) return -1f
            return (determinate.sumOf { it.progress.toDouble() } / determinate.size).toFloat().coerceIn(0f, 1f)
        }

    fun enqueue(
        id: String,
        title: String,
        subtitle: String,
        totalBytes: Long = 0L,
        canPauseResume: Boolean = true,
        onCancelCleanup: (() -> Unit)? = null,
        runner: suspend (onProgress: (progress: Float, bytesSent: Long, statusNote: String?) -> Unit) -> Unit
    ) {
        jobs.remove(id)?.cancel()
        stopReasons.remove(id)
        entries[id] = TransferEntry(runner = runner, onCancelCleanup = onCancelCleanup)

        val item = TransferItem(
            id = id,
            title = title,
            subtitle = subtitle,
            progress = if (totalBytes > 0L) 0f else -1f,
            bytesTransferred = 0L,
            totalBytes = totalBytes,
            status = TransferStatus.RUNNING,
            canPauseResume = canPauseResume
        )
        val existingIdx = items.indexOfFirst { it.id == id }
        if (existingIdx >= 0) items[existingIdx] = item else items.add(0, item)
        mirrorProgress(item, force = true)
        launchEntry(id)
    }

    fun pause(id: String) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0 || items[idx].status != TransferStatus.RUNNING) return
        stopReasons[id] = TransferStatus.PAUSED
        jobs.remove(id)?.cancel()
        val pausedItem = items[idx].copy(status = TransferStatus.PAUSED)
        items[idx] = pausedItem
        mirrorFinish(pausedItem, "Paused — open app to resume", success = true)
    }

    fun resume(id: String) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return
        if (!entries.containsKey(id)) return
        stopReasons.remove(id)
        val prev = items[idx]
        val restarted = prev.copy(
            status = TransferStatus.RUNNING,
            progress = if (prev.totalBytes > 0L) 0f else -1f,
            bytesTransferred = 0L,
            errorMessage = null
        )
        items[idx] = restarted
        mirrorProgress(restarted, force = true)
        launchEntry(id)
    }

    fun cancel(id: String) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return
        val status = items[idx].status
        if (status == TransferStatus.RUNNING || status == TransferStatus.PAUSED) {
            stopReasons[id] = TransferStatus.CANCELLED
            jobs.remove(id)?.cancel()
            val cancelledItem = items[idx].copy(status = TransferStatus.CANCELLED)
            items[idx] = cancelledItem
            entries.remove(id)?.onCancelCleanup?.invoke()
            mirrorFinish(cancelledItem, "Cancelled", success = false)
        } else {
            entries.remove(id)
            items.removeAt(idx)
            mirrorDismiss(id)
        }
    }

    fun clearFinished() {
        val removableIds = items
            .filter { it.status == TransferStatus.COMPLETED || it.status == TransferStatus.CANCELLED || it.status == TransferStatus.FAILED }
            .map { it.id }
            .toSet()
        removableIds.forEach { id ->
            jobs.remove(id)?.cancel()
            entries.remove(id)
            stopReasons.remove(id)
            mirrorDismiss(id)
        }
        items.removeAll { it.id in removableIds }
    }

    private fun launchEntry(id: String) {
        val entry = entries[id] ?: return
        jobs[id] = scope.launch {
            try {
                entry.runner { progress, bytesSent, statusNote ->
                    updateItem(id) { cur ->
                        if (cur.status != TransferStatus.RUNNING) cur
                        else {
                            val updated = cur.copy(
                                progress = progress.coerceIn(-1f, 1f),
                                bytesTransferred = bytesSent.coerceAtLeast(0L),
                                subtitle = statusNote ?: cur.subtitle
                            )
                            mirrorProgress(updated, force = progress >= 1f)
                            updated
                        }
                    }
                }
                if (stopReasons[id] == null) {
                    var completedItem: TransferItem? = null
                    updateItem(id) { cur ->
                        cur.copy(
                            progress = 1f,
                            bytesTransferred = if (cur.totalBytes > 0L) cur.totalBytes else cur.bytesTransferred,
                            status = TransferStatus.COMPLETED,
                            errorMessage = null
                        ).also { completedItem = it }
                    }
                    completedItem?.let { done ->
                        val summary = if (done.totalBytes > 0L) "Done · ${PdfUtils.formatBytes(done.totalBytes)}" else "Completed"
                        mirrorFinish(done, summary, success = true)
                    }
                    entries.remove(id)
                }
            } catch (_: CancellationException) {
                val reason = stopReasons.remove(id) ?: TransferStatus.CANCELLED
                updateItem(id) { cur -> cur.copy(status = reason) }
            } catch (e: Exception) {
                var failedItem: TransferItem? = null
                updateItem(id) { cur ->
                    cur.copy(
                        status = TransferStatus.FAILED,
                        errorMessage = e.message?.take(120) ?: "Transfer failed"
                    ).also { failedItem = it }
                }
                failedItem?.let { fail ->
                    mirrorFinish(fail, fail.errorMessage ?: "Transfer failed", success = false)
                }
            } finally {
                jobs.remove(id)
            }
        }
    }

    private fun updateItem(id: String, transform: (TransferItem) -> TransferItem) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx >= 0) {
            items[idx] = transform(items[idx])
        }
    }
}

/**
 * Sleek top-bar circular progress icon + notification-panel style dropdown
 * displaying active, paused, completed, and failed uploads/backups with Pause/Resume & Cancel controls.
 */
@Composable
fun TopBarTransferIndicator(
    controller: TransferController,
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlossPalette.current
    var expanded by remember { mutableStateOf(false) }
    val running = controller.runningCount
    val paused = controller.pausedCount
    val failed = controller.failedCount
    val hasItems = controller.items.isNotEmpty()
    val rawProgress = controller.overallProgress
    val animatedProgress by animateFloatAsState(
        targetValue = if (rawProgress >= 0f) rawProgress else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "transferRingProgress"
    )

    val ringColor = when {
        running > 0 -> palette.accent
        paused > 0 -> LumenAmber
        failed > 0 -> LumenRose
        else -> LumenEmerald
    }

    AnimatedVisibility(
        visible = hasItems,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = tween(220)),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.78f, animationSpec = tween(180)),
        modifier = modifier
    ) {
        Box {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { expanded = true }
                    .testTag("top_transfer_center_button"),
                contentAlignment = Alignment.Center
            ) {
                when {
                    running > 0 && rawProgress < 0f -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.4.dp,
                            color = ringColor,
                            trackColor = ringColor.copy(alpha = 0.22f)
                        )
                    }
                    running > 0 -> {
                        CircularProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = ringColor,
                            trackColor = ringColor.copy(alpha = 0.22f),
                            strokeCap = StrokeCap.Round
                        )
                    }
                    paused > 0 -> {
                        CircularProgressIndicator(
                            progress = { if (rawProgress >= 0f) animatedProgress else 0.5f },
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = ringColor,
                            trackColor = ringColor.copy(alpha = 0.22f),
                            strokeCap = StrokeCap.Round
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(ringColor.copy(alpha = 0.16f))
                        )
                    }
                }

                Icon(
                    imageVector = when {
                        paused > 0 && running == 0 -> Icons.Default.Pause
                        failed > 0 && running == 0 -> Icons.Default.ErrorOutline
                        running == 0 -> Icons.Default.CheckCircle
                        else -> Icons.Default.CloudUpload
                    },
                    contentDescription = "Active transfers",
                    tint = ringColor,
                    modifier = Modifier.size(15.dp)
                )

                val badgeCount = running + paused
                if (badgeCount > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(ringColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badgeCount.coerceAtMost(9).toString(),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (darkTheme) Color(0xFF061018) else Color.White
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                offset = DpOffset(x = (-6).dp, y = 6.dp),
                containerColor = palette.surfaceBase,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .width(304.dp)
                    .testTag("top_transfer_center_menu")
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Transfers",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val summary = when {
                            running > 0 -> "$running active" + if (paused > 0) " · $paused paused" else ""
                            paused > 0 -> "$paused paused"
                            failed > 0 -> "$failed need attention"
                            else -> "All done"
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = ringColor
                        )
                    }
                    if (controller.items.any { it.status == TransferStatus.COMPLETED || it.status == TransferStatus.CANCELLED || it.status == TransferStatus.FAILED }) {
                        TextButton(
                            onClick = {
                                controller.clearFinished()
                                if (controller.items.isEmpty()) expanded = false
                            }
                        ) {
                            Text("Clear done", fontSize = 11.5.sp)
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    thickness = 0.6.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    controller.items.forEach { item ->
                        TransferPanelRow(
                            item = item,
                            darkTheme = darkTheme,
                            accent = palette.accent,
                            onPause = { controller.pause(item.id) },
                            onResume = { controller.resume(item.id) },
                            onCancel = {
                                controller.cancel(item.id)
                                if (controller.items.isEmpty()) expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferPanelRow(
    item: TransferItem,
    darkTheme: Boolean,
    accent: Color,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val statusColor = when (item.status) {
        TransferStatus.RUNNING -> accent
        TransferStatus.PAUSED -> LumenAmber
        TransferStatus.COMPLETED -> LumenEmerald
        TransferStatus.FAILED -> LumenRose
        TransferStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val palette = LocalGlossPalette.current
    val rowBg = palette.surfaceVariant.copy(alpha = if (darkTheme) 0.72f else 0.65f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = when (item.status) {
                    TransferStatus.RUNNING -> {
                        if (item.totalBytes > 0L && item.progress >= 0f) {
                            val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                            "${PdfUtils.formatBytes(item.bytesTransferred)} / ${PdfUtils.formatBytes(item.totalBytes)} · $pct%"
                        } else {
                            item.subtitle
                        }
                    }
                    TransferStatus.PAUSED -> "Paused · tap play to resume"
                    TransferStatus.COMPLETED -> if (item.totalBytes > 0L) "Done · ${PdfUtils.formatBytes(item.totalBytes)}" else "Completed"
                    TransferStatus.CANCELLED -> "Cancelled"
                    TransferStatus.FAILED -> item.errorMessage ?: "Upload failed"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.canPauseResume && (item.status == TransferStatus.RUNNING || item.status == TransferStatus.PAUSED || item.status == TransferStatus.FAILED)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.16f))
                        .clickable {
                            if (item.status == TransferStatus.RUNNING) onPause() else onResume()
                        }
                        .testTag("transfer_pause_resume_${item.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.status == TransferStatus.RUNNING) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (item.status == TransferStatus.RUNNING) "Pause transfer" else "Resume transfer",
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(onClick = onCancel)
                    .testTag("transfer_cancel_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = if (item.status == TransferStatus.RUNNING || item.status == TransferStatus.PAUSED) "Cancel transfer" else "Dismiss",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        if (item.status == TransferStatus.RUNNING || item.status == TransferStatus.PAUSED) {
            if (item.progress >= 0f) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = statusColor,
                    trackColor = statusColor.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = statusColor,
                    trackColor = statusColor.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round
                )
            }
        } else if (item.status == TransferStatus.COMPLETED) {
            Spacer(modifier = Modifier.height(1.dp))
        }
    }
}
