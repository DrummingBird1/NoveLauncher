package com.ailauncher.app.domain.models

import android.content.Context
import androidx.annotation.StringRes
import com.ailauncher.app.R
import kotlinx.serialization.Serializable

/*
 * Launcher page model + per-page layout.
 */

/**
 * Built-in pages are named from their [id] so the label follows the active locale; custom
 * pages show the user's [displayName]. The string resource is looked up, never stored:
 * resource ids change between builds, and a saved one crashed or mislabelled after an update.
 */
@Serializable data class LauncherPage(
    val id: String,
    val displayName: String,
    val iconName: String,
    val isBuiltIn: Boolean = true,
    val isRemovable: Boolean = true,
) {
    @get:StringRes
    val displayNameRes: Int?
        get() =
            when (id) {
                "home" -> R.string.page_home
                "apps" -> R.string.page_apps
                "news" -> R.string.page_news
                "personal" -> R.string.page_personal
                else -> null
            }

    fun localizedName(context: Context): String = displayNameRes?.let { context.getString(it) } ?: displayName

    companion object {
        val HOME = LauncherPage("home", "Home", "home", isRemovable = false)
        val APPS = LauncherPage("apps", "Apps", "apps")
        val NEWS = LauncherPage("news", "News", "newspaper")
        val PERSONAL = LauncherPage("personal", "Personal zone", "shield")
        val BUILT_IN = listOf(HOME, APPS, NEWS, PERSONAL)
    }
}

// dockApps: package names pinned from the long-press sheet (personal profile),
// at most PageLayoutSettings.MAX_DOCK_APPS. Only the "home" layout has a dock.
@Serializable data class PageLayoutSettings(
    val pageId: String = "home",
    val dockApps: List<String> = emptyList(),
) {
    companion object {
        const val MAX_DOCK_APPS = 5
    }
}

@Serializable data class PagesSettings(
    val enabledPages: List<LauncherPage> = listOf(LauncherPage.HOME, LauncherPage.APPS, LauncherPage.NEWS),
    val defaultPageId: String = "home",
    val customPages: List<LauncherPage> = emptyList(),
    val pageLayouts: Map<String, PageLayoutSettings> = emptyMap(),
    /** v20: deleted pages that a layout that isn't open still has things on, in the order they were deleted. */
    val removedPages: List<RemovedPage> = emptyList(),
) {
    /** The ids of the pages with a grid that are there to be seen, in order. */
    val gridPages: List<String> get() = enabledPages.filter { it.id == LauncherPage.HOME.id || !it.isBuiltIn }.map { it.id }
}

/** v20: what a deleted page was like, to come back that way. [position] is its place among the enabled ones, -1 if it was off. */
@Serializable data class RemovedPage(
    val page: LauncherPage,
    val position: Int,
)

/** v20: deletes a page the user made. */
fun PagesSettings.withoutPage(id: String): PagesSettings {
    val page = (enabledPages + customPages).firstOrNull { it.id == id } ?: return this
    return copy(
        enabledPages = enabledPages.filter { it.id != id },
        customPages = customPages.filter { it.id != id },
        removedPages = removedPages.filter { it.page.id != id } + RemovedPage(page, enabledPages.indexOfFirst { it.id == id }),
    )
}

/** v20: [id] if it is a grid page that is still there, else Home, so nothing is added where it can't be seen. */
fun PagesSettings.gridPage(id: String): String = enabledPages.firstOrNull { it.id == id && !it.isBuiltIn }?.id ?: LauncherPage.HOME.id

/** The home dock's packages in order, keeping only those in [present] (installed, personal profile, not hidden). */
fun PagesSettings.dockPackages(present: Set<String>): List<String> =
    pageLayouts[LauncherPage.HOME.id]
        ?.dockApps
        .orEmpty()
        .filter { it in present }
        .distinct()
