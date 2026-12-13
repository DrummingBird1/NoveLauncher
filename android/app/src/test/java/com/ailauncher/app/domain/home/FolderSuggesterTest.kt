package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.AppCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderSuggesterTest {
    private fun ref(pkg: String) = AppRef(pkg, "$pkg.Main", 0)

    private fun candidate(
        pkg: String,
        category: AppCategory = AppCategory.UNCATEGORIZED,
    ) = SuggestionCandidate(ref(pkg), category)

    @Test
    fun `a known package wins over its category`() {
        assertEquals(FolderGroup.MONEY, folderGroupOf("com.bnhp.payments.paymentsapp", AppCategory.SOCIAL))
        assertEquals(FolderGroup.COMMUNICATION, folderGroupOf("com.whatsapp.w4b", AppCategory.WORK))
        assertEquals(FolderGroup.SECURITY, folderGroupOf("org.example.vpnclient", AppCategory.UTILITIES))
    }

    @Test
    fun `a package that only shares a beginning does not match`() {
        assertNull(folderGroupOf("com.wazeclone", AppCategory.UNCATEGORIZED))
    }

    @Test
    fun `only groups of two or more are offered, without apps already placed`() {
        val result =
            suggestFolders(
                listOf(
                    candidate("g.one", AppCategory.GAMES),
                    candidate("g.two", AppCategory.GAMES),
                    candidate("g.three", AppCategory.GAMES),
                    candidate("h.one", AppCategory.HEALTH),
                    candidate("x.unknown"),
                ),
                taken = setOf(ref("g.three")),
            )
        assertEquals(listOf(SuggestedFolder(FolderGroup.GAMES, listOf(ref("g.one"), ref("g.two")))), result)
    }

    @Test
    fun `folders that do not fit are counted`() {
        val layout = HomeLayout(columns = 4, rows = 4)
        val folders = List(17) { HomeContent.Folder("f$it", listOf(ref("a$it"), ref("b$it"))) }
        val (next, left) = layout.addFolders("home", folders)
        assertEquals(16, next.items("home").size)
        assertEquals(1, left)
        assertEquals(32, next.appsOnHome().size)
    }
}
