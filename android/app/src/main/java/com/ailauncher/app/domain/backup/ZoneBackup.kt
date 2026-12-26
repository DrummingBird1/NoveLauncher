package com.ailauncher.app.domain.backup

import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.withZoneOf
import com.ailauncher.app.domain.drawer.withoutZone
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.IconSwipe
import com.ailauncher.app.domain.gestures.gestureTable
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.addPinned
import com.ailauncher.app.domain.home.fits
import com.ailauncher.app.domain.home.putBack
import com.ailauncher.app.domain.home.replaceContent
import com.ailauncher.app.domain.home.sameApp
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.PageLayoutSettings
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SmartControlSettings

/*
 * v20: a backup without a password can be read by anyone, so when the Personal Zone has a lock the
 * file doesn't name its apps anywhere: withoutZone takes them out. What the phone itself knows about
 * them stays when such a file is restored: withZoneOf puts it back. The zone is a set of package names,
 * and an app can leave it between the two: which apps the files left out is noted on the phone.
 *
 * A new setting that can name an app belongs in both. The saved layouts are in SavedLayoutsStore.
 */

fun LauncherSettings.withoutZone(zone: Set<String>): LauncherSettings {
    if (zone.isEmpty()) return this
    return copy(
        appearance = if (appearance.iconPackPackage in zone) appearance.copy(iconPackPackage = "") else appearance,
        pages = pages.copy(pageLayouts = pages.pageLayouts.mapValues { (_, page) -> page.copy(dockApps = page.dockApps - zone) }),
        security = security.copy(lockedAppPackages = security.lockedAppPackages - zone),
        news = if (news.embeddedAppPackage in zone) news.copy(embeddedAppPackage = NewsSettings().embeddedAppPackage) else news,
        hiddenApps = HiddenAppsSettings(hiddenApps.hiddenPackages - zone, hiddenApps.privateFolderPackages - zone),
        smartControl = smartControl.withoutZone(zone),
        homeLayout = homeLayout?.withoutZone(zone),
        drawer = drawer?.withoutZone(zone),
        appLooks = appLooks?.withoutPackages(zone),
    )
}

/** Whether something here is about [app], a package name; the saved layouts are for SavedLayoutsStore to tell. */
fun LauncherSettings.names(app: String): Boolean = withoutZone(setOf(app)) != this

/**
 * These settings, from a file written by [withoutZone], with what [here], the phone's own, say about the
 * apps of [zone]: those the file left out, wherever they are now. What is hidden or in the zone here stays so.
 */
fun LauncherSettings.withZoneOf(
    here: LauncherSettings,
    zone: Set<String>,
): LauncherSettings {
    val pack = here.appearance.iconPackPackage
    val newsApp = here.news.embeddedAppPackage
    return copy(
        appearance =
            if (pack in zone && appearance.iconPackPackage.isEmpty()) appearance.copy(iconPackPackage = pack) else appearance,
        pages = pages.withZoneOf(here.pages, zone),
        security = security.copy(lockedAppPackages = security.lockedAppPackages + here.security.lockedAppPackages.intersect(zone)),
        news =
            if (newsApp in zone && news.embeddedAppPackage == NewsSettings().embeddedAppPackage) {
                news.copy(embeddedAppPackage = newsApp)
            } else {
                news
            },
        hiddenApps =
            HiddenAppsSettings(
                hiddenApps.hiddenPackages + here.hiddenApps.hiddenPackages,
                hiddenApps.privateFolderPackages + here.hiddenApps.privateFolderPackages,
            ),
        smartControl = smartControl.withZoneOf(here.smartControl, zone),
        homeLayout = homeLayout?.withZoneOf(here.homeLayout ?: HomeLayout(), zone),
        drawer = drawer?.withZoneOf(here.drawer ?: DrawerSettings(), zone),
        appLooks = appLooks?.withZoneOf(here.appLooks ?: AppLooks(), zone),
    )
}

private fun PagesSettings.withZoneOf(
    here: PagesSettings,
    zone: Set<String>,
): PagesSettings =
    here.pageLayouts.entries.fold(this) { pages, (id, page) ->
        val theirs = pages.pageLayouts[id] ?: PageLayoutSettings(id)
        val secret = page.dockApps.filter { it in zone && it !in theirs.dockApps }
        if (secret.isEmpty()) {
            pages
        } else {
            pages.copy(
                pageLayouts =
                    pages.pageLayouts + (id to theirs.copy(dockApps = theirs.dockApps + secret)),
            )
        }
    }

