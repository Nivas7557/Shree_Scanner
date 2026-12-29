package shree.lumenscan.model

import java.util.UUID

data class NormPoint(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float
)

enum class EdgeSide {
    TOP, RIGHT, BOTTOM, LEFT
}

enum class SegmentCurveMode(val code: Int, val label: String) {
    AUTO(0, "Auto"),
    STRAIGHT(1, "Straight"),
    CURVE(2, "Curve")
}

// Multi-point document boundary mesh (4 primary corners + optional curved edge control points + per-segment straight/curve modes)
data class EdgeMesh(
    // Ordered clockwise: [TL, TR, BR, BL]
    val corners: List<NormPoint>,
    val topPoints: List<NormPoint> = emptyList(),
    val rightPoints: List<NormPoint> = emptyList(),
    val bottomPoints: List<NormPoint> = emptyList(),
    val leftPoints: List<NormPoint> = emptyList(),
    val segmentModes: Map<String, SegmentCurveMode> = emptyMap()
) {
    val totalPointCount: Int
        get() = 4 + topPoints.size + rightPoints.size + bottomPoints.size + leftPoints.size

    fun pointsForSide(side: EdgeSide): List<NormPoint> = when (side) {
        EdgeSide.TOP -> topPoints
        EdgeSide.RIGHT -> rightPoints
        EdgeSide.BOTTOM -> bottomPoints
        EdgeSide.LEFT -> leftPoints
    }

    fun segmentCountForSide(side: EdgeSide): Int = pointsForSide(side).size + 1

    fun segmentMode(side: EdgeSide, segIndex: Int): SegmentCurveMode =
        segmentModes[segmentKey(side, segIndex)] ?: SegmentCurveMode.AUTO

    fun withSegmentMode(side: EdgeSide, segIndex: Int, mode: SegmentCurveMode): EdgeMesh {
        val next = segmentModes.toMutableMap()
        val key = segmentKey(side, segIndex)
        if (mode == SegmentCurveMode.AUTO) {
            next.remove(key)
        } else {
            next[key] = mode
        }
        return copy(segmentModes = next)
    }

    fun segmentModesArrayForSide(side: EdgeSide, reversed: Boolean = false): IntArray {
        val count = segmentCountForSide(side)
        val arr = IntArray(count) { idx -> segmentMode(side, idx).code }
        if (reversed) arr.reverse()
        return arr
    }

    fun updateSide(side: EdgeSide, updated: List<NormPoint>): EdgeMesh {
        val countChanged = pointsForSide(side).size != updated.size
        val cleanedModes = if (countChanged && segmentModes.isNotEmpty()) {
            val prefix = "${side.name}:"
            segmentModes.filterKeys { !it.startsWith(prefix) }
        } else {
            segmentModes
        }
        return when (side) {
            EdgeSide.TOP -> copy(topPoints = updated, segmentModes = cleanedModes)
            EdgeSide.RIGHT -> copy(rightPoints = updated, segmentModes = cleanedModes)
            EdgeSide.BOTTOM -> copy(bottomPoints = updated, segmentModes = cleanedModes)
            EdgeSide.LEFT -> copy(leftPoints = updated, segmentModes = cleanedModes)
        }
    }

    // Pure-math +90° clockwise coordinate rotation (0 ms, preserves exact corners, curves & segment modes!)
    fun rotatedClockwise90(): EdgeMesh {
        if (corners.size != 4) return this
        fun rot(p: NormPoint) = p.copy(x = 1f - p.y, y = p.x)
        val newCorners = listOf(
            rot(corners[3]), // old BL -> new TL
            rot(corners[0]), // old TL -> new TR
            rot(corners[1]), // old TR -> new BR
            rot(corners[2])  // old BR -> new BL
        )
        val remappedModes = segmentModes.entries.associate { (key, mode) ->
            val parts = key.split(":")
            if (parts.size == 2) {
                val mappedSide = when (parts[0]) {
                    EdgeSide.LEFT.name -> EdgeSide.TOP.name
                    EdgeSide.TOP.name -> EdgeSide.RIGHT.name
                    EdgeSide.RIGHT.name -> EdgeSide.BOTTOM.name
                    EdgeSide.BOTTOM.name -> EdgeSide.LEFT.name
                    else -> parts[0]
                }
                "$mappedSide:${parts[1]}" to mode
            } else key to mode
        }
        return EdgeMesh(
            corners = newCorners,
            topPoints = leftPoints.map(::rot),
            rightPoints = topPoints.map(::rot),
            bottomPoints = rightPoints.map(::rot),
            leftPoints = bottomPoints.map(::rot),
            segmentModes = remappedModes
        )
    }

    // Pure-math -90° counter-clockwise coordinate rotation (0 ms, preserves exact corners, curves & segment modes!)
    fun rotatedCounterClockwise90(): EdgeMesh {
        if (corners.size != 4) return this
        fun rot(p: NormPoint) = p.copy(x = p.y, y = 1f - p.x)
        val newCorners = listOf(
            rot(corners[1]), // old TR -> new TL
            rot(corners[2]), // old BR -> new TR
            rot(corners[3]), // old BL -> new BR
            rot(corners[0])  // old TL -> new BL
        )
        val remappedModes = segmentModes.entries.associate { (key, mode) ->
            val parts = key.split(":")
            if (parts.size == 2) {
                val mappedSide = when (parts[0]) {
                    EdgeSide.RIGHT.name -> EdgeSide.TOP.name
                    EdgeSide.BOTTOM.name -> EdgeSide.RIGHT.name
                    EdgeSide.LEFT.name -> EdgeSide.BOTTOM.name
                    EdgeSide.TOP.name -> EdgeSide.LEFT.name
                    else -> parts[0]
                }
                "$mappedSide:${parts[1]}" to mode
            } else key to mode
        }
        return EdgeMesh(
            corners = newCorners,
            topPoints = rightPoints.map(::rot),
            rightPoints = bottomPoints.map(::rot),
            bottomPoints = leftPoints.map(::rot),
            leftPoints = topPoints.map(::rot),
            segmentModes = remappedModes
        )
    }

    companion object {
        fun segmentKey(side: EdgeSide, segIndex: Int): String = "${side.name}:$segIndex"
        // Default 8-point mesh inset cleanly from image border
        fun default8Point(): EdgeMesh = EdgeMesh(
            corners = listOf(
                NormPoint(x = 0.08f, y = 0.08f),
                NormPoint(x = 0.92f, y = 0.08f),
                NormPoint(x = 0.92f, y = 0.92f),
                NormPoint(x = 0.08f, y = 0.92f)
            ),
            topPoints = listOf(NormPoint(x = 0.5f, y = 0.08f)),
            rightPoints = listOf(NormPoint(x = 0.92f, y = 0.5f)),
            bottomPoints = listOf(NormPoint(x = 0.5f, y = 0.92f)),
            leftPoints = listOf(NormPoint(x = 0.08f, y = 0.5f))
        )

        // Full-frame 100% straight perspective preset (used for All toggle & imported documents)
        fun fullFrame(): EdgeMesh = EdgeMesh(
            corners = listOf(
                NormPoint(x = 0.005f, y = 0.005f),
                NormPoint(x = 0.995f, y = 0.005f),
                NormPoint(x = 0.995f, y = 0.995f),
                NormPoint(x = 0.005f, y = 0.995f)
            )
        )

        // Minimal 4-corner flat perspective preset
        fun default4Point(): EdgeMesh = EdgeMesh(
            corners = listOf(
                NormPoint(x = 0.08f, y = 0.08f),
                NormPoint(x = 0.92f, y = 0.08f),
                NormPoint(x = 0.92f, y = 0.92f),
                NormPoint(x = 0.08f, y = 0.92f)
            )
        )
    }
}

