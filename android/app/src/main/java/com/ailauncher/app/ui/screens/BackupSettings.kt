package com.ailauncher.app.ui.screens

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ailauncher.app.R
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.backup.DriveAuth
import com.ailauncher.app.data.backup.DriveClient
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.PortableBackupCrypto
import kotlinx.coroutines.launch

/**
 * v9: extracted from SettingsActivity.kt. BACKUP SettingsPage — destinations,
 * automatic backup, NAS config (address + path + credentials), restore list.
 */
@Composable
fun BackupSection(
    backup: BackupSettings,
    backupManager: BackupManager,
    onNovaImport: () -> Unit = {},
    // A backup with a password holds every lock code and the notes behind the Personal Zone's PIN, so
    // whoever makes one has to know them.
    beforeFullBackup: (action: () -> Unit) -> Unit = { it() },
    onUpdate: ((BackupSettings) -> BackupSettings) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    var status by remember { mutableStateOf<String?>(null) }
    val backingUpText = stringResource(R.string.backup_status_in_progress)
    val restoredText = stringResource(R.string.restore_success)
    val setLocksAgainText = stringResource(R.string.restore_set_locks_again)
    val badFileText = stringResource(R.string.restore_error_file)
    val notesLeftOutText = stringResource(R.string.backup_notes_left_out)
    val notesNotInBackupText = stringResource(R.string.restore_notes_left_out)
    val zoneNotInBackupText = stringResource(R.string.restore_zone_apps_left_out)
    val autoBackupOffText = stringResource(R.string.restore_auto_backup_off)

    // Not persisted (not part of BackupSettings) — entered fresh per action, same
    // as any password prompt. Blank = today's plain-JSON behavior, unchanged.
    var backupPassword by remember { mutableStateOf("") }

    // Drive needs Google Play services (Huawei phones have none), so it's hidden
    // without them — connect, backup and restore alike (Pitfall #41).
    val playServices = remember { backupManager.isDriveAvailable() }

    // OneDrive/Box are declared in BackupDestination but backupManager.backup() always
    // returns an error for them until Microsoft/Box OAuth is wired up — don't offer an
    // option that can never succeed. Same for Drive without Play services, and for
    // Downloads before Android 10 (a chosen file works everywhere).
    val availableDestinations =
        BackupDestination.entries.filter {
            when (it) {
                BackupDestination.LOCAL -> BackupManager.canUseDownloads
                BackupDestination.NAS -> true
                BackupDestination.GOOGLE_DRIVE -> playServices
                BackupDestination.ONEDRIVE, BackupDestination.BOX -> false
            }
        }

    val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()) }

    // v10: Google Drive connection. Previously there was no way to connect an
    // account at all — see DriveAuth's kdoc.
    var driveEmail by remember { mutableStateOf(DriveAuth.connectedEmail(context)) }
    val driveConsentLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { res ->
            if (res.resultCode == Activity.RESULT_OK) {
                try {
                    driveEmail = DriveAuth.onAuthorized(context, DriveAuth.resultFromIntent(context, res.data))
                } catch (e: Exception) {
                    status = resources.getString(R.string.drive_connect_failed, e.message ?: "")
                }
            }
        }

    fun connectDrive() {
        DriveAuth
            .client(context)
            .authorize(DriveAuth.request(context))
            .addOnSuccessListener { r ->
                val pending = r.pendingIntent
                if (r.hasResolution() && pending != null) {
                    driveConsentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    driveEmail = DriveAuth.onAuthorized(context, r)
                }
            }.addOnFailureListener { e -> status = resources.getString(R.string.drive_connect_failed, e.message ?: "") }
    }

    var working by remember { mutableStateOf(false) }

    fun runBackup(save: suspend () -> BackupManager.BackupResult) {
        if (working) return
        working = true
        status = backingUpText
        scope.launch {
            status =
                when (val result = save()) {
                    is BackupManager.BackupResult.Success -> {
                        val saved = resources.getString(R.string.backup_status_success, result.path)
                        if (result.notesLeftOut) "$saved\n$notesLeftOutText" else saved
                    }

                    is BackupManager.BackupResult.Error -> {
                        resources.getString(R.string.backup_status_error, result.message)
                    }
                }
            working = false
        }
    }

    fun whenAllowed(action: () -> Unit) = if (backupPassword.isEmpty()) action() else beforeFullBackup(action)

    // The file picker can outlive this screen (rotation, the launcher lock), and the password is
    // never written to the saved state. Then the file must not quietly come out unencrypted.
    var fileNeedsPassword by rememberSaveable { mutableStateOf(false) }
    val saveError = stringResource(R.string.backup_error_save)
    val passwordAgainText = stringResource(R.string.backup_error_password_again)
    val saveToFile =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
            when {
                file == null -> {
                    Unit
                }

                fileNeedsPassword && backupPassword.isEmpty() -> {
                    status = resources.getString(R.string.backup_status_error, passwordAgainText)
                }

                else -> {
                    runBackup { backupManager.backupTo(file, backupPassword) }
                }
            }
        }

    // The end of a restore is shown in a dialog: it changes the length of this very page, so a
    // line of text in it is easily out of view.
    var restoreResult by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf(false) }

    // Only a backup that fails by itself posts a notification, so this is asked for when one is
    // scheduled. Whatever the answer is, the backup runs; without it a failure only shows on this page.
    val mayNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val askToNotify = { if (context.mustAskToNotify()) mayNotify.launch(POST_NOTIFICATIONS) }

    fun closeRestoreResult() {
        restoreResult = null
        // The restored settings may have brought a schedule along.
        if (restored && backup.activeSchedule != BackupSchedule.MANUAL) askToNotify()
        restored = false
    }
    var downloading by remember { mutableStateOf(false) }
    // null = not fetched yet. Fetched on demand: it's a network call.
    var driveBackups by remember { mutableStateOf<List<DriveClient.DriveFile>?>(null) }
    var driveLoading by remember { mutableStateOf(false) }
    // A downloaded PortableBackupCrypto envelope waiting for its password.
    var encryptedPending by remember { mutableStateOf<String?>(null) }
    var encryptedWrongPassword by remember { mutableStateOf(false) }
    val downloadingText = stringResource(R.string.restore_downloading)

    fun loadDriveBackups() {
        scope.launch {
            driveLoading = true
            when (val r = backupManager.listDriveBackups()) {
                is BackupManager.DriveResult.Success -> driveBackups = r.value
                is BackupManager.DriveResult.Error -> restoreResult = resources.getString(R.string.backup_status_error, r.message)
            }
            driveLoading = false
        }
    }

    // An encrypted backup is tried with the Encryption section's password first
    // (same as local restore); if that's blank or wrong, the dialog asks for it.
    fun restoreContent(
        content: String,
        password: String,
    ) {
        scope.launch {
            val encrypted = PortableBackupCrypto.isEncrypted(content)
            if (encrypted && password.isEmpty()) {
                encryptedWrongPassword = false
                encryptedPending = content
                return@launch
            }
            val result = backupManager.restoreFromJson(content, password)
            encryptedWrongPassword = result.settings == ImportResult.WRONG_PASSWORD
            encryptedPending = content.takeIf { encryptedWrongPassword }
            restored = result.settings.isRestored
            val message =
                when (result.settings) {
                    ImportResult.OK -> restoredText
                    ImportResult.OK_SET_LOCKS_AGAIN -> setLocksAgainText
                    ImportResult.OK_LOCKS_UNREADABLE -> resources.getString(R.string.restore_locks_unreadable)
                    ImportResult.WRONG_PASSWORD -> null
                    ImportResult.INVALID -> resources.getString(R.string.backup_status_error, badFileText)
                }
            restoreResult =
                message?.let {
                    listOfNotNull(
                        it,
                        zoneNotInBackupText.takeIf { result.zoneAppsLeftOut },
                        notesNotInBackupText.takeIf { result.notesLeftOut },
                        autoBackupOffText.takeIf { result.autoBackupOff },
                    ).joinToString("\n\n")
                }
        }
    }

    fun restoreFromFile(file: Uri) {
        scope.launch {
            val content = backupManager.read(file)
            if (content == null) {
                restoreResult = resources.getString(R.string.backup_status_error, badFileText)
            } else {
                restoreContent(content, backupPassword)
            }
        }
    }

    val chooseFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let(::restoreFromFile) }

    fun restoreFromDrive(file: DriveClient.DriveFile) {
        scope.launch {
            downloading = true
            when (val r = backupManager.downloadDriveBackup(file)) {
                is BackupManager.DriveResult.Success -> restoreContent(r.value, backupPassword)
                is BackupManager.DriveResult.Error -> restoreResult = resources.getString(R.string.backup_status_error, r.message)
            }
            downloading = false
        }
    }

    restoreResult?.let { message ->
        AlertDialog(
            onDismissRequest = ::closeRestoreResult,
            title = { Text(stringResource(R.string.section_restore)) },
            text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = ::closeRestoreResult) { Text(stringResource(R.string.action_ok)) } },
        )
    }

    encryptedPending?.let { content ->
        RestorePasswordDialog(
            wrongPassword = encryptedWrongPassword,
            onDismiss = { encryptedPending = null },
            onConfirm = { restoreContent(content, it) },
        )
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionLabel(stringResource(R.string.settings_backup)) }
        if (backup.lastBackupTimestamp > 0L) {
            item {
                Text(
                    stringResource(
                        if (backup.lastBackupSuccess) R.string.backup_last_run_success else R.string.backup_last_run_failed,
                        dateFormat.format(java.util.Date(backup.lastBackupTimestamp)),
                    ),
                    fontSize = 12.sp,
                    color = if (backup.lastBackupSuccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
        }
        items(availableDestinations) { dest ->
            BackupCard(
                when (dest) {
                    BackupDestination.LOCAL -> Icons.Rounded.PhoneAndroid
                    BackupDestination.NAS -> Icons.Rounded.Dns
                    else -> Icons.Rounded.Cloud
                },
                stringResource(dest.displayNameRes),
            ) {
                whenAllowed {
                    runBackup {
                        backupManager.backup(dest, backupPassword).also {
                            // A fetched Drive list no longer has the newest backup.
                            if (dest == BackupDestination.GOOGLE_DRIVE) driveBackups = null
                        }
                    }
                }
            }
        }
        item {
            BackupCard(Icons.Rounded.Save, stringResource(R.string.backup_to_file)) {
                whenAllowed {
                    fileNeedsPassword = backupPassword.isNotEmpty()
                    try {
                        saveToFile.launch(backupManager.newFileName())
                    } catch (_: ActivityNotFoundException) {
                        status = resources.getString(R.string.backup_status_error, saveError)
                    }
                }
            }
        }
        if (status != null) item { Text(status!!, fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary) }

        if (playServices) {
            item { SectionLabel(stringResource(R.string.drive_section_title)) }
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        val email = driveEmail
                        if (email != null) {
                            Text(stringResource(R.string.drive_connected_as, email), color = MaterialTheme.colorScheme.onSurface)
                            TextButton(onClick = {
                                DriveAuth.disconnect(context)
                                driveEmail = null
                                driveBackups = null
                            }) {
                                Text(stringResource(R.string.drive_disconnect), color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Button(onClick = { connectDrive() }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Cloud, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.drive_connect))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.drive_scope_note),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item { SectionLabel(stringResource(R.string.backup_encryption_section)) }
        item {
            OutlinedTextField(
                value = backupPassword,
                onValueChange = { backupPassword = it },
                label = { Text(stringResource(R.string.backup_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                supportingText = { Text(stringResource(R.string.backup_password_hint), fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }

        item { SectionLabel(stringResource(R.string.backup_auto_section)) }
        item {
            AutomaticBackup(backup, availableDestinations, askToNotify, onUpdate)
        }

        item { SectionLabel("NAS") }
        item {
            StoredTextField(backup.nasAddress, stringResource(R.string.nas_address_label)) { v -> onUpdate { it.copy(nasAddress = v) } }
        }
        item {
            StoredTextField(backup.nasPath, stringResource(R.string.nas_path_label)) { v -> onUpdate { it.copy(nasPath = v) } }
        }
        item {
            StoredTextField(backup.nasUsername, stringResource(R.string.backup_nas_username_label)) { v ->
                onUpdate { it.copy(nasUsername = v) }
            }
        }
        item {
            StoredTextField(backup.nasPassword, stringResource(R.string.backup_nas_password_label), secret = true) { v ->
                onUpdate { it.copy(nasPassword = v) }
            }
        }

        item { SectionLabel(stringResource(R.string.backup_local_retention_section)) }
        item {
            val keepLabel =
                if (backup.maxLocalBackupsToKeep <= 0) {
                    stringResource(R.string.backup_retention_unlimited)
                } else {
                    stringResource(R.string.backup_retention_count, backup.maxLocalBackupsToKeep)
                }
            SliderSetting(
                stringResource(R.string.backup_retention_label),
                backup.maxLocalBackupsToKeep.toFloat(),
                0f..30f,
                keepLabel,
                steps = 29,
            ) { keep -> onUpdate { it.copy(maxLocalBackupsToKeep = keep.toInt()) } }
        }

        item { SectionLabel(stringResource(R.string.section_restore)) }
        val driveRestore = playServices && driveEmail != null
        if (driveRestore) {
            item { Text(stringResource(R.string.backup_dest_local), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        item {
            val files = remember(backup.lastBackupTimestamp) { backupManager.listLocalBackups() }
            if (files.isEmpty()) {
                Text(stringResource(R.string.no_backups), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    files.take(5).forEach { file -> RestoreFileCard(file.displayName) { restoreFromFile(file.uri) } }
                }
            }
        }
        item {
            // Any type: file managers and messengers rarely keep "application/json".
            OutlinedButton(
                onClick = {
                    try {
                        chooseFile.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        restoreResult = resources.getString(R.string.backup_status_error, badFileText)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.FolderOpen, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.restore_from_file))
            }
        }
        item {
            SettingsMenuItem(
                Icons.Rounded.Home,
                stringResource(R.string.nova_title),
                stringResource(R.string.nova_subtitle),
                onNovaImport,
            )
        }
        if (driveRestore) {
            item {
                Text(
                    stringResource(R.string.backup_dest_google_drive),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                val files = driveBackups
                when {
                    files == null -> {
                        OutlinedButton(
                            onClick = { loadDriveBackups() },
                            enabled = !driveLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Cloud, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(if (driveLoading) R.string.drive_restore_loading else R.string.drive_restore_show))
                        }
                    }

                    files.isEmpty() -> {
                        Text(
                            stringResource(R.string.drive_restore_empty),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            files.take(10).forEach { file ->
                                RestoreFileCard(file.name) { restoreFromDrive(file) }
                            }
                        }
                    }
                }
            }
        }
        if (downloading) item { Text(downloadingText, fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary) }
    }
}

@Composable
private fun BackupCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(label, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun Context.mustAskToNotify() =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(this, POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

/** How often a backup runs by itself, and where to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomaticBackup(
    backup: BackupSettings,
    destinations: List<BackupDestination>,
    askToNotify: () -> Unit,
    onUpdate: ((BackupSettings) -> BackupSettings) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackupSchedule.entries.forEach { schedule ->
                FilterChip(
                    selected = backup.activeSchedule == schedule,
                    onClick = {
                        if (schedule != BackupSchedule.MANUAL) askToNotify()
                        onUpdate {
                            it.copy(
                                schedule = schedule,
                                autoBackupEnabled = schedule != BackupSchedule.MANUAL,
                                autoBackupDestination = it.autoBackupDestination.takeIf { d -> d in destinations } ?: destinations.first(),
                            )
                        }
                    },
                    label = { Text(stringResource(schedule.displayNameRes)) },
                )
            }
        }
        if (backup.activeSchedule != BackupSchedule.MANUAL) {
            Text(stringResource(R.string.backup_auto_destination), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                destinations.forEach { destination ->
                    FilterChip(
                        selected = backup.autoBackupDestination == destination,
                        onClick = { onUpdate { it.copy(autoBackupDestination = destination) } },
                        label = { Text(stringResource(destination.displayNameRes)) },
                    )
                }
            }
            Text(stringResource(R.string.backup_auto_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.backup_auto_notes_left_out),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A text setting saved as it is typed. The field shows what was typed, not what has been saved so
 * far: saving takes longer than the next key, and following it lost letters.
 */
@Composable
private fun StoredTextField(
    stored: String,
    label: String,
    secret: Boolean = false,
    onChange: (String) -> Unit,
) {
    var text by remember { mutableStateOf(stored) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(stored, focused) { if (!focused) text = stored }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onChange(it)
        },
        label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        singleLine = true,
    )
}

@Composable
private fun RestoreFileCard(
    name: String,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(12.dp)) {
            Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(8.dp))
            Text(name, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Password prompt for a password-protected (PortableBackupCrypto) backup. */
@Composable
internal fun RestorePasswordDialog(
    wrongPassword: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.restore_password_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.restore_password_message), fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                if (wrongPassword) {
                    Text(stringResource(R.string.restore_password_wrong), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.backup_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty()) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
