package com.ailauncher.app.domain.search

import com.ailauncher.app.domain.models.AppInfo

/**
 * How well this app matches [query] (see [SearchMatcher.score]); 0 for no match. v20: a renamed app
 * is also found by the name it came with, just below an app that is called that now.
 */
fun AppInfo.searchScore(query: String): Int {
    val byName = SearchMatcher.score(query, label, packageName)
    return if (label == originalLabel) byName else maxOf(byName, SearchMatcher.score(query, originalLabel) - 1)
}

/** v20: "google_maps" as a person would write it. */
fun iconTitle(drawableName: String): String = drawableName.replace('_', ' ').trim()

/** v20: the icon-pack drawables that match [query], best first; all of them, in the pack's own order, when it is blank. */
fun searchIcons(
    names: List<String>,
    query: String,
): List<String> =
    if (query.isBlank()) {
        names
    } else {
        names
            .map { it to SearchMatcher.score(query, iconTitle(it)) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
    }
