package shree.lumenscan.utils

import android.content.Context
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.GlossThemeStyle
import shree.lumenscan.model.LinkedImportFolder
import shree.lumenscan.model.PageMarginOption
import shree.lumenscan.model.PageOrientationOption
import shree.lumenscan.model.PageSetupConfig
import shree.lumenscan.model.PageSizeOption
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.UpdateChannel

import java.util.concurrent.Executors

// Persists user preferences in SharedPreferences across app restarts
object AppPreferences {
    private const val PREFS_NAME = "lumenscan_prefs"
    private val saveExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LumenPrefsWriter").apply { isDaemon = true }
    }
    private val dayKeyFmt = ThreadLocal.withInitial {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    }

    fun load(context: Context): AppSettings {
        val defaults = AppDefaults.createDefaultSettings()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val glossThemeStyle = runCatching {
            GlossThemeStyle.valueOf(prefs.getString("glossThemeStyle", defaults.glossThemeStyle.name) ?: defaults.glossThemeStyle.name)
        }.getOrDefault(defaults.glossThemeStyle)
        val filter = runCatching {
            FilterMode.valueOf(prefs.getString("defaultFilter", defaults.defaultFilter.name) ?: defaults.defaultFilter.name)
        }.getOrDefault(defaults.defaultFilter)
        val quality = runCatching {
            PdfQuality.valueOf(prefs.getString("defaultQuality", defaults.defaultQuality.name) ?: defaults.defaultQuality.name)
        }.getOrDefault(defaults.defaultQuality)
        val pageSize = runCatching {
            PageSizeOption.valueOf(prefs.getString("pageSize", defaults.pageSetup.pageSize.name) ?: defaults.pageSetup.pageSize.name)
        }.getOrDefault(defaults.pageSetup.pageSize)
        val orientation = runCatching {
            PageOrientationOption.valueOf(prefs.getString("pageOrientation", defaults.pageSetup.orientation.name) ?: defaults.pageSetup.orientation.name)
        }.getOrDefault(defaults.pageSetup.orientation)
        val margin = runCatching {
            PageMarginOption.valueOf(prefs.getString("pageMargin", defaults.pageSetup.margin.name) ?: defaults.pageSetup.margin.name)
        }.getOrDefault(defaults.pageSetup.margin)

        val groupsInitialized = prefs.getBoolean("groupsInitialized", false)
        val customFolders = if (!groupsInitialized) {
            val initialFolders = defaults.customFolders
            val initialJson = org.json.JSONArray().apply { initialFolders.forEach { put(it) } }.toString()
            prefs.edit()
                .putBoolean("groupsInitialized", true)
                .putString("customFolders", initialJson)
                .apply()
            initialFolders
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

        val customThemes = if (prefs.contains("customThemes")) {
            runCatching {
                AppDefaults.deserializeCustomThemes(org.json.JSONArray(prefs.getString("customThemes", "[]") ?: "[]"))
            }.getOrDefault(defaults.customThemes)
        } else {
            defaults.customThemes
        }

        val savedSlot = prefs.getInt("activeCustomThemeSlot", defaults.activeCustomThemeSlot ?: -1)
        val activeCustomThemeSlot = savedSlot.takeIf { slot ->
            slot in 0 until shree.lumenscan.model.CustomThemePreset.MAX_SLOTS &&
                customThemes.any { it.slotIndex == slot }
        }

        return AppSettings(
            darkTheme = prefs.getBoolean("darkTheme", defaults.darkTheme),
            gradientThemesEnabled = prefs.getBoolean("gradientThemesEnabled", defaults.gradientThemesEnabled),
            glossThemeStyle = glossThemeStyle,
            defaultFilter = filter,
            defaultQuality = quality,
            flatbedDewarp = prefs.getBoolean("flatbedDewarp", defaults.flatbedDewarp),
            dewarpMode = runCatching {
                DewarpMode.valueOf(prefs.getString("dewarpMode", defaults.dewarpMode.name) ?: defaults.dewarpMode.name)
            }.getOrDefault(defaults.dewarpMode),
            autoDetectEdges = prefs.getBoolean("autoDetectEdges", defaults.autoDetectEdges),
            magnetSnapEnabled = prefs.getBoolean("magnetSnapEnabled", defaults.magnetSnapEnabled),
            defaultDocPrefix = prefs.getString("defaultDocPrefix", defaults.defaultDocPrefix) ?: defaults.defaultDocPrefix,
            defaultWatermark = prefs.getString("defaultWatermark", defaults.defaultWatermark) ?: defaults.defaultWatermark,
            pageSetup = PageSetupConfig(
                pageSize = pageSize,
                orientation = orientation,
                margin = margin
            ),
            customFolders = customFolders,
            linkedFolders = linkedFolders,
            hiddenAutoFolders = hiddenAutoFolders,
            importedSourceKeys = importedSourceKeys,
            binValidityDays = prefs.getInt("binValidityDays", defaults.binValidityDays),
            libraryGridView = prefs.getBoolean("libraryGridView", defaults.libraryGridView),
            importantLockEnabled = prefs.getBoolean("importantLockEnabled", defaults.importantLockEnabled),
            captureResolutionId = prefs.getString("captureResolutionId", defaults.captureResolutionId) ?: defaults.captureResolutionId,
            savedGoogleDriveEmail = prefs.getString("savedGoogleDriveEmail", "") ?: "",
            customSaveTreeUri = prefs.getString("customSaveTreeUri", "") ?: "",
            customSaveFolderLabel = prefs.getString("customSaveFolderLabel", "") ?: "",
            expiryRemindersEnabled = prefs.getBoolean("expiryRemindersEnabled", defaults.expiryRemindersEnabled),
            activeCustomThemeSlot = activeCustomThemeSlot,
            customThemes = customThemes,
            updateChannel = runCatching {
                UpdateChannel.valueOf(prefs.getString("updateChannel", defaults.updateChannel.name) ?: defaults.updateChannel.name)
            }.getOrDefault(defaults.updateChannel),
            skippedUpdateTag = prefs.getString("skippedUpdateTag", "") ?: "",
            updateRepoSlug = prefs.getString("updateRepoSlug", defaults.updateRepoSlug) ?: defaults.updateRepoSlug,
            aiBrainModelUrl = prefs.getString("aiBrainModelUrl", defaults.aiBrainModelUrl) ?: defaults.aiBrainModelUrl,
            aiBrainAutoUse = prefs.getBoolean("aiBrainAutoUse", defaults.aiBrainAutoUse)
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
            .putString("dewarpMode", settings.dewarpMode.name)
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
            .putInt("activeCustomThemeSlot", settings.activeCustomThemeSlot ?: -1)
            .putString("customThemes", AppDefaults.serializeCustomThemes(settings.customThemes).toString())
            .putString("updateChannel", settings.updateChannel.name)
            .putString("skippedUpdateTag", settings.skippedUpdateTag)
            .putString("updateRepoSlug", settings.updateRepoSlug)
            .putString("aiBrainModelUrl", settings.aiBrainModelUrl)
            .putBoolean("aiBrainAutoUse", settings.aiBrainAutoUse)
            .apply()
    }

    //eng Offload JSON serialization + SharedPreferences edit onto a single serialized background thread so toggles never hitch UI frames.
    fun saveAsync(context: Context, settings: AppSettings) {
        val appCtx = context.applicationContext ?: context
        saveExecutor.execute {
            runCatching { save(appCtx, settings) }
        }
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
        return dayKeyFmt.get()!!.format(java.util.Date())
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

    //eng Privacy-first opt-in toggle for optional automated webhook crash reporting (OFF by default).
    fun isAutoCrashWebhookEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("autoCrashWebhookEnabled", false)
    }

    fun setAutoCrashWebhookEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("autoCrashWebhookEnabled", enabled)
            .apply()
    }

    /** Resets visual/scan/export preferences to APK defaults (from app_defaults.txt) while preserving saved documents & groups. */
    fun resetPreferencesPreservingLibrary(current: AppSettings): AppSettings =
        AppDefaults.createDefaultSettings().copy(
            customFolders = current.customFolders,
            linkedFolders = current.linkedFolders,
            hiddenAutoFolders = current.hiddenAutoFolders,
            importedSourceKeys = current.importedSourceKeys,
            savedGoogleDriveEmail = current.savedGoogleDriveEmail,
            importantLockEnabled = current.importantLockEnabled,
            customThemes = current.customThemes
        )

    data class UpdateCheckMeta(
        val lastCheckAtMs: Long = 0L,
        val lastChannel: String = "",
        val lastRepo: String = "",
        val lastVersionName: String = "",
        val lastEtag: String = "",
        val snoozedTag: String = "",
        val snoozedUntilMs: Long = 0L,
        val cachedStatusText: String = ""
    )

    //eng Loads persisted release-check cooldown, ETag, and snooze timestamps to stop redundant startup polls.
    fun loadUpdateCheckMeta(context: Context): UpdateCheckMeta {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return UpdateCheckMeta(
            lastCheckAtMs = prefs.getLong("updateLastCheckAtMs", 0L),
            lastChannel = prefs.getString("updateLastChannel", "").orEmpty(),
            lastRepo = prefs.getString("updateLastRepo", "").orEmpty(),
            lastVersionName = prefs.getString("updateLastVersionName", "").orEmpty(),
            lastEtag = prefs.getString("updateLastEtag", "").orEmpty(),
            snoozedTag = prefs.getString("updateSnoozedTag", "").orEmpty(),
            snoozedUntilMs = prefs.getLong("updateSnoozedUntilMs", 0L),
            cachedStatusText = prefs.getString("updateCachedStatusText", "").orEmpty()
        )
    }

    fun recordUpdateCheckResult(
        context: Context,
        channel: String,
        repo: String,
        versionName: String,
        etag: String,
        statusText: String
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong("updateLastCheckAtMs", System.currentTimeMillis())
            .putString("updateLastChannel", channel)
            .putString("updateLastRepo", repo)
            .putString("updateLastVersionName", versionName)
            .putString("updateLastEtag", etag)
            .putString("updateCachedStatusText", statusText)
            .apply()
    }

    fun snoozeUpdateTag(context: Context, tag: String, durationMs: Long = 48L * 60L * 60L * 1000L) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("updateSnoozedTag", tag)
            .putLong("updateSnoozedUntilMs", System.currentTimeMillis() + durationMs)
            .apply()
    }

    fun clearUpdateSnooze(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove("updateSnoozedTag")
            .remove("updateSnoozedUntilMs")
            .apply()
    }

    fun isUpdateTagSnoozed(context: Context, tag: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val snoozedTag = prefs.getString("updateSnoozedTag", "").orEmpty()
        val until = prefs.getLong("updateSnoozedUntilMs", 0L)
        return snoozedTag.isNotBlank() &&
            snoozedTag.equals(tag, ignoreCase = true) &&
            System.currentTimeMillis() < until
    }
}
