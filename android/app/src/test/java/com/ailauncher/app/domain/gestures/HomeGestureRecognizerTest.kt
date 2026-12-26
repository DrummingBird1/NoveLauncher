package com.ailauncher.app.domain.gestures

import com.ailauncher.app.domain.gestures.HomeGesture.DOUBLE_TAP
import com.ailauncher.app.domain.gestures.HomeGesture.PINCH_IN
import com.ailauncher.app.domain.gestures.HomeGesture.ROTATE
import com.ailauncher.app.domain.gestures.HomeGesture.SWIPE_DOWN
import com.ailauncher.app.domain.gestures.HomeGesture.SWIPE_UP
import com.ailauncher.app.domain.gestures.HomeGesture.TWO_FINGER_SWIPE_DOWN
import com.ailauncher.app.domain.gestures.HomeGesture.TWO_FINGER_SWIPE_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** The home-screen gestures one by one, and the pairs that are easy to mistake for each other. */
class HomeGestureRecognizerTest {
    private val recognizer =
        HomeGestureRecognizer(
            GestureLimits(swipe = 48f, touchSlop = 8f, doubleTapDistance = 100f, doubleTapGapMs = 40L..300L, longPressMs = 500L),
        )

    private var now = 1_000L
    private val seen = mutableListOf<HomeGesture>()

    private fun send(
        vararg fingers: Finger,
        atTop: Boolean = true,
        atBottom: Boolean = true,
    ) {
        recognizer.onEvent(now, fingers.toList(), atTop, atBottom)?.let { seen += it }
        now += FRAME_MS
    }

    /** One finger along [path], lifted at its end. */
    private fun oneFinger(
        vararg path: Pair<Float, Float>,
        ms: Long = 200,
        atTop: Boolean = true,
        atBottom: Boolean = true,
        emptySpace: Boolean = true,
    ) {
        val steps = (ms / FRAME_MS).toInt().coerceAtLeast(1)
        send(Finger(1, path[0].first, path[0].second), atTop = atTop, atBottom = atBottom)
        if (emptySpace) recognizer.onEmptySpace()
        for (step in 1..steps) {
            val (x, y) = along(path.toList(), step / steps.toFloat())
            send(Finger(1, x, y), atTop = atTop, atBottom = atBottom)
        }
        val (x, y) = path.last()
        send(Finger(1, x, y, down = false), atTop = atTop, atBottom = atBottom)
    }

    /** Two fingers, each given by its position at 0..1 of the way; the second lands [lateMs] after the first. */
    private fun twoFingers(
        a: (Float) -> Pair<Float, Float>,
        b: (Float) -> Pair<Float, Float>,
        ms: Long = 300,
        lateMs: Long = 0,
        atTop: Boolean = true,
        atBottom: Boolean = true,
    ) {
        fun finger(
            id: Long,
            at: Pair<Float, Float>,
            down: Boolean = true,
        ) = Finger(id, at.first, at.second, down)
        val steps = (ms / FRAME_MS).toInt()
        for (step in 0..steps) {
            val at = step / steps.toFloat()
            val second = if (step * FRAME_MS >= lateMs) finger(2, b(at)) else null
            send(*listOfNotNull(finger(1, a(at)), second).toTypedArray(), atTop = atTop, atBottom = atBottom)
        }
        send(finger(1, a(1f), down = false), finger(2, b(1f)), atTop = atTop, atBottom = atBottom)
        // The finger that is left wanders on before it lifts, as fingers do.
        val (x, y) = b(1f)
        for (step in 1..10) send(Finger(2, x, y + step * 12f), atTop = atTop, atBottom = atBottom)
        send(Finger(2, x, y + 120f, down = false), atTop = atTop, atBottom = atBottom)
    }

    private fun along(
        path: List<Pair<Float, Float>>,
        part: Float,
    ): Pair<Float, Float> {
        val at = part * (path.size - 1)
        val leg = at.toInt().coerceAtMost(path.size - 2)
        return line(path[leg], path[leg + 1])(at - leg)
    }

    private fun line(
        from: Pair<Float, Float>,
        to: Pair<Float, Float>,
    ): (Float) -> Pair<Float, Float> = { from.first + (to.first - from.first) * it to from.second + (to.second - from.second) * it }

    /** A finger [radius] from (200, 400), turning from [fromDegrees] by [byDegrees]. */
    private fun arc(
        radius: Float,
        fromDegrees: Double,
        byDegrees: Double,
    ): (Float) -> Pair<Float, Float> =
        {
            val angle = Math.toRadians(fromDegrees + byDegrees * it)
            200f + radius * cos(angle).toFloat() to 400f + radius * sin(angle).toFloat()
        }

    private fun expect(vararg gestures: HomeGesture) = assertEquals(gestures.toList(), seen.toList())

    // One finger

    @Test fun `a swipe up and a swipe down`() {
        oneFinger(200f to 600f, 200f to 400f)
        oneFinger(200f to 200f, 210f to 400f)
        expect(SWIPE_UP, SWIPE_DOWN)
    }