private fun GestureAction.opensOneOf(zone: Set<String>): Boolean =
    when (this) {
        is GestureAction.OpenApp -> app.packageName in zone

        is GestureAction.OpenShortcut -> shortcut.packageName in zone

        // Named one by one, so that a new action that names an app isn't forgotten here.
        is GestureAction.OpenPage, GestureAction.None, GestureAction.Search, GestureAction.AppDrawer, GestureAction.Notifications,
        GestureAction.QuickSettings, GestureAction.LockScreen, GestureAction.EditHome, GestureAction.LauncherSettings,
        -> false
    }

private fun IconSwipe.names(zone: Set<String>) = app.packageName in zone || action.opensOneOf(zone)

private fun SmartControlSettings.withoutZone(zone: Set<String>): SmartControlSettings =
    copy(
        gestures = gestures?.filterValues { !it.opensOneOf(zone) },
        iconSwipes = iconSwipes.filterNot { it.names(zone) },
    )

/** A gesture that does something else in the backup does that; it can't do both. */
private fun SmartControlSettings.withZoneOf(
    here: SmartControlSettings,
    zone: Set<String>,
): SmartControlSettings {
    val theirs = gestureTable
    val secret =
        here.gestures.orEmpty().filter { (gesture, action) ->
            action.opensOneOf(zone) && (theirs[gesture] ?: GestureAction.None) == GestureAction.None
        }
    return copy(
        gestures = if (secret.isEmpty()) gestures else theirs + secret,
        iconSwipes = iconSwipes + here.iconSwipes.filter { mine -> mine.names(zone) && iconSwipes.none { it.app == mine.app } },
    )
}

/** The file says nothing about an app of [zone], but it does about another one with an icon from a pack in it: only not that icon. */
private fun AppLooks.withZoneOf(
    here: AppLooks,
    zone: Set<String>,
): AppLooks {
    val (secret, others) = here.looks.partition { it.app.packageName in zone }
    val start = looks.filter { theirs -> secret.none { it.app == theirs.app } } + secret
    return others.filter { it.iconPack in zone }.fold(AppLooks(start)) { all, mine ->
        val theirs = all.looks.firstOrNull { it.app == mine.app }
        if (theirs?.hasIcon == true) all else all.replace(theirs, (theirs ?: AppLook(mine.app)).withPackIcon(mine.iconPack, mine.iconName))
    }
}

/*
 * What an item is made of. Nothing else here looks inside one: an item that holds others, like a
 * folder, is taken apart in entries and partOf, and anything that names an app says so in owner.
 */

private fun HomeContent.entries(): List<HomeContent> =
    when (this) {
        is HomeContent.Folder -> apps.map { HomeContent.App(it) }
        is HomeContent.App, is HomeContent.Widget, is HomeContent.Shortcut, is HomeContent.Block -> listOf(this)
    }

/** This with only the [entries] that are [wanted]; null when there are none. */
private fun HomeContent.partOf(wanted: (HomeContent) -> Boolean): HomeContent? =
    when (this) {
        is HomeContent.Folder -> copy(apps = apps.filter { wanted(HomeContent.App(it)) }).takeIf { it.apps.isNotEmpty() }
        is HomeContent.App, is HomeContent.Widget, is HomeContent.Shortcut, is HomeContent.Block -> takeIf(wanted)
    }

/** The package of the app that one of the [entries] is about. A block is about none: what it shows is never stored. */
private val HomeContent.owner: String?
    get() =
        when (this) {
            is HomeContent.App -> app.packageName
            is HomeContent.Widget -> provider.substringBefore('/')
            is HomeContent.Shortcut -> packageName
            is HomeContent.Folder, is HomeContent.Block -> null
        }

private fun HomeContent.isSameAs(other: HomeContent): Boolean =
    when (this) {
        is HomeContent.App -> other is HomeContent.App && app.sameApp(other.app)
        is HomeContent.Shortcut -> other is HomeContent.Shortcut && copy(label = "") == other.copy(label = "")
        is HomeContent.Widget -> other is HomeContent.Widget && widgetId == other.widgetId
        is HomeContent.Folder, is HomeContent.Block -> this == other
    }

/** Everything in this place: a stack has more than its first. */
private val HomeItem.all: List<HomeContent> get() = listOf(content) + stacked

/** This place holding [contents]; null when there is nothing left to hold. */
private fun HomeItem.holding(contents: List<HomeContent>): HomeItem? =
    contents.firstOrNull()?.let {
        copy(content = it, stacked = contents.drop(1), autoChange = autoChange && contents.size > 1)
    }

