package com.n30dyn4m1c.photosphere.stitching

import android.content.Context
import com.n30dyn4m1c.photosphere.BuildConfig

/**
 * Stitcher backend selection utility.
 * 
 * Determines which stitching backend to use based on debug preferences.
 * This is a debug-only feature - release builds always use the Kotlin backend.
 */
object StitcherBackend {
    
    /** SharedPreferences key for C++ stitcher toggle */
    private const val PREFS_KEY = "use_cpp_stitcher"
    private const val CRISP_KEY = "crisp_pixel_pick"
    private const val PREFS_NAME = "debug_prefs"
    
    /**
     * Enum for available stitcher backends
     */
    enum class Backend {
        /** Kotlin-based stitcher with OpenCV Java (default) */
        KOTLIN,
        /** C++ OpenCV native stitcher (debug only, requires native library) */
        CPP_OPENCV
    }
    
    /**
     * Gets the currently selected stitcher backend from preferences.
     * Returns KOTLIN in release builds or if preference is not set.
     */
    fun getSelectedBackend(context: Context): Backend = Backend.KOTLIN

    fun isCppStitcherSelected(context: Context): Boolean = false

    fun isCrispPixelPick(context: Context): Boolean = false

    fun setCrispPixelPick(context: Context, enabled: Boolean) = Unit

    fun setBackend(context: Context, backend: Backend) = Unit

    fun getBackendDescription(context: Context): String =
        "Kotlin (OpenCV Java) - Sensor-guided capture with multiband blending"
}