enum class FilterMode(val code: Int, val label: String, val hint: String) {
    PRINTER(5, "Printer Pro", "Flatbed paper white & laser-crisp text"),
    MAGIC(1, "Magic Color", "Removes shadows, boosts vivid ink"),
    BW(2, "B&W Crisp", "Adaptive high-contrast monochrome"),
    GRAYSCALE(3, "Grayscale", "Clean neutral monochrome"),
    ECO(4, "Ink Saver", "Lightened print-friendly B&W"),
    ORIGINAL(0, "Original", "Uncorrected dewarped scan")
}

enum class PdfQuality(val label: String, val jpegQuality: Int, val scaleFactor: Float) {
    HIGH("High", 92, 1.0f),
    MEDIUM("Medium", 76, 0.85f),
    COMPACT("Compact", 52, 0.70f)
}

// Target file size presets for portal uploads (e.g. exam, scholarship, and KYC forms)
enum class TargetPdfSize(val label: String, val maxBytes: Long) {
    NONE("No Limit", 0L),
    KB_100("< 100 KB", 98L * 1024L),
    KB_200("< 200 KB", 196L * 1024L),
    KB_500("< 500 KB", 492L * 1024L),
    MB_1("< 1 MB", 995L * 1024L)
}

// Unified Export Options shared across PDF & JPG Save/Share/Drive/Print:
// Supports 50..100% continuous quality slider, preset or custom target KB limit,
// optional privacy watermark, and invisible searchable OCR text layer inside PDFs.
data class ExportOptions(
    val qualityPercent: Int = 90,
    val targetMaxBytes: Long = 0L,
    val targetLabel: String = "No Limit",
    val watermarkText: String = "",
    val searchablePdf: Boolean = false,
    val includePageNumbers: Boolean = false,
    val pdfPassword: String = ""
)

