package com.lumenscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

data class DidYouKnowTip(
    val title: String,
    val message: String
)

data class ActiveDidYouKnowHint(
    val id: Long,
    val context: HintContext,
    val tip: DidYouKnowTip,
    val index: Int,
    val total: Int
)

fun didYouKnowTipsFor(context: HintContext): List<DidYouKnowTip> = when (context) {
    HintContext.LIBRARY -> listOf(
        DidYouKnowTip(
            "OCR Full-Text Search",
            "Search words printed inside your scanned pages, not just document titles."
        ),
        DidYouKnowTip(
            "Swipe Between Folders",
            "Swipe left or right to glide between Important, All, Short-Term, and custom groups."
        ),
        DidYouKnowTip(
            "Biometric Important Vault",
            "Lock starred Important scans behind your phone's fingerprint or face lock in Settings."
        ),
        DidYouKnowTip(
            "Auto-Expiry Short-Term Docs",
            "Set auto-expiry on temporary bills or tickets so old clutter clears itself out."
        ),
        DidYouKnowTip(
            "Expiry Bin Safety Net",
            "Deleted scans wait safely in the top-right Expiry Bin before permanent removal."
        ),
        DidYouKnowTip(
            "Batch Select & Merge PDF",
            "Long-press any document to select multiple scans and combine them into one PDF."
        ),
        DidYouKnowTip(
            "Older Files & Duplicate Finder",
            "Tap Filter in the bottom dock to spot duplicates, large scans over 5 MB, or old files."
        ),
        DidYouKnowTip(
            "List or Grid Layout",
            "Switch between compact List view and visual Grid cards right from the bottom dock."
        ),
        DidYouKnowTip(
            "Editable Word (.docx) Export",
            "Convert any scanned page into an editable Word document straight from its menu."
        ),
        DidYouKnowTip(
            "Smart Local & Cloud ZIP Backups",
            "Build selective ZIP backups in Settings and save to Phone, Google Drive, or MEGA."
        )
    )
    HintContext.SCANNER_HUB -> listOf(
        DidYouKnowTip(
            "Live Pro Camera vs AI Quick Scan",
            "Use Live Camera for manual resolution & multi-page scans, or AI Quick Scan for instant auto-capture."
        ),
        DidYouKnowTip(
            "Auto-Linked Device Folders",
            "Link WhatsApp or Downloads folders so new bills and receipts appear ready to import."
        ),
        DidYouKnowTip(
            "Share Into LumenScan",
            "Share any photo or PDF straight from WhatsApp or Gallery directly into LumenScan."
        ),
        DidYouKnowTip(
            "Multi-Page Batch Scanning",
            "Scan multiple pages in one session — reorder, crop, or add more pages anytime."
        ),
        DidYouKnowTip(
            "Draft Auto-Recovery",
            "Unsaved scans stay preserved as a draft even if you switch apps mid-scan."
        ),
        DidYouKnowTip(
            "Import & Clean Existing PDFs",
            "Import any multi-page PDF to remove shadows, straighten text, or reduce file size."
        ),
        DidYouKnowTip(
            "Capture Resolution Control",
            "Pick your ideal camera megapixels in Settings to balance razor clarity with fast saves."
        ),
        DidYouKnowTip(
            "Pull Scans From Cloud",
            "Import PDFs or images straight from Google Drive or MEGA Cloud into your workspace."
        )
    )
    HintContext.CROP -> listOf(
        DidYouKnowTip(
            "Tap Any Border Edge",
            "Tap the line between two corner dots for Auto, Straight, Curve, + Split, and Snap options."
        ),
        DidYouKnowTip(
            "Torn or Cut Corner Fill",
            "Drag a corner handle slightly outside the photo border — Smart Paper Fill completes the missing corner."
        ),
        DidYouKnowTip(
            "Tamed Edge Magnet",
            "Keep Edge Magnet ON for gentle border lock, or toggle OFF for 100% freehand placement."
        ),
        DidYouKnowTip(
            "Curved Book Spine Split",
            "Tap an edge and choose + Split to trace curved book spines cleanly without distortion."
        ),
        DidYouKnowTip(
            "Precision Corner Loupe",
            "Watch the magnified corner loupe while dragging handles for pixel-exact framing."
        ),
        DidYouKnowTip(
            "Native Flatbed Dewarp",
            "Our C++ engine flattens perspective and page tilt automatically when you confirm crop."
        )
    )
    HintContext.FILTER_STUDIO -> listOf(
        DidYouKnowTip(
            "Printer Pro Auto-Straighten",
            "Printer Pro removes shadows and auto-levels tilted text lines up to ±6° to 0.00°."
        ),
        DidYouKnowTip(
            "Fine Straighten Micro-Control",
            "Use the Fine Straighten slider anytime for manual 0.1° micro-rotation."
        ),
        DidYouKnowTip(
            "Magic Color for Stamps & Ink",
            "Keep blue signatures, official stamps, and highlights crisp with Magic Color."
        ),
        DidYouKnowTip(
            "OCR Text Copy & Word Export",
            "Extract copyable text or convert any scanned page into an editable Word (.docx) file."
        ),
        DidYouKnowTip(
            "Built-In E-Signature",
            "Draw and save your signature once, then place it cleanly anywhere on your scan."
        ),
        DidYouKnowTip(
            "Whiteout & Redact Brush",
            "Hide sensitive numbers or clean stray marks before exporting or sharing."
        ),
        DidYouKnowTip(
            "Non-Destructive Filter Switching",
            "Compare Original, Magic Color, Printer Pro, and B&W Crisp freely without losing edits."
        )
    )
    HintContext.EXPORT_HUB -> listOf(
        DidYouKnowTip(
            "Exact Target PDF Size",
            "Need a PDF under 200 KB or 1 MB for a portal? Pick Target PDF Size before exporting."
        ),
        DidYouKnowTip(
            "PDF Password Protection",
            "Encrypt confidential PDFs with a password right before saving or sharing."
        ),
        DidYouKnowTip(
            "PDF, JPEG, or Word Output",
            "Export in the exact format your recipient needs from one clean screen."
        ),
        DidYouKnowTip(
            "Direct Cloud Upload",
            "Send finished PDFs straight to your LumenScan folder on Google Drive or MEGA Cloud."
        ),
        DidYouKnowTip(
            "Custom Watermark Stamp",
            "Add a diagonal watermark text across every page for official or copy-only shares."
        )
    )
    HintContext.CLOUD -> listOf(
        DidYouKnowTip(
            "Thumb-Zone Cloud Switcher",
            "Switch between Google Drive and MEGA Cloud right from the bottom dock with one thumb."
        ),
        DidYouKnowTip(
            "1-Tap Cloud Backup Restore",
            "Any LumenScan .zip backup on Google Drive or MEGA shows a Restore button for instant recovery."
        ),
        DidYouKnowTip(
            "Choose Google Account on Phone",
            "Connect Google Drive cleanly using your phone's existing Google account."
        ),
        DidYouKnowTip(
            "MEGA 20 GB Encrypted Vault",
            "Your MEGA password is never saved — only an Android Keystore AES-256 session key."
        ),
        DidYouKnowTip(
            "In-App Preview & Edit Import",
            "Preview cloud PDFs right inside LumenScan or pull them into Scanner to edit and sign."
        )
    )
    HintContext.SETTINGS -> listOf(
        DidYouKnowTip(
            "Local + Cloud Backup ZIP",
            "Create filtered .zip backups and save to Phone, Google Drive, MEGA, or all at once."
        ),
        DidYouKnowTip(
            "Eye-Comfort Light Mode",
            "Tap the top-right Sun/Moon icon to switch between soft low-glare Light Mode and Dark Mode."
        ),
        DidYouKnowTip(
            "4 Signature Gloss Themes",
            "Switch between Liquid Glass, Emerald, Amber, and Rose gloss themes anytime."
        ),
        DidYouKnowTip(
            "Biometric Important Vault",
            "Require fingerprint or face unlock before viewing or searching ⭐ Important scans."
        ),
        DidYouKnowTip(
            "Replay 5-Step Quick Start Guide",
            "Tap the Quick Start Guide card here anytime to walk through all major features."
        )
    )
}

