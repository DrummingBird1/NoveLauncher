package com.ailauncher.app.ui.gestures

import android.app.Application
import android.content.res.Configuration
import android.widget.Toast
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.ui.LauncherActivity
import com.ailauncher.app.ui.LauncherViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * What a gesture runs, and that it says so instead when its app or page is gone.
 *
 * In Robolectric's sandbox because mocking an Activity rewrites the Android classes it extends:
 * in the shared JVM that makes Paparazzi's snapshot tests fail.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class GestureRunnerTest {
    private val chat = AppInfo("com.chat", "Chat", null, AppCategory.UNCATEGORIZED, false, 0L, 0L)
    private val friend = HomeContent.Shortcut("com.chat", "friend", "Friend", 0)
    private val apps = MutableStateFlow(state(chat))
    private val security = MutableStateFlow(SecuritySettings())
    private val activity = mockk<LauncherActivity>(relaxed = true)
    private val viewModel = mockk<LauncherViewModel>(relaxed = true)
    private val said = mutableListOf<Int>()
    private val went = mutableListOf<Int>()

    private fun state(vararg shown: AppInfo) =
        LauncherViewModel.AppListState(rankedApps = shown.map { RankedApp(it, 0f, 0, 0, 0, it.category) })

    @Before fun setUp() {
        mockkStatic(Toast::class)
        every { activity.getString(any()) } answers { firstArg<Int>().toString() }
        every { Toast.makeText(any(), any<CharSequence>(), any()) } answers {
            said += secondArg<CharSequence>().toString().toInt()
            mockk(relaxed = true)
        }
        every { viewModel.appState } returns apps
        every { viewModel.security } returns security
        every { viewModel.profileSerials() } returns setOf(0L)
    }

    @After fun tearDown() = unmockkStatic(Toast::class)

    private fun run(
        action: GestureAction,
        pages: List<LauncherPage> = listOf(LauncherPage.HOME, LauncherPage.APPS),
    ) = runGesture(action, activity, viewModel, pages, goToPage = { went += it }, openSearch = {}, askForLockHelper = {})

    @Test fun `the message about a locked layout fits in a toast in every language`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        listOf("he", "en", "ar", "fr", "ru", "es", "de").forEach { language ->
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val text = context.createConfigurationContext(config).getString(R.string.gesture_layout_locked)
            assertTrue("$language: $text", text.length <= TWO_TOAST_LINES)
        }
    }

    @Test fun `apps and shortcuts open through the app lock`() {
        assertTrue(run(GestureAction.OpenApp(AppRef("com.chat"))))
        assertTrue(run(GestureAction.OpenShortcut(friend)))
        verify(exactly = 1) { activity.launchAppWithLockCheck(chat) }
        verify(exactly = 1) { activity.launchPinnedShortcut(friend) }
        assertEquals(emptyList<Int>(), said)
    }

    @Test fun `a hidden or uninstalled app is only said to be unavailable`() {
        run(GestureAction.OpenApp(AppRef("com.gone")))
        run(GestureAction.OpenShortcut(friend.copy(packageName = "com.gone")))
        assertEquals(listOf(R.string.gesture_app_missing, R.string.shortcut_unavailable), said)
        verify(exactly = 0) { activity.launchAppWithLockCheck(any<AppInfo>()) }
        verify(exactly = 0) { activity.launchPinnedShortcut(any()) }
    }

    @Test fun `no app is called missing while the apps are loading`() {
        apps.value = state()
        assertFalse(run(GestureAction.OpenApp(AppRef("com.chat"))))
        assertFalse(run(GestureAction.OpenShortcut(friend)))
        assertEquals(emptyList<Int>(), said)
    }

    @Test fun `pages open by their place, and one that is off is said to be off`() {
        run(GestureAction.AppDrawer)
        run(GestureAction.OpenPage(LauncherPage.HOME.id))
        assertEquals(listOf(1, 0), went)
        assertFalse("as before 20", run(GestureAction.AppDrawer, pages = listOf(LauncherPage.HOME)))
        run(GestureAction.OpenPage("news"))
        assertEquals(listOf(R.string.gesture_page_missing), said)
    }

    @Test fun `a locked layout can't be edited by a gesture`() {
        run(GestureAction.EditHome)
        security.value = SecuritySettings(isLayoutLocked = true)
        run(GestureAction.EditHome)
        verify(exactly = 1) { viewModel.setHomeEditing(true, any()) }
        assertEquals(listOf(R.string.gesture_layout_locked), said)
    }

    @Test fun `nothing does nothing`() {
        assertFalse(run(GestureAction.None))
    }

    private companion object {
        /** Android cuts a toast off after two lines. */
        const val TWO_TOAST_LINES = 60
    }
}
