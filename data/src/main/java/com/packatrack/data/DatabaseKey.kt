package com.packatrack.data

import android.content.Context
import androidx.core.content.edit
import java.io.File
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

/**
 * Supplies the 256-bit passphrase used to encrypt the SQLCipher database.
 *
 * The random key is generated once and stored wrapped by the Android Keystore (via
 * [KeystoreCrypto]), so it never touches disk in the clear.
 *
 * If the wrapped key can definitively no longer be unwrapped (the Keystore entry was reset, so
 * the GCM tag no longer verifies, or the stored blob is malformed) the encrypted database can
 * never be opened again: [onKeyLost] is invoked so the caller can discard it, and a new key is
 * generated. Any other failure (e.g. a transient Keystore error) is rethrown *without*
 * replacing the stored key, so a later launch can still open the existing database.
 *
 * Next to it sits a second, disposable entry: the raw key SQLCipher derives from that passphrase
 * (see [SqlCipherRawKey]), wrapped the same way. It only saves time. It is checked against the
 * database file before every use, and whenever it is missing or does not fit, the passphrase opens
 * the database as before.
 */
object DatabaseKey {
    private const val PREFS_NAME = "packatrack_db_key"
    private const val KEY = "wrapped_db_key"
    private const val RAW_KEY = "wrapped_db_raw_key"
    private const val KEY_BYTES = 32

    private val secureRandom = SecureRandom()

    /**
     * The remembered raw key in the form SQLCipher takes as a password, or null if there is none
     * that opens [databaseFile]. Never throws: the caller falls back to [getOrCreate].
     */
    fun rawKeyPassword(context: Context, databaseFile: File): ByteArray? = runCatching {
        val firstPage = SqlCipherRawKey.firstPage(databaseFile) ?: return null
        val wrapped = prefs(context).getString(RAW_KEY, null) ?: return null
        KeystoreCrypto.decryptFromBase64(wrapped)
            .takeIf { SqlCipherRawKey.matches(it, firstPage) }
            ?.let(SqlCipherRawKey::toSqlCipherPassword)
    }.getOrNull()

    /**
     * Derives and remembers the raw key of [databaseFile] for the next launch, unless a fitting one
     * is already there. Takes about as long as opening the database with the passphrase, so call it
     * in the background once the database is open.
     */
    fun rememberRawKey(context: Context, databaseFile: File) {
        if (rawKeyPassword(context, databaseFile) != null) return
        val firstPage = SqlCipherRawKey.firstPage(databaseFile) ?: return
        val wrapped = prefs(context).getString(KEY, null) ?: return
        val rawKey = SqlCipherRawKey.derive(KeystoreCrypto.decryptFromBase64(wrapped), firstPage)
        // No match means the page was read while being written, or SQLCipher's defaults changed.
        if (!SqlCipherRawKey.matches(rawKey, firstPage)) return
        prefs(context).edit { putString(RAW_KEY, KeystoreCrypto.encryptToBase64(rawKey)) }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreate(context: Context, onKeyLost: () -> Unit = {}): ByteArray {
        val prefs = prefs(context)
        prefs.getString(KEY, null)?.let { wrapped ->
            try {
                return KeystoreCrypto.decryptFromBase64(wrapped)
            } catch (_: AEADBadTagException) {
                onKeyLost()
            } catch (_: IllegalArgumentException) {
                onKeyLost()
            }
        }
        val key = ByteArray(KEY_BYTES).also(secureRandom::nextBytes)
        // commit() rather than apply(): the key must be durable before anything is encrypted with it.
        prefs.edit(commit = true) { putString(KEY, KeystoreCrypto.encryptToBase64(key)) }
        return key
    }
}
