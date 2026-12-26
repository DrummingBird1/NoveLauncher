package com.ailauncher.app.ui.apps

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ailauncher.app.R
import com.ailauncher.app.data.iconpack.IconPackInfo
import com.ailauncher.app.domain.search.iconTitle
import com.ailauncher.app.domain.search.searchIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** v20: every icon of every installed icon pack, with a search over their names. */
@Composable
internal fun PackIconPicker(
    viewModel: EditAppViewModel,
    startPack: String,
    onDismiss: () -> Unit,
    onPick: (pack: String, icon: String) -> Unit,
) {
    val packs by produceState<List<IconPackInfo>?>(null) { value = viewModel.packs() }
    var chosenPack by remember { mutableStateOf(startPack) }
    val pack = packs?.let { all -> all.firstOrNull { it.packageName == chosenPack } ?: all.firstOrNull() }?.packageName
    var query by remember { mutableStateOf("") }
    val icons by produceState<List<String>?>(null, pack) {
        value = null
        if (pack != null) value = viewModel.icons(pack)
    }
    val shown by produceState<List<String>?>(null, icons, query) {
        value = icons?.let { all -> withContext(Dispatchers.Default) { searchIcons(all, query) } }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.app_look_choose_icon),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) }
                }
                if (packs?.isEmpty() == true) {
                    Text(stringResource(R.string.icon_packs_empty_title))
                    Text(stringResource(R.string.app_look_no_packs_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@Column
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(packs.orEmpty(), key = { it.packageName }) {
                        FilterChip(selected = it.packageName == pack, onClick = { chosenPack = it.packageName }, label = { Text(it.label) })
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.action_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val names = shown
                when {
                    pack == null || names == null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }

                    names.isEmpty() -> {
                        Text(stringResource(R.string.app_look_no_icons), Modifier.padding(vertical = 24.dp))
                    }

                    else -> {
                        // Cells are keyed, so the grid would otherwise stay where the old first icon went.
                        val grid = rememberLazyGridState()
                        LaunchedEffect(pack, query) { grid.scrollToItem(0) }
                        LazyVerticalGrid(GridCells.Adaptive(68.dp), Modifier.fillMaxSize(), grid) {
                            items(names, key = { it }) { name -> PackIcon(viewModel, pack, name) { onPick(pack, name) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackIcon(
    viewModel: EditAppViewModel,
    pack: String,
    name: String,
    onClick: () -> Unit,
) {
    val icon by produceState<ImageBitmap?>(null, pack, name) { value = viewModel.icon(pack, name) }
    Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
        icon?.let {
            Image(it, iconTitle(name), Modifier.clickable(role = Role.Button, onClick = onClick).padding(8.dp).size(52.dp))
        }
    }
}
