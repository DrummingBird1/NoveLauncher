package com.ailauncher.app.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.ailauncher.app.R
import com.ailauncher.app.data.api.WeatherData
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.ClockSettings
import com.ailauncher.app.domain.models.ThemeMode
import com.ailauncher.app.domain.models.ThemePreset
import com.ailauncher.app.ui.theme.AILauncherTheme
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ClockColorTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val theme = Color(0xFF1A1A2E)

    // What 10.x stored for someone who never opened the colour pickers.
    private val untouched = """{"fontSize":72,"fontColor":"#FFFFFF","analogColor":"#FFFFFF"}"""

    private fun contrast(
        a: Color,
        b: Color,
    ): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test fun `a colour nobody picked follows the theme, also in settings stored before the flag`() {
        listOf(ClockSettings(), Json.decodeFromString<ClockSettings>(untouched)).forEach {
            assertEquals(theme, clockTextColor(it, theme))
            assertEquals(theme, clockHandsColor(it, theme))
        }
    }

    @Test fun `a picked colour is kept, also in settings stored before the flag`() {
        val old = Json.decodeFromString<ClockSettings>("""{"fontColor":"#FF4444","analogColor":"#2ED573"}""")
        assertEquals(Color(0xFFFF4444), clockTextColor(old, theme))
        assertEquals(Color(0xFF2ED573), clockHandsColor(old, theme))
    }

    @Test fun `white can still be picked on a light theme`() {
        val white = ClockSettings(fontColorChosen = true, analogColorChosen = true)
        val stored = Json.decodeFromString<ClockSettings>(Json.encodeToString(ClockSettings.serializer(), white))
        assertEquals(Color.White, clockTextColor(stored, theme))
        assertEquals(Color.White, clockHandsColor(stored, theme))
    }

    @Test fun `the clock on the home screen is readable on every preset, dark and light`() {
        val appearance = androidx.compose.runtime.mutableStateOf(AppearanceSettings())
        var background = Color.Unspecified
        composeRule.setContent {
            AILauncherTheme(appearance.value) {
                background = MaterialTheme.colorScheme.background
                ClockHeader(appearance.value.clock, WeatherData(21.0, 0, 0.0, 1, R.string.weather_clear), onClick = {})
            }
        }
        for (preset in ThemePreset.PRESETS) {
            for (mode in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
                appearance.value = AppearanceSettings(themePresetId = preset.id, themeMode = mode)
                composeRule.waitForIdle()
                val layouts = mutableListOf<TextLayoutResult>()
                composeRule
                    .onNode(hasText("21°", substring = true))
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val color =
                    layouts
                        .single()
                        .layoutInput.style.color
                        .copy(alpha = 1f)
                assertTrue("${preset.id}/$mode: $color on $background", contrast(color, background) >= 4.5f)
            }
        }
    }
}
