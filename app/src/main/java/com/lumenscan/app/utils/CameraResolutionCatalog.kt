package com.lumenscan.app.utils

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Size
import com.lumenscan.app.camera.Camera2HardwareManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dynamic device-aware camera resolution catalog:
 * Queries the actual Camera2 rear sensor JPEG sizes, safely caps unbinned 50MP/108MP RAM traps,
 * buckets up to 4 crisp 4:3 document tiers, and defaults automatically to the Top 2nd resolution.
 */
data class CameraResolutionOption(
    val id: String,
    val width: Int,
    val height: Int,
    val megapixels: Double,
    val tierLabel: String,
    val hint: String,
    val maxProcessingDim: Int,
    val approxFileSizeLabel: String,
    val isRecommendedDefault: Boolean = false
) {
    val size: Size get() = Size(width, height)

    val mpShortLabel: String
        get() {
            val rounded1 = (megapixels * 10.0).roundToInt() / 10.0
            return if (abs(rounded1 - rounded1.roundToInt()) < 0.05) {
                "${rounded1.roundToInt()}MP"
            } else {
                String.format(Locale.US, "%.1fMP", rounded1)
            }
        }

    val dimensionsLabel: String
        get() = "${max(width, height)} × ${min(width, height)}"
}

object CameraResolutionCatalog {
    @Volatile
    private var cachedOptions: List<CameraResolutionOption>? = null

    fun queryBackCameraOptions(context: Context): List<CameraResolutionOption> {
        cachedOptions?.let { if (it.isNotEmpty()) return it }

        val rawSizes: List<Size> = runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return@runCatching emptyList()
            val bestBackId = Camera2HardwareManager.selectBestCameraProfile(context, isFront = false).cameraId
                ?: cm.cameraIdList.firstOrNull { id ->
                    val chars = cm.getCameraCharacteristics(id)
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                } ?: cm.cameraIdList.firstOrNull() ?: return@runCatching emptyList()
            val map = cm.getCameraCharacteristics(bestBackId)
                .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val options = buildTieredOptions(rawSizes)
        if (rawSizes.isNotEmpty() && options.isNotEmpty()) {
            cachedOptions = options
        }
        return options
    }

    fun resolveSelectedOption(
        options: List<CameraResolutionOption>,
        savedId: String
    ): CameraResolutionOption {
        if (options.isEmpty()) return fallbackOptions()[1]
        if (savedId.isNotBlank()) {
            options.firstOrNull { it.id == savedId }?.let { return it }
        }
        // Smart default: Top 2nd resolution per device (balanced 300-DPI sharpness & fast speed)
        return options.firstOrNull { it.isRecommendedDefault }
            ?: options.getOrNull(1)
            ?: options.first()
    }

    fun resolveMaxProcessingDim(context: Context, savedId: String): Int {
        val options = queryBackCameraOptions(context)
        return resolveSelectedOption(options, savedId).maxProcessingDim
    }

