package com.ailauncher.app.ui.gestures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.iconSwipe
import com.ailauncher.app.domain.gestures.withIconSwipe
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.ui.findLauncherActivity

/**
 * v20: the line in an app's long-press sheet for a swipe up on its icon, drawn by [row]. Left
 * out while the home gestures are switched off.
 */
@Composable
fun IconSwipeRow(
    app: AppInfo,
    onDone: () -> Unit,
    viewModel: GesturesViewModel = hiltViewModel(),
    row: @Composable (label: String, onClick: () -> Unit) -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val choices = rememberGestureChoices(viewModel, LocalContext.current.findLauncherActivity()?.prompter)
    var choosing by remember { mutableStateOf(false) }
    val action = settings?.takeIf { it.gesturesEnabled }?.iconSwipe(app.ref) ?: return
    row(stringResource(R.string.gesture_icon_row, choices.nameOf(action))) { choosing = true }
    if (choosing) {
        GesturePicker(
            title = stringResource(R.string.gesture_name_icon),
            current = action,
            choices = choices,
            onDismiss = { choosing = false },
            kinds = ActionKind.FOR_ICON,
            ownApp = app,
        ) { picked ->
            viewModel.edit { it.withIconSwipe(app.ref, picked) }
            onDone()
        }
    }
}
