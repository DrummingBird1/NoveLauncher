package com.ailauncher.app.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ailauncher.app.security.KeystoreUnavailableException
import com.ailauncher.app.security.SecureCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * v20: a settings group that is stored encrypted, because of the lock codes or the NAS password in
 * it. The key is in the phone's keystore, so a stored value can be unreadable in two ways: for good
 * (the settings came from another phone, the value is damaged), which reads as null, or just now
 * ([KeystoreUnavailableException]). Neither may look like "nothing is stored".
 */
internal class EncryptedGroup<T : Any>(
    name: String,
    private val serializer: KSerializer<T>,
    private val json: Json,
    private val crypto: SecureCrypto,
) {
    val key = stringPreferencesKey(name)

    /** A value that couldn't be read when it had to be written over. See [recover]. */
    private val setAsideKey = stringPreferencesKey("${name}_unreadable")

    /**
     * The last stored text and what is in it. Every collector sees every write to the store, and each
     * decryption is a trip to the keystore. What was read or written once can't fail later either.
     */
    @Volatile private var last: Pair<String, T?>? = null

    private suspend fun read(raw: String): T? {
        last?.takeIf { it.first == raw }?.let { return it.second }
        val value = decrypted(raw)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }
        last = raw to value
        return value
    }

    private suspend fun decrypted(raw: String): String? {
        if (raw.startsWith("{")) return raw // from before 8, or saved while the keystore was down
        RETRY_AT_ONCE_MS.forEach { wait ->
            try {
                return crypto.decrypt(raw)
            } catch (_: KeystoreUnavailableException) {
                delay(wait)
            }
        }
        return crypto.decrypt(raw)
    }

    /** Null when nothing is stored, or nothing this phone can ever read. Throws when it can't just now. */
    private suspend fun stored(prefs: Preferences): T? = prefs[key]?.let { read(it) }

    /** Null also when it can't be read just now. */
    suspend fun storedOrNull(prefs: Preferences): T? =
        try {
            stored(prefs)
        } catch (_: KeystoreUnavailableException) {
            null
        }

    /** False while the keystore gives no answer: what is stored may be readable a moment later. */
    suspend fun answers(prefs: Preferences): Boolean =
        try {
            stored(prefs)
            true
        } catch (_: KeystoreUnavailableException) {
            false
        }

    fun put(
        prefs: MutablePreferences,
        value: T,
    ) {
        val plain = json.encodeToString(serializer, value)
        val raw =
            try {
                crypto.encrypt(plain)
            } catch (_: Exception) {
                plain
            }
        prefs[key] = raw
        last = raw to value
    }

    /**
     * Changes the stored value; [standIn] takes the place of one that is missing or can't be read. A
     * value that can't be read is set aside first. False, with nothing written, when the keystore
     * gives no answer just now, unless [evenIfUnreadable].
     */
    suspend fun edit(
        prefs: MutablePreferences,
        standIn: T,
        evenIfUnreadable: Boolean,
        change: (T) -> T,
    ): Boolean {
        val raw = prefs[key]
        val now =
            try {
                stored(prefs)
            } catch (_: KeystoreUnavailableException) {
                if (!evenIfUnreadable) return false
                null
            }
        val next = change(now ?: standIn)
        if (raw != null && now == null) prefs[setAsideKey] = raw
        if (next != now) put(prefs, next)
        return true
    }

    /** If a value was set aside and can be read by now, [merge] puts back what was written over. */
    suspend fun recover(
        prefs: MutablePreferences,
        merge: (now: T, before: T) -> T,
    ) {
        val raw = prefs[setAsideKey] ?: return
        try {
            val before = read(raw)
            val now = stored(prefs) ?: return
            if (before != null) put(prefs, merge(now, before))
            prefs.remove(setAsideKey)
        } catch (_: KeystoreUnavailableException) {
            // It stays aside until the next time.
        }
    }

    /**
     * [view] turns what is stored, or null, into what the app sees. While the keystore gives no
     * answer that comes at once, without the value, and the keystore is asked again until it does.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun follow(
        data: Flow<Preferences>,
        view: (T?, Preferences) -> T,
    ): Flow<T> =
        data
            .distinctUntilChangedBy { it[key] }
            .transformLatest { prefs ->
                if (!answers(prefs)) {
                    emit(view(null, prefs))
                    var wait = FIRST_RETRY_MS
                    do {
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(LONGEST_RETRY_MS)
                    } while (!answers(prefs))
                }
                emit(view(storedOrNull(prefs), prefs))
            }.flowOn(Dispatchers.Default)

    private companion object {
        val RETRY_AT_ONCE_MS = listOf(50L, 200L)
        const val FIRST_RETRY_MS = 1_000L
        const val LONGEST_RETRY_MS = 300_000L
    }
}
