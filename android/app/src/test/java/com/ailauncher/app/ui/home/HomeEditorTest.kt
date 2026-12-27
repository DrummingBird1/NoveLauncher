package com.ailauncher.app.ui.home

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.HomeTemplate
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.TemplateApps
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addCopyFor
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.editKeepingCopy
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.removeFromStack
import com.ailauncher.app.domain.home.replaceContent
import com.ailauncher.app.domain.home.replaceEntry
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.stackOnto
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.home.takeFromStack
import com.ailauncher.app.domain.home.withTemplate
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.withoutPage
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** When a widget id or a shortcut's pin goes back to the system, against a real settings store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeEditorTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var repo: SettingsRepository
    private lateinit var editor: HomeEditor
    private lateinit var shownHome: ShownHome

    private val released = mutableListOf<Int>()
    private val host = mockk<LauncherWidgetHost>()
    private val launcher = mockk<AppLauncher>(relaxed = true)

    // Items 1 and 2: a widget and a shortcut. Item 3: an app on a page of its own.
    private val grid =
        HomeLayout()
            .add("home", HomeContent.Widget(5, "p/w"), 2, 2)!!
            .add("home", HomeContent.Shortcut("chrome", "s1", "Site"))!!
            .add("home", HomeContent.App(AppRef("a")))!!

    @Before fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
        shownHome = ShownHome(repo)
        editor = HomeEditor(repo, host, launcher, shownHome)
        every { host.deleteAppWidgetId(any()) } answers { released += firstArg<Int>() }
        every { host.beingAdded } returns emptySet()
        every { host.appWidgetIds } returns intArrayOf()
    }

    @After fun tearDown() = scope.cancel()

    /** The grid upright, and a copy of it as the layout of a phone on its side, which is what is in hand. */
    private suspend fun onItsSide() {
        repo.saveHomeLayout(grid)
        editor.editAll { it.addCopyFor(ScreenShape.LANDSCAPE, "wide", "Landscape", 4) }
        shownHome.measured(ScreenShape.LANDSCAPE)
    }

    private suspend fun stored() = repo.homeLayoutsFlow.first()!!

    @Test fun `an edit and its undo on its side leave the upright layout alone`() =
        runBlocking {
            onItsSide()
            val wide = stored().layout("wide")!!
            editor.recordUndo(true)
            assertTrue(editor.edit { it.remove(3) })
            assertEquals(grid, stored().main)
            editor.undo()
            assertEquals(wide.pages, stored().layout("wide")!!.pages)
            assertEquals(grid, stored().main)
        }

    @Test fun `a widget in both keeps its id until the last is gone`() =
        runBlocking {
            onItsSide()
            editor.edit { it.remove(1) }
            assertEquals(emptyList<Int>(), released)
            editor.edit(layoutId = HomeLayouts.MAIN) { it.remove(1) }
            assertEquals(listOf(5), released)
        }

    @Test fun `a deleted page leaves the screens' own layouts too`() =
        runBlocking {
            repo.saveHomeLayout(grid.add("gone", HomeContent.App(AppRef("b")))!!)
            editor.editAll { it.addCopyFor(ScreenShape.LANDSCAPE, "wide", "Landscape", 4) }
            // Deleted only now: a layout with things on it brings its page back.
            repo.savePages(PagesSettings())
            editor.forgetDeletedPages()
            assertTrue(stored().all.all { it.items("gone").isEmpty() })
        }

    @Test fun `turning changes the layout, and not while it is held`() =
        runBlocking {
            onItsSide()

            suspend fun shownId() = shownHome.shown.first()!!.id
            assertEquals("wide", shownId())
            shownHome.hold("a", true)
            shownHome.hold("b", true)
            shownHome.measured(ScreenShape.NORMAL)
            shownHome.hold("a", false)
            assertEquals("wide", shownId())
            shownHome.hold("b", false)
            assertEquals(HomeLayouts.MAIN, shownId())
        }

    @Test fun `removing a widget and a shortcut gives both back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            assertTrue(editor.edit { it.remove(1) })
            assertEquals(listOf(5), released)
            assertTrue(editor.edit { it.remove(2) })
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, emptyList()) }
        }

    @Test fun `what another layout uses is kept until the last one lets go`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.editAll { it.saveCopy("w", "Work") }
            editor.edit { it.remove(1)?.remove(2) }
            assertEquals(emptyList<Int>(), released)
            verify(exactly = 0) { launcher.keepPinned(any(), any(), any()) }

            editor.editAll { it.delete("w") }
            assertEquals(listOf(5), released)
            verify { launcher.keepPinned("chrome", 0, emptyList()) }
        }

    @Test fun `putting a new widget in an old one's place gives the old id back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.edit { it.replaceContent(1, HomeContent.Widget(6)) }
            assertEquals(listOf(5), released)
        }

    @Test fun `two items with one id after a restore give it back with the second`() =
        runBlocking {
            repo.saveHomeLayout(grid.add("home", HomeContent.Widget(5, "p/w"))!!)
            editor.edit { it.remove(1) }
            assertEquals(emptyList<Int>(), released)
            editor.edit { it.remove(4) }
            assertEquals(listOf(5), released)
        }

    @Test fun `a refused edit gives nothing back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            assertFalse(editor.edit { null })
            assertFalse(editor.edit { it.remove(99) })
            assertEquals(emptyList<Int>(), released)
        }

    @Test fun `a deleted page takes its things from the open layout only`() =
        runBlocking {
            val page = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME, page), customPages = listOf(page)))
            repo.saveHomeLayout(HomeLayout().add("custom_1", HomeContent.Widget(7))!!)
            editor.editAll { it.saveCopy("w", "Work") }

            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME)))
            editor.forgetDeletedPages()
            val layouts = repo.homeLayoutsFlow.first()!!
            assertEquals(emptyList<Any>(), layouts.main.items("custom_1"))
            assertEquals(1, layouts.layout("w")!!.items("custom_1").size)
            assertEquals(emptyList<Int>(), released)

            editor.editAll { it.switchTo("w") }
            editor.forgetDeletedPages()
            assertEquals(
                1,
                repo.homeLayoutFlow
                    .first()!!
                    .items("custom_1")
                    .size,
            )
        }

    @Test fun `what an undo step has is given back when the editing ends`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(1)?.remove(2) }
            assertEquals(emptyList<Int>(), released)
            verify(exactly = 0) { launcher.keepPinned(any(), any(), any()) }
            assertTrue(editor.canUndo.value)

            editor.recordUndo(false)
            assertEquals(listOf(5), released)
            verify { launcher.keepPinned("chrome", 0, emptyList()) }
            assertFalse(editor.canUndo.value)
        }

    @Test fun `undo brings a removed widget back with its id`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(1) }
            editor.undo()
            assertEquals(grid, repo.homeLayoutFlow.first())
            editor.recordUndo(false)
            assertEquals(emptyList<Int>(), released)
        }

    @Test fun `undoing an add gives the new widget's id back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.add("home", HomeContent.Widget(6)) }
            editor.undo()
            assertEquals(listOf(6), released)
            assertFalse(editor.canUndo.value)
        }

    @Test fun `making a stack releases no widget`() =
        runBlocking {
            val two = grid.add("home", HomeContent.Widget(6, "p/v"), 2, 2)!!
            repo.saveHomeLayout(two)
            assertTrue(editor.edit { it.stackOnto(1, 4) })
            assertEquals("outside edit mode", emptyList<Int>(), released)

            repo.saveHomeLayout(two)
            editor.recordUndo(true)
            editor.edit { it.stackOnto(1, 4) }
            // While arranging, the undo step would hide a mistake here.
            editor.recordUndo(false)
            assertEquals(emptyList<Int>(), released)
            every { host.appWidgetIds } returns intArrayOf(5, 6)
            editor.reclaimWidgets()
            assertEquals("at the next start", emptyList<Int>(), released)
        }

    @Test fun `removing a stack gives all of it back only after undo is gone`() =
        runBlocking {
            val stacked = grid.addToStack(1, HomeContent.Widget(6, "p/v"))!!
            repo.saveHomeLayout(stacked)
            editor.recordUndo(true)
            editor.edit { it.remove(1) }
            assertEquals(emptyList<Int>(), released)
            editor.undo()
            assertEquals(stacked, repo.homeLayoutFlow.first())
            editor.edit { it.remove(1) }
            editor.recordUndo(false)
            assertEquals(setOf(5, 6), released.toSet())
        }

    @Test fun `replacing or removing one of a stack gives back only that one`() =
        runBlocking {
            repo.saveHomeLayout(grid.addToStack(1, HomeContent.Widget(6, "p/v"))!!.addToStack(1, HomeContent.Widget(7))!!)
            editor.edit { it.replaceEntry(1, HomeContent.Widget(6, "p/v"), HomeContent.Widget(8)) }
            assertEquals(listOf(6), released)
            editor.edit { it.removeFromStack(1, HomeContent.Widget(5, "p/w")) }
            assertEquals(listOf(6, 5), released)
            editor.edit { it.takeFromStack(1, HomeContent.Widget(7)) }
            assertEquals(listOf(6, 5), released)
        }

    @Test fun `without an editing session there is nothing to undo`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.edit { it.remove(3) }
            assertFalse(editor.canUndo.value)
            editor.undo()
            assertEquals(
                2,
                repo.homeLayoutFlow
                    .first()!!
                    .items("home")
                    .size,
            )
        }

    @Test fun `undo doesn't cross into another layout`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(1) }
            editor.editAll { it.saveCopy("w", "Work") }
            assertTrue(editor.canUndo.value)
            editor.editAll { it.switchTo("w") }
            assertFalse(editor.canUndo.value)
            assertEquals(listOf(5), released)
        }

    @Test fun `undo leaves alone a layout that was restored meanwhile`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(1) }
            repo.saveHomeLayout(HomeLayout())
            editor.undo()
            assertEquals(HomeLayout(), repo.homeLayoutFlow.first())
            assertFalse(editor.canUndo.value)
            assertEquals(listOf(5), released)
        }

    @Test fun `undo doesn't bring back an app that was uninstalled`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(3) }
            editor.edit { it.remove(1) }
            editor.forgetApp("a", 0)
            editor.undo()
            assertEquals(
                listOf(1L, 2L),
                repo.homeLayoutFlow
                    .first()!!
                    .items("home")
                    .map { it.id },
            )
            assertFalse(editor.canUndo.value)
        }

    @Test fun `ids that nothing uses are reclaimed at start`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.editAll { it.saveCopy("w", "Work")!!.switchTo("w") }
            editor.edit { it.replaceContent(1, HomeContent.Widget(6)) }
            editor.editAll { it.switchTo(HomeLayouts.MAIN) }
            every { host.appWidgetIds } returns intArrayOf(5, 6, 8, 9)
            every { host.beingAdded } returns setOf(9)

            editor.reclaimWidgets()
            assertEquals(listOf(8), released)
        }

    @Test fun `a layout that can't be read keeps its widgets`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            store.edit {
                it[stringPreferencesKey("home_layouts_saved")] =
                    """{"layouts":[{"id":"x","name":"New","layout":{"columns":"?","pages":{"home":[{"content":{"type":"widget","widgetId":8}}]}}}]}"""
            }
            every { host.appWidgetIds } returns intArrayOf(5, 8)
            editor.reclaimWidgets()
            assertEquals(emptyList<Int>(), released)
        }

    @Test fun `ids of a layout that an import replaced are reclaimed`() =
        runBlocking {
            repo.saveHomeLayout(HomeLayout())
            val other = repo.exportAllSettings()
            repo.saveHomeLayout(grid)
            repo.importAllSettings(other)
            every { host.appWidgetIds } returns intArrayOf(5)
            editor.reclaimWidgets()
            assertEquals(listOf(5), released)
        }

    @Test fun `nothing is reclaimed before the first layout is built from the old widgets`() =
        runBlocking {
            every { host.appWidgetIds } returns intArrayOf(5, 8)
            val job = scope.launch { editor.reclaimWidgets() }
            delay(200)
            assertEquals(emptyList<Int>(), released)

            repo.saveHomeLayout(grid)
            job.join()
            assertEquals(listOf(8), released)
        }

    private suspend fun applyReadyMadeHome() =
        editor.addMade { all, _ ->
            all.editKeepingCopy(
                HomeLayouts.MAIN,
                "before",
                "Before Calm",
            ) { it.withTemplate(HomeTemplate.CALM, TemplateApps(emptyList(), emptyMap())) { "" } }
        }

    @Test fun `a ready-made home keeps what only the layout before it has`() =
        runBlocking {
            val other = HomeContent.Shortcut("chrome", "s2", "Other")
            repo.saveHomeLayout(grid.add("custom_1", other)!!.add("custom_1", HomeContent.Widget(7))!!)
            assertTrue(applyReadyMadeHome())

            // Taken off the other page, which the ready-made home left in place.
            editor.edit { layout -> layout.items("custom_1").fold(layout) { l, item -> l.remove(item.id)!! } }
            assertEquals(emptyList<Int>(), released)
            verify(exactly = 0) { launcher.keepPinned(any(), any(), any()) }

            editor.editAll { it.delete("before") }
            assertEquals(setOf(5, 7), released.toSet())
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, emptyList()) }
        }

    @Test fun `a stack stays whole through a ready-made home and another layout`() =
        runBlocking {
            // And a second dock page, which a ready-made home clears like the first.
            val stacked =
                grid
                    .addToStack(1, HomeContent.Widget(6, "p/v"))!!
                    .add(dockZone(1), HomeContent.Widget(7, "p/u"), 2, 1)!!
            repo.saveHomeLayout(stacked)
            assertTrue(applyReadyMadeHome())
            assertEquals(emptyList<Int>(), released)
            assertEquals(emptyList<HomeItem>(), repo.homeLayoutFlow.first()!!.items(dockZone(1)))
            editor.editAll { it.switchTo("before") }
            assertEquals(stacked, repo.homeLayoutFlow.first())

            editor.editAll { it.delete("before") }
            assertEquals(setOf(5, 6, 7), released.toSet())
        }

    @Test fun `a locked home layout takes no ready-made home`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            repo.saveSecurity(SecuritySettings(isLayoutLocked = true))
            assertFalse(applyReadyMadeHome())
            assertEquals(HomeLayouts(grid), repo.homeLayoutsFlow.first())
        }

    @Test fun `a ready-made home leaves the pages alone, and the way back opens a lost one beside Home`() =
        runBlocking {
            suspend fun pages() = repo.pagesFlow.first().enabledPages
            val own = LauncherPage("custom_1", "Mine", "home", isBuiltIn = false)
            val mine = listOf(LauncherPage.APPS, LauncherPage.HOME, own, LauncherPage.NEWS)
            repo.savePages(PagesSettings(enabledPages = mine, customPages = listOf(own)))
            repo.saveHomeLayout(grid.add("custom_1", HomeContent.App(AppRef("a")))!!)
            assertTrue(applyReadyMadeHome())
            assertEquals(mine, pages())

            repo.savePages(PagesSettings())
            editor.editAll { it.switchTo("before") }
            assertEquals(listOf("home", "custom_1", "apps", "news"), pages().map { it.id })
        }

    @Test fun `an uninstalled app leaves the layout saved before a ready-made home too`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            applyReadyMadeHome()
            editor.forgetApp("a", 0)
            editor.editAll { it.switchTo("before") }
            assertEquals(grid.remove(3), repo.homeLayoutFlow.first())
        }

    @Test fun `one undo takes a ready-made home back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            applyReadyMadeHome()
            assertTrue(repo.homeLayoutFlow.first() != grid)
            editor.undo()
            // The counter stays ahead, so that an id is never given twice.
            assertEquals(grid, repo.homeLayoutFlow.first()!!.copy(nextId = grid.nextId))
            assertFalse(editor.canUndo.value)
        }

    @Test fun `an edit leaves alone what a layout that can't be read may have`() =
        runBlocking {
            repo.saveHomeLayout(grid.add("home", HomeContent.Widget(6))!!)
            store.edit {
                it[stringPreferencesKey("home_layouts_saved")] =
                    """{"layouts":[{"id":"x","name":"New","layout":{"columns":"?","pages":{"home":[{"content":{"type":"widget","widgetId":5}}]}}}]}"""
            }
            editor.edit { it.remove(1)?.remove(2)?.remove(4) }
            assertEquals("only the one it doesn't have", listOf(6), released)
            verify(exactly = 0) { launcher.keepPinned(any(), any(), any()) }
        }

    @Test fun `an unknown item keeps its widget, and doesn't make its layout one that can't be read`() =
        runBlocking {
            repo.saveHomeLayout(grid.add("home", HomeContent.Widget(6))!!)
            store.edit {
                it[stringPreferencesKey("home_layouts_saved")] =
                    """{"layouts":[{"id":"x","name":"New","layout":{"pages":{"home":[{"content":{"type":"new","widgetId":5}}]}}}]}"""
            }
            assertFalse(repo.hasUnreadableLayouts())
            editor.edit { it.remove(1)?.remove(2)?.remove(4) }
            assertEquals(listOf(6), released)
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, emptyList()) }

            every { host.appWidgetIds } returns intArrayOf(5, 8)
            editor.reclaimWidgets()
            assertEquals(listOf(6, 8), released)
        }

    @Test fun `a gesture's shortcut and the pages stay right after a ready-made home`() =
        runBlocking {
            val page = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
            val pages = PagesSettings(enabledPages = listOf(LauncherPage.HOME, page, LauncherPage.APPS), customPages = listOf(page))
            repo.savePages(pages)
            repo.saveHomeLayout(grid.add("custom_1", HomeContent.App(AppRef("b")))!!)
            onPinch(GestureAction.OpenShortcut(site))
            applyReadyMadeHome()

            repo.savePages(pages.withoutPage("custom_1"))
            editor.forgetDeletedPages()
            editor.editAll { it.switchTo("before") }
            assertEquals(pages, repo.pagesFlow.first())
            assertEquals(
                1,
                repo.homeLayoutFlow
                    .first()!!
                    .items("custom_1")
                    .size,
            )

            editor.edit { it.remove(2) }
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }
        }

    private val site = HomeContent.Shortcut("chrome", "s1", "Site")

    private suspend fun onPinch(action: GestureAction) = editor.editGestures { it.withGesture(HomeGesture.PINCH_IN, action) }

    @Test fun `a shortcut that leaves the layouts stays pinned for a gesture`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.editAll { it.saveCopy("w", "Work") }
            onPinch(GestureAction.OpenShortcut(site))
            editor.edit { it.remove(2) }
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }
            editor.editAll { it.delete("w") }
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }

            onPinch(GestureAction.None)
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, emptyList()) }
        }

    @Test fun `a shortcut that leaves a gesture stays pinned for a layout that isn't open`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.editAll { it.saveCopy("w", "Work")!!.switchTo("w") }
            editor.edit { it.remove(2) }
            onPinch(GestureAction.OpenShortcut(site.copy(shortcutId = "s2")))
            verify { launcher.keepPinned("chrome", 0, listOf("s1", "s2")) }
            onPinch(GestureAction.None)
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, listOf("s1")) }
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }
        }

    @Test fun `and for an undo step, which gives it back only when it is dropped`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            onPinch(GestureAction.OpenShortcut(site))
            editor.edit { it.remove(2) }
            onPinch(GestureAction.None)
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }
            editor.recordUndo(false)
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, emptyList()) }
        }

    @Test fun `ending the undo steps leaves a gesture's shortcut pinned`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(2) }
            onPinch(GestureAction.OpenShortcut(site.copy(shortcutId = "s2")))
            editor.recordUndo(false)
            verify(exactly = 1) { launcher.keepPinned("chrome", 0, listOf("s2")) }
            verify(exactly = 0) { launcher.keepPinned(any(), any(), emptyList()) }
        }

    @Test fun `an editing session ends with the screen it was in`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            editor.recordUndo(true)
            editor.edit { it.remove(1) }
            // The launcher's screen is destroyed and made again while the process lives.
            editor.reclaimWidgets()
            assertFalse(editor.canUndo.value)
            assertEquals(listOf(5), released)
            editor.edit { it.remove(3) }
            assertFalse("not in edit mode any more", editor.canUndo.value)
        }
}
