package com.lumenscan.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.ui.theme.LocalGlossPalette
import kotlinx.coroutines.launch

enum class HintContext(val screenLabel: String) {
    LIBRARY("Library & Vault"),
    SCANNER_HUB("Scanner Hub"),
    CROP("Smart Crop Mesh"),
    FILTER_STUDIO("Filter Studio & Printer Pro"),
    EXPORT_HUB("Export & PDF Options"),
    CLOUD("Cloud Sync"),
    SETTINGS("Settings & Backup")
}

private data class GuideStep(
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val tips: List<String>
)

private val QUICK_START_STEPS = listOf(
    GuideStep(
        badge = "STEP 1 OF 5",
        title = "Scan, Import & Capture",
        subtitle = "Start from live camera, AI Quick Scan, gallery photos, or auto-linked folders.",
        icon = Icons.Default.DocumentScanner,
        accent = Color(0xFF38BDF8),
        tips = listOf(
            "Use Live Pro Camera for crisp multi-page scans or AI Quick Scan for instant auto-capture.",
            "Import single or batch images/PDFs directly from Gallery, Files, or Share menu.",
            "Link device folders to auto-detect new documents without hunting through storage."
        )
    ),
    GuideStep(
        badge = "STEP 2 OF 5",
        title = "Smart Crop & Torn Corners",
        subtitle = "Precision edge mesh with per-segment curve control and intelligent paper fill.",
        icon = Icons.Default.Crop,
        accent = Color(0xFFF59E0B),
        tips = listOf(
            "Tap any edge segment to switch Auto, Straight, or Curve, add a + Split point, or Snap to border.",
            "Toggle Edge Magnet ON for gentle paper-border lock, or OFF for 100% freehand placement.",
            "For a torn or cut corner, drag the handle slightly outside the photo border — Smart Paper Fill completes the missing corner seamlessly."
        )
    ),
    GuideStep(
        badge = "STEP 3 OF 5",
        title = "Printer Pro & Studio Tools",
        subtitle = "Clean flatbed-style prints with automatic text alignment and built-in document tools.",
        icon = Icons.Default.AutoFixHigh,
        accent = Color(0xFF10B981),
        tips = listOf(
            "Printer Pro removes shadows & paper tint while auto-straightening tilted text lines to 0.00°.",
            "Use Fine Straighten, OCR Text Copy, Word (.docx) conversion, E-Signature, and Whiteout/Redact Brush.",
            "Keep original color for certificates, stamps, and blue ink signatures using Magic Color or Original."
        )
    ),
    GuideStep(
        badge = "STEP 4 OF 5",
        title = "Organized & Locked Library",
        subtitle = "Keep important documents grouped, searchable, and protected with biometrics.",
        icon = Icons.Default.FolderOpen,
        accent = Color(0xFFA855F7),
        tips = listOf(
            "Create custom folders, star Important documents, and protect Important docs with Biometric Vault Lock.",
            "Deleted scans rest safely in the Expiry Bin (top-right on Library) before auto-cleanup.",
            "Long-press or select multiple docs for batch merge, PDF password protection, or target-size compression."
        )
    ),
    GuideStep(
        badge = "STEP 5 OF 5",
        title = "Cloud Sync & Offline Backups",
        subtitle = "Access Google Drive, MEGA Cloud, and portable ZIP backups from one place.",
        icon = Icons.Default.Cloud,
        accent = Color(0xFF06B6D4),
        tips = listOf(
            "Open the Cloud tab to connect Google Drive (via Choose Google Account on Phone) or MEGA Cloud.",
            "Upload PDFs directly to your cloud folders or import cloud files straight into LumenScan.",
            "Use Settings -> Backup ZIP / Restore ZIP anytime for fast offline phone-to-phone transfers."
        )
    )
)

