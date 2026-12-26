package com.ailauncher.app.data.icons

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.UserManager
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.graphics.drawable.toDrawable
import com.ailauncher.app.data.iconpack.IconPackManager
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.AppStyle
import com.ailauncher.app.domain.models.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** v20: the two system colours of a themed icon. */
data class ThemedColors(
    @ColorInt val background: Int,
    @ColorInt val shape: Int,
)

/**
 * v20: what the icons of the whole list depend on right now. [day] is null while calendars don't
 * show the date, [colors] while icons aren't themed. A different value means the icons are out of date.
 */
data class IconState(
    val iconPack: String,
    val day: Int?,
    val colors: ThemedColors?,
)

/** v20: an icon, and what sets it apart from the app's other icons (see AppInfo.iconVariant). */
data class AppIcon(
    val drawable: Drawable?,
    val variant: String,
)

/** v20: finds each app's icon: the one the user chose, the icon pack's, today's date, or the app's own, themed or not. */
@Singleton
class AppIcons
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val iconPacks: IconPackManager,
        private val pictures: IconPictures,
    ) {
        private val packageManager = context.packageManager
        private val userManager = context.getSystemService(UserManager::class.java)

        // internal + var so a test can turn the page of the calendar.
        internal var today: () -> LocalDate = LocalDate::now

        fun stateFor(style: AppStyle): IconState =
            IconState(
                iconPack = style.iconPack,
                day = if (style.calendarDate) today().dayOfMonth else null,
                colors = if (style.themedIcons) themedColors(style.themeMode) else null,
            )

        /** The icon [activity] gets without a choice of the user's for this one app. */
        fun iconOf(
            activity: LauncherActivityInfo,
            profile: AppProfile,
            state: IconState,
        ): AppIcon {
            val component = activity.componentName
            // Pack icons carry no profile badge, so work apps keep their own to stay distinguishable.
            val fromPack =
                if (state.iconPack.isNotBlank() && profile == AppProfile.PERSONAL) {
                    iconPacks.iconFor(state.iconPack, component, state.day)?.let { (name, icon) ->
                        AppIcon(icon, packVariant(state.iconPack, name))
                    }
                } else {
                    null
                }
            val found =
                fromPack
                    ?: state.day?.let { day -> dateIcon(component, day)?.let { AppIcon(it, "day:$day") } }
                    ?: AppIcon(runCatching { activity.getIcon(0) }.getOrNull(), "")
            val icon = state.colors?.let { themed(found, it) } ?: found
            return icon.copy(drawable = icon.drawable?.let { packageManager.getUserBadgedIcon(it, activity.user) })
        }

        /** The icon the user chose in [look]; null if there is none, or if its pack or picture is gone. */
        fun chosenIcon(
            look: AppLook,
            userSerial: Long,
        ): AppIcon? {
            val icon =
                when {
                    look.picture.isNotEmpty() -> pictures.load(look.picture)?.toDrawable(context.resources)
                    look.iconName.isNotEmpty() -> iconPacks.drawable(look.iconPack, look.iconName)
                    else -> null
                } ?: return null
            val user = userManager.getUserForSerialNumber(userSerial)
            return AppIcon(
                drawable = if (user != null) packageManager.getUserBadgedIcon(icon, user) else icon,
                variant = look.picture.ifEmpty { packVariant(look.iconPack, look.iconName) },
            )
        }

        /** See [IconPackManager.forget]. */
        fun forgetPack(packageName: String): Boolean = iconPacks.forget(packageName)

        private fun packVariant(
            pack: String,
            name: String,
        ) = "pack:$pack/$name"

        /** The icon a calendar app itself draws for [day]: 31 drawables, named in its activity's meta-data. */
        private fun dateIcon(
            component: ComponentName,
            day: Int,
        ): Drawable? =
            try {
                val metaData = packageManager.getActivityInfo(component, PackageManager.GET_META_DATA).metaData
                val array =
                    listOf("${component.packageName}.dynamic_icons", "com.teslacoilsw.launcher.calendarIconArray")
                        .firstNotNullOfOrNull { key -> metaData?.getInt(key)?.takeIf { it != 0 } }
                array?.let {
                    val resources = packageManager.getResourcesForApplication(component.packageName)
                    val days = resources.obtainTypedArray(it)
                    val id = days.getResourceId(day - 1, 0)
                    days.recycle()
                    if (id != 0) resources.getDrawable(id, null) else null
                }
            } catch (_: Exception) {
                null
            }

        private fun themed(
            icon: AppIcon,
            colors: ThemedColors,
        ): AppIcon? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
            val shape = (icon.drawable as? AdaptiveIconDrawable)?.monochrome?.mutate() ?: return null
            shape.setTint(colors.shape)
            val variant = "themed:%08x%08x".format(colors.background, colors.shape)
            return AppIcon(
                drawable = AdaptiveIconDrawable(ColorDrawable(colors.background), shape),
                variant = if (icon.variant.isEmpty()) variant else "${icon.variant}+$variant",
            )
        }

        /** The pair Android's own launcher uses. Null before Android 13, where apps have no monochrome icon. */
        private fun themedColors(mode: ThemeMode): ThemedColors? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
            return if (isDark(mode)) darkColors() else lightColors()
        }

        private fun isDark(mode: ThemeMode): Boolean =
            when (mode) {
                ThemeMode.DARK -> {
                    true
                }

                ThemeMode.LIGHT -> {
                    false
                }

                ThemeMode.SYSTEM -> {
                    val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    night == Configuration.UI_MODE_NIGHT_YES
                }
            }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun darkColors() =
            ThemedColors(context.getColor(android.R.color.system_neutral1_800), context.getColor(android.R.color.system_accent1_100))

        @RequiresApi(Build.VERSION_CODES.S)
        private fun lightColors() =
            ThemedColors(context.getColor(android.R.color.system_accent1_100), context.getColor(android.R.color.system_neutral2_700))
    }
