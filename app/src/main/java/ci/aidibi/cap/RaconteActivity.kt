package ci.aidibi.cap

import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.IOException

/**
 * The long recordings (R34): «احكِ يومك» (RACONTE) and «اختبار الأحد» (SUNDAY_TEST). One tap starts the recording,
 * another ends it, under a timer (target 2:00 or 3:00); leaving the screen ends it and keeps it.
 *
 * The story: a recording with a minute of speech does the step, even offline. Gemini writes what it heard,
 * which is saved at once (R58: kept for the weekly report and for a retry if Claude fails and he leaves), Claude
 * gives «النسخة الأفضل» and at most 3 corrections (its doubts are kept for the weekly «للتحقق»), and the better
 * version is saved for tomorrow's Mon jour. On a Sunday each of them goes out to the report at once.
 *
 * The test: the examiner's opening, then the recording, kept as filesDir/tests/<date>.wav with its row in
 * `tests` (the longest of the day wins); two minutes of speech do the day's conversation. Gemini's transcript
 * gives the word count and is kept as the session's turn, for the weekly review. A failed call keeps the
 * recording for «إعادة المحاولة» / «أعد الإرسال».
 */
class RaconteActivity : PracticeActivity() {
    private var test = false
    private lateinit var examiner: Scenario
    private var target = TalkModel.RACONTE_TARGET_SEC
    private var longest = 0.0 // seconds of speech of the longest story recorded here
    private var lastSec = 0
    private var doneToday = false
    private var sessionId = 0L // the story's, once Claude answered

    private var jobs = 0
    private var running: Job? = null
    private var runningSince = 0L
    private var failed: Job? = null

