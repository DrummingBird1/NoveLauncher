package com.ailauncher.app.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.rename
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.withoutPage
import com.ailauncher.app.domain.repository.ImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The saved layouts in the settings store and in backups. The model itself is in HomeLayoutsTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SavedLayoutsTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var repo: SettingsRepository

    private val homeKey = stringPreferencesKey("home_layout")
    private val savedKey = stringPreferencesKey("home_layouts_saved")
    private val grid = HomeLayout().add("home", HomeContent.App(AppRef("a")))!!.add("home", HomeContent.App(AppRef("b")))!!

    @Before fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
    }

    @After fun tearDown() = scope.cancel()

    private suspend fun layouts() = repo.homeLayoutsFlow.first()!!

    private suspend fun saveWork() {
        repo.saveHomeLayout(grid)
        repo.editHomeLayouts { it.saveCopy("w", "Work")!!.switchTo("w") }
    }

    @Test fun `there are no layouts before the first one is built`() =
        runBlocking {
            assertNull(repo.homeLayoutsFlow.first())
            repo.editHomeLayouts { it.saveCopy("w", "Work") }
            assertNull(repo.homeLayoutsFlow.first())
        }

    @Test fun `editing a saved layout leaves the stored main one as it was`() =
        runBlocking {
            saveWork()
            val before = store.data.first()[homeKey]
            repo.editHomeLayout { it.remove(1) }

            assertEquals(before, store.data.first()[homeKey])
            assertEquals(grid, layouts().main)
            assertEquals(grid.remove(1), repo.homeLayoutFlow.first())

            repo.editHomeLayouts { it.switchTo(HomeLayouts.MAIN) }
            assertEquals(grid, repo.homeLayoutFlow.first())
        }

    @Test fun `a saved layout that can't be read is left out and stays in the store`() =
        runBlocking {
            saveWork()
            val broken = """{"id":"x","name":"Future","layout":"new"}"""
            store.edit { it[savedKey] = it[savedKey]!!.replaceFirst("\"layouts\": [", "\"layouts\": [$broken,") }
            assertEquals(listOf("w"), layouts().saved.map { it.id })

            repo.editHomeLayouts { all -> all.rename("w", "Office")!!.editActive { it.remove(1) } }
            repo.editHomeLayouts { it.delete("w") }
            assertEquals(emptyList<String>(), layouts().saved.map { it.id })
            assertTrue(store.data.first()[savedKey]!!.contains("\"layout\": \"new\""))
        }

    @Test fun `an unknown item in a saved layout costs only itself`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            val items =
                """{"id":1,"x":0,"y":0,"content":{"type":"new"}},""" +
                    """{"id":2,"x":1,"y":0,"content":{"type":"app","app":{"packageName":"b"}}}"""
            store.edit { it[savedKey] = """{"activeId":"w","layouts":[{"id":"w","name":"Work","layout":{"pages":{"home":[$items]}}}]}""" }
            assertEquals("w", layouts().activeId)
            assertEquals(listOf(HomeContent.App(AppRef("b"))), layouts().active.items("home").map { it.content })
        }

    @Test fun `an open layout that can't be read gives way to the main one`() =
        runBlocking {
            saveWork()
            store.edit { it[savedKey] = """{"activeId":"w","layouts":[{"id":"w","name":"Work","layout":7}]}""" }
            assertEquals(HomeLayouts(grid), layouts())
            repo.editHomeLayout { it.remove(1) }
            assertEquals(grid.remove(1), layouts().main)
        }

    @Test fun `a group that can't be read at all is kept aside before the next write`() =
        runBlocking {
            saveWork()
            store.edit { it[savedKey] = "not json" }
            assertEquals(HomeLayouts(grid), layouts())
            repo.editHomeLayouts { it.saveCopy("n", "New") }
            assertEquals("not json", store.data.first()[stringPreferencesKey("home_layouts_saved_unreadable")])
        }

    @Test fun `opening a layout brings back its page in the same write`() =
        runBlocking {
            val page = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME, page), customPages = listOf(page)))
            repo.saveHomeLayout(HomeLayout().add("custom_1", HomeContent.App(AppRef("a")))!!)
            repo.editHomeLayouts { all -> all.saveCopy("w", "Work")!!.switchTo("w")!!.editActive { it.remove(1) } }
            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME)))

            repo.editHomeLayouts { it.switchTo(HomeLayouts.MAIN) }
            assertEquals(
                listOf("home", "custom_1"),
                repo.pagesFlow
                    .first()
                    .enabledPages
                    .map { it.id },
            )
            assertEquals(
                1,
                repo.homeLayoutFlow
                    .first()!!
                    .items("custom_1")
                    .size,
            )
        }

    @Test fun `saved layouts travel with a backup, the open one included`() =
        runBlocking {
            saveWork()
            repo.editHomeLayout { it.remove(1) }
            val all = layouts()
            val plain = repo.exportAllSettings()
            val encrypted = repo.exportAllSettingsEncrypted("pw")

            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettings(plain))
            assertEquals(all, layouts())
            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettingsEncrypted(encrypted, "pw"))
            assertEquals(all, layouts())
        }

    @Test fun `a backup from before saved layouts keeps the ones on the phone and opens the main one`() =
        runBlocking {
            repo.saveHomeLayout(grid.remove(2)!!)
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"savedLayouts\": null"), "")
            assertTrue("savedLayouts" !in old)
            saveWork()

            assertEquals(ImportResult.OK, repo.importAllSettings(old))
            assertEquals(grid.remove(2), repo.homeLayoutFlow.first())
            assertEquals(listOf("w"), layouts().saved.map { it.id })
            assertEquals(grid, layouts().layout("w"))
        }

    private val work = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
    private val withWork = PagesSettings(enabledPages = listOf(LauncherPage.HOME, work, LauncherPage.APPS), customPages = listOf(work))

    /** The main layout has things on the page, and a copy without them is open. */
    private suspend fun leaveWorkToMain() {
        repo.savePages(withWork)
        repo.saveHomeLayout(HomeLayout().add("custom_1", HomeContent.App(AppRef("a")))!!)
        repo.editHomeLayouts { all -> all.saveCopy("w", "Copy")!!.switchTo("w")!!.editActive { it.remove(1) } }
    }

    @Test fun `a deleted page keeps its name and place for the layout that has things on it, also in a backup`() =
        runBlocking {
            leaveWorkToMain()
            repo.savePages(withWork.withoutPage("custom_1"))
            val backup = repo.exportAllSettings()
            repo.editHomeLayouts { it.switchTo(HomeLayouts.MAIN) }
            assertEquals(withWork, repo.pagesFlow.first())

            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettings(backup))
            assertEquals(
                listOf("home", "apps"),
                repo.pagesFlow
                    .first()
                    .enabledPages
                    .map { it.id },
            )
            repo.editHomeLayouts { it.switchTo(HomeLayouts.MAIN) }
            assertEquals(withWork, repo.pagesFlow.first())
        }

    @Test fun `a deleted page that no other layout uses is forgotten`() =
        runBlocking {
            repo.savePages(withWork)
            repo.saveHomeLayout(HomeLayout().add("custom_1", HomeContent.App(AppRef("a")))!!)
            repo.savePages(withWork.withoutPage("custom_1"))
            assertEquals(emptyList<Any>(), repo.pagesFlow.first().removedPages)
        }

    @Test fun `a backup without a page leaves its name to the layouts that stay on the phone`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME, LauncherPage.APPS)))
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"savedLayouts\": null"), "")
            assertTrue("savedLayouts" !in old)
            repo.savePages(withWork)
            repo.editHomeLayouts { all ->
                all.saveCopy("w", "Copy")!!.switchTo("w")!!.editActive { it.add("custom_1", HomeContent.App(AppRef("a"))) }
            }

            assertEquals(ImportResult.OK, repo.importAllSettings(old))
            assertEquals(
                listOf("home", "apps"),
                repo.pagesFlow
                    .first()
                    .enabledPages
                    .map { it.id },
            )
            repo.editHomeLayouts { it.switchTo("w") }
            assertEquals(withWork, repo.pagesFlow.first())
        }
}
