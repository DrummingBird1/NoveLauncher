package com.ailauncher.app.ui

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** An answer that comes back this fast was not the user's: the system didn't show its question. */
private const val UNASKED_MS = 500L

/**
 * Asks to become the default home app: with the system's own question from Android 10, and on
 * its settings page before that.
 *
 * v20: the question has to be started for a result. The system ignores it otherwise, without
 * an error, so the button did nothing. It also stays silent once the user has refused twice;
 * then the settings page opens.
 */
@Composable
internal fun rememberHomeRoleRequest(): () -> Unit {
    val context = LocalContext.current
    val settings = { context.openOutside(Intent(Settings.ACTION_HOME_SETTINGS)) }
    var askedAt by remember { mutableLongStateOf(0L) }
    val question =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (SystemClock.elapsedRealtime() - askedAt < UNASKED_MS && context.homeRoleQuestion() != null) settings()
        }
    return {
        val intent = context.homeRoleQuestion()
        askedAt = SystemClock.elapsedRealtime()
        if (intent == null || !tryOpenOutside(question, intent)) settings()
    }
}

/** Null when there is nothing to ask: this is the home app already, or the phone has no such question. */
private fun Context.homeRoleQuestion(): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val roles = getSystemService(RoleManager::class.java) ?: return null
    if (!roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) return null
    return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
}
