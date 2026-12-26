package com.n30dyn4m1c.photosphere.camera

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.n30dyn4m1c.photosphere.R
import com.n30dyn4m1c.photosphere.sensor.OrientationData
import com.n30dyn4m1c.photosphere.stitching.NativeSphere
import com.n30dyn4m1c.photosphere.storage.BufferedFrame
import com.n30dyn4m1c.photosphere.util.Logging
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import kotlin.math.abs

internal enum class LensMove(val label: Int) {
    Left(R.string.lens_left), Right(R.string.lens_right),
    Up(R.string.lens_up), Down(R.string.lens_down),
    Back(R.string.lens_back), Forward(R.string.lens_forward);

    companion object {
        // Image motion AFTER compensating rotation, in focal lengths. A
        // positive scale change means the operator has moved closer.
        fun from(x: Float, y: Float, scale: Float, support: Int): LensMove? = when {
            support < 8 || !x.isFinite() || !y.isFinite() || !scale.isFinite() -> null
            abs(x) > .25f || abs(y) > .25f || abs(scale) > .18f -> null
            abs(x) > .045f && abs(x) >= abs(y) -> if (x > 0) Right else Left
            abs(y) > .045f -> if (y > 0) Down else Up
            support >= 14 && abs(scale) > .075f -> if (scale > 0) Back else Forward
            else -> null
        }
    }
}

internal data class LensAdvice(val index: Int, val move: LensMove, val at: Long) {
    fun valid(target: Int, now: Long) = index == target && now - at in 0..550
}

/** Two consecutive, independent preview samples must agree before pausing a shot. */
internal class LensConsensus {
    private var last: LensAdvice? = null
    fun accept(next: LensAdvice?): LensAdvice? {
        val prior = last
        last = next
        return next?.takeIf { prior?.move == it.move && prior.valid(it.index, it.at) }
    }
}

/** CameraX keeps only the latest luma plane. No preview frames are written to disk. */
internal class LensGuide(
    private val orientation: () -> OrientationData,
    private val run: () -> CaptureGuidance,
    private val frames: () -> List<BufferedFrame>,
    private val optics: () -> FieldOfView,
    private val paused: () -> Boolean,
    private val publish: (LensAdvice?) -> Unit,
) : ImageAnalysis.Analyzer {
    private val consensus = LensConsensus()
    private var lastSample = 0L
    private var lastFrame: BufferedFrame? = null
    private var reference = ByteArray(0)
    private var width = 0
    private var height = 0
    private var failed = false

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (failed || now - lastSample < 95) return
            lastSample = now
            val advice = estimate(image, now)
            val confirmed = consensus.accept(advice)
            // Do not publish a result that arrived after a retake or shutter.
            val current = run()
            publish(confirmed?.takeIf {
                !current.isCapturing && !current.isComplete && !paused() &&
                    it.valid(current.activeIndex, SystemClock.elapsedRealtime())
            })
        } catch (e: Exception) {
            failed = true
            publish(null)
            Logging.w("Visual guidance unavailable, keeping sensor guidance", e)
        } finally {
            image.close()
        }
    }

    private fun estimate(image: ImageProxy, now: Long): LensAdvice? {
        val state = run()
        val plan = state.plan ?: return null
        if (state.isCapturing || state.isComplete || paused() || state.captured.isEmpty()) return null
        val pose = orientation()
        val m = pose.cameraBasis ?: return null
        if (!pose.hasFix || !pose.accuracy.allowsCapture ||
            SphereProjection.angularDistanceDegrees(pose, plan[state.activeIndex]) > 5f
        ) return null
        val frame = frames().filter { it.cameraBasis != null && it.index in state.captured }
            .maxByOrNull {
                val b = it.cameraBasis!!
                b[2]*m[2] + b[5]*m[5] + b[8]*m[8]
            } ?: return null
        if (!NativeSphere.available) return null
        if (frame !== lastFrame) {
            val decoded = Imgcodecs.imread(frame.file.path, Imgcodecs.IMREAD_REDUCED_GRAYSCALE_8)
            try {
                if (decoded.empty()) return null
                width = decoded.cols()
                height = decoded.rows()
                reference = ByteArray(width * height)
                decoded.get(0, 0, reference)
                lastFrame = frame
            } finally {
                decoded.release()
            }
        }
        val plane = image.planes.first()
        if (plane.pixelStride != 1 || !plane.buffer.isDirect) return null
        val y = Mat(image.height, image.width, CvType.CV_8UC1, plane.buffer, plane.rowStride.toLong())
        val upright = Mat()
        val old = Mat(height, width, CvType.CV_8UC1)
        try {
            when (image.imageInfo.rotationDegrees) {
                90 -> Core.rotate(y, upright, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(y, upright, Core.ROTATE_180)
                270 -> Core.rotate(y, upright, Core.ROTATE_90_COUNTERCLOCKWISE)
                else -> y.copyTo(upright)
            }
            if (abs(upright.cols().toFloat()/upright.rows() - width.toFloat()/height) > .02f) return null
            old.put(0, 0, reference)
            val fov = optics()
            val motion = NativeSphere.compare(
                old.nativeObjAddr, upright.nativeObjAddr, frame.cameraBasis!! + m,
                fov.horizontalDegrees, fov.verticalDegrees,
            ) ?: return null
            // Reject late preview samples during a turn. A stale angle is
            // indistinguishable from a lateral translation on a flat wall.
            val latest = orientation().cameraBasis ?: return null
            val alignment = m[2] * latest[2] + m[5] * latest[5] + m[8] * latest[8]
            if (alignment < 0.99985f) return null
            val move = LensMove.from(motion[0], motion[1], motion[2], motion[3].toInt()) ?: return null
            return LensAdvice(state.activeIndex, move, now)
        } finally {
            old.release()
            upright.release()
            y.release()
        }
    }
}
