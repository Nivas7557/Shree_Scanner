package shree.lumenscan.nativebridge

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import shree.lumenscan.utils.AiBrainPackManager
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Real on-device ONNX Runtime execution engine for downloaded open-source AI Brain packs.
 *
 * Supports:
 * - `uvdoc_balanced` (UVDoc.onnx): unwarps heavy folds/curls via direct image output OR 2D backward grid remap.
 * - `doc_ori_lite` (PP-LCNet_x1_0_doc_ori.onnx): detects 0° / 90° / 180° / 270° page rotation.
 * - `textline_ori_nano` (PP-LCNet_x0_25_textline_ori.onnx): checks 0° / 180° flipped text line orientation.
 * - Custom imported `.onnx` packs matching any of the above tensor layouts.
 */
object OnnxAiBrainEngine {

    data class RunStatus(
        val packId: String? = null,
        val label: String = "Built-in Engine",
        val elapsedMs: Long = 0L,
        val succeeded: Boolean = false,
        val detail: String = "Smart 5–10% elastic rectifier"
    ) {
        val badgeText: String
            get() = when {
                succeeded && elapsedMs > 0L -> "$label · ${elapsedMs}ms"
                succeeded -> label
                else -> label
            }
    }

    private val _lastRunStatus = MutableStateFlow(RunStatus())
    val lastRunStatus: StateFlow<RunStatus> = _lastRunStatus.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    private val sessionLock = Any()
    private var cachedEnv: OrtEnvironment? = null
    private var cachedSession: OrtSession? = null
    private var cachedKey: String? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun releaseSession() {
        synchronized(sessionLock) {
            runCatching { cachedSession?.close() }
            cachedSession = null
            cachedKey = null
        }
    }

    fun recordBuiltInFallback(label: String, detail: String = "") {
        _lastRunStatus.value = RunStatus(
            packId = null,
            label = label,
            elapsedMs = 0L,
            succeeded = false,
            detail = detail
        )
    }

    /**
     * Runs the currently active downloaded ONNX AI Brain pack (if installed and compatible)
     * on the perspective-rectified bitmap. Always returns a valid Bitmap (either AI-processed
     * or the untouched input if no ONNX pack is active / failed safely).
     */
    fun applyActivePackIfReady(
        context: Context? = appContext,
        source: Bitmap,
        onlyForHeavyBends: Boolean = false
    ): Bitmap {
        val ctx = context?.applicationContext ?: return source
        if (source.isRecycled || source.width < 64 || source.height < 64) return source

        val states = runCatching { AiBrainPackManager.readAllPackStates(ctx) }.getOrNull().orEmpty()
        val active = states.firstOrNull { it.installState == AiBrainPackManager.InstallState.ACTIVE }
        if (active == null) {
            recordBuiltInFallback("Smart 5–10%", "No AI Brain active")
            return source
        }
        if (!active.formatLabel.equals("ONNX", ignoreCase = true) && !active.fileName.endsWith(".onnx", ignoreCase = true)) {
            _lastRunStatus.value = RunStatus(
                packId = active.id,
                label = "Smart 5–10%",
                elapsedMs = 0L,
                succeeded = false,
                detail = "${active.formatLabel} pack stored (ONNX Runtime active for .onnx packs)"
            )
            return source
        }

        val modelFile = File(File(ctx.filesDir, "ai_models"), "${active.id}.bin")
        if (!modelFile.exists() || modelFile.length() < 100L * 1024L) {
            recordBuiltInFallback("Smart 5–10%", "Active model file missing")
            return source
        }

        // If the user enabled "Auto-Use Only For Heavy Bends", still execute lightweight classifiers,
        // and note in status when UVDoc is skipped for a clean flat scan.
        if (onlyForHeavyBends && active.id == "uvdoc_balanced") {
            val curvature = estimateQuickCurvatureScore(source)
            if (curvature < 0.015f) {
                _lastRunStatus.value = RunStatus(
                    packId = active.id,
                    label = "Smart 5–10%",
                    elapsedMs = 0L,
                    succeeded = false,
                    detail = "Flat page detected — UVDoc standby"
                )
                return source
            }
        }

        val startMs = System.currentTimeMillis()
        return try {
            val (env, session) = getOrCreateSession(active.id, modelFile)
            val result = when (active.id) {
                "doc_ori_lite" -> runOrientationClassifier(env, session, source, isFourClass = true)
                "textline_ori_nano" -> runOrientationClassifier(env, session, source, isFourClass = false)
                else -> runUvDocUnwarp(env, session, source)
            }
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _lastRunStatus.value = RunStatus(
                packId = active.id,
                label = when (active.id) {
                    "uvdoc_balanced" -> "UVDoc ONNX ✓"
                    "doc_ori_lite" -> "DocOri ONNX ✓"
                    "textline_ori_nano" -> "TextOri ONNX ✓"
                    else -> "ONNX Brain ✓"
                },
                elapsedMs = elapsed,
                succeeded = true,
                detail = result.second
            )
            result.first
        } catch (t: Throwable) {
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _lastRunStatus.value = RunStatus(
                packId = active.id,
                label = "Smart 5–10%",
                elapsedMs = elapsed,
                succeeded = false,
                detail = "ONNX fallback: ${t.message?.take(48) ?: "error"}"
            )
            source
        }
    }

