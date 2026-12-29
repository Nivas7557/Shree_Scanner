package shree.lumenscan.camera

import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraFilter
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardware capabilities detected via Camera2 HAL2/HAL3 characteristics for the chosen optical sensor.
 */
data class Camera2HardwareProfile(
    val cameraId: String?,
    val hardwareLevel: Int,
    val halBadgeLabel: String,
    val oisSupported: Boolean,
    val supportsMinimalNoiseReduction: Boolean,
    val supportsZslNoiseReduction: Boolean,
    val supportsFastNoiseReduction: Boolean,
    val supportsEdgeOff: Boolean,
    val supportsEdgeFast: Boolean,
    val supportsHighQualityShading: Boolean,
    val supportsHighQualityHotPixel: Boolean,
    val supportsHighQualityAberration: Boolean,
    val supportsAutoAntibanding: Boolean,
    val supportsContinuousAf: Boolean
)

/**
 * Real-time ISP capture telemetry read from CameraCaptureSession TotalCaptureResult.
 */
data class LiveCameraTelemetry(
    val iso: Int = 100,
    val exposureTimeNs: Long = 16_000_000L,
    val afState: Int = CaptureResult.CONTROL_AF_STATE_INACTIVE,
    val aeState: Int = CaptureResult.CONTROL_AE_STATE_INACTIVE,
    val oisActive: Boolean = false
) {
    val isAfSettled: Boolean
        get() = afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
            afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED

    val isLowLight: Boolean
        get() = iso >= 650 || exposureTimeNs >= 33_000_000L

    val hasMotionRisk: Boolean
        get() = exposureTimeNs >= 40_000_000L
}

object Camera2HardwareManager {

