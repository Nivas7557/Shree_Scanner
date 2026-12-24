package com.lumenscan.app.utils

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
import com.lumenscan.app.MainActivity
import com.lumenscan.app.R
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.UpdateChannel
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
    const val EXTRA_OPEN_UPDATE_INSTALL = "extra_open_update_install"

    private val STABLE_REGEX = Regex("""^v?(\d+)\.0\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val BETA_REGEX = Regex("""^v?(\d+)\.b(\d+)\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val LEGACY_SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""", RegexOption.IGNORE_CASE)

    fun parseVersion(raw: String, prereleaseHint: Boolean? = null): ParsedReleaseVersion? {
        val clean = raw.trim().substringBefore('-').substringBefore(' ')
        if (clean.isEmpty()) return null

        BETA_REGEX.matchEntire(clean)?.let { m ->
            val stable = m.groupValues[1].toIntOrNull() ?: return null
            val beta = m.groupValues[2].toIntOrNull() ?: return null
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

        // Fallback for main CI builds (e.g. 0.9.1 -> runNumber 91) so first formal release upgrades cleanly
        LEGACY_SEMVER_REGEX.matchEntire(clean)?.let { m ->
            val major = m.groupValues[1].toIntOrNull() ?: return null
            val minor = m.groupValues[2].toIntOrNull() ?: return null
            val patch = m.groupValues[3].toIntOrNull() ?: return null
            val approxBuild = (major * 100) + (minor * 10) + patch
            return ParsedReleaseVersion(
                raw = clean.removePrefix("v").removePrefix("V"),
                stableNo = 0,
                isBeta = true,
                betaNo = 0,
                origBuildNo = approxBuild
            )
        }

        return null
    }

    /**
     * Strict channel-aware version comparison that prevents main build-number noise & duplicates:
     * - STABLE: accepts ONLY non-beta releases with remote.stableNo > local.stableNo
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

        return when (channel) {
            UpdateChannel.STABLE -> {
                !remote.isBeta && remote.stableNo > local.stableNo
            }

            UpdateChannel.BETA -> {
                when {
                    remote.stableNo > local.stableNo -> true
                    remote.stableNo < local.stableNo -> false
                    local.isBeta && remote.isBeta -> remote.betaNo > local.betaNo
                    local.isBeta && !remote.isBeta -> remote.origBuildNo >= local.origBuildNo
                    !local.isBeta && remote.isBeta -> remote.origBuildNo > local.origBuildNo
                    else -> false
                }
            }

            UpdateChannel.OFF -> false
        }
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
        if (ver.contains(".b", ignoreCase = true)) return true
        val parsed = parseVersion(ver) ?: return false
        return parsed.stableNo > 0 && parsed.isBeta
    }

    fun currentChannelLabel(context: Context): String {
        val raw = AppConstants.versionName(context)
        if (raw.contains(".b", ignoreCase = true)) return "Beta"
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
        runCatching {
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
                val isBeta = obj.optBoolean("prerelease", false) || tag.contains(".b", ignoreCase = true)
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
        }.getOrDefault(emptyList())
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
        val localParsed = parseVersion(localVersionName) ?: ParsedReleaseVersion(
            raw = localVersionName,
            stableNo = 0,
            isBeta = true,
            betaNo = 0,
            origBuildNo = AppConstants.versionCode(context).toInt()
        )

        try {
            val url = URL("https://api.github.com/repos/$repo/releases?per_page=20")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", AppConstants.userAgent(context))
            }
            val (code, body) = try {
                val c = conn.responseCode
                val stream = if (c in 200..299) conn.inputStream else conn.errorStream
                val b = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                c to b
            } finally {
                conn.disconnect()
            }

            if (code !in 200..299) {
                if (code != 404) {
                    CrashLogger.recordAdminHttpError(
                        source = "GitHub Releases Check",
                        httpCode = code,
                        detail = body,
                        context = context
                    )
                }
                return@withContext UpdateCheckOutcome.Error(
                    if (code == 404) "No releases published yet for $repo."
                    else "Update check failed (HTTP $code)."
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

                // Find best APK asset (prefer universal, then arm64, then any .apk)
                val assets = obj.optJSONArray("assets") ?: continue
                var bestUrl = ""
                var bestName = ""
                var bestSize = 0L
                var bestScore = -1
                for (a in 0 until assets.length()) {
                    val asset = assets.optJSONObject(a) ?: continue
                    val name = asset.optString("name")
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    val score = when {
                        name.contains("universal", ignoreCase = true) -> 3
                        name.contains("arm64", ignoreCase = true) -> 2
                        else -> 1
                    }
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

                // Skip user-dismissed release only on automatic startup checks
                if (!manualCheck && settings.skippedUpdateTag.equals(tag, ignoreCase = true)) continue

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

            // Pick the highest compatible release strictly
            val best = candidates.maxWithOrNull { a, b ->
                when {
                    a.parsed.stableNo != b.parsed.stableNo -> a.parsed.stableNo.compareTo(b.parsed.stableNo)
                    a.parsed.isBeta != b.parsed.isBeta -> if (a.parsed.isBeta) -1 else 1
                    a.parsed.betaNo != b.parsed.betaNo -> a.parsed.betaNo.compareTo(b.parsed.betaNo)
                    else -> a.parsed.origBuildNo.compareTo(b.parsed.origBuildNo)
                }
            }

            if (best != null) {
                UpdateCheckOutcome.Available(best)
            } else {
                UpdateCheckOutcome.UpToDate("v$localVersionName")
            }
        } catch (e: Exception) {
            UpdateCheckOutcome.Error(e.localizedMessage ?: "Network error while checking updates.")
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
        var currentUrl = info.downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null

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
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val frac = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else -1f
                        onProgress(frac, downloaded, total)
                    }
                }
            }

            if (destFile.length() < 100_000L) {
                destFile.delete()
                throw RuntimeException("Downloaded update APK appears incomplete.")
            }
            onProgress(1f, destFile.length(), destFile.length())
        } finally {
            conn?.disconnect()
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

    //eng Verifies that the downloaded update APK matches the installed package name and signing certificate SHA-256.
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkMatchesInstalled(context: Context, apkFile: File): Boolean {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
            if (archiveInfo.packageName != context.packageName) return false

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
            installedCerts.isNotEmpty() && installedCerts.intersect(archiveCerts).isNotEmpty()
        }.getOrDefault(false)
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() < 100_000L) return false
        //eng Block launching installer if package identity or signing certificate does not match the running app.
        if (!verifyDownloadedApkMatchesInstalled(context, apkFile)) {
            runCatching { apkFile.delete() }
            return false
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
            true
        }.getOrDefault(false)
    }
}
