package com.lumenscan.app.utils

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import com.lumenscan.app.nativebridge.NativeScannerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.max

/**
 * 100% On-Device, Zero-Cloud, Zero-API-Key Telugu (tel+eng) OCR Engine.
 *
 * Uses Tesseract4Android OpenMP + official `tessdata_fast` models (~6.7 MB one-time local download
 * saved in app-private storage) combined with LumenScan's C++ Ink Recovery preprocessor so
 * Telugu documents, bilingual Meeseva/Aadhaar/Revenue certificates, and handwritten-print mixes
 * run cleanly and completely offline.
 */
object TeluguTesseractEngine {

    private const val TESSDATA_DIR = "tessdata"
    private const val TEL_FILE = "tel.traineddata"
    private const val ENG_FILE = "eng.traineddata"
    private const val TEL_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/tel.traineddata"
    private const val ENG_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata"
    private const val MIN_VALID_BYTES = 500_000L

    private val engineMutex = Mutex()

    data class RecognizedLine(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val height: Int get() = max(8, bottom - top)
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    data class TeluguOcrResult(
        val plainText: String,
        val lines: List<RecognizedLine>,
        val wordBoxes: List<OcrUtils.OcrWordBox>,
        val meanConfidence: Int,
        val usedInkRecovery: Boolean,
        val score: Float
    )

    private fun tessDataDir(context: Context): File =
        File(context.filesDir, TESSDATA_DIR)

    private fun telFile(context: Context): File =
        File(tessDataDir(context), TEL_FILE)

    private fun engFile(context: Context): File =
        File(tessDataDir(context), ENG_FILE)

    // Returns true once the local Telugu traineddata file is downloaded and intact on device.
    fun isTeluguPackReady(context: Context): Boolean {
        val tf = telFile(context)
        return tf.exists() && tf.length() >= MIN_VALID_BYTES
    }

    // Returns true when both Telugu and English traineddata packs exist for seamless bilingual tel+eng OCR.
    fun isBilingualReady(context: Context): Boolean {
        val ef = engFile(context)
        return isTeluguPackReady(context) && ef.exists() && ef.length() >= MIN_VALID_BYTES
    }

    fun installedPackSizeMb(context: Context): Float {
        val bytes = listOf(telFile(context), engFile(context))
            .filter { it.exists() }
            .sumOf { it.length() }
        return bytes / (1024f * 1024f)
    }

    fun deletePack(context: Context): Boolean = runCatching {
        val dir = tessDataDir(context)
        if (!dir.exists()) return@runCatching true
        dir.listFiles()?.forEach { it.delete() }
        true
    }.getOrDefault(false)

    // Downloads official tessdata_fast Telugu + English models (~6.7 MB total) once into app-private storage.
    // Atomic temp-file writes guarantee partial downloads never corrupt the OCR engine.
    suspend fun downloadTeluguPack(
        context: Context,
        onProgress: (percent: Int, status: String) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = tessDataDir(context)
            if (!dir.exists()) dir.mkdirs()

            val jobs = buildList {
                if (!telFile(context).exists() || telFile(context).length() < MIN_VALID_BYTES) {
                    add(Triple(TEL_URL, telFile(context), "తెలుగు (Telugu)"))
                }
                if (!engFile(context).exists() || engFile(context).length() < MIN_VALID_BYTES) {
                    add(Triple(ENG_URL, engFile(context), "English (Bilingual)"))
                }
            }
            if (jobs.isEmpty()) {
                onProgress(100, "Telugu offline pack ready")
                return@runCatching
            }

            val totalSteps = jobs.size
            for ((idx, job) in jobs.withIndex()) {
                currentCoroutineContext().ensureActive()
                val (urlStr, destFile, label) = job
                val tmpFile = File(dir, "${destFile.name}.tmp")
                if (tmpFile.exists()) tmpFile.delete()

                val basePct = (idx * 100) / totalSteps
                val spanPct = 100 / totalSteps
                onProgress(basePct, "Downloading $label offline model…")

                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "LumenScan-Android-OfflineOCR")
                }

                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $code) for $label")
                    }
                    val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: 3_500_000L
                    var downloaded = 0L
                    var lastReported = -1
                    val buf = ByteArray(16 * 1024)

                    conn.inputStream.use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val pct = (basePct + ((downloaded.toFloat() / totalBytes) * spanPct).toInt())
                                    .coerceIn(basePct, (basePct + spanPct - 1).coerceAtMost(99))
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct, "Downloading $label ($pct%)…")
                                }
                            }
                        }
                    }

                    if (tmpFile.length() < MIN_VALID_BYTES) {
                        tmpFile.delete()
                        throw IllegalStateException("Incomplete download for $label model")
                    }
                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                } catch (t: Throwable) {
                    if (tmpFile.exists()) tmpFile.delete()
                    throw t
                } finally {
                    conn.disconnect()
                }
            }
            onProgress(100, "Telugu offline pack ready")
        }
    }

    // Runs multi-threaded OpenMP Tesseract OCR for Telugu (+ English when bilingual pack exists)
    // with automatic LumenScan C++ Ink Recovery second pass on faint/shadowed scans.
    suspend fun recognize(
        context: Context,
        bitmap: Bitmap,
        preserveExactDimensions: Boolean = false
    ): TeluguOcrResult? = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext null
        if (!isTeluguPackReady(context)) return@withContext null

        val dataRoot = context.filesDir.absolutePath
        val langCode = if (isBilingualReady(context)) "tel+eng" else "tel"

        engineMutex.withLock {
            val workBmp = if (preserveExactDimensions) bitmap else OcrUtils.upscaleIfNeeded(bitmap, minTargetMaxDim = 2200)
            var inkBmp: Bitmap? = null
            try {
                // Pass 1: clean upscaled render
                var best = runSingleTesseractPass(workBmp, dataRoot, langCode, usedInkRecovery = false)

                val firstChars = OcrUtils.countMeaningfulChars(best?.plainText.orEmpty())
                val firstConf = best?.meanConfidence ?: 0
                val shouldBoost = best == null || firstChars < 42 || firstConf < 66

                // Pass 2: LumenScan native C++ Ink Recovery (shadow flatten + colored/faint ink darken)
                if (shouldBoost) {
                    currentCoroutineContext().ensureActive()
                    inkBmp = NativeScannerEngine.preprocessForOcr(workBmp)
                    val boosted = runSingleTesseractPass(inkBmp, dataRoot, langCode, usedInkRecovery = true)
                    if (boosted != null && (best == null || boosted.score > best.score + 2f ||
                            (boosted.meanConfidence >= firstConf + 8 &&
                                OcrUtils.countMeaningfulChars(boosted.plainText) >= firstChars - 2))
                    ) {
                        best = boosted
                    }
                }
                best
            } finally {
                if (inkBmp != null && inkBmp !== workBmp && !inkBmp.isRecycled) {
                    inkBmp.recycle()
                }
                if (workBmp !== bitmap && !workBmp.isRecycled) {
                    workBmp.recycle()
                }
            }
        }
    }

    private fun runSingleTesseractPass(
        bitmap: Bitmap,
        dataRoot: String,
        langCode: String,
        usedInkRecovery: Boolean
    ): TeluguOcrResult? {
        val tess = TessBaseAPI()
        return try {
            val ok = tess.init(dataRoot, langCode, TessBaseAPI.OEM_LSTM_ONLY)
            if (!ok) return null

            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            // Preserve inter-word spacing on forms, certificates, and tables
            tess.setVariable("preserve_interword_spaces", "1")
            tess.setVariable("user_defined_dpi", "300")
            tess.setImage(bitmap)

            val rawText = tess.utF8Text?.trim().orEmpty()
            val meanConf = tess.meanConfidence().coerceIn(0, 100)

            val lines = mutableListOf<RecognizedLine>()
            val wordBoxes = mutableListOf<OcrUtils.OcrWordBox>()

            runCatching {
                val it = tess.resultIterator
                if (it != null) {
                    try {
                        it.begin()
                        do {
                            val lineStr = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)?.trim().orEmpty()
                            val rect = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                            if (lineStr.isNotEmpty() && rect != null && rect.width() > 2 && rect.height() > 2) {
                                lines.add(RecognizedLine(lineStr, rect.left, rect.top, rect.right, rect.bottom))
                            }
                        } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))

                        it.begin()
                        do {
                            val wordStr = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                            val rect = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                            if (wordStr.isNotEmpty() && rect != null && rect.width() > 1 && rect.height() > 1) {
                                wordBoxes.add(OcrUtils.OcrWordBox(wordStr, rect.left, rect.top, rect.right, rect.bottom))
                            }
                        } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                    } finally {
                        runCatching { it.delete() }
                    }
                }
            }

            val finalPlain = if (lines.isNotEmpty()) {
                formatLinesInOrder(lines)
            } else {
                rawText
            }
            val score = OcrUtils.scoreRecognizedText(finalPlain, OcrScript.TELUGU) +
                (if (meanConf > 0) meanConf * 0.22f else 0f)

            TeluguOcrResult(
                plainText = finalPlain,
                lines = lines,
                wordBoxes = wordBoxes,
                meanConfidence = meanConf,
                usedInkRecovery = usedInkRecovery,
                score = score
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { tess.recycle() }
        }
    }

    private fun formatLinesInOrder(lines: List<RecognizedLine>): String {
        val sorted = lines.sortedWith(compareBy<RecognizedLine>({ it.top }, { it.left }))
        val rows = mutableListOf<MutableList<RecognizedLine>>()
        for (line in sorted) {
            val match = rows.lastOrNull()?.let { row ->
                val ref = row.first()
                abs(line.centerY - ref.centerY) <= max(line.height, ref.height) * 0.58f
            } ?: false
            if (match) rows.last().add(line) else rows.add(mutableListOf(line))
        }
        val sb = StringBuilder()
        var prevBottom = -1
        for (row in rows) {
            row.sortBy { it.left }
            val top = row.minOfOrNull { it.top } ?: 0
            val avgH = row.map { it.height }.average().toFloat()
            if (prevBottom > 0 && (top - prevBottom) > avgH * 1.15f) {
                sb.append('\n')
            }
            val rowText = row.joinToString("   ") { it.text }.trim()
            if (rowText.isNotEmpty()) {
                sb.append(rowText).append('\n')
                prevBottom = row.maxOfOrNull { it.bottom } ?: prevBottom
            }
        }
        return sb.toString().trim()
    }
}
