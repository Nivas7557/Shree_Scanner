package shree.lumenscan.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import shree.lumenscan.model.ScanPage
import shree.lumenscan.ui.theme.EmbeddedGrooveDivider
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.LumenSky
import shree.lumenscan.ui.theme.LumenSkyDeep
import shree.lumenscan.ui.theme.floatingGlassDock
import shree.lumenscan.ui.theme.raisedAccentButton
import shree.lumenscan.utils.CameraResolutionCatalog
import shree.lumenscan.utils.ScanStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scanner Hub screen shown when opening the Scanner tab.
 * Open, airy editorial canvas with floating paper draft preview and ergonomic bottom stadium CTAs.
 */
@Composable
fun ScannerHubScreen(
    inProgressPages: List<ScanPage>,
    inProgressTitle: String,
    inProgressStageLabel: String,
    selectedResolutionId: String,
    darkTheme: Boolean = false,
    onResumeInProgress: () -> Unit,
    onDiscardInProgress: () -> Unit,
    onStartFreshScan: (saveCurrentDraftToLibrary: Boolean) -> Unit,
    onImportFiles: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val palette = shree.lumenscan.ui.theme.LocalGlossPalette.current
    val gradientEnabled = shree.lumenscan.ui.theme.LocalGradientThemesEnabled.current
    val accent = LumenSky
    val accentDeep = LumenSkyDeep

    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showNewScanConfirm by remember { mutableStateOf(false) }

    val activeResOption = remember(selectedResolutionId) {
        val tiers = CameraResolutionCatalog.queryBackCameraOptions(context)
        CameraResolutionCatalog.resolveSelectedOption(tiers, selectedResolutionId)
    }

    val firstPagePath = inProgressPages.firstOrNull()?.let { p ->
        p.processedPath.ifBlank { p.sourcePath }
    }
    val thumbBmp by produceState<Bitmap?>(initialValue = null, firstPagePath) {
        value = if (firstPagePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                ScanStorage.decodeSampledBitmap(firstPagePath, 420)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Section 1: Open Editorial Workspace / In Progress Draft ────────
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = if (darkTheme) 0.20f else 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = if (inProgressPages.isNotEmpty()) "Active Workspace" else "Capture Studio",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (inProgressPages.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent.copy(alpha = if (darkTheme) 0.20f else 0.13f))
                            .border(0.65.dp, accent.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 11.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = inProgressStageLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent
                        )
                    }
                }
            }

            if (inProgressPages.isNotEmpty()) {
                val draftShape = RoundedCornerShape(22.dp)
                val draftBrush = Brush.verticalGradient(
                    colors = if (gradientEnabled) {
                        listOf(
                            palette.panelTop.copy(alpha = if (darkTheme) 0.84f else 0.88f),
                            palette.panelBottom.copy(alpha = if (darkTheme) 0.74f else 0.76f)
                        )
                    } else {
                        listOf(palette.surfaceBase.copy(alpha = 0.94f), palette.surfaceBase.copy(alpha = 0.94f))
                    }
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(draftShape)
                        .background(draftBrush)
                        .border(0.75.dp, palette.rimTop.copy(alpha = if (darkTheme) 0.36f else 0.78f), draftShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResumeInProgress()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Floating paper cover with natural diffused elevation
                        val coverShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .size(width = 72.dp, height = 94.dp)
                                .shadow(
                                    elevation = if (darkTheme) 8.dp else 12.dp,
                                    shape = coverShape,
                                    ambientColor = accent.copy(alpha = 0.22f),
                                    clip = false
                                )
                                .clip(coverShape)
                                .background(if (darkTheme) palette.surfaceVariant else Color.White)
                                .border(
                                    width = 0.7.dp,
                                    color = palette.rimTop.copy(alpha = if (darkTheme) 0.38f else 0.88f),
                                    shape = coverShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = thumbBmp
                            if (bmp != null) {
                                val thumbImg = remember(bmp) { bmp.asImageBitmap() }
                                Image(
                                    bitmap = thumbImg,
                                    contentDescription = inProgressTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = accent.copy(alpha = 0.7f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = inProgressTitle.ifBlank { "Scanned Document" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${inProgressPages.size} ${if (inProgressPages.size == 1) "page" else "pages"} waiting in draft",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .raisedAccentButton(
                                            accentDeep = accentDeep,
                                            accentBright = accent,
                                            cornerRadius = 24.dp
                                        )
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Resume Edit",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        IconButton(onClick = { showDiscardConfirm = true }) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(LumenRose.copy(alpha = if (darkTheme) 0.18f else 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Discard in-progress scan",
                                    tint = LumenRose,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // Open breathing canvas empty state (compact spacing)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 6.dp, start = 12.dp, end = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        accent.copy(alpha = if (darkTheme) 0.28f else 0.20f),
                                        accent.copy(alpha = 0.04f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DocumentScanner,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = "Ready when you are",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Capture crisp multi-page documents, IDs, or books, or bring in photos and PDFs from your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        EmbeddedGrooveDivider(darkTheme = darkTheme)

        // ── Section 2: Ergonomic Bottom Thumb-Zone Stadium Capsules ────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Start Capture",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.navPillFill)
                        .border(0.65.dp, palette.navPillBorder.copy(alpha = 0.42f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${activeResOption.mpShortLabel} · ${activeResOption.tierLabel}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (darkTheme) palette.accent else palette.accentDeep
                    )
                }
            }

            // Primary luminous stadium capsule CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .raisedAccentButton(
                        accentDeep = accentDeep,
                        accentBright = accent,
                        cornerRadius = 29.dp
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (inProgressPages.isNotEmpty()) {
                            showNewScanConfirm = true
                        } else {
                            onStartFreshScan(false)
                        }
                    }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "Scan Document",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp
                        ),
                        color = Color.White
                    )
                    Text(
                        text = "Single, Batch, ID Card & Book",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(20.dp)
                )
            }

            // Secondary frosted glass stadium capsule CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .floatingGlassDock(
                        darkTheme = darkTheme,
                        cornerRadius = 27.dp,
                        accentRim = accent,
                        elevation = 6.dp
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onImportFiles()
                    }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (darkTheme) 0.20f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Import Photos, PDFs & Folders",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Confirm Discard In-Progress Scan
    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard In-Progress Scan?") },
            text = {
                Text(
                    "\"${inProgressTitle.ifBlank { "Scanned Document" }}\" (${inProgressPages.size} page(s)) will be cleared from the active workspace."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDiscardInProgress()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LumenRose)
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Confirm starting a new scan while a draft is active
    if (showNewScanConfirm) {
        AlertDialog(
            onDismissRequest = { showNewScanConfirm = false },
            title = { Text("Start a New Scan?") },
            text = {
                Text(
                    "You have \"${inProgressTitle.ifBlank { "Scanned Document" }}\" (${inProgressPages.size} page(s)) in progress. Save it to Library first or discard it?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewScanConfirm = false
                        onStartFreshScan(true)
                    }
                ) {
                    Text("Save & New Scan")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            showNewScanConfirm = false
                            onStartFreshScan(false)
                        }
                    ) {
                        Text("Discard", color = LumenRose)
                    }
                    TextButton(onClick = { showNewScanConfirm = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}
