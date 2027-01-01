package ci.aidibi.cap

import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «درس اليوم»: one rule told as to a child, step by step, each piece of French in the colour of what it does and
 * said aloud when touched; then the template, two examples from his work, the trap, and the rule in one line.
 * «جرّب بصوتك»: he holds the mic and says the sentence. A usable recording is a try (R33), even offline; what was
 * heard is kept, with Claude's verdict under it, and the model sentence sits below. «فهمت · التالي» saves the
 * lesson. Opened again (from the home or «دروسي»), nothing is completed.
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
        lesson = bundle.lesson(intent.getIntExtra(EXTRA_LESSON, 0)) ?: lessons.first()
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

    private val pieces: Pieces by lazy { Pieces(this, pal) { fr, v -> speak(fr, from = v) } }

    private fun build() {
        val count = bundle.lessons.size
        val place = Txt.lessonOf(lesson.pos, count)
        val (head, _) = if (reviewing) header(place, Txt.REVIEWING, lesson.pos.toFloat() / count)
        else header(Txt.STEP_LESSON, place + HomeModel.SEP + Txt.minutes(Learner.profile.minutesOf(StepKind.LESSON)), lesson.pos.toFloat() / count)

        val page = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        page.addView(label(mixed(lesson.titleAr), 22f, pal.ink, 700, 4), lp(MATCH, WRAP))
        page.addView(told(lesson.introAr), lp(MATCH, WRAP, t = dp(12)))
        page.addView(colours(), lp(MATCH, WRAP, t = dp(14)))
        for (b in lesson.blocks) page.addView(block(b), lp(MATCH, WRAP, t = dp(14)))
        page.addView(templateCard(), lp(MATCH, WRAP, t = dp(18)))
        page.addView(label(Txt.FROM_WORK, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(18)))
        lesson.examples.forEachIndexed { i, ex -> page.addView(lineCard(ex), lp(MATCH, WRAP, t = dp(if (i == 0) 10 else 8))) }
        page.addView(trapCard(), lp(MATCH, WRAP, t = dp(14)))
        page.addView(shortCard(), lp(MATCH, WRAP, t = dp(12)))
        result = column().apply { visibility = View.GONE }
        page.addView(result, lp(MATCH, WRAP, t = dp(14)))

        scroll = scaffold(head, page, withTopLine(bar()))
        if (tries > 0) showModel() // back after the screen was rebuilt
        refreshNext()
    }

    private fun told(text: String): View = label(mixed(text), 16f, body, 400, 30).apply { setLineHeight(sp(27f)) }

    /** What each colour stands for, and that a touch says the word. */
    private fun colours(): View {
        val c = card(pal, pal.card, 14, 12)
        c.addView(label(Txt.COLOURS, 12f, pal.quiet, 600, 2), lp(MATCH, WRAP))
        c.addView(pieces.legend(Role.values().toList()), lp(MATCH, WRAP, t = dp(8)))
        c.addView(label(Txt.TAP_A_WORD, 12f, pal.quiet, 600, 2), lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun block(b: Block): View = when (b) {
        is Block.Say -> told(b.ar)
        is Block.Show -> lineCard(b.line)
        is Block.Sum -> card(pal, pal.card, 14, 12).apply { addView(pieces.sum(b), lp(MATCH, WRAP)) }
        is Block.Rows -> card(pal, pal.card, 14, 12).apply {
            b.lines.forEachIndexed { i, l ->
                if (i > 0) addView(View(context).apply { setBackgroundColor(pal.line) }, lp(MATCH, dp(1), t = dp(7), b = dp(7)))
                addView(shortLine(l), lp(MATCH, WRAP))
            }
        }
    }

    /** «je suis» in colours on the left, what it means on the right, and a speaker. */
    private fun shortLine(l: Line): View {
        val r = row()
        r.addView(label(mixed(l.ar), 14f, body, 500, 4).apply { setLineHeight(sp(21f)) }, lp(0, WRAP, 1f))
        r.addView(pieces.sentence(l.marked, 15f, gloss = false), lp(0, WRAP, 1.15f, l = dp(8)))
        r.addView(speakerButton(Txt.LISTEN_EXAMPLE, 0, 18) { LexiconModel.speech(l.fr) }, lp(dp(40), dp(40), l = dp(2)))
        return r
    }

    private fun speakerButton(desc: String, fill: Int, glyph: Int, say: () -> String): View =
        iconButton(R.drawable.ic_speaker, fill, pal.accent, desc, glyph = glyph).apply { setOnClickListener { speak(say(), from = it) } }

    private fun templateCard(): View {
        val c = card(pal, pal.accentSoft, 16, 14)
        val head = row()
        head.addView(label(Txt.TEMPLATE, 13f, pal.accent, 700), lp(0, WRAP, 1f))
        // R30b: whole French only, never «…» or "+ infinitif" aloud.
        head.addView(speakerButton(Txt.LISTEN_TEMPLATE, pal.card, 20) { LessonText.templateSpeech(lesson) }, lp(dp(44), dp(44), l = dp(12)))
        c.addView(head, lp(MATCH, WRAP))
        c.addView(pieces.sentence(lesson.template.marked, 18f), lp(MATCH, WRAP, t = dp(8)))
        c.addView(label(lesson.templateAr, 14f, body, 500, 4), lp(MATCH, WRAP, t = dp(10)))
        return c
    }

    /** A sentence taken apart: its time, its coloured pieces, its meaning, and its two speeds. */
    private fun lineCard(l: Line): View {
        val c = card(pal, pal.card, 14, 12)
        c.addView(pieces.titled(label(l.ar, 15f, pal.ink, 600, 4), l.tense), lp(MATCH, WRAP))
        c.addView(pieces.sentence(l.marked), lp(MATCH, WRAP, t = dp(12)))
        val r = row()
        r.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(l.fr, from = it) } }, lp(WRAP, WRAP))
        r.addView(mini(slowText()).apply { setOnClickListener { speak(l.fr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        c.addView(r, lp(MATCH, WRAP, t = dp(12)))
        return c
    }

    /** The rule in one line: what to keep of the lesson. */
    private fun shortCard(): View {
        val c = card(pal, pal.greenSoft, 16, 14)
        c.addView(label(Txt.IN_SHORT, 13f, pal.green, 700), lp(MATCH, WRAP))
        c.addView(label(mixed(lesson.shortAr), 16f, pal.ink, 600, 6).apply { setLineHeight(sp(26f)) }, lp(MATCH, WRAP, t = dp(6)))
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
        val right = row()
        right.addView(line(Txt.RIGHT, pal.green, sentence(lesson.trap.rightFr, 15f, 700).apply { setTextColor(pal.green) }), lp(0, WRAP, 1f))
        right.addView(speakerButton(Txt.LISTEN_BETTER, pal.card, 18) { lesson.trap.rightFr }, lp(dp(40), dp(40), l = dp(8)))
        c.addView(right, lp(MATCH, WRAP, t = dp(6)))
        if (lesson.trap.noteAr.isNotBlank()) c.addView(label(mixed(lesson.trap.noteAr), 14f, body, 400, 6).apply { setLineHeight(sp(23f)) }, lp(MATCH, WRAP, t = dp(6)))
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
        next = outlined(if (reviewing) Txt.CLOSE else Txt.GOT_IT_NEXT).apply {
            setOnClickListener {
                if (reviewing) finish()
                else if (Completion.lesson(tries)) {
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

    private fun refreshNext() = ready(next, reviewing || Completion.lesson(tries))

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
            notice(Txt.TRY_KEPT, pal.quiet)
        }
        val a = attempt(Tries.LESSON, lesson.id, lesson.tryExpectedFr)
        hear(heardSlot, pcm, after = ::toBottom, attempt = a) { h -> judge(heardSlot, a, lesson.tryPromptAr, h, ::toBottom) }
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
        c.addView(pieces.sentence(lesson.expected), lp(MATCH, WRAP, t = dp(8)))
        val r = row()
        r.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { speak(lesson.tryExpectedFr, from = it) } }, lp(WRAP, WRAP))
        r.addView(mini(slowText()).apply { setOnClickListener { speak(lesson.tryExpectedFr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        c.addView(r, lp(MATCH, WRAP, t = dp(12)))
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
