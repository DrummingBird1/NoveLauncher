package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * v20: several home layouts side by side. The main one is stored as it has been since 11; the
 * others are one more settings group. Same rule as GridEngine: null means "refused".
 */

/** A layout saved under a name. Its [id] never changes and is never given again, so other settings can point at it. */
data class NamedLayout(
    val id: String,
    val name: String,
    val layout: HomeLayout,
)

/** Every home layout on this phone. The main one has no name of its own and can't be deleted. */
data class HomeLayouts(
    val main: HomeLayout,
    val saved: List<NamedLayout> = emptyList(),
    val activeId: String = MAIN,
) {
    /** The layout on screen, which is also the one being edited. */
    val active: HomeLayout get() = layout(activeId) ?: main

    val all: List<HomeLayout> get() = listOf(main) + saved.map { it.layout }

    fun layout(id: String): HomeLayout? = if (id == MAIN) main else saved.firstOrNull { it.id == id }?.layout

    companion object {
        const val MAIN = "main"
    }
}

fun HomeLayouts.editActive(change: (HomeLayout) -> HomeLayout?): HomeLayouts? {
    val next = change(active) ?: return null
    if (saved.none { it.id == activeId }) return copy(main = next)
    return copy(saved = saved.map { if (it.id == activeId) it.copy(layout = next) else it })
}

/** For what is true of the phone and not of one layout, like an uninstalled app. */
fun HomeLayouts.editEach(change: (HomeLayout) -> HomeLayout): HomeLayouts =
    copy(main = change(main), saved = saved.map { it.copy(layout = change(it.layout)) })

/** Saves a copy of the active layout under [name]. The active one stays active. */
fun HomeLayouts.saveCopy(
    id: String,
    name: String,
): HomeLayouts? {
    if (name.isBlank() || layout(id) != null) return null
    return copy(saved = saved + NamedLayout(id, name.trim(), active))
}

/** Adds [layout], made elsewhere, under [name] and opens it. The others stay as they are. */
fun HomeLayouts.addAndOpen(
    id: String,
    name: String,
    layout: HomeLayout,
): HomeLayouts? {
    if (name.isBlank() || layout(id) != null) return null
    return copy(saved = saved + NamedLayout(id, name.trim(), layout), activeId = id)
}

fun HomeLayouts.rename(
    id: String,
    name: String,
): HomeLayouts? {
    if (name.isBlank() || saved.none { it.id == id }) return null
    return copy(saved = saved.map { if (it.id == id) it.copy(name = name.trim()) else it })
}

/** Deleting the active layout goes back to the main one. */
fun HomeLayouts.delete(id: String): HomeLayouts? {
    if (saved.none { it.id == id }) return null
    return copy(saved = saved.filterNot { it.id == id }, activeId = if (id == activeId) HomeLayouts.MAIN else activeId)
}

/** Every widget id in these layouts. A copied layout has the same ids as the one it was copied from. */
fun List<HomeLayout>.widgetIds(): Set<Int> =
    flatMap { layout -> layout.zones.flatMap { layout.items(it) } }
        .mapNotNullTo(mutableSetOf()) { (it.content as? HomeContent.Widget)?.widgetId }

fun HomeLayouts.switchTo(id: String): HomeLayouts? = if (layout(id) == null) null else copy(activeId = id)

/**
 * The pages belong to the launcher, not to a layout, so one can be deleted while another layout
 * has things on it. They stay in that layout, and opening it brings the page back.
 */
fun PagesSettings.withPagesOf(layout: HomeLayout): PagesSettings {
    val here = (enabledPages + LauncherPage.BUILT_IN).mapTo(hashSetOf()) { it.id }
    val gridPages = enabledPages.count { it.id == LauncherPage.HOME.id || !it.isBuiltIn }
    val back =
        (layout.pages.filterValues { it.isNotEmpty() }.keys - here).mapIndexed { i, id ->
            customPages.firstOrNull { it.id == id } ?: LauncherPage(id, "${gridPages + i + 1}", "home", isBuiltIn = false)
        }
    // Beside Home and the user's other pages, not after Apps and News, or a swipe from Home wouldn't lead there.
    val home = enabledPages.indexOfFirst { it.id == LauncherPage.HOME.id }
    val at = if (home < 0) enabledPages.size else maxOf(home, enabledPages.indexOfLast { !it.isBuiltIn }) + 1
    return copy(
        enabledPages = enabledPages.take(at) + back + enabledPages.drop(at),
        customPages = (customPages + back).distinctBy { it.id },
    )
}

/**
 * The saved layouts as they are stored and backed up. Each layout is decoded on its own, so
 * that one this version can't read costs nothing but itself.
 */
@Serializable data class StoredLayouts(
    val activeId: String = HomeLayouts.MAIN,
    val layouts: List<StoredLayout> = emptyList(),
)

@Serializable data class StoredLayout(
    val id: String,
    val name: String,
    val layout: JsonElement,
)
