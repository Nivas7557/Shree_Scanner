package com.lumenscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.DateFilterPreset
import com.lumenscan.app.model.LibraryFilterState
import com.lumenscan.app.model.LibrarySortMode
import com.lumenscan.app.model.SavedDocument
import com.lumenscan.app.ui.theme.LumenAmber
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.PdfUtils
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private const val DAY_MS = 86_400_000L

// Computes remaining milliseconds for a trashed document based on Bin Validity setting
fun binRemainingMillis(doc: SavedDocument, binValidityDays: Int, now: Long = System.currentTimeMillis()): Long? {
    val delAt = doc.deletedAt ?: return null
    if (binValidityDays <= 0) return null // Manual mode never auto-expires
    val expireAt = delAt + binValidityDays.toLong() * DAY_MS
    return (expireAt - now).coerceAtLeast(0L)
}

// True when a trashed document expires within the next 24 hours ("Expires Today")
fun isBinDocExpiringToday(doc: SavedDocument, binValidityDays: Int, now: Long = System.currentTimeMillis()): Boolean {
    val rem = binRemainingMillis(doc, binValidityDays, now) ?: return false
    return rem <= DAY_MS
}

// Formats remaining Short-Term countdown label (e.g. "45s left", "12m left", "Today · 3h", "3d left")
fun formatShortTermBadge(expiresAt: Long, now: Long = System.currentTimeMillis()): Pair<String, Boolean> {
    val rem = expiresAt - now
    if (rem <= 0L) return "Expired" to true
    if (rem < 60_000L) {
        val secs = ceil(rem / 1_000.0).toInt().coerceAtLeast(1)
        return "${secs}s left" to true
    }
    if (rem < 3_600_000L) {
        val mins = ceil(rem / 60_000.0).toInt().coerceAtLeast(1)
        return "${mins}m left" to true
    }
    if (rem <= DAY_MS) {
        val hrs = ceil(rem / 3_600_000.0).toInt().coerceAtLeast(1)
        return "Today · ${hrs}h" to true
    }
    val days = ceil(rem / DAY_MS.toDouble()).toInt()
    return "${days}d left" to (days <= 2)
}

// Formats clean Month-Wise Timeline Header ("Today", "This Week", "December 2026", etc.)
fun formatTimelineBucket(timestampMs: Long, now: Long = System.currentTimeMillis()): String {
    val nowCal = Calendar.getInstance().apply { timeInMillis = now }
    val docCal = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val sameYear = nowCal.get(Calendar.YEAR) == docCal.get(Calendar.YEAR)
    val dayDiff = ((now - timestampMs) / DAY_MS).toInt()
    return when {
        sameYear && nowCal.get(Calendar.DAY_OF_YEAR) == docCal.get(Calendar.DAY_OF_YEAR) -> "Today"
        dayDiff in 1..6 -> "This Week"
        else -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(timestampMs))
    }
}

