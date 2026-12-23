package ci.aidibi.cap

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/**
 * One day looked at again: its conversations with their reviews and every line said, the evening story and its
 * better version, the phrases of Mon jour, and each try as it was heard with its verdict. A review or a better
 * version that never came can be asked for here, whatever the day. Nothing of the day's steps changes.
 */
class DayActivity : PracticeActivity() {
    private lateinit var shown: LocalDate
    private lateinit var page: LinearLayout
    private lateinit var status: TextView
    private var asking = false
    private var askedAt = 0L
    private val unfolded = HashSet<Long>() // the conversations whose lines are shown

    override fun notice(text: String, color: Int) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
        status.visibility = View.VISIBLE
    }

    /** An answer on its way is paid for: he waits for it. */
    override fun canLeave(): Boolean {
        if (!asking || stuck(askedAt, deep = true)) return true
        notice(Txt.WAIT_LEAVE, pal.orangeInk)
        return false
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        shown = intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: day
        val head = header(Txt.dayTitle(shown), Txt.REVIEWING, null).first
        page = column().apply {
            setPadding(dp(16), dp(14), dp(16), dp(20))
            clipChildren = false
        }
        val bar = bottomBar()
        status = label("", 13f, pal.quiet, 600, 4).apply { visibility = View.GONE }
        bar.addView(status, lp(MATCH, WRAP, b = dp(10)))
        bar.addView(outlined(Txt.CLOSE).apply { setOnClickListener { if (canLeave()) finish() } }, lp(MATCH, WRAP))
        scaffold(head, page, withTopLine(bar))
        render()
    }

    private fun render() {
        page.removeAllViews()
        for (s in db.sessions(shown, shown)) if (s.kind != Db.KIND_RACONTE) talk(s)
        story()
        phrases()
        tries()
        if (page.childCount == 0) page.addView(label(Txt.DAY_NOTHING, 15f, pal.quiet, 500, 3), lp(MATCH, WRAP, t = dp(20)))
    }

    private fun title(text: String) {
        page.addView(label(text, 17f, pal.ink, 700, 3), lp(MATCH, WRAP, t = dp(if (page.childCount == 0) 0 else 26)))
    }

    private fun quiet(text: String, top: Int = 8) = page.addView(label(text, 13f, pal.quiet, 600, 3), lp(MATCH, WRAP, t = dp(top)))

    // the conversations

    private fun talk(s: SessionRow) {
        val lines = db.turns(s.id)
        val mine = lines.count { it.fromMe }
        if (mine == 0) return
        val scenario = bundle.scenarios.firstOrNull { it.id == s.scenarioId }
        val kind = when (s.kind) {
            Db.KIND_TEST -> Txt.TEST_TITLE
            Db.KIND_MAKEUP -> Txt.STEP_MAKEUP
            else -> Txt.STEP_TALK
        }
        title(if (scenario == null || s.kind == Db.KIND_TEST) kind else kind + ": " + scenario.titleAr)
        if (s.kind != Db.KIND_TEST) {
            val parts = mutableListOf(Txt.minutesShort(TalkModel.minutes(s.activeSec)), Txt.linesOf(mine))
            TalkModel.withoutError(mine, s.errorLines)?.let { parts += Txt.noErrorOf(it) }
            quiet(parts.joinToString(HomeModel.SEP), 4)
            if (s.ended) points(db.points(s.id))
            else if (!Reviews.waits(db, s, day)) quiet(Txt.TALK_OPEN, 12)
            else ask(Txt.BILAN_MISSING, Txt.ASK_BILAN, Txt.BILAN_WORKING) { claude ->
                val lesson = Reviews.lessonBy(db, bundle, Prefs.firstDay(this), shown)
                val turns = lines.map { Turn(it.fromMe, it.fr) }
                val call: () -> Bilan = { claude.bilan(turns, lesson) }
                call to { b: Any -> Reviews.keep(db, bundle, s.id, b as Bilan, day) }
            }
        }
        val open = s.id in unfolded
        page.addView(row().apply {
            addView(mini(if (open) Txt.HIDE_LINES else Txt.SHOW_LINES).apply {
                setOnClickListener {
                    if (!unfolded.remove(s.id)) unfolded.add(s.id)
                    render()
                }
            }, lp(WRAP, WRAP))
        }, lp(MATCH, WRAP, t = dp(12)))
        if (!open) return
        for (l in lines) {
            if (l.fromMe) {
                page.addView(heardBubble(Heard(l.fr, l.unclear, "fr")), lp(MATCH, WRAP, l = dp(32), t = dp(10)))
            } else {
                val c = card(pal, pal.card, 16, 12)
                scenario?.let { c.addView(label(it.roleAr, 12f, pal.quiet, 700, 2), lp(MATCH, WRAP, b = dp(6))) }
                c.addView(sentence(l.fr, 15f, 500, l.ar, line = 23f, left = true), lp(MATCH, WRAP))
                if (l.ar.isNotBlank()) c.addView(label(l.ar, 13f, body, 400, 12), lp(MATCH, WRAP, t = dp(6)))
                c.addView(sounds(l.fr, l.ar), lp(MATCH, WRAP, t = dp(8)))
                page.addView(c, lp(MATCH, WRAP, t = dp(10), r = dp(32)))
            }
        }
    }

    private fun sounds(fr: String, ar: String): View = Flow(this, dp(6)).apply {
        addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(fr, from = it) } })
        addView(mini(slowText()).apply { setOnClickListener { speak(fr, 0.7f, from = it) } })
        addView(whyButton(fr, ar))
    }

    private fun points(points: List<Point>) {
        quiet(if (points.isEmpty()) Txt.NO_POINTS else Txt.pointsTitle(points.size), 12)
        for (p in points) page.addView(pointCard(p), lp(MATCH, WRAP, t = dp(10)))
    }

    // the story

    private fun story() {
        val (heard, better) = db.raconteFor(shown) ?: return
        title(Txt.STEP_TELL)
        if (heard.isNotBlank()) page.addView(heardBubble(Heard(heard.trim(), emptyList(), "fr")), lp(MATCH, WRAP, t = dp(10)))
        if (better.isBlank()) {
            if (heard.isNotBlank()) ask(Txt.BETTER_MISSING, Txt.ASK_BETTER, Txt.BETTER_WORKING) { claude ->
                val call: () -> Raconte = { claude.raconte(heard.trim()) }
                call to { r: Any -> Reviews.keepStory(db, shown, 0L, heard, r as Raconte) }
            }
            return
        }
        val c = card(pal, pal.greenSoft, 16, 14)
        c.addView(label(Txt.BETTER_VERSION, 13f, pal.green, 700), lp(MATCH, WRAP))
        c.addView(sentence(better.trim(), 15f, 500, line = 23f, left = true), lp(MATCH, WRAP, t = dp(8)))
        c.addView(row().apply {
            addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(better.trim(), from = it) } }, lp(WRAP, WRAP))
            addView(mini(slowText()).apply { setOnClickListener { speak(better.trim(), 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        }, lp(MATCH, WRAP, t = dp(10)))
        page.addView(c, lp(MATCH, WRAP, t = dp(12)))
        Reviews.storySession(db, shown)?.let { points(db.points(it)) }
    }

    /**
     * What is missing, and the button that asks Claude for it. [job] gives, on the main thread, the call to make
     * off it and what to do with its answer.
     */
    private fun ask(why: String, button: String, working: String, job: (Claude) -> Pair<() -> Any, (Any) -> Unit>) {
        val c = card(pal, pal.orangeSoft, 14, 12)
        val line = label(why, 14f, pal.orangeInk, 600, 5)
        c.addView(line, lp(MATCH, WRAP))
        val go = pill(button, pal.accent, pal.onAccent)
        go.setOnClickListener {
            if (asking || work.isShutdown) return@setOnClickListener
            if (Prefs.claudeKey(this).isBlank()) {
                line.text = mixed(Txt.ADD_CLAUDE_KEY)
                return@setOnClickListener
            }
            asking = true
            askedAt = SystemClock.elapsedRealtime()
            ready(go, false)
            line.text = mixed(working)
            val (call, keep) = job(Brain.of(this, db, bundle, day))
            work.execute {
                var got: Any? = null
                var error: String? = null
                try {
                    got = call()
                } catch (e: Offline) {
                    error = Txt.OFFLINE
                } catch (e: ApiError) {
                    error = e.userMessageAr
                } catch (e: Exception) {
                    error = Txt.UNEXPECTED
                }
                runOnUiThread {
                    asking = false
                    if (!alive) return@runOnUiThread
                    val answer = got
                    if (answer != null) {
                        keep(answer)
                        sundaySync() // the week's report changed
                        status.visibility = View.GONE
                        render()
                    } else {
                        ready(go, true)
                        line.text = mixed(error ?: Txt.UNEXPECTED)
                    }
                }
            }
        }
        c.addView(go, lp(MATCH, dp(44), t = dp(10)))
        page.addView(c, lp(MATCH, WRAP, t = dp(12)))
    }

    // Mon jour and the tries

    private fun phrases() {
        val mine = db.allChunks(bundle).filter { it.id.startsWith("mj-$shown-") }
        if (mine.isEmpty()) return
        title(Txt.STEP_SENTENCES)
        for (p in mine) {
            val c = card(pal)
            c.addView(sentence(p.fr, 16f, 600, p.ar, line = 24f), lp(MATCH, WRAP))
            c.addView(label(p.ar, 13f, pal.quiet, 400, 4), lp(MATCH, WRAP, t = dp(4)))
            c.addView(sounds(p.fr, p.ar), lp(MATCH, WRAP, t = dp(8)))
            page.addView(c, lp(MATCH, WRAP, t = dp(8)))
        }
    }

    /** What was heard of each lesson and Mon jour try, in order, the first one named as such. */
    private fun tries() {
        val all = db.tries(shown, shown).filter { it.kind == Tries.LESSON || it.kind == Tries.MON_JOUR }
        if (all.isEmpty()) return
        title(Txt.YOUR_TRIES)
        for ((target, list) in all.groupBy { it.targetFr }) {
            val c = card(pal)
            c.addView(sentence(target, 15f, 700, line = 23f), lp(MATCH, WRAP))
            list.forEachIndexed { i, t ->
                val color = when (t.verdict?.kind) {
                    VerdictKind.OK -> pal.green
                    VerdictKind.OTHER -> pal.orangeInk
                    VerdictKind.ERROR -> pal.red
                    VerdictKind.CHECK -> pal.accent
                    null -> pal.quiet
                }
                val word = when (t.verdict?.kind) {
                    VerdictKind.OK -> Txt.VERDICT_OK
                    VerdictKind.OTHER -> Txt.VERDICT_OTHER
                    VerdictKind.ERROR -> Txt.VERDICT_ERROR
                    VerdictKind.CHECK -> Txt.VERDICT_CHECK
                    null -> Txt.NOT_JUDGED
                }
                c.addView(View(this).apply { setBackgroundColor(pal.line) }, lp(MATCH, dp(1), t = dp(10), b = dp(8)))
                c.addView(label(Txt.tryNo(i + 1) + ": " + word, 12f, color, 700, 2), lp(MATCH, WRAP))
                c.addView(fr(t.heardFr, 14f, pal.ink, 500), lp(MATCH, WRAP, t = dp(4)))
                t.verdict?.whyAr?.takeIf { it.isNotBlank() }?.let { c.addView(label(mixed(it), 13f, body, 400, 6).apply { setLineHeight(sp(21f)) }, lp(MATCH, WRAP, t = dp(4))) }
            }
            page.addView(c, lp(MATCH, WRAP, t = dp(8)))
        }
    }

    companion object {
        /** The date to show, ISO; today when missing. */
        const val EXTRA_DAY = "shownDay"

        fun of(ctx: android.content.Context, date: LocalDate): Intent = Intent(ctx, DayActivity::class.java).putExtra(EXTRA_DAY, date.toString())
    }
}
