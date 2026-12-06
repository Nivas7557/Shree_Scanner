package com.lumenscan.app.model

import java.util.UUID

data class NormPoint(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float
)

enum class EdgeSide {
    TOP, RIGHT, BOTTOM, LEFT
}

// Multi-point document boundary mesh (4 primary corners + optional curved edge control points)
data class EdgeMesh(
    // Ordered clockwise: [TL, TR, BR, BL]
    val corners: List<NormPoint>,
    val topPoints: List<NormPoint> = emptyList(),
    val rightPoints: List<NormPoint> = emptyList(),
    val bottomPoints: List<NormPoint> = emptyList(),
    val leftPoints: List<NormPoint> = emptyList()
) {
    val totalPointCount: Int
        get() = 4 + topPoints.size + rightPoints.size + bottomPoints.size + leftPoints.size

    fun pointsForSide(side: EdgeSide): List<NormPoint> = when (side) {
        EdgeSide.TOP -> topPoints
        EdgeSide.RIGHT -> rightPoints
        EdgeSide.BOTTOM -> bottomPoints
        EdgeSide.LEFT -> leftPoints
    }

    fun updateSide(side: EdgeSide, updated: List<NormPoint>): EdgeMesh = when (side) {
        EdgeSide.TOP -> copy(topPoints = updated)
        EdgeSide.RIGHT -> copy(rightPoints = updated)
        EdgeSide.BOTTOM -> copy(bottomPoints = updated)
        EdgeSide.LEFT -> copy(leftPoints = updated)
    }

    companion object {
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

        // Full-frame 100% crop preset (used for All / Auto toggle)
        fun fullFrame(): EdgeMesh = EdgeMesh(
            corners = listOf(
                NormPoint(x = 0.01f, y = 0.01f),
                NormPoint(x = 0.99f, y = 0.01f),
                NormPoint(x = 0.99f, y = 0.99f),
                NormPoint(x = 0.01f, y = 0.99f)
            ),
            topPoints = listOf(NormPoint(x = 0.5f, y = 0.01f)),
            rightPoints = listOf(NormPoint(x = 0.99f, y = 0.5f)),
            bottomPoints = listOf(NormPoint(x = 0.5f, y = 0.99f)),
            leftPoints = listOf(NormPoint(x = 0.01f, y = 0.5f))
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
    val searchablePdf: Boolean = false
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

data class AppSettings(
    val darkTheme: Boolean = true,
    val defaultFilter: FilterMode = FilterMode.PRINTER,
    val defaultQuality: PdfQuality = PdfQuality.HIGH,
    val flatbedDewarp: Boolean = true,
    val autoDetectEdges: Boolean = true,
    val magnetSnapEnabled: Boolean = true,
    val defaultDocPrefix: String = "Scanned Document",
    val defaultWatermark: String = "",
    val pageSetup: PageSetupConfig = PageSetupConfig(),
    val customFolders: List<String> = emptyList(),
    val linkedFolders: List<LinkedImportFolder> = emptyList(),
    val hiddenAutoFolders: List<String> = emptyList(),
    val importedSourceKeys: Set<String> = emptySet()
)

data class ScanPage(
    val id: String = UUID.randomUUID().toString(),
    val sourcePath: String,
    val processedPath: String,
    val rotation: Int = 0,
    val mesh: EdgeMesh = EdgeMesh.default8Point(),
    val filter: FilterMode = FilterMode.PRINTER,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val sharpness: Float = 28f,
    val flatbedDewarp: Boolean = true,
    val fineStraightenDeg: Float = 0f
)

data class SavedDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val pages: List<ScanPage>,
    val updatedAt: Long = System.currentTimeMillis(),
    val driveFileId: String? = null,
    val folder: String = DocumentFolders.UNASSIGNED
)

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String,
    val webViewLink: String? = null
)

object DocumentFolders {
    val PRESETS = listOf("All")
    const val UNASSIGNED = "All"

    fun allFilterGroups(customFolders: List<String>): List<String> =
        (PRESETS + customFolders.map { it.trim() }.filter { it.isNotEmpty() && !it.equals("All", ignoreCase = true) })
            .distinctBy { it.lowercase() }

    fun allAssignableGroups(customFolders: List<String>): List<String> =
        customFolders.map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("All", ignoreCase = true) }
            .distinctBy { it.lowercase() }
}
