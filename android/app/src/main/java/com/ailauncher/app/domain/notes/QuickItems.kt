package com.ailauncher.app.domain.notes

import kotlinx.serialization.Serializable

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

/** v20: a note or task as a backup holds it. [time] is when it was written; ids mean nothing on another phone. */
@Serializable
data class QuickItem(
    val text: String,
    val time: Long,
    val done: Boolean = false,
)

/** v20: the notes and tasks in a backup. [leftOut]: there were some, but this file may not hold them. */
@Serializable
data class QuickItems(
    val notes: List<QuickItem> = emptyList(),
    val tasks: List<QuickItem> = emptyList(),
    val leftOut: Boolean = false,
) {
    fun withoutContent() = QuickItems(leftOut = notes.isNotEmpty() || tasks.isNotEmpty())
}

/**
 * What a restore of these items adds to the ones already [here]. The same text written at the same
 * time is the same item, even if it was ticked since. The same text from another time is taken for
 * the same item once: whoever typed "milk" on both phones wants it once, and two in the backup stay two.
 */
fun List<QuickItem>.missingFrom(here: List<QuickItem>): List<QuickItem> {
    val hereByText = here.groupBy { it.text }
    return filter { it.text.isNotBlank() }
        .map { it.copy(text = it.text.take(QUICK_ITEM_MAX_LENGTH)) }
        .groupBy { it.text }
        .flatMap { (text, items) ->
            val times = hereByText[text].orEmpty().map { it.time }
            val (known, new) = items.partition { it.time in times }
            new.drop((times.size - known.size).coerceAtLeast(0))
        }
}
