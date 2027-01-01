/*
 * QR Code encoder (Model 2, byte mode), with no outside library.
 *
 * Ported to Kotlin from Project Nayuki's QR Code generator library
 * (https://www.nayuki.io/page/qr-code-generator-library), cut down to byte mode.
 *
 * Copyright (c) Project Nayuki. (MIT License)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 * - The above copyright notice and this permission notice shall be included in
 *   all copies or substantial portions of the Software.
 * - The Software is provided "as is", without warranty of any kind, express or
 *   implied, including but not limited to the warranties of merchantability,
 *   fitness for a particular purpose and noninfringement. In no event shall the
 *   authors or copyright holders be liable for any claim, damages or other
 *   liability, whether in an action of contract, tort or otherwise, arising from,
 *   out of or in connection with the Software or the use or other dealings in the
 *   Software.
 */
package ci.aidibi.cap

/** Turns a text (a setup link) into the dark and light modules of a QR code. Pure Kotlin, so it runs in unit tests. */
object QrCode {
    /** Error correction level: L restores about 7% of a damaged code, M 15%, Q 25%, H 30%. */
    enum class Ecc(internal val formatBits: Int) { L(1), M(0), Q(3), H(2) }

    /**
     * The modules, row by row, true = dark; no quiet zone. The text goes in as UTF-8 bytes, in the smallest version
     * (1..40, 21 to 177 modules a side) that holds it at [ecc]. [mask] 0..7 forces a mask pattern; -1 picks the one
     * with the lowest penalty, as the standard says.
     * Throws IllegalArgumentException if the text does not fit.
     */
    fun encode(text: String, ecc: Ecc = Ecc.M, mask: Int = -1): Array<BooleanArray> {
        require(mask in -1..7) { "mask must be -1..7, not $mask" }
        val data = text.toByteArray(Charsets.UTF_8)
        val version = (1..40).firstOrNull { bitsNeeded(data.size, it) <= dataCodewords(it, ecc) * 8 }
            ?: throw IllegalArgumentException("Text too long for a QR code: ${data.size} bytes at level $ecc")
        return Symbol(version, ecc).build(dataCodewordsFor(data, version, ecc), mask)
    }

    // ---- The data bits ----

    /** Bits of the character count in byte mode: 8 up to version 9, then 16. */
    private fun countBits(version: Int) = if (version <= 9) 8 else 16

    /** Bits taken by the mode, the count and the bytes, or Int.MAX_VALUE if the count itself does not fit. */
    private fun bitsNeeded(bytes: Int, version: Int): Int {
        val cc = countBits(version)
        return if (bytes >= 1 shl cc) Int.MAX_VALUE else 4 + cc + 8 * bytes
    }

    /** Mode, count, bytes, terminator, then the 0xEC 0x11 padding up to the full data capacity. */
    private fun dataCodewordsFor(data: ByteArray, version: Int, ecc: Ecc): ByteArray {
        val capacity = dataCodewords(version, ecc) * 8
        val bits = Bits(capacity / 8)
        bits.append(0b0100, 4) // byte mode
        bits.append(data.size, countBits(version))
        for (b in data) bits.append(b.toInt() and 0xFF, 8)
        bits.append(0, minOf(4, capacity - bits.length))
        bits.append(0, (8 - bits.length % 8) % 8)
        var pad = 0xEC
        while (bits.length < capacity) {
            bits.append(pad, 8)
            pad = pad xor 0xEC xor 0x11
        }
        return bits.bytes
    }

    /** A growing string of bits, most significant bit first. */
    private class Bits(byteCount: Int) {
        val bytes = ByteArray(byteCount)
        var length = 0

