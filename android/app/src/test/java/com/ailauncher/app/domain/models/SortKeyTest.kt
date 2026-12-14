package com.ailauncher.app.domain.models

import org.junit.Assert.assertEquals
import org.junit.Test

class SortKeyTest {
    @Test
    fun `direction marks don't move a name to the end`() {
        val names = listOf("YouTube", "\u200Fmax\u200F", "\u05E9\u05E2\u05D5\u05DF", "\u200FGoogle\u200F", "Gmail")

        assertEquals(
            listOf("Gmail", "\u200FGoogle\u200F", "\u200Fmax\u200F", "YouTube", "\u05E9\u05E2\u05D5\u05DF"),
            names.sortedBy { it.sortKey() },
        )
    }
}
