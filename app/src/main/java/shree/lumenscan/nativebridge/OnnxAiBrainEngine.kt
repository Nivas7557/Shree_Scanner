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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import shree.lumenscan.utils.AiBrainPackManager
import shree.lumenscan.utils.CrashLogger
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Real on-device ONNX Runtime execution engine for user-downloaded open-source AI Brain packs.
 * Leaves the existing inbuilt scanning & filtering engine completely untouched when no ONNX pack is active.
 *
 * Exposes live [RunPhase] state (`IDLE_BUILTIN`, `WARMING_UP`, `READY`, `PROCESSING`, `COMPLETED`, `STANDBY`, `ERROR`)
 * so the scanning viewfinder, Filter Studio, and Settings show unmistakable real-time status.
 */
object OnnxAiBrainEngine {

    enum class RunPhase {
        IDLE_BUILTIN,
        WARMING_UP,
        READY,
        PROCESSING,
        COMPLETED,
        STANDBY,
        ERROR
    }

    data class RunStatus(
        val phase: RunPhase = RunPhase.IDLE_BUILTIN,
        val packId: String? = null,
        val label: String = "Built-in Engine",
        val elapsedMs: Long = 0L,
        val succeeded: Boolean = false,
        val detail: String = "Inbuilt engine unchanged"
    ) {
        val isBusy: Boolean
            get() = phase == RunPhase.WARMING_UP || phase == RunPhase.PROCESSING

        val badgeText: String
            get() = when (phase) {
                RunPhase.WARMING_UP -> "Warming up $label…"
                RunPhase.PROCESSING -> "$label processing…"
                RunPhase.READY -> "$label ready"
                RunPhase.COMPLETED -> if (elapsedMs > 0L) "$label ✓ · ${elapsedMs}ms" else "$label ✓"
                RunPhase.STANDBY -> "$label standby"
                RunPhase.ERROR -> "$label fallback"
                RunPhase.IDLE_BUILTIN -> label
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

    private fun packShortLabel(packId: String): String = when (packId) {
        "uvdoc_balanced" -> "UVDoc ONNX"
        "doc_ori_lite" -> "DocOri ONNX"
        "textline_ori_nano" -> "TextOri ONNX"
        else -> "ONNX Brain"
    }

    private fun resolveActiveModelFile(ctx: Context): Pair<AiBrainPackManager.PackState, File>? {
        val states = runCatching { AiBrainPackManager.readAllPackStates(ctx) }.getOrNull().orEmpty()
        val active = states.firstOrNull { it.installState == AiBrainPackManager.InstallState.ACTIVE }
            ?: return null
        val file = File(File(ctx.filesDir, "ai_models"), "${active.id}.bin")
        return active to file
    }

    private fun isOnnxPack(pack: AiBrainPackManager.PackState): Boolean {
        return pack.formatLabel.equals("ONNX", ignoreCase = true) ||
            pack.fileName.endsWith(".onnx", ignoreCase = true)
    }

    fun releaseSession(resetStatus: Boolean = true) {
        synchronized(sessionLock) {
            runCatching { cachedSession?.close() }
            cachedSession = null
            cachedKey = null
        }
        if (resetStatus) {
            _lastRunStatus.value = RunStatus()
        }
    }

    fun recordBuiltInIdle(detail: String = "Inbuilt engine active") {
        _lastRunStatus.value = RunStatus(
            phase = RunPhase.IDLE_BUILTIN,
            packId = null,
            label = "Built-in Engine",
            elapsedMs = 0L,
            succeeded = false,
            detail = detail
        )
    }

    /**
     * Pre-warms the currently active downloaded `.onnx` AI Brain session on a background IO thread
     * so the scanning screen displays live `WARMING_UP` -> `READY` feedback before the first capture.
     */
    suspend fun warmUpActivePack(context: Context) = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        appContext = ctx
        val pair = resolveActiveModelFile(ctx)
        if (pair == null) {
            releaseSession(resetStatus = true)
            return@withContext
        }
        val (active, modelFile) = pair
        if (!isOnnxPack(active)) {
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.STANDBY,
                packId = active.id,
                label = "${active.formatLabel} Pack",
                elapsedMs = 0L,
                succeeded = false,
                detail = "Verify only · ONNX Runtime runs .onnx packs"
            )
            return@withContext
        }
        if (!modelFile.exists() || modelFile.length() < 100L * 1024L) {
            releaseSession(resetStatus = false)
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.ERROR,
                packId = active.id,
                label = packShortLabel(active.id),
                elapsedMs = 0L,
                succeeded = false,
                detail = "Model file missing"
            )
            return@withContext
        }

