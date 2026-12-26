package com.ailauncher.app.data.launcher

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An app in the work profile or the Private Space must never open as its personal copy. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppLauncherTest {
    private val launcherApps = mockk<LauncherApps>(relaxed = true)
    private val userManager = mockk<UserManager>(relaxed = true)
    private val workUser = UserHandle.getUserHandleForUid(1_000_000)

    /** The intents that start a personal copy, by package name. */
    private val started = mutableListOf<Intent>()

    private val context =
        object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            override fun getSystemService(name: String): Any? =
                when (name) {
                    Context.LAUNCHER_APPS_SERVICE -> launcherApps
                    Context.USER_SERVICE -> userManager
                    else -> super.getSystemService(name)
                }

            override fun startActivity(intent: Intent) {
                started += intent
            }
        }

    private val launcher = AppLauncher(context)

    private fun app(profile: AppProfile) =
        AppInfo(
            packageName = "com.example.mail",
            label = "Mail",
            icon = null,
            category = AppCategory.WORK,
            isSystemApp = false,
            installTime = 0L,
            lastUpdateTime = 0L,
            activityName = "com.example.mail.Main",
            profile = profile,
            userSerial = if (profile == AppProfile.PERSONAL) 0L else 10L,
        )

    private fun installPersonalCopy() {
        val main = android.content.ComponentName("com.example.mail", "com.example.mail.Main")
        shadowOf(context.packageManager).addActivityIfNotPresent(main)
        shadowOf(context.packageManager).addIntentFilterForActivity(
            main,
            android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    private fun launcherAppsRefuses() {
        every { launcherApps.startMainActivity(any(), any(), any(), any()) } throws SecurityException("profile locked")
        every { launcherApps.startAppDetailsActivity(any(), any(), any(), any()) } throws SecurityException("profile locked")
    }

    @Test fun `a work app that can't open doesn't open the personal copy`() {
        installPersonalCopy()
        launcherAppsRefuses()
        every { userManager.getUserForSerialNumber(10L) } returns workUser

        assertFalse(launcher.launch(app(AppProfile.WORK)))
        assertFalse(launcher.launch(app(AppProfile.PRIVATE)))
        assertEquals(emptyList<Intent>(), started)
    }

    @Test fun `an app whose profile is gone doesn't open in the personal one`() {
        installPersonalCopy()
        every { userManager.getUserForSerialNumber(10L) } returns null

        assertFalse(launcher.launch(app(AppProfile.WORK)))
        verify(exactly = 0) { launcherApps.startMainActivity(any(), any(), any(), any()) }
        assertEquals(emptyList<Intent>(), started)
    }

    @Test fun `a work app opens in the work profile`() {
        every { userManager.getUserForSerialNumber(10L) } returns workUser

        assertTrue(launcher.launch(app(AppProfile.WORK)))
        verify { launcherApps.startMainActivity(any(), workUser, any(), any()) }
    }

    @Test fun `a personal app is still tried by its package name`() {
        installPersonalCopy()
        launcherAppsRefuses()

        assertTrue(launcher.launch(app(AppProfile.PERSONAL)))
        verify { launcherApps.startMainActivity(any(), Process.myUserHandle(), any(), any()) }
        assertEquals("com.example.mail", started.single().component?.packageName)
    }

    @Test fun `a shortcut whose profile is gone isn't looked for in the personal one`() {
        every { launcherApps.hasShortcutHostPermission() } returns true
        every { userManager.getUserForSerialNumber(10L) } returns null

        assertNull(launcher.homeShortcut("com.example.mail", "compose", 10L))
        verify(exactly = 0) { launcherApps.getShortcuts(any(), any()) }
    }

    @Test fun `removing a shortcut of a profile that is gone keeps those of the personal app`() {
        every { userManager.getUserForSerialNumber(10L) } returns null
        launcher.keepPinned("com.example.mail", 10L, emptyList())
        verify(exactly = 0) { launcherApps.pinShortcuts(any(), any(), any()) }

        every { userManager.getUserForSerialNumber(10L) } returns workUser
        launcher.keepPinned("com.example.mail", 10L, listOf("compose"))
        verify(exactly = 1) { launcherApps.pinShortcuts("com.example.mail", listOf("compose"), workUser) }
    }

    private fun shortcut(
        packageName: String,
        id: String,
    ) = mockk<ShortcutInfo> {
        every { `package` } returns packageName
        every { this@mockk.id } returns id
        every { activity } returns null
        every { isEnabled } returns true
    }

    private fun shortcutsOf(vararg apps: AppInfo) = launcher.shortcutsOf(apps.toList()).map { (app, shortcut) -> app.key to shortcut.id }

    @Test fun `only the apps asked for give their shortcuts, the most used app first`() {
        val mail = app(AppProfile.PERSONAL)
        val chat = mail.copy(packageName = "com.example.chat")
        every { launcherApps.hasShortcutHostPermission() } returns true
        // The system answers for the whole profile, in an order of its own.
        every { launcherApps.getShortcuts(any(), Process.myUserHandle()) } returns
            listOf(
                shortcut("com.example.bank", "transfer"),
                shortcut("com.example.chat", "new chat"),
                shortcut("com.example.chat", "call"),
                shortcut("com.example.mail", "compose"),
            )

        assertEquals(listOf(mail.key to "compose", chat.key to "new chat", chat.key to "call"), shortcutsOf(mail, chat))
        assertEquals(listOf(chat.key to "new chat", chat.key to "call", mail.key to "compose"), shortcutsOf(chat, mail))
    }

    @Test fun `apps of a profile that is gone give no shortcuts, and the others still do`() {
        every { launcherApps.hasShortcutHostPermission() } returns true
        every { userManager.getUserForSerialNumber(10L) } returns null
        every { launcherApps.getShortcuts(any(), Process.myUserHandle()) } returns listOf(shortcut("com.example.mail", "compose"))

        assertEquals(emptyList<Any>(), shortcutsOf(app(AppProfile.WORK)))
        val personal = app(AppProfile.PERSONAL)
        assertEquals(listOf(personal.key to "compose"), shortcutsOf(app(AppProfile.WORK), personal))
    }

    @Test fun `App info of a work app never shows the personal copy's page`() {
        launcherAppsRefuses()
        every { userManager.getUserForSerialNumber(10L) } returns workUser

        assertFalse(launcher.openAppInfo(app(AppProfile.WORK)))
        assertEquals(emptyList<Intent>(), started)

        assertTrue(launcher.openAppInfo(app(AppProfile.PERSONAL)))
        assertEquals("package:com.example.mail", started.single().dataString)
    }
}
