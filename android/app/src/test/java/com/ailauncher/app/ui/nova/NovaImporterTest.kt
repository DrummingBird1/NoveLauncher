package com.ailauncher.app.ui.nova

import android.app.Application
import android.content.pm.ShortcutInfo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.IconSwipe
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.HomeTemplate
import com.ailauncher.app.domain.home.TemplateApps
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.editKeepingCopy
import com.ailauncher.app.domain.home.nova.NovaPlan
import com.ailauncher.app.domain.home.nova.NovaReport
import com.ailauncher.app.domain.home.rename
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.shortcuts
import com.ailauncher.app.domain.home.stackOnto
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.home.withTemplate
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.repository.InstalledAppsRepository
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.home.ShownHome
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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

/** Getting an imported layout onto the home screen and back off it, against a real settings store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NovaImporterTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repo: SettingsRepository
    private lateinit var importer: NovaImporter
    private lateinit var byTime: HomeByTime
    private var clock = "10:00"
    private val host = mockk<LauncherWidgetHost>(relaxed = true)
    private val launcher = mockk<AppLauncher>(relaxed = true)
    private val installed = mockk<InstalledAppsRepository>(relaxed = true)

    private val present = HomeLayout().add("home", HomeContent.Shortcut("chat", "old", "Old"))!!
    private val made =
        HomeLayout(columns = 4)
            .add("home", HomeContent.App(AppRef("a")))!!
            .add("home", HomeContent.Shortcut("chat", "mom", "Mom"))!!
            .add("home-2", HomeContent.Shortcut("chat", "gone", "Gone"))!!
            .add("home-2", HomeContent.App(AppRef("b")))!!
    private val plan = NovaPlan(made, NovaReport(2, 0, 0, 2, 0, emptyMap(), emptyList()), listOf("home-2"))

    @Before fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val context = ApplicationProvider.getApplicationContext<Application>()
        repo = SettingsRepository(context, PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
        every { host.appWidgetIds } returns intArrayOf()
        val editor = HomeEditor(repo, host, launcher, ShownHome(repo))
        byTime = HomeByTime(repo, mockk(relaxed = true), editor).also { it.now = { LocalDateTime.parse("2026-12-21T$clock") } }
        importer = NovaImporter(context, repo, installed, launcher, editor, byTime)
        // The system pins "mom" when asked and no longer knows "gone".
        every { launcher.homeShortcut("chat", "mom", 0, pinnedOnly = true) } returns mockk<ShortcutInfo>()
        every { launcher.homeShortcut("chat", "gone", 0, pinnedOnly = true) } returns null
    }

    @After fun tearDown() = scope.cancel()

    private suspend fun layouts(): HomeLayouts = repo.homeLayoutsFlow.first()!!

    private suspend fun pageIds() =
        repo.pagesFlow
            .first()
            .enabledPages
            .map { it.id }

    @Test fun `the new layout opens beside the present one, which stays`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val added = importer.add(plan)!!
            val layouts = layouts()
            assertEquals(present, layouts.main)
            assertEquals(added.id, layouts.activeId)
            assertEquals("Nova", layouts.saved.single().name)
            assertEquals(4, layouts.active.columns)
            assertEquals(listOf("home", "home-2", "apps", "news"), pageIds())
            // All the ids in all the layouts, since the list replaces the one before it.
            verify(exactly = 1) { launcher.keepPinned("chat", 0, listOf("old", "mom", "gone")) }
            assertEquals(listOf("mom"), layouts.active.shortcuts().map { it.shortcutId })
            assertEquals(1, added.lostShortcuts)
            assertEquals("Nova 2", importer.add(plan)!!.name)
        }

    @Test fun `undo brings back the layout that was open and takes the new pages away`() =
        runBlocking {
            repo.saveHomeLayout(present)
            repo.editHomeLayouts { it.saveCopy("w", "Work")!!.switchTo("w") }
            repo.savePages(repo.pagesFlow.first())
            val before = layouts()
            val pagesBefore = pageIds()
            val added = importer.add(plan)!!
            importer.undo(added)
            assertEquals(before, layouts())
            assertEquals(pagesBefore, pageIds())
            verify { launcher.keepPinned("chat", 0, listOf("old")) }
        }

    @Test fun `a shortcut that a gesture opens stays pinned through an import and its undo`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val swipe = IconSwipe(AppRef("a"), GestureAction.OpenShortcut(HomeContent.Shortcut("chat", "swipe", "Swipe")))
            repo.editSmartControl { it.copy(iconSwipes = listOf(swipe)) }
            val added = importer.add(plan)!!
            verify(exactly = 1) { launcher.keepPinned("chat", 0, listOf("old", "mom", "gone", "swipe")) }
            importer.undo(added)
            verify(exactly = 1) { launcher.keepPinned("chat", 0, listOf("old", "swipe")) }
        }

    @Test fun `the names come and go with the layout, and the ones given here stay`() =
        runBlocking {
            val apps = listOf("a", "b").map { AppInfo(it, "App $it", null, AppCategory.UNCATEGORIZED, false, 0, "$it.Main") }
            coEvery { installed.getInstalledApps(any()) } returns apps
            repo.saveHomeLayout(present)
            val mine = AppLook(AppRef("b", "b.Main"), name = "Mine")
            repo.editAppLooks { AppLooks(listOf(mine)) }
            // "b" got its name after the preview was made.
            val names = mapOf(AppRef("a", "a.Main") to "From Nova", AppRef("b", "b.Main") to "Theirs")
            val added = importer.add(plan.copy(names = names))!!
            assertEquals(listOf(mine, AppLook(AppRef("a", "a.Main"), name = "From Nova")), repo.appLooksFlow.first().looks)
            assertEquals(true, importer.undo(added))
            assertEquals(listOf(mine), repo.appLooksFlow.first().looks)
        }

    @Test fun `the folders of the Apps page stay through an import and its undo`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val mine = DrawerSettings().createFolder("Mine", listOf(AppRef("a")))
            repo.editDrawer { mine }
            val added = importer.add(plan)!!
            assertEquals(mine, repo.drawerFlow.first())
            importer.undo(added)
            assertEquals(mine, repo.drawerFlow.first())
        }

    /** Undo has to refuse and leave everything, also the pages and the names. */
    private fun undoAfter(work: (HomeLayouts) -> HomeLayouts?) =
        runBlocking {
            repo.saveHomeLayout(present)
            val added = importer.add(plan)!!
            assertEquals(false, importer.isChanged(added))
            repo.editHomeLayouts(work)
            val before = layouts()
            assertEquals(true, importer.isChanged(added))
            assertEquals(false, importer.undo(added))
            assertEquals(before, layouts())
            assertEquals(listOf("home", "home-2", "apps", "news"), pageIds())
        }

    @Test fun `undo leaves an imported layout that was edited since`() =
        undoAfter { all -> all.editActive { it.add("home", HomeContent.App(AppRef("mine"))) } }

    @Test fun `undo leaves a ready-made home that was put on the imported layout`() =
        undoAfter { all ->
            all.editKeepingCopy(all.activeId, "before", "Before Calm") {
                it.withTemplate(HomeTemplate.CALM, TemplateApps(emptyList(), emptyMap())) { "" }
            }
        }

    @Test fun `undo leaves an imported layout that has another name now, also when it isn't open`() =
        undoAfter { all -> all.rename(all.activeId, "Mine")!!.switchTo(HomeLayouts.MAIN) }

    @Test fun `undo still takes the pages away when the layout was deleted by hand`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val added = importer.add(plan)!!
            repo.editHomeLayouts { it.delete(added.id) }
            assertEquals(true, importer.undo(added))
            assertEquals(HomeLayouts(present), layouts())
            assertEquals(listOf("home", "apps", "news"), pageIds())
        }

    /** "office" is for work, from 9 to 17, and "calm" for the evening. The user's usual layout is "mine". */
    private suspend fun useMoments() {
        repo.saveHomeLayout(present)
        repo.editHomeLayouts {
            it
                .saveCopy("office", "Office")!!
                .saveCopy("calm", "Calm")!!
                .saveCopy("mine", "Mine")!!
                .switchTo("mine")
        }
        repo.editMoments {
            MomentSettings(
                enabled = true,
                moments =
                    listOf(
                        HomeMoment("work", start = 9 * 60, end = 17 * 60, layoutId = "office"),
                        HomeMoment("evening", start = 17 * 60, end = 23 * 60, layoutId = "calm"),
                    ),
            )
        }
    }

    private suspend fun comeBackAt(time: String): String {
        clock = time
        byTime.update()
        return layouts().activeId
    }

    @Test fun `an import opened during a moment stays open until the next one, and comes back after it`() =
        runBlocking {
            useMoments()
            assertEquals("office", comeBackAt("16:50"))
            // The evening began while the user was in the settings: it must not cover the import on the way back.
            clock = "17:05"
            val added = importer.add(plan)!!
            assertEquals(added.id, comeBackAt("17:06"))
            assertEquals("office", comeBackAt("10:00"))
            assertEquals(added.id, comeBackAt("23:30"))
            assertEquals(present, layouts().layout("mine"))
        }

    @Test fun `a change of moment doesn't end the undo, which brings the usual layout back`() =
        runBlocking {
            useMoments()
            comeBackAt("10:00")
            val before = layouts()
            val added = importer.add(plan)!!
            // At once, while the same moment is on.
            assertEquals(true, importer.undo(added))
            assertEquals(before, layouts())

            val again = importer.add(plan)!!
            comeBackAt("18:00")
            comeBackAt("23:30")
            assertEquals(false, importer.isChanged(again))
            assertEquals(true, importer.undo(again))
            assertEquals("mine", layouts().activeId)

            // Undone behind the layout of another moment: that one stays, and the usual one comes after it.
            val third = importer.add(plan)!!
            comeBackAt("10:00")
            assertEquals(true, importer.undo(third))
            assertEquals("office", layouts().activeId)
            assertEquals("mine", comeBackAt("23:40"))
        }

    @Test fun `undo leaves the stacks of the other layouts whole, and is over once the import has one`() =
        runBlocking {
            every { host.appWidgetIds } returns intArrayOf(5, 6)
            val stacked = present.add("home", HomeContent.Widget(5, "p/a"), 2, 2)!!.addToStack(2, HomeContent.Widget(6, "p/b"))!!
            repo.saveHomeLayout(stacked)
            val added = importer.add(plan)!!
            assertEquals(true, importer.undo(added))
            assertEquals(stacked, layouts().active)
            verify(exactly = 0) { host.deleteAppWidgetId(any()) }

            val waiting = made.add("home", HomeContent.Widget(0, "p/a"), 2, 2)!!.add("home", HomeContent.Widget(0, "p/b"), 2, 2)!!
            val second = importer.add(plan.copy(layout = waiting))!!
            val (a, b) = second.layout.items("home").filter { it.content is HomeContent.Widget }
            repo.editHomeLayouts { all -> all.editActive { it.stackOnto(b.id, a.id) } }
            assertEquals(false, importer.undo(second))
            assertEquals(second.id, layouts().activeId)
        }

    @Test fun `a moment whose layout was taken back by undo shows the usual one`() =
        runBlocking {
            useMoments()
            clock = "23:30"
            val added = importer.add(plan)!!
            repo.editHomeLayouts { it.switchTo("mine") }
            repo.editMoments { all -> all.copy(moments = all.moments.map { it.copy(layoutId = added.id) }) }
            assertEquals(added.id, comeBackAt("10:00"))
            assertEquals(true, importer.undo(added))
            assertEquals("mine", layouts().activeId)
            assertEquals("mine", comeBackAt("10:05"))
            assertEquals("mine", comeBackAt("18:00"))
            assertNull(layouts().byMoment)
        }

    @Test fun `undo keeps a new page that is in use by now`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val added = importer.add(plan)!!
            repo.editHomeLayouts { all -> all.copy(main = all.main.add("home-2", HomeContent.App(AppRef("c")))!!) }
            importer.undo(added)
            assertEquals(listOf("home", "home-2", "apps", "news"), pageIds())
        }

    @Test fun `with no home screen yet, or a locked one, nothing changes`() =
        runBlocking {
            assertNull(importer.add(plan))
            assertNull(repo.homeLayoutsFlow.first())
            repo.saveHomeLayout(present)
            repo.saveSecurity(SecuritySettings(isLayoutLocked = true))
            assertNull(importer.add(plan))
            assertEquals(HomeLayouts(present), layouts())
            verify(exactly = 0) { launcher.keepPinned(any(), any(), any()) }
        }

    @Test fun `a locked home screen keeps the imported layout too`() =
        runBlocking {
            repo.saveHomeLayout(present)
            val added = importer.add(plan)!!
            val before = layouts()
            repo.saveSecurity(SecuritySettings(isLayoutLocked = true))
            assertEquals(false, importer.undo(added))
            assertEquals(before, layouts())
            repo.saveSecurity(SecuritySettings())
            assertEquals(true, importer.undo(added))
            assertEquals(HomeLayouts(present), layouts())
        }

    @Test fun `hidden apps, the pages after Home and the taken page ids are passed on`() =
        runBlocking {
            repo.saveHomeLayout(HomeLayout().add("away", HomeContent.App(AppRef("a")))!!)
            repo.saveHiddenApps(HiddenAppsSettings(hiddenPackages = setOf("h"), privateFolderPackages = setOf("p")))

            fun own(id: String) = LauncherPage(id, id, "home", isBuiltIn = false)
            repo.savePages(PagesSettings(enabledPages = listOf(own("before"), LauncherPage.HOME, LauncherPage.APPS, own("after"))))
            val phone = importer.phone()
            assertEquals(setOf("h", "p"), phone.hidden)
            assertEquals(ApplicationProvider.getApplicationContext<Application>().packageName, phone.ownPackage)
            assertEquals(listOf("home", "after"), phone.pages)
            assertEquals(true, phone.takenPages.containsAll(listOf("before", "away", "after")))
        }
}
