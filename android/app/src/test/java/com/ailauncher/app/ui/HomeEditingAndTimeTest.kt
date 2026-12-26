package com.ailauncher.app.ui

import android.app.Application
import android.os.SystemClock
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.InstalledAppsRepository
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.setAutoChange
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.OnboardingState
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicInteger

/** A Home press that ends the edit mode left open brings the home screen up to the time, over a real store. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeEditingAndTimeTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repo: SettingsRepository
    private lateinit var editor: HomeEditor
    private lateinit var byTime: HomeByTime
    private var clock = "08:50"

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
        editor = HomeEditor(repo, mockk<LauncherWidgetHost>(relaxed = true), mockk(relaxed = true))
        byTime = HomeByTime(repo, mockk(relaxed = true), editor).also { it.now = { LocalDateTime.parse("2026-12-21T$clock") } }
        runBlocking {
            repo.saveHomeLayout(HomeLayout())
            editor.editAll { it.saveCopy("office", "Office") }
            repo.editMoments {
                MomentSettings(enabled = true, moments = listOf(HomeMoment("work", start = 9 * 60, end = 17 * 60, layoutId = "office")))
            }
        }
    }

    @After fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel(repo: SettingsRepository = this.repo): LauncherViewModel {
        val apps =
            mockk<InstalledAppsRepository>(relaxed = true) {
                every { changes } returns MutableSharedFlow()
                every { removed } returns MutableSharedFlow()
            }
        return LauncherViewModel(
            getRankedApps = mockk(relaxed = true),
            settingsRepo = repo,
            appLockManager = mockk(relaxed = true),
            backupManager = mockk(relaxed = true),
            notificationDao = mockk(relaxed = true),
            predictionEngine = mockk(relaxed = true),
            weatherService = mockk(relaxed = true),
            iconCache = mockk(relaxed = true),
            installedApps = apps,
            home = editor,
            homeByTime = byTime,
            feedback = mockk(relaxed = true),
            jewishCalendar = mockk(relaxed = true),
            updateChecker = mockk(relaxed = true),
        )
    }

    private suspend fun open() = repo.homeLayoutsFlow.first()!!.activeId

    @Test fun `the end of edit mode is stored before the home screen follows the time`() =
        runBlocking {
            val viewModel = viewModel()
            viewModel.followTime(busy = false)
            assertEquals(HomeLayouts.MAIN, open())
            viewModel.setHomeEditing(true)
            withTimeout(5_000) { while (editor.follow(null)) kotlinx.coroutines.delay(10) }

            // Back after nine: the return alone changes nothing, since the edit mode is still on.
            clock = "09:10"
            viewModel.followTime(busy = false)
            assertEquals(HomeLayouts.MAIN, open())

            viewModel.setHomeEditing(false) { viewModel.followTime(busy = false) }
            withTimeout(5_000) { repo.homeLayoutsFlow.first { it?.activeId == "office" } }

            // Not in edit mode: nothing runs, so a Home press on the home screen leaves it as it is.
            clock = "18:00"
            viewModel.setHomeEditing(false) { viewModel.followTime(busy = false) }
            kotlinx.coroutines.delay(200)
            assertEquals("office", open())
        }

    @Test fun `an edit mode that ended with its screen doesn't stop the next one from following the time`() =
        runBlocking {
            // The screen was destroyed while it was being arranged; the editor lives on with the process.
            editor.recordUndo(true)
            editor.edit { it.add("home", HomeContent.App(AppRef("a"))) }
            clock = "09:10"
            val next = viewModel()
            next.followTime(busy = false)
            assertEquals("office", open())
            assertFalse(next.homeEditing.value || editor.canUndo.value)
        }

    @Test fun `coming back follows the time first, and then only the stacks of that layout change`() =
        runBlocking {
            val battery = HomeContent.Block(HomeBlock.BATTERY)
            val music = HomeContent.Block(HomeBlock.MUSIC)
            // Items 1 and 2: the first stack is on the main layout, the second one in the office.
            val both = HomeLayout().add("home", battery, 2, 2)!!.add("home", battery, 2, 2)!!

            fun HomeLayout.withStack(id: Long) = addToStack(id, music)!!.setAutoChange(id, true)!!
            editor.editAll { all ->
                val office = all.saved.single()
                all.copy(main = both.withStack(1), saved = listOf(office.copy(layout = both.withStack(2))))
            }
            val viewModel = viewModel()

            suspend fun back() = viewModel.onReturn(busy = false) { null }

            fun front(id: Long) =
                viewModel.stackFronts.front(HomeItem(id, 0, 0, content = battery, stacked = listOf(music)), listOf(battery, music))
            back()
            clock = "09:10"
            SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 61_000)
            back()
            assertEquals("office", open())
            assertEquals("not the one of the layout that closed", battery, front(1))
            SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 61_000)
            back()
            assertEquals(music, front(2))
        }

    @Test fun `the first screen waits for the time of day only when that is on`() =
        runBlocking<Unit> {
            val waiting = viewModel()
            kotlinx.coroutines.delay(300)
            assertFalse(waiting.settingsReady.value)
            waiting.followTime(busy = false)
            withTimeout(5_000) { waiting.settingsReady.first { it } }

            repo.editMoments { it.copy(enabled = false) }
            val ready = viewModel()
            withTimeout(5_000) { ready.settingsReady.first { it } }
        }

    /** Settings are decoded in the background; here the first to ask for each group gets it last. */
    private fun <T> Flow<T>.slowForTheFirst(): Flow<T> {
        val asked = AtomicInteger()
        return flow {
            if (asked.getAndIncrement() == 0) kotlinx.coroutines.delay(300)
            emitAll(this@slowForTheFirst)
        }.flowOn(Dispatchers.IO)
    }

    @Test fun `the first screen never shows the defaults, whatever arrives last`() =
        runBlocking<Unit> {
            repo.editMoments { it.copy(enabled = false) }
            val pages = PagesSettings(defaultPageId = "apps")
            val hidden = HiddenAppsSettings(privateFolderPackages = setOf("diary"))
            repo.savePages(pages)
            repo.saveHiddenApps(hidden)
            repo.saveAppearance(AppearanceSettings(gridColumns = 6))
            repo.saveOnboarding(OnboardingState(completed = true))
            repo.saveSecurity(SecuritySettings(lockedAppPackages = setOf("bank")))
            val slow =
                spyk(repo) {
                    every { appearanceFlow } returns repo.appearanceFlow.slowForTheFirst()
                    every { onboardingFlow } returns repo.onboardingFlow.slowForTheFirst()
                    every { pagesFlow } returns repo.pagesFlow.slowForTheFirst()
                    every { homeLayoutFlow } returns repo.homeLayoutFlow.slowForTheFirst()
                    every { securityFlow } returns repo.securityFlow.slowForTheFirst()
                    every { hiddenAppsFlow } returns repo.hiddenAppsFlow.slowForTheFirst()
                }
            val viewModel = viewModel(slow)
            withTimeout(5_000) { viewModel.settingsReady.first { it } }
            assertEquals(6, viewModel.appearance.value.gridColumns)
            assertTrue(viewModel.onboarding.value.completed)
            assertEquals("apps", viewModel.pagesSettings.value.defaultPageId)
            assertNotNull(viewModel.homeLayout.value)
            assertEquals(setOf("bank"), viewModel.security.value.lockedAppPackages)
            assertEquals(hidden, viewModel.hiddenApps.value)
        }
}
