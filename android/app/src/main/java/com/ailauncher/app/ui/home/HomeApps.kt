package com.ailauncher.app.ui.home

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.resolve
import com.ailauncher.app.domain.models.RankedApp

/**
 * v11: looks up the installed apps behind stored grid items. Apps that are hidden, in the
 * private folder, in a locked profile or uninstalled resolve to nothing; their cells stay
 * reserved until the app is back or the item is removed.
 */
class HomeApps(
    ranked: List<RankedApp>,
    private val profileSerials: Set<Long>,
) {
    private val apps = ranked.map { it.app }
    private val byKey = ranked.associateBy { it.app.key }

    fun app(content: HomeContent.App): RankedApp? = content.app.resolve(apps, profileSerials)?.let { byKey[it.key] }

    fun folder(content: HomeContent.Folder): List<RankedApp> = folderEntries(content).map { it.second }

    /** The folder's apps that can be shown, each with the stored entry it came from. */
    fun folderEntries(content: HomeContent.Folder): List<Pair<AppRef, RankedApp>> =
        content.apps
            .mapNotNull { ref -> ref.resolve(apps, profileSerials)?.let { byKey[it.key] }?.let { ref to it } }
            .distinctBy { it.second.app.key }
}
