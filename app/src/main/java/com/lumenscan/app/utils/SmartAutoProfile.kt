package com.lumenscan.app.utils

import com.lumenscan.app.model.FilterMode

/**
 * Recommended scan profile suggested via a 1-tap chip before applying any change silently.
 */
data class DocumentAutoProfile(
    val profileLabel: String,
    val suggestedFilter: FilterMode,
    val suggestedFolder: String,
    val suggestedTitlePrefix: String?,
    val recommendImportant: Boolean = false,
    val suggestedTags: List<String> = emptyList()
)

/**
 * Lightweight, zero-dependency classifier that inspects recognized OCR text or title hints
 * to propose the best filter, folder, importance flag, and smart multilingual tags for a scan.
 */
object SmartAutoProfile {

    // Evaluates document text/title keywords and returns a 1-tap profile suggestion when confident.
    fun suggest(
        ocrText: String = "",
        titleHint: String = "",
        isIdCardPair: Boolean = false
    ): DocumentAutoProfile? {
        val tags = extractMultilingualTags(
            ocrText = ocrText,
            titleHint = titleHint,
            pageCount = 1,
            isIdCardPair = isIdCardPair
        )
        if (isIdCardPair) {
            return DocumentAutoProfile(
                profileLabel = "ID Card",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "IDs",
                suggestedTitlePrefix = "ID_Card",
                recommendImportant = true,
                suggestedTags = tags
            )
        }

        val combined = "${titleHint.trim()} ${ocrText.trim()}".lowercase()
        if (combined.length < 4) return null

        return when {
            combined.containsAny(
                "aadhaar", "unique identification", "permanent account number",
                "pan card", "passport", "driving licence", "driving license",
                "voter id", "election commission", "identity card",
                "ఆధార్", "గుర్తింపు", "आधार", "पहचान"
            ) -> DocumentAutoProfile(
                profileLabel = "ID Card",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "IDs",
                suggestedTitlePrefix = null,
                recommendImportant = true,
                suggestedTags = tags
            )

            combined.containsAny(
                "tax invoice", "invoice", "receipt", "subtotal", "grand total",
                "total amount", "gstin", "bill no", "cash memo", "payment received",
                "రసీదు", "బిల్లు", "रसीद", "चालान"
            ) -> DocumentAutoProfile(
                profileLabel = "Receipt / Bill",
                suggestedFilter = FilterMode.BW,
                suggestedFolder = "Receipts",
                suggestedTitlePrefix = null,
                recommendImportant = false,
                suggestedTags = tags
            )

            combined.containsAny(
                "certificate", "marksheet", "marks memo", "grade sheet",
                "bonafide", "transfer certificate", "degree", "diploma", "certified that",
                "సర్టిఫికెట్", "ధృవీకరణ", "మార్కులు", "प्रमाणपत्र"
            ) -> DocumentAutoProfile(
                profileLabel = "Certificate",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "Certificates",
                suggestedTitlePrefix = null,
                recommendImportant = true,
                suggestedTags = tags
            )

            combined.containsAny(
                "prescription", "hospital", "clinic", "patient", "diagnosis", "lab report",
                "ఆసుపత్రి", "వైద్య", "अस्पताल"
            ) -> DocumentAutoProfile(
                profileLabel = "Medical",
                suggestedFilter = FilterMode.PRINTER,
                suggestedFolder = "Medical",
                suggestedTitlePrefix = null,
                recommendImportant = true,
                suggestedTags = tags
            )

            combined.containsAny(
                "agreement", "contract", "affidavit", "lease", "deed", "notary",
                "అగ్రిమెంట్", "ఒప్పందం", "పట్టా", "करार"
            ) -> DocumentAutoProfile(
                profileLabel = "Legal Doc",
                suggestedFilter = FilterMode.PRINTER,
                suggestedFolder = "Documents",
                suggestedTitlePrefix = null,
                recommendImportant = true,
                suggestedTags = tags
            )

            else -> null
        }
    }

