package com.ailauncher.app.domain.drawer

import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.search.SearchMatcher
import java.lang.Character.UnicodeScript
import kotlin.math.ceil

/** v20: a letter of the fast-scroll strip and the first place in the list that has it. */
data class LetterSection(
    val letter: String,
    val start: Int,
)

/** The apps as the page lists them; [sections] is empty unless they are in name order. */
data class DrawerList(
    val apps: List<RankedApp>,
    val sections: List<LetterSection> = emptyList(),
)

/** [ranked] comes in the launcher's own order, which also settles ties between install dates. */
fun drawerList(
    ranked: List<RankedApp>,
    sort: DrawerSort,
    firstScript: UnicodeScript,
): DrawerList =
    when (sort) {
        DrawerSort.USE -> DrawerList(ranked)
        DrawerSort.INSTALLED -> DrawerList(ranked.sortedByDescending { it.app.installTime })
        DrawerSort.NAME -> byName(ranked, firstScript)
    }

/**
 * One alphabet after another, [firstScript] before the rest, so that Hebrew, Latin, Cyrillic and
 * Arabic names can share a list. Names that start with a digit or a symbol come last.
 */
private fun byName(
    apps: List<RankedApp>,
    firstScript: UnicodeScript,
): DrawerList {
    val sorted =
        apps
            .map { Name(it, SearchMatcher.normalize(it.app.label)) }
            .sortedWith(compareBy({ it.scriptRank(firstScript) }, { it.letter }, { it.key }, { it.app.app.label }))
    val sections =
        sorted
            .mapIndexed { i, name -> LetterSection(name.letter, i) }
            .distinctBy { it.letter }
    return DrawerList(sorted.map { it.app }, sections)
}

/** [key] has no accents, vowel points or direction marks, and no final forms: "É" is E, "أ" is ا. */
private class Name(
    val app: RankedApp,
    val key: String,
) {
    private val first = key.firstOrNull()?.takeIf { it.isLetter() }
    val letter = first?.uppercaseChar()?.toString() ?: NOT_A_LETTER

    fun scriptRank(firstScript: UnicodeScript): Int {
        val script = first?.let { UnicodeScript.of(it.code) } ?: return Int.MAX_VALUE
        val place = SCRIPTS.indexOf(script)
        return if (script == firstScript) {
            -1
        } else if (place < 0) {
            SCRIPTS.size
        } else {
            place
        }
    }
}

private const val NOT_A_LETTER = "#"

private val SCRIPTS =
    listOf(UnicodeScript.LATIN, UnicodeScript.GREEK, UnicodeScript.CYRILLIC, UnicodeScript.HEBREW, UnicodeScript.ARABIC)

/** The alphabet of the launcher's [language], whose names come first in the list. */
fun scriptOf(language: String): UnicodeScript =
    when (language) {
        "he", "iw" -> UnicodeScript.HEBREW
        "ar" -> UnicodeScript.ARABIC
        "ru" -> UnicodeScript.CYRILLIC
        else -> UnicodeScript.LATIN
    }

/** Which section the list position [item] falls in. */
fun List<LetterSection>.sectionAt(item: Int): Int = indexOfLast { it.start <= item }.coerceAtLeast(0)

/** Which of [count] letters a finger [y] down a strip [height] tall is on; past an end it is the last one there. */
fun letterAt(
    y: Float,
    height: Float,
    count: Int,
): Int = (y / height * count).toInt().coerceIn(0, count - 1)

/** Of how many letters one can be written, for each to get at least [least] of a strip [height] tall. */
fun lettersPerLabel(
    count: Int,
    height: Float,
    least: Float,
): Int = ceil(count * least / height).toInt().coerceIn(1, count)
