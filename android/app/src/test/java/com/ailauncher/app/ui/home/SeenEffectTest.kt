package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ailauncher.app.ui.FakeLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class SeenEffectTest {
    @get:Rule val composeRule = createComposeRule()

    private val seen = mutableListOf<List<String>>()
    private val owner = FakeLifecycleOwner(Lifecycle.State.RESUMED)
    private var packages by mutableStateOf(listOf("a", "b"))
    private var onThisPage by mutableStateOf(true)

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { SeenEffect(packages, onThisPage) { seen += it } }
        }
        composeRule.waitForIdle()
    }

    private fun change(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    @Test fun `what is on screen counts once per visit`() {
        show()
        change { packages = listOf("a", "c") }

        assertEquals(listOf(listOf("a", "b")), seen)
    }

    @Test fun `another page in front counts nothing until the user comes back`() {
        onThisPage = false
        show()
        assertEquals(emptyList<List<String>>(), seen)

        change { onThisPage = true }
        assertEquals(1, seen.size)
    }

    @Test fun `a launcher that isn't in front counts nothing until it is`() {
        owner.moveTo(Lifecycle.State.STARTED)
        show()
        assertEquals(emptyList<List<String>>(), seen)

        change { owner.moveTo(Lifecycle.State.RESUMED) }
        change { owner.moveTo(Lifecycle.State.STARTED) }
        change { owner.moveTo(Lifecycle.State.RESUMED) }
        assertEquals(2, seen.size)
    }

    @Test fun `suggestions that arrive later are counted when they do`() {
        packages = emptyList()
        show()
        assertEquals(emptyList<List<String>>(), seen)

        change { packages = listOf("a") }
        assertEquals(listOf(listOf("a")), seen)
    }
}
