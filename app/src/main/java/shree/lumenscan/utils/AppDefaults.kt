package shree.lumenscan.utils

import shree.lumenscan.BuildConfig
import shree.lumenscan.model.AppSettings
import shree.lumenscan.model.CustomThemePreset
import shree.lumenscan.model.DewarpMode
import shree.lumenscan.model.DocumentFolders
import shree.lumenscan.model.FilterMode
import shree.lumenscan.model.GlossThemeStyle
import shree.lumenscan.model.PageMarginOption
import shree.lumenscan.model.PageOrientationOption
import shree.lumenscan.model.PageSetupConfig
import shree.lumenscan.model.PageSizeOption
import shree.lumenscan.model.PdfQuality
import shree.lumenscan.model.UpdateChannel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Resolves APK factory defaults compiled from root `app_defaults.txt` via BuildConfig.
 * Safe guards ensure invalid or blank text entries fall back cleanly without crashing.
 */
object AppDefaults {

    fun defaultGlossThemeStyle(): GlossThemeStyle =
        runCatching { GlossThemeStyle.valueOf(BuildConfig.DEFAULT_GLOSS_THEME_STYLE.trim().uppercase()) }
            .getOrDefault(GlossThemeStyle.ROYAL_AMETHYST)

    fun defaultFilterMode(): FilterMode =
        runCatching { FilterMode.valueOf(BuildConfig.DEFAULT_FILTER_MODE.trim().uppercase()) }
            .getOrDefault(FilterMode.PRINTER)

    fun defaultPdfQuality(): PdfQuality =
        runCatching { PdfQuality.valueOf(BuildConfig.DEFAULT_PDF_QUALITY.trim().uppercase()) }
            .getOrDefault(PdfQuality.HIGH)

    fun defaultPageSize(): PageSizeOption =
        runCatching { PageSizeOption.valueOf(BuildConfig.DEFAULT_PAGE_SIZE.trim().uppercase()) }
            .getOrDefault(PageSizeOption.A4)

    fun defaultPageOrientation(): PageOrientationOption =
        runCatching { PageOrientationOption.valueOf(BuildConfig.DEFAULT_PAGE_ORIENTATION.trim().uppercase()) }
            .getOrDefault(PageOrientationOption.AUTO)

    fun defaultPageMargin(): PageMarginOption =
        runCatching { PageMarginOption.valueOf(BuildConfig.DEFAULT_PAGE_MARGIN.trim().uppercase()) }
            .getOrDefault(PageMarginOption.NARROW)

    fun defaultUpdateChannel(): UpdateChannel =
        runCatching { UpdateChannel.valueOf(BuildConfig.DEFAULT_UPDATE_CHANNEL.trim().uppercase()) }
            .getOrDefault(UpdateChannel.STABLE)

