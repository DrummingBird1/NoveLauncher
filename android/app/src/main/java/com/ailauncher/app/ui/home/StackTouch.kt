package com.ailauncher.app.ui.home

import kotlin.math.abs
import kotlin.math.sign

/** What a stack does with the touch so far: wait, leave it to the others, or turn. The last two hold until the finger lifts. */
internal enum class StackTouch { WAIT, LET_GO, TURN }

/**
 * v20: decides at the first movement past [slop]. Waiting to see whether the widget takes the touch
 * doesn't work: a list takes every vertical drag, even with nothing to scroll.
 *
 * [onStrip]: the finger landed on the strip along the dots, which always turns the stack.
 * [widgetScrolls] says whether the widget can scroll further: 1 for a finger going up, -1 for down.
 */
internal fun stackTouch(
    fingers: Int,
    dx: Float,
    dy: Float,
    slop: Float,
    onStrip: Boolean,
    pageScrolls: Boolean,
    widgetScrolls: (direction: Int) -> Boolean,
): StackTouch =
    when {
        // The launcher's own gestures.
        fingers > 1 -> StackTouch.LET_GO

        maxOf(abs(dx), abs(dy)) <= slop -> StackTouch.WAIT

        // The launcher's pages.
        abs(dx) >= abs(dy) -> StackTouch.LET_GO

        onStrip -> StackTouch.TURN

        pageScrolls || widgetScrolls(if (dy < 0) 1 else -1) -> StackTouch.LET_GO

        else -> StackTouch.TURN
    }

/**
 * Where a stack goes when the finger lifts: 1 to the next entry, -1 to the previous, 0 back.
 * [moved] is in stack heights and [velocity] in any unit [flick] is in, both positive towards the next.
 */
internal fun turnAfter(
    moved: Float,
    velocity: Float,
    flick: Float,
): Int =
    when {
        abs(velocity) >= flick -> if (velocity * moved > 0) sign(moved).toInt() else 0
        abs(moved) > TURN_SHARE -> sign(moved).toInt()
        else -> 0
    }

/** How many stack heights entry [index] is below the window, the shortest way around: two entries work both ways. */
internal fun placeOf(
    index: Int,
    position: Float,
    count: Int,
): Float {
    val below = (index - position).mod(count.toFloat())
    return if (below > count / 2f) below - count else below
}

private const val TURN_SHARE = 0.25f
