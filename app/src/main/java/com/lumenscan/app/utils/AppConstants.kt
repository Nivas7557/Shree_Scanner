package com.lumenscan.app.utils

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.lumenscan.app.R

/**
 * Centralized dynamic app identity & runtime metadata helpers.
 * Avoids hardcoding app names, package IDs, folders, or version strings across files.
 */
object AppConstants {
    const val DEFAULT_FALLBACK_NAME = "LumenScan"
    const val DEFAULT_DOC_PREFIX = "Scanned Document"
    const val ACTION_QUICK_SCAN = "com.lumenscan.app.ACTION_QUICK_SCAN"
    const val ACTION_BATCH_SCAN = "com.lumenscan.app.ACTION_BATCH_SCAN"
    const val ACTION_OPEN_IMPORTANT = "com.lumenscan.app.ACTION_OPEN_IMPORTANT"
    const val ACTION_QUICK_IMPORT = "com.lumenscan.app.ACTION_QUICK_IMPORT"

    fun appName(context: Context): String = runCatching {
        context.getString(R.string.app_name).ifBlank { DEFAULT_FALLBACK_NAME }
    }.getOrDefault(DEFAULT_FALLBACK_NAME)

    fun folderName(context: Context): String =
        appName(context).replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { DEFAULT_FALLBACK_NAME }

    fun versionName(context: Context): String =
        packageInfo(context)?.versionName?.takeIf { it.isNotBlank() } ?: "0.0.1"

    fun versionCode(context: Context): Long =
        packageInfo(context)?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 1L

    fun versionDisplay(context: Context): String =
        "v${versionName(context)} (Build ${versionCode(context)})"

    fun userAgent(context: Context): String =
        "${folderName(context)}-Android/${versionName(context)}"

    fun primaryAbi(): String =
        Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }

    private fun packageInfo(context: Context): PackageInfo? = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull()
}
