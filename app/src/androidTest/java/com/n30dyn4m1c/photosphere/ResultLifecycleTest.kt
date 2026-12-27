package com.n30dyn4m1c.photosphere

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.n30dyn4m1c.photosphere.result.PanoramaResultScreen
import com.n30dyn4m1c.photosphere.storage.MediaExporter
import com.n30dyn4m1c.photosphere.storage.SphereImageStore
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Regression: Back used to keep the very first composition's Working flag. */
class ResultLifecycleTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun savedResultCanLeaveByBackAndButtonAndSurvivesCacheDeletion() {
        val context = ui.activity
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        val sphere = SphereImageStore.writeStitchedSphere(context, bitmap)
        bitmap.recycle()
        val generation = mutableIntStateOf(0)
        var leaves = 0
        val before = MediaExporter.savedPanoramas(context).map { it.uri }.toSet()
        try {
            ui.setContent {
                key(generation.intValue) {
                    PanoramaResultScreen(sphere, listOf(File(context.cacheDir, "unused-frame.jpg")),
                        onTakeAnother = { leaves++ })
                }
            }
            ui.waitUntil(20_000) { MediaExporter.savedPanoramas(context).any { it.uri !in before } }
            ui.waitForIdle()
            ui.runOnIdle { context.onBackPressedDispatcher.onBackPressed() }
            ui.runOnIdle { assertEquals("Back must see the completed export", 1, leaves) }
            ui.runOnIdle { generation.intValue++ }
            ui.waitForIdle()
            ui.onNodeWithText(context.getString(R.string.result_take_another)).performClick()
            ui.runOnIdle { assertEquals("New photo must use the same exit path", 2, leaves) }
            sphere.file.delete()
            val saved = MediaExporter.savedPanoramas(context).filter { it.uri !in before }
            assertEquals(1, saved.size)
            assertTrue(MediaExporter.savedPanoramas(context, library = true).any { it.uri == saved.single().uri })
            context.contentResolver.openInputStream(saved.single().uri)!!.use {
                assertNotNull(android.graphics.BitmapFactory.decodeStream(it))
            }
        } finally {
            sphere.file.delete()
            MediaExporter.savedPanoramas(context).filter { it.uri !in before }.forEach {
                context.contentResolver.delete(it.uri, null, null)
            }
        }
    }
}
