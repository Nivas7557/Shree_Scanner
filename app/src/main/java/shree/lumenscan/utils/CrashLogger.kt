package shree.lumenscan.utils

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.FileProvider
import shree.lumenscan.R
import shree.lumenscan.model.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class CrashSeverity(val label: String) {
    FATAL("FATAL"),
    NON_FATAL("ERROR"),
    INFO("TEST")
}

data class CrashLogEntry(
    val id: String,
    val timestampMillis: Long,
    val severity: CrashSeverity,
    val exceptionType: String,
    val message: String,
    val threadName: String,
    val screenBreadcrumb: String,
    val appVersion: String,
    val deviceInfo: String,
    val memorySummary: String,
    val stackTrace: String
) {
    fun formattedTimestamp(): String =
        SimpleDateFormat("dd MMM yyyy · HH:mm:ss", Locale.US).format(Date(timestampMillis))

    fun toReportText(): String = buildString {
        appendLine("=== ${severity.label} REPORT ===")
        appendLine("Time:       ${formattedTimestamp()}")
        appendLine("App:        $appVersion")
        appendLine("Screen:     $screenBreadcrumb")
        appendLine("Thread:     $threadName")
        appendLine("Device:     $deviceInfo")
        appendLine("Memory:     $memorySummary")
        appendLine("Exception:  $exceptionType")
        if (message.isNotBlank()) appendLine("Message:    $message")
        appendLine("--- Stack Trace ---")
        appendLine(stackTrace.trim())
    }
}

data class DeviceDiagnostics(
    val appName: String,
    val packageName: String,
    val versionDisplay: String,
    val androidVersion: String,
    val deviceModel: String,
    val cpuAbi: String,
    val ramUsedBytes: Long,
    val ramMaxBytes: Long,
    val freeStorageBytes: Long,
    val totalStorageBytes: Long
)

/**
 * Lightweight, offline, zero-dependency crash & diagnostic logger.
 * Installs a global UncaughtExceptionHandler so fatal crashes (even on background threads)
 * are atomically persisted for inspection, copy, and sharing inside Settings.
 */
object CrashLogger {
    private const val MAX_LOGS = 25
    private const val LOGS_DIR = "crash_logs"
    private const val LOGS_FILE = "entries.json"
    private const val EMERGENCY_FATAL_FILE = "last_fatal.txt"
    private const val CRASH_PREFS = "lumenscan_crash_prefs"
    private const val KEY_LAST_PROMPTED_FATAL_ID = "last_prompted_fatal_id"
    private const val KEY_LAST_PROMPTED_ADMIN_ID = "last_prompted_admin_id"
    private const val KEY_LAST_INGESTED_EXIT_TS = "last_ingested_exit_ts"
    private const val KEY_REPORTED_FINGERPRINTS = "reported_error_fingerprints"
    private const val KEY_AUTO_WEBHOOK_TIMESTAMPS = "auto_webhook_timestamps"
    private const val DEDUP_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    private const val WEBHOOK_COOLDOWN_MS = 10L * 60L * 1000L
    private const val WEBHOOK_DAILY_LIMIT = 5
    private const val MAX_FINGERPRINTS = 100
    private const val MAX_STACK_CHARS = 12_000

