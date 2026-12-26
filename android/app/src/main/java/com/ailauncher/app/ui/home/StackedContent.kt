package com.ailauncher.app.ui.home

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.stackKey
import com.ailauncher.app.ui.LocalReduceMotion
import com.ailauncher.app.ui.gestures.HomeTouch
import com.ailauncher.app.ui.widgets.LongPressWidgetView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What a stack asks of the entry it draws. */
@Stable
class StackedEntry internal constructor(
    /** Whether any of it is in view. */
    val shows: Boolean,
    /** The entry's widget, which the stack asks whether it scrolls. */
    val onWidget: (LongPressWidgetView) -> Unit,
)

/**
 * v20: one place on the home screen, with one or several entries in it. A vertical swipe turns to the
 * next one and round again. One entry alone goes through here too: its widget's view then keeps its
 * parent when a second one joins, and doesn't come back blank.
 *
 * Every entry stays composed, sized and placed, so it is there at the first swipe. Those that can't be
 * seen have a lifecycle below STARTED, as pages out of view do, and their music, forecast or clock rests.
 *
 * [shown] are the entries that may be seen now, in order. [pageScrolls]: the page scrolls by itself, being
 * too tall for the screen, so only the strip along the dots turns the stack. Not [enabled] is while
 * arranging: then a mark says that there is more here than is shown.
 */