        fun append(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                if (bit(value, i)) bytes[length ushr 3] = (bytes[length ushr 3].toInt() or (0x80 ushr (length and 7))).toByte()
                length++
            }
        }
    }

    // ---- Capacity ----

    /** Modules left for data and error correction once the fixed patterns are drawn, remainder bits included. */
    private fun rawDataModules(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val align = version / 7 + 2
            result -= (25 * align - 10) * align - 55
            if (version >= 7) result -= 36 // the two version blocks
        }
        return result
    }

    /** Bytes of data (before error correction) that fit in [version] at [ecc]. */
    private fun dataCodewords(version: Int, ecc: Ecc): Int =
        rawDataModules(version) / 8 - ECC_PER_BLOCK[ecc.ordinal][version] * BLOCKS[ecc.ordinal][version]

    // ---- Reed-Solomon over GF(256), polynomial 0x11D ----

    /** The generator polynomial of the given degree, highest term first, the leading 1 left out. */
    private fun rsDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in result.indices) {
                result[j] = rsMultiply(result[j], root)
                if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
            }
            root = rsMultiply(root, 0x02)
        }
        return result
    }

    /** The error correction bytes of [data]: the remainder of its division by [divisor]. */
    private fun rsRemainder(data: ByteArray, divisor: IntArray): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor result[0]
            result.copyInto(result, 0, 1, result.size)
            result[result.size - 1] = 0
            for (i in result.indices) result[i] = result[i] xor rsMultiply(divisor[i], factor)
        }
        return result
    }

    private fun rsMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun bit(x: Int, i: Int) = (x ushr i) and 1 != 0

    // ---- Drawing ----

    /** One symbol being drawn: modules[y][x], and which of them belong to fixed patterns rather than data. */
    private class Symbol(val version: Int, val ecc: Ecc) {
        val size = version * 4 + 17
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun build(data: ByteArray, forcedMask: Int): Array<BooleanArray> {
            drawFunctionPatterns()
            drawCodewords(addEccAndInterleave(data))
            var mask = forcedMask
            if (mask == -1) {
                var best = Int.MAX_VALUE
                for (m in 0..7) {
                    applyMask(m)
                    drawFormatBits(m)
                    val p = penalty()
                    if (p < best) { best = p; mask = m }
                    applyMask(m) // XOR again takes it back off
                }
            }
            applyMask(mask)
            drawFormatBits(mask)
            return modules
        }

        private fun setFunction(x: Int, y: Int, dark: Boolean) {
            modules[y][x] = dark
            isFunction[y][x] = true
        }

        /** Timing lines, the three finders, the alignment patterns, and room for format and version bits. */
        private fun drawFunctionPatterns() {
            for (i in 0 until size) {
                setFunction(6, i, i % 2 == 0)
                setFunction(i, 6, i % 2 == 0)
            }
            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)
            val pos = alignmentPositions()
            val last = pos.size - 1
            for (i in pos.indices) for (j in pos.indices) {
                // Not on the three finder corners.
                if (!(i == 0 && j == 0 || i == 0 && j == last || i == last && j == 0)) drawAlignment(pos[i], pos[j])
            }
            drawFormatBits(0) // placeholder, drawn again once the mask is known
            drawVersion()
        }

        /** A 7x7 finder centred on (x, y), with its light separator. */
        private fun drawFinder(x: Int, y: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val dist = maxOf(Math.abs(dx), Math.abs(dy))
                val xx = x + dx
                val yy = y + dy
                if (xx in 0 until size && yy in 0 until size) setFunction(xx, yy, dist != 2 && dist != 4)
            }
        }

        /** A 5x5 alignment pattern centred on (x, y). */
        private fun drawAlignment(x: Int, y: Int) {
            for (dy in -2..2) for (dx in -2..2) setFunction(x + dx, y + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
        }

        /** Centres of the alignment patterns along each axis, in ascending order. */
        private fun alignmentPositions(): IntArray {
            if (version == 1) return IntArray(0)
            val count = version / 7 + 2
            val step = (version * 8 + count * 3 + 5) / (count * 4 - 4) * 2
            val result = IntArray(count)
            result[0] = 6
            var pos = size - 7
            for (i in count - 1 downTo 1) { result[i] = pos; pos -= step }
            return result
        }

        /** The 15 format bits (level and mask, BCH protected), twice, plus the dark module. */
        private fun drawFormatBits(mask: Int) {
            val data = ecc.formatBits shl 3 or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = (data shl 10 or rem) xor 0x5412
            // Around the top left finder.
            for (i in 0..5) setFunction(8, i, bit(bits, i))
            setFunction(8, 7, bit(bits, 6))
            setFunction(8, 8, bit(bits, 7))
            setFunction(7, 8, bit(bits, 8))
            for (i in 9 until 15) setFunction(14 - i, 8, bit(bits, i))
            // Split between the top right and bottom left finders.
            for (i in 0 until 8) setFunction(size - 1 - i, 8, bit(bits, i))
            for (i in 8 until 15) setFunction(8, size - 15 + i, bit(bits, i))
            setFunction(8, size - 8, true)
        }

        /** From version 7: the 18 version bits (Golay protected), twice. */
        private fun drawVersion() {
            if (version < 7) return
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = version shl 12 or rem
            for (i in 0 until 18) {
                val a = size - 11 + i % 3
                val b = i / 3
                setFunction(a, b, bit(bits, i))
                setFunction(b, a, bit(bits, i))
            }
        }

        /** Splits the data into blocks, adds error correction to each, and interleaves them byte by byte. */
        private fun addEccAndInterleave(data: ByteArray): ByteArray {
            val numBlocks = BLOCKS[ecc.ordinal][version]
            val eccLen = ECC_PER_BLOCK[ecc.ordinal][version]
            val raw = rawDataModules(version) / 8
            val numShort = numBlocks - raw % numBlocks
            val shortLen = raw / numBlocks
            val divisor = rsDivisor(eccLen)
            var k = 0
            val blocks = Array(numBlocks) { i ->
                val dat = data.copyOfRange(k, k + shortLen - eccLen + (if (i < numShort) 0 else 1))
                k += dat.size
                val block = dat.copyOf(shortLen + 1)
                val check = rsRemainder(dat, divisor)
                for (j in check.indices) block[block.size - eccLen + j] = check[j].toByte()
                block
            }
            val result = ByteArray(raw)
            var n = 0
            for (i in 0 until shortLen + 1) for (j in 0 until numBlocks) {
                // Short blocks have one byte fewer of data: skip their padding slot.
                if (i != shortLen - eccLen || j >= numShort) result[n++] = blocks[j][i]
            }
            return result
        }

        /** Lays the bits in the zigzag order: two columns at a time, right to left, up then down. */
        private fun drawCodewords(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5 // skip the vertical timing line
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x] && i < data.size * 8) {
                        modules[y][x] = bit(data[i ushr 3].toInt(), 7 - (i and 7))
                        i++
                    }
                    // Remainder bits, if any, stay light.
                }
                right -= 2
            }
        }

        /** Flips the data modules where the mask pattern says so. Applying it twice undoes it. */
        private fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (invert && !isFunction[y][x]) modules[y][x] = !modules[y][x]
            }
        }

        /** The four penalty rules: long runs, 2x2 blocks, finder-like patterns, and dark/light balance. */
        private fun penalty(): Int {
            var result = 0
            for (y in 0 until size) result += linePenalty { x -> modules[y][x] }
            for (x in 0 until size) result += linePenalty { y -> modules[y][x] }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += N2
            }
            val dark = modules.sumOf { row -> row.count { it } }
            val total = size * size
            // The smallest k such that the dark share lies within (45 - 5k)% .. (55 + 5k)%.
            val k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1
            return result + k * N4
        }

        /** Runs of five or more, and 1:1:3:1:1 finder-like patterns with four light modules on one side, in one line. */
        private fun linePenalty(at: (Int) -> Boolean): Int {
            var result = 0
            var runColor = false
            var runLength = 0
            val history = IntArray(7)
            for (i in 0 until size) {
                if (at(i) == runColor) {
                    runLength++
                    if (runLength == 5) result += N1 else if (runLength > 5) result++
                } else {
                    addHistory(runLength, history)
                    if (!runColor) result += finderLike(history) * N3
                    runColor = at(i)
                    runLength = 1
                }
            }
            // End of the line: close a dark run, then count the light border beyond it.
            if (runColor) {
                addHistory(runLength, history)
                runLength = 0
            }
            addHistory(runLength + size, history)
            return result + finderLike(history) * N3
        }

        /** Pushes a run length onto the history; the first run also gets the light border before the line. */
        private fun addHistory(length: Int, history: IntArray) {
            val len = if (history[0] == 0) length + size else length
            history.copyInto(history, 1, 0, history.size - 1)
            history[0] = len
        }

        /** 0, 1 or 2: how many finder-like patterns end at the latest light run in [h]. */
        private fun finderLike(h: IntArray): Int {
            val n = h[1]
            val core = n > 0 && h[2] == n && h[3] == n * 3 && h[4] == n && h[5] == n
            return (if (core && h[0] >= n * 4 && h[6] >= n) 1 else 0) + (if (core && h[6] >= n * 4 && h[0] >= n) 1 else 0)
        }
    }

    private const val N1 = 3
    private const val N2 = 3
    private const val N3 = 40
    private const val N4 = 10

    // Tables from the standard, by level (L, M, Q, H) then version (index 0 unused).

    private val ECC_PER_BLOCK = arrayOf(
        intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
        intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
    )

    private val BLOCKS = arrayOf(
        intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
        intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
        intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
        intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
    )
}