enum class PageSizeOption(val label: String, val shortPts: Int, val longPts: Int) {
    AUTO("Auto Fit", 0, 0),
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    LEGAL("Legal", 612, 1008)
}

enum class PageOrientationOption(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PageMarginOption(val label: String, val marginPts: Float) {
    BORDERLESS("None", 0f),
    NARROW("Narrow", 16f),
    STANDARD("Standard", 34f)
}

data class PageSetupConfig(
    val pageSize: PageSizeOption = PageSizeOption.A4,
    val orientation: PageOrientationOption = PageOrientationOption.AUTO,
    val margin: PageMarginOption = PageMarginOption.NARROW
)

// Saved user-linked folder via Android Storage Access Framework (persists across restarts with zero extra permissions)
data class LinkedImportFolder(
    val treeUri: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis()
)

// Auto-detected public document/scanner folder discovered under DCIM (minus Camera/Screenshots), Documents, Download, Pictures, or root
data class DetectedScanFolder(
    val absolutePath: String,
    val displayName: String,
    val relativeLocation: String,
    val pdfCount: Int,
    val imageCount: Int,
    val latestModified: Long
) {
    val totalCount: Int get() = pdfCount + imageCount
}

// Single PDF or image file discovered inside a linked SAF folder or auto-detected storage directory
data class ExternalImportFile(
    val sourceKey: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val subfolderLabel: String = "",
    val contentUriString: String? = null,
    val filePath: String? = null
) {
    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)
}

enum class GlossThemeStyle(
    val label: String,
    val shortLabel: String,
    val subtitle: String
) {
    ROYAL_AMETHYST("Rose Velvet", "Velvet", "Warm rose petal, blush orchid & champagne mist"),
    LIQUID_GLASS("Glacier Sky", "Glacier", "Arctic mist, cerulean sky & crisp slate"),
    NEON_CYBER("Ocean Pulse", "Pulse", "Clear cyan, cobalt sapphire & soft iris"),
    AURORA_EMERALD("Aurora Mint", "Aurora", "Jade emerald, seafoam mist & boreal amber"),
    SAND_LINEN("Warm Linen", "Linen", "Soft ivory cream, terracotta & muted sage"),
    LAVENDER_MIST("Lavender Mist", "Iris", "Calm periwinkle, wisteria & twilight plum"),
    SUNSET_APRICOT("Sunset Apricot", "Apricot", "Warm peach silk, coral & honey amber"),
    MATCHA_STONE("Matcha Stone", "Matcha", "Celadon tea leaf, river stone & warm bark")
}

data class CustomThemePreset(
    val slotIndex: Int,
    val name: String,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val tertiaryArgb: Long,
    val softness: Float = 0.55f
) {
    companion object {
        const val MAX_SLOTS = 4
    }
}

enum class BackupScope(val label: String) {
    ALL("All Scans"),
    IMPORTANT_ONLY("⭐ Important"),
    CUSTOM_GROUPS("Custom Groups")
}

