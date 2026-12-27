package com.ailauncher.app.ui.gestures

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.gestures.Finger
import com.ailauncher.app.domain.gestures.GestureLimits
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.HomeGestureRecognizer
import com.ailauncher.app.domain.models.AppInfo

/** v20: the touch in progress on the home screen, shared by its pages, the dock, their icons and their widgets. */
class HomeTouch(
    limits: GestureLimits,
) {
    internal val recognizer = HomeGestureRecognizer(limits)

    /** The app whose icon the first finger landed on. */
    internal var icon: AppInfo? = null

    /** Where the gestures are read. The fingers are measured on the screen. */
    internal var reader: LayoutCoordinates? = null

    /** A finger held still while another one moves is part of a gesture, not a long press. */
    val twoFingers: Boolean get() = recognizer.twoFingers

    /** The finger that just landed is on a stack, which turns with a swipe up or down. */
    fun onOwnSwipes() = recognizer.onOwnSwipes()

    /** A widget took the touch to scroll its own list. */
    fun cancel() = recognizer.cancel()
}

@Composable
fun rememberHomeTouch(): HomeTouch {
    val density = LocalDensity.current
    val view = LocalViewConfiguration.current
    return remember(density, view) {
        with(density) {
            HomeTouch(
                GestureLimits(
                    swipe = 48.dp.toPx(),
                    touchSlop = view.touchSlop,
                    doubleTapDistance = 100.dp.toPx(),
                    doubleTapGapMs = view.doubleTapMinTimeMillis..view.doubleTapTimeoutMillis,
                    longPressMs = view.longPressTimeoutMillis,
                ),
            )
        }
    }
}

/**
 * Reads the home gestures from the raw pointer stream in the Initial pass, without consuming
 * anything, so icons, widgets and scrolling still work. [onGesture] returns whether the gesture
 * did something. Only after a two-finger gesture that did, the rest of that touch is consumed:
 * the fingers still have to lift, and one of them may be on an icon.
 *
 * Nothing is recognised while [blocked]. It is for the pages and the dock together, with
 * [homeEmptySpace] on each of them. [gridScroll] is that of the page on screen.
 */
@Composable
fun Modifier.homeGestures(
    touch: HomeTouch,
    gridScroll: () -> GridScroll?,
    blocked: () -> Boolean,
    onGesture: (HomeGesture, AppInfo?) -> Boolean,
): Modifier {
    // pointerInput must be keyed by something stable, so it reads the latest callbacks through these.
    val isBlocked by rememberUpdatedState(blocked)
    val perform by rememberUpdatedState(onGesture)
    val latestScroll by rememberUpdatedState(gridScroll)
    return onPlaced { touch.reader = it }
        .pointerInput(touch) {
            awaitPointerEventScope {
                var consumeRest = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.all { it.changedToDownIgnoreConsumed() }) {
                        touch.icon = null
                        consumeRest = false
                    }
                    val scroll = latestScroll()
                    val gesture =
                        touch.recognizer.onEvent(
                            timeMs = event.changes.maxOf { it.uptimeMillis },
                            fingers = event.changes.map(touch::fingerOf),
                            atTop = scroll?.canScrollBackward != true,
                            atBottom = scroll?.canScrollForward != true,
                        )
                    if (isBlocked() || event.isCancel()) {
                        touch.cancel()
                    } else if (gesture != null && perform(gesture, touch.icon)) {
                        consumeRest = touch.recognizer.hadTwoFingers
                    }
                    if (consumeRest) event.changes.forEach { it.consume() }
                }
            }
        }
}

/** The empty space of a grid page or of the dock: a long press there opens the menu, and only there does a tap count. */
@Composable
fun Modifier.homeEmptySpace(
    touch: HomeTouch,
    blocked: () -> Boolean,
    onLongPress: () -> Unit,
): Modifier {
    val isBlocked by rememberUpdatedState(blocked)
    val longPress by rememberUpdatedState(onLongPress)
    return pointerInput(touch) {
        detectTapGestures(onLongPress = { if (!isBlocked() && !touch.twoFingers) longPress() })
    }.pointerInput(touch) {
        // Inside homeGestures and the detector above: sees a first finger that no icon, widget or block took.
        awaitEachGesture {
            awaitFirstDown()
            touch.recognizer.onEmptySpace()
        }
    }
}

private fun HomeTouch.fingerOf(change: PointerInputChange): Finger {
    val at = reader?.takeIf { it.isAttached }?.localToRoot(change.position) ?: change.position
    return Finger(change.id.value, at.x, at.y, change.pressed)
}

/** The system took the touch away. Compose reports that as fingers lifting, already consumed. */
private fun PointerEvent.isCancel() = changes.any { !it.pressed && it.previousPressed && it.isConsumed }

/** For the dock: it stays put while the grid above it scrolls, so a swipe that starts on it is never that scroll. */
fun Modifier.gestureDock(touch: HomeTouch): Modifier =
    pointerInput(touch) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!touch.twoFingers) touch.recognizer.onFixedPart()
        }
    }

/** Tells [touch] that the first finger is on the icon of [app], which may have its own swipe up. */
fun Modifier.gestureIcon(
    touch: HomeTouch,
    app: AppInfo,
): Modifier =
    pointerInput(touch, app) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!touch.twoFingers) touch.icon = app
        }
    }
