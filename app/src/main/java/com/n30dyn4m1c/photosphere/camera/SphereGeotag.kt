package com.n30dyn4m1c.photosphere.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import com.n30dyn4m1c.photosphere.orbiscam.OrbisCamPrefs
import kotlin.math.atan2
import kotlin.math.hypot

/** Anchor the rear camera's optical axis when the panorama centre is chosen. */
internal class SphereGeotag(context: Context) : SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locations = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var fix: Location? = null
    private var magnetic: Double? = null
    private var bearingNs = 0L
    private var anchorNs = 0L
    private var anchoredBearing: Double? = null
    var location: Location? = null
        private set

    fun start(context: Context) {
        if (!OrbisCamPrefs.sphereGps(context) ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this) }
        sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensors.unregisterListener(this)
        runCatching { locations.removeUpdates(this) }
    }

    override fun onLocationChanged(value: Location) {
        if (!value.hasAccuracy() || value.accuracy > 25f) return
        fix = value
        if (anchorNs > 0 && location == null && value.elapsedRealtimeNanos - anchorNs in 0..30_000_000_000L) {
            location = value
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val matrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        val east = -matrix[2].toDouble()
        val north = -matrix[5].toDouble()
        magnetic = if (event.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM && hypot(east, north) > .5) {
            Math.toDegrees(atan2(east, north))
        } else null
        bearingNs = event.timestamp
    }

    fun anchor() {
        anchorNs = SystemClock.elapsedRealtimeNanos()
        location = fix?.takeIf { anchorNs - it.elapsedRealtimeNanos in 0..15_000_000_000L }
        anchoredBearing = magnetic?.takeIf { anchorNs - bearingNs in 0..500_000_000L }
    }

    fun heading(): Double? {
        val point = location ?: return null
        val bearing = anchoredBearing ?: return null
        val field = GeomagneticField(point.latitude.toFloat(), point.longitude.toFloat(), point.altitude.toFloat(), point.time)
        return (bearing + field.declination + 360.0) % 360.0
    }
}
