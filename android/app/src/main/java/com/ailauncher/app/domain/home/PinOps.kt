package com.ailauncher.app.domain.home

/*
 * v11: items other apps ask to pin, and the launcher's record of which shortcuts to keep.
 */

/**
 * Puts a pinned item on the first of [pageIds] with room for it, as large as fits up to
 * [spanX] by [spanY]. A shortcut already on the home screen is not added twice. Null when
 * no page has room.
 */
fun HomeLayout.addPinned(
    pageIds: List<String>,
    content: HomeContent,
    spanX: Int = 1,
    spanY: Int = 1,
): HomeLayout? {
    if (content is HomeContent.Shortcut && zones.any { zone -> items(zone).any { it.content.sameShortcut(content) } }) return this
    val sizes = sizesUpTo(spanX.coerceIn(1, columns), spanY.coerceIn(1, rows))
    return pageIds.firstNotNullOfOrNull { page ->
        sizes.firstNotNullOfOrNull { (w, h) -> add(page, content, w, h) }
    }
}

/** Every shortcut on the home screen, on any page or the dock. */
fun HomeLayout.shortcuts(): List<HomeContent.Shortcut> = zones.flatMap { items(it) }.mapNotNull { it.content as? HomeContent.Shortcut }

/** The ids of [packageName]'s shortcuts that are on the home screen: the ones to keep pinned. */
fun HomeLayout.shortcutIds(
    packageName: String,
    userSerial: Long,
): List<String> =
    shortcuts()
        .filter { it.packageName == packageName && it.userSerial == userSerial }
        .map { it.shortcutId }
        .distinct()

private fun HomeContent.sameShortcut(other: HomeContent.Shortcut): Boolean =
    this is HomeContent.Shortcut &&
        packageName == other.packageName &&
        shortcutId == other.shortcutId &&
        userSerial == other.userSerial
