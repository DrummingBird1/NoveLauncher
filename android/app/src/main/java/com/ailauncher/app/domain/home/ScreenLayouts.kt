package com.ailauncher.app.domain.home

/*
 * v20: which layout each kind of screen shows. A screen points at one of the saved layouts, or at none,
 * and then it shows the opened one like every other. Turning the phone changes nothing here. Same rule
 * as GridEngine: null means "refused".
 */

/** In [HomeLayouts.screens] in the place of a layout: the launcher doesn't turn with the phone. */
const val KEEP_UPRIGHT = "@upright"

/** The layout [shape] has of its own, or null. One that is gone or can't be read doesn't count. */
fun HomeLayouts.ownId(shape: ScreenShape): String? = shape.key?.let(screens::get)?.takeIf { layout(it) != null }

/**
 * The one answer to "which layout is shown now". A screen's own layout comes before the time of day,
 * which only changes the opened one: what is arranged for another shape is wrong here at any hour.
 */
fun HomeLayouts.shownId(shape: ScreenShape): String = ownId(shape) ?: activeId

fun HomeLayouts.shown(shape: ScreenShape): HomeLayout = layout(shownId(shape)) ?: main

/** The opened layout and every screen's own, each once: the user's home in all its shapes. */
val HomeLayouts.idsInUse: Set<String> get() = setOf(activeId) + ScreenShape.entries.mapNotNull(::ownId)

val HomeLayouts.inUse: List<HomeLayout> get() = idsInUse.mapNotNull(::layout)

/** The layout to copy for another screen: not the one that is open only because of the time of day. */
val HomeLayouts.usualId: String get() = byMoment?.usualId?.takeIf { layout(it) != null } ?: activeId

/** Opened by hand on [shape]. A screen with a layout of its own changes only itself. */
fun HomeLayouts.open(
    id: String,
    shape: ScreenShape,
): HomeLayouts? = if (ownId(shape) == null) switchTo(id) else useFor(shape, id)

/** [layoutId] null: the same as always. The layout the screen had stays in the list. */
fun HomeLayouts.useFor(
    shape: ScreenShape,
    layoutId: String?,
): HomeLayouts? {
    val key = shape.key ?: return null
    if (layoutId == null) return copy(screens = screens - key)
    if (layout(layoutId) == null && !(layoutId == KEEP_UPRIGHT && shape == ScreenShape.LANDSCAPE)) return null
    return copy(screens = screens + (key to layoutId))
}

/** A new layout for [shape], copied from the usual one and arranged for it. */
fun HomeLayouts.addCopyFor(
    shape: ScreenShape,
    id: String,
    name: String,
    rowsThatFit: Int,
): HomeLayouts? {
    if (shape.key == null) return null
    return saveCopy(id, name, from = usualId)?.editLayout(id) { it.copyForScreen(rowsThatFit) }?.useFor(shape, id)
}

/**
 * What another app adds: to every layout in use, wherever there is room, since how the phone is held
 * at that moment is an accident. Null when none has room.
 */
fun HomeLayouts.addPinned(
    pageIds: List<String>,
    content: HomeContent,
    size: (HomeLayout) -> Pair<Int, Int> = { 1 to 1 },
): HomeLayouts? {
    val change = { layout: HomeLayout -> size(layout).let { (w, h) -> layout.addPinned(pageIds, content, w, h) } }
    return idsInUse
        .fold(this to false) { (all, added), id ->
            all.editLayout(id, change)?.let { it to true } ?: (all to added)
        }.let { (all, added) -> all.takeIf { added } }
}
