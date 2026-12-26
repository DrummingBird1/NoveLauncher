package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.RemoteViews
import android.widget.StackView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlin.math.abs

/** v11: a widget host whose views also notice a long press, to arrange the widget. */
class LauncherWidgetHost(
    context: Context,
    hostId: Int,
) : AppWidgetHost(context, hostId) {
    private val handedOut = mutableSetOf<Int>()

    /** v20: the ids given out since the launcher started. One may still be on its way to the home screen. */
    val beingAdded: Set<Int> get() = handedOut

    override fun allocateAppWidgetId(): Int = super.allocateAppWidgetId().also(::keep)

    /** The same for an id that an add was waiting on when the process died. */
    fun keep(widgetId: Int) {
        handedOut += widgetId
    }

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = LongPressWidgetView(context)
}

/**
 * The widget's own buttons and lists consume touches, so the press is watched on the way
 * to them. Once it fires, the rest of the gesture is taken from the widget: no click.
 */
class LongPressWidgetView(
    context: Context,
) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null

    /** A list inside the widget took the current gesture. */
    var onScrollClaimed: (() -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val longPress =
        Runnable {
            val action = onLongPress ?: return@Runnable
            fired = true
            action()
        }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return fired
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return true
    }

    private fun track(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(longPress)
                fired = false
                downX = event.x
                downY = event.y
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }

            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) removeCallbacks(longPress)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(longPress)
            }
        }
    }

    // A list inside the widget took the gesture to scroll.
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept) {
            removeCallbacks(longPress)
            onScrollClaimed?.invoke()
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    /**
     * v20: whether something under this point can still scroll: [direction] 1 is what a finger going up
     * asks for, -1 a finger going down.
     */
    fun scrollsAt(
        x: Float,
        y: Float,
        direction: Int,
    ): Boolean = scrolls(this, x, y, direction)

    private fun scrolls(
        view: View,
        x: Float,
        y: Float,
        direction: Int,
    ): Boolean {
        if (view.visibility != VISIBLE || x < 0 || y < 0 || x >= view.width || y >= view.height) return false
        // A StackView turns its own cards with vertical swipes, and doesn't say so.
        if (view is StackView || view.canScrollVertically(direction)) return true
        if (view is AbsListView && view.canScrollList(direction)) return true
        return view is ViewGroup &&
            (0 until view.childCount).map(view::getChildAt).any {
                scrolls(it, x + view.scrollX - it.left, y + view.scrollY - it.top, direction)
            }
    }

    /** What changed while it was behind another entry of its stack may not have been drawn. */
    override fun setVisibility(visibility: Int) {
        val appears = visibility == VISIBLE && this.visibility != VISIBLE
        super.setVisibility(visibility)
        if (appears) post(redraw)
    }

    // Inside a Compose layer, text that an update or a resize changed can stay undrawn
    // until something else repaints it, so ask for that once the new layout is in.
    private val redraw = Runnable { invalidateTree(this) }

    // Widgets are inflated off the main thread, so they don't hold up the home screen's
    // first frame. The view tree is updated by a message the task posts as it ends, so the
    // redraw posted after it runs once the new views are in.
    init {
        val pool = Dispatchers.Default.asExecutor()
        val main = Handler(Looper.getMainLooper())
        setExecutor { task ->
            pool.execute {
                task.run()
                main.post(redraw)
            }
        }
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        post(redraw)
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        super.onLayout(changed, left, top, right, bottom)
        post(redraw)
    }

    private fun invalidateTree(view: View) {
        view.invalidate()
        if (view is ViewGroup) for (i in 0 until view.childCount) invalidateTree(view.getChildAt(i))
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }
}
