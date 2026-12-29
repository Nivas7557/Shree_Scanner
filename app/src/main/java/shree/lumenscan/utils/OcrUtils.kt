package shree.lumenscan.utils

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// High-accuracy on-device OCR utility:
// Uses upscaled anti-aliased grayscale renders + spatial reading-order reconstruction
// for cleaner multi-column form extraction and reliable printed line skew estimation.
object OcrUtils {

    // Extracts recognized text sorted in natural top-to-bottom, left-to-right reading order
    // with automatic ink-contrast second-pass recovery when initial OCR yield is sparse.
    suspend fun extractText(bitmap: Bitmap): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching ""
            val maxDim = max(bitmap.width, bitmap.height)
            val ocrBmp = if (maxDim in 1..1799) {
                val scale = 2000f / maxDim
                Bitmap.createScaledBitmap(
                    bitmap,
                    max(1, (bitmap.width * scale).roundToInt()),
                    max(1, (bitmap.height * scale).roundToInt()),
                    true
                )
            } else {
                bitmap
            }

            try {
                val firstPass = runMlKitTextPass(ocrBmp)
                val meaningfulChars = firstPass.count { it.isLetterOrDigit() }
                if (meaningfulChars >= 18) {
                    return@runCatching firstPass
                }

                // Second-pass recovery: enhance faint/shadowed ink contrast and re-run ML Kit
                val enhancedBmp = buildInkContrastBitmap(ocrBmp)
                val secondPass = try {
                    runMlKitTextPass(enhancedBmp)
                } finally {
                    if (enhancedBmp !== ocrBmp && !enhancedBmp.isRecycled) enhancedBmp.recycle()
                }
                val secondChars = secondPass.count { it.isLetterOrDigit() }
                if (secondChars > meaningfulChars) secondPass else firstPass
            } finally {
                if (ocrBmp !== bitmap && !ocrBmp.isRecycled) ocrBmp.recycle()
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            CrashLogger.recordNonFatal("OcrUtils.extractText", err)
        }
    }

    //eng Reuse a single thread-safe ML Kit recognizer across OCR calls to eliminate repeated client init/close overhead.
    private val sharedRecognizer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    //eng Executes a single ML Kit Latin text-recognition pass and returns reading-order formatted text.
    private suspend fun runMlKitTextPass(bitmap: Bitmap): String {
        val safeBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else bitmap
        return try {
            val image = InputImage.fromBitmap(safeBmp, 0)
            withTimeoutOrNull(18_000L) {
                suspendCancellableCoroutine { cont ->
                    sharedRecognizer.process(image)
                        .addOnSuccessListener { result ->
                            val formatted = formatReadingOrder(result)
                            if (cont.isActive) cont.resume(formatted)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume("")
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume("")
                        }
                }
            }.orEmpty()
        } finally {
            if (safeBmp !== bitmap && !safeBmp.isRecycled) safeBmp.recycle()
        }
    }

    // Creates a 1:1 high-contrast monochrome copy to improve OCR recognition on faint or shadowed ink.
    internal fun buildInkContrastBitmap(source: Bitmap): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val cm = android.graphics.ColorMatrix().apply {
            setSaturation(0f)
            // Boost stroke contrast while keeping faint ink in bright glare corners readable (avoid clipping to white)
            val contrast = 1.42f
            val translate = (-0.5f * contrast + 0.5f) * 255f - 14f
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

    //eng Carries source bitmap dimensions alongside each word box so PDFs scale OCR text accurately regardless of decode resolution.
    data class OcrWordBox(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val sourceWidth: Int = 0,
        val sourceHeight: Int = 0
    )

    suspend fun extractWordBoxes(bitmap: Bitmap): List<OcrWordBox> = withContext(Dispatchers.Default) {
        runCatching {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching emptyList()
            val firstWords = runMlKitWordBoxPass(bitmap)
            if (firstWords.size >= 4) return@runCatching firstWords

            // Preserve 1:1 pixel coordinates while recovering faint text with contrast stretch
            val enhanced = buildInkContrastBitmap(bitmap)
            val secondWords = try {
                runMlKitWordBoxPass(enhanced)
            } finally {
                if (enhanced !== bitmap && !enhanced.isRecycled) enhanced.recycle()
            }
            if (secondWords.size > firstWords.size) secondWords else firstWords
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            CrashLogger.recordNonFatal("OcrUtils.extractWordBoxes", err)
        }.getOrDefault(emptyList())
    }

    //eng Runs a single word bounding-box extraction pass using the shared recognizer and stores source image size.
    private suspend fun runMlKitWordBoxPass(bitmap: Bitmap): List<OcrWordBox> {
        val srcW = bitmap.width
        val srcH = bitmap.height
        val safeBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else bitmap
        return try {
            val image = InputImage.fromBitmap(safeBmp, 0)
            withTimeoutOrNull(18_000L) {
                suspendCancellableCoroutine { cont ->
                    sharedRecognizer.process(image)
                        .addOnSuccessListener { result ->
                            val out = mutableListOf<OcrWordBox>()
                            for (block in result.textBlocks) {
                                for (line in block.lines) {
                                    for (el in line.elements) {
                                        val box = el.boundingBox ?: continue
                                        val word = el.text.trim()
                                        if (word.isNotEmpty()) {
                                            out.add(OcrWordBox(word, box.left, box.top, box.right, box.bottom, srcW, srcH))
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
                            if (cont.isActive) cont.resume(emptyList())
                        }
                }
            } ?: emptyList()
        } finally {
            if (safeBmp !== bitmap && !safeBmp.isRecycled) safeBmp.recycle()
        }
    }

    //eng Estimates the median horizontal clockwise skew angle (in degrees) of printed text lines using the shared recognizer.
    suspend fun estimateSkewAngleDegrees(bitmap: Bitmap): Float = withContext(Dispatchers.Default) {
        runCatching {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching 0f
            val safeBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else bitmap
            try {
                val image = InputImage.fromBitmap(safeBmp, 0)
                withTimeoutOrNull(12_000L) {
                    suspendCancellableCoroutine<Float> { cont ->
                        sharedRecognizer.process(image)
                            .addOnSuccessListener { result ->
                                val angles = mutableListOf<Float>()
                                for (block in result.textBlocks) {
                                    for (line in block.lines) {
                                        // Filter out tiny fragments while keeping short table rows and headers
                                        if (line.text.length >= 6) {
                                            val a = line.angle
                                            if (abs(a) <= 8.0f) {
                                                angles.add(a)
                                            }
                                        }
                                    }
                                }
                                val robustAngle = if (angles.size >= 3) {
                                    angles.sort()
                                    val trim = if (angles.size >= 6) angles.size / 5 else 0
                                    val core = angles.subList(trim, angles.size - trim)
                                    if (core.isNotEmpty()) core.average().toFloat() else angles[angles.size / 2]
                                } else {
                                    0f
                                }
                                if (cont.isActive) cont.resume(robustAngle)
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resume(0f)
                            }
                            .addOnCanceledListener {
                                if (cont.isActive) cont.resume(0f)
                            }
                    }
                } ?: 0f
            } finally {
                if (safeBmp !== bitmap && !safeBmp.isRecycled) safeBmp.recycle()
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            CrashLogger.recordNonFatal("OcrUtils.estimateSkewAngleDegrees", err)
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
            lower.contains("hall ticket") || lower.contains("admit card") -> "Hall_Ticket"
            lower.contains("ration card") || lower.contains("civil supplies") -> "Ration_Card"
            lower.contains("aadhaar") || lower.contains("unique identification") -> "Aadhaar_Card"
            lower.contains("permanent account number") || lower.contains("income tax department") -> "PAN_Card"
            lower.contains("driving licence") || lower.contains("driving license") -> "Driving_License"
            lower.contains("meeseva") || lower.contains("pahani") || lower.contains("adangal") -> "Revenue_Record"
            lower.contains("passbook") || lower.contains("ifsc") -> "Bank_Statement"
            lower.contains("tax invoice") -> "Tax_Invoice"
            lower.contains("invoice") -> "Invoice"
            lower.contains("receipt") || lower.contains("challan") -> "Receipt"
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

