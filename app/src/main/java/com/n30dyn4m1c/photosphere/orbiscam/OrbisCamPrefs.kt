package com.n30dyn4m1c.photosphere.orbiscam

import android.content.Context
import com.n30dyn4m1c.photosphere.camera.DebugTargetPlans
import com.n30dyn4m1c.photosphere.stitching.StitcherBackend
import com.n30dyn4m1c.photosphere.ui.theme.MaterialYou
import java.io.File

/**
 * Optimal defaults & centralized preferences for OrbisCam, including per-lens
 * camera calibration JSON storage (mirrored to orbiscam_calib/lens_<id>/calibration.json).
 */
object OrbisCamPrefs {
    private const val PREFS = "orbiscam_prefs"
    private const val KEY_STRIP_EXIF = "strip_personal_exif"
    private const val KEY_DISABLE_EIS = "photogrammetry_disable_eis"
    private const val KEY_RECORD_AUDIO = "photogrammetry_record_audio"
    private const val KEY_DEV_OPTIONS = "show_dev_options"
    private const val KEY_CALIB_PREFIX = "lens_calib_json_"

    const val DEFAULT_STRIP_EXIF = true
    const val DEFAULT_DISABLE_EIS = true
    const val DEFAULT_RECORD_AUDIO = true
    const val DEFAULT_DEV_OPTIONS = false

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sphereGps(context: Context) = prefs(context).getBoolean("sphere_gps", false)

    fun setSphereGps(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("sphere_gps", enabled).apply()
    }

    fun isStripPersonalExif(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STRIP_EXIF, DEFAULT_STRIP_EXIF)

    fun setStripPersonalExif(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_STRIP_EXIF, value).apply()
    }

    fun isDisableEis(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DISABLE_EIS, DEFAULT_DISABLE_EIS)

    fun setDisableEis(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_DISABLE_EIS, value).apply()
    }

    fun isRecordAudio(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RECORD_AUDIO, DEFAULT_RECORD_AUDIO)

    fun setRecordAudio(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_RECORD_AUDIO, value).apply()
    }

    fun isShowDevOptions(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DEV_OPTIONS, DEFAULT_DEV_OPTIONS)

    fun setShowDevOptions(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEV_OPTIONS, value).apply()
    }

    // --- Per-lens calibration profile storage (app prefs + external file mirror) ---

    fun saveLensCalibrationJson(context: Context, lensId: String, json: String): File {
        prefs(context).edit().putString("$KEY_CALIB_PREFIX$lensId", json).apply()
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val out = File(base, "orbiscam_calib/lens_$lensId/calibration.json")
        out.parentFile?.mkdirs()
        out.writeText(json)
        return out
    }

    fun getLensCalibrationJson(context: Context, lensId: String): String? {
        val cached = prefs(context).getString("$KEY_CALIB_PREFIX$lensId", null)
        if (!cached.isNullOrBlank()) return cached
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val mirror = File(base, "orbiscam_calib/lens_$lensId/calibration.json")
        return if (mirror.isFile) mirror.readText() else null
    }

    fun hasLensCalibration(context: Context, lensId: String): Boolean =
        !getLensCalibrationJson(context, lensId).isNullOrBlank()

    fun resetAllDefaults(context: Context) {
        prefs(context).edit()
            .putBoolean("sphere_gps", false)
            .putBoolean(KEY_STRIP_EXIF, DEFAULT_STRIP_EXIF)
            .putBoolean(KEY_DISABLE_EIS, DEFAULT_DISABLE_EIS)
            .putBoolean(KEY_RECORD_AUDIO, DEFAULT_RECORD_AUDIO)
            .putBoolean(KEY_DEV_OPTIONS, DEFAULT_DEV_OPTIONS)
            .apply()
        MaterialYou.setEnabled(context, false)
        DebugTargetPlans.setSavedType(context, DebugTargetPlans.Type.FULL_SPHERE)
        StitcherBackend.setCrispPixelPick(context, false)
        context.getSharedPreferences("debug_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("use_cpp_stitcher", false).apply()
    }
}
