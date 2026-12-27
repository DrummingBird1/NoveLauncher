package com.ailauncher.app.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.UsageStatsRepository
import com.ailauncher.app.ui.FakeLifecycleOwner
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class StatisticsScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `coming back with the access given, the page no longer asks for it`() {
        var given = false
        val usage =
            mockk<UsageStatsRepository> {
                every { hasPermission() } answers { given }
                coEvery { getRangeTotals(any(), any()) } returns emptyList()
            }
        val page = FakeLifecycleOwner(Lifecycle.State.RESUMED)
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides page) { StatisticsScreen(usage, onResetLearning = {}) }
        }
        val asking = composeRule.onNodeWithText(ApplicationProvider.getApplicationContext<Application>().getString(R.string.stats_grant))
        composeRule.waitUntil(5_000) { runCatching { asking.assertExists() }.isSuccess }

        composeRule.runOnUiThread { page.moveTo(Lifecycle.State.STARTED) }
        given = true
        composeRule.runOnUiThread { page.moveTo(Lifecycle.State.RESUMED) }

        composeRule.waitUntil(5_000) { runCatching { asking.assertDoesNotExist() }.isSuccess }
    }
}
