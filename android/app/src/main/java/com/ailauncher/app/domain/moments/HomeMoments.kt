package com.ailauncher.app.domain.moments

import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.ShownByMoment
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.withoutPage
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDateTime

/*
 * v20: the home screen that changes with the time of day. A moment (morning, work, evening,
 * Shabbat, or one the user made) says when it is on, which layout it shows and what it
 * suggests first. Everything here is pure; the screen asks [at] only when the user comes
 * back to it, so nothing moves under their finger.
 */

/** What a moment is; it decides the icon and the default name. SHABBAT has no hours of its own. */
@Serializable enum class MomentKind { MORNING, WORK, EVENING, SHABBAT, OWN }

@Serializable data class HomeMoment(
    val id: String,
    val kind: MomentKind = MomentKind.OWN,
    /** Empty: the name of [kind]. */
    val name: String = "",
    val enabled: Boolean = true,
    /** ISO numbers, Monday is 1. A moment that runs past midnight belongs to the day it starts on. */
    val days: Set<Int> = ALL_DAYS,
    /** Minutes after midnight. The same [start] and [end] mean the whole day. */
    val start: Int = 0,
    val end: Int = 0,
    /** Null: the layout that is open anyway. */
    val layoutId: String? = null,
    val suggestFirst: Set<AppCategory> = emptySet(),
)

@Serializable data class MomentSettings(
    val enabled: Boolean = false,
    /** Empty until this is switched on for the first time, see [switchedOn]. */
    val moments: List<HomeMoment> = emptyList(),
    /** Chosen by hand, and stays until the user goes back to automatic. */
    val pinnedId: String? = null,
)

val ALL_DAYS: Set<Int> = (1..7).toSet()

private const val DAY = 24 * 60

/** The moments the user sees. Someone with nothing of the Jewish calendar on doesn't see the Shabbat one, so it can't hold the home screen. */
fun MomentSettings.shown(shabbatUsed: Boolean): List<HomeMoment> = moments.filter { it.kind != MomentKind.SHABBAT || shabbatUsed }

/** For a value from outside, like a backup file someone edited: the settings page can't draw a repeated id or an hour that doesn't exist. */
fun MomentSettings.sanitized(): MomentSettings =
    copy(
        moments =
            moments.distinctBy { it.id }.map {
                it.copy(start = it.start.coerceIn(0, DAY - 1), end = it.end.coerceIn(0, DAY - 1), days = it.days intersect ALL_DAYS)
            },
    )

/**
 * The moment that is on [now], or null. A pinned moment comes first, then
 * Shabbat while it is [resting] time. Of the others that are on, the one that started last
 * wins: a short moment inside working hours shows, and then work comes back.
 */
fun MomentSettings.at(
    now: LocalDateTime,
    resting: Boolean,
): HomeMoment? {
    if (!enabled) return null
    moments.firstOrNull { it.id == pinnedId }?.let { return it }
    val on = moments.filter { it.enabled }
    if (resting) on.firstOrNull { it.kind == MomentKind.SHABBAT }?.let { return it }
    return on
        .mapNotNull { moment -> moment.minutesSinceStart(now)?.let { moment to it } }
        .minByOrNull { (_, minutes) -> minutes }
        ?.first
}

/** Null when the moment isn't on. It may have started yesterday and run past midnight. */
private fun HomeMoment.minutesSinceStart(now: LocalDateTime): Int? {
    if (kind == MomentKind.SHABBAT) return null
    val length = Math.floorMod(end - start, DAY).let { if (it == 0) DAY else it }
    return (0L..1L).firstNotNullOfOrNull { daysAgo ->
        val minutes = now.hour * 60 + now.minute - start + daysAgo.toInt() * DAY
        minutes.takeIf { it in 0 until length && now.minusDays(daysAgo).dayOfWeek.value in days }
    }
}

/** On, with the usual moments the first time. [weekend] depends on where the phone is. */
fun MomentSettings.switchedOn(weekend: Set<DayOfWeek>): MomentSettings =
    copy(enabled = true, moments = moments.ifEmpty { usualMoments(weekend) })

