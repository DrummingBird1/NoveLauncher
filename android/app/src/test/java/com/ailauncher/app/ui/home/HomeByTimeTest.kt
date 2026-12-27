package com.ailauncher.app.ui.home

import android.app.Application
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.data.JewishCalendarService
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.JewishCalendarSettings
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentKind
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.ui.home.templates.HomeTemplatesViewModel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.LocalDateTime

/** A store on a disk that can fill up. */
private class FullDisk(
    private val store: DataStore<Preferences>,
) : DataStore<Preferences> by store {
    var full = false

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        if (full) throw IOException("No space left on device") else store.updateData(transform)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeByTimeTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var disk: FullDisk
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
            disk = FullDisk(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
            repo = SettingsRepository(ApplicationProvider.getApplicationContext(), disk)
            editor = HomeEditor(repo, mockk<LauncherWidgetHost>(relaxed = true), mockk(relaxed = true), ShownHome(repo))
            every { calendar.isShabbatModeActive(any(), any()) } answers { shabbat }
            byTime = HomeByTime(repo, calendar, editor).also { it.now = { LocalDateTime.parse("2026-12-21T$clock") } }
            repo.saveAppearance(AppearanceSettings(jewishCalendar = JewishCalendarSettings(shabbatMode = true)))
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

    @Test fun `another app's item goes to the layout of the time, also with edit mode left on behind it`() =
        runBlocking {
            comeBackAt("10:00")
            editor.recordUndo(true)
            editor.edit { it.add("home", HomeContent.App(AppRef("a"))) }
            clock = "18:00"

            byTime.inUse = true
            byTime.updateForPin()
            assertEquals("not under the user's hands", "office", open())

            byTime.inUse = false
            byTime.updateForPin()
            assertEquals(HomeLayouts.MAIN, open())
            assertEquals("evening", byTime.moment.value?.id)
            assertFalse(editor.canUndo.value)

            // The edit mode the user comes back to still works, in the layout that is open now.
            editor.edit { it.add("home", HomeContent.App(AppRef("b"))) }
            assertTrue(editor.canUndo.value)
            val all = repo.homeLayoutsFlow.first()!!
            assertEquals(1, all.main.items("home").size)
            assertEquals(1, all.layout("office")!!.items("home").size)
        }

    @Test fun `undo can't take back what a moment changed`() =
        runBlocking {
            editor.recordUndo(true)
            editor.edit { it.add("home", HomeContent.App(AppRef("a"))) }
            editor.recordUndo(false)
            assertEquals("office", comeBackAt("10:00"))
            assertFalse(editor.canUndo.value)

            editor.recordUndo(true)
            editor.edit { it.add("home", HomeContent.App(AppRef("b"))) }
            assertTrue(editor.canUndo.value)
            editor.undo()
            assertFalse(editor.canUndo.value)
            editor.undo()
            assertEquals("office", open())
            assertEquals(
                emptyList<Any>(),
                repo.homeLayoutsFlow
                    .first()!!
                    .active
                    .items("home"),
            )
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

    @Test fun `a full disk leaves the home screen as it is, and the next return tries again`() =
        runBlocking {
            disk.full = true
            assertEquals(HomeLayouts.MAIN, comeBackAt("10:00"))
            byTime.pin("shabbat")
            assertEquals(HomeLayouts.MAIN, open())

            disk.full = false
            assertEquals("office", comeBackAt("10:05"))
        }

    @Test fun `choosing the moment that is on brings its layout back, coming back does not`() =
        runBlocking {
            comeBackAt("10:00")
            editor.editAll { it.switchTo("calm") }
            assertEquals("calm", comeBackAt("10:05"))

            byTime.pin("work")
            assertEquals("office", open())
            editor.editAll { it.switchTo("calm") }
            assertEquals("the choice counts once", "calm", comeBackAt("10:10"))
        }

    @Test fun `a moment chosen while the home screen was left in edit mode shows afterwards`() =
        runBlocking {
            comeBackAt("10:00")
            editor.editAll { it.switchTo("calm") }
            editor.recordUndo(true)
            byTime.pin("work")
            assertEquals("calm", open())

            editor.recordUndo(false)
            assertEquals("office", comeBackAt("10:05"))
        }

    @Test fun `a pinned Shabbat lets go when nothing of the Jewish calendar is on any more`() =
        runBlocking {
            byTime.pin("shabbat")
            assertEquals("calm", comeBackAt("10:00"))

            repo.saveAppearance(AppearanceSettings())
            assertEquals("office", comeBackAt("10:05"))
        }

    @Test fun `switching it off brings the usual home screen back`() =
        runBlocking {
            comeBackAt("10:00")
            repo.editMoments { it.copy(enabled = false) }
            assertEquals(HomeLayouts.MAIN, comeBackAt("10:05"))
            assertNull(byTime.moment.value)
        }

    /** From the settings, as the user does it. */
    private fun applyReadyMadeHome() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val job =
            HomeTemplatesViewModel(context, repo, mockk(relaxed = true), editor, byTime, ShownHome(repo), IconCache(context))
                .replace("Before Calm") { it.copy(rows = 9) }
        // To its end, not only until it is saved: it holds the editor until it is back on the main thread, which this test blocks.
        var waits = 0
        while (!job.isCompleted) {
            check(waits++ < 1_000) { "The ready-made home was not applied" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test fun `a ready-made home put on a moment's layout stays until the next moment, and the usual one is untouched`() =
        runBlocking {
            val usual = repo.homeLayoutsFlow.first()!!.main
            comeBackAt("10:00")
            applyReadyMadeHome()
            assertEquals("office", comeBackAt("10:05"))
            val all = repo.homeLayoutsFlow.first()!!
            assertEquals(9, all.active.rows)
            assertEquals(usual, all.main)
            assertEquals(HomeLayouts.MAIN, comeBackAt("18:00"))
            assertEquals("office", comeBackAt("10:00"))
        }

    @Test fun `a ready-made home goes to the layout of the time, also if the moment changed behind the settings`() =
        runBlocking {
            comeBackAt("16:50")
            clock = "17:05"
            applyReadyMadeHome()
            assertEquals(HomeLayouts.MAIN, comeBackAt("17:06"))
            val all = repo.homeLayoutsFlow.first()!!
            assertEquals(9, all.active.rows)
            assertEquals(HomeLayout(), all.layout("office"))
        }

    @Test fun `a phone that never used it has nothing written`() =
        runBlocking {
            repo.editMoments { MomentSettings() }
            val before = repo.homeLayoutsFlow.first()
            comeBackAt("10:00")
            assertEquals(before, repo.homeLayoutsFlow.first())
        }
}