    private val lock = Any()
    private val installed = AtomicBoolean(false)
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var currentBreadcrumb: String = "Launch"
    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!installed.compareAndSet(false, true)) return

        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            //eng Step 1: Write a tiny allocation-minimal plain-text record with fsync BEFORE JSON work so OOM crashes are never lost.
            writeEmergencyFatalFile(ctx, thread.name, throwable)
            //eng Step 2: Also try full structured JSON write synchronously.
            runCatching {
                writeEntryInternal(
                    context = ctx,
                    severity = CrashSeverity.FATAL,
                    threadName = thread.name,
                    throwable = throwable,
                    customTag = null,
                    syncWrite = true
                )
                // Remove emergency fallback only after structured JSON succeeded & synced.
                runCatching { emergencyFatalFile(ctx).delete() }
            }
            val prev = previousHandler
            if (prev != null) {
                prev.uncaughtException(thread, throwable)
            }
        }
    }

    private fun writeEmergencyFatalFile(context: Context, threadName: String, throwable: Throwable) {
        try {
            val file = emergencyFatalFile(context)
            val sb = StringBuilder(1024)
            sb.append(System.currentTimeMillis()).append('\n')
            sb.append(threadName.ifBlank { "unknown" }).append('\n')
            sb.append(currentBreadcrumb.ifBlank { "Unknown" }).append('\n')
            sb.append(throwable::class.java.simpleName.ifBlank { throwable::class.java.name }).append('\n')
            sb.append(throwable.message?.replace('\n', ' ')?.take(400).orEmpty()).append('\n')
            val trace = throwable.stackTrace
            val limit = minOf(trace.size, 40)
            for (i in 0 until limit) {
                sb.append("    at ").append(trace[i].toString()).append('\n')
            }
            val cause = throwable.cause
            if (cause != null && cause !== throwable) {
                sb.append("Caused by: ").append(cause::class.java.name)
                cause.message?.let { sb.append(": ").append(it.take(240)) }
                sb.append('\n')
                val cTrace = cause.stackTrace
                val cLimit = minOf(cTrace.size, 20)
                for (i in 0 until cLimit) {
                    sb.append("    at ").append(cTrace[i].toString()).append('\n')
                }
            }
            FileOutputStream(file, false).use { fos ->
                fos.write(sb.toString().toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        } catch (_: Throwable) {
            // Never let emergency logger throw inside UncaughtExceptionHandler.
        }
    }

    fun setBreadcrumb(screen: String) {
        if (screen.isNotBlank()) {
            currentBreadcrumb = screen
        }
    }

    fun getBreadcrumb(): String = currentBreadcrumb

    fun recordNonFatal(
        context: Context? = appContext,
        tag: String,
        throwable: Throwable
    ) {
        val ctx = context?.applicationContext ?: return
        runCatching {
            writeEntryInternal(
                context = ctx,
                severity = CrashSeverity.NON_FATAL,
                threadName = Thread.currentThread().name,
                throwable = throwable,
                customTag = tag,
                syncWrite = false
            )
        }
    }

    fun recordNonFatal(
        tag: String,
        throwable: Throwable
    ) {
        recordNonFatal(appContext, tag, throwable)
    }

    fun recordTestLog(context: Context) {
        val sample = IllegalStateException(
            "Diagnostic test event generated from Settings (${AppConstants.versionDisplay(context)})."
        )
        writeEntryInternal(
            context = context.applicationContext,
            severity = CrashSeverity.INFO,
            threadName = Thread.currentThread().name,
            throwable = sample,
            customTag = "Diagnostics Self-Check",
            syncWrite = true
        )
    }

    fun recordTamperSecurityEvent(context: Context, report: AppIntegrityReport) {
        val summary = report.reasons.joinToString("; ").ifBlank { "Build seal verification failed" }
        val err = SecurityException(
            "$summary | pkg=${context.packageName} | live=${report.liveCertSha256.take(12)} | expected=${report.expectedCertSha256.take(12)}"
        )
        writeEntryInternal(
            context = context.applicationContext,
            severity = CrashSeverity.NON_FATAL,
            threadName = Thread.currentThread().name,
            throwable = err,
            customTag = "IntegrityGuard",
            syncWrite = true
        )
    }

    /**
     * Returns the newest FATAL crash once so the user can be prompted on the next app start
     * to send it to the GitHub Issues inbox. Subsequent launches will not repeat the same crash.
     */
    fun consumePendingFatalCrash(context: Context): CrashLogEntry? {
        ingestEmergencyAndHistoricalCrashes(context)
        val latestFatal = loadLogs(context).firstOrNull { it.severity == CrashSeverity.FATAL } ?: return null
        val prefs = context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val lastId = prefs.getString(KEY_LAST_PROMPTED_FATAL_ID, null)
        if (lastId == latestFatal.id) return null
        prefs.edit().putString(KEY_LAST_PROMPTED_FATAL_ID, latestFatal.id).apply()
        return latestFatal
    }

    /**
     * Imports any OOM-safe emergency plain-text fatal trace AND (on Android 11+) queries
     * ActivityManager.getHistoricalProcessExitReasons so native C++ crashes (SIGSEGV/SIGABRT),
     * ANRs, and Low-Memory Kills that bypass Java's UncaughtExceptionHandler appear in Crash Logs.
     */
    fun ingestEmergencyAndHistoricalCrashes(context: Context) {
        val ctx = context.applicationContext
        synchronized(lock) {
            // 1. Recover OOM-safe emergency plain-text crash file if JSON write failed mid-OOM.
            val emergency = emergencyFatalFile(ctx)
            if (emergency.exists() && emergency.length() > 0L) {
                runCatching {
                    val lines = emergency.readLines(Charsets.UTF_8)
                    val ts = lines.getOrNull(0)?.toLongOrNull() ?: emergency.lastModified()
                    val thread = lines.getOrNull(1)?.ifBlank { "unknown" } ?: "unknown"
                    val screen = lines.getOrNull(2)?.ifBlank { "Unknown" } ?: "Unknown"
                    val exName = lines.getOrNull(3)?.ifBlank { "FatalError" } ?: "FatalError"
                    val msg = lines.getOrNull(4).orEmpty()
                    val stack = if (lines.size > 5) lines.drop(5).joinToString("\n").take(MAX_STACK_CHARS) else exName
                    val entry = CrashLogEntry(
                        id = UUID.randomUUID().toString(),
                        timestampMillis = ts,
                        severity = CrashSeverity.FATAL,
                        exceptionType = "$exName (Recovered)",
                        message = msg,
                        threadName = thread,
                        screenBreadcrumb = screen,
                        appVersion = AppConstants.versionDisplay(ctx),
                        deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${AppConstants.primaryAbi()}",
                        memorySummary = "Recovered emergency trace",
                        stackTrace = stack
                    )
                    val updated = (listOf(entry) + loadLogsUnsafe(ctx)).take(MAX_LOGS)
                    writeLogsUnsafe(ctx, updated)
                }
                runCatching { emergency.delete() }
            }

            // 2. Android 11+ (API 30+) historical process exit reasons (native crashes, ANR, LMK kills).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val prefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                    val lastTs = prefs.getLong(KEY_LAST_INGESTED_EXIT_TS, 0L)
                    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
                    val reasons = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
                    if (reasons.isNullOrEmpty()) return@runCatching

                    val existingLogs = loadLogsUnsafe(ctx).toMutableList()
                    var newestTs = lastTs
                    val newEntries = mutableListOf<CrashLogEntry>()

                    for (info in reasons.sortedBy { it.timestamp }) {
                        if (info.timestamp <= lastTs) continue
                        if (info.timestamp > newestTs) newestTs = info.timestamp

                        val reason = info.reason
                        val isRelevant = reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                            reason == ApplicationExitInfo.REASON_ANR ||
                            reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                            reason == ApplicationExitInfo.REASON_CRASH
                        if (!isRelevant) continue

                        // Skip Java REASON_CRASH if our UncaughtExceptionHandler already logged a FATAL within 5s.
                        if (reason == ApplicationExitInfo.REASON_CRASH &&
                            existingLogs.any {
                                it.severity == CrashSeverity.FATAL && kotlin.math.abs(it.timestampMillis - info.timestamp) < 5_000L
                            }
                        ) {
                            continue
                        }

                        val reasonLabel = when (reason) {
                            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native C++ Crash (SIGABRT/SIGSEGV)"
                            ApplicationExitInfo.REASON_ANR -> "App Not Responding (ANR)"
                            ApplicationExitInfo.REASON_LOW_MEMORY -> "Killed by Android (Out of Memory / LMK)"
                            ApplicationExitInfo.REASON_CRASH -> "Unhandled Process Crash"
                            else -> "Unexpected Exit ($reason)"
                        }

                        val traceSnippet = runCatching {
                            info.traceInputStream?.use { stream ->
                                val buf = ByteArray(10_240)
                                val read = stream.read(buf)
                                if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
                            }.orEmpty()
                        }.getOrDefault("")

                        val pssMb = (info.pss / 1024L).coerceAtLeast(0L)
                        val rssMb = (info.rss / 1024L).coerceAtLeast(0L)
                        val desc = info.description?.trim().orEmpty()
                        val fullDetail = buildString {
                            appendLine("Exit Reason: $reasonLabel (code=$reason, status=${info.status})")
                            appendLine("Process:     ${info.processName}")
                            appendLine("PSS / RSS:   $pssMb MB / $rssMb MB")
                            if (desc.isNotBlank()) appendLine("Description: $desc")
                            if (traceSnippet.isNotBlank()) {
                                appendLine("--- System Trace / Tombstone ---")
                                appendLine(traceSnippet.trim())
                            }
                        }.take(MAX_STACK_CHARS)

                        newEntries.add(
                            CrashLogEntry(
                                id = UUID.randomUUID().toString(),
                                timestampMillis = info.timestamp,
                                severity = CrashSeverity.FATAL,
                                exceptionType = reasonLabel,
                                message = desc.ifBlank { "Captured by Android ProcessExitInfo (PSS ${pssMb} MB / RSS ${rssMb} MB)" },
                                threadName = info.processName.ifBlank { "native/system" },
                                screenBreadcrumb = "Previous Session",
                                appVersion = AppConstants.versionDisplay(ctx),
                                deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${AppConstants.primaryAbi()}",
                                memorySummary = "PSS ${pssMb} MB · RSS ${rssMb} MB",
                                stackTrace = fullDetail
                            )
                        )
                    }

                    if (newEntries.isNotEmpty()) {
                        val merged = (newEntries.sortedByDescending { it.timestampMillis } + existingLogs).take(MAX_LOGS)
                        writeLogsUnsafe(ctx, merged)
                    }
                    if (newestTs > lastTs) {
                        prefs.edit().putLong(KEY_LAST_INGESTED_EXIT_TS, newestTs).apply()
                    }
                }
            }
        }
    }

    /**
     * Captures HTTP / API / Admin errors (e.g. HTTP 402, 403, 429, 5xx) with strict per-device
     * fingerprint deduplication (7-day window + per-device rate limit) so the same user never
     * floods local logs, popups, or the GitHub inbox.
     */
    fun recordAdminHttpError(
        source: String,
        httpCode: Int,
        detail: String = "",
        context: Context? = appContext
    ): Boolean {
        val ctx = context?.applicationContext ?: return false
        val version = AppConstants.versionName(ctx)
        val cleanSource = source.trim().ifBlank { "Service" }
        val fingerprint = "${cleanSource.uppercase(Locale.US)}_${httpCode}_$version"
        val now = System.currentTimeMillis()

        val shouldCapture = synchronized(lock) {
            val prefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            val map = runCatching {
                JSONObject(prefs.getString(KEY_REPORTED_FINGERPRINTS, "{}") ?: "{}")
            }.getOrDefault(JSONObject())

            val prevTs = map.optLong(fingerprint, 0L)
            if (prevTs > 0L && (now - prevTs) < DEDUP_WINDOW_MS) {
                return@synchronized false
            }

            // Prune expired or overflowing fingerprints before saving
            val updatedMap = JSONObject()
            val keys = map.keys()
            val activePairs = mutableListOf<Pair<String, Long>>()
            while (keys.hasNext()) {
                val k = keys.next()
                val ts = map.optLong(k, 0L)
                if (now - ts < DEDUP_WINDOW_MS) {
                    activePairs.add(k to ts)
                }
            }
            activePairs.sortedByDescending { it.second }.take(MAX_FINGERPRINTS - 1).forEach { (k, ts) ->
                updatedMap.put(k, ts)
            }
            updatedMap.put(fingerprint, now)
            prefs.edit().putString(KEY_REPORTED_FINGERPRINTS, updatedMap.toString()).apply()
            true
        }

        if (!shouldCapture) return false

        val cleanDetail = detail.replace(Regex("\\s+"), " ").trim().take(240)
        val err = RuntimeException(
            buildString {
                append("[$cleanSource] HTTP $httpCode")
                if (cleanDetail.isNotBlank()) append(": $cleanDetail")
            }
        )
        writeEntryInternal(
            context = ctx,
            severity = CrashSeverity.NON_FATAL,
            threadName = Thread.currentThread().name,
            throwable = err,
            customTag = "HTTP $httpCode · $cleanSource",
            syncWrite = true
        )

        if (allowAutoWebhook(ctx, now)) {
            val title = "[HTTP $httpCode] $cleanSource (${AppConstants.versionDisplay(ctx)})"
            val body = buildString {
                appendLine("Source: $cleanSource")
                appendLine("HTTP Status: $httpCode")
                appendLine("Screen: $currentBreadcrumb")
                if (cleanDetail.isNotBlank()) appendLine("Detail: $cleanDetail")
            }
            sendWebhookReportAsync(
                context = ctx,
                eventType = "admin_http_error",
                title = title,
                details = body
            )
        }
        return true
    }

    /**
     * Returns a newly captured deduplicated HTTP / Admin error once so the user can report it
     * to GitHub without repeated popups.
     */
    fun consumePendingAdminError(context: Context): CrashLogEntry? {
        val latestAdmin = loadLogs(context).firstOrNull {
            it.severity == CrashSeverity.NON_FATAL && it.exceptionType.startsWith("HTTP ")
        } ?: return null
        val prefs = context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val lastId = prefs.getString(KEY_LAST_PROMPTED_ADMIN_ID, null)
        if (lastId == latestAdmin.id) return null
        prefs.edit().putString(KEY_LAST_PROMPTED_ADMIN_ID, latestAdmin.id).apply()
        return latestAdmin
    }

    private fun allowAutoWebhook(context: Context, now: Long): Boolean = synchronized(lock) {
        val prefs = context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val arr = runCatching {
            JSONArray(prefs.getString(KEY_AUTO_WEBHOOK_TIMESTAMPS, "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        val recent = mutableListOf<Long>()
        val dayAgo = now - (24L * 60L * 60L * 1000L)
        for (i in 0 until arr.length()) {
            val ts = arr.optLong(i, 0L)
            if (ts > dayAgo) recent.add(ts)
        }
        val lastTs = recent.maxOrNull() ?: 0L
        if (now - lastTs < WEBHOOK_COOLDOWN_MS || recent.size >= WEBHOOK_DAILY_LIMIT) {
            return@synchronized false
        }
        recent.add(now)
        val nextArr = JSONArray().apply { recent.forEach { put(it) } }
        prefs.edit().putString(KEY_AUTO_WEBHOOK_TIMESTAMPS, nextArr.toString()).apply()
        true
    }

    fun loadLogs(context: Context): List<CrashLogEntry> {
        ingestEmergencyAndHistoricalCrashes(context)
        return synchronized(lock) {
            val file = logsFile(context)
            if (!file.exists()) return emptyList()
            runCatching {
                val arr = JSONArray(file.readText())
                (0 until arr.length()).mapNotNull { idx -> parseEntry(arr.optJSONObject(idx)) }
                    .sortedByDescending { it.timestampMillis }
            }.getOrDefault(emptyList())
        }
    }

    fun deleteLog(context: Context, id: String): List<CrashLogEntry> = synchronized(lock) {
        val remaining = loadLogsUnsafe(context).filterNot { it.id == id }
        writeLogsUnsafe(context, remaining)
        remaining
    }

    fun clearAll(context: Context) = synchronized(lock) {
        val dir = logsDir(context)
        if (dir.exists()) {
            runCatching { logsFile(context).delete() }
            dir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".txt") || f.name.endsWith(".tmp")) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    fun calculateLogBytes(context: Context): Long = synchronized(lock) {
        val file = logsFile(context)
        if (file.exists()) file.length() else 0L
    }

    fun buildCombinedReport(context: Context, logs: List<CrashLogEntry>): String {
        val diag = collectDiagnostics(context)
        return buildString {
            appendLine("${diag.appName} Diagnostics & Crash Log")
            appendLine("Generated: ${SimpleDateFormat("dd MMM yyyy · HH:mm:ss z", Locale.US).format(Date())}")
            appendLine("Package:   ${diag.packageName}")
            appendLine("Version:   ${diag.versionDisplay}")
            appendLine("Device:    ${diag.deviceModel}")
            appendLine("Android:   ${diag.androidVersion} · ABI: ${diag.cpuAbi}")
            appendLine("Device RAM: ${PdfUtils.formatBytes(diag.ramUsedBytes)} / ${PdfUtils.formatBytes(diag.ramMaxBytes)}")
            appendLine("Storage:   ${PdfUtils.formatBytes(diag.freeStorageBytes)} free of ${PdfUtils.formatBytes(diag.totalStorageBytes)}")
            appendLine("Log Count: ${logs.size}")
            appendLine()
            if (logs.isEmpty()) {
                appendLine("No crash or error logs recorded.")
            } else {
                logs.forEach { entry ->
                    appendLine(entry.toReportText())
                    appendLine()
                }
            }
        }
    }

    fun createShareReportIntent(context: Context, logs: List<CrashLogEntry>): Intent? = runCatching {
        val reportText = buildCombinedReport(context, logs)
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(outDir, "${AppConstants.folderName(context)}_CrashLog_$stamp.txt")
        outFile.writeText(reportText)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${AppConstants.appName(context)} Crash Log")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }.getOrNull()

    /**
     * Copies the full report to clipboard and opens a pre-filled GitHub Issue form
     * on the creator's repository so no secret GitHub PAT is ever bundled in the APK.
     */
    fun buildGitHubIssueIntent(
        context: Context,
        settings: AppSettings,
        title: String,
        body: String,
        labels: String = "bug,crash-report"
    ): Intent? {
        val repo = AppUpdateManager.resolveRepoSlug(context, settings)
        if (!repo.contains('/')) return null

        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("LumenScan Report", body))
        }

        val encTitle = URLEncoder.encode(title.take(120), "UTF-8")
        // GitHub URL query strings stay reliable under ~6 KB; full report is also on clipboard
        val trimmedBody = if (body.length > 3200) {
            body.take(3200) + "\n\n...(truncated for URL length — full report copied to clipboard, paste if needed)"
        } else {
            body
        }
        val encBody = URLEncoder.encode(trimmedBody, "UTF-8")
        val encLabels = URLEncoder.encode(labels, "UTF-8")
        val url = "https://github.com/$repo/issues/new?title=$encTitle&body=$encBody&labels=$encLabels"

        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Optional serverless webhook delivery for builds compiled with REPORT_WEBHOOK_URL CI secret
     * (e.g., Cloudflare Worker / Pipedream forwarding crash or tamper alerts to GitHub Issues).
     */
    //eng Respect user privacy: auto-webhook sends diagnostics only when explicitly opted in via AppPreferences.
    fun sendWebhookReportAsync(
        context: Context,
        eventType: String,
        title: String,
        details: String
    ) {
        if (!AppPreferences.isAutoCrashWebhookEnabled(context)) return
        val webhookUrl = runCatching {
            context.getString(R.string.report_webhook_url).trim()
        }.getOrDefault("")
        if (!webhookUrl.startsWith("https://", ignoreCase = true)) return

        val diag = collectDiagnostics(context)
        val payload = JSONObject().apply {
            put("event", eventType)
            put("title", title)
            put("appName", diag.appName)
            put("packageName", diag.packageName)
            put("version", diag.versionDisplay)
            put("device", diag.deviceModel)
            put("android", diag.androidVersion)
            put("abi", diag.cpuAbi)
            put("details", details.take(12_000))
        }.toString()

        Thread {
            runCatching {
                val conn = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                try {
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    conn.responseCode
                } finally {
                    conn.disconnect()
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun collectDiagnostics(context: Context): DeviceDiagnostics {
        val rt = Runtime.getRuntime()
        val heapUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val heapMax = rt.maxMemory().coerceAtLeast(heapUsed)
        val (freeBytes, totalBytes) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(0L to 0L)

        //eng Report actual device RAM usage from ActivityManager.MemoryInfo when available; fall back to JVM heap metrics.
        val memInfo = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        }.getOrNull()
        val sysSummary = if (memInfo != null && memInfo.totalMem > 0L) {
            val used = (memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L)
            used to memInfo.totalMem
        } else {
            heapUsed to heapMax
        }

        return DeviceDiagnostics(
            appName = AppConstants.appName(context),
            packageName = context.packageName,
            versionDisplay = AppConstants.versionDisplay(context),
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "?"} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER.orEmpty().trim()} ${Build.MODEL.orEmpty().trim()}".trim().ifBlank { "Android Device" },
            cpuAbi = AppConstants.primaryAbi(),
            ramUsedBytes = sysSummary.first,
            ramMaxBytes = sysSummary.second,
            freeStorageBytes = freeBytes,
            totalStorageBytes = totalBytes
        )
    }

    private fun writeEntryInternal(
        context: Context,
        severity: CrashSeverity,
        threadName: String,
        throwable: Throwable,
        customTag: String?,
        @Suppress("UNUSED_PARAMETER") syncWrite: Boolean
    ) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stack = sw.toString().take(MAX_STACK_CHARS)

        val rt = Runtime.getRuntime()
        val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
        val maxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(1L)

        val exName = throwable::class.java.simpleName.ifBlank { throwable::class.java.name }
        val fullType = if (!customTag.isNullOrBlank()) "$customTag · $exName" else exName

        val entry = CrashLogEntry(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            severity = severity,
            exceptionType = fullType,
            message = throwable.localizedMessage?.take(400).orEmpty(),
            threadName = threadName.ifBlank { "unknown" },
            screenBreadcrumb = currentBreadcrumb,
            appVersion = AppConstants.versionDisplay(context),
            deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${AppConstants.primaryAbi()}",
            memorySummary = "$usedMb MB / $maxMb MB heap",
            stackTrace = stack
        )

        synchronized(lock) {
            val updated = (listOf(entry) + loadLogsUnsafe(context)).take(MAX_LOGS)
            writeLogsUnsafe(context, updated)
        }
    }

    private fun logsDir(context: Context): File =
        File(context.filesDir, LOGS_DIR).apply { mkdirs() }

    private fun logsFile(context: Context): File =
        File(logsDir(context), LOGS_FILE)

    private fun emergencyFatalFile(context: Context): File =
        File(logsDir(context), EMERGENCY_FATAL_FILE)

    private fun loadLogsUnsafe(context: Context): List<CrashLogEntry> {
        val file = logsFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { idx -> parseEntry(arr.optJSONObject(idx)) }
        }.getOrDefault(emptyList())
    }

    private fun writeLogsUnsafe(context: Context, entries: List<CrashLogEntry>) {
        val dir = logsDir(context)
        val target = logsFile(context)
        val tmp = File(dir, "$LOGS_FILE.tmp")
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ts", e.timestampMillis)
                    put("sev", e.severity.name)
                    put("type", e.exceptionType)
                    put("msg", e.message)
                    put("thread", e.threadName)
                    put("screen", e.screenBreadcrumb)
                    put("ver", e.appVersion)
                    put("dev", e.deviceInfo)
                    put("mem", e.memorySummary)
                    put("stack", e.stackTrace)
                }
            )
        }
        runCatching {
            val bytes = arr.toString().toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp, false).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmp.renameTo(target)) {
                FileOutputStream(target, false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                tmp.delete()
            }
        }
    }

    private fun parseEntry(obj: JSONObject?): CrashLogEntry? {
        if (obj == null) return null
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val sev = runCatching { CrashSeverity.valueOf(obj.optString("sev", CrashSeverity.FATAL.name)) }
            .getOrDefault(CrashSeverity.FATAL)
        return CrashLogEntry(
            id = id,
            timestampMillis = obj.optLong("ts", System.currentTimeMillis()),
            severity = sev,
            exceptionType = obj.optString("type", "Exception"),
            message = obj.optString("msg", ""),
            threadName = obj.optString("thread", "unknown"),
            screenBreadcrumb = obj.optString("screen", "Unknown"),
            appVersion = obj.optString("ver", "unknown"),
            deviceInfo = obj.optString("dev", "unknown"),
            memorySummary = obj.optString("mem", ""),
            stackTrace = obj.optString("stack", "")
        )
    }
}
