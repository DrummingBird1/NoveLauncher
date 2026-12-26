package com.ailauncher.app.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.stackKey

/**
 * v20: which entry each stack shows, and since when. Not part of the layout: every swipe would be
 * a stored change and an undo step. It lives as long as the ViewModel, so also while the launcher
 * is locked; a fresh start shows the first entries.
 *
 * Copies of a layout share item ids. A key that isn't in the stack counts as nothing remembered.
 */
@Stable
class StackFronts {
    private class Front(
        val key: String,
        val since: Long,
    )

    private val fronts = mutableStateMapOf<Long, Front>()
    private val withDialog = mutableSetOf<Long>()

    /** One of [shown], which are the entries of [item] that may be seen now; null when there are none. */
    fun front(
        item: HomeItem,
        shown: List<HomeContent>,
    ): HomeContent? {
        val key = fronts[item.id]?.key
        return shown.firstOrNull { it.stackKey == key } ?: shown.firstOrNull()
    }

    fun show(
        id: Long,
        entry: HomeContent,
        now: Long,
    ) {
        fronts[id] = Front(entry.stackKey, now)
    }

    /** The front entry of [id] has a dialog open, which would rest with it if another one came to the front. */
    fun onDialog(
        id: Long,
        open: Boolean,
    ) {
        if (open) withDialog += id else withDialog -= id
    }

    /**
     * The user came back to the home screen: the stacks of [layout] that change by themselves show
     * their next entry. Not while something is being changed ([held]), not within a minute of their last change, by hand or not; and the first time
     * only starts that minute, so that a fresh start shows what comes first.
     */
    fun onReturn(
        layout: HomeLayout,
        held: Boolean,
        now: Long,
        shownOf: (HomeItem) -> List<HomeContent>,
    ) {
        if (held) return
        for (item in layout.zones.flatMap(layout::items).filter { it.autoChange && it.id !in withDialog }) {
            val shown = shownOf(item)
            val current = front(item, shown) ?: continue
            val last = fronts[item.id]
            when {
                last == null -> show(item.id, current, now)
                now - last.since >= MIN_TIME_BETWEEN_MS -> show(item.id, shown[(shown.indexOf(current) + 1) % shown.size], now)
            }
        }
    }

    private companion object {
        const val MIN_TIME_BETWEEN_MS = 60_000L
    }
}
