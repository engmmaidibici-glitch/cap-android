package ci.aidibi.cap

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import org.json.JSONObject

/**
 * What a French sentence is made of, wherever it is shown: a word touched shows its meaning above it, a long
 * touch adds it to the vocabulary, and «لماذا هكذا؟» opens the whole sentence in its colours with the lessons
 * that explain it. Shipped sentences are taken apart in advance; the others by Claude, once, and kept.
 */
class Explainer(
    private val activity: Activity,
    private val pal: Pal,
    private val db: Db,
    private val bundle: ContentBundle,
    /** Says the French at a speed; the view touched shows «…» while the voice is fetched. */
    private val speak: (String, Float, View) -> Unit,
) {
    private val pieces = Pieces(activity, pal) { fr, v -> speak(fr, 1f, v) }
    private val known = HashMap<String, Breakdown>()
    /** Sentences Claude is taking apart now, with who waits for each. */
    private val waiting = HashMap<String, MutableList<(Breakdown?, String?) -> Unit>>()
    private var bubble: PopupWindow? = null
    private var unmark: (() -> Unit)? = null
    private var sheet: Dialog? = null

    private fun dp(v: Int) = activity.dp(v)
    private val alive: Boolean get() = !activity.isFinishing && !activity.isDestroyed

    /** Leaves nothing open behind a screen that goes. */
    fun close() {
        hideBubble()
        sheet?.dismiss()
        sheet = null
    }

    /** Keeps a breakdown that came with another answer (Mon jour). */
    fun keep(b: Breakdown) {
        val key = Markup.key(b.marked.fr)
        known[key] = b
        if (key !in bundle.marks) db.saveExplained(key, Explained.write(b))
    }

    /** The breakdown of [fr] at hand (shipped, or kept from Claude), its pieces placed in this very text; else null. */
    private fun find(fr: String, ar: String): Breakdown? {
        val key = Markup.key(fr)
        val b = known[key] ?: bundle.marks[key] ?: db.explained(key)?.let { json ->
            runCatching { Explained.read(JSONObject(json), fr, ar, bundle.order.toSet()) }.getOrNull()
        } ?: return null
        known[key] = b
        val told = if (b.ar.isBlank() && ar.isNotBlank()) b.copy(ar = ar) else b
        if (b.marked.fr == fr) return told
        return Markup.place(fr, b.marked.parts.map { it.part })?.let { told.copy(marked = it) }
    }

    /** [find], else Claude, off the main thread; [done] on the main thread with the breakdown or an Arabic reason. */
    private fun get(fr: String, ar: String, done: (Breakdown?, String?) -> Unit) {
        find(fr, ar)?.let { return done(it, null) }
        if (Prefs.claudeKey(activity).isBlank()) return done(null, Txt.ADD_CLAUDE_KEY)
        val key = Markup.key(fr)
        waiting[key]?.let {
            it.add(done)
            return
        }
        waiting[key] = mutableListOf(done)
        val claude = Brain.of(activity, db, bundle, LocalDate.now())
        val app = activity.applicationContext
        Thread {
            var got: Breakdown? = null
            var error: String? = null
            try {
                got = claude.explain(fr, ar)
                // Paid for once: kept even when the screen is already gone.
                val own = Db(app)
                try { own.saveExplained(key, Explained.write(got)) } finally { own.close() }
            } catch (e: Offline) {
                error = Txt.OFFLINE
            } catch (e: ApiError) {
                error = e.userMessageAr
            } catch (e: Exception) {
                if (got == null) error = Txt.UNEXPECTED
            }
            activity.runOnUiThread {
                val who = waiting.remove(key).orEmpty()
                got?.let { known[key] = it }
                if (alive) for (w in who) w(got, error)
            }
        }.start()
    }

    // a word touched

    /** Makes every word of [view] answer to a touch. [ar] is the meaning of the whole text, as shown beside it. */
    @SuppressLint("ClickableViewAccessibility") // «لماذا هكذا؟» gives the same to a screen reader
    fun attach(view: TextView, ar: String = "") {
        view.setText(view.text, TextView.BufferType.SPANNABLE)
        val hands = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                touched(view, ar, e, add = false)
                return true
            }
            override fun onLongPress(e: MotionEvent) = touched(view, ar, e, add = true)
        })
        view.setOnTouchListener { _, e ->
            hands.onTouchEvent(e)
            true
        }
    }

    private fun touched(view: TextView, ar: String, e: MotionEvent, add: Boolean) {
        val layout = view.layout ?: return
        val text = view.text.toString()
        if (text.isBlank()) return
        val row = layout.getLineForVertical((e.y - view.totalPaddingTop).toInt())
        val at = layout.getOffsetForHorizontal(row, e.x - view.totalPaddingLeft).coerceIn(0, text.length - 1)
        // A text of several sentences may be known whole: nothing to ask for then.
        val all = find(text, ar)
        if (all != null) {
            show(view, 0, all, at, add)
            return
        }
        val range = Markup.sentenceAt(text, at)
        if (range.isEmpty()) return
        val fr = text.substring(range.first, range.last + 1)
        val whole = if (fr.length == text.trim().length) ar else ""
        val ready = find(fr, whole)
        if (ready != null) {
            show(view, range.first, ready, at - range.first, add)
            return
        }
        val token = bubbleAt(view, wordStart(text, at), Brand.LOADING, null)
        get(fr, whole) { b, error ->
            // Only while his bubble is still open: he may have gone on to another word.
            if (bubble !== token || view.text.toString() != text) return@get
            if (b == null) bubbleAt(view, wordStart(text, at), error ?: Txt.UNEXPECTED, null)
            else show(view, range.first, b, at - range.first, add)
        }
    }

    private fun wordStart(text: String, at: Int): Int {
        var i = at
        while (i > 0 && !text[i - 1].isWhitespace()) i--
        return i
    }

    private fun show(view: TextView, from: Int, b: Breakdown, index: Int, add: Boolean) {
        val p = Markup.at(b.marked, index)
        if (p == null) {
            val whole = view.text.toString()
            bubbleAt(view, wordStart(whole, (from + index).coerceIn(0, maxOf(0, whole.length - 1))), Txt.NO_WORD_MEANING, null)
            return
        }
        val text = if (add) addWord(p.part) else p.part.ar
        bubbleAt(view, from + p.start, text, p.part)
        mark(view, from + p.start, from + p.end, p.part.role)
    }

    /** The bubble above the word at [offset]; a touch on it says [part]. Returns it, to know later whether it is still the one shown. */
    private fun bubbleAt(view: TextView, offset: Int, text: String, part: Part?): PopupWindow? {
        hideBubble()
        val layout = view.layout ?: return null
        if (!alive || !view.isAttachedToWindow) return null
        val ink = part?.let { pal.roleInk(it.role) } ?: pal.ink
        val box = activity.row().apply {
            background = shape(part?.let { pal.roleSoft(it.role) } ?: pal.card, dp(10).toFloat(), ink, dp(1))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        box.addView(activity.label(activity.mixed(text), 14f, ink, 700, 4).apply { maxWidth = dp(250) }, lp(WRAP, WRAP))
        if (part != null) {
            box.addView(activity.icon(R.drawable.ic_speaker, ink, 16), lp(dp(16), dp(16), l = dp(8)))
            box.setOnClickListener { speak(LexiconModel.speech(part.fr), 1f, it) }
        }
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = PopupWindow(box, WRAP, WRAP, false).apply {
            isOutsideTouchable = true
            elevation = dp(6).toFloat()
            setBackgroundDrawable(GradientDrawable()) // so that a touch outside closes it
        }
        val at = IntArray(2)
        view.getLocationInWindow(at)
        val row = layout.getLineForOffset(offset)
        val x = at[0] + view.totalPaddingLeft + layout.getPrimaryHorizontal(offset).toInt()
        val top = at[1] + view.totalPaddingTop + layout.getLineTop(row)
        val screen = activity.window.decorView.width
        val left = (x - dp(8)).coerceIn(dp(8), maxOf(dp(8), screen - box.measuredWidth - dp(8)))
        w.setOnDismissListener {
            if (bubble === w) {
                bubble = null
                clearMark()
            }
        }
        bubble = w
        w.showAtLocation(view, Gravity.NO_GRAVITY, left, maxOf(0, top - box.measuredHeight - dp(6)))
        return w
    }

    private fun hideBubble() {
        val w = bubble
        bubble = null
        w?.dismiss()
        clearMark()
    }

    private fun clearMark() {
        unmark?.invoke()
        unmark = null
    }

    /** The piece touched takes its colour while its meaning is shown. */
    private fun mark(view: TextView, from: Int, to: Int, role: Role) {
        val s = view.text as? Spannable ?: return
        if (from < 0 || to > s.length || from >= to) return
        val span = BackgroundColorSpan(pal.roleSoft(role))
        s.setSpan(span, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        unmark = { s.removeSpan(span) }
    }

    /** Into «المفردات» with a fresh card; a word whose meaning is only a remark is learnt with its sentence. */
    private fun addWord(p: Part): String {
        if (p.ar.startsWith("(")) return Txt.WORD_WITH_SENTENCE
        val key = Markup.key(p.fr)
        if (db.allChunks(bundle).any { Markup.key(it.fr) == key }) return Txt.WORD_KNOWN
        val c = Chunk(LexiconModel.WORD_PREFIX + key.replace(Regex("[^a-z0-9]+"), "_"), p.fr, p.ar, Source.TALK, null)
        db.addChunk(c)
        Lexicon.giveCards(db, listOf(c), LocalDate.now())
        return Txt.WORD_ADDED + ": " + p.ar
    }

    // «لماذا هكذا؟»

    /** The sentence in its colours, from the bottom of the screen. */
    fun open(fr: String, ar: String = "") {
        hideBubble()
        sheet?.dismiss()
        val d = Dialog(activity).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val body = activity.column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        fill(d, body, fr, ar)
        d.setContentView(ScrollView(activity).apply { addView(body) })
        d.window?.apply {
            val r = dp(22).toFloat()
            setBackgroundDrawable(GradientDrawable().apply {
                setColor(pal.card)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            })
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH, WRAP)
        }
        d.setOnDismissListener { if (sheet === d) sheet = null }
        sheet = d
        d.show()
    }

    private fun fill(d: Dialog, body: LinearLayout, fr: String, ar: String) {
        val ready = find(fr, ar)
        body.removeAllViews()
        body.addView(pieces.titled(activity.label(Txt.WHY, 17f, pal.ink, 700), ready?.tense), lp(MATCH, WRAP))
        if (ready != null) {
            taken(d, body, fr, ready)
        } else {
            body.addView(activity.fr(fr, 17f, pal.ink, 600), lp(MATCH, WRAP, t = dp(12)))
            val line = activity.label(Txt.EXPLAINING, 14f, pal.quiet, 600, 4)
            body.addView(line, lp(MATCH, WRAP, t = dp(12)))
            get(fr, ar) { b, error ->
                if (sheet !== d) return@get
                if (b != null) {
                    fill(d, body, fr, ar)
                    return@get
                }
                line.text = activity.mixed(error ?: Txt.UNEXPECTED)
                line.setTextColor(pal.red)
                body.addView(activity.pill(Txt.RETRY, pal.accentSoft, pal.accent).apply { setOnClickListener { fill(d, body, fr, ar) } }, lp(MATCH, dp(44), t = dp(12)))
            }
        }
    }

    private fun taken(d: Dialog, body: LinearLayout, fr: String, b: Breakdown) {
        body.addView(pieces.sentence(b.marked), lp(MATCH, WRAP, t = dp(14)))
        if (b.ar.isNotBlank()) body.addView(activity.label(activity.mixed(b.ar), 15f, pal.ink, 600, 6), lp(MATCH, WRAP, t = dp(12)))
        val sound = activity.row()
        sound.addView(activity.pill(Txt.LISTEN, pal.accentSoft, pal.accent).apply { setOnClickListener { speak(LexiconModel.speech(fr), 1f, it) } }, lp(0, dp(44), 1f))
        sound.addView(activity.pill(Txt.SLOW, pal.accentSoft, pal.accent).apply { setOnClickListener { speak(LexiconModel.speech(fr), 0.7f, it) } }, lp(0, dp(44), 1f, l = dp(8)))
        body.addView(sound, lp(MATCH, WRAP, t = dp(12)))
        body.addView(pieces.legend(b.marked.parts.map { it.part.role }), lp(MATCH, WRAP, t = dp(14)))
        if (b.noteAr.isNotBlank()) body.addView(activity.label(activity.mixed(b.noteAr), 14f, pal.ink, 400, 8).apply { setLineHeight(activity.sp(23f)) }, lp(MATCH, WRAP, t = dp(12)))
        for (l in b.lessonIds.mapNotNull { bundle.lesson(it) }) {
            val c = activity.card(pal, pal.bg, 14, 12)
            c.addView(activity.label(activity.mixed(l.titleAr), 14f, pal.accent, 700, 2), lp(MATCH, WRAP))
            c.addView(activity.label(activity.mixed(l.shortAr), 14f, pal.ink, 400, 6).apply { setLineHeight(activity.sp(23f)) }, lp(MATCH, WRAP, t = dp(4)))
            c.addView(activity.pill(Txt.OPEN_LESSON, pal.card, pal.accent, 13f).apply {
                setOnClickListener {
                    d.dismiss()
                    activity.startActivity(Intent(activity, LessonActivity::class.java).putExtra(LessonActivity.EXTRA_LESSON, l.id).putExtra(PracticeActivity.EXTRA_REVIEW, true))
                }
            }, lp(MATCH, dp(40), t = dp(10)))
            body.addView(c, lp(MATCH, WRAP, t = dp(12)))
        }
        body.addView(activity.pill(Txt.CLOSE, pal.accent, pal.onAccent).apply { setOnClickListener { d.dismiss() } }, lp(MATCH, dp(46), t = dp(16)))
    }
}
