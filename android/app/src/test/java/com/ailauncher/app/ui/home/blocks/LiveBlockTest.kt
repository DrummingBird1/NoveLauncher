package com.ailauncher.app.ui.home.blocks

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.api.DayForecast
import com.ailauncher.app.data.api.ForecastRepository
import com.ailauncher.app.data.api.ForecastState
import com.ailauncher.app.data.api.HourForecast
import com.ailauncher.app.data.api.WeatherForecast
import com.ailauncher.app.data.calendar.CalendarRepository
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.data.media.NowPlayingReader
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.ui.HomeRequest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the blocks show, ask for and keep to themselves. The sources are stand-ins. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class LiveBlockTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val now = System.currentTimeMillis()
    private val calendar = mockk<CalendarRepository>()
    private val music = mockk<NowPlayingReader>()
    private val forecasts = mockk<ForecastRepository>()
    private val viewModel = BlocksViewModel(mockk(), music, forecasts, calendar)

    @Before fun setUp() {
        val dentist = CalendarEvent(7, "Dentist", now, now + 3_600_000)
        every { calendar.agenda() } returns flowOf(Agenda(today = listOf(dentist)))
        every { music.nowPlaying(any()) } returns flowOf(NowPlaying.Silence)
        val name = ComponentName("calendar", "calendar.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(name)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            name,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataAuthority("com.android.calendar", null)
            },
        )
    }

    private val dialogs = mutableListOf<Boolean>()
    private var homeRequest by mutableStateOf<HomeRequest?>(null)

    private fun show(
        block: HomeBlock,
        guarded: GuardedApps = GuardedApps(),
    ) {
        rule.setContent { LiveBlock(block, use24Hour = true, guarded, homeRequest, onLongClick = null, { dialogs += it }, viewModel) }
        rule.waitForIdle()
    }

    private fun text(
        @StringRes id: Int,
    ) = rule.activity.getString(id)

    private fun allow(permission: String) = shadowOf(app).grantPermissions(permission)

    @Test fun `the agenda shows events once the calendar is allowed`() {
        allow(Manifest.permission.READ_CALENDAR)
        show(HomeBlock.AGENDA)
        rule.onNodeWithText("Dentist").assertExists()
    }

    @Test fun `a guarded calendar is not read`() {
        allow(Manifest.permission.READ_CALENDAR)
        for (guarded in listOf(
            GuardedApps(locked = setOf("calendar")),
            GuardedApps(privateFolder = setOf("calendar")),
            GuardedApps(hidden = setOf("calendar")),
            GuardedApps(lockedUnknown = true),
        )) {
            assertEquals(guarded.toString(), true, guarded.hidesEvents(setOf("calendar")))
        }
        show(HomeBlock.AGENDA, GuardedApps(privateFolder = setOf("calendar")))
        rule.onNodeWithText(text(R.string.agenda_private)).assertExists()
        verify(exactly = 0) { calendar.agenda() }
    }

    @Test fun `access to the calendar is asked for only when events may be shown`() {
        show(HomeBlock.AGENDA, GuardedApps(locked = setOf("calendar")))
        rule.onNodeWithText(text(R.string.agenda_private)).performClick()
        rule.waitForIdle()
        assertNull(shadowOf(rule.activity).lastRequestedPermission)
    }

    @Test fun `a tap asks for the calendar when nothing guards it`() {
        show(HomeBlock.AGENDA)
        rule.onNodeWithText(text(R.string.agenda_needs_access)).performClick()
        rule.waitForIdle()
        assertEquals(
            Manifest.permission.READ_CALENDAR,
            shadowOf(rule.activity).lastRequestedPermission.requestedPermissions.single(),
        )
    }

    @Test fun `the music block passes on whose music stays silent`() {
        val guarded = GuardedApps(setOf("a"), setOf("b"), setOf("c"))
        show(HomeBlock.MUSIC, guarded)
        verify(exactly = 1) { music.nowPlaying(guarded) }
    }

    private fun forecast(forDevice: Boolean) =
        ForecastState(
            WeatherForecast(
                fetchedAt = now,
                utcOffsetSeconds = 0,
                now = HourForecast(now / 1000, 21.0, 0),
                hours = listOf(HourForecast(now / 1000 + 3600, 22.0, 0)),
                days = listOf(DayForecast(now / 86_400_000, 0, 25.0, 15.0)),
                forDevice = forDevice,
            ),
            failed = false,
            checkedAt = now,
        )

    private fun openForecast(forDevice: Boolean) {
        every { forecasts.forecast() } returns flowOf(forecast(forDevice))
        show(HomeBlock.WEATHER)
        rule.onNode(hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.action_close)).assertExists()
    }

    @Test fun `Home closes the forecast`() {
        openForecast(forDevice = true)
        assertEquals("the stack it may be in is told", listOf(true), dialogs)
        rule.runOnUiThread { homeRequest = HomeRequest(animate = false) }
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.action_close)).assertDoesNotExist()
        assertEquals(listOf(true, false), dialogs)

        // The launcher is done with the request; the next tap opens it as usual.
        rule.runOnUiThread { homeRequest = null }
        rule.onNode(hasClickAction()).performClick()
        rule.onNodeWithText(text(R.string.action_close)).assertExists()
    }

    @Test fun `with location allowed but unknown, the forecast says which city it is for`() {
        allow(Manifest.permission.ACCESS_COARSE_LOCATION)
        openForecast(forDevice = false)
        rule.onNodeWithText(text(R.string.weather_no_location)).assertExists()
        rule.onNodeWithText(text(R.string.location_default_city)).assertDoesNotExist()
    }

    @Test fun `a forecast for where the phone is needs no note`() {
        allow(Manifest.permission.ACCESS_COARSE_LOCATION)
        openForecast(forDevice = true)
        rule.onNodeWithText(text(R.string.weather_no_location)).assertDoesNotExist()
    }
}
