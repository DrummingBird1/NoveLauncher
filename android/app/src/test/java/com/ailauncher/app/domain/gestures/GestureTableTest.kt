package com.ailauncher.app.domain.gestures

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.addPinned
import com.ailauncher.app.domain.home.resolve
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.SmartControlSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureTableTest {
    private val chat = AppRef("com.chat")
    private val friend = HomeContent.Shortcut("com.chat", "friend", "Friend", 0)

    private fun app(
        packageName: String,
        activityName: String = "",
        profile: AppProfile = AppProfile.PERSONAL,
    ) = AppInfo(packageName, packageName, null, AppCategory.UNCATEGORIZED, false, 0L, 0L, activityName, profile, profile.ordinal * 10L)

    private val chatApp = app("com.chat")

    /** Looks up stored apps among [apps], as on a phone with a personal and, unless [work] is false, a work profile. */
    private fun on(
        vararg apps: AppInfo,
        work: Boolean = true,
    ): (AppRef) -> AppInfo? {
        val serials = if (work) setOf(0L, AppProfile.WORK.ordinal * 10L) else setOf(0L)
        return { it.resolve(apps.toList(), serials) }
    }

    @Test fun `the three old switches give the same gestures as before, in every combination`() {
        val both = listOf(true, false)
        for (up in both) {
            for (down in both) {
                for (tap in both) {
                    val old = SmartControlSettings(swipeUpAppDrawer = up, swipeDownNotifications = down, doubleTapToSleep = tap)
                    assertEquals(if (up) GestureAction.AppDrawer else GestureAction.None, old.actionFor(HomeGesture.SWIPE_UP))
                    assertEquals(if (down) GestureAction.Notifications else GestureAction.None, old.actionFor(HomeGesture.SWIPE_DOWN))
                    assertEquals(if (tap) GestureAction.LockScreen else GestureAction.None, old.actionFor(HomeGesture.DOUBLE_TAP))
                }
            }
        }
    }

    @Test fun `the new gestures start with nothing`() {
        val new = HomeGesture.entries - setOf(HomeGesture.SWIPE_UP, HomeGesture.SWIPE_DOWN, HomeGesture.DOUBLE_TAP)
        new.forEach { assertEquals(GestureAction.None, SmartControlSettings().actionFor(it)) }
        assertEquals(GestureAction.None, SmartControlSettings().iconSwipe(chatApp, on(chatApp)))
    }

    @Test fun `the old switches are converted once`() {
        val changed =
            SmartControlSettings(doubleTapToSleep = true)
                .withGesture(HomeGesture.PINCH_IN, GestureAction.EditHome)
                .withGesture(HomeGesture.SWIPE_UP, GestureAction.None)
        assertEquals(GestureAction.LockScreen, changed.actionFor(HomeGesture.DOUBLE_TAP))
        assertEquals(GestureAction.EditHome, changed.actionFor(HomeGesture.PINCH_IN))
        assertEquals("the old switch must not bring it back", GestureAction.None, changed.actionFor(HomeGesture.SWIPE_UP))
    }

    @Test fun `with gestures switched off nothing runs, and the choices are kept`() {
        val phone = on(chatApp)
        val off = SmartControlSettings(gesturesEnabled = false).withIconSwipe(chatApp, GestureAction.OpenApp(chat), phone)
        HomeGesture.entries.forEach { assertEquals(GestureAction.None, off.actionFor(it, chatApp, phone)) }
        val on = off.copy(gesturesEnabled = true)
        assertEquals(GestureAction.OpenApp(chat), on.actionFor(HomeGesture.SWIPE_UP, chatApp, phone))
    }

    @Test fun `an icon's own swipe up comes before the page's, on that icon and for that gesture only`() {
        val other = app("com.other")
        val phone = on(chatApp, other)
        val settings = SmartControlSettings().withIconSwipe(chatApp, GestureAction.OpenShortcut(friend), phone)
        assertEquals(GestureAction.OpenShortcut(friend), settings.actionFor(HomeGesture.SWIPE_UP, chatApp, phone))
        assertEquals(GestureAction.AppDrawer, settings.actionFor(HomeGesture.SWIPE_UP, other, phone))
        assertEquals(GestureAction.AppDrawer, settings.actionFor(HomeGesture.SWIPE_UP, null, phone))
        assertEquals(GestureAction.Notifications, settings.actionFor(HomeGesture.SWIPE_DOWN, chatApp, phone))
        assertEquals(GestureAction.None, settings.actionFor(HomeGesture.TWO_FINGER_SWIPE_UP, chatApp, phone))
        assertEquals(SmartControlSettings(), settings.withIconSwipe(chatApp, GestureAction.None, phone))
    }

    @Test fun `an icon keeps its swipe when an update renames the app's activity`() {
        val before = app("com.chat", "com.chat.Main")
        val after = app("com.chat", "com.chat.NewMain")
        val settings = SmartControlSettings().withIconSwipe(before, GestureAction.Search, on(before))
        assertEquals(GestureAction.Search, settings.actionFor(HomeGesture.SWIPE_UP, after, on(after)))

        val changed = settings.withIconSwipe(after, GestureAction.EditHome, on(after))
        assertEquals(
            "changed, not added",
            listOf(IconSwipe(AppRef("com.chat", "com.chat.NewMain"), GestureAction.EditHome)),
            changed.iconSwipes,
        )
        assertEquals(emptyList<IconSwipe>(), settings.withIconSwipe(after, GestureAction.None, on(after)).iconSwipes)
    }

    @Test fun `two icons of one package have a swipe each`() {
        val dialer = app("com.phone", "com.phone.Dialer")
        val contacts = app("com.phone", "com.phone.Contacts")
        val phone = on(dialer, contacts)
        val one = SmartControlSettings().withIconSwipe(contacts, GestureAction.Search, phone)
        assertEquals(GestureAction.None, one.iconSwipe(dialer, phone))
        val both = one.withIconSwipe(dialer, GestureAction.EditHome, phone)
        assertEquals(GestureAction.Search, both.iconSwipe(contacts, phone))
        assertEquals(GestureAction.EditHome, both.iconSwipe(dialer, phone))
    }

    @Test fun `a work copy's swipe goes to the personal icon only where there is no such profile`() {
        val work = app("com.chat", profile = AppProfile.WORK)
        val settings = SmartControlSettings().withIconSwipe(work, GestureAction.Search, on(chatApp, work))
        assertEquals(GestureAction.None, settings.iconSwipe(chatApp, on(chatApp, work)))
        assertEquals("work apps are paused", GestureAction.None, settings.iconSwipe(chatApp, on(chatApp)))
        assertEquals("restored on another phone", GestureAction.Search, settings.iconSwipe(chatApp, on(chatApp, work = false)))
    }

    @Test fun `an app keeps the shortcuts that the home screen or a gesture still uses`() {
        val layout = HomeLayout(columns = 4, rows = 4).addPinned(listOf("home"), friend)!!
        val settings =
            SmartControlSettings()
                .withGesture(HomeGesture.ROTATE, GestureAction.OpenShortcut(friend.copy(shortcutId = "group")))
                .withGesture(HomeGesture.PINCH_IN, GestureAction.OpenShortcut(friend.copy(userSerial = 10, shortcutId = "work")))
                .withIconSwipe(chatApp, GestureAction.OpenShortcut(friend), on(chatApp))
        assertEquals(listOf("friend", "group"), shortcutIdsInUse(listOf(layout), settings, "com.chat", 0))
        assertEquals(listOf("group", "friend"), shortcutIdsInUse(emptyList(), settings, "com.chat", 0))
        assertEquals(emptyList<String>(), shortcutIdsInUse(listOf(layout), settings, "com.other", 0))
    }

    @Test fun `an action whose app or page is gone is missing`() {
        val targets = GestureTargets(listOf(app("com.chat")), setOf(0L), listOf(LauncherPage.HOME))
        assertFalse(targets.isMissing(GestureAction.OpenApp(chat)))
        assertFalse(targets.isMissing(GestureAction.OpenShortcut(friend)))
        assertFalse(targets.isMissing(GestureAction.OpenPage(LauncherPage.HOME.id)))
        assertFalse(targets.isMissing(GestureAction.Search))
        assertTrue(targets.isMissing(GestureAction.OpenApp(AppRef("com.gone"))))
        assertTrue(targets.isMissing(GestureAction.OpenShortcut(friend.copy(packageName = "com.gone"))))
        assertTrue(targets.isMissing(GestureAction.OpenPage("news")))
        assertTrue(targets.isMissing(GestureAction.AppDrawer))
    }

    @Test fun `the stored names stay the same`() {
        val actions =
            mapOf(
                "none" to GestureAction.None,
                "app" to GestureAction.OpenApp(chat),
                "shortcut" to GestureAction.OpenShortcut(friend),
                "search" to GestureAction.Search,
                "app_drawer" to GestureAction.AppDrawer,
                "page" to GestureAction.OpenPage("news"),
                "notifications" to GestureAction.Notifications,
                "quick_settings" to GestureAction.QuickSettings,
                "lock_screen" to GestureAction.LockScreen,
                "edit_home" to GestureAction.EditHome,
                "launcher_settings" to GestureAction.LauncherSettings,
            )
        actions.forEach { (name, action) ->
            val json = Json.encodeToString(action)
            assertTrue("$json is not \"$name\"", json.contains("\"type\":\"$name\""))
            assertEquals(action, Json.decodeFromString<GestureAction>(json))
        }
        assertEquals(
            listOf("SWIPE_UP", "SWIPE_DOWN", "TWO_FINGER_SWIPE_UP", "TWO_FINGER_SWIPE_DOWN", "DOUBLE_TAP", "PINCH_IN", "ROTATE"),
            HomeGesture.entries.map { it.name },
        )
    }
}
