package com.n30dyn4m1c.photosphere.orbiscam

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.n30dyn4m1c.photosphere.MainActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight ADB/LLM automation receiver.
 *
 * Examples:
 *   adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd list_lenses
 *   adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_photogrammetry
 *   adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_calibration
 */
class AdbControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd")?.lowercase().orEmpty()
        Log.i(TAG, "ADB cmd received: $cmd")

        when (cmd) {
            "list_lenses" -> {
                val inv = CameraLensInventory.scan(context)
                val arr = JSONArray()
                inv.lenses.forEach { l ->
                    arr.put(
                        JSONObject().apply {
                            put("id", l.id)
                            put("facing", l.facing)
                            put("role", l.role.label)
                            put("focal_mm", l.focalLengthMm)
                            put("eq_35mm", l.eq35mm)
                            put("sensor", l.sensorSizeMm)
                            put("ois", l.hasOis)
                            put("eis", l.hasEis)
                            put("level", l.hardwareLevel)
                        }
                    )
                }
                val payload = JSONObject().apply {
                    put("supports_dual_cam", inv.supportsDualCam)
                    put("lenses", arr)
                }.toString()
                Log.i(TAG, "LENSES_JSON=$payload")
                resultData = payload
            }

            "open_photosphere", "open_photogrammetry", "open_calibration" -> {
                val target = when (cmd) {
                    "open_photosphere" -> "capture"
                    "open_photogrammetry" -> "photogrammetry"
                    else -> "calibration"
                }
                val launch = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_START_MODE, target)
                }
                context.startActivity(launch)
                resultData = "{\"ok\":true,\"opened\":\"$target\"}"
            }

            "import_calibration" -> {
                val lensId = intent.getStringExtra("lens_id") ?: "0"
                val json = intent.getStringExtra("json").orEmpty()
                if (json.isBlank()) {
                    resultData = "{\"ok\":false,\"error\":\"missing json extra\"}"
                } else {
                    val saved = OrbisCamPrefs.saveLensCalibrationJson(context, lensId, json)
                    resultData = JSONObject().apply {
                        put("ok", true)
                        put("lens_id", lensId)
                        put("saved_to", saved.absolutePath)
                    }.toString()
                }
            }

            "get_calibration" -> {
                val lensId = intent.getStringExtra("lens_id") ?: "0"
                val json = OrbisCamPrefs.getLensCalibrationJson(context, lensId)
                resultData = JSONObject().apply {
                    put("ok", json != null)
                    put("lens_id", lensId)
                    put("calibration_status", if (json != null) "calibrated" else "uncalibrated")
                    if (json != null) put("json", json)
                }.toString()
            }

            "status" -> {
                val inv = CameraLensInventory.scan(context)
                resultData = JSONObject().apply {
                    put("ok", true)
                    put("app", "OrbisCam")
                    put("lens_count", inv.lenses.size)
                    put("supports_dual_cam", inv.supportsDualCam)
                }.toString()
            }

            else -> {
                resultData = "{\"ok\":false,\"error\":\"unknown cmd: $cmd\"}"
            }
        }
    }

    companion object {
        const val ACTION_CMD = "labs.terrawalk.orbiscam.CMD"
        const val EXTRA_START_MODE = "orbiscam_start_mode"
        private const val TAG = "OrbisCamADB"
    }
}