    private fun buildTieredOptions(rawSizes: List<Size>): List<CameraResolutionOption> {
        if (rawSizes.isEmpty()) return fallbackOptions()

        // Cap safely at <= 16.5 MP (pixel-binned optical sweet spot — prevents 50MP/108MP OOM crashes)
        // and filter out tiny < 1.8 MP thumbnails
        val safeSizes = rawSizes.filter { sz ->
            val mp = (sz.width.toLong() * sz.height.toLong()) / 1_000_000.0
            val longSide = max(sz.width, sz.height)
            mp in 1.8..16.8 && longSide <= 4800
        }
        if (safeSizes.isEmpty()) return fallbackOptions()

        // Prefer classic 4:3 document-ratio frames (aspect 1.24..1.44); fallback to wider if sensor lacks 4:3
        val docAspectSizes = safeSizes.filter { sz ->
            val aspect = max(sz.width, sz.height).toDouble() / max(1, min(sz.width, sz.height)).toDouble()
            aspect in 1.24..1.44
        }.ifEmpty { safeSizes }

        val sortedDesc = docAspectSizes.sortedByDescending { it.width.toLong() * it.height.toLong() }

        // Select up to 4 cleanly separated real sensor tiers (highest first)
        val picked = mutableListOf<Size>()
        val topSize = sortedDesc.first()
        picked.add(topSize)

        val topMp = mpOf(topSize)
        // Target spacing ratios relative to device max so every phone gets 3–4 meaningful real steps
        val desiredRatios = listOf(0.66, 0.42, 0.25)
        for (ratio in desiredRatios) {
            val targetMp = (topMp * ratio).coerceAtLeast(2.0)
            val candidate = sortedDesc
                .filter { sz ->
                    val cmp = mpOf(sz)
                    picked.none { existing ->
                        val emp = mpOf(existing)
                        abs(cmp - emp) / max(0.5, emp) < 0.16
                    }
                }
                .minByOrNull { sz -> abs(mpOf(sz) - targetMp) }
            if (candidate != null && mpOf(candidate) < mpOf(picked.last())) {
                picked.add(candidate)
            }
        }

        // If the device only exposes 2-3 distinct 4:3 sizes, fill distinct lower ones cleanly
        if (picked.size < 3) {
            for (sz in sortedDesc) {
                if (picked.size >= 4) break
                val cmp = mpOf(sz)
                if (picked.none { abs(cmp - mpOf(it)) / max(0.5, mpOf(it)) < 0.14 }) {
                    picked.add(sz)
                }
            }
        }

        val finalSorted = picked.sortedByDescending { it.width.toLong() * it.height.toLong() }.take(4)
        val defaultIdx = if (finalSorted.size >= 2) 1 else 0

        return finalSorted.mapIndexed { idx, sz ->
            val mp = mpOf(sz)
            val longSide = max(sz.width, sz.height)
            val (tierLabel, hint, procCap) = when {
                idx == 0 -> Triple("Ultra HD", "Fine print, certificates & zoom", longSide.coerceIn(3200, 4600))
                idx == 1 -> Triple("High HD", "Recommended · 300 DPI A4", longSide.coerceIn(2800, 3600))
                idx == 2 -> Triple("Standard", "Fast batch notes & books", longSide.coerceIn(2000, 2600))
                else -> Triple("Compact", "Small PDF & quick bills", longSide.coerceIn(1600, 2000))
            }
            CameraResolutionOption(
                id = "${sz.width}x${sz.height}",
                width = sz.width,
                height = sz.height,
                megapixels = mp,
                tierLabel = tierLabel,
                hint = hint,
                maxProcessingDim = procCap,
                approxFileSizeLabel = estimateDocFileSizeLabel(mp),
                isRecommendedDefault = idx == defaultIdx
            )
        }
    }

    private fun mpOf(sz: Size): Double = (sz.width.toLong() * sz.height.toLong()) / 1_000_000.0

    private fun estimateDocFileSizeLabel(mp: Double): String {
        // Crisp high-quality scanned document JPEG averages ~0.185 MB per megapixel
        val estKb = (mp * 185.0).roundToInt().coerceAtLeast(180)
        return if (estKb >= 1000) {
            String.format(Locale.US, "~%.1f MB/pg", estKb / 1024.0)
        } else {
            "~$estKb KB/pg"
        }
    }

    private fun fallbackOptions(): List<CameraResolutionOption> = listOf(
        CameraResolutionOption("4032x3024", 4032, 3024, 12.2, "Ultra HD", "Fine print, certificates & zoom", 4032, "~2.4 MB/pg", false),
        CameraResolutionOption("3264x2448", 3264, 2448, 8.0, "High HD", "Recommended · 300 DPI A4", 3264, "~1.5 MB/pg", true),
        CameraResolutionOption("2592x1944", 2592, 1944, 5.0, "Standard", "Fast batch notes & books", 2592, "~980 KB/pg", false),
        CameraResolutionOption("2048x1536", 2048, 1536, 3.1, "Compact", "Small PDF & quick bills", 2048, "~600 KB/pg", false)
    )
}
