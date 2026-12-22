package ci.aidibi.cap

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.SystemClock

/**
 * Plays one PCM16 mono buffer at a time; a speed below 1 keeps the pitch. Call from the main
 * thread. `done` runs on the main thread when the sound ends (or cannot be played), never after
 * [stop] or after another [play] has replaced it.
 */
class Player(ctx: Context) {
    private val main = Handler(ctx.mainLooper)
    private var track: AudioTrack? = null
    private var pending: Runnable? = null

    /** True when the sound has started; false when it could not (then `done` follows at once). */
    fun play(pcm: ShortArray, rate: Int, speed: Float = 1f, done: () -> Unit = {}): Boolean {
        stop()
        val started = if (pcm.isEmpty()) null else start(pcm, rate, speed)
        if (started == null) {
            post(0) { pending = null; done() }
            return false
        }
        track = started
        watch(started, pcm.size, (pcm.size * 1000L / (rate * speed)).toLong(), done)
        return true
    }

    fun stop() {
        pending?.let { main.removeCallbacks(it) }
        pending = null
        track?.let {
            try {
                it.stop()
            } catch (e: IllegalStateException) {
                // never started
            }
            it.release()
        }
        track = null
    }

    private fun start(pcm: ShortArray, rate: Int, speed: Float): AudioTrack? {
        var t: AudioTrack? = null
        return try {
            t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            check(t.write(pcm, 0, pcm.size) == pcm.size)
            if (speed != 1f) t.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
            t.play()
            t
        } catch (e: RuntimeException) {
            t?.release()
            null
        }
    }

    /**
     * Polls the playback position. When slowed down, the position can stop a little short of the
     * last frame, so a position that no longer moves after the expected time also counts as the end.
     */
    private fun watch(t: AudioTrack, frames: Int, expectedMs: Long, done: () -> Unit) {
        val begin = SystemClock.elapsedRealtime()
        var last = 0
        var movedAt = begin
        lateinit var tick: Runnable
        tick = Runnable {
            val now = SystemClock.elapsedRealtime()
            val head = t.playbackHeadPosition
            if (head != last) {
                last = head
                movedAt = now
            }
            val late = now - begin - expectedMs
            if (head >= frames || (late >= 0 && now - movedAt >= 300) || late >= 3000) {
                stop()
                done()
            } else {
                main.postDelayed(tick, 30)
            }
        }
        pending = tick
        main.postDelayed(tick, 30)
    }

    private fun post(delayMs: Long, block: () -> Unit) {
        val r = Runnable { block() }
        pending = r
        main.postDelayed(r, delayMs)
    }
}