    fun defaultCustomFolders(): List<String> =
        BuildConfig.DEFAULT_CUSTOM_FOLDERS
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !DocumentFolders.isSystemTab(it) }
            .distinctBy { it.lowercase() }

    fun defaultCustomThemes(): List<CustomThemePreset> {
        val rawSlots = BuildConfig.DEFAULT_CUSTOM_THEMES_PACKED.split(";;")
        return rawSlots.mapIndexedNotNull { index, entry ->
            if (index >= CustomThemePreset.MAX_SLOTS) return@mapIndexedNotNull null
            parsePackedCustomTheme(index, entry)
        }
    }

    fun defaultActiveCustomThemeSlot(customThemes: List<CustomThemePreset>): Int? {
        val slot = BuildConfig.DEFAULT_ACTIVE_CUSTOM_THEME_SLOT
        return if (slot in 0 until CustomThemePreset.MAX_SLOTS && customThemes.any { it.slotIndex == slot }) {
            slot
        } else {
            null
        }
    }

    fun createDefaultSettings(): AppSettings {
        val customThemes = defaultCustomThemes()
        return AppSettings(
            darkTheme = BuildConfig.DEFAULT_DARK_THEME,
            gradientThemesEnabled = BuildConfig.DEFAULT_GRADIENT_THEMES,
            glossThemeStyle = defaultGlossThemeStyle(),
            defaultFilter = defaultFilterMode(),
            defaultQuality = defaultPdfQuality(),
            flatbedDewarp = BuildConfig.DEFAULT_FLATBED_DEWARP,
            dewarpMode = DewarpMode.AUTO,
            autoDetectEdges = BuildConfig.DEFAULT_AUTO_DETECT_EDGES,
            magnetSnapEnabled = BuildConfig.DEFAULT_MAGNET_SNAP,
            defaultDocPrefix = BuildConfig.DEFAULT_DOC_PREFIX.ifBlank { "Scanned Document" },
            defaultWatermark = BuildConfig.DEFAULT_WATERMARK,
            pageSetup = PageSetupConfig(
                pageSize = defaultPageSize(),
                orientation = defaultPageOrientation(),
                margin = defaultPageMargin()
            ),
            customFolders = defaultCustomFolders(),
            binValidityDays = BuildConfig.DEFAULT_BIN_VALIDITY_DAYS.coerceIn(0, 365),
            libraryGridView = BuildConfig.DEFAULT_LIBRARY_GRID_VIEW,
            importantLockEnabled = BuildConfig.DEFAULT_IMPORTANT_LOCK,
            captureResolutionId = BuildConfig.DEFAULT_CAPTURE_RESOLUTION_ID,
            expiryRemindersEnabled = BuildConfig.DEFAULT_EXPIRY_REMINDERS,
            activeCustomThemeSlot = defaultActiveCustomThemeSlot(customThemes),
            customThemes = customThemes,
            updateChannel = defaultUpdateChannel(),
            updateRepoSlug = BuildConfig.DEFAULT_UPDATE_REPO_SLUG
        )
    }

    /** Parses `Name|#PRIMARY|#SECONDARY|#TERTIARY|softness` from app_defaults.txt. */
    fun parsePackedCustomTheme(slotIndex: Int, raw: String): CustomThemePreset? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split('|').map { it.trim() }
        if (parts.size < 4) return null
        val name = parts[0].ifBlank { "Custom ${slotIndex + 1}" }.take(14)
        val p1 = parseHexArgb(parts[1]) ?: return null
        val p2 = parseHexArgb(parts[2]) ?: p1
        val p3 = parseHexArgb(parts[3]) ?: p2
        val softness = parts.getOrNull(4)?.toFloatOrNull()?.coerceIn(0.15f, 0.90f) ?: 0.55f
        return CustomThemePreset(
            slotIndex = slotIndex,
            name = name,
            primaryArgb = p1,
            secondaryArgb = p2,
            tertiaryArgb = p3,
            softness = softness
        )
    }

    private fun parseHexArgb(hex: String): Long? {
        val clean = hex.trim().removePrefix("#")
        return when (clean.length) {
            6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
            8 -> clean.toLongOrNull(16)
            else -> null
        }
    }

    fun serializeCustomThemes(themes: List<CustomThemePreset>): JSONArray = JSONArray().apply {
        themes.sortedBy { it.slotIndex }.forEach { preset ->
            put(
                JSONObject().apply {
                    put("slot", preset.slotIndex)
                    put("name", preset.name)
                    put("primary", preset.primaryArgb)
                    put("secondary", preset.secondaryArgb)
                    put("tertiary", preset.tertiaryArgb)
                    put("softness", preset.softness.toDouble())
                }
            )
        }
    }

    fun deserializeCustomThemes(array: JSONArray?): List<CustomThemePreset> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val slot = obj.optInt("slot", -1)
            if (slot !in 0 until CustomThemePreset.MAX_SLOTS) return@mapNotNull null
            CustomThemePreset(
                slotIndex = slot,
                name = obj.optString("name", "Custom ${slot + 1}").trim().ifEmpty { "Custom ${slot + 1}" }.take(14),
                primaryArgb = obj.optLong("primary", 0xFF0284C7L),
                secondaryArgb = obj.optLong("secondary", 0xFFEC4899L),
                tertiaryArgb = obj.optLong("tertiary", 0xFFF59E0BL),
                softness = obj.optDouble("softness", 0.55).toFloat().coerceIn(0.15f, 0.90f)
            )
        }.distinctBy { it.slotIndex }.sortedBy { it.slotIndex }
    }
}
