package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray

/*
 * v20: the manually arranged home screen. A grid per launcher page plus a two-row dock,
 * persisted as one settings group (see SettingsRepository.K_HOME) so it travels with
 * backups. All editing goes through the pure functions in GridEngine.kt / FolderOps.kt.
 */

/** One launcher entry. [userSerial] tells the personal and work copies of a package apart. */
@Serializable data class AppRef(
    val packageName: String,
    val activityName: String = "",
    val userSerial: Long = 0L,
)

val AppInfo.ref: AppRef get() = AppRef(packageName, activityName, userSerial)

/**
 * Whether two stored entries mean the same app. An entry carried over from the old dock has
 * no activity name, and stands for the package's app in that profile.
 */
fun AppRef.sameApp(other: AppRef): Boolean =
    packageName == other.packageName && userSerial == other.userSerial &&
        (activityName == other.activityName || activityName.isEmpty() || other.activityName.isEmpty())

/** Keeps the first entry of each app, so one folder never lists an app twice. */
fun List<AppRef>.distinctApps(): List<AppRef> = fold(emptyList()) { kept, app -> if (kept.any { it.sameApp(app) }) kept else kept + app }

/**
 * v20: these with [missing] added: each after the one it follows in [before], the order the user
 * gave them, or at the end if the ones that are in both have been put in another order since.
 */
fun List<AppRef>.putBack(
    missing: List<AppRef>,
    before: List<AppRef>,
): List<AppRef> {
    fun List<AppRef>.has(app: AppRef) = any { it.sameApp(app) }
    if (filter { before.has(it) } != before.filter { has(it) }) return (this + missing).distinctApps()
    var next = 0
    return before
        .fold(this) { apps, app ->
            val at = apps.indexOfFirst { it.sameApp(app) }
            when {
                at >= 0 -> apps.also { next = at + 1 }
                missing.has(app) -> apps.take(next) + app + apps.drop(next++)
                else -> apps
            }
        }.distinctApps()
}

/**
 * The installed app [this] points at, or null. Falls back to the same package in the same
 * profile (the app renamed its launcher activity), then to the personal copy when the
 * stored profile doesn't exist here (a restore on another device). [profileSerials] lists
 * the device's profiles including paused ones, whose apps are missing from [apps]: a paused
 * work app must resolve to nothing, never to the personal account.
 */
fun AppRef.resolve(
    apps: List<AppInfo>,
    profileSerials: Set<Long>,
): AppInfo? {
    val samePackage = apps.filter { it.packageName == packageName }
    return samePackage.firstOrNull { it.activityName == activityName && it.userSerial == userSerial }
        ?: samePackage.firstOrNull { it.userSerial == userSerial }
        ?: samePackage.firstOrNull { it.profile == AppProfile.PERSONAL && userSerial !in profileSerials }
}

/** The launcher's own blocks that can sit on the grid next to apps and widgets. */
@Serializable enum class HomeBlock {
    /** Clock, weather and the Jewish calendar lines. */
    CLOCK,

    /** "Recommended now": as many apps as the block has cells. */
    SUGGESTIONS,

    /** A search bar that opens global search. */
    SEARCH,

    /** v20: level, charging and time to full. */
    BATTERY,

    /** v20: what is playing, with previous, play and next. */
    MUSIC,

    /** v20: the weather now, in the next hours and in the next days. */
    WEATHER,

    /** v20: today's and tomorrow's calendar events. */
    AGENDA,
}

@Serializable sealed interface HomeContent {
    @Serializable
    @SerialName("app")
    data class App(
        val app: AppRef,
    ) : HomeContent

    @Serializable
    @SerialName("folder")
    data class Folder(
        val name: String,
        val apps: List<AppRef>,
    ) : HomeContent

    /** [provider] (a flattened ComponentName) lets a restored layout offer to re-add the widget. */
    @Serializable
    @SerialName("widget")
    data class Widget(
        val widgetId: Int,
        val provider: String = "",
    ) : HomeContent

    /** A shortcut another app asked to pin (LauncherApps pin request). */
    @Serializable
    @SerialName("shortcut")
    data class Shortcut(
        val packageName: String,
        val shortcutId: String,
        val label: String,
        val userSerial: Long = 0L,
    ) : HomeContent

    @Serializable
    @SerialName("block")
    data class Block(
        val block: HomeBlock,
    ) : HomeContent
}

