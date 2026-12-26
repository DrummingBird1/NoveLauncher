package com.ailauncher.app.domain.backup

import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.drawer.withZoneOf
import com.ailauncher.app.domain.drawer.withoutZone
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.gestureTable
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.putBack
import com.ailauncher.app.domain.home.regrid
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.SmartControlSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the zone's apps go when the phone changed since the backup. The plain cases are in ZoneInBackupTest. */
class ZoneBackupTest {
    private val zone = setOf("diary")
    private val diary = HomeContent.App(AppRef("diary"))
    private val mail = HomeContent.App(AppRef("mail"))
    private val maps = HomeContent.App(AppRef("maps"))

    private fun HomeLayout.contents(page: String = "home") = items(page).map { it.content }

    private fun full(content: (Int) -> HomeContent = { HomeContent.App(AppRef("app$it")) }) =
        (0 until HomeLayout.DEFAULT_COLUMNS * HomeLayout.DEFAULT_ROWS).fold(HomeLayout()) { layout, i -> layout.add("home", content(i))!! }

    @Test fun `an app whose place is taken goes to the next free one`() {
        val backup = HomeLayout().add("home", mail)!!
        val here = HomeLayout().add("home", diary)!!
        val merged = backup.withZoneOf(here, zone)

        assertEquals(listOf(mail, diary), merged.contents())
        assertEquals(listOf(0 to 0, 1 to 0), merged.items("home").map { it.x to it.y })
        assertEquals("every item has an id of its own", 2, merged.items("home").distinctBy { it.id }.size)
        assertEquals(merged, merged.sanitized())
        assertEquals("a second restore adds nothing", merged, merged.withZoneOf(merged, zone))
    }

    @Test fun `and to another page when its own is full`() {
        val backup = full().add("custom_1", mail)!!
        val merged = backup.withZoneOf(HomeLayout().add("home", diary)!!, zone)
        assertEquals(full().items("home"), merged.items("home"))
        assertEquals(listOf(mail, diary), merged.contents("custom_1"))
    }

    @Test fun `one that has to move doesn't take the place of another`() {
        // The first app's cell is taken in the backup, and the next free one is where the shortcut was.
        val shortcut = HomeContent.Shortcut("diary", "today", "Today")
        val here = HomeLayout().add("home", diary)!!.add("home", shortcut)!!
        val merged = HomeLayout().add("home", mail)!!.withZoneOf(here, zone)
        assertEquals(1 to 0, merged.items("home").first { it.content == shortcut }.let { it.x to it.y })
        assertEquals(2 to 0, merged.items("home").first { it.content == diary }.let { it.x to it.y })
    }

    @Test fun `a widget is made smaller for a smaller grid`() {
        val widget = HomeContent.Widget(7, "diary/.Widget")
        val here = HomeLayout().add("home", widget, spanX = 5, spanY = 2)!!
        val merged = HomeLayout().regrid(4, 4)!!.withZoneOf(here, zone)
        assertEquals(4 to 2, merged.items("home").single().let { it.spanX to it.spanY })
    }

    @Test fun `an app goes back into its folder, also one that the backup holds as a single app`() {
        val here = HomeLayout().add("home", HomeContent.Folder("Mine", listOf(AppRef("mail"), AppRef("diary"))))!!
        val backup = here.withoutZone(zone)
        assertEquals(listOf(mail), backup.contents())
        assertEquals(here, backup.withZoneOf(here, zone))
    }

    @Test fun `but not into another phone's folder that happens to have the same number`() {
        val here = HomeLayout().add("home", HomeContent.Folder("Mine", listOf(AppRef("mail"), AppRef("diary"))))!!
        val theirs = HomeContent.Folder("Theirs", listOf(AppRef("chat"), AppRef("maps")))
        val merged = HomeLayout().add("home", theirs)!!.withZoneOf(here, zone)
        assertEquals(listOf(theirs, diary), merged.contents())
    }

    @Test fun `an app that the backup has in the same page, from before it was in the zone, is there once`() {
        val backup = HomeLayout().add("home", mail)!!.add("home", diary)!!
        val here = HomeLayout().add("home", diary)!!
        assertEquals(listOf(mail, diary), backup.withZoneOf(here, zone).contents())
    }

