package com.ailauncher.app.ui.nova

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.data.nova.NOVA_TABLE
import com.ailauncher.app.data.nova.NOVA_XML
import com.ailauncher.app.data.nova.NovaBackupReader
import com.ailauncher.app.data.nova.databaseOf
import com.ailauncher.app.data.nova.homeRow
import com.ailauncher.app.data.nova.zipOf
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.repository.InstalledAppsRepository
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.home.ShownHome
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import io.mockk.coEvery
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The whole way from the button to the new layout: a made-up file, the real reader and a real settings store. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class NovaImportPageTest {
    @get:Rule val tmp = TemporaryFolder()

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var repo: SettingsRepository
    private lateinit var picked: File
    private lateinit var viewModel: NovaImportViewModel
    private var isOpen by mutableStateOf(true)

    @Before fun setUp() {
        repo = SettingsRepository(context, PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
        runBlocking { repo.saveHomeLayout(HomeLayout()) }
        val apps = listOf("a", "b").map { AppInfo(it, "App $it", null, AppCategory.UNCATEGORIZED, false, 0, "$it.Main") }
        val installed = mockk<InstalledAppsRepository>()
        coEvery { installed.getInstalledApps(any()) } returns apps
        every { installed.getProfiles() } returns emptyList()
        val launcher = mockk<AppLauncher>(relaxed = true)
        every { launcher.hasShortcutAccess() } returns false
        val host = mockk<LauncherWidgetHost>(relaxed = true)
        every { host.appWidgetIds } returns intArrayOf()
        val editor = HomeEditor(repo, host, launcher, ShownHome(repo))
        val importer = NovaImporter(context, repo, installed, launcher, editor, HomeByTime(repo, mockk(relaxed = true), editor))
        viewModel = NovaImportViewModel(NovaBackupReader(context), importer)

        val registry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    dispatchResult(requestCode, Uri.fromFile(picked))
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides owner,
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                if (isOpen) NovaImportPage(viewModel, onDone = {})
            }
        }
    }

    @After fun tearDown() = scope.cancel()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction() and hasTextInside).performScrollToNode(hasText(text))

    // The page's own list, and not a picture inside it.
    private val hasTextInside =
        hasAnyDescendant(hasText("", substring = true))

    private fun pick(vararg rows: String) {
        val database = databaseOf(tmp.root, NOVA_TABLE, *rows)
        picked = tmp.newFile().apply { writeBytes(zipOf("nova.db" to database, "nova.xml" to NOVA_XML.toByteArray())) }
        compose.onNodeWithText(text(R.string.nova_pick)).performClick()
    }

    private fun layouts(): HomeLayouts = runBlocking { repo.homeLayoutsFlow.first()!! }

    /** The first screen is back only once the undo is saved. */
    private fun undo() {
        compose.onNodeWithText(text(R.string.nova_undo)).performClick()
        waitFor(text(R.string.nova_pick))
        assertEquals(HomeLayouts(HomeLayout()), layouts())
    }

    private fun HomeLayout.places() =
        items("home")
            .filter { it.content is HomeContent.App }
            .associate { (it.content as HomeContent.App).app.packageName to it.x }

    @Test fun `a file is previewed, turned around, added and undone`() {
        compose.onNodeWithText(text(R.string.nova_not_home_app)).assertExists()
        pick(homeRow(1, "a", 0, 0), homeRow(2, "b", 1, 0), homeRow(3, "missing", 2, 0))
        waitFor(text(R.string.nova_swap))
        compose.onNodeWithTag("nova_page_0").assertIsDisplayed()
        scrollTo(text(R.string.nova_count_apps, 2))
        scrollTo(text(R.string.nova_skip_not_installed, 1))
        scrollTo("Title 3")
        assertEquals("only a preview so far", HomeLayouts(HomeLayout()), layouts())

        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).performClick()
        waitFor(text(R.string.nova_undo))
        // Mirrored for a right-to-left screen, where our columns count from the right.
        assertEquals(mapOf("a" to 4, "b" to 3), layouts().active.places())
        assertEquals(HomeLayout(), layouts().main)

        undo()
    }

    @Test fun `the sides can be swapped and cancel changes nothing`() {
        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        compose.onNodeWithText(text(R.string.nova_swap)).performClick()
        compose.waitForIdle()
        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).performClick()
        waitFor(text(R.string.nova_undo))
        assertEquals(mapOf("a" to 0), layouts().active.places())
        undo()

        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        scrollTo(text(R.string.action_cancel))
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        waitFor(text(R.string.nova_pick))
        assertEquals(HomeLayouts(HomeLayout()), layouts())
    }

    /** To another page of the settings and back. The view model stays, as it does in the activity. */
    private fun away(change: suspend () -> Unit) {
        isOpen = false
        compose.waitForIdle()
        runBlocking { change() }
        isOpen = true
    }

    private fun waitUntil(isTrue: (NovaImportState) -> Boolean) =
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            isTrue(viewModel.state.value)
        }

    @Test fun `what changed while the page was away counts`() {
        pick(homeRow(1, "a", 0, 0), homeRow(2, "b", 1, 0))
        waitFor(text(R.string.nova_swap))
        away {
            repo.saveSecurity(SecuritySettings(isLayoutLocked = true))
            repo.saveHiddenApps(HiddenAppsSettings(hiddenPackages = setOf("b")))
        }
        waitUntil { it is NovaImportState.Preview && it.isLocked && it.plan.report.apps == 1 }
        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).assertIsNotEnabled()
        away { repo.saveSecurity(SecuritySettings()) }
        waitUntil { it is NovaImportState.Preview && !it.isLocked }
        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).performClick()
        waitFor(text(R.string.nova_undo))

        away { repo.saveSecurity(SecuritySettings(isLayoutLocked = true)) }
        waitFor(text(R.string.pin_locked))
        compose.onNodeWithText(text(R.string.nova_undo)).assertIsNotEnabled()
        assertEquals(setOf("a"), layouts().active.places().keys)
    }

    @Test fun `undo is offered until the imported layout is changed`() {
        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).performClick()
        waitFor(text(R.string.nova_undo))
        away { repo.editHomeLayout { it.add("home", HomeContent.App(AppRef("b"))) } }
        waitFor(text(R.string.nova_undo_over, text(R.string.layouts_title)))
        compose.onNodeWithText(text(R.string.nova_undo)).assertDoesNotExist()
        assertEquals(setOf("a", "b"), layouts().active.places().keys)
    }

    @Test fun `the number of names is shown, and a hidden app's name is not`() {
        val renamed = "UPDATE favorites SET novaFlags = 2, title = 'Secret ' || _id"
        pick(homeRow(1, "a", 0, 0), homeRow(2, "b", 1, 0), renamed)
        waitFor(text(R.string.nova_swap))
        scrollTo(text(R.string.nova_count_names, 2))
        away { repo.saveHiddenApps(HiddenAppsSettings(hiddenPackages = setOf("b"))) }
        waitUntil { it is NovaImportState.Preview && it.plan.names.size == 1 }
        scrollTo(text(R.string.nova_count_names, 1))
        scrollTo(text(R.string.nova_skip_hidden, 1))
        compose.onNodeWithText("Secret", substring = true).assertDoesNotExist()
    }

    @Test fun `with everything hidden by now there is nothing to add`() {
        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        away { repo.saveHiddenApps(HiddenAppsSettings(hiddenPackages = setOf("a"))) }
        waitFor(text(R.string.nova_error_empty))
    }

    @Test
    @Config(qualifiers = "fr-w320dp-h1600dp")
    fun `the second button has room for its text next to a long one`() {
        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        scrollTo(text(R.string.action_cancel))
        val lines = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(text(R.string.action_cancel), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
        assertEquals(1, lines.single().lineCount)
    }

    @Test fun `a screen reader hears each step and which side is which`() {
        val spoken = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

        fun side(id: Int) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(id))
        pick("DROP TABLE favorites")
        waitFor(text(R.string.nova_error_file))
        compose.onNodeWithText(text(R.string.nova_error_file)).assert(spoken)
        pick(homeRow(1, "a", 0, 0))
        waitFor(text(R.string.nova_swap))
        compose.onNodeWithText(text(R.string.nova_ready)).assert(spoken)
        compose.onNodeWithText(text(R.string.nova_swap)).assert(side(R.string.nova_sides_turned)).performClick()
        waitUntil { it is NovaImportState.Preview && !it.mirror }
        compose.onNodeWithText(text(R.string.nova_swap)).assert(side(R.string.nova_sides_same))
        scrollTo(text(R.string.nova_add))
        compose.onNodeWithText(text(R.string.nova_add)).performClick()
        waitFor(text(R.string.nova_undo))
        compose.onNodeWithText(text(R.string.nova_done, "Nova")).assert(spoken)
    }

    @Test fun `a file that can't be read and one with nothing to bring say so`() {
        pick("DROP TABLE favorites")
        waitFor(text(R.string.nova_error_file))
        pick(homeRow(1, "missing", 0, 0))
        waitFor(text(R.string.nova_error_empty))
        assertEquals(HomeLayouts(HomeLayout()), layouts())
    }
}