/** A single cell or rectangle of cells. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class HomeItem(
    val id: Long,
    val x: Int,
    val y: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val content: HomeContent,
    /**
     * v20: what else sits in this place, in order after [content]; see StackOps.kt. Not a kind of
     * content, so that a version without it still shows the first one.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @Serializable(HomeContentsSerializer::class)
    val stacked: List<HomeContent> = emptyList(),
    /** v20: show the next one each time the user comes back. Only in a stack. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val autoChange: Boolean = false,
)

/**
 * v20: reads a list one by one and leaves out what this version doesn't know, such as a block
 * added later. One of them must not make the whole screen, or a whole backup, unreadable.
 */
internal open class KnownOnly<T : Any>(
    private val element: KSerializer<T>,
) : KSerializer<List<T>> {
    private val list = ListSerializer(element)

    override val descriptor: SerialDescriptor = list.descriptor

    /** What to try when [unknown] can't be read; null when nothing is left of it. */
    protected open fun instead(unknown: JsonElement): JsonElement? = null

    override fun serialize(
        encoder: Encoder,
        value: List<T>,
    ) = list.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<T> {
        if (decoder !is JsonDecoder) return list.deserialize(decoder)
        return decoder.decodeJsonElement().jsonArray.mapNotNull { stored ->
            generateSequence(stored, ::instead).firstNotNullOfOrNull {
                try {
                    decoder.json.decodeFromJsonElement(element, it)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
    }
}

internal object HomeItemsSerializer : KnownOnly<HomeItem>(HomeItem.serializer()) {
    /** An unknown first entry of a stack costs only itself: the next one takes its place. */
    override fun instead(unknown: JsonElement): JsonElement? {
        val item = unknown as? JsonObject ?: return null
        val stacked = (item["stacked"] as? JsonArray)?.takeUnless { it.isEmpty() } ?: return null
        return JsonObject(item + mapOf("content" to stacked.first(), "stacked" to JsonArray(stacked.drop(1))))
    }
}

internal object HomeContentsSerializer : KnownOnly<HomeContent>(HomeContent.serializer())

/**
 * [pages] is keyed by LauncherPage.id. The first page of the dock is addressed as the zone [DOCK], a
 * [columns]-wide grid of [DOCK_ROWS] rows, see [isDockable].
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class HomeLayout(
    val columns: Int = DEFAULT_COLUMNS,
    val rows: Int = DEFAULT_ROWS,
    val pages: Map<
        String,
        @Serializable(HomeItemsSerializer::class)
        List<HomeItem>,
    > = emptyMap(),
    @Serializable(HomeItemsSerializer::class)
    val dock: List<HomeItem> = emptyList(),
    /** v20: the dock's further pages, see DockPages.kt. Never ends with an empty one. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val moreDock: List<
        @Serializable(HomeItemsSerializer::class)
        List<HomeItem>,
    > = emptyList(),
    val nextId: Long = 1,
) {
    fun items(zone: String): List<HomeItem> =
        when (val page = dockPage(zone)) {
            null -> pages[zone].orEmpty()
            0 -> dock
            else -> moreDock.getOrNull(page - 1).orEmpty()
        }

    fun rowsIn(zone: String): Int = if (isDock(zone)) DOCK_ROWS else rows

    fun withItems(
        zone: String,
        items: List<HomeItem>,
    ): HomeLayout =
        when (val page = dockPage(zone)) {
            null -> {
                copy(pages = pages + (zone to items))
            }

            0 -> {
                copy(dock = items)
            }

            else -> {
                val filled = List(maxOf(moreDock.size, page)) { if (it == page - 1) items else moreDock.getOrNull(it).orEmpty() }
                copy(moreDock = filled.dropLastWhile { it.isEmpty() })
            }
        }

    /** Every zone that has been written to, the dock first. */
    val zones: List<String> get() = dockZones + pages.keys

    fun find(id: Long): Pair<String, HomeItem>? =
        zones.firstNotNullOfOrNull { zone -> items(zone).firstOrNull { it.id == id }?.let { zone to it } }

    companion object {
        const val DOCK = "@dock"
        const val DOCK_ROWS = 2
        const val DEFAULT_COLUMNS = 5
        const val DEFAULT_ROWS = 7
        const val MIN_COLUMNS = 3
        const val MAX_COLUMNS = 8
        const val MIN_ROWS = 4
        const val MAX_ROWS = 12
    }
}
