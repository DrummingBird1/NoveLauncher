package com.ailauncher.app.domain.home.nova

import java.net.URLDecoder

/*
 * v20: a Nova Launcher backup as plain values. The file is untrusted: an intent in it is only
 * text, read by [novaTarget] and then forgotten, and is never made into an Android Intent.
 */

const val NOVA_PACKAGE = "com.teslacoilsw.launcher"

/** A grid size past this is not believed. */
const val MAX_NOVA_GRID = 50

data class NovaBackup(
    val rows: List<NovaRow>,
    val grid: NovaGrid = NovaGrid(),
    /** The screens as Nova orders them. Empty: by their numbers. */
    val screenOrder: List<Long> = emptyList(),
)

/** Null is for what the backup doesn't say. */
data class NovaGrid(
    val columns: Int? = null,
    val rows: Int? = null,
    val dockColumns: Int? = null,
)

/** One line of Nova's table. Positions are decimals: Nova can put things on half cells. */
data class NovaRow(
    val id: Long,
    val container: Long,
    val type: Int?,
    val x: Double,
    val y: Double,
    val screen: Long = 0,
    val spanX: Double = 1.0,
    val spanY: Double = 1.0,
    val title: String = "",
    val target: NovaTarget = NovaTarget(),
    val provider: String = "",
    val profile: Long = -1,
    val rank: Long = 0,
    /** [title] is what the user called it. Otherwise it is only the app's name at some time, in some language. */
    val isRenamed: Boolean = false,
)

/** The few things in an intent's text that say what an icon opens. */
data class NovaTarget(
    val packageName: String = "",
    val className: String = "",
    val shortcutId: String = "",
    /** The number of the profile it opens in, or -1. */
    val profile: Long = -1,
    /** For a smart folder: the number its apps are kept under. */
    val folder: Long? = null,
    /** It opens the app itself: no address, and no action but the launcher's own. */
    val isPlain: Boolean = false,
)

private const val INTENT = "#Intent;"
private const val ACTION_MAIN = "android.intent.action.MAIN"
private const val SMART_FOLDER = "FOLDER:"

/** Reads the text form of an intent. Whatever isn't in [NovaTarget], or comes after a selector, is ignored. */
fun novaTarget(intent: String): NovaTarget {
    val start = intent.lastIndexOf(INTENT)
    if (start < 0) return NovaTarget()
    val fields =
        intent
            .substring(start + INTENT.length)
            .split(';')
            .takeWhile { it != "SEL" && it != "end" }
            .filter { it.indexOf('=') > 0 }
            .associate { decoded(it.substringBefore('=')) to decoded(it.substringAfter('=')) }
    val component = novaComponent(fields["component"].orEmpty())
    val packageName = component?.first ?: fields["package"].orEmpty()
    val className = component?.second.orEmpty()
    return NovaTarget(
        packageName = packageName,
        className = className,
        shortcutId = fields["S.shortcut_id"].orEmpty(),
        profile = fields["l.profile"]?.toLongOrNull() ?: -1,
        folder = className.takeIf { packageName == NOVA_PACKAGE }?.substringAfter(SMART_FOLDER, "")?.toLongOrNull(),
        isPlain =
            intent.substring(0, start).let { it.isEmpty() || it == "intent:" } &&
                "scheme" !in fields &&
                (fields["action"] ?: ACTION_MAIN) == ACTION_MAIN,
    )
}

private fun decoded(text: String): String =
    try {
        // Only %xx: a plus sign is a plus sign here.
        URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        ""
    }

/** "package/.Class" as the package and the full class name, or null. */
fun novaComponent(text: String): Pair<String, String>? {
    val packageName = text.substringBefore('/', "")
    val className = text.substringAfter('/', "")
    if (packageName.isEmpty() || className.isEmpty()) return null
    return packageName to if (className.startsWith('.')) packageName + className else className
}

private const val ZERO_WIDTH_NON_JOINER = '\u200C'
private const val ZERO_WIDTH_JOINER = '\u200D'

/** A name from the file that is safe to show: one line, with nothing invisible that could turn the text around. */
fun novaName(text: String): String =
    text
        .map { if (it.isWhitespace()) ' ' else it }
        .filter { it.category != CharCategory.CONTROL }
        // Persian spelling and joined emoji need these two.
        .filter { it.category != CharCategory.FORMAT || it == ZERO_WIDTH_JOINER || it == ZERO_WIDTH_NON_JOINER }
        .joinToString("")
        .trim()
