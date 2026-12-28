package com.abaga129.tekisuto.dictionary.formats

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class ChecksumAndCompressionTest {

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun ripemd128MatchesReferenceVectors() {
        assertEquals("cdf26213a150dc3ecb610f18f6b38b46", hex(Ripemd128.digest(ByteArray(0))))
        assertEquals("86be7afa339d0fc7cfc785e72f578d33", hex(Ripemd128.digest("a".toByteArray())))
        assertEquals("c14a12199c66e4ba84636b0f69144c77", hex(Ripemd128.digest("abc".toByteArray())))
        assertEquals("9e327b3d6e523062afc1132d7df9d1b8", hex(Ripemd128.digest("message digest".toByteArray())))
        assertEquals(
            "3f45ef194732c2dbb2c4a2c769795fa3",
            hex(Ripemd128.digest("12345678901234567890123456789012345678901234567890123456789012345678901234567890".toByteArray())),
        )
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun lzoDecodesLiteralRun() {
        // First byte 17 + 3 literals, then the end-of-stream marker.
        val stream = bytes(20, 'a'.code, 'b'.code, 'c'.code, 0x11, 0, 0)
        assertArrayEquals("abc".toByteArray(), Lzo1x.decompress(stream, 3))
    }

    @Test
    fun lzoDecodesOverlappingMatch() {
        // "abc" then an M2 match: length 6, distance 3 → "abcabcabc".
        val stream = bytes(20, 'a'.code, 'b'.code, 'c'.code, 0xA8, 0x00, 0x11, 0, 0)
        assertArrayEquals("abcabcabc".toByteArray(), Lzo1x.decompress(stream, 9))
    }

    @Test
    fun lzoDecodesLongLiteralRunAndM3Match() {
        // 20 literals as a run with an extended length, then an M3 match of 10 bytes at distance 20.
        val literals = "abcdefghijklmnopqrst".toByteArray()
        // Literal run in the main loop: t = 0 → extended: 15 + next byte (2) = 17, + 3 = 20.
        val run = bytes(0, 2) + literals
        // M3: 32 | (length - 2 = 8) = 40, then distance - 1 = 19 shifted left 2, little-endian.
        val match = bytes(40, (19 shl 2) and 0xFF, (19 shl 2) shr 8)
        val end = bytes(0x11, 0, 0)
        val expected = literals + literals.copyOfRange(0, 10)
        assertArrayEquals(expected, Lzo1x.decompress(run + match + end, expected.size))
    }

    @Test(expected = IOException::class)
    fun lzoRejectsTruncatedInput() {
        Lzo1x.decompress(bytes(20, 'a'.code), 3)
    }
}
