package com.ailauncher.app.domain.gestures

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Distances in pixels, times in milliseconds. */
class GestureLimits(
    /** How far a finger has to go for a swipe, a pinch or a turn. */
    val swipe: Float,
    /** A finger that moved less than this only tapped. */
    val touchSlop: Float,
    val doubleTapDistance: Float,
    val doubleTapGapMs: LongRange,
    val longPressMs: Long,
)

/** One finger in one event. [down] is false in the event that lifts it. */
class Finger(
    val id: Long,
    val x: Float,
    val y: Float,
    val down: Boolean = true,
)

/**
 * v20: tells the home-screen gestures apart from the positions and times of the fingers. It
 * only watches: scrolling, page swipes and taps on icons go on as if it weren't there.
 *
 * A touch lasts from the first finger down until every finger is up, and gives at most one
 * gesture. A second finger ends the one-finger gestures of that touch for good, so a pinch or
 * a two-finger swipe never also counts as a swipe.
 */
class HomeGestureRecognizer(
    private val limits: GestureLimits,
) {
    private enum class Phase { IDLE, ONE_FINGER, TWO_FINGERS, DONE }

    private class Track(
        val id: Long,
        val startX: Float,
        val startY: Float,
    ) {
        var x = startX
        var y = startY
        var travel = 0f
        val dx get() = x - startX
        val dy get() = y - startY

        fun moveTo(finger: Finger) {
            x = finger.x
            y = finger.y
            travel = maxOf(travel, hypot(dx, dy))
        }
    }

    private class Tap(
        val upAt: Long,
        val x: Float,
        val y: Float,
    )

    private var phase = Phase.IDLE
    private var startedAt = 0L
    private var atTop = false
    private var atBottom = false
    private var onEmptySpace = false
    private var onOwnSwipes = false
    private var first = Track(0, 0f, 0f)
    private var second: Track? = null

    /** The tap this touch may complete to a double tap, and the one the next touch may. */
    private var previousTap: Tap? = null
    private var lastTap: Tap? = null

    /** Whether a touch that a second finger has joined is still going on. */
    val twoFingers: Boolean get() = hadTwoFingers && phase != Phase.IDLE

    /** The same, and also true after that touch until the next one: its last event can be the one that gives the gesture. */
    val hadTwoFingers: Boolean get() = second != null

    /**
     * Feeds one event with every finger in it. [atTop] and [atBottom] say whether the grid can
     * scroll no further that way: a grid too tall for the screen scrolls, and a swipe that
     * starts away from its edge is that scroll.
     */
    fun onEvent(
        timeMs: Long,
        fingers: List<Finger>,
        atTop: Boolean = true,
        atBottom: Boolean = true,
    ): HomeGesture? {
        val down = fingers.filter { it.down }
        if (phase == Phase.IDLE) {
            val finger = down.firstOrNull() ?: return null
            begin(timeMs, finger, atTop, atBottom)
        }
        listOfNotNull(first, second).forEach { track -> fingers.firstOrNull { it.id == track.id }?.let(track::moveTo) }
        if (phase == Phase.ONE_FINGER && down.size > 1) secondFinger(timeMs, down)

        val gesture =
            when (phase) {
                Phase.ONE_FINGER -> oneFinger(timeMs, lifted = down.isEmpty())
                Phase.TWO_FINGERS -> second?.let { twoFingers(first, it) }
                else -> null
            }
        if (gesture != null || (phase == Phase.TWO_FINGERS && down.size != 2)) phase = Phase.DONE
        if (down.isEmpty()) phase = Phase.IDLE
        return gesture?.takeIf(::startedAtItsEdge)
    }

    /** The first finger landed on something that doesn't scroll with the grid, so no edge has to be reached first. */
    fun onFixedPart() {
        atTop = true
        atBottom = true
    }

    /** The first finger landed where there is no icon, widget or block. Only there does a tap count. */
    fun onEmptySpace() {
        onEmptySpace = true
    }

    /** The first finger landed on something that uses one-finger vertical swipes itself. Two fingers stay the launcher's. */
    fun onOwnSwipes() {
        onOwnSwipes = true
    }

    /** Something else took this touch: a widget's own list, edit mode, an open menu. */
    fun cancel() {
        lastTap = null
        if (phase != Phase.IDLE) phase = Phase.DONE
    }

    private fun begin(
        timeMs: Long,
        finger: Finger,
        atTop: Boolean,
        atBottom: Boolean,
    ) {
        phase = Phase.ONE_FINGER
        startedAt = timeMs
        this.atTop = atTop
        this.atBottom = atBottom
        onEmptySpace = false
        onOwnSwipes = false
        first = Track(finger.id, finger.x, finger.y)
        second = null
        previousTap = lastTap
        lastTap = null
    }

    private fun secondFinger(
        timeMs: Long,
        down: List<Finger>,
    ) {
        val pageIsMoving = timeMs - startedAt > SECOND_FINGER_MS && first.travel > limits.touchSlop && abs(first.dx) > abs(first.dy)
        val stillDown = down.firstOrNull { it.id == first.id }
        val other = down.firstOrNull { it.id != first.id }
        first = stillDown?.let { Track(it.id, it.x, it.y) } ?: first
        second = other?.let { Track(it.id, it.x, it.y) }
        phase = if (pageIsMoving || down.size > 2 || stillDown == null) Phase.DONE else Phase.TWO_FINGERS
    }

    private fun oneFinger(
        timeMs: Long,
        lifted: Boolean,
    ): HomeGesture? {
        if (first.isSideways()) {
            phase = Phase.DONE
            return null
        }
        if (first.isSwipe()) {
            // Two fingers never land at the same moment. A quick flick waits for the other one.
            if (!lifted && timeMs - startedAt < SECOND_FINGER_MS) return null
            if (onOwnSwipes) {
                phase = Phase.DONE
                return null
            }
            return if (first.dy < 0) HomeGesture.SWIPE_UP else HomeGesture.SWIPE_DOWN
        }
        return if (lifted) tap(timeMs) else null
    }

    private fun tap(timeMs: Long): HomeGesture? {
        if (!onEmptySpace || first.travel > limits.touchSlop || timeMs - startedAt >= limits.longPressMs) return null
        val before = previousTap
        if (before != null && startedAt - before.upAt in limits.doubleTapGapMs &&
            hypot(first.startX - before.x, first.startY - before.y) <= limits.doubleTapDistance
        ) {
            return HomeGesture.DOUBLE_TAP
        }
        lastTap = Tap(timeMs, first.x, first.y)
        return null
    }

    private fun twoFingers(
        a: Track,
        b: Track,
    ): HomeGesture? {
        if (a.isSwipe() && b.isSwipe() && a.dy * b.dy > 0) {
            return if (a.dy < 0) HomeGesture.TWO_FINGER_SWIPE_UP else HomeGesture.TWO_FINGER_SWIPE_DOWN
        }
        if (a.isSideways() && b.isSideways() && a.dx * b.dx > 0) {
            phase = Phase.DONE
            return null
        }
        // Fingers that mostly travel together are on their way to a swipe, however uneven.
        val apart = hypot(b.dx - a.dx, b.dy - a.dy) / 2
        val together = hypot(a.dx + b.dx, a.dy + b.dy) / 2
        if (apart < MIN_APART * together) return null

        val fromX = b.startX - a.startX
        val fromY = b.startY - a.startY
        val toX = b.x - a.x
        val toY = b.y - a.y
        val before = hypot(fromX, fromY)
        val now = hypot(toX, toY)
        val angle = abs(atan2(fromX * toY - fromY * toX, fromX * toX + fromY * toY))
        val closer = before - now
        val around = angle * (before + now) / 2
        return when {
            closer > limits.swipe && closer > before * MIN_PINCH && closer >= around -> HomeGesture.PINCH_IN
            angle > MIN_TURN && around > limits.swipe && around > abs(closer) -> HomeGesture.ROTATE
            else -> null
        }
    }

    private fun Track.isSwipe() = abs(dy) > limits.swipe && abs(dy) > 1.5f * abs(dx)

    private fun Track.isSideways() = abs(dx) > limits.swipe && abs(dx) > abs(dy)

    private fun startedAtItsEdge(gesture: HomeGesture): Boolean =
        when (gesture) {
            HomeGesture.SWIPE_UP, HomeGesture.TWO_FINGER_SWIPE_UP -> atBottom
            HomeGesture.SWIPE_DOWN, HomeGesture.TWO_FINGER_SWIPE_DOWN -> atTop
            else -> true
        }

    private companion object {
        /** The longest gap between the fingers of a two-finger flick. */
        const val SECOND_FINGER_MS = 60L

        /** How much of the movement must be the fingers' own, against what they do together. */
        const val MIN_APART = 0.7f

        /** The part of the distance between the fingers that a pinch has to close. */
        const val MIN_PINCH = 0.25f

        const val MIN_TURN = (40 * PI / 180).toFloat()
    }
}
