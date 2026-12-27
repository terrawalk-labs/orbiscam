package com.n30dyn4m1c.photosphere.orbiscam

import org.json.JSONArray
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.objdetect.CharucoBoard
import org.opencv.objdetect.CharucoDetector
import org.opencv.objdetect.Objdetect
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CharucoFrameCheck(
    val ok: Boolean,
    val cornersDetected: Int,
    val width: Int,
    val height: Int,
    val message: String,
)

data class CharucoCalibrationResult(
    val ok: Boolean,
    val rmsPx: Double = -1.0,
    val imagesTotal: Int = 0,
    val imagesUsed: Int = 0,
    val json: String = "",
    val message: String = "",
)

/**
 * On-device OpenCV 4.12 ChArUco calibrator matching the canonical TerraWalk print kit:
 *   - 10x7 squares (9x6 inner corners = 54 total corner IDs)
 *   - 25 mm square side, 19 mm DICT_4X4_50 markers
 *
 * Output JSON follows schema_version "1.1.0" compatible with
 * unical-walk/pipeline/03_calibrate_camera.py and COLMAP OPENCV camera model.
 */
object CharucoCalibrator {
    const val SQUARES_X = 10
    const val SQUARES_Y = 7
    const val INNER_COLS = SQUARES_X - 1 // 9
    const val INNER_ROWS = SQUARES_Y - 1 // 6
    const val MAX_CORNERS = INNER_COLS * INNER_ROWS // 54
    const val SQUARE_MM = 25.0
    const val MARKER_MM = 19.0
    private const val SQUARE_M = 0.025
    private const val MARKER_M = 0.019
    private const val MIN_CORNERS_PER_FRAME = 6
    private const val MIN_VALID_FRAMES = 6

