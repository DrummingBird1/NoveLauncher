package com.ailauncher.app.domain.home

/** v20: the kinds of window that can have a home layout of their own. [key] is what is stored. */
enum class ScreenShape(
    val key: String?,
) {
    /** A phone held upright, and every small window. Always shows the opened layout. */
    NORMAL(null),

    /** Wide but low: a phone on its side. */
    LANDSCAPE("landscape"),

    /** An unfolded phone or a tablet, held either way. */
    LARGE("large"),
}

private const val WIDE_DP = 600f

/** From the size of the launcher's whole window, bars included. A size that isn't known is NORMAL. */
fun screenShape(
    widthDp: Float,
    heightDp: Float,
): ScreenShape =
    when {
        minOf(widthDp, heightDp) >= WIDE_DP -> ScreenShape.LARGE
        widthDp >= WIDE_DP -> ScreenShape.LANDSCAPE
        else -> ScreenShape.NORMAL
    }
