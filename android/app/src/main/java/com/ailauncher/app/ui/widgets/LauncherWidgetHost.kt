package com.ailauncher.app.ui.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.RemoteViews
import kotlin.math.abs

/** v11: a widget host whose views also notice a long press, to arrange the widget. */
class LauncherWidgetHost(
    context: Context,
    hostId: Int,
) : AppWidgetHost(context, hostId) {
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

    // Inside a Compose layer, text that an update or a resize changed can stay undrawn
    // until something else repaints it, so ask for that once the new layout is in.
    private val redraw = Runnable { invalidateTree(this) }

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
