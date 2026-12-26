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
)

/** v20: [id] if it is a grid page that is still there, else Home, so nothing is added where it can't be seen. */
fun PagesSettings.gridPage(id: String): String = enabledPages.firstOrNull { it.id == id && !it.isBuiltIn }?.id ?: LauncherPage.HOME.id

/** The home dock's packages in order, keeping only those in [present] (installed, personal profile, not hidden). */
fun PagesSettings.dockPackages(present: Set<String>): List<String> =
    pageLayouts[LauncherPage.HOME.id]
        ?.dockApps
        .orEmpty()
        .filter { it in present }
        .distinct()
