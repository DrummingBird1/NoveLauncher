package com.ailauncher.app.domain.home

/*
 * Folder editing on top of GridEngine. A folder always holds at least two apps: taking the
 * second-to-last one out turns it back into a plain app icon, and the last one removes it.
 */

/**
 * Drops the app or folder [draggedId] onto [targetId]: app onto app makes a folder named
 * [newFolderName] in the target's place, a folder onto an app keeps its own name, and app
 * or folder onto folder merges into it. Null for any other pair (widgets, blocks,
 * shortcuts, itself) and for two icons of the same app.
 */
fun HomeLayout.combine(
    draggedId: Long,
    targetId: Long,
    newFolderName: String,
): HomeLayout? {
    if (draggedId == targetId) return null
    val dragged = find(draggedId)?.second ?: return null
    val target = find(targetId)?.second ?: return null
    val incoming =
        when (val c = dragged.content) {
            is HomeContent.App -> listOf(c.app)
            is HomeContent.Folder -> c.apps
            else -> return null
        }
    val folder =
        when (val c = target.content) {
            is HomeContent.App -> {
                val name = (dragged.content as? HomeContent.Folder)?.name ?: newFolderName
                HomeContent.Folder(name, (listOf(c.app) + incoming).distinctApps())
            }

            is HomeContent.Folder -> {
                c.copy(apps = (c.apps + incoming).distinctApps())
            }

            else -> {
                return null
            }
        }
    if (folder.apps.size < 2) return null
    return remove(draggedId)?.replaceContent(targetId, folder)
}

fun HomeLayout.renameFolder(
    folderId: Long,
    name: String,
): HomeLayout? {
    val folder = find(folderId)?.second?.content as? HomeContent.Folder ?: return null
    return replaceContent(folderId, folder.copy(name = name))
}

fun HomeLayout.addToFolder(
    folderId: Long,
    apps: List<AppRef>,
): HomeLayout? {
    val folder = find(folderId)?.second?.content as? HomeContent.Folder ?: return null
    val added = apps.distinct().filter { app -> folder.apps.none { it.sameApp(app) } }
    return replaceContent(folderId, folder.copy(apps = folder.apps + added))
}

/** Moves the app at [from] to position [to] inside the folder. */
fun HomeLayout.reorderInFolder(
    folderId: Long,
    from: Int,
    to: Int,
): HomeLayout? {
    val folder = find(folderId)?.second?.content as? HomeContent.Folder ?: return null
    if (from !in folder.apps.indices || to !in folder.apps.indices) return null
    val apps = folder.apps.toMutableList().apply { add(to, removeAt(from)) }
    return replaceContent(folderId, folder.copy(apps = apps))
}

/**
 * Takes [app] out of a folder. With [placeOn] it lands in that zone's first free spot (null
 * result when there is none, leaving the folder as it was); without, it is just removed.
 */
fun HomeLayout.removeFromFolder(
    folderId: Long,
    app: AppRef,
    placeOn: String? = null,
): HomeLayout? {
    val folder = find(folderId)?.second?.content as? HomeContent.Folder ?: return null
    if (app !in folder.apps) return null
    val left = folder.apps - app
    val shrunk =
        when (left.size) {
            0 -> remove(folderId)
            1 -> replaceContent(folderId, HomeContent.App(left.single()))
            else -> replaceContent(folderId, folder.copy(apps = left))
        } ?: return null
    return if (placeOn == null) shrunk else shrunk.add(placeOn, HomeContent.App(app))
}

/** Takes [app] out and onto the first of [pageIds] with room. With no room anywhere it just leaves the folder. */
fun HomeLayout.takeOutOfFolder(
    folderId: Long,
    app: AppRef,
    pageIds: List<String>,
): HomeLayout? = pageIds.firstNotNullOfOrNull { removeFromFolder(folderId, app, placeOn = it) } ?: removeFromFolder(folderId, app)
