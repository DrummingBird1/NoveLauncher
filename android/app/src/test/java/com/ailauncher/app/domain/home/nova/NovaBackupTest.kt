package com.ailauncher.app.domain.home.nova

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaBackupTest {
    private val launch = "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;launchFlags=0x10200000;"

    @Test fun `an app's intent gives its component`() {
        val target = novaTarget("${launch}component=com.example.app/.ui.Main;l.profile=0;end")
        assertEquals("com.example.app", target.packageName)
        assertEquals("com.example.app.ui.Main", target.className)
        assertTrue(target.isPlain)
        assertFalse(target.isOtherProfile)
        assertEquals("org.other.Main", novaTarget("${launch}component=com.example.app/org.other.Main;end").className)
        assertTrue(novaTarget("${launch}component=a.b/.C;l.profile=10;end").isOtherProfile)
    }

    @Test fun `an app shortcut gives its package and id`() {
        val target =
            novaTarget("#Intent;action=android.intent.action.MAIN;package=com.chat;S.shortcut_id=room%3A7%3Bend%2B+;i.x=1;end")
        assertEquals("com.chat", target.packageName)
        assertEquals("room:7;end++", target.shortcutId)
    }

    @Test fun `a smart folder gives the number of its apps, also when the colon is escaped`() {
        assertEquals(-208L, novaTarget("#Intent;component=com.teslacoilsw.launcher/FOLDER%3A-208;end").folder)
        assertEquals(-208L, novaTarget("#Intent;component=com.teslacoilsw.launcher/FOLDER:-208;end").folder)
        assertNull(novaTarget("#Intent;component=com.example/FOLDER:-208;end").folder)
        assertNull(novaTarget("#Intent;component=com.teslacoilsw.launcher/.Settings;end").folder)
    }

    @Test fun `a web page, a call and another action are not plain`() {
        assertFalse(novaTarget("https://example.com/#Intent;component=com.browser/.Main;end").isPlain)
        assertFalse(novaTarget("intent://example.com#Intent;scheme=https;component=com.browser/.Main;end").isPlain)
        assertFalse(novaTarget("tel:123#Intent;action=android.intent.action.CALL;component=com.phone/.Main;end").isPlain)
        assertFalse(novaTarget("#Intent;action=android.intent.action.VIEW;component=com.browser/.Main;end").isPlain)
        assertTrue(novaTarget("intent:#Intent;component=com.browser/.Main;end").isPlain)
    }

    @Test fun `nothing after a selector or the end counts`() {
        assertEquals("a.b", novaTarget("#Intent;component=a.b/.C;SEL;component=x.y/.Z;end").packageName)
        assertEquals("a.b", novaTarget("#Intent;component=a.b/.C;end;component=x.y/.Z").packageName)
    }

    @Test fun `broken texts give nothing and never fail`() {
        listOf("", "#Intent;", "#Intent;end", "#Intent;component;end", "#Intent;=x;end", "component=a.b/.C;end").forEach {
            assertEquals(it, NovaTarget(isPlain = "#Intent;" in it), novaTarget(it))
        }
        assertEquals("", novaTarget("#Intent;component=%zz/.C;end").packageName)
        listOf("", "/", "a/", "/b", "abc").forEach { assertNull(it, novaComponent(it)) }
    }

    @Test fun `a name is one line without anything invisible`() {
        assertEquals("Work apps", novaName("  Work\napps\u0000 "))
        assertEquals("evilgpj.exe", novaName("evil\u202Egpj.exe\u2069"))
        assertEquals("משחקים", novaName("\u200Fמשחקים\u200E"))
        assertEquals("👨\u200D👩\u200D👧", novaName("👨\u200D👩\u200D👧"))
    }
}
