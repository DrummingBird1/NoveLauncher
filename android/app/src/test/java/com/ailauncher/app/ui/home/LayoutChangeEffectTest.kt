package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LayoutChangeEffectTest {
    @get:Rule val composeRule = createComposeRule()

    private var open by mutableStateOf<String?>(null)
    private var changes = 0

    @Test fun `only another layout closes what is open, also one that came while the screen was gone`() {
        val screen = StateRestorationTester(composeRule)
        screen.setContent { LayoutChangeEffect(open) { changes++ } }

        fun open(id: String): Int {
            open = id
            composeRule.waitForIdle()
            return changes
        }
        assertEquals("the first one is no change", 0, open("main"))
        assertEquals(1, open("office"))

        screen.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals("the same one after the screen was recreated", 1, changes)
        assertEquals(2, open("main"))
    }
}
