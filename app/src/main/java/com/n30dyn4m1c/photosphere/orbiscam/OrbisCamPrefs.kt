package com.n30dyn4m1c.photosphere.orbiscam

import android.content.Context
import com.n30dyn4m1c.photosphere.camera.DebugTargetPlans
import com.n30dyn4m1c.photosphere.stitching.StitcherBackend
import com.n30dyn4m1c.photosphere.ui.theme.MaterialYou

/**
 * Optimal defaults & centralized preferences for OrbisCam.
 */
object OrbisCamPrefs {
    private const val PREFS = "orbiscam_prefs"
    private const val KEY_STRIP_EXIF = "strip_personal_exif"
    private const val KEY_DISABLE_EIS = "photogrammetry_disable_eis"
    private const val KEY_RECORD_AUDIO = "photogrammetry_record_audio"
    private const val KEY_DEV_OPTIONS = "show_dev_options"

    const val DEFAULT_STRIP_EXIF = true
    const val DEFAULT_DISABLE_EIS = true
    const val DEFAULT_RECORD_AUDIO = true
    const val DEFAULT_DEV_OPTIONS = false

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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

    fun resetAllDefaults(context: Context) {
        prefs(context).edit()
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
