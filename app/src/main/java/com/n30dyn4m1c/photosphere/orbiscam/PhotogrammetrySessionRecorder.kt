package com.n30dyn4m1c.photosphere.orbiscam

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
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
    val motionWarning: String? = null,
    val step: Int = 0,
)

/** Sensor timestamps use elapsed realtime. Camera timestamps may use a separate clock. */
class PhotogrammetrySessionRecorder(private val context: Context) : SensorEventListener, LocationListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private var activeDir: File? = null
    private var startMonoNs: Long = 0L
    private var startWallIso: String = ""
    private val main = Handler(Looper.getMainLooper())
    private var worker: HandlerThread? = null
    private val extra = mutableMapOf<Int, BufferedWriter>()
    private var ois: BufferedWriter? = null
    private var frames: BufferedWriter? = null
    private var meta = JSONObject()
    private var lastStatsNs = 0L
    private var realtimeCamera = false
    private var frameCount = 0L

    @Synchronized
    fun videoStarted(dir: File) {
        if (!recording || activeDir != dir) return
        meta.put("video_start_elapsed_ns", SystemClock.elapsedRealtimeNanos())
        File(dir, "session_meta.json").writeText(meta.toString(2))
    }

    @Synchronized
    fun frame(result: TotalCaptureResult) {
        if (!recording || !meta.has("video_start_elapsed_ns")) return
        val ts = result[CaptureResult.SENSOR_TIMESTAMP] ?: return
        if (realtimeCamera && ts < startMonoNs) return
        val physical = if (Build.VERSION.SDK_INT >= 28) result[CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID] else null
        exposureNs = result[CaptureResult.SENSOR_EXPOSURE_TIME] ?: 0L
        val crop = result[CaptureResult.SCALER_CROP_REGION]
        val row = listOf(
            ts, result.frameNumber, result[CaptureResult.SENSOR_EXPOSURE_TIME],
            result[CaptureResult.SENSOR_SENSITIVITY], result[CaptureResult.LENS_FOCAL_LENGTH],
            result[CaptureResult.LENS_FOCUS_DISTANCE], result[CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW],
            result[CaptureResult.LENS_OPTICAL_STABILIZATION_MODE],
            result[CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE], physical,
            crop?.left, crop?.top, crop?.right, crop?.bottom,
            result[CaptureResult.CONTROL_AF_STATE], result[CaptureResult.CONTROL_AE_STATE],
            result[CaptureResult.CONTROL_AWB_STATE], result[CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION],
            result[CaptureResult.FLASH_STATE], result[CaptureResult.SENSOR_FRAME_DURATION],
        )
        frames?.write(row.joinToString(",", postfix = "\n") { it?.toString().orEmpty() })
        if (Build.VERSION.SDK_INT >= 28) {
            result[CaptureResult.STATISTICS_OIS_SAMPLES]?.forEach { sample ->
                if (ois == null) {
                    ois = File(activeDir, "ois_samples.csv").bufferedWriter().apply {
                        write("timestamp_ns,frame_number,x_shift_px,y_shift_px\n")
                    }
                }
                ois?.write("${sample.timestamp},${result.frameNumber},${sample.xshift},${sample.yshift}\n")
            }
        }
        frameCount++
    }

    private var recording = false

    private var accelWriter: BufferedWriter? = null
    private var gyroWriter: BufferedWriter? = null
    private var magWriter: BufferedWriter? = null
    private var rotWriter: BufferedWriter? = null
    private var gpsWriter: BufferedWriter? = null

    private val gpxPoints = mutableListOf<Triple<Double, Double, Pair<Double, String>>>()
    private val markers = JSONArray()
    private var step = 0
    private var guide = SurveyGuide.FREE
    private var angularRate = 0.0
    private var exposureNs = 0L

    private var accelCount = 0L
    private var gyroCount = 0L
    private var magCount = 0L
    private var rotCount = 0L
    private var gpsCount = 0L

    var onStats: ((RecorderStats) -> Unit)? = null

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startSession(
        audioTrack: Boolean,
        microphone: Boolean,
        torch: Boolean,
        cameraId: String,
        infinityRequested: Boolean,
        lockRequested: Boolean,
        lensId: String,
        lensRole: String,
        eisDisabledRequested: Boolean,
        dualCamRequested: Boolean,
        label: String = "session",
        route: SurveyGuide = SurveyGuide.FREE,
        tagSideMm: Double? = null,
        tagPairM: Double? = null,
    ): File {
        if (recording) stopSession()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val safeLabel = label.take(80).replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "session" }
        val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(baseDir, "orbiscam_sessions/${stamp}_$safeLabel").apply { mkdirs() }

        activeDir = dir
        recording = true
        meta = JSONObject()
        step = 0
        guide = route
        angularRate = 0.0
        exposureNs = 0L
        frameCount = 0L
        lastStatsNs = 0L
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
            write("timestamp_ns,elapsed_s,lat,lon,alt_m,accuracy_m,speed_ms,bearing_deg,utc_iso,provider,vertical_accuracy_m,speed_accuracy_ms,bearing_accuracy_deg\n")
        }

        val calJson = OrbisCamPrefs.getLensCalibrationJson(context, lensId)
        frames = File(dir, "frame_timestamps.csv").bufferedWriter().apply {
            write("timestamp_ns,frame_number,exposure_ns,iso,focal_mm,focus_diopters,rolling_shutter_skew_ns,ois_mode,eis_mode,physical_id,crop_left,crop_top,crop_right,crop_bottom,af_state,ae_state,awb_state,ev_index,flash_state,frame_duration_ns\n")
        }
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camera = manager.getCameraCharacteristics(cameraId)
        val optics = runCatching { manager.getCameraCharacteristics(lensId.substringBefore("@zoom_")) }.getOrDefault(camera)
        realtimeCamera = camera[CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE] ==
            CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
        meta = JSONObject().apply {
            put("camera_id", cameraId)
            optics[CameraCharacteristics.SENSOR_ORIENTATION]?.let { put("sensor_orientation_deg", it) }
            optics[CameraCharacteristics.LENS_FACING]?.let { put("lens_facing", it) }
            put("focus_infinity_requested", infinityRequested)
            put("ae_awb_lock_requested", lockRequested)
            put("camera_clock", if (realtimeCamera) "elapsed_realtime" else "unknown")
            put("video_start_source", "CameraX.Start_callback")
            put("frame_source", "Camera2_capture_results")
            put("ois_disabled_requested", eisDisabledRequested)
            optics[CameraCharacteristics.LENS_INTRINSIC_CALIBRATION]?.let {
                put("factory_intrinsics_sensor_px", JSONArray(it))
            }
            optics[CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE]?.let {
                put("pre_correction_array", JSONArray(listOf(it.left, it.top, it.right, it.bottom)))
            }
            if (Build.VERSION.SDK_INT >= 28) optics[CameraCharacteristics.LENS_DISTORTION]?.let {
                put("factory_distortion_android", JSONArray(it))
            }
            put("app", "OrbisCam")
            put("kind", SESSION_KIND)
            put("schema_version", "1.5.0")
            put("guide", guide.name)
            put("passes", JSONArray())
            tagSideMm?.let { put("apriltag_side_m", it / 1000.0) }
            tagPairM?.let { put("apriltag_00_01_m", it) }
            put("audio_track_requested", audioTrack)
            put("initial_microphone", microphone)
            put("initial_torch", torch)
            put("controls", JSONArray())
            camera[CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP]?.let { put("ev_step", it.toDouble()) }
            optics[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]?.let {
                put("sensor_size_mm", JSONArray(listOf(it.width, it.height)))
            }
            put("started_utc", startWallIso)
            put("start_elapsed_realtime_ns", startMonoNs)
            put("clock_source", "SystemClock.elapsedRealtimeNanos")
            put("device_sdk", Build.VERSION.SDK_INT)
            put("lens_id", lensId)
            put("lens_role", lensRole)
            put("eis_disabled_requested", eisDisabledRequested)
            put("dual_cam_requested", dualCamRequested)
            put("calibration_status", if (calJson != null) "charuco_stills" else "device_default")
            if (calJson != null) {
                runCatching { put("lens_calibration", JSONObject(calJson)) }
                    .onFailure { put("lens_calibration_raw", calJson) }
            }
        }
        File(dir, "session_meta.json").writeText(meta.toString(2))

        val thread = HandlerThread("OrbisCam-IMU").apply { start() }
        worker = thread
        val handler = Handler(thread.looper)
        val streams = mapOf(
            Sensor.TYPE_GRAVITY to ("gravity" to "gx_ms2,gy_ms2,gz_ms2"),
            Sensor.TYPE_LINEAR_ACCELERATION to ("linear_accel" to "ax_ms2,ay_ms2,az_ms2"),
            Sensor.TYPE_PRESSURE to ("pressure" to "pressure_hpa"),
            Sensor.TYPE_GAME_ROTATION_VECTOR to ("game_rotation" to "qx,qy,qz,qw"),
            Sensor.TYPE_GYROSCOPE_UNCALIBRATED to ("gyro_raw" to "gx_rads,gy_rads,gz_rads,bx,by,bz"),
            Sensor.TYPE_ACCELEROMETER_UNCALIBRATED to ("accel_raw" to "ax_ms2,ay_ms2,az_ms2,bx,by,bz"),
        )
        (listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_ROTATION_VECTOR,
        ) + streams.keys).forEach { type ->
            sensorManager.getDefaultSensor(type)?.let { s ->
                val periodUs = when (type) {
                    Sensor.TYPE_PRESSURE -> 50000
                    Sensor.TYPE_ACCELEROMETER_UNCALIBRATED, Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> 0
                    else -> 10000
                }
                val registered = runCatching { sensorManager.registerListener(this, s, periodUs, handler) }
                    .getOrElse { sensorManager.registerListener(this, s, 10000, handler) }
                if (registered) streams[type]?.let { (name, columns) ->
                    extra[type] = File(dir, "$name.csv").bufferedWriter().apply {
                        write("timestamp_ns,elapsed_s,$columns\n")
                    }
                }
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

        emitStats()
        return dir
    }

    @Synchronized
    fun control(name: String, enabled: Boolean) {
        if (!recording) return
        meta.optJSONArray("controls")?.put(JSONObject().apply {
            put("timestamp_ns", SystemClock.elapsedRealtimeNanos())
            put("name", name)
            put("enabled", enabled)
        })
    }

    @Synchronized
    fun completePass() {
        if (!recording || step !in guide.prompts.indices || !meta.has("video_start_elapsed_ns")) return
        meta.getJSONArray("passes").put(JSONObject().apply {
            put("step", step)
            put("prompt", guide.prompts[step])
            put("completed_ns", SystemClock.elapsedRealtimeNanos())
        })
        step++
        emitStats()
    }

    @Synchronized
    fun addMarker(note: String, nowNs: Long = SystemClock.elapsedRealtimeNanos(), baseline: Double? = null, objectMeters: Double? = null) {
        if (!recording || nowNs < startMonoNs) return
        val elapsedS = (nowNs - startMonoNs) / 1e9
        markers.put(
            JSONObject().apply {
                put("timestamp_ns", nowNs)
                put("elapsed_s", "%.3f".format(Locale.US, elapsedS).toDouble())
                put("utc_iso", isoUtcNow(Date(System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - nowNs) / 1000000)))
                if (markers.length() > 0 && baseline != null) put("camera_distance_from_previous_m", baseline)
                objectMeters?.let { put("object_length_m", it) }
                put("note", note.ifBlank { "Punto di misura / marker" })
            }
        )
        emitStats()
    }

    @Synchronized
    fun stopSession(): File? {
        if (!recording) return activeDir
        recording = false
        sensorManager.unregisterListener(this)
        runCatching { locationManager.removeUpdates(this) }

        worker?.quitSafely()
        worker = null
        (extra.values + listOf(accelWriter, gyroWriter, magWriter, rotWriter, gpsWriter, frames, ois)).forEach { w ->
            runCatching { w?.flush(); w?.close() }
        }
        extra.clear()
        ois = null
        frames = null
        accelWriter = null; gyroWriter = null; magWriter = null; rotWriter = null; gpsWriter = null

        val dir = activeDir
        if (dir != null) {
            meta.put("camera_result_count", frameCount)
            runCatching {
                File(dir, "session_meta.json").writeText(meta.toString(2))
                File(dir, "markers.json").writeText(markers.toString(2))
                writeGpx(File(dir, "track.gpx"))
            }.onFailure { android.util.Log.e("OrbisCam", "Session metadata write failed", it) }
        }
        emitStats()
        return dir
    }

    @Synchronized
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
            motionWarning = motionHint(angularRate, exposureNs),
            step = step,
        )
    }

    @Synchronized
    override fun onSensorChanged(event: SensorEvent) {
        if (!recording) return
        val ts = event.timestamp
        if (ts < startMonoNs) return
        val el = (ts - startMonoNs) / 1e9
        extra[event.sensor.type]?.let { writer ->
            val count = when (event.sensor.type) {
                Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> 3
                Sensor.TYPE_PRESSURE -> 1
                Sensor.TYPE_GAME_ROTATION_VECTOR -> 4
                else -> 6
            }
            writer.write(buildString {
                append(ts).append(',').append(el)
                repeat(count) { i ->
                    append(',')
                    event.values.getOrNull(i)?.let { append(it) }
                }
                append('\n')
            })
        }
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                accelWriter?.write("$ts,$el,${event.values[0]},${event.values[1]},${event.values[2]}\n")
                accelCount++
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroWriter?.write("$ts,$el,${event.values[0]},${event.values[1]},${event.values[2]}\n")
                gyroCount++
                val (x, y, z) = event.values
                angularRate = 0.85 * angularRate + 0.15 * kotlin.math.sqrt((x*x + y*y + z*z).toDouble())
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magWriter?.write("$ts,$el,${event.values[0]},${event.values[1]},${event.values[2]}\n")
                magCount++
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val qw = if (event.values.size > 3) event.values[3] else 1f
                rotWriter?.write("$ts,$el,${event.values[0]},${event.values[1]},${event.values[2]},$qw\n")
                rotCount++
            }
        }
        if (ts - lastStatsNs >= 250_000_000L) {
            lastStatsNs = ts
            main.post { if (recording) emitStats() }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @Synchronized
    override fun onLocationChanged(location: Location) {
        if (!recording) return
        val ts = location.elapsedRealtimeNanos
        if (ts < startMonoNs) return
        val el = (ts - startMonoNs) / 1e9
        val iso = isoUtcNow(Date(location.time))
        gpsWriter?.write(
            "$ts,$el,${location.latitude},${location.longitude},${location.altitude},${location.accuracy},${location.speed},${location.bearing},$iso,${location.provider}," +
                listOf(location.verticalAccuracyMeters.takeIf { location.hasVerticalAccuracy() },
                    location.speedAccuracyMetersPerSecond.takeIf { location.hasSpeedAccuracy() },
                    location.bearingAccuracyDegrees.takeIf { location.hasBearingAccuracy() })
                    .joinToString(",", postfix = "\n") { it?.toString().orEmpty() }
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

    private fun isoUtcNow(date: Date = Date()): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)
}
