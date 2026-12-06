package ir.miladmedia.namacam.camera

import android.content.Context
import android.content.SharedPreferences
import ir.miladmedia.namacam.model.*

class CameraSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("namacam_v3_prefs", Context.MODE_PRIVATE)

    var isPersian: Boolean
        get() = prefs.getBoolean("is_persian", true)
        set(v) = prefs.edit().putBoolean("is_persian", v).apply()

    var aspectRatio: PhotoAspectRatio
        get() = PhotoAspectRatio.entries.getOrElse(prefs.getInt("aspect_ratio", 0)) { PhotoAspectRatio.RATIO_4_3 }
        set(v) = prefs.edit().putInt("aspect_ratio", v.ordinal).apply()

    var cinemaAspectRatio: CinemaAspectRatio
        get() = CinemaAspectRatio.entries.getOrElse(prefs.getInt("cinema_ratio", 0)) { CinemaAspectRatio.RATIO_2_39_1 }
        set(v) = prefs.edit().putInt("cinema_ratio", v.ordinal).apply()

    var useFullSensorRes: Boolean
        get() = prefs.getBoolean("full_sensor_res", false)
        set(v) = prefs.edit().putBoolean("full_sensor_res", v).apply()

    var hdrPlusEnabled: Boolean
        get() = prefs.getBoolean("hdr_plus", true)
        set(v) = prefs.edit().putBoolean("hdr_plus", v).apply()

    var rawEnabled: Boolean
        get() = prefs.getBoolean("raw_dng", false)
        set(v) = prefs.edit().putBoolean("raw_dng", v).apply()

    var colorProfile: ColorProfile
        get() = ColorProfile.entries.getOrElse(prefs.getInt("color_profile", ColorProfile.GCAM_NATURAL.ordinal)) {
            ColorProfile.GCAM_NATURAL
        }
        set(v) = prefs.edit().putInt("color_profile", v.ordinal).apply()

    var portraitIntensity: Float
        get() = prefs.getFloat("portrait_intensity", 0.65f)
        set(v) = prefs.edit().putFloat("portrait_intensity", v).apply()

    var gridType: GridType
        get() = GridType.entries.getOrElse(prefs.getInt("grid_type", GridType.RULE_OF_THIRDS.ordinal)) {
            GridType.RULE_OF_THIRDS
        }
        set(v) = prefs.edit().putInt("grid_type", v.ordinal).apply()

    var showLeveler: Boolean
        get() = prefs.getBoolean("show_leveler", true)
        set(v) = prefs.edit().putBoolean("show_leveler", v).apply()

    var showHistogram: Boolean
        get() = prefs.getBoolean("show_histogram", false)
        set(v) = prefs.edit().putBoolean("show_histogram", v).apply()

    var watermarkEnabled: Boolean
        get() = prefs.getBoolean("watermark", false)
        set(v) = prefs.edit().putBoolean("watermark", v).apply()
}
