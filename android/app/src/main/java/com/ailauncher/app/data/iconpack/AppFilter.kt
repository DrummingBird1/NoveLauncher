package com.ailauncher.app.data.iconpack

import org.xmlpull.v1.XmlPullParser
import timber.log.Timber

/** What an icon pack's appfilter.xml says, by component ("ComponentInfo{package/activity}"). */
data class AppFilter(
    val icons: Map<String, String> = emptyMap(),
    /** v20: calendar apps: the start of a drawable name that the day of the month, 1 to 31, completes. */
    val calendars: Map<String, String> = emptyMap(),
) {
    /** The drawables to try for [component], best first. Without a [day], calendars get their ordinary icon. */
    fun namesFor(
        component: String,
        day: Int?,
    ): List<String> = listOfNotNull(day?.let { calendars[component]?.plus(it) }, icons[component])
}

internal fun parseAppFilter(parser: XmlPullParser): AppFilter {
    val icons = mutableMapOf<String, String>()
    val calendars = mutableMapOf<String, String>()
    parser.forEachTag { tag ->
        val component = getAttributeValue(null, "component") ?: return@forEachTag
        when (tag) {
            "item" -> getAttributeValue(null, "drawable")?.let { icons[component] = it }
            "calendar" -> getAttributeValue(null, "prefix")?.let { calendars[component] = it }
        }
    }
    return AppFilter(icons, calendars)
}

/** v20: the icons a pack offers for choosing by hand, from its drawable.xml. */
internal fun parseIconNames(parser: XmlPullParser): List<String> {
    val names = linkedSetOf<String>()
    parser.forEachTag { tag -> if (tag == "item") getAttributeValue(null, "drawable")?.let { names += it } }
    return names.toList()
}

/** A file that breaks halfway still gives what came before. */
private fun XmlPullParser.forEachTag(onTag: XmlPullParser.(String) -> Unit) {
    try {
        while (next() != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) onTag(name)
        }
    } catch (e: Exception) {
        Timber.w(e, "Icon pack XML ends early")
    }
}
