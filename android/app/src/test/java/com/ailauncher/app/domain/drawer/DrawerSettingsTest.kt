package com.ailauncher.app.domain.drawer

import com.ailauncher.app.domain.home.AppRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSettingsTest {
    private val mail = AppRef("mail", "mail.Main")
    private val maps = AppRef("maps", "maps.Main")
    private val chat = AppRef("chat", "chat.Main")

    private val two =
        DrawerSettings()
            .createFolder("Work", listOf(mail, maps))
            .createFolder("Fun", listOf(chat))

    private fun DrawerSettings.names() = folders.map { it.name }

    private fun DrawerSettings.apps(id: Long) = folders.first { it.id == id }.apps

    @Test fun `without a choice of the user nothing differs from 11`() {
        assertEquals(DrawerSettings(sort = DrawerSort.USE, folders = emptyList(), automaticFolders = true), DrawerSettings())
    }

    @Test fun `new folders come last, each with its own id, and list an app once`() {
        val drawer = two.createFolder("Twice", listOf(mail, mail, AppRef("mail")))

        assertEquals(listOf("Work", "Fun", "Twice"), drawer.names())
        assertEquals(
            3,
            drawer.folders
                .map { it.id }
                .distinct()
                .size,
        )
        assertEquals(listOf(mail), drawer.folders.last().apps)
    }

    @Test fun `an id is never shared after a folder in the middle is deleted`() {
        val drawer = two.deleteFolder(1).createFolder("New", emptyList())

        assertEquals(listOf(2L, 3L), drawer.folders.map { it.id })
    }

    @Test fun `editing touches that folder alone`() {
        val drawer = two.editFolder(1) { it.copy(name = "Office").add(listOf(chat, mail)) }

        assertEquals(listOf("Office", "Fun"), drawer.names())
        assertEquals(listOf(mail, maps, chat), drawer.apps(1))
        assertEquals(two.folders[1], drawer.folders[1])
        assertEquals(two, two.editFolder(9) { it.copy(name = "?") })
    }

    @Test fun `a folder keeps existing when its last app is taken out`() {
        val drawer = two.editFolder(2) { it.takeOut(chat) }

        assertEquals(listOf("Work", "Fun"), drawer.names())
        assertTrue(drawer.apps(2).isEmpty())
    }

    @Test fun `folders and the apps in them can be reordered, but not past the ends`() {
        assertEquals(listOf("Fun", "Work"), two.moveFolder(1, 1).names())
        assertEquals(listOf("Fun", "Work"), two.moveFolder(2, -1).names())
        assertEquals(two, two.moveFolder(1, -1))
        assertEquals(two, two.moveFolder(2, 1))
        assertEquals(two, two.moveFolder(9, 0))

        val three = DrawerFolder(1, "All", listOf(mail, maps, chat))
        assertEquals(listOf(maps, chat, mail), three.move(mail, chat).apps)
        assertEquals(listOf(chat, mail, maps), three.move(chat, mail).apps)
        assertEquals(three, three.move(AppRef("gone"), mail))
    }

    @Test fun `an uninstalled app leaves every folder, its work copy stays`() {
        val workMail = mail.copy(userSerial = 10)
        val drawer = two.editFolder(2) { it.add(listOf(mail, workMail)) }.withoutApp("mail", 0)

        assertEquals(listOf(maps), drawer.apps(1))
        assertEquals(listOf(chat, workMail), drawer.apps(2))
    }
}