    @Test fun `a long swipe that turns back is still one gesture`() {
        oneFinger(200f to 200f, 200f to 500f, 200f to 100f, ms = 600)
        expect(SWIPE_DOWN)
    }

    @Test fun `a very quick flick counts when the finger lifts`() {
        send(Finger(1, 200f, 600f))
        send(Finger(1, 200f, 500f))
        expect()
        send(Finger(1, 200f, 480f, down = false))
        expect(SWIPE_UP)
    }

    @Test fun `a short or a slanted move is no swipe`() {
        oneFinger(200f to 600f, 200f to 560f)
        oneFinger(200f to 600f, 260f to 540f)
        expect()
    }

    @Test fun `a page swipe that bends up or down is no swipe`() {
        oneFinger(300f to 400f, 200f to 390f, 190f to 100f, ms = 400)
        oneFinger(300f to 400f, 200f to 410f, 190f to 700f, ms = 400)
        expect()
    }

    @Test fun `scrolling the grid is no swipe, until it is at its edge`() {
        oneFinger(200f to 600f, 200f to 300f, atTop = true, atBottom = false)
        oneFinger(200f to 300f, 200f to 600f, atTop = false, atBottom = true)
        expect()
        oneFinger(200f to 600f, 200f to 300f, atTop = false, atBottom = true)
        oneFinger(200f to 300f, 200f to 600f, atTop = true, atBottom = false)
        expect(SWIPE_UP, SWIPE_DOWN)
    }

    @Test fun `a scroll that reaches the edge half way is no swipe`() {
        send(Finger(1, 200f, 200f), atTop = false)
        for (step in 1..20) send(Finger(1, 200f, 200f + step * 15f), atTop = step > 5)
        send(Finger(1, 200f, 500f, down = false), atTop = true)
        expect()
    }

    @Test fun `a widget that takes the touch for its own list ends it`() {
        send(Finger(1, 200f, 200f))
        send(Finger(1, 200f, 220f))
        recognizer.cancel()
        for (step in 1..20) send(Finger(1, 200f, 220f + step * 15f))
        send(Finger(1, 200f, 520f, down = false))
        expect()
        oneFinger(200f to 200f, 200f to 400f)
        expect(SWIPE_DOWN)
    }

    // Double tap

    @Test fun `over a stack one finger up or down is no gesture`() {
        send(Finger(1, 200f, 600f))
        recognizer.onOwnSwipes()
        for (step in 1..20) send(Finger(1, 200f, 600f - step * 15f))
        send(Finger(1, 200f, 300f, down = false))
        expect()
        oneFinger(200f to 600f, 200f to 400f)
        expect(SWIPE_UP)
    }

    @Test fun `over a stack two fingers still count, also when the second lands late`() {
        for (second in 0..3) {
            seen.clear()
            now += 1_000
            // A fast first finger is past every limit before the second one lands.
            for (step in 0..20) {
                val y = 200f + step * 20f
                send(*listOfNotNull(Finger(1, 200f, y), Finger(2, 300f, y).takeIf { step >= second }).toTypedArray())
                if (step == 0) recognizer.onOwnSwipes()
            }
            send(Finger(1, 200f, 600f, down = false), Finger(2, 300f, 600f, down = false))
            expect(TWO_FINGER_SWIPE_DOWN)
        }
    }

    private fun tap(
        x: Float = 200f,
        y: Float = 400f,
        emptySpace: Boolean = true,
        ms: Long = 60,
    ) = oneFinger(x to y, x + 2f to y, ms = ms, emptySpace = emptySpace)

    @Test fun `two taps are a double tap, three are still one`() {
        tap()
        expect()
        now += 100
        tap(230f, 420f)
        expect(DOUBLE_TAP)
        now += 100
        tap()
        expect(DOUBLE_TAP)
    }

    @Test fun `taps too far apart in time or place are no double tap`() {
        tap()
        now += 400
        tap()
        now += 400
        tap(50f, 100f)
        now += 100
        tap(350f, 700f)
        expect()
    }

    @Test fun `taps on icons are no double tap`() {
        tap(emptySpace = false)
        now += 100
        tap(emptySpace = false)
        now += 100
        tap()
        expect()
    }

    @Test fun `a long press or a swipe between the taps breaks them up`() {
        tap()
        now += 100
        tap(ms = 700)
        now += 100
        tap()
        now += 100
        oneFinger(200f to 400f, 230f to 400f, ms = 60)
        now += 100
        tap()
        expect()
    }

    // Two fingers

    @Test fun `two fingers up and two fingers down`() {
        twoFingers(line(120f to 600f, 120f to 350f), line(260f to 620f, 265f to 380f))
        twoFingers(line(120f to 200f, 125f to 450f), line(260f to 220f, 260f to 460f))
        expect(TWO_FINGER_SWIPE_UP, TWO_FINGER_SWIPE_DOWN)
    }

    @Test fun `a quick two-finger flick whose second finger lands late is not a one-finger swipe`() {
        twoFingers(line(120f to 200f, 120f to 500f), line(260f to 220f, 260f to 520f), ms = 160, lateMs = 40)
        expect(TWO_FINGER_SWIPE_DOWN)
    }

