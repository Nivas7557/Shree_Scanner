package com.lumenscan.app.utils

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// High-accuracy on-device OCR utility:
// Uses upscaled anti-aliased grayscale renders + spatial reading-order reconstruction
// for cleaner multi-column form extraction and reliable printed line skew estimation.
object OcrUtils {

    // Extracts recognized text sorted in natural top-to-bottom, left-to-right reading order
    suspend fun extractText(bitmap: Bitmap): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            // Ensure minimum resolution so small certificate fonts stay crisp for ML Kit
            val maxDim = max(bitmap.width, bitmap.height)
            val ocrBmp = if (maxDim in 1..1599) {
                val scale = 1800f / maxDim
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).roundToInt(),
                    (bitmap.height * scale).roundToInt(),
                    true
                )
            } else {
                bitmap
            }

            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(ocrBmp, 0)
            try {
                suspendCancellableCoroutine<String> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            val formatted = formatReadingOrder(result)
                            if (cont.isActive) cont.resume(formatted)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume("")
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.cancel()
                        }
                        .addOnCompleteListener {
                            runCatching { recognizer.close() }
                            if (ocrBmp !== bitmap && !ocrBmp.isRecycled) ocrBmp.recycle()
                        }
                }
            } catch (t: Throwable) {
                runCatching { recognizer.close() }
                if (ocrBmp !== bitmap && !ocrBmp.isRecycled) ocrBmp.recycle()
                throw t
            }
        }
    }

    // Reconstructs recognized lines spatially top-to-bottom and left-to-right on the same visual row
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
                if (line.elements.isNotEmpty()) {
                    line.elements.joinToString(" ") { it.text.trim() }
                } else {
                    line.text.trim()
                }
            }.trim()
            if (rowText.isNotEmpty()) {
                sb.append(rowText).append('\n')
                prevBottom = row.maxOfOrNull { it.boundingBox?.bottom ?: prevBottom } ?: prevBottom
            }
        }
        return sb.toString().trim()
    }

    // Recognizes individual words with their bounding boxes for embedding an invisible searchable text layer in PDFs
    data class OcrWordBox(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    suspend fun extractWordBoxes(bitmap: Bitmap): List<OcrWordBox> = withContext(Dispatchers.Default) {
        runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            try {
                suspendCancellableCoroutine<List<OcrWordBox>> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            val out = mutableListOf<OcrWordBox>()
                            for (block in result.textBlocks) {
                                for (line in block.lines) {
                                    for (el in line.elements) {
                                        val box = el.boundingBox ?: continue
                                        val word = el.text.trim()
                                        if (word.isNotEmpty()) {
                                            out.add(OcrWordBox(word, box.left, box.top, box.right, box.bottom))
                                        }
                                    }
                                }
                            }
                            if (cont.isActive) cont.resume(out)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(emptyList())
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.cancel()
                        }
                        .addOnCompleteListener {
                            runCatching { recognizer.close() }
                        }
                }
            } catch (t: Throwable) {
                runCatching { recognizer.close() }
                throw t
            }
        }.getOrDefault(emptyList())
    }

    // Estimates the median horizontal clockwise skew angle (in degrees) of printed text lines.
    // Returns 0f if no confident small-angle slant is detected.
    suspend fun estimateSkewAngleDegrees(bitmap: Bitmap): Float = withContext(Dispatchers.Default) {
        runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            try {
                suspendCancellableCoroutine<Float> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            val angles = mutableListOf<Float>()
                            for (block in result.textBlocks) {
                                for (line in block.lines) {
                                    // Filter out short fragments; keep confident multi-character printed lines
                                    if (line.text.length >= 8) {
                                        val a = line.angle
                                        if (abs(a) <= 6.5f) {
                                            angles.add(a)
                                        }
                                    }
                                }
                            }
                            val median = if (angles.size >= 3) {
                                angles.sort()
                                angles[angles.size / 2]
                            } else {
                                0f
                            }
                            if (cont.isActive) cont.resume(median)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(0f)
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.cancel()
                        }
                        .addOnCompleteListener {
                            runCatching { recognizer.close() }
                        }
                }
            } catch (t: Throwable) {
                runCatching { recognizer.close() }
                throw t
            }
        }.getOrDefault(0f)
    }

    // Smart On-Device Document Title Classifier:
    // Inspects recognized top headings & date stamps to suggest clean filenames (e.g., "BC_Certificate_04-12-2026")
    suspend fun suggestSmartDocumentTitle(bitmap: Bitmap): String? = withContext(Dispatchers.Default) {
        val text = extractText(bitmap).getOrNull().orEmpty()
        if (text.length < 10) return@withContext null

        val lower = text.lowercase()
        // Universal Document Date Selector:
        // Scores every valid date (dd/mm/yyyy or yyyy-mm-dd) by header position, "Date:" label proximity,
        // and recency so old body citations (e.g., "Act of 1995" / "G.O. dated 2006") never override the issue date!
        val allLines = text.lines()
        val lineCount = max(1, allLines.size)
        val dmyRegex = Regex("""\b(\d{1,2})[./-](\d{1,2})[./-](19\d{2}|20\d{2})\b""")
        var bestDateTag = ""
        var bestDateScore = Int.MIN_VALUE
        allLines.forEachIndexed { lineIdx, lineStr ->
            val lineLow = lineStr.lowercase()
            val hasDateLabel = lineLow.contains("date") || lineLow.contains("dt.") || lineLow.contains("dt:")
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
            lower.contains("backward class") || lower.contains("caste certificate") -> "Caste_Certificate"
            lower.contains("income certificate") -> "Income_Certificate"
            lower.contains("residence certificate") || lower.contains("nativity") -> "Residence_Certificate"
            lower.contains("birth certificate") -> "Birth_Certificate"
            lower.contains("transfer certificate") -> "Transfer_Certificate"
            lower.contains("bonafide") -> "Bonafide_Certificate"
            lower.contains("aadhaar") || lower.contains("unique identification") -> "Aadhaar_Card"
            lower.contains("permanent account number") || lower.contains("income tax department") -> "PAN_Card"
            lower.contains("driving licence") || lower.contains("driving license") -> "Driving_License"
            lower.contains("tax invoice") -> "Tax_Invoice"
            lower.contains("invoice") -> "Invoice"
            lower.contains("receipt") -> "Receipt"
            lower.contains("marks memo") || lower.contains("marksheet") || lower.contains("grade sheet") -> "Marks_Memo"
            lower.contains("agreement") || lower.contains("contract") -> "Agreement"
            lower.contains("prescription") || lower.contains("hospital") -> "Medical_Record"
            lower.contains("certificate") -> "Certificate"
            else -> null
        }
        if (knownTitle != null) {
            return@withContext "$knownTitle$dateTag"
        }

        // Fallback: extract cleanest top header line (3..5 meaningful words)
        val lines = text.lines().map { it.trim() }.filter { it.length in 6..58 }
        val header = lines.take(4).firstOrNull { line ->
            val letters = line.count { it.isLetter() }
            letters >= 5 && !line.lowercase().startsWith("date") && !line.lowercase().startsWith("serial")
        } ?: return@withContext null

        val cleanedWords = header
            .replace(Regex("[^A-Za-z0-9 ]"), " ")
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
}

