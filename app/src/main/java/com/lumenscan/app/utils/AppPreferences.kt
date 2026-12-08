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

// Persists user preferences in SharedPreferences across app restarts
object AppPreferences {
    private const val PREFS_NAME = "lumenscan_prefs"

    fun load(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val glossThemeStyle = runCatching {
            GlossThemeStyle.valueOf(prefs.getString("glossThemeStyle", GlossThemeStyle.LIQUID_GLASS.name)!!)
        }.getOrDefault(GlossThemeStyle.LIQUID_GLASS)
        val filter = runCatching {
            FilterMode.valueOf(prefs.getString("defaultFilter", FilterMode.PRINTER.name)!!)
        }.getOrDefault(FilterMode.PRINTER)
        val quality = runCatching {
            PdfQuality.valueOf(prefs.getString("defaultQuality", PdfQuality.HIGH.name)!!)
        }.getOrDefault(PdfQuality.HIGH)
        val pageSize = runCatching {
            PageSizeOption.valueOf(prefs.getString("pageSize", PageSizeOption.A4.name)!!)
        }.getOrDefault(PageSizeOption.A4)
        val orientation = runCatching {
            PageOrientationOption.valueOf(prefs.getString("pageOrientation", PageOrientationOption.AUTO.name)!!)
        }.getOrDefault(PageOrientationOption.AUTO)
        val margin = runCatching {
            PageMarginOption.valueOf(prefs.getString("pageMargin", PageMarginOption.NARROW.name)!!)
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
            darkTheme = prefs.getBoolean("darkTheme", true),
            glossThemeStyle = glossThemeStyle,
            defaultFilter = filter,
            defaultQuality = quality,
            flatbedDewarp = prefs.getBoolean("flatbedDewarp", true),
            autoDetectEdges = prefs.getBoolean("autoDetectEdges", true),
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
            savedGoogleDriveEmail = prefs.getString("savedGoogleDriveEmail", "") ?: ""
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
            .apply()
    }

    fun hasSeenQuickStartGuide(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("hasSeenQuickStartGuide", false)
    }

    fun setQuickStartGuideSeen(context: Context, seen: Boolean = true) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("hasSeenQuickStartGuide", seen)
            .apply()
    }
}
