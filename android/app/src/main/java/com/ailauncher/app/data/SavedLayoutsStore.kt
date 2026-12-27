package com.ailauncher.app.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ailauncher.app.domain.backup.withZoneOf
import com.ailauncher.app.domain.backup.withoutZone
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
        return HomeLayouts(main, saved, activeId, stored.byMoment, stored.screens)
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
            layouts.saved.map { StoredLayout(it.id, it.name, encode(it.layout)) }
        replace(prefs, StoredLayouts(layouts.activeId, readable + unreadable, layouts.byMoment, layouts.screens))
    }

    private fun encode(layout: HomeLayout) = json.encodeToJsonElement(HomeLayout.serializer(), layout)

    /** For a backup that anyone can read. A layout that can't be read here is left out of it if it names an app of [zone]. */
    fun withoutZone(
        stored: StoredLayouts,
        zone: Set<String>,
    ): StoredLayouts {
        if (zone.isEmpty()) return stored
        return stored.copy(
            layouts =
                stored.layouts.mapNotNull { entry ->
                    val layout = decode(entry)
                    if (layout != null) entry.copy(layout = encode(layout.withoutZone(zone))) else entry.takeUnless { it.names(zone) }
                },
        )
    }

    /** Restores what [withoutZone] wrote: in each layout that [here] has too, the apps of [zone] stay. So does one the file may have had to leave out. */
    fun withZoneOf(
        backup: StoredLayouts,
        here: StoredLayouts?,
        zone: Set<String>,
    ): StoredLayouts {
        val mine = here?.layouts.orEmpty()
        val merged =
            backup.layouts.map { entry ->
                val before = mine.firstOrNull { it.id == entry.id }?.let(::decode)
                val layout = decode(entry)
                if (before != null && layout != null) entry.copy(layout = encode(layout.withZoneOf(before, zone))) else entry
            }
        val unread = mine.filter { entry -> decode(entry) == null && merged.none { it.id == entry.id } }
        return backup.copy(layouts = merged + unread)
    }

    fun names(
        stored: StoredLayouts,
        app: String,
    ): Boolean {
        val zone = setOf(app)
        return stored.layouts.any { entry -> decode(entry)?.let { it.withoutZone(zone) != it } ?: entry.names(zone) }
    }

    private fun StoredLayout.names(zone: Set<String>): Boolean = layout.toString().let { text -> zone.any { it in text } }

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
