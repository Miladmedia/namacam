package ir.miladmedia.namacam.model

import android.net.Uri
import android.util.Range
import android.util.Size

enum class CaptureMode(val labelFa: String, val labelEn: String) {
    PHOTO("عکاسی", "Photo"),
    PORTRAIT("پرتره", "Portrait"),
    NIGHT("شب", "Night"),
    ASTRO("نجومی", "Astro"),
    PRO("حرفه‌ای", "Pro"),
    VIDEO("ویدیو", "Video"),
    CINEMATIC("سینمایی", "Cinema"),
    SLOW_MO("اسلوموشن", "Slow-Mo"),
    PANORAMA("پانوراما", "Pano"),
    TIMELAPSE("تایم‌لپس", "Timelapse"),
    DOCUMENT("اسکن", "Scan")
}

enum class FlashMode(val labelFa: String, val labelEn: String) {
    OFF("خاموش", "Off"),
    AUTO("خودکار", "Auto"),
    ON("روشن", "On"),
    TORCH("چراغ", "Torch")
}

enum class PhotoAspectRatio(val label: String, val ratioFloat: Float) {
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f),
    RATIO_FULL("Full", 20f / 9f)
}

enum class CinemaAspectRatio(val label: String, val ratioFloat: Float) {
    RATIO_2_39_1("2.39:1", 2.39f),
    RATIO_21_9("21:9", 21f / 9f),
    RATIO_2_00_1("2.00:1", 2.0f),
    RATIO_16_9("16:9", 16f / 9f)
}

enum class GridType(val labelFa: String, val labelEn: String) {
    NONE("خاموش", "Off"),
    RULE_OF_THIRDS("۳×۳", "3x3"),
    GOLDEN_RATIO("طلایی", "Golden")
}

enum class ProParamType(val badge: String, val labelFa: String, val labelEn: String) {
    ISO("ISO", "ایزو", "ISO"),
    SHUTTER("S", "شاتر", "Shutter"),
    FOCUS("MF", "فوکوس", "Focus"),
    WB("WB", "تراز سفیدی", "WB"),
    EV("EV", "نوردهی", "EV")
}

enum class ColorProfileCategory {
    NATURAL,
    CINEMATIC,
    CLASSIC
}

enum class ColorProfile(
    val labelFa: String,
    val labelEn: String,
    val category: ColorProfileCategory,
    val saturation: Float,
    val contrast: Float,
    val warmth: Float,       // -1..1
    val tint: Float,         // -1..1 (green/magenta)
    val shadowsLift: Float,  // 0..0.25
    val highlightsRoll: Float,
    val tealOrange: Float,   // 0..1 Hollywood split tone
    val vignette: Float,     // 0..1
    val grain: Float,        // 0..1
    val monoMode: Int        // 0=none, 1=B&W, 2=Sepia, 3=CyberGreen
) {
    NONE("طبیعی", "Natural", ColorProfileCategory.NATURAL, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0),
    GCAM_NATURAL("GCam HDR+", "GCam HDR+", ColorProfileCategory.NATURAL, 1.08f, 1.08f, 0.02f, 0.0f, 0.05f, 0.08f, 0.0f, 0.08f, 0.0f, 0),
    LEICA_VIBRANT("لایکا زنده", "Leica Vibrant", ColorProfileCategory.NATURAL, 1.22f, 1.12f, 0.04f, -0.02f, 0.02f, 0.06f, 0.05f, 0.14f, 0.0f, 0),
    LEICA_AUTHENTIC("لایکا اصیل", "Leica Auth", ColorProfileCategory.NATURAL, 0.94f, 1.18f, -0.02f, 0.0f, 0.0f, 0.10f, 0.0f, 0.28f, 0.04f, 0),

    // Hollywood Cinematic Profiles
    HOLLYWOOD_TEAL_ORANGE("بلاک‌باستر", "Teal & Orange", ColorProfileCategory.CINEMATIC, 1.12f, 1.16f, 0.05f, -0.04f, 0.04f, 0.08f, 0.75f, 0.22f, 0.08f, 0),
    OPPENHEIMER_70MM("فیلم ۷۰mm", "70mm Epic", ColorProfileCategory.CINEMATIC, 0.88f, 1.22f, 0.14f, 0.02f, 0.03f, 0.12f, 0.35f, 0.30f, 0.16f, 0),
    BLADE_RUNNER_NEON("نئون نوار", "Neon Noir", ColorProfileCategory.CINEMATIC, 1.25f, 1.20f, -0.18f, 0.12f, 0.02f, 0.05f, 0.60f, 0.32f, 0.10f, 0),
    DUNE_DESERT("طلایی کویر", "Desert Gold", ColorProfileCategory.CINEMATIC, 0.92f, 1.14f, 0.26f, 0.04f, 0.06f, 0.14f, 0.20f, 0.20f, 0.12f, 0),
    MATRIX_CYBER("سایبر سبز", "Cyber Matrix", ColorProfileCategory.CINEMATIC, 0.85f, 1.24f, -0.10f, -0.22f, 0.0f, 0.05f, 0.0f, 0.28f, 0.10f, 3),
    NOIR_HIGH_CONTRAST("نوار سیاه‌وسفید", "Noir B&W", ColorProfileCategory.CINEMATIC, 0.0f, 1.35f, 0.0f, 0.0f, 0.0f, 0.10f, 0.0f, 0.38f, 0.18f, 1),

    // Classic Film
    KODAK_PORTRA("کداک پورترا", "Portra 400", ColorProfileCategory.CLASSIC, 1.05f, 1.04f, 0.10f, 0.03f, 0.08f, 0.10f, 0.12f, 0.12f, 0.10f, 0),
    FUJI_CHROME("فوجی کلاسیک", "Fuji Chrome", ColorProfileCategory.CLASSIC, 0.86f, 1.16f, -0.04f, -0.03f, 0.04f, 0.08f, 0.18f, 0.16f, 0.08f, 0),
    SEPIA("سپیا", "Sepia", ColorProfileCategory.CLASSIC, 0.45f, 1.08f, 0.22f, 0.0f, 0.05f, 0.05f, 0.0f, 0.25f, 0.12f, 2),
    VINTAGE("وینتیج", "Vintage", ColorProfileCategory.CLASSIC, 0.78f, 0.96f, 0.16f, 0.04f, 0.12f, 0.12f, 0.15f, 0.30f, 0.20f, 0);

    companion object {
        fun cinematicProfiles(): List<ColorProfile> = entries.filter {
            it.category == ColorProfileCategory.CINEMATIC || it == NONE || it == LEICA_AUTHENTIC
        }
    }
}

