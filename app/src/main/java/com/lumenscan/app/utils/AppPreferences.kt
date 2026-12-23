package com.lumenscan.app.utils

import android.content.Context
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.model.GlossThemeStyle
import com.lumenscan.app.model.LinkedImportFolder
import com.lumenscan.app.model.PageMarginOption
import com.lumenscan.app.model.PageOrientationOption
import com.lumenscan.app.model.PageSetupConfig
import com.lumenscan.app.model.PageSizeOption
import com.lumenscan.app.model.PdfQuality
import com.lumenscan.app.model.UpdateChannel

// Persists user preferences in SharedPreferences across app restarts
object AppPreferences {
    private const val PREFS_NAME = "lumenscan_prefs"

    fun load(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val glossThemeStyle = runCatching {
            GlossThemeStyle.valueOf(prefs.getString("glossThemeStyle", GlossThemeStyle.ROYAL_AMETHYST.name) ?: GlossThemeStyle.ROYAL_AMETHYST.name)
        }.getOrDefault(GlossThemeStyle.ROYAL_AMETHYST)
        val filter = runCatching {
            FilterMode.valueOf(prefs.getString("defaultFilter", FilterMode.PRINTER.name) ?: FilterMode.PRINTER.name)
        }.getOrDefault(FilterMode.PRINTER)
        val quality = runCatching {
            PdfQuality.valueOf(prefs.getString("defaultQuality", PdfQuality.HIGH.name) ?: PdfQuality.HIGH.name)
        }.getOrDefault(PdfQuality.HIGH)
        val pageSize = runCatching {
            PageSizeOption.valueOf(prefs.getString("pageSize", PageSizeOption.A4.name) ?: PageSizeOption.A4.name)
        }.getOrDefault(PageSizeOption.A4)
        val orientation = runCatching {
            PageOrientationOption.valueOf(prefs.getString("pageOrientation", PageOrientationOption.AUTO.name) ?: PageOrientationOption.AUTO.name)
        }.getOrDefault(PageOrientationOption.AUTO)
        val margin = runCatching {
            PageMarginOption.valueOf(prefs.getString("pageMargin", PageMarginOption.NARROW.name) ?: PageMarginOption.NARROW.name)
        }.getOrDefault(PageMarginOption.NARROW)

        val groupsInitialized = prefs.getBoolean("groupsInitialized", false)
        val customFolders = if (!groupsInitialized) {
            prefs.edit()
                .putBoolean("groupsInitialized", true)
                .putString("customFolders", "[\"Imports\"]")
                .apply()
            listOf("Imports")
        } else {
            runCatching {
                val raw = prefs.getString("customFolders", "[]") ?: "[]"
                val arr = org.json.JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i).trim().takeIf { it.isNotEmpty() && !DocumentFolders.isSystemTab(it) }
                }
            }.getOrDefault(emptyList())
        }

        val linkedFolders = runCatching {
            val raw = prefs.getString("linkedFolders", "[]") ?: "[]"
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val uri = obj.optString("uri").trim()
                val name = obj.optString("name").trim()
                if (uri.isEmpty()) null
                else LinkedImportFolder(
                    treeUri = uri,
                    displayName = name.ifEmpty { "Linked Folder" },
                    addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                )
            }
        }.getOrDefault(emptyList())

        val hiddenAutoFolders = runCatching {
            val raw = prefs.getString("hiddenAutoFolders", "[]") ?: "[]"
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().takeIf { it.isNotEmpty() } }
        }.getOrDefault(emptyList())

        val importedSourceKeys = runCatching {
            val raw = prefs.getString("importedSourceKeys", "[]") ?: "[]"
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().takeIf { it.isNotEmpty() } }.toSet()
        }.getOrDefault(emptySet())

        return AppSettings(
            darkTheme = prefs.getBoolean("darkTheme", false),
            gradientThemesEnabled = prefs.getBoolean("gradientThemesEnabled", true),
            glossThemeStyle = glossThemeStyle,
            defaultFilter = filter,
            defaultQuality = quality,
            flatbedDewarp = prefs.getBoolean("flatbedDewarp", true),
            autoDetectEdges = prefs.getBoolean("autoDetectEdges", false),
            magnetSnapEnabled = prefs.getBoolean("magnetSnapEnabled", true),
            defaultDocPrefix = prefs.getString("defaultDocPrefix", "Scanned Document") ?: "Scanned Document",
            defaultWatermark = prefs.getString("defaultWatermark", "") ?: "",
            pageSetup = PageSetupConfig(
                pageSize = pageSize,
                orientation = orientation,
                margin = margin
            ),
            customFolders = customFolders,
            linkedFolders = linkedFolders,
            hiddenAutoFolders = hiddenAutoFolders,
            importedSourceKeys = importedSourceKeys,
            binValidityDays = prefs.getInt("binValidityDays", 30),
            libraryGridView = prefs.getBoolean("libraryGridView", false),
            importantLockEnabled = prefs.getBoolean("importantLockEnabled", false),
            captureResolutionId = prefs.getString("captureResolutionId", "") ?: "",
            savedGoogleDriveEmail = prefs.getString("savedGoogleDriveEmail", "") ?: "",
            customSaveTreeUri = prefs.getString("customSaveTreeUri", "") ?: "",
            customSaveFolderLabel = prefs.getString("customSaveFolderLabel", "") ?: "",
            expiryRemindersEnabled = prefs.getBoolean("expiryRemindersEnabled", false),
            updateChannel = runCatching {
                UpdateChannel.valueOf(prefs.getString("updateChannel", UpdateChannel.STABLE.name) ?: UpdateChannel.STABLE.name)
            }.getOrDefault(UpdateChannel.STABLE),
            skippedUpdateTag = prefs.getString("skippedUpdateTag", "") ?: "",
            updateRepoSlug = prefs.getString("updateRepoSlug", "") ?: ""
        )
    }

    fun save(context: Context, settings: AppSettings) {
        val foldersJson = org.json.JSONArray().apply {
            settings.customFolders.forEach { put(it) }
        }.toString()
        val linkedJson = org.json.JSONArray().apply {
            settings.linkedFolders.forEach { folder ->
                put(
                    org.json.JSONObject().apply {
                        put("uri", folder.treeUri)
                        put("name", folder.displayName)
                        put("addedAt", folder.addedAt)
                    }
                )
            }
        }.toString()
        val hiddenJson = org.json.JSONArray().apply {
            settings.hiddenAutoFolders.forEach { put(it) }
        }.toString()
        // Cap stored duplicate signatures to the most recent 1500 entries to keep prefs tiny
        val importedJson = org.json.JSONArray().apply {
            settings.importedSourceKeys.toList().takeLast(1500).forEach { put(it) }
        }.toString()

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("darkTheme", settings.darkTheme)
            .putBoolean("gradientThemesEnabled", settings.gradientThemesEnabled)
            .putString("glossThemeStyle", settings.glossThemeStyle.name)
            .putString("defaultFilter", settings.defaultFilter.name)
            .putString("defaultQuality", settings.defaultQuality.name)
            .putBoolean("flatbedDewarp", settings.flatbedDewarp)
            .putBoolean("autoDetectEdges", settings.autoDetectEdges)
            .putBoolean("magnetSnapEnabled", settings.magnetSnapEnabled)
            .putString("defaultDocPrefix", settings.defaultDocPrefix)
            .putString("defaultWatermark", settings.defaultWatermark)
            .putString("pageSize", settings.pageSetup.pageSize.name)
            .putString("pageOrientation", settings.pageSetup.orientation.name)
            .putString("pageMargin", settings.pageSetup.margin.name)
            .putString("customFolders", foldersJson)
            .putString("linkedFolders", linkedJson)
            .putString("hiddenAutoFolders", hiddenJson)
            .putString("importedSourceKeys", importedJson)
            .putInt("binValidityDays", settings.binValidityDays)
            .putBoolean("libraryGridView", settings.libraryGridView)
            .putBoolean("importantLockEnabled", settings.importantLockEnabled)
            .putString("captureResolutionId", settings.captureResolutionId)
            .putString("savedGoogleDriveEmail", settings.savedGoogleDriveEmail)
            .putString("customSaveTreeUri", settings.customSaveTreeUri)
            .putString("customSaveFolderLabel", settings.customSaveFolderLabel)
            .putBoolean("expiryRemindersEnabled", settings.expiryRemindersEnabled)
            .putString("updateChannel", settings.updateChannel.name)
            .putString("skippedUpdateTag", settings.skippedUpdateTag)
            .putString("updateRepoSlug", settings.updateRepoSlug)
            .apply()
    }

    private const val THIRTY_DAYS_MS = 30L * 24L * 60L * 60L * 1000L

    fun hasSeenQuickStartGuide(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("hasSeenQuickStartGuide", false)
    }

    fun setQuickStartGuideSeen(context: Context, seen: Boolean = true) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("hasSeenQuickStartGuide", seen)
            .apply()
    }

    fun shouldShowChangelogOnSettingsOpen(context: Context): Boolean {
        val currentVersion = AppConstants.versionName(context)
        val seenVersion = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("lastSeenChangelogVersion", "")
            .orEmpty()
        return seenVersion != currentVersion
    }

    fun shouldIncludeAuthorNote(context: Context): Boolean {
        if (AppUpdateManager.isBetaBuild(context)) return false
        val currentVersion = AppConstants.versionName(context)
        val seenStable = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("lastSeenAuthorNoteVersion", "")
            .orEmpty()
        return seenStable != currentVersion
    }

    fun markReleaseNotesSeen(context: Context) {
        val currentVersion = AppConstants.versionName(context)
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("lastSeenChangelogVersion", currentVersion)
        if (!AppUpdateManager.isBetaBuild(context)) {
            editor.putString("lastSeenAuthorNoteVersion", currentVersion)
        }
        editor.apply()
    }

    /** Records first install timestamp once so auto-hints gracefully retire after 30 days (1+ month veteran users). */
    fun ensureInstallTimestamp(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getLong("firstInstallMillis", 0L)
        if (existing > 0L) return existing
        val now = System.currentTimeMillis()
        prefs.edit().putLong("firstInstallMillis", now).apply()
        return now
    }

    /** True during the first 30 days; after 1+ month, auto-hints pause and hints show only on manual bulb tap. */
    fun isAutoHintEligible(context: Context): Boolean {
        val firstInstall = ensureInstallTimestamp(context)
        return (System.currentTimeMillis() - firstInstall) < THIRTY_DAYS_MS
    }

    fun currentDayKey(): String {
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
    }

    fun getLastAutoHintDay(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("lastAutoHintDay", "") ?: ""
    }

    fun setLastAutoHintDay(context: Context, dayKey: String = currentDayKey()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("lastAutoHintDay", dayKey)
            .apply()
    }

    /** Cycles through all tips for a specific tab/screen one by one without repeating back-to-back. */
    fun nextTipIndexForContext(context: Context, contextKey: String, poolSize: Int): Int {
        if (poolSize <= 0) return 0
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "hint_idx_$contextKey"
        val prev = prefs.getInt(key, -1)
        val next = (prev + 1) % poolSize
        prefs.edit().putInt(key, next).apply()
        return next
    }

    /** Resets Quick Start Guide & daily hint timers so tips replay cleanly. */
    fun resetHintsAndGuide(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.putBoolean("hasSeenQuickStartGuide", false)
        editor.putLong("firstInstallMillis", System.currentTimeMillis())
        editor.remove("lastAutoHintDay")
        prefs.all.keys.filter { it.startsWith("hint_idx_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Resets visual/scan/export preferences to factory defaults while preserving saved documents & groups. */
    fun resetPreferencesPreservingLibrary(current: AppSettings): AppSettings =
        AppSettings(
            customFolders = current.customFolders,
            linkedFolders = current.linkedFolders,
            hiddenAutoFolders = current.hiddenAutoFolders,
            importedSourceKeys = current.importedSourceKeys,
            savedGoogleDriveEmail = current.savedGoogleDriveEmail,
            importantLockEnabled = current.importantLockEnabled
        )
}
