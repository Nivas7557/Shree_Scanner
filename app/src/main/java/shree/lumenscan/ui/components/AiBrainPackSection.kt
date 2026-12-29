package shree.lumenscan.ui.components

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shree.lumenscan.model.AppSettings
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.utils.AiBrainPackManager

/**
 * Real on-device AI Brain Pack manager UI (Download via verified HTTPS URL, import local
 * .tflite / .onnx model file, manage/delete, and toggle smart auto-use for >10% bends).
 */
@Composable
fun AiBrainPackSection(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glossPalette = LocalGlossPalette.current

    var status by remember { mutableStateOf(AiBrainPackManager.readStatus(context)) }
    var urlDraft by remember(settings.aiBrainModelUrl) { mutableStateOf(settings.aiBrainModelUrl) }
    var showUrlInput by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(Unit) {
        status = withContext(Dispatchers.IO) { AiBrainPackManager.readStatus(context) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        progress = null
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: "local_dewarp_model"
            }
            val result = AiBrainPackManager.importFromUri(context, uri, name)
            busy = false
            result.onSuccess { updated ->
                status = updated
                onFeedback("AI Brain Pack imported (${AiBrainPackManager.formatSize(updated.sizeBytes)})")
            }.onFailure { err ->
                onFeedback(err.message ?: "Could not import model pack")
            }
        }
    }

    val badgeColor = when {
        status.installed -> LumenEmerald
        busy -> glossPalette.accent
        else -> LumenAmber
    }
    val badgeText = when {
        status.installed -> "Installed · ${AiBrainPackManager.formatSize(status.sizeBytes)}"
        busy -> "Installing…"
        else -> "Not Installed"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(glossPalette.surfaceVariant.copy(alpha = if (settings.darkTheme) 0.45f else 0.55f))
            .border(
                width = 0.8.dp,
                color = glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.36f else 0.72f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(12.dp)
            .testTag("settings_ai_brain_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeColor.copy(alpha = if (settings.darkTheme) 0.18f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = "AI Brain Pack",
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI Brain Pack (Optional)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (status.installed) {
                        "${status.formatLabel} · ${status.sourceLabel} · Offline"
                    } else {
                        "Add an on-device .tflite / .onnx model for heavy folds (>10%)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = if (settings.darkTheme) 0.20f else 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = badgeColor,
                    maxLines = 1
                )
            }
        }

        if (busy) {
            val pct = progress
            if (pct != null) {
                LinearProgressIndicator(
                    progress = { pct },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = glossPalette.accent
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = glossPalette.accent
                )
            }
        }

        if (status.installed && status.sha256Short.isNotBlank()) {
            Text(
                text = "SHA-256: ${status.sha256Short}… · Stored privately on device",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showUrlInput || (!status.installed && settings.aiBrainModelUrl.isNotBlank())) {
            OutlinedTextField(
                value = urlDraft,
                onValueChange = { urlDraft = it },
                label = { Text("Direct HTTPS model URL (.tflite / .onnx)") },
                placeholder = { Text("https://…/uvdoc_int8.onnx") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_ai_brain_url_input")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val trimmed = urlDraft.trim()
                    if (trimmed.isEmpty()) {
                        showUrlInput = true
                        onFeedback("Paste a direct HTTPS .tflite / .onnx URL or tap Import")
                        return@Button
                    }
                    onSettingsChange(settings.copy(aiBrainModelUrl = trimmed))
                    busy = true
                    progress = 0f
                    scope.launch {
                        val res = AiBrainPackManager.downloadFromUrl(context, trimmed) { p ->
                            progress = p
                        }
                        busy = false
                        progress = null
                        res.onSuccess { updated ->
                            status = updated
                            showUrlInput = false
                            onFeedback("AI Brain Pack ready (${AiBrainPackManager.formatSize(updated.sizeBytes)})")
                        }.onFailure { err ->
                            onFeedback(err.message ?: "Download failed")
                        }
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_ai_brain_download")
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (status.installed) "Re-Download" else "Download",
                    color = Color.White,
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_ai_brain_import")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Import File", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { showUrlInput = !showUrlInput },
                modifier = Modifier.testTag("settings_ai_brain_toggle_url")
            ) {
                Text(if (showUrlInput) "Hide URL" else "Custom Model URL")
            }
            if (status.installed) {
                TextButton(
                    onClick = {
                        AiBrainPackManager.deletePack(context)
                        status = AiBrainPackManager.readStatus(context)
                        onFeedback("Deleted AI Brain Pack")
                    },
                    enabled = !busy,
                    modifier = Modifier.testTag("settings_ai_brain_delete")
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = LumenRose, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = LumenRose)
                }
            }
        }

        SettingsToggleRow(
            title = "Auto-Use Only For Heavy Bends",
            description = "Keeps flat & 5–10% scans fast on Smart Flat; triggers AI Pack on strong folds.",
            checked = settings.aiBrainAutoUse,
            onCheckedChange = { onSettingsChange(settings.copy(aiBrainAutoUse = it)) },
            icon = Icons.Default.Psychology,
            testTag = "settings_ai_brain_auto_toggle"
        )
    }
}
