package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings

/**
 * v20: the apps the information blocks must not give away. A block is read by anyone who sees
 * the home screen and opens other apps with a tap, so what it may show and open is decided here.
 */
data class GuardedApps(
    val hidden: Set<String> = emptySet(),
    val privateFolder: Set<String> = emptySet(),
    val locked: Set<String> = emptySet(),
    /** Apps are locked, but which ones can't be read just now ("At rest" in agent-notes): any of them may be. */
    val lockedUnknown: Boolean = false,
) {
    constructor(apps: HiddenAppsSettings, security: SecuritySettings) : this(
        hidden = apps.hiddenPackages,
        privateFolder = apps.privateFolderPackages,
        locked = security.lockedAppPackages,
        lockedUnknown = security.isCodeLost(LockScope.APPS) && security.lockedAppPackages.isEmpty(),
    )

    /** Whether what [packageName] plays or shows stays off the home screen. */
    fun silences(packageName: String): Boolean =
        lockedUnknown || packageName in hidden || packageName in privateFolder || packageName in locked

    /**
     * Whether events stay off the home screen: a calendar app is locked or in the private folder,
     * or the user hid every one there is. Hiding a spare calendar app changes nothing.
     */
    fun hidesEvents(calendarApps: Set<String>): Boolean =
        calendarApps.isNotEmpty() &&
            (lockedUnknown || calendarApps.any { it in privateFolder || it in locked } || calendarApps.all { it in hidden })

    /**
     * Whose lock to ask for before a page opens in [target], out of the [handlers] that can show it.
     * Null when it must not open from the home screen: apps in the private folder open only from the
     * Personal Zone, behind its PIN, and an app the user hid isn't brought back by a block.
     */
    fun appToUnlock(
        target: String,
        handlers: List<String>,
    ): String? {
        // With no default app the target is the system's chooser, and each handler can be picked there.
        val openers = if (target in handlers) listOf(target) else handlers
        return when {
            openers.any { it in privateFolder } -> null
            handlers.isNotEmpty() && handlers.all { it in hidden } -> null
            else -> openers.firstOrNull { it in locked } ?: target
        }
    }
}
