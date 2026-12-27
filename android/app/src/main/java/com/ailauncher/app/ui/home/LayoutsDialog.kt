package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.KEEP_UPRIGHT
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.ownId
import com.ailauncher.app.domain.home.shownId

/** v20: the home layouts: open another one, or save a copy of the open one under a name. */
@Composable
fun LayoutsDialog(
    layouts: HomeLayouts,
    onDismiss: () -> Unit,
    onSwitch: (id: String) -> Unit,
    onSaveCopy: (name: String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (id: String) -> Unit,
    // v20: which moment of the day decides, for users of the home screen by time of day.
    byTime: (@Composable () -> Unit)? = null,
    // v20: the kind of screen in use, whose layout the selected one is.
    shape: ScreenShape = ScreenShape.NORMAL,
    onUseFor: (ScreenShape, layoutId: String?) -> Unit = { _, _ -> },
    onCopyFor: (ScreenShape, name: String) -> Unit = { _, _ -> },
) {
    var saving by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<NamedLayout?>(null) }
    var deleting by remember { mutableStateOf<NamedLayout?>(null) }
    var choosingFor by remember { mutableStateOf<ScreenShape?>(null) }
    val shownId = layouts.shownId(shape)
    // A phone that never opens that wide, and a tablet that is never that narrow, get no row that does nothing.
    val screens =
        listOf(ScreenShape.LANDSCAPE, ScreenShape.LARGE).filter { row ->
            row.key in layouts.screens || (if (row == ScreenShape.LARGE) shape == ScreenShape.LARGE else shape != ScreenShape.LARGE)
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.layouts_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                byTime?.let {
                    Text(stringResource(R.string.moments_title), style = MaterialTheme.typography.titleSmall)
                    it()
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    stringResource(R.string.layouts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.selectableGroup()) {
                    val open = { id: String ->
                        if (id != shownId) onSwitch(id)
                        onDismiss()
                    }
                    LayoutRow(
                        stringResource(R.string.layout_main),
                        layouts.saved.none { it.id == shownId },
                        { open(HomeLayouts.MAIN) },
                        opensOn(layouts, HomeLayouts.MAIN),
                    )
                    layouts.saved.forEach { saved ->
                        LayoutRow(saved.name, saved.id == shownId, { open(saved.id) }, opensOn(layouts, saved.id)) {
                            IconButton(onClick = { renaming = saved }) {
                                Icon(Icons.Rounded.Edit, stringResource(R.string.layout_rename, saved.name))
                            }
                            IconButton(onClick = { deleting = saved }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.layout_delete, saved.name))
                            }
                        }
                    }
                }
                TextButton(onClick = { saving = true }) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.layout_save))
                }
                if (screens.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.screens_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.screens_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    screens.forEach { screen ->
                        TextButton(onClick = { choosingFor = screen }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(screen.title), Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(choiceName(layouts, screen), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
    choosingFor?.let { screen ->
        val copyName = stringResource(if (screen == ScreenShape.LARGE) R.string.layout_name_large else R.string.layout_name_landscape)
        ScreenChoiceDialog(
            layouts = layouts,
            screen = screen,
            onDismiss = { choosingFor = null },
            onUse = { onUseFor(screen, it) },
            onCopy = { onCopyFor(screen, copyName) },
        )
    }
    if (saving) {
        // The first free number, the main layout being 1.
        val resources = LocalResources.current
        val name =
            generateSequence(2) { it + 1 }
                .map { resources.getString(R.string.layout_new_name, it) }
                .first { name -> layouts.saved.none { it.name == name } }
        NameDialog(name, onDismiss = { saving = false }, onName = onSaveCopy)
    }
    renaming?.let { saved -> NameDialog(saved.name, onDismiss = { renaming = null }) { onRename(saved.id, it) } }
    deleting?.let { saved ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.layout_delete_title, saved.name)) },
            text = { Text(stringResource(R.string.layout_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    onDelete(saved.id)
                }) { Text(stringResource(R.string.layout_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private val ScreenShape.title: Int
    get() = if (this == ScreenShape.LARGE) R.string.screen_large else R.string.screen_landscape

/** What [screen] is set to now, in words. */
@Composable
private fun choiceName(
    layouts: HomeLayouts,
    screen: ScreenShape,
): String {
    if (layouts.screens[screen.key] == KEEP_UPRIGHT) return stringResource(R.string.screen_upright)
    val id = layouts.ownId(screen) ?: return stringResource(R.string.screen_same)
    return layouts.saved.firstOrNull { it.id == id }?.name ?: stringResource(R.string.layout_main)
}

/** "Opens on" for the layout [id], or nothing. */
@Composable
private fun opensOn(
    layouts: HomeLayouts,
    id: String,
): String? {
    val screens = ScreenShape.entries.filter { layouts.ownId(it) == id }.map { stringResource(it.title) }
    return if (screens.isEmpty()) null else stringResource(R.string.layout_opens_on, screens.joinToString())
}

@Composable
private fun ScreenChoiceDialog(
    layouts: HomeLayouts,
    screen: ScreenShape,
    onDismiss: () -> Unit,
    onUse: (layoutId: String?) -> Unit,
    onCopy: () -> Unit,
) {
    val chosen = layouts.ownId(screen) ?: layouts.screens[screen.key].takeIf { it == KEEP_UPRIGHT }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(screen.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                fun pick(action: () -> Unit): () -> Unit =
                    {
                        onDismiss()
                        action()
                    }
                LayoutRow(stringResource(R.string.screen_same), chosen == null, pick { onUse(null) })
                LayoutRow(stringResource(R.string.screen_new_copy), false, pick(onCopy))
                LayoutRow(stringResource(R.string.layout_main), chosen == HomeLayouts.MAIN, pick { onUse(HomeLayouts.MAIN) })
                layouts.saved.forEach { saved -> LayoutRow(saved.name, chosen == saved.id, pick { onUse(saved.id) }) }
                if (screen == ScreenShape.LANDSCAPE) {
                    LayoutRow(stringResource(R.string.screen_upright), chosen == KEEP_UPRIGHT, pick { onUse(KEEP_UPRIGHT) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun LayoutRow(
    name: String,
    open: Boolean,
    onOpen: () -> Unit,
    note: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected = open, role = Role.RadioButton, onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = open, onClick = null)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        actions()
    }
}

@Composable
private fun NameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onName: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.layout_name)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onName(name)
                },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