// Checks whether a document matches a DateFilterPreset / Custom range
fun matchesDatePreset(
    timestampMs: Long,
    preset: DateFilterPreset,
    customStart: Long?,
    customEnd: Long?,
    now: Long = System.currentTimeMillis()
): Boolean {
    val startOfToday = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val startOfMonth = Calendar.getInstance().apply {
        timeInMillis = startOfToday
        set(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    return when (preset) {
        DateFilterPreset.ALL -> true
        DateFilterPreset.TODAY -> timestampMs >= startOfToday
        DateFilterPreset.LAST_7_DAYS -> timestampMs >= (now - 7L * DAY_MS)
        DateFilterPreset.THIS_MONTH -> timestampMs >= startOfMonth
        DateFilterPreset.OLDER_1M -> timestampMs < (now - 30L * DAY_MS)
        DateFilterPreset.OLDER_3M -> timestampMs < (now - 90L * DAY_MS)
        DateFilterPreset.OLDER_6M -> timestampMs < (now - 180L * DAY_MS)
        DateFilterPreset.OLDER_1Y -> timestampMs < (now - 365L * DAY_MS)
        DateFilterPreset.CUSTOM -> {
            val s = customStart ?: Long.MIN_VALUE
            val e = customEnd?.let { it + DAY_MS - 1L } ?: Long.MAX_VALUE
            timestampMs in s..e
        }
    }
}

// Lightweight Duplicate Scan detector (groups docs with identical normalized title OR identical page-count + near-identical size)
fun findDuplicateDocIds(docs: List<SavedDocument>): Set<String> {
    if (docs.size < 2) return emptySet()
    val dupIds = mutableSetOf<String>()
    val byTitle = docs.groupBy {
        it.title.trim().lowercase().replace(Regex("[_\\-\\s]+"), " ")
    }
    byTitle.values.filter { it.size >= 2 }.forEach { group ->
        group.forEach { dupIds.add(it.id) }
    }
    // Also detect near-identical multi-page/size pairs
    val bySizeKey = docs.groupBy { d ->
        val kbBucket = PdfUtils.scannedSizeBytes(d.pages) / 20_480L // 20 KB bucket
        "${d.pages.size}:$kbBucket"
    }
    bySizeKey.values.filter { it.size >= 2 }.forEach { group ->
        // Only flag if titles share at least one meaningful word or both are generic
        for (i in group.indices) {
            for (j in i + 1 until group.size) {
                val a = group[i]
                val b = group[j]
                if (kotlin.math.abs(a.updatedAt - b.updatedAt) <= 14L * DAY_MS) {
                    dupIds.add(a.id)
                    dupIds.add(b.id)
                }
            }
        }
    }
    return dupIds
}

// Glowing Top-Bar Expiry Bin Icon:
// Pulses with a warm crimson/amber aura whenever any trashed document expires today (<= 24h left)
@Composable
fun GlowingExpiryBinAction(
    trashedCount: Int,
    hasExpiringToday: Boolean,
    onClick: () -> Unit
) {
    val pulseScale = if (hasExpiringToday) {
        val inf = rememberInfiniteTransition(label = "binGlowPulse")
        val anim by inf.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "binGlowScale"
        )
        anim
    } else {
        1f
    }

    val glowAlpha = if (hasExpiringToday) {
        val inf = rememberInfiniteTransition(label = "binGlowAlpha")
        val anim by inf.animateFloat(
            initialValue = 0.22f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "binGlowAlphaVal"
        )
        anim
    } else {
        0f
    }

    Box(
        modifier = Modifier.size(44.dp),
        contentAlignment = Alignment.Center
    ) {
        if (hasExpiringToday) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                LumenRose.copy(alpha = glowAlpha),
                                LumenAmber.copy(alpha = glowAlpha * 0.45f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        IconButton(onClick = onClick) {
            Icon(
                imageVector = if (trashedCount > 0) Icons.Default.DeleteSweep else Icons.Default.DeleteOutline,
                contentDescription = "Expiry Bin",
                tint = when {
                    hasExpiringToday -> LumenRose
                    trashedCount > 0 -> LumenAmber
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        if (trashedCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 4.dp)
                    .clip(CircleShape)
                    .background(if (hasExpiringToday) LumenRose else LumenSkyDeep)
                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (trashedCount > 99) "99+" else "$trashedCount",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp
                )
            }
        }
    }
}

// Compact Animated Retention Strip shown right before Done (Filter Studio) & inside Export Hub:
// Lets users pick [ Permanent ] | [ ⏳ Short-Term (3d/7d/15d/30d/Custom) ] | [ ⭐ Important ] in 1 tap!
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentRetentionStrip(
    isImportant: Boolean,
    expiresAt: Long?,
    darkTheme: Boolean,
    onRetentionChange: (isImportant: Boolean, expiresAt: Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomDatePicker by remember { mutableStateOf(false) }
    val isShortTerm = expiresAt != null
    val isPermanent = !isImportant && !isShortTerm

    val cardBg = if (darkTheme) Color(0xFF101827) else Color(0xFFF8FAFC)
    val borderCol = if (darkTheme) Color(0xFF223047) else Color(0xFFE2E8F0)

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = cardBg,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isImportant -> LumenAmber.copy(alpha = 0.55f)
                isShortTerm -> LumenSky.copy(alpha = 0.55f)
                else -> borderCol
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RetentionPill(
                    label = "Permanent",
                    icon = Icons.Default.AllInclusive,
                    selected = isPermanent,
                    accent = LumenEmerald,
                    darkTheme = darkTheme,
                    onClick = { onRetentionChange(false, null) },
                    modifier = Modifier.weight(1f)
                )
                val activeExp = expiresAt
                RetentionPill(
                    label = if (isShortTerm && activeExp != null) {
                        val (txt, _) = formatShortTermBadge(activeExp)
                        "Short · $txt"
                    } else "Short-Term",
                    icon = Icons.Default.AccessTime,
                    selected = isShortTerm,
                    accent = LumenSky,
                    darkTheme = darkTheme,
                    onClick = {
                        if (isShortTerm) {
                            onRetentionChange(false, null)
                        } else {
                            onRetentionChange(false, System.currentTimeMillis() + 7L * DAY_MS)
                        }
                    },
                    modifier = Modifier.weight(1.15f)
                )
                RetentionPill(
                    label = "Important",
                    icon = Icons.Default.Star,
                    selected = isImportant,
                    accent = LumenAmber,
                    darkTheme = darkTheme,
                    onClick = {
                        if (isImportant) onRetentionChange(false, null)
                        else onRetentionChange(true, null)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (isShortTerm) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Keep:",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val now = System.currentTimeMillis()
                    val presets = listOf(1 to "24h", 3 to "3d", 7 to "7d", 15 to "15d", 30 to "30d")
                    val approxDays = ceil(((expiresAt ?: now) - now).coerceAtLeast(0L) / DAY_MS.toDouble()).toInt()
                    presets.forEach { (days, label) ->
                        val active = approxDays == days
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    if (active) LumenSky.copy(alpha = 0.24f)
                                    else Color.White.copy(alpha = if (darkTheme) 0.06f else 0.7f)
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = if (active) LumenSky else borderCol,
                                    shape = RoundedCornerShape(7.dp)
                                )
                                .clickable { onRetentionChange(false, System.currentTimeMillis() + days.toLong() * DAY_MS) }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) LumenSky else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(LumenAmber.copy(alpha = 0.14f))
                            .border(0.8.dp, LumenAmber.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                            .clickable { showCustomDatePicker = true }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Pick Date…",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                            color = LumenAmber
                        )
                    }
                }
            }
        }
    }

    if (showCustomDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (expiresAt ?: (System.currentTimeMillis() + 7L * DAY_MS))
        )
        DatePickerDialog(
            onDismissRequest = { showCustomDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = pickerState.selectedDateMillis
                        if (picked != null) {
                            // End of chosen day so it expires cleanly at end of that date
                            val targetMs = maxOf(picked + DAY_MS - 60_000L, System.currentTimeMillis() + 3_600_000L)
                            onRetentionChange(false, targetMs)
                        }
                        showCustomDatePicker = false
                    }
                ) { Text("Set Expiry") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun RetentionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = if (darkTheme) 0.24f else 0.16f)
        else Color.Transparent,
        animationSpec = tween(180),
        label = "retentionBg"
    )
    val contentCol by animateColorAsState(
        targetValue = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "retentionFg"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = contentCol, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = contentCol,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// Comprehensive Library Filter & Sort ModalBottomSheet:
// Includes Recent Presets, Older-Files Cleanup Presets (with live count + MB), Custom DateRangePicker,
// Sort Modes, and Smart Filters (Not on Drive, Large > 5MB, Expiring Soon, Duplicates)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryFilterSheet(
    allActiveDocs: List<SavedDocument>,
    filterState: LibraryFilterState,
    darkTheme: Boolean,
    onFilterChange: (LibraryFilterState) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDateRangeDialog by remember { mutableStateOf(false) }

    // Precompute counts & MB for Older presets so user immediately sees cleanup impact
    val now = remember { System.currentTimeMillis() }
    val presetStats = remember(allActiveDocs) {
        DateFilterPreset.entries.associateWith { preset ->
            if (preset == DateFilterPreset.CUSTOM) 0 to 0L
            else {
                val matched = allActiveDocs.filter { matchesDatePreset(it.updatedAt, preset, null, null, now) }
                matched.size to matched.sumOf { PdfUtils.scannedSizeBytes(it.pages) }
            }
        }
    }
    val dupCount = remember(allActiveDocs) { findDuplicateDocIds(allActiveDocs).size }
    val notOnDriveCount = remember(allActiveDocs) { allActiveDocs.count { it.driveFileId.isNullOrBlank() } }
    val largeCount = remember(allActiveDocs) { allActiveDocs.count { PdfUtils.scannedSizeBytes(it.pages) >= 5L * 1024L * 1024L } }
    val expiringSoonCount = remember(allActiveDocs) {
        allActiveDocs.count { d -> d.expiresAt != null && (d.expiresAt - now) <= 30L * DAY_MS }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (darkTheme) Color(0xFF0E1523) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.FilterList, contentDescription = null, tint = LumenSky, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Filter, Date Range & Sort",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                if (filterState.hasNonDefaultState) {
                    TextButton(onClick = { onFilterChange(LibraryFilterState()) }) {
                        Text("Reset All", color = LumenRose)
                    }
                }
            }

            // 1. Recent Date Presets + Custom Date Range
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Recent & Date Range",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        DateFilterPreset.ALL,
                        DateFilterPreset.TODAY,
                        DateFilterPreset.LAST_7_DAYS,
                        DateFilterPreset.THIS_MONTH
                    ).forEach { preset ->
                        val cnt = presetStats[preset]?.first ?: 0
                        FilterChip(
                            selected = filterState.datePreset == preset,
                            onClick = { onFilterChange(filterState.copy(datePreset = preset)) },
                            label = {
                                Text(
                                    text = if (preset == DateFilterPreset.ALL) "All ($cnt)" else "${preset.label} ($cnt)",
                                    maxLines = 1
                                )
                            }
                        )
                    }
                    FilterChip(
                        selected = filterState.datePreset == DateFilterPreset.CUSTOM,
                        onClick = { showDateRangeDialog = true },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            val lbl = if (filterState.datePreset == DateFilterPreset.CUSTOM &&
                                filterState.customStartMillis != null && filterState.customEndMillis != null
                            ) {
                                val fmt = SimpleDateFormat("dd MMM", Locale.getDefault())
                                "${fmt.format(Date(filterState.customStartMillis))} – ${fmt.format(Date(filterState.customEndMillis))}"
                            } else "Custom Range…"
                            Text(lbl, maxLines = 1)
                        }
                    )
                }
            }

            // 2. Older Files Cleanup Presets (live count + MB readout)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Older Files (Cleanup & Archiving)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LumenAmber
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        DateFilterPreset.OLDER_1M,
                        DateFilterPreset.OLDER_3M,
                        DateFilterPreset.OLDER_6M,
                        DateFilterPreset.OLDER_1Y
                    ).forEach { preset ->
                        val (cnt, bytes) = presetStats[preset] ?: (0 to 0L)
                        val sizePart = if (cnt > 0) " · ${PdfUtils.formatBytes(bytes)}" else ""
                        FilterChip(
                            selected = filterState.datePreset == preset,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LumenAmber.copy(alpha = 0.22f),
                                selectedLabelColor = LumenAmber
                            ),
                            onClick = {
                                val next = if (filterState.datePreset == preset) DateFilterPreset.ALL else preset
                                onFilterChange(filterState.copy(datePreset = next))
                            },
                            label = { Text("${preset.label} ($cnt$sizePart)", maxLines = 1) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            // 3. Smart Filters (Drive Backup, Large Files, Expiring Soon, Duplicates)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Smart Filters",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = filterState.onlyNotOnDrive,
                        onClick = { onFilterChange(filterState.copy(onlyNotOnDrive = !filterState.onlyNotOnDrive)) },
                        leadingIcon = { Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Not on Drive ($notOnDriveCount)", maxLines = 1) }
                    )
                    FilterChip(
                        selected = filterState.onlyLargeFiles,
                        onClick = { onFilterChange(filterState.copy(onlyLargeFiles = !filterState.onlyLargeFiles)) },
                        leadingIcon = { Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Large > 5 MB ($largeCount)", maxLines = 1) }
                    )
                    FilterChip(
                        selected = filterState.onlyExpiringSoon,
                        onClick = { onFilterChange(filterState.copy(onlyExpiringSoon = !filterState.onlyExpiringSoon)) },
                        leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Expiring Soon ($expiringSoonCount)", maxLines = 1) }
                    )
                    FilterChip(
                        selected = filterState.onlyDuplicates,
                        onClick = { onFilterChange(filterState.copy(onlyDuplicates = !filterState.onlyDuplicates)) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Duplicates ($dupCount)", maxLines = 1) }
                    )
                }
            }

            // 4. Sort By
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = LumenSky, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Sort Order",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LibrarySortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = filterState.sortMode == mode,
                            onClick = { onFilterChange(filterState.copy(sortMode = mode)) },
                            label = { Text(mode.label, maxLines = 1) }
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Apply Filters", color = Color.White)
            }
        }
    }

    if (showDateRangeDialog) {
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = filterState.customStartMillis,
            initialSelectedEndDateMillis = filterState.customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    enabled = rangeState.selectedStartDateMillis != null,
                    onClick = {
                        val s = rangeState.selectedStartDateMillis
                        val e = rangeState.selectedEndDateMillis ?: s
                        if (s != null) {
                            onFilterChange(
                                filterState.copy(
                                    datePreset = DateFilterPreset.CUSTOM,
                                    customStartMillis = s,
                                    customEndMillis = e
                                )
                            )
                        }
                        showDateRangeDialog = false
                    }
                ) { Text("Apply Range") }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangeDialog = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(
                state = rangeState,
                modifier = Modifier.height(420.dp)
            )
        }
    }
}

