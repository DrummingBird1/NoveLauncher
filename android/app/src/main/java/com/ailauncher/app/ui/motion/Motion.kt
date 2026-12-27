package com.ailauncher.app.ui.motion

import android.app.ActivityOptions
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/** v20: the springs the launcher moves with. No bounce anywhere. */
object Motion {
    fun <T> open(): SpringSpec<T> = spring(0.9f, 500f)

    fun <T> fadeIn(): SpringSpec<T> = spring(1f, 1600f)
}

/** v20: "Full motion" is on and motion isn't reduced. Whatever is new in 20.0 asks this. */
val LocalFullMotion = staticCompositionLocalOf { false }

/**
 * v20: an app's window is uncovered from where the finger was.
 * A touch older than [FRESH_MS] isn't what opened the app (a PIN was asked for in between), so there is none.
 */
class LaunchOrigin {
    private var x = 0
    private var y = 0
    private var at = Long.MIN_VALUE / 2

    fun touched(
        x: Float,
        y: Float,
        time: Long,
    ) {
        this.x = x.toInt()
        this.y = y.toInt()
        at = time
    }

    fun reveal(
        decor: View,
        now: Long,
        side: Int,
    ): Bundle? {
        if (now - at > FRESH_MS) return null
        val corner = IntArray(2).also(decor::getLocationOnScreen)
        return ActivityOptions
            .makeClipRevealAnimation(decor, x - corner[0] - side / 2, y - corner[1] - side / 2, side, side)
            .toBundle()
    }

    companion object {
        const val FRESH_MS = 800L
    }
}

/** v20: blurs what is behind the dialog this is called in. Android 12 and up, and only while the system allows blur. */
@Composable
fun BlurBehindDialog() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !LocalFullMotion.current) return
    val radius = with(LocalDensity.current) { 24.dp.roundToPx() }
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.also { it.blurBehindRadius = radius }
    }
}
