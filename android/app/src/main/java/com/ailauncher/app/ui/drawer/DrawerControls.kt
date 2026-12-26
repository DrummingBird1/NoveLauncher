package com.ailauncher.app.ui.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.ailauncher.app.R
import com.ailauncher.app.domain.drawer.DrawerSort

/** v20: picks the order of the list of apps. */
@Composable
fun SortMenu(
    sort: DrawerSort,
    onSort: (DrawerSort) -> Unit,
) {
    MenuButton(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.drawer_sort)) { close ->
        DrawerSort.entries.forEach { option ->
            TickedItem(stringResource(option.displayNameRes), option == sort) {
                close()
                onSort(option)
            }
        }
    }
}

/** v20: above the folders: make one, and show or leave out the automatic ones. */
@Composable
fun FolderPageButtons(
    automaticFolders: Boolean,
    onAutomaticFolders: (Boolean) -> Unit,
    onNewFolder: () -> Unit,
) {
    IconButton(onClick = onNewFolder) {
        Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.drawer_new_folder), tint = MaterialTheme.colorScheme.primary)
    }
    MenuButton(Icons.Rounded.MoreVert, stringResource(R.string.drawer_folder_view)) { close ->
        TickedItem(stringResource(R.string.drawer_automatic_folders), automaticFolders) {
            close()
            onAutomaticFolders(!automaticFolders)
        }
    }
}

/** An icon that opens a menu; the items get a function that closes it. */
@Composable
internal fun MenuButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    items: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = modifier) { Icon(icon, label, tint = MaterialTheme.colorScheme.primary) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

@Composable
private fun TickedItem(
    text: String,
    ticked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        trailingIcon = { if (ticked) Icon(Icons.Rounded.Check, null) },
        modifier = Modifier.semantics { selected = ticked },
    )
}
