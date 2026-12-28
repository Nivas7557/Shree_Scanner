package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import shree.lumenscan.model.SavedDocument
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import androidx.compose.runtime.produceState
import shree.lumenscan.utils.BitmapPreviewCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val gridShortDateFmt: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM", Locale.getDefault())
}
private val batchFmtCache = object : ThreadLocal<MutableMap<String, SimpleDateFormat>>() {
    override fun initialValue(): MutableMap<String, SimpleDateFormat> = HashMap(4)
}

enum class BatchDateSuffix(val label: String, val pattern: String?) {
    NONE("No Date", null),
    ISO_DATE("YYYY-MM-DD", "yyyy-MM-dd"),
    COMPACT_DATE("DD-MMM-YY", "dd-MMM-yy"),
    YEAR_MONTH("YYYYMM", "yyyyMM")
}

enum class BatchIndexSuffix(val label: String) {
    PADDED_2("01, 02"),
    PLAIN("1, 2"),
    NONE("No Index")
}

enum class BatchSeparator(val label: String, val token: String) {
    UNDERSCORE("_", "_"),
    HYPHEN("-", "-"),
    SPACE("Space", " ")
}

/**
 * Formats a single renamed title for batch rename according to user pattern choices.
 * Supports `{title}` in basePattern to preserve each document's original name while appending date/index suffixes.
 */
fun formatBatchRenamedTitle(
    doc: SavedDocument,
    positionIndex: Int,
    basePattern: String,
    keepOriginalTitle: Boolean,
    dateSuffix: BatchDateSuffix,
    useTodayDate: Boolean,
    indexSuffix: BatchIndexSuffix,
    startNumber: Int,
    separator: BatchSeparator,
    nowMillis: Long
): String {
    val cleanOrig = doc.title.trim().ifEmpty { "Scan" }
    val cleanBase = if (keepOriginalTitle) {
        cleanOrig
    } else {
        val raw = basePattern.trim()
        if (raw.isEmpty()) cleanOrig else raw.replace("{title}", cleanOrig, ignoreCase = true)
    }

    val parts = mutableListOf(cleanBase)

    dateSuffix.pattern?.let { fmt ->
        val ts = if (useTodayDate) nowMillis else doc.updatedAt
        val formatter = batchFmtCache.get()!!.getOrPut(fmt) { SimpleDateFormat(fmt, Locale.US) }
        val formattedDate = formatter.format(Date(ts))
        parts.add(formattedDate)
    }

    val num = startNumber + positionIndex
    when (indexSuffix) {
        BatchIndexSuffix.PADDED_2 -> parts.add(String.format(Locale.US, "%02d", num))
        BatchIndexSuffix.PLAIN -> parts.add(num.toString())
        BatchIndexSuffix.NONE -> Unit
    }

    val joined = parts.filter { it.isNotBlank() }.joinToString(separator.token)
    return joined.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().ifEmpty { cleanOrig }
}

