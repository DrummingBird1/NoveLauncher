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
}
