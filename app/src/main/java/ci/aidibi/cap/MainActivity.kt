package ci.aidibi.cap

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.time.LocalDate

/**
 * The app's shell: one tab's page above a bottom bar of four tabs (اليوم، تحدّث، المفردات، التقدّم; the
 * meetings tab comes in v2). Each page is built again on resume, since steps are done in other screens.
 */
class MainActivity : Activity() {
    private lateinit var pal: Pal
    private lateinit var db: Db
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private val bundle: ContentBundle by lazy { Content.fromAssets(this) }
    private var tab = 0
    /** The home last built, to know whether it showed the red sync card (R61). */
    private var home: HomeScreen? = null
    private var lex = LexState()
    private var voice: Voice? = null
    private val player: Player by lazy { Player(this) } // the recordings on «التقدّم»
    private var gemini: Gemini? = null
    private var fetchingFrom: View? = null // the speaker showing «…» while its voice is fetched (R52)
    private val explainer: Explainer by lazy { Explainer(this, pal, db, bundle) { fr, speed, v -> speak(fr, v, speed) } }
    private var opening = false // a screen is being opened: a second tap must not open another

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        db = Db(this)
        Prefs.firstDay(this) // the first start is day one
        tab = b?.getInt("tab") ?: 0
        lex.tab = b?.getString("lexTab")?.let { name -> LexTab.values().firstOrNull { it.name == name } }
        lex.query = b?.getString("lexQuery") ?: ""
        build()
        Reminders.schedule(this)
        askToNotify()
    }

    /** Once, on the first start (Android 13+). Refused, the app works the same and the widget is the signal. */
    private fun askToNotify() {
        if (Build.VERSION.SDK_INT < 33 || Prefs.askedToNotify(this)) return
        Prefs.setAskedToNotify(this)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
    }

    override fun onResume() {
        super.onResume()
        opening = false
        // Light or dark was changed in Settings while this screen was behind it.
        if (Pal(this).night != pal.night) {
            recreate()
            return
        }
        render()
        Widget.update(this) // after render, which may have just given today's mission
        // Here, not in onCreate: the launcher, widget and reminders resume a screen that may be days old. A red sync
        // card (R61), drawn before this sync ends, goes away once it works.
        SyncJob.run(this) { failed -> if (failed == null && tab == 0 && home?.warnedSync == true && !isDestroyed) render() }
        prefetch()
    }

    /**
     * R52: with a Gemini key, today's lesson (template, examples, model sentence, its short lines) and the
     * listening sentences are voiced ahead in the background, so they play at once later on a weak network.
     */
    private fun prefetch() {
        if (Prefs.geminiKey(this).isBlank()) return
        val today = LocalDate.now()
        val first = Prefs.firstDay(this)
        val logs = db.days(minOf(first, today), today)
        val plan = DayPlan.build(HomeModel.dayInput(today, first, logs, Prefs.times(this), light = today in Prefs.lightDays(this)))
        val focus = (db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT).focusLessonIds
        val n = HomeModel.lessonOfDay(plan, logs, today, bundle.order, focus)
        val lesson = bundle.lesson(n)
        val texts = ArrayList<String>()
        lesson?.let { l ->
            texts += LessonText.templateSpeech(l)
            texts += l.examples.map { it.fr }
            texts += l.tryExpectedFr
        }
        val chunks = db.allChunks(bundle)
        val kept = db.listenDay(today)?.ids
        val listen = if (kept != null) {
            val byId = chunks.associateBy { it.id }
            kept.mapNotNull { byId[it] }
        } else {
            // as the listening will choose them, nothing saved
            val taught = HomeModel.taught(logs, today, n)
            LexiconModel.listenSet(db.cards(), chunks.filter { Curriculum.ready(it, taught) }, n, today)
        }
        texts += listen.map { it.fr }
        // Last, the short lines of the lesson: «je suis», «tu es»…
        for (b in lesson?.blocks.orEmpty()) when (b) {
            is Block.Show -> texts += b.line.fr
            is Block.Rows -> texts += b.lines.map { LexiconModel.speech(it.fr) }
            else -> Unit
        }
        Prefetch.run(this, texts)
    }

    override fun onPause() {
        super.onPause()
        quiet()
    }

    override fun onDestroy() {
        explainer.close()
        quiet()
        db.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
        out.putString("lexTab", lex.tab?.name)
        out.putString("lexQuery", lex.query)
    }

    /** Back from another tab returns to «اليوم»; from «اليوم» it leaves the app. */
    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (tab != 0) go(0) else super.onBackPressed()
    }

    private fun build() {
        paintBars(pal)
        val root = column().apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        content = FrameLayout(this)
        root.addView(content, lp(MATCH, 0, 1f))
        root.addView(View(this).apply { setBackgroundColor(pal.line) }, lp(MATCH, dp(1)))
        nav = row().apply {
            setBackgroundColor(pal.card)
            setPadding(dp(6), 0, dp(6), 0)
        }
        root.addView(nav, lp(MATCH, dp(72)))
        setContentView(root)
    }

    private fun go(t: Int) {
        if (t != tab) lex = LexState() // «المفردات» opens on its default chip again
        tab = t
        render()
    }

    private fun render() {
        player.stop()
        explainer.close()
        content.removeAllViews()
        // On a wide screen (an unfolded phone, landscape) the page stays readable and centred.
        val wide = resources.displayMetrics.widthPixels > dp(680)
        val width = if (wide) dp(640) else MATCH
        if (tab == 2) {
            // It scrolls its own rows, so it is not put in a ScrollView.
            val words = LexiconScreen(this, pal, db, bundle, lex, ::openReview, { fr, v -> speak(fr, v) }, explainer::open).build()
            content.addView(words, FrameLayout.LayoutParams(width, MATCH, Gravity.CENTER_HORIZONTAL))
            renderNav()
            return
        }
        val page = when (tab) {
            0 -> HomeScreen(this, pal, db, bundle, ::openSettings, ::start, ::missionUsed, { fr, v -> speak(fr, v) }, ::reopen, explainer, ::open, ::render)
                .also { home = it }.build()
            1 -> TalkTab(this, pal, bundle, ::openTalk).build()
            else -> ProgressScreen(this, pal, db, player) { open(DayActivity.of(this, it)) }.build()
        }
        content.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(page, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        }, FrameLayout.LayoutParams(MATCH, MATCH))
        renderNav()
    }

    private fun renderNav() {
        nav.removeAllViews()
        fun item(i: Int, res: Int, name: String) {
            val on = i == tab
            val color = if (on) pal.accent else pal.quiet
            val v = column().apply {
                gravity = Gravity.CENTER
                minimumWidth = dp(64)
                minimumHeight = dp(48)
                background = ripple(0, pal.accent, 16)
                contentDescription = name
                isSelected = on
                isClickable = true
                isFocusable = true
                setOnClickListener { go(i) }
            }
            v.addView(icon(res, color, 22), lp(dp(22), dp(22)))
            v.addView(label(name, 11f, color, 600).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(WRAP, WRAP, t = dp(4)))
            nav.addView(v, lp(0, MATCH, 1f, t = dp(6), b = dp(6)))
        }
        item(0, R.drawable.ic_sun, Txt.TAB_TODAY)
        item(1, R.drawable.ic_chat, Txt.TAB_TALK)
        item(2, R.drawable.ic_book, Txt.TAB_WORDS)
        item(3, R.drawable.ic_chart, Txt.TAB_PROGRESS)
    }

    /** «ابدأ»: each step to its screen. */
    private fun start(s: Step, lessonNo: Int) {
        when (s.kind) {
            StepKind.LESSON -> open(Intent(this, LessonActivity::class.java).putExtra(LessonActivity.EXTRA_LESSON, lessonNo))
            StepKind.MON_JOUR -> open(Intent(this, MonJourActivity::class.java))
            StepKind.LISTEN -> open(Intent(this, ListenActivity::class.java))
            StepKind.REVIEW -> openReview()
            else -> TalkModel.modeFor(s.kind, LocalDate.now())?.let { openTalk(it, null) } ?: soon()
        }
    }

    /**
     * A finished step touched: its screen, to look at it again. A conversation opens with its day (the lines, the
     * review, or the review still to ask for); the mission is taken apart.
     */
    private fun reopen(s: Step, lessonNo: Int) {
        fun again(screen: Class<*>) = Intent(this, screen).putExtra(PracticeActivity.EXTRA_REVIEW, true)
        when (s.kind) {
            StepKind.LESSON -> open(again(LessonActivity::class.java).putExtra(LessonActivity.EXTRA_LESSON, lessonNo))
            StepKind.MON_JOUR -> open(again(MonJourActivity::class.java))
            StepKind.LISTEN -> open(again(ListenActivity::class.java))
            StepKind.REVIEW -> open(again(ReviewActivity::class.java))
            // Told but never heard (no network): the recorder again. Heard: his day, so that nothing replaces it.
            StepKind.RACONTE -> if (db.raconteFor(LocalDate.now()) == null) openTalk(TalkMode.RACONTE, null) else openDay()
            StepKind.TALK -> {
                val today = LocalDate.now()
                // Sunday's test still waiting to be sent has its button on its own screen.
                val unsent = TalkModel.modeFor(StepKind.TALK, today) == TalkMode.SUNDAY_TEST && db.test(today)?.words == 0
                if (unsent) openTalk(TalkMode.SUNDAY_TEST, null) else openDay()
            }
            StepKind.MAKEUP -> openDay()
            StepKind.MISSION -> db.missionFor(LocalDate.now())?.let { id -> bundle.chunks.firstOrNull { it.id == id } }?.let { explainer.open(it.fr, it.ar) }
        }
    }

    /** Opens one screen; a double tap before this one is left behind opens nothing more (item 14). */
    private fun open(i: Intent) {
        if (opening) return
        opening = true
        startActivity(i)
    }

    private fun openDay() = open(DayActivity.of(this, LocalDate.now()))

    private fun openReview() = open(Intent(this, ReviewActivity::class.java))

    /**
     * The talk screens: a conversation (the day's, a makeup, or [scenarioId] chosen in the «تحدّث» tab), or the
     * long recordings of the story and Sunday's test.
     */
    private fun openTalk(mode: TalkMode, scenarioId: String?) {
        val screen = if (mode == TalkMode.RACONTE || mode == TalkMode.SUNDAY_TEST) RaconteActivity::class.java else TalkActivity::class.java
        open(Intent(this, screen).putExtra(TalkActivity.EXTRA_MODE, mode.name).putExtra(TalkActivity.EXTRA_SCENARIO, scenarioId))
    }

    /** «استعملتُها»: the mission's time of use, and the step done for today. */
    private fun missionUsed(c: Chunk) {
        val today = LocalDate.now()
        db.saveMission(today, c.id) // kept if one was already given today
        db.markMissionUsed(today, System.currentTimeMillis())
        val d = db.day(today)
        db.saveDay(d.copy(missionUsed = true, doneSteps = d.doneSteps + StepKind.MISSION.name))
        render()
    }

    private fun openSettings() = open(Intent(this, SettingsActivity::class.java))

    private fun soon() {
        Toast.makeText(this, Txt.SOON, Toast.LENGTH_SHORT).show()
    }

    /**
     * Says the French aloud with the saved Gemini key and voice (the phone's French voice when there is none);
     * [from], the speaker tapped, shows «…» until the sound starts.
     */
    private fun speak(fr: String, from: View? = null, speed: Float = 1f) {
        // R63: a second touch on what is speaking, or being fetched, stops it.
        if (from != null && fr == speakingFr) {
            voice?.stop()
            fetching(null)
            stopped()
            return
        }
        val g = gemini ?: Prefs.gemini(this).also { gemini = it }
        val v = voice ?: Voice(this, g).also { voice = it }
        stopped()
        fetching(from)
        speakingFr = fr
        speakingFrom = from
        v.say(fr, speed, started = {
            fetching(null)
            from?.let { stopLook(it, true) }
        }) {
            fetching(null)
            stopped()
            g?.let { Prefs.saveModels(this, it) }
        }
    }

    /** R63: the French speaking now, or being fetched, and the speaker touched for it. */
    private var speakingFr: String? = null
    private var speakingFrom: View? = null

    /** The speaker that was speaking looks like a speaker again. */
    private fun stopped() {
        speakingFrom?.let { stopLook(it, false) }
        speakingFrom = null
        speakingFr = null
    }

    private fun fetching(v: View?) {
        fetchingFrom?.let { loading(it, false, pal.accent) }
        fetchingFrom = v
        v?.let { loading(it, true, pal.accent) }
    }

    /** Stops any sound, keeps the Gemini models found, and lets go of the voice; the next tap builds it again from Prefs. */
    private fun quiet() {
        fetching(null)
        stopped()
        player.stop()
        gemini?.let { Prefs.saveModels(this, it) }
        voice?.release()
        voice = null
        gemini = null
    }

    private companion object {
        const val REQ_NOTIFY = 2
    }
}
