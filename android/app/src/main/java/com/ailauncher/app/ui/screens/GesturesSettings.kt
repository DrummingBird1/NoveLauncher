package com.ailauncher.app.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.actionFor
import com.ailauncher.app.domain.gestures.iconSwipe
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.gestures.withIconSwipe
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.LockGestureSetupDialog
import com.ailauncher.app.ui.gestures.ActionKind
import com.ailauncher.app.ui.gestures.GestureActions
import com.ailauncher.app.ui.gestures.GestureChoices
import com.ailauncher.app.ui.gestures.GesturePicker
import com.ailauncher.app.ui.gestures.GesturesViewModel
import com.ailauncher.app.ui.gestures.LockScreenAccessibilityService
import com.ailauncher.app.ui.gestures.nameOf
import com.ailauncher.app.ui.gestures.nameWithProfile
import com.ailauncher.app.ui.gestures.problemOf
import com.ailauncher.app.ui.gestures.rememberGestureChoices
import com.ailauncher.app.ui.lock.CredentialPrompter

/** v20: the Gestures page with its data. [prompter] asks before a locked app's shortcuts are listed. */
@Composable
fun GesturesPage(
    prompter: CredentialPrompter,
    viewModel: GesturesViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    GesturesSection(settings ?: return, rememberGestureChoices(viewModel, prompter), viewModel::edit)
}

/**
 * v20: every home-screen gesture with what it does; a tap on a row changes it. The swipe on a
 * single icon is chosen from that icon's long-press sheet and listed here too. The long-press
 * vibration switch (hapticFeedback, read by HomeScreen and AppsScreen) lives here as well.
 *
 * Turning the screen off needs the accessibility helper. The explanation card below is the
 * prominent disclosure Google Play requires before sending the user to enable it: what it
 * does, what it can't do, and that it's optional. Choosing that action while the helper is
 * off also shows it as LockGestureSetupDialog, so the disclosure and consent come at the
 * moment the user opts in.
 */
@Composable
fun GesturesSection(
    settings: SmartControlSettings,
    choices: GestureChoices,
    onEdit: ((SmartControlSettings) -> SmartControlSettings) -> Unit,
) {
    val context = LocalContext.current
    var helperEnabled by remember { mutableStateOf(LockScreenAccessibilityService.isEnabled(context)) }
    var choosing by remember { mutableStateOf<HomeGesture?>(null) }
    var choosingIcon by remember { mutableStateOf<AppInfo?>(null) }
    // The gesture that will turn the screen off once the user agrees to the disclosure.
    var awaitingConsent by remember { mutableStateOf<HomeGesture?>(null) }
    val resolve = { ref: AppRef -> choices.targets?.app(ref) }
    // Re-check whenever the user comes back from system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            helperEnabled = LockScreenAccessibilityService.isEnabled(context)
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionLabel(stringResource(R.string.settings_gestures)) }
        item {
            SwitchSetting(
                stringResource(R.string.gestures_enabled),
                settings.gesturesEnabled,
            ) { on -> onEdit { it.copy(gesturesEnabled = on) } }
        }
        if (settings.gesturesEnabled) {
            items(HomeGesture.entries, key = { it.name }) { gesture ->
                val action = settings.actionFor(gesture)
                val needsHelper = action == GestureAction.LockScreen && !helperEnabled
                GestureRow(
                    title = stringResource(gesture.label),
                    action = choices.nameOf(action),
                    problem = choices.problemOf(action) ?: R.string.gesture_helper_status_off.takeIf { needsHelper },
                ) { choosing = gesture }
            }
            item { SectionLabel(stringResource(R.string.gesture_name_icon)) }
            // An app that is hidden or gone has no icon to swipe, so it isn't listed.
            items(settings.iconSwipes.mapNotNull { resolve(it.app) }.distinctBy { it.key }) { app ->
                val action = settings.iconSwipe(app, resolve)
                GestureRow(nameWithProfile(app), choices.nameOf(action), choices.problemOf(action)) { choosingIcon = app }
            }
            item {
                Text(
                    stringResource(R.string.gesture_icon_hint),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Not a home gesture, so it stays visible with gestures switched off.
        item {
            SwitchSetting(stringResource(R.string.gesture_haptic_long_press), settings.hapticFeedback) { on ->
                onEdit { it.copy(hapticFeedback = on) }
            }
        }

        if (LockScreenAccessibilityService.isLockSupported) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.gesture_lock_setup_title), color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(if (helperEnabled) R.string.gesture_helper_status_on else R.string.gesture_helper_status_off),
                            fontSize = 13.sp,
                            color = if (helperEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.gesture_lock_setup_body),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.gesture_restricted_hint),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { GestureActions.openAccessibilitySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (helperEnabled) R.string.gesture_helper_manage else R.string.gesture_lock_setup_open))
                        }
                    }
                }
            }
        }
    }

    choosing?.let { gesture ->
        GesturePicker(
            title = stringResource(gesture.label),
            current = settings.actionFor(gesture),
            choices = choices,
            onDismiss = { choosing = null },
        ) { action ->
            if (action == GestureAction.LockScreen && !helperEnabled) {
                awaitingConsent = gesture
            } else {
                onEdit { it.withGesture(gesture, action) }
            }
        }
    }
    choosingIcon?.let { app ->
        GesturePicker(
            title = nameWithProfile(app),
            current = settings.iconSwipe(app, resolve),
            choices = choices,
            onDismiss = { choosingIcon = null },
            kinds = ActionKind.FOR_ICON,
            ownApp = app,
        ) { action -> onEdit { it.withIconSwipe(app, action, resolve) } }
    }
    awaitingConsent?.let { gesture ->
        LockGestureSetupDialog(
            onDismiss = { awaitingConsent = null },
            onConsent = { onEdit { it.withGesture(gesture, GestureAction.LockScreen) } },
        )
    }
}

@get:StringRes
private val HomeGesture.label: Int
    get() =
        when (this) {
            HomeGesture.SWIPE_UP -> R.string.gesture_name_swipe_up
            HomeGesture.SWIPE_DOWN -> R.string.gesture_name_swipe_down
            HomeGesture.TWO_FINGER_SWIPE_UP -> R.string.gesture_name_two_up
            HomeGesture.TWO_FINGER_SWIPE_DOWN -> R.string.gesture_name_two_down
            HomeGesture.DOUBLE_TAP -> R.string.gesture_name_double_tap
            HomeGesture.PINCH_IN -> R.string.gesture_name_pinch
            HomeGesture.ROTATE -> R.string.gesture_name_rotate
        }

@Composable
private fun GestureRow(
    title: String,
    action: String,
    @StringRes problem: Int?,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Text(title, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
        Text(action, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        if (problem != null) Text(stringResource(problem), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
    }
}
