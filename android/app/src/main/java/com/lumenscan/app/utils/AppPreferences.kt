package com.lumenscan.app.utils

import android.content.Context
import com.lumenscan.app.model.AppSettings
import com.lumenscan.app.model.FilterMode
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

        return AppSettings(
            darkTheme = prefs.getBoolean("darkTheme", true),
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
            )
        )
    }

    fun save(context: Context, settings: AppSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("darkTheme", settings.darkTheme)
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
            .apply()
    }
}