private fun tipsForContext(context: HintContext): List<Pair<String, String>> =
    didYouKnowTipsFor(context).map { it.title to it.message }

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
 * Interactive liquid-glass "Pro Tip" card floating cleanly at the top of the workspace.
 * High-contrast frosted glass + luminous glossy rim + live countdown bar + instant Next / All Tips / Close actions.
 */
@Composable
fun DidYouKnowBreezeToast(
    activeHint: ActiveDidYouKnowHint?,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    onNextTip: () -> Unit = {},
    onOpenAllTips: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val gloss = LocalGlossPalette.current
    val amber = Color(0xFFFBBF24)
    val shape = RoundedCornerShape(18.dp)

    AnimatedVisibility(
        visible = activeHint != null,
        enter = fadeIn(tween(durationMillis = 260, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(durationMillis = 280, easing = FastOutSlowInEasing)) { -it / 2 },
        exit = fadeOut(tween(durationMillis = 260, easing = FastOutSlowInEasing)) +
            slideOutVertically(tween(durationMillis = 240, easing = FastOutSlowInEasing)) { -it / 3 },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        val hint = activeHint ?: return@AnimatedVisibility
        val cardBg = Brush.verticalGradient(
            if (darkTheme) {
                listOf(Color(0xEA0E192B), Color(0xF208101E))
            } else {
                listOf(Color(0xEE111E33), Color(0xF50A1322))
            }
        )
        val borderBrush = Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.56f),
                amber.copy(alpha = 0.78f),
                gloss.accent.copy(alpha = 0.42f)
            )
        )

        Surface(
            shape = shape,
            color = Color.Transparent,
            border = BorderStroke(1.1.dp, borderBrush),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.background(cardBg)) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(amber.copy(alpha = 0.20f))
                                .border(0.9.dp, amber.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = hint.tip.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    ),
                                    color = amber,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "${hint.index + 1}/${hint.total}",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Text(
                                text = hint.tip.message,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                ),
                                color = Color(0xFFF1F5F9),
                                maxLines = 3
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss tip",
                                tint = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    // Compact interactive utility strip: Next Tip + All Screen Tips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(50))
                                    .clickable(onClick = onOpenAllTips)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "All Tips",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.90f)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(amber.copy(alpha = 0.22f))
                                    .border(0.8.dp, amber.copy(alpha = 0.58f), RoundedCornerShape(50))
                                    .clickable(onClick = onNextTip)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Next Tip",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = amber,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }

                // Slim animated countdown bar (7.5s)
                val progress = remember(hint.id) { Animatable(1f) }
                LaunchedEffect(hint.id) {
                    progress.snapTo(1f)
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 7500, easing = LinearEasing)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.2.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                            .height(2.2.dp)
                            .background(amber.copy(alpha = 0.85f))
                    )
                }
            }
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
