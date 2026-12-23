package ci.aidibi.cap

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «مراجعة»: the cards due today. The Arabic is shown; he says the French (holding the mic, optional: Gemini shows
 * what it heard), shows the answer, and marks «عرفتُها» or «لم أعرفها». His tap alone moves the card, and each
 * answer is saved at once, so leaving keeps what was done.
 */
class ReviewActivity : PracticeActivity() {
    private var ids: List<String> = emptyList()
    private var byId: Map<String, Chunk> = emptyMap()
    private var index = 0 // cards answered
    private var revealed = false

    private lateinit var scroll: ScrollView
    private var fill: View? = null
    private lateinit var sub: TextView
    private lateinit var page: LinearLayout
    private lateinit var heardSlot: LinearLayout
    private lateinit var answer: LinearLayout
    private lateinit var status: TextView
    private lateinit var micRow: View
    private lateinit var buttons: LinearLayout

    override val recordHint: String get() = Txt.REVIEW_HINT

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val chunks = readyChunks() // a card waits until he has been taught what it needs
        byId = chunks.associateBy { it.id }
        ids = b?.getStringArrayList(IDS)?.filter { it in byId }
            ?: if (reviewing) LexiconModel.weakest(chunks, db.cards()).map { it.chunkId }
            else LexiconModel.due(chunks, db.cards(), day).map { it.chunkId }
        index = (b?.getInt(INDEX) ?: 0).coerceIn(0, ids.size)
        revealed = b?.getBoolean(REVEALED) ?: false
        build()
        // Nothing due: the step is done as it is.
        if (ids.isEmpty() && !reviewing) markDone(StepKind.REVIEW)
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putStringArrayList(IDS, ArrayList(ids))
        out.putInt(INDEX, index)
        out.putBoolean(REVEALED, revealed)
    }

    override fun notice(text: String, color: Int) {
        status.text = text
        status.setTextColor(color)
        status.visibility = View.VISIBLE
    }

    private fun build() {
        val (head, bar, subLine) = header(Txt.STEP_REVIEW, " ", 0f)
        fill = bar
        sub = subLine
        page = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        val b = bottomBar()
        val r = row()
        val mic = micButton(Txt.HOLD_TO_TALK)
        holdToRecord(mic, { on ->
            micLook(mic, on)
            if (on) notice(Txt.RECORDING, pal.accent) else if (status.text.toString() == Txt.RECORDING) notice(Txt.REVIEW_HINT, pal.quiet)
        }) { pcm -> said(pcm) }
        r.addView(mic, lp(dp(68), dp(68)))
        status = label(Txt.REVIEW_HINT, 13f, pal.quiet, 600, 3)
        r.addView(status, lp(0, WRAP, 1f, l = dp(10)))
        micRow = r
        b.addView(r, lp(MATCH, WRAP))
        buttons = row()
        b.addView(buttons, lp(MATCH, WRAP, t = dp(10)))
        scroll = scaffold(head, page, withTopLine(b))
    }

    private fun show() {
        page.removeAllViews()
        buttons.removeAllViews()
        setProgress(fill, if (ids.isEmpty()) 1f else index.toFloat() / ids.size)
        scroll.scrollTo(0, 0)
        if (index >= ids.size) {
            showEnd()
            return
        }
        val item = byId.getValue(ids[index])
        sub.text = Txt.position(index + 1, ids.size)
        micRow.visibility = View.VISIBLE
        notice(Txt.REVIEW_HINT, pal.quiet)
        val c = card(pal, pal.card, 16, 16)
        c.addView(label(Txt.SAY_IN_FRENCH, 12f, pal.quiet, 700), lp(MATCH, WRAP))
        c.addView(label(mixed(item.ar), 22f, pal.ink, 700, 8), lp(MATCH, WRAP, t = dp(10)))
        page.addView(c, lp(MATCH, WRAP))
        heardSlot = column().apply { visibility = View.GONE }
        page.addView(heardSlot, lp(MATCH, WRAP, t = dp(12)))
        answer = column()
        page.addView(answer, lp(MATCH, WRAP, t = dp(12)))
        if (revealed) reveal(item) else {
            buttons.addView(pill(Txt.SHOW_ANSWER, pal.accent, pal.onAccent, 15f).apply {
                setOnClickListener { if (!recording) reveal(item) }
            }, lp(0, dp(48), 1f))
        }
    }

    /** The French with its speaker, and the two marks. */
    private fun reveal(item: Chunk) {
        revealed = true
        answer.removeAllViews()
        val c = row().apply {
            background = shape(pal.accentSoft, dp(16).toFloat())
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        c.addView(sentence(item.fr, 20f, 700, item.ar, line = 29f), lp(0, WRAP, 1f))
        c.addView(iconButton(R.drawable.ic_speaker, pal.card, pal.accent, Txt.LISTEN_PHRASE).apply {
            setOnClickListener { speak(LexiconModel.speech(item.fr), from = it) }
        }, lp(dp(44), dp(44), l = dp(12)))
        answer.addView(c, lp(MATCH, WRAP))
        val under = row()
        under.addView(whyButton(item.fr, item.ar), lp(WRAP, WRAP))
        under.addView(touchHint(), lp(0, WRAP, 1f, l = dp(10)))
        answer.addView(under, lp(MATCH, WRAP, t = dp(10)))
        buttons.removeAllViews()
        buttons.addView(pill(Txt.DID_NOT_KNOW, pal.redSoft, pal.red, 15f).apply { setOnClickListener { mark(false) } }, lp(0, dp(48), 1f))
        buttons.addView(pill(Txt.KNEW, pal.green, pal.onGreen, 15f).apply { setOnClickListener { mark(true) } }, lp(0, dp(48), 1f, l = dp(10)))
        scroll.post { if (alive) scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun mark(knew: Boolean) {
        if (recording || !revealed || index >= ids.size) return
        // Practised again after the day's review: no box moves, or a card would climb twice in a day.
        if (!reviewing) db.cards().firstOrNull { it.chunkId == ids[index] }?.let { db.saveCard(Srs.review(it, knew, day)) }
        index++
        revealed = false
        show()
    }

    private fun said(pcm: ShortArray) {
        if (index >= ids.size) return
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        if (gemini == null) {
            notice(Txt.GEMINI_TO_HEAR, pal.quiet)
            return
        }
        notice(Txt.REVIEW_HINT, pal.quiet)
        val item = byId.getValue(ids[index])
        hear(heardSlot, pcm, attempt = attempt(Tries.REVIEW, item.lessonId ?: 0, item.fr))
    }

    private fun showEnd() {
        micRow.visibility = View.GONE
        sub.visibility = View.GONE
        val text = if (ids.isEmpty()) Txt.NOTHING_DUE else Txt.reviewDone(ids.size)
        page.addView(label(text, 20f, pal.ink, 700, 4), lp(MATCH, WRAP, t = dp(24)))
        buttons.addView(pill(Txt.STEP_DONE, pal.accent, pal.onAccent, 15f).apply {
            setOnClickListener { if (Completion.review(index, ids.size)) complete(StepKind.REVIEW) }
        }, lp(0, dp(48), 1f))
    }

    private companion object {
        const val IDS = "ids"
        const val INDEX = "index"
        const val REVEALED = "revealed"
    }
}
