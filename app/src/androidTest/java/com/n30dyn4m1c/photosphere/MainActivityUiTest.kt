package com.n30dyn4m1c.photosphere

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    fun calibrationGuideAdvancesAndReturns() {
        composeRule.onNodeWithText("Calibrazione facoltativa").performClick()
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
