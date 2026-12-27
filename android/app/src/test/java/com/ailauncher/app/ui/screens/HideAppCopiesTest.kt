package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.gestures.fakeGesturesViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Hiding goes by package name: a work or private copy must not offer what would happen to the personal one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class HideAppCopiesTest {
    @get:Rule val composeRule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun str(id: Int) = app.getString(id)

    private fun appInfo(
        profile: AppProfile,
        packageName: String = "com.example.mail",
        label: String = "Mail",
    ) = AppInfo(packageName, label, null, AppCategory.WORK, false, 0L, "$packageName.Main", profile, profile.ordinal.toLong())

    private val viewModel =
        mockk<LauncherViewModel>(relaxed = true) {
            every { security } returns MutableStateFlow(SecuritySettings())
            every { homeLayout } returns MutableStateFlow(null)
            every { shownLayout } returns MutableStateFlow(null)
            every { dockItemFor(any(), any()) } returns null
        }

    private fun ranked(app: AppInfo) = RankedApp(app, 0f, 0L, 0, 0L, AppCategory.WORK)

    /** The sheet of the [profile] copy, with the [installed] copies on the phone. */
    private fun showSheet(
        profile: AppProfile,
        vararg installed: AppProfile,
    ) {
        val apps = installed.map { ranked(appInfo(it)) }
        every { viewModel.appState } returns MutableStateFlow(LauncherViewModel.AppListState(rankedApps = apps))
        val gestures = fakeGesturesViewModel()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLauncher provides mockk<AppLauncher>(relaxed = true)) {
                AppActionsSheet(ranked(appInfo(profile)), viewModel, gestures, onDismiss = {})
            }
        }
    }

    @Test fun `a personal app can be hidden or moved to the Personal Zone`() {
        showSheet(AppProfile.PERSONAL, AppProfile.PERSONAL, AppProfile.WORK)

        composeRule.onAllNodesWithText(str(R.string.action_move_private)).assertCountEquals(1)
        composeRule.onNodeWithText(str(R.string.action_hide_app)).performClick()

        verify { viewModel.hideApp("com.example.mail") }
    }

    @Test fun `a work copy beside a personal one offers neither`() {
        showSheet(AppProfile.WORK, AppProfile.PERSONAL, AppProfile.WORK)

        composeRule.onAllNodesWithText(str(R.string.action_app_info)).assertCountEquals(1)
        composeRule.onAllNodesWithText(str(R.string.action_hide_app)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.action_move_private)).assertCountEquals(0)
    }

    @Test fun `a private copy beside a personal one offers neither`() {
        showSheet(AppProfile.PRIVATE, AppProfile.PERSONAL)

        composeRule.onAllNodesWithText(str(R.string.action_app_info)).assertCountEquals(1)
        composeRule.onAllNodesWithText(str(R.string.action_hide_app)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.action_move_private)).assertCountEquals(0)
    }

    @Test fun `an app that is only in the work profile can still be hidden`() {
        showSheet(AppProfile.WORK, AppProfile.WORK)

        composeRule.onAllNodesWithText(str(R.string.action_move_private)).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.action_hide_app)).performClick()

        verify { viewModel.hideApp("com.example.mail") }
    }

    @Test fun `a hidden app that is only in the work profile can be shown again`() {
        var hidden by mutableStateOf(HiddenAppsSettings(hiddenPackages = setOf("com.example.mail")))
        composeRule.setContent {
            HiddenAppsSection(hidden, listOf(appInfo(AppProfile.WORK), appInfo(AppProfile.WORK, "com.other", "Other"))) { hidden = it }
        }

        composeRule.onNodeWithText("Mail").assertExists()
        composeRule.onAllNodesWithText("Other").assertCountEquals(0) // not hidden, and not a personal app to offer here
        composeRule.onAllNodesWithContentDescription(str(R.string.label_private_folder)).assertCountEquals(0) // it opens personal apps only
        composeRule.onAllNodesWithContentDescription(str(R.string.action_show_again))[0].performClick()

        assertEquals(HiddenAppsSettings(), hidden)
    }

    @Test fun `a Private Space app is never named in the list`() {
        composeRule.setContent {
            HiddenAppsSection(HiddenAppsSettings(setOf("com.example.mail")), listOf(appInfo(AppProfile.PRIVATE))) {}
        }

        composeRule.onAllNodesWithText("Mail").assertCountEquals(0)
    }

    @Test fun `an app with both copies is listed once`() {
        val main = ComponentName("com.example.mail", "com.example.mail.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            main,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        composeRule.setContent {
            HiddenAppsSection(HiddenAppsSettings(setOf("com.example.mail")), listOf(appInfo(AppProfile.WORK))) {}
        }

        composeRule.onAllNodesWithContentDescription(str(R.string.action_show_again)).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription(str(R.string.label_private_folder)).assertCountEquals(1)
    }

    @Test fun `a work app that is in the Personal Zone can be taken out`() {
        var hidden by mutableStateOf(HiddenAppsSettings(privateFolderPackages = setOf("com.example.mail")))
        composeRule.setContent { HiddenAppsSection(hidden, listOf(appInfo(AppProfile.WORK))) { hidden = it } }

        composeRule.onAllNodesWithContentDescription(str(R.string.label_private_folder))[0].performClick()

        assertEquals(HiddenAppsSettings(), hidden)
    }

    @Test fun `while work apps are paused the list says why some are missing`() {
        composeRule.setContent { HiddenAppsSection(HiddenAppsSettings(setOf("com.example.mail")), emptyList(), workAppsPaused = true) {} }

        composeRule.onNodeWithText(str(R.string.hidden_apps_work_paused)).assertExists()
    }
}
