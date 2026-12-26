package com.ailauncher.app.ui.home.blocks

import android.app.Application
import android.icu.text.Bidi
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.data.api.DayForecast
import com.ailauncher.app.data.api.ForecastState
import com.ailauncher.app.data.api.HourForecast
import com.ailauncher.app.data.api.WeatherForecast
import com.ailauncher.app.data.battery.BatteryState
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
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
@Config(sdk = [33], application = Application::class)
class BlockCardsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()

    private fun show(
        width: Int = 300,
        height: Int = 160,
        content: @Composable () -> Unit,
    ) = rule.setContent { Box(Modifier.size(width.dp, height.dp)) { content() } }

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ) = rule.activity.getString(id, *args)

    @Test fun `music without access explains, and a tap leads to the setting`() {
        show { MusicCard(NowPlaying.NoAccess, MusicActions(), { done += "open" }, null) }
        rule.onNodeWithText(text(R.string.music_needs_access)).performClick()
        assertEquals(listOf("open"), done)
    }

    @Test fun `music buttons do what they say, and one that can't is off`() {
        val track = NowPlaying.Track("p", "Song", "Band", null, playing = true, hasPrevious = true, hasNext = false)
        show { MusicCard(track, MusicActions({ done += "previous" }, { done += "pause" }, { done += "next" }), { done += "open" }, null) }
        rule.onNodeWithText("Band").assertExists()
        rule.onNodeWithContentDescription(text(R.string.music_previous)).performClick()
        rule.onNodeWithContentDescription(text(R.string.music_pause)).performClick()
        rule.onNodeWithContentDescription(text(R.string.music_next)).assertIsNotEnabled()
        rule.onNodeWithText("Song", useUnmergedTree = true).performClick()
        assertEquals(listOf("previous", "pause", "open"), done)
    }

    @Test fun `two rows of cells have room for the title and the button, with a large font too`() {
        val track = NowPlaying.Track("p", "Song", "Band", null, playing = true, hasPrevious = true, hasNext = false)
        show(width = 204) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.8f)) {
                MusicCard(track, MusicActions(), {}, null)
            }
        }
        rule.onNodeWithText("Song", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription(text(R.string.music_pause)).assertExists()
    }

    @Test fun `an event opens by a tap, and a long press on it still edits the screen`() {
        val now = System.currentTimeMillis()
        val event = CalendarEvent(7, "Dentist", now, now + 3_600_000)
        val state = AgendaState.Events(Agenda(today = listOf(event)))
        show { AgendaCard(state, true, { done += "calendar" }, { done += it.title }, { done += "edit" }) }
        rule.onNodeWithText("Dentist").performClick()
        rule.onNodeWithText("Dentist").performTouchInput { longClick() }
        assertEquals(listOf("Dentist", "edit"), done)
    }

    @Test fun `the agenda without permission says what a tap does`() {
        show { AgendaCard(AgendaState.NoAccess(blocked = false), true, { done += "ask" }, {}, null) }
        rule.onNodeWithText(text(R.string.agenda_needs_access)).performClick()
        assertEquals(listOf("ask"), done)
    }

    @Test fun `the battery tells the time to full only when it is known`() {
        show { BatteryCard(BatteryState(64, charging = true, full = false, minutesToFull = 107), {}, null) }
        rule.onNodeWithText(text(R.string.battery_full_in_hours, 1, 47), substring = true).assertExists()
    }

    @Test fun `a narrow battery card says in words what its ring shows`() {
        val state = mutableStateOf(BatteryState(9, charging = false, full = false, minutesToFull = null))
        show(width = 100, height = 80) { BatteryCard(state.value, { done += "open" }, null) }
        val battery = text(R.string.block_battery)
        rule.onNodeWithContentDescription("$battery, 9%, ${text(R.string.battery_low)}").performClick()
        assertEquals(listOf("open"), done)

        state.value = BatteryState(64, charging = true, full = false, minutesToFull = 107)
        rule.onNodeWithContentDescription("$battery, 64%, ${text(R.string.battery_charging)}").assertExists()

        state.value = BatteryState(64, charging = false, full = false, minutesToFull = null)
        rule.onNodeWithContentDescription("$battery, 64%").assertExists()
    }

    @Test fun `with a large font in one row the battery says charging, not half a time`() {
        show(height = 80) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.8f)) {
                BatteryCard(BatteryState(64, charging = true, full = false, minutesToFull = 47), {}, null)
            }
        }
        rule.onNodeWithText(text(R.string.battery_charging), substring = true).assertExists()
    }

    @Test fun `a narrow music card says what plays, beside its button`() {
        val track = NowPlaying.Track("p", "Song", "Band", null, playing = true, hasPrevious = true, hasNext = false)
        show(width = 60, height = 80) { MusicCard(track, MusicActions(playOrPause = { done += "pause" }), { done += "open" }, null) }
        rule.onNodeWithContentDescription("Song, Band").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription(text(R.string.music_pause)).performClick()
        assertEquals(listOf("open", "pause"), done)
    }

    @Test fun `every event is a target for a finger, and what is left out is told`() {
        val now = System.currentTimeMillis()
        val events = List(5) { CalendarEvent(it.toLong(), "Event $it", now, now + (it + 1) * 3_600_000) }
        show(height = 200) { AgendaCard(AgendaState.Events(Agenda(today = events)), true, {}, {}, null) }
        rule.onNodeWithText("Event 0").assertHeightIsAtLeast(40.dp)
        rule.onNodeWithText("Event 2").assertHeightIsAtLeast(40.dp)
        rule.onNodeWithText("Event 3").assertDoesNotExist()
        rule.onNodeWithText(rule.activity.resources.getQuantityString(R.plurals.agenda_more, 2, 2)).assertExists()
    }

    @Test fun `a single row of cells still has room for the next event under its day`() {
        val now = System.currentTimeMillis()
        val event = CalendarEvent(7, "Dentist", now, now + 3_600_000)
        show(height = 72) { AgendaCard(AgendaState.Events(Agenda(today = listOf(event))), true, {}, {}, null) }
        val row = rule.onNodeWithText("Dentist").getUnclippedBoundsInRoot()
        assertTrue("$row", row.bottom <= 72.dp - 10.dp)
    }

    private fun forecast(temperature: Double = 21.0): ForecastState {
        val now = System.currentTimeMillis()
        val hour = now / 3_600_000 * 3600
        val forecast =
            WeatherForecast(
                fetchedAt = now,
                utcOffsetSeconds = 0,
                now = HourForecast(hour, temperature, 0),
                hours = List(12) { HourForecast(hour + (it + 1) * 3600, temperature + it + 1, 0) },
                days = List(3) { DayForecast(now / 86_400_000 + it, 0, temperature + 20, temperature - 20) },
                forDevice = true,
            )
        return ForecastState(forecast, failed = false, checkedAt = now)
    }

    @Test fun `with the largest font an hour in the forecast is not cut`() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                WholeForecast(forecast(), true) {}
            }
        }
        // The hour, the picture and the temperature need about 51 sp.
        rule.onNodeWithText(degrees(22.0)).assertHeightIsAtLeast(95.dp)
    }

    @Test fun `a screen reader hears an hour and a day as one`() {
        rule.setContent { WholeForecast(forecast(), true) {} }
        rule.onNode(hasText(degrees(22.0)) and hasText(":00", substring = true)).assertExists()
        rule
            .onAllNodes(
                hasText(degrees(1.0), substring = true) and hasContentDescription(text(R.string.weather_clear)),
            ).assertCountEquals(2)
    }

    @Test fun `on the card the whole weather is one stop`() {
        show(height = 240) { WeatherCard(forecast(), true, {}, null) }
        rule.onAllNodes(isRoot().not() and hasText("°", substring = true)).assertCountEquals(1)
    }

    @Test fun `the minus stays before the number in a right-to-left line`() {
        val line = text(R.string.weather_high_low, degrees(-5.0), degrees(-12.0))
        val asDrawn = Bidi(line, Bidi.RTL.toInt()).writeReordered(Bidi.REMOVE_BIDI_CONTROLS.toInt())
        assertEquals("-12°↓ -5°↑", asDrawn)
    }
}
