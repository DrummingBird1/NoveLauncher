package com.ailauncher.app.ui

import android.content.Context
import android.content.ContextWrapper
import com.ailauncher.app.domain.models.AppInfo

/**
 * v8 FIX (critical security regression): every UI entry point used to launch
 * straight through PackageManager, bypassing AppLockManager. These helpers find
 * the hosting [LauncherActivity] and go through its lock check. v20: they do nothing
 * outside it; the direct launch there skipped the lock and always opened the personal copy.
 *
 * v10: moved out of HomeScreen.kt; the [AppInfo] overload starts the exact
 * activity in the exact profile (work, Private Space) via LauncherApps.
 */
fun launchApp(
    context: Context,
    app: AppInfo,
) {
    context.findLauncherActivity()?.launchAppWithLockCheck(app)
}

/** Personal-profile launch by package name (Personal Zone, news reader app). */
fun launchApp(
    context: Context,
    packageName: String,
) {
    context.findLauncherActivity()?.launchPackageWithLockCheck(packageName)
}

fun Context.findLauncherActivity(): LauncherActivity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<LauncherActivity>().firstOrNull()
