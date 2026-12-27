package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserManager
import com.ailauncher.app.domain.home.widgetSpan
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.ProfileState
import com.ailauncher.app.domain.models.sortKey
import timber.log.Timber

internal const val MAX_GRID_WIDTH_DP = 600

/** v20: a layout made for a wide screen has eight columns, of up to 120 dp. */
internal const val WIDE_GRID_WIDTH_DP = 960

/** The width of one grid column; the grid stops widening at [MAX_GRID_WIDTH_DP]. */
fun homeCellWidthDp(
    screenWidthDp: Int,
    columns: Int,
    maxWidthDp: Int = MAX_GRID_WIDTH_DP,
): Float = minOf(screenWidthDp, maxWidthDp) / columns.toFloat()

/** The cells a widget first takes: what it asks for on Android 12+, else from its minimum size. */
fun AppWidgetProviderInfo.gridSpan(
    context: Context,
    columns: Int,
    rows: Int,
    cellWidthDp: Float,
    cellHeightDp: Float,
): Pair<Int, Int> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetCellWidth > 0 && targetCellHeight > 0) {
        return targetCellWidth.coerceAtMost(columns) to targetCellHeight.coerceAtMost(rows)
    }
    val density = context.resources.displayMetrics.density
    return widgetSpan(minWidth / density, cellWidthDp, columns) to widgetSpan(minHeight / density, cellHeightDp, rows)
}

/**
 * v20: the widgets of the personal and work profiles, sorted by app. Private Space widgets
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
            val (spanX, spanY) = info.gridSpan(context, columns, rows, cellWidthDp, cellHeightDp)
            WidgetOption(info = info, appName = appName, label = info.loadLabel(packages), spanX = spanX, spanY = spanY)
        }.sortedWith(compareBy({ it.appName.sortKey() }, { it.label.sortKey() }))
}
