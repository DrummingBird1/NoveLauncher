package com.ailauncher.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * v8: AES-256-GCM via AndroidKeyStore — hardware-backed where the device supports it.
 *
 * Used to encrypt [com.ailauncher.app.domain.models.SecuritySettings] before it lands
 * in DataStore. Without encryption, the JSON (containing PBKDF2 hashes plus the names
 * of every locked app package) would be readable from the device's auto-backup feed
 * to Google Drive. Per-device key means the auto-backup ciphertext is useless on
 * any other device.
 *
 * Format: `Base64(iv || ciphertext)`. IV is the 12-byte GCM IV that AndroidKeyStore
 * generates per encryption. The first 12 bytes of the decoded payload are the IV.
 */
class SecureCrypto(
    private val alias: String = KEY_ALIAS,
) {
    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "novelauncher_security_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH_BITS = 128
    }

    /**
     * Asked twice, each time with a new connection: before Android 12 a keystore that has just
     * restarted also answers that there is no key.
     */
    private fun existingKey(): SecretKey? = findKey() ?: findKey()

    private fun findKey(): SecretKey? = KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(alias, null) as? SecretKey

    /** Only to write: a new key takes the place of the old one, and what that one wrote is lost. */
    private fun getOrCreateKey(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** Returns Base64(iv || ciphertext) or throws on hardware/keystore failure. */
    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Returns the plaintext, or null if this phone's key didn't write [encoded] (a settings file
     * that Android moved from another phone, a damaged value).
     *
     * @throws KeystoreUnavailableException if the keystore gave no answer, which happens for a
     * moment on some phones and says nothing about the value.
     */
    fun decrypt(encoded: String): String? {
        val combined =
            try {
                Base64.decode(encoded, Base64.NO_WRAP)
            } catch (_: IllegalArgumentException) {
                return null
            }
        if (combined.size <= IV_LENGTH) return null
        return try {
            val key = existingKey() ?: return null
            val iv = combined.copyOfRange(0, IV_LENGTH)
            val ciphertext = combined.copyOfRange(IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: BadPaddingException) {
            null
        } catch (e: Exception) {
            throw KeystoreUnavailableException(e)
        }
    }
}

class KeystoreUnavailableException(
    cause: Exception,
) : Exception(cause)
