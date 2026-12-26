package com.ailauncher.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * v20: the stored form of a PIN, password or pattern: `pbkdf2s:iterations:salt:hash`.
 *
 * The salt travels with each value. Until 10.x one salt per install lived outside the
 * settings, so a restored backup rejected the right code on another phone. Older forms are
 * still recognised here and replaced the next time the code is entered correctly.
 */
internal object CredentialHash {
    private const val PREFIX = "pbkdf2s:"
    private const val DEVICE_SALT_PREFIX = "pbkdf2:"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    /** v20: stands for a code that was set but can't be read any more. Nothing typed matches it. */
    const val UNREADABLE = "unreadable:"

    private val random = SecureRandom()

    fun create(input: String): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        return PREFIX + ITERATIONS + ":" + Base64.getEncoder().encodeToString(salt) + ":" + pbkdf2(input, salt, ITERATIONS).toHex()
    }

    fun isCurrent(stored: String): Boolean = stored.startsWith(PREFIX)

    /** Made with the salt of one install (8.x to 10.x): it means nothing on another one. */
    fun isBoundToInstall(stored: String): Boolean = stored.startsWith(DEVICE_SALT_PREFIX)

    /** Readable as it is: what the first versions stored, and the launcher password until 10.x. */
    fun isPlain(stored: String): Boolean =
        stored.isNotEmpty() &&
            stored != UNREADABLE &&
            !isCurrent(stored) &&
            !isBoundToInstall(stored) &&
            !isUnsaltedSha256(stored)

    /** [deviceSalt] is asked for only when [stored] is of the kind that needs it. */
    fun matches(
        input: String,
        stored: String,
        deviceSalt: () -> ByteArray,
    ): Boolean =
        when {
            stored.isEmpty() || stored == UNREADABLE -> false
            isCurrent(stored) -> matchesCurrent(input, stored)
            isBoundToInstall(stored) -> same(DEVICE_SALT_PREFIX + pbkdf2(input, deviceSalt(), ITERATIONS).toHex(), stored)
            isUnsaltedSha256(stored) -> same(MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).toHex(), stored)
            else -> same(input, stored)
        }

    private fun matchesCurrent(
        input: String,
        stored: String,
    ): Boolean {
        val parts = stored.removePrefix(PREFIX).split(':')
        val iterations = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it > 0 } ?: return false
        val salt = parts.getOrNull(1)?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() } ?: return false
        val hash = parts.getOrNull(2) ?: return false
        return salt.isNotEmpty() && same(pbkdf2(input, salt, iterations).toHex(), hash)
    }

    private fun isUnsaltedSha256(stored: String) = stored.length == 64 && stored.all { it.isDigit() || it in 'a'..'f' }

    private fun pbkdf2(
        input: String,
        salt: ByteArray,
        iterations: Int,
    ): ByteArray =
        SecretKeyFactory
            .getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(input.toCharArray(), salt, iterations, KEY_LENGTH_BITS))
            .encoded

    private fun same(
        a: String,
        b: String,
    ) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
