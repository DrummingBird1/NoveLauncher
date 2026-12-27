package com.ailauncher.app.domain.models

/**
 * What to sort an app name by. Some apps wrap their name in invisible direction marks
 * (a Hebrew "Google" is one), which would put them after every Hebrew name.
 */
fun String.sortKey(): String = filterNot { it.category == CharCategory.FORMAT }.trim().lowercase()