    private lateinit var scroll: ScrollView
    private lateinit var result: LinearLayout
    private lateinit var pending: LinearLayout
    private lateinit var timer: TextView
    private lateinit var rec: TextView
    private lateinit var status: TextView
    private lateinit var finishButton: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!alive) return
            timer.text = timerText()
            if (recordingSeconds() >= TalkModel.MAX_RECORDING_SEC) stopTapRecording() // the recorder keeps five minutes
            ticker.postDelayed(this, 500L)
        }
    }

    /** One step that goes over the network. [sec]: seconds of speech; [pauses]: long silences. */
    private sealed class Job {
        class Listen(val pcm: ShortArray, val sec: Int, val pauses: Int) : Job()
        class Better(val heardFr: String) : Job()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        test = intent.getStringExtra(TalkActivity.EXTRA_MODE) == TalkMode.SUNDAY_TEST.name
        target = if (test) TalkModel.TEST_TARGET_SEC else TalkModel.RACONTE_TARGET_SEC
        if (test) {
            val all = bundle.scenarios
            if (all.isEmpty()) {
                finish()
                return
            }
            examiner = TalkModel.scenarioFor(day, TalkMode.SUNDAY_TEST, 0, all, null)
        }
        longest = b?.getDouble(LONGEST) ?: 0.0
        sessionId = b?.getLong(SESSION, 0L)?.takeIf { it != 0L } ?: if (test) 0L else Reviews.storySession(db, day) ?: 0L
        doneToday = step().name in db.day(day).doneSteps
        build()
        if (test && b == null) scroll.post { if (alive) speak(examiner.openingFr) }
    }

    override fun onResume() {
        super.onResume()
        if (::timer.isInitialized) ticker.post(tick)
    }

    override fun onPause() {
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putDouble(LONGEST, longest)
        out.putLong(SESSION, sessionId)
    }

    override fun notice(text: String, color: Int) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
        status.visibility = View.VISIBLE
    }

    override val recordHint: String get() = Txt.TAP_TO_START

    private fun step() = if (test) StepKind.TALK else StepKind.RACONTE

    /**
     * Leaving waits for an answer on its way (the better version, the word count). A recording running is ended
     * and kept rather than lost; he leaves once it is handled.
     */
    override fun canLeave(): Boolean {
        if (recording) {
            stopTapRecording()
            return false
        }
        if (running == null || stuck(runningSince, deep = running is Job.Better)) return true
        notice(Txt.WAIT_WORK, pal.orangeInk)
        return false
    }

    private fun testFile() = "tests/$day.wav"

    // the screen

    private fun build() {
        val head = header(if (test) Txt.TEST_TITLE else Txt.STEP_TELL, Txt.minutes(target / 60), null).first
        val page = column().apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            clipChildren = false
        }
        page.addView(if (test) examinerCard() else promptCard(), lp(MATCH, WRAP))
        result = column()
        page.addView(result, lp(MATCH, WRAP, t = dp(12)))
        pending = column().apply { visibility = View.GONE }
        page.addView(pending, lp(MATCH, WRAP, t = dp(12)))
        scroll = scaffold(head, page, withTopLine(bar()))
        showSaved()
        timer.text = timerText()
        refresh()
    }

    /** What this date already holds: the story's better version (and its points), or the test's length and words. */
    private fun showSaved() {
        if (test) {
            db.test(day)?.let {
                lastSec = it.seconds
                if (it.words > 0) result.addView(label(Txt.wordsCount(it.words), 13f, pal.quiet, 700), lp(MATCH, WRAP))
                else if (File(filesDir, it.audioFile).isFile) offerRecount(it)
            }
            return
        }
        val (heard, better) = db.raconteFor(day) ?: return
        if (better.isNotBlank()) {
            if (heard.isNotBlank()) result.addView(heardBubble(Heard(heard.trim(), emptyList(), "fr")), lp(MATCH, WRAP))
            showBetter(better.trim(), if (sessionId != 0L) db.points(sessionId) else emptyList())
        } else if (heard.isNotBlank()) {
            // R58: Claude never answered for the story told: it can be asked again.
            result.addView(heardBubble(Heard(heard.trim(), emptyList(), "fr")), lp(MATCH, WRAP))
            offerBetter(heard.trim())
        }
    }

    /** The heard story is kept; «إعادة المحاولة» asks Claude for its better version. */
    private fun offerBetter(heard: String) {
        failed = Job.Better(heard)
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        val r = row().apply {
            background = shape(pal.orangeSoft, dp(12).toFloat())
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }
        r.addView(label(Txt.BETTER_PENDING, 13f, pal.orangeInk, 600, 4), lp(0, WRAP, 1f))
        r.addView(mini(Txt.RETRY).apply { setOnClickListener { failed?.let { if (running == null && !recording) run(it) } } }, lp(WRAP, WRAP, l = dp(8)))
        pending.addView(r, lp(MATCH, WRAP))
    }

    /** Today's test was kept with no word count (offline, or no key then): «أعد الإرسال» reads it back and sends it. */
    private fun offerRecount(t: TestRow) {
        if (gemini == null) {
            note(Txt.TEST_NEED_GEMINI)
            return
        }
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        val r = row().apply {
            background = shape(pal.orangeSoft, dp(12).toFloat())
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }
        r.addView(label(Txt.TEST_UNCOUNTED, 13f, pal.orangeInk, 600, 4), lp(0, WRAP, 1f))
        r.addView(mini(Txt.RESEND).apply { setOnClickListener { recount(t) } }, lp(WRAP, WRAP, l = dp(8)))
        pending.addView(r, lp(MATCH, WRAP))
    }

    private fun recount(t: TestRow) {
        if (running != null || recording) return
        val pcm = try {
            Wav.unwrap(File(filesDir, t.audioFile).readBytes())
        } catch (e: IOException) {
            ShortArray(0)
        } catch (e: OutOfMemoryError) {
            ShortArray(0)
        }
        if (pcm.isEmpty()) {
            note(Txt.TEST_NOT_READ)
            return
        }
        run(Job.Listen(pcm, t.seconds, t.pauses))
    }

    private fun promptCard(): View {
        val c = card(pal, pal.card, 16, 14)
        c.addView(label(Txt.RACONTE_PROMPT, 17f, pal.ink, 700, 3), lp(MATCH, WRAP))
        c.addView(label(Txt.RACONTE_HINT, 13f, pal.quiet, 400, 5).apply { setLineHeight(sp(20f)) }, lp(MATCH, WRAP, t = dp(6)))
        return c
    }

    /** The examiner's opening as the other side's bubble of artboard 3, then what is asked, in Arabic. */
    private fun examinerCard(): View {
        val col = column()
        val c = card(pal, pal.card, 18, 12)
        c.addView(label(examiner.roleAr, 12f, pal.quiet, 700), lp(MATCH, WRAP))
        c.addView(sentence(examiner.openingFr, 15f, 500, line = 22f, left = true), lp(MATCH, WRAP, t = dp(8)))
        val buttons = row()
        buttons.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(examiner.openingFr, from = it) } }, lp(WRAP, WRAP))
        buttons.addView(mini(slowText()).apply { setOnClickListener { speak(examiner.openingFr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        c.addView(buttons, lp(MATCH, WRAP, t = dp(8)))
        col.addView(c, lp(MATCH, WRAP))
        val hint = card(pal, pal.accentSoft, 14, 12)
        hint.addView(label(Txt.EXAMINER_HINT, 12f, pal.accent, 700), lp(MATCH, WRAP))
        hint.addView(label(examiner.goalAr, 14f, pal.ink, 500, 4), lp(MATCH, WRAP, t = dp(4)))
        hint.addView(label(Txt.TEST_HINT, 13f, pal.quiet, 400, 5).apply { setLineHeight(sp(20f)) }, lp(MATCH, WRAP, t = dp(6)))
        col.addView(hint, lp(MATCH, WRAP, t = dp(12)))
        return col
    }

    /** The timer, «ابدأ التسجيل» / «إنهاء التسجيل», the status line and «تمّ». */
    private fun bar(): View {
        val b = bottomBar()
        timer = fr("", 28f, pal.ink, 700, 1).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        b.addView(timer, lp(MATCH, WRAP))
        rec = pill(Txt.START_REC, pal.accent, pal.onAccent, 15f, 14)
        tapToRecord(rec, { on ->
            recLook(on)
            if (on) notice(Txt.RECORDING_LONG, pal.accent)
        }, ::canRecord, ::recorded)
        b.addView(rec, lp(MATCH, dp(52), t = dp(12)))
        status = label("", 13f, pal.quiet, 600, 3).apply {
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            visibility = View.GONE
        }
        b.addView(status, lp(MATCH, WRAP, t = dp(10)))
        finishButton = outlined(Txt.STEP_DONE).apply {
            setOnClickListener {
                when {
                    !canLeave() -> Unit // an answer or a recording would be lost
                    doneToday -> finish()
                    else -> notice(if (test) Txt.TEST_GOAL else Txt.RACONTE_GOAL, pal.orangeInk)
                }
            }
        }
        b.addView(finishButton, lp(MATCH, WRAP, t = dp(10)))
        return b
    }

    private fun recLook(on: Boolean) {
        // The clock stays where he stopped it; the speech without its silences only counts (completion, words a minute).
        if (!on) lastSec = recordedSeconds
        rec.text = if (on) Txt.STOP_REC else Txt.START_REC
        val ink = if (on) 0xFFFFFFFF.toInt() else pal.onAccent
        rec.setTextColor(ink)
        rec.background = ripple(if (on) pal.redFill else pal.accent, ink, 14)
        timer.setTextColor(if (on) pal.red else pal.ink)
        timer.text = timerText()
        refresh()
    }

    private fun timerText(): String =
        TalkModel.clock(if (recording) recordingSeconds() else lastSec) + " / " + TalkModel.clock(target)

    private fun refresh() {
        ready(rec, running == null)
        ready(finishButton, doneToday && running == null && !recording)
    }

    private fun canRecord(): Boolean {
        if (running == null) return true
        notice(Txt.WAIT_WORK, pal.orangeInk)
        return false
    }

    // the recording

    private fun recorded(pcm: ShortArray) {
        // A tap, a silence or a noise never leaves the phone (Focus 4).
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        val trimmed = Wav.trim(pcm)
        val sec = Wav.seconds(trimmed)
        val job = Job.Listen(pcm, Math.round(sec).toInt(), Wav.pauses(pcm))
        if (test) testRecorded(job, trimmed, sec) else storyRecorded(job, sec)
    }

    /** A minute of speech does the step at once, sent or not; then Gemini and Claude, when there are keys. */
    private fun storyRecorded(job: Job.Listen, sec: Double) {
        longest = maxOf(longest, sec)
        if (!doneToday && Completion.raconte(longest)) {
            doneToday = true
            markDone(StepKind.RACONTE)
        }
        notice(if (doneToday) Txt.RACONTE_DONE else Txt.RACONTE_SHORT, if (doneToday) pal.green else pal.orangeInk)
        refresh()
        if (gemini == null) {
            note(Txt.RACONTE_NEED_GEMINI)
            return
        }
        result.removeAllViews()
        run(job)
    }

    /** The day's longest test is kept on the phone and in `tests`; two minutes of speech do the day's conversation. */
    private fun testRecorded(job: Job.Listen, trimmed: ShortArray, sec: Double) {
        val kept = db.test(day)
        if (kept != null && kept.seconds >= job.sec) {
            lastSec = kept.seconds
            timer.text = timerText()
            notice(Txt.TEST_KEPT, pal.quiet)
            return
        }
        try {
            writeWav(testFile(), trimmed)
        } catch (e: IOException) {
            notice(Txt.TEST_NOT_SAVED, pal.red)
            return
        }
        db.saveTest(TestRow(day, testFile(), 0, job.sec, job.pauses))
        val enough = sec >= TalkModel.TEST_MIN_SEC
        if (enough && !doneToday) {
            doneToday = true
            markDone(StepKind.TALK)
        }
        SyncJob.run(this, force = true) // the test is saved: the week's report changed
        notice(if (enough) Txt.TEST_DONE else Txt.TEST_SHORT, if (enough) pal.green else pal.orangeInk)
        refresh()
        result.removeAllViews()
        if (gemini == null) {
            note(Txt.TEST_NEED_GEMINI)
            return
        }
        run(job)
    }

    /** Written aside and renamed, so a half-written file is never kept. */
    private fun writeWav(path: String, pcm: ShortArray) {
        val f = File(filesDir, path)
        val dir = f.parentFile ?: throw IOException("no folder")
        dir.mkdirs()
        val part = File(dir, f.name + ".part")
        part.writeBytes(Wav.wrap(pcm))
        if (!part.renameTo(f)) {
            part.delete()
            throw IOException("rename failed")
        }
    }

    // the network steps

    private fun run(job: Job) {
        if (work.isShutdown) return
        val token = ++jobs
        running = job
        runningSince = SystemClock.elapsedRealtime()
        failed = null
        waiting(job)
        refresh()
        val g = gemini
        val claude = Brain.of(this, db, bundle, day)
        work.execute {
            var answer: Any? = null
            var error: Exception? = null
            try {
                answer = when (job) {
                    is Job.Listen -> (g ?: throw ApiError(Txt.GEMINI_BAD_KEY)).listen(Wav.wrap(job.pcm)).also { if (!test) keepHeard(it) }
                    is Job.Better -> claude.raconte(job.heardFr)
                }
            } catch (e: Exception) {
                error = e
            } catch (e: OutOfMemoryError) {
                error = ApiError(Txt.UNEXPECTED)
            }
            runOnUiThread {
                if (!alive || token != jobs) return@runOnUiThread
                g?.let { Prefs.saveModels(this, it) }
                running = null
                val e = error
                if (e != null) stopped(job, TalkModel.onError(e)) else answered(job, answer)
                refresh()
            }
        }
    }

    private fun waiting(job: Job) {
        val text = when (job) {
            is Job.Listen -> if (test) Txt.TEST_COUNTING else Txt.HEARING
            is Job.Better -> Txt.BETTER_WORKING
        }
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        pending.addView(label(text, 13f, pal.quiet, 600, 2), lp(MATCH, WRAP))
        toBottom()
    }

    /** A line in the slot under the results, with no button. */
    private fun note(text: String) {
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        pending.addView(label(text, 13f, pal.red, 600, 4), lp(MATCH, WRAP))
    }

    private fun hidePending() {
        pending.removeAllViews()
        pending.visibility = View.GONE
    }

    /** The recording (or the heard story) is kept; the button sends the same thing again. */
    private fun stopped(job: Job, a: Action) {
        failed = job
        val text = when {
            a is Action.Paused -> a.messageAr
            test -> Txt.TEST_OFFLINE
            else -> Txt.OFFLINE_KEPT
        }
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        val r = row().apply {
            background = shape(pal.redSoft, dp(12).toFloat())
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }
        r.addView(label(text, 13f, pal.red, 600, 5), lp(0, WRAP, 1f))
        r.addView(mini(if (test) Txt.RESEND else Txt.RETRY).apply { setOnClickListener { failed?.let { if (running == null) run(it) } } }, lp(WRAP, WRAP, l = dp(8)))
        pending.addView(r, lp(MATCH, WRAP))
        toBottom()
    }

    private fun answered(job: Job, answer: Any?) {
        hidePending()
        when (job) {
            is Job.Listen -> heard(job, answer as Heard)
            is Job.Better -> better(job, answer as Raconte)
        }
    }

    /** The story as it was heard, kept at once, off the main thread: he may have left meanwhile (R58). */
    private fun keepHeard(h: Heard) {
        val text = h.text.trim()
        if (text.isEmpty()) return
        val own = Db(applicationContext)
        try {
            if (own.raconteFor(day)?.second.isNullOrBlank()) own.saveRaconte(day, text, "")
        } catch (e: Exception) {
            // a full disk must not hide what was heard
        } finally {
            own.close()
        }
    }

    private fun heard(job: Job.Listen, h: Heard) {
        val text = h.text.trim()
        val french = h.lang == "fr"
        val words = if (french) TalkModel.words(text) else 0
        if (french) addSpeech(words, job.sec, job.pauses) // R35: free French speech
        if (test) counted(text, words)
        if (text.isEmpty()) {
            note(Txt.NOT_HEARD)
            return
        }
        result.addView(heardBubble(Heard(text, h.unclear, h.lang)), lp(MATCH, WRAP, t = dp(if (result.childCount == 0) 0 else 10)))
        if (test) return
        // R58: what he said is kept before Claude is asked, unless today already has a better version.
        if (db.raconteFor(day)?.second.isNullOrBlank()) {
            db.saveRaconte(day, text, "")
            sundaySync()
        }
        run(Job.Better(text))
    }

    /** The test's word count and transcript in its row, and the transcript as a session of two lines for the weekly review. */
    private fun counted(text: String, words: Int) {
        db.test(day)?.let { db.saveTest(it.copy(words = words, transcript = text)) }
        if (text.isNotEmpty()) {
            val id = db.newSession(Db.KIND_TEST, examiner.id, day)
            db.addTurn(id, false, examiner.openingFr, "", null, emptyList())
            db.addTurn(id, true, text, "", testFile(), emptyList())
            db.endSession(id, System.currentTimeMillis())
        }
        SyncJob.run(this, force = true) // its words and transcript go to the report too
        result.addView(label(Txt.wordsCount(words), 13f, pal.quiet, 700), lp(MATCH, WRAP))
    }

    /** Saved for tomorrow's Mon jour; the points shown, the doubts kept for the weekly «للتحقق». */
    private fun better(job: Job.Better, r: Raconte) {
        sessionId = Reviews.keepStory(db, day, sessionId, job.heardFr, r)
        sundaySync() // the story and its points are saved: now they can go out (R58)
        showBetter(r.betterFr, r.points)
        toBottom()
    }

    private fun showBetter(better: String, points: List<Point>) {
        val c = card(pal, pal.greenSoft, 16, 14)
        c.addView(label(Txt.BETTER_VERSION, 13f, pal.green, 700), lp(MATCH, WRAP))
        c.addView(sentence(better, 15f, 500, line = 23f, left = true), lp(MATCH, WRAP, t = dp(8)))
        c.addView(touchHint(), lp(MATCH, WRAP, t = dp(6)))
        val buttons = row()
        buttons.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(better, from = it) } }, lp(WRAP, WRAP))
        buttons.addView(mini(slowText()).apply { setOnClickListener { speak(better, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        c.addView(buttons, lp(MATCH, WRAP, t = dp(10)))
        c.addView(label(Txt.BETTER_TOMORROW, 12f, pal.quiet, 600, 2), lp(MATCH, WRAP, t = dp(8)))
        result.addView(c, lp(MATCH, WRAP, t = dp(if (result.childCount == 0) 0 else 12)))
        if (points.isEmpty()) return
        result.addView(label(Txt.pointsTitle(points.size), 13f, pal.quiet, 700, 2), lp(MATCH, WRAP, t = dp(16)))
        for (p in points) result.addView(pointCard(p), lp(MATCH, WRAP, t = dp(10)))
    }

    private fun toBottom() {
        scroll.post { if (alive) scroll.smoothScrollTo(0, scroll.getChildAt(0)?.height ?: 0) }
    }

    companion object {
        private const val LONGEST = "longest"
        private const val SESSION = "session"
    }
}
