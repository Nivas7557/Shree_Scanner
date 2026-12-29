package shree.lumenscan.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import shree.lumenscan.MainActivity
import shree.lumenscan.R
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.UpdateChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Structured representation of an independent release version:
 * - Stable: v<stableNo>.0.<origBuildNo> (e.g. v1.0.95)
 * - Beta:   v<stableNo>.b<betaNo>.<origBuildNo> (e.g. v1.b3.95)
 * - Legacy/Main CI: X.Y.Z (treated as pre-release cycle 0 so real releases upgrade cleanly)
 */
data class ParsedReleaseVersion(
    val raw: String,
    val stableNo: Int,
    val isBeta: Boolean,
    val betaNo: Int,
    val origBuildNo: Int
)

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val parsed: ParsedReleaseVersion,
    val isBeta: Boolean,
    val title: String,
    val notes: String,
    val downloadUrl: String,
    val assetName: String,
    val assetSizeBytes: Long,
    val publishedAt: String
)

data class ReleaseChangelogEntry(
    val tagName: String,
    val isBeta: Boolean,
    val title: String,
    val publishedAt: String,
    val notes: String
)

sealed class UpdateCheckOutcome {
    data class Available(val info: ReleaseUpdateInfo) : UpdateCheckOutcome()
    data class UpToDate(val currentVersion: String) : UpdateCheckOutcome()
    data class Disabled(val message: String) : UpdateCheckOutcome()
    data class NotConfigured(val message: String) : UpdateCheckOutcome()
    data class Error(val message: String) : UpdateCheckOutcome()
}

object AppUpdateManager {

    private const val UPDATE_NOTIF_CHANNEL_ID = "lumenscan_updates"
    private const val UPDATE_READY_NOTIF_ID = 42091
    private const val AUTO_CHECK_COOLDOWN_MS = 12L * 60L * 60L * 1000L
    const val EXTRA_OPEN_UPDATE_INSTALL = "extra_open_update_install"

