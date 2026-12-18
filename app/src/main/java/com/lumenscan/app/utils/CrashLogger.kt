package com.lumenscan.app.utils

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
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
            runCatching {
                writeEntryInternal(
                    context = ctx,
                    severity = CrashSeverity.FATAL,
                    threadName = thread.name,
                    throwable = throwable,
                    customTag = null,
                    syncWrite = true
                )
            }
            val prev = previousHandler
            if (prev != null) {
                prev.uncaughtException(thread, throwable)
            }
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

    fun loadLogs(context: Context): List<CrashLogEntry> = synchronized(lock) {
        val file = logsFile(context)
        if (!file.exists()) return emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { idx -> parseEntry(arr.optJSONObject(idx)) }
                .sortedByDescending { it.timestampMillis }
        }.getOrDefault(emptyList())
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
            appendLine("Heap RAM:  ${PdfUtils.formatBytes(diag.ramUsedBytes)} / ${PdfUtils.formatBytes(diag.ramMaxBytes)}")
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

    fun collectDiagnostics(context: Context): DeviceDiagnostics {
        val rt = Runtime.getRuntime()
        val heapUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val heapMax = rt.maxMemory().coerceAtLeast(heapUsed)
        val (freeBytes, totalBytes) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(0L to 0L)

        val memInfo = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        }.getOrNull()
        val sysSummary = if (memInfo != null && memInfo.totalMem > 0L) {
            heapUsed to heapMax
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
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(arr.toString())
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
