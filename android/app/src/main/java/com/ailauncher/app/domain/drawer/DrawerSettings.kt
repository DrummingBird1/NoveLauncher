package com.ailauncher.app.domain.drawer

import androidx.annotation.StringRes
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.distinctApps
import com.ailauncher.app.domain.home.putBack
import kotlinx.serialization.Serializable

/** v20: the order of the list of all apps. */
@Serializable enum class DrawerSort(
    @StringRes val displayNameRes: Int,
) {
    /** The launcher's own ranking, the only order there was before 20. */
    USE(R.string.drawer_sort_use),
    NAME(R.string.drawer_sort_name),
    INSTALLED(R.string.drawer_sort_installed),
}

/** A folder the user made. Unlike one on the home screen it may hold one app, or none. */
@Serializable data class DrawerFolder(
    val id: Long,
    val name: String,
    val apps: List<AppRef> = emptyList(),
)

/** v20: how the Apps page is arranged. The defaults are what 11 showed. */
@Serializable data class DrawerSettings(
    val sort: DrawerSort = DrawerSort.USE,
    val folders: List<DrawerFolder> = emptyList(),
    val automaticFolders: Boolean = true,
)

fun DrawerSettings.createFolder(
    name: String,
    apps: List<AppRef>,
): DrawerSettings = copy(folders = folders + DrawerFolder((folders.maxOfOrNull { it.id } ?: 0L) + 1, name, apps.distinctApps()))

fun DrawerSettings.editFolder(
    id: Long,
    change: (DrawerFolder) -> DrawerFolder,
): DrawerSettings = copy(folders = folders.map { if (it.id == id) change(it) else it })

fun DrawerSettings.deleteFolder(id: Long): DrawerSettings = copy(folders = folders.filter { it.id != id })

/** Moves a folder [by] places; past either end it stays where it was. */
fun DrawerSettings.moveFolder(
    id: Long,
    by: Int,
): DrawerSettings {
    val from = folders.indexOfFirst { it.id == id }
    return copy(folders = folders.moved(from, from + by))
}

fun DrawerFolder.add(more: List<AppRef>): DrawerFolder = copy(apps = (apps + more).distinctApps())

fun DrawerFolder.takeOut(app: AppRef): DrawerFolder = copy(apps = apps - app)

/** Puts [app] where [beside] is. The two need not be neighbours: a hidden app may sit between them. */
fun DrawerFolder.move(
    app: AppRef,
    beside: AppRef,
): DrawerFolder = copy(apps = apps.moved(apps.indexOf(app), apps.indexOf(beside)))

/** The app was uninstalled from that profile. */
fun DrawerSettings.withoutApp(
    packageName: String,
    userSerial: Long,
): DrawerSettings =
    copy(
        folders =
            folders.map { folder ->
                folder.copy(apps = folder.apps.filterNot { it.packageName == packageName && it.userSerial == userSerial })
            },
    )

/** For a backup that anyone can read: without the apps of the Personal Zone, [zone], when that has a lock. */
fun DrawerSettings.withoutZone(zone: Set<String>): DrawerSettings =
    copy(folders = folders.map { folder -> folder.copy(apps = folder.apps.filter { it.packageName !in zone }) })

/** Restores folders saved by [withoutZone]: the apps of [zone] stay in those that are still the same in [here]. */
fun DrawerSettings.withZoneOf(
    here: DrawerSettings,
    zone: Set<String>,
): DrawerSettings =
    copy(
        folders =
            folders.map { folder ->
                val same = here.folders.firstOrNull { it.id == folder.id && it.name == folder.name }
                val before = same?.apps.orEmpty()
                folder.copy(apps = folder.apps.putBack(before.filter { it.packageName in zone }, before))
            },
    )

private fun <T> List<T>.moved(
    from: Int,
    to: Int,
): List<T> = if (from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }
