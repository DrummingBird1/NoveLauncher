package com.ailauncher.app.domain.search

import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings

/*
 * v20: what search looks through besides apps, contacts and settings pages.
 */

/**
 * How well [query] matches the best of [names], or 0. Stricter than for apps, where a guess at a
 * typo is welcome: these rows would otherwise crowd the list, most of all after one or two letters.
 * Nor do two consonants say enough to go by the sound, and many a Hebrew word has no more than that.
 */
fun nameScore(
    query: String,
    names: List<String>,
): Int {
    val least =
        when {
            SearchMatcher.normalize(query).length < 3 -> WORD_START
            SearchMatcher.phoneticKey(query).length < 3 -> SAME_LETTERS
            else -> SOUNDS_ALIKE
        }
    return names.maxOfOrNull { SearchMatcher.score(query, it) }?.takeIf { it >= least } ?: 0
}

private const val WORD_START = 90
private const val SAME_LETTERS = 75
private const val SOUNDS_ALIKE = 58

/**
 * The apps whose shortcuts may be found. A shortcut can name a person or a chat, so a locked app
 * offers none, also in the minutes after it was unlocked.
 */
fun appsWithSearchableShortcuts(
    apps: List<RankedApp>,
    hidden: HiddenAppsSettings,
    security: SecuritySettings,
): List<AppInfo> {
    val locked = if (security.methodOf(LockScope.APPS) == LockMethod.NONE) emptySet() else security.lockedAppPackages
    val left = hidden.hiddenPackages + hidden.privateFolderPackages + locked
    return apps.map { it.app }.filter { it.profile != AppProfile.PRIVATE && it.packageName !in left }
}
