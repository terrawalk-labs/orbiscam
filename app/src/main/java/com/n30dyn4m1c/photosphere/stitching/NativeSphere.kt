package com.n30dyn4m1c.photosphere.stitching

import androidx.annotation.Keep
import org.opencv.core.CvType
import org.opencv.core.Mat

@Keep
internal object NativeSphere {
    val available by lazy {
        try {
            System.loadLibrary("sphere")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    @Keep
    class Progress(val report: (Int, Int) -> Unit) {
        fun update(stage: Int, done: Int) = report(stage, done)
    }

    external fun prepare(image: Long, hfov: Float)
    external fun clearPrepared()

    external fun compare(
        previous: Long, current: Long, poses: FloatArray, hfov: Float, vfov: Float,
    ): FloatArray?

    private external fun render(
        frames: LongArray, geometry: DoubleArray, output: Long,
        center: Float, pivot: Float, callback: Progress, repairs: FloatArray,
    ): Float

    fun stitch(
        frames: List<DecodedFrame>, width: Int, center: Float, pivot: Float, progress: Progress, repairs: FloatArray,
    ): EquirectangularRenderer.Rendered {
        val geometry = DoubleArray(frames.size * 11)
        val pointers = LongArray(frames.size) { i ->
            val frame = frames[i]
            frame.sensorBasis.toRotationMatrix().copyInto(geometry, i * 11)
            geometry[i * 11 + 9] = frame.intrinsics.focalXPx
            geometry[i * 11 + 10] = frame.intrinsics.focalYPx
            frame.image.nativeObjAddr
        }
        val canvas = Mat(width / 2, width, CvType.CV_8UC3)
        try {
            val coverage = render(pointers, geometry, canvas.nativeObjAddr, center, pivot, progress, repairs)
            return EquirectangularRenderer.Rendered(canvas, coverage)
        } catch (e: Throwable) {
            canvas.release()
            throw e
        }
    }
}
