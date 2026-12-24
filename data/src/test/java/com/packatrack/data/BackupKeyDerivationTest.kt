package com.packatrack.data

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class BackupKeyDerivationTest {

    /**
     * Android 7 has no PBKDF2-HMAC-SHA256 factory and uses the hand-written derivation, so a backup
     * moves between Android versions only while both produce the same key.
     */
    @Test
    fun hmacDerivationMatchesThePlatform() {
        val salt = ByteArray(16) { it.toByte() }
        // Beyond ASCII (accents, a surrogate pair) and longer than one SHA-256 block.
        val passphrases = listOf("correct horse battery", "pässwörd långt 📦 日本", "long".repeat(30))
        for (passphrase in passphrases) {
            assertArrayEquals(
                BackupCodec.platformKey(passphrase.toCharArray(), salt),
                BackupCodec.hmacKey(passphrase.toCharArray(), salt),
            )
        }
    }
}
