package com.ailauncher.app.ui.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.ui.widgets.waitingWidget

/**
 * v20: whether this is a widget or a pinned shortcut of an app that is hidden or in the Personal
 * Zone. Both what is drawn and what a screen reader says go by this. Such an app's own icon is
 * already missing from [HomeApps].
 */
@Composable
fun isOfHiddenApp(
    content: HomeContent,
    hidden: HiddenAppsSettings,
): Boolean {
    val context = LocalContext.current
    val owner =
        remember(content) {
            when (content) {
                // The system's word on whose widget this is, and what was stored only if it has none.
                is HomeContent.Widget -> {
                    val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(content.widgetId)?.provider
                    (provider ?: ComponentName.unflattenFromString(content.provider))?.packageName
                }

                is HomeContent.Shortcut -> {
                    content.packageName
                }

                else -> {
                    null
                }
            }
        }
    return owner != null && (owner in hidden.hiddenPackages || owner in hidden.privateFolderPackages)
}

/** The name a screen reader gives an item while arranging. Empty for what is only shown as missing. */
@Composable
fun homeItemLabel(
    content: HomeContent,
    apps: HomeApps,
    hidden: HiddenAppsSettings,
): String {
    val context = LocalContext.current
    if (isOfHiddenApp(content, hidden)) return ""
    return when (content) {
        is HomeContent.App -> {
            apps
                .app(content)
                ?.app
                ?.label
                .orEmpty()
        }

        is HomeContent.Folder -> {
            content.name
        }

        is HomeContent.Shortcut -> {
            content.label
        }

        is HomeContent.Widget -> {
            remember(content.widgetId, content.provider) {
                val info =
                    AppWidgetManager.getInstance(context).getAppWidgetInfo(content.widgetId)
                        ?: waitingWidget(context, content.widgetId, content.provider)
                info?.loadLabel(context.packageManager).orEmpty()
            }
        }

        is HomeContent.Block -> {
            stringResource(
                when (content.block) {
                    HomeBlock.CLOCK -> R.string.block_clock
                    HomeBlock.SEARCH -> R.string.action_search
                    HomeBlock.SUGGESTIONS -> R.string.recommended_now
                },
            )
        }
    }
}
