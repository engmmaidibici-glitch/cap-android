package ci.aidibi.cap

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

/**
 * «المحادثة», as artboard «3 · المحادثة»: a voice conversation with Claude playing someone from his work. He holds
 * the mic and speaks; Gemini writes «سمعتُك تقول:» (unclear words in orange, each with a speaker); Claude answers
 * in French, with the Arabic under it while his level is A (then behind «الترجمة»), and the answer is played.
 * Arabic from him, or anything said after «SOS», brings the French to say («قل:»). Nothing is corrected during
 * the talk. Every network step runs off the main thread; a failed one keeps what he said and offers «إعادة
 * المحاولة» (Focus 1), and the minutes go on counting; when the network or a key keeps the day's conversation
 * from running, «تابع بالخطوة التالية» moves past it for today (R51). The day's step is saved as soon as
 * Completion.talk holds; «إنهاء» asks Claude for the review and opens [BilanActivity]. Before the step is done,
 * «إنهاء» and «رجوع» ask first, and coming back the same day goes on with the same conversation: its lines, his
 * turns and its active seconds (R54). Modes: SCENARIO (the day's, or one chosen in the «تحدّث» tab) and MAKEUP
 * (yesterday's scenario). His recordings stay in memory only (R37).
 */
class TalkActivity : PracticeActivity() {
    private var mode = TalkMode.SCENARIO
    private lateinit var base: Scenario     // as shipped
    private lateinit var scenario: Scenario // as Claude gets it, with the week's pressure (R36)
    private var lesson: Lesson? = null
    private var teacher = TeacherJson.DEFAULT
    private var showArabic = true
    private var sessionId = 0L
    private var priorSec = 0 // active seconds of this conversation in earlier visits of its day (R54)
    private var pendingBilan: Intent? = null // a review that came while the screen was in the background
    private val lines = ArrayList<Line>() // the other side's opening, then every French line in order
    private var myTurns = 0
    private var doneToday = false
    private var sosArmed = false
    private var front = false // on screen: an answer that arrives meanwhile is shown but not played

    private var jobs = 0           // the newest step's token: answers to older ones are dropped
    private var running: Job? = null
    private var failed: Job? = null // kept for «إعادة المحاولة»

