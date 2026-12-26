package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context

/**
 * v20: the widget that an imported layout keeps a place for. It has a provider and no id yet,
 * since every widget needs the user's approval. Null for any other widget, and once the app is gone.
 */
fun waitingWidget(
    context: Context,
    widgetId: Int,
    provider: String,
): AppWidgetProviderInfo? =
    if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
        AppWidgetManager
            .getInstance(context)
            .installedProviders
            .firstOrNull { it.provider.flattenToString() == provider }
    } else {
        null
    }
