package com.ailauncher.app.domain.models

/**
 * v20: whether "Hide" may be offered on this app. Hiding goes by package name, for every copy
 * of the app at once, so from a work copy it also took the personal app away. A work app
 * without other copies can be hidden like any other. The Private Space section doesn't
 * follow the hidden list at all: from there only the personal app went away.
 */
fun AppInfo.canBeHidden(installed: List<AppInfo>): Boolean =
    when (profile) {
        AppProfile.PERSONAL -> true
        AppProfile.PRIVATE -> false
        AppProfile.WORK, AppProfile.CLONE -> installed.none { it.packageName == packageName && it.userSerial != userSerial }
    }
