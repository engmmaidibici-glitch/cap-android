package ci.aidibi.cap

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Audio maths on PCM16 mono samples. Silence is judged over 20 ms windows: a window is speech
 * when its loudest sample reaches the threshold. A shorter last window counts the same way.
 */
object Wav {
    const val RATE = 16000
    private const val THRESHOLD = 500
    private const val MIN_SPEECH_SEC = 0.7
    private const val MIN_LOUD_SEC = 0.3

    /** A WAV file (44-byte header, PCM, mono, 16-bit, little-endian) holding the samples. */
    fun wrap(pcm: ShortArray, rate: Int = RATE): ByteArray {
        val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put(header(pcm.size * 2L, rate))
        for (s in pcm) b.putShort(s)
        return b.array()
    }

    /** The 44 bytes before [data] bytes of samples. */
    fun header(data: Long, rate: Int): ByteArray {
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt((36 + data).toInt()).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16)
            .putShort(1)          // PCM
            .putShort(1)          // mono
            .putInt(rate)
            .putInt(rate * 2)     // bytes per second
            .putShort(2)          // bytes per sample frame
            .putShort(16)         // bits per sample
        b.put("data".toByteArray()).putInt(data.toInt())
        return b.array()
    }

    /** The same sound at another rate, by straight lines between the samples. */
    fun resample(pcm: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || pcm.isEmpty()) return pcm
        val n = (pcm.size.toLong() * to / from).toInt()
        return ShortArray(n) { i ->
            val x = i.toDouble() * from / to
            val a = minOf(x.toInt(), pcm.size - 1)
            val b = minOf(a + 1, pcm.size - 1)
            (pcm[a] + (pcm[b] - pcm[a]) * (x - a)).toInt().toShort()
        }
    }

    /** The samples of a file made by [wrap] (its 44-byte header skipped); none when there is nothing after the header. */
    fun unwrap(wav: ByteArray): ShortArray {
        if (wav.size <= 44) return ShortArray(0)
        val out = ShortArray((wav.size - 44) / 2)
        ByteBuffer.wrap(wav, 44, out.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    fun seconds(pcm: ShortArray, rate: Int = RATE): Double = pcm.size.toDouble() / rate

    /**
     * At least 0.7 s between the first and the last sound, of which at least 0.3 s in windows with
     * sound: a tap, a silent recording or two button clicks far apart are not.
     */
    fun isUsable(pcm: ShortArray, rate: Int = RATE): Boolean =
        seconds(trim(pcm, rate), rate) >= MIN_SPEECH_SEC && loudSeconds(pcm, rate) >= MIN_LOUD_SEC

    /** Number of speech windows times the window length. */
    private fun loudSeconds(pcm: ShortArray, rate: Int): Double {
        val window = window(rate)
        val loud = (pcm.indices step window).count { isSpeech(pcm, it, minOf(it + window, pcm.size), THRESHOLD) }
        return (loud * window).toDouble() / rate
    }

    /** Silences of at least [minGapSec] with speech on both sides. */
    fun pauses(pcm: ShortArray, rate: Int = RATE, minGapSec: Double = 1.0, threshold: Int = THRESHOLD): Int {
        var count = 0
        var spoken = false
        var silent = 0
        val window = window(rate)
        for (from in pcm.indices step window) {
            val to = minOf(from + window, pcm.size)
            if (isSpeech(pcm, from, to, threshold)) {
                if (spoken && silent > 0 && silent >= minGapSec * rate) count++
                spoken = true
                silent = 0
            } else {
                silent += to - from
            }
        }
        return count
    }

    /** The samples without the silence before the first sound and after the last one. */
    fun trim(pcm: ShortArray, rate: Int = RATE, threshold: Int = THRESHOLD): ShortArray {
        var start = -1
        var end = 0
        val window = window(rate)
        for (from in pcm.indices step window) {
            val to = minOf(from + window, pcm.size)
            if (isSpeech(pcm, from, to, threshold)) {
                if (start < 0) start = from
                end = to
            }
        }
        return if (start < 0) ShortArray(0) else pcm.copyOfRange(start, end)
    }

    private fun window(rate: Int) = maxOf(1, rate / 50)

    private fun isSpeech(pcm: ShortArray, from: Int, to: Int, threshold: Int): Boolean {
        for (i in from until to) if (abs(pcm[i].toInt()) >= threshold) return true
        return false
    }
}

/**
 * Writes a long PCM16 mono WAV piece by piece, so an hour's sound never sits in memory. The rate is that of the
 * first piece; a piece at another rate is brought to it. The sizes in the header are filled in when it closes.
 */
class WavFile(file: java.io.File) : java.io.Closeable {
    private val out = java.io.RandomAccessFile(file, "rw").apply {
        setLength(0)
        write(ByteArray(HEADER))
    }
    private var rate = 0
    private var bytes = 0L

    fun add(pcm: ShortArray, at: Int) {
        if (rate == 0) rate = at
        val p = if (at == rate) pcm else Wav.resample(pcm, at, rate)
        val b = java.nio.ByteBuffer.allocate(p.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.asShortBuffer().put(p)
        out.write(b.array())
        bytes += b.capacity()
    }

    fun silence(ms: Int) {
        val n = (rate.toLong() * ms / 1000L).toInt() * 2
        out.write(ByteArray(n))
        bytes += n
    }

    override fun close() {
        out.use {
            it.seek(0)
            it.write(Wav.header(bytes, if (rate == 0) Wav.RATE else rate))
        }
    }

    private companion object {
        const val HEADER = 44
    }
}