        val shortName = packShortLabel(active.id)
        val key = "${active.id}:${modelFile.length()}:${modelFile.lastModified()}"
        val alreadyWarm = synchronized(sessionLock) { cachedSession != null && cachedKey == key }
        if (alreadyWarm) {
            if (_lastRunStatus.value.phase != RunPhase.COMPLETED && _lastRunStatus.value.phase != RunPhase.PROCESSING) {
                _lastRunStatus.value = RunStatus(
                    phase = RunPhase.READY,
                    packId = active.id,
                    label = shortName,
                    elapsedMs = 0L,
                    succeeded = true,
                    detail = "Session warm in RAM"
                )
            }
            return@withContext
        }

        val startMs = System.currentTimeMillis()
        _lastRunStatus.value = RunStatus(
            phase = RunPhase.WARMING_UP,
            packId = active.id,
            label = shortName,
            elapsedMs = 0L,
            succeeded = false,
            detail = "Loading ONNX weights…"
        )
        runCatching {
            getOrCreateSession(active.id, modelFile)
        }.onSuccess {
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.READY,
                packId = active.id,
                label = shortName,
                elapsedMs = elapsed,
                succeeded = true,
                detail = "Warm & ready (${elapsed}ms)"
            )
        }.onFailure { err ->
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.ERROR,
                packId = active.id,
                label = shortName,
                elapsedMs = 0L,
                succeeded = false,
                detail = err.message?.take(60) ?: "Could not load ONNX session"
            )
        }
    }

    /**
     * Checks quickly whether a downloaded `.onnx` AI Brain pack is currently active and present on disk.
     */
    fun hasActiveOnnxPack(context: Context? = appContext): Boolean {
        val ctx = context?.applicationContext ?: return false
        val pair = resolveActiveModelFile(ctx) ?: return false
        return isOnnxPack(pair.first) && pair.second.exists() && pair.second.length() >= 100L * 1024L
    }

    /**
     * Runs the active downloaded `.onnx` AI Brain pack on the perspective-cropped RGB bitmap.
     * Returns `(outputBitmap, wasAppliedByOnnx)`. On standby/error/inactive, returns `(source, false)`
     * so the caller can keep using the untouched inbuilt engine cleanly.
     */
    fun applyActivePackIfReady(
        context: Context? = appContext,
        source: Bitmap,
        onlyForHeavyBends: Boolean = false
    ): Pair<Bitmap, Boolean> {
        val ctx = context?.applicationContext ?: return source to false
        appContext = ctx
        if (source.isRecycled || source.width < 64 || source.height < 64) return source to false

        val pair = resolveActiveModelFile(ctx)
        if (pair == null) {
            recordBuiltInIdle("No AI Brain active")
            return source to false
        }
        val (active, modelFile) = pair
        if (!isOnnxPack(active)) {
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.STANDBY,
                packId = active.id,
                label = "${active.formatLabel} Pack",
                elapsedMs = 0L,
                succeeded = false,
                detail = "Verify only · ONNX Runtime runs .onnx packs"
            )
            return source to false
        }
        val shortName = packShortLabel(active.id)
        if (!modelFile.exists() || modelFile.length() < 100L * 1024L) {
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.ERROR,
                packId = active.id,
                label = shortName,
                elapsedMs = 0L,
                succeeded = false,
                detail = "Active model file missing"
            )
            return source to false
        }

        if (onlyForHeavyBends && active.id == "uvdoc_balanced") {
            val curvature = estimateQuickCurvatureScore(source)
            if (curvature < 0.015f) {
                _lastRunStatus.value = RunStatus(
                    phase = RunPhase.STANDBY,
                    packId = active.id,
                    label = shortName,
                    elapsedMs = 0L,
                    succeeded = false,
                    detail = "Flat page · using inbuilt engine"
                )
                return source to false
            }
        }

        val startMs = System.currentTimeMillis()
        val key = "${active.id}:${modelFile.length()}:${modelFile.lastModified()}"
        val needsWarmup = synchronized(sessionLock) { cachedSession == null || cachedKey != key }
        _lastRunStatus.value = RunStatus(
            phase = if (needsWarmup) RunPhase.WARMING_UP else RunPhase.PROCESSING,
            packId = active.id,
            label = shortName,
            elapsedMs = 0L,
            succeeded = false,
            detail = if (needsWarmup) "Loading ONNX session…" else "Running neural inference…"
        )

        return try {
            val (env, session) = getOrCreateSession(active.id, modelFile)
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.PROCESSING,
                packId = active.id,
                label = shortName,
                elapsedMs = 0L,
                succeeded = false,
                detail = "Processing ${source.width}×${source.height}px…"
            )
            val result = when (active.id) {
                "doc_ori_lite" -> runOrientationClassifier(env, session, source, isFourClass = true)
                "textline_ori_nano" -> runOrientationClassifier(env, session, source, isFourClass = false)
                else -> runUvDocUnwarp(env, session, source)
            }
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.COMPLETED,
                packId = active.id,
                label = shortName,
                elapsedMs = elapsed,
                succeeded = true,
                detail = result.second
            )
            result.first to true
        } catch (t: Throwable) {
            CrashLogger.recordNonFatal("OnnxAiBrainEngine.process(${active.id})", t)
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _lastRunStatus.value = RunStatus(
                phase = RunPhase.ERROR,
                packId = active.id,
                label = shortName,
                elapsedMs = elapsed,
                succeeded = false,
                detail = t.message?.take(60) ?: "Fallback to inbuilt engine"
            )
            source to false
        }
    }

    private fun getOrCreateSession(packId: String, file: File): Pair<OrtEnvironment, OrtSession> {
        val key = "$packId:${file.length()}:${file.lastModified()}"
        synchronized(sessionLock) {
            val existingEnv = cachedEnv
            val existingSession = cachedSession
            if (existingEnv != null && existingSession != null && cachedKey == key) {
                return existingEnv to existingSession
            }
            runCatching { existingSession?.close() }
            val env = existingEnv ?: OrtEnvironment.getEnvironment().also { cachedEnv = it }
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                setIntraOpNumThreads(max(1, min(4, Runtime.getRuntime().availableProcessors() / 2)))
            }
            val session = env.createSession(file.absolutePath, opts)
            cachedSession = session
            cachedKey = key
            return env to session
        }
    }

    private fun resolveInputSpec(info: NodeInfo?, defaultH: Int, defaultW: Int): Triple<Int, Int, Boolean> {
        val shape = (info?.info as? TensorInfo)?.shape ?: return Triple(defaultH, defaultW, true)
        if (shape.size != 4) return Triple(defaultH, defaultW, true)
        val nchw = shape[1] == 3L || (shape[3] != 3L && shape[1] <= 4L)
        val rawH = if (nchw) shape[2] else shape[1]
        val rawW = if (nchw) shape[3] else shape[2]
        val h = if (rawH > 16L && rawH <= 2048L) rawH.toInt() else defaultH
        val w = if (rawW > 16L && rawW <= 2048L) rawW.toInt() else defaultW
        return Triple(h, w, nchw)
    }

    private fun estimateQuickCurvatureScore(bmp: Bitmap): Float {
        val probeW = 160
        val probeH = max(96, (bmp.height * probeW / max(1, bmp.width)).coerceAtMost(240))
        val scaled = Bitmap.createScaledBitmap(bmp, probeW, probeH, true)
        val px = IntArray(probeW * probeH)
        scaled.getPixels(px, 0, probeW, 0, 0, probeW, probeH)
        if (scaled !== bmp) scaled.recycle()
        val field = MicroDewarpField.estimateFromPreview(px, probeW, probeH)
        return if (field.active) field.maxDisplacementPct / 100f else 0f
    }

    private fun runOrientationClassifier(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap,
        isFourClass: Boolean
    ): Pair<Bitmap, String> {
        val inputName = session.inputNames.firstOrNull() ?: error("No ONNX input tensor")
        val (inH, inW, nchw) = resolveInputSpec(
            session.inputInfo[inputName],
            defaultH = if (isFourClass) 224 else 80,
            defaultW = if (isFourClass) 224 else 160
        )
        val safeSource = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else source
        val scaled = Bitmap.createScaledBitmap(safeSource, inW, inH, true)
        val px = IntArray(inW * inH)
        try {
            scaled.getPixels(px, 0, inW, 0, 0, inW, inH)
        } finally {
            if (scaled !== safeSource && !scaled.isRecycled) scaled.recycle()
            if (safeSource !== source && !safeSource.isRecycled) safeSource.recycle()
        }

        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        val buf = FloatBuffer.allocate(3 * inH * inW)
        val plane = inH * inW

        if (nchw) {
            for (i in 0 until plane) {
                val c = px[i]
                val b = ((c and 0xFF) / 255f - mean[0]) / std[0]
                val g = (((c shr 8) and 0xFF) / 255f - mean[1]) / std[1]
                val r = (((c shr 16) and 0xFF) / 255f - mean[2]) / std[2]
                buf.put(i, b)
                buf.put(plane + i, g)
                buf.put(plane * 2 + i, r)
            }
        } else {
            var idx = 0
            for (i in 0 until plane) {
                val c = px[i]
                buf.put(idx++, ((c and 0xFF) / 255f - mean[0]) / std[0])
                buf.put(idx++, (((c shr 8) and 0xFF) / 255f - mean[1]) / std[1])
                buf.put(idx++, (((c shr 16) and 0xFF) / 255f - mean[2]) / std[2])
            }
        }
        buf.rewind()

        val shape = if (nchw) longArrayOf(1, 3, inH.toLong(), inW.toLong()) else longArrayOf(1, inH.toLong(), inW.toLong(), 3)
        return OnnxTensor.createTensor(env, buf, shape).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { out ->
                if (out.size() <= 0) error("Empty classifier output")
                val outTensor = out[0] as? OnnxTensor ?: error("Unexpected classifier output")
                val fb = outTensor.floatBuffer
                val n = fb.remaining()
                if (n <= 0) error("Empty classifier logits")
                val logits = FloatArray(n) { fb.get() }
                val probs = softmax(logits)
                var bestIdx = 0
                for (i in 1 until probs.size) {
                    if (probs[i] > probs[bestIdx]) bestIdx = i
                }
                val confPct = (probs[bestIdx] * 100f).roundToInt()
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
                val correction = (360 - deg) % 360
                if (correction != 0 && probs[bestIdx] >= 0.72f) {
                    val m = Matrix().apply { postRotate(correction.toFloat()) }
                    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
                    rotated to "Rotated ${correction}° ($confPct%)"
                } else {
                    source to "Verified upright ($deg°, $confPct%)"
                }
            }
        }
    }

    private fun runUvDocUnwarp(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap
    ): Pair<Bitmap, String> {
        val inputName = session.inputNames.firstOrNull() ?: error("No ONNX input tensor")
        val (inH, inW, nchw) = resolveInputSpec(session.inputInfo[inputName], defaultH = 712, defaultW = 488)

        val safeSource = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else source
        val scaled = Bitmap.createScaledBitmap(safeSource, inW, inH, true)
        val px = IntArray(inW * inH)
        try {
            scaled.getPixels(px, 0, inW, 0, 0, inW, inH)
        } finally {
            if (scaled !== safeSource && !scaled.isRecycled) scaled.recycle()
            if (safeSource !== source && !safeSource.isRecycled) safeSource.recycle()
        }

        val buf = FloatBuffer.allocate(3 * inH * inW)
        val plane = inH * inW
        if (nchw) {
            for (i in 0 until plane) {
                val c = px[i]
                buf.put(i, ((c shr 16) and 0xFF) / 255f)
                buf.put(plane + i, ((c shr 8) and 0xFF) / 255f)
                buf.put(plane * 2 + i, (c and 0xFF) / 255f)
            }
        } else {
            var idx = 0
            for (i in 0 until plane) {
                val c = px[i]
                buf.put(idx++, ((c shr 16) and 0xFF) / 255f)
                buf.put(idx++, ((c shr 8) and 0xFF) / 255f)
                buf.put(idx++, (c and 0xFF) / 255f)
            }
        }
        buf.rewind()

        val shape = if (nchw) longArrayOf(1, 3, inH.toLong(), inW.toLong()) else longArrayOf(1, inH.toLong(), inW.toLong(), 3)
        return OnnxTensor.createTensor(env, buf, shape).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { out ->
                if (out.size() <= 0) error("Empty UVDoc output")
                val outTensor = out[0] as? OnnxTensor ?: error("Unexpected UVDoc output")
                val outShape = outTensor.info.shape
                val fb = outTensor.floatBuffer
                val data = FloatArray(fb.remaining()) { fb.get() }

                // Case 1: Backward coordinate grid [1, 2, gh, gw] or [1, gh, gw, 2]
                if (outShape.size == 4 && (outShape[1] == 2L || outShape[3] == 2L)) {
                    val gridNchw = outShape[1] == 2L
                    val gh = (if (gridNchw) outShape[2] else outShape[1]).toInt().coerceAtLeast(2)
                    val gw = (if (gridNchw) outShape[3] else outShape[2]).toInt().coerceAtLeast(2)
                    val unwarped = remapBitmapWithGrid(source, data, gw, gh, gridNchw)
                    unwarped to "3D grid ${gw}×${gh}"
                }
                // Case 2: Direct unwarped RGB image [1, 3, oh, ow] or [1, oh, ow, 3]
                else if (outShape.size == 4 && (outShape[1] == 3L || outShape[3] == 3L)) {
                    val imgNchw = outShape[1] == 3L
                    val oh = (if (imgNchw) outShape[2] else outShape[1]).toInt().coerceAtLeast(16)
                    val ow = (if (imgNchw) outShape[3] else outShape[2]).toInt().coerceAtLeast(16)
                    val outBmp = tensorRgbToBitmap(data, ow, oh, imgNchw)
                    val finalBmp = if (outBmp.width != source.width || outBmp.height != source.height) {
                        Bitmap.createScaledBitmap(outBmp, source.width, source.height, true).also {
                            if (it !== outBmp) outBmp.recycle()
                        }
                    } else {
                        outBmp
                    }
                    finalBmp to "Direct ${ow}×${oh}"
                } else {
                    error("Unsupported output shape: ${outShape.contentToString()}")
                }
            }
        }
    }

    private fun remapBitmapWithGrid(
        src: Bitmap,
        grid: FloatArray,
        gw: Int,
        gh: Int,
        nchw: Boolean
    ): Bitmap {
        val w = src.width
        val h = src.height
        val plane = gw * gh
        if (grid.size < plane * 2) error("Invalid UVDoc grid size: ${grid.size} < ${plane * 2}")
        val readableSrc = if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else src
        val srcPx = IntArray(w * h)
        try {
            readableSrc.getPixels(srcPx, 0, w, 0, 0, w, h)
        } finally {
            if (readableSrc !== src && !readableSrc.isRecycled) readableSrc.recycle()
        }
        val dstPx = IntArray(w * h)

        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in grid) {
            if (v.isFinite()) {
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        if (!minVal.isFinite() || !maxVal.isFinite()) {
            error("UVDoc grid contains only non-finite values")
        }
        val isNegOneToOne = minVal < -0.05f || (maxVal <= 1.25f && minVal < 0f)

        fun sampleGrid(c: Int, gx: Int, gy: Int): Float {
            val raw = if (nchw) grid[c * plane + gy * gw + gx] else grid[(gy * gw + gx) * 2 + c]
            val finiteRaw = if (raw.isFinite()) raw else 0f
            return if (isNegOneToOne) (finiteRaw + 1f) * 0.5f else finiteRaw
        }

        for (y in 0 until h) {
            val v = (y.toFloat() / max(1, h - 1)) * (gh - 1)
            val gy0 = v.toInt().coerceIn(0, gh - 2)
            val gy1 = gy0 + 1
            val fy = v - gy0
            val rowOff = y * w
            for (x in 0 until w) {
                val u = (x.toFloat() / max(1, w - 1)) * (gw - 1)
                val gx0 = u.toInt().coerceIn(0, gw - 2)
                val gx1 = gx0 + 1
                val fx = u - gx0

                val su = bilinear(
                    sampleGrid(0, gx0, gy0),
                    sampleGrid(0, gx1, gy0),
                    sampleGrid(0, gx0, gy1),
                    sampleGrid(0, gx1, gy1),
                    fx,
                    fy
                ).coerceIn(0f, 1f)
                val sv = bilinear(
                    sampleGrid(1, gx0, gy0),
                    sampleGrid(1, gx1, gy0),
                    sampleGrid(1, gx0, gy1),
                    sampleGrid(1, gx1, gy1),
                    fx,
                    fy
                ).coerceIn(0f, 1f)

                dstPx[rowOff + x] = sampleRgbBilinear(srcPx, w, h, su * (w - 1), sv * (h - 1))
            }
        }
        return Bitmap.createBitmap(dstPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun tensorRgbToBitmap(data: FloatArray, w: Int, h: Int, nchw: Boolean): Bitmap {
        val plane = w * h
        if (data.size < plane * 3) error("Invalid UVDoc RGB tensor size: ${data.size} < ${plane * 3}")
        val px = IntArray(plane)
        var maxV = 0f
        val checkLen = min(data.size, 4096)
        for (i in 0 until checkLen) if (data[i] > maxV) maxV = data[i]
        val scale255 = maxV <= 1.5f
        if (nchw) {
            for (i in 0 until plane) {
                val r = clampByte(data[i] * if (scale255) 255f else 1f)
                val g = clampByte(data[plane + i] * if (scale255) 255f else 1f)
                val b = clampByte(data[plane * 2 + i] * if (scale255) 255f else 1f)
                px[i] = Color.rgb(r, g, b)
            }
        } else {
            var idx = 0
            for (i in 0 until plane) {
                val r = clampByte(data[idx++] * if (scale255) 255f else 1f)
                val g = clampByte(data[idx++] * if (scale255) 255f else 1f)
                val b = clampByte(data[idx++] * if (scale255) 255f else 1f)
                px[i] = Color.rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun bilinear(q00: Float, q10: Float, q01: Float, q11: Float, fx: Float, fy: Float): Float {
        val top = q00 + (q10 - q00) * fx
        val bot = q01 + (q11 - q01) * fx
        return top + (bot - top) * fy
    }

    private fun sampleRgbBilinear(px: IntArray, w: Int, h: Int, sx: Float, sy: Float): Int {
        val x0 = sx.toInt().coerceIn(0, w - 1)
        val y0 = sy.toInt().coerceIn(0, h - 1)
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val fx = (sx - x0).coerceIn(0f, 1f)
        val fy = (sy - y0).coerceIn(0f, 1f)

        val c00 = px[y0 * w + x0]
        val c10 = px[y0 * w + x1]
        val c01 = px[y1 * w + x0]
        val c11 = px[y1 * w + x1]

        val r = clampByte(bilinear(((c00 shr 16) and 0xFF).toFloat(), ((c10 shr 16) and 0xFF).toFloat(), ((c01 shr 16) and 0xFF).toFloat(), ((c11 shr 16) and 0xFF).toFloat(), fx, fy))
        val g = clampByte(bilinear(((c00 shr 8) and 0xFF).toFloat(), ((c10 shr 8) and 0xFF).toFloat(), ((c01 shr 8) and 0xFF).toFloat(), ((c11 shr 8) and 0xFF).toFloat(), fx, fy))
        val b = clampByte(bilinear((c00 and 0xFF).toFloat(), (c10 and 0xFF).toFloat(), (c01 and 0xFF).toFloat(), (c11 and 0xFF).toFloat(), fx, fy))
        return Color.rgb(r, g, b)
    }

    private fun clampByte(v: Float): Int = v.roundToInt().coerceIn(0, 255)

    private fun softmax(logits: FloatArray): FloatArray {
        if (logits.isEmpty()) return logits
        val maxLogit = logits.maxOrNull() ?: 0f
        var sum = 0f
        val exps = FloatArray(logits.size) { i ->
            exp((logits[i] - maxLogit).toDouble()).toFloat().also { sum += it }
        }
        return if (sum > 0f) FloatArray(logits.size) { i -> exps[i] / sum } else exps
    }
}
