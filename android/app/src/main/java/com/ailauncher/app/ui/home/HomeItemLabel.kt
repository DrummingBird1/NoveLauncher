package com.ailauncher.app.ui.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.entries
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
    val owner = remember(content) { context.ownerOf(content) }
    return hidden.hides(owner)
}

/** The app a widget or a pinned shortcut is of, or null: the launcher's own, or an icon. */
internal fun Context.ownerOf(content: HomeContent): String? =
    when (content) {
        // The system's word on whose widget this is, and what was stored only if it has none.
        is HomeContent.Widget -> {
            val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(content.widgetId)?.provider
            (provider ?: ComponentName.unflattenFromString(content.provider))?.packageName
        }

        is HomeContent.Shortcut -> {
            content.packageName
        }

        else -> {
            null
        }
    }

internal fun HiddenAppsSettings.hides(owner: String?): Boolean =
    owner != null && (owner in hiddenPackages || owner in privateFolderPackages)

/**
 * v20: whether nothing is drawn for [item] because of what is hidden. Goes by the settings alone:
 * an app is also missing from [HomeApps] while the list loads or the app is updated.
 */
internal fun Context.isHidden(
    item: HomeItem,
    hidden: HiddenAppsSettings,
): Boolean = item.entries.all { hidden.hides((it as? HomeContent.App)?.app?.packageName ?: ownerOf(it)) }

/** v20: the name of one entry of a stack where it has to have one, also when it is hidden or unavailable. */
@Composable
fun stackEntryName(
    content: HomeContent,
    apps: HomeApps,
    hidden: HiddenAppsSettings,
): String =
    if (isOfHiddenApp(content, hidden)) {
        stringResource(R.string.home_item_hidden)
    } else {
        homeItemLabel(content, apps, hidden).ifEmpty { stringResource(R.string.action_widgets) }
    }

/** As below, and for a stack all that is in it, since that is what moves and is removed. */
@Composable
fun homeItemLabel(
    item: HomeItem,
    apps: HomeApps,
    hidden: HiddenAppsSettings,
): String =
    if (item.stacked.isEmpty()) {
        homeItemLabel(item.content, apps, hidden)
    } else {
        stringResource(R.string.stack_label, item.entries.map { stackEntryName(it, apps, hidden) }.joinToString())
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
            stringResource(content.block.label)
        }
    }
}