    private lateinit var scroll: ScrollView
    private lateinit var chat: LinearLayout
    private lateinit var pending: LinearLayout
    private lateinit var timer: TextView
    private lateinit var status: TextView
    private lateinit var doneNote: TextView
    private lateinit var sos: LinearLayout
    private lateinit var sosWord: TextView
    private lateinit var sosLine: TextView
    private lateinit var mic: LinearLayout
    private lateinit var end: TextView

    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!alive) return
            timer.text = timerText()
            checkDone()
            ticker.postDelayed(this, 1000L)
        }
    }

    private class Line(val fromMe: Boolean, val fr: String, val ar: String, val unclear: List<String>)

    /** One step that goes over the network. */
    private sealed class Job {
        class Listen(val pcm: ShortArray, val sos: Boolean) : Job()
        object Reply : Job()
        class Help(val ar: String) : Job()
        object Review : Job()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val all = bundle.scenarios
        if (all.isEmpty()) {
            finish()
            return
        }
        mode = if (intent.getStringExtra(EXTRA_MODE) == TalkMode.MAKEUP.name) TalkMode.MAKEUP else TalkMode.SCENARIO
        teacher = db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT
        showArabic = TalkModel.showTranslation(teacher.level)
        lesson = lessonLearnt()
        base = choose(all, b?.getString(SCENARIO))
        scenario = TalkModel.effective(base, TalkModel.weekIndex(Prefs.firstDay(this), day))
        sessionId = b?.getLong(SESSION, 0L) ?: 0L
        val kind = if (mode == TalkMode.MAKEUP) Db.KIND_MAKEUP else Db.KIND_TALK
        // R54: today's unfinished conversation of this scenario goes on where he left it.
        var resumed = false
        if (sessionId == 0L) db.openSession(kind, base.id, day)?.let {
            sessionId = it
            resumed = true
        }
        if (sessionId == 0L) sessionId = db.newSession(kind, base.id, day)
        priorSec = db.sessionSec(sessionId)
        b?.getBundle(PENDING_BILAN)?.let { pendingBilan = Intent(this, BilanActivity::class.java).putExtras(it) }
        restore()
        doneToday = step()?.let { it.name in db.day(day).doneSteps } ?: false
        sosArmed = b?.getBoolean(SOS_ARMED) ?: false
        build()
        if (b != null) return
        val last = lines.last()
        when {
            // His last turn never got its answer: it is asked for again.
            resumed && last.fromMe -> run(Job.Reply)
            // The other side opens the conversation, or says its last line again.
            else -> scroll.post { if (alive) speak(last.fr) }
        }
    }

    override fun onResume() {
        super.onResume()
        front = true
        // A review that came while he was away opens now: Android may refuse a screen opened from the background.
        pendingBilan?.let {
            pendingBilan = null
            startActivity(it)
            finish()
            return
        }
        if (::timer.isInitialized) ticker.post(tick)
    }

    override fun onPause() {
        front = false
        ticker.removeCallbacks(tick)
        if (sessionId != 0L) db.saveSessionSec(sessionId, talkSeconds())
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (!::base.isInitialized) return
        out.putLong(SESSION, sessionId)
        out.putString(SCENARIO, base.id)
        out.putBoolean(SOS_ARMED, sosArmed)
        pendingBilan?.extras?.let { out.putBundle(PENDING_BILAN, it) }
    }

    /** His active seconds in this conversation, over all the visits of its day (R54). */
    private fun talkSeconds(): Int = priorSec + activeSeconds()

    override fun notice(text: String, color: Int) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
    }

    /** The day's step this conversation completes; none for a conversation on a Sunday, whose step is the test (R38). */
    private fun step(): StepKind? = TalkModel.stepFor(mode, day)

    /** While an answer is awaited (a turn, a reply, the review), leaving would lose it: he waits. */
    override fun canLeave(): Boolean {
        if (running == null) return true
        notice(Txt.WAIT_LEAVE, pal.orangeInk)
        return false
    }

    /** R54: before the day's conversation is done, «رجوع» asks first; the conversation goes on when he comes back. */
    override fun leave() {
        if (step() == null || doneToday) finish() else confirmEnd { finish() }
    }

    /** «إنهاء المحادثة؟ لم تكتمل بعد» with «إنهاء» and «تابِع المحادثة». */
    private fun confirmEnd(end: () -> Unit) {
        val d = AlertDialog.Builder(this)
            .setTitle(Txt.END_TALK_ASK)
            .setPositiveButton(Txt.END) { _, _ -> if (alive) end() }
            .setNegativeButton(Txt.KEEP_TALKING, null)
            .create()
        d.show()
        d.window?.decorView?.layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    /**
     * «تابع بالخطوة التالية» (R51) when the day's step of this screen is still to do; none for a conversation
     * that completes no step (Sundays) or once it is done.
     */
    private fun passView(): View? {
        val st = step() ?: return null
        return if (doneToday) null else passButton(st)
    }

    /** The scenario kept across a rebuild, else the one chosen in the «تحدّث» tab, else the day's. */
    private fun choose(all: List<Scenario>, kept: String?): Scenario {
        fun talk(id: String?) = all.firstOrNull { it.id == id && it.id != TalkModel.TEST_ID }
        return talk(kept) ?: talk(intent.getStringExtra(EXTRA_SCENARIO)) ?: planned(this, db, all, mode, day) ?: all.first()
    }

    /** The lesson he learnt last (today's once done): Claude steers the conversation towards it. */
    private fun lessonLearnt(): Lesson? {
        val first = Prefs.firstDay(this)
        val id = db.days(minOf(first, day), day).lastOrNull { StepKind.LESSON.name in it.doneSteps }?.lessonId ?: return null
        return bundle.lessons.firstOrNull { it.id == id }
    }

    /** The session's lines from the database, so a rebuilt screen goes on with the same conversation. */
    private fun restore() {
        lines.clear()
        val stored = db.turns(sessionId)
        if (stored.isEmpty()) {
            lines.add(Line(false, base.openingFr, "", emptyList()))
            db.addTurn(sessionId, false, base.openingFr, "", null, emptyList())
        } else {
            for (t in stored) lines.add(Line(t.fromMe, t.fr, t.ar, t.unclear))
        }
        myTurns = lines.count { it.fromMe }
    }

    /** The talk after the other side's first line, which the prompt gives apart. */
    private fun talkHistory(): List<Turn> = lines.drop(1).map { Turn(it.fromMe, it.fr) }

    private fun wholeTalk(): List<Turn> = lines.map { Turn(it.fromMe, it.fr) }

    // the screen

    private fun build() {
        val title = (if (mode == TalkMode.MAKEUP) Txt.STEP_MAKEUP else Txt.STEP_TALK) + HomeModel.SEP + base.titleAr
        val pressure = chip(Txt.pressure(scenario.pressure), pal.orangeSoft, pal.orangeInk)
        val (head, _, sub) = header(title, timerText(), null, pressure)
        timer = sub.apply {
            typeface = Fonts.inter(context)
            setFontVariationSettings("'wght' 600")
            textDirection = View.TEXT_DIRECTION_LTR // «04:12 / 10:00» reads left to right
        }
        val page = column().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            clipChildren = false
        }
        val noGemini = gemini == null
        val noClaude = Prefs.claudeKey(this).isBlank()
        if (noGemini) page.addView(warning(Txt.NEED_GEMINI), lp(MATCH, WRAP, b = dp(12)))
        if (noClaude) page.addView(warning(Txt.ADD_CLAUDE_KEY), lp(MATCH, WRAP, b = dp(12)))
        if (noGemini || noClaude) passView()?.let { page.addView(it, lp(MATCH, WRAP, b = dp(12))) }
        recall()?.let { page.addView(it, lp(MATCH, WRAP, b = dp(12))) }
        chat = column().apply { clipChildren = false }
        page.addView(chat, lp(MATCH, WRAP))
        pending = column().apply { visibility = View.GONE }
        page.addView(pending, lp(MATCH, WRAP, t = dp(12)))
        scroll = scaffold(head, page, withTopLine(bar()))
        for (l in lines) add(if (l.fromMe) myBubble(Heard(l.fr, l.unclear, "fr")) else otherBubble(l), down = false)
        setSos(sosArmed)
        refresh()
        toBottom()
    }

    private fun timerText(): String = TalkModel.clock(talkSeconds()) + " / " + TalkModel.clock(TalkModel.TALK_TARGET_SEC)

    private fun warning(text: String): View = label(text, 13f, pal.red, 600, 4).apply {
        background = shape(pal.redSoft, dp(12).toFloat())
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    /** Before a conversation he asked to do again («أعِدها غداً»): last time's correct forms, each with a speaker. */
    private fun recall(): View? {
        if (mode != TalkMode.SCENARIO) return null
        val (id, session) = Prefs.repeatFor(this, day) ?: return null
        if (id != base.id) return null
        val points = db.points(session)
        if (points.isEmpty()) return null
        val c = card(pal, pal.greenSoft, 16, 12)
        c.addView(label(Txt.LAST_TIME, 12f, pal.green, 700), lp(MATCH, WRAP))
        for (p in points) {
            val r = row()
            r.addView(fr(p.betterFr, 14f, pal.ink, 600).apply { setLineHeight(sp(20f)) }, lp(0, WRAP, 1f))
            r.addView(iconButton(R.drawable.ic_speaker, pal.card, pal.green, Txt.LISTEN_BETTER, box = 36, glyph = 16).apply {
                setOnClickListener { speak(p.betterFr, from = it) }
            }, lp(dp(36), dp(36), l = dp(8)))
            c.addView(r, lp(MATCH, WRAP, t = dp(6)))
        }
        return c
    }

    /** A bubble 88 % wide: the other side's on the right, his on the left. */
    private fun side(v: View, mine: Boolean): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        weightSum = 1f
        clipChildren = false
        gravity = if (mine) Gravity.END else Gravity.START
        addView(v, LinearLayout.LayoutParams(0, WRAP, 0.88f))
    }

    /** The other side: white, the role, the French, the Arabic (or «الترجمة»), «استمع» and «ببطء 0.7×». */
    private fun otherBubble(l: Line): View {
        val r = dp(18).toFloat()
        val small = dp(4).toFloat()
        val c = column().apply {
            background = GradientDrawable().apply {
                setColor(pal.card)
                cornerRadii = floatArrayOf(r, r, small, small, r, r, r, r) // the top-right corner points to the speaker
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            if (!pal.night) elevation = dp(1).toFloat()
        }
        c.addView(label(base.roleAr, 12f, pal.quiet, 700, 2), lp(MATCH, WRAP))
        c.addView(fr(l.fr, 15f, pal.ink, 500).apply {
            setLineHeight(sp(22f))
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
        }, lp(MATCH, WRAP, t = dp(8)))
        val ar = l.ar.trim()
        val arabic = if (ar.isEmpty()) null else label(ar, 13f, body, 400, 20).apply {
            setLineHeight(sp(21f))
            background = shape(pal.bg, dp(10).toFloat())
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = if (showArabic) View.VISIBLE else View.GONE
        }
        if (arabic != null) c.addView(arabic, lp(MATCH, WRAP, t = dp(8)))
        val buttons = row()
        buttons.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(l.fr, from = it) } }, lp(WRAP, WRAP))
        buttons.addView(mini(slowText()).apply { setOnClickListener { speak(l.fr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        if (arabic != null && !showArabic) {
            buttons.addView(mini(Txt.TRANSLATION, ink = pal.quiet).apply {
                setOnClickListener { arabic.visibility = if (arabic.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
            }, lp(WRAP, WRAP, l = dp(6)))
        }
        c.addView(buttons, lp(MATCH, WRAP, t = dp(8)))
        return side(c, mine = false)
    }

    /** His bubble: «سمعتُك تقول:», his words with the unclear ones in orange, then each unclear word with a speaker. */
    private fun myBubble(h: Heard): View {
        val c = heardBubble(h)
        if (h.lang != "ar") {
            for (w in h.unclear.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_UNCLEAR)) {
                c.addView(unclearRow(w), lp(MATCH, WRAP, t = dp(8)))
            }
        }
        return side(c, mine = true)
    }

    private fun unclearRow(word: String): View {
        val r = row().apply {
            background = shape(pal.card, dp(10).toFloat())
            setPaddingRelative(dp(10), dp(6), dp(6), dp(6))
        }
        r.addView(label(Txt.UNCLEAR_WORD, 12f, pal.orangeInk, 600), lp(WRAP, WRAP))
        r.addView(fr("«\u00A0$word\u00A0»", 12f, pal.orangeInk, 600, 2), lp(0, WRAP, 1f, l = dp(6)))
        r.addView(mini(Txt.LISTEN, ink = pal.orangeInk).apply { setOnClickListener { speak(word, from = it) } }, lp(WRAP, WRAP, l = dp(8)))
        return r
    }

    /** «قل:»: the French for what he said in Arabic, to say as his next turn. */
    private fun sosCard(p: Phrase): View {
        val c = card(pal, pal.orangeSoft, 16, 12)
        c.addView(label(Txt.SAY_THIS, 12f, pal.orangeInk, 700), lp(MATCH, WRAP))
        c.addView(fr(p.fr, 16f, pal.ink, 600).apply {
            setLineHeight(sp(22f))
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
        }, lp(MATCH, WRAP, t = dp(6)))
        c.addView(label(p.ar, 13f, body, 400, 6), lp(MATCH, WRAP, t = dp(4)))
        val buttons = row()
        buttons.addView(mini(Txt.LISTEN, R.drawable.ic_speaker, pal.orangeInk).apply { setOnClickListener { speak(p.fr, from = it) } }, lp(WRAP, WRAP))
        buttons.addView(mini(slowText(), ink = pal.orangeInk).apply { setOnClickListener { speak(p.fr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        c.addView(buttons, lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun add(v: View, down: Boolean = true) {
        chat.addView(v, lp(MATCH, WRAP, t = if (chat.childCount == 0) 0 else dp(12)))
        if (down) toBottom()
    }

    private fun toBottom() {
        scroll.post { if (alive) scroll.smoothScrollTo(0, scroll.getChildAt(0)?.height ?: 0) }
    }

    /** Artboard 3's bottom bar: SOS on the right, the 80 dp mic, «إنهاء» on the left, the status line under them. */
    private fun bar(): View {
        val b = column().apply {
            setBackgroundColor(pal.card)
            setPadding(dp(18), dp(14), dp(18), dp(18))
        }
        doneNote = label(if (mode == TalkMode.MAKEUP) Txt.MAKEUP_DONE else Txt.TALK_DONE, 12f, pal.green, 700).apply {
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            visibility = if (doneToday) View.VISIBLE else View.GONE
        }
        b.addView(doneNote, lp(MATCH, WRAP, b = dp(10)))
        val r = row()
        sos = sosButton()
        r.addView(sos, lp(dp(88), WRAP))
        r.addView(View(this), lp(0, 1, 1f))
        mic = micButton(Txt.HOLD_TO_TALK, 80, 8, 32)
        holdToRecord(mic, { on ->
            micLook(mic, on)
            if (on) notice(Txt.RECORDING, pal.accent) else if (status.text.toString() == Txt.RECORDING) idle()
        }, ::canTalk, ::recorded)
        r.addView(mic, lp(dp(96), dp(96)))
        r.addView(View(this), lp(0, 1, 1f))
        end = label(Txt.END, 14f, pal.ink, 700).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            minHeight = dp(52)
            val radius = dp(14).toFloat()
            background = RippleDrawable(ColorStateList.valueOf(alpha(pal.ink, 40)), shape(pal.card, radius, pal.line, dp(1)), shape(0xFFFFFFFF.toInt(), radius))
            isClickable = true
            isFocusable = true
            setOnClickListener { endTalk() }
        }
        r.addView(end, lp(dp(88), WRAP))
        b.addView(r, lp(MATCH, WRAP))
        status = label(Txt.HOLD_TO_TALK, 13f, pal.quiet, 600, 3).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        b.addView(status, lp(MATCH, WRAP, t = dp(10)))
        return b
    }

    private fun sosButton(): LinearLayout {
        val v = column().apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(52)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            contentDescription = Brand.SOS + HomeModel.SEP + Txt.SAY_IN_ARABIC
            isClickable = true
            isFocusable = true
            setOnClickListener { sosTapped() }
        }
        sosWord = fr(Brand.SOS, 15f, pal.red, 800, 1).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        sosLine = label(Txt.SAY_IN_ARABIC, 11f, pal.red, 600).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        v.addView(sosWord, lp(MATCH, WRAP))
        v.addView(sosLine, lp(MATCH, WRAP, t = dp(2)))
        return v
    }

    /** «SOS» armed: filled red, and his next recording goes to Claude as Arabic, whatever Gemini hears. */
    private fun setSos(on: Boolean) {
        sosArmed = on
        val ink = if (on) 0xFFFFFFFF.toInt() else pal.red
        sos.background = ripple(if (on) pal.redFill else pal.redSoft, ink, 14)
        sosWord.setTextColor(ink)
        sosLine.setTextColor(ink)
        idle()
    }

    private fun idle() {
        if (sosArmed) notice(Txt.SOS_HINT, pal.red) else notice(Txt.HOLD_TO_TALK, pal.quiet)
    }

    /** The mic, SOS and «إنهاء» wait while a step is out. */
    private fun refresh() {
        val free = running == null && gemini != null
        ready(mic, free)
        ready(sos, free)
        ready(end, running == null)
    }

    // his turn

    private fun sosTapped() {
        when {
            gemini == null -> notice(Txt.NEED_GEMINI, pal.red)
            running != null -> notice(Txt.WAIT_TURN, pal.orangeInk)
            else -> setSos(!sosArmed)
        }
    }

    private fun canTalk(): Boolean = when {
        gemini == null -> {
            notice(Txt.NEED_GEMINI, pal.red)
            false
        }
        running != null -> {
            notice(Txt.WAIT_TURN, pal.orangeInk)
            false
        }
        else -> true
    }

    private fun recorded(pcm: ShortArray) {
        // A tap, a silence or a noise never leaves the phone (Focus 4).
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        val asSos = sosArmed
        if (asSos) setSos(false) else idle()
        run(Job.Listen(pcm, asSos))
    }

    // the network steps

    /** Sends [job] off the main thread; its answer, or its failure kept for «إعادة المحاولة», comes back here. */
    private fun run(job: Job) {
        if (work.isShutdown) return
        val token = ++jobs
        running = job
        failed = null
        waiting(job)
        refresh()
        val g = gemini
        val claude = Claude(Prefs.claudeKey(this), teacher)
        val s = scenario
        val les = lesson
        val history = talkHistory()
        val whole = wholeTalk()
        work.execute {
            var answer: Any? = null
            var error: Exception? = null
            try {
                answer = when (job) {
                    is Job.Listen -> (g ?: throw ApiError(Txt.NEED_GEMINI)).listen(Wav.wrap(job.pcm))
                    Job.Reply -> claude.talk(s, les, history)
                    is Job.Help -> claude.sos(job.ar, s, history)
                    Job.Review -> claude.bilan(whole, les)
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
            is Job.Listen -> Txt.HEARING
            Job.Reply -> Txt.REPLYING
            is Job.Help -> Txt.SOS_WORKING
            Job.Review -> Txt.BILAN_WORKING
        }
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        pending.addView(label(text, 13f, pal.quiet, 600, 2).apply {
            // His words are being heard on his side (left), the other side's answer on theirs (right).
            textAlignment = if (job is Job.Listen) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
        }, lp(MATCH, WRAP))
        toBottom()
    }

    private fun hidePending() {
        pending.removeAllViews()
        pending.visibility = View.GONE
    }

    /** A failed step: what he said is kept; «إعادة المحاولة» sends the same thing again. He may also speak again, or end. */
    private fun stopped(job: Job, a: Action) {
        failed = job
        val text = if (a is Action.Paused) a.messageAr else Txt.OFFLINE_KEPT
        pending.removeAllViews()
        pending.visibility = View.VISIBLE
        val r = row().apply {
            background = shape(pal.redSoft, dp(12).toFloat())
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }
        r.addView(label(text, 13f, pal.red, 600, 5), lp(0, WRAP, 1f))
        r.addView(mini(Txt.RETRY).apply { setOnClickListener { failed?.let { if (running == null) run(it) } } }, lp(WRAP, WRAP, l = dp(8)))
        pending.addView(r, lp(MATCH, WRAP))
        // R51: the network or a key keeps the day's conversation from running: he may move on for today.
        if (job != Job.Review) passView()?.let { pending.addView(it, lp(MATCH, WRAP, t = dp(8))) }
        toBottom()
    }

    private fun answered(job: Job, answer: Any?) {
        hidePending()
        when (job) {
            is Job.Listen -> heard(job, answer as Heard)
            Job.Reply -> replied(answer as Reply)
            is Job.Help -> helped(answer as Phrase)
            Job.Review -> reviewed(answer as Bilan)
        }
    }

    /** French is his turn (saved, measured, answered); Arabic asks for help; nothing usable is said again. */
    private fun heard(job: Job.Listen, h: Heard) {
        when (val a = if (job.sos) TalkModel.onSosHeard(h) else TalkModel.onHeard(h)) {
            is Action.Answer -> {
                val unclear = h.unclear.map { it.trim() }.filter { it.isNotEmpty() }
                lines.add(Line(true, a.fr, "", unclear))
                db.addTurn(sessionId, true, a.fr, "", null, unclear)
                add(myBubble(Heard(a.fr, unclear, "fr")))
                myTurns++
                // R35: his free French speech, for the words per minute and the pauses.
                addSpeech(TalkModel.words(a.fr), Math.round(Wav.seconds(Wav.trim(job.pcm))).toInt(), Wav.pauses(job.pcm))
                checkDone()
                run(Job.Reply)
            }
            is Action.Sos -> {
                add(myBubble(Heard(a.ar, emptyList(), if (h.lang == "fr") "fr" else "ar")))
                run(Job.Help(a.ar))
            }
            else -> notice(Txt.NOT_HEARD, pal.orangeInk) // nothing kept: he says it again
        }
    }

    private fun replied(r: Reply) {
        val line = Line(false, r.fr, r.ar, emptyList())
        lines.add(line)
        db.addTurn(sessionId, false, r.fr, r.ar, null, emptyList())
        add(otherBubble(line))
        idle()
        if (front) speak(r.fr) // the other side speaks, unless a call took the screen meanwhile
    }

    private fun helped(p: Phrase) {
        add(sosCard(p))
        notice(Txt.SOS_REPEAT, pal.orangeInk)
        if (front) speak(p.fr)
    }

    /** The day's step, as soon as ten of his turns or ten active minutes are reached; he may go on. */
    private fun checkDone() {
        val st = step() ?: return
        if (doneToday || !Completion.talk(myTurns, talkSeconds())) return
        doneToday = true
        markDone(st)
        doneNote.visibility = View.VISIBLE
    }

    // the end

    /**
     * «إنهاء»: Claude's review of the whole talk; with nothing said in French there is nothing to review. Before
     * the day's step is done it asks first (R54).
     */
    private fun endTalk() {
        if (recording) return
        if (running != null) {
            // The turn or reply on its way belongs in the review: it is awaited first.
            notice(Txt.WAIT_LEAVE, pal.orangeInk)
            return
        }
        if (step() != null && !doneToday) confirmEnd { review() } else review()
    }

    private fun review() {
        if (running != null) return
        if (myTurns == 0) finish() else run(Job.Review)
    }

    /**
     * Saves the review in the session, then opens it: the sure points (unsure = 0), Claude's doubts for the weekly
     * «للتحقق» (unsure = 1, never shown), and the phrases as chunks of his own with fresh cards.
     */
    private fun reviewed(b: Bilan) {
        checkDone()
        for (p in b.points) db.addPoint(sessionId, p.saidFr, p.betterFr, p.whyAr, false)
        for (u in b.unsure) db.addPoint(sessionId, u, "", "", true)
        keepChunks(b.chunks)
        db.saveSessionSec(sessionId, talkSeconds())
        db.endSession(sessionId, System.currentTimeMillis())
        val bilan = Intent(this, BilanActivity::class.java)
            .putExtra(BilanActivity.EXTRA_SESSION, sessionId)
            .putExtra(BilanActivity.EXTRA_SECONDS, talkSeconds())
            .putExtra(BilanActivity.EXTRA_ERROR_LINES, b.errorLines)
            .putExtra(BilanActivity.EXTRA_SCENARIO, base.id)
            .putExtra(BilanActivity.EXTRA_DAY, day.toString())
        if (!front) {
            // It opens in onResume, when he comes back.
            pendingBilan = bilan
            return
        }
        startActivity(bilan)
        finish()
    }

    /** New phrases become chunks «tk-<session>-<n>» (TALK) with fresh cards; a phrase already known is not added twice. */
    private fun keepChunks(phrases: List<Phrase>) {
        val known = db.allChunks(bundle).map { norm(it.fr) }.toHashSet()
        var n = 0
        for (p in phrases) {
            if (!known.add(norm(p.fr))) continue
            n++
            val chunk = Chunk(BilanActivity.chunkPrefix(sessionId) + n, p.fr, p.ar, Source.TALK, null)
            db.addChunk(chunk)
            Lexicon.giveCards(db, listOf(chunk), day) // R56: at most 6 new a day
        }
    }

    private fun norm(s: String) = s.trim().lowercase()

    companion object {
        /** A [TalkMode] name. */
        const val EXTRA_MODE = "mode"
        /** A scenario chosen in the «تحدّث» tab. */
        const val EXTRA_SCENARIO = "scenario"
        private const val SESSION = "session"
        private const val SCENARIO = "scenarioId"
        private const val SOS_ARMED = "sos"
        private const val PENDING_BILAN = "pendingBilan"
        private const val MAX_UNCLEAR = 3

        /**
         * The scenario a conversation of [mode] opened from the home takes on [day]: the one he asked to do again
         * that day, else [TalkModel.scenarioFor] with yesterday's scenario. The home shows its title.
         */
        fun planned(ctx: Context, db: Db, all: List<Scenario>, mode: TalkMode, day: LocalDate): Scenario? {
            if (all.isEmpty()) return null
            if (mode == TalkMode.SCENARIO) {
                val again = Prefs.repeatFor(ctx, day)?.first
                all.firstOrNull { it.id == again && it.id != TalkModel.TEST_ID }?.let { return it }
            }
            return TalkModel.scenarioFor(day, mode, 0, all, db.lastScenarioId(day.minusDays(1)))
        }
    }
}
