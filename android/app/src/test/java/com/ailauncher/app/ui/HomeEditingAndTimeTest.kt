package com.ailauncher.app.ui

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.InstalledAppsRepository
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime

/** A Home press that ends the edit mode left open brings the home screen up to the time, over a real store. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeEditingAndTimeTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    @After fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    @Test fun `the end of edit mode is stored before the home screen follows the time`() =
        runBlocking {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
            val repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
            val editor = HomeEditor(repo, mockk<LauncherWidgetHost>(relaxed = true), mockk(relaxed = true))
            var clock = "08:50"
            val byTime = HomeByTime(repo, mockk(relaxed = true), editor).also { it.now = { LocalDateTime.parse("2026-12-21T$clock") } }
            repo.saveHomeLayout(HomeLayout())
            editor.editAll { it.saveCopy("office", "Office") }
            repo.editMoments {
                MomentSettings(enabled = true, moments = listOf(HomeMoment("work", start = 9 * 60, end = 17 * 60, layoutId = "office")))
            }
            val apps =
                mockk<InstalledAppsRepository>(relaxed = true) {
                    every { changes } returns MutableSharedFlow()
                    every { removed } returns MutableSharedFlow()
                }
            val viewModel =
                LauncherViewModel(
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

            suspend fun open() = repo.homeLayoutsFlow.first()!!.activeId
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
}