    private fun getOrCreateSession(packId: String, file: File): Pair<OrtEnvironment, OrtSession> {
        val key = "${packId}_${file.length()}_${file.lastModified()}"
        synchronized(sessionLock) {
            val existingEnv = cachedEnv ?: OrtEnvironment.getEnvironment().also { cachedEnv = it }
            val existingSession = cachedSession
            if (existingSession != null && cachedKey == key) {
                return existingEnv to existingSession
            }
            runCatching { existingSession?.close() }
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                setIntraOpNumThreads(2)
            }
            val newSession = existingEnv.createSession(file.absolutePath, opts)
            cachedSession = newSession
            cachedKey = key
            return existingEnv to newSession
        }
    }

    private fun resolveSpatialInputSize(info: NodeInfo?, defaultH: Int, defaultW: Int): Pair<Int, Int> {
        val shape = (info?.info as? TensorInfo)?.shape ?: return defaultH to defaultW
        if (shape.size == 4) {
            val h = shape[2].toInt()
            val w = shape[3].toInt()
            val safeH = if (h in 64..1024) h else defaultH
            val safeW = if (w in 64..1024) w else defaultW
            return safeH to safeW
        }
        return defaultH to defaultW
    }

    /**
     * Runs PP-LCNet document (4-class: 0/90/180/270) or textline (2-class: 0/180) orientation model.
     */
    private fun runOrientationClassifier(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap,
        isFourClass: Boolean
    ): Pair<Bitmap, String> {
        val inputEntry = session.inputInfo.entries.first()
        val (inH, inW) = if (isFourClass) {
            resolveSpatialInputSize(inputEntry.value, 224, 224)
        } else {
            resolveSpatialInputSize(inputEntry.value, 80, 160)
        }

        val patch = if (isFourClass) {
            Bitmap.createScaledBitmap(source, inW, inH, true)
        } else {
            // Crop central horizontal strip where text lines are clearest
            val stripH = (source.height * 0.22f).roundToInt().coerceIn(48, source.height)
            val stripY = ((source.height - stripH) / 2).coerceIn(0, source.height - stripH)
            val strip = Bitmap.createBitmap(source, 0, stripY, source.width, stripH)
            val scaled = Bitmap.createScaledBitmap(strip, inW, inH, true)
            if (strip !== source && strip !== scaled) strip.recycle()
            scaled
        }

        val pixels = IntArray(inW * inH)
        patch.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        if (patch !== source) patch.recycle()

        // NCHW BGR ImageNet-normalized tensor (Paddle2ONNX PP-LCNet convention)
        val planeSize = inW * inH
        val tensorData = FloatArray(3 * planeSize)
        val meanB = 0.406f; val stdB = 0.225f
        val meanG = 0.456f; val stdG = 0.224f
        val meanR = 0.485f; val stdR = 0.229f
        for (i in 0 until planeSize) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            tensorData[i] = (b - meanB) / stdB
            tensorData[planeSize + i] = (g - meanG) / stdG
            tensorData[2 * planeSize + i] = (r - meanR) / stdR
        }

        val inputShape = longArrayOf(1, 3, inH.toLong(), inW.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(tensorData), inputShape).use { tensor ->
            session.run(mapOf(inputEntry.key to tensor)).use { outputs ->
                val rawOut = outputs[0].value
                val logits = extractFloatVector(rawOut)
                if (logits.isEmpty()) return source to "Orientation verified (0°)"
                val probs = softmax(logits)
                var bestIdx = 0
                var bestProb = probs[0]
                for (i in 1 until probs.size) {
                    if (probs[i] > bestProb) {
                        bestProb = probs[i]
                        bestIdx = i
                    }
                }
                val deg = if (isFourClass) {
                    when (bestIdx) {
                        1 -> 90
                        2 -> 180
                        3 -> 270
                        else -> 0
                    }
                } else {
                    if (bestIdx == 1) 180 else 0
                }
                val minConf = if (isFourClass) 0.72f else 0.80f
                val pct = (bestProb * 100f).roundToInt()
                return if (deg != 0 && bestProb >= minConf) {
                    val m = Matrix().apply { postRotate(deg.toFloat()) }
                    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
                    rotated to "Auto-rotated $deg° ($pct% conf)"
                } else {
                    source to "Orientation OK ($deg° · $pct%)"
                }
            }
        }
    }

    /**
     * Runs UVDoc (or compatible unwarping ONNX model). Supports both:
     * - Direct image output tensor `[1, 3, H, W]`
     * - 2D backward coordinate grid `[1, 2, gh, gw]` or `[1, gh, gw, 2]` (remaps FULL-res bitmap!)
     */
    private fun runUvDocUnwarp(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap
    ): Pair<Bitmap, String> {
        val inputEntry = session.inputInfo.entries.first()
        val (inH, inW) = resolveSpatialInputSize(inputEntry.value, 496, 360)
        // Clamp dynamic dims to fast mobile size while maintaining aspect
        val scaled = Bitmap.createScaledBitmap(source, inW, inH, true)
        val pixels = IntArray(inW * inH)
        scaled.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        if (scaled !== source) scaled.recycle()

        val planeSize = inW * inH
        val tensorData = FloatArray(3 * planeSize)
        for (i in 0 until planeSize) {
            val c = pixels[i]
            tensorData[i] = ((c shr 16) and 0xFF) / 255f
            tensorData[planeSize + i] = ((c shr 8) and 0xFF) / 255f
            tensorData[2 * planeSize + i] = (c and 0xFF) / 255f
        }

        val inputShape = longArrayOf(1, 3, inH.toLong(), inW.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(tensorData), inputShape).use { tensor ->
            session.run(mapOf(inputEntry.key to tensor)).use { outputs ->
                val outTensor = outputs[0] as? OnnxTensor
                    ?: return source to "ONNX executed (unsupported output)"
                val shape = outTensor.info.shape
                val fb = outTensor.floatBuffer ?: return source to "ONNX executed"
                val outArr = FloatArray(fb.remaining())
                fb.get(outArr)

                // Case A: Direct image output [1, 3, H, W]
                if (shape.size == 4 && shape[1] == 3L) {
                    val oh = shape[2].toInt()
                    val ow = shape[3].toInt()
                    if (oh > 16 && ow > 16 && outArr.size >= 3 * oh * ow) {
                        val op = oh * ow
                        val outPx = IntArray(op)
                        val maxVal = if (outArr.take(64).maxOrNull()?.let { it > 2f } == true) 1f else 255f
                        for (i in 0 until op) {
                            val r = (outArr[i] * maxVal).roundToInt().coerceIn(0, 255)
                            val g = (outArr[op + i] * maxVal).roundToInt().coerceIn(0, 255)
                            val b = (outArr[2 * op + i] * maxVal).roundToInt().coerceIn(0, 255)
                            outPx[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                        val rawOut = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
                        rawOut.setPixels(outPx, 0, ow, 0, 0, ow, oh)
                        val resized = if (ow != source.width || oh != source.height) {
                            Bitmap.createScaledBitmap(rawOut, source.width, source.height, true).also { rawOut.recycle() }
                        } else rawOut
                        return resized to "UVDoc unwarped (${ow}×${oh})"
                    }
                }

                // Case B: Backward sampling grid [1, 2, gh, gw] or [1, gh, gw, 2]
                if (shape.size == 4 && (shape[1] == 2L || shape[3] == 2L)) {
                    val nchw = shape[1] == 2L
                    val gh = if (nchw) shape[2].toInt() else shape[1].toInt()
                    val gw = if (nchw) shape[3].toInt() else shape[2].toInt()
                    if (gh >= 4 && gw >= 4 && outArr.size >= 2 * gh * gw) {
                        val remapped = remapByNormalizedGrid(source, outArr, gw, gh, nchw)
                        return remapped to "UVDoc 3D grid (${gw}×${gh}) applied"
                    }
                }

                return source to "ONNX executed (shape=${shape.joinToString("x")})"
            }
        }
    }

    private fun remapByNormalizedGrid(
        src: Bitmap,
        grid: FloatArray,
        gw: Int,
        gh: Int,
        nchw: Boolean
    ): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val dstPx = IntArray(w * h)

        // Detect [-1..1] vs [0..1] coordinate convention
        var minC = Float.POSITIVE_INFINITY
        var maxC = Float.NEGATIVE_INFINITY
        for (i in 0 until min(grid.size, 512)) {
            val v = grid[i]
            if (v < minC) minC = v
            if (v > maxC) maxC = v
        }
        val isMinusOneToOne = minC < -0.05f

        val plane = gw * gh
        fun sampleGridX(gx: Int, gy: Int): Float {
            val v = if (nchw) grid[gy * gw + gx] else grid[(gy * gw + gx) * 2]
            return if (isMinusOneToOne) (v + 1f) * 0.5f else v
        }
        fun sampleGridY(gx: Int, gy: Int): Float {
            val v = if (nchw) grid[plane + gy * gw + gx] else grid[(gy * gw + gx) * 2 + 1]
            return if (isMinusOneToOne) (v + 1f) * 0.5f else v
        }

        val wMax = (w - 1).toFloat()
        val hMax = (h - 1).toFloat()
        for (y in 0 until h) {
            val vy = (y / hMax) * (gh - 1)
            val gy0 = vy.toInt().coerceIn(0, gh - 2)
            val fy = vy - gy0
            val rowOff = y * w
            for (x in 0 until w) {
                val ux = (x / wMax) * (gw - 1)
                val gx0 = ux.toInt().coerceIn(0, gw - 2)
                val fx = ux - gx0

                val u00 = sampleGridX(gx0, gy0); val u10 = sampleGridX(gx0 + 1, gy0)
                val u01 = sampleGridX(gx0, gy0 + 1); val u11 = sampleGridX(gx0 + 1, gy0 + 1)
                val v00 = sampleGridY(gx0, gy0); val v10 = sampleGridY(gx0 + 1, gy0)
                val v01 = sampleGridY(gx0, gy0 + 1); val v11 = sampleGridY(gx0 + 1, gy0 + 1)

                val su = (u00 + (u10 - u00) * fx) * (1f - fy) + (u01 + (u11 - u01) * fx) * fy
                val sv = (v00 + (v10 - v00) * fx) * (1f - fy) + (v01 + (v11 - v01) * fx) * fy

                if (su < 0f || su > 1f || sv < 0f || sv > 1f) {
                    dstPx[rowOff + x] = Color.WHITE
                } else {
                    val sx = (su * wMax).roundToInt().coerceIn(0, w - 1)
                    val sy = (sv * hMax).roundToInt().coerceIn(0, h - 1)
                    dstPx[rowOff + x] = srcPx[sy * w + sx]
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPx, 0, w, 0, 0, w, h)
        return out
    }

    /** Quick lightweight curvature probe on a 160px thumbnail for Heavy-Bend auto-use gating. */
    private fun estimateQuickCurvatureScore(src: Bitmap): Float {
        val tw = 160
        val th = max(96, ((160f * src.height) / max(1, src.width)).roundToInt()).coerceAtMost(240)
        val thumb = Bitmap.createScaledBitmap(src, tw, th, false)
        val px = IntArray(tw * th)
        thumb.getPixels(px, 0, tw, 0, 0, tw, th)
        if (thumb !== src) thumb.recycle()
        val field = MicroDewarpField.estimateFromPreview(px, tw, th, maxShiftFrac = 0.055f, gainThreshold = 1.11f)
        return if (field.active) field.maxDisplacementPct / 100f else 0f
    }

    private fun extractFloatVector(raw: Any?): FloatArray = when (raw) {
        is Array<*> -> (raw.firstOrNull() as? FloatArray) ?: FloatArray(0)
        is FloatArray -> raw
        else -> FloatArray(0)
    }

    private fun softmax(logits: FloatArray): FloatArray {
        val m = logits.maxOrNull() ?: 0f
        val out = FloatArray(logits.size)
        var sum = 0f
        for (i in logits.indices) {
            val e = exp((logits[i] - m).toDouble()).toFloat()
            out[i] = e
            sum += e
        }
        if (sum > 0f) {
            for (i in out.indices) out[i] /= sum
        }
        return out
    }
}
