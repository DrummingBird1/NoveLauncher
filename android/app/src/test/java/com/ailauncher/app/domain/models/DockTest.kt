package com.ailauncher.app.domain.models

import org.junit.Assert.assertEquals
import org.junit.Test

/** The pre-11 dock list, still read once when the home grid is built from it. */
class DockTest {
    private val present = setOf("a", "b", "c", "d")

    private fun withDock(vararg pkgs: String) = PagesSettings(pageLayouts = mapOf("home" to PageLayoutSettings(dockApps = pkgs.toList())))

    @Test fun `apps that are gone or repeated are left out`() {
        assertEquals(listOf("a", "b", "c", "d"), withDock("a", "x", "b", "a", "c", "d").dockPackages(present))
    }

    @Test fun `no home layout means an empty dock`() {
        assertEquals(emptyList<String>(), PagesSettings().dockPackages(present))
    }
}