private fun tipsForContext(context: HintContext): List<Pair<String, String>> = when (context) {
    HintContext.LIBRARY -> listOf(
        "Smart Folders & Star" to "Group scans into custom folders or star critical docs into Important.",
        "Biometric Vault & Expiry Bin" to "Lock Important docs with fingerprint/face unlock, and recover deleted docs from the top-right Expiry Bin.",
        "Share & Batch Actions" to "Long-press any document to rename, move, merge, lock PDF, or share directly."
    )
    HintContext.SCANNER_HUB -> listOf(
        "Live Camera vs AI Quick Scan" to "Use Live Camera for manual resolution & multi-page control, or AI Quick Scan for instant capture.",
        "Auto-Import Folders" to "Link WhatsApp/Downloads folders so new bills and documents show up ready to import.",
        "Share Into LumenScan" to "You can share any photo or PDF from Gallery/WhatsApp directly into LumenScan."
    )
    HintContext.CROP -> listOf(
        "Tap Any Edge Segment" to "Tap a border line between two dots to open Auto, Straight, Curve, + Split, and Snap controls.",
        "Tamed Edge Magnet" to "Keep Magnet ON for gentle border snapping, or turn it OFF for exact manual placement with zero pull.",
        "Torn / Cut Corner Fill" to "Drag a corner handle slightly outside the photo frame into the dark outer margin — empty corner gaps fill automatically with matched paper tone."
    )
    HintContext.FILTER_STUDIO -> listOf(
        "Printer Pro Alignment" to "Printer Pro auto-levels slanted text lines up to ±6° and cleans shadows into crisp print-ready white.",
        "Fine Straighten & Retouch" to "Use the Fine Straighten slider for manual micro-rotation, or tap Brush / Sign / OCR for instant edits.",
        "Compare Anytime" to "Switch between Original, Magic Color, Printer Pro, B&W Crisp, and OCR Clean without losing edits."
    )
    HintContext.EXPORT_HUB -> listOf(
        "Target File Size" to "Need a PDF under 200 KB or 1 MB for forms? Pick a Target PDF Size before exporting.",
        "Password Protection" to "Add a PDF password right before saving or sharing confidential documents.",
        "Direct Cloud Upload" to "Export as PDF, JPEG, or Word (.docx), or send straight to Google Drive / MEGA from Cloud tab."
    )
    HintContext.CLOUD -> listOf(
        "Google Drive Sign-In" to "Tap 'Choose Google Account on Phone' to pick your device account cleanly without manual setup.",
        "MEGA Cloud Vault" to "Sign in with your MEGA account — your password is never stored and session stays encrypted in Android Keystore.",
        "Two-Way Transfer" to "Upload scanned PDFs to any cloud folder or pull existing cloud files directly into your Library."
    )
    HintContext.SETTINGS -> listOf(
        "Eye-Comfort Light Mode & Themes" to "Switch between 4 Gloss styles in Dark or soft low-glare Light mode from the top-right sun/moon toggle.",
        "Offline Backup ZIP" to "Export all or selected folders into a compact .zip backup to move scans to a new phone effortlessly.",
        "Replay Quick Start Guide" to "Tap the Quick Start Guide card here or the glowing bulb anytime to revisit all tips."
    )
}

/**
 * Subtle, non-intrusive glowing lightbulb button placed cleanly in the top bar
 * so it is always reachable without ever obstructing or intercepting main screen actions.
 */