// Expiry Bin (Recycle Bin) ModalBottomSheet:
// Shows expiring-today scans highlighted at top, 1-tap Restore, Permanent Delete, & Empty Bin!
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryBinSheet(
    trashedDocs: List<SavedDocument>,
    binValidityDays: Int,
    darkTheme: Boolean,
    onRestoreDoc: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onPermanentlyDeleteDoc: (SavedDocument) -> Unit,
    onEmptyBin: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var confirmEmptyBin by remember { mutableStateOf(false) }
    var confirmDeleteSingleDoc by remember { mutableStateOf<SavedDocument?>(null) }
    var shreddingBinDoc by remember { mutableStateOf<Pair<Bitmap, SavedDocument>?>(null) }
    val now = remember(trashedDocs) { System.currentTimeMillis() }
    val sortedTrash = remember(trashedDocs, binValidityDays) {
        trashedDocs.sortedWith(
            compareBy<SavedDocument> { binRemainingMillis(it, binValidityDays, now) ?: Long.MAX_VALUE }
                .thenByDescending { it.deletedAt ?: 0L }
        )
    }
    val totalTrashBytes = remember(sortedTrash) {
        sortedTrash.sumOf { PdfUtils.scannedSizeBytes(it.pages) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (darkTheme) Color(0xFF0E1523) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = LumenRose, modifier = Modifier.size(21.dp))
                        Text(
                            text = "Expiry Bin (${sortedTrash.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Text(
                        text = if (binValidityDays > 0) {
                            "Auto-deletes after $binValidityDays days · ${PdfUtils.formatBytes(totalTrashBytes)}"
                        } else {
                            "Manual retention (Settings → Bin Validity) · ${PdfUtils.formatBytes(totalTrashBytes)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Bin")
                }
            }

            if (sortedTrash.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Expiry Bin is Empty",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Deleted scans and expired Short-Term files appear here safely.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRestoreAll,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 7.dp)
                    ) {
                        Icon(Icons.Default.RestoreFromTrash, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(16.dp))
                        Text(" Restore All", color = LumenEmerald)
                    }
                    OutlinedButton(
                        onClick = { confirmEmptyBin = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 7.dp)
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, tint = LumenRose, modifier = Modifier.size(16.dp))
                        Text(" Empty Bin", color = LumenRose)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sortedTrash, key = { it.id }) { doc ->
                        val rem = binRemainingMillis(doc, binValidityDays, now)
                        val expToday = rem != null && rem <= DAY_MS
                        val remLabel = when {
                            rem == null -> "Manual Bin"
                            rem <= DAY_MS -> {
                                val hrs = ceil(rem / 3_600_000.0).toInt().coerceAtLeast(1)
                                "Expires Today · ${hrs}h left"
                            }
                            else -> "${ceil(rem / DAY_MS.toDouble()).toInt()}d left in Bin"
                        }
                        val cardBg = if (darkTheme) Color(0xFF151E30) else Color(0xFFF8FAFC)
                        val border = if (expToday) LumenRose.copy(alpha = 0.75f)
                        else if (darkTheme) Color(0xFF233047) else Color(0xFFE2E8F0)

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (expToday) LumenRose.copy(alpha = if (darkTheme) 0.14f else 0.08f) else cardBg,
                            border = BorderStroke(if (expToday) 1.2.dp else 1.dp, border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (doc.isImportant) {
                                            Icon(Icons.Default.Star, contentDescription = null, tint = LumenAmber, modifier = Modifier.size(14.dp))
                                        }
                                        Text(
                                            text = doc.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = remLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (expToday) LumenRose else LumenAmber
                                        )
                                        Text(
                                            text = "· ${PdfUtils.formatBytes(PdfUtils.scannedSizeBytes(doc.pages))} · ${doc.pages.size}p",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    doc.deletedAt?.let { dAt ->
                                        Text(
                                            text = "Trashed ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(dAt))}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onRestoreDoc(doc.id) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = LumenEmerald, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { confirmDeleteSingleDoc = doc },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.DeleteForever, contentDescription = "Delete forever", tint = LumenRose, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Normal confirmation + Paper Shredder for deleting an individual file from Expiry Bin (no lock screen needed)
    val singleTarget = confirmDeleteSingleDoc
    if (singleTarget != null) {
        ShredDeleteConfirmDialog(
            title = "Delete Permanently?",
            message = "Shred & permanently erase \"${singleTarget.title}\" from the Expiry Bin? This cannot be undone.",
            darkTheme = darkTheme,
            confirmLabel = "Shred & Delete",
            onConfirmShred = {
                confirmDeleteSingleDoc = null
                val coverPath = singleTarget.pages.firstOrNull()?.processedPath
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) {
                        coverPath?.let { ScanStorage.decodeSampledBitmap(it, 1000) }
                    } ?: createSyntheticPaperBitmap(
                        title = singleTarget.title,
                        subtitle = "${singleTarget.pages.size} page(s) · Permanent Erase",
                        badge = "EXPIRY BIN"
                    )
                    shreddingBinDoc = bmp to singleTarget
                }
            },
            onDismiss = { confirmDeleteSingleDoc = null }
        )
    }

    val activeBinShred = shreddingBinDoc
    if (activeBinShred != null) {
        FullscreenShredderModal(
            bitmap = activeBinShred.first,
            onFinished = {
                val erasedDoc = activeBinShred.second
                shreddingBinDoc = null
                onPermanentlyDeleteDoc(erasedDoc)
            }
        )
    }

    // Empty Bin confirmation -> triggers Android Screen Lock authentication in MainActivity before shredding all
    if (confirmEmptyBin) {
        val importantInBin = sortedTrash.count { it.isImportant }
        ShredDeleteConfirmDialog(
            title = "Empty Expiry Bin?",
            message = if (importantInBin > 0) {
                "Permanently shred all ${sortedTrash.size} trashed scan(s) (${PdfUtils.formatBytes(totalTrashBytes)}), including $importantInBin ⭐ Important scan(s)?\n\nRequires Android Screen Lock (Fingerprint / PIN / Pattern) authentication."
            } else {
                "Permanently shred all ${sortedTrash.size} trashed scan(s) (${PdfUtils.formatBytes(totalTrashBytes)})?\n\nRequires Android Screen Lock (Fingerprint / PIN / Pattern) authentication."
            },
            darkTheme = darkTheme,
            confirmLabel = "Verify & Empty",
            onConfirmShred = {
                confirmEmptyBin = false
                onEmptyBin()
            },
            onDismiss = { confirmEmptyBin = false }
        )
    }
}
