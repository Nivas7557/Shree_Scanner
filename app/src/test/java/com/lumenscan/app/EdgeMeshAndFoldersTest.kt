package com.lumenscan.app

import com.lumenscan.app.model.DocumentFolders
import com.lumenscan.app.model.EdgeMesh
import com.lumenscan.app.model.EdgeSide
import com.lumenscan.app.model.NormPoint
import com.lumenscan.app.model.SegmentCurveMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests for EdgeMesh pure-math rotations and DocumentFolders filtering rules.
 */
class EdgeMeshAndFoldersTest {

    @Test
    fun rotateClockwiseThenCounterClockwise_preservesCornersAndSegmentModes() {
        val original = EdgeMesh(
            corners = listOf(
                NormPoint(id = "tl", x = 0.10f, y = 0.20f),
                NormPoint(id = "tr", x = 0.85f, y = 0.15f),
                NormPoint(id = "br", x = 0.90f, y = 0.88f),
                NormPoint(id = "bl", x = 0.12f, y = 0.82f)
            )
        ).withSegmentMode(EdgeSide.TOP, 0, SegmentCurveMode.CURVE)

        val roundTrip = original.rotatedClockwise90().rotatedCounterClockwise90()

        for (i in 0 until 4) {
            assertEquals(original.corners[i].x, roundTrip.corners[i].x, 0.0005f)
            assertEquals(original.corners[i].y, roundTrip.corners[i].y, 0.0005f)
        }
        assertEquals(SegmentCurveMode.CURVE, roundTrip.segmentMode(EdgeSide.TOP, 0))
    }

    @Test
    fun documentFolders_deduplicatesAndFiltersSystemTabs() {
        val custom = listOf("Receipts", "receipts", "Important", "All", "Travel", "  ")
        val allGroups = DocumentFolders.allFilterGroups(custom)
        assertEquals(
            listOf(DocumentFolders.IMPORTANT, DocumentFolders.ALL, DocumentFolders.SHORT_TERM, "Receipts", "Travel"),
            allGroups
        )

        val assignable = DocumentFolders.allAssignableGroups(custom)
        assertEquals(listOf("Receipts", "Travel"), assignable)
        assertTrue(DocumentFolders.isSystemTab("Short-Term"))
        assertFalse(DocumentFolders.isSystemTab("Receipts"))
    }
}
