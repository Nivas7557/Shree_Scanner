package shree.lumenscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import shree.lumenscan.utils.AiBrainPackManager

class AiBrainPackCatalogTest {

    @Test
    fun curatedCatalog_hasFourHttpsOpenSourcePacksOrderedBySize() {
        val catalog = AiBrainPackManager.CURATED_CATALOG
        assertEquals(4, catalog.size)
        for (pack in catalog) {
            assertTrue("Pack ${pack.id} must use HTTPS", pack.downloadUrl.startsWith("https://"))
            assertTrue("Pack ${pack.id} must declare capabilities", pack.capabilities.isNotEmpty())
            assertTrue("Pack ${pack.id} must declare license", pack.license.isNotBlank())
        }
        val sizes = catalog.map { it.approxSizeBytes }
        assertEquals("Catalog must be sorted from smallest to largest", sizes.sorted(), sizes)
    }

    @Test
    fun parseContentRangeTotal_extractsTotalBytesSafely() {
        assertEquals(33239859L, AiBrainPackManager.parseContentRangeTotal("bytes 1024-2047/33239859"))
        assertEquals(-1L, AiBrainPackManager.parseContentRangeTotal("bytes 0-99/*"))
        assertEquals(-1L, AiBrainPackManager.parseContentRangeTotal(null))
        assertEquals(-1L, AiBrainPackManager.parseContentRangeTotal(""))
    }
}
