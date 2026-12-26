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
import com.ailauncher.app.domain.home.NamedLayout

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
) {
    var saving by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<NamedLayout?>(null) }
    var deleting by remember { mutableStateOf<NamedLayout?>(null) }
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
                        if (id != layouts.activeId) onSwitch(id)
                        onDismiss()
                    }
                    LayoutRow(
                        stringResource(R.string.layout_main),
                        layouts.saved.none { it.id == layouts.activeId },
                        { open(HomeLayouts.MAIN) },
                    )
                    layouts.saved.forEach { saved ->
                        LayoutRow(saved.name, saved.id == layouts.activeId, { open(saved.id) }) {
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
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

@Composable
private fun LayoutRow(
    name: String,
    open: Boolean,
    onOpen: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected = open, role = Role.RadioButton, onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = open, onClick = null)
            Spacer(Modifier.width(12.dp))
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
