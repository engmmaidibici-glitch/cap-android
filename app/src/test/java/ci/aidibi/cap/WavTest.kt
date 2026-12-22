package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WavTest {
    private fun tone(sec: Double, amp: Int = 4000) = ShortArray((sec * 16000).toInt()) { (amp * Math.sin(it / 8.0)).toInt().toShort() }
    private fun silence(sec: Double) = ShortArray((sec * 16000).toInt())
    @Test fun headerIsWav16kMono() { val b = Wav.wrap(tone(1.0)); assertEquals("RIFF", String(b, 0, 4)); assertEquals(44 + 32000, b.size) }
    @Test fun tooShortOrSilentIsNotUsable() { assertFalse(Wav.isUsable(tone(0.5))); assertFalse(Wav.isUsable(silence(3.0))); assertTrue(Wav.isUsable(tone(1.0))) }
    @Test fun countsInnerPausesOnly() { assertEquals(2, Wav.pauses(silence(2.0) + tone(1.0) + silence(1.5) + tone(1.0) + silence(1.2) + tone(0.5) + silence(3.0))) }
    @Test fun trimDropsEdges() { assertEquals(1.0, Wav.seconds(Wav.trim(silence(1.0) + tone(1.0) + silence(1.0))), 0.05) }
    @Test fun shortToneInsideSilenceIsNotUsable() { assertFalse(Wav.isUsable(silence(1.0) + tone(0.3) + silence(0.7))) }
    @Test fun twoClicksAreNotUsable() { assertFalse(Wav.isUsable(silence(1.0) + tone(0.02) + silence(1.0) + tone(0.02) + silence(1.0))) }
    @Test fun unwrapReadsBackWhatWrapWrote() {
        val pcm = shortArrayOf(0, 1, -1, 0x0102, Short.MAX_VALUE, Short.MIN_VALUE) + tone(0.1)
        assertTrue(pcm.contentEquals(Wav.unwrap(Wav.wrap(pcm))))
        assertEquals(0, Wav.unwrap(Wav.wrap(ShortArray(0))).size) // header only
        assertEquals(0, Wav.unwrap(ByteArray(10)).size)            // not even a header
        assertEquals(1, Wav.unwrap(Wav.wrap(shortArrayOf(7)) + byteArrayOf(5)).size) // a stray last byte is dropped
    }

    @Test fun headerFieldsAndSamplesAreLittleEndian() {
        val b = Wav.wrap(shortArrayOf(0x0102, -2), 8000)
        val h = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("WAVE", String(b, 8, 4)); assertEquals("fmt ", String(b, 12, 4)); assertEquals("data", String(b, 36, 4))
        assertEquals(40, h.getInt(4)); assertEquals(16, h.getInt(16))
        assertEquals(1, h.getShort(20).toInt()); assertEquals(1, h.getShort(22).toInt())
        assertEquals(8000, h.getInt(24)); assertEquals(16000, h.getInt(28))
        assertEquals(2, h.getShort(32).toInt()); assertEquals(16, h.getShort(34).toInt())
        assertEquals(4, h.getInt(40))
        assertEquals(listOf(0x02, 0x01, 0xFE, 0xFF), b.drop(44).map { it.toInt() and 0xFF })
    }
}
