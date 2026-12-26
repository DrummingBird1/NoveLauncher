package com.ailauncher.app.ui

import android.app.Activity
import android.app.Application
import android.app.role.RoleManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The system only shows its question when it is started for a result. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class HomeRoleTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val activity get() = shadowOf(composeRule.activity)

    @Before fun show() {
        composeRule.setContent {
            val ask = rememberHomeRoleRequest()
            TextButton(onClick = ask) { Text("ask") }
        }
    }

    private fun offerRole() {
        shadowOf(composeRule.activity.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_HOME)
    }

    private fun ask() {
        composeRule.onNodeWithText("ask").performClick()
        composeRule.waitForIdle()
    }

    private fun answer(question: Intent) {
        composeRule.runOnUiThread { activity.receiveResult(question, Activity.RESULT_CANCELED, null) }
        composeRule.waitForIdle()
    }

    @Test fun `the system's question is started for a result`() {
        offerRole()
        ask()

        val started = activity.nextStartedActivityForResult
        assertEquals("android.app.role.action.REQUEST_ROLE", started.intent.action)
        assertTrue("started without waiting for a result", started.requestCode >= 0)
    }

    @Test fun `when the system doesn't ask, its settings page opens`() {
        offerRole()
        ask()
        answer(activity.nextStartedActivityForResult.intent)

        assertEquals(Settings.ACTION_HOME_SETTINGS, activity.nextStartedActivity?.action)
    }

    @Test fun `a user who says no isn't sent to the settings`() {
        offerRole()
        ask()
        val question = activity.nextStartedActivityForResult.intent
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        answer(question)

        assertEquals("the last thing that was opened", question.action, activity.nextStartedActivity?.action)
        assertNull(activity.nextStartedActivity)
    }

    @Test fun `a phone without the question opens the settings page`() {
        ask()

        assertEquals(Settings.ACTION_HOME_SETTINGS, activity.nextStartedActivity?.action)
    }
}