@Composable
fun BatchRenameDialog(
    selectedDocs: List<SavedDocument>,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onApplyRenames: (Map<String, String>) -> Unit
) {
    val nowMillis = remember { System.currentTimeMillis() }
    var keepOriginalTitle by remember { mutableStateOf(false) }
    var baseName by remember { mutableStateOf("Scan") }
    var dateSuffix by remember { mutableStateOf(BatchDateSuffix.ISO_DATE) }
    var useTodayDate by remember { mutableStateOf(false) }
    var indexSuffix by remember { mutableStateOf(BatchIndexSuffix.PADDED_2) }
    var startNumber by remember { mutableIntStateOf(1) }
    var separator by remember { mutableStateOf(BatchSeparator.UNDERSCORE) }

    val palette = LocalGlossPalette.current
    val subtleFill = palette.surfaceVariant
    val borderCol = palette.rimTop.copy(alpha = if (darkTheme) 0.40f else 0.72f)

    val previewPairs = remember(
        selectedDocs,
        keepOriginalTitle,
        baseName,
        dateSuffix,
        useTodayDate,
        indexSuffix,
        startNumber,
        separator
    ) {
        selectedDocs.mapIndexed { idx, doc ->
            doc to formatBatchRenamedTitle(
                doc = doc,
                positionIndex = idx,
                basePattern = baseName,
                keepOriginalTitle = keepOriginalTitle,
                dateSuffix = dateSuffix,
                useTodayDate = useTodayDate,
                indexSuffix = indexSuffix,
                startNumber = startNumber,
                separator = separator,
                nowMillis = nowMillis
            )
        }
    }

    val canApply = selectedDocs.isNotEmpty() &&
        (keepOriginalTitle || baseName.trim().isNotEmpty()) &&
        ( !keepOriginalTitle || dateSuffix != BatchDateSuffix.NONE || indexSuffix != BatchIndexSuffix.NONE )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DriveFileRenameOutline,
                    contentDescription = null,
                    tint = LumenSky,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Batch Rename (${selectedDocs.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Base Naming Mode Chips: Custom Pattern vs Keep Original Title + Suffix
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PatternChoiceChip(
                        text = "Custom Prefix",
                        selected = !keepOriginalTitle,
                        subtleFill = subtleFill,
                        borderCol = borderCol,
                        modifier = Modifier.weight(1f)
                    ) { keepOriginalTitle = false }

                    PatternChoiceChip(
                        text = "Keep Original + Suffix",
                        selected = keepOriginalTitle,
                        subtleFill = subtleFill,
                        borderCol = borderCol,
                        modifier = Modifier.weight(1f)
                    ) { keepOriginalTitle = true }
                }

                if (!keepOriginalTitle) {
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it.take(48) },
                        label = { Text("Base Name (use {title} for original)") },
                        placeholder = { Text("e.g. Receipt, Tax_Doc, {title}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Date Suffix Pattern
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Date Suffix",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (dateSuffix != BatchDateSuffix.NONE) {
                            Text(
                                text = if (useTodayDate) "Source: Today ▾" else "Source: Scan Date ▾",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = LumenSky,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LumenSky.copy(alpha = 0.12f))
                                    .clickable { useTodayDate = !useTodayDate }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BatchDateSuffix.entries.forEach { opt ->
                            PatternChoiceChip(
                                text = opt.label,
                                selected = dateSuffix == opt,
                                subtleFill = subtleFill,
                                borderCol = borderCol
                            ) { dateSuffix = opt }
                        }
                    }
                }

                // Index Suffix + Start Counter
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Index Suffix",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (indexSuffix != BatchIndexSuffix.NONE) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Start:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(subtleFill)
                                        .border(0.75.dp, borderCol, CircleShape)
                                        .clickable { if (startNumber > 1) startNumber-- },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Decrease start", modifier = Modifier.size(13.dp))
                                }
                                Text(
                                    text = "$startNumber",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = LumenSky
                                )
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(subtleFill)
                                        .border(0.75.dp, borderCol, CircleShape)
                                        .clickable { if (startNumber < 999) startNumber++ },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Increase start", modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BatchIndexSuffix.entries.forEach { opt ->
                            PatternChoiceChip(
                                text = opt.label,
                                selected = indexSuffix == opt,
                                subtleFill = subtleFill,
                                borderCol = borderCol,
                                modifier = Modifier.weight(1f)
                            ) { indexSuffix = opt }
                        }
                    }
                }

                // Separator Choice
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Separator:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BatchSeparator.entries.forEach { sep ->
                        PatternChoiceChip(
                            text = sep.label,
                            selected = separator == sep,
                            subtleFill = subtleFill,
                            borderCol = borderCol
                        ) { separator = sep }
                    }
                }

                // Live Before -> After Preview Box
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(subtleFill)
                        .border(0.75.dp, borderCol, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Live Preview",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = LumenEmerald
                    )
                    previewPairs.take(4).forEach { (doc, newTitle) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = doc.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.42f)
                            )
                            Text(
                                text = "→",
                                style = MaterialTheme.typography.labelSmall,
                                color = LumenSky
                            )
                            Text(
                                text = newTitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.58f)
                            )
                        }
                    }
                    if (previewPairs.size > 4) {
                        Text(
                            text = "+ ${previewPairs.size - 4} more document(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canApply,
                colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                onClick = {
                    val renameMap = previewPairs.associate { (doc, newTitle) -> doc.id to newTitle }
                    onApplyRenames(renameMap)
                }
            ) {
                Text("Rename ${selectedDocs.size}", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PatternChoiceChip(
    text: String,
    selected: Boolean,
    subtleFill: Color,
    borderCol: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) LumenSky.copy(alpha = 0.20f) else subtleFill)
            .border(
                width = 0.85.dp,
                color = if (selected) LumenSky else borderCol,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Clean 2-column Grid View card for the Main File Explorer.
 * Preserves thumbnail preview, page count badge, ⭐ Important spring star, ⏳ Short-Term countdown,
 * multi-select checkbox, tap-to-preview, long-press-to-select, and compact quick action row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryDocGridCard(
    doc: SavedDocument,
    selectionMode: Boolean,
    isPicked: Boolean,
    cardBg: Color,
    cardBorder: Color,
    subtleFill: Color,
    darkTheme: Boolean = true,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onSelectToggle: () -> Unit = onCardLongClick,
    onStarClick: () -> Unit,
    onExpiryBadgeClick: () -> Unit,
    onExportHubClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
    enableSharedElement: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
    modifier: Modifier = Modifier
) {
    val firstPagePath = doc.pages.firstOrNull()?.processedPath
    val thumb by produceState<Bitmap?>(
        initialValue = firstPagePath?.let { BitmapPreviewCache.getCachedThumb(it, 380) },
        firstPagePath
    ) {
        value = firstPagePath?.let { path ->
            withContext(Dispatchers.IO) {
                BitmapPreviewCache.getOrDecodeThumb(path, 380)
            }
        }
    }
    val shortDate = remember(doc.updatedAt) {
        gridShortDateFmt.get()!!.format(Date(doc.updatedAt))
    }
    val starScale by animateFloatAsState(
        targetValue = if (doc.isImportant) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "gridStarScale"
    )
    val animatedBorder by animateColorAsState(
        targetValue = when {
            isPicked -> LumenSky
            doc.isImportant -> LumenAmber.copy(alpha = 0.50f)
            else -> cardBorder
        },
        animationSpec = tween(180),
        label = "gridCardBorder"
    )
    val shortTermBadge = doc.expiresAt?.let { formatShortTermBadge(it, nowMillis) }

    val gridPalette = LocalGlossPalette.current
    val gradientEnabled = shree.lumenscan.ui.theme.LocalGradientThemesEnabled.current
    val cardShape = RoundedCornerShape(16.dp)
    val coverShape = RoundedCornerShape(12.dp)
    val itemBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
        colors = when {
            isPicked -> listOf(
                gridPalette.accent.copy(alpha = if (darkTheme) 0.24f else 0.16f),
                gridPalette.accentDeep.copy(alpha = if (darkTheme) 0.14f else 0.08f)
            )
            doc.isImportant -> listOf(
                LumenAmber.copy(alpha = if (darkTheme) 0.14f else 0.10f),
                Color.Transparent
            )
            gradientEnabled -> listOf(
                gridPalette.surfaceBase.copy(alpha = if (darkTheme) 0.34f else 0.44f),
                gridPalette.panelBottom.copy(alpha = if (darkTheme) 0.16f else 0.18f)
            )
            else -> listOf(Color.Transparent, Color.Transparent)
        }
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(itemBrush)
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onCardLongClick
            )
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Floating paper cover resting directly on soft ambient backdrop (zero boxy frame)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.04f)
                .lumenSharedElement("doc-cover-${doc.id}", enabled = enableSharedElement)
                .shadow(
                    elevation = if (darkTheme) 6.dp else 7.dp,
                    shape = coverShape,
                    ambientColor = gridPalette.accent.copy(alpha = 0.22f),
                    clip = false
                )
                .clip(coverShape)
                .background(if (darkTheme) gridPalette.surfaceVariant else Color.White)
                .border(
                    width = if (isPicked) 1.5.dp else 0.dp,
                    color = if (isPicked) gridPalette.accent else Color.Transparent,
                    shape = coverShape
                )
        ) {
            val thumbBmp = thumb
            if (thumbBmp != null) {
                val thumbImg = remember(thumbBmp) { thumbBmp.asImageBitmap() }
                Image(
                    bitmap = thumbImg,
                    contentDescription = doc.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(subtleFill),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        tint = LumenSky,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            //eng Top-left: Default clickable selection dot (○/✔) so user can tick documents directly without toolbar mode toggles.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onSelectToggle)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isPicked) Color(0xCC0B111E) else Color(0x88070B14)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPicked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (isPicked) "Selected" else "Select document",
                    tint = if (isPicked) LumenSky else Color.White.copy(alpha = if (selectionMode) 0.95f else 0.72f),
                    modifier = Modifier.size(16.dp)
                )
            }

            //eng Bottom-right: Page count pill stays crisp and unobstructed.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8070B14))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${doc.pages.size}p",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = Color.White
                )
            }

            // Top-right: ⭐ Important spring button with 48dp accessible touch target
            if (!selectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onStarClick)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0xB8070B14)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (doc.isImportant) Icons.Default.Star else Icons.Default.StarOutline,
                        contentDescription = if (doc.isImportant) "Remove Important" else "Mark Important",
                        tint = if (doc.isImportant) LumenAmber else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier
                            .size(15.dp)
                            .scale(starScale)
                    )
                }
            }

            // Bottom-left: Live Short-Term expiry pill if set
            if (shortTermBadge != null) {
                val (expLabel, urgent) = shortTermBadge
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .minimumInteractiveComponentSize()
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (urgent) LumenRose.copy(alpha = 0.92f) else Color(0xCC0B111E))
                        .clickable(onClick = onExpiryBadgeClick)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        Icons.Default.AccessTime,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = expLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                }
            }
        }

        // Compact editorial footer directly on card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Text(
                text = doc.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.lumenSharedBounds("doc-title-${doc.id}", enabled = enableSharedElement)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = shortDate,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (!selectionMode) {
                    val primaryTint = if (darkTheme) gridPalette.accent else gridPalette.accentDeep
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onExportHubClick)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Outbox,
                                contentDescription = "Export Hub",
                                tint = primaryTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onShareClick)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = "Share PDF",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onDeleteClick)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = LumenRose,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
