package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.DrawerSort
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.SmartFolder
import com.ailauncher.app.ui.HomeRequest
import com.ailauncher.app.ui.InLauncher
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.cover
import com.ailauncher.app.ui.coverBottom
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class AppsScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Most used first: Zebra, then App 01 to App 60. */
    private val apps = (listOf("Zebra") + (1..60).map { "App %02d".format(it) }).map(::app)
    private val state =
        MutableStateFlow(
            LauncherViewModel.AppListState(
                isLoading = false,
                rankedApps = apps,
                smartFolders = AppCategory.entries.take(11).map { SmartFolder(it, apps.take(3)) },
            ),
        )
    private val mode = MutableStateFlow(LauncherViewModel.ViewMode.GRID)
    private val drawer = MutableStateFlow(DrawerSettings())
    private val security = MutableStateFlow(SecuritySettings())
    private val viewModel = mockk<LauncherViewModel>()

    private fun app(label: String) =
        RankedApp(
            app = AppInfo(label, label, null, AppCategory.UTILITIES, isSystemApp = false, installTime = 0, lastUpdateTime = 0),
            weightScore = 0f,
            usageMinutesToday = 0,
            launchCountToday = 0,
            lastUsedTimestamp = 0,
            smartFolder = AppCategory.UTILITIES,
        )

    @Before fun setUp() {
        every { viewModel.appState } returns state
        every { viewModel.viewMode } returns mode
        every { viewModel.appearance } returns MutableStateFlow(AppearanceSettings())
        every { viewModel.debouncedSearchQuery } returns MutableStateFlow("")
        every { viewModel.drawer } returns drawer
        every { viewModel.security } returns security
        every { viewModel.smartControl } returns MutableStateFlow(SmartControlSettings())
        every { viewModel.profileSerials() } returns setOf(0L)
        every { viewModel.filteredApps() } answers { state.value.rankedApps }
        every { viewModel.editDrawer(any()) } answers { drawer.update(firstArg()) }
    }

    private val homeRequest = mutableStateOf<HomeRequest?>(null)

    private fun show(bottomInset: Boolean = true) =
        composeRule.setContent {
            InLauncher(composeRule.activity, mockk { every { homeRequest } returns this@AppsScreenTest.homeRequest }) {
                CompositionLocalProvider(LocalIconCache provides mockk(relaxed = true)) {
                    AppsScreen(viewModel, gridColumns = 4, bottomInset = bottomInset)
                }
            }
        }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun click(id: Int) = composeRule.onNodeWithText(text(id)).performClick()

    private fun clickIcon(
        id: Int,
        vararg args: Any,
    ) = composeRule.onNodeWithContentDescription(text(id, *args)).performClick()

    /** How far above the bottom of the screen the end of the list comes to rest. */
    private fun roomUnder(
        list: String,
        last: String,
    ): Float {
        composeRule.onNodeWithTag(list).performScrollToNode(hasText(last))
        repeat(3) { composeRule.onNodeWithTag(list).performTouchInput { swipeUp() } }
        composeRule.waitForIdle()
        val screen = composeRule.onRoot().getBoundsInRoot()
        return (screen.bottom - composeRule.onNodeWithText(last).getBoundsInRoot().bottom).value
    }

    @Test fun `the last row of apps scrolls clear of the navigation bar`() {
        show()
        composeRule.coverBottom(100)

        assertTrue(roomUnder("apps_grid", "App 60") >= 116f)
    }

    @Test fun `and of the keyboard, which covers the bar`() {
        show()
        composeRule.coverBottom(250, WindowInsetsCompat.Type.ime())

        assertTrue(roomUnder("apps_grid", "App 60") >= 266f)
    }

    @Test fun `the launcher's own bar already keeps the page off the system's`() {
        show(bottomInset = false)
        composeRule.coverBottom(100)

        assertTrue(roomUnder("apps_grid", "App 60") in 16f..99f)
    }

    @Test fun `the last folder scrolls clear of the navigation bar too`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = (1..10).fold(DrawerSettings()) { drawer, i -> drawer.createFolder("Mine $i", emptyList()) }
        show()
        composeRule.coverBottom(100)

        val last =
            text(
                state.value.smartFolders
                    .last()
                    .category.displayNameRes,
            )
        assertTrue(roomUnder("apps_folders", last) >= 116f)
    }

    @Test fun `until the order is changed the most used app is first and there are no letters`() {
        show()

        composeRule.onNodeWithText("Zebra").assertExists()
        composeRule.onNodeWithTag("letter_strip").assertDoesNotExist()
    }

    @Test fun `by name, the list starts over at A and has letters`() {
        show()
        composeRule.onNodeWithTag("apps_grid").performScrollToNode(hasText("App 60"))
        clickIcon(R.string.drawer_sort)
        click(R.string.drawer_sort_name)

        assertEquals(DrawerSort.NAME, drawer.value.sort)
        composeRule.onNodeWithText("App 01").assertExists()
        composeRule.onNodeWithText("Zebra").assertDoesNotExist()
        composeRule.onNodeWithTag("letter_strip").assertExists()
    }

    @Test fun `on a phone held sideways the letters are beside the navigation buttons, not under them`() {
        drawer.value = DrawerSettings(sort = DrawerSort.NAME)
        show()
        assertEquals(360.dp, composeRule.onNodeWithTag("letter_strip").getBoundsInRoot().right)

        composeRule.cover(Insets.of(0, 0, 48, 0))
        assertEquals(312.dp, composeRule.onNodeWithTag("letter_strip").getBoundsInRoot().right)
    }

    @Test fun `TalkBack comes to the letters before the apps`() {
        drawer.value = DrawerSettings(sort = DrawerSort.NAME)
        show()

        val letters = composeRule.onNodeWithTag("letter_strip").fetchSemanticsNode()
        val grid = composeRule.onNodeWithTag("apps_grid").fetchSemanticsNode()
        assertEquals(-1f, letters.config[SemanticsProperties.TraversalIndex])
        assertEquals("an index counts inside one group", letters.parent!!.id, grid.parent!!.id)
        assertTrue(letters.parent!!.config[SemanticsProperties.IsTraversalGroup])
    }

    @Test fun `Home closes an open folder, also when this is the page Home goes to`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = DrawerSettings().createFolder("Mine", listOf(AppRef("App 07")))
        show()
        composeRule.onNodeWithText("Mine").performClick()
        composeRule.onNodeWithText("App 07").assertExists()

        homeRequest.value = HomeRequest(animate = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("App 07").assertDoesNotExist()
    }

    @Test fun `and the question before a folder is deleted`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = DrawerSettings().createFolder("Mine", emptyList())
        show()
        clickIcon(R.string.drawer_folder_options, "Mine")
        click(R.string.drawer_folder_delete)
        val question = text(R.string.drawer_folder_delete_body, "Mine")
        composeRule.onNodeWithText(question).assertExists()

        homeRequest.value = HomeRequest(animate = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(question).assertDoesNotExist()
        assertEquals(1, drawer.value.folders.size)
    }

    @Test fun `the folders page is as it was until a folder is made`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        show()

        composeRule.onNodeWithText(text(R.string.smart_folders)).assertExists()
        composeRule
            .onNodeWithText(
                text(
                    state.value.smartFolders
                        .first()
                        .category.displayNameRes,
                ),
            ).assertExists()
    }

    // Making and editing a folder is not tested here: Robolectric never settles while a text field
    // in a dialog has focus. DrawerSettingsTest covers what those dialogs do.
    @Test fun `the user's folders come before the automatic ones and open with their apps`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = DrawerSettings().createFolder("Mine", listOf(AppRef("App 07"), AppRef("Zebra"), AppRef("gone")))
        show()

        val automatic =
            text(
                state.value.smartFolders
                    .first()
                    .category.displayNameRes,
            )
        assertTrue(composeRule.onNodeWithText("Mine").getBoundsInRoot().left < composeRule.onNodeWithText(automatic).getBoundsInRoot().left)
        composeRule.onNodeWithText("Mine").performClick()
        composeRule.onNodeWithText("App 07").assertExists()
        composeRule.onNodeWithText("Zebra").assertExists()
        composeRule.onNodeWithText("gone").assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.folder_edit)).assertExists()
    }

    @Test fun `folders can be reordered and deleted from their menu`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = DrawerSettings().createFolder("One", listOf(AppRef("Zebra"))).createFolder("Two", emptyList())
        show()

        clickIcon(R.string.drawer_folder_options, "Two")
        composeRule.onNodeWithText(text(R.string.drawer_folder_move_earlier, "Two")).performClick()
        assertEquals(listOf("Two", "One"), drawer.value.folders.map { it.name })

        clickIcon(R.string.drawer_folder_options, "One")
        click(R.string.drawer_folder_delete)
        composeRule.onNodeWithText(text(R.string.drawer_folder_delete_body, "One")).assertExists()
        assertEquals("nothing is deleted before it is confirmed", 2, drawer.value.folders.size)
        click(R.string.action_remove)
        assertEquals(listOf("Two"), drawer.value.folders.map { it.name })
    }

    @Test fun `automatic folders can be left out`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        show()
        clickIcon(R.string.drawer_folder_view)
        click(R.string.drawer_automatic_folders)

        val automatic =
            text(
                state.value.smartFolders
                    .first()
                    .category.displayNameRes,
            )
        assertTrue(composeRule.onAllNodesWithText(automatic).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText(text(R.string.drawer_no_folders)).assertExists()
    }

    @Test fun `with the layout locked folders open but do not change`() {
        mode.value = LauncherViewModel.ViewMode.CATEGORIES
        drawer.value = DrawerSettings().createFolder("One", listOf(AppRef("Zebra")))
        security.value = SecuritySettings(isLayoutLocked = true)
        show()

        composeRule.onNodeWithContentDescription(text(R.string.drawer_new_folder)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.drawer_folder_options, "One")).assertDoesNotExist()
        composeRule.onNodeWithText("One").performClick()
        composeRule.onNodeWithText("Zebra").assertExists()
        composeRule.onNodeWithText(text(R.string.folder_edit)).assertDoesNotExist()
    }

    @Test fun `the bottom of the page is where the tests think it is`() {
        show()

        assertEquals(640.dp, composeRule.onRoot().getBoundsInRoot().bottom)
    }
}
