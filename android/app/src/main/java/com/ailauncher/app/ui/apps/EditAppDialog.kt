package com.ailauncher.app.ui.apps

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.ui.openOutside
import kotlinx.serialization.json.Json

/** v20: another name and icon for one app, everywhere in the launcher. The system keeps calling it by its own. */
@Composable
fun EditAppDialog(
    app: AppInfo,
    onDismiss: () -> Unit,
    viewModel: EditAppViewModel = hiltViewModel(),
) {
    // Saveable, all of it: while another app picks the picture, the launcher may lock or be closed by the system.
    var name by rememberSaveable { mutableStateOf(app.label) }
    // The look may have been saved for an activity the app no longer has; from here on it is for this one.
    var look by rememberSaveable(stateSaver = LookSaver) { mutableStateOf((app.look ?: AppLook(app.ref)).copy(app = app.ref)) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var unreadable by rememberSaveable { mutableStateOf(false) }

    val preview by produceState<ImageBitmap?>(null, look) { value = viewModel.preview(app, look) }
    val context = LocalContext.current
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked = it }
    LaunchedEffect(picked) {
        val uri = picked ?: return@LaunchedEffect
        val picture = viewModel.import(uri)
        unreadable = picture == null
        if (picture != null) look = look.withPicture(picture)
        picked = null
    }

    fun cancel() {
        viewModel.cancel()
        onDismiss()
    }

    if (choosing) {
        PackIconPicker(
            viewModel = viewModel,
            startPack = look.iconPack,
            onDismiss = { choosing = false },
            onPick = { pack, icon ->
                look = look.withPackIcon(pack, icon)
                unreadable = false
                choosing = false
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = ::cancel,
        title = { Text(stringResource(R.string.app_look_title)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp)) {
                    preview?.let { Image(it, null, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))) }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.app_look_from_pack)) }
                TextButton(
                    enabled = picked == null,
                    onClick = {
                        context.openOutside(pickPicture, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) { Text(stringResource(R.string.app_look_from_picture)) }
                if (look.hasIcon) {
                    TextButton(onClick = { look = look.withOriginalIcon() }) { Text(stringResource(R.string.app_look_original_icon)) }
                }
                // Always there, with or without words in it: a screen reader reads a change, not a line that is new.
                Text(
                    if (unreadable) stringResource(R.string.app_look_picture_failed) else "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.app_look_name)) },
                    placeholder = { Text(app.originalLabel) },
                    supportingText = {
                        if (name != app.originalLabel) Text(stringResource(R.string.app_look_original_name, app.originalLabel))
                    },
                    trailingIcon = {
                        if (name != app.originalLabel) {
                            IconButton(onClick = { name = app.originalLabel }) {
                                Icon(Icons.Rounded.Restore, stringResource(R.string.app_look_restore_name))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = picked == null,
                onClick = {
                    viewModel.save(app, look.named(name, app.originalLabel))
                    onDismiss()
                },
            ) { Text(stringResource(R.string.app_look_save)) }
        },
        dismissButton = { TextButton(onClick = ::cancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private val LookSaver =
    Saver<AppLook, String>(
        save = { Json.encodeToString(AppLook.serializer(), it) },
        restore = { Json.decodeFromString(AppLook.serializer(), it) },
    )