    private val STABLE_REGEX = Regex("""^v?(\d+)\.0\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val BETA_REGEX = Regex("""^v?(\d+)\.(?:beta|b)(\d*)\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val TESTING_REGEX = Regex("""^v?testing[._-]?(\d+)$""", RegexOption.IGNORE_CASE)
    private val LEGACY_SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""", RegexOption.IGNORE_CASE)

    enum class ApkInstallResult {
        LAUNCHED,
        MISSING_FILE,
        INVALID_PACKAGE,
        SIGNATURE_MISMATCH,
        DOWNGRADE_BLOCKED,
        LAUNCH_FAILED
    }

    private enum class ApkVerifyStatus {
        VALID,
        INVALID_PACKAGE,
        SIGNATURE_MISMATCH,
        DOWNGRADE_BLOCKED
    }

    private fun isPrereleaseTag(raw: String): Boolean {
        val clean = raw.trim().substringBefore('-').substringBefore(' ')
        return TESTING_REGEX.matches(clean) || BETA_REGEX.matches(clean)
    }

    private fun isTestingTag(raw: String): Boolean {
        val clean = raw.trim().substringBefore('-').substringBefore(' ')
        return TESTING_REGEX.matches(clean)
    }

    fun parseVersion(raw: String, prereleaseHint: Boolean? = null): ParsedReleaseVersion? {
        val clean = raw.trim().substringBefore('-').substringBefore(' ')
        if (clean.isEmpty()) return null

        TESTING_REGEX.matchEntire(clean)?.let { m ->
            val build = m.groupValues[1].toIntOrNull() ?: return null
            return ParsedReleaseVersion(
                raw = clean.removePrefix("v").removePrefix("V"),
                stableNo = 0,
                isBeta = true,
                betaNo = 0,
                origBuildNo = build
            )
        }

        BETA_REGEX.matchEntire(clean)?.let { m ->
            val stable = m.groupValues[1].toIntOrNull() ?: return null
            val beta = m.groupValues[2].toIntOrNull() ?: 0
            val build = m.groupValues[3].toIntOrNull() ?: return null
            return ParsedReleaseVersion(
                raw = clean.removePrefix("v").removePrefix("V"),
                stableNo = stable,
                isBeta = true,
                betaNo = beta,
                origBuildNo = build
            )
        }

        STABLE_REGEX.matchEntire(clean)?.let { m ->
            val stable = m.groupValues[1].toIntOrNull() ?: return null
            val build = m.groupValues[2].toIntOrNull() ?: return null
            val isBeta = prereleaseHint == true
            return ParsedReleaseVersion(
                raw = clean.removePrefix("v").removePrefix("V"),
                stableNo = stable,
                isBeta = isBeta,
                betaNo = 0,
                origBuildNo = build
            )
        }

        //eng Treat 0.x.y CI builds as pre-cycle 0, while >=1.x.y preserves major version so older releases never trigger false upgrades.
        LEGACY_SEMVER_REGEX.matchEntire(clean)?.let { m ->
            val major = m.groupValues[1].toIntOrNull() ?: return null
            val minor = m.groupValues[2].toIntOrNull() ?: return null
            val patch = m.groupValues[3].toIntOrNull() ?: return null
            return if (major == 0) {
                val approxBuild = (minor * 10) + patch
                ParsedReleaseVersion(
                    raw = clean.removePrefix("v").removePrefix("V"),
                    stableNo = 0,
                    isBeta = true,
                    betaNo = 0,
                    origBuildNo = approxBuild
                )
            } else {
                ParsedReleaseVersion(
                    raw = clean.removePrefix("v").removePrefix("V"),
                    stableNo = major,
                    isBeta = prereleaseHint == true,
                    betaNo = minor,
                    origBuildNo = patch
                )
            }
        }

        return null
    }

    /**
     * Strict channel-aware version comparison that prevents main build-number noise, duplicates,
     * and Android versionCode downgrades:
     * - STABLE: accepts ONLY non-beta releases with newer cycle (or graduating from same-cycle beta)
     * - BETA:   accepts BOTH beta and stable releases when sequence advances
     * - OFF:    never triggers automatically
     */
    fun isUpdateAvailable(
        local: ParsedReleaseVersion,
        remote: ParsedReleaseVersion,
        channel: UpdateChannel
    ): Boolean {
        if (channel == UpdateChannel.OFF) return false

        // Exact duplicate guard
        if (local.raw.equals(remote.raw, ignoreCase = true)) return false
        if (local.stableNo == remote.stableNo &&
            local.isBeta == remote.isBeta &&
            local.betaNo == remote.betaNo &&
            local.origBuildNo == remote.origBuildNo
        ) {
            return false
        }

        // Never offer a downgrade when both sides carry monotonic CI build numbers (>= 1000).
        if (local.origBuildNo >= 1000 && remote.origBuildNo >= 1000 && remote.origBuildNo <= local.origBuildNo) {
            return false
        }

        return when (channel) {
            UpdateChannel.STABLE -> {
                !remote.isBeta && (
                    remote.stableNo > local.stableNo ||
                        (local.isBeta && remote.stableNo == local.stableNo && remote.origBuildNo > local.origBuildNo)
                    )
            }

            UpdateChannel.BETA -> {
                when {
                    remote.stableNo > local.stableNo -> true
                    remote.stableNo < local.stableNo -> false
                    local.isBeta && remote.isBeta -> {
                        remote.betaNo > local.betaNo ||
                            (remote.betaNo == local.betaNo && remote.origBuildNo > local.origBuildNo)
                    }
                    local.isBeta && !remote.isBeta -> remote.origBuildNo >= local.origBuildNo
                    !local.isBeta && remote.isBeta -> remote.origBuildNo > local.origBuildNo
                    else -> false
                }
            }

            UpdateChannel.OFF -> false
        }
    }

    /**
     * Scores an APK release asset against the device's ordered supported ABIs so phones download
     * their native split APK (e.g. arm64-v8a) instead of the larger universal APK, while rejecting
     * incompatible ABI splits.
     */
    fun apkAssetScore(assetName: String, supportedAbis: List<String>): Int {
        if (!assetName.endsWith(".apk", ignoreCase = true)) return -1
        val lower = assetName.lowercase()
        val isUniversal = lower.contains("universal") || lower.contains("all-abi") || lower.contains("fat")
        val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val matchedAbi = knownAbis.firstOrNull { abi ->
            lower.contains(abi) || (abi == "arm64-v8a" && lower.contains("arm64"))
        }

        if (matchedAbi != null) {
            if (supportedAbis.isEmpty()) {
                return if (matchedAbi == "arm64-v8a") 3 else 1
            }
            val abiIndex = supportedAbis.indexOfFirst { it.equals(matchedAbi, ignoreCase = true) }
            return if (abiIndex >= 0) {
                (20 - abiIndex).coerceAtLeast(10)
            } else {
                -1
            }
        }
        return if (isUniversal) 5 else 2
    }

    /**
     * Formats raw GitHub release markdown into clean plain text suitable for the update dialog.
     * Strips markdown heading markers, inline backticks/bold markers, and bulky APK asset lists
     * since the selected APK and file size are already displayed in the version header.
     */
    fun formatReleaseNotesForDisplay(rawNotes: String): String {
        if (rawNotes.isBlank()) return ""
        val skipSections = setOf("apks included", "assets", "checksums", "sha256", "downloads")
        val cleanedLines = mutableListOf<String>()
        var skippingSection = false

        for (rawLine in rawNotes.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("#")) {
                val headingText = trimmed.trimStart('#').trim()
                val normalized = headingText.lowercase().trimEnd(':')
                skippingSection = skipSections.any { normalized.startsWith(it) }
                if (!skippingSection && headingText.isNotBlank()) {
                    if (cleanedLines.isNotEmpty() && cleanedLines.last().isNotBlank()) {
                        cleanedLines.add("")
                    }
                    cleanedLines.add(headingText.replace("**", "").replace("`", ""))
                }
                continue
            }
            if (skippingSection) continue

            val stripped = trimmed
                .replace("**", "")
                .replace("`", "")
                .let { line ->
                    when {
                        line.startsWith("- ") -> "• ${line.removePrefix("- ")}"
                        line.startsWith("* ") -> "• ${line.removePrefix("* ")}"
                        else -> line
                    }
                }

            if (stripped.isBlank()) {
                if (cleanedLines.isNotEmpty() && cleanedLines.last().isNotBlank()) {
                    cleanedLines.add("")
                }
            } else {
                cleanedLines.add(stripped)
            }
        }

        val formatted = cleanedLines.joinToString("\n").trim()
        if (formatted.isNotBlank()) return formatted
        return rawNotes
            .replace(Regex("""^#+\s*""", RegexOption.MULTILINE), "")
            .replace("**", "")
            .replace("`", "")
            .trim()
    }

