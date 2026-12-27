package com.ailauncher.app.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.FolderGroup
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.SuggestionCandidate
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.suggestFolders
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.sortKey
import com.ailauncher.app.ui.LocalIconCache

internal val FolderGroup.label: Int
    get() =
        when (this) {
            FolderGroup.COMMUNICATION -> R.string.folder_group_communication
            FolderGroup.MONEY -> R.string.folder_group_money
            FolderGroup.TRANSPORT -> R.string.folder_group_transport
            FolderGroup.SECURITY -> R.string.folder_group_security
            FolderGroup.SMART_HOME -> R.string.folder_group_smart_home
            FolderGroup.HEALTH -> R.string.folder_group_health
            FolderGroup.SHOPPING -> R.string.folder_group_shopping
            FolderGroup.ENTERTAINMENT -> R.string.folder_group_entertainment
            FolderGroup.GAMES -> R.string.folder_group_games
            FolderGroup.AI_CREATIVE -> R.string.folder_group_ai_creative
            FolderGroup.WORK -> R.string.folder_group_work
            FolderGroup.TOOLS -> R.string.folder_group_tools
        }

/**
 * A preview of the folders that would be made: names can be changed, and folders or single
 * apps unticked, before anything is put on the home screen.
 */
@Composable
fun FolderSuggestionsDialog(
    apps: List<RankedApp>,
    taken: Set<AppRef>,
    onDismiss: () -> Unit,
    onCreate: (List<HomeContent.Folder>) -> Unit,
) {
    val resources = LocalResources.current
    val byRef = remember(apps) { apps.filter { it.app.profile != AppProfile.PRIVATE }.associateBy { it.app.ref } }
    // Worked out once, when the dialog opens, so edits aren't lost as the app list reorders.
    val suggestions =
        remember {
            suggestFolders(
                byRef.values
                    .sortedBy { it.app.label.sortKey() }
                    .map { SuggestionCandidate(it.app.ref, it.app.category) },
                taken,
            )
        }
    val names = remember { suggestions.associate { it.group to mutableStateOf(resources.getString(it.group.label)) } }
    val skippedFolders = remember { mutableStateMapOf<FolderGroup, Boolean>() }
    val skippedApps = remember { mutableStateMapOf<AppRef, Boolean>() }
    val chosen =
        suggestions
            .filter { skippedFolders[it.group] != true }
            .mapNotNull { folder ->
                val kept = folder.apps.filter { skippedApps[it] != true }
                val name = names.getValue(folder.group).value.trim()
                if (kept.size < 2) null else HomeContent.Folder(name.ifEmpty { resources.getString(folder.group.label) }, kept)
            }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.suggest_folders)) },
        text = {
            if (suggestions.isEmpty()) {
                Text(stringResource(R.string.suggest_folders_none))
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    suggestions.forEach { folder ->
                        val included = skippedFolders[folder.group] != true
                        item(key = folder.group.name) {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = included, onCheckedChange = { skippedFolders[folder.group] = !it })
                                OutlinedTextField(
                                    value = names.getValue(folder.group).value,
                                    onValueChange = { names.getValue(folder.group).value = it },
                                    enabled = included,
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (included) {
                            folder.apps.forEach { ref ->
                                val app = byRef[ref] ?: return@forEach
                                item(key = "${folder.group.name}/${app.app.key}") {
                                    val kept = skippedApps[ref] != true
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { skippedApps[ref] = kept }
                                            .padding(start = 24.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(checked = kept, onCheckedChange = { skippedApps[ref] = !it })
                                        val icon = app.app.icon?.let { d -> LocalIconCache.current.getOrLoad(app.app.iconKey) { d } }
                                        if (icon != null) Image(icon, null, Modifier.size(28.dp))
                                        Text(app.app.label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen.isNotEmpty(),
                onClick = {
                    onCreate(chosen)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.suggest_folders_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
