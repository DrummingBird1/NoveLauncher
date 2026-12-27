package com.ailauncher.app.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.sortKey
import com.ailauncher.app.domain.search.searchScore
import com.ailauncher.app.ui.LocalIconCache

/** The bar over the grid while editing. */
@Composable
fun EditBar(
    missingBlocks: List<HomeBlock>,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onAddApps: () -> Unit,
    onSuggestFolders: () -> Unit,
    onAddWidget: () -> Unit,
    onAddBlock: (HomeBlock) -> Unit,
    onGridSize: () -> Unit,
    onLayouts: () -> Unit,
    onDone: () -> Unit,
    // v20: which layout this is, when not every screen shows the same one.
    editingName: String? = null,
) {
    var adding by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }

    @Composable
    fun Entry(
        label: Int,
        action: () -> Unit,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(label)) },
            onClick = {
                adding = false
                showMore = false
                action()
            },
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.quick_add))
            }
            DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                Entry(R.string.add_apps, onAddApps)
                Entry(R.string.suggest_folders, onSuggestFolders)
                Entry(R.string.action_widgets, onAddWidget)
                missingBlocks.forEach { block -> Entry(block.label) { onAddBlock(block) } }
            }
        }
        if (editingName == null) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                stringResource(R.string.layout_editing, editingName),
                Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                // The bar sits on the wallpaper's shade, where the default colour can't be read.
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.edit_undo))
        }
        Box {
            IconButton(onClick = { showMore = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.edit_more)) }
            DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                Entry(R.string.grid_size, onGridSize)
                Entry(R.string.layouts_title, onLayouts)
            }
        }
        Button(onClick = onDone) { Text(stringResource(R.string.edit_done)) }
    }
}

internal val HomeBlock.label: Int
    get() =
        when (this) {
            HomeBlock.CLOCK -> R.string.block_clock
            HomeBlock.SEARCH -> R.string.action_search
            HomeBlock.SUGGESTIONS -> R.string.recommended_now
            HomeBlock.BATTERY -> R.string.block_battery
            HomeBlock.MUSIC -> R.string.block_music
            HomeBlock.WEATHER -> R.string.block_weather
            HomeBlock.AGENDA -> R.string.block_agenda
        }

/** Tick several apps and put them on the home screen at once. Private Space apps are left out. */
@Composable
fun AddAppsDialog(
    apps: List<RankedApp>,
    onDismiss: () -> Unit,
    onAdd: (List<AppRef>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptyList<AppRef>()) }
    val sorted =
        remember(apps) {
            apps.filter { it.app.profile != AppProfile.PRIVATE }.sortedBy { it.app.label.sortKey() }
        }
    // Best match first: a loose sound-alike must not sit above the name that was typed.
    val shown =
        remember(sorted, query) {
            if (query.isBlank()) {
                sorted
            } else {
                sorted
                    .map { it to it.app.searchScore(query) }
                    .filter { it.second > 0 }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_apps)) },
        text = {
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
                LazyColumn(Modifier.heightIn(max = 360.dp), list) {
                    items(shown, key = { it.app.key }) { app ->
                        val ref = app.app.ref
                        val toggle = { chosen = if (ref in chosen) chosen - ref else chosen + ref }
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = toggle).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(checked = ref in chosen, onCheckedChange = { toggle() })
                            val icon = app.app.icon?.let { d -> LocalIconCache.current.getOrLoad(app.app.iconKey) { d } }
                            if (icon != null) Image(icon, null, Modifier.size(32.dp))
                            Text(app.app.label, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen.isNotEmpty(),
                onClick = {
                    onAdd(chosen)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.quick_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun GridSizeDialog(
    columns: Int,
    rows: Int,
    onDismiss: () -> Unit,
    onApply: (columns: Int, rows: Int) -> Unit,
) {
    var newColumns by remember { mutableIntStateOf(columns) }
    var newRows by remember { mutableIntStateOf(rows) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.grid_size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Stepper(R.string.appearance_columns, newColumns, HomeLayout.MIN_COLUMNS..HomeLayout.MAX_COLUMNS) { newColumns = it }
                Stepper(R.string.grid_rows, newRows, HomeLayout.MIN_ROWS..HomeLayout.MAX_ROWS) { newRows = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onApply(newColumns, newRows)
                onDismiss()
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Stepper(
    label: Int,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val name = stringResource(label)
        Text(name, Modifier.weight(1f))
        IconButton(onClick = { onChange(value - 1) }, enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, "$name −")
        }
        Text("$value", Modifier.width(28.dp))
        IconButton(onClick = { onChange(value + 1) }, enabled = value < range.last) {
            Icon(Icons.Rounded.Add, "$name +")
        }
    }
}
