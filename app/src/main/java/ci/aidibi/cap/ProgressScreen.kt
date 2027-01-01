package ci.aidibi.cap

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlin.math.abs

/**
 * The «التقدّم» tab, as artboard «6 · التقدّم»: the level from the teacher file, the last seven days against the
 * 30-minute line, three tiles, the teacher's note and the last two Sunday tests. Every number comes from his
 * recordings and the day's log. Built again on every resume.
 */
class ProgressScreen(
    private val ctx: Context,
    private val pal: Pal,
    private val db: Db,
    /** Plays the tests; the activity owns it and stops it when the tab or the screen is left. */
    private val player: Player,
    /** Opens a past day. */
    private val onDay: (LocalDate) -> Unit,
) {
    private fun dp(v: Int) = ctx.dp(v)

    private val today: LocalDate = LocalDate.now()

    /** Puts the button now playing back to «play». */
    private var resetPlaying: (() -> Unit)? = null

    fun build(): View {
        val teacher = TeacherJson.parse(db.teacherJson() ?: "")
        val days = db.days(today.minusDays(13), today)
        val week = Stats.week(days, today, Prefs.firstDay(ctx))

        val page = ctx.column().apply { setPadding(dp(16), dp(20), dp(16), dp(10)) }
        page.addView(ctx.label(Txt.TAB_PROGRESS, 24f, pal.ink, 700), lp(MATCH, WRAP))
        val cards = listOf(
            levelCard(teacher),
            weekCard(week),
            tiles(week, Stats.missed(week, days, today)),
            noteCard(teacher.note),
        ) + listOfNotNull(if (Learner.profile.sundayTest) testsCard() else null) // R66
        for (c in cards) page.addView(c, lp(MATCH, WRAP, t = dp(10)))
        pastDays(days.filter { it.date < today && it.practiceSec >= 60 })?.let { page.addView(it, lp(MATCH, WRAP, t = dp(10))) }
        return page
    }

    /** The practised days of the last two weeks, newest first; each opens as it was. */
    private fun pastDays(days: List<DayLog>): View? {
        if (days.isEmpty()) return null
        val c = sheet()
        c.addView(ctx.label(Txt.PAST_DAYS, 15f, pal.ink, 700), lp(MATCH, WRAP))
        c.addView(ctx.label(Txt.PAST_DAYS_HINT, 12f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(4)))
        for (d in days.sortedByDescending { it.date }) {
            val r = ctx.row().apply {
                minimumHeight = dp(44)
                background = ctx.ripple(0, pal.accent, 10)
                isClickable = true
                isFocusable = true
                setOnClickListener { onDay(d.date) }
            }
            r.addView(ctx.label(Txt.dayTitle(d.date), 14f, pal.ink, 600), lp(0, WRAP, 1f))
            r.addView(ctx.label(Txt.minutes(d.practiceSec / 60), 13f, pal.quiet, 500), lp(WRAP, WRAP, l = dp(8)))
            r.addView(ctx.icon(R.drawable.ic_chevron, pal.muted, 16).apply { rotation = 180f }, lp(dp(16), dp(16), l = dp(6)))
            c.addView(r, lp(MATCH, WRAP, t = dp(4)))
        }
        return c
    }

    private fun sheet() = ctx.card(pal, pal.card, 18, 14)

    private fun levelCard(t: Teacher): View {
        val c = sheet()
        val top = ctx.row().apply { gravity = Gravity.BOTTOM }
        val level = ctx.column()
        level.addView(ctx.label(Txt.LEVEL_EST, 12f, pal.quiet, 700), lp(MATCH, WRAP))
        level.addView(ctx.fr(t.level, 28f, pal.ink, 800, 1), lp(MATCH, WRAP, t = dp(2)))
        top.addView(level, lp(0, WRAP, 1f))
        top.addView(ctx.label(ctx.mixed(Txt.target(t.target)), 13f, pal.accent, 700), lp(WRAP, WRAP, l = dp(8)))
        c.addView(top, lp(MATCH, WRAP))
        c.addView(ctx.label(Txt.LEVEL_HINT, 12f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun weekCard(w: Week): View {
        val c = sheet()
        c.addView(ctx.label(Txt.weekTotal(w.total), 15f, pal.ink, 700, 2), lp(MATCH, WRAP))

        val legend = ctx.row()
        legend.addView(WeekBars(ctx, pal, emptyList()), lp(dp(18), dp(2)))
        legend.addView(ctx.label(Txt.DAILY_GOAL, 11f, pal.orangeInk, 700), lp(WRAP, WRAP, l = dp(6)))
        c.addView(legend, lp(MATCH, WRAP, t = dp(8)))

        val bars = WeekBars(ctx, pal, w.minutesPerDay)
        val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
        bars.contentDescription = dates.indices.joinToString("، ") { Txt.dayName(dates[it]) + ": " + Txt.minutes(w.minutesPerDay[it]) }
        c.addView(bars, lp(MATCH, dp(WeekBars.HEIGHT), t = dp(8)))

        // Oldest first: in the right-to-left row it sits on the right, under its bar.
        val names = ctx.row().apply { setPadding(dp(6), 0, dp(6), 0) }
        for (d in dates) names.addView(ctx.label(Txt.dayInitial(d), 11f, pal.quiet, 700).apply {
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, lp(0, WRAP, 1f))
        c.addView(names, lp(MATCH, WRAP, t = dp(6)))
        return c
    }

    private fun tiles(w: Week, missed: Int): View {
        val r = ctx.row().apply {
            gravity = Gravity.TOP
            isBaselineAligned = false
        }
        fun tile(value: String, name: String, under: String, color: Int) {
            val c = ctx.card(pal, pal.card, 18, 10).apply { gravity = Gravity.CENTER_HORIZONTAL }
            fun line(v: TextView, top: Int) {
                v.textAlignment = View.TEXT_ALIGNMENT_CENTER
                c.addView(v, lp(MATCH, WRAP, t = dp(top)))
            }
            line(ctx.label(value, 20f, pal.ink, 700), 0)
            line(ctx.label(name, 11f, pal.quiet, 600, 2), 2)
            line(ctx.label(under, 11f, color, 700, 2), 2)
            r.addView(c, lp(0, MATCH, 1f, l = if (r.childCount == 0) 0 else dp(8)))
        }

        val delta = w.wpmDelta
        val wpmLine = when (delta) {
            null -> Txt.NO_COMPARISON
            0 -> Txt.SAME
            else -> signed(delta, "")
        }
        val wpmColor = when {
            delta == null || delta == 0 -> pal.quiet
            delta > 0 -> pal.green
            else -> pal.red
        }
        tile(w.wpm?.let { ltr(it.toString()) } ?: NONE, Txt.WPM, wpmLine, wpmColor)

        // Fewer pauses is better: down is green.
        val p = w.pausesPerMinDeltaPct
        val pauseLine = when {
            p == null -> Txt.NO_COMPARISON
            p < 0 -> Txt.BETTER
            p > 0 -> Txt.WORSE
            else -> Txt.SAME
        }
        val pauseColor = when {
            p == null || p == 0 -> pal.quiet
            p < 0 -> pal.green
            else -> pal.red
        }
        tile(p?.let { signed(it, "%") } ?: NONE, Txt.PAUSES, pauseLine, pauseColor)

        tile(
            ltr("${w.missionsUsed} / ${w.missionsGiven}"),
            Txt.MISSIONS,
            if (missed > 0) Txt.missed(missed) else Txt.NONE_MISSED,
            if (missed > 0) pal.orangeInk else pal.green,
        )
        return r
    }

    private fun noteCard(note: Note?): View {
        val c = sheet().apply {
            background = shape(pal.card, dp(18).toFloat(), pal.noteLine, dp(1))
        }
        val head = ctx.row()
        head.addView(ctx.label(Txt.TEACHER_NOTE, 14f, pal.ink, 700), lp(0, WRAP, 1f))
        if (note != null) {
            val from = Brand.TEACHER + HomeModel.SEP + Txt.dayName(note.date) + " " + shortDate(note.date)
            head.addView(ctx.label(ctx.mixed(from), 11f, pal.quiet, 600), lp(WRAP, WRAP, l = dp(8)))
        }
        c.addView(head, lp(MATCH, WRAP))
        val text = note?.textAr ?: Txt.NO_NOTE
        c.addView(ctx.label(ctx.mixed(text), 13f, if (note != null) pal.ink else pal.quiet, 400, Int.MAX_VALUE).apply {
            setLineHeight(ctx.sp(21f))
        }, lp(MATCH, WRAP, t = dp(6)))
        return c
    }

    /** The last two tests, the latest first. */
    private fun testsCard(): View {
        val c = sheet()
        c.addView(ctx.label(Txt.TESTS_TITLE, 14f, pal.ink, 700), lp(MATCH, WRAP))
        val tests = db.tests().takeLast(2).reversed()
        if (tests.isEmpty()) {
            c.addView(ctx.label(Txt.NO_TESTS, 13f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(6)))
            return c
        }
        for (t in tests) c.addView(testRow(t), lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun testRow(t: TestRow): View {
        val r = ctx.row()
        val texts = ctx.column()
        texts.addView(ctx.label(Txt.dayName(t.date) + " " + shortDate(t.date), 13f, pal.ink, 700), lp(MATCH, WRAP))
        // Without a transcript and words, it was never sent to be counted: no number rather than a zero.
        val counted = t.words > 0 || t.transcript.isNotEmpty()
        val rate = if (counted && t.seconds > 0) Txt.perMinute(Math.round(t.words * 60.0 / t.seconds).toInt()) else Txt.NOT_COUNTED
        texts.addView(ctx.label(rate, 12f, pal.quiet, 600, 2), lp(MATCH, WRAP, t = dp(2)))
        r.addView(texts, lp(0, WRAP, 1f))

        val file = File(ctx.filesDir, t.audioFile)
        val button = ctx.pill(Txt.PLAY, pal.accentSoft, pal.accent, 13f)
        if (file.isFile) {
            button.setOnClickListener { toggle(button, file) }
        } else {
            button.isEnabled = false
            button.alpha = 0.4f
        }
        r.addView(button, lp(WRAP, dp(44), l = dp(8)))
        return r
    }

    /** «استمع» plays the recording and turns into «إيقاف»; only one plays at a time. */
    private fun toggle(button: TextView, file: File) {
        val wasThis = button.text == Txt.STOP_PLAY
        player.stop()
        resetPlaying?.invoke()
        resetPlaying = null
        if (wasThis) return
        val pcm = try {
            Wav.unwrap(file.readBytes())
        } catch (e: IOException) {
            ShortArray(0)
        } catch (e: OutOfMemoryError) {
            ShortArray(0)
        }
        if (pcm.isEmpty()) {
            button.text = Txt.NOT_PLAYABLE
            return
        }
        button.text = Txt.STOP_PLAY
        resetPlaying = { button.text = Txt.PLAY }
        player.play(pcm, Wav.RATE) {
            button.text = Txt.PLAY
            resetPlaying = null
        }
    }

    /** Kept left to right, so a sign or a slash stays in its place. */
    private fun ltr(s: String) = "\u2066$s\u2069"

    private fun signed(n: Int, unit: String) = ltr((if (n > 0) "+" else if (n < 0) "−" else "") + abs(n) + unit)

    private fun shortDate(d: LocalDate) = ltr("${d.dayOfMonth}/${d.monthValue}")

    private companion object {
        const val NONE = "—"
    }
}

/**
 * Seven bars, the first (oldest) on the right, against a dashed line at 30 minutes: 3 dp a minute, accent when
 * the goal was met and pale when under. With no bars it draws only the dashed line, for the legend.
 */
private class WeekBars(ctx: Context, private val pal: Pal, private val minutes: List<Int>) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = pal.orange
        strokeWidth = ctx.dp(2).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(ctx.dp(5).toFloat(), ctx.dp(4).toFloat()), 0f)
    }
    private val box = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (minutes.isEmpty()) {
            canvas.drawLine(0f, h / 2, w, h / 2, dash)
            return
        }
        val side = context.dp(6).toFloat()
        val slot = (w - 2 * side) / minutes.size
        val half = minOf(context.dp(26).toFloat(), slot * 0.8f) / 2
        val round = context.dp(8).toFloat()
        minutes.forEachIndexed { i, m ->
            val x = w - side - slot * (i + 0.5f)
            val tall = minOf(h, context.dp((m * PER_MINUTE).coerceAtLeast(MIN_BAR)).toFloat())
            fill.color = if (m >= Learner.profile.goalMin) pal.accent else pal.pale
            box.set(x - half, h - tall, x + half, h)
            canvas.drawRoundRect(box, minOf(round, tall / 2), minOf(round, tall / 2), fill)
        }
        val goal = h - context.dp(Learner.profile.goalMin * PER_MINUTE)
        canvas.drawLine(0f, goal, w, goal, dash)
    }

    companion object {
        const val HEIGHT = 112
        private const val PER_MINUTE = 3
        private const val MIN_BAR = 6
    }
}
