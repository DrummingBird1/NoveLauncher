package com.ailauncher.app.ui.lock

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.security.AppLockManager.Companion.asCode
import com.ailauncher.app.ui.screens.PatternDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Where a code comes from and what checks it: [verify] says whether it is right, and
 * [waitMs] how long to wait after too many wrong ones.
 */
class CodeCheck(
    val verify: suspend (String) -> Boolean,
    val waitMs: suspend () -> Long,
)

/** One attempt at a code: what was typed, whether it was wrong, and the wait after too many. */
@Stable
class CodeEntry internal constructor(
    private val check: CodeCheck,
    private val scope: CoroutineScope,
    private val onRight: () -> Unit,
) {
    var text by mutableStateOf("")
        private set
    var wrong by mutableStateOf(false)
        private set

    /** How many wrong ones so far; a pattern grid starts empty again on each. */
    var attempts by mutableIntStateOf(0)
        private set
    var waitMs by mutableLongStateOf(0L)
        private set
    private var checking by mutableStateOf(false)

    val canSubmit: Boolean get() = text.isNotEmpty() && !checking && waitMs == 0L

    fun type(value: String) {
        text = value
        wrong = false
    }

    fun submit(code: String = text) {
        if (checking || waitMs > 0 || code.isEmpty()) return
        checking = true
        scope.launch {
            val right = check.verify(code)
            checking = false
            waitMs = check.waitMs()
            if (right) {
                onRight()
            } else {
                wrong = true
                attempts++
                text = ""
            }
        }
    }

    internal suspend fun followWait() {
        waitMs = check.waitMs()
        while (waitMs > 0) {
            delay(COUNTDOWN_STEP_MS)
            waitMs = check.waitMs()
        }
    }

    private companion object {
        const val COUNTDOWN_STEP_MS = 500L
    }
}

@Composable
fun rememberCodeEntry(
    check: CodeCheck,
    onRight: () -> Unit,
): CodeEntry {
    val scope = rememberCoroutineScope()
    // The entry outlives recompositions, and the state that onRight changes may be a new one by then.
    val currentOnRight by rememberUpdatedState(onRight)
    val entry = remember(check) { CodeEntry(check, scope) { currentOnRight() } }
    LaunchedEffect(entry, entry.attempts) { entry.followWait() }
    return entry
}

/** The field for a PIN or a password, with what went wrong under it. */
@Composable
fun CodeField(
    entry: CodeEntry,
    method: LockMethod,
    modifier: Modifier = Modifier,
) {
    val pin = method == LockMethod.PIN
    OutlinedTextField(
        value = entry.text,
        onValueChange = entry::type,
        label = { Text(stringResource(if (pin) R.string.auth_prompt_pin else R.string.auth_prompt_password)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions =
            KeyboardOptions(
                keyboardType = if (pin) KeyboardType.NumberPassword else KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
        keyboardActions = KeyboardActions(onDone = { entry.submit() }),
        singleLine = true,
        isError = entry.wrong || entry.waitMs > 0,
        supportingText = problemText(entry)?.let { { Text(it) } },
        modifier = modifier.testTag("code_field"),
    )
}

@Composable
private fun problemText(entry: CodeEntry): String? =
    when {
        entry.waitMs > 0 -> stringResource(R.string.lock_wait, DateUtils.formatElapsedTime(entry.waitMs / 1000 + 1))
        entry.wrong -> stringResource(R.string.auth_wrong_try_again)
        else -> null
    }

/** Asks for the code of [method]: a field for a PIN or a password, the dots for a pattern. */
@Composable
fun CodeDialog(
    method: LockMethod,
    message: String,
    check: CodeCheck,
    onRight: () -> Unit,
    onDismiss: () -> Unit,
    onUsePhoneLock: (() -> Unit)? = null,
) {
    val entry = rememberCodeEntry(check, onRight)
    val phoneLock: @Composable () -> Unit = {
        onUsePhoneLock?.let { TextButton(onClick = it) { Text(stringResource(R.string.lock_use_phone_lock)) } }
    }
    if (method == LockMethod.PATTERN) {
        PatternDialog(
            onDismiss = onDismiss,
            title = stringResource(R.string.auth_required_title),
            message = problemText(entry) ?: message,
            isError = entry.wrong || entry.waitMs > 0,
            attempt = entry.attempts,
            extra = phoneLock,
        ) { drawn -> entry.submit(drawn.asCode()) }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.auth_required_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(message, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                CodeField(entry, method)
                phoneLock()
            }
        },
        confirmButton = {
            TextButton(onClick = { entry.submit() }, enabled = entry.canSubmit) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Before a code is chosen on a phone with no lock of its own: a forgotten code can't be replaced. */
@Composable
fun NoPhoneLockWarning(
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.lock_no_phone_lock_title)) },
    text = { Text(stringResource(R.string.lock_no_phone_lock_message), Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.action_continue)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
)
