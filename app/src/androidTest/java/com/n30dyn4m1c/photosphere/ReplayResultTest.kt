package com.n30dyn4m1c.photosphere

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.n30dyn4m1c.photosphere.camera.SharpnessSelection
import com.n30dyn4m1c.photosphere.storage.MediaExporter
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit opt-in only. Publishes an actual replay to the connected phone's gallery. */
class ReplayResultTest {
    @Test fun saveReplayToGallery() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publishReplay") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val frames = File(context.filesDir, "replay").listFiles()!!.filter { it.extension == "jpg" }
        val file = File(context.filesDir, "replay-result.jpg")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        check(bounds.outWidth > 0 && frames.isNotEmpty())
        val scores = frames.map { SharpnessSelection.laplacianVarianceOf(it) }.sorted()
        android.util.Log.i("ReplayResult", "Sharpness distribution: $scores")
        val exported = runBlocking {
            val attempts = List(2) {
                async { MediaExporter.publishOnce(context, file, bounds.outWidth, bounds.outHeight).getOrThrow() }
            }
            val first = attempts.first().await()
            check(first.uri == attempts.last().await().uri)
            first
        }
        val copy = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(exported.uri)!!.use { BitmapFactory.decodeStream(it, null, copy) }
        check(copy.outWidth == bounds.outWidth && copy.outHeight == bounds.outHeight)
    }
}
