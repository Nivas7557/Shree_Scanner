package com.lumenscan.app.utils

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lumenscan.app.nativebridge.NativeScannerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Focused 100% On-Device Indian OCR script engines:
 * - English / Latin (ML Kit Latin + C++ Ink Recovery)
 * - हिन्दी / Hindi (ML Kit Devanagari + C++ Ink Recovery)
 * - తెలుగు / Telugu (Tesseract4Android OpenMP tel+eng + C++ Ink Recovery)
 *
 * Zero Gemini, zero cloud APIs, zero per-token costs, 100% offline.
 */
enum class OcrScript(
    val label: String,
    val chipLabel: String,
    val shortCode: String
) {
    AUTO("Auto (EN · తెలుగు · हिन्दी)", "Auto", "AUTO"),
    ENGLISH("English", "EN", "EN"),
    TELUGU("తెలుగు (Telugu)", "తెలుగు", "TE"),
    HINDI("हिन्दी (Hindi)", "हिन्दी", "HI")
}

object OcrUtils {

    data class OcrWordBox(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    internal data class OcrPassResult(
        val result: Text?,
        val script: OcrScript,
        val usedInkRecovery: Boolean,
        val score: Float
    )

    // Persistent, thread-safe on-device recognizer singletons for zero re-initialization lag
    private val latinRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    // Extracts recognized text sorted in natural reading order across English, Telugu, and Hindi
    // with automatic LumenScan C++ Ink Recovery on faint/shadowed scans.
    suspend fun extractText(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO,
        context: Context? = null
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching ""
            if (script == OcrScript.TELUGU && context != null) {
                return@runCatching TeluguTesseractEngine.recognize(context, bitmap)?.plainText.orEmpty()
            }

            // Probe Telugu first in AUTO mode if Telugu pack is ready and document is not purely Latin
            if (script == OcrScript.AUTO && context != null && TeluguTesseractEngine.isTeluguPackReady(context)) {
                val telRes = TeluguTesseractEngine.recognize(context, bitmap)
                if (telRes != null && hasScriptChars(telRes.plainText, OcrScript.TELUGU) && telRes.score > 25f) {
                    return@runCatching telRes.plainText
                }
            }

            val mlPass = recognizeBestPass(bitmap, script)
            val bestText = mlPass.result?.let { formatReadingOrder(it) }.orEmpty()
            bestText
        }
    }

    // Runs multi-stage ML Kit OCR (English / Hindi) with LumenScan C++ Ink Recovery + monochrome fallback.
    // Devanagari recognizer is trained by Google on Devanagari (Hindi) AND Latin (English + digits),
    // making it a high-accuracy dual-language engine for Indian documents!
    internal suspend fun recognizeBestPass(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO,
        preserveExactDimensions: Boolean = false
    ): OcrPassResult {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return OcrPassResult(null, script, false, 0f)
        }

        val ocrBmp = if (preserveExactDimensions) bitmap else upscaleIfNeeded(bitmap)
        var inkRecoveryBmp: Bitmap? = null
        var contrastFallbackBmp: Bitmap? = null

        fun getInkBmp(): Bitmap {
            inkRecoveryBmp?.let { return it }
            val created = NativeScannerEngine.preprocessForOcr(ocrBmp)
            inkRecoveryBmp = created
            return created
        }

        fun getContrastBmp(): Bitmap {
            contrastFallbackBmp?.let { return it }
            val created = buildInkContrastBitmap(ocrBmp)
            contrastFallbackBmp = created
            return created
        }