/** Leaves holes where the apps of [zone] were. A folder with one other app in it becomes that app, as everywhere. */
fun HomeLayout.withoutZone(zone: Set<String>): HomeLayout {
    fun clean(items: List<HomeItem>) =
        items.mapNotNull { item ->
            item.holding(
                item.all.mapNotNull { content ->
                    val rest = content.partOf { it.owner !in zone }
                    (rest as? HomeContent.Folder)?.apps?.singleOrNull()?.let { HomeContent.App(it) } ?: rest
                },
            )
        }
    return copy(
        pages = pages.mapValues { clean(it.value) },
        dock = clean(dock),
        moreDock = moreDock.map(::clean).dropLastWhile { it.isEmpty() },
    )
}

/**
 * Puts what [here] has of the apps of [zone] back: into the folder it was in, else in its old place,
 * else in the first free one, on another page if need be. What the backup itself holds, from before it
 * was in the zone, stays where the backup has it.
 */
fun HomeLayout.withZoneOf(
    here: HomeLayout,
    zone: Set<String>,
): HomeLayout {
    val start = sanitized().let { it.copy(nextId = maxOf(it.nextId, here.nextId)) }
    val theirs = start.zones.flatMap { start.items(it) }.flatMap { item -> item.all.flatMap { it.entries() } }
    val secret =
        here.zones.flatMap { page ->
            here.items(page).mapNotNull { item ->
                item
                    .holding(item.all.mapNotNull { it.partOf { mine -> mine.owner in zone && theirs.none { t -> t.isSameAs(mine) } } })
                    ?.let { page to it }
            }
        }
    val displaced = mutableListOf<Pair<String, HomeItem>>()
    val inPlace =
        secret.fold(start) { layout, (page, item) ->
            val free = if (layout.find(item.id) == null) item else item.copy(id = layout.nextId)
            when {
                item.content is HomeContent.Folder -> {
                    layout.backInFolder(here, item.id, item.content) ?: layout.place(page, free)
                }

                else -> {
                    layout.backInStack(here, page, item) ?: layout.place(page, free)
                }
            } ?: layout.also { displaced += page to item }
        }
    // After the others, so that none of these takes the old place of one of them.
    return displaced
        .fold(inPlace) { layout, (page, item) ->
            val pages = (listOf(page, LauncherPage.HOME.id) + layout.pages.keys).distinct()
            val id = layout.nextId
            val added = layout.addPinned(pages, item.content, item.spanX, item.spanY) ?: return@fold layout
            val (zoneOfIt, placed) = added.find(id) ?: return@fold added
            added.withItems(
                zoneOfIt,
                added.items(zoneOfIt).map { if (it == placed) it.copy(stacked = item.stacked, autoChange = item.autoChange) else it },
            )
        }.sanitized()
}

/** Null when the folder isn't there any more. One left with a single app was saved as just that app. */
private fun HomeLayout.backInFolder(
    here: HomeLayout,
    id: Long,
    secret: HomeContent.Folder,
): HomeLayout? {
    val whole = here.find(id)?.second?.content as? HomeContent.Folder ?: return null
    val theirs =
        when (val now = find(id)?.second?.content) {
            is HomeContent.Folder -> now
            is HomeContent.App -> HomeContent.Folder(whole.name, listOf(now.app))
            else -> return null
        }
    // The id alone can be another folder's, in a backup from another phone.
    if (theirs.apps.none { app -> whole.apps.any { it.sameApp(app) } }) return null
    return replaceContent(id, theirs.copy(apps = theirs.apps.putBack(secret.apps, whole.apps)))
}

/** The rest of a stack goes back behind what the backup kept of it, in the phone's order. Null when it isn't that place. */
private fun HomeLayout.backInStack(
    here: HomeLayout,
    page: String,
    secret: HomeItem,
): HomeLayout? {
    val whole = here.find(secret.id)?.second ?: return null
    val (at, now) = find(secret.id) ?: return null
    val same = at == page && whole.stacked.isNotEmpty() && now.all.all { mine -> whole.all.any { it.isSameAs(mine) } }
    if (!same) return null
    val merged = whole.all.filter { one -> (now.all + secret.all).any { it.isSameAs(one) } }
    val joined = now.copy(content = merged.first(), stacked = merged.drop(1), autoChange = whole.autoChange && merged.size > 1)
    return withItems(at, items(at).map { if (it.id == secret.id) joined else it })
}

private fun HomeLayout.place(
    page: String,
    item: HomeItem,
): HomeLayout? = if (fits(page, item)) withItems(page, items(page) + item).copy(nextId = maxOf(nextId, item.id + 1)) else null
