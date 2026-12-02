package com.ailauncher.app.domain.notes

/** Longest text a quick note or task may hold; longer input is cut, not rejected. */
const val QUICK_ITEM_MAX_LENGTH = 500

/**
 * Normalizes text typed into the quick notes/tasks card: trims it, returns null when nothing is
 * left (so blank input never creates a row) and caps it at [QUICK_ITEM_MAX_LENGTH].
 */
fun sanitizeQuickItemText(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return trimmed.take(QUICK_ITEM_MAX_LENGTH)
}
