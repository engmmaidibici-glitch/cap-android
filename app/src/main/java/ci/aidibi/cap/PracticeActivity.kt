package ci.aidibi.cap

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * What the practice screens share (the lesson, Mon jour, the conversation, the story, Sunday's test and the
 * review): a header with «رجوع», a scrolling page and a bottom bar; hold-to-talk and tap-to-talk recording on
 * its own audio thread; the French voice; Gemini's ears off the main thread; and the active-time clock (R31),
 * added to the day's practice when the screen is left. Network answers that come after the screen is gone are
 * dropped.
 */
abstract class PracticeActivity : Activity() {
    protected lateinit var pal: Pal
    protected lateinit var db: Db
    protected val bundle: ContentBundle by lazy { Content.fromAssets(this) }

    /** Ears and voice; null when there is no Gemini key (the phone's French voice then speaks). */
    protected var gemini: Gemini? = null
    private lateinit var voice: Voice
    private val recorder = Recorder()
    private val audio: ExecutorService = Executors.newSingleThreadExecutor() // Recorder: start and stop on one thread
    protected val work: ExecutorService = Executors.newCachedThreadPool()   // network

    private val clock = ActiveClock()
    private var countedSec = 0 // seconds of [clock] already added to the day
    private var playing = false
    private var holder: View? = null // the button held down to record now
    private var holderLook: ((Boolean) -> Unit)? = null
    private var onRecorded: ((ShortArray) -> Unit)? = null
    private var tapMode = false // the recording now was started by a tap and ends with the next one
    private var recordFrom = 0L
    private var page: View? = null
    private var fetchingFrom: View? = null // the speaker showing «…» while its voice is fetched (R52)
    private var pausedAt = 0L // wall-clock time the screen was left; 0 while it is on screen

    /** When the screen was opened: its practice counts for that date, even after midnight. */
    protected lateinit var started: LocalDateTime
    protected val day: LocalDate get() = DayPlan.sessionDay(started)

    /** False once the screen is closing: late answers must not touch it. */
    protected val alive: Boolean get() = !isFinishing && !isDestroyed

    /** Body text between ink and quiet ink (#3E4658 on the light artboards). */
    protected val body: Int get() = alpha(pal.ink, 217)

    /** A short line for the whole screen (mic refused, nothing heard), shown in its bottom bar. */
    protected abstract fun notice(text: String, color: Int)

    /** What to do to record, said once the microphone is allowed. */
    protected open val recordHint: String get() = Txt.HOLD_TO_TALK

    /**
     * False while leaving would lose something (an answer still awaited, a long recording): the screen then says
     * why and stays. «رجوع» in the header and the phone's Back both ask it, then [leave].
     */
    protected open fun canLeave(): Boolean = true

