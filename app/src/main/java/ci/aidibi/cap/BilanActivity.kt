package ci.aidibi.cap

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.TextView
import java.time.LocalDate

/**
 * «حصيلة الجلسة», as artboard «4 · حصيلة الجلسة»: the minutes, his sentences and those without a correction; at
 * most 3 points (what he said struck through, the correct form with a speaker, the reason in Arabic); the phrases
 * added to his vocabulary; and «أعِدها غداً مع التصحيحات», which brings the same scenario back tomorrow with these
 * corrections recalled before it starts. Everything is read back from the session that [TalkActivity] saved;
 * Claude's doubts are stored there too («للتحقق») but never shown here.
 */
class BilanActivity : PracticeActivity() {
    private lateinit var status: TextView

    override fun notice(text: String, color: Int) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
        status.visibility = View.VISIBLE
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent.getLongExtra(EXTRA_SESSION, 0L)
        val seconds = intent.getIntExtra(EXTRA_SECONDS, 0)
        val errorLines = intent.getIntExtra(EXTRA_ERROR_LINES, -1)
        val scenarioId = intent.getStringExtra(EXTRA_SCENARIO)
        val sessionDay = intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: day
        val mine = db.turns(id).filter { it.fromMe }.map { it.fr }
        val points = db.points(id) // the sure ones only
        val chunks = db.allChunks(bundle).filter { it.id.startsWith(chunkPrefix(id)) }

        val head = header(Txt.BILAN_TITLE, "", null).first
        val page = column().apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            clipChildren = false
        }
        val stats = row()
        stats.addView(tile(Txt.minutesShort(TalkModel.minutes(seconds)), Txt.SPOKE, pal.ink), lp(0, WRAP, 1f))
        stats.addView(tile(mine.size.toString(), Txt.SENTENCES, pal.ink), lp(0, WRAP, 1f, l = dp(8)))
        // R39: only Claude's count of his lines with a sure error; without it, no tile rather than a guess.
        TalkModel.withoutError(mine.size, errorLines)?.let { stats.addView(tile(it.toString(), Txt.NO_ERROR, pal.green), lp(0, WRAP, 1f, l = dp(8))) }
        page.addView(stats, lp(MATCH, WRAP))
        val title = if (points.isEmpty()) Txt.NO_POINTS else Txt.pointsTitle(points.size)
        page.addView(label(title, 13f, pal.quiet, 700, 2), lp(MATCH, WRAP, t = dp(14)))
        for (p in points) page.addView(pointCard(p), lp(MATCH, WRAP, t = dp(12)))
        if (chunks.isNotEmpty()) page.addView(chunksCard(chunks), lp(MATCH, WRAP, t = dp(12)))

        val bar = bottomBar()
        status = label("", 13f, pal.quiet, 600, 3).apply { visibility = View.GONE }
        bar.addView(status, lp(MATCH, WRAP, b = dp(8)))
        bar.addView(pill(Txt.REDO_TOMORROW, pal.accent, pal.onAccent, 15f, 14).apply {
            setOnClickListener {
                if (scenarioId != null && id > 0L) Prefs.setRepeat(this@BilanActivity, sessionDay.plusDays(1), scenarioId, id)
                finish()
            }
        }, lp(MATCH, dp(50)))
        scaffold(head, page, withTopLine(bar))
    }

    /** One of the three numbers at the top: the value large, its name under it. */
    private fun tile(value: String, name: String, color: Int): View {
        val c = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = shape(pal.card, dp(14).toFloat())
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        c.addView(label(value, 20f, color, 700).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(MATCH, WRAP))
        c.addView(label(name, 12f, pal.quiet, 600).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(MATCH, WRAP, t = dp(4)))
        return c
    }

    /** «N قوالب أُضيفت إلى المفردات» and the phrases as chips; a tap says one aloud. */
    private fun chunksCard(chunks: List<Chunk>): View {
        val c = card(pal, pal.orangeSoft, 16, 12)
        c.addView(label(Txt.chunksAdded(chunks.size), 13f, pal.orangeInk, 700, 2), lp(MATCH, WRAP))
        val flow = Flow(this, dp(6))
        for (ch in chunks) {
            flow.addView(fr(ch.fr, 12f, pal.ink, 600, 2).apply {
                background = shape(pal.card, dp(999).toFloat(), pal.line, dp(1))
                setPadding(dp(9), dp(5), dp(9), dp(5))
                contentDescription = ch.fr
                isClickable = true
                setOnClickListener { speak(ch.fr, from = it) }
                setOnLongClickListener {
                    explainer.open(ch.fr, ch.ar)
                    true
                }
            })
        }
        c.addView(flow, lp(MATCH, WRAP, t = dp(8)))
        c.addView(label(Txt.CHIPS_HINT, 12f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    companion object {
        const val EXTRA_SESSION = "session"
        /** The conversation's active seconds. */
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_SCENARIO = "scenario"
        /** Claude's count of his lines with a sure error, -1 when it gave none. */
        const val EXTRA_ERROR_LINES = "errorLines"
        /** The date the conversation counts for, ISO. */
        const val EXTRA_DAY = "day"

        /** The chunks a review added: «tk-<session>-1», «tk-<session>-2»… */
        fun chunkPrefix(sessionId: Long): String = "tk-$sessionId-"
    }
}
