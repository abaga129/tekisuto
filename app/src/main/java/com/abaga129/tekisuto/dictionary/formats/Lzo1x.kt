package com.abaga129.tekisuto.dictionary.formats

import java.io.IOException

/**
 * LZO1X decompression, used by older MDict files. Follows the reference decoder
 * (lzo1x_decompress_safe): every read and write is bounds-checked.
 */
internal object Lzo1x {

    /** Decompresses [input] into exactly [outputSize] bytes. */
    fun decompress(input: ByteArray, outputSize: Int): ByteArray {
        val out = ByteArray(outputSize)
        var ip = 0
        var op = 0
        var state = 0

        fun byteAt(i: Int): Int {
            if (i >= input.size) throw IOException("Corrupt LZO data: input overrun")
            return input[i].toInt() and 0xFF
        }

        fun copyLiterals(count: Int) {
            if (ip + count > input.size || op + count > out.size) throw IOException("Corrupt LZO data: literal overrun")
            System.arraycopy(input, ip, out, op, count)
            ip += count
            op += count
        }

        fun copyMatch(from: Int, count: Int) {
            if (from < 0) throw IOException("Corrupt LZO data: match before start")
            if (op + count > out.size) throw IOException("Corrupt LZO data: output overrun")
            var m = from
            repeat(count) { out[op++] = out[m++] } // byte by byte: matches may overlap
        }

        /** A length of 0 means "longer": runs of zero bytes add 255 each, then a final byte. */
        fun extendedLength(base: Int): Int {
            var zeros = 0
            while (byteAt(ip) == 0) {
                ip++
                zeros++
            }
            return zeros * 255 + base + byteAt(ip++)
        }

        if (byteAt(ip) > 17) {
            val t = byteAt(ip++) - 17
            if (t < 4) {
                copyLiterals(t)
                state = t
            } else {
                copyLiterals(t)
                state = 4
            }
        }

        while (true) {
            var t = byteAt(ip++)
            val from: Int
            val next: Int
            if (t < 16) {
                if (state == 0) {
                    // A run of literals.
                    if (t == 0) t = extendedLength(15)
                    copyLiterals(t + 3)
                    state = 4
                    continue
                }
                next = t and 3
                if (state != 4) {
                    // Two-byte match close behind the output.
                    from = op - 1 - (t shr 2) - (byteAt(ip++) shl 2)
                    copyMatch(from, 2)
                } else {
                    // Three-byte match just past the M2 window.
                    from = op - (1 + 0x0800) - (t shr 2) - (byteAt(ip++) shl 2)
                    copyMatch(from, 3)
                }
            } else if (t >= 64) {
                next = t and 3
                from = op - 1 - ((t shr 2) and 7) - (byteAt(ip++) shl 3)
                copyMatch(from, (t shr 5) + 1)
            } else if (t >= 32) {
                var length = (t and 31) + 2
                if (length == 2) length = extendedLength(31) + 2
                val distance = byteAt(ip) or (byteAt(ip + 1) shl 8)
                ip += 2
                next = distance and 3
                copyMatch(op - 1 - (distance shr 2), length)
            } else {
                var length = (t and 7) + 2
                if (length == 2) length = extendedLength(7) + 2
                val distance = byteAt(ip) or (byteAt(ip + 1) shl 8)
                ip += 2
                next = distance and 3
                val back = ((t and 8) shl 11) + (distance shr 2)
                if (back == 0) break // end-of-stream marker
                copyMatch(op - back - 0x4000, length)
            }
            // Up to three literals follow a match.
            copyLiterals(next)
            state = next
        }

        if (op != outputSize) throw IOException("Corrupt LZO data: expected $outputSize bytes, got $op")
        return out
    }
}
