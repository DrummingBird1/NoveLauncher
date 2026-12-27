package com.ailauncher.app.ui.screens

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.calendar.CalendarRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.search.SearchMatcher
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.BiometricHelper
import com.ailauncher.app.ui.InLauncher
import com.ailauncher.app.ui.LauncherActivity
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.cover
import com.ailauncher.app.ui.coverBottom
import com.ailauncher.app.ui.lock.CredentialPrompter
import com.ailauncher.app.ui.search.QuickAction
import com.ailauncher.app.ui.search.whenAndWhere
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class GlobalSearchScreenTest {
    // The v2 rule: in the older one an effect goes on in the background thread it waited for, and what it
    // writes from there is sometimes not drawn.
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hidden = MutableStateFlow(HiddenAppsSettings())
    private val security = MutableStateFlow(SecuritySettings())
    private val appLauncher = mockk<AppLauncher>()
    private val viewModel = mockk<LauncherViewModel>()
    private val calendar = mockk<CalendarRepository>()
    private val apps = listOf(app("Messages"), app("Mail"), app("Bank"))
    private val state = MutableStateFlow(LauncherViewModel.AppListState(isLoading = false, rankedApps = apps))
    private val locks = mockk<AppLockManager>()
    private val biometrics = mockk<BiometricHelper>()
    private val prompter =
        CredentialPrompter(Robolectric.buildActivity(FragmentActivity::class.java).setup().get(), locks, biometrics)
    private val openedPage = slot<Intent>()
    private val launcher =
        mockk<LauncherActivity> {
            every { prompter } returns this@GlobalSearchScreenTest.prompter
            every { shouldShowRequestPermissionRationale(any()) } returns false
            every { openWithLockCheck(capture(openedPage)) } returns Unit
        }
    private var dismissed by mutableStateOf(false)

    private fun app(label: String) =
        RankedApp(
            app = AppInfo(label.lowercase(), label, null, AppCategory.UTILITIES, isSystemApp = false, installTime = 0),
            weightScore = 0f,
            usageMinutesToday = 0,
            launchCountToday = 0,
            lastUsedTimestamp = 0,
            smartFolder = AppCategory.UTILITIES,
        )

    private fun shortcut(label: String) =
        ShortcutInfo
            .Builder(context, label)
            .setShortLabel(label)
            .setIntent(Intent(Intent.ACTION_VIEW))
            .build()

    @Before fun setUp() {
        every { viewModel.appState } returns state
        every { viewModel.hiddenApps } returns hidden
        every { viewModel.security } returns security
        every { viewModel.appearance } returns MutableStateFlow(AppearanceSettings())
        coEvery { calendar.upcoming(any(), any()) } returns emptyList()
        every { viewModel.searchApps(any(), any()) } answers {
            apps.filter { SearchMatcher.score(firstArg(), it.app.label) > 0 }
        }
        // Every app has one shortcut, "New message in <app>".
        every { appLauncher.shortcutsOf(any()) } answers {
            firstArg<List<AppInfo>>().map { it to shortcut("New message in ${it.label}") }
        }
        every { appLauncher.badgedShortcutIcon(any()) } returns null
        coEvery { locks.isAppLocked(any()) } returns false
    }

    /** Types [query] and waits for [until] to be on screen: shortcuts and actions arrive a moment after the apps. */
    private fun search(
        query: String,
        until: String,
    ) {
        composeRule.setContent {
            InLauncher(composeRule.activity, launcher) {
                CompositionLocalProvider(
                    LocalIconCache provides mockk(relaxed = true),
                    LocalAppLauncher provides appLauncher,
                    LocalActivityResultRegistryOwner provides composeRule.activity,
                ) {
                    if (!dismissed) GlobalSearchScreen(viewModel, onDismiss = { dismissed = true }, calendar)
                }
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(query)
        waitFor(until)
    }

    private fun waitFor(text: String) {
        composeRule.waitUntil(5_000) {
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun installSettings() =
        shadowOf(context.packageManager).addResolveInfoForIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), activityInfo("settings"))

    private fun opened() = shadowOf(composeRule.activity).nextStartedActivity?.action

    private fun top(row: SemanticsMatcher) = composeRule.onNode(row).getBoundsInRoot().top

    private fun assertNotFound(text: String) = composeRule.onNodeWithText(text).assertDoesNotExist()

    @Test fun `search finds every settings page, but for those left out on purpose`() {
        // The front page isn't a setting. Which apps are locked does nothing before a code is chosen in Security, one level up.
        val leftOut = listOf(SettingsPage.MAIN, SettingsPage.APP_LOCK_LIST)
        assertEquals(SettingsPage.entries - leftOut, SEARCHABLE_SETTINGS_PAGES.map { it.first }.sorted())
    }

    @Test fun `apps come first, then their shortcuts, and the web last`() {
        search("mess", until = "New message in Messages")

        val shortcut = top(hasText("New message in Messages"))
        assertTrue(top(hasTextExactly("Messages")) < shortcut)
        assertTrue(shortcut < top(hasText(context.getString(R.string.search_google_for, "mess"))))
    }

    @Test fun `shortcuts of hidden, private and locked apps are not found`() {
        hidden.value = HiddenAppsSettings(hiddenPackages = setOf("mail"))
        security.value = SecuritySettings(appLockMethod = LockMethod.PIN, appLockPin = "x", lockedAppPackages = setOf("bank"))
        search("new message", until = "New message in Messages")

        assertNotFound("New message in Mail")
        assertNotFound("New message in Bank")
    }

    @Test fun `shortcuts are found once the apps are there, without typing again`() {
        state.value = LauncherViewModel.AppListState(isLoading = true)
        search("new message", until = context.getString(R.string.search_google_for, "new message"))
        assertNotFound("New message in Mail")

        state.value = LauncherViewModel.AppListState(isLoading = false, rankedApps = apps)
        waitFor("New message in Mail")
    }

    @Test fun `a quick action opens the system's page and closes search`() {
        installSettings()
        val bluetooth = context.getString(R.string.search_action_bluetooth)
        search("headph", until = bluetooth)
        composeRule.onNodeWithText(bluetooth).performClick()
        composeRule.waitForIdle()

        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, opened())
        assertTrue(dismissed)
    }

    // By fingerprint: Robolectric never goes idle while a code's text field has focus in a dialog.
    @Test fun `a quick action into a locked app opens only once its lock was opened`() {
        installSettings()
        coEvery { locks.isAppLocked("settings") } returns true
        coEvery { locks.methodOf(LockScope.APPS) } returns LockMethod.FINGERPRINT
        coEvery { locks.forgetAttempts(any()) } returns Unit
        every { locks.grantAppUnlock("settings") } returns Unit
        every { biometrics.hasPhoneLock() } returns true
        every { biometrics.canUseBiometrics() } returns true
        val recognised = slot<() -> Unit>()
        every { biometrics.authenticate(any(), any(), any(), any(), capture(recognised), any()) } returns Unit
        val bluetooth = context.getString(R.string.search_action_bluetooth)
        search("headph", until = bluetooth)
        composeRule.onNodeWithText(bluetooth).performClick()

        composeRule.waitForIdle()
        assertNull(opened())
        recognised.captured()
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, opened())
    }

    @Test fun `an action this phone has no way to do is not offered`() {
        assertEquals(emptyList<QuickAction>(), QuickAction.entries.filter { it.isAvailable(context) })

        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FLASH, true)
        shadowOf(context.packageManager).addResolveInfoForIntent(Intent(AlarmClock.ACTION_SET_TIMER), activityInfo("clock"))
        assertEquals(listOf(QuickAction.FLASHLIGHT, QuickAction.TIMER), QuickAction.entries.filter { it.isAvailable(context) })
    }

    private val dentist = CalendarEvent(eventId = 7, title = "Dentist", begin = NOON, end = NOON + 1, location = "Main street")

    private fun installCalendar() {
        val month = Uri.parse("content://com.android.calendar/time/0")
        val event = Uri.parse("content://com.android.calendar/events/7")
        listOf(month, event).forEach {
            shadowOf(context.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_VIEW, it), activityInfo("calendar"))
        }
        coEvery { calendar.upcoming("dent", any()) } returns listOf(dentist, dentist.copy(begin = NOON + 86_400_000))
    }

    private fun allowCalendar() = shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CALENDAR)

    private val offer get() = context.getString(R.string.search_events_offer)
    private val webRow get() = context.getString(R.string.search_google_for, "dent")

    @Test fun `an event is found once, before the web, and a tap opens it`() {
        installCalendar()
        allowCalendar()
        search("dent", until = "Dentist")
        // The web row can come a moment after the event.
        waitFor(webRow)

        assertTrue(top(hasText("Dentist")) < top(hasText(webRow)))
        assertNotFound(context.getString(R.string.search_no_local_matches))
        composeRule.onNodeWithText("Dentist").performClick()
        composeRule.waitForIdle()
        assertEquals("content://com.android.calendar/events/7", openedPage.captured.dataString)
        assertEquals(NOON, openedPage.captured.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertTrue(dismissed)
    }

    @Test fun `the calendar is asked for only by a tap on the row that offers it`() {
        installCalendar()
        search("dent", until = offer)
        assertNull(shadowOf(composeRule.activity).lastRequestedPermission)
        coVerify(exactly = 0) { calendar.upcoming(any(), any()) }

        // The rows under the finger can still be moving while results arrive.
        waitFor(webRow)
        composeRule.onNodeWithText(offer).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            composeRule.mainClock.advanceTimeBy(200)
            shadowOf(composeRule.activity).lastRequestedPermission != null
        }
        val asked = shadowOf(composeRule.activity).lastRequestedPermission
        assertEquals(Manifest.permission.READ_CALENDAR, asked.requestedPermissions.single())
        assertFalse(dismissed)
    }

    @Test fun `the calendar is not offered again once Android no longer asks`() {
        installCalendar()
        context
            .getSharedPreferences("calendar_permission", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("asked", true)
            .commit()
        search("dent", until = webRow)
        assertNotFound(offer)
    }

    private fun assertNoEvents() {
        installCalendar()
        allowCalendar()
        search("dent", until = webRow)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertNotFound("Dentist")
        assertNotFound(offer)
        coVerify(exactly = 0) { calendar.upcoming(any(), any()) }
    }

    @Test fun `events of a locked calendar app are not read`() {
        security.value = SecuritySettings(appLockMethod = LockMethod.PIN, appLockPin = "x", lockedAppPackages = setOf("calendar"))
        assertNoEvents()
    }

    @Test fun `events of a calendar app in the Personal Zone are not read`() {
        hidden.value = HiddenAppsSettings(privateFolderPackages = setOf("calendar"))
        assertNoEvents()
    }

    @Test fun `events of a hidden calendar app are not read`() {
        hidden.value = HiddenAppsSettings(hiddenPackages = setOf("calendar"))
        assertNoEvents()
    }

    @Test fun `an event says its day, its time and its place`() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.of(2026, 12, 26)

        fun at(
            day: LocalDate,
            hour: Int,
        ) = day
            .atTime(hour, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        fun text(event: CalendarEvent) = event.whenAndWhere(context.resources, Locale.ENGLISH, use24Hour = true, today, zone)
        val now = context.getString(R.string.agenda_today)
        val next = context.getString(R.string.agenda_tomorrow)
        val event = CalendarEvent(1, "x", at(today, 9), at(today, 10))
        assertEquals("$now, 09:00", text(event))
        assertEquals(
            "$next, 09:00 · Dana",
            text(event.copy(begin = at(today.plusDays(1), 9), end = at(today.plusDays(1), 10), location = "Dana")),
        )
        assertEquals("$now, " + context.getString(R.string.agenda_until, "10:00"), text(event.copy(begin = at(today.minusDays(2), 9))))

        // All-day events are midnights in UTC, whatever the phone's zone is.
        val day =
            LocalDate
                .of(2026, 12, 30)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        val allDay = text(event.copy(begin = day, end = day + 86_400_000, allDay = true))
        assertTrue(allDay, "30" in allDay && allDay.endsWith(context.getString(R.string.agenda_all_day)))
    }

    @Test fun `on a phone held sideways the results are beside the navigation buttons, not under them`() {
        search("m", until = "New message in Messages")
        val results = { composeRule.onNodeWithTag("search_results", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        val before = results()
        composeRule.cover(Insets.of(0, 0, 48, 0))
        assertEquals(before.right - 48, results().right)
        assertEquals(before.left, results().left)
    }

    @Test fun `the last result scrolls clear of the keyboard`() {
        search("m", until = "New message in Messages")
        composeRule.coverBottom(300, WindowInsetsCompat.Type.ime())
        val web = context.getString(R.string.search_google_for, "m")
        val results = composeRule.onNodeWithTag("search_results", useUnmergedTree = true)
        results.performScrollToNode(hasText(web))
        repeat(3) { results.performTouchInput { swipeUp() } }
        composeRule.waitForIdle()

        val bottom = composeRule.onNodeWithText(web).getBoundsInRoot().bottom
        assertTrue((composeRule.onRoot().getBoundsInRoot().bottom - bottom).value >= 316f)
    }

    private fun activityInfo(packageName: String) =
        android.content.pm.ResolveInfo().apply {
            activityInfo =
                android.content.pm.ActivityInfo().apply {
                    this.packageName = packageName
                    name = "$packageName.Page"
                    applicationInfo =
                        android.content.pm
                            .ApplicationInfo()
                            .also { it.packageName = packageName }
                }
        }

    private companion object {
        const val NOON = 1_900_000_000_000L
    }
}
