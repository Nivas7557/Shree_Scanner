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
    val recommendImportant: Boolean = false
)

/**
 * Lightweight, zero-dependency classifier that inspects recognized OCR text or title hints
 * to propose the best filter, folder, and importance flag for a scanned document.
 */
object SmartAutoProfile {

    // Evaluates document text/title keywords and returns a 1-tap profile suggestion when confident.
    fun suggest(
        ocrText: String = "",
        titleHint: String = "",
        isIdCardPair: Boolean = false
    ): DocumentAutoProfile? {
        if (isIdCardPair) {
            return DocumentAutoProfile(
                profileLabel = "ID Card",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "IDs",
                suggestedTitlePrefix = "ID_Card",
                recommendImportant = true
            )
        }

        val combined = "${titleHint.trim()} ${ocrText.trim()}".lowercase()
        if (combined.length < 4) return null

        return when {
            combined.containsAny(
                "aadhaar", "unique identification", "permanent account number",
                "pan card", "passport", "driving licence", "driving license",
                "voter id", "election commission", "identity card"
            ) -> DocumentAutoProfile(
                profileLabel = "ID Card",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "IDs",
                suggestedTitlePrefix = null,
                recommendImportant = true
            )

            combined.containsAny(
                "tax invoice", "invoice", "receipt", "subtotal", "grand total",
                "total amount", "gstin", "bill no", "cash memo", "payment received"
            ) -> DocumentAutoProfile(
                profileLabel = "Receipt / Bill",
                suggestedFilter = FilterMode.BW,
                suggestedFolder = "Receipts",
                suggestedTitlePrefix = null,
                recommendImportant = false
            )

            combined.containsAny(
                "certificate", "marksheet", "marks memo", "grade sheet",
                "bonafide", "transfer certificate", "degree", "diploma", "certified that"
            ) -> DocumentAutoProfile(
                profileLabel = "Certificate",
                suggestedFilter = FilterMode.MAGIC,
                suggestedFolder = "Certificates",
                suggestedTitlePrefix = null,
                recommendImportant = true
            )

            combined.containsAny(
                "prescription", "hospital", "clinic", "patient", "diagnosis", "lab report"
            ) -> DocumentAutoProfile(
                profileLabel = "Medical",
                suggestedFilter = FilterMode.PRINTER,
                suggestedFolder = "Medical",
                suggestedTitlePrefix = null,
                recommendImportant = true
            )

            combined.containsAny(
                "agreement", "contract", "affidavit", "lease", "deed", "notary"
            ) -> DocumentAutoProfile(
                profileLabel = "Legal Doc",
                suggestedFilter = FilterMode.PRINTER,
                suggestedFolder = "Documents",
                suggestedTitlePrefix = null,
                recommendImportant = true
            )

            else -> null
        }
    }

    private fun String.containsAny(vararg tokens: String): Boolean =
        tokens.any { this.contains(it) }
}
