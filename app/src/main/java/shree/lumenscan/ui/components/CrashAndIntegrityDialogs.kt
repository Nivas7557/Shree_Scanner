package shree.lumenscan.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import shree.lumenscan.ui.theme.GlossPanel
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.ui.theme.embeddedWell
import shree.lumenscan.utils.AppIntegrityReport
import shree.lumenscan.utils.CrashLogEntry

/**
 * Shown once on startup after a prior fatal crash so the user can send diagnostics
 * directly to the creator's GitHub repository inbox in one tap.
 */
@Composable
fun UnexpectedCrashReportDialog(
    entry: CrashLogEntry,
    darkTheme: Boolean,
    hasRepoConfigured: Boolean,
    onReportToGitHub: () -> Unit,
    onShareOffline: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current

    Dialog(onDismissRequest = onDismiss) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("unexpected_crash_report_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = LumenRose,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Unexpected Exit Detected",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "LumenScan closed unexpectedly on your last session. Send the captured log to the developer's GitHub inbox so it can be fixed cleanly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .embeddedWell(darkTheme = darkTheme, cornerRadius = 12.dp, tint = LumenRose)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = entry.exceptionType,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = LumenRose,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.message.isNotBlank()) {
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${entry.screenBreadcrumb} · ${entry.formattedTimestamp()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (hasRepoConfigured) {
                    Button(
                        onClick = onReportToGitHub,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("crash_dialog_report_github")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Report to GitHub Inbox", color = Color.White, maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onShareOffline,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("crash_dialog_share_offline")
                    ) {
                        Text("Share Crash Report", color = Color.White, maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crash_dialog_dismiss")
                ) {
                    Text("Dismiss", maxLines = 1)
                }
            }
        }
    }
}

/**
 * Clean read-only lock mode displayed whenever a release APK was repackaged,
 * re-signed with an unauthorized certificate, or injected with advertising SDKs.
 */
@Composable
fun TamperedBuildDummyScreen(
    report: AppIntegrityReport,
    darkTheme: Boolean,
    hasRepoConfigured: Boolean,
    onOpenOfficialReleases: () -> Unit,
    onReportCloneToGitHub: () -> Unit
) {
    val palette = LocalGlossPalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 26.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("tampered_build_dummy_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LumenRose.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, LumenRose.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Integrity Alert",
                            tint = LumenRose,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Unofficial Build Locked",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "LumenScan Integrity Guard",
                            style = MaterialTheme.typography.labelMedium,
                            color = LumenRose
                        )
                    }
                }

                Text(
                    text = "LumenScan is built strictly as a free, ad-free, non-profit scanner. This APK failed release signature verification or contains injected monetization/ad modules, so scanning & export engines have been disabled.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .embeddedWell(darkTheme = darkTheme, cornerRadius = 14.dp, tint = LumenAmber)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Detected Integrity Issues",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = LumenAmber
                        )
                        report.reasons.forEach { reason ->
                            Text(
                                text = "• $reason",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (hasRepoConfigured) {
                    Button(
                        onClick = onOpenOfficialReleases,
                        colors = ButtonDefaults.buttonColors(containerColor = LumenEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tamper_get_official_button")
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Get Official Ad-Free LumenScan", color = Color.White, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onReportCloneToGitHub,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tamper_report_github_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Report Unofficial APK to Creator", color = palette.accent, maxLines = 1)
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Only install signed builds directly from the official GitHub Releases page.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Displayed automatically once per installed version when opening Settings:
 * - Both STABLE and BETA builds display their What's New Changelog.
 * - The Author's Note section is shown ONLY on Stable releases.
 */
@Composable
fun ReleaseChangelogAndAuthorDialog(
    versionDisplay: String,
    channelLabel: String,
    isBeta: Boolean,
    changelogText: String,
    showAuthorNote: Boolean,
    darkTheme: Boolean,
    hasRepoConfigured: Boolean,
    onOpenRepo: () -> Unit = {},
    onSendFeedback: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val badgeColor = if (isBeta) LumenAmber else LumenEmerald
    val badgeLabel = if (isBeta) "BETA" else channelLabel.uppercase()

    Dialog(onDismissRequest = onDismiss) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("creator_note_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "What's New in LumenScan",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = versionDisplay,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = badgeColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .embeddedWell(darkTheme = darkTheme, cornerRadius = 14.dp, tint = badgeColor)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Changelog ($badgeLabel)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = badgeColor
                        )
                        Text(
                            text = changelogText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (showAuthorNote) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .embeddedWell(darkTheme = darkTheme, cornerRadius = 14.dp, tint = palette.accent)
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Author's Note (Non-Profit Mission)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.accent
                            )
                            Text(
                                text = "\"Tired of CamScanner, TapScanner, and bloated scanner apps forcing ads, watermarks, and paid walls on everyday scans — LumenScan was built strictly free, non-profit, and privacy-first for everyone.\"",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Enjoying it? A ⭐ Star or 👍 on GitHub keeps this project going!",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent
                            )
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("creator_note_got_it")
                ) {
                    Text("Got It", color = Color.White, maxLines = 1)
                }

                if (hasRepoConfigured) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenRepo,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("creator_note_repo_button")
                        ) {
                            Icon(Icons.Default.ThumbUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Star / Support", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onSendFeedback,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("creator_note_feedback_button")
                        ) {
                            Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Feedback", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Calm one-time prompt for deduplicated HTTP / API errors (e.g., HTTP 402, 403, 5xx)
 * so developers hear about real service breakages without repeated user popups or inbox floods.
 */
@Composable
fun AdminErrorReportDialog(
    entry: CrashLogEntry,
    darkTheme: Boolean,
    hasRepoConfigured: Boolean,
    onReportToGitHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlossPalette.current

    Dialog(onDismissRequest = onDismiss) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_error_report_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = LumenAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Service Error Logged",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                Text(
                    text = "An external service error was captured once so we can investigate. You won't be asked again for this same error on this version.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .embeddedWell(darkTheme = darkTheme, cornerRadius = 12.dp, tint = LumenAmber)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = entry.exceptionType,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = LumenAmber,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.message.isNotBlank()) {
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (hasRepoConfigured) {
                    Button(
                        onClick = onReportToGitHub,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_error_report_github")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send Once to GitHub Inbox", color = Color.White, maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_error_dismiss")
                ) {
                    Text("Dismiss", maxLines = 1)
                }
            }
        }
    }
}

