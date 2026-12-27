package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.withoutPage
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

/**
 * v20: a layout that is open because of the time of day (see domain/moments), and [usualId], the one
 * that comes back when that moment is over. [pages]: the pages that are there only for this layout,
 * since they were deleted while another one was open; they go away again with the moment.
 */
@Serializable data class ShownByMoment(
    val momentId: String,
    val layoutId: String,
    val usualId: String,
    val pages: Set<String> = emptySet(),
)

/** Every home layout on this phone. The main one has no name of its own and can't be deleted. */
data class HomeLayouts(
    val main: HomeLayout,
    val saved: List<NamedLayout> = emptyList(),
    val activeId: String = MAIN,
    val byMoment: ShownByMoment? = null,
    /** v20: [ScreenShape.key] to what that screen shows instead of the opened layout, see ScreenLayouts.kt. */
    val screens: Map<String, String> = emptyMap(),
) {
    /** The opened layout, by hand or by the time of day. On screen wherever the screen has none of its own. */
    val active: HomeLayout get() = layout(activeId) ?: main

    val all: List<HomeLayout> get() = listOf(main) + saved.map { it.layout }

    fun layout(id: String): HomeLayout? = if (id == MAIN) main else saved.firstOrNull { it.id == id }?.layout

    companion object {
        const val MAIN = "main"
    }
}

fun HomeLayouts.editActive(change: (HomeLayout) -> HomeLayout?): HomeLayouts? = editLayout(activeId, change)

fun HomeLayouts.editLayout(
    id: String,
    change: (HomeLayout) -> HomeLayout?,
): HomeLayouts? {
    val next = layout(id)?.let(change) ?: return null
    if (id == HomeLayouts.MAIN) return copy(main = next)
    return copy(saved = saved.map { if (it.id == id) it.copy(layout = next) else it })
}

/** For what is true of the phone and not of one layout, like an uninstalled app. */
fun HomeLayouts.editEach(change: (HomeLayout) -> HomeLayout): HomeLayouts =
    copy(main = change(main), saved = saved.map { it.copy(layout = change(it.layout)) })

/** Saves a copy of the layout [from] under [name]. What is open stays open. */
fun HomeLayouts.saveCopy(
    id: String,
    name: String,
    from: String = activeId,
): HomeLayouts? {
    if (name.isBlank() || layout(id) != null) return null
    return copy(saved = saved + NamedLayout(id, name.trim(), layout(from) ?: return null))
}

/** Adds [layout], made elsewhere, under [name] and opens it. The others stay as they are. */
fun HomeLayouts.addAndOpen(
    id: String,
    name: String,
    layout: HomeLayout,
): HomeLayouts? {
    if (name.isBlank() || layout(id) != null) return null
    return copy(saved = saved + NamedLayout(id, name.trim(), layout)).switchTo(id)
}

/**
 * Deletes the layout [id] that [addAndOpen] added, and brings back what it took the place of: [openId]
 * was open then, and [usualId] is the same, or the one to come after the moment of that time.
 */
fun HomeLayouts.takeBack(
    id: String,
    openId: String,
    usualId: String,
): HomeLayouts? {
    val left = delete(id) ?: return null

    fun orMain(other: String) = if (left.layout(other) == null) HomeLayouts.MAIN else other
    val moment = byMoment?.let { if (it.usualId == id) it.copy(usualId = orMain(usualId)) else it }
    val open =
        when {
            activeId != id -> activeId
            moment?.layoutId == id -> moment.usualId
            moment?.layoutId == openId -> openId
            else -> usualId
        }
    return left.copy(activeId = orMain(open), byMoment = moment)
}

/** [wanted], or with the first number that makes it a name no saved layout has. */
fun HomeLayouts.freeName(wanted: String): String =
    (sequenceOf(wanted) + generateSequence(2) { it + 1 }.map { "$wanted $it" }).first { name -> saved.none { it.name == name } }

/** For a change that takes away much of the layout [id]: first saves it as it is, under [name] or that with a number. */
fun HomeLayouts.editKeepingCopy(
    id: String,
    copyId: String,
    name: String,
    change: (HomeLayout) -> HomeLayout?,
): HomeLayouts? = saveCopy(copyId, freeName(name.trim()), from = id)?.editLayout(id, change)

fun HomeLayouts.rename(
    id: String,
    name: String,
): HomeLayouts? {
    if (name.isBlank() || saved.none { it.id == id }) return null
    return copy(saved = saved.map { if (it.id == id) it.copy(name = name.trim()) else it })
}