        try {
            if (script == OcrScript.ENGLISH || script == OcrScript.HINDI) {
                var best = runPassScored(ocrBmp, script, usedInkRecovery = false)
                val bestChars = countMeaningfulChars(best.result?.text.orEmpty())
                if (bestChars < 42 || best.score < 58f) {
                    val recovered = runPassScored(getInkBmp(), script, usedInkRecovery = true)
                    if (recovered.score > best.score + 2f ||
                        countMeaningfulChars(recovered.result?.text.orEmpty()) > bestChars + 4
                    ) {
                        best = recovered
                    }
                }
                if (countMeaningfulChars(best.result?.text.orEmpty()) < 16) {
                    val stretched = runPassScored(getContrastBmp(), script, usedInkRecovery = true)
                    if (stretched.score > best.score + 1.5f) {
                        best = stretched
                    }
                }
                return best
            }

            // AUTO mode: Evaluate Devanagari recognizer first since it accurately captures BOTH
            // Hindi script AND embedded English letters/numbers without cross-script corruption!
            val hiPass = runPassScored(ocrBmp, OcrScript.HINDI, usedInkRecovery = false)
            val hiHasDevanagari = hasScriptChars(hiPass.result?.text.orEmpty(), OcrScript.HINDI)

            var best = if (hiHasDevanagari) {
                hiPass
            } else {
                val enPass = runPassScored(ocrBmp, OcrScript.ENGLISH, usedInkRecovery = false)
                if (enPass.score >= hiPass.score) enPass else hiPass
            }

            // Second-pass recovery with LumenScan C++ Native Ink Recovery for faint/shadowed/colored ink
            val winnerChars = countMeaningfulChars(best.result?.text.orEmpty())
            val winnerStats = analyzeTextQuality(best.result?.text.orEmpty(), best.script)
            if (winnerChars < 40 || winnerStats.junkRatio > 0.13f || best.score < 56f) {
                val recovered = runPassScored(getInkBmp(), best.script, usedInkRecovery = true)
                if (recovered.score > best.score + 2f ||
                    countMeaningfulChars(recovered.result?.text.orEmpty()) > winnerChars + 4
                ) {
                    best = recovered
                }

                if (best.script == OcrScript.ENGLISH && countMeaningfulChars(best.result?.text.orEmpty()) < 18) {
                    val hiRecovered = runPassScored(getInkBmp(), OcrScript.HINDI, usedInkRecovery = true)
                    if (hasScriptChars(hiRecovered.result?.text.orEmpty(), OcrScript.HINDI) && hiRecovered.score > best.score + 2f) {
                        best = hiRecovered
                    }
                }
            }

            if (countMeaningfulChars(best.result?.text.orEmpty()) < 14) {
                val stretched = runPassScored(getContrastBmp(), best.script, usedInkRecovery = true)
                if (stretched.score > best.score + 1.5f) {
                    best = stretched
                }
            }

            return best
        } finally {
            if (contrastFallbackBmp != null && contrastFallbackBmp !== ocrBmp && !contrastFallbackBmp!!.isRecycled) {
                contrastFallbackBmp!!.recycle()
            }
            if (inkRecoveryBmp != null && inkRecoveryBmp !== ocrBmp && !inkRecoveryBmp!!.isRecycled) {
                inkRecoveryBmp!!.recycle()
            }
            if (ocrBmp !== bitmap && !ocrBmp.isRecycled) {
                ocrBmp.recycle()
            }
        }
    }

    private suspend fun runPassScored(
        bitmap: Bitmap,
        script: OcrScript,
        usedInkRecovery: Boolean
    ): OcrPassResult {
        val textResult = runMlKitRaw(bitmap, script)
        val rawStr = textResult?.text.orEmpty()
        val score = scoreRecognizedText(rawStr, script)
        return OcrPassResult(
            result = textResult,
            script = script,
            usedInkRecovery = usedInkRecovery,
            score = score
        )
    }

    // Processes an image through persistent ML Kit recognizers without repeatedly recreating or closing them
    internal suspend fun runMlKitRaw(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.ENGLISH
    ): Text? {
        val recognizer = if (script == OcrScript.HINDI) devanagariRecognizer else latinRecognizer
        val image = InputImage.fromBitmap(bitmap, 0)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
                    .addOnCanceledListener {
                        if (cont.isActive) cont.cancel()
                    }
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            null
        }
    }

    // Upscales small captures so delicate Telugu vattulu/gunintalu & Hindi matras remain razor-sharp.
    internal fun upscaleIfNeeded(bitmap: Bitmap, minTargetMaxDim: Int = 2200): Bitmap {
        val maxDim = max(bitmap.width, bitmap.height)
        if (maxDim <= 0 || maxDim >= 1950) return bitmap
        val scale = (minTargetMaxDim.toFloat() / maxDim).coerceAtMost(2.5f)
        val outW = max(1, (bitmap.width * scale).roundToInt())
        val outH = max(1, (bitmap.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, outW, outH, true)
    }

    // Creates a 1:1 high-contrast monochrome copy as a last-resort fallback.
    internal fun buildInkContrastBitmap(source: Bitmap): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val cm = android.graphics.ColorMatrix().apply {
            setSaturation(0f)
            val contrast = 1.65f
            val translate = (-0.5f * contrast + 0.5f) * 255f + 16f
            postConcat(
                android.graphics.ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun formatReadingOrder(result: Text): String {
        val allLines = result.textBlocks.flatMap { it.lines }
        if (allLines.isEmpty()) return result.text.trim()

        val sorted = allLines.sortedWith(
            compareBy<Text.Line>({ it.boundingBox?.top ?: Int.MAX_VALUE }, { it.boundingBox?.left ?: Int.MAX_VALUE })
        )

        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in sorted) {
            val box = line.boundingBox
            if (box == null) {
                rows.add(mutableListOf(line))
                continue
            }
            val cy = (box.top + box.bottom) * 0.5f
            val h = max(12, box.height())
            val matchingRow = rows.lastOrNull()?.let { row ->
                val refBox = row.first().boundingBox
                if (refBox != null) {
                    val refCy = (refBox.top + refBox.bottom) * 0.5f
                    val refH = max(12, refBox.height())
                    abs(cy - refCy) <= max(h, refH) * 0.55f
                } else false
            } ?: false

            if (matchingRow) {
                rows.last().add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        val sb = StringBuilder()
        var prevBottom = -1
        for (row in rows) {
            row.sortBy { it.boundingBox?.left ?: 0 }
            val top = row.minOfOrNull { it.boundingBox?.top ?: 0 } ?: 0
            val avgH = row.map { max(14, it.boundingBox?.height() ?: 20) }.average().toFloat()
            if (prevBottom > 0 && (top - prevBottom) > avgH * 1.15f) {
                sb.append('\n')
            }
            val rowText = row.joinToString("   ") { line ->
                formatLineTextPreservingScript(line)
            }.trim()
            if (rowText.isNotEmpty()) {
                sb.append(rowText).append('\n')
                prevBottom = row.maxOfOrNull { it.boundingBox?.bottom ?: prevBottom } ?: prevBottom
            }
        }
        return sb.toString().trim()
    }

    // Preserves native spacing for Telugu/Hindi conjuncts & matras.
    internal fun formatLineTextPreservingScript(line: Text.Line): String {
        val raw = line.text.trim()
        if (raw.isEmpty()) return ""
        if (containsIndicScript(raw) || line.elements.isEmpty()) {
            return raw
        }
        return line.elements.joinToString(" ") { it.text.trim() }.trim()
    }

    // Recognizes word bounding boxes at exact 1:1 bitmap pixel dimensions for searchable PDFs.
    suspend fun extractWordBoxes(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO,
        context: Context? = null
    ): List<OcrWordBox> = withContext(Dispatchers.Default) {
        runCatching {
            if (script == OcrScript.TELUGU && context != null) {
                return@runCatching TeluguTesseractEngine.recognize(
                    context = context,
                    bitmap = bitmap,
                    preserveExactDimensions = true
                )?.wordBoxes.orEmpty()
            }

            val pass = recognizeBestPass(
                bitmap = bitmap,
                script = script,
                preserveExactDimensions = true
            )
            val result = pass.result ?: return@runCatching emptyList()
            val out = mutableListOf<OcrWordBox>()
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    if (line.elements.isNotEmpty()) {
                        for (el in line.elements) {
                            val box = el.boundingBox ?: continue
                            val word = el.text.trim()
                            if (word.isNotEmpty()) {
                                out.add(OcrWordBox(word, box.left, box.top, box.right, box.bottom))
                            }
                        }
                    } else {
                        val box = line.boundingBox ?: continue
                        val word = line.text.trim()
                        if (word.isNotEmpty()) {
                            out.add(OcrWordBox(word, box.left, box.top, box.right, box.bottom))
                        }
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    // Estimates the median horizontal clockwise skew angle (in degrees) of printed text lines.
    suspend fun estimateSkewAngleDegrees(bitmap: Bitmap): Float = withContext(Dispatchers.Default) {
        runCatching {
            val result = runMlKitRaw(bitmap, OcrScript.ENGLISH) ?: return@runCatching 0f
            val angles = mutableListOf<Float>()
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    if (line.text.length >= 6) {
                        val a = line.angle
                        if (abs(a) <= 6.5f) {
                            angles.add(a)
                        }
                    }
                }
            }
            if (angles.size >= 3) {
                angles.sort()
                angles[angles.size / 2]
            } else {
                0f
            }
        }.getOrDefault(0f)
    }

    // Smart On-Device Document Title Classifier supporting English, Telugu, and Hindi certificates/forms.
    suspend fun suggestSmartDocumentTitle(
        bitmap: Bitmap,
        context: Context? = null
    ): String? = withContext(Dispatchers.Default) {
        val text = extractText(bitmap, OcrScript.AUTO, context).getOrNull().orEmpty()
        if (text.length < 10) return@withContext null

        val lower = text.lowercase()
        val allLines = text.lines()
        val lineCount = max(1, allLines.size)
        val dmyRegex = Regex("""\b(\d{1,2})[./-](\d{1,2})[./-](19\d{2}|20\d{2})\b""")
        var bestDateTag = ""
        var bestDateScore = Int.MIN_VALUE
        allLines.forEachIndexed { lineIdx, lineStr ->
            val lineLow = lineStr.lowercase()
            val hasDateLabel = lineLow.contains("date") || lineLow.contains("dt.") ||
                lineLow.contains("dt:") || lineLow.contains("తేదీ") || lineLow.contains("दिनांक")
            val isReferenceClause = lineLow.contains("g.o.") || lineLow.contains("act") || lineLow.contains("read with")
            val isHeaderZone = lineIdx < max(3, (lineCount * 0.28f).roundToInt())
            for (m in dmyRegex.findAll(lineStr)) {
                val day = m.groupValues[1].toIntOrNull() ?: continue
                val month = m.groupValues[2].toIntOrNull() ?: continue
                val year = m.groupValues[3].toIntOrNull() ?: continue
                if (day !in 1..31 || month !in 1..12 || year !in 1950..2040) continue
                var score = (year - 1950) * 3
                if (isHeaderZone) score += 120
                if (hasDateLabel) score += 80
                if (isReferenceClause) score -= 110
                if (score > bestDateScore) {
                    bestDateScore = score
                    bestDateTag = "_${day.toString().padStart(2, '0')}-${month.toString().padStart(2, '0')}-$year"
                }
            }
        }
        val dateTag = bestDateTag

        val knownTitle = when {
            lower.contains("backward class") || lower.contains("caste certificate") ||
                lower.contains("కుల ధృవీకరణ") || lower.contains("जाति प्रमाण") -> "Caste_Certificate"
            lower.contains("income certificate") || lower.contains("ఆదాయ ధృవీకరణ") ||
                lower.contains("आय प्रमाण") -> "Income_Certificate"
            lower.contains("residence certificate") || lower.contains("nativity") ||
                lower.contains("నివాస ధృవీకరణ") || lower.contains("निवास प्रमाण") -> "Residence_Certificate"
            lower.contains("birth certificate") || lower.contains("జనన ధృవీకరణ") ||
                lower.contains("जन्म प्रमाण") -> "Birth_Certificate"
            lower.contains("transfer certificate") -> "Transfer_Certificate"
            lower.contains("bonafide") -> "Bonafide_Certificate"
            lower.contains("hall ticket") || lower.contains("admit card") -> "Hall_Ticket"
            lower.contains("ration card") || lower.contains("civil supplies") ||
                lower.contains("రేషన్ కార్డు") || lower.contains("राशन कार्ड") -> "Ration_Card"
            lower.contains("aadhaar") || lower.contains("unique identification") ||
                lower.contains("ఆధార్") || lower.contains("आधार") -> "Aadhaar_Card"
            lower.contains("permanent account number") || lower.contains("income tax department") -> "PAN_Card"
            lower.contains("driving licence") || lower.contains("driving license") -> "Driving_License"
            lower.contains("meeseva") || lower.contains("pahani") || lower.contains("adangal") ||
                lower.contains("మీసేవ") || lower.contains("పహాణీ") || lower.contains("అడంగల్") -> "Revenue_Record"
            lower.contains("passbook") || lower.contains("ifsc") ||
                lower.contains("బ్యాంక్") || lower.contains("बैंक") -> "Bank_Statement"
            lower.contains("tax invoice") -> "Tax_Invoice"
            lower.contains("invoice") || lower.contains("బిల్లు") || lower.contains("चालान") -> "Invoice"
            lower.contains("receipt") || lower.contains("challan") ||
                lower.contains("రసీదు") || lower.contains("रसीद") -> "Receipt"
            lower.contains("marks memo") || lower.contains("marksheet") || lower.contains("grade sheet") -> "Marks_Memo"
            lower.contains("agreement") || lower.contains("contract") ||
                lower.contains("అగ్రిమెంట్") || lower.contains("ఒప్పందం") || lower.contains("करार") -> "Agreement"
            lower.contains("prescription") || lower.contains("hospital") ||
                lower.contains("ఆసుపత్రి") || lower.contains("अस्पताल") -> "Medical_Record"
            lower.contains("certificate") || lower.contains("ధృవీకరణ") || lower.contains("प्रमाणपत्र") -> "Certificate"
            else -> null
        }
        if (knownTitle != null) {
            return@withContext "$knownTitle$dateTag"
        }

        val lines = text.lines().map { it.trim() }.filter { it.length in 6..58 }
        val header = lines.take(4).firstOrNull { line ->
            val letters = line.count { it.isLetter() }
            letters >= 5 && !line.lowercase().startsWith("date") && !line.lowercase().startsWith("serial")
        } ?: return@withContext null

        val cleanedWords = header
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .take(4)
        if (cleanedWords.isEmpty()) return@withContext null
        val base = cleanedWords.joinToString("_") { w ->
            w.lowercase().replaceFirstChar { it.uppercaseChar() }
        }
        "$base$dateTag"
    }

    internal data class TextQualityStats(
        val meaningfulChars: Int,
        val scriptChars: Int,
        val junkRatio: Float,
        val singleCharTokenRatio: Float
    )

    internal fun countMeaningfulChars(text: String): Int =
        text.count { it.isLetterOrDigit() || isTeluguCode(it.code) || isHindiCode(it.code) }

    internal fun isTeluguCode(code: Int): Boolean = code in 0x0C00..0x0C7F

    internal fun isHindiCode(code: Int): Boolean = code in 0x0900..0x097F

    internal fun containsIndicScript(text: String): Boolean =
        text.any { isTeluguCode(it.code) || isHindiCode(it.code) }

    internal fun hasScriptChars(text: String, script: OcrScript): Boolean {
        val count = countCharsForScript(text, script)
        return when (script) {
            OcrScript.ENGLISH -> count >= 2
            OcrScript.TELUGU, OcrScript.HINDI -> count >= 3
            OcrScript.AUTO -> text.any { it.isLetter() }
        }
    }

    private fun countCharsForScript(text: String, script: OcrScript): Int = when (script) {
        OcrScript.TELUGU -> text.count { isTeluguCode(it.code) }
        OcrScript.HINDI -> text.count { isHindiCode(it.code) }
        OcrScript.ENGLISH -> text.count { it in 'A'..'Z' || it in 'a'..'z' }
        OcrScript.AUTO -> text.count { it.isLetter() || isTeluguCode(it.code) || isHindiCode(it.code) }
    }

    internal fun analyzeTextQuality(text: String, script: OcrScript): TextQualityStats {
        if (text.isBlank()) return TextQualityStats(0, 0, 0f, 0f)
        var meaningful = 0
        var junk = 0
        var nonSpace = 0
        val junkChars = setOf('~', '`', '^', '|', '\\', '■', '□', '\uFFFD', '¦', '§', '¤', '¨', '¬')
        for (ch in text) {
            if (ch.isWhitespace()) continue
            nonSpace++
            if (ch.isLetterOrDigit() || isTeluguCode(ch.code) || isHindiCode(ch.code)) {
                meaningful++
            } else if (ch in junkChars || (!ch.isLetterOrDigit() && ch !in ".,:;!?()-/'\"₹$%@#&+*=°[]{}")) {
                junk++
            }
        }
        val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val singleCharTokens = if (script == OcrScript.ENGLISH) {
            tokens.count { tok -> tok.length == 1 && tok[0].isLetter() && tok[0] !in "aAiI" }
        } else 0
        val junkRatio = if (nonSpace > 0) junk.toFloat() / nonSpace else 0f
        val singleRatio = if (tokens.isNotEmpty()) singleCharTokens.toFloat() / tokens.size else 0f
        val scriptChars = countCharsForScript(text, script)
        return TextQualityStats(meaningful, scriptChars, junkRatio, singleRatio)
    }

    // Scores an OCR candidate strictly on-device so Auto-Detect & C++ Ink Recovery always pick
    // clean English, Telugu, or Hindi over garbled cross-script artifacts.
    internal fun scoreRecognizedText(text: String, script: OcrScript): Float {
        if (text.isBlank()) return 0f
        val stats = analyzeTextQuality(text, script)
        if (stats.meaningfulChars == 0) return 0f

        var score = stats.meaningfulChars * 1.0f
        // Reward authentic Telugu / Hindi glyphs strongly so real Indic text always beats Latin garble
        if ((script == OcrScript.TELUGU || script == OcrScript.HINDI) && stats.scriptChars >= 3) {
            score += stats.scriptChars * 1.75f
        }

        val words = text.split(Regex("\\s+")).filter { w ->
            w.count { it.isLetter() || isTeluguCode(it.code) || isHindiCode(it.code) } >= 2
        }
        score += words.size * 0.90f

        score -= stats.junkRatio * stats.meaningfulChars * 2.0f
        score -= stats.singleCharTokenRatio * stats.meaningfulChars * 0.72f
        return score.coerceAtLeast(0f)
    }

    // Returns a crisp user-facing script badge label for English, Telugu, Hindi, or bilingual docs.
    internal fun detectPrimaryScriptLabel(text: String, fallback: OcrScript): String {
        if (text.isBlank()) return fallback.label
        val teCount = countCharsForScript(text, OcrScript.TELUGU)
        val hiCount = countCharsForScript(text, OcrScript.HINDI)
        val enCount = countCharsForScript(text, OcrScript.ENGLISH)

        val present = mutableListOf<String>()
        if (teCount >= 2) present.add("తెలుగు")
        if (hiCount >= 2) present.add("हिन्दी")
        if (enCount >= 4) present.add("English")

        return when {
            present.isEmpty() -> fallback.label
            present.size == 1 -> present.first()
            else -> present.take(2).joinToString(" + ")
        }
    }
}
