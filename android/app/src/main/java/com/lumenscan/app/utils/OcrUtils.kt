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
                }
            } finally {
                recognizer.close()
                if (ocrBmp !== bitmap) ocrBmp.recycle()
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
                }
            } finally {
                recognizer.close()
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
                }
            } finally {
                recognizer.close()
            }
        }.getOrDefault(0f)
    }
}
