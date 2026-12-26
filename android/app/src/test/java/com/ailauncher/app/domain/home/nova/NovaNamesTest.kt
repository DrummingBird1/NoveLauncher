package com.ailauncher.app.domain.home.nova

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppProfile
import org.junit.Assert.assertEquals
import org.junit.Test

class NovaNamesTest {
    private fun app(
        name: String,
        profile: AppProfile = AppProfile.PERSONAL,
        serial: Long = 0,
    ) = AppInfo(name, "Label $name", null, AppCategory.UNCATEGORIZED, false, 0, 0, "$name.Main", profile, serial)

    private val plain = app("plain")
    private val named = app("named")
    private val icon = app("icon")
    private val private = app("private", AppProfile.PRIVATE, 12)
    private val apps = listOf(plain, named, icon, private)
    private val before =
        AppLooks(
            listOf(
                AppLook(named.ref, name = "Mine"),
                // From before the app renamed its activity.
                AppLook(AppRef("icon", "icon.Old"), picture = "p.png"),
            ),
        )
    private val names = apps.associate { it.ref to "Nova ${it.packageName}" }

    @Test fun `a name goes only to an app without one, and its icon stays`() {
        val after = before.withNamesFromNova(names, apps, setOf(0, 12))
        val expected =
            setOf(
                AppLook(named.ref, name = "Mine"),
                AppLook(icon.ref, name = "Nova icon", picture = "p.png"),
                AppLook(plain.ref, name = "Nova plain"),
            )
        assertEquals(expected, after.looks.toSet())
    }

    @Test fun `taking the names back leaves what the user chose`() {
        val added = mapOf(plain.ref to "Nova plain", icon.ref to "Nova icon", named.ref to "Nova named")
        val now =
            AppLooks(
                listOf(
                    AppLook(plain.ref, name = "Nova plain"),
                    AppLook(icon.ref, name = "Nova icon", picture = "p.png"),
                    AppLook(named.ref, name = "Changed since"),
                ),
            )
        val left = listOf(AppLook(icon.ref, picture = "p.png"), AppLook(named.ref, name = "Changed since"))
        assertEquals(left, now.withoutNames(added).looks)
    }
}
