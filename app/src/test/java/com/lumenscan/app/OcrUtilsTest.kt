package com.lumenscan.app

import com.lumenscan.app.utils.OcrScript
import com.lumenscan.app.utils.OcrUtils
import com.lumenscan.app.utils.SmartAutoProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrUtilsTest {

    @Test
    fun onlyIndianCoreScriptsEnabled() {
        assertEquals(
            listOf(OcrScript.AUTO, OcrScript.ENGLISH, OcrScript.TELUGU, OcrScript.HINDI),
            OcrScript.entries
        )
    }

    @Test
    fun teluguBeatsGarbledLatin() {
        val garbledLatin = "l|~^ _`| \\ |^ a b c d"
        val cleanTelugu = "ఆంధ్రప్రదేశ్ ప్రభుత్వం కుల ధృవీకరణ పత్రం 1234"
        val latinScore = OcrUtils.scoreRecognizedText(garbledLatin, OcrScript.ENGLISH)
        val teluguScore = OcrUtils.scoreRecognizedText(cleanTelugu, OcrScript.TELUGU)
        assertTrue("Expected Telugu ($teluguScore) to beat garbled Latin ($latinScore)", teluguScore > latinScore)
    }

    @Test
    fun hindiBeatsGarbledLatin() {
        val garbledLatin = "l|~^ _`| \\ |^ a b c d"
        val cleanHindi = "भारत सरकार आय प्रमाण पत्र संख्या 1234"
        val latinScore = OcrUtils.scoreRecognizedText(garbledLatin, OcrScript.ENGLISH)
        val hindiScore = OcrUtils.scoreRecognizedText(cleanHindi, OcrScript.HINDI)
        assertTrue("Expected Hindi ($hindiScore) to beat garbled Latin ($latinScore)", hindiScore > latinScore)
    }

    @Test
    fun bilingualTeluguAndEnglishDetected() {
        val bilingual = "ఆధార్ గుర్తింపు సంఖ్య Government of India 1234 5678 9012"
        val label = OcrUtils.detectPrimaryScriptLabel(bilingual, OcrScript.TELUGU)
        assertTrue("Expected Telugu in label: $label", label.contains("తెలుగు"))
        assertTrue("Expected English in label: $label", label.contains("English"))
    }

    @Test
    fun bilingualHindiAndEnglishDetected() {
        val bilingual = "भारत सरकार Government of India Aadhaar 1234 5678 9012"
        val label = OcrUtils.detectPrimaryScriptLabel(bilingual, OcrScript.HINDI)
        assertTrue("Expected Hindi in label: $label", label.contains("हिन्दी"))
        assertTrue("Expected English in label: $label", label.contains("English"))
    }

    @Test
    fun indicScriptHelperWorksAccurately() {
        assertFalse(OcrUtils.containsIndicScript("Invoice #1042 Total Rs. 500.00"))
        assertTrue(OcrUtils.containsIndicScript("రసీదు సంఖ్య 1042"))
        assertTrue(OcrUtils.containsIndicScript("रसीद संख्या 1042"))
    }

    @Test
    fun smartAutoProfileTagsTeluguHindiEnglish() {
        val teTags = SmartAutoProfile.extractMultilingualTags(ocrText = "ఆదాయ ధృవీకరణ సర్టిఫికెట్ 2026")
        assertTrue("Expected తెలుగు tag in $teTags", teTags.contains("తెలుగు"))
        val hiTags = SmartAutoProfile.extractMultilingualTags(ocrText = "आय प्रमाणपत्र 2026")
        assertTrue("Expected हिन्दी tag in $hiTags", hiTags.contains("हिन्दी"))
    }
}
