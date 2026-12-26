package com.ailauncher.app.domain.gestures

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.resolve
import com.ailauncher.app.domain.home.shortcutIds
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.SmartControlSettings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * v20: what each home-screen gesture does. The table is part of SmartControlSettings, so it
 * travels with backups. The names here are stored: never rename or remove one.
 */

@Serializable enum class HomeGesture {
    SWIPE_UP,
    SWIPE_DOWN,
    TWO_FINGER_SWIPE_UP,
    TWO_FINGER_SWIPE_DOWN,
    DOUBLE_TAP,
    PINCH_IN,
    ROTATE,
}

@Serializable sealed interface GestureAction {
    @Serializable
    @SerialName("none")
    data object None : GestureAction

    @Serializable
    @SerialName("app")
    data class OpenApp(
        val app: AppRef,
    ) : GestureAction

    @Serializable
    @SerialName("shortcut")
    data class OpenShortcut(
        val shortcut: HomeContent.Shortcut,
    ) : GestureAction

    @Serializable
    @SerialName("search")
    data object Search : GestureAction

    @Serializable
    @SerialName("app_drawer")
    data object AppDrawer : GestureAction

    @Serializable
    @SerialName("page")
    data class OpenPage(
        val pageId: String,
    ) : GestureAction

    @Serializable
    @SerialName("notifications")
    data object Notifications : GestureAction

    @Serializable
    @SerialName("quick_settings")
    data object QuickSettings : GestureAction

    @Serializable
    @SerialName("lock_screen")
    data object LockScreen : GestureAction

    @Serializable
    @SerialName("edit_home")
    data object EditHome : GestureAction

    @Serializable
    @SerialName("launcher_settings")
    data object LauncherSettings : GestureAction
}

/** The swipe up that belongs to one app's icon. */
@Serializable data class IconSwipe(
    val app: AppRef,
    val action: GestureAction,
)

/** Until the first change on the Gestures page, the three switches of the versions before 20 decide. */
val SmartControlSettings.gestureTable: Map<HomeGesture, GestureAction>
    get() =
        gestures ?: buildMap {
            if (swipeUpAppDrawer) put(HomeGesture.SWIPE_UP, GestureAction.AppDrawer)
            if (swipeDownNotifications) put(HomeGesture.SWIPE_DOWN, GestureAction.Notifications)
            if (doubleTapToSleep) put(HomeGesture.DOUBLE_TAP, GestureAction.LockScreen)
        }

fun SmartControlSettings.withGesture(
    gesture: HomeGesture,
    action: GestureAction,
): SmartControlSettings = copy(gestures = gestureTable + (gesture to action))

/**
 * The swipe up of [app]'s icon. [resolve] finds the app a stored reference opens now (AppRef.resolve):
 * the icon on the home screen is found that way too, so its swipe stays with it when the app renames
 * its activity, or after a restore on another phone.
 */
fun SmartControlSettings.iconSwipe(
    app: AppInfo,
    resolve: (AppRef) -> AppInfo?,
): GestureAction {
    val own = iconSwipes.firstOrNull { it.app == app.ref } ?: iconSwipes.firstOrNull { resolve(it.app)?.key == app.key }
    return own?.action ?: GestureAction.None
}

fun SmartControlSettings.withIconSwipe(
    app: AppInfo,
    action: GestureAction,
    resolve: (AppRef) -> AppInfo?,
): SmartControlSettings {
    val others = iconSwipes.filterNot { it.app == app.ref || resolve(it.app)?.key == app.key }
    return copy(iconSwipes = if (action == GestureAction.None) others else others + IconSwipe(app.ref, action))
}

/** What [gesture] does now. */
fun SmartControlSettings.actionFor(gesture: HomeGesture): GestureAction =
    gestureTable[gesture]?.takeIf { gesturesEnabled } ?: GestureAction.None

/** The same with the finger on the icon of [icon], whose own swipe up comes first. */
fun SmartControlSettings.actionFor(
    gesture: HomeGesture,
    icon: AppInfo?,
    resolve: (AppRef) -> AppInfo?,
): GestureAction {
    val own = if (gesturesEnabled && gesture == HomeGesture.SWIPE_UP && icon != null) iconSwipe(icon, resolve) else GestureAction.None
    return if (own != GestureAction.None) own else actionFor(gesture)
}

fun SmartControlSettings.gestureShortcuts(): List<HomeContent.Shortcut> =
    (gestureTable.values + iconSwipes.map { it.action }).mapNotNull { (it as? GestureAction.OpenShortcut)?.shortcut }

/**
 * Every shortcut of [packageName] the launcher still uses, in one of [layouts] or in a gesture.
 * [layouts] are all there are: the open one, the saved ones and those that undo can bring back.
 * The system replaces an app's whole pinned list at once, so leaving one out would unpin it.
 */
fun shortcutIdsInUse(
    layouts: List<HomeLayout>,
    settings: SmartControlSettings,
    packageName: String,
    userSerial: Long,
): List<String> =
    (
        layouts.flatMap { it.shortcutIds(packageName, userSerial) } +
            settings.gestureShortcuts().filter { it.packageName == packageName && it.userSerial == userSerial }.map { it.shortcutId }
    ).distinct()

/**
 * What gestures can open on this phone now. [apps] holds only apps that may be shown: a hidden
 * app looks the same as an uninstalled one.
 */
data class GestureTargets(
    val apps: List<AppInfo>,
    val profileSerials: Set<Long>,
    val pages: List<LauncherPage>,
) {
    fun app(ref: AppRef): AppInfo? = ref.resolve(apps, profileSerials)

    /** The app a shortcut belongs to. */
    fun appOf(shortcut: HomeContent.Shortcut): AppInfo? =
        apps.firstOrNull { it.packageName == shortcut.packageName && it.userSerial == shortcut.userSerial }

    fun page(id: String): LauncherPage? = pages.firstOrNull { it.id == id }

    fun isMissing(action: GestureAction): Boolean =
        when (action) {
            is GestureAction.OpenApp -> app(action.app) == null
            is GestureAction.OpenShortcut -> appOf(action.shortcut) == null
            is GestureAction.OpenPage -> page(action.pageId) == null
            GestureAction.AppDrawer -> page(LauncherPage.APPS.id) == null
            else -> false
        }
}
