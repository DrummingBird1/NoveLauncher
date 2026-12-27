package com.ailauncher.app.domain.models

import androidx.compose.runtime.Immutable
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.resolve
import kotlinx.serialization.Serializable

/**
 * v20: the name and icon the user gave one app. An empty field means the app's own. The icon is
 * either [iconName] from the icon pack [iconPack], or [picture], a file name in IconPictures.
 */
@Immutable
@Serializable
data class AppLook(
    val app: AppRef,
    val name: String = "",
    val iconPack: String = "",
    val iconName: String = "",
    val picture: String = "",
) {
    val hasIcon: Boolean get() = picture.isNotEmpty() || iconName.isNotEmpty()

    fun withPackIcon(
        pack: String,
        icon: String,
    ) = copy(iconPack = pack, iconName = icon, picture = "")

    fun withPicture(picture: String) = copy(iconPack = "", iconName = "", picture = picture)

    fun withOriginalIcon() = copy(iconPack = "", iconName = "", picture = "")

    /** [typed] as the app's name, or no name of its own when that is empty or what the app is called anyway. */
    fun named(
        typed: String,
        original: String,
    ): AppLook {
        val clean = tidy(typed)
        // The app's own label may hold a line break or be longer than a name can be: tidied, both are the same.
        return copy(name = if (clean == tidy(original)) "" else clean)
    }

    companion object {
        const val MAX_NAME = 60
        private val WHITESPACE = Regex("\\s+")

        internal fun tidy(name: String): String =
            name
                .replace(WHITESPACE, " ")
                .trim()
                .take(MAX_NAME)
                .trimEnd()
    }
}

/** v20: every app the user renamed or gave another icon. */
@Immutable
@Serializable
data class AppLooks(
    val looks: List<AppLook> = emptyList(),
) {
    val pictures: Set<String> get() = looks.mapNotNullTo(linkedSetOf()) { look -> look.picture.ifEmpty { null } }

    /** [new] in place of [old] and of anything saved for the same entry; nothing is kept for an app that looks as it came. */
    fun replace(
        old: AppLook?,
        new: AppLook,
    ): AppLooks {
        val others = looks.filterNot { it.app == new.app || it.app == old?.app }
        return copy(looks = if (new.name.isEmpty() && !new.hasIcon) others else others + new)
    }

    fun without(
        packageName: String,
        userSerial: Long,
    ) = copy(looks = looks.filterNot { it.app.packageName == packageName && it.app.userSerial == userSerial })

    /** All but those of [packages], in every profile, and without the icons that are from one of them. */
    fun withoutPackages(packages: Set<String>) =
        copy(
            looks =
                looks
                    .filterNot { it.app.packageName in packages }
                    .map { if (it.iconPack in packages) it.withOriginalIcon() else it }
                    .filter { it.name.isNotEmpty() || it.hasIcon },
        )

    /** For looks from a backup, which anyone may have written: names as [AppLook.named] would have saved them. */
    fun sanitized() = copy(looks = looks.map { it.copy(name = AppLook.tidy(it.name)) }.filter { it.name.isNotEmpty() || it.hasIcon })

    /**
     * The look of each of [apps] that has one, by [AppInfo.key]. Finds an app the way the home
     * grid does (see [resolve]); a look saved for exactly this entry wins over one that only fell back to it.
     * Unlike there, one saved for a work app is for that profile only: it is what tells the two copies apart.
     */
    fun byApp(
        apps: List<AppInfo>,
        profileSerials: Set<Long>,
    ): Map<String, AppLook> =
        looks
            .mapNotNull { look ->
                look.app
                    .resolve(apps, profileSerials)
                    // 0 is the phone's main user, whose looks may be restored where the launcher runs as another one.
                    ?.takeIf { it.userSerial == look.app.userSerial || look.app.userSerial == 0L }
                    ?.let { it to look }
            }.sortedBy { (app, look) -> app.activityName == look.app.activityName && app.userSerial == look.app.userSerial }
            .associate { (app, look) -> app.key to look }
}

/** v20: every choice that decides the names and icons in the app list. */
data class AppStyle(
    val iconPack: String = "",
    val calendarDate: Boolean = false,
    val themedIcons: Boolean = false,
    // Only matters for themed icons, so changing the theme without them rebuilds nothing.
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val looks: AppLooks = AppLooks(),
    val iconShape: IconShape = IconShape.ROUNDED_SQUARE,
)

fun AppearanceSettings.appStyle(looks: AppLooks): AppStyle =
    AppStyle(
        iconPack = iconPackPackage,
        iconShape = iconShape,
        calendarDate = calendarDateIcons,
        themedIcons = themedIcons,
        themeMode = if (themedIcons) themeMode else ThemeMode.SYSTEM,
        looks = looks,
    )
