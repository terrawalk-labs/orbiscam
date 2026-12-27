package com.n30dyn4m1c.photosphere

import android.Manifest
import android.graphics.Bitmap
import com.n30dyn4m1c.photosphere.camera.SeamReview
import com.n30dyn4m1c.photosphere.camera.SeamReviewDialog
import com.n30dyn4m1c.photosphere.camera.SphereTarget
import com.n30dyn4m1c.photosphere.camera.seamPreview
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Capture starts from the Italian mode chooser. */
@RunWith(AndroidJUnit4::class)
class MainActivityUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val cameraPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @Test
    fun videoLibraryIsSeparateFromPhotos() {
        composeRule.onNodeWithText("Scatta").assertIsDisplayed()
        composeRule.onNodeWithText("Registra").assertIsDisplayed()
        composeRule.onAllNodesWithText("Visualizza")[1].performClick()
        composeRule.onNodeWithText("Fotogrammetria").assertIsDisplayed()
        composeRule.onNodeWithText("Indietro", substring = true).performClick()
        composeRule.onNodeWithText("Foto 360°").assertIsDisplayed()
    }

    @Test
    fun calibrationGuideAdvancesAndReturns() {
        composeRule.onNodeWithText("Calibrazione").performClick()
        composeRule.onNodeWithText("1/12", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Successiva").performClick()
        composeRule.onNodeWithText("2/12", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Precedente").performClick()
        composeRule.onNodeWithText("1/12", substring = true).assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class PermissionMessageTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun selectOneRepairAcrossLongitudeBoundary() {
        val photo = Bitmap.createBitmap(720, 360, Bitmap.Config.ARGB_8888)
        photo.eraseColor(android.graphics.Color.RED)
        val targets = listOf(SphereTarget(-180f, 0f), SphereTarget(15f, 86f))
        val review = SeamReview(targets.map { it to seamPreview(photo, 0f, it) })
        photo.recycle()
        for ((_, preview) in review.regions) {
            check(preview.getPixel(1, 1) == android.graphics.Color.RED)
            check(preview.getPixel(478, 238) == android.graphics.Color.RED)
        }
        composeRule.setContent { SeamReviewDialog(review) }
        composeRule.onNodeWithContentDescription("Zona 1").performClick()
        composeRule.onNodeWithText("Guidami (1)").performClick()
        check(review.choice.isCompleted)
        check(runBlocking { review.choice.await() } == targets.takeLast(1))
    }

    @Test
    fun rationaleOffersRetry() {
        // Revoking CAMERA from inside an instrumented activity kills the test process.
        var retried = false
        composeRule.setContent {
            PermissionMessage("Camera required", "Grant access", { retried = true })
        }
        composeRule.onNodeWithText("Camera access needed").assertIsDisplayed()
        composeRule.onNodeWithText("Grant access").performClick()
        composeRule.runOnIdle { check(retried) }
    }
}
