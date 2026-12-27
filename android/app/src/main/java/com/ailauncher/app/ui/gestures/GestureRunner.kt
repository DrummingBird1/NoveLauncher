package com.ailauncher.app.ui.gestures

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.snapshotFlow
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.GestureTargets
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.ui.LauncherActivity
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.screens.SettingsActivity
import kotlinx.coroutines.flow.first

/**
 * v20: carries out what a gesture is set to; false if there was nothing to do. Apps and
 * shortcuts open through [LauncherActivity], behind their app's lock.
 */
fun runGesture(
    action: GestureAction,
    activity: LauncherActivity,
    viewModel: LauncherViewModel,
    pages: List<LauncherPage>,
    goToPage: (index: Int) -> Unit,
    openSearch: () -> Unit,
    askForLockHelper: () -> Unit,
): Boolean {
    fun say(message: Int) = Toast.makeText(activity, activity.getString(message), Toast.LENGTH_SHORT).show()

    val apps = viewModel.appState.value.rankedApps
    val targets = GestureTargets(apps.map { it.app }, viewModel.profileSerials(), pages)
    when (action) {
        GestureAction.None -> {
            return false
        }

        // With no apps yet the launcher is still loading them, and none of them is missing.
        is GestureAction.OpenApp -> {
            if (apps.isEmpty()) return false
            targets.app(action.app)?.let(activity::launchAppWithLockCheck) ?: say(R.string.gesture_app_missing)
        }

        is GestureAction.OpenShortcut -> {
            if (apps.isEmpty()) return false
            if (targets.isMissing(action)) say(R.string.shortcut_unavailable) else activity.launchPinnedShortcut(action.shortcut)
        }

        GestureAction.Search -> {
            openSearch()
        }

        // Without an Apps page a swipe up has always done nothing.
        GestureAction.AppDrawer -> {
            val index = pages.indexOfFirst { it.id == LauncherPage.APPS.id }
            if (index < 0) return false
            goToPage(index)
        }

        is GestureAction.OpenPage -> {
            val index = pages.indexOfFirst { it.id == action.pageId }
            if (index >= 0) goToPage(index) else say(R.string.gesture_page_missing)
        }

        GestureAction.Notifications -> {
            GestureActions.expandNotifications(activity)
        }

        GestureAction.QuickSettings -> {
            GestureActions.expandQuickSettings(activity)
        }

        GestureAction.LockScreen -> {
            if (!GestureActions.lockScreen()) askForLockHelper()
        }

        GestureAction.EditHome -> {
            if (viewModel.security.value.isLayoutLocked) say(R.string.gesture_layout_locked) else viewModel.setHomeEditing(true)
        }

        GestureAction.LauncherSettings -> {
            activity.startActivity(Intent(activity, SettingsActivity::class.java))
        }
    }
    return true
}

/** Two fingers can nudge the pager before their gesture is clear, so this waits for it to settle. */
suspend fun PagerState.goToPage(
    index: Int,
    animate: Boolean,
) {
    snapshotFlow { isScrollInProgress }.first { !it }
    if (animate) animateScrollToPage(index) else scrollToPage(index)
}
