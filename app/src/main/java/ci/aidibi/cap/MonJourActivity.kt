package ci.aidibi.cap

import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «جُمل يومك» (Mon jour): first yesterday's better story from Raconte, played once and repeated (R32; skipped
 * when there is none); then he says or types in Arabic what his day holds, Claude gives 3 to 5 French phrases,
 * and he listens to each (normal or slow) and repeats it. New phrases become chunks with fresh cards. Without a
 * Claude key the screen still takes his text; without a Gemini key he types and the phone's voice speaks. When
 * Claude cannot answer (no key, no network, a refusal), «استعمل جمل درس اليوم» gives today's lesson sentences
 * instead, under the same rule, and «تابع بالخطوة التالية» moves past the step for today (R51).
 */
class MonJourActivity : PracticeActivity() {
    private val heardFr = LinkedHashSet<String>()    // phrases he listened to
    private val repeatedFr = LinkedHashSet<String>() // phrases he repeated with a usable recording
    private var yesterdayDone = false
    private var yesterdayBetter: String? = null
    private var phrases: List<Phrase> = emptyList()
    private var fromLesson = false // the phrases are today's lesson sentences (R51)
    private var asking = 0 // the Claude request in flight, 0 when none
    private var asks = 0
    private var askedAt = 0L

    private lateinit var scroll: ScrollView
    private var fill: View? = null
    private lateinit var input: EditText
    private lateinit var daySection: View
    private lateinit var daySlot: LinearLayout
    private lateinit var prepareNote: TextView
    private lateinit var prepareButton: TextView
    private lateinit var fallback: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var counts: TextView
    private lateinit var status: TextView
    private lateinit var done: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        b?.getStringArrayList(HEARD)?.let { heardFr.addAll(it) }
        b?.getStringArrayList(REPEATED)?.let { repeatedFr.addAll(it) }
        yesterdayDone = b?.getBoolean(YESTERDAY_DONE) ?: reviewing
        yesterdayBetter = db.raconteFor(day.minusDays(1))?.second?.trim()?.takeIf { it.isNotEmpty() }
        phrases = todaysPhrases()
        if (phrases.isEmpty() && b?.getBoolean(FROM_LESSON) == true) {
            phrases = lessonPhrases()
            fromLesson = true
        }
        build(b?.getString(TEXT) ?: "")
        // The better version is played once, when the screen first opens.
        val better = yesterdayBetter
        if (better != null && b == null && !reviewing) scroll.post { if (alive) speak(better) }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putStringArrayList(HEARD, ArrayList(heardFr))
        out.putStringArrayList(REPEATED, ArrayList(repeatedFr))
        out.putBoolean(YESTERDAY_DONE, yesterdayDone)
        out.putString(TEXT, input.text.toString())
        out.putBoolean(FROM_LESSON, fromLesson)
    }

    /** The phrases on their way are paid for: he waits for them. */
    override fun canLeave(): Boolean {
        if (asking == 0 || stuck(askedAt, deep = true)) return true
        notice(Txt.WAIT_LEAVE, pal.orangeInk)
        return false
    }

    override fun notice(text: String, color: Int) {
        status.text = text
        status.setTextColor(color)
        status.visibility = View.VISIBLE
    }

    /** The phrases already prepared today (saved as chunks «mj-<date>-<n>»), so leaving and coming back keeps them. */
    private fun todaysPhrases(): List<Phrase> =
        db.allChunks(bundle).filter { it.id.startsWith(prefix()) }.map { Phrase(it.fr, it.ar) }

    private fun prefix() = "mj-$day-"

    private fun build(text: String) {
        val (head, bar) = header(Txt.STEP_SENTENCES, Txt.minutes(StepKind.MON_JOUR.minutes), share())
        fill = bar
        val page = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        yesterdayBetter?.let { page.addView(yesterdayCard(it), lp(MATCH, WRAP, b = dp(16))) }
        daySection = dayInput(text)
        page.addView(daySection, lp(MATCH, WRAP))
        list = column()
        page.addView(list, lp(MATCH, WRAP, t = dp(16)))
        scroll = scaffold(head, page, withTopLine(bottom()))
        showPhrases()
        refresh()
    }

    // yesterday's story

    private fun yesterdayCard(better: String): View {
        val c = card(pal, pal.accentSoft, 16, 14)
        c.addView(label(Txt.YESTERDAY_BETTER, 13f, pal.accent, 700), lp(MATCH, WRAP))
        c.addView(sentence(better, 15f, 500, line = 23f, left = true), lp(MATCH, WRAP, t = dp(8)))
        val slot = column().apply { visibility = View.GONE }
        val mark = label(Txt.REPEATED, 12f, pal.green, 700).apply { visibility = if (yesterdayDone) View.VISIBLE else View.GONE }
        c.addView(soundRow(better, mark) { pcm ->
            if (!Wav.isUsable(pcm)) {
                notice(Txt.NOT_HEARD, pal.orangeInk)
                return@soundRow
            }
            yesterdayDone = true
            mark.visibility = View.VISIBLE
            notice(Txt.HOLD_TO_TALK, pal.quiet)
            hear(slot, pcm, attempt = attempt(Tries.YESTERDAY, 0, better))
            // Done: on to today.
            scroll.post { if (alive) scroll.smoothScrollTo(0, daySection.top) }
        }, lp(MATCH, WRAP, t = dp(10)))
        c.addView(slot, lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    /** «استمع», «ببطء 0.7×» and «ردّد» (hold), with [mark] after them once repeated. */
    private fun soundRow(fr: String, mark: View, repeated: (ShortArray) -> Unit): View {
        val r = row()
        r.addView(mini(Txt.LISTEN, R.drawable.ic_speaker).apply { setOnClickListener { listened(fr); speak(fr, from = it) } }, lp(WRAP, WRAP))
        r.addView(mini(slowText()).apply { setOnClickListener { listened(fr); speak(fr, 0.7f, from = it) } }, lp(WRAP, WRAP, l = dp(6)))
        val rep = mini(Txt.REPEAT, R.drawable.ic_mic)
        holdToRecord(rep, { on ->
            rep.alpha = if (on) 0.6f else 1f
            if (on) notice(Txt.RECORDING, pal.accent)
        }, done = repeated)
        r.addView(rep, lp(WRAP, WRAP, l = dp(6)))
        r.addView(mark, lp(0, WRAP, 1f, l = dp(8)))
        return r
    }

    // what his day holds

    private fun dayInput(text: String): View {
        val c = column()
        c.addView(label(Txt.DAY_QUESTION, 17f, pal.ink, 700), lp(MATCH, WRAP))
        c.addView(label(if (gemini != null) Txt.DAY_HINT_VOICE else Txt.DAY_HINT_TYPE, 13f, pal.quiet, 400, 2), lp(MATCH, WRAP, t = dp(4)))
        val r = row().apply { gravity = Gravity.TOP }
        input = EditText(this).apply {
            setText(text)
            hint = Txt.DAY_EXAMPLE
            textSize = 15f
            setTextColor(pal.ink)
            setHintTextColor(pal.quiet)
            typeface = Fonts.arabic(context, 400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 8
            background = shape(pal.card, dp(14).toFloat(), pal.line, dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = tapped() // typing is practice too
            })
        }
        r.addView(input, lp(0, WRAP, 1f))
        daySlot = column().apply { visibility = View.GONE }
        if (gemini != null) {
            val mic = micButton(Txt.HOLD_TO_TALK)
            holdToRecord(mic, { on ->
                micLook(mic, on)
                if (on) notice(Txt.RECORDING, pal.accent)
            }) { pcm -> spoke(pcm) }
            r.addView(mic, lp(dp(68), dp(68), l = dp(8)))
        }
        c.addView(r, lp(MATCH, WRAP, t = dp(10)))
        c.addView(daySlot, lp(MATCH, WRAP, t = dp(8)))
        prepareNote = label("", 13f, pal.red, 600, 4).apply { visibility = View.GONE }
        c.addView(prepareNote, lp(MATCH, WRAP, t = dp(8)))
        prepareButton = pill(Txt.PREPARE, pal.accent, pal.onAccent, 15f).apply { setOnClickListener { prepare() } }
        c.addView(prepareButton, lp(MATCH, dp(48), t = dp(10)))
        // R51: what to do when Claude cannot answer today.
        fallback = column().apply { visibility = View.GONE }
        fallback.addView(outlined(Txt.USE_LESSON_PHRASES).apply { setOnClickListener { useLesson() } }, lp(MATCH, WRAP))
        fallback.addView(passButton(StepKind.MON_JOUR), lp(MATCH, WRAP, t = dp(8)))
        c.addView(fallback, lp(MATCH, WRAP, t = dp(10)))
        if (Prefs.claudeKey(this).isBlank()) failed(Txt.ADD_CLAUDE_KEY)
        return c
    }

    /** Claude cannot prepare the phrases: why, then the lesson's sentences or the next step (R51). */
    private fun failed(why: String) {
        note(why, pal.red)
        if (!fromLesson) fallback.visibility = View.VISIBLE
    }

    /** «استعمل جمل درس اليوم»: today's lesson sentences become the day's phrases, under the same rule. */
    private fun useLesson() {
        val p = lessonPhrases()
        if (p.isEmpty()) return
        phrases = p
        fromLesson = true
        note(null)
        fallback.visibility = View.GONE
        showPhrases()
        scroll.post { if (alive) scroll.smoothScrollTo(0, list.top) }
    }

    private fun lessonPhrases(): List<Phrase> {
        val n = lessonOfDay()
        return LexiconModel.lessonPhrases(bundle.chunks, n, bundle.lesson(n)?.examples.orEmpty().map { it.phrase })
    }

    /** His day in Arabic, by voice: what Gemini heard goes into the text, whatever its language. */
    private fun spoke(pcm: ShortArray) {
        if (!Wav.isUsable(pcm)) {
            notice(Txt.NOT_HEARD, pal.orangeInk)
            return
        }
        notice(Txt.HOLD_TO_TALK, pal.quiet)
        hear(daySlot, pcm, bubble = false) { h ->
            val now = input.text.toString().trim()
            input.setText(if (now.isEmpty()) h.text else now + " " + h.text)
            input.setSelection(input.length())
        }
    }

    private fun note(text: String?, color: Int = pal.red) {
        prepareNote.text = text ?: ""
        prepareNote.setTextColor(color)
        prepareNote.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    /** «حضّر جملي»: Claude, off the main thread, while the button says it is preparing. */
    private fun prepare() {
        if (asking != 0) return
        val dayAr = input.text.toString().trim()
        if (dayAr.isEmpty()) {
            note(Txt.DAY_EMPTY, pal.orangeInk)
            return
        }
        val key = Prefs.claudeKey(this)
        if (key.isBlank()) {
            failed(Txt.ADD_CLAUDE_KEY)
            return
        }
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
        val claude = Brain.of(this, db, bundle, day)
        val token = ++asks
        asking = token
        askedAt = SystemClock.elapsedRealtime()
        note(null)
        prepareButton.text = Txt.PREPARING
        ready(prepareButton, false)
        work.execute {
            var got: List<Pair<Phrase, Breakdown?>>? = null
            var error: String? = null
            try {
                got = claude.monJour(dayAr)
            } catch (e: Offline) {
                error = Txt.OFFLINE
            } catch (e: ApiError) {
                error = e.userMessageAr
            } catch (e: Exception) {
                error = Txt.UNEXPECTED
            }
            runOnUiThread {
                if (!alive || asking != token) return@runOnUiThread
                asking = 0
                prepareButton.text = Txt.PREPARE
                ready(prepareButton, true)
                val p = got
                if (p == null) {
                    failed(error ?: Txt.UNEXPECTED)
                } else {
                    for ((_, b) in p) if (b != null) explainer.keep(b) // each word's meaning is at hand at once
                    received(p.map { it.first })
                }
            }
        }
    }

    /** Shows the phrases and keeps the new ones as chunks of his own («mj-<date>-<n>», TALK) with fresh cards. */
    private fun received(p: List<Phrase>) {
        val known = db.allChunks(bundle)
        val knownFr = known.map { norm(it.fr) }.toHashSet()
        var n = known.mapNotNull { if (it.id.startsWith(prefix())) it.id.removePrefix(prefix()).toIntOrNull() else null }.maxOrNull() ?: 0
        for (ph in p) {
            if (!knownFr.add(norm(ph.fr))) continue
            n++
            val chunk = Chunk(prefix() + n, ph.fr, ph.ar, Source.TALK, null)
            db.addChunk(chunk)
            Lexicon.giveCards(db, listOf(chunk), day) // R56: at most 6 new a day
        }
        phrases = p
        fromLesson = false
        fallback.visibility = View.GONE
        showPhrases()
        scroll.post { if (alive) scroll.smoothScrollTo(0, list.top) }
    }

    private fun norm(s: String) = s.trim().lowercase()

    // the phrases

    private fun showPhrases() {
        list.removeAllViews()
        if (phrases.isEmpty()) return
        list.addView(label(if (fromLesson) Txt.LESSON_PHRASES else Txt.YOUR_PHRASES, 13f, pal.quiet, 700), lp(MATCH, WRAP))
        list.addView(touchHint(), lp(MATCH, WRAP, t = dp(4)))
        for (ph in phrases) list.addView(phraseCard(ph), lp(MATCH, WRAP, t = dp(8)))
    }

    private fun phraseCard(ph: Phrase): View {
        val c = card(pal)
        c.addView(sentence(ph.fr, 17f, 600, ph.ar, line = 25f), lp(MATCH, WRAP))
        c.addView(label(ph.ar, 13f, pal.quiet, 400, 4), lp(MATCH, WRAP, t = dp(4)))
        val slot = column().apply { visibility = View.GONE }
        val mark = label(Txt.REPEATED, 12f, pal.green, 700).apply { visibility = if (ph.fr in repeatedFr) View.VISIBLE else View.GONE }
        c.addView(soundRow(ph.fr, mark) { pcm ->
            if (!Wav.isUsable(pcm)) {
                notice(Txt.NOT_HEARD, pal.orangeInk)
                return@soundRow
            }
            repeatedFr.add(ph.fr)
            mark.visibility = View.VISIBLE
            notice(Txt.HOLD_TO_TALK, pal.quiet)
            refresh()
            // «سمعتُك تقول:» when there is a Gemini key, then the verdict.
            val a = attempt(Tries.MON_JOUR, 0, ph.fr)
            hear(slot, pcm, attempt = a) { h -> judge(slot, a, ph.ar, h) }
        }, lp(MATCH, WRAP, t = dp(10)))
        c.addView(row().apply { addView(whyButton(ph.fr, ph.ar), lp(WRAP, WRAP)) }, lp(MATCH, WRAP, t = dp(6)))
        c.addView(slot, lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun listened(fr: String) {
        if (fr == yesterdayBetter) return // the story is not one of today's phrases
        if (heardFr.add(fr)) refresh()
    }

    // the bottom bar

    private fun bottom(): View {
        val b = bottomBar()
        counts = label("", 13f, pal.quiet, 600, 2)
        b.addView(counts, lp(MATCH, WRAP))
        status = label("", 13f, pal.quiet, 600, 3).apply { visibility = View.GONE }
        b.addView(status, lp(MATCH, WRAP, t = dp(6)))
        done = outlined(if (reviewing) Txt.CLOSE else Txt.STEP_DONE).apply {
            setOnClickListener {
                if (!canLeave()) Unit
                else if (reviewing || finished()) complete(StepKind.MON_JOUR) else notice(Txt.MJ_GOAL, pal.orangeInk)
            }
        }
        b.addView(done, lp(MATCH, WRAP, t = dp(10)))
        return b
    }

    private fun finished() = Completion.monJour(heardFr.size, repeatedFr.size)

    private fun share(): Float = (minOf(heardFr.size, 3) + minOf(repeatedFr.size, 3)) / 6f

    private fun refresh() {
        counts.text = Txt.monJourCount(minOf(heardFr.size, 3), minOf(repeatedFr.size, 3))
        ready(done, reviewing || finished())
        setProgress(fill, if (reviewing) 1f else share()) // looked at again: nothing is counted
        counts.visibility = if (reviewing) View.GONE else View.VISIBLE
    }

    companion object {
        private const val HEARD = "heard"
        private const val REPEATED = "repeated"
        private const val YESTERDAY_DONE = "yesterdayDone"
        private const val TEXT = "text"
        private const val FROM_LESSON = "fromLesson"
    }
}
