package ci.aidibi.cap

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Says French aloud: the saved Gemini audio, else a new one from Gemini (then saved), else the
 * phone's own French voice. Call from the main thread; `started` runs there when the sound really
 * starts and `done` when it ends or cannot be made, never after [stop], [release] or a newer [say].
 * A Gemini voice that is not saved yet is asked for with short timeouts (R52): on a weak network the
 * phone's voice speaks instead, soon.
 */
class Voice(ctx: Context, private val gemini: Gemini?) {
    private val app = ctx.applicationContext
    private val cache = VoiceCache(app)
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newCachedThreadPool()
    private val player = Player(app)

    private var turn = 0 // the newest say(); older ones are dropped
    private var released = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var waiting: (() -> Unit)? = null // speech asked for while the engine starts
    private var spokenStart: (() -> Unit)? = null
    private var spokenDone: (() -> Unit)? = null

    fun say(fr: String, speed: Float = 1f, started: () -> Unit = {}, done: () -> Unit = {}) {
        if (released) return
        stop()
        val mine = turn
        if (fr.isBlank()) {
            main.post { if (mine == turn) done() }
            return
        }
        work.execute {
            val sound = try {
                cache.load(fr) ?: fetch(fr)
            } catch (e: Exception) {
                null // offline, too slow, refused, or an unreadable answer: the phone's voice takes over
            }
            main.post {
                if (mine != turn) return@post
                if (sound != null) {
                    if (player.play(sound.first, sound.second, speed, done)) started()
                } else {
                    fallback(fr, speed, mine, started, done)
                }
            }
        }
    }

    fun stop() {
        turn++
        waiting = null
        spokenStart = null
        spokenDone = null
        player.stop()
        tts?.stop()
    }

    fun release() {
        stop()
        released = true
        tts?.shutdown()
        tts = null
        ttsReady = false
        work.shutdown()
    }

    private fun fetch(fr: String): Pair<ShortArray, Int>? {
        val sound = gemini?.speak(fr) ?: return null
        try {
            cache.save(fr, sound.first, sound.second)
        } catch (e: IOException) {
            // a full disk must not silence what has already arrived
        }
        return sound
    }

    private fun fallback(fr: String, speed: Float, mine: Int, started: () -> Unit, done: () -> Unit) {
        val speech = {
            val engine = tts
            spokenStart = started
            spokenDone = done
            engine?.setSpeechRate(speed)
            if (engine == null || engine.speak(fr, TextToSpeech.QUEUE_FLUSH, null, mine.toString()) != TextToSpeech.SUCCESS) {
                finish(mine)
            }
        }
        if (ttsReady) {
            speech()
            return
        }
        waiting = speech
        // The answer is posted, so that [tts] is set when it is handled.
        if (tts == null) tts = TextToSpeech(app) { status -> main.post { ready(status) } }
    }

    private fun ready(status: Int) {
        val engine = tts ?: return // released meanwhile
        val french = status == TextToSpeech.SUCCESS &&
            engine.setLanguage(Locale.FRENCH) >= TextToSpeech.LANG_AVAILABLE
        val speech = waiting
        waiting = null
        if (french) {
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = began(id)
                override fun onDone(id: String?) = ended(id)

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = ended(id)
            })
            ttsReady = true
            speech?.invoke()
        } else {
            // No engine or no French voice: give up quietly, and try again next time.
            engine.shutdown()
            tts = null
            speech?.invoke() // with no engine this only calls done
        }
    }

    /** Called by the engine on its own thread when the phone's voice starts speaking. */
    private fun began(id: String?) {
        val mine = id?.toIntOrNull() ?: return
        main.post {
            if (mine != turn) return@post
            val start = spokenStart
            spokenStart = null
            start?.invoke()
        }
    }

    /** Called by the engine on its own thread. */
    private fun ended(id: String?) {
        val mine = id?.toIntOrNull() ?: return
        main.post { finish(mine) }
    }

    private fun finish(mine: Int) {
        if (mine != turn) return
        spokenStart = null
        val done = spokenDone
        spokenDone = null
        done?.invoke()
    }
}

/** The saved Gemini voices: filesDir/voice/<SHA-1 of the French>_<rate>.pcm, written aside and renamed. */
class VoiceCache(ctx: Context) {
    private val dir = File(ctx.applicationContext.filesDir, "voice")

    fun has(fr: String): Boolean = file(fr) != null

    fun load(fr: String): Pair<ShortArray, Int>? {
        val file = file(fr) ?: return null
        val rate = file.name.removePrefix(sha1(fr) + "_").removeSuffix(".pcm").toIntOrNull() ?: return null
        val bytes = file.readBytes()
        val pcm = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
        return if (pcm.isEmpty()) null else pcm to rate
    }

    /** Writes aside and renames, so a half-written file is never played. */
    fun save(fr: String, pcm: ShortArray, rate: Int) {
        dir.mkdirs()
        val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(pcm)
        val part = File.createTempFile("new", ".part", dir)
        try {
            part.writeBytes(bytes.array())
            part.renameTo(File(dir, "${sha1(fr)}_$rate.pcm"))
        } finally {
            part.delete() // nothing left to delete after a successful rename
        }
    }

    private fun file(fr: String): File? {
        val prefix = sha1(fr) + "_"
        return dir.listFiles()?.firstOrNull { it.name.startsWith(prefix) && it.name.endsWith(".pcm") }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(Locale.ROOT, it) }
}

/**
 * R52: when the home opens with a Gemini key, the day's French (the lesson's template and examples, the twelve
 * listening sentences) is voiced ahead of time, one sentence at a time, into the cache only, so it plays at
 * once later on a weak network. It stops at the first failure (no network, a key or quota problem) and tries
 * again the next time the home opens; one run at a time.
 */
object Prefetch {
    private var running = false

    fun run(ctx: Context, texts: List<String>) {
        val app = ctx.applicationContext
        val g = Prefs.gemini(app) ?: return
        val todo = texts.filter { it.isNotBlank() }.distinct()
        if (todo.isEmpty()) return
        synchronized(this) {
            if (running) return
            running = true
        }
        Thread {
            try {
                val cache = VoiceCache(app)
                for (t in todo) {
                    if (cache.has(t)) continue
                    val sound = try {
                        g.speak(t, patient = true)
                    } catch (e: Exception) {
                        break
                    }
                    cache.save(t, sound.first, sound.second)
                }
                Prefs.saveModels(app, g)
            } catch (e: Exception) {
                // a full disk or a broken answer: the voice is fetched when he taps, as before
            } finally {
                synchronized(this) { running = false }
            }
        }.start()
    }
}
