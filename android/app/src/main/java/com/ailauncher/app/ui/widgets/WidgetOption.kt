package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetProviderInfo

/** A widget that can be added, with the size it will first take on the grid. */
data class WidgetOption(
    val info: AppWidgetProviderInfo,
    val appName: String,
    val label: String,
    val spanX: Int,
    val spanY: Int,
) {
    val key: String = info.provider.flattenToString() + info.profile
}
