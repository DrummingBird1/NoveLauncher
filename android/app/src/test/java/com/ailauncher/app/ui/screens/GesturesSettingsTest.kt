package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.ComponentName
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.GestureTargets
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.IconSwipe
import com.ailauncher.app.domain.gestures.actionFor
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.ui.gestures.GestureChoices
import com.ailauncher.app.ui.gestures.LockScreenAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Gestures page. Choosing "Turn the screen off" while the accessibility helper is off must
 * show the Play prominent disclosure first, and only an explicit "Open accessibility settings"
 * (consent) may set it. See PLAY_POLICY_NOTES.md section 1.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class GesturesSettingsTest {
    @get:Rule val composeRule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val chat = AppInfo("com.chat", "Chat", null, AppCategory.UNCATEGORIZED, false, 0L, 0L)
    private val friend = HomeContent.Shortcut("com.chat", "friend", "Dana", 0)

    private fun str(
        id: Int,
        vararg args: Any,
    ) = app.getString(id, *args)

    private var settings by mutableStateOf(SmartControlSettings())

    private fun show(
        apps: List<AppInfo> = listOf(chat),
        lockedApps: Set<String> = emptySet(),
        beforeOpening: (String, () -> Unit) -> Unit = { _, action -> action() },
    ) = composeRule.setContent {
        GesturesSection(
            settings,
            GestureChoices(
                GestureTargets(apps, apps.map { it.userSerial }.toSet(), listOf(LauncherPage.HOME, LauncherPage.APPS)),
                lockedApps,
                shortcutsOf = { listOf(friend) },
                beforeOpening = beforeOpening,
            ),
        ) { change -> settings = change(settings) }
    }

    private fun scrollTo(text: String) = composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    private fun open(gesture: Int) {
        scrollTo(str(gesture))
        composeRule.onNode(hasText(str(gesture)) and hasClickAction()).performClick()
    }

    private fun inDialog(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private fun pick(text: String) {
        composeRule
            .onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasText(text))
        composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
    }

    @Test fun `the screen-off action shows the disclosure first and Cancel changes nothing`() {
        show()
        open(R.string.gesture_name_double_tap)
        pick(str(R.string.gesture_action_lock))

        inDialog(str(R.string.gesture_lock_setup_body)).assertExists()
        assertEquals("not before consent", GestureAction.None, settings.actionFor(HomeGesture.DOUBLE_TAP))

        inDialog(str(R.string.action_cancel)).performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals("Cancel is non-consent", GestureAction.None, settings.actionFor(HomeGesture.DOUBLE_TAP))
        assertNull("Cancel must not open system settings", shadowOf(app).nextStartedActivity)
    }

    @Test fun `consenting sets the action and opens accessibility settings`() {
        show()
        open(R.string.gesture_name_pinch)
        pick(str(R.string.gesture_action_lock))
        inDialog(str(R.string.gesture_lock_setup_open)).performClick()

        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(GestureAction.LockScreen, settings.actionFor(HomeGesture.PINCH_IN))
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(app).nextStartedActivity?.action)
    }

    @Test fun `with the helper already enabled the action is set directly`() {
        val me = ComponentName(app, LockScreenAccessibilityService::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, me)
        show()
        open(R.string.gesture_name_double_tap)
        pick(str(R.string.gesture_action_lock))

        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(GestureAction.LockScreen, settings.actionFor(HomeGesture.DOUBLE_TAP))
    }

    @Test fun `other actions are set at once, without the disclosure`() {
        show()
        open(R.string.gesture_name_swipe_down)
        pick(str(R.string.gesture_action_quick_settings))
        composeRule.onNode(isDialog()).assertDoesNotExist()
        open(R.string.gesture_name_rotate)
        pick(str(R.string.gesture_action_app))
        pick("Chat")
        open(R.string.gesture_name_two_up)
        pick(str(R.string.gesture_action_page))
        pick(LauncherPage.APPS.localizedName(app))

        assertEquals(GestureAction.QuickSettings, settings.actionFor(HomeGesture.SWIPE_DOWN))
        assertEquals(GestureAction.OpenApp(AppRef("com.chat")), settings.actionFor(HomeGesture.ROTATE))
        assertEquals(GestureAction.OpenPage("apps"), settings.actionFor(HomeGesture.TWO_FINGER_SWIPE_UP))
        assertEquals("the others keep what they did", GestureAction.AppDrawer, settings.actionFor(HomeGesture.SWIPE_UP))
    }

    @Test fun `a locked app's shortcuts are listed only once it is opened, and never named on the page`() {
        var unlock = {}
        show(lockedApps = setOf("com.chat")) { _, action -> unlock = action }
        open(R.string.gesture_name_rotate)
        pick(str(R.string.gesture_action_shortcut))
        pick("Chat")
        composeRule.onNodeWithText("Dana").assertDoesNotExist()

        composeRule.runOnIdle { unlock() }
        pick("Dana")
        assertEquals(GestureAction.OpenShortcut(friend), settings.actionFor(HomeGesture.ROTATE))
        composeRule.onNode(hasText("Dana", substring = true)).assertDoesNotExist()
    }

    @Test fun `an uninstalled app shows as missing, and its icon swipe isn't listed`() {
        val gone = AppRef("com.gone")
        settings =
            settings
                .withGesture(HomeGesture.SWIPE_UP, GestureAction.OpenApp(gone))
                .copy(
                    iconSwipes =
                        listOf(
                            IconSwipe(gone, GestureAction.OpenApp(AppRef("com.chat"))),
                            IconSwipe(AppRef("com.chat"), GestureAction.OpenShortcut(friend)),
                        ),
                )
        show()
        composeRule.onNode(hasText(str(R.string.gesture_app_missing))).assertExists()
        scrollTo("Chat")
        composeRule.onNode(hasText("Chat · Dana")).assertExists()
        composeRule.onNode(hasText("com.gone", substring = true)).assertDoesNotExist()
    }

    @Test fun `an icon swipe can be removed after the app renamed its activity`() {
        settings = settings.copy(iconSwipes = listOf(IconSwipe(AppRef("com.chat", "com.chat.Old"), GestureAction.OpenShortcut(friend))))
        show(listOf(chat.copy(activityName = "com.chat.New")))
        scrollTo("Chat")
        composeRule.onNode(hasText("Chat") and hasClickAction()).performClick()
        pick(str(R.string.gesture_action_none))

        assertEquals(emptyList<IconSwipe>(), settings.iconSwipes)
        composeRule.onNode(hasText("Chat") and hasClickAction()).assertDoesNotExist()
    }

    @Test fun `a work copy is told apart from the personal one, in the list and once chosen`() {
        val work = chat.copy(profile = AppProfile.WORK, userSerial = 10)
        val workName = "Chat (${str(R.string.profile_work_app)})"
        settings = settings.copy(iconSwipes = listOf(IconSwipe(AppRef("com.chat", userSerial = 10), GestureAction.OpenShortcut(friend))))
        show(listOf(chat, work))
        scrollTo(workName)
        composeRule.onNode(hasText("Chat · Dana")).assertExists()
        open(R.string.gesture_name_rotate)
        pick(str(R.string.gesture_action_app))
        inDialog("Chat").assertExists()
        pick(workName)

        assertEquals(GestureAction.OpenApp(AppRef("com.chat", userSerial = 10)), settings.actionFor(HomeGesture.ROTATE))
        scrollTo(str(R.string.gesture_name_rotate))
        composeRule.onNode(hasText(str(R.string.gesture_action_app_named, workName))).assertExists()
    }

    @Test fun `the app list finds a renamed app by the name it came with`() {
        show(
            listOf(
                chat.copy(label = "Friends", originalLabel = "Chat"),
                chat.copy(packageName = "com.maps", label = "Maps", originalLabel = "Maps"),
            ),
        )
        open(R.string.gesture_name_rotate)
        pick(str(R.string.gesture_action_app))
        composeRule.onNode(hasSetTextAction()).performTextInput("chat")

        inDialog("Friends").assertExists()
        inDialog("Maps").assertDoesNotExist()
    }

    @Test fun `the long-press vibration switch stays reachable with gestures off`() {
        settings = SmartControlSettings(gesturesEnabled = false, hapticFeedback = true)
        show()
        composeRule.onNode(hasText(str(R.string.gesture_name_swipe_up))).assertDoesNotExist()
        val switches = composeRule.onAllNodes(isToggleable())
        switches.assertCountEquals(2)
        switches[1].performClick()

        assertFalse(settings.hapticFeedback)
    }
}
