package com.ailauncher.app.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ailauncher.app.ui.FakeLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class TickingTimeTest {
    @get:Rule val composeRule = createComposeRule()

    private lateinit var time: State<Date>

    private fun show(owner: FakeLifecycleOwner) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { time = rememberTickingTime() }
        }
        composeRule.waitForIdle()
    }

    /** The value after more than a second. */
    private fun later(): Date {
        Thread.sleep(5) // Date() reads the real clock
        composeRule.mainClock.advanceTimeBy(1500)
        return time.value
    }

    @Test fun `the clock ticks while the screen is started`() {
        show(FakeLifecycleOwner(Lifecycle.State.STARTED))
        val before = time.value

        assertNotEquals(before, later())
    }

    @Test fun `the clock stands still while the screen is stopped, and catches up`() {
        val owner = FakeLifecycleOwner(Lifecycle.State.STARTED)
        show(owner)
        composeRule.runOnUiThread { owner.moveTo(Lifecycle.State.CREATED) }
        val before = time.value

        assertEquals(before, later())

        composeRule.runOnUiThread { owner.moveTo(Lifecycle.State.STARTED) }
        assertNotEquals(before, later())
    }
}
