package com.ailauncher.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.sortKey
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.AppLockManager.Companion.asCode
import com.ailauncher.app.security.RootDetection
import com.ailauncher.app.ui.lock.CredentialPrompter
import com.ailauncher.app.ui.lock.NoPhoneLockWarning
import kotlinx.coroutines.launch

/** A code being chosen in one of the dialogs below. */
private class NewCode(
    val scope: LockScope,
    val method: LockMethod,
)

/**
 * v9: extracted from SettingsActivity.kt. SECURITY + APP_LOCK_LIST SettingsPages
 * and the three credential-setup dialogs (PIN / password / pattern).
 *
 * v20: every change of a lock that is set goes through [CredentialPrompter.beforeChange].
 */
@Composable
fun SecuritySection(
    security: SecuritySettings,
    locks: AppLockManager,
    prompter: CredentialPrompter,
    onNavigate: (SettingsPage) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var newCode by remember { mutableStateOf<NewCode?>(null) }
    var withoutPhoneLock by remember { mutableStateOf<NewCode?>(null) }
    // v9.3: informational only — see RootDetection kdoc. remember{} so the
    // (cheap but not free) file-existence checks run once per composition,
    // not on every recomposition of this section.
    val likelyRooted = remember { RootDetection.isLikelyRooted() }

    fun save(
        target: LockScope,
        method: LockMethod,
        code: String = "",
    ) = prompter.beforeChange(target) {
        when (target) {
            LockScope.APPS -> locks.setAppLock(method, code)
            LockScope.LAUNCHER -> locks.setLauncherLock(method, code)
            LockScope.PERSONAL_ZONE -> locks.setPersonalZonePin(code)
        }
        newCode = null
    }

    fun choose(
        target: LockScope,
        method: LockMethod,
    ) = prompter.beforeChange(target) {
        when (method) {
            LockMethod.NONE -> {
                save(target, method)
            }

            LockMethod.FINGERPRINT, LockMethod.FACE -> {
                if (prompter.canUseBiometrics) {
                    save(target, method)
                } else {
                    Toast.makeText(context, R.string.lock_no_biometrics, Toast.LENGTH_LONG).show()
                }
            }

            LockMethod.PIN, LockMethod.PASSWORD, LockMethod.PATTERN -> {
                val code = NewCode(target, method)
                if (prompter.hasPhoneLock) newCode = code else withoutPhoneLock = code
            }
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionLabel(stringResource(R.string.settings_app_lock_list)) }
        items(LockMethod.entries.toList(), key = { "apps_$it" }) { method ->
            LockMethodCard(method, stringResource(method.displayNameRes), security.methodOf(LockScope.APPS) == method) {
                choose(LockScope.APPS, method)
            }
        }

        item {
            Card(
                Modifier.fillMaxWidth().clickable { onNavigate(SettingsPage.APP_LOCK_LIST) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            stringResource(R.string.security_choose_apps),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.security_locked_count, security.lockedAppPackages.size),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.security_isolation_notice),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                    )
                }
            }
        }

        if (likelyRooted) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.Warning,
                            null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.security_root_warning),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }

        item { HorizontalDivider() }
        item { SectionLabel(stringResource(R.string.section_screen_lock)) }
        item {
            SwitchSetting(stringResource(R.string.security_layout_lock), security.isLayoutLocked) {
                scope.launch { if (!locks.setLayoutLocked(it)) context.sayLocksUnreadable() }
            }
        }

        item { HorizontalDivider() }
        item { SectionLabel(stringResource(R.string.section_safety_launcher_lock)) }
        item { LockNote(stringResource(R.string.launcher_lock_note)) }
        items(LAUNCHER_LOCK_METHODS, key = { "launcher_$it" }) { method ->
            val biometric = method == LockMethod.FINGERPRINT
            val current = security.methodOf(LockScope.LAUNCHER)
            LockMethodCard(
                method,
                stringResource(if (biometric) R.string.security_method_biometric else method.displayNameRes),
                selected = current == method || (biometric && current == LockMethod.FACE),
            ) { choose(LockScope.LAUNCHER, method) }
        }

        item { HorizontalDivider() }
        item { SectionLabel(stringResource(R.string.personal_zone_title)) }
        item { LockNote(stringResource(R.string.personal_zone_pin_note)) }
        item {
            val hasPin = security.methodOf(LockScope.PERSONAL_ZONE) != LockMethod.NONE
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { choose(LockScope.PERSONAL_ZONE, LockMethod.PIN) }) {
                    Text(stringResource(if (hasPin) R.string.action_change_pin else R.string.dialog_set_pin))
                }
                if (hasPin) {
                    OutlinedButton(onClick = { choose(LockScope.PERSONAL_ZONE, LockMethod.NONE) }) {
                        Text(stringResource(R.string.action_remove))
                    }
                }
            }
        }
    }

    withoutPhoneLock?.let { code ->
        NoPhoneLockWarning(onDismiss = { withoutPhoneLock = null }) {
            newCode = code
            withoutPhoneLock = null
        }
    }

    newCode?.let { code ->
        val close = { newCode = null }
        when (code.method) {
            LockMethod.PASSWORD -> PasswordDialog(close) { save(code.scope, code.method, it) }
            LockMethod.PATTERN -> PatternDialog(close) { save(code.scope, code.method, it.asCode()) }
            else -> PinDialog(close) { save(code.scope, code.method, it) }
        }
    }
}