    /**
     * Queries all cameras matching the desired lens facing and selects the best document-grade
     * main optical sensor (preferring HAL3 / FULL, hardware OIS, standard focal length, and back-compatible JPEG ISP).
     */
    fun selectBestCameraProfile(context: Context, isFront: Boolean): Camera2HardwareProfile {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return defaultProfile(null)

        val desiredFacing = if (isFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        data class Candidate(
            val id: String,
            val chars: CameraCharacteristics,
            val score: Int
        )

        val candidates = mutableListOf<Candidate>()
        val cameraIds = runCatching { cm.cameraIdList }.getOrDefault(emptyArray())
        for (camId in cameraIds) {
            val chars = runCatching { cm.getCameraCharacteristics(camId) }.getOrNull() ?: continue
            if (chars.get(CameraCharacteristics.LENS_FACING) != desiredFacing) continue

            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            if (caps != null && !caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) {
                continue
            }

            val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
            val levelScore = when (hwLevel) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> 400
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> 300
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> 180
                else -> 60
            }

            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            val hasOis = oisModes?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
            val oisScore = if (hasOis) 160 else 0

            // Favor standard wide main lens (~24-30mm equiv, ~3.8-7.2mm focal length) over macro/ultrawide
            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            var lensScore = 0
            if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null && sensorSize.width > 0.5f) {
                val eq35mm = focalLengths[0] * (36f / sensorSize.width)
                lensScore = when {
                    eq35mm in 22f..36f -> 140 // ideal main document lens
                    eq35mm in 18f..45f -> 70
                    else -> -40 // ultrawide distortion or narrow telephoto
                }
            }

            val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            val hasContAf = afModes?.contains(CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
            val afScore = if (hasContAf) 80 else 0

            // Prefer primary logical sensor ID "0" / "1" slightly on ties
            val primaryBonus = if (camId == "0" || camId == "1") 25 else 0

            candidates.add(
                Candidate(
                    id = camId,
                    chars = chars,
                    score = levelScore + oisScore + lensScore + afScore + primaryBonus
                )
            )
        }

        val best = candidates.maxByOrNull { it.score } ?: return defaultProfile(null)
        val chars = best.chars

        val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        //eng Report actual Android Camera2 hardware level accurately ("LIMITED" instead of misleading "HAL2").
        val halBadge = when (hwLevel) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "HAL3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "HAL3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            else -> "LEGACY"
        }

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
        val edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
        val shadingModes = chars.get(CameraCharacteristics.SHADING_AVAILABLE_MODES)
        val hotPixelModes = chars.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES)
        val aberrationModes = chars.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES)
        val antibandingModes = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES)
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)

        val zslNr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            nrModes?.contains(CaptureRequest.NOISE_REDUCTION_MODE_ZERO_SHUTTER_LAG) == true
        } else {
            false
        }

        return Camera2HardwareProfile(
            cameraId = best.id,
            hardwareLevel = hwLevel,
            halBadgeLabel = halBadge,
            oisSupported = oisModes?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true,
            supportsMinimalNoiseReduction = nrModes?.contains(CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL) == true,
            supportsZslNoiseReduction = zslNr,
            supportsFastNoiseReduction = nrModes?.contains(CaptureRequest.NOISE_REDUCTION_MODE_FAST) == true,
            supportsEdgeOff = edgeModes?.contains(CaptureRequest.EDGE_MODE_OFF) == true,
            supportsEdgeFast = edgeModes?.contains(CaptureRequest.EDGE_MODE_FAST) == true,
            supportsHighQualityShading = shadingModes?.contains(CaptureRequest.SHADING_MODE_HIGH_QUALITY) == true,
            supportsHighQualityHotPixel = hotPixelModes?.contains(CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY) == true,
            supportsHighQualityAberration = aberrationModes?.contains(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY) == true,
            supportsAutoAntibanding = antibandingModes?.contains(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO) == true,
            supportsContinuousAf = afModes?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
        )
    }

    /**
     * Binds CameraX to the exact Camera2 physical/logical sensor ID chosen by selectBestCameraProfile.
     * Falls back safely to the default CameraX list if a vendor hides the physical ID.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun createCameraFilter(targetCameraId: String?): CameraFilter {
        return CameraFilter { cameraInfos ->
            if (targetCameraId.isNullOrBlank()) return@CameraFilter cameraInfos
            val matched = cameraInfos.filter { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId == targetCameraId }.getOrDefault(false)
            }
            matched.ifEmpty { cameraInfos }
        }
    }

    /**
     * Configures Camera2 HAL2/HAL3 ISP pipeline specifically for high-acutance document scanning:
     * - Hardware OIS ON, Electronic EIS OFF (prevents perspective warping & crop loss)
     * - Minimal/ZSL ISP Noise Reduction & OFF/FAST ISP Edge Mode so vendor watercolor smudging
     *   and double-sharpening halos never corrupt fine text before our C++ bilateral engine runs!
     * - Lens shading correction, hot-pixel repair, and chromatic aberration correction HIGH_QUALITY.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun <T> applyHalCaptureOptions(
        extender: Camera2Interop.Extender<T>,
        profile: Camera2HardwareProfile,
        isStillCapture: Boolean,
        captureCallback: CameraCaptureSession.CaptureCallback? = null
    ) {
        // Keep EIS OFF so document corners aren't dynamically cropped or warped
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        )
        if (profile.oisSupported) {
            extender.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
        }
        if (profile.supportsContinuousAf) {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }
        if (profile.supportsAutoAntibanding) {
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            )
        }

        if (isStillCapture) {
            //eng Prefer ZSL/FAST noise reduction and FAST edge mode so HAL3 ZSL capture stays instant without shutter stalls.
            val nrMode = when {
                profile.supportsZslNoiseReduction -> CaptureRequest.NOISE_REDUCTION_MODE_ZERO_SHUTTER_LAG
                profile.supportsFastNoiseReduction -> CaptureRequest.NOISE_REDUCTION_MODE_FAST
                profile.supportsMinimalNoiseReduction -> CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL
                else -> null
            }
            if (nrMode != null) {
                extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nrMode)
            }

            //eng Prefer FAST edge mode on still captures; avoid EDGE_OFF/HIGH_QUALITY stalls on non-LEVEL_3 HALs.
            val edgeMode = when {
                profile.supportsEdgeFast -> CaptureRequest.EDGE_MODE_FAST
                profile.supportsEdgeOff -> CaptureRequest.EDGE_MODE_OFF
                else -> null
            }
            if (edgeMode != null) {
                extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, edgeMode)
            }

            if (profile.hardwareLevel == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3) {
                if (profile.supportsHighQualityShading) {
                    extender.setCaptureRequestOption(
                        CaptureRequest.SHADING_MODE,
                        CaptureRequest.SHADING_MODE_HIGH_QUALITY
                    )
                }
                if (profile.supportsHighQualityHotPixel) {
                    extender.setCaptureRequestOption(
                        CaptureRequest.HOT_PIXEL_MODE,
                        CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
                    )
                }
                if (profile.supportsHighQualityAberration) {
                    extender.setCaptureRequestOption(
                        CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                        CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
                    )
                }
            }
        }

        if (captureCallback != null) {
            extender.setSessionCaptureCallback(captureCallback)
        }
    }

    /**
     * Streams live HAL ISO, shutter time, AF state, and OIS status from Preview TotalCaptureResult.
     */
    fun createCaptureCallback(
        onTelemetry: (LiveCameraTelemetry) -> Unit
    ): CameraCaptureSession.CaptureCallback {
        //eng Use AtomicLong so CameraX background capture threads throttle telemetry cleanly without races.
        val lastEmitMs = AtomicLong(0L)
        return object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult
            ) {
                val now = System.currentTimeMillis()
                val prev = lastEmitMs.get()
                if (now - prev < 130L || !lastEmitMs.compareAndSet(prev, now)) return

                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 100
                val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 16_000_000L
                val afState = result.get(CaptureResult.CONTROL_AF_STATE)
                    ?: CaptureResult.CONTROL_AF_STATE_INACTIVE
                val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                    ?: CaptureResult.CONTROL_AE_STATE_INACTIVE
                val oisMode = result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)
                val oisActive = oisMode == CaptureResult.LENS_OPTICAL_STABILIZATION_MODE_ON

                onTelemetry(
                    LiveCameraTelemetry(
                        iso = iso,
                        exposureTimeNs = exposureNs,
                        afState = afState,
                        aeState = aeState,
                        oisActive = oisActive
                    )
                )
            }
        }
    }

    private fun defaultProfile(id: String?): Camera2HardwareProfile = Camera2HardwareProfile(
        cameraId = id,
        hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED,
        halBadgeLabel = "LIMITED",
        oisSupported = false,
        supportsMinimalNoiseReduction = false,
        supportsZslNoiseReduction = false,
        supportsFastNoiseReduction = true,
        supportsEdgeOff = false,
        supportsEdgeFast = true,
        supportsHighQualityShading = false,
        supportsHighQualityHotPixel = false,
        supportsHighQualityAberration = false,
        supportsAutoAntibanding = true,
        supportsContinuousAf = true
    )
}
