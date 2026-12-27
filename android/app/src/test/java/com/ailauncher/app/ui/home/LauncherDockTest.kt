package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.LauncherViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dock with the state of the launcher behind it, over a stand-in for the ViewModel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "en-w400dp-h700dp-mdpi")
class LauncherDockTest {
    @get:Rule val rule = createComposeRule()

    private val twoPages =
        HomeLayout()
            .add(HomeLayout.DOCK, HomeContent.App(AppRef("a")))!!
            .add(dockZone(1), HomeContent.App(AppRef("b")))!!
    private val layouts =
        MutableStateFlow<HomeLayouts?>(HomeLayouts(main = twoPages, saved = listOf(NamedLayout("office", "Office", twoPages))))

    private val viewModel =
        mockk<LauncherViewModel> {
            every { homeLayouts } returns layouts
            every { homeLayout } returns MutableStateFlow(twoPages)
            every { shownLayout } returns shownFlow(MutableStateFlow(twoPages), layouts)
            every { homeEditing } returns MutableStateFlow(false)
            every { security } returns MutableStateFlow(SecuritySettings())
            every { appState } returns MutableStateFlow(LauncherViewModel.AppListState())
            every { hiddenApps } returns MutableStateFlow(HiddenAppsSettings())
            every { appearance } returns MutableStateFlow(AppearanceSettings())
            every { shabbatModeActive } returns MutableStateFlow(false)
            every { moment } returns MutableStateFlow(null)
            every { currentPage } returns MutableStateFlow(LauncherPage.HOME)
            every { pagesSettings } returns MutableStateFlow(PagesSettings())
            every { smartControl } returns MutableStateFlow(SmartControlSettings())
            every { stackFronts } returns StackFronts()
            every { profileSerials() } returns emptySet()
        }

    @Test fun `another layout, by hand or by the time of day, starts at the dock's first page`() {
        val pager = PagerState { 1 }
        rule.setContent {
            val ui = rememberHomeUi(viewModel, rememberHomeDrag(pager, listOf("home")), {}, {})
            PagesWithDock(ui, pager, listOf(true), bottomInset = false, onGesture = { _, _ -> false }) {
                HorizontalPager(pager, Modifier.fillMaxSize()) {}
            }
        }
        rule.onNodeWithTag("home_dock").performTouchInput { swipe(center, center - Offset(150f, 0f), 100) }
        rule.onNodeWithContentDescription("Dock page 2 of 2").assertExists()
        layouts.value = layouts.value!!.switchTo("office")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Dock page 1 of 2").assertExists()
    }
}
