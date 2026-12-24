package com.lumenscan.app.utils

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.lumenscan.app.model.FilterMode

/**
 * Mapped native adjustment parameters produced when committing a realtime filter intensity slider.
 */
data class FilterIntensityParams(
    val brightness: Float,
    val contrast: Float,
    val sharpness: Float
)

/**
 * Zero-dependency GPU ColorMatrix helper used by FilterStudioScreen.
 * Provides instant 60fps preview updates for Magic Color, B&W Crisp, and Grayscale intensity sliders.
 */
object RealtimeFilterMatrices {

    //eng Returns true when the given filter mode supports a continuous realtime intensity slider (including Printer Pro & Ink Saver).
    fun supportsIntensity(mode: FilterMode): Boolean =
        mode == FilterMode.PRINTER ||
            mode == FilterMode.MAGIC ||
            mode == FilterMode.BW ||
            mode == FilterMode.GRAYSCALE ||
            mode == FilterMode.ECO

    //eng Returns a user-facing label tailored to the active filter mode.
    fun sliderLabelFor(mode: FilterMode): String = when (mode) {
        FilterMode.PRINTER -> "Printer Pro Crispness"
        FilterMode.MAGIC -> "Magic Color Intensity"
        FilterMode.BW -> "B&W Crisp Intensity"
        FilterMode.GRAYSCALE -> "Grayscale Intensity"
        FilterMode.ECO -> "Ink Saver Darkness"
        else -> "Filter Intensity"
    }

    //eng Derives the normalized slider value (0..1) from an existing page's saved contrast adjustment.
    fun initialIntensityFor(mode: FilterMode, savedContrast: Float): Float =
        if (supportsIntensity(mode)) {
            ((savedContrast + 20f) / 48f).coerceIn(0.1f, 1f)
        } else {
            0.65f
        }

    //eng Builds an instant GPU ColorFilter matching the active filter and intensity (0f..1f).
    fun buildColorFilter(mode: FilterMode, intensity: Float): ColorFilter? {
        if (!supportsIntensity(mode)) return null
        val clamped = intensity.coerceIn(0f, 1f)
        val delta = clamped - 0.5f // -0.5..+0.5 centered around balanced midpoint
        return when (mode) {
            FilterMode.PRINTER -> {
                val c = (1f + delta * 0.62f).coerceIn(0.76f, 1.48f)
                val t = (-0.5f * c + 0.5f) * 255f + delta * 22f
                val matrix = ColorMatrix().apply {
                    setToSaturation(1.04f)
                    timesAssign(contrastTranslateMatrix(c, t))
                }
                ColorFilter.colorMatrix(matrix)
            }
            FilterMode.MAGIC -> {
                val sat = (1f + delta * 0.9f).coerceIn(0.55f, 1.55f)
                val c = (1f + delta * 0.44f).coerceIn(0.78f, 1.32f)
                val t = (-0.5f * c + 0.5f) * 255f + delta * 18f
                val matrix = ColorMatrix().apply { setToSaturation(sat) }
                matrix.timesAssign(contrastTranslateMatrix(c, t))
                ColorFilter.colorMatrix(matrix)
            }
            FilterMode.BW -> {
                val c = (1f + delta * 1.15f).coerceIn(0.65f, 1.8f)
                val t = (-0.5f * c + 0.5f) * 255f + delta * 26f
                val matrix = ColorMatrix().apply {
                    setToSaturation(0f)
                    timesAssign(contrastTranslateMatrix(c, t))
                }
                ColorFilter.colorMatrix(matrix)
            }
            FilterMode.GRAYSCALE -> {
                val c = (1f + delta * 0.65f).coerceIn(0.72f, 1.4f)
                val t = (-0.5f * c + 0.5f) * 255f + delta * 14f
                //eng Keep saturation locked at 0f so grayscale stays strictly neutral with zero color tint.
                val matrix = ColorMatrix().apply {
                    setToSaturation(0f)
                    timesAssign(contrastTranslateMatrix(c, t))
                }
                ColorFilter.colorMatrix(matrix)
            }
            FilterMode.ECO -> {
                val c = (1f + delta * 0.85f).coerceIn(0.68f, 1.5f)
                val t = (-0.5f * c + 0.5f) * 255f + (0.5f - clamped) * 32f
                val matrix = ColorMatrix().apply {
                    setToSaturation(0f)
                    timesAssign(contrastTranslateMatrix(c, t))
                }
                ColorFilter.colorMatrix(matrix)
            }
            else -> null
        }
    }

    //eng Converts a slider intensity (0..1) into native scanner brightness, contrast, and sharpness values.
    fun toNativeParams(
        mode: FilterMode,
        intensity: Float,
        fallbackBrightness: Float,
        fallbackContrast: Float
    ): FilterIntensityParams {
        val clamped = intensity.coerceIn(0f, 1f)
        val delta = clamped - 0.5f
        val nextContrast = when (mode) {
            FilterMode.PRINTER -> (delta * 46f).coerceIn(-30f, 35f)
            FilterMode.MAGIC -> (delta * 38f).coerceIn(-30f, 35f)
            FilterMode.BW -> (delta * 56f).coerceIn(-30f, 35f)
            FilterMode.GRAYSCALE -> (delta * 42f).coerceIn(-30f, 35f)
            FilterMode.ECO -> (delta * 44f).coerceIn(-30f, 35f)
            else -> fallbackContrast
        }
        val nextBrightness = when (mode) {
            FilterMode.PRINTER -> (delta * 14f).coerceIn(-25f, 25f)
            FilterMode.MAGIC -> (delta * 16f).coerceIn(-25f, 25f)
            FilterMode.BW -> (delta * 20f).coerceIn(-25f, 25f)
            FilterMode.GRAYSCALE -> (delta * 10f).coerceIn(-25f, 25f)
            FilterMode.ECO -> ((0.5f - clamped) * 24f).coerceIn(-25f, 25f)
            else -> fallbackBrightness
        }
        val nextSharpness = (15f + clamped * 65f).coerceIn(0f, 100f)
        return FilterIntensityParams(
            brightness = nextBrightness,
            contrast = nextContrast,
            sharpness = nextSharpness
        )
    }

    private fun contrastTranslateMatrix(contrast: Float, translate: Float): ColorMatrix =
        ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
}
