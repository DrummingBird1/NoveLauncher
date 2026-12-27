package com.ailauncher.app.data

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.iconpack.IconPackManager
import com.ailauncher.app.data.icons.AppIcons
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppStyle
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** v20: names and icons are applied here and nowhere else, so this is what every screen gets. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class InstalledAppsRepositoryTest {
    private val real = ApplicationProvider.getApplicationContext<Application>()
    private val callback = slot<LauncherApps.Callback>()
    private val ownIcon = ColorDrawable(Color.GREEN)
    private val packIcon = ColorDrawable(Color.CYAN)
    private val launcherApps =
        mockk<LauncherApps>(relaxed = true) {
            every { registerCallback(capture(callback)) } returns Unit
            every { profiles } returns listOf(Process.myUserHandle())
            every { getActivityList(null, any()) } answers { listOf(entry("mail", "Mail"), entry("cal", "Calendar")) }
        }
    private val context: Context =
        object : ContextWrapper(real) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.LAUNCHER_APPS_SERVICE) launcherApps else super.getSystemService(name)
        }
    private val packs =
        mockk<IconPackManager> {
            every { iconFor(any(), any(), any()) } returns null
            every { forget(any()) } returns false
        }
    private var today = LocalDate.of(2026, 12, 26)
    private val iconCache = IconCache(real).apply { ioScope = CoroutineScope(UnconfinedTestDispatcher()) }
    private val categories = mockk<AppCategoryProvider>(relaxed = true)
    private val repo =
        InstalledAppsRepository(
            context,
            categories,
            iconCache,
            AppIcons(context, packs, IconPictures(real)).also {
                it.today = { today }
                it.cutter = { icon, _ -> icon }
            },
        )

    private val mail = AppLook(AppRef("mail", "mail.Main"))

    private fun entry(
        pkg: String,
        name: String,
        user: UserHandle = Process.myUserHandle(),
    ): LauncherActivityInfo =
        mockk(relaxed = true) {
            every { componentName } returns ComponentName(pkg, "$pkg.Main")
            every { label } returns name
            every { this@mockk.user } returns user
            every { getIcon(any()) } returns ownIcon
        }

    private suspend fun app(
        pkg: String,
        style: AppStyle,
    ): AppInfo = repo.getInstalledApps(style).single { it.packageName == pkg }

    private fun styleWith(look: AppLook) = AppStyle(looks = AppLooks(listOf(look)))

    @Test fun `many apps are read a few at a time and keep their order`() =
        runTest {
            val names = List(23) { "app$it" }
            every { launcherApps.getActivityList(null, any()) } returns names.map { entry(it, it) }
            assertEquals(names, repo.getInstalledApps(AppStyle()).map { it.label })
        }

    @Test fun `a renamed app has the new name, and still knows its own`() =
        runTest {
            val app = app("mail", styleWith(mail.copy(name = "Post")))
            assertEquals("Post", app.label)
            assertEquals("Mail", app.originalLabel)
            assertEquals("mail.Main", app.activityName)
            assertEquals("Calendar", app("cal", styleWith(mail.copy(name = "Post"))).label)
        }

    /** The mail app is also in a second profile of this [type], and a look is saved for that copy. */
    private suspend fun namesWithSecondProfile(type: String): List<String> {
        val other = UserHandle.getUserHandleForUid(1_010_000)
        val users = shadowOf(real.getSystemService(UserManager::class.java))
        users.addUser(10, "other", 0)
        every { launcherApps.profiles } returns listOf(Process.myUserHandle(), other)
        every { launcherApps.getLauncherUserInfo(other) } returns mockk { every { userType } returns type }
        every { launcherApps.getActivityList(null, other) } returns listOf(entry("mail", "Mail", other))
        val serial = real.getSystemService(UserManager::class.java).getSerialNumberForUser(other)
        val style = styleWith(mail.copy(app = mail.app.copy(userSerial = serial), name = "Office mail"))
        return repo.getInstalledApps(style).filter { it.packageName == "mail" }.map { it.label }
    }

    @Test
    @Config(sdk = [35])
    fun `a work app's look stays off a Private Space app with the same number`() =
        runTest {
            assertEquals(listOf("Mail", "Office mail"), namesWithSecondProfile(UserManager.USER_TYPE_PROFILE_MANAGED))
            repo.invalidate()
            assertEquals(listOf("Mail", "Mail"), namesWithSecondProfile(UserManager.USER_TYPE_PROFILE_PRIVATE))
        }

    @Test fun `changing a name or icon does not scan the apps again, and undoing it brings the original back`() =
        runTest {
            every { packs.drawable("pack", "ic") } returns packIcon
            val before = app("mail", AppStyle())
            val changed = app("mail", styleWith(mail.withPackIcon("pack", "ic")))
            assertSame(packIcon, changed.icon)
            assertNotEquals("another icon needs another place in the cache", before.iconKey, changed.iconKey)

            assertEquals(before, app("mail", AppStyle()))
            verify(exactly = 1) { launcherApps.getActivityList(null, any()) }
        }

    @Test fun `an icon whose pack was uninstalled gives way to the app's own`() =
        runTest {
            val style = styleWith(mail.withPackIcon("pack", "ic").copy(name = "Post"))
            every { packs.drawable("pack", "ic") } returns packIcon
            assertSame(packIcon, app("mail", style).icon)

            every { packs.drawable("pack", "ic") } returns null
            every { packs.forget("pack") } returns true
            callback.captured.onPackageRemoved("pack", Process.myUserHandle())
            val app = app("mail", style)
            assertSame(ownIcon, app.icon)
            assertEquals("Post", app.label)
            assertEquals(app.key, app.iconKey)
        }

    @Test fun `an updated icon pack replaces its icons on every app`() =
        runTest {
            iconCache.getOrLoad("mail/mail.Main#0|pack:pack/ic") { packIcon }
            every { packs.forget("pack") } returns true
            callback.captured.onPackageChanged("pack", Process.myUserHandle())

            var drawnAgain = false
            iconCache.getOrLoad("mail/mail.Main#0|pack:pack/ic") { packIcon.also { drawnAgain = true } }
            assertEquals(true, drawnAgain)
        }

    @Test fun `a preview shows a look without saving it`() =
        runTest {
            every { packs.drawable("pack", "ic") } returns packIcon
            val worn = app("mail", styleWith(mail.withPackIcon("pack", "ic")))
            assertSame(ownIcon, repo.preview(worn, mail).icon)
            assertSame(packIcon, app("mail", styleWith(mail.withPackIcon("pack", "ic"))).icon)
        }

    @Test fun `a new day asks for a refresh, which brings the new icon`() =
        runTest {
            every { packs.iconFor("pack", ComponentName("cal", "cal.Main"), any()) } answers { "day_${thirdArg<Int>()}" to packIcon }
            val style = AppStyle(iconPack = "pack", calendarDate = true)
            var refreshes = 0
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repo.changes.collect { refreshes++ } }
            val yesterday = app("cal", style).iconKey

            sendDateBroadcast(Intent.ACTION_TIME_CHANGED)
            assertEquals("the same day", 0, refreshes)

            today = today.plusDays(1)
            listOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED).forEach(::sendDateBroadcast)
            assertEquals(3, refreshes)
            assertNotEquals(yesterday, app("cal", style).iconKey)

            sendDateBroadcast(Intent.ACTION_DATE_CHANGED)
            assertEquals("already up to date", 3, refreshes)
        }

    @Test fun `without the date on icons a new day changes nothing`() =
        runTest {
            var refreshes = 0
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repo.changes.collect { refreshes++ } }
            repo.getInstalledApps(AppStyle())
            today = today.plusDays(1)
            sendDateBroadcast(Intent.ACTION_DATE_CHANGED)
            assertEquals(0, refreshes)
        }

    private fun sendDateBroadcast(action: String) {
        real.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `a list whose reading was overtaken by a change isn't kept`() =
        runTest {
            every { launcherApps.getActivityList(null, any()) } answers {
                // Uninstalled while the list is being read.
                every { launcherApps.getActivityList(null, any()) } returns listOf(entry("cal", "Calendar"))
                callback.captured.onPackageRemoved("mail", Process.myUserHandle())
                listOf(entry("mail", "Mail"), entry("cal", "Calendar"))
            }
            repo.getInstalledApps(AppStyle())

            assertEquals(listOf("cal"), repo.getInstalledApps(AppStyle()).map { it.packageName })
        }

    @Test fun `an updated app has another place in the icon cache`() =
        runTest {
            fun installedIn(folder: String) =
                entry("mail", "Mail").also {
                    every { it.applicationInfo } returns
                        ApplicationInfo().apply { sourceDir = "/data/app/$folder/base.apk" }
                }
            every { launcherApps.getActivityList(null, any()) } answers { listOf(installedIn("one")) }
            val before = app("mail", AppStyle()).iconKey

            every { launcherApps.getActivityList(null, any()) } answers { listOf(installedIn("two")) }
            callback.captured.onPackageAdded("mail", Process.myUserHandle())

            assertNotEquals(before, app("mail", AppStyle()).iconKey)
        }
}
