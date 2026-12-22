package com.lumenscan.app

import com.lumenscan.app.model.FilterMode
import com.lumenscan.app.utils.SmartAutoProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests for SmartAutoProfile classification logic (zero APK impact).
 */
class SmartAutoProfileTest {

    @Test
    fun idCardPair_alwaysSuggestsIdProfileWithImportance() {
        val profile = SmartAutoProfile.suggest(isIdCardPair = true)
        assertNotNull(profile)
        assertEquals("ID Card", profile!!.profileLabel)
        assertEquals(FilterMode.MAGIC, profile.suggestedFilter)
        assertEquals("IDs", profile.suggestedFolder)
        assertTrue(profile.recommendImportant)
    }

    @Test
    fun invoiceKeywords_suggestsBwReceiptProfile() {
        val profile = SmartAutoProfile.suggest(
            ocrText = "Tax Invoice #4021 GSTIN: 36ABCDE1234F1Z5 Grand Total Rs. 1,250.00"
        )
        assertNotNull(profile)
        assertEquals("Receipt / Bill", profile!!.profileLabel)
        assertEquals(FilterMode.BW, profile.suggestedFilter)
        assertEquals("Receipts", profile.suggestedFolder)
    }

    @Test
    fun certificateKeywords_suggestsImportantCertificateProfile() {
        val profile = SmartAutoProfile.suggest(
            titleHint = "Degree Certificate 2026"
        )
        assertNotNull(profile)
        assertEquals("Certificate", profile!!.profileLabel)
        assertEquals(FilterMode.MAGIC, profile.suggestedFilter)
        assertEquals("Certificates", profile.suggestedFolder)
        assertTrue(profile.recommendImportant)
    }

    @Test
    fun shortOrGenericText_returnsNull() {
        assertNull(SmartAutoProfile.suggest(ocrText = "hi"))
        assertNull(SmartAutoProfile.suggest(ocrText = "meeting notes for friday afternoon"))
    }

    @Test
    fun multilingualOcrTags_detectsTeluguHindiAndSemanticTags() {
        val tags = SmartAutoProfile.extractMultilingualTags(
            ocrText = "ఆధార్ గుర్తింపు సంఖ్య 1234 5678 9012 Unique Identification Authority",
            pageCount = 2
        )
        assertTrue(tags.contains("తెలుగు"))
        assertTrue(tags.contains("ID · గుర్తింపు"))
        assertTrue(tags.contains("12-Digit ID"))
        assertTrue(tags.contains("2 Pages"))

        val hindiTags = SmartAutoProfile.extractMultilingualTags(
            ocrText = "बैंक खाता विवरण IFSC: SBIN0001234"
        )
        assertTrue(hindiTags.contains("हिन्दी"))
        assertTrue(hindiTags.contains("Bank · ఖాతా"))
    }
}
