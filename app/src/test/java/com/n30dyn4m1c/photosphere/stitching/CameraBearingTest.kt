package com.n30dyn4m1c.photosphere.stitching

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraBearingTest {
    @Test fun `a keypoint reprojects to its original pixel with and without a pivot`() {
        val camera = FrameIntrinsics(750, 1000, 713.0, 719.0)
        val basis = CameraBasis.of(CameraPose(-80f, 64f, -23f))
        val pixel = doubleArrayOf(175.0, 723.0)
        for (ratio in listOf(0.0, 0.035)) {
            val ray = PoseRefiner.cameraBearing(camera, basis, ratio, pixel, 1.0)
            val (x, y, z) = RotationMath.apply(basis.toRotationMatrix(), ray)
            val depth = basis.depthOf(x, y, z) - ratio
            assertEquals(pixel[0], camera.centerXPx + camera.focalXPx * basis.lateralOf(x, y, z) / depth, 1e-6)
            assertEquals(pixel[1], camera.centerYPx - camera.focalYPx * basis.verticalOf(x, y, z) / depth, 1e-6)
        }
    }
}
