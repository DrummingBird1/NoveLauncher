package com.ailauncher.app.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.StoredLayout
import com.ailauncher.app.domain.home.StoredLayouts
import com.ailauncher.app.domain.home.sanitized
import kotlinx.serialization.json.Json

/**
 * v20: the settings group with the layouts saved beside the main one. A layout this version
 * can't read isn't offered, and stays in the group as it is; a group it can't read at all is
 * kept aside before the next write.
 */
internal class SavedLayoutsStore(
    private val json: Json,
) {
    fun stored(prefs: Preferences): StoredLayouts? =
        prefs[KEY]?.let { runCatching { json.decodeFromString(StoredLayouts.serializer(), it) }.getOrNull() }

    fun layouts(
        prefs: Preferences,
        main: HomeLayout,
    ): HomeLayouts {
        val stored = stored(prefs) ?: return HomeLayouts(main)
        val saved = stored.layouts.mapNotNull { entry -> decode(entry)?.let { NamedLayout(entry.id, entry.name, it) } }.distinctBy { it.id }
        val activeId = stored.activeId.takeIf { id -> saved.any { it.id == id } } ?: HomeLayouts.MAIN
        return HomeLayouts(main, saved, activeId, stored.byMoment)
    }

    /** Whether something is kept here that this version can't read. */
    fun hasUnreadable(prefs: Preferences): Boolean =
        UNREADABLE in prefs || (KEY in prefs && stored(prefs)?.layouts?.all { decode(it) != null } != true)

    private fun decode(entry: StoredLayout): HomeLayout? =
        if (entry.id == HomeLayouts.MAIN) {
            null
        } else {
            runCatching { json.decodeFromJsonElement(HomeLayout.serializer(), entry.layout).sanitized() }.getOrNull()
        }

    fun save(
        prefs: MutablePreferences,
        layouts: HomeLayouts,
    ) {
        val unreadable = stored(prefs)?.layouts.orEmpty().filter { decode(it) == null }
        val readable =
            layouts.saved.map { StoredLayout(it.id, it.name, json.encodeToJsonElement(HomeLayout.serializer(), it.layout)) }
        replace(prefs, StoredLayouts(layouts.activeId, readable + unreadable, layouts.byMoment))
    }

    fun replace(
        prefs: MutablePreferences,
        next: StoredLayouts,
    ) {
        val old = prefs[KEY]
        if (old != null && stored(prefs) == null) prefs[UNREADABLE] = old
        prefs[KEY] = json.encodeToString(StoredLayouts.serializer(), next)
    }

    companion object {
        val KEY = stringPreferencesKey("home_layouts_saved")
        val UNREADABLE = stringPreferencesKey("home_layouts_saved_unreadable")
    }
}
