package com.ailauncher.app.ui.drawer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.drawer.DrawerFolder
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.add
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.drawer.deleteFolder
import com.ailauncher.app.domain.drawer.editFolder
import com.ailauncher.app.domain.drawer.move
import com.ailauncher.app.domain.drawer.takeOut
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.home.AddAppsDialog
import com.ailauncher.app.ui.home.FolderDialog
import com.ailauncher.app.ui.home.HomeApps
import com.ailauncher.app.ui.screens.FolderSummary

/** The folder's apps as they can be shown now, in its order; hidden and paused ones are left out. */
internal fun HomeApps.inFolder(folder: DrawerFolder) = folderEntries(HomeContent.Folder(folder.name, folder.apps))

/** v20: one of the user's own folders. It opens in a dialog like the ones on the home screen. */
@Composable
fun DrawerFolderCard(
    folder: DrawerFolder,
    apps: List<RankedApp>,
    iconSizeDp: Int,
    fontSizeSp: Int,
    font: LauncherFont,
    editable: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onOpen: () -> Unit,
    onMove: (by: Int) -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onOpen),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            FolderSummary(folder.name, apps, iconSizeDp, fontSizeSp, font) {
                if (editable) {
                    MenuButton(
                        Icons.Rounded.MoreVert,
                        stringResource(R.string.drawer_folder_options, folder.name),
                        Modifier.size(32.dp),
                    ) { close ->
                        if (!isFirst) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.drawer_folder_move_earlier, folder.name)) }, onClick = {
                                close()
                                onMove(-1)
                            })
                        }
                        if (!isLast) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.drawer_folder_move_later, folder.name)) }, onClick = {
                                close()
                                onMove(1)
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.drawer_folder_delete)) }, onClick = {
                            close()
                            onDelete()
                        })
                    }
                }
            }
        }
    }
}

/** Which of the folder dialogs is open. */
@Stable
class DrawerFolderDialogsState {
    var opened by mutableStateOf<Long?>(null)
    var deleting by mutableStateOf<Long?>(null)
    var naming by mutableStateOf(false)

    /** The name of a folder that waits for its first apps. */
    internal var named by mutableStateOf<String?>(null)
    internal var addingTo by mutableStateOf<Long?>(null)

    fun closeAll() {
        opened = null
        deleting = null
        naming = false
        named = null
        addingTo = null
    }
}

/** v20: making, opening, editing and deleting the user's folders. [item] draws an app of an open one. */
@Composable
fun DrawerFolderDialogs(
    state: DrawerFolderDialogsState,
    drawer: DrawerSettings,
    rankedApps: List<RankedApp>,
    homeApps: HomeApps,
    editable: Boolean,
    onEdit: ((DrawerSettings) -> DrawerSettings) -> Unit,
    item: @Composable (RankedApp) -> Unit,
) {
    drawer.folders.firstOrNull { it.id == state.opened }?.let { folder ->
        fun edit(change: (DrawerFolder) -> DrawerFolder) = onEdit { it.editFolder(folder.id, change) }
        FolderDialog(
            name = folder.name,
            entries = homeApps.inFolder(folder),
            editable = editable,
            onRename = { name -> edit { it.copy(name = name) } },
            onMove = { app, beside -> edit { it.move(app, beside) } },
            onTakeOut = { app -> edit { it.takeOut(app) } },
            onAddApps = { state.addingTo = folder.id },
            onDismiss = { state.opened = null },
            item = item,
        )
    }
    if (state.naming) {
        NameDialog(
            onDismiss = { state.naming = false },
            onNamed = {
                state.naming = false
                state.named = it
            },
        )
    }
    state.named?.let { name ->
        AddAppsDialog(rankedApps, onDismiss = { state.named = null }) { apps -> onEdit { it.createFolder(name, apps) } }
    }
    // After the open folder, so that it is drawn over it.
    state.addingTo?.let { id ->
        AddAppsDialog(
            rankedApps,
            onDismiss = { state.addingTo = null },
        ) { apps -> onEdit { it.editFolder(id) { folder -> folder.add(apps) } } }
    }
    drawer.folders.firstOrNull { it.id == state.deleting }?.let { folder ->
        AlertDialog(
            onDismissRequest = { state.deleting = null },
            title = { Text(stringResource(R.string.drawer_folder_delete)) },
            text = { Text(stringResource(R.string.drawer_folder_delete_body, folder.name)) },
            confirmButton = {
                TextButton(onClick = {
                    state.deleting = null
                    onEdit { it.deleteFolder(folder.id) }
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = { TextButton(onClick = { state.deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun NameDialog(
    onDismiss: () -> Unit,
    onNamed: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val fallback = stringResource(R.string.folder_default_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_new_folder)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.folder_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onNamed(name.trim().ifEmpty { fallback }) }) { Text(stringResource(R.string.add_apps)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
