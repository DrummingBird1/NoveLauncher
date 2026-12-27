package com.ailauncher.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.motion.BlurBehindDialog
import com.ailauncher.app.ui.motion.LocalFullMotion
import com.ailauncher.app.ui.motion.Motion

/**
 * The open folder. [item] draws one app, so it matches the icons on the home screen. When
 * [editable], "Edit" turns it into a list to rename, reorder, take out and add.
 */
@Composable
fun FolderDialog(
    name: String,
    entries: List<Pair<AppRef, RankedApp>>,
    editable: Boolean,
    onRename: (String) -> Unit,
    onMove: (app: AppRef, beside: AppRef) -> Unit,
    onTakeOut: (AppRef) -> Unit,
    onAddApps: () -> Unit,
    onDismiss: () -> Unit,
    item: @Composable (RankedApp) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(name) }

    fun close() {
        if (editing && newName.isNotBlank() && newName.trim() != name) onRename(newName.trim())
        onDismiss()
    }
    val fullMotion = LocalFullMotion.current
    val shown = remember { Animatable(if (fullMotion) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, Motion.open()) }
    AlertDialog(
        modifier =
            Modifier.graphicsLayer {
                scaleX = 0.85f + 0.15f * shown.value
                scaleY = scaleX
                alpha = shown.value.coerceIn(0f, 1f)
            },
        onDismissRequest = ::close,
        title = {
            BlurBehindDialog()
            if (editing) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.folder_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(name)
            }
        },
        text = {
            if (editing) {
                Column {
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 360.dp)) {
                        itemsIndexed(entries, key = { _, entry -> entry.second.app.key }) { i, (ref, app) ->
                            FolderRow(
                                app = app,
                                onUp = entries.getOrNull(i - 1)?.let { above -> { onMove(ref, above.first) } },
                                onDown = entries.getOrNull(i + 1)?.let { below -> { onMove(ref, below.first) } },
                                onTakeOut = { onTakeOut(ref) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onAddApps) { Text(stringResource(R.string.add_apps)) }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(72.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp),
                ) {
                    items(entries, key = { it.second.app.key }) { item(it.second) }
                }
            }
        },
        confirmButton = { TextButton(onClick = ::close) { Text(stringResource(R.string.action_close)) } },
        dismissButton = {
            if (editable && !editing) {
                TextButton(onClick = {
                    newName = name
                    editing = true
                }) { Text(stringResource(R.string.folder_edit)) }
            }
        },
    )
}

@Composable
private fun FolderRow(
    app: RankedApp,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onTakeOut: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val icon = app.app.icon?.let { d -> LocalIconCache.current.getOrLoad(app.app.iconKey) { d } }
        if (icon != null) Image(icon, null, Modifier.size(32.dp))
        Text(app.app.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = { onUp?.invoke() }, enabled = onUp != null, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.folder_move_up, app.app.label))
        }
        IconButton(onClick = { onDown?.invoke() }, enabled = onDown != null, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.folder_move_down, app.app.label))
        }
        IconButton(onClick = onTakeOut, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Close, stringResource(R.string.folder_take_out, app.app.label))
        }
    }
}
