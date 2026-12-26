package com.ailauncher.app.domain.models

import com.ailauncher.app.domain.home.AppRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppLooksTest {
    private fun app(
        pkg: String,
        activity: String = "Main",
        serial: Long = 0,
        profile: AppProfile = AppProfile.PERSONAL,
    ) = AppInfo(pkg, pkg, null, AppCategory.UTILITIES, false, 0, 0, activity, profile, serial)

    private val mail = AppLook(AppRef("mail", "Main"), name = "Post")

    @Test fun `a typed name is tidied, and the app's own name is no name`() {
        val look = AppLook(AppRef("mail"))
        assertEquals("My post", look.named("  My \n post ", "Mail").name)
        assertEquals("", look.named("Mail", "Mail").name)
        assertEquals("", look.named("   ", "Mail").name)
        assertEquals(AppLook.MAX_NAME, look.named("x".repeat(500), "Mail").name.length)
    }

    @Test fun `an app's own name is no name even when it would be tidied`() {
        val look = AppLook(AppRef("mail"))
        listOf("My  mail", "My\nmail", "A very long name ".repeat(8)).forEach { label ->
            assertEquals("", look.named(label, label).name)
        }
        assertEquals("a name cut after a space", 59, look.named("x".repeat(59) + " yz", "Mail").name.length)
    }

    @Test fun `looks from a backup are brought into the shape the app saves`() {
        val huge = mail.copy(name = "x".repeat(5_000_000))
        val blank = AppLook(AppRef("maps"), name = " \n ")
        val blankWithIcon = blank.withPackIcon("pack", "ic")
        assertEquals(
            listOf(mail.copy(name = "x".repeat(AppLook.MAX_NAME)), blankWithIcon.copy(name = "")),
            AppLooks(listOf(huge, blank, blankWithIcon)).sanitized().looks,
        )
        assertEquals(AppLooks(listOf(mail)), AppLooks(listOf(mail)).sanitized())
    }

    @Test fun `looks can be left out by package, in every profile`() {
        val work = mail.copy(app = AppRef("mail", "Main", 10))
        val maps = AppLook(AppRef("maps"), name = "Map")
        assertEquals(listOf(maps), AppLooks(listOf(mail, maps, work)).withoutPackages(setOf("mail")).looks)
    }

    @Test fun `a picture and a pack icon replace each other`() {
        val pack = mail.withPackIcon("pack", "ic")
        assertEquals(mail.copy(picture = "p.webp"), pack.withPicture("p.webp"))
        assertEquals(pack, mail.withPicture("p.webp").withPackIcon("pack", "ic"))
        assertEquals(mail, pack.withOriginalIcon())
    }

    @Test fun `saving replaces what was there, and an app back to its own looks leaves nothing behind`() {
        val renamed = AppLooks().replace(null, mail)
        assertEquals(listOf(mail), renamed.looks)
        val again = mail.copy(name = "Letters")
        assertEquals(listOf(again), renamed.replace(mail, again).looks)
        assertEquals(AppLooks(), renamed.replace(mail, mail.copy(name = "")))
    }

    @Test fun `editing a look saved for an activity that is gone does not keep both`() {
        val now = mail.copy(app = AppRef("mail", "NewMain"), name = "Letters")
        assertEquals(listOf(now), AppLooks(listOf(mail)).replace(mail, now).looks)
    }

    @Test fun `an uninstalled app loses its look in that profile only`() {
        val work = mail.copy(app = AppRef("mail", "Main", 10))
        assertEquals(listOf(work), AppLooks(listOf(mail, work)).without("mail", 0).looks)
    }

    @Test fun `looks find their entry, and an exact one wins over a fallback`() {
        val old = AppLook(AppRef("mail", "Gone"), name = "Old")
        val apps = listOf(app("mail"), app("mail", serial = 10, profile = AppProfile.WORK), app("maps"))

        assertEquals(mapOf(apps[0].key to old), AppLooks(listOf(old)).byApp(apps, setOf(0, 10)))
        assertEquals(mapOf(apps[0].key to mail), AppLooks(listOf(mail, old)).byApp(apps, setOf(0, 10)))
        assertEquals(mapOf(apps[0].key to mail), AppLooks(listOf(old, mail)).byApp(apps, setOf(0, 10)))
    }

    @Test fun `the look of a paused work app never moves to the personal one`() {
        val work = AppLook(AppRef("mail", "Main", 10), name = "Work mail")
        assertEquals(emptyMap<String, AppLook>(), AppLooks(listOf(work)).byApp(listOf(app("mail")), setOf(0, 10)))
    }

    @Test fun `nor does it when the work profile is gone, or has another number after a restore`() {
        val looks = AppLooks(listOf(AppLook(AppRef("mail", "Main", 10), name = "Work mail")))
        assertEquals(emptyMap<String, AppLook>(), looks.byApp(listOf(app("mail")), setOf(0)))
        val apps = listOf(app("mail"), app("mail", serial = 11, profile = AppProfile.WORK))
        assertEquals(emptyMap<String, AppLook>(), looks.byApp(apps, setOf(0, 11)))
    }

    @Test fun `looks of the phone's main user are found when the launcher runs as another user`() {
        val here = app("mail", serial = 12)
        assertEquals(mapOf(here.key to mail), AppLooks(listOf(mail)).byApp(listOf(here), setOf(12)))
    }

    @Test fun `the theme only matters to themed icons`() {
        val dark = AppearanceSettings(themeMode = ThemeMode.DARK)
        val light = AppearanceSettings(themeMode = ThemeMode.LIGHT)
        assertEquals(dark.appStyle(AppLooks()), light.appStyle(AppLooks()))
        assertNotEquals(dark.copy(themedIcons = true).appStyle(AppLooks()), light.copy(themedIcons = true).appStyle(AppLooks()))
    }

    @Test fun `the date and themed colours are off until switched on`() {
        assertEquals(AppStyle(), AppearanceSettings().appStyle(AppLooks()))
    }

    @Test fun `an icon's key tells variants apart, and the entry's key does not change`() {
        val plain = app("mail")
        val dated = plain.copy(label = "Post", iconVariant = "day:5")
        assertEquals(plain.key, dated.key)
        assertEquals(plain.key, plain.iconKey)
        assertNotEquals(plain.iconKey, dated.iconKey)
        assertEquals("mail", dated.originalLabel)
    }
}
