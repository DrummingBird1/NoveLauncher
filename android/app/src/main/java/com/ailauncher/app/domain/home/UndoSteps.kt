package com.ailauncher.app.domain.home

/**
 * v20: the way back through the edits of one editing session, in memory only: what the open
 * layout looked like before each of the last [MAX_STEPS] edits.
 */
data class UndoSteps(
    /** Oldest first. */
    val layouts: List<HomeLayout> = emptyList(),
    /** How the last edit left the layout. One that looks different now was changed by something else. */
    private val latest: HomeLayout? = null,
    private val gesture: Any? = null,
) {
    /**
     * Remembers an edit that was stored. Edits with one [gesture] are one step: a drag of the
     * resize handle stores every size on its way.
     */
    fun after(
        before: HomeLayout,
        now: HomeLayout,
        gesture: Any? = null,
    ): UndoSteps {
        val known = if (latest != null && latest looksLike before) this else UndoSteps()
        val joins = gesture != null && gesture == known.gesture
        val steps = if (joins) known.layouts else known.layouts + before
        return UndoSteps(steps.withoutRepeats(now).takeLast(MAX_STEPS), now, gesture)
    }

    /**
     * The layout before the last edit, and the steps left after going there. Null when there is
     * no way back, also when the layout isn't the one those edits left.
     */
    fun back(now: HomeLayout): Pair<HomeLayout, UndoSteps>? {
        if (latest == null || !(latest looksLike now)) return null
        // An id that was given to an item is never given to another one.
        val previous = layouts.lastOrNull()?.copy(nextId = now.nextId) ?: return null
        return previous to UndoSteps(layouts.dropLast(1), previous)
    }

    /** For a change that can't be undone, like an uninstalled app: going back must not bring it in again. */
    fun map(change: (HomeLayout) -> HomeLayout): UndoSteps {
        val now = latest?.let(change) ?: return this
        return UndoSteps(layouts.map(change).withoutRepeats(now), now, gesture)
    }

    /** Leaves out the steps that would change nothing on screen. */
    private fun List<HomeLayout>.withoutRepeats(now: HomeLayout): List<HomeLayout> =
        filterIndexed { i, layout -> !(layout looksLike (getOrNull(i + 1) ?: now)) }

    private infix fun HomeLayout.looksLike(other: HomeLayout) = copy(nextId = other.nextId) == other

    companion object {
        const val MAX_STEPS = 30
    }
}
