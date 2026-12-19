package com.lumenscan.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.ScanPage
import com.lumenscan.app.ui.theme.LocalGlossPalette
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.utils.RealtimeFilterMatrices
import com.lumenscan.app.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Standalone Document Preview & Realtime Filter Editor screen.
 * Provides instant 60fps GPU ColorMatrix intensity sliders for Magic Color, B&W Crisp,
 * and Grayscale, plus multi-page switching and quick actions.
 */
@Composable
fun DocumentPreviewScreen(
    pages: List<ScanPage>,
    activeIndex: Int,
    documentTitle: String,
    darkTheme: Boolean = true,
    isProcessing: Boolean = false,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onSelectPage: (Int) -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onRotatePage: (Int) -> Unit = {},
    onEditCrop: (Int) -> Unit = {},
    onApplyFilter: (
        mode: FilterMode,
        brightness: Float,
        contrast: Float,
        sharpness: Float,
        flatbedDewarp: Boolean,
        fineStraightenDeg: Float
    ) -> Unit = { _, _, _, _, _, _ -> },
    onBack: () -> Unit = {},
    onDone: () -> Unit = {}
) {
    val activePage = pages.getOrNull(activeIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
        ?: return
    val glossPalette = LocalGlossPalette.current
    val haptics = LocalHapticFeedback.current

    var selectedFilter by remember(activePage.id, activePage.filter) {
        mutableStateOf(activePage.filter)
    }
    var intensityByFilter by remember(activePage.id) {
        mutableStateOf(
            mapOf(
                FilterMode.MAGIC to RealtimeFilterMatrices.initialIntensityFor(
                    FilterMode.MAGIC,
                    if (activePage.filter == FilterMode.MAGIC) activePage.contrast else 4f
                ),
                FilterMode.BW to RealtimeFilterMatrices.initialIntensityFor(
                    FilterMode.BW,
                    if (activePage.filter == FilterMode.BW) activePage.contrast else 4f
                ),
                FilterMode.GRAYSCALE to RealtimeFilterMatrices.initialIntensityFor(
                    FilterMode.GRAYSCALE,
                    if (activePage.filter == FilterMode.GRAYSCALE) activePage.contrast else 4f
                )
            )
        )
    }
    var liveSliderValue by remember(activePage.id, selectedFilter) {
        mutableFloatStateOf(intensityByFilter[selectedFilter] ?: 0.5f)
    }
    var isDraggingSlider by remember { mutableStateOf(false) }

    val supportsIntensity = RealtimeFilterMatrices.supportsIntensity(selectedFilter)

    // Decodes active page preview off the main thread so slider drags stay fluid.
    val previewBitmap by produceState<Bitmap?>(initialValue = null, activePage.processedPath) {
        value = withContext(Dispatchers.IO) {
            ScanStorage.decodeSampledBitmap(activePage.processedPath, 2000)
        }
    }

    // Applies instant GPU ColorMatrix filtering when previewing Magic Color, B&W Crisp, or Grayscale intensity.
    val activeColorFilter = remember(selectedFilter, liveSliderValue, isDraggingSlider, activePage.filter) {
        if (!supportsIntensity) {
            null
        } else if (isDraggingSlider || selectedFilter != activePage.filter) {
            RealtimeFilterMatrices.buildColorFilter(selectedFilter, liveSliderValue)
        } else {
            null
        }
    }

    fun commitFilterIntensity(mode: FilterMode, intensity: Float) {
        val params = RealtimeFilterMatrices.toNativeParams(
            mode = mode,
            intensity = intensity,
            fallbackBrightness = activePage.brightness,
            fallbackContrast = activePage.contrast
        )
        onApplyFilter(
            mode,
            params.brightness,
            params.contrast,
            params.sharpness,
            activePage.flatbedDewarp,
            activePage.fineStraightenDeg
        )
    }

    val bgBrush = remember(darkTheme, glossPalette) {
        if (darkTheme) {
            Brush.verticalGradient(listOf(Color(0xFF070B14), Color(0xFF0D1322), Color(0xFF080C17)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFF3F6FB), Color(0xFFE9EFF8), Color(0xFFF6F8FC)))
        }
    }
    val dockSurface = if (darkTheme) Color(0xEE111827) else Color(0xF5FFFFFF)
    val cardBorder = if (darkTheme) Color(0x28FFFFFF) else Color(0x220F172A)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("document_preview_screen")
    ) {
        // Top app bar with back, title, undo/redo, and save action.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preview_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(modifier = Modifier.padding(end = 8.dp)) {
                    Text(
                        text = documentTitle.ifBlank { "Document Preview" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Page ${activeIndex + 1} of ${pages.size} · ${selectedFilter.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preview_undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preview_redo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .padding(start = 4.dp, end = 4.dp)
                        .testTag("preview_done_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Done", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }

        // Main document preview stage.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val imageScale by animateFloatAsState(
                targetValue = if (isDraggingSlider) 1.015f else 1f,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "previewScale"
            )
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (darkTheme) Color(0xFF141B2D) else Color.White,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = imageScale
                        scaleY = imageScale
                    }
                    .shadow(16.dp, RoundedCornerShape(18.dp))
                    .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val bmp = previewBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Scanned page ${activeIndex + 1} preview",
                            contentScale = ContentScale.Fit,
                            colorFilter = activeColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                        )
                    } else {
                        CircularProgressIndicator(color = glossPalette.accent, strokeWidth = 2.5.dp)
                    }

                    // Live badge showing intensity percentage while dragging a filter slider.
                    AnimatedContent(
                        targetState = if (isDraggingSlider && supportsIntensity) {
                            "${selectedFilter.label} · ${(liveSliderValue * 100f).roundToInt()}%"
                        } else {
                            ""
                        },
                        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(100)) },
                        label = "previewBadge",
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    ) { badgeText ->
                        if (badgeText.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier.border(
                                    1.dp,
                                    LumenEmerald.copy(alpha = 0.7f),
                                    RoundedCornerShape(50)
                                )
                            ) {
                                Text(
                                    text = badgeText,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    if (isProcessing) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(shape = RoundedCornerShape(16.dp), color = dockSurface) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = glossPalette.accent)
                                    Text("Applying filter…", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom editor dock with page switcher, quick actions, filter chips & realtime intensity slider.
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = dockSurface,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, cardBorder, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Multi-page thumbnail switcher (only shown when document has multiple pages).
                if (pages.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                            val isSelected = idx == activeIndex
                            val thumb by produceState<Bitmap?>(initialValue = null, page.processedPath) {
                                value = withContext(Dispatchers.IO) {
                                    ScanStorage.decodeSampledBitmap(page.processedPath, 240)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(width = 48.dp, height = 60.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) glossPalette.accent else cardBorder,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectPage(idx) }
                                    .testTag("preview_page_thumb_$idx")
                            ) {
                                val tBmp = thumb
                                if (tBmp != null && !tBmp.isRecycled) {
                                    Image(
                                        bitmap = tBmp.asImageBitmap(),
                                        contentDescription = "Select page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                                }
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(3.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick actions strip: Crop and Rotate.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewActionPill(
                        icon = Icons.Default.Crop,
                        label = "Crop",
                        testTag = "preview_crop_button",
                        onClick = { onEditCrop(activeIndex) }
                    )
                    PreviewActionPill(
                        icon = Icons.AutoMirrored.Filled.RotateRight,
                        label = "Rotate",
                        testTag = "preview_rotate_button",
                        onClick = { onRotatePage(activeIndex) }
                    )
                }

                // Filter mode selector row (Magic Color, B&W Crisp, Grayscale, Printer Pro, Ink Saver, Original).
                val orderedFilters = remember {
                    listOf(
                        FilterMode.MAGIC,
                        FilterMode.BW,
                        FilterMode.GRAYSCALE,
                        FilterMode.PRINTER,
                        FilterMode.ECO,
                        FilterMode.ORIGINAL
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(orderedFilters, key = { it.name }) { mode ->
                        val selected = selectedFilter == mode
                        val chipBg by animateColorAsState(
                            targetValue = if (selected) glossPalette.accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            animationSpec = tween(160),
                            label = "filterChipBg"
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = if (selected) glossPalette.accent else cardBorder,
                            animationSpec = tween(160),
                            label = "filterChipBorder"
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = chipBg,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .border(if (selected) 1.5.dp else 1.dp, chipBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedFilter = mode
                                    val savedIntensity = intensityByFilter[mode] ?: 0.5f
                                    liveSliderValue = savedIntensity
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (RealtimeFilterMatrices.supportsIntensity(mode)) {
                                        commitFilterIntensity(mode, savedIntensity)
                                    } else {
                                        onApplyFilter(
                                            mode,
                                            activePage.brightness,
                                            activePage.contrast,
                                            activePage.sharpness,
                                            activePage.flatbedDewarp,
                                            activePage.fineStraightenDeg
                                        )
                                    }
                                }
                                .testTag("preview_filter_chip_${mode.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (RealtimeFilterMatrices.supportsIntensity(mode)) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (selected) LumenSky else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = mode.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Realtime GPU intensity slider shown for Magic Color, B&W Crisp, and Grayscale.
                AnimatedVisibility(
                    visible = supportsIntensity,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 },
                    exit = fadeOut(tween(120))
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = RealtimeFilterMatrices.sliderLabelFor(selectedFilter),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = glossPalette.accent.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "${(liveSliderValue * 100f).roundToInt()}%",
                                            color = glossPalette.accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            liveSliderValue = 0.5f
                                            intensityByFilter = intensityByFilter + (selectedFilter to 0.5f)
                                            commitFilterIntensity(selectedFilter, 0.5f)
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("preview_intensity_reset_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Reset intensity", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text("Reset", fontSize = 11.5.sp)
                                    }
                                }
                            }

                            Slider(
                                value = liveSliderValue,
                                onValueChange = { next ->
                                    isDraggingSlider = true
                                    liveSliderValue = next
                                    intensityByFilter = intensityByFilter + (selectedFilter to next)
                                },
                                onValueChangeFinished = {
                                    isDraggingSlider = false
                                    commitFilterIntensity(selectedFilter, liveSliderValue)
                                },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = glossPalette.accent,
                                    activeTrackColor = glossPalette.accent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("preview_filter_intensity_slider")
                            )

                            // One-tap intensity preset ticks: Soft / Balanced / Strong.
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("Soft" to 0.30f, "Balanced" to 0.50f, "Strong" to 0.85f).forEach { (presetLabel, presetVal) ->
                                    val isNear = kotlin.math.abs(liveSliderValue - presetVal) < 0.04f
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (isNear) glossPalette.accent.copy(alpha = 0.22f) else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(50))
                                            .border(
                                                1.dp,
                                                if (isNear) glossPalette.accent else cardBorder,
                                                RoundedCornerShape(50)
                                            )
                                            .clickable {
                                                liveSliderValue = presetVal
                                                intensityByFilter = intensityByFilter + (selectedFilter to presetVal)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitFilterIntensity(selectedFilter, presetVal)
                                            }
                                            .testTag("preview_preset_${presetLabel.lowercase()}")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 7.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$presetLabel ${(presetVal * 100f).roundToInt()}%",
                                                fontSize = 11.sp,
                                                fontWeight = if (isNear) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isNear) glossPalette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}
