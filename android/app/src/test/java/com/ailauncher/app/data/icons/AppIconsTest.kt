package com.ailauncher.app.data.icons

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.TypedArray
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.iconpack.IconPackManager
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.AppStyle
import com.ailauncher.app.domain.models.ThemeMode
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class AppIconsTest {
    private val real = ApplicationProvider.getApplicationContext<Application>()
    private val packageManager = mockk<PackageManager>()
    private val workUser = UserHandle.getUserHandleForUid(1_010_000)
    private val userManager =
        mockk<UserManager> {
            every { getUserForSerialNumber(0) } returns Process.myUserHandle()
            every { getUserForSerialNumber(10) } returns workUser
        }
    private val context: Context =
        object : ContextWrapper(real) {
            override fun getPackageManager() = this@AppIconsTest.packageManager

            override fun getSystemService(name: String): Any? =
                if (name == Context.USER_SERVICE) userManager else super.getSystemService(name)
        }
    private val packs = mockk<IconPackManager>()
    private val pictures = mockk<IconPictures>()
    private val icons =
        AppIcons(context, packs, pictures).apply {
            today = { LocalDate.of(2026, 12, 26) }
            cutter = { icon, _ -> icon }
        }

    private val component = ComponentName("cal", "cal.Main")
    private val calendar = ApplicationInfo().apply { packageName = "cal" }
    private val plain = ColorDrawable(Color.GREEN)
    private val withShape by lazy { AdaptiveIconDrawable(ColorDrawable(Color.GREEN), null, ColorDrawable(Color.BLACK)) }

    @Before fun setUp() {
        every { packageManager.getUserBadgedIcon(any(), any()) } answers { firstArg() }
        every { packageManager.getActivityInfo(any<ComponentName>(), any<Int>()) } throws PackageManager.NameNotFoundException()
        every { packs.iconFor(any(), any(), any()) } returns null
    }

    private fun activity(
        icon: Drawable,
        user: UserHandle = Process.myUserHandle(),
    ): LauncherActivityInfo =
        mockk {
            every { componentName } returns component
            every { applicationInfo } returns calendar
            every { this@mockk.user } returns user
            every { getIcon(any()) } returns icon
        }

    private fun iconOf(
        icon: Drawable,
        style: AppStyle,
        profile: AppProfile = AppProfile.PERSONAL,
    ) = icons.iconOf(activity(icon), profile, icons.stateFor(style))

    private fun workIconOf(
        icon: Drawable,
        style: AppStyle,
    ) = icons.iconOf(activity(icon, workUser), AppProfile.WORK, icons.stateFor(style))

    /** A calendar that ships an icon for each day, the way Google Calendar does; the one for [day] is returned. */
    private fun calendarWithDays(
        key: String,
        day: Int,
    ): Drawable {
        val icon = ColorDrawable(Color.YELLOW)
        val days = mockk<TypedArray>(relaxed = true) { every { getResourceId(day - 1, 0) } returns 700 + day }
        val resources =
            mockk<Resources> {
                every { obtainTypedArray(55) } returns days
                every { getDrawable(700 + day, null) } returns icon
            }
        val main =
            ActivityInfo().apply {
                name = "cal.Main"
                metaData = Bundle().apply { putInt(key, 55) }
            }
        every { packageManager.getActivityInfo(component, PackageManager.GET_META_DATA) } returns main
        val whole = PackageManager.GET_ACTIVITIES or PackageManager.GET_META_DATA or PackageManager.MATCH_UNINSTALLED_PACKAGES
        every { packageManager.getPackageInfo("cal", whole) } returns
            PackageInfo().apply { activities = arrayOf(ActivityInfo().apply { name = "cal.Other" }, main) }
        every { packageManager.getResourcesForApplication(calendar) } returns resources
        return icon
    }

    @Test fun `with nothing chosen an app has its own icon`() {
        calendarWithDays("cal.dynamic_icons", 26)
        assertEquals(AppIcon(withShape, ""), iconOf(withShape, AppStyle()))
    }

    @Test fun `a calendar shows the icon of today, and tomorrow is another icon`() {
        val today = calendarWithDays("cal.dynamic_icons", 26)
        val style = AppStyle(calendarDate = true)
        val state = icons.stateFor(style)
        assertEquals(AppIcon(today, "day:26"), iconOf(plain, style))

        icons.today = { LocalDate.of(2026, 12, 27) }
        assertNotEquals(state, icons.stateFor(style))
        val tomorrow = calendarWithDays("com.teslacoilsw.launcher.calendarIconArray", 27)
        assertEquals(AppIcon(tomorrow, "day:27"), iconOf(plain, style))
    }

    @Test fun `a calendar that is only in the work profile shows the date too`() {
        val today = calendarWithDays("cal.dynamic_icons", 26)
        every { packageManager.getActivityInfo(component, any<Int>()) } throws PackageManager.NameNotFoundException()
        assertEquals(AppIcon(today, "day:26"), workIconOf(plain, AppStyle(calendarDate = true)))
    }

    @Test fun `every kind of icon keeps the badge of a work app`() {
        val badged = ColorDrawable(Color.MAGENTA)
        every { packageManager.getUserBadgedIcon(any(), workUser) } returns badged
        calendarWithDays("cal.dynamic_icons", 26)
        assertEquals(AppIcon(badged, ""), workIconOf(plain, AppStyle()))
        assertEquals(AppIcon(badged, "day:26"), workIconOf(plain, AppStyle(calendarDate = true)))
        assertSame(badged, workIconOf(withShape, AppStyle(themedIcons = true)).drawable)

        val look = AppLook(AppRef("cal", "cal.Main", 10))
        every { packs.drawable("pack", "ic") } returns plain
        every { pictures.load("p.webp") } returns Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertSame(badged, icons.chosenIcon(look.withPackIcon("pack", "ic"), 10)!!.drawable)
        assertSame(badged, icons.chosenIcon(look.withPicture("p.webp"), 10)!!.drawable)
        assertSame("the personal one has none", plain, icons.chosenIcon(look.withPackIcon("pack", "ic"), 0)!!.drawable)
    }

    @Test fun `an icon without a size of its own gets its badge on one that has`() {
        val badged = ColorDrawable(Color.MAGENTA)
        every { packageManager.getUserBadgedIcon(any(), workUser) } answers {
            // What Android does: Bitmap.createBitmap(-1, -1).
            require(firstArg<Drawable>().intrinsicWidth > 0)
            badged
        }
        assertSame(badged, workIconOf(plain, AppStyle()).drawable)
    }

    @Test fun `an icon that can't be badged costs one badge, not the list of apps`() {
        every { packageManager.getUserBadgedIcon(any(), workUser) } throws IllegalArgumentException()
        every { packs.drawable("pack", "ic") } returns plain
        assertEquals(AppIcon(plain, ""), workIconOf(plain, AppStyle()))
        assertSame(plain, icons.chosenIcon(AppLook(AppRef("cal")).withPackIcon("pack", "ic"), 10)!!.drawable)
    }

    @Test fun `apps without icons for the days are left alone`() {
        assertEquals(AppIcon(plain, ""), iconOf(plain, AppStyle(calendarDate = true)))
    }

    @Test fun `the icon pack comes first, but a work app keeps its own icon`() {
        calendarWithDays("cal.dynamic_icons", 26)
        val fromPack = ColorDrawable(Color.CYAN)
        every { packs.iconFor("pack", component, 26) } returns ("calendar_26" to fromPack)
        val style = AppStyle(iconPack = "pack", calendarDate = true)

        assertEquals(AppIcon(fromPack, "pack:pack/calendar_26"), iconOf(plain, style))
        assertEquals("day:26", iconOf(plain, style, AppProfile.WORK).variant)
    }

    @Test fun `a themed icon is its shape in the system's colours`() {
        val style = AppStyle(themedIcons = true, themeMode = ThemeMode.LIGHT)
        val colors = icons.stateFor(style).colors!!
        val icon = iconOf(withShape, style)

        assertEquals(real.getColor(android.R.color.system_accent1_100), colors.background)
        val shown = icon.drawable!!.toBitmap(64, 64, Bitmap.Config.ARGB_8888).getPixel(32, 32)
        assertEquals("the shape covers the middle", colors.shape, shown)
    }

    @Test fun `an app without a shape for theming keeps its normal icon`() {
        val style = AppStyle(themedIcons = true)
        val coloured = AdaptiveIconDrawable(ColorDrawable(Color.GREEN), null)
        assertEquals(AppIcon(plain, ""), iconOf(plain, style))
        assertEquals(AppIcon(coloured, ""), iconOf(coloured, style))
    }

    @Test fun `dark and light themed icons are told apart, and so are the system's own two modes`() {
        val dark = AppStyle(themedIcons = true, themeMode = ThemeMode.DARK)
        val light = dark.copy(themeMode = ThemeMode.LIGHT)
        assertNotEquals(iconOf(withShape, dark).variant, iconOf(withShape, light).variant)

        val system = dark.copy(themeMode = ThemeMode.SYSTEM)
        RuntimeEnvironment.setQualifiers("+night")
        assertEquals(icons.stateFor(dark), icons.stateFor(system))
        RuntimeEnvironment.setQualifiers("+notnight")
        assertEquals(icons.stateFor(light), icons.stateFor(system))
    }

    @Test
    @Config(sdk = [32])
    fun `before Android 13 nothing is themed`() {
        assertNull(icons.stateFor(AppStyle(themedIcons = true)).colors)
    }

    @Test fun `a chosen icon falls back when its pack or picture is gone`() {
        val look = AppLook(AppRef("cal", "cal.Main"))
        every { packs.drawable("pack", "ic") } returns plain
        assertSame(plain, icons.chosenIcon(look.withPackIcon("pack", "ic"), 0)!!.drawable)
        every { packs.drawable("pack", "ic") } returns null
        assertNull(icons.chosenIcon(look.withPackIcon("pack", "ic"), 0))

        every { pictures.load("p.webp") } returns Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertEquals("p.webp", icons.chosenIcon(look.withPicture("p.webp"), 0)!!.variant)
        every { pictures.load("p.webp") } returns null
        assertNull(icons.chosenIcon(look.withPicture("p.webp"), 0))
        assertNull(icons.chosenIcon(look, 0))
    }
}