    @Test fun `also when the phone has it somewhere else by now`() {
        val backup = HomeLayout().add("home", mail)!!.add("home", diary)!!
        val inFolder = HomeContent.Folder("New", listOf(AppRef("maps"), AppRef("diary")))
        for (here in listOf(
            HomeLayout().add(HomeLayout.DOCK, diary)!!,
            HomeLayout().add("custom_1", diary)!!,
            HomeLayout().add("home", inFolder)!!,
        )) {
            assertEquals(backup, backup.withZoneOf(here, zone).copy(nextId = backup.nextId))
        }
        val folder = HomeLayout().add("home", HomeContent.Folder("Old", listOf(AppRef("mail"), AppRef("diary"))))!!
        assertEquals(folder, folder.withZoneOf(HomeLayout().add("home", diary)!!, zone))
    }

    @Test fun `an app the phone has in two places keeps both`() {
        val here = HomeLayout().add("home", diary)!!.add("home", mail)!!.add(HomeLayout.DOCK, diary)!!
        val merged = here.withoutZone(zone).withZoneOf(here, zone)
        assertEquals(here.dock, merged.dock)
        assertEquals(here.items("home"), merged.items("home").sortedBy { it.id })
    }

    @Test fun `an app goes back to its old place among the others in a folder`() {
        val apps = listOf("diary", "mail", "maps", "chat").map { AppRef(it) }
        val here = HomeLayout().add("home", HomeContent.Folder("Mine", apps))!!
        val both = setOf("diary", "maps")
        assertEquals(here, here.withoutZone(both).withZoneOf(here, both))

        val drawer = DrawerSettings().createFolder("Mine", apps)
        assertEquals(drawer, drawer.withoutZone(both).withZoneOf(drawer, both))
    }

    @Test fun `and to the end when the others are in another order in the backup`() {
        val here = listOf("diary", "mail", "maps").map { AppRef(it) }
        val theirs = listOf("maps", "new", "mail").map { AppRef(it) }
        assertEquals(theirs + AppRef("diary"), theirs.putBack(listOf(AppRef("diary")), here))
    }

    @Test fun `an icon from a pack in the zone doesn't take the backup's name or icon away`() {
        fun looks(vararg looks: AppLook) = LauncherSettings(appLooks = AppLooks(looks.toList()))
        val here = looks(AppLook(AppRef("maps"), name = "Nav").withPackIcon("diary", "ic"))

        fun restored(backup: LauncherSettings) =
            backup
                .withZoneOf(here, zone)
                .appLooks!!
                .looks
                .single()
        val named = AppLook(AppRef("maps"), name = "Map")
        assertEquals(named.withPackIcon("diary", "ic"), restored(looks(named)))
        assertEquals(named.withPicture("p.webp"), restored(looks(named.withPicture("p.webp"))))
        assertEquals(AppLook(AppRef("maps")).withPackIcon("diary", "ic"), restored(looks()))
    }

    @Test fun `a page left empty by the backup keeps the numbers of its items`() {
        val here = HomeLayout().add("home", maps)!!.add("home", diary)!!
        val merged = here.withoutZone(zone).remove(1)!!.withZoneOf(here, zone)
        assertEquals(diary, merged.find(2)!!.second.content)
    }

    @Test fun `a gesture the backup uses for something else follows the backup, an unused one stays`() {
        val open = GestureAction.OpenApp(AppRef("diary"))
        val here =
            LauncherSettings(
                hiddenApps = HiddenAppsSettings(privateFolderPackages = zone),
                smartControl =
                    SmartControlSettings()
                        .withGesture(HomeGesture.SWIPE_UP, open)
                        .withGesture(HomeGesture.ROTATE, open)
                        .withGesture(HomeGesture.PINCH_IN, open),
            )
        val backup = LauncherSettings(smartControl = SmartControlSettings().withGesture(HomeGesture.PINCH_IN, GestureAction.None))
        val merged = backup.withZoneOf(here, zone)

        assertEquals(
            mapOf(
                HomeGesture.SWIPE_UP to GestureAction.AppDrawer,
                HomeGesture.SWIPE_DOWN to GestureAction.Notifications,
                HomeGesture.ROTATE to open,
                HomeGesture.PINCH_IN to open,
            ),
            merged.smartControl.gestureTable,
        )
        assertTrue("diary" in merged.hiddenApps.privateFolderPackages)
    }

    @Test fun `a zone widget behind a stack or on a further dock page isn't named, and comes back`() {
        val secret = HomeContent.Widget(7, "diary/diary.Widget")
        val shown = HomeContent.Widget(8, "mail/mail.Widget")
        val base = HomeLayout().add("home", shown)!!
        val stacked = base.withItems("home", base.items("home").map { it.copy(stacked = listOf(secret), autoChange = true) })
        val layout = stacked.add(dockZone(1), diary)!!
        val file = layout.withoutZone(zone)
        assertTrue("diary" !in file.toString())
        assertEquals(layout, file.withZoneOf(layout, zone))
    }
}
