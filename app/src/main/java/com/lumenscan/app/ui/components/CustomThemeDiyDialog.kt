package com.lumenscan.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.model.CustomThemePreset
import com.lumenscan.app.ui.theme.GlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenRose
import com.lumenscan.app.ui.theme.ThemePaletteEngine
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class WheelHarmony(val label: String, val offsets: Pair<Float, Float>?) {
    ANALOG("Analog", 34f to 326f),
    TRIAD("Triad", 120f to 240f),
    SPLIT("Split", 150f to 210f),
    FREE("Free", null)
}

/**
 * Compact circular DIY Theme Kit popup.
 * Uses pure round color-wheel drag orbs + an outer circular tone arc ring (zero horizontal sliders)
 * so users craft multi-gradient zero-eye-strain themes intuitively with one thumb.
 */
@Composable
fun CustomThemeDiyDialog(
    slotIndex: Int,
    existingPreset: CustomThemePreset?,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onSave: (CustomThemePreset) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current

    val initialPrimary = remember(existingPreset, slotIndex) {
        if (existingPreset != null) Color(existingPreset.primaryArgb.toInt())
        else when (slotIndex) {
            0 -> Color(0xFF0E7490)
            1 -> Color(0xFFBE185D)
            2 -> Color(0xFF7C3AED)
            else -> Color(0xFF0F766E)
        }
    }
    val initialSecondary = remember(existingPreset, slotIndex) {
        if (existingPreset != null) Color(existingPreset.secondaryArgb.toInt())
        else when (slotIndex) {
            0 -> Color(0xFF2563EB)
            1 -> Color(0xFFEA580C)
            2 -> Color(0xFFEC4899)
            else -> Color(0xFFD97706)
        }
    }
    val initialTertiary = remember(existingPreset, slotIndex) {
        if (existingPreset != null) Color(existingPreset.tertiaryArgb.toInt())
        else when (slotIndex) {
            0 -> Color(0xFF10B981)
            1 -> Color(0xFFF59E0B)
            2 -> Color(0xFF0EA5E9)
            else -> Color(0xFFE11D48)
        }
    }

    val pInit = remember(initialPrimary) { ThemePaletteEngine.colorToHsv(initialPrimary) }
    val sInit = remember(initialSecondary) { ThemePaletteEngine.colorToHsv(initialSecondary) }
    val tInit = remember(initialTertiary) { ThemePaletteEngine.colorToHsv(initialTertiary) }

    var pHue by remember { mutableFloatStateOf(pInit[0]) }
    var pSat by remember { mutableFloatStateOf(pInit[1].coerceIn(0.32f, 0.92f)) }
    var sHue by remember { mutableFloatStateOf(sInit[0]) }
    var sSat by remember { mutableFloatStateOf(sInit[1].coerceIn(0.30f, 0.90f)) }
    var tHue by remember { mutableFloatStateOf(tInit[0]) }
    var tSat by remember { mutableFloatStateOf(tInit[1].coerceIn(0.28f, 0.88f)) }
    var softness by remember { mutableFloatStateOf(existingPreset?.softness ?: 0.56f) }
    var harmony by remember { mutableStateOf(if (existingPreset != null) WheelHarmony.FREE else WheelHarmony.ANALOG) }
    var userEditedName by remember { mutableStateOf(existingPreset != null) }
    var themeName by remember {
        mutableStateOf(existingPreset?.name ?: ThemePaletteEngine.suggestThemeName(pInit[0]))
    }

    fun applyHarmonyFromPrimary(mode: WheelHarmony, newHue: Float, newSat: Float) {
        val offsets = mode.offsets ?: return
        sHue = (newHue + offsets.first) % 360f
        sSat = (newSat * 0.92f).coerceIn(0.30f, 0.88f)
        tHue = (newHue + offsets.second) % 360f
        tSat = (newSat * 0.86f).coerceIn(0.28f, 0.84f)
    }

    val primaryColor = remember(pHue, pSat) { ThemePaletteEngine.hsvToColor(pHue, pSat, 0.86f) }
    val secondaryColor = remember(sHue, sSat) { ThemePaletteEngine.hsvToColor(sHue, sSat, 0.84f) }
    val tertiaryColor = remember(tHue, tSat) { ThemePaletteEngine.hsvToColor(tHue, tSat, 0.86f) }

    val draftPreset = remember(slotIndex, themeName, primaryColor, secondaryColor, tertiaryColor, softness) {
        CustomThemePreset(
            slotIndex = slotIndex,
            name = themeName.trim().ifEmpty { ThemePaletteEngine.suggestThemeName(pHue) }.take(14),
            primaryArgb = primaryColor.toArgb().toLong(),
            secondaryArgb = secondaryColor.toArgb().toLong(),
            tertiaryArgb = tertiaryColor.toArgb().toLong(),
            softness = softness
        )
    }

    val previewLight = remember(draftPreset) {
        ThemePaletteEngine.resolveCustomGlossPalette(draftPreset, darkTheme = false, gradientThemes = true)
    }
    val previewDark = remember(draftPreset) {
        ThemePaletteEngine.resolveCustomGlossPalette(draftPreset, darkTheme = true, gradientThemes = true)
    }
    val activePreview = if (darkTheme) previewDark else previewLight
    val contrastValue = remember(activePreview) {
        ThemePaletteEngine.contrastRatio(activePreview.onBgInk, activePreview.bgBase)
    }
    val contrastLabel = if (contrastValue >= 7f) "AAA Crisp" else if (contrastValue >= 4.5f) "AA Clear" else "Soft"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            activePreview.surfaceBase.copy(alpha = 0.98f),
                            activePreview.bgMid1.copy(alpha = 0.98f)
                        )
                    )
                )
                .border(
                    width = 0.8.dp,
                    color = activePreview.accent.copy(alpha = 0.34f),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(16.dp)
                .testTag("diy_theme_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DIY Theme #${slotIndex + 1}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = activePreview.onBgInk
                        )
                        Text(
                            text = "Drag orbs inside wheel · Outer ring tunes softness",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = activePreview.onVariantInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close DIY Kit",
                            tint = activePreview.onVariantInk
                        )
                    }
                }

                // Dual Live Preview (Light + Dark Multi-Gradient Strip)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMiniPreviewCard(
                        title = "Light",
                        palette = previewLight,
                        isActiveMode = !darkTheme,
                        modifier = Modifier.weight(1f)
                    )
                    ThemeMiniPreviewCard(
                        title = "Dark",
                        palette = previewDark,
                        isActiveMode = darkTheme,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Harmony mode pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WheelHarmony.entries.forEach { mode ->
                        val selected = harmony == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(
                                    if (selected) activePreview.navPillFill
                                    else activePreview.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    harmony = mode
                                    applyHarmonyFromPrimary(mode, pHue, pSat)
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp
                                ),
                                color = if (selected) {
                                    if (darkTheme) activePreview.accent else activePreview.accentDeep
                                } else {
                                    activePreview.onVariantInk
                                },
                                maxLines = 1
                            )
                        }
                    }
                }

                // Circular Color Wheel + Outer Softness Arc Ring (Zero Sliders!)
                CircularHarmonyColorWheel(
                    pHue = pHue,
                    pSat = pSat,
                    sHue = sHue,
                    sSat = sSat,
                    tHue = tHue,
                    tSat = tSat,
                    softness = softness,
                    darkTheme = darkTheme,
                    onPrimaryChange = { h, s ->
                        pHue = h
                        pSat = s
                        if (harmony != WheelHarmony.FREE) {
                            applyHarmonyFromPrimary(harmony, h, s)
                        }
                        if (!userEditedName) {
                            themeName = ThemePaletteEngine.suggestThemeName(h)
                        }
                    },
                    onSecondaryChange = { h, s ->
                        harmony = WheelHarmony.FREE
                        sHue = h
                        sSat = s
                    },
                    onTertiaryChange = { h, s ->
                        harmony = WheelHarmony.FREE
                        tHue = h
                        tSat = s
                    },
                    onSoftnessChange = { softness = it },
                    modifier = Modifier
                        .size(238.dp)
                        .aspectRatio(1f)
                        .testTag("diy_color_wheel")
                )

                // Compact live swatch legend + contrast badge + name input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SwatchDot("1", primaryColor)
                        SwatchDot("2", secondaryColor)
                        SwatchDot("3", tertiaryColor)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(activePreview.surfaceVariant.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (themeName.isEmpty()) {
                            Text(
                                text = "Theme name…",
                                style = MaterialTheme.typography.bodySmall,
                                color = activePreview.onVariantInk.copy(alpha = 0.65f)
                            )
                        }
                        BasicTextField(
                            value = themeName,
                            onValueChange = {
                                userEditedName = true
                                themeName = it.take(14)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                color = activePreview.onBgInk,
                                fontWeight = FontWeight.SemiBold
                            ),
                            cursorBrush = SolidColor(activePreview.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diy_theme_name_input")
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LumenEmerald.copy(alpha = if (darkTheme) 0.22f else 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = contrastLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (darkTheme) Color(0xFF6EE7B7) else Color(0xFF047857)
                        )
                    }
                }

                // Bottom action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (existingPreset != null && onDelete != null) {
                        TextButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("diy_theme_delete")
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Clear slot",
                                tint = LumenRose,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("Clear", color = LumenRose)
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel", color = activePreview.onVariantInk)
                        }
                    }

                    Button(
                        onClick = { onSave(draftPreset) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = activePreview.accentDeep,
                            contentColor = ThemePaletteEngine.bestOnColor(activePreview.accentDeep)
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("diy_theme_apply")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Apply Theme", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SwatchDot(tag: String, color: Color) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, Color.White.copy(alpha = 0.72f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
            color = ThemePaletteEngine.bestOnColor(color)
        )
    }
}

