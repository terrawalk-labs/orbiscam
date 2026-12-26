package com.n30dyn4m1c.photosphere

import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.n30dyn4m1c.photosphere.stitching.*
import com.n30dyn4m1c.photosphere.storage.SphereImageStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional regression run on a private copied, full-sphere capture in files/replay. */
class ReplaySphereTest {
    @Test fun replay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "replay")
        assumeTrue(File(dir, "capture_debug.json").exists())
        val config = JSONObject(File(dir, "capture_debug.json").readText())
        val frames = dir.listFiles()!!.filter { it.extension == "jpg" }.sorted().map { file ->
            val stamp = ExifInterface(file).getAttribute(ExifInterface.TAG_USER_COMMENT)!!
                .split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
            SphereFrame(file, CameraPose(stamp.getValue("yaw").toFloat(), stamp.getValue("pitch").toFloat(),
                stamp.getValue("roll").toFloat(), stamp["matrix"]?.split(',')?.map { it.toDouble() }?.toDoubleArray()),
                stamp.getValue("index").toInt())
        }
        check(frames.size == config.getInt("targetCount"))
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("archive") == "true") {
            com.n30dyn4m1c.photosphere.storage.SphereArchive.write(
                File(context.filesDir, "replay.zip").outputStream(), frames.map { it.file },
            )
        }
        check(NativeSphere.available)
        val start = android.os.SystemClock.elapsedRealtime()
        val bitmap = runBlocking {
            PhotoSphereStitcher.stitchPhotos(
                frames, config.getDouble("horizontalFovDegrees").toFloat(),
                config.getDouble("verticalFovDegrees").toFloat(),
                pivot = PivotModel.HandheldBodySwivel,
                useRefinement = true, localWarpAlignment = true,
                seamMode = SeamMode.valueOf(args.getString("mode", "WinnerTakeAll")),
                centerLongitudeDegrees = frames.first().pose.yawDegrees,
            ).getOrThrow()
        }
        val duration = android.os.SystemClock.elapsedRealtime() - start
        android.util.Log.i("ReplaySphere", "Decode and stitch: $duration ms for ${frames.size} inputs")
        check(bitmap.width == 2 * bitmap.height)
        val sphere = SphereImageStore.writeStitchedSphere(context, bitmap)
        sphere.file.copyTo(File(context.filesDir, "replay-result.jpg"), overwrite = true)
        bitmap.recycle()
    }
}
