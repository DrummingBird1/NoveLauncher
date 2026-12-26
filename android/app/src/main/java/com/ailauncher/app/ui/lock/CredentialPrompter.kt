package com.ailauncher.app.ui.lock

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.BiometricHelper
import kotlinx.coroutines.launch

/**
 * v20: the one place that asks the user to prove who they are, for the launcher and for
 * Settings: a dialog for a PIN, a password or a pattern, the system prompt for a biometric.
 * The Activity that owns it draws [Dialogs].
 */
class CredentialPrompter(
    private val activity: FragmentActivity,
    private val locks: AppLockManager,
    private val biometrics: BiometricHelper,
) {
    private class Pending(
        val scope: LockScope,
        val method: LockMethod,
        @StringRes val message: Int,
        val phoneLock: Boolean,
        val onConfirmed: () -> Unit,
        val onCancelled: () -> Unit,
    )

    private companion object {
        val METHODS_WITH_CODE = setOf(LockMethod.PIN, LockMethod.PASSWORD, LockMethod.PATTERN)
    }

    private var pending by mutableStateOf<Pending?>(null)

    val hasPhoneLock: Boolean get() = biometrics.hasPhoneLock()

    val canUseBiometrics: Boolean get() = biometrics.canUseBiometrics()

    /** Runs [action] once [packageName] may open: at once if it isn't locked. */
    fun beforeOpening(
        packageName: String,
        action: () -> Unit,
    ) {
        activity.lifecycleScope.launch {
            if (!locks.isAppLocked(packageName)) {
                action()
                return@launch
            }
            val method = locks.methodOf(LockScope.APPS)
            val message = if (method == LockMethod.PASSWORD) R.string.auth_app_locked_with_password else R.string.auth_app_locked_with_pin
            ask(LockScope.APPS, method, if (method == LockMethod.PATTERN) R.string.pattern_instructions else message, phoneLock = false) {
                locks.grantAppUnlock(packageName)
                action()
            }
        }
    }

    /**
     * Runs [action] once the lock of [scope] may be changed or taken off: at once if there is
     * none. The phone's own lock counts too, so a forgotten code can be replaced. [action]
     * runs in the Activity's scope, so leaving the page doesn't cut a save short.
     */
    fun beforeChange(
        scope: LockScope,
        onCancelled: () -> Unit = {},
        @StringRes message: Int = R.string.lock_confirm_change,
        action: suspend () -> Unit,
    ) {
        activity.lifecycleScope.launch {
            if (locks.mayChange(scope)) {
                action()
                return@launch
            }
            ask(scope, locks.methodOf(scope), message, phoneLock = true, onCancelled) {
                locks.allowChanges(scope)
                activity.lifecycleScope.launch { action() }
            }
        }
    }

    /**
     * Runs [action] once every lock that has a code was opened. A backup with a password takes the
     * codes along, and whoever chose that password could then guess them without any waiting time.
     * It takes the notes of the Personal Zone too, so that is asked for even if its code is lost.
     */
    fun beforeTakingCodes(action: () -> Unit) = takeCodes(emptySet(), action)

    // [opened]: before Android 10 the phone's lock is a screen of its own, and Settings, which is
    // left for it, forgets what was opened. Asking mayChange alone would start over each time.
    private fun takeCodes(
        opened: Set<LockScope>,
        action: () -> Unit,
    ) {
        activity.lifecycleScope.launch {
            val next = (LockScope.entries - opened).firstOrNull { it.goesIntoBackup() && !locks.mayChange(it) }
            val message =
                when (next) {
                    null -> return@launch action()
                    LockScope.APPS -> R.string.backup_confirm_apps
                    LockScope.LAUNCHER -> R.string.backup_confirm_launcher
                    LockScope.PERSONAL_ZONE -> R.string.backup_confirm_zone
                }
            beforeChange(next, message = message) { takeCodes(opened + next, action) }
        }
    }

    private suspend fun LockScope.goesIntoBackup() = locks.methodOf(this) in METHODS_WITH_CODE || this == LockScope.PERSONAL_ZONE

    /** The system prompt for the lock of [scope], with the phone's own lock allowed. */
    fun askPhoneLock(
        scope: LockScope,
        @StringRes title: Int,
        onConfirmed: () -> Unit,
    ) = askSystem(scope, title, phoneLock = true, onConfirmed)

    private fun ask(
        scope: LockScope,
        method: LockMethod,
        @StringRes message: Int,
        phoneLock: Boolean,
        onCancelled: () -> Unit = {},
        onConfirmed: () -> Unit,
    ) {
        when (method) {
            LockMethod.NONE -> {
                onConfirmed()
            }

            LockMethod.FINGERPRINT, LockMethod.FACE -> {
                askSystem(scope, R.string.auth_required_title, phoneLock, onConfirmed, onCancelled)
            }

            LockMethod.PIN, LockMethod.PASSWORD, LockMethod.PATTERN -> {
                pending = Pending(scope, method, message, phoneLock && hasPhoneLock, onConfirmed, onCancelled)
            }
        }
    }

    private fun askSystem(
        scope: LockScope,
        @StringRes title: Int,
        phoneLock: Boolean,
        onConfirmed: () -> Unit,
        onCancelled: () -> Unit = {},
    ) {
        // No phone lock means no biometrics either, and taking it off needed the very lock
        // this prompt would ask for. Without this, a biometric lock could never be opened.
        if (!hasPhoneLock) {
            onConfirmed()
            return
        }
        biometrics.authenticate(
            activity = activity,
            title = activity.getString(title),
            subtitle = activity.getString(R.string.auth_required_subtitle),
            // The fingerprints were removed from the phone: its own lock is what is left.
            allowPhoneLock = phoneLock || !canUseBiometrics,
            onSuccess = {
                activity.lifecycleScope.launch { locks.forgetAttempts(scope) }
                onConfirmed()
            },
            onFailed = { message ->
                message?.let { Toast.makeText(activity, it, Toast.LENGTH_SHORT).show() }
                onCancelled()
            },
        )
    }

    @Composable
    fun Dialogs() {
        val asked = pending ?: return
        val check = remember(asked) { CodeCheck({ locks.verify(asked.scope, it) }, { locks.lockoutRemainingMs(asked.scope) }) }

        fun close(then: () -> Unit) {
            pending = null
            then()
        }
        CodeDialog(
            method = asked.method,
            message = stringResource(asked.message),
            check = check,
            onRight = { close(asked.onConfirmed) },
            onDismiss = { close(asked.onCancelled) },
            onUsePhoneLock =
                if (asked.phoneLock) {
                    { askPhoneLock(asked.scope, R.string.auth_required_title) { close(asked.onConfirmed) } }
                } else {
                    null
                },
        )
    }
}
