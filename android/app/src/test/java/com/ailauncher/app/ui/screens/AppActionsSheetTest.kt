package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.pm.ShortcutInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.gestures.fakeGesturesViewModel
import com.ailauncher.app.ui.home.ShownLayout
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w320dp-h480dp-mdpi")
class AppActionsSheetTest {
    @get:Rule val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val launcher = mockk<AppLauncher>(relaxed = true)
    private val security = MutableStateFlow(SecuritySettings())
    private val viewModel =
        mockk<LauncherViewModel>(relaxed = true) {
            every { security } returns this@AppActionsSheetTest.security
            every { homeLayout } returns MutableStateFlow(HomeLayout())
            every { shownLayout } returns MutableStateFlow(ShownLayout(HomeLayout()))
            every { appState } returns MutableStateFlow(LauncherViewModel.AppListState())
            every { dockItemFor(any(), any()) } returns null
        }
    private val gestures = fakeGesturesViewModel()
    private val app = AppInfo("mail", "Post", null, AppCategory.UTILITIES, false, 0, "mail.Main", originalLabel = "Mail")

    private fun show(app: AppInfo = this.app) {
        every { launcher.shortcutIcon(any()) } returns null
        every { launcher.shortcutsFor(any(), any()) } returns
            (1..5).map { ShortcutInfo.Builder(context, "s$it").setShortLabel("Shortcut $it").build() }
        val ranked = RankedApp(app, 0f, 0, 0, 0, app.category)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLauncher provides launcher) { AppActionsSheet(ranked, viewModel, gestures) {} }
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Shortcut 5").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `on a small screen with many shortcuts the last action can be reached`() {
        show()
        val none = context.getString(R.string.gesture_action_none)
        composeRule.onNodeWithText(context.getString(R.string.gesture_icon_row, none)).assertExists()
        val uninstall = composeRule.onNodeWithText(context.getString(R.string.action_uninstall))

        repeat(3) { composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
        composeRule.waitForIdle()

        uninstall.assertIsDisplayed()
        uninstall.performClick()
        verify { launcher.requestUninstall(app) }
    }

    @Test fun `a renamed app says what it really is`() {
        show()
        composeRule.onNodeWithText("Post").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.app_look_original_name, "Mail")).assertExists()
    }

    @Test fun `a private app cannot be given a name that would be kept outside its space`() {
        show(app.copy(profile = AppProfile.PRIVATE, userSerial = 11))
        composeRule.onNodeWithText(context.getString(R.string.app_look_title)).assertDoesNotExist()
    }

    @Test fun `a locked layout keeps names and icons as they are`() {
        security.value = SecuritySettings(isLayoutLocked = true)
        show()
        composeRule.onNodeWithText(context.getString(R.string.app_look_title)).assertDoesNotExist()
    }
}