data class LensInfo(
    val cameraId: String,
    val physicalId: String? = null,
    val virtualZoomRatio: Float = 1.0f,
    val labelFa: String,
    val labelEn: String,
    val shortBadge: String,
    val focalLengthActual: Float,
    val focalLength35mm: Float,
    val supportsRaw: Boolean,
    val supportsHighRes: Boolean,
    val highResSize: Size?,
    val isoRange: Range<Int>,
    val exposureTimeRangeNs: Range<Long>,
    val minFocusDistance: Float,
    val maxZoom: Float,
    val highSpeedSizes: List<Size>,
    val highSpeedFpsRanges: List<Range<Int>>,
    val maxHighSpeedFps: Int,
    val photoSizes: List<Size>,
    val videoSizes: List<Size>,
    val isFront: Boolean = false,
    val hardwareLevel: Int = 0
) {
    fun getBestPhotoSize(aspectRatio: PhotoAspectRatio, useFullSensorRes: Boolean): Size {
        if (photoSizes.isEmpty()) return Size(4000, 3000)
        if (useFullSensorRes && highResSize != null) {
            return highResSize
        }
        val target = aspectRatio.ratioFloat
        val matching = photoSizes.filter { size ->
            val r = size.width.toFloat() / size.height.toFloat().coerceAtLeast(1f)
            kotlin.math.abs(r - target) < 0.20f
        }
        val pool = matching.ifEmpty { photoSizes }
        return if (useFullSensorRes) {
            pool.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: pool.first()
        } else {
            // Standard GCam binned 12MP-16MP sweet spot for fast HDR+
            pool.firstOrNull { it.width in 3200..4650 } ?: pool.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: pool.first()
        }
    }
}

data class CameraUiState(
    val mode: CaptureMode = CaptureMode.PHOTO,
    val lenses: List<LensInfo> = emptyList(),
    val activeLens: LensInfo? = null,
    val zoomRatio: Float = 1.0f,
    val flashMode: FlashMode = FlashMode.OFF,
    val aspectRatio: PhotoAspectRatio = PhotoAspectRatio.RATIO_4_3,
    val cinemaAspectRatio: CinemaAspectRatio = CinemaAspectRatio.RATIO_2_39_1,
    val useFullSensorRes: Boolean = false,
    val hdrPlusEnabled: Boolean = true,
    val rawEnabled: Boolean = false,
    val colorProfile: ColorProfile = ColorProfile.GCAM_NATURAL,
    val portraitIntensity: Float = 0.65f,
    val portraitFocusX: Float = 0.5f,
    val portraitFocusY: Float = 0.42f,

    // Preview geometry for aspect-fitted non-warped display
    val previewStreamWidth: Int = 1440,
    val previewStreamHeight: Int = 1080,

    // GCam Dual Exposure & Shadow
    val evCompensation: Int = 0,
    val evRange: Range<Int> = Range(-12, 12),
    val shadowLift: Float = 0.0f,
    val aeAfLocked: Boolean = false,
    val focusPointNormalized: Pair<Float, Float>? = null,

    // Pro Mode with Single Active Rotating Dial
    val selectedProParam: ProParamType = ProParamType.ISO,
    val manualIso: Int = 200,
    val manualShutterIndex: Int = 0, // 0 = Auto
    val manualFocusDist: Float = 0f, // 0 = Auto
    val manualWbTemp: Int = 5500,    // 5500 = Auto/Daylight
    val isoRange: Range<Int> = Range(50, 6400),
    val shutterOptions: List<String> = listOf(
        "Auto", "1/4000", "1/2000", "1/1000", "1/500", "1/250",
        "1/125", "1/60", "1/30", "1/15", "1/8", "1/4", "1/2", "1s", "2s", "4s", "8s"
    ),
    val focusRange: Range<Float> = Range(0f, 10f),

    // Video / Slow-Mo / Timelapse
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val slowMoFps: Int = 120,
    val isSlowMoSupported: Boolean = true,

    // Auto Panorama
    val isPanoramaRunning: Boolean = false,
    val panoramaProgress: Float = 0f,     // 0f..1f
    val panoramaFramesCount: Int = 0,
    val panoramaTiltDegrees: Float = 0f,  // alignment indicator

    // Processing & UI feedback
    val isProcessing: Boolean = false,
    val processingLabel: String = "",
    val astroCountdownSec: Int = 0,
    val lastCapturedUri: Uri? = null,
    val toastMessage: String? = null,
    val histogramBins: FloatArray = FloatArray(32),
    val deviceTiltDegrees: Float = 0f,
    val isDeviceLevel: Boolean = false,

    // Settings
    val gridType: GridType = GridType.RULE_OF_THIRDS,
    val showLeveler: Boolean = true,
    val showHistogram: Boolean = false,
    val watermarkEnabled: Boolean = false,
    val isPersian: Boolean = true
)
