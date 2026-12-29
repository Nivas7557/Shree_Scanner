package shree.lumenscan.nativebridge

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class NeuralMaskResult(
    val mask: FloatArray,
    val width: Int,
    val height: Int
)

/**
 * Real On-Device Neural Document Segmentation powered by Play-Services-hosted ML Kit Subject Segmentation.
 * Runs 100% locally on-device (~200 KB client) and returns a pixel-accurate foreground probability mask
 * that fuses with our C++17 contour engine to detect flat, curved, curled, and mixed-edge documents.
 */
object NeuralDocumentSegmenter {
    private val segmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        SubjectSegmentation.getClient(options)
    }

    suspend fun segmentDocumentMask(source: Bitmap): NeuralMaskResult? = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width < 32 || source.height < 32) return@withContext null

        val maxSide = max(source.width, source.height)
        val scale = min(1f, 384f / maxSide.toFloat())
        val targetW = max(32, (source.width * scale).roundToInt())
        val targetH = max(32, (source.height * scale).roundToInt())

        val scaled = if (targetW == source.width && targetH == source.height && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            val resized = Bitmap.createScaledBitmap(source, targetW, targetH, true)
            if (resized.config == Bitmap.Config.ARGB_8888) {
                resized
            } else {
                val argb = resized.copy(Bitmap.Config.ARGB_8888, false)
                if (resized !== source) resized.recycle()
                argb
            }
        }

        try {
            val inputImage = InputImage.fromBitmap(scaled, 0)
            val maskArr = withTimeoutOrNull(2200L) {
                suspendCancellableCoroutine<FloatArray?> { cont ->
                    segmenter.process(inputImage)
                        .addOnSuccessListener { result ->
                            val buf = result.foregroundConfidenceMask
                            val expected = targetW * targetH
                            if (buf != null && buf.capacity() >= expected) {
                                buf.rewind()
                                if (buf.remaining() >= expected) {
                                    val arr = FloatArray(expected)
                                    buf.get(arr)
                                    if (cont.isActive) cont.resume(arr)
                                } else {
                                    if (cont.isActive) cont.resume(null)
                                }
                            } else {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.cancel()
                        }
                }
            } ?: return@withContext null

            // Validate neural mask covers a realistic foreground document region (reject empty/full-noise masks)
            var fgCount = 0
            var centerSum = 0.0
            var centerCnt = 0
            val cx0 = (targetW * 0.25f).toInt()
            val cx1 = (targetW * 0.75f).toInt()
            val cy0 = (targetH * 0.25f).toInt()
            val cy1 = (targetH * 0.75f).toInt()

            for (y in 0 until targetH) {
                val rowOff = y * targetW
                val inCy = y in cy0 until cy1
                for (x in 0 until targetW) {
                    val v = maskArr[rowOff + x]
                    if (v >= 0.48f) fgCount++
                    if (inCy && x in cx0 until cx1) {
                        centerSum += v
                        centerCnt++
                    }
                }
            }

            val fgFrac = fgCount.toFloat() / max(1, maskArr.size).toFloat()
            val centerAvg = if (centerCnt > 0) (centerSum / centerCnt).toFloat() else 0f
            if (fgFrac in 0.12f..0.95f && centerAvg >= 0.35f) {
                NeuralMaskResult(mask = maskArr, width = targetW, height = targetH)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }
}
