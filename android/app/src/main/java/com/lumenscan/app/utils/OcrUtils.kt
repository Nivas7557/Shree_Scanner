package com.lumenscan.app.utils

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs

// On-device OCR helper for extracting copyable document text and estimating printed line skew
object OcrUtils {

    // Extracts full recognized text from a scanned page bitmap safely on a background dispatcher
    suspend fun extractText(bitmap: Bitmap): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            try {
                suspendCancellableCoroutine<String> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            if (cont.isActive) cont.resume(result.text.trim())
                        }
                        .addOnFailureListener { err ->
                            if (cont.isActive) cont.resume("")
                        }
                }
            } finally {
                recognizer.close()
            }
        }
    }

    // Estimates the median horizontal skew angle (in degrees) of detected printed text lines.
    // Returns 0f if OCR is unavailable or if no confident small-angle slant is detected.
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
                                    // Filter out short noise fragments; keep multi-character printed lines
                                    if (line.text.length >= 6) {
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
