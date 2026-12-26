package com.ailauncher.app.domain.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickItemsTest {
    @Test
    fun `blank input creates nothing`() {
        assertNull(sanitizeQuickItemText(""))
        assertNull(sanitizeQuickItemText("   \n\t "))
    }

    @Test
    fun `input is trimmed`() {
        assertEquals("buy milk", sanitizeQuickItemText("  buy milk \n"))
    }

    @Test
    fun `overlong input is cut to the maximum length`() {
        val result = sanitizeQuickItemText("x".repeat(QUICK_ITEM_MAX_LENGTH + 50))
        assertEquals(QUICK_ITEM_MAX_LENGTH, result?.length)
    }

    private val milk = QuickItem("milk", 1)
    private val bread = QuickItem("bread", 2)

    @Test
    fun `a restore adds only what is missing`() {
        assertEquals(listOf(milk, bread), listOf(milk, bread).missingFrom(emptyList()))
        assertEquals(listOf(bread), listOf(milk, bread).missingFrom(listOf(milk, QuickItem("eggs", 3))))
        assertEquals(emptyList<QuickItem>(), listOf(milk).missingFrom(listOf(milk.copy(done = true))))
    }

    @Test
    fun `the same text from another time counts as there, once`() {
        val typedHere = milk.copy(time = 9)
        assertEquals(emptyList<QuickItem>(), listOf(milk).missingFrom(listOf(typedHere)))
        assertEquals(listOf(milk.copy(time = 5)), listOf(milk, milk.copy(time = 5)).missingFrom(listOf(typedHere)))
        assertEquals(listOf(milk), listOf(milk, milk.copy(time = 5)).missingFrom(listOf(milk.copy(time = 5))))
    }

    @Test
    fun `restoring again adds nothing`() {
        val backup = listOf(milk, milk, milk.copy(time = 5), bread, QuickItem("y".repeat(QUICK_ITEM_MAX_LENGTH - 1) + " ", 7))
        for (here in listOf(emptyList(), listOf(milk.copy(time = 9)), listOf(bread, milk), backup)) {
            val restored = here + backup.missingFrom(here)
            assertEquals(emptyList<QuickItem>(), backup.missingFrom(restored))
        }
    }

    @Test
    fun `a file can't bring blank or overlong text`() {
        val added = listOf(QuickItem(" ", 1), QuickItem("x".repeat(QUICK_ITEM_MAX_LENGTH + 50), 2)).missingFrom(emptyList())
        assertEquals(QUICK_ITEM_MAX_LENGTH, added.single().text.length)
    }
}
