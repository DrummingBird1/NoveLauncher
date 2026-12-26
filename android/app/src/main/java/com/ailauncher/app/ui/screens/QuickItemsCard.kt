package com.ailauncher.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ailauncher.app.R

/** Quick tasks and notes, shown inside the (optionally PIN-locked) Personal Zone. */
@Composable
fun QuickItemsCard(
    modifier: Modifier = Modifier,
    viewModel: QuickItemsViewModel = hiltViewModel(),
) {
    val tasks by viewModel.tasks.collectAsState()
    val notes by viewModel.notes.collectAsState()
    var showTasks by rememberSaveable { mutableStateOf(true) }

    fun submit() {
        if (showTasks) viewModel.addTask(viewModel.draft) else viewModel.addNote(viewModel.draft)
        viewModel.draft = ""
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = showTasks,
                    onClick = { showTasks = true },
                    label = { Text(stringResource(R.string.quick_tab_tasks)) },
                )
                FilterChip(
                    selected = !showTasks,
                    onClick = { showTasks = false },
                    label = { Text(stringResource(R.string.quick_tab_notes)) },
                )
                Spacer(Modifier.weight(1f))
                if (showTasks && tasks.any { it.done }) {
                    TextButton(onClick = viewModel::clearDoneTasks) { Text(stringResource(R.string.quick_clear_done)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = viewModel.draft,
                    onValueChange = { viewModel.draft = it },
                    placeholder = {
                        Text(stringResource(if (showTasks) R.string.quick_hint_task else R.string.quick_hint_note))
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = ::submit, enabled = viewModel.draft.isNotBlank()) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.quick_add))
                }
            }
            val isEmpty = if (showTasks) tasks.isEmpty() else notes.isEmpty()
            if (isEmpty) {
                Text(
                    stringResource(if (showTasks) R.string.quick_empty_tasks else R.string.quick_empty_notes),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    if (showTasks) {
                        items(tasks, key = { it.id }) { task ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = task.done, onCheckedChange = { viewModel.setTaskDone(task.id, it) })
                                Text(
                                    task.text,
                                    modifier = Modifier.weight(1f),
                                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                                    color =
                                        if (task.done) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                )
                                DeleteButton { viewModel.deleteTask(task.id) }
                            }
                        }
                    } else {
                        items(notes, key = { it.id }) { note ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    note.text,
                                    modifier = Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 4.dp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                DeleteButton { viewModel.deleteNote(note.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Rounded.Close, stringResource(R.string.quick_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
