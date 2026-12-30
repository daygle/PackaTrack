package com.packatrack.data

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/**
 * Derives and checks the raw AES key SQLCipher computes from a passphrase.
 *
 * SQLCipher stretches the passphrase with 256,000 rounds of PBKDF2 for *every* connection it
 * opens, which takes a noticeable time on a phone. The stretching protects weak, human-chosen
 * passphrases; ours is 256 random bits, so it adds waiting and no security. Handing SQLCipher the
 * key it would have derived anyway opens the very same file without that work.
 *
 * The constants are SQLCipher 4's defaults and describe the file format. Should a future version
 * change them, [matches] stops accepting the key and the passphrase is used again.
 */
internal object SqlCipherRawKey {
    private const val HMAC = "HmacSHA512"
    private const val KEY_BYTES = 32
    private const val SALT_BYTES = 16
    private const val PAGE_BYTES = 4096
    private const val PAGE_HMAC_BYTES = 64
    private const val KDF_ITERATIONS = 256_000
    private const val HMAC_KDF_ITERATIONS = 2
    private const val HMAC_SALT_MASK: Byte = 0x3a

    /** The first page of the database at [file], or null if it does not hold one yet. */
    fun firstPage(file: File): ByteArray? {
        if (file.length() < PAGE_BYTES) return null
        return RandomAccessFile(file, "r").use { input -> ByteArray(PAGE_BYTES).also(input::readFully) }
    }

    /** The key SQLCipher derives from [passphrase] for the database starting with [firstPage]. Slow. */
    fun derive(passphrase: ByteArray, firstPage: ByteArray): ByteArray =
        pbkdf2(passphrase, firstPage.copyOf(SALT_BYTES), KDF_ITERATIONS)

    /**
     * Whether [rawKey] opens the database starting with [firstPage], judged by the page's own
     * authentication code exactly as SQLCipher does. Fast, and never touches the database.
     */
    fun matches(rawKey: ByteArray, firstPage: ByteArray): Boolean {
        if (rawKey.size != KEY_BYTES || firstPage.size != PAGE_BYTES) return false
        val hmacSalt = ByteArray(SALT_BYTES) { firstPage[it] xor HMAC_SALT_MASK }
        val hmacStart = PAGE_BYTES - PAGE_HMAC_BYTES
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(pbkdf2(rawKey, hmacSalt, HMAC_KDF_ITERATIONS), HMAC))
        mac.update(firstPage, SALT_BYTES, hmacStart - SALT_BYTES)
        mac.update(byteArrayOf(1, 0, 0, 0)) // The page number, little-endian.
        return MessageDigest.isEqual(mac.doFinal(), firstPage.copyOfRange(hmacStart, PAGE_BYTES))
    }

    /** [rawKey] in the `x'…'` form that tells SQLCipher to use it as is. */
    fun toSqlCipherPassword(rawKey: ByteArray): ByteArray =
        rawKey.joinToString(separator = "", prefix = "x'", postfix = "'") { "%02x".format(null, it) }
            .toByteArray(Charsets.US_ASCII)

    /**
     * PBKDF2-HMAC-SHA512, first block only (64 bytes, of which a key needs 32). Written out because
     * the platform's version takes the password as text and cannot represent random bytes.
     */
    private fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(password, HMAC))
        mac.update(salt)
        val block = mac.doFinal(byteArrayOf(0, 0, 0, 1))
        val result = block.copyOf()
        repeat(iterations - 1) {
            mac.update(block)
            mac.doFinal(block, 0)
            for (i in result.indices) result[i] = result[i] xor block[i]
        }
        return result.copyOf(KEY_BYTES)
    }
}