private fun usualMoments(weekend: Set<DayOfWeek>): List<HomeMoment> =
    listOf(
        HomeMoment(
            id = "morning",
            kind = MomentKind.MORNING,
            start = 6 * 60,
            end = 9 * 60,
            suggestFirst = setOf(AppCategory.UTILITIES, AppCategory.HEALTH),
        ),
        HomeMoment(
            id = "work",
            kind = MomentKind.WORK,
            days = ALL_DAYS - weekend.map { it.value }.toSet(),
            start = 9 * 60,
            end = 17 * 60,
            suggestFirst = setOf(AppCategory.WORK, AppCategory.EDUCATION),
        ),
        HomeMoment(
            id = "evening",
            kind = MomentKind.EVENING,
            start = 17 * 60,
            end = 23 * 60,
            suggestFirst = setOf(AppCategory.ENTERTAINMENT, AppCategory.SOCIAL),
        ),
        HomeMoment(id = "shabbat", kind = MomentKind.SHABBAT),
    )

/** [moment] in place of the one with its id, or at the end if there is none. */
fun MomentSettings.with(moment: HomeMoment): MomentSettings =
    copy(moments = if (moments.any { it.id == moment.id }) moments.map { if (it.id == moment.id) moment else it } else moments + moment)

fun MomentSettings.without(id: String): MomentSettings =
    copy(moments = moments.filterNot { it.id == id }, pinnedId = pinnedId.takeIf { it != id })

/**
 * What the coming of [moment] changes: a moment with a layout of its own opens it, and any other
 * brings back the one that was open before. Null when there is nothing to change, so a layout
 * opened by hand stays until the next moment, unless the user has just [picked] this one.
 */
fun HomeLayouts.during(
    moment: HomeMoment?,
    picked: Boolean = false,
): HomeLayouts? {
    val own = moment?.layoutId?.takeIf { layout(it) != null }
    if (own == null) {
        val usual = byMoment?.usualId ?: return null
        return copy(activeId = if (layout(usual) == null) HomeLayouts.MAIN else usual, byMoment = null)
    }
    if (byMoment?.momentId == moment.id && byMoment.layoutId == own) {
        return if (picked && activeId != own) copy(activeId = own) else null
    }
    // A layout is arranged while it is open, so the moment's own may be open already. It can't be what comes after it.
    val usual = (byMoment?.usualId ?: activeId).takeIf { it != own } ?: HomeLayouts.MAIN
    return copy(activeId = own, byMoment = ShownByMoment(moment.id, own, usual))
}

/**
 * Puts away the pages that were there only for the layout of the moment that [ended]. One stays if
 * one of [inUse], the layouts that are shown from now on, has something on it, or if the user made it the default page.
 * They go the way of a page the user deletes, so they come back with their name and place. One the
 * user deleted meanwhile is gone already, and isn't touched.
 */
fun PagesSettings.withoutPagesOf(
    ended: ShownByMoment,
    inUse: List<HomeLayout>,
): PagesSettings =
    enabledPages
        .filter { !it.isBuiltIn && it.id in ended.pages && it.id != defaultPageId && inUse.all { layout -> layout.items(it.id).isEmpty() } }
        .fold(this) { pages, page -> pages.withoutPage(page.id) }

/**
 * The first [count] apps to suggest, with up to half of the places for the best ones of
 * [categories]. An app that was never used doesn't push out one that is, unless nothing is known.
 */
fun List<RankedApp>.suggestingFirst(
    categories: Set<AppCategory>,
    count: Int,
): List<RankedApp> {
    if (categories.isEmpty()) return take(count)
    val usageKnown = any { it.lastUsedTimestamp > 0 }
    val first = filter { it.app.category in categories && (!usageKnown || it.lastUsedTimestamp > 0) }.take((count + 1) / 2)
    val keys = first.mapTo(hashSetOf()) { it.app.key }
    return (first + filter { it.app.key !in keys }).take(count)
}
