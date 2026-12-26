package com.ailauncher.app.ui.gestures

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.GestureTargets
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.sortKey
import com.ailauncher.app.domain.search.searchScore
import com.ailauncher.app.ui.lock.CredentialPrompter
import com.ailauncher.app.ui.screens.profileLabel

/** The kinds of action, in the order the picker lists them. */
enum class ActionKind(
    @StringRes val label: Int,
) {
    NONE(R.string.gesture_action_none),
    APP(R.string.gesture_action_app),
    SHORTCUT(R.string.gesture_action_shortcut),
    SEARCH(R.string.action_search),
    APP_DRAWER(R.string.gesture_action_drawer),
    PAGE(R.string.gesture_action_page),
    NOTIFICATIONS(R.string.gesture_action_notifications),
    QUICK_SETTINGS(R.string.gesture_action_quick_settings),
    LOCK_SCREEN(R.string.gesture_action_lock),
    EDIT_HOME(R.string.edit_home),
    LAUNCHER_SETTINGS(R.string.gesture_action_settings),
    ;

    companion object {
        /** What the swipe on a single icon offers. */
        val FOR_ICON = listOf(NONE, APP, SHORTCUT)

        fun supported() = if (LockScreenAccessibilityService.isLockSupported) entries else entries - LOCK_SCREEN
    }
}

private val GestureAction.kind: ActionKind
    get() =
        when (this) {
            GestureAction.None -> ActionKind.NONE
            is GestureAction.OpenApp -> ActionKind.APP
            is GestureAction.OpenShortcut -> ActionKind.SHORTCUT
            GestureAction.Search -> ActionKind.SEARCH
            GestureAction.AppDrawer -> ActionKind.APP_DRAWER
            is GestureAction.OpenPage -> ActionKind.PAGE
            GestureAction.Notifications -> ActionKind.NOTIFICATIONS
            GestureAction.QuickSettings -> ActionKind.QUICK_SETTINGS
            GestureAction.LockScreen -> ActionKind.LOCK_SCREEN
            GestureAction.EditHome -> ActionKind.EDIT_HOME
            GestureAction.LauncherSettings -> ActionKind.LAUNCHER_SETTINGS
        }

/** What the pickers offer, and what is needed to name an action that is already chosen. */
class GestureChoices(
    /** Null while the apps are loading; nothing is called missing until then. */
    val targets: GestureTargets?,
    val lockedApps: Set<String> = emptySet(),
    val icons: IconCache? = null,
    val shortcutsOf: suspend (AppInfo) -> List<HomeContent.Shortcut> = { emptyList() },
    val beforeOpening: (packageName: String, action: () -> Unit) -> Unit = { _, action -> action() },
)

@Composable
fun rememberGestureChoices(
    viewModel: GesturesViewModel,
    prompter: CredentialPrompter?,
): GestureChoices {
    val targets by viewModel.targets.collectAsState()
    val lockedApps by viewModel.lockedApps.collectAsState()
    return remember(targets, lockedApps, viewModel, prompter) {
        GestureChoices(targets, lockedApps, viewModel.iconCache, viewModel::shortcutsOf) { packageName, action ->
            prompter?.beforeOpening(packageName, action)
        }
    }
}

/** Copies of an app in other profiles have its name too, so theirs says which copy it is. */
@Composable
fun nameWithProfile(app: AppInfo): String = profileLabel(app.profile)?.let { "${app.label} (${stringResource(it)})" } ?: app.label

/** The action in words. A locked app's shortcut is named by its app alone: its own name can be a contact's. */
@Composable
fun GestureChoices.nameOf(action: GestureAction): String {
    val context = LocalContext.current
    val general = stringResource(action.kind.label)
    return when (action) {
        is GestureAction.OpenApp -> {
            targets?.app(action.app)?.let { stringResource(R.string.gesture_action_app_named, nameWithProfile(it)) } ?: general
        }

        is GestureAction.OpenShortcut -> {
            val app = targets?.appOf(action.shortcut)
            when {
                app == null -> general
                app.packageName in lockedApps -> nameWithProfile(app)
                else -> "${nameWithProfile(app)} · ${action.shortcut.label}"
            }
        }

        is GestureAction.OpenPage -> {
            targets?.page(action.pageId)?.let { stringResource(R.string.gesture_action_page_named, it.localizedName(context)) } ?: general
        }

        else -> {
            general
        }
    }
}

/** Why the action can't work now, or null. */
@StringRes
fun GestureChoices.problemOf(action: GestureAction): Int? =
    when {
        targets?.isMissing(action) != true -> null
        action is GestureAction.OpenApp || action is GestureAction.OpenShortcut -> R.string.gesture_app_missing
        else -> R.string.gesture_page_missing
    }

private sealed interface Step {
    data object Kinds : Step

    data object Apps : Step

    data object AppsWithShortcuts : Step

    data class Shortcuts(
        val app: AppInfo,
    ) : Step

    data object Pages : Step
}