    // Detects Unicode writing scripts present in recognized OCR or document titles (Telugu, Hindi, English focus).
    fun detectMultilingualScripts(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        var hasTelugu = false
        var hasHindi = false
        var hasTamil = false
        var hasKannada = false
        var hasMalayalam = false
        var latinCount = 0

        for (ch in text) {
            when (ch.code) {
                in 0x0C00..0x0C7F -> hasTelugu = true
                in 0x0900..0x097F -> hasHindi = true
                in 0x0B80..0x0BFF -> hasTamil = true
                in 0x0C80..0x0CFF -> hasKannada = true
                in 0x0D00..0x0D7F -> hasMalayalam = true
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> latinCount++
            }
        }

        val scripts = mutableListOf<String>()
        if (hasTelugu) scripts.add("తెలుగు")
        if (hasHindi) scripts.add("हिन्दी")
        if (hasTamil) scripts.add("தமிழ்")
        if (hasKannada) scripts.add("ಕನ್ನಡ")
        if (hasMalayalam) scripts.add("മലയാളം")
        if (latinCount >= 4) scripts.add("English")
        return scripts
    }

    // Generates up to 5 compact, bilingual/multilingual semantic tags from OCR text, title, and page metadata.
    fun extractMultilingualTags(
        ocrText: String = "",
        titleHint: String = "",
        pageCount: Int = 1,
        isIdCardPair: Boolean = false
    ): List<String> {
        val rawCombined = "${titleHint.trim()} ${ocrText.trim()}".trim()
        val lower = rawCombined.lowercase()
        val tags = LinkedHashSet<String>()

        val scripts = detectMultilingualScripts(rawCombined)
        val hasIndicScript = scripts.any { it != "English" }
        // Prioritize Indic language badges; include "English" when paired or when OCR content exists
        scripts.filter { it != "English" }.forEach { tags.add(it) }

        if (isIdCardPair || lower.containsAny(
                "aadhaar", "unique identification", "pan card", "permanent account number",
                "passport", "driving licence", "driving license", "voter id", "ration card",
                "ఆధార్", "గుర్తింపు", "आधार"
            )
        ) {
            tags.add(if (hasIndicScript) "ID · గుర్తింపు" else "ID Card")
        }

        if (lower.containsAny(
                "tax invoice", "invoice", "receipt", "gstin", "subtotal", "grand total",
                "bill no", "cash memo", "challan", "రసీదు", "బిల్లు", "रसीद"
            )
        ) {
            tags.add(if (hasIndicScript) "Bill · రసీదు" else "Receipt / Bill")
        }

        if (lower.containsAny("gst", "gstin", "cgst", "sgst", "igst", "income tax")) {
            tags.add("GST / Tax")
        }

        if (lower.containsAny(
                "bank", "ifsc", "passbook", "account no", "upi", "neft", "rtgs", "cheque",
                "బ్యాంక్", "ఖాతా", "बैंक"
            )
        ) {
            tags.add(if (hasIndicScript) "Bank · ఖాతా" else "Bank")
        }

        if (lower.containsAny(
                "certificate", "marksheet", "marks memo", "grade sheet", "bonafide",
                "transfer certificate", "degree", "diploma", "hall ticket",
                "సర్టిఫికెట్", "ధృవీకరణ", "మార్కులు", "प्रमाणपत्र"
            )
        ) {
            tags.add(if (hasIndicScript) "Certificate · సర్టిఫికెట్" else "Certificate")
        }

        if (lower.containsAny(
                "prescription", "hospital", "clinic", "patient", "diagnosis", "lab report",
                "ఆసుపత్రి", "వైద్య", "अस्पताल"
            )
        ) {
            tags.add(if (hasIndicScript) "Medical · వైద్యం" else "Medical")
        }

        if (lower.containsAny(
                "agreement", "contract", "affidavit", "lease", "deed", "notary",
                "meeseva", "pahani", "adangal", "patta", "మీసేవ", "పట్టా", "అగ్రిమెంట్", "करार"
            )
        ) {
            tags.add(if (hasIndicScript) "Legal · డాక్యుమెంట్" else "Legal")
        }

        if (Regex("""\b\d{4}\s?\d{4}\s?\d{4}\b""").containsMatchIn(rawCombined)) {
            tags.add("12-Digit ID")
        }

        if (pageCount > 1) {
            tags.add("${pageCount} Pages")
        }

        if ("English" in scripts && (hasIndicScript || (tags.isEmpty() && rawCombined.length >= 16))) {
            tags.add("English")
        }

        return tags.take(5)
    }

    private fun String.containsAny(vararg tokens: String): Boolean =
        tokens.any { this.contains(it) }
}
