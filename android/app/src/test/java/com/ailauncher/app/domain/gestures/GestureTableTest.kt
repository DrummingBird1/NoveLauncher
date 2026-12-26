package com.ailauncher.app.domain.gestures

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.addPinned
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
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

    private fun app(packageName: String) = AppInfo(packageName, packageName, null, AppCategory.UNCATEGORIZED, false, 0L, 0L)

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
        assertEquals(GestureAction.None, SmartControlSettings().iconSwipe(chat))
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
        val on = SmartControlSettings().withIconSwipe(chat, GestureAction.OpenApp(chat))
        val off = on.copy(gesturesEnabled = false)
        HomeGesture.entries.forEach { assertEquals(GestureAction.None, off.actionFor(it, chat)) }
        assertEquals(GestureAction.OpenApp(chat), off.copy(gesturesEnabled = true).actionFor(HomeGesture.SWIPE_UP, chat))
    }

    @Test fun `an icon's own swipe up comes before the page's, on that icon and for that gesture only`() {
        val settings = SmartControlSettings().withIconSwipe(chat, GestureAction.OpenShortcut(friend))
        assertEquals(GestureAction.OpenShortcut(friend), settings.actionFor(HomeGesture.SWIPE_UP, chat))
        assertEquals(GestureAction.AppDrawer, settings.actionFor(HomeGesture.SWIPE_UP, AppRef("com.other")))
        assertEquals(GestureAction.AppDrawer, settings.actionFor(HomeGesture.SWIPE_UP))
        assertEquals(GestureAction.Notifications, settings.actionFor(HomeGesture.SWIPE_DOWN, chat))
        assertEquals(GestureAction.None, settings.actionFor(HomeGesture.TWO_FINGER_SWIPE_UP, chat))
        assertEquals(SmartControlSettings(), settings.withIconSwipe(chat, GestureAction.None))
    }

    @Test fun `an app keeps the shortcuts that the home screen or a gesture still uses`() {
        val layout = HomeLayout(columns = 4, rows = 4).addPinned(listOf("home"), friend)!!
        val settings =
            SmartControlSettings()
                .withGesture(HomeGesture.ROTATE, GestureAction.OpenShortcut(friend.copy(shortcutId = "group")))
                .withGesture(HomeGesture.PINCH_IN, GestureAction.OpenShortcut(friend.copy(userSerial = 10, shortcutId = "work")))
                .withIconSwipe(chat, GestureAction.OpenShortcut(friend))
        assertEquals(listOf("friend", "group"), shortcutIdsInUse(layout, settings, "com.chat", 0))
        assertEquals(listOf("group", "friend"), shortcutIdsInUse(null, settings, "com.chat", 0))
        assertEquals(emptyList<String>(), shortcutIdsInUse(layout, settings, "com.other", 0))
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