/** Chooses an action, then the app, shortcut or page it needs. [ownApp] comes first when looking for a shortcut. */
@Composable
fun GesturePicker(
    title: String,
    current: GestureAction,
    choices: GestureChoices,
    onDismiss: () -> Unit,
    kinds: List<ActionKind> = ActionKind.supported(),
    ownApp: AppInfo? = null,
    onPick: (GestureAction) -> Unit,
) {
    var step by remember { mutableStateOf<Step>(Step.Kinds) }
    val apps =
        remember(choices.targets) {
            choices.targets
                ?.apps
                .orEmpty()
                .sortedBy { it.label.sortKey() }
        }

    fun pick(action: GestureAction) {
        onDismiss()
        onPick(action)
    }

    fun pickKind(kind: ActionKind) =
        when (kind) {
            ActionKind.NONE -> pick(GestureAction.None)
            ActionKind.APP -> step = Step.Apps
            ActionKind.SHORTCUT -> step = Step.AppsWithShortcuts
            ActionKind.SEARCH -> pick(GestureAction.Search)
            ActionKind.APP_DRAWER -> pick(GestureAction.AppDrawer)
            ActionKind.PAGE -> step = Step.Pages
            ActionKind.NOTIFICATIONS -> pick(GestureAction.Notifications)
            ActionKind.QUICK_SETTINGS -> pick(GestureAction.QuickSettings)
            ActionKind.LOCK_SCREEN -> pick(GestureAction.LockScreen)
            ActionKind.EDIT_HOME -> pick(GestureAction.EditHome)
            ActionKind.LAUNCHER_SETTINGS -> pick(GestureAction.LauncherSettings)
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (step) {
                    Step.Kinds -> title
                    Step.Apps, Step.AppsWithShortcuts -> stringResource(R.string.gesture_choose_app)
                    is Step.Shortcuts -> stringResource(R.string.gesture_choose_shortcut)
                    Step.Pages -> stringResource(R.string.gesture_choose_page)
                },
            )
        },
        text = {
            when (val now = step) {
                Step.Kinds -> {
                    KindList(kinds, current.kind, ::pickKind)
                }

                Step.Apps -> {
                    AppList(apps, choices.icons) { pick(GestureAction.OpenApp(it.ref)) }
                }

                Step.AppsWithShortcuts -> {
                    AppList(listOfNotNull(ownApp) + apps.filter { it.key != ownApp?.key }, choices.icons) { app ->
                        // Its shortcuts can name people and places, so a locked app opens first.
                        choices.beforeOpening(app.packageName) { step = Step.Shortcuts(app) }
                    }
                }

                is Step.Shortcuts -> {
                    ShortcutList(now.app, choices) { pick(GestureAction.OpenShortcut(it)) }
                }

                Step.Pages -> {
                    val context = LocalContext.current
                    LazyColumn(Modifier.heightIn(max = LIST_HEIGHT)) {
                        items(choices.targets?.pages.orEmpty(), key = { it.id }) { page ->
                            ListRow(page.localizedName(context)) { pick(GestureAction.OpenPage(page.id)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        dismissButton = {
            if (step != Step.Kinds) TextButton(onClick = { step = Step.Kinds }) { Text(stringResource(R.string.action_back)) }
        },
    )
}

private val LIST_HEIGHT = 420.dp

@Composable
private fun KindList(
    kinds: List<ActionKind>,
    current: ActionKind,
    onPick: (ActionKind) -> Unit,
) {
    LazyColumn(Modifier.heightIn(max = LIST_HEIGHT)) {
        items(kinds, key = { it.name }) { kind ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = kind == current, role = Role.RadioButton) { onPick(kind) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = kind == current, onClick = null)
                Text(stringResource(kind.label), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun AppList(
    apps: List<AppInfo>,
    icons: IconCache?,
    onPick: (AppInfo) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // Best match first: a loose sound-alike must not sit above the name that was typed.
    val shown =
        remember(apps, query) {
            if (query.isBlank()) {
                apps
            } else {
                apps
                    .map { it to it.searchScore(query) }
                    .filter { it.second > 0 }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
        }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.action_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        // Rows are keyed, so the list would otherwise stay where the old first row went.
        val list = rememberLazyListState()
        LaunchedEffect(query) { list.scrollToItem(0) }
        LazyColumn(Modifier.heightIn(max = LIST_HEIGHT), list) {
            items(shown, key = { it.key }) { app ->
                val icon = app.icon?.let { drawable -> icons?.getOrLoad(app.iconKey) { drawable } }
                ListRow(nameWithProfile(app), icon = { if (icon != null) Image(icon, null, Modifier.size(32.dp)) }) { onPick(app) }
            }
        }
    }
}

@Composable
private fun ShortcutList(
    app: AppInfo,
    choices: GestureChoices,
    onPick: (HomeContent.Shortcut) -> Unit,
) {
    val shortcuts by produceState<List<HomeContent.Shortcut>?>(null, app.key) { value = choices.shortcutsOf(app) }
    val shown = shortcuts ?: return
    if (shown.isEmpty()) {
        Text(stringResource(R.string.gesture_no_shortcuts))
        return
    }
    LazyColumn(Modifier.heightIn(max = LIST_HEIGHT)) {
        items(shown, key = { it.shortcutId }) { shortcut -> ListRow(shortcut.label) { onPick(shortcut) } }
    }
}

@Composable
private fun ListRow(
    label: String,
    icon: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Text(label, color = MaterialTheme.colorScheme.onSurface)
    }
}