    private fun ensureOpenCv(): Boolean = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)

    private fun buildDetector(): CharucoDetector {
        val dict = Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50)
        val board = CharucoBoard(
            Size(SQUARES_X.toDouble(), SQUARES_Y.toDouble()),
            SQUARE_M.toFloat(),
            MARKER_M.toFloat(),
            dict,
        )
        return CharucoDetector(board)
    }

    /**
     * Checks a single captured image file in raw sensor orientation (no EXIF rotation)
     * so corner coordinates stay consistent across rotated/portrait calibration poses.
     */
    fun detectInFile(file: File): CharucoFrameCheck {
        if (!file.isFile) {
            return CharucoFrameCheck(false, 0, 0, 0, "File non trovato")
        }
        if (!ensureOpenCv()) {
            return CharucoFrameCheck(false, 0, 0, 0, "OpenCV non disponibile")
        }
        val gray = Imgcodecs.imread(file.absolutePath, Imgcodecs.IMREAD_GRAYSCALE or Imgcodecs.IMREAD_IGNORE_ORIENTATION)
        val corners = MatOfPoint2f()
        val ids = MatOfInt()
        try {
            if (gray.empty()) {
                return CharucoFrameCheck(false, 0, 0, 0, "Immagine non leggibile")
            }
            val detector = buildDetector()
            detector.detectBoard(gray, corners, ids)
            val count = if (ids.empty()) 0 else ids.total().toInt()
            val ok = count >= MIN_CORNERS_PER_FRAME
            val msg = if (ok) {
                "$count/$MAX_CORNERS angoli ChArUco"
            } else {
                "Solo $count angoli — ripeti scatto più nitido/vicino"
            }
            return CharucoFrameCheck(ok, count, gray.cols(), gray.rows(), msg)
        } catch (t: Throwable) {
            return CharucoFrameCheck(false, 0, 0, 0, "Errore OpenCV: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            gray.release()
            corners.release()
            ids.release()
        }
    }

    /**
     * Calibrates camera intrinsics & distortion from all `calib_*.jpg/.png` frames in [dir].
     */
    fun calibrateDirectory(
        dir: File, lensId: String, lensRole: String, sessionFiles: Set<String>? = null,
    ): CharucoCalibrationResult {
        if (!dir.isDirectory) {
            return CharucoCalibrationResult(false, message = "Cartella calibrazione assente")
        }
        if (!ensureOpenCv()) {
            return CharucoCalibrationResult(false, message = "OpenCV non disponibile sul dispositivo")
        }

        val files = dir.listFiles()
            ?.filter {
                it.isFile && (sessionFiles == null || it.name in sessionFiles) &&
                    it.name.startsWith("calib_") &&
                    it.extension.lowercase(Locale.US) in setOf("jpg", "jpeg", "png")
            }
            ?.sortedBy { it.name }
            .orEmpty()

        if (files.size < MIN_VALID_FRAMES) {
            return CharucoCalibrationResult(
                ok = false,
                imagesTotal = files.size,
                message = "Servono almeno $MIN_VALID_FRAMES scatti validi (trovati ${files.size}).",
            )
        }

        data class FrameObs(
            val name: String,
            val w: Int,
            val h: Int,
            val objPts: Array<Point3>,
            val imgPts: Array<Point>,
        )

        val observations = mutableListOf<FrameObs>()
        val detector = buildDetector()

        for (f in files) {
            val gray = Imgcodecs.imread(f.absolutePath, Imgcodecs.IMREAD_GRAYSCALE or Imgcodecs.IMREAD_IGNORE_ORIENTATION)
            val corners = MatOfPoint2f()
            val ids = MatOfInt()
            try {
                if (gray.empty()) continue
                detector.detectBoard(gray, corners, ids)
                if (ids.empty() || corners.empty()) continue
                val idArr = ids.toArray()
                val ptArr = corners.toArray()
                val n = minOf(idArr.size, ptArr.size)
                if (n < MIN_CORNERS_PER_FRAME) continue

                val objList = ArrayList<Point3>(n)
                val imgList = ArrayList<Point>(n)
                for (i in 0 until n) {
                    val cid = idArr[i]
                    if (cid !in 0 until MAX_CORNERS) continue
                    val col = cid % INNER_COLS
                    val row = cid / INNER_COLS
                    objList.add(Point3((col + 1) * SQUARE_M, (row + 1) * SQUARE_M, 0.0))
                    imgList.add(ptArr[i])
                }
                if (objList.size >= MIN_CORNERS_PER_FRAME) {
                    observations.add(
                        FrameObs(
                            name = f.name,
                            w = gray.cols(),
                            h = gray.rows(),
                            objPts = objList.toTypedArray(),
                            imgPts = imgList.toTypedArray(),
                        )
                    )
                }
            } finally {
                gray.release()
                corners.release()
                ids.release()
            }
        }

        if (observations.size < MIN_VALID_FRAMES) {
            return CharucoCalibrationResult(
                ok = false,
                imagesTotal = files.size,
                imagesUsed = observations.size,
                message = "Solo ${observations.size}/${files.size} foto valide con ChArUco (servono >= $MIN_VALID_FRAMES).",
            )
        }

        // Keep only frames matching the dominant sensor resolution
        val dominantSize = observations.groupingBy { it.w to it.h }.eachCount().maxByOrNull { it.value }!!.key
        val aligned = observations.filter { it.w == dominantSize.first && it.h == dominantSize.second }
        if (aligned.size < MIN_VALID_FRAMES) {
            return CharucoCalibrationResult(
                ok = false,
                imagesTotal = files.size,
                imagesUsed = aligned.size,
                message = "Risoluzioni miste: solo ${aligned.size} scatti a ${dominantSize.first}×${dominantSize.second}.",
            )
        }

        val objMats = mutableListOf<Mat>()
        val imgMats = mutableListOf<Mat>()
        val rvecs = mutableListOf<Mat>()
        val tvecs = mutableListOf<Mat>()
        val cameraMatrix = Mat.eye(3, 3, CvType.CV_64F)
        val distCoeffs = Mat.zeros(5, 1, CvType.CV_64F)
        try {
            for (obs in aligned) {
                objMats.add(MatOfPoint3f(*obs.objPts))
                imgMats.add(MatOfPoint2f(*obs.imgPts))
            }
            val imgSize = Size(dominantSize.first.toDouble(), dominantSize.second.toDouble())
            val rms = Calib3d.calibrateCamera(
                objMats,
                imgMats,
                imgSize,
                cameraMatrix,
                distCoeffs,
                rvecs,
                tvecs,
            )

            val fx = cameraMatrix.get(0, 0)[0]
            val fy = cameraMatrix.get(1, 1)[0]
            val cx = cameraMatrix.get(0, 2)[0]
            val cy = cameraMatrix.get(1, 2)[0]

            // Identical or almost front-facing poses can give a low RMS but
            // an implausible pinhole model for square-pixel phone images.
            if (fx <= 0 || fy <= 0 || fx / fy !in 0.9..1.1 ||
                cx !in 0.0..imgSize.width || cy !in 0.0..imgSize.height
            ) {
                return CharucoCalibrationResult(false, message =
                    "Geometria instabile. Varia di più angolo e distanza dalla tavola.")
            }

            val dArr = DoubleArray(distCoeffs.total().toInt())
            distCoeffs.get(0, 0, dArr)
            val k1 = dArr.getOrElse(0) { 0.0 }
            val k2 = dArr.getOrElse(1) { 0.0 }
            val p1 = dArr.getOrElse(2) { 0.0 }
            val p2 = dArr.getOrElse(3) { 0.0 }

            val kJson = JSONArray().apply {
                for (r in 0..2) {
                    put(
                        JSONArray().apply {
                            for (c in 0..2) put(cameraMatrix.get(r, c)[0])
                        }
                    )
                }
            }
            val distJson = JSONArray().apply { dArr.forEach { put(it) } }
            val colmapParams = JSONArray().apply {
                listOf(fx, fy, cx, cy, k1, k2, p1, p2).forEach { put(it) }
            }
            val colmapCsv = listOf(fx, fy, cx, cy, k1, k2, p1, p2)
                .joinToString(",") { "%.6f".format(Locale.US, it) }

            val roleSlug = lensRole.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            val cameraId = "orbiscam_lens_${lensId}_$roleSlug"
            val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())

            val payload = JSONObject().apply {
                put("schema_version", "1.1.0")
                put("generated_at", nowIso)
                put("classification", "observed_calibration")
                put("source", "OrbisCam on-device OpenCV 4.12")
                put("camera_id", cameraId)
                put("lens_id", lensId)
                put("lens_role", lensRole)
                put(
                    "image_size",
                    JSONObject().apply {
                        put("width", dominantSize.first)
                        put("height", dominantSize.second)
                    },
                )
                put(
                    "board",
                    JSONObject().apply {
                        put("type", "charuco")
                        put("inner_cols", INNER_COLS)
                        put("inner_rows", INNER_ROWS)
                        put("square_mm", SQUARE_MM)
                        put("marker_mm", MARKER_MM)
                        put("dictionary", "DICT_4X4_50")
                    },
                )
                put("images_total", files.size)
                put("images_used", aligned.size)
                put("rms_reprojection_error_px", "%.5f".format(Locale.US, rms).toDouble())
                put("camera_matrix_K", kJson)
                put("distortion_coeffs_opencv", distJson)
                put("colmap_model", "OPENCV")
                put("colmap_params", colmapParams)
                put("colmap_params_csv", colmapCsv)
                put("used_files", JSONArray().apply { aligned.forEach { put(it.name) } })
            }

            val quality = when {
                rms < 0.8 -> "Ottima!"
                rms < 1.5 -> "Buona"
                else -> "Errore alto. Cambia inclinazione e tieni il telefono fermo durante lo scatto."
            }
            return CharucoCalibrationResult(
                ok = rms.isFinite() && rms < 1.5,
                rmsPx = rms,
                imagesTotal = files.size,
                imagesUsed = aligned.size,
                json = payload.toString(2),
                message = "RMS ${"%.3f".format(Locale.US, rms)} px (${aligned.size}/${files.size} foto) · $quality",
            )
        } catch (t: Throwable) {
            return CharucoCalibrationResult(
                ok = false,
                imagesTotal = files.size,
                imagesUsed = aligned.size,
                message = "Calibrazione fallita: ${t.message ?: t.javaClass.simpleName}",
            )
        } finally {
            objMats.forEach { it.release() }
            imgMats.forEach { it.release() }
            rvecs.forEach { it.release() }
            tvecs.forEach { it.release() }
            cameraMatrix.release()
            distCoeffs.release()
        }
    }
}
