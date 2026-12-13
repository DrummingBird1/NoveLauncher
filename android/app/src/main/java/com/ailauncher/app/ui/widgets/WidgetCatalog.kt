package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserManager
import com.ailauncher.app.domain.home.widgetSpan
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.ProfileState
import timber.log.Timber

/**
 * v11: the widgets of the personal and work profiles, sorted by app. Private Space widgets
 * and those of [excluded] packages (hidden, or in the personal zone) are left out.
 */
fun loadWidgetCatalog(
    context: Context,
    profiles: List<ProfileState>,
    columns: Int,
    rows: Int,
    cellWidthDp: Float,
    cellHeightDp: Float,
    excluded: Set<String>,
): List<WidgetOption> {
    val manager = AppWidgetManager.getInstance(context)
    val userManager = context.getSystemService(UserManager::class.java)
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val packages = context.packageManager
    val density = context.resources.displayMetrics.density
    val users =
        listOf(Process.myUserHandle()) +
            profiles
                .filter { it.profile != AppProfile.PRIVATE && !it.isQuietModeEnabled }
                .mapNotNull { userManager.getUserForSerialNumber(it.userSerial) }
    return users
        .distinct()
        .flatMap { user ->
            try {
                manager.getInstalledProvidersForProfile(user)
            } catch (e: Exception) {
                Timber.w(e, "Widgets of a profile could not be listed")
                emptyList()
            }
        }.filterNot { it.provider.packageName in excluded }
        .map { info ->
            val pkg = info.provider.packageName
            val appName =
                try {
                    packages.getUserBadgedLabel(launcherApps.getApplicationInfo(pkg, 0, info.profile).loadLabel(packages), info.profile)
                } catch (_: Exception) {
                    pkg
                }.toString()
            val wanted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0
            WidgetOption(
                info = info,
                appName = appName,
                label = info.loadLabel(packages),
                spanX =
                    if (wanted) {
                        info.targetCellWidth.coerceAtMost(columns)
                    } else {
                        widgetSpan(info.minWidth / density, cellWidthDp, columns)
                    },
                spanY =
                    if (wanted) {
                        info.targetCellHeight.coerceAtMost(rows)
                    } else {
                        widgetSpan(info.minHeight / density, cellHeightDp, rows)
                    },
            )
        }.sortedWith(compareBy({ it.appName.lowercase() }, { it.label.lowercase() }))
}
