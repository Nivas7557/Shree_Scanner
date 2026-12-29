package shree.lumenscan.ui.components

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shree.lumenscan.model.AppSettings
import shree.lumenscan.nativebridge.OnnxAiBrainEngine
import shree.lumenscan.ui.theme.LocalGlossPalette
import shree.lumenscan.ui.theme.LumenAmber
import shree.lumenscan.ui.theme.LumenEmerald
import shree.lumenscan.ui.theme.LumenRose
import shree.lumenscan.utils.AiBrainPackManager

/**
 * Curated open-source AI Brain Pack store ordered by size (Nano -> Lite -> Balanced -> Pro).
 * Supports real HTTP Range Download / Pause / Resume / Cancel, Activate, Delete, and optional
 * collapsed Custom HTTPS URL / Local File import for power users.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiBrainPackSection(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glossPalette = LocalGlossPalette.current

    var packStates by remember { mutableStateOf(AiBrainPackManager.readAllPackStates(context)) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var downloadingPackId by remember { mutableStateOf<String?>(null) }
    var liveProgress by remember { mutableStateOf<AiBrainPackManager.DownloadProgress?>(null) }
    var showCustomImport by remember { mutableStateOf(false) }
    var urlDraft by remember(settings.aiBrainModelUrl) { mutableStateOf(settings.aiBrainModelUrl) }
    var importingLocal by remember { mutableStateOf(false) }

    fun refreshStates() {
        scope.launch {
            packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
        }
    }

    LaunchedEffect(Unit) {
        packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Keep partial file on disk so reopening resumes cleanly
            activeJob?.cancel()
        }
    }

    fun startOrResumeDownload(
        packId: String,
        url: String,
        title: String,
        approxSizeBytes: Long
    ) {
        if (activeJob?.isActive == true && downloadingPackId != packId) {
            onFeedback("Pause the current download first")
            return
        }
        downloadingPackId = packId
        liveProgress = null
        val job = scope.launch {
            try {
                val res = AiBrainPackManager.downloadOrResumePack(
                    context = context,
                    packId = packId,
                    rawUrl = url,
                    approxTotalBytes = approxSizeBytes
                ) { p -> liveProgress = p }
                res.onSuccess { updated ->
                    packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
                    onFeedback("$title ready (${AiBrainPackManager.formatSize(updated.installedBytes)})")
                }.onFailure { err ->
                    packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
                    onFeedback(err.message ?: "Download failed")
                }
            } catch (_: CancellationException) {
                packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
                onFeedback("Paused $title")
            } finally {
                if (downloadingPackId == packId) {
                    downloadingPackId = null
                    liveProgress = null
                }
            }
        }
        activeJob = job
    }

    fun pauseCurrentDownload() {
        activeJob?.cancel()
        activeJob = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importingLocal = true
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: "local_model.onnx"
            }
            val result = AiBrainPackManager.importFromUri(context, uri, name)
            importingLocal = false
            result.onSuccess { updated ->
                packStates = withContext(Dispatchers.IO) { AiBrainPackManager.readAllPackStates(context) }
                onFeedback("Imported ${updated.title} (${AiBrainPackManager.formatSize(updated.installedBytes)})")
            }.onFailure { err ->
                onFeedback(err.message ?: "Could not import model pack")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_ai_brain_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Section header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    tint = glossPalette.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Open-Source AI Brain Packs",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            val installedCount = packStates.count {
                it.installState == AiBrainPackManager.InstallState.INSTALLED ||
                    it.installState == AiBrainPackManager.InstallState.ACTIVE
            }
            Text(
                text = if (installedCount > 0) "$installedCount installed" else "Size-tiered",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (installedCount > 0) LumenEmerald else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Live ONNX Runtime status banner (shows warming up / processing / ready / completed / inbuilt)
        val liveRun by OnnxAiBrainEngine.lastRunStatus.collectAsState()
        val runColor = when (liveRun.phase) {
            OnnxAiBrainEngine.RunPhase.WARMING_UP, OnnxAiBrainEngine.RunPhase.STANDBY -> LumenAmber
            OnnxAiBrainEngine.RunPhase.PROCESSING -> glossPalette.accent
            OnnxAiBrainEngine.RunPhase.READY, OnnxAiBrainEngine.RunPhase.COMPLETED -> LumenEmerald
            OnnxAiBrainEngine.RunPhase.ERROR -> LumenRose
            OnnxAiBrainEngine.RunPhase.IDLE_BUILTIN -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(runColor.copy(alpha = if (settings.darkTheme) 0.13f else 0.09f))
                .border(0.7.dp, runColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("ai_brain_live_status_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (liveRun.isBusy) {
                CircularProgressIndicator(
                    color = runColor,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = "Status: ${liveRun.badgeText}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = runColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (liveRun.detail.isNotBlank()) {
                Text(
                    text = liveRun.detail,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Curated catalog rows (sorted small -> large)
        AiBrainPackManager.CURATED_CATALOG.forEach { catalog ->
            val state = packStates.firstOrNull { it.id == catalog.id }
            val isDownloadingThis = downloadingPackId == catalog.id
            val progressInfo = if (isDownloadingThis) liveProgress else null
            val installState = state?.installState ?: AiBrainPackManager.InstallState.NOT_INSTALLED
            val isActive = installState == AiBrainPackManager.InstallState.ACTIVE
            val isInstalled = installState == AiBrainPackManager.InstallState.INSTALLED || isActive
            val isPartial = installState == AiBrainPackManager.InstallState.PARTIAL

            val accentColor = when {
                isActive -> LumenEmerald
                isDownloadingThis -> glossPalette.accent
                isPartial -> LumenAmber
                catalog.recommended -> glossPalette.accent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isActive) LumenEmerald.copy(alpha = if (settings.darkTheme) 0.11f else 0.08f)
                        else glossPalette.surfaceVariant.copy(alpha = if (settings.darkTheme) 0.36f else 0.50f)
                    )
                    .border(
                        width = if (isActive || catalog.recommended) 1.dp else 0.7.dp,
                        color = when {
                            isActive -> LumenEmerald.copy(alpha = 0.60f)
                            isDownloadingThis -> glossPalette.accent.copy(alpha = 0.65f)
                            catalog.recommended -> glossPalette.accent.copy(alpha = 0.36f)
                            else -> glossPalette.rimTop.copy(alpha = if (settings.darkTheme) 0.28f else 0.60f)
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(11.dp)
                    .testTag("ai_pack_${catalog.id}"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Top Row: Title + Size Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = catalog.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (catalog.recommended && !isActive) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(glossPalette.accent.copy(alpha = if (settings.darkTheme) 0.22f else 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "BEST",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = glossPalette.accent
                                    )
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "${catalog.fileName} · ${catalog.license}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val isOnnx = catalog.formatLabel.equals("ONNX", ignoreCase = true)
                            Text(
                                text = if (isOnnx) "ONNX live" else "Verify only",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (isOnnx) LumenEmerald else LumenAmber,
                                maxLines = 1
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = if (settings.darkTheme) 0.18f else 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = when {
                                isActive -> "ACTIVE"
                                isInstalled -> AiBrainPackManager.formatSize(state?.installedBytes ?: catalog.approxSizeBytes)
                                else -> AiBrainPackManager.formatSize(catalog.approxSizeBytes)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isActive) LumenEmerald else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }

                // Capability pills
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    catalog.capabilities.forEach { cap ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(glossPalette.surfaceBase.copy(alpha = if (settings.darkTheme) 0.60f else 0.78f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = cap,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Progress bar while downloading or paused partial
                if (isDownloadingThis || isPartial) {
                    val frac = progressInfo?.fraction ?: state?.progressFraction ?: 0f
                    val dlBytes = progressInfo?.downloadedBytes ?: state?.partialBytes ?: 0L
                    val totBytes = (progressInfo?.totalBytes ?: state?.expectedBytes ?: catalog.approxSizeBytes)
                        .takeIf { it > 0L } ?: catalog.approxSizeBytes
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (isDownloadingThis && frac < 0f) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                color = glossPalette.accent
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { frac.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                color = if (isDownloadingThis) glossPalette.accent else LumenAmber
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isDownloadingThis) "Downloading…" else "Paused",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (isDownloadingThis) glossPalette.accent else LumenAmber
                            )
                            Text(
                                text = "${AiBrainPackManager.formatSize(dlBytes)} / ${AiBrainPackManager.formatSize(totBytes)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Installed hash line
                val installedState = state
                if (isInstalled && installedState != null && installedState.sha256Short.isNotBlank()) {
                    Text(
                        text = "${catalog.formatLabel} · ${AiBrainPackManager.formatSize(installedState.installedBytes)} · SHA-256 ${installedState.sha256Short}…",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Action Row: Download / Pause / Resume / Cancel / Activate / Delete
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isDownloadingThis -> {
                            Button(
                                onClick = { pauseCurrentDownload() },
                                colors = ButtonDefaults.buttonColors(containerColor = LumenAmber),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_pause_${catalog.id}")
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pause", color = Color.Black, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    pauseCurrentDownload()
                                    AiBrainPackManager.discardPartial(context, catalog.id)
                                    refreshStates()
                                    onFeedback("Canceled ${catalog.title}")
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_cancel_${catalog.id}")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = LumenRose, modifier = Modifier.size(15.dp))
                            }
                        }
                        isPartial -> {
                            Button(
                                onClick = {
                                    startOrResumeDownload(
                                        packId = catalog.id,
                                        url = catalog.downloadUrl,
                                        title = catalog.title,
                                        approxSizeBytes = catalog.approxSizeBytes
                                    )
                                },
                                enabled = downloadingPackId == null,
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_resume_${catalog.id}")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Continue", color = Color.White, maxLines = 1)
                            }
                            IconButton(
                                onClick = {
                                    AiBrainPackManager.discardPartial(context, catalog.id)
                                    refreshStates()
                                    onFeedback("Removed partial download")
                                },
                                modifier = Modifier.testTag("ai_discard_${catalog.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Discard partial", tint = LumenRose, modifier = Modifier.size(18.dp))
                            }
                        }
                        isActive -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(LumenEmerald.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = LumenEmerald, modifier = Modifier.size(15.dp))
                                Text(
                                    text = "Active Pack",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = LumenEmerald,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = {
                                    OnnxAiBrainEngine.releaseSession(resetStatus = true)
                                    AiBrainPackManager.deletePack(context, catalog.id)
                                    refreshStates()
                                    onFeedback("Deleted ${catalog.title}")
                                },
                                modifier = Modifier.testTag("ai_delete_${catalog.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete pack", tint = LumenRose, modifier = Modifier.size(18.dp))
                            }
                        }
                        isInstalled -> {
                            Button(
                                onClick = {
                                    if (AiBrainPackManager.activatePack(context, catalog.id)) {
                                        refreshStates()
                                        scope.launch { OnnxAiBrainEngine.warmUpActivePack(context) }
                                        onFeedback("Activated ${catalog.title}")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_activate_${catalog.id}")
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Activate", color = Color.White, maxLines = 1)
                            }
                            IconButton(
                                onClick = {
                                    AiBrainPackManager.deletePack(context, catalog.id)
                                    refreshStates()
                                    onFeedback("Deleted ${catalog.title}")
                                },
                                modifier = Modifier.testTag("ai_delete_${catalog.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete pack", tint = LumenRose, modifier = Modifier.size(18.dp))
                            }
                        }
                        else -> {
                            Button(
                                onClick = {
                                    startOrResumeDownload(
                                        packId = catalog.id,
                                        url = catalog.downloadUrl,
                                        title = catalog.title,
                                        approxSizeBytes = catalog.approxSizeBytes
                                    )
                                },
                                enabled = downloadingPackId == null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (catalog.recommended) glossPalette.accentDeep else glossPalette.surfaceBase
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_download_${catalog.id}")
                            ) {
                                val fg = if (catalog.recommended) Color.White else glossPalette.accent
                                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Download (${AiBrainPackManager.formatSize(catalog.approxSizeBytes)})",
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Custom imported pack row (only shown when user has imported one)
        val customState = packStates.firstOrNull { it.id == AiBrainPackManager.CUSTOM_PACK_ID }
        if (customState != null) {
            val isActive = customState.installState == AiBrainPackManager.InstallState.ACTIVE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isActive) LumenEmerald.copy(alpha = 0.12f)
                        else glossPalette.surfaceVariant.copy(alpha = 0.40f)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = customState.title,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${customState.formatLabel} · ${AiBrainPackManager.formatSize(customState.installedBytes)} · ${customState.sourceLabel}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (!isActive && customState.installState == AiBrainPackManager.InstallState.INSTALLED) {
                    TextButton(
                        onClick = {
                            AiBrainPackManager.activatePack(context, customState.id)
                            refreshStates()
                            scope.launch { OnnxAiBrainEngine.warmUpActivePack(context) }
                            onFeedback("Activated ${customState.title}")
                        }
                    ) { Text("Activate") }
                } else if (isActive) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = LumenEmerald
                    )
                }
                IconButton(
                    onClick = {
                        if (isActive) OnnxAiBrainEngine.releaseSession(resetStatus = true)
                        AiBrainPackManager.deletePack(context, customState.id)
                        refreshStates()
                        onFeedback("Deleted custom model")
                    }
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete custom", tint = LumenRose, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Auto-Use toggle (only relevant for smart fallback behavior)
        SettingsToggleRow(
            title = "Auto-Use Only For Heavy Bends",
            description = "Keeps flat & 5–10% scans fast on Smart Flat; saves AI pack for strong folds.",
            checked = settings.aiBrainAutoUse,
            onCheckedChange = { onSettingsChange(settings.copy(aiBrainAutoUse = it)) },
            icon = Icons.Default.Psychology,
            testTag = "settings_ai_brain_auto_toggle"
        )

        // Collapsed Power-User Option (Custom URL / Local Import)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showCustomImport = !showCustomImport }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("settings_ai_brain_toggle_custom"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Import Local File or Custom URL",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = if (showCustomImport) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(visible = showCustomImport) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = { Text("Direct HTTPS URL (.onnx / .tflite)") },
                    placeholder = { Text("https://huggingface.co/…/model.onnx") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_ai_brain_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val trimmed = urlDraft.trim()
                            if (trimmed.isEmpty()) {
                                onFeedback("Enter a valid HTTPS model URL")
                                return@Button
                            }
                            onSettingsChange(settings.copy(aiBrainModelUrl = trimmed))
                            startOrResumeDownload(
                                packId = AiBrainPackManager.CUSTOM_PACK_ID,
                                url = trimmed,
                                title = "Custom Model",
                                approxSizeBytes = 0L
                            )
                        },
                        enabled = downloadingPackId == null && !importingLocal,
                        colors = ButtonDefaults.buttonColors(containerColor = glossPalette.accentDeep),
                        modifier = Modifier.weight(1f).testTag("settings_ai_brain_download")
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Fetch URL", color = Color.White, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        enabled = downloadingPackId == null && !importingLocal,
                        modifier = Modifier.weight(1f).testTag("settings_ai_brain_import")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (importingLocal) "Importing…" else "Import File", maxLines = 1)
                    }
                }
            }
        }

        // Honest compact footnote
        Text(
            text = "Source: HuggingFace open-source releases · Offline SHA-256 verified",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        )
    }
}
