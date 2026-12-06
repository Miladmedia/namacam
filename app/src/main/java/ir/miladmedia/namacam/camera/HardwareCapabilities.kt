package ir.miladmedia.namacam.camera

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Range
import android.util.Size
import ir.miladmedia.namacam.model.LensInfo
import kotlin.math.roundToInt

/**
 * Xiaomi-optimized + Universal Camera2 Hardware Discovery
 * - Handles Redmi Note 13 (108MP Main + 8MP Ultra-Wide + 2MP Macro + Logical 2x In-Sensor)
 * - Handles Redmi A3 (Budget LIMITED/LEGACY single back + front, safe fallbacks)
 * - Computes 35mm-equivalent focal length using SENSOR_INFO_PHYSICAL_SIZE
 * - Reads getHighResolutionOutputSizes() for 50MP/108MP/200MP full sensor mode
 * - Reads highSpeedVideoSizes & highSpeedVideoFpsRanges for crash-free Slow-Mo
 */
class HardwareCapabilities(private val cameraManager: CameraManager) {

    val availableLenses: List<LensInfo> by lazy { discoverAllLenses() }

    private fun discoverAllLenses(): List<LensInfo> {
        val discovered = mutableListOf<LensInfo>()
        val candidateIds = linkedSetOf<String>()

        try {
            candidateIds.addAll(cameraManager.cameraIdList)

            // Probe Xiaomi / Android physical camera IDs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (id in cameraManager.cameraIdList) {
                    val chars = safeChars(id) ?: continue
                    candidateIds.addAll(chars.physicalCameraIds)
                }
            }

            // Probe common Xiaomi auxiliary IDs (20..24) if vendor exposes them
            for (auxId in listOf("20", "21", "22", "23", "24")) {
                if (!candidateIds.contains(auxId)) {
                    val chars = safeChars(auxId)
                    if (chars != null) candidateIds.add(auxId)
                }
            }

