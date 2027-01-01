package ci.aidibi.cap

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.time.LocalDate

/** Giving chunks their review cards (R41): a card that exists is never reset. */
object Lexicon {
    /** Every place that makes new cards comes here, so at most [Srs.NEW_PER_DAY] a day come due (R56). */
    fun giveCards(db: Db, chunks: List<Chunk>, today: LocalDate) {
        for (c in LexiconModel.newCards(chunks, db.cards(), today)) db.saveCard(c)
    }

    /** A lesson completed: each of its chunks enters the review. */
    fun cardLesson(db: Db, chunks: List<Chunk>, lessonId: Int, today: LocalDate) =
        giveCards(db, chunks.filter { it.lessonId == lessonId }, today)
}

/** What he chose in the tab, kept while the app lives so a return from the review finds it as he left it. */
class LexState {
    /** Null: the default, «للمراجعة اليوم» when something is due, else «من الدروس». */
    var tab: LexTab? = null
    var query = ""
    var first = 0
    var top = 0
}

/**
 * The «المفردات» tab, as artboard «5 · المفردات»: every phrase he has, with a search in Arabic or French, chips on
 * one line, how well each is known, and its speaker; «ابدأ المراجعة» below when something is due. The rows are a
 * ListView, so hundreds of them scroll smoothly. Built again on every resume.
 */