@Composable
private fun ThemeMiniPreviewCard(
    title: String,
    palette: GlossPalette,
    isActiveMode: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(palette.bgBase, palette.bgMid1, palette.bgMid2, palette.bgEnd)
                )
            )
            .border(
                width = if (isActiveMode) 1.2.dp else 0.5.dp,
                color = if (isActiveMode) palette.accent else palette.rimBottom.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Aa Clear",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.onBgInk
            )
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(palette.accent, palette.secondaryGlow, palette.tertiaryGlow)
                        )
                    )
            )
        }
        Text(
            text = "$title · Zero strain",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = palette.onVariantInk,
            maxLines = 1
        )
    }
}

@Composable
private fun CircularHarmonyColorWheel(
    pHue: Float,
    pSat: Float,
    sHue: Float,
    sSat: Float,
    tHue: Float,
    tSat: Float,
    softness: Float,
    darkTheme: Boolean,
    onPrimaryChange: (Float, Float) -> Unit,
    onSecondaryChange: (Float, Float) -> Unit,
    onTertiaryChange: (Float, Float) -> Unit,
    onSoftnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // 0 = none, 1 = primary orb, 2 = secondary orb, 3 = tertiary orb, 4 = outer softness arc
    var activeTarget by remember { mutableIntStateOf(0) }

    val hueSweep = remember {
        listOf(
            Color(0xFFFF4D4D),
            Color(0xFFFFB84D),
            Color(0xFFF6EA4D),
            Color(0xFF4DE87A),
            Color(0xFF39D7E8),
            Color(0xFF4E89FF),
            Color(0xFF9C66FF),
            Color(0xFFFF55C6),
            Color(0xFFFF4D4D)
        )
    }

    fun pointToHsv(pos: Offset, center: Offset, wheelRadius: Float): Pair<Float, Float> {
        val dx = pos.x - center.x
        val dy = pos.y - center.y
        val dist = hypot(dx, dy)
        val angleDeg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()) + 360f) % 360f
        val sat = (dist / wheelRadius).coerceIn(0.20f, 0.94f)
        return angleDeg to sat
    }

    fun hsvToOffset(hue: Float, sat: Float, center: Offset, wheelRadius: Float): Offset {
        val rad = hue * PI / 180.0
        val r = sat.coerceIn(0.20f, 0.94f) * wheelRadius
        return Offset(
            x = center.x + (cos(rad) * r).toFloat(),
            y = center.y + (sin(rad) * r).toFloat()
        )
    }

    // Outer tone arc spans 200°..340° along the top perimeter (left = Soft Pastel, right = Vivid)
    fun angleToSoftness(pos: Offset, center: Offset): Float {
        val dx = pos.x - center.x
        val dy = pos.y - center.y
        val deg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()) + 360f) % 360f
        val clamped = when {
            deg in 185f..355f -> deg.coerceIn(200f, 340f)
            deg < 90f -> 340f
            else -> 200f
        }
        val t = (clamped - 200f) / 140f // 0..1 left-to-right (softness goes 0.88 -> 0.18)
        return (0.88f - t * 0.70f).coerceIn(0.18f, 0.88f)
    }

    Box(
        modifier = modifier
            .pointerInput(pHue, pSat, sHue, sSat, tHue, tSat, softness) {
                detectTapGestures { offset ->
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = minOf(size.width, size.height) * 0.46f
                    val wheelRadius = outerRadius * 0.78f
                    val dist = hypot(offset.x - center.x, offset.y - center.y)
                    if (dist > wheelRadius + 10f) {
                        onSoftnessChange(angleToSoftness(offset, center))
                    } else {
                        val (h, s) = pointToHsv(offset, center, wheelRadius)
                        onPrimaryChange(h, s)
                    }
                }
            }
            .pointerInput(pHue, pSat, sHue, sSat, tHue, tSat, softness) {
                detectDragGestures(
                    onDragStart = { start ->
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerRadius = minOf(size.width, size.height) * 0.46f
                        val wheelRadius = outerRadius * 0.78f
                        val distCenter = hypot(start.x - center.x, start.y - center.y)
                        val pOff = hsvToOffset(pHue, pSat, center, wheelRadius)
                        val sOff = hsvToOffset(sHue, sSat, center, wheelRadius)
                        val tOff = hsvToOffset(tHue, tSat, center, wheelRadius)

                        val dP = hypot(start.x - pOff.x, start.y - pOff.y)
                        val dS = hypot(start.x - sOff.x, start.y - sOff.y)
                        val dT = hypot(start.x - tOff.x, start.y - tOff.y)

                        activeTarget = when {
                            distCenter > wheelRadius + 12f -> 4
                            dS < 34f && dS <= dP && dS <= dT -> 2
                            dT < 34f && dT <= dP && dT < dS -> 3
                            else -> 1
                        }
                        when (activeTarget) {
                            1 -> pointToHsv(start, center, wheelRadius).let { onPrimaryChange(it.first, it.second) }
                            2 -> pointToHsv(start, center, wheelRadius).let { onSecondaryChange(it.first, it.second) }
                            3 -> pointToHsv(start, center, wheelRadius).let { onTertiaryChange(it.first, it.second) }
                            4 -> onSoftnessChange(angleToSoftness(start, center))
                        }
                    },
                    onDragEnd = { activeTarget = 0 },
                    onDragCancel = { activeTarget = 0 },
                    onDrag = { change, _ ->
                        change.consume()
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerRadius = minOf(size.width, size.height) * 0.46f
                        val wheelRadius = outerRadius * 0.78f
                        val pos = change.position
                        when (activeTarget) {
                            1 -> pointToHsv(pos, center, wheelRadius).let { onPrimaryChange(it.first, it.second) }
                            2 -> pointToHsv(pos, center, wheelRadius).let { onSecondaryChange(it.first, it.second) }
                            3 -> pointToHsv(pos, center, wheelRadius).let { onTertiaryChange(it.first, it.second) }
                            4 -> onSoftnessChange(angleToSoftness(pos, center))
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = minOf(size.width, size.height) * 0.46f
            val wheelRadius = outerRadius * 0.78f

            // Outer circular softness/tone arc track (top 200°..340°)
            val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val arcSize = Size(outerRadius * 2f, outerRadius * 2f)
            val primaryColor = ThemePaletteEngine.hsvToColor(pHue, pSat, 0.86f)
            val trackBg = if (darkTheme) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)

            drawArc(
                color = trackBg,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.30f),
                        primaryColor
                    ),
                    startX = center.x - outerRadius,
                    endX = center.x + outerRadius
                ),
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            )
            val tNorm = ((0.88f - softness) / 0.70f).coerceIn(0f, 1f)
            val knobDeg = 200f + tNorm * 140f
            val knobRad = knobDeg * PI / 180.0
            val knobPos = Offset(
                x = center.x + (cos(knobRad) * outerRadius).toFloat(),
                y = center.y + (sin(knobRad) * outerRadius).toFloat()
            )
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = knobPos
            )
            drawCircle(
                color = primaryColor,
                radius = 8.dp.toPx(),
                center = knobPos,
                style = Stroke(width = 2.dp.toPx())
            )

            // Main circular HSV Wheel Disc
            drawCircle(
                brush = Brush.sweepGradient(colors = hueSweep, center = center),
                radius = wheelRadius,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (darkTheme) Color(0xFF282834) else Color(0xFFFDFDFE),
                        Color.Transparent
                    ),
                    center = center,
                    radius = wheelRadius * 0.96f
                ),
                radius = wheelRadius,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = if (darkTheme) 0.25f else 0.75f),
                radius = wheelRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            val pPos = hsvToOffset(pHue, pSat, center, wheelRadius)
            val sPos = hsvToOffset(sHue, sSat, center, wheelRadius)
            val tPos = hsvToOffset(tHue, tSat, center, wheelRadius)

            // Subtle harmony triangle connecting the 3 orbs
            val triPath = Path().apply {
                moveTo(pPos.x, pPos.y)
                lineTo(sPos.x, sPos.y)
                lineTo(tPos.x, tPos.y)
                close()
            }
            drawPath(
                path = triPath,
                color = Color.White.copy(alpha = 0.65f),
                style = Stroke(width = 1.4.dp.toPx())
            )

            val sCol = ThemePaletteEngine.hsvToColor(sHue, sSat, 0.84f)
            val tCol = ThemePaletteEngine.hsvToColor(tHue, tSat, 0.86f)

            // Secondary & Tertiary Orbs
            drawCircle(color = Color.White, radius = 11.dp.toPx(), center = sPos)
            drawCircle(color = sCol, radius = 8.5.dp.toPx(), center = sPos)

            drawCircle(color = Color.White, radius = 11.dp.toPx(), center = tPos)
            drawCircle(color = tCol, radius = 8.5.dp.toPx(), center = tPos)

            // Primary Hero Orb (larger with crisp double ring)
            drawCircle(color = Color.Black.copy(alpha = 0.20f), radius = 15.dp.toPx(), center = pPos + Offset(0f, 1.5f))
            drawCircle(color = Color.White, radius = 14.dp.toPx(), center = pPos)
            drawCircle(color = primaryColor, radius = 10.5.dp.toPx(), center = pPos)
        }

        // Subtle labels on bottom outer arc corners (Soft / Vivid)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Soft",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Rich",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
