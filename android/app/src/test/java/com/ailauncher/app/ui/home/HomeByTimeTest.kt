package com.ailauncher.app.ui.home

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.JewishCalendarService
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentKind
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeByTimeTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repo: SettingsRepository
    private lateinit var editor: HomeEditor
    private lateinit var byTime: HomeByTime

    private val calendar = mockk<JewishCalendarService>()
    private var shabbat = false
    private var clock = "10:00"

    private val moments =
        MomentSettings(
            enabled = true,
            moments =
                listOf(
                    HomeMoment("work", MomentKind.WORK, start = 9 * 60, end = 17 * 60, layoutId = "office"),
                    HomeMoment("evening", MomentKind.EVENING, start = 17 * 60, end = 23 * 60),
                    HomeMoment("shabbat", MomentKind.SHABBAT, layoutId = "calm"),
                ),
        )

    @Before fun setUp() =
        runBlocking {
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
            repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
            editor = HomeEditor(repo, mockk<LauncherWidgetHost>(relaxed = true), mockk(relaxed = true))
            every { calendar.isShabbatModeActive(any(), any()) } answers { shabbat }
            byTime = HomeByTime(repo, calendar, editor).also { it.now = { LocalDateTime.parse("2026-12-21T$clock") } }
            repo.saveHomeLayout(HomeLayout())
            editor.editAll { it.saveCopy("office", "Office")!!.saveCopy("calm", "Calm") }
            repo.editMoments { moments }
        }

    @After fun tearDown() = scope.cancel()

    private suspend fun open() = repo.homeLayoutsFlow.first()!!.activeId

    private suspend fun comeBackAt(time: String): String {
        clock = time
        byTime.update()
        return open()
    }

    @Test fun `the home screen follows the day, each time the user comes back`() =
        runBlocking {
            assertEquals("office", comeBackAt("10:00"))
            assertEquals("work", byTime.moment.value?.id)
            assertEquals(HomeLayouts.MAIN, comeBackAt("18:00"))
            assertEquals("evening", byTime.moment.value?.id)
            assertEquals(HomeLayouts.MAIN, comeBackAt("23:30"))
            assertNull(byTime.moment.value)

            shabbat = true
            assertEquals("calm", comeBackAt("10:00"))
            shabbat = false
            assertEquals("office", comeBackAt("10:01"))
        }

    @Test fun `it never changes under an edit, and catches up afterwards`() =
        runBlocking {
            comeBackAt("10:00")
            editor.recordUndo(true)
            assertEquals("office", comeBackAt("18:00"))
            assertEquals("the suggestions stay too", "work", byTime.moment.value?.id)

            editor.recordUndo(false)
            assertEquals(HomeLayouts.MAIN, comeBackAt("18:05"))
        }

    @Test fun `a moment chosen by hand stays until automatic is back`() =
        runBlocking {
            clock = "18:00"
            byTime.pin("shabbat")
            assertEquals("calm", open())
            assertEquals("calm", comeBackAt("10:00"))

            byTime.pin(null)
            assertEquals("office", open())
        }

    @Test fun `switching it off brings the usual home screen back`() =
        runBlocking {
            comeBackAt("10:00")
            repo.editMoments { it.copy(enabled = false) }
            assertEquals(HomeLayouts.MAIN, comeBackAt("10:05"))
            assertNull(byTime.moment.value)
        }

    @Test fun `a phone that never used it has nothing written`() =
        runBlocking {
            repo.editMoments { MomentSettings() }
            val before = repo.homeLayoutsFlow.first()
            comeBackAt("10:00")
            assertEquals(before, repo.homeLayoutsFlow.first())
        }
}