/** Deleting the active layout goes back to the main one, and a screen that had it shows the opened one. */
fun HomeLayouts.delete(id: String): HomeLayouts? {
    if (saved.none { it.id == id }) return null
    return copy(
        saved = saved.filterNot { it.id == id },
        activeId = if (id == activeId) HomeLayouts.MAIN else activeId,
        screens = screens.filterValues { it != id },
    )
}

/** Every widget id in these layouts. A copied layout has the same ids as the one it was copied from. */
fun List<HomeLayout>.widgetIds(): Set<Int> =
    flatMap { it.allContents() }.mapNotNullTo(mutableSetOf()) { (it as? HomeContent.Widget)?.widgetId }

/** Opened by hand. During a moment with a layout of its own, this is also the one that comes back after it. */
fun HomeLayouts.switchTo(id: String): HomeLayouts? {
    if (layout(id) == null) return null
    return copy(activeId = id, byMoment = byMoment?.let { if (id == it.layoutId) it else it.copy(usualId = id) })
}

/**
 * The pages belong to the launcher, not to a layout, so one can be deleted while another layout
 * has things on it. They stay in that layout, and opening it brings the page back, as it was.
 */
fun PagesSettings.withPagesOf(layout: HomeLayout): PagesSettings {
    val here = (enabledPages + LauncherPage.BUILT_IN).mapTo(hashSetOf()) { it.id }
    val missing = layout.usedPages() - here
    val removed = removedPages.filter { it.page.id in missing }
    // The last one deleted comes back first, since its place is from when the others were gone already.
    val enabled =
        removed.asReversed().fold(enabledPages) { pages, (page, position) ->
            val at = if (position in pages.indices) position else pages.size
            pages.take(at) + page + pages.drop(at)
        }
    val gridPages = copy(enabledPages = enabled).gridPages.size
    val back =
        (missing - removed.map { it.page.id }.toSet()).mapIndexed { i, id ->
            customPages.firstOrNull { it.id == id } ?: LauncherPage(id, "${gridPages + i + 1}", "home", isBuiltIn = false)
        }
    // Beside Home and the user's other pages, not after Apps and News, or a swipe from Home wouldn't lead there.
    val home = enabled.indexOfFirst { it.id == LauncherPage.HOME.id }
    val at = if (home < 0) enabled.size else maxOf(home, enabled.indexOfLast { !it.isBuiltIn }) + 1
    return copy(
        enabledPages = enabled.take(at) + back + enabled.drop(at),
        customPages = (customPages + removed.map { it.page } + back).distinctBy { it.id },
        removedPages = removedPages - removed.toSet(),
    )
}

private fun HomeLayout.usedPages(): Set<String> = pages.filterValues { it.isNotEmpty() }.keys

/** Forgets the deleted pages that only the layouts in use had things on: they lose those with the page. */
fun PagesSettings.withRemovedPagesFor(layouts: HomeLayouts): PagesSettings {
    val inUse = layouts.idsInUse
    val others =
        listOfNotNull(layouts.main.takeIf { HomeLayouts.MAIN !in inUse }) + layouts.saved.filter { it.id !in inUse }.map { it.layout }
    val used = others.flatMapTo(hashSetOf()) { it.usedPages() }
    return copy(removedPages = removedPages.filter { it.page.id in used })
}

/** For a restored backup: remembers the pages of [phone] that it doesn't have, for the layouts that stay on the phone. */
fun PagesSettings.rememberingPagesOf(phone: PagesSettings): PagesSettings {
    val here = (enabledPages + customPages + removedPages.map { it.page }).mapTo(hashSetOf()) { it.id }
    val gone = (phone.enabledPages + phone.customPages).filter { !it.isBuiltIn && it.id !in here }
    val remembered = gone.fold(phone) { pages, page -> pages.withoutPage(page.id) }.removedPages
    return copy(removedPages = removedPages + remembered.filter { it.page.id !in here })
}

/**
 * The saved layouts as they are stored and backed up. Each layout is decoded on its own, so
 * that one this version can't read costs nothing but itself.
 */
@Serializable data class StoredLayouts(
    val activeId: String = HomeLayouts.MAIN,
    val layouts: List<StoredLayout> = emptyList(),
    val byMoment: ShownByMoment? = null,
    /** Kept as it is, also what this version doesn't know. Strings, since an unknown enum constant would cost the whole group. */
    val screens: Map<String, String> = emptyMap(),
)

@Serializable data class StoredLayout(
    val id: String,
    val name: String,
    val layout: JsonElement,
)