@Composable
fun GlowingHintBulbButton(
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "hintBulbPulse")
    val glowAlpha by infinite.animateFloat(
        initialValue = if (darkTheme) 0.16f else 0.14f,
        targetValue = if (darkTheme) 0.46f else 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bulbGlowAlpha"
    )
    val pulseScale by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bulbPulseScale"
    )

    val bulbCore = if (darkTheme) Color(0xFFFBBF24) else Color(0xFFD97706)
    val haloColor = if (darkTheme) Color(0xFFF59E0B) else Color(0xFFF59E0B)

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            haloColor.copy(alpha = glowAlpha),
                            haloColor.copy(alpha = glowAlpha * 0.35f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(haloColor.copy(alpha = if (darkTheme) 0.14f else 0.12f))
                .border(
                    width = 0.9.dp,
                    color = bulbCore.copy(alpha = 0.45f + glowAlpha * 0.45f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lightbulb,
                contentDescription = "Quick hints and guide",
                tint = bulbCore,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Context-aware hint sheet triggered by the Glowing Bulb button.
 * Shows tailored tips for the exact active screen + 1-tap button to launch the full 5-step Quick Start Guide.
 */
@Composable
fun ContextualHintSheet(
    context: HintContext,
    darkTheme: Boolean,
    onOpenFullGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val gloss = LocalGlossPalette.current
    val tips = tipsForContext(context)
    val amber = if (darkTheme) Color(0xFFFBBF24) else Color(0xFFD97706)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = gloss.panelTop,
            border = BorderStroke(1.dp, gloss.rimTop.copy(alpha = 0.7f)),
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.verticalGradient(listOf(gloss.panelTop, gloss.panelBottom)))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(amber.copy(alpha = 0.18f))
                                .border(1.dp, amber.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Quick Hints",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = context.screenLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = gloss.accent
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close hints",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    tips.forEach { (heading, body) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (darkTheme) Color.White.copy(alpha = 0.05f)
                                    else Color.White.copy(alpha = 0.55f)
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = gloss.rimBottom.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = heading,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onOpenFullGuide,
                        colors = ButtonDefaults.buttonColors(containerColor = gloss.accentDeep),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MenuBook,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "5-Step Quick Start Guide",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Done", maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Interactive 5-step Quick Start Guide shown automatically once on fresh install,
 * and replayable anytime from Settings or the Glowing Bulb hint menu.
 */
@Composable
fun QuickStartGuideDialog(
    darkTheme: Boolean,
    onFinish: () -> Unit
) {
    val gloss = LocalGlossPalette.current
    val pagerState = rememberPagerState(pageCount = { QUICK_START_STEPS.size })
    val scope = rememberCoroutineScope()
    val currentStep = QUICK_START_STEPS[pagerState.currentPage]
    val isLastPage = pagerState.currentPage == QUICK_START_STEPS.lastIndex

    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = gloss.panelTop,
            border = BorderStroke(1.dp, currentStep.accent.copy(alpha = 0.55f)),
            shadowElevation = 22.dp
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.verticalGradient(listOf(gloss.panelTop, gloss.panelBottom)))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with Welcome tag and Skip action
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "LumenScan Quick Start",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    TextButton(onClick = onFinish) {
                        Text(
                            text = if (isLastPage) "Close" else "Skip",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Swipeable 5-step Pager
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    val step = QUICK_START_STEPS[page]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                step.accent.copy(alpha = 0.28f),
                                                step.accent.copy(alpha = 0.10f)
                                            )
                                        )
                                    )
                                    .border(1.2.dp, step.accent.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = step.icon,
                                    contentDescription = null,
                                    tint = step.accent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = step.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = step.accent
                                )
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )
                                )
                            }
                        }

                        Text(
                            text = step.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 19.sp
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (darkTheme) Color.White.copy(alpha = 0.045f)
                                    else Color.White.copy(alpha = 0.58f)
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = gloss.rimBottom.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            step.tips.forEach { tip ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = step.accent,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(15.dp)
                                    )
                                    Text(
                                        text = tip,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = 17.5.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Animated Page Indicator Dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QUICK_START_STEPS.forEachIndexed { idx, step ->
                        val active = idx == pagerState.currentPage
                        val dotW by animateDpAsState(
                            targetValue = if (active) 22.dp else 7.dp,
                            animationSpec = tween(220),
                            label = "guideDotWidth"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) step.accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f),
                            animationSpec = tween(220),
                            label = "guideDotColor"
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .height(7.dp)
                                .width(dotW)
                                .clip(CircleShape)
                                .background(dotColor)
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                        )
                    }
                }

                // Bottom Navigation Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                                }
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Back", maxLines = 1)
                        }
                    }
                    Button(
                        onClick = {
                            if (isLastPage) {
                                onFinish()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = gloss.accentDeep),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isLastPage) "Get Started" else "Next",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        if (!isLastPage) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
