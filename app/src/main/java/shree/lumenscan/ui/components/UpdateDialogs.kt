package shree.lumenscan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import shree.lumenscan.ui.theme.embeddedWell
import shree.lumenscan.utils.AppUpdateManager
import shree.lumenscan.utils.PdfUtils
import shree.lumenscan.utils.ReleaseUpdateInfo

@Composable
fun UpdateAvailableDialog(
    info: ReleaseUpdateInfo,
    currentVersionLabel: String,
    darkTheme: Boolean,
    onDismissLater: () -> Unit,
    onSkipVersion: () -> Unit,
    onDownloadUpdate: () -> Unit
) {
    val palette = LocalGlossPalette.current
    val badgeColor = if (info.isBeta) LumenAmber else LumenEmerald
    val badgeLabel = when {
        info.tagName.contains("testing", ignoreCase = true) -> "TESTING"
        info.isBeta -> "BETA"
        else -> "STABLE"
    }
    val formattedNotes = remember(info.notes) {
        AppUpdateManager.formatReleaseNotesForDisplay(info.notes)
    }

    Dialog(onDismissRequest = onDismissLater) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("update_available_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Update Available",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = badgeColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f))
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
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$currentVersionLabel  →  ${info.tagName}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val sizePart = if (info.assetSizeBytes > 0L) PdfUtils.formatBytes(info.assetSizeBytes) else "APK"
                        val datePart = if (info.publishedAt.isNotBlank()) " · ${info.publishedAt}" else ""
                        Text(
                            text = "${info.assetName} · $sizePart$datePart",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (formattedNotes.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp)
                            .embeddedWell(darkTheme = darkTheme, cornerRadius = 12.dp)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = formattedNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        )
                    }
                }

                Button(
                    onClick = onDownloadUpdate,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_download_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download in Background", color = Color.White, maxLines = 1)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier.testTag("update_skip_button")
                    ) {
                        Text("Skip this version", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onDismissLater,
                        modifier = Modifier.testTag("update_later_button")
                    ) {
                        Text("Later", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun UpdateReadyInstallDialog(
    info: ReleaseUpdateInfo,
    darkTheme: Boolean,
    needsPermission: Boolean,
    onInstallNow: () -> Unit,
    onLater: () -> Unit
) {
    val palette = LocalGlossPalette.current

    Dialog(onDismissRequest = onLater) {
        GlossPanel(
            darkTheme = darkTheme,
            cornerRadius = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("update_ready_install_dialog")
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
                        imageVector = Icons.Default.InstallMobile,
                        contentDescription = null,
                        tint = LumenEmerald,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Ready to Install",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Text(
                    text = if (needsPermission) {
                        "LumenScan ${info.tagName} finished downloading. Allow \"Install unknown apps\" for LumenScan once, then tap Install."
                    } else {
                        "LumenScan ${info.tagName} has downloaded cleanly. Confirm below to update while keeping all your scans and settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onLater,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("update_install_later_button")
                    ) {
                        Text("Later", maxLines = 1)
                    }
                    Button(
                        onClick = onInstallNow,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accentDeep),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("update_install_now_button")
                    ) {
                        Text(
                            text = if (needsPermission) "Allow & Install" else "Install Now",
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