    /** Leaves the screen; a screen may ask first (R54). */
    protected open fun leave() = finish()

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (canLeave()) leave()
    }

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        db = Db(this)
        started = b?.getString(STARTED)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: LocalDateTime.now()
        pausedAt = b?.getLong(PAUSED_AT, 0L) ?: 0L
        gemini = Prefs.gemini(this)
        voice = Voice(this, gemini)
        paintBars(pal)
        // Before each session: it downloads on its own thread, and the screen uses the saved teacher file meanwhile.
        SyncJob.run(this)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STARTED, started.toString())
        out.putLong(PAUSED_AT, pausedAt)
    }

    /**
     * R53: a screen left open and found again on a later date, after 10 minutes or more away, closes: what it
     * counted was saved when it was left, and it must not count for the old day.
     */
    override fun onResume() {
        super.onResume()
        val away = if (pausedAt > 0L) System.currentTimeMillis() - pausedAt else 0L
        pausedAt = 0L
        if (DayPlan.isStale(day, LocalDate.now(), away)) finish()
    }

    override fun onPause() {
        super.onPause()
        pausedAt = System.currentTimeMillis()
        // A long recording is kept when the screen is left (a call comes in); a held one is dropped.
        if (tapMode && holder != null) stopRecording() else cancelRecording()
        quietVoice()
        addPractice()
        Widget.update(this) // the minutes just added show at once, also when he leaves for the home screen
        gemini?.let { Prefs.saveModels(this, it) }
    }

    override fun onDestroy() {
        cancelRecording()
        voice.release()
        audio.shutdown()
        work.shutdown()
        db.close()
        super.onDestroy()
    }

    /** Every touch counts as practice for the next minute. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) clock.tap(now())
        return super.dispatchTouchEvent(ev)
    }

    /** For what touches do not reach: typing on the keyboard. */
    protected fun tapped() = clock.tap(now())

    /** The active seconds of this screen so far (R31). */
    protected fun activeSeconds(): Int = clock.seconds(now())

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        page?.let { it.layoutParams = pageParams() }
    }

    private fun now() = SystemClock.elapsedRealtime()

    // the day's log

    /** Adds the active seconds not counted yet to the day's practice. */
    private fun addPractice() {
        val total = clock.seconds(now())
        val add = total - countedSec
        if (add <= 0) return
        countedSec = total
        val d = db.day(day)
        db.saveDay(d.copy(practiceSec = d.practiceSec + add))
    }

    /** Marks [step] done for the day with the practice so far ([lessonId]: the lesson taken), then goes home. */
    protected fun complete(step: StepKind, lessonId: Int? = null) {
        quietVoice()
        markDone(step, lessonId)
        finish()
    }

    /**
     * «تابع بالخطوة التالية» (R51): [step], a network step, cannot run today (no network, a key or credit
     * problem), so he moves past it for today. It stays not done (a passed conversation means a makeup
     * tomorrow), and the home still offers it.
     */
    protected fun passButton(step: StepKind): TextView = outlined(Txt.PASS_STEP).apply {
        setOnClickListener {
            if (recording) return@setOnClickListener
            Prefs.addPassed(this@PracticeActivity, day, step)
            quietVoice()
            finish()
        }
    }

    /** Marks [step] done for the day with the practice so far; the screen stays open, so he may go on. */
    protected fun markDone(step: StepKind, lessonId: Int? = null) {
        val total = clock.seconds(now())
        val add = maxOf(0, total - countedSec)
        countedSec = total
        val d = db.day(day)
        db.saveDay(d.copy(practiceSec = d.practiceSec + add, doneSteps = d.doneSteps + step.name, lessonId = lessonId ?: d.lessonId))
        Reminders.stepDone(this)
        sundaySync()
    }

    /** On a Sunday, what was just saved goes out at once: the night's review reads the report (R58). */
    protected fun sundaySync() {
        if (day.dayOfWeek == DayOfWeek.SUNDAY) SyncJob.run(this, force = true)
    }

    /** Today's lesson as the home shows it, for the screen's [day]. */
    protected fun lessonOfDay(): Int {
        val first = Prefs.firstDay(this)
        val logs = db.days(minOf(first, day), day)
        val plan = DayPlan.build(HomeModel.dayInput(day, first, logs, Prefs.times(this)))
        val focus = (db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT).focusLessonIds
        return HomeModel.lessonOfDay(plan, logs, day, bundle.lessons.size, focus)
    }

    /**
     * Free French speech heard today (R35): a conversation turn, the evening story or Sunday's test, never a
     * lesson try or a repeat, so that the words per minute and the pauses measure real speaking.
     */
    protected fun addSpeech(words: Int, spokenSec: Int, pauses: Int) {
        if (words <= 0 && spokenSec <= 0) return
        val d = db.day(day)
        db.saveDay(d.copy(words = d.words + words, spokenSec = d.spokenSec + spokenSec, pauses = d.pauses + pauses))
    }

    // sound

    /**
     * Says [fr] aloud. Nothing while he records. The clock counts from when the sound really starts (R52), not
     * from the tap; [from], the speaker tapped, shows «…» until then.
     */
    protected fun speak(fr: String, speed: Float = 1f, from: View? = null) {
        if (holder != null) return
        soundEnded() // the sound playing now, if any, stops here
        fetching(from)
        voice.say(fr, speed, started = {
            fetching(null)
            if (!playing) {
                playing = true
                clock.startAudio(now())
            }
        }) {
            fetching(null)
            soundEnded()
            gemini?.let { Prefs.saveModels(this, it) }
        }
    }

    private fun soundEnded() {
        if (!playing) return
        playing = false
        clock.stopAudio(now())
    }

    /** Stops the voice, its clock and its «…». */
    private fun quietVoice() {
        voice.stop()
        soundEnded()
        fetching(null)
    }

    private fun fetching(v: View?) {
        fetchingFrom?.let { loading(it, false, pal.accent) }
        fetchingFrom = v
        v?.let { loading(it, true, pal.accent) }
    }

    /**
     * Hold [button] to record, release to stop. [look] shows the state (true while recording), and [done] gets
     * the samples on the main thread. One recording at a time; [canStart] may refuse one (and say why). Without
     * the microphone permission, it is asked for; refused, the screen says so and the rest keeps working. While
     * held, the page under the button does not scroll: a thumb that drifts while he speaks must not cut his
     * sentence.
     */
    @SuppressLint("ClickableViewAccessibility")
    protected fun holdToRecord(button: View, look: (Boolean) -> Unit, canStart: () -> Boolean = { true }, done: (ShortArray) -> Unit) {
        button.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // Keeps the whole gesture on the button: the ScrollView above may not take it over.
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    if (holder == null && canStart()) {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            startRecording(v, look, done)
                        } else {
                            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (holder === v) stopRecording()
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                }
            }
            true
        }
    }

    /**
     * Tap [button] to start recording and tap it again to stop: for the long recordings (the evening story,
     * Sunday's test), where holding for minutes would tire the thumb. The screen stays on meanwhile, and leaving
     * the screen stops the recording and keeps it. [canStart] may refuse a start (and say why).
     */
    protected fun tapToRecord(button: View, look: (Boolean) -> Unit, canStart: () -> Boolean = { true }, done: (ShortArray) -> Unit) {
        button.setOnClickListener { v ->
            when {
                holder === v -> stopRecording()
                holder != null || !canStart() -> Unit
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                    tapMode = true
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    startRecording(v, look, done)
                }
                else -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            }
        }
    }

    /** True while a recording runs. */
    protected val recording: Boolean get() = holder != null

    /** Seconds since the recording now running started; 0 when none runs. */
    protected fun recordingSeconds(): Int = if (holder == null) 0 else ((now() - recordFrom) / 1000L).toInt()

    /** Ends a tap recording as its second tap does (at the recorder's limit), keeping what was said. */
    protected fun stopTapRecording() {
        if (tapMode && holder != null) stopRecording()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (ok) notice(recordHint, pal.quiet) else notice(Txt.MIC_DENIED, pal.red)
    }

    private fun startRecording(v: View, look: (Boolean) -> Unit, done: (ShortArray) -> Unit) {
        quietVoice() // never record the app's own voice
        holder = v
        holderLook = look
        onRecorded = done
        recordFrom = now()
        clock.startAudio(now())
        look(true)
        onAudio { recorder.start() }
    }

    private fun stopRecording() {
        val done = onRecorded
        endRecording()
        onAudio {
            val pcm = recorder.stop()
            runOnUiThread { if (alive) done?.invoke(pcm) }
        }
    }

    /** Drops a recording in progress, as when the screen is paused. */
    private fun cancelRecording() {
        if (holder == null) return
        endRecording()
        onAudio { recorder.stop() }
    }

    private fun endRecording() {
        clock.stopAudio(now())
        if (tapMode) {
            tapMode = false
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val look = holderLook
        holder = null
        holderLook = null
        onRecorded = null
        look?.invoke(false)
    }

    private fun onAudio(block: () -> Unit) {
        if (!audio.isShutdown) audio.execute { block() }
    }

    // Gemini's ears

    /**
     * Sends a usable recording to Gemini off the main thread and shows the answer in [slot]: a waiting line,
     * then «سمعتُك تقول:» (when [bubble]) and [onHeard]; or the Arabic error with «أعد الإرسال», which sends the
     * same recording again, so nothing he said is lost on a weak network. [after] runs once the slot changed.
     * [onFail] runs when Gemini could not be reached or refused, [onBlank] when it heard no words. Without a Gemini key the slot stays hidden. Arabic or broken answers are shown as they are, never thrown.
     */
    protected fun hear(slot: LinearLayout, pcm: ShortArray, bubble: Boolean = true, after: () -> Unit = {}, onFail: () -> Unit = {}, onBlank: () -> Unit = {}, onHeard: (Heard) -> Unit = {}) {
        val g = gemini
        if (g == null || work.isShutdown) {
            slot.visibility = View.GONE
            return
        }
        val token = Any()
        slot.tag = token // the newest recording sent from this slot wins
        slot.removeAllViews()
        slot.visibility = View.VISIBLE
        slot.addView(label(Txt.HEARING, 13f, pal.quiet, 600, 2), lp(MATCH, WRAP))
        work.execute {
            var heard: Heard? = null
            var error: String? = null
            try {
                heard = g.listen(Wav.wrap(pcm))
            } catch (e: Offline) {
                error = Txt.OFFLINE
            } catch (e: ApiError) {
                error = e.userMessageAr
            } catch (e: Exception) {
                error = Txt.UNEXPECTED
            }
            runOnUiThread {
                if (!alive || slot.tag !== token) return@runOnUiThread
                Prefs.saveModels(this, g)
                slot.removeAllViews()
                val h = heard
                when {
                    h == null -> {
                        slot.addView(problem(error ?: Txt.UNEXPECTED) { hear(slot, pcm, bubble, after, onFail, onBlank, onHeard) }, lp(MATCH, WRAP))
                        onFail()
                    }
                    h.text.isBlank() -> {
                        slot.addView(label(Txt.NOT_HEARD, 13f, pal.orangeInk, 600, 2), lp(MATCH, WRAP))
                        onBlank()
                    }
                    else -> {
                        if (bubble) slot.addView(heardBubble(h), lp(MATCH, WRAP, l = dp(32))) else slot.visibility = View.GONE
                        onHeard(h)
                    }
                }
                after()
            }
        }
    }

    /** His bubble of artboard 3: on the left, accent soft, «سمعتُك تقول:», the words with unclear ones in orange. */
    protected fun heardBubble(h: Heard): LinearLayout {
        val r = dp(18).toFloat()
        val small = dp(4).toFloat()
        val c = column().apply {
            background = GradientDrawable().apply {
                setColor(pal.accentSoft)
                cornerRadii = floatArrayOf(small, small, r, r, r, r, r, r) // top-left, top-right, bottom-right, bottom-left
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        c.addView(label(Txt.HEARD_YOU, 12f, pal.accent, 700), lp(MATCH, WRAP))
        val words = if (h.lang == "ar") {
            label(h.text, 15f, pal.ink, 500, 12).apply { setLineHeight(sp(22f)) }
        } else {
            fr(marked(h.text, h.unclear), 15f, pal.ink, 500).apply {
                setLineHeight(sp(22f))
                textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            }
        }
        c.addView(words, lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun marked(text: String, unclear: List<String>): CharSequence {
        val s = SpannableString(text)
        val lower = text.lowercase()
        for (w in unclear.map { it.trim().lowercase() }.filter { it.isNotEmpty() }) {
            var at = lower.indexOf(w)
            while (at >= 0) {
                s.setSpan(BackgroundColorSpan(alpha(pal.orange, 70)), at, at + w.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                at = lower.indexOf(w, at + w.length)
            }
        }
        return s
    }

    /** An Arabic error with «أعد الإرسال». */
    private fun problem(text: String, retry: () -> Unit): View {
        val r = row()
        r.addView(label(text, 13f, pal.red, 600, 4), lp(0, WRAP, 1f))
        r.addView(mini(Txt.RESEND).apply { setOnClickListener { retry() } }, lp(WRAP, WRAP, l = dp(8)))
        return r
    }

    // building blocks

    /** Header, the scrolling [content] and the [bar] at the bottom; on a wide screen the page stays 640 dp wide. */
    protected fun scaffold(header: View, content: View, bar: View): ScrollView {
        val root = column().apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(header, lp(MATCH, WRAP))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        page = content
        scroll.addView(content, pageParams())
        root.addView(scroll, lp(MATCH, 0, 1f))
        root.addView(bar, lp(MATCH, WRAP))
        setContentView(root)
        return scroll
    }

    private fun pageParams(): FrameLayout.LayoutParams {
        val wide = resources.displayMetrics.widthPixels > dp(680)
        return FrameLayout.LayoutParams(if (wide) dp(640) else MATCH, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
    }

    /**
     * The white header of artboards 2 to 4: «رجوع», the title and a quiet line under it (none when [sub] is
     * empty), [end] on the far side when given (artboard 3's pressure), then a 4 dp bar of [progress] (0..1) when
     * given. Returns the header, the bar's fill (to move it later) and the quiet line (to change it later).
     */
    protected fun header(title: String, sub: String, progress: Float?, end: View? = null): Triple<View, View?, TextView> {
        val box = column().apply { setBackgroundColor(pal.card) }
        val r = row().apply { setPadding(dp(10), 0, dp(10), 0) }
        r.addView(iconButton(R.drawable.ic_chevron, 0, pal.ink, Txt.BACK, glyph = 22).apply { setOnClickListener { if (canLeave()) leave() } }, lp(dp(44), dp(44)))
        val t = column()
        t.addView(label(title, if (sub.isEmpty()) 17f else 16f, pal.ink, 700), lp(MATCH, WRAP))
        val subLine = label(sub, 12f, pal.quiet, 600).apply { visibility = if (sub.isEmpty()) View.GONE else View.VISIBLE }
        t.addView(subLine, lp(MATCH, WRAP, t = dp(2)))
        r.addView(t, lp(0, WRAP, 1f, l = dp(8)))
        if (end != null) r.addView(end, lp(WRAP, WRAP, l = dp(8)))
        box.addView(r, lp(MATCH, dp(64)))
        var fill: View? = null
        if (progress != null) {
            val bar = LinearLayout(this).apply {
                setBackgroundColor(pal.accentSoft)
                weightSum = 1f
            }
            fill = View(this).apply { setBackgroundColor(pal.accent) }
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(4), progress.coerceIn(0f, 1f)))
            box.addView(bar, lp(MATCH, dp(4)))
        }
        box.addView(View(this).apply { setBackgroundColor(pal.line) }, lp(MATCH, dp(1)))
        return Triple(box, fill, subLine)
    }

    protected fun setProgress(fill: View?, share: Float) {
        if (fill == null) return
        val p = fill.layoutParams as? LinearLayout.LayoutParams ?: return
        p.weight = share.coerceIn(0f, 1f)
        fill.layoutParams = p
    }

    /** The white bottom bar with a line above it. */
    protected fun bottomBar(): LinearLayout = column().apply {
        setBackgroundColor(pal.card)
        setPadding(dp(16), dp(14), dp(16), dp(18))
    }

    protected fun withTopLine(bar: View): View = column().apply {
        addView(View(context).apply { setBackgroundColor(pal.line) }, lp(MATCH, dp(1)))
        addView(bar, lp(MATCH, WRAP))
    }

    /** The round mic of artboards 2 and 3: [size] dp with a [halo] dp soft ring; red while recording (see [micLook]). */
    protected fun micButton(desc: String, size: Int = 56, halo: Int = 6, glyph: Int = 24): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        contentDescription = desc
        isClickable = true
        isFocusable = true
        addView(icon(R.drawable.ic_mic, 0xFFFFFFFF.toInt(), glyph), lp(dp(glyph), dp(glyph)))
        tag = halo
        background = ringed(pal.accent, pal.accentSoft, dp(halo))
        layoutParams = LinearLayout.LayoutParams(dp(size + 2 * halo), dp(size + 2 * halo))
    }

    protected fun micLook(mic: View, on: Boolean) {
        val inset = dp(mic.tag as? Int ?: 6)
        mic.background = if (on) ringed(pal.redFill, pal.redSoft, inset) else ringed(pal.accent, pal.accentSoft, inset)
    }

    private fun ringed(fill: Int, ring: Int, inset: Int): Drawable =
        LayerDrawable(arrayOf<Drawable>(circle(ring), circle(fill))).apply { setLayerInset(1, inset, inset, inset, inset) }

    /** The small outlined button of artboard 3 («استمع», «ببطء 0.7×»): 36 dp high, 10 dp corners. */
    protected fun mini(text: CharSequence, iconRes: Int = 0, ink: Int = pal.accent): LinearLayout = row().apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(36)
        setPadding(dp(10), 0, dp(10), 0)
        val r = dp(10).toFloat()
        background = RippleDrawable(ColorStateList.valueOf(alpha(ink, 60)), shape(pal.card, r, pal.line, dp(1)), shape(0xFFFFFFFF.toInt(), r))
        isClickable = true
        isFocusable = true
        contentDescription = text
        if (iconRes != 0) addView(icon(iconRes, ink, 16), lp(dp(16), dp(16), r = dp(6)))
        addView(label(text, 12f, ink, 700), lp(WRAP, WRAP))
    }

    /** «ببطء 0.7×» with the number in Inter. */
    protected fun slowText(): CharSequence {
        val num = "0.7×"
        val s = SpannableString(Txt.SLOW + " " + num)
        s.setSpan(TypefaceSpan(Fonts.inter(this)), s.length - num.length, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    /** The outlined full-width button of artboard 2 («فهمت · التالي»), dimmed until [ready]. */
    protected fun outlined(text: String): TextView = label(text, 15f, pal.accent, 700).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        minHeight = dp(48)
        val r = dp(14).toFloat()
        background = RippleDrawable(ColorStateList.valueOf(alpha(pal.accent, 60)), shape(pal.card, r, pal.line, dp(1)), shape(0xFFFFFFFF.toInt(), r))
        isClickable = true
        isFocusable = true
    }

    protected fun ready(button: View, on: Boolean) {
        button.alpha = if (on) 1f else 0.45f
    }

    /**
     * One correction, as the cards of artboard 4: «قلتَ:» and what he said struck through in red, the correct
     * form in green, the reason in Arabic (its French words in Inter), and a speaker for the correct form.
     */
    protected fun pointCard(p: Point): View {
        val c = row().apply {
            gravity = Gravity.TOP
            background = shape(pal.card, dp(16).toFloat())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            if (!pal.night) elevation = dp(1).toFloat()
        }
        val t = column()
        val said = row().apply { gravity = Gravity.TOP }
        said.addView(label(Txt.YOU_SAID, 13f, pal.red, 700), lp(WRAP, WRAP))
        said.addView(fr(p.saidFr, 13f, pal.red, 400).apply { paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG }, lp(0, WRAP, 1f, l = dp(4)))
        t.addView(said, lp(MATCH, WRAP))
        t.addView(fr(p.betterFr, 15f, pal.green, 700).apply { setLineHeight(sp(21f)) }, lp(MATCH, WRAP, t = dp(4)))
        t.addView(label(mixed(p.whyAr), 13f, body, 400, 8).apply { setLineHeight(sp(21f)) }, lp(MATCH, WRAP, t = dp(4)))
        c.addView(t, lp(0, WRAP, 1f))
        c.addView(iconButton(R.drawable.ic_speaker, pal.accentSoft, pal.accent, Txt.LISTEN_BETTER).apply { setOnClickListener { speak(p.betterFr, from = it) } }, lp(dp(44), dp(44), l = dp(10)))
        return c
    }

    companion object {
        private const val STARTED = "started"
        private const val PAUSED_AT = "pausedAt"
        private const val REQ_MIC = 7
    }
}
