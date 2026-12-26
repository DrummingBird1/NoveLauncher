package com.ailauncher.app.ui.screens

import android.content.pm.ShortcutInfo
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.freeSpot
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.canBeHidden
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.apps.EditAppDialog
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.gestures.GesturesViewModel
import com.ailauncher.app.ui.gestures.IconSwipeRow
import com.ailauncher.app.ui.sayNothingOpens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** v20: the menu of the app with this key, once it is in [apps]: after a restart the list comes later than the key. */
@Composable
internal fun LongPressedApp(
    appKey: String?,
    apps: List<RankedApp>,
    viewModel: LauncherViewModel,
    onDismiss: () -> Unit,
) {
    if (appKey == null) return
    val target = apps.firstOrNull { it.app.key == appKey } ?: return
    // Or what was saved for an app that is gone by now would turn up in the menu of the next one.
    key(appKey) { AppActionsSheet(target, viewModel, onDismiss = onDismiss) }
}

/**
 * v8: long-press menu for an app icon. v10: shared by Home and Apps (it used
 * to be duplicated in both), shows the app's own shortcuts at the top
 * ("New chat", "Navigate home"…, read through LauncherApps — only available
 * while NoveLauncher is the default home app), and knows about profiles: work
 * and Private Space apps get App info but no in-place uninstall. Personal apps
 * can be pinned to the Home dock unless the layout is locked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppActionsSheet(
    target: RankedApp,
    viewModel: LauncherViewModel,
    gestures: GesturesViewModel = hiltViewModel(),
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val appLauncher = LocalAppLauncher.current
    val app = target.app
    val security by viewModel.security.collectAsState()
    val appState by viewModel.appState.collectAsState()
    val canBeHidden = remember(app, appState.rankedApps) { app.canBeHidden(appState.rankedApps.map { it.app }) }
    val homeLayout by viewModel.homeLayout.collectAsState()
    val pinned = viewModel.dockItemFor(homeLayout, app) != null
    val dockFull = homeLayout?.freeSpot(HomeLayout.DOCK) == null
    var editing by rememberSaveable { mutableStateOf(false) }

    if (editing) {
        EditAppDialog(app, onDismiss)
        return
    }

    val shortcuts by produceState(emptyList<Pair<ShortcutInfo, ImageBitmap?>>(), app.key) {
        value =
            withContext(Dispatchers.IO) {
                appLauncher.shortcutsFor(app).map { s ->
                    s to appLauncher.shortcutIcon(s)?.let { d -> runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
                }
            }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        // v20: scrolls, or a few shortcuts push the last actions off a small screen.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(app.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (app.label != app.originalLabel) {
                Text(
                    stringResource(R.string.app_look_original_name, app.originalLabel),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            profileLabel(app.profile)?.let {
                Text(stringResource(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(12.dp))

            if (shortcuts.isNotEmpty()) {
                shortcuts.forEach { (shortcut, icon) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                context.findLauncherActivity()?.launchShortcutWithLockCheck(app, shortcut)
                                onDismiss()
                            }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (icon != null) {
                            Image(icon, null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            (shortcut.shortLabel ?: shortcut.longLabel ?: "").toString(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.surfaceVariant)
            }

            // Private Space apps never appear on the home screen or the dock. Nor can they be given a name
            // or icon: it would stay in the settings, and in backups, while the space is locked.
            if (app.profile != AppProfile.PRIVATE && !security.isLayoutLocked) {
                ActionRow(Icons.Rounded.Edit, stringResource(R.string.app_look_title)) { editing = true }
                ActionRow(Icons.AutoMirrored.Rounded.AddToHomeScreen, stringResource(R.string.add_to_home)) {
                    viewModel.addAppsToHome(listOf(app.ref))
                    onDismiss()
                }
                when {
                    pinned -> {
                        ActionRow(Icons.Rounded.PushPin, stringResource(R.string.action_unpin_dock)) {
                            viewModel.toggleDockApp(app)
                            onDismiss()
                        }
                    }

                    !dockFull -> {
                        ActionRow(Icons.Rounded.PushPin, stringResource(R.string.action_pin_dock)) {
                            viewModel.toggleDockApp(app)
                            onDismiss()
                        }
                    }

                    else -> {
                        ActionRow(
                            Icons.Rounded.PushPin,
                            stringResource(R.string.dock_full, HomeLayout.DOCK_ROWS * (homeLayout?.columns ?: HomeLayout.DEFAULT_COLUMNS)),
                            enabled = false,
                        ) {}
                    }
                }
            }
            if (app.profile != AppProfile.PRIVATE) {
                IconSwipeRow(
                    app,
                    gestures,
                    onDone = onDismiss,
                ) { label, choose -> ActionRow(Icons.Rounded.SwipeUp, label, onClick = choose) }
            }
            if (canBeHidden) {
                ActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.action_hide_app)) {
                    viewModel.hideApp(app.packageName)
                    onDismiss()
                }
            }
            // v20: the Personal Zone shows and opens personal copies only.
            if (app.profile == AppProfile.PERSONAL) {
                ActionRow(Icons.Rounded.Shield, stringResource(R.string.action_move_private)) {
                    viewModel.moveToPrivateFolder(app.packageName)
                    onDismiss()
                }
            }
            val locked = app.packageName in security.lockedAppPackages
            ActionRow(Icons.Rounded.Lock, stringResource(if (locked) R.string.action_remove_lock else R.string.action_lock_app)) {
                if (locked) {
                    context.findLauncherActivity()?.prompter?.beforeChange(LockScope.APPS) {
                        viewModel.setAppLocked(app.packageName, false)
                    }
                } else {
                    viewModel.setAppLocked(app.packageName, true)
                }
                onDismiss()
            }
            ActionRow(Icons.Rounded.Info, stringResource(R.string.action_app_info)) {
                if (!appLauncher.openAppInfo(app)) context.sayNothingOpens()
                onDismiss()
            }
            if (!app.isSystemApp && app.profile == AppProfile.PERSONAL) {
                ActionRow(Icons.Rounded.Delete, stringResource(R.string.action_uninstall)) {
                    if (!appLauncher.requestUninstall(app)) context.sayNothingOpens()
                    onDismiss()
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@StringRes
internal fun profileLabel(profile: AppProfile): Int? =
    when (profile) {
        AppProfile.WORK -> R.string.profile_work_app
        AppProfile.PRIVATE -> R.string.profile_private_app
        AppProfile.CLONE -> R.string.profile_clone_app
        AppProfile.PERSONAL -> null
    }

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    }
}
