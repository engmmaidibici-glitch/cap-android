package ci.aidibi.cap

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Hold-to-talk recording: 16 kHz, mono, PCM16. Call [start] and [stop] from one thread.
 * The screen asks for RECORD_AUDIO; without it (or with no usable microphone) [start] does
 * nothing and [stop] returns an empty array.
 */
class Recorder {
    private var session: Session? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (session != null) return
        var record: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return
            record = AudioRecord(
                MediaRecorder.AudioSource.MIC, Wav.RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, Wav.RATE * 2) // room for 1 s
            )
            if (record.state == AudioRecord.STATE_INITIALIZED) record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                record.release()
                return
            }
            session = Session(record).also { it.thread.start() }
        } catch (e: RuntimeException) { // SecurityException, IllegalArgumentException, IllegalStateException
            record?.release()
        }
    }

    fun stop(): ShortArray {
        val s = session ?: return ShortArray(0)
        session = null
        s.running = false
        // The read in progress ends within one chunk (50 ms), so the last words are kept.
        s.thread.join(300)
        try {
            s.record.stop() // also unblocks a read that is stuck
        } catch (e: IllegalStateException) {
            // already stopped by the system
        }
        s.thread.join()
        s.record.release()
        return s.samples()
    }

    private class Session(val record: AudioRecord) {
        @Volatile var running = true
        private val chunks = ArrayList<ShortArray>()
        private var total = 0
        val thread = Thread({ read() }, "cap-recorder")

        private fun read() {
            val buf = ShortArray(Wav.RATE / 20)
            while (running && total < MAX_SAMPLES) {
                val n = record.read(buf, 0, buf.size)
                if (n <= 0) break
                val keep = minOf(n, MAX_SAMPLES - total)
                chunks.add(buf.copyOf(keep))
                total += keep
            }
        }

        /** Only after [thread] has ended. */
        fun samples(): ShortArray {
            val all = ShortArray(total)
            var at = 0
            for (c in chunks) {
                c.copyInto(all, at)
                at += c.size
            }
            return all
        }
    }

    private companion object {
        const val MAX_SAMPLES = Wav.RATE * 60 * 5
    }
}