class LexiconScreen(
    private val ctx: Context,
    private val pal: Pal,
    private val db: Db,
    private val bundle: ContentBundle,
    private val state: LexState,
    private val onReview: () -> Unit,
    /** The speaker: says the French aloud; the speaker tapped shows «…» while the voice is fetched (R52). */
    private val onSpeak: (String, View) -> Unit,
    /** A phrase touched: «لماذا هكذا؟», with its meaning. */
    private val onWhy: (String, String) -> Unit,
) {
    private fun dp(v: Int) = ctx.dp(v)

    private val today = LocalDate.now()
    private val chunks = db.allChunks(bundle)
    private val cards = db.cards()
    private val byChunk = cards.associateBy { it.chunkId }
    /** What the review will ask: a phrase whose grammar he has not been taught yet waits. */
    private val asked = readyIds()
    private val dueCount = LexiconModel.due(chunks.filter { it.id in asked }, cards, today, Int.MAX_VALUE).size
    private var tab = state.tab ?: if (dueCount > 0) LexTab.DUE else LexTab.LESSON
    private var shown: List<Chunk> = emptyList()

    private fun readyIds(): Set<String> {
        val logs = db.days(minOf(Prefs.firstDay(ctx), today), today)
        val teacher = db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT
        val taught = HomeModel.taught(logs, today, Brain.today(ctx, bundle, logs, today, teacher))
        return chunks.filter { Curriculum.ready(it, taught) }.mapTo(HashSet()) { it.id }
    }

    private val adapter = Rows()
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private val chips = ArrayList<Pair<LexTab, TextView>>()

    fun build(): View {
        val page = ctx.column().apply {
            setPadding(dp(16), dp(20), dp(16), dp(10))
            clipToPadding = false // the chips scroll to the screen's edges
        }

        val head = ctx.row()
        head.addView(ctx.label(Txt.TAB_WORDS, 24f, pal.ink, 700), lp(0, WRAP, 1f))
        head.addView(ctx.label(Txt.patterns(chunks.size), 13f, pal.quiet, 600), lp(WRAP, WRAP))
        page.addView(head, lp(MATCH, WRAP))
        page.addView(search(), lp(MATCH, dp(46), t = dp(12)))
        page.addView(chipLine(), lp(MATCH, WRAP, t = dp(12)).apply { marginStart = -dp(16); marginEnd = -dp(16) })

        list = ListView(ctx).apply {
            divider = ColorDrawable(0)
            dividerHeight = dp(8)
            selector = ColorDrawable(0)
            cacheColorHint = 0
            isVerticalScrollBarEnabled = false
            adapter = this@LexiconScreen.adapter
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
                    if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard(view)
                }

                override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                    val v = view.getChildAt(0) ?: return
                    state.first = first
                    state.top = v.top
                }
            })
        }
        empty = ctx.label("", 14f, pal.quiet, 500, 3).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        val first = state.first
        val top = state.top
        refresh()
        list.setSelectionFromTop(first, top)
        page.addView(list, lp(MATCH, 0, 1f, t = dp(12)))
        page.addView(empty, lp(MATCH, 0, 1f, t = dp(12)))

        if (dueCount > 0) {
            val n = minOf(dueCount, 12)
            page.addView(ctx.pill(Txt.startReview(n), pal.accent, pal.onAccent, 15f, 14).apply { setOnClickListener { onReview() } }, lp(MATCH, dp(48), t = dp(12)))
        }
        return page
    }

    private fun search(): View {
        val box = ctx.row().apply {
            background = shape(pal.card, dp(14).toFloat(), pal.line, dp(1))
            setPadding(dp(12), 0, dp(12), 0)
        }
        box.addView(ctx.icon(R.drawable.ic_search, pal.quiet, 18), lp(dp(18), dp(18)))
        val input = EditText(ctx).apply {
            setText(state.query)
            hint = Txt.SEARCH_HINT
            contentDescription = Txt.SEARCH
            textSize = 14f
            setTextColor(pal.ink)
            setHintTextColor(pal.quiet)
            typeface = Fonts.arabic(context, 400)
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setOnEditorActionListener { v, _, _ ->
                hideKeyboard(v)
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    state.query = s?.toString() ?: ""
                    toTop()
                }
            })
        }
        box.addView(input, lp(0, MATCH, 1f, l = dp(8)))
        return box
    }

    private fun hideKeyboard(v: View) {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun chipLine(): View {
        val line = ctx.row().apply { setPadding(dp(16), 0, dp(16), 0) }
        val names = listOf(
            LexTab.DUE to Txt.dueChip(dueCount),
            LexTab.LESSON to Txt.FROM_LESSONS,
            LexTab.TALK to Txt.FROM_TALKS,
            LexTab.REPORT to Txt.FROM_REPORTS,
        )
        for ((i, p) in names.withIndex()) {
            val v = ctx.label(p.second, 12f, pal.ink, 700).apply {
                gravity = Gravity.CENTER
                minHeight = dp(36)
                setPadding(dp(12), 0, dp(12), 0)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    tab = p.first
                    state.tab = tab
                    paintChips()
                    toTop()
                }
            }
            chips.add(p.first to v)
            line.addView(v, lp(WRAP, WRAP, l = if (i == 0) 0 else dp(6)))
        }
        paintChips()
        return HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            addView(line)
        }
    }

    private fun paintChips() {
        for ((t, v) in chips) {
            val on = t == tab
            v.background = shape(if (on) pal.accent else pal.card, dp(999).toFloat(), if (on) pal.accent else pal.line, dp(1))
            v.setTextColor(if (on) pal.onAccent else pal.ink)
            v.isSelected = on
        }
    }

    private fun toTop() {
        refresh()
        list.setSelection(0)
    }

    private fun refresh() {
        val from = if (tab == LexTab.DUE && state.query.isBlank()) chunks.filter { it.id in asked } else chunks
        shown = LexiconModel.filter(from, cards, state.query, tab, today)
        adapter.notifyDataSetChanged()
        empty.text = when {
            state.query.isNotBlank() -> Txt.NO_RESULTS
            tab == LexTab.DUE -> Txt.NOTHING_DUE
            else -> Txt.NOTHING_HERE
        }
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (shown.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun sourceName(s: Source): String = when (s) {
        Source.LESSON -> Txt.SOURCE_LESSON
        Source.TALK -> Txt.SOURCE_TALK
        Source.REPORT -> Txt.SOURCE_REPORT
        Source.TEST -> Txt.SOURCE_TEST
        Source.MEETING -> Txt.SOURCE_MEETING
    }

    private class Row(val fr: TextView, val ar: TextView, val source: TextView, val bars: LinearLayout, val speaker: View)

    private inner class Rows : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: newRow()
            val r = view.tag as Row
            val c = shown[position]
            r.fr.text = c.fr
            r.ar.text = c.ar
            r.source.text = sourceName(c.source)
            val strength = byChunk[c.id]?.let { Srs.strength(it) } ?: 0
            for (i in 0 until r.bars.childCount) r.bars.getChildAt(i).background = shape(if (i < strength) pal.accent else pal.muted, dp(2).toFloat())
            r.bars.contentDescription = Txt.strength(strength)
            ctx.loading(r.speaker, false, pal.accent) // a reused row never keeps another phrase's «…»
            ctx.stopLook(r.speaker, false) // nor its square (R63): touched again, it speaks this phrase
            r.speaker.setOnClickListener { onSpeak(LexiconModel.speech(c.fr), it) }
            view.setOnClickListener { onWhy(c.fr, c.ar) }
            return view
        }

        private fun newRow(): View {
            val v = ctx.row().apply {
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = ctx.ripple(pal.card, pal.accent, 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            val t = ctx.column()
            val fr = ctx.fr("", 15f, pal.ink, 700)
            t.addView(fr, lp(MATCH, WRAP))
            val under = Flow(ctx, dp(8))
            val ar = ctx.label("", 13f, pal.quiet, 400, 3)
            val source = ctx.chip("", pal.bg, pal.quiet).apply { setPadding(dp(7), dp(2), dp(7), dp(2)); textSize = 11f }
            under.addView(ar)
            under.addView(source)
            t.addView(under, lp(MATCH, WRAP, t = dp(4)))
            v.addView(t, lp(0, WRAP, 1f))
            val bars = ctx.row().apply { gravity = Gravity.BOTTOM }
            for ((i, h) in listOf(8, 13, 18).withIndex()) bars.addView(View(ctx), lp(dp(6), dp(h), l = if (i == 0) 0 else dp(2)))
            v.addView(bars, lp(WRAP, dp(18), l = dp(10)))
            val speaker = ctx.iconButton(R.drawable.ic_speaker, pal.accentSoft, pal.accent, Txt.LISTEN_PHRASE, box = 40, glyph = 18)
            v.addView(speaker, lp(dp(40), dp(40), l = dp(10)))
            v.tag = Row(fr, ar, source, bars, speaker)
            return v
        }
    }
}