    fun resolveRepoSlug(context: Context, settings: AppSettings): String {
        val override = settings.updateRepoSlug.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        if (override.contains('/')) return override
        return runCatching {
            context.getString(R.string.default_update_repo).trim()
        }.getOrDefault("")
    }

    fun resolveRepoUrl(
        context: Context,
        settings: AppSettings,
        pathSuffix: String = ""
    ): String? {
        val slug = resolveRepoSlug(context, settings)
        if (!slug.contains('/')) return null
        val cleanSuffix = pathSuffix.trimStart('/')
        return if (cleanSuffix.isBlank()) {
            "https://github.com/$slug"
        } else {
            "https://github.com/$slug/$cleanSuffix"
        }
    }

    fun buildOpenRepoIntent(
        context: Context,
        settings: AppSettings,
        pathSuffix: String = ""
    ): android.content.Intent? {
        val url = resolveRepoUrl(context, settings, pathSuffix) ?: return null
        return android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse(url)
        ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    fun currentVersionLabel(context: Context): String {
        val ver = AppConstants.versionName(context)
        return if (ver.startsWith("v", ignoreCase = true)) ver else "v$ver"
    }

    fun isBetaBuild(context: Context): Boolean {
        val ver = AppConstants.versionName(context)
        if (isPrereleaseTag(ver)) return true
        val parsed = parseVersion(ver) ?: return false
        return parsed.stableNo > 0 && parsed.isBeta
    }

    fun currentChannelLabel(context: Context): String {
        val raw = AppConstants.versionName(context)
        if (isTestingTag(raw)) return "Testing"
        if (isPrereleaseTag(raw)) return "Beta"
        val parsed = parseVersion(raw)
        return when {
            parsed == null -> "Build"
            parsed.stableNo == 0 -> "CI Build"
            parsed.isBeta -> "Beta"
            else -> "Stable"
        }
    }

    fun resolveBuildChangelog(context: Context): String {
        val embedded = runCatching {
            context.getString(R.string.build_changelog).trim()
        }.getOrDefault("")
        if (embedded.isNotBlank()) return embedded
        return "• Visible local storage under DCIM/Camera/LumenScan/\n" +
            "• Zero-waste backup ZIPs & LumenScan/Backups/ cloud restore\n" +
            "• Independent Stable & Beta updates with live progress\n" +
            "• Release seal & ad-SDK shield + deduplicated GitHub bug inbox"
    }

    suspend fun fetchRecentChangelogs(
        context: Context,
        settings: AppSettings
    ): List<ReleaseChangelogEntry> = withContext(Dispatchers.IO) {
        val repo = resolveRepoSlug(context, settings)
        if (!repo.matches(Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$"""))) return@withContext emptyList()
        try {
            val url = URL("https://api.github.com/repos/$repo/releases?per_page=8")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", AppConstants.userAgent(context))
            }
            val (code, body) = try {
                val c = conn.responseCode
                val b = (if (c in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                c to b
            } finally {
                conn.disconnect()
            }
            if (code !in 200..299) return@withContext emptyList()

            val arr = JSONArray(body)
            val result = mutableListOf<ReleaseChangelogEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val tag = obj.optString("tag_name").trim()
                if (tag.isBlank()) continue
                val isBeta = obj.optBoolean("prerelease", false) || isPrereleaseTag(tag)
                val notes = obj.optString("body").trim()
                if (notes.isBlank()) continue
                result.add(
                    ReleaseChangelogEntry(
                        tagName = tag,
                        isBeta = isBeta,
                        title = obj.optString("name").ifBlank { tag },
                        publishedAt = obj.optString("published_at").take(10),
                        notes = notes
                    )
                )
                if (result.size >= 6) break
            }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun checkForUpdate(
        context: Context,
        settings: AppSettings,
        manualCheck: Boolean = false
    ): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        val effectiveChannel = settings.updateChannel
        if (effectiveChannel == UpdateChannel.OFF) {
            return@withContext UpdateCheckOutcome.Disabled("Auto-updates are turned off.")
        }

        val repo = resolveRepoSlug(context, settings)
        if (!repo.matches(Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$"""))) {
            return@withContext UpdateCheckOutcome.NotConfigured(
                "No update repository configured for this build."
            )
        }

        val localVersionName = AppConstants.versionName(context)
        val localVersionCode = AppConstants.versionCode(context)
        val parsedLocal = parseVersion(localVersionName)
        val localParsed = if (parsedLocal != null) {
            if (localVersionCode >= 1000L && localVersionCode.toInt() > parsedLocal.origBuildNo) {
                parsedLocal.copy(origBuildNo = localVersionCode.toInt())
            } else {
                parsedLocal
            }
        } else {
            ParsedReleaseVersion(
                raw = localVersionName,
                stableNo = 0,
                isBeta = true,
                betaNo = 0,
                origBuildNo = localVersionCode.toInt()
            )
        }

        val meta = AppPreferences.loadUpdateCheckMeta(context)
        val sameContextAsLastCheck = meta.lastChannel == effectiveChannel.name &&
            meta.lastRepo.equals(repo, ignoreCase = true) &&
            meta.lastVersionName == localVersionName
        val withinCooldown = !manualCheck &&
            sameContextAsLastCheck &&
            meta.lastCheckAtMs > 0L &&
            (System.currentTimeMillis() - meta.lastCheckAtMs) < AUTO_CHECK_COOLDOWN_MS

        //eng Skip redundant startup polling for unchanged versions inside the 12-hour intelligent cooldown window.
        if (withinCooldown) {
            return@withContext UpdateCheckOutcome.UpToDate("v$localVersionName")
        }

        if (manualCheck) {
            AppPreferences.clearUpdateSnooze(context)
        }

        try {
            val url = URL("https://api.github.com/repos/$repo/releases?per_page=20")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", AppConstants.userAgent(context))
                if (sameContextAsLastCheck && meta.lastEtag.isNotBlank() && !manualCheck) {
                    setRequestProperty("If-None-Match", meta.lastEtag)
                }
            }
            val (code, body, responseEtag) = try {
                val c = conn.responseCode
                val etagHeader = conn.getHeaderField("ETag").orEmpty()
                val stream = if (c in 200..299) conn.inputStream else conn.errorStream
                val b = if (c == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    ""
                } else {
                    stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }
                Triple(c, b, etagHeader)
            } finally {
                conn.disconnect()
            }

            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                AppPreferences.recordUpdateCheckResult(
                    context = context,
                    channel = effectiveChannel.name,
                    repo = repo,
                    versionName = localVersionName,
                    etag = meta.lastEtag,
                    statusText = "Up to date (v$localVersionName)"
                )
                return@withContext UpdateCheckOutcome.UpToDate("v$localVersionName")
            }

