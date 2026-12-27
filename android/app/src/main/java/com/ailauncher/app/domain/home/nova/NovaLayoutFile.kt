package com.ailauncher.app.domain.home.nova

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * v20: the other file Nova 9 can make, "Export home screen layout". A small JSON text with the
 * apps and folders only: no widgets, no shortcuts and no names of apps.
 */

private const val VERSION = 1
private const val MAX_TITLE = 200

/** Any number that no profile of this phone has. The file only says "personal" or not. */
private const val SOME_OTHER_PROFILE = Long.MAX_VALUE

private val layoutJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class LayoutFile(
    val kind: String = "",
    val version: Int = 0,
    val columns: Int? = null,
    val rows: Int? = null,
    val dockColumns: Int? = null,
    val items: List<LayoutItem> = emptyList(),
)

@Serializable
private data class LayoutItem(
    val placement: Placement,
    val content: Content,
)

/** [x] and [y] count half cells, [column] whole ones. */
@Serializable
private data class Placement(
    val kind: String = "",
    val page: Long = 0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val column: Double = 0.0,
)

@Serializable
private data class Content(
    val kind: String = "",
    val title: String = "",
    val app: LayoutApp? = null,
    val apps: List<LayoutApp> = emptyList(),
)

@Serializable
private data class LayoutApp(
    val component: String = "",
    val profile: String = "personal",
)

sealed interface NovaLayoutFile {
    data class Read(
        val backup: NovaBackup,
    ) : NovaLayoutFile

    /** A home screen, but from a version of the format that isn't known here. */
    data object UnknownVersion : NovaLayoutFile

    data object NotHome : NovaLayoutFile
}

/** The same rows as from a full backup. Throws an IllegalArgumentException for a text that isn't such JSON. */
fun readNovaLayoutFile(text: String): NovaLayoutFile {
    // First alone, since a newer version may have changed everything else.
    val head = layoutJson.decodeFromString<LayoutHead>(text)
    if (head.kind != "home") return NovaLayoutFile.NotHome
    if (head.version != VERSION) return NovaLayoutFile.UnknownVersion
    val file = layoutJson.decodeFromString<LayoutFile>(text)
    var nextId = 1L
    val rows =
        file.items.flatMap { (placement, content) ->
            val item = row(nextId++, placement, content)
            val inside = if (item.type == TYPE_FOLDER) content.apps else emptyList()
            listOf(item) + inside.mapIndexed { i, app -> app.row(nextId++, item.id).copy(rank = i.toLong()) }
        }
    return NovaLayoutFile.Read(NovaBackup(rows, NovaGrid(file.columns.asSize(), file.rows.asSize(), file.dockColumns.asSize())))
}

@Serializable
private data class LayoutHead(
    val kind: String = "",
    val version: Int = 0,
)

private fun row(
    id: Long,
    placement: Placement,
    content: Content,
): NovaRow {
    val isDock = placement.kind == "dock"
    val row =
        when {
            content.kind == "app" && content.app != null -> content.app.row(id, HOME_CONTAINER)
            content.kind == "folder" -> NovaRow(id, HOME_CONTAINER, TYPE_FOLDER, 0.0, 0.0, title = content.title.take(MAX_TITLE))
            else -> NovaRow(id, HOME_CONTAINER, type = null, x = 0.0, y = 0.0)
        }
    return row.copy(
        container = if (isDock) DOCK_CONTAINER else HOME_CONTAINER,
        screen = placement.page,
        x = if (isDock) placement.column else placement.x / 2,
        y = if (isDock) 0.0 else placement.y / 2,
    )
}

private fun LayoutApp.row(
    id: Long,
    container: Long,
): NovaRow {
    val (packageName, className) = novaComponent(component) ?: ("" to "")
    return NovaRow(
        id = id,
        container = container,
        type = TYPE_APP,
        x = 0.0,
        y = 0.0,
        target = NovaTarget(packageName, className, isPlain = true),
        profile = if (profile == "personal") -1 else SOME_OTHER_PROFILE,
    )
}

private fun Int?.asSize(): Int? = this?.takeIf { it in 1..MAX_NOVA_GRID }
