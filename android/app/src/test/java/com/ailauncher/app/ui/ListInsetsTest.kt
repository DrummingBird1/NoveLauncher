package com.ailauncher.app.ui

import android.app.Application
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ListInsetsTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var appsField by mutableStateOf(false)
    private var search by mutableStateOf(false)

    private fun mode(): Int {
        composeRule.waitForIdle()
        return composeRule.activity.window.attributes.softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST
    }

    @Test
    @Suppress("DEPRECATION")
    fun `the keyboard stays an inset until the last field that needs it is left`() {
        composeRule.setContent {
            KeyboardAsInset(appsField)
            if (search) KeyboardAsInset()
        }
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED, mode())

        appsField = true
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE, mode())
        // Search opens over the Apps page and takes the focus from its field.
        search = true
        mode()
        appsField = false
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE, mode())

        // Then a covered field slides up again, which the Personal Zone's notes rely on.
        search = false
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_PAN, mode())
    }
}
