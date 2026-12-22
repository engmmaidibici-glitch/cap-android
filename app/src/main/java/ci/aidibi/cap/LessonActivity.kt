package ci.aidibi.cap

import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «درس اليوم», as artboard «2 · درس اليوم»: the rule in Arabic, the template with its speaker, two examples from
 * his work, the trap, then «جرّب بصوتك»: he holds the mic and says the sentence. A usable recording is a try
 * (R33), even offline; with a Gemini key, «سمعتُك تقول:» shows what was heard, and the model sentence sits below
 * it so he compares by himself: nothing is marked right or wrong here. «فهمت · التالي» saves the lesson.
 */
class LessonActivity : PracticeActivity() {
    private lateinit var lesson: Lesson
    private var tries = 0
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var next: TextView
    private lateinit var mic: LinearLayout
    private lateinit var result: LinearLayout
    private lateinit var heardSlot: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val lessons = bundle.lessons
        if (lessons.isEmpty()) {
            finish()
            return
        }
        val id = intent.getIntExtra(EXTRA_LESSON, 1)
        lesson = lessons.firstOrNull { it.id == id } ?: lessons.first()
        tries = b?.getInt(TRIES) ?: 0
        build()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt(TRIES, tries)
    }

    override fun notice(text: String, color: Int) {
        status.text = text
        status.setTextColor(color)
    }

    private fun build() {
        val count = bundle.lessons.size
        val sub = Txt.lessonOf(lesson.id, count) + HomeModel.SEP + Txt.minutes(StepKind.LESSON.minutes)
        val (head, _) = header(Txt.STEP_LESSON, sub, lesson.id.toFloat() / count)

        val page = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        page.addView(label(lesson.titleAr, 22f, pal.ink, 700, 4), lp(MATCH, WRAP))
        page.addView(label(mixed(lesson.explainAr), 15f, body, 400, 30).apply { setLineHeight(sp(25.5f)) }, lp(MATCH, WRAP, t = dp(12)))
        page.addView(templateCard(), lp(MATCH, WRAP, t = dp(12)))
        page.addView(label(Txt.FROM_WORK, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(12)))
        lesson.examples.forEachIndexed { i, ex -> page.addView(exampleCard(ex), lp(MATCH, WRAP, t = dp(if (i == 0) 12 else 8))) }
        page.addView(trapCard(), lp(MATCH, WRAP, t = dp(12)))
        result = column().apply { visibility = View.GONE }
        page.addView(result, lp(MATCH, WRAP, t = dp(12)))

        scroll = scaffold(head, page, withTopLine(bar()))
        if (tries > 0) showModel() // back after the screen was rebuilt
        refreshNext()
    }

    private fun speakerButton(desc: String, fill: Int, glyph: Int, say: () -> String): View =
        iconButton(R.drawable.ic_speaker, fill, pal.accent, desc, glyph = glyph).apply { setOnClickListener { speak(say(), from = it) } }

    private fun templateCard(): View {
        val c = row().apply {
            background = shape(pal.accentSoft, dp(16).toFloat())
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val t = column()
        t.addView(label(Txt.TEMPLATE, 12f, pal.accent, 700), lp(MATCH, WRAP))
        t.addView(fr(lesson.templateFr, 22f, pal.ink, 800).apply { setLineHeight(sp(28f)) }, lp(MATCH, WRAP, t = dp(4)))
        t.addView(label(lesson.templateAr, 14f, body, 400, 4), lp(MATCH, WRAP, t = dp(2)))
        c.addView(t, lp(0, WRAP, 1f))
        // R30b: whole French only, never «…» or "+ infinitif" aloud.
        c.addView(speakerButton(Txt.LISTEN_TEMPLATE, pal.card, 20) { LessonText.templateSpeech(lesson) }, lp(dp(44), dp(44), l = dp(12)))
        return c
    }

    private fun exampleCard(ex: Phrase): View {
        val c = row().apply {
            background = shape(pal.card, dp(14).toFloat())
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val t = column()
        t.addView(fr(ex.fr, 15f, pal.ink, 600), lp(MATCH, WRAP))
        t.addView(label(ex.ar, 13f, pal.quiet, 400, 4), lp(MATCH, WRAP, t = dp(2)))
        c.addView(t, lp(0, WRAP, 1f))
        c.addView(speakerButton(Txt.LISTEN_EXAMPLE, pal.accentSoft, 18) { ex.fr }, lp(dp(44), dp(44), l = dp(10)))
        return c
    }

    private fun trapCard(): View {
        val c = column().apply {
            background = shape(pal.redSoft, dp(16).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(label(Txt.WATCH_OUT, 13f, pal.red, 700), lp(MATCH, WRAP))
        fun line(word: String, wordColor: Int, sentence: TextView): View = row().apply {
            gravity = Gravity.TOP
            addView(label(word, 13f, wordColor, 700).apply { minWidth = dp(28) }, lp(WRAP, WRAP))
            addView(sentence, lp(0, WRAP, 1f, l = dp(8)))
        }
        val wrong = fr(lesson.trap.wrongFr, 15f, pal.red, 400).apply { paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG }
        c.addView(line(Txt.WRONG, pal.red, wrong), lp(MATCH, WRAP, t = dp(6)))
        c.addView(line(Txt.RIGHT, pal.green, fr(lesson.trap.rightFr, 15f, pal.green, 700)), lp(MATCH, WRAP, t = dp(6)))
        if (lesson.trap.noteAr.isNotBlank()) c.addView(label(mixed(lesson.trap.noteAr), 13f, body, 400, 6), lp(MATCH, WRAP, t = dp(6)))
        return c
    }

    /** «جرّب بصوتك»: the mic and the sentence to say, a status line, then «فهمت · التالي». */
    private fun bar(): View {
        val b = bottomBar()
        val r = row()
        mic = micButton(Txt.TRY_VOICE)
        holdToRecord(mic, { on ->
            micLook(mic, on)
            if (on) notice(Txt.RECORDING, pal.accent) else if (status.text.toString() == Txt.RECORDING) notice(Txt.HOLD_TO_TALK, pal.quiet)
        }) { pcm -> tried(pcm) }
        r.addView(mic, lp(dp(68), dp(68))) // 56 dp and its soft ring, drawn inside the button
        val t = column()
        t.addView(label(Txt.TRY_VOICE, 12f, pal.quiet, 700), lp(MATCH, WRAP))
        t.addView(label(lesson.tryPromptAr, 15f, pal.ink, 600, 4), lp(MATCH, WRAP, t = dp(2)))
        r.addView(t, lp(0, WRAP, 1f, l = dp(6)))
        b.addView(r, lp(MATCH, WRAP))
        status = label(Txt.HOLD_TO_TALK, 13f, pal.quiet, 600, 3)
        b.addView(status, lp(MATCH, WRAP, t = dp(10)))
        next = outlined(Txt.GOT_IT_NEXT).apply {
            setOnClickListener {
                if (Completion.lesson(tries)) {
                    Lexicon.cardLesson(db, db.allChunks(bundle), lesson.id, day) // R41: its phrases enter the review
                    complete(StepKind.LESSON, lesson.id)
                } else {
                    notice(Txt.TRY_FIRST, pal.orangeInk)
                }
            }
        }
        b.addView(next, lp(MATCH, WRAP, t = dp(12)))
        return b
    }

    private fun refreshNext() = ready(next, Completion.lesson(tries))

    /** A usable recording counts as a try, sent or not; a silent or too short one is not sent at all. */
    private fun tried(pcm: ShortArray) {
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        tries++
        refreshNext()
        showModel()
        if (gemini == null) {
            notice(Txt.TRY_COUNTED + " " + Txt.GEMINI_TO_HEAR, pal.quiet)
        } else {
            notice(Txt.TRY_COUNTED, pal.quiet)
        }
        hear(heardSlot, pcm, after = ::toBottom)
        toBottom()
    }

    /** What was heard, then the model sentence with its speaker. */
    private fun showModel() {
        if (result.childCount > 0) return
        result.visibility = View.VISIBLE
        heardSlot = column().apply { visibility = View.GONE }
        result.addView(heardSlot, lp(MATCH, WRAP, b = dp(10)))
        val c = card(pal)
        c.addView(label(Txt.MODEL_SENTENCE, 12f, pal.quiet, 700), lp(MATCH, WRAP))
        val r = row()
        r.addView(fr(lesson.tryExpectedFr, 15f, pal.ink, 600), lp(0, WRAP, 1f))
        r.addView(speakerButton(Txt.LISTEN_MODEL, pal.accentSoft, 18) { lesson.tryExpectedFr }, lp(dp(44), dp(44), l = dp(10)))
        c.addView(r, lp(MATCH, WRAP, t = dp(6)))
        result.addView(c, lp(MATCH, WRAP))
    }

    private fun toBottom() {
        scroll.post { if (alive) scroll.fullScroll(View.FOCUS_DOWN) }
    }

    companion object {
        /** The lesson to take, already kept within the lessons that exist by the home screen. */
        const val EXTRA_LESSON = "lesson"
        private const val TRIES = "tries"
    }
}
