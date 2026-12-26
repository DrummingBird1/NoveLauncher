package com.ailauncher.app.ui.gestures

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.provider.Settings
import timber.log.Timber

/** The gesture actions that need the system: the shade, quick settings and the screen. */
object GestureActions {
    fun expandNotifications(context: Context) {
        if (!LockScreenAccessibilityService.openNotifications()) expand(context, "expandNotificationsPanel")
    }

    fun expandQuickSettings(context: Context) {
        if (!LockScreenAccessibilityService.openQuickSettings()) expand(context, "expandSettingsPanel")
    }

    /**
     * Fallback when the accessibility helper isn't enabled: the hidden-but-unrestricted methods
     * of StatusBarManager (they need the normal EXPAND_STATUS_BAR permission). Every major
     * third-party launcher relies on them; if an OEM blocks one, the gesture simply does nothing.
     */
    @SuppressLint("WrongConstant") // "statusbar" isn't a public Context constant
    private fun expand(
        context: Context,
        method: String,
    ) {
        try {
            val service = context.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod(method).invoke(service)
        } catch (e: Exception) {
            Timber.w(e, "%s unavailable", method)
        }
    }

    /** Turns the screen off. Returns false if the accessibility helper isn't connected. */
    fun lockScreen(): Boolean = LockScreenAccessibilityService.lockScreen()

    fun openAccessibilitySettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Timber.w(e, "No accessibility settings screen")
        }
    }
}