enum class BackupDatePreset(val label: String) {
    ALL_TIME("All Time"),
    LAST_7_DAYS("Last 7 Days"),
    LAST_30_DAYS("Last 30 Days"),
    LAST_3_MONTHS("Last 3 Months"),
    CUSTOM_RANGE("Custom Dates")
}

enum class BackupCompressionMode(
    val label: String,
    val subtitle: String
) {
    SMART_COMPACT(
        "Smart Compact",
        "WebP 92% + Max ZIP · ~45–55% smaller, crystal clear"
    ),
    LOSSLESS_FULL(
        "Lossless Full",
        "100% original JPEGs + raw sources · Max ZIP Level 9"
    )
}

data class BackupOptions(
    val scope: BackupScope = BackupScope.ALL,
    val selectedGroups: Set<String> = emptySet(),
    val datePreset: BackupDatePreset = BackupDatePreset.ALL_TIME,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val includeExpiryBin: Boolean = false,
    val includeSettings: Boolean = true,
    val compressionMode: BackupCompressionMode = BackupCompressionMode.SMART_COMPACT
)

enum class UpdateChannel(val label: String, val summary: String) {
    STABLE("Stable", "Only new stable releases (v1.0.x, v2.0.x)"),
    BETA("Beta", "Both beta (v1.b1.x) and stable releases"),
    OFF("Off", "Manual checks only")
}

enum class DewarpMode(val code: Int, val label: String, val shortLabel: String, val summary: String) {
    AUTO(0, "Smart Flat (5–10%)", "Smart", "Confidence-gated 2D rectifier for gentle tilts & ripples without over-warping"),
    CYLINDER(1, "Pro 1: 3D Roll", "Roll", "Developable cylinder unroller for curved books & rolled pages"),
    TEXTLINE(2, "Pro 2: Textline", "Lines", "Multi-band baseline leveler for wavy & fluttered text"),
    PLANAR(3, "Off (Planar 2D)", "Off", "Rigid 4-point perspective only — zero extra warping"),
    AI_BRAIN(4, "AI Brain (Deep)", "AI Brain", "Uses downloaded on-device pack for >10% bends; falls back safely to Smart Flat")
}

data class AppSettings(
    val darkTheme: Boolean = true,
    val gradientThemesEnabled: Boolean = true,
    val glossThemeStyle: GlossThemeStyle = GlossThemeStyle.ROYAL_AMETHYST,
    val defaultFilter: FilterMode = FilterMode.PRINTER,
    val defaultQuality: PdfQuality = PdfQuality.HIGH,
    val flatbedDewarp: Boolean = true,
    val dewarpMode: DewarpMode = DewarpMode.AUTO,
    val autoDetectEdges: Boolean = false,
    val magnetSnapEnabled: Boolean = true,
    val defaultDocPrefix: String = "Scanned Document",
    val defaultWatermark: String = "",
    val pageSetup: PageSetupConfig = PageSetupConfig(),
    val customFolders: List<String> = emptyList(),
    val linkedFolders: List<LinkedImportFolder> = emptyList(),
    val hiddenAutoFolders: List<String> = emptyList(),
    val importedSourceKeys: Set<String> = emptySet(),
    // 0 = Never Auto-Delete (Manual); otherwise days before trashed scans permanently expire
    val binValidityDays: Int = 30,
    val libraryGridView: Boolean = false,
    // Optional Biometric/PIN protection for the ⭐ Important tab
    val importantLockEnabled: Boolean = false,
    // Persisted Camera2 capture resolution id (e.g. "3264x2448"); empty = Top 2nd device resolution
    val captureResolutionId: String = "",
    // Remembered Google Drive account email (non-secret) for silent background token auto-refresh
    val savedGoogleDriveEmail: String = "",
    // Optional user-picked Android SAF tree URI for default PDF/JPG/ZIP export location
    val customSaveTreeUri: String = "",
    val customSaveFolderLabel: String = "",
    // Opt-in local reminder notification fired 24h before Short-Term scans expire
    val expiryRemindersEnabled: Boolean = false,
    // Optional user-created DIY theme slots (0..3) and active slot selector (null = built-in glossThemeStyle)
    val activeCustomThemeSlot: Int? = null,
    val customThemes: List<CustomThemePreset> = emptyList(),
    // GitHub Releases self-update channel preference & duplicate-suppression state
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val skippedUpdateTag: String = "",
    val updateRepoSlug: String = "",
    // Optional on-device AI Brain (document unwarping model pack) URL & smart gating toggle
    val aiBrainModelUrl: String = "",
    val aiBrainAutoUse: Boolean = true
)

