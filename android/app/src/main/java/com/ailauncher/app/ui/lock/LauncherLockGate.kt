package com.ailauncher.app.ui.lock

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.withResumed
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.ui.sideInsets

/**
 * v20: shows [content] only while the launcher is open. When it is locked, [content] is not
 * composed at all: nothing to see behind the lock screen, no dialog above it, and nothing
 * for a screen reader to read out. What it keeps in rememberSaveable is there again afterwards.
 */
@Composable
fun LauncherLockGate(
    method: LockMethod,
    locks: AppLockManager,
    prompter: CredentialPrompter,
    content: @Composable () -> Unit,
) {
    val locked by locks.launcherLocked.collectAsState()
    val saved = rememberSaveableStateHolder()
    if (method == LockMethod.NONE || !locked) {
        // No lock means open. So one that is set or restored now doesn't shut the user out of
        // the page they are on; it closes when the screen goes off.
        if (method == LockMethod.NONE) LaunchedEffect(locked) { locks.unlockLauncher() }
        saved.SaveableStateProvider("open", content)
        return
    }
    // Read again on every resume: a phone lock may have been set or removed meanwhile.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasPhoneLock = remember(lifecycleState) { prompter.hasPhoneLock }
    val check = remember(locks) { CodeCheck({ locks.verify(LockScope.LAUNCHER, it) }, { locks.lockoutRemainingMs(LockScope.LAUNCHER) }) }
    LauncherLockScreen(
        method = method,
        check = check,
        hasPhoneLock = hasPhoneLock,
        onPhoneLock = { prompter.askPhoneLock(LockScope.LAUNCHER, R.string.qs_tile_locked, locks::unlockLauncher) },
        onUnlocked = locks::unlockLauncher,
    )
}

/** Shows [content] once the lock of [scope] was opened, and asks again after everything locked. */
@Composable
fun AfterUnlock(
    scope: LockScope,
    locks: AppLockManager,
    prompter: CredentialPrompter,
    @StringRes message: Int,
    onCancelled: () -> Unit,
    content: @Composable () -> Unit,
) {
    val relocks by locks.relocks.collectAsState()
    var open by remember(relocks) { mutableStateOf(false) }
    LaunchedEffect(relocks) { prompter.beforeChange(scope, onCancelled, message) { open = true } }
    if (open) content()
}

@Composable
fun LauncherLockScreen(
    method: LockMethod,
    check: CodeCheck,
    hasPhoneLock: Boolean,
    onPhoneLock: () -> Unit,
    onUnlocked: () -> Unit,
) {
    HideFromScreenshots()
    val biometric = method == LockMethod.FINGERPRINT || method == LockMethod.FACE
    if (biometric) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // Once each time it locks. Not on every resume: closing the prompt would bring it back.
        LaunchedEffect(Unit) { lifecycle.withResumed { onPhoneLock() } }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .windowInsetsPadding(sideInsets())
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(32.dp)
            .testTag("launcher_lock"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.qs_tile_locked),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (biometric) {
            Button(onClick = onPhoneLock) { Text(stringResource(R.string.action_unlock)) }
        } else {
            val entry = rememberCodeEntry(check, onUnlocked)
            CodeField(entry, method, Modifier.widthIn(max = 280.dp))
            Button(onClick = { entry.submit() }, enabled = entry.canSubmit) { Text(stringResource(R.string.action_unlock)) }
            if (hasPhoneLock) TextButton(onClick = onPhoneLock) { Text(stringResource(R.string.lock_use_phone_lock)) }
        }
    }
}

/** Keeps the code out of screenshots and out of the picture in Recents. */
@Composable
private fun HideFromScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
