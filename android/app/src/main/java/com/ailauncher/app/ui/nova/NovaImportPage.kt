package com.ailauncher.app.ui.nova

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.nova.NovaPlan
import com.ailauncher.app.domain.home.nova.NovaSkip
import com.ailauncher.app.ui.screens.SectionLabel

private const val MAX_NAMES = 30

/** Read out by a screen reader when it appears, since the button that led to it is gone. */
private val Spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

/** v20: Settings → Backup → Import from Nova: pick the file, look at it, add it as a new layout. */
@Composable
fun NovaImportPage(
    viewModel: NovaImportViewModel = hiltViewModel(),
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var noPicker by remember { mutableStateOf(false) }
    // The user may go and make this the home app, and come back.
    var canPin by remember { mutableStateOf(true) }
    LifecycleResumeEffect(viewModel) {
        canPin = viewModel.canPin()
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
            if (file != null) viewModel.open(file, mirror = rtl)
        }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (val shown = state) {
            is NovaImportState.Start -> {
                item { Text(stringResource(R.string.nova_intro_make)) }
                item { Text(stringResource(R.string.nova_intro_pick)) }
                if (!canPin) item { Hint(R.string.nova_not_home_app) }
                item {
                    Button(
                        onClick = {
                            try {
                                noPicker = false
                                // Any type: ".novabackup" has no type of its own.
                                picker.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                noPicker = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.nova_pick))
                    }
                }
                val error = if (noPicker) R.string.nova_error_picker else shown.error
                if (error != null) item { Text(stringResource(error), Spoken, color = MaterialTheme.colorScheme.error) }
            }

            NovaImportState.Reading -> {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(R.string.nova_reading), Spoken)
                    }
                }
                item { OutlinedButton(viewModel::startOver) { Text(stringResource(R.string.action_cancel)) } }
            }

            is NovaImportState.Preview -> {
                preview(shown, viewModel)
            }

            is NovaImportState.Done -> {
                item { Text(stringResource(R.string.nova_done, shown.added.name), Spoken, style = MaterialTheme.typography.titleMedium) }
                item { Text(stringResource(R.string.nova_done_back, stringResource(R.string.layouts_title))) }
                if (shown.hasWidgets) item { Text(stringResource(R.string.nova_done_widgets)) }
                if (shown.added.screensKept) item { Text(stringResource(R.string.screens_kept)) }
                if (shown.added.lostShortcuts > 0) {
                    item { Text(stringResource(R.string.nova_done_shortcuts, shown.added.lostShortcuts)) }
                }
                if (shown.isChanged) {
                    item { Text(stringResource(R.string.nova_undo_over, stringResource(R.string.layouts_title)), Spoken) }
                } else if (shown.isLocked) {
                    item { Locked() }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.startOver()
                                onDone()
                            },
                        ) { Text(stringResource(R.string.nova_finish)) }
                        if (!shown.isChanged) {
                            TextButton(viewModel::undo, enabled = !shown.isLocked) { Text(stringResource(R.string.nova_undo)) }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.preview(
    shown: NovaImportState.Preview,
    viewModel: NovaImportViewModel,
) {
    val plan = shown.plan
    item { Text(stringResource(R.string.nova_ready), Spoken) }
    item { NovaPreview(plan.layout, shown.phone.apps) }
    item {
        // The picture says nothing about its sides to a screen reader, so the button does.
        val sides = stringResource(if (shown.mirror) R.string.nova_sides_turned else R.string.nova_sides_same)
        OutlinedButton(viewModel::swapSides, Modifier.semantics { stateDescription = sides }, enabled = !shown.isAdding) {
            Icon(Icons.Rounded.SwapHoriz, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.nova_swap))
        }
    }
    item { Hint(R.string.nova_swap_hint) }
    item { SectionLabel(stringResource(R.string.nova_what_comes)) }
    counts(plan).forEach { (text, count) -> item { Text(stringResource(text, count)) } }
    if (plan.report.leftOut.isNotEmpty()) {
        item { SectionLabel(stringResource(R.string.nova_what_stays)) }
        plan.report.leftOut.entries.sortedBy { it.key }.forEach { (reason, count) ->
            item { Text(stringResource(textOf(reason), count)) }
            if (reason == NovaSkip.NOT_INSTALLED) {
                val names = plan.report.missingApps
                item {
                    val more = if (names.size > MAX_NAMES) " …" else ""
                    Text(
                        names.take(MAX_NAMES).joinToString() + more,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item { Hint(R.string.nova_present_stays) }
    if (shown.isLocked) item { Locked() }
    item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(viewModel::add, enabled = !shown.isAdding && !shown.isLocked) { Text(stringResource(R.string.nova_add)) }
            TextButton(viewModel::startOver, enabled = !shown.isAdding) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

/** What the new layout has, without the lines that would say zero. */
private fun counts(plan: NovaPlan): List<Pair<Int, Int>> =
    with(plan.report) {
        listOf(
            R.string.nova_count_apps to apps,
            R.string.nova_count_folders to folders,
            R.string.nova_count_widgets to widgets,
            R.string.nova_count_shortcuts to shortcuts,
            R.string.nova_count_moved to moved,
            R.string.nova_count_names to plan.names.size,
            R.string.nova_count_pages to plan.newPages.size,
        ).filter { it.second > 0 }
    }

@StringRes
private fun textOf(reason: NovaSkip): Int =
    when (reason) {
        NovaSkip.NOT_INSTALLED -> R.string.nova_skip_not_installed
        NovaSkip.HIDDEN -> R.string.nova_skip_hidden
        NovaSkip.OTHER_PROFILE -> R.string.nova_skip_profile
        NovaSkip.LINK -> R.string.nova_skip_link
        NovaSkip.NOVA_ACTION -> R.string.nova_skip_nova
        NovaSkip.WIDGET -> R.string.nova_skip_widget
        NovaSkip.SHORTCUT -> R.string.nova_skip_shortcut
        NovaSkip.FOLDER -> R.string.nova_skip_folder
        NovaSkip.TWICE_IN_FOLDER -> R.string.nova_skip_twice
        NovaSkip.NO_ROOM -> R.string.nova_skip_no_room
        NovaSkip.UNKNOWN -> R.string.nova_skip_unknown
    }

@Composable
private fun Locked() = Text(stringResource(R.string.pin_locked), Spoken, color = MaterialTheme.colorScheme.error)

@Composable
private fun Hint(
    @StringRes text: Int,
) = Text(
    stringResource(text),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
