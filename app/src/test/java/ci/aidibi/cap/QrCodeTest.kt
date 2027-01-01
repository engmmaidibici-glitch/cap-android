package ci.aidibi.cap

import ci.aidibi.cap.QrCode.Ecc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    private val ascii40 = "The quick brown fox jumps over a lazy do"
    private val arabic = "مرحبا بكم في تطبيق كاب لتعلم الفرنسية" // 68 UTF-8 bytes
    private val link450 = "cap://setup?d=" + "A1b2C3d4-_".repeat(43) + "xyzxyz"
    private val link80 = "cap://setup?d=" + "A1b2C3d4".repeat(8) + "Zz"

    private fun rows(m: Array<BooleanArray>) = m.map { r -> r.joinToString("") { if (it) "1" else "0" } }

    @Test fun sizeIsSeventeenPlusFourTimesVersion() {
        assertEquals(450, link450.length)
        val cases = listOf(
            Triple("HELLO", Ecc.M, 1), Triple(ascii40, Ecc.M, 3), Triple(ascii40, Ecc.L, 3), Triple(arabic, Ecc.M, 5),
            Triple(arabic, Ecc.L, 4), Triple(link80, Ecc.Q, 7), Triple(link450, Ecc.M, 16), Triple(link450, Ecc.L, 14),
        )
        for ((text, ecc, version) in cases) {
            val m = QrCode.encode(text, ecc)
            assertEquals("$ecc ${text.take(12)}", 17 + 4 * version, m.size)
            assertTrue(m.all { it.size == m.size })
        }
    }

    @Test fun defaultLevelIsM() { assertEquals(rows(QrCode.encode(ascii40, Ecc.M)), rows(QrCode.encode(ascii40))) }

    @Test fun threeFinderPatternsInPlace() {
        for (text in listOf("HELLO", link80, link450)) {
            val m = QrCode.encode(text)
            val n = m.size
            for ((x0, y0) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                for (dy in -1..7) for (dx in -1..7) {
                    val x = x0 + dx
                    val y = y0 + dy
                    if (x !in 0 until n || y !in 0 until n) continue
                    val ring = maxOf(Math.abs(2 * dx - 6), Math.abs(2 * dy - 6)) / 2 // 0 centre .. 3 edge, 4 separator
                    assertEquals("finder at ($x0,$y0), module ($x,$y)", ring != 2 && ring != 4, m[y][x])
                }
            }
        }
    }

    @Test fun timingPatternsAlternate() {
        for (text in listOf("HELLO", arabic, link450)) {
            val m = QrCode.encode(text)
            for (i in 8..m.size - 9) {
                assertEquals("row 6, column $i", i % 2 == 0, m[6][i])
                assertEquals("column 6, row $i", i % 2 == 0, m[i][6])
            }
        }
    }

    @Test fun formatBitsCarryLevelAndMask() {
        val levelBits = mapOf(Ecc.L to 1, Ecc.M to 0, Ecc.Q to 3, Ecc.H to 2)
        for (ecc in Ecc.values()) for (mask in 0..7) {
            val m = QrCode.encode("HELLO", ecc, mask)
            val n = m.size
            val first = listOf(8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8, 7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8)
            val second = (0 until 8).map { n - 1 - it to 8 } + (8 until 15).map { 8 to n - 15 + it }
            fun read(cells: List<Pair<Int, Int>>) = cells.foldIndexed(0) { i, acc, (x, y) -> if (m[y][x]) acc or (1 shl i) else acc }
            val bits = read(first) xor 0x5412
            assertEquals("$ecc/$mask level", levelBits[ecc], bits ushr 13)
            assertEquals("$ecc/$mask mask", mask, (bits ushr 10) and 7)
            assertEquals("$ecc/$mask second copy", read(first), read(second))
            assertTrue("dark module", m[n - 8][8])
        }
    }

    @Test fun tooLongTextThrows() {
        assertEquals(177, QrCode.encode("A".repeat(2953), Ecc.L).size)
        assertEquals(177, QrCode.encode("A".repeat(2331), Ecc.M).size)
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("A".repeat(2954), Ecc.L) }
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("A".repeat(2332)) }
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("ب".repeat(1200)) } // 2400 bytes at M
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("HELLO", mask = 8) }
    }

    // Known answers made by python-qrcode 8.3 (byte mode, same version, level and mask) and checked
    // against Nayuki's qrcodegen; the same matrices decode with zxing-cpp, OpenCV and zbar.

    @Test fun helloAtLevelMWithMask2() { assertEquals(HELLO_M_MASK2, rows(QrCode.encode("HELLO", Ecc.M, 2))) }

    @Test fun linkAtLevelQWithMask5IsVersion7() { assertEquals(LINK80_Q_MASK5, rows(QrCode.encode(link80, Ecc.Q, 5))) }

    @Test fun automaticMaskIsTheOneTheReferencePicks() {
        assertEquals(rows(QrCode.encode("HELLO", Ecc.M, 4)), rows(QrCode.encode("HELLO", Ecc.M)))
        assertEquals(rows(QrCode.encode(link80, Ecc.Q, 2)), rows(QrCode.encode(link80, Ecc.Q)))
    }

    companion object {
        val HELLO_M_MASK2 = listOf(
            "111111100001001111111",
            "100000100010101000001",
            "101110101100001011101",
            "101110101010101011101",
            "101110101100101011101",
            "100000101111001000001",
            "111111101010101111111",
            "000000001100000000000",
            "101111100011001111100",
            "011011010111111001100",
            "001111101000101101110",
            "011010000111111001100",
            "010111111000100100101",
            "000000001010100101000",
            "111111100111010010110",
            "100000101010000111110",
            "101110101101010010110",
            "101110101101111101000",
            "101110101100101100100",
            "100000100111111011100",
            "111111101100100010110",
        )

        val LINK80_Q_MASK5 = listOf(
            "111111101000111100000000101110111100101111111",
            "100000101011110010100001000101010101001000001",
            "101110100001000111101101011010100101001011101",
            "101110100100001101010000100011110101101011101",
            "101110100110110010111111111000101011101011101",
            "100000100100100110001000100001011000001000001",
            "111111101010101010101010101010101010101111111",
            "000000000100010010001000100011100000100000000",
            "010000111100011011011111101000110001010000011",
            "100111010101001010010101101110100010101010100",
            "010111100110001000110111011101000010011101010",
            "011110010111100010110110100000111100100110111",
            "101011101111000100100111101010011110010110011",
            "011100010011101000110111010011111100100110100",
            "001100100111011010000000101100000001011100010",
            "001100011001100000110000001000100100101001111",
            "001011111010110000110001110001010010010000111",
            "101010011001101110000110100110111100100110101",
            "100011110011111110110010000000011000000111001",
            "110101010110111111111111100100100001010110100",
            "011111111110001111101111110101110011111111000",
            "010110001111000110111000101110101111100010100",
            "000010101101011000111010110101110110101011010",
            "000010001100100110001000101111111000100011110",
            "001011111110101110011111110110101101111111011",
            "000010000000100011100001010001110100000000111",
            "000001110011100001110101000001010100110101100",
            "000001001001101110101010001010101010001110100",
            "110110110110010110001010100001100110110101000",
            "010011011011100100001011000001101000000101100",
            "010111111110111001000101101011010001011111101",
            "011000000011100010111100101111111001111100101",
            "111110100010011001001010111100100000000111000",
            "100011001100001100101100000111100110110110110",
            "000010100000100110101111101100100110110001000",
            "011110001010111011100001101111100011001001111",
            "100110101000001111001111111111101101111111011",
            "000000001111111000101000111010101101100010111",
            "111111101111001011111010111101000010101011000",
            "100000100010000011101000111100110010100010101",
            "101110100110011000011111101101000010111111010",
            "101110100000100100010110100001111100101110110",
            "101110100110011000111101101111011100110011001",
            "100000101100101000001000110001011100000101100",
            "111111100111111001010000010010000100101100110",
        )
    }
}
