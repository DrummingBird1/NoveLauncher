package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.MAX_STACK
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.moveInStack
import com.ailauncher.app.domain.home.removeFromStack
import com.ailauncher.app.domain.home.setAutoChange
import com.ailauncher.app.domain.home.stackKey
import com.ailauncher.app.domain.home.stackOnto
import com.ailauncher.app.domain.home.stackPartners
import com.ailauncher.app.domain.home.takeFromStack
import com.ailauncher.app.ui.screens.SwitchSetting

/**
 * v20: what is in one place of the home screen, and everything that dragging does with it, for
 * whoever can't drag. [onEdit] gets one change of the layout, which is refused with null.
 * [nameOf] must not give the name of a hidden app.
 */
@Composable
fun StackSheet(
    layout: HomeLayout,
    item: HomeItem,
    nameOf: @Composable (HomeContent) -> String,
    onEdit: ((HomeLayout) -> HomeLayout?) -> Unit,
    onAddWidget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val several = item.stacked.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stack_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                item.entries.forEachIndexed { i, entry ->
                    key(entry.stackKey) {
                        EntryRow(
                            name = nameOf(entry),
                            several = several,
                            onUp = { onEdit { it.moveInStack(item.id, entry, -1) } }.takeIf { i > 0 },
                            onDown = { onEdit { it.moveInStack(item.id, entry, 1) } }.takeIf { i < item.stacked.size },
                            onTakeOut = { onEdit { it.takeFromStack(item.id, entry) } },
                            onRemove = { onEdit { it.removeFromStack(item.id, entry) } },
                        )
                    }
                }
                if (several) {
                    SwitchSetting(stringResource(R.string.stack_auto), item.autoChange) { on -> onEdit { it.setAutoChange(item.id, on) } }
                }
                val full = item.entries.size >= MAX_STACK
                TextButton(onClick = onAddWidget, enabled = !full) { Text(stringResource(R.string.stack_add)) }
                if (full) {
                    Text(stringResource(R.string.stack_full, MAX_STACK), style = MaterialTheme.typography.bodySmall)
                }
                for (partner in layout.stackPartners(item.id)) {
                    key(partner.id) {
                        val names = partner.entries.map { nameOf(it) }.joinToString()
                        TextButton(onClick = { onEdit { it.stackOnto(partner.id, item.id) } }) {
                            Text(stringResource(R.string.stack_with, names))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun EntryRow(
    name: String,
    several: Boolean,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onTakeOut: () -> Unit,
    onRemove: () -> Unit,
) {
    // The name has a line of its own: beside four buttons, large text leaves too little of it to tell two widgets apart.
    Text(name, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (!several) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        RowButton(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.folder_move_up, name), onUp)
        RowButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.folder_move_down, name), onDown)
        RowButton(Icons.AutoMirrored.Rounded.ExitToApp, stringResource(R.string.stack_take_out, name), onTakeOut)
        RowButton(Icons.Rounded.Delete, stringResource(R.string.action_remove_item, name), onRemove)
    }
}

@Composable
private fun RowButton(
    icon: ImageVector,
    label: String,
    onClick: (() -> Unit)?,
) {
    IconButton(onClick = { onClick?.invoke() }, enabled = onClick != null) { Icon(icon, label) }
}
