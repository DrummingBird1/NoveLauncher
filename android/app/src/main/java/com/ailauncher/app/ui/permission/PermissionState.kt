package com.ailauncher.app.ui.permission

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import timber.log.Timber

/**
 * A runtime permission asked for in context. A switch asks at most once per install;
 * after that only the buttons ask, and once Android stops showing its dialog
 * (denied twice, or "don't ask again") they open the app's system settings page.
 *
 * v20: was the location permission's own class; the calendar needs the same. Each has its
 * own [prefsName] file, which must be listed in the backup rules.
 */
@Stable
class PermissionState internal constructor(
    private val context: Context,
    private val permission: String,
    private val prefsName: String,
) {
    var granted by mutableStateOf(isGranted())
        private set

    /** Android won't show its dialog again; only the system settings page can grant it now. */
    var blocked by mutableStateOf(false)
        private set

    internal var launcher: ActivityResultLauncher<String>? = null

    /** For the buttons: Android's dialog, or the app's settings page once Android won't show it. */
    fun request() {
        when {
            granted -> Unit
            blocked -> openAppSettings()
            else -> launch()
        }
    }

    /** For a switch being turned on: asks only if this install never asked before. */
    fun requestIfNeverAsked() {
        if (!granted && !wasAsked()) launch()
    }

    internal fun onResult() {
        prefs().edit().putBoolean(KEY_ASKED, true).apply()
        refresh()
    }

    internal fun refresh() {
        granted = isGranted()
        val activity = context.findActivity()
        blocked = !granted && wasAsked() && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    private fun launch() {
        launcher?.launch(permission)
    }

    private fun openAppSettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } catch (e: Exception) {
            Timber.w(e, "Could not open the app's settings page")
        }
    }

    private fun isGranted() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun wasAsked() = prefs().getBoolean(KEY_ASKED, false)

    // Per device, not a setting: not in the settings export, and excluded from auto-backup.
    private fun prefs() = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private companion object {
        const val KEY_ASKED = "asked"
    }
}

@Composable
fun rememberPermission(
    permission: String,
    prefsName: String,
): PermissionState {
    val context = LocalContext.current
    val state = remember(context) { PermissionState(context, permission, prefsName) }
    state.launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { state.onResult() }
    // Re-check on every resume: the user may have changed it in system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { state.refresh() }
    }
    return state
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
