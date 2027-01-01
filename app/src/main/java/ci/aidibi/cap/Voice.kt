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
 * phone's voice speaks instead, soon. R64: Gemini's voice can misread (a word left out or replaced), so
 * what it says is heard back by Gemini's ears and compared with the text ([ReadCheck]) before it is
 * saved; misread, it is asked again once, then the phone's voice, which reads exactly, says that
 * sentence from then on. A voice saved before R64 is checked once, the first time it is played.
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
                saved(fr) ?: fetch(fr)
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

    /** The saved voice; one saved before R64 is checked first, and dropped when it misread the sentence. */
    private fun saved(fr: String): Pair<ShortArray, Int>? {
        val c = cache.loadChecked(fr) ?: return null
        if (c.checked) return c.pcm to c.rate
        val g = gemini ?: return c.pcm to c.rate
        return when (Reading.check(g, fr, c.pcm, c.rate, quick = true)) {
            true -> {
                keep { cache.markChecked(fr) }
                c.pcm to c.rate
            }
            false -> {
                keep { cache.delete(fr) }
                null
            }
            null -> c.pcm to c.rate // not checked now (network): played, and checked another time
        }
    }

    /** A new voice from Gemini, checked (R64); null when the phone's voice must say it. */
    private fun fetch(fr: String): Pair<ShortArray, Int>? {
        val g = gemini ?: return null
        if (cache.phoneOnly(fr)) return null
        return Reading.fetch(g, fr, cache, quick = true)
    }

    /** A full disk must not silence what has already arrived. */
    private fun keep(write: () -> Unit) {
        try {
            write()
        } catch (e: IOException) {
            // the voice is checked again next time
        }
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

/** A saved voice; [checked]: heard back and found to say the text (R64). */
class Cached(val pcm: ShortArray, val rate: Int, val checked: Boolean)

/**
 * The saved Gemini voices: filesDir/voice/<SHA-1 of the French>_<rate>.pcm, written aside and renamed; a voice
 * checked against its text (R64) ends in «_ok.pcm», and «<SHA-1>_phone.mark» says the phone's voice reads it.
 */
class VoiceCache(ctx: Context) {
    private val dir = File(ctx.applicationContext.filesDir, "voice")

    fun has(fr: String): Boolean = file(fr) != null

    fun load(fr: String): Pair<ShortArray, Int>? = loadChecked(fr)?.let { it.pcm to it.rate }

    fun loadChecked(fr: String): Cached? {
        val file = file(fr) ?: return null
        val checked = file.name.endsWith(OK)
        val rate = file.name.removePrefix(sha1(fr) + "_").removeSuffix(".pcm").removeSuffix("_ok").toIntOrNull() ?: return null
        val bytes = file.readBytes()
        val pcm = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
        return if (pcm.isEmpty()) null else Cached(pcm, rate, checked)
    }

    /** Writes aside and renames, so a half-written file is never played. [checked]: heard back and right (R64). */
    fun save(fr: String, pcm: ShortArray, rate: Int, checked: Boolean = false) {
        dir.mkdirs()
        val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(pcm)
        val part = File.createTempFile("new", ".part", dir)
        try {
            part.writeBytes(bytes.array())
            if (checked) delete(fr) // the voice it replaces, checked or not
            part.renameTo(File(dir, "${sha1(fr)}_$rate" + if (checked) OK else ".pcm"))
        } finally {
            part.delete() // nothing left to delete after a successful rename
        }
    }

    /** A voice saved before R64, now heard back and found right. */
    fun markChecked(fr: String) {
        val f = file(fr) ?: return
        if (!f.name.endsWith(OK)) f.renameTo(File(dir, f.name.removeSuffix(".pcm") + OK))
    }

    /** Every saved voice of [fr]: it misread the sentence. */
    fun delete(fr: String) {
        val prefix = sha1(fr) + "_"
        dir.listFiles()?.filter { it.name.startsWith(prefix) && it.name.endsWith(".pcm") }?.forEach { it.delete() }
    }

    /** Gemini misread [fr] twice: the phone's voice says it from now on (R64). */
    fun markPhone(fr: String) {
        dir.mkdirs()
        File(dir, sha1(fr) + PHONE).writeText("")
    }

    fun phoneOnly(fr: String): Boolean = File(dir, sha1(fr) + PHONE).isFile

    /** A checked voice first, when an older one is still there. */
    private fun file(fr: String): File? {
        val prefix = sha1(fr) + "_"
        val all = dir.listFiles()?.filter { it.name.startsWith(prefix) && it.name.endsWith(".pcm") }.orEmpty()
        return all.firstOrNull { it.name.endsWith(OK) } ?: all.firstOrNull()
    }

    private companion object {
        const val OK = "_ok.pcm"
        const val PHONE = "_phone.mark"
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
                    if (cache.phoneOnly(t)) continue
                    val old = cache.loadChecked(t)
                    if (old?.checked == true) continue
                    // R64: a voice saved before the check is heard back first; only a misread one is asked again.
                    if (old != null) {
                        when (Reading.check(g, t, old.pcm, old.rate, quick = false)) {
                            true -> { cache.markChecked(t); continue }
                            false -> cache.delete(t)
                            null -> break
                        }
                    }
                    try {
                        Reading.fetch(g, t, cache, quick = false)
                    } catch (e: Exception) {
                        break
                    }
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

/**
 * R64: Gemini's voice, heard back by Gemini's ears. Blocking calls: run them off the main thread.
 */
object Reading {
    /** How many times Gemini is asked to read a sentence before the phone's voice takes it. */
    const val TRIES = 2

    /** True: it said the text; false: it misread it; null: it could not be checked (network, quota). */
    fun check(g: Gemini, fr: String, pcm: ShortArray, rate: Int, quick: Boolean): Boolean? = try {
        ReadCheck.matches(fr, g.listen(Wav.wrap(pcm, rate), quick).text)
    } catch (e: Exception) {
        null
    }

    /**
     * A new voice for [fr], saved once checked. Not checked (network): it is played but not saved, and checked
     * another time. Misread [TRIES] times: the phone's voice says it from now on, and null is returned. Throws
     * when Gemini gives no voice at all.
     */
    fun fetch(g: Gemini, fr: String, cache: VoiceCache, quick: Boolean): Pair<ShortArray, Int>? {
        repeat(TRIES) {
            val sound = g.speak(fr, patient = !quick)
            when (check(g, fr, sound.first, sound.second, quick)) {
                true -> {
                    try {
                        cache.save(fr, sound.first, sound.second, checked = true)
                    } catch (e: IOException) {
                        // a full disk must not silence what has already arrived
                    }
                    return sound
                }
                null -> return sound
                false -> {} // misread: asked once more
            }
        }
        try {
            cache.markPhone(fr)
        } catch (e: IOException) {
            // asked again next time
        }
        return null
    }
}