            if (code !in 200..299) {
                if (code != 404 && code != 403 && code != 429) {
                    CrashLogger.recordAdminHttpError(
                        source = "GitHub Releases Check",
                        httpCode = code,
                        detail = body,
                        context = context
                    )
                }
                return@withContext UpdateCheckOutcome.Error(
                    when (code) {
                        404 -> "No releases published yet for $repo."
                        403, 429 -> "GitHub update rate limit reached — try again shortly."
                        else -> "Update check failed (HTTP $code)."
                    }
                )
            }

            val arr = JSONArray(body)
            val candidates = mutableListOf<ReleaseUpdateInfo>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val tag = obj.optString("tag_name").trim()
                val prereleaseFlag = obj.optBoolean("prerelease", false)
                val parsed = parseVersion(tag, prereleaseHint = prereleaseFlag) ?: continue
                val isBetaRelease = prereleaseFlag || parsed.isBeta

                // Find best APK asset matching device ABI (e.g. arm64-v8a > universal > generic)
                val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
                val assets = obj.optJSONArray("assets") ?: continue
                var bestUrl = ""
                var bestName = ""
                var bestSize = 0L
                var bestScore = -1
                for (a in 0 until assets.length()) {
                    val asset = assets.optJSONObject(a) ?: continue
                    val name = asset.optString("name")
                    val score = apkAssetScore(name, supportedAbis)
                    if (score > bestScore) {
                        bestScore = score
                        bestUrl = asset.optString("browser_download_url")
                        bestName = name
                        bestSize = asset.optLong("size", 0L)
                    }
                }
                if (bestUrl.isBlank()) continue

