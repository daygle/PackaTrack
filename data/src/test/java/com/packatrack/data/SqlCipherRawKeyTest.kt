package com.packatrack.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Checked against a page written by SQLCipher itself: `first-page.bin` is the start of a database
 * created with SQLCipher 4 defaults and [passphrase], and [rawKey] was confirmed to open it.
 */
class SqlCipherRawKeyTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val passphrase = "303132333435363738393a3b3cc3a9e282acf09f93a6".hexToByteArray()
    private val rawKey = "10f29c64c81c2a78d953dd808a2b9108d99d3659cfd86dc8c61aaeb04981c154".hexToByteArray()
    private val firstPage =
        checkNotNull(javaClass.getResourceAsStream("/sqlcipher/first-page.bin")).use { it.readBytes() }

    @Test
    fun derivesTheKeySqlCipherUses() {
        assertArrayEquals(rawKey, SqlCipherRawKey.derive(passphrase, firstPage))
    }

    @Test
    fun acceptsOnlyTheKeyOfThatDatabase() {
        assertTrue(SqlCipherRawKey.matches(rawKey, firstPage))
        assertFalse(SqlCipherRawKey.matches(ByteArray(32), firstPage))
        assertFalse(SqlCipherRawKey.matches(rawKey.copyOf(31), firstPage))
        assertFalse(SqlCipherRawKey.matches(ByteArray(0), firstPage))
    }

    @Test
    fun rejectsADamagedOrDifferentPage() {
        val otherSalt = firstPage.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val damaged = firstPage.copyOf().also { it[2000] = (it[2000] + 1).toByte() }
        assertFalse(SqlCipherRawKey.matches(rawKey, otherSalt))
        assertFalse(SqlCipherRawKey.matches(rawKey, damaged))
    }

    @Test
    fun formatsTheKeyAsASqlCipherLiteral() {
        assertEquals(
            "x'10f29c64c81c2a78d953dd808a2b9108d99d3659cfd86dc8c61aaeb04981c154'",
            String(SqlCipherRawKey.toSqlCipherPassword(rawKey), Charsets.US_ASCII),
        )
    }

    @Test
    fun readsTheFirstPageOnlyOnceThereIsOne() {
        val file = folder.newFile()
        assertNull(SqlCipherRawKey.firstPage(file))
        file.writeBytes(firstPage + ByteArray(4096))
        assertArrayEquals(firstPage, SqlCipherRawKey.firstPage(file))
    }
}