    @Test fun `fingers at different speeds still swipe together`() {
        twoFingers(line(120f to 600f, 120f to 300f), line(260f to 620f, 260f to 480f))
        expect(TWO_FINGER_SWIPE_UP)
    }

    @Test fun `two fingers scrolling the grid are no swipe`() {
        twoFingers(line(120f to 600f, 120f to 300f), line(260f to 620f, 260f to 320f), atBottom = false)
        expect()
    }

    @Test fun `two fingers sideways turn the page and nothing else`() {
        twoFingers(line(100f to 400f, 300f to 380f), line(120f to 600f, 320f to 590f))
        expect()
    }

    @Test fun `a pinch in any direction, with both fingers or with one`() {
        twoFingers(line(60f to 400f, 170f to 400f), line(340f to 400f, 230f to 400f))
        twoFingers(line(200f to 250f, 200f to 370f), line(200f to 550f, 200f to 430f))
        twoFingers(line(80f to 600f, 160f to 480f), line(320f to 240f, 240f to 360f))
        twoFingers(line(200f to 600f, 200f to 600f), line(200f to 250f, 200f to 520f))
        expect(PINCH_IN, PINCH_IN, PINCH_IN, PINCH_IN)
    }

    @Test fun `a pinch that turns a little is still a pinch`() {
        val a = arc(140f, 180.0, 20.0)
        val b = arc(140f, 0.0, 20.0)

        fun closing(finger: (Float) -> Pair<Float, Float>): (Float) -> Pair<Float, Float> =
            { part ->
                val (x, y) = finger(part)
                val left = 1f - 0.7f * part
                200f + (x - 200f) * left to 400f + (y - 400f) * left
            }
        twoFingers(closing(a), closing(b))
        expect(PINCH_IN)
    }

    @Test fun `spreading the fingers is no gesture`() {
        twoFingers(line(180f to 400f, 40f to 400f), line(220f to 400f, 360f to 400f))
        expect()
    }

    @Test fun `a turn either way, or around one finger that stays`() {
        twoFingers(arc(110f, 200.0, 70.0), arc(110f, 20.0, 70.0))
        twoFingers(arc(110f, 200.0, -70.0), arc(110f, 20.0, -70.0))
        twoFingers({ 200f to 400f }, arc(200f, 0.0, 70.0))
        expect(ROTATE, ROTATE, ROTATE)
    }

    @Test fun `a turn that closes a little is still a turn`() {
        twoFingers(
            { part -> arc(120f - 25f * part, 200.0, 80.0)(part) },
            { part -> arc(120f - 25f * part, 20.0, 80.0)(part) },
        )
        expect(ROTATE)
    }

    @Test fun `a small turn is no gesture`() {
        twoFingers(arc(110f, 200.0, 25.0), arc(110f, 20.0, 25.0))
        expect()
    }

    @Test fun `resting two fingers is no gesture`() {
        twoFingers({ 120f to 400f }, { 260f to 420f }, ms = 800)
        expect()
    }

    @Test fun `a second finger after a swipe adds nothing`() {
        send(Finger(1, 200f, 600f))
        for (step in 1..10) send(Finger(1, 200f, 600f - step * 10f))
        expect(SWIPE_UP)
        for (step in 1..20) send(Finger(1, 200f, 500f - step * 10f), Finger(2, 300f, 500f - step * 10f))
        send(Finger(1, 200f, 300f, down = false), Finger(2, 300f, 300f, down = false))
        expect(SWIPE_UP)
    }

    @Test fun `a second finger during a page swipe adds nothing`() {
        send(Finger(1, 300f, 400f))
        for (step in 1..10) send(Finger(1, 300f - step * 4f, 400f))
        for (step in 1..20) send(Finger(1, 260f, 400f), Finger(2, 60f + step * 8f, 400f))
        send(Finger(1, 260f, 400f, down = false), Finger(2, 220f, 400f, down = false))
        expect()
    }

    @Test fun `a third finger ends the touch`() {
        send(Finger(1, 100f, 200f), Finger(2, 200f, 200f))
        for (step in 1..20) {
            val y = 200f + step * 12f
            send(Finger(1, 100f, y), Finger(2, 200f, y), Finger(3, 300f, y))
        }
        send(Finger(1, 100f, 440f, down = false), Finger(2, 200f, 440f, down = false), Finger(3, 300f, 440f, down = false))
        expect()
    }

    @Test fun `it says when a second finger is part of the touch`() {
        send(Finger(1, 100f, 200f))
        assertFalse(recognizer.twoFingers)
        send(Finger(1, 100f, 200f), Finger(2, 200f, 200f))
        assertTrue(recognizer.twoFingers)
        send(Finger(1, 100f, 200f, down = false), Finger(2, 200f, 200f))
        assertTrue("the finger that is left is still part of it", recognizer.twoFingers)
        send(Finger(2, 200f, 200f, down = false))
        send(Finger(3, 100f, 200f))
        assertFalse(recognizer.twoFingers)
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
