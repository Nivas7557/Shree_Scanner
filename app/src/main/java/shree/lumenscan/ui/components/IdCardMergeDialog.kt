package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class IdCardMergeConfig(
    val sideBySide: Boolean = true,
    val scalePercent: Int = 100,
    val swapOrder: Boolean = false,
    val showCutGuides: Boolean = true
)

/**
 * Interactive ID Card Composer (Aadhaar / PAN / Front & Back):
 * Lets users choose Side-by-Side (1×2 equal-height composition) OR Top & Bottom (2×1),
 * fine-tune manual card size (65%–135%), swap left/right order, and toggle print cut-guides
 * with a live A4 preview before merging!
 */
@Composable
fun IdCardMergeDialog(
    card1Path: String,
    card2Path: String,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onConfirmMerge: (IdCardMergeConfig) -> Unit
) {
    val gloss = LocalGlossPalette.current
    var sideBySide by remember { mutableStateOf(true) }
    var scaleSlider by remember { mutableFloatStateOf(100f) }
    var swapOrder by remember { mutableStateOf(false) }
    var showCutGuides by remember { mutableStateOf(true) }

    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var thumb1 by remember(card1Path) { mutableStateOf<Bitmap?>(null) }
    var thumb2 by remember(card2Path) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(card1Path, card2Path) {
        withContext(Dispatchers.IO) {
            thumb1 = ScanStorage.decodeSampledBitmap(card1Path, 760)
            thumb2 = ScanStorage.decodeSampledBitmap(card2Path, 760)
        }
    }

    val scaleInt = scaleSlider.roundToInt().coerceIn(65, 135)

    LaunchedEffect(thumb1, thumb2, sideBySide, scaleInt, swapOrder, showCutGuides) {
        val b1 = thumb1
        val b2 = thumb2
        if (b1 != null && b2 != null) {
            val first = if (swapOrder) b2 else b1
            val second = if (swapOrder) b1 else b2
            val composed = withContext(Dispatchers.Default) {
                val full = PdfUtils.mergeIdCardBitmaps(
                    front = first,
                    back = second,
                    sideBySide = sideBySide,
                    scalePercent = scaleInt,
                    showCutGuides = showCutGuides
                )
                val scaled = Bitmap.createScaledBitmap(full, 620, 877, true)
                full.recycle()
                scaled
            }
            previewBmp = composed
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            shape = RoundedCornerShape(22.dp),
            color = gloss.panelTop,
            border = BorderStroke(
                1.1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), gloss.accent.copy(alpha = 0.55f)))
            ),
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.verticalGradient(listOf(gloss.panelTop, gloss.panelBottom)))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ID Card Sheet Composer",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Same-height composition · Custom size",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Live A4 Preview Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp, max = 250.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (darkTheme) gloss.bgBase else gloss.bgMid1)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBmp
                    if (bmp != null && !bmp.isRecycled) {
                        val previewImg = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = previewImg,
                            contentDescription = "ID sheet preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .aspectRatio(210f / 297f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        )
                    } else {
                        CircularProgressIndicator(
                            color = gloss.accent,
                            strokeWidth = 2.4.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // 1. Layout Selector: Side-by-Side (1×2) vs Top & Bottom (2×1)
                Text(
                    text = "Card Layout",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IdLayoutOptionCard(
                        icon = Icons.Default.ViewColumn,
                        title = "Side by Side",
                        subtitle = "1 × 2 · Same Height",
                        selected = sideBySide,
                        accent = gloss.accent,
                        darkTheme = darkTheme,
                        onClick = { sideBySide = true },
                        modifier = Modifier.weight(1f)
                    )
                    IdLayoutOptionCard(
                        icon = Icons.Default.ViewAgenda,
                        title = "Top & Bottom",
                        subtitle = "2 × 1 · Stacked",
                        selected = !sideBySide,
                        accent = gloss.accent,
                        darkTheme = darkTheme,
                        onClick = { sideBySide = false },
                        modifier = Modifier.weight(1f)
                    )
                }

                // 2. Manual Card Size Control (65%..135% + Quick Presets)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (darkTheme) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Card Size",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = if (scaleInt == 100) "100% · Real ID Size" else "$scaleInt%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = gloss.accent
                        )
                    }
                    Slider(
                        value = scaleSlider,
                        onValueChange = { scaleSlider = it },
                        valueRange = 65f..135f,
                        colors = SliderDefaults.colors(
                            thumbColor = gloss.accent,
                            activeTrackColor = gloss.accent
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(85 to "Compact", 100 to "Real ID", 115 to "Large", 130 to "Full Fit").forEach { (pct, label) ->
                            val picked = kotlin.math.abs(scaleInt - pct) <= 2
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (picked) gloss.accent.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = if (darkTheme) 0.06f else 0.35f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (picked) gloss.accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(50)
                                    )
                                    .clickable { scaleSlider = pct.toFloat() }
                                    .padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                    color = if (picked) gloss.accent else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 3. Quick Utilities: Swap Left/Right + Print Cut Guides Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(gloss.accent.copy(alpha = 0.14f))
                            .border(1.dp, gloss.accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .clickable { swapOrder = !swapOrder }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "Swap cards", tint = gloss.accent, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (sideBySide) "Swap L/R" else "Swap Top/Btm",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = gloss.accent
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Cut Guides",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = showCutGuides,
                            onCheckedChange = { showCutGuides = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = gloss.accentDeep)
                        )
                    }
                }

                // Confirm Button
                Button(
                    onClick = {
                        onConfirmMerge(
                            IdCardMergeConfig(
                                sideBySide = sideBySide,
                                scalePercent = scaleInt,
                                swapOrder = swapOrder,
                                showCutGuides = showCutGuides
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 11.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Text(
                        text = if (sideBySide) " Merge Side-by-Side" else " Merge Top & Bottom",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun IdLayoutOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) accent.copy(alpha = if (darkTheme) 0.18f else 0.14f)
                else if (darkTheme) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f)
            )
            .border(
                width = if (selected) 1.3.dp else 1.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
