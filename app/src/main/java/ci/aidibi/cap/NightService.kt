package ci.aidibi.cap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime

/** Where «قبل النوم» stands, for its screen. Written on the main thread. */
object NightState {
    enum class Phase { IDLE, PREPARING, PLAYING, FAILED }

    var phase = Phase.IDLE
    var done = 0
    var total = 0
    /** When the sound ends, as [SystemClock.elapsedRealtime]. */
    var until = 0L
    /** Why it failed, or a remark while it plays; "" when there is nothing to say. */
    var message = ""
}

/**
 * «قبل النوم»: a calm voice that goes on with the screen off, round and round, for the time he chose, fading over
 * the last minute. The voice is recorded once by Gemini and kept, so another night costs nothing; without a
 * network the last recording made is played. A call pauses it, and headphones pulled out stop it (the phone must
 * not speak aloud in a sleeping house). It adds no practice minutes.
 */
class NightService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var awake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var noisy: BroadcastReceiver? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action != ACTION_START) {
            finish()
            return START_NOT_STICKY
        }
        val minutes = i.getIntExtra(EXTRA_MINUTES, 30)
        val pick = NightPick.values().firstOrNull { it.name == i.getStringExtra(EXTRA_PICK) } ?: NightPick.TODAY
        quiet()
        NightState.phase = NightState.Phase.PREPARING
        NightState.done = 0
        NightState.total = 0
        NightState.message = ""
        foreground(Txt.NIGHT_PREPARING)
        // The recording is made with the screen off too.
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cap:night").apply { acquire(PREPARE_MAX_MS) }
        val mine = ++run
        Thread { prepare(mine, pick, minutes) }.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        run++
        quiet()
        over()
        super.onDestroy()
    }

    // the recording, off the main thread

    private fun prepare(mine: Int, pick: NightPick, minutes: Int) {
        val file = File(File(filesDir, "night"), pick.name.lowercase() + ".wav")
        var remark = ""
        try {
            make(mine, pick, file)
        } catch (e: Dropped) {
            return
        } catch (e: Exception) {
            val why = when (e) {
                is Offline -> Txt.OFFLINE
                is ApiError -> e.userMessageAr
                else -> Txt.UNEXPECTED
            }
            if (!file.isFile) {
                main.post { if (mine == run) fail(why) }
                return
            }
            remark = why + "\n" + Txt.NIGHT_OLD
        }
        main.post { if (mine == run) play(file, minutes, remark) }
    }

    private class Dropped : Exception()

    /** Puts tonight's sound together in [file], recording only what was never recorded. */
    private fun make(mine: Int, pick: NightPick, file: File) {
        val bundle = Content.fromAssets(this)
        val today = LocalDate.now()
        val db = Db(this)
        val pieces = try {
            val taken = db.days(minOf(Prefs.firstDay(this), today), today).filter { StepKind.LESSON.name in it.doneSteps && it.lessonId > 0 }.map { it.lessonId }
            val lessons = NightPlan.lessons(taken, pick).mapNotNull { bundle.lesson(it) }
            // After midnight the day just lived is still «today».
            val lived = if (LocalTime.now().hour < 5) today.minusDays(1) else today
            val own = db.allChunks(bundle).filter { it.id.startsWith("mj-$lived-") }.map { Phrase(it.fr, it.ar) }
            NightPlan.pieces(lessons, own)
        } finally {
            db.close()
        }
        if (pieces.isEmpty()) throw ApiError(Txt.NIGHT_NOTHING)
        // The same words as the file already holds: nothing to do.
        val words = File(file.path + ".txt")
        val text = pieces.joinToString("\n---\n")
        if (file.isFile && words.isFile && words.readText() == text) return
        val cache = VoiceCache(this)
        val gemini = Prefs.gemini(this)
        main.post { if (mine == run) NightState.total = pieces.size }
        pieces.forEachIndexed { n, p ->
            if (mine != run) throw Dropped()
            val key = KEY + p
            if (!cache.has(key)) {
                val sound = record(gemini ?: throw ApiError(Txt.NIGHT_NEED_GEMINI), p, mine)
                if (sound != null) cache.save(key, sound.first, sound.second)
            }
            main.post { if (mine == run) NightState.done = n + 1 }
        }
        // A piece the voice would not say is left out tonight, and asked for again another night.
        val said = pieces.filter { cache.has(KEY + it) }
        if (said.isEmpty()) throw ApiError(Txt.GEMINI_NO_AUDIO)
        if (mine != run) throw Dropped()
        gemini?.let { Prefs.saveModels(this, it) }
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part$mine")
        WavFile(part).use { out ->
            for (p in said) {
                val (pcm, rate) = cache.load(KEY + p) ?: throw IOException("a piece is missing")
                out.add(pcm, rate)
                out.silence(NightPlan.PAUSE_MS)
            }
            out.silence(NightPlan.LOOP_PAUSE_MS)
        }
        words.delete()
        if (!part.renameTo(file)) throw IOException("rename failed")
        if (said.size == pieces.size) words.writeText(text)
    }

    /**
     * One piece in the night voice; when Gemini asks to slow down, it waits and asks again. Null when it gives no
     * sound for these words, twice.
     */
    private fun record(g: Gemini, text: String, mine: Int): Pair<ShortArray, Int>? {
        var left = 4
        var silent = 0
        while (true) {
            try {
                return g.speak(text, patient = true, style = STYLE)
            } catch (e: ApiError) {
                if (e.userMessageAr == Txt.GEMINI_NO_AUDIO) {
                    if (++silent == 2) return null
                    continue
                }
                if (e.userMessageAr != Txt.GEMINI_QUOTA || --left == 0) throw e
                Thread.sleep(QUOTA_WAIT_MS)
                if (mine != run) throw Dropped()
            }
        }
    }

    // the sound, on the main thread

    private fun play(file: File, minutes: Int, remark: String) {
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(attributes)
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK) // it goes on with the screen off
            p.setDataSource(file.path)
            p.isLooping = true
            p.prepare()
        } catch (e: Exception) {
            p.release()
            file.delete() // broken: made again next time, from the pieces kept
            fail(Txt.UNEXPECTED)
            return
        }
        p.setOnErrorListener { _, _, _ ->
            fail(Txt.UNEXPECTED)
            true
        }
        player = p
        if (!askFocus()) {
            fail(Txt.NIGHT_BUSY)
            return
        }
        listenForHeadphones()
        NightState.phase = NightState.Phase.PLAYING
        NightState.message = remark
        NightState.until = SystemClock.elapsedRealtime() + minutes * 60_000L
        p.start()
        release(awake) // the player keeps the phone awake for itself
        awake = null
        foreground(Txt.nightFor(minutes))
        main.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            val left = NightState.until - SystemClock.elapsedRealtime()
            if (left <= 0) {
                finish()
                return
            }
            val v = NightPlan.volume(left)
            p.setVolume(v, v)
            main.postDelayed(this, if (left < NightPlan.FADE_MS) 500L else minOf(5_000L, left - NightPlan.FADE_MS + 1))
        }
    }

    private val attributes: AudioAttributes
        get() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    private fun askFocus(): Boolean {
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> finish()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.let { if (it.isPlaying) it.pause() }
                    AudioManager.AUDIOFOCUS_GAIN -> player?.start()
                }
            }, main)
            .build()
        focus = r
        return getSystemService(AudioManager::class.java).requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun listenForHeadphones() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = finish()
        }
        registerReceiver(r, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        noisy = r
    }

    // the end

    private fun fail(why: String) {
        NightState.phase = NightState.Phase.FAILED
        NightState.message = why
        finish()
    }

    private fun finish() {
        run++
        quiet()
        over()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** The screen goes back to its start; only the reason of a failure stays on it. */
    private fun over() {
        if (NightState.phase == NightState.Phase.FAILED) return
        NightState.phase = NightState.Phase.IDLE
        NightState.message = ""
    }

    /** Lets go of the sound and of everything held for it. */
    private fun quiet() {
        main.removeCallbacks(tick)
        player?.release()
        player = null
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
        noisy?.let { unregisterReceiver(it) }
        noisy = null
        release(awake)
        awake = null
    }

    private fun release(w: PowerManager.WakeLock?) {
        if (w != null && w.isHeld) w.release()
    }

    private fun foreground(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, Txt.NIGHT, NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 10, Intent(this, NightActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 11, Intent(this, NightService::class.java).setAction(ACTION_STOP), flags)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setColor(getColor(R.color.accent))
            .setContentTitle(Txt.NIGHT)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_moon), Txt.STOP_PLAY, stop).build())
            .build()
        startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    companion object {
        /** The newest start, counted for the app's whole life; an older preparation is dropped. */
        @Volatile private var run = 0

        private const val ACTION_START = "ci.aidibi.cap.NIGHT"
        private const val ACTION_STOP = "ci.aidibi.cap.NIGHT_STOP"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_PICK = "pick"
        private const val CHANNEL = "night"
        private const val NOTE_ID = 20
        /** Sets the night's recordings apart from the ordinary voice of the same words. */
        private const val KEY = "night\u0001"
        private const val PREPARE_MAX_MS = 15 * 60_000L
        private const val QUOTA_WAIT_MS = 20_000L
        private const val STYLE = "very calm, slow and soft, like a teacher telling a bedtime story; a long pause after every sentence; " +
            "Arabic in Modern Standard Arabic, French slowly in standard French"

        fun start(ctx: Context, pick: NightPick, minutes: Int) {
            ctx.startForegroundService(Intent(ctx, NightService::class.java).setAction(ACTION_START).putExtra(EXTRA_PICK, pick.name).putExtra(EXTRA_MINUTES, minutes))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, NightService::class.java))
        }
    }
}