data class ScanPage(
    val id: String = UUID.randomUUID().toString(),
    val sourcePath: String,
    val processedPath: String,
    val rotation: Int = 0,
    val mesh: EdgeMesh = EdgeMesh.default4Point(),
    val filter: FilterMode = FilterMode.PRINTER,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val sharpness: Float = 28f,
    val flatbedDewarp: Boolean = true,
    val dewarpMode: DewarpMode = DewarpMode.AUTO,
    val fineStraightenDeg: Float = 0f
)

data class SavedDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val pages: List<ScanPage>,
    val updatedAt: Long = System.currentTimeMillis(),
    val driveFileId: String? = null,
    val folder: String = DocumentFolders.UNASSIGNED,
    val isImportant: Boolean = false,
    val expiresAt: Long? = null,
    val deletedAt: Long? = null,
    val ocrSearchText: String = "",
    val tags: List<String> = emptyList()
) {
    val isShortTerm: Boolean get() = expiresAt != null
    val isTrashed: Boolean get() = deletedAt != null
}

enum class CloudProvider(val label: String) {
    GOOGLE_DRIVE("Google Drive"),
    MEGA("MEGA Cloud")
}

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String,
    val webViewLink: String? = null,
    val provider: CloudProvider = CloudProvider.GOOGLE_DRIVE
)

enum class DateFilterPreset(val label: String) {
    ALL("All Time"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    THIS_MONTH("This Month"),
    OLDER_1M("Older > 1 Month"),
    OLDER_3M("Older > 3 Months"),
    OLDER_6M("Older > 6 Months"),
    OLDER_1Y("Older > 1 Year"),
    CUSTOM("Custom Range")
}

enum class LibrarySortMode(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME_AZ("Name A–Z"),
    LARGEST("Largest"),
    MOST_PAGES("Most Pages")
}

data class LibraryFilterState(
    val datePreset: DateFilterPreset = DateFilterPreset.ALL,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val sortMode: LibrarySortMode = LibrarySortMode.NEWEST,
    val onlyNotOnDrive: Boolean = false,
    val onlyLargeFiles: Boolean = false,
    val onlyExpiringSoon: Boolean = false,
    val onlyDuplicates: Boolean = false
) {
    val activeFilterCount: Int
        get() = (if (datePreset != DateFilterPreset.ALL) 1 else 0) +
            (if (onlyNotOnDrive) 1 else 0) +
            (if (onlyLargeFiles) 1 else 0) +
            (if (onlyExpiringSoon) 1 else 0) +
            (if (onlyDuplicates) 1 else 0)

    val hasNonDefaultState: Boolean
        get() = activeFilterCount > 0 || sortMode != LibrarySortMode.NEWEST
}

object DocumentFolders {
    const val IMPORTANT = "⭐ Important"
    const val ALL = "All"
    const val SHORT_TERM = "⏳ Short-Term"
    const val UNASSIGNED = ALL

    // Tab Order: [ ⭐ Important ]  [ All (Default) ]  [ ⏳ Short-Term ]  [ Custom Groups... ]
    val PRESETS = listOf(IMPORTANT, ALL, SHORT_TERM)

    fun isSystemTab(name: String): Boolean =
        PRESETS.any { it.equals(name.trim(), ignoreCase = true) } ||
            name.trim().equals("Important", ignoreCase = true) ||
            name.trim().equals("Short-Term", ignoreCase = true)

    fun allFilterGroups(customFolders: List<String>): List<String> =
        (PRESETS + customFolders.map { it.trim() }.filter { it.isNotEmpty() && !isSystemTab(it) })
            .distinctBy { it.lowercase() }

    fun allAssignableGroups(customFolders: List<String>): List<String> =
        customFolders.map { it.trim() }
            .filter { it.isNotEmpty() && !isSystemTab(it) }
            .distinctBy { it.lowercase() }
}
