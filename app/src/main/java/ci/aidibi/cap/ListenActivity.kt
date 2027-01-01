package ci.aidibi.cap

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «الاستماع والترديد» (13:00): twelve sentences from his work, one at a time. Each plays when it appears; he holds
 * «ردّد» and says it back. With a Gemini key the repeat counts when 60 % of the words were heard; without one, or
 * when Gemini cannot be reached or refuses, a usable recording counts. «تخطّ» moves on without counting, and the
 * sentences left come round again. A sentence missed twice counts at the next repeat. The day's set and what was
 * repeated are kept in the database, so leaving and coming back goes on where he was; the step is saved as soon as
 * all are repeated, and «تمّ» closes the screen.
 */
class ListenActivity : PracticeActivity() {
    private var items: List<Chunk> = emptyList()
    private val counted = HashSet<String>()
    private val misses = HashMap<String, Int>() // per sentence: answers from Gemini with too few of its words
    private var lessonNo = 0
    private var index = 0

    private lateinit var scroll: ScrollView
    private var fill: View? = null
    private lateinit var sub: TextView
    private lateinit var page: LinearLayout
    private lateinit var heardSlot: LinearLayout
    private lateinit var status: TextView
    private lateinit var total: TextView
    private lateinit var next: TextView

    override val recordHint: String get() = Txt.LISTEN_HINT

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val byId = db.allChunks(bundle).associateBy { it.id }
        // A set saved today under another track (the phone was just set up for someone else) names nothing here: made again.
        val row = db.listenDay(day)?.takeIf { saved -> saved.ids.any { it in byId } } ?: newDay(readyChunks())
        lessonNo = row.lessonId
        items = row.ids.mapNotNull { byId[it] }
        if (items.isEmpty()) {
            finish()
            return
        }
        counted.addAll(row.counted)
        val first = if (reviewing) 0 else items.indexOfFirst { it.id !in counted }.coerceAtLeast(0)
        index = (b?.getInt(INDEX) ?: first).coerceIn(0, items.size - 1)
        build()
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt(INDEX, index)
    }

    /**
     * The day's first visit: its sentences are chosen and kept, and the REPORT and TEST ones met for the first
     * time get their card (R41). Later visits of the day reuse them (R44).
     */
    private fun newDay(chunks: List<Chunk>): ListenDay {
        val lesson = lessonOfDay()
        val set = LexiconModel.listenSet(db.cards(), chunks, lesson, day)
        Lexicon.giveCards(db, set.filter { LexiconModel.entersByListening(it) }, day)
        return ListenDay(day, lesson, set.map { it.id }, emptySet()).also { db.saveListenDay(it) }
    }

    override fun notice(text: String, color: Int) {
        status.text = text
        status.setTextColor(color)
    }

    private fun build() {
        val (head, bar, subLine) = header(Txt.STEP_LISTEN, " ", 0f)
        fill = bar
        sub = subLine
        page = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        scroll = scaffold(head, page, withTopLine(bottom()))
    }

    private fun bottom(): View {
        val b = bottomBar()
        val r = row()
        val mic = micButton(Txt.REPEAT)
        holdToRecord(mic, { on ->
            micLook(mic, on)
            if (on) notice(Txt.RECORDING, pal.accent) else if (status.text.toString() == Txt.RECORDING) notice(Txt.LISTEN_HINT, pal.quiet)
        }) { pcm -> repeated(pcm) }
        r.addView(mic, lp(dp(68), dp(68)))
        val t = column()
        t.addView(label(Txt.REPEAT, 15f, pal.ink, 700), lp(MATCH, WRAP))
        status = label(Txt.LISTEN_HINT, 13f, pal.quiet, 600, 3)
        t.addView(status, lp(MATCH, WRAP, t = dp(4)))
        r.addView(t, lp(0, WRAP, 1f, l = dp(10)))
        b.addView(r, lp(MATCH, WRAP))
        total = label("", 13f, pal.quiet, 600, 2)
        b.addView(total, lp(MATCH, WRAP, t = dp(10)))
        next = outlined(Txt.SKIP).apply { setOnClickListener { forward() } }
        b.addView(next, lp(MATCH, WRAP, t = dp(10)))
        return b
    }

    /** The card of the sentence now, which plays as it appears. */
    private fun show() {
        val item = items[index]
        page.removeAllViews()
        val c = card(pal, pal.card, 16, 16)
        c.addView(sentence(item.fr, 22f, 700, item.ar, line = 32f), lp(MATCH, WRAP))
        c.addView(label(item.ar, 15f, pal.quiet, 400, 6), lp(MATCH, WRAP, t = dp(8)))
        val r = row()
        r.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(item.fr, from = it) } }, lp(WRAP, WRAP))
        r.addView(mini(slowText()).apply { setOnClickListener { speak(item.fr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        r.addView(whyButton(item.fr, item.ar), lp(WRAP, WRAP, l = dp(6)))
        c.addView(r, lp(MATCH, WRAP, t = dp(14)))
        page.addView(c, lp(MATCH, WRAP))
        page.addView(touchHint(), lp(MATCH, WRAP, t = dp(8)))
        heardSlot = column().apply { visibility = View.GONE }
        page.addView(heardSlot, lp(MATCH, WRAP, t = dp(12)))
        notice(Txt.LISTEN_HINT, pal.quiet)
        sub.text = Txt.position(index + 1, items.size)
        scroll.scrollTo(0, 0)
        refresh()
        scroll.post { if (alive && items[index] == item) speak(item.fr) }
    }

    private fun repeated(pcm: ShortArray) {
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        val item = items[index]
        if (gemini == null) {
            count(item)
            return
        }
        notice(Txt.LISTEN_HINT, pal.quiet)
        // Missed twice already: this recording counts, whatever is heard (R42).
        if (LexiconModel.counts(false, misses[item.id] ?: 0)) count(item)
        hear(
            heardSlot, pcm,
            after = { scroll.post { if (alive) scroll.fullScroll(View.FOCUS_DOWN) } },
            onFail = { count(item) }, // offline or refused: what he recorded counts (R33)
            onBlank = { check(item, "") },
            attempt = attempt(Tries.LISTEN, item.lessonId ?: 0, item.fr),
        ) { h -> check(item, h.text) }
    }

    /** Gemini answered: the repeat counts, or it is one more miss of this sentence. */
    private fun check(item: Chunk, heard: String) {
        if (reviewing) {
            val near = LexiconModel.shadowed(item.fr, heard)
            if (item == items[index]) notice(if (near) Txt.SHADOW_GOOD else Txt.SHADOW_MISS, if (near) pal.green else pal.orangeInk)
            return
        }
        if (item.id in counted) return
        val before = misses[item.id] ?: 0
        if (LexiconModel.counts(LexiconModel.shadowed(item.fr, heard), before)) {
            count(item)
        } else {
            misses[item.id] = before + 1
            if (item == items[index]) notice(Txt.SHADOW_MISS, pal.orangeInk)
        }
    }

    private fun count(item: Chunk) {
        if (reviewing) return // it was all counted already
        counted.add(item.id)
        db.saveListenDay(ListenDay(day, lessonNo, items.map { it.id }, counted))
        if (finished()) markDone(StepKind.LISTEN) // saved even if he leaves without «تمّ»
        if (item == items[index]) notice(Txt.SHADOW_COUNTED, pal.green)
        refresh()
    }

    private fun finished() = Completion.listen(items.count { it.id in counted }, items.size)

    private fun refresh() {
        val n = items.count { it.id in counted }
        total.text = Txt.shadowCount(n, items.size)
        setProgress(fill, n.toFloat() / items.size)
        next.text = when {
            reviewing -> Txt.NEXT
            finished() -> Txt.STEP_DONE
            items[index].id in counted -> Txt.NEXT
            else -> Txt.SKIP
        }
    }

    /** To the next sentence not repeated yet, round to the start again; «تمّ» when there is none. */
    private fun forward() {
        if (recording) return
        if (reviewing) {
            index = (index + 1) % items.size
            show()
            return
        }
        if (finished()) {
            complete(StepKind.LISTEN)
            return
        }
        index = (1..items.size).map { (index + it) % items.size }.first { items[it].id !in counted }
        show()
    }

    private companion object {
        const val INDEX = "index"
    }
}
