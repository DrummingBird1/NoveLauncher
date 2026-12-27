package com.ailauncher.app.ui.home

import android.app.Application
import android.appwidget.AppWidgetHost
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.moveToDock
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppWidgetHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dock as the launcher puts it together, over the view model's flows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h700dp-mdpi")
class PagesWithDockTest {
    @get:Rule val rule = createComposeRule()

    private fun app(name: String) = HomeContent.App(AppRef(name))

    private val twoPages =
        HomeLayout(columns = 4, rows = 7).add(HomeLayout.DOCK, app("a"))!!.add(dockZone(1), app("bank"))!!
    private val layout = MutableStateFlow<HomeLayout?>(twoPages)
    private val layouts = MutableStateFlow<HomeLayouts?>(HomeLayouts(twoPages))
    private val hidden = MutableStateFlow(HiddenAppsSettings())
    private val editing = MutableStateFlow(false)
    private val gestures = mutableListOf<HomeGesture>()
    private val viewModel =
        mockk<LauncherViewModel> {
            every { homeLayout } returns layout
            every { shownLayout } returns shownFlow(layout, layouts)
            every { homeLayouts } returns layouts
            every { hiddenApps } returns hidden
            every { homeEditing } returns editing
            every { security } returns MutableStateFlow(SecuritySettings())
            every { appState } returns MutableStateFlow(LauncherViewModel.AppListState())
            every { appearance } returns MutableStateFlow(AppearanceSettings())
            every { shabbatModeActive } returns MutableStateFlow(false)
            every { currentPage } returns MutableStateFlow(LauncherPage.HOME)
            every { pagesSettings } returns MutableStateFlow(PagesSettings())
            every { smartControl } returns MutableStateFlow(SmartControlSettings())
            every { moment } returns MutableStateFlow(null)
            every { stackFronts } returns StackFronts()
            every { profileSerials() } returns emptySet()
        }
    private val restoration = StateRestorationTester(rule)

    private fun show() {
        restoration.setContent {
            val pager = rememberPagerState { 1 }
            val ui = rememberHomeUi(viewModel, rememberHomeDrag(pager, listOf("home")), {}, {})
            CompositionLocalProvider(LocalAppWidgetHost provides mockk<AppWidgetHost>()) {
                Box(Modifier.fillMaxSize().background(Color.White).testTag("launcher")) {
                    PagesWithDock(ui, pager, listOf(true), false, { gesture, _ -> gestures.add(gesture) }) {
                        HorizontalPager(pager, Modifier.fillMaxSize()) {
                            val look = rememberHomeLook(viewModel)
                            val item = look.layout?.items("home")?.firstOrNull()
                            Box(Modifier.size(90.dp)) { if (item != null) HomeCell(ui, look, item, "home", false, false) { false } }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun turnDock() {
        rule.onNodeWithTag("home_dock").performTouchInput { swipe(center, center - Offset(150f, 0f), 100) }
        rule.onNodeWithContentDescription("Dock page 2 of 2").assertExists()
    }

    @Test fun `a swipe up on the page outside the dock is the launcher's gesture`() {
        show()
        rule.onNodeWithTag("launcher").performTouchInput { swipe(center, center - Offset(0f, 250f), 150) }
        rule.waitForIdle()
        assertEquals(listOf(HomeGesture.SWIPE_UP), gestures)
    }

    @Config(qualifiers = "w800dp-h411dp-land-420dpi")
    @Test
    fun `on a phone on its side the dock with dots doesn't scroll`() {
        show()
        rule.onNodeWithContentDescription("Dock page 1 of 2").assertExists()
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
    }

    @Test fun `the dots can be told from a white background`() {
        show()
        val pixels = rule.onNodeWithContentDescription("Dock page 1 of 2").captureToImage().toPixelMap()
        val row = (0 until pixels.width).map { pixels[it, pixels.height / 2].luminance() }
        assertTrue("darkest ${row.min()}", row.min() < 0.5f)
        assertTrue("lightest ${row.max()}", row.max() > 0.95f)
    }

    @Test fun `the dock keeps its page when the activity is made again, and not with another layout`() {
        show()
        turnDock()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithContentDescription("Dock page 2 of 2").assertExists()
        layouts.value = HomeLayouts(twoPages, listOf(NamedLayout("x", "Work", twoPages)), activeId = "x")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Dock page 1 of 2").assertExists()
    }

    @Test fun `moving to the dock without a drag turns to the page it went to`() {
        val full =
            (2..8).fold(
                HomeLayout(columns = 4, rows = 7).add(HomeLayout.DOCK, app("1"))!!,
            ) { l, i -> l.add(HomeLayout.DOCK, app("$i"))!! }
        layout.value = full.add("home", app("new"))!!
        editing.value = true
        every { viewModel.moveHomeItemToDock(any(), any()) } answers {
            secondArg<() -> Unit>()()
            // The layout comes back from the store after that.
            layout.value = layout.value!!.moveToDock(firstArg())!!
        }
        show()
        rule.onNodeWithContentDescription("Dock page 1 of 2").assertExists()
        val actions =
            rule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
                .fetchSemanticsNodes()
                .flatMap { it.config[SemanticsActions.CustomActions] }
        rule.runOnUiThread { actions.single { it.label == "Move to the dock" }.action() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Dock page 2 of 3").assertExists()
    }

    @Test fun `a dock page with only a hidden app leaves no dot, whether or not the apps are loaded`() {
        show()
        // No app is loaded here, and the pages are there all the same.
        rule.onNodeWithContentDescription("Dock page 1 of 2").assertExists()
        hidden.value = HiddenAppsSettings(privateFolderPackages = setOf("bank"))
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Dock page", substring = true).assertCountEquals(0)
    }
}
