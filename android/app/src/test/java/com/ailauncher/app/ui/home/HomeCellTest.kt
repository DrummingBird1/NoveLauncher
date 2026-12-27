package com.ailauncher.app.ui.home

import android.app.Application
import android.appwidget.AppWidgetHost
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppWidgetHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A home item as the launcher draws it, over a stand-in for its ViewModel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "en")
class HomeCellTest {
    @get:Rule val rule = createComposeRule()

    private val viewModel =
        mockk<LauncherViewModel> {
            every { stackFronts } returns StackFronts()
            every { smartControl } returns MutableStateFlow(SmartControlSettings())
        }

    private fun widget(
        id: Int,
        app: String,
    ) = HomeContent.Widget(id, "$app/.W")

    private fun show(
        item: HomeItem,
        hidden: HiddenAppsSettings,
    ) = rule.setContent {
        val look =
            HomeLook(
                apps = LauncherViewModel.AppListState(),
                homeApps = HomeApps(emptyList(), emptySet()),
                layout = HomeLayout(pages = mapOf("home" to listOf(item))),
                shown = null,
                appearance = AppearanceSettings(),
                hidden = hidden,
                security = SecuritySettings(),
                guarded = GuardedApps(),
                pages = PagesSettings(),
                currentPageId = "home",
                editing = false,
                shabbatActive = false,
                moment = null,
                homeRequest = null,
                labelHeight = 16.dp,
            )
        val drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home"))
        CompositionLocalProvider(LocalAppWidgetHost provides mockk<AppWidgetHost>()) {
            Box(Modifier.size(300.dp, 200.dp)) {
                HomeCell(rememberHomeUi(viewModel, drag, {}, {}), look, item, "home", false, false) { false }
            }
        }
    }

    @Test fun `the dots name a widget that is gone from the phone, and don't count a hidden one`() {
        // As after a restore on another phone: the system knows none of them.
        val item = HomeItem(1, 0, 0, 4, 2, widget(1, "notes"), stacked = listOf(widget(2, "bank"), widget(3, "mail")))
        show(item, HiddenAppsSettings(hiddenPackages = setOf("bank")))
        rule.onNodeWithContentDescription("1 of 2: Widget").assertExists()
    }
}