@Composable
fun StackedContent(
    item: HomeItem,
    shown: List<HomeContent>,
    fronts: StackFronts,
    enabled: Boolean,
    touch: HomeTouch,
    pageScrolls: () -> Boolean,
    label: @Composable (HomeContent) -> String,
    entry: @Composable (HomeContent, StackedEntry) -> Unit,
) {
    val front = fronts.front(item, shown) ?: return
    val scope = rememberCoroutineScope()
    val turn = remember { StackTurn(scope) }
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    val latest by rememberUpdatedState(item to shown)

    /** Shows the entry [by] places on, sliding there from where the finger left it. */
    fun go(by: Int) {
        val (place, entries) = latest
        val from = entries.indexOf(fronts.front(place, entries))
        if (by != 0 && entries.size > 1) {
            fronts.show(place.id, entries[(from + by).mod(entries.size)], SystemClock.elapsedRealtime())
            turn.offset -= by
        }
        turn.settle(animated = !reduceMotion)
    }
    val several = shown.size > 1
    // The front one first, so that a page appears as quickly as without stacks.
    var composeAll by remember { mutableStateOf(false) }
    LaunchedEffect(several) {
        if (several) delay(OTHERS_AFTER_MS)
        composeAll = several
    }
    LaunchedEffect(enabled) { if (!enabled) go(0) }
    val moving by remember { derivedStateOf { turn.offset != 0f } }

    Box(
        Modifier
            .fillMaxSize()
            .onPlaced { turn.place = it }
            // Clipping keeps touches off what is out of view, too.
            .then(if (several) Modifier.clipToBounds() else Modifier)
            .turnedBySwipes(
                turn = turn,
                touch = touch,
                enabled = rememberUpdatedState(enabled && several)::value,
                pageScrolls = rememberUpdatedState(pageScrolls).value,
                frontKey = { latest.let { (place, entries) -> fronts.front(place, entries) }?.stackKey },
                onTouched = { composeAll = true },
                onLifted = ::go,
            ),
    ) {
        // By key and not in the stack's order, or changing the order would move views in the tree.
        // And nothing but the key in the loop: next to a condition it no longer moves a view along with its entry.
        val composed = shown.filter { it == front || composeAll || moving }.sortedBy { it.stackKey }
        for (content in composed) {
            key(content.stackKey) {
                val shows = content == front || moving
                val owner = rememberLifecycleOwner(maxLifecycle = if (shows) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
                val index by rememberUpdatedState(shown.indexOf(content))
                val frontIndex by rememberUpdatedState(shown.indexOf(front))
                val count by rememberUpdatedState(shown.size)
                Box(
                    Modifier
                        .fillMaxSize()
                        .offset {
                            val height =
                                turn.place
                                    ?.takeIf { it.isAttached }
                                    ?.size
                                    ?.height ?: 0
                            IntOffset(0, (placeOf(index, frontIndex + turn.offset, count) * height).roundToInt())
                        }.then(if (shows) Modifier else Modifier.clearAndSetSemantics {}),
                    contentAlignment = Alignment.Center,
                ) {
                    val handle = remember(shows) { StackedEntry(shows) { turn.widgets[content.stackKey] = it } }
                    CompositionLocalProvider(LocalLifecycleOwner provides owner) { entry(content, handle) }
                }
            }
        }
        if (!enabled && shown.size < item.entries.size) HiddenEntryMark(Modifier.align(Alignment.TopEnd))
        if (several) {
            StackDots(
                position = shown.indexOf(front),
                count = shown.size,
                label = label(front),
                onTurn = ::go,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

/** How far a stack is turned from its front entry, in its own heights. */
@Stable
private class StackTurn(
    private val scope: CoroutineScope,
) {
    /** Positive towards the next entry. */
    var offset by mutableFloatStateOf(0f)
    var place: LayoutCoordinates? = null
    val widgets = mutableMapOf<String, LongPressWidgetView>()

    /** When the front widget last kept a drag for its own list. */
    var keptAt = 0L

    private var settling: Job? = null

    fun hold() {
        settling?.cancel()
    }

    fun settle(animated: Boolean) {
        settling?.cancel()
        if (offset == 0f) return
        if (!animated) {
            offset = 0f
            return
        }
        settling =
            scope.launch {
                animate(
                    offset,
                    0f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.002f),
                ) { value, _ ->
                    offset = value
                }
            }
    }

    /** Whether the widget [key] can scroll further at [at], a point of the stack. */
    fun widgetScrolls(
        key: String?,
        at: Offset,
        direction: Int,
    ): Boolean {
        val widget = widgets[key]?.takeIf { it.isAttachedToWindow } ?: return false
        val point = place?.takeIf { it.isAttached }?.localToWindow(at) ?: return false
        val corner = IntArray(2).also(widget::getLocationInWindow)
        return widget.scrollsAt(point.x - corner[0], point.y - corner[1], direction)
    }
}

/**
 * Reads the touch in the Initial pass: after the page, which knows of a second finger wherever it is, and
 * before the widget, which gets a cancel as soon as the stack consumes a movement.
 */
@Composable
private fun Modifier.turnedBySwipes(
    turn: StackTurn,
    touch: HomeTouch,
    enabled: () -> Boolean,
    pageScrolls: () -> Boolean,
    frontKey: () -> String?,
    onTouched: () -> Unit,
    onLifted: (by: Int) -> Unit,
): Modifier {
    val isEnabled by rememberUpdatedState(enabled)
    val pageMoves by rememberUpdatedState(pageScrolls)
    val front by rememberUpdatedState(frontKey)
    val touched by rememberUpdatedState(onTouched)
    val lifted by rememberUpdatedState(onLifted)
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    return pointerInput(turn, touch) {
        val strip = DOTS_STRIP.toPx()
        val flick = FLICK.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!isEnabled() || touch.twoFingers) return@awaitEachGesture
            touch.onOwnSwipes()
            touched()
            val fromEnd = if (rtl) down.position.x else size.width - down.position.x
            val quicklyAfterScroll = down.uptimeMillis - turn.keptAt < KEEPS_SCROLLING_MS
            var kept = false
            val decided =
                awaitDecision { dx, dy, fingers ->
                    stackTouch(
                        fingers = if (touch.twoFingers) 2 else fingers,
                        dx = dx,
                        dy = dy,
                        slop = viewConfiguration.touchSlop,
                        onStrip = fromEnd <= strip,
                        pageScrolls = pageMoves(),
                    ) { direction ->
                        // A few quick flicks to the end of a list must not turn the stack with the last one.
                        kept = quicklyAfterScroll || turn.widgetScrolls(front(), down.position, direction)
                        kept
                    }
                }
            if (decided != StackTouch.TURN) {
                if (kept) {
                    awaitAllUp()
                    turn.keptAt = currentEvent.changes.maxOf { it.uptimeMillis }
                }
                return@awaitEachGesture
            }
            turn.hold()
            var by = 0
            try {
                by = followFinger(turn, flick, isStopped = { !isEnabled() || touch.twoFingers })
            } finally {
                lifted(by)
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitDecision(decide: (dx: Float, dy: Float, fingers: Int) -> StackTouch): StackTouch {
    val start = currentEvent.changes.first { it.pressed }
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == start.id }
        if (change == null || !change.pressed) return StackTouch.LET_GO
        val moved = change.position - start.position
        val decision = decide(moved.x, moved.y, event.changes.count { it.pressed })
        if (decision != StackTouch.WAIT) {
            if (decision == StackTouch.TURN) event.changes.forEach { it.consume() }
            return decision
        }
    }
}

/** Moves the stack with the finger, one entry at most. Returns where it goes from there, as [turnAfter] does. */
private suspend fun AwaitPointerEventScope.followFinger(
    turn: StackTurn,
    flick: Float,
    isStopped: () -> Boolean,
): Int {
    val start = currentEvent.changes.firstOrNull { it.pressed } ?: return 0
    val from = turn.offset
    // What this finger did decides, not what is left to go of a turn it caught halfway.
    var moved = 0f
    var movedAt = start.uptimeMillis
    val height = size.height.coerceAtLeast(1).toFloat()
    val velocity = VelocityTracker()
    velocity.addPosition(start.uptimeMillis, start.position)
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == start.id } ?: return 0
        // The system takes a touch away by lifting it already consumed.
        val cancelled = !change.pressed && change.isConsumed
        event.changes.forEach { it.consume() }
        if (cancelled || isStopped() || event.changes.count { it.pressed } > 1) return 0
        if (!change.pressed) {
            // The tracker knows nothing of a finger that stopped before it lifted.
            val stopped = change.uptimeMillis - movedAt > STOPPED_MS
            return turnAfter(moved, if (stopped) 0f else -velocity.calculateVelocity().y, flick)
        }
        velocity.addPosition(change.uptimeMillis, change.position)
        movedAt = change.uptimeMillis
        moved = (start.position.y - change.position.y) / height
        turn.offset = (from + moved).coerceIn(-1f, 1f)
    }
}

private suspend fun AwaitPointerEventScope.awaitAllUp() {
    while (currentEvent.changes.any { it.pressed }) awaitPointerEvent(PointerEventPass.Final)
}

/** An entry of a hidden app goes with the others when the place is removed. Which app it is stays unsaid. */
@Composable
private fun HiddenEntryMark(modifier: Modifier) {
    Icon(
        Icons.Rounded.QuestionMark,
        stringResource(R.string.home_item_hidden),
        modifier
            .padding(4.dp)
            .size(20.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            .padding(2.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Says that there is more here and which one this is. To a screen reader it is the button for the next one. */
@Composable
private fun StackDots(
    position: Int,
    count: Int,
    label: String,
    onTurn: (by: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.stack_position, position + 1, count, label)
    val next = stringResource(R.string.stack_next)
    val previous = stringResource(R.string.stack_previous)
    Column(
        modifier
            .padding(end = 6.dp)
            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick(next) {
                    onTurn(1)
                    true
                }
                customActions =
                    listOf(
                        CustomAccessibilityAction(previous) {
                            onTurn(-1)
                            true
                        },
                    )
            }.padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(count) { i ->
            Box(Modifier.size(4.dp).background(Color.White.copy(alpha = if (i == position) 1f else 0.45f), CircleShape))
        }
    }
}

private val DOTS_STRIP = 24.dp

/** Per second. */
private val FLICK = 400.dp

/** As long as Compose's own drags wait before a finger counts as standing still. */
private const val STOPPED_MS = 40L

private const val OTHERS_AFTER_MS = 400L
private const val KEEPS_SCROLLING_MS = 600L
