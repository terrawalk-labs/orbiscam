package com.n30dyn4m1c.photosphere.orbiscam

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import kotlin.math.atan
import kotlin.math.sqrt

enum class LensRole(val label: String) {
    ULTRAWIDE("Ultrawide"),
    MAIN_WIDE("Main Wide"),
    TELEPHOTO("Telephoto"),
    MACRO("Macro"),
    FRONT("Front"),
    OTHER("Auxiliary"),
}

data class CameraLensInfo(
    val id: String,
    val facing: String,
    val role: LensRole,
    val focalLengthMm: Float?,
    val eq35mm: Int?,
    val sensorSizeMm: String,
    val minFocusDistanceD: Float?,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val hardwareLevel: String,
    val physicalSubIds: List<String>,
    val isPhysicalSubCamera: Boolean = false,
    val parentLogicalId: String? = null,
    val zoomRatioRange: String? = null,
    val targetZoomRatio: Float = 1f,
)

data class DeviceCameraInventory(
    val lenses: List<CameraLensInfo>,
    val concurrentPairs: List<Set<String>>,
) {
    val supportsDualCam: Boolean get() = concurrentPairs.isNotEmpty()
    val backLenses: List<CameraLensInfo> get() = lenses.filter { it.facing == "BACK" }
}

/**
 * Dynamically inspects every Camera2 lens exposed on the Android device
 * (including ultrawide, main, telephoto, macro, and front sensors) and
 * reports hardware concurrent multi-camera support.
 */
object CameraLensInventory {
    fun scan(context: Context): DeviceCameraInventory {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return DeviceCameraInventory(emptyList(), emptyList())

        val rawIds = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
        val concurrent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { manager.concurrentCameraIds.toList() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        fun parseOne(id: String, isSub: Boolean, parentId: String?): CameraLensInfo? = runCatching {
            val c = manager.getCameraCharacteristics(id)
            val facingCode = c.get(CameraCharacteristics.LENS_FACING)
            val facing = when (facingCode) {
                CameraCharacteristics.LENS_FACING_BACK -> "BACK"
                CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                else -> "EXTERNAL"
            }
            val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
            val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val eq35 = if (focal != null && sensor != null && sensor.width > 0f && sensor.height > 0f) {
                val diag = sqrt(sensor.width * sensor.width + sensor.height * sensor.height)
                if (diag > 0f) ((focal * 43.2666f) / diag).toInt() else null
            } else {
                null
            }
            val minFocusD = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
            val oisModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            val hasOis = oisModes?.any { it == CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON } == true
            val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            val hasEis = eisModes?.any { it == CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON } == true
            val hwLevel = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                else -> "EXTERNAL"
            }
            val physIds = if (!isSub && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                c.physicalCameraIds.sorted()
            } else {
                emptyList()
            }
            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else {
                null
            }
            val zoomStr = zoomRange?.let { "%.1f×–%.1f×".format(it.lower, it.upper) }
            val role = classifyRole(facing, eq35, minFocusD, focal, sensor?.width, sensor?.height)
            CameraLensInfo(
                id = id,
                facing = facing,
                role = role,
                focalLengthMm = focal,
                eq35mm = eq35,
                sensorSizeMm = if (sensor != null) "%.2f × %.2f mm".format(sensor.width, sensor.height) else "n/a",
                minFocusDistanceD = minFocusD,
                hasOis = hasOis,
                hasEis = hasEis,
                hardwareLevel = hwLevel,
                physicalSubIds = physIds,
                isPhysicalSubCamera = isSub,
                parentLogicalId = parentId,
                zoomRatioRange = zoomStr,
            )
        }.getOrNull()

        // 1. Scan top-level logical/standalone camera IDs
        val parsed = mutableListOf<CameraLensInfo>()
        val seenIds = mutableSetOf<String>()
        rawIds.forEach { id ->
            seenIds.add(id)
            parseOne(id, isSub = false, parentId = null)?.let { parsed.add(it) }
        }

        // 2. Also scan physical sub-cameras hidden inside logical multi-cameras (Xiaomi, Pixel, Motorola, Samsung)
        parsed.toList().forEach { parent ->
            parent.physicalSubIds.forEach { subId ->
                if (subId !in seenIds) {
                    seenIds.add(subId)
                    parseOne(subId, isSub = true, parentId = parent.id)?.let { parsed.add(it) }
                }
            }
        }

        // 3. Fallback for OEMs (e.g. Xiaomi HyperOS/MIUI) exposing only logical camera "0" with <0.85x zoom ratio
        val backCount = parsed.count { it.facing == "BACK" }
        if (backCount == 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val main = parsed.first { it.facing == "BACK" }
            val zr = runCatching {
                manager.getCameraCharacteristics(main.id).get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            }.getOrNull()
            if (zr != null && zr.lower < 0.85f) {
                val minZ = zr.lower
                val approxEq35 = main.eq35mm?.let { (it * minZ).toInt() }
                parsed.add(
                    main.copy(
                        id = "${main.id}@zoom_${"%.2f".format(minZ)}",
                        role = LensRole.ULTRAWIDE,
                        eq35mm = approxEq35,
                        parentLogicalId = main.id,
                        targetZoomRatio = minZ,
                    )
                )
            }
        }

        return DeviceCameraInventory(
            lenses = parsed,
            concurrentPairs = concurrent,
        )
    }

    private fun classifyRole(
        facing: String,
        eq35: Int?,
        minFocusD: Float?,
        focal: Float?,
        sw: Float?,
        sh: Float?,
    ): LensRole {
        if (facing == "FRONT") return LensRole.FRONT
        // Macro lenses typically focus very close (>= 15 dioptres ~ <= 6.7 cm) on a tiny sensor.
        val tinySensor = sw != null && sh != null && sw * sh < 12f
        if ((minFocusD != null && minFocusD >= 15f) || (tinySensor && eq35 != null && eq35 in 18..35 && (minFocusD == null || minFocusD == 0f))) {
            return LensRole.MACRO
        }
        return when {
            eq35 == null -> LensRole.OTHER
            eq35 < 20 -> LensRole.ULTRAWIDE
            eq35 in 20..36 -> LensRole.MAIN_WIDE
            eq35 > 36 -> LensRole.TELEPHOTO
            else -> LensRole.OTHER
        }
    }

    fun horizontalFovDeg(focalMm: Float?, sensorWidthMm: Float?): Float? {
        if (focalMm == null || sensorWidthMm == null || focalMm <= 0f || sensorWidthMm <= 0f) return null
        return Math.toDegrees(2.0 * atan((sensorWidthMm / (2.0 * focalMm)))).toFloat()
    }
}
