package com.n30dyn4m1c.photosphere.orbiscam

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class RecorderStats(
    val isRecording: Boolean = false,
    val sessionName: String = "",
    val sessionDir: String = "",
    val accelSamples: Long = 0,
    val gyroSamples: Long = 0,
    val magSamples: Long = 0,
    val rotSamples: Long = 0,
    val gpsSamples: Long = 0,
    val markersCount: Int = 0,
    val elapsedSec: Long = 0,
)

/**
 * Synchronized visual-inertial + GPS + voice-note marker logger (MIT design
 * inspired by A3DV/VIRec). Every sample shares the monotonic
 * `SystemClock.elapsedRealtimeNanos()` clock so desktop photogrammetry scripts
 * (`unical-walk/pipeline/01_audit_dataset.py` & `02_extract_keyframes.py`) can
 * verify sync, drift, and rate directly.
 */
class PhotogrammetrySessionRecorder(private val context: Context) : SensorEventListener, LocationListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private var activeDir: File? = null
    private var startMonoNs: Long = 0L
    private var startWallIso: String = ""
    private var selectedLensId: String = "0"
    private var recording = false

    private var accelWriter: BufferedWriter? = null
    private var gyroWriter: BufferedWriter? = null
    private var magWriter: BufferedWriter? = null
    private var rotWriter: BufferedWriter? = null
    private var gpsWriter: BufferedWriter? = null

    private val gpxPoints = mutableListOf<Triple<Double, Double, Pair<Double, String>>>()
    private val markers = JSONArray()

    private var accelCount = 0L
    private var gyroCount = 0L
    private var magCount = 0L
    private var rotCount = 0L
    private var gpsCount = 0L

    var onStats: ((RecorderStats) -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun startSession(
        lensId: String,
        lensRole: String,
        eisDisabledRequested: Boolean,
        dualCamRequested: Boolean,
        label: String = "session",
    ): File {
        if (recording) stopSession()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeLabel = label.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "session" }
        val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(baseDir, "orbiscam_sessions/${stamp}_$safeLabel").apply { mkdirs() }

        activeDir = dir
        selectedLensId = lensId
        startMonoNs = SystemClock.elapsedRealtimeNanos()
        startWallIso = isoUtcNow()
        accelCount = 0; gyroCount = 0; magCount = 0; rotCount = 0; gpsCount = 0
        gpxPoints.clear()
        while (markers.length() > 0) markers.remove(0)

        accelWriter = BufferedWriter(FileWriter(File(dir, "accel.csv"))).apply {
            write("timestamp_ns,elapsed_s,ax_ms2,ay_ms2,az_ms2\n")
        }
        gyroWriter = BufferedWriter(FileWriter(File(dir, "gyro.csv"))).apply {
            write("timestamp_ns,elapsed_s,gx_rads,gy_rads,gz_rads\n")
        }
        magWriter = BufferedWriter(FileWriter(File(dir, "mag.csv"))).apply {
            write("timestamp_ns,elapsed_s,mx_ut,my_ut,mz_ut\n")
        }
        rotWriter = BufferedWriter(FileWriter(File(dir, "rotation.csv"))).apply {
            write("timestamp_ns,elapsed_s,qx,qy,qz,qw\n")
        }
        gpsWriter = BufferedWriter(FileWriter(File(dir, "gps.csv"))).apply {
            write("timestamp_ns,elapsed_s,lat,lon,alt_m,accuracy_m,speed_ms,bearing_deg,utc_iso\n")
        }

        val calJson = OrbisCamPrefs.getLensCalibrationJson(context, lensId)
        val meta = JSONObject().apply {
            put("app", "OrbisCam")
            put("schema_version", "1.1.0")
            put("started_utc", startWallIso)
            put("start_elapsed_realtime_ns", startMonoNs)
            put("clock_source", "SystemClock.elapsedRealtimeNanos")
            put("device_sdk", Build.VERSION.SDK_INT)
            put("lens_id", lensId)
            put("lens_role", lensRole)
            put("eis_disabled_requested", eisDisabledRequested)
            put("dual_cam_requested", dualCamRequested)
            put("calibration_status", if (calJson != null) "calibrated" else "uncalibrated")
            if (calJson != null) {
                runCatching { put("lens_calibration", JSONObject(calJson)) }
                    .onFailure { put("lens_calibration_raw", calJson) }
            }
        }
        File(dir, "session_meta.json").writeText(meta.toString(2))

        listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_ROTATION_VECTOR,
        ).forEach { type ->
            sensorManager.getDefaultSensor(type)?.let { s ->
                sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 0f, this)
            }
        }

        recording = true
        emitStats()
        return dir
    }

    fun addMarker(note: String) {
        if (!recording) return
        val nowNs = SystemClock.elapsedRealtimeNanos()
        val elapsedS = (nowNs - startMonoNs) / 1e9
        markers.put(
            JSONObject().apply {
                put("timestamp_ns", nowNs)
                put("elapsed_s", "%.3f".format(Locale.US, elapsedS).toDouble())
                put("utc_iso", isoUtcNow())
                put("note", note.ifBlank { "Punto di misura / marker" })
            }
        )
        emitStats()
    }

    fun stopSession(): File? {
        if (!recording) return activeDir
        recording = false
        sensorManager.unregisterListener(this)
        runCatching { locationManager.removeUpdates(this) }

        listOf(accelWriter, gyroWriter, magWriter, rotWriter, gpsWriter).forEach { w ->
            runCatching { w?.flush(); w?.close() }
        }
        accelWriter = null; gyroWriter = null; magWriter = null; rotWriter = null; gpsWriter = null

        val dir = activeDir
        if (dir != null) {
            File(dir, "markers.json").writeText(markers.toString(2))
            writeGpx(File(dir, "track.gpx"))
        }
        emitStats()
        return dir
    }

    fun currentStats(): RecorderStats {
        val elapsed = if (recording) (SystemClock.elapsedRealtimeNanos() - startMonoNs) / 1_000_000_000L else 0L
        return RecorderStats(
            isRecording = recording,
            sessionName = activeDir?.name.orEmpty(),
            sessionDir = activeDir?.absolutePath.orEmpty(),
            accelSamples = accelCount,
            gyroSamples = gyroCount,
            magSamples = magCount,
            rotSamples = rotCount,
            gpsSamples = gpsCount,
            markersCount = markers.length(),
            elapsedSec = elapsed,
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!recording) return
        val ts = event.timestamp
        val el = (SystemClock.elapsedRealtimeNanos() - startMonoNs) / 1e9
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                accelWriter?.write("$ts,${"%.4f".format(Locale.US, el)},${event.values[0]},${event.values[1]},${event.values[2]}\n")
                accelCount++
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroWriter?.write("$ts,${"%.4f".format(Locale.US, el)},${event.values[0]},${event.values[1]},${event.values[2]}\n")
                gyroCount++
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magWriter?.write("$ts,${"%.4f".format(Locale.US, el)},${event.values[0]},${event.values[1]},${event.values[2]}\n")
                magCount++
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val qw = if (event.values.size > 3) event.values[3] else 1f
                rotWriter?.write("$ts,${"%.4f".format(Locale.US, el)},${event.values[0]},${event.values[1]},${event.values[2]},$qw\n")
                rotCount++
            }
        }
        if ((accelCount + gyroCount) % 40L == 0L) emitStats()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        if (!recording) return
        val ts = SystemClock.elapsedRealtimeNanos()
        val el = (ts - startMonoNs) / 1e9
        val iso = isoUtcNow()
        gpsWriter?.write(
            "$ts,${"%.4f".format(Locale.US, el)},${location.latitude},${location.longitude},${location.altitude},${location.accuracy},${location.speed},${location.bearing},$iso\n"
        )
        gpxPoints.add(Triple(location.latitude, location.longitude, location.altitude to iso))
        gpsCount++
        emitStats()
    }

    private fun writeGpx(out: File) {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"OrbisCam\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <trk><name>${out.parentFile?.name ?: "orbiscam"}</name><trkseg>\n")
        for ((lat, lon, eleIso) in gpxPoints) {
            sb.append("    <trkpt lat=\"$lat\" lon=\"$lon\"><ele>${eleIso.first}</ele><time>${eleIso.second}</time></trkpt>\n")
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        out.writeText(sb.toString())
    }

    private fun emitStats() {
        onStats?.invoke(currentStats())
    }

    private fun isoUtcNow(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
}