            // Map each physical ID to its parent logical ID in case direct open is blocked on HyperOS/MIUI
            val physicalToLogical = mutableMapOf<String, String>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (logicalId in cameraManager.cameraIdList) {
                    val chars = safeChars(logicalId) ?: continue
                    for (physId in chars.physicalCameraIds) {
                        physicalToLogical[physId] = logicalId
                    }
                }
            }

            val seenSignature = mutableSetOf<String>()
            var mainBackLens: LensInfo? = null

            for (id in candidateIds) {
                val chars = safeChars(id) ?: continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT

                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
                val standardJpeg = map.getOutputSizes(ImageFormat.JPEG)?.toList()
                    ?.sortedByDescending { it.width.toLong() * it.height.toLong() } ?: emptyList()

                val highResJpeg = map.getHighResolutionOutputSizes(ImageFormat.JPEG)?.toList()
                    ?.sortedByDescending { it.width.toLong() * it.height.toLong() } ?: emptyList()

                val allJpeg = (highResJpeg + standardJpeg).distinctBy { "${it.width}x${it.height}" }
                if (allJpeg.isEmpty()) continue

                val maxHighResSize = allJpeg.maxByOrNull { it.width.toLong() * it.height.toLong() }
                val standardMax = standardJpeg.maxByOrNull { it.width.toLong() * it.height.toLong() }
                val supportsHighRes = maxHighResSize != null && standardMax != null &&
                    (maxHighResSize.width.toLong() * maxHighResSize.height.toLong() >
                        standardMax.width.toLong() * standardMax.height.toLong() * 1.4)

                val focalActual = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.5f
                val physicalSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val sensorWidthMm = physicalSize?.width?.takeIf { it > 1.0f } ?: 5.6f
                val focal35mm = (focalActual * (36f / sensorWidthMm)).coerceIn(10f, 300f)

                val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                    ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED

                val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) ?: Range(100, 3200)
                val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    ?: Range(100_000L, 4_000_000_000L)
                val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f

                val vidSizes = map.getOutputSizes(android.media.MediaRecorder::class.java)?.toList()
                    ?.sortedByDescending { it.width.toLong() * it.height.toLong() } ?: emptyList()

                val hsSizes = map.highSpeedVideoSizes?.toList()
                    ?.sortedByDescending { it.width.toLong() * it.height.toLong() } ?: emptyList()
                val hsFps = map.highSpeedVideoFpsRanges?.toList() ?: emptyList()
                val maxSlowMo = hsFps.maxOfOrNull { it.upper } ?: 0

                val isLogicalWithPhysicals = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    chars.physicalCameraIds.isNotEmpty()

                val isMacro = !isFront && (
                    (minFocus >= 11.0f && focal35mm in 20f..48f && maxHighResSize != null && maxHighResSize.width <= 2000) ||
                        (allJpeg.first().width <= 1600 && !isLogicalWithPhysicals)
                    )

                val (badge, faName, enName) = when {
                    isFront -> Triple("سلفی", "سلفی", "Front")
                    isMacro -> Triple("ماکرو", "ماکرو", "Macro")
                    focal35mm < 19.5f -> Triple("0.6x", "اولتراواید", "Ultra-Wide")
                    focal35mm > 43f -> {
                        val z = (focal35mm / 24f)
                        val rounded = (z * 10f).roundToInt() / 10f
                        val label = if (rounded % 1f == 0f) "${rounded.toInt()}x" else "${rounded}x"
                        Triple(label, "تله ($label)", "Tele ($label)")
                    }
                    else -> Triple("1x", "اصلی", "Main")
                }

                // Skip duplicate logical camera if physical cameras already provide distinct lenses
                val sig = "${isFront}_${badge}_${allJpeg.first().width}"
                if (seenSignature.contains(sig)) continue
                seenSignature.add(sig)

                // If this ID is a hidden physical camera inside a logical camera, keep parent logical ID for safe fallback
                val parentLogical = if (!cameraManager.cameraIdList.contains(id)) physicalToLogical[id] else null

                val info = LensInfo(
                    cameraId = parentLogical ?: id,
                    physicalId = if (parentLogical != null) id else null,
                    virtualZoomRatio = 1.0f,
                    labelFa = faName,
                    labelEn = enName,
                    shortBadge = badge,
                    focalLengthActual = focalActual,
                    focalLength35mm = focal35mm,
                    supportsRaw = supportsRaw,
                    supportsHighRes = supportsHighRes,
                    highResSize = maxHighResSize,
                    isoRange = isoRange,
                    exposureTimeRangeNs = expRange,
                    minFocusDistance = minFocus,
                    maxZoom = maxZoom,
                    highSpeedSizes = hsSizes,
                    highSpeedFpsRanges = hsFps,
                    maxHighSpeedFps = maxSlowMo,
                    photoSizes = standardJpeg.ifEmpty { allJpeg },
                    videoSizes = vidSizes,
                    isFront = isFront,
                    hardwareLevel = hwLevel
                )

                if (badge == "1x" && !isFront && mainBackLens == null) {
                    mainBackLens = info
                }
                discovered.add(info)
            }

            // Add 2x In-Sensor / Digital Tele shortcut if main lens supports >= 2x zoom and no 2x tele exists
            val main = mainBackLens
            if (main != null && main.maxZoom >= 2.0f && discovered.none { !it.isFront && it.shortBadge.startsWith("2") }) {
                discovered.add(
                    main.copy(
                        virtualZoomRatio = 2.0f,
                        labelFa = "زوم 2x",
                        labelEn = "2x Crop",
                        shortBadge = "2x"
                    )
                )
            }
        } catch (_: Exception) {
        }

        return discovered.sortedWith(
            compareBy<LensInfo> { it.isFront }
                .thenBy { it.shortBadge == "ماکرو" }
                .thenBy { it.focalLength35mm }
                .thenBy { it.virtualZoomRatio }
        )
    }

    private fun safeChars(id: String): CameraCharacteristics? = try {
        cameraManager.getCameraCharacteristics(id)
    } catch (_: Exception) {
        null
    }
}