private fun Context.sayLocksUnreadable() = Toast.makeText(this, R.string.locks_unreadable_now, Toast.LENGTH_LONG).show()

/** No pattern: the lock screen takes a typed code. One entry stands for both biometrics. */
private val LAUNCHER_LOCK_METHODS = listOf(LockMethod.NONE, LockMethod.PIN, LockMethod.PASSWORD, LockMethod.FINGERPRINT)

@Composable
private fun LockNote(text: String) = Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun LockMethodCard(
    method: LockMethod,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            ),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Text(label, color = MaterialTheme.colorScheme.onSurface)
            if (method == LockMethod.FINGERPRINT || method == LockMethod.FACE) {
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.Fingerprint, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun AppLockListSection(
    security: SecuritySettings,
    locks: AppLockManager,
    prompter: CredentialPrompter,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun toggle(
        pkg: String,
        locked: Boolean,
    ) {
        if (locked) {
            prompter.beforeChange(LockScope.APPS) { if (!locks.setAppLocked(pkg, false)) context.sayLocksUnreadable() }
        } else {
            scope.launch { if (!locks.setAppLocked(pkg, true)) context.sayLocksUnreadable() }
        }
    }
    val apps =
        remember {
            val pm = context.packageManager
            val intent =
                android.content
                    .Intent(
                        android.content.Intent.ACTION_MAIN,
                    ).apply { addCategory(android.content.Intent.CATEGORY_LAUNCHER) }
            pm
                .queryIntentActivities(intent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    pkg to ri.loadLabel(pm).toString()
                }.sortedBy { it.second.sortKey() }
        }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SectionLabel(stringResource(R.string.security_choose_apps_to_lock)) }
        items(apps) { (pkg, label) ->
            val isLocked = pkg in security.lockedAppPackages
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = isLocked, role = Role.Checkbox) { toggle(pkg, isLocked) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = isLocked, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(label, color = MaterialTheme.colorScheme.onSurface)
                    Text(pkg, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isLocked) {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private val HIDDEN_FROM_SCREENSHOTS = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

@Composable
fun PinDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(1) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalidLengthText = stringResource(R.string.pin_invalid_length)
    val mismatchText = stringResource(R.string.mismatch_error)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = HIDDEN_FROM_SCREENSHOTS,
        title = { Text(stringResource(if (step == 1) R.string.dialog_set_pin else R.string.dialog_confirm_pin)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = if (step == 1) pin else confirm,
                    onValueChange = { if (step == 1) pin = it else confirm = it },
                    label = { Text(stringResource(R.string.pin_input_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (step == 1) {
                    if (pin.length in 4..6 && pin.all { it.isDigit() }) {
                        step = 2
                        error = null
                    } else {
                        error = invalidLengthText
                    }
                } else {
                    if (confirm == pin) {
                        onConfirm(pin)
                    } else {
                        error = mismatchText
                        confirm = ""
                    }
                }
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun PasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(1) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalidLengthText = stringResource(R.string.password_invalid_length)
    val mismatchText = stringResource(R.string.mismatch_error)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = HIDDEN_FROM_SCREENSHOTS,
        title = { Text(stringResource(if (step == 1) R.string.dialog_set_password else R.string.dialog_confirm_password)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = if (step == 1) pw else confirm,
                    onValueChange = { if (step == 1) pw = it else confirm = it },
                    label = { Text(stringResource(R.string.password_input_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (step == 1) {
                    if (pw.length >= 4) {
                        step = 2
                        error = null
                    } else {
                        error = invalidLengthText
                    }
                } else {
                    if (confirm == pw) {
                        onConfirm(pw)
                    } else {
                        error = mismatchText
                        confirm = ""
                    }
                }
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun PatternDialog(
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.dialog_set_pattern),
    message: String = stringResource(R.string.pattern_instructions),
    isError: Boolean = false,
    attempt: Int = 0,
    extra: @Composable () -> Unit = {},
    onConfirm: (List<Int>) -> Unit,
) {
    // Each attempt starts from an empty grid.
    var pattern by remember(attempt) { mutableStateOf(listOf<Int>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = HIDDEN_FROM_SCREENSHOTS,
        title = { Text(title) },
        text = {
            // v20: on a phone held sideways the dots alone are taller than the room there is.
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    message,
                    fontSize = 13.sp,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (row in 0..2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            for (col in 0..2) {
                                val idx = row * 3 + col
                                val isSelected = idx in pattern
                                val order = pattern.indexOf(idx)
                                Box(
                                    modifier =
                                        Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                            ).clickable {
                                                pattern =
                                                    if (isSelected) {
                                                        pattern.filter { it != idx }
                                                    } else {
                                                        pattern + idx
                                                    }
                                            },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Text("${order + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { pattern = emptyList() }) { Text(stringResource(R.string.action_reset)) }
                extra()
            }
        },
        confirmButton = {
            TextButton(onClick = { if (pattern.size >= 4) onConfirm(pattern) }, enabled = pattern.size >= 4) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