                val remoteNormalized = parsed.copy(isBeta = isBetaRelease)
                if (!isUpdateAvailable(localParsed, remoteNormalized, effectiveChannel)) continue

                //eng Ignore permanent skips and 48h snoozed releases on automatic checks so old prompts never loop.
                if (!manualCheck && (
                        settings.skippedUpdateTag.equals(tag, ignoreCase = true) ||
                            AppPreferences.isUpdateTagSnoozed(context, tag)
                        )
                ) {
                    continue
                }

                candidates.add(
                    ReleaseUpdateInfo(
                        tagName = tag,
                        versionName = remoteNormalized.raw,
                        parsed = remoteNormalized,
                        isBeta = isBetaRelease,
                        title = obj.optString("name").ifBlank { tag },
                        notes = obj.optString("body").trim().take(1500),
                        downloadUrl = bestUrl,
                        assetName = bestName,
                        assetSizeBytes = bestSize,
                        publishedAt = obj.optString("published_at").take(10)
                    )
                )
            }

            // Pick the highest compatible release strictly (prefer higher monotonic CI build when present)
            val best = candidates.maxWithOrNull { a, b ->
                when {
                    a.parsed.origBuildNo >= 1000 && b.parsed.origBuildNo >= 1000 &&
                        a.parsed.origBuildNo != b.parsed.origBuildNo ->
                        a.parsed.origBuildNo.compareTo(b.parsed.origBuildNo)
                    a.parsed.stableNo != b.parsed.stableNo -> a.parsed.stableNo.compareTo(b.parsed.stableNo)
                    a.parsed.isBeta != b.parsed.isBeta -> if (a.parsed.isBeta) -1 else 1
                    a.parsed.betaNo != b.parsed.betaNo -> a.parsed.betaNo.compareTo(b.parsed.betaNo)
                    else -> a.parsed.origBuildNo.compareTo(b.parsed.origBuildNo)
                }
            }

            val statusSummary = if (best != null) {
                "Update available: ${best.tagName}"
            } else {
                "Up to date (v$localVersionName)"
            }
            AppPreferences.recordUpdateCheckResult(
                context = context,
                channel = effectiveChannel.name,
                repo = repo,
                versionName = localVersionName,
                etag = responseEtag.ifBlank { meta.lastEtag },
                statusText = statusSummary
            )

            if (best != null) {
                UpdateCheckOutcome.Available(best)
            } else {
                UpdateCheckOutcome.UpToDate("v$localVersionName")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            UpdateCheckOutcome.Error(e.localizedMessage ?: "Network error while checking updates.")
        }
    }

    //eng Reuses an already-downloaded, signature-verified APK file when present so users can install immediately.
    fun findReadyDownloadedApk(context: Context, info: ReleaseUpdateInfo): File? {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) return null
        val preferred = File(dir, info.assetName.ifBlank { "LumenScan-${info.tagName}.apk" })
        if (preferred.exists() && preferred.length() >= 100_000L && verifyDownloadedApkMatchesInstalled(context, preferred)) {
            return preferred
        }
        return dir.listFiles()?.firstOrNull { file ->
            file.isFile &&
                file.name.endsWith(".apk", ignoreCase = true) &&
                file.name.contains(info.tagName, ignoreCase = true) &&
                file.length() >= 100_000L &&
                verifyDownloadedApkMatchesInstalled(context, file)
        }
    }

    fun updatesDir(context: Context): File =
        File(context.cacheDir, "updates").apply { mkdirs() }

    fun cleanupStaleUpdateApks(context: Context) {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) return
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                runCatching { f.delete() }
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: ReleaseUpdateInfo,
        destFile: File,
        onProgress: (fraction: Float, bytesDone: Long, totalBytes: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val tempFile = File(destFile.parentFile, "${destFile.name}.part")
        runCatching { if (tempFile.exists()) tempFile.delete() }
        var currentUrl = info.downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        var committed = false

        try {
            while (redirects < 5) {
                //eng Refuse non-HTTPS URLs and redirects to prevent downgrade or MITM APK substitution.
                if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                    throw RuntimeException("Refused insecure non-HTTPS update URL.")
                }
                val url = URL(currentUrl)
                val opened = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", AppConstants.userAgent(context))
                }
                val code = opened.responseCode
                if (code in 300..399) {
                    val loc = opened.getHeaderField("Location")
                    opened.disconnect()
                    if (loc.isNullOrBlank() || !loc.startsWith("https://", ignoreCase = true)) {
                        throw RuntimeException("Invalid or insecure redirect while downloading update.")
                    }
                    currentUrl = loc
                    redirects++
                    continue
                }
                conn = opened
                break
            }

            val activeConn = conn ?: throw RuntimeException("Too many redirects while downloading update.")
            val status = activeConn.responseCode
            if (status !in 200..299) {
                CrashLogger.recordAdminHttpError(
                    source = "GitHub APK Download",
                    httpCode = status,
                    detail = "Asset ${info.tagName} download failed",
                    context = context
                )
                throw RuntimeException("Download failed (HTTP $status).")
            }
            val total = activeConn.contentLengthLong.takeIf { it > 0L } ?: info.assetSizeBytes
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val frac = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else -1f
                        onProgress(frac, downloaded, total)
                    }
                    output.flush()
                }
            }

            if (tempFile.length() < 100_000L || (total > 0L && tempFile.length() != total)) {
                throw RuntimeException("Downloaded update APK appears incomplete.")
            }
            if (destFile.exists()) {
                runCatching { destFile.delete() }
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            committed = true
            onProgress(1f, destFile.length(), destFile.length())
        } finally {
            conn?.disconnect()
            if (!committed) {
                runCatching { tempFile.delete() }
            }
        }
    }

    fun showInstallReadyNotification(context: Context, info: ReleaseUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            nm.getNotificationChannel(UPDATE_NOTIF_CHANNEL_ID) == null
        ) {
            val channel = NotificationChannel(
                UPDATE_NOTIF_CHANNEL_ID,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when a new LumenScan update is ready to install"
            }
            nm.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE_INSTALL, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            UPDATE_READY_NOTIF_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, UPDATE_NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_scan)
            .setContentTitle("LumenScan ${info.tagName} ready")
            .setContentText("Tap to confirm and install the downloaded update.")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(UPDATE_READY_NOTIF_ID, notif) }
    }

    fun dismissInstallReadyNotification(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(UPDATE_READY_NOTIF_ID) }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        } else {
            Intent(
                Settings.ACTION_SECURITY_SETTINGS
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
    }

    //eng Verifies package name, non-downgrade versionCode, and signing certificate SHA-256.
    @Suppress("DEPRECATION")
    private fun verifyApkForInstall(context: Context, apkFile: File): ApkVerifyStatus {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
                ?: return ApkVerifyStatus.INVALID_PACKAGE
            if (archiveInfo.packageName != context.packageName) {
                return ApkVerifyStatus.INVALID_PACKAGE
            }

            val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                installedInfo.longVersionCode
            } else {
                installedInfo.versionCode.toLong()
            }
            val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode
            } else {
                archiveInfo.versionCode.toLong()
            }
            if (archiveCode < installedCode) {
                return ApkVerifyStatus.DOWNGRADE_BLOCKED
            }

            fun certSha256Set(info: android.content.pm.PackageInfo): Set<String> {
                val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
                } else {
                    info.signatures
                } ?: return emptySet()
                val md = java.security.MessageDigest.getInstance("SHA-256")
                return sigs.map { sig ->
                    md.reset()
                    md.digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
                }.toSet()
            }

            val installedCerts = certSha256Set(installedInfo)
            val archiveCerts = certSha256Set(archiveInfo)
            if (installedCerts.isNotEmpty() && installedCerts.intersect(archiveCerts).isNotEmpty()) {
                ApkVerifyStatus.VALID
            } else {
                ApkVerifyStatus.SIGNATURE_MISMATCH
            }
        }.getOrDefault(ApkVerifyStatus.INVALID_PACKAGE)
    }

    private fun verifyDownloadedApkMatchesInstalled(context: Context, apkFile: File): Boolean =
        verifyApkForInstall(context, apkFile) == ApkVerifyStatus.VALID

    fun launchApkInstallerWithStatus(context: Context, apkFile: File): ApkInstallResult {
        if (!apkFile.exists() || apkFile.length() < 100_000L) return ApkInstallResult.MISSING_FILE
        when (verifyApkForInstall(context, apkFile)) {
            ApkVerifyStatus.VALID -> Unit
            ApkVerifyStatus.DOWNGRADE_BLOCKED -> {
                runCatching { apkFile.delete() }
                return ApkInstallResult.DOWNGRADE_BLOCKED
            }
            ApkVerifyStatus.SIGNATURE_MISMATCH -> {
                runCatching { apkFile.delete() }
                return ApkInstallResult.SIGNATURE_MISMATCH
            }
            ApkVerifyStatus.INVALID_PACKAGE -> {
                runCatching { apkFile.delete() }
                return ApkInstallResult.INVALID_PACKAGE
            }
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            ApkInstallResult.LAUNCHED
        }.getOrDefault(ApkInstallResult.LAUNCH_FAILED)
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean =
        launchApkInstallerWithStatus(context, apkFile) == ApkInstallResult.LAUNCHED
}
