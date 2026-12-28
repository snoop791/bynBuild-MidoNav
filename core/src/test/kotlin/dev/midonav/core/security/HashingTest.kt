package dev.midonav.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class HashingTest {

    @Test
    fun `sha256 of empty input matches well-known reference`() {
        // `printf "" | sha256sum` — the canonical SHA-256 of the empty string.
        val emptyExpected = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        assertEquals(emptyExpected, Hashing.sha256(ByteArray(0)))
    }

    @Test
    fun `sha256 of abc matches NIST reference`() {
        // `printf "abc" | sha256sum` — NIST example vector.
        val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(expected, Hashing.sha256("abc".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `sha256 streaming matches byte array`() {
        val data = "OpenStreetMap MidoNav routing".toByteArray(Charsets.UTF_8)
        val fromBytes = Hashing.sha256(data)
        val fromStream = Hashing.sha256(ByteArrayInputStream(data))
        assertEquals(fromBytes, fromStream)
    }

    @Test
    fun `checksum matching ignores case`() {
        assertTrue(checksumMatches("ABCDEF", "abcdef"))
        assertFalse(checksumMatches("ABCDEF", "123456"))
    }
}
