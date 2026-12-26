package com.ailauncher.app.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

/** v20: against a real keystore, which the JVM tests don't have. Uses a key of its own, not the app's. */
@RunWith(AndroidJUnit4::class)
class SecureCryptoTest {
    private val alias = "secure_crypto_test"
    private val crypto = SecureCrypto(alias)
    private val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @After fun removeKey() = keystore.deleteEntry(alias)

    @Test fun whatWasWrittenIsReadAgain() {
        assertEquals("a code", SecureCrypto(alias).decrypt(crypto.encrypt("a code")))
    }

    @Test fun withoutTheKeyNothingIsReadAndNoKeyIsMade() {
        val written = crypto.encrypt("a code")
        keystore.deleteEntry(alias)

        assertNull(crypto.decrypt(written))
        assertFalse("reading made a key", keystore.containsAlias(alias))
    }

    @Test fun anotherKeyOrADamagedValueReadsAsNothing() {
        val written = crypto.encrypt("a code")
        keystore.deleteEntry(alias)
        crypto.encrypt("makes a new key")

        assertNull(crypto.decrypt(written))
        assertNull(crypto.decrypt("not base64!"))
        assertNull(crypto.decrypt("AAAA"))
    }
}
