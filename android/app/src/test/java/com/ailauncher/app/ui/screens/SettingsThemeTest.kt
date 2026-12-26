package com.ailauncher.app.ui.screens

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createComposeRule
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.LocalReduceMotion
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class SettingsThemeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `reduce motion holds in the settings too`() {
        val settings = mockk<SettingsRepository>()
        every { settings.appearanceFlow } returns flowOf(AppearanceSettings())
        every { settings.smartControlFlow } returns flowOf(SmartControlSettings(reduceMotion = true))
        var reduced = false
        rule.setContent {
            SettingsTheme(settings) {
                val now = LocalReduceMotion.current
                SideEffect { reduced = now }
            }
        }
        rule.waitForIdle()
        assertTrue(reduced)
    }
}
