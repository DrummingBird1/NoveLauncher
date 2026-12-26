package com.ailauncher.app.ui.home.blocks

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.data.battery.BatteryState
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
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
}
