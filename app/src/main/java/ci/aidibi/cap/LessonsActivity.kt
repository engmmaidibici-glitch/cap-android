package ci.aidibi.cap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/**
 * «دروسي»: every lesson by its title, the foundations first, with those he has taken marked. A touch opens a
 * lesson to look at it again; today's, not taken yet, opens as the day's step. Built again on every resume.
 */
class LessonsActivity : Activity() {
    private lateinit var pal: Pal
    private lateinit var scroll: ScrollView
    private var opening = false

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        paintBars(pal, pal.bg)
        scroll = ScrollView(this).apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isFillViewport = true
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        opening = false
        val y = scroll.scrollY
        render()
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun render() {
        val bundle = Content.fromAssets(this)
        val today = LocalDate.now()
        val db = Db(this)
        val (done, now) = try {
            val logs = db.days(minOf(Prefs.firstDay(this), today), today)
            val teacher = db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT
            Curriculum.done(logs) to Brain.today(this, bundle, logs, today, teacher)
        } finally {
            db.close()
        }
        val page = column().apply { setPadding(dp(16), dp(10), dp(16), dp(24)) }
        val top = row()
        top.addView(iconButton(R.drawable.ic_chevron, 0, pal.ink, Txt.BACK, glyph = 22).apply { setOnClickListener { finish() } }, lp(dp(44), dp(44)))
        top.addView(label(Txt.MY_LESSONS, 20f, pal.ink, 700), lp(0, WRAP, 1f, l = dp(8)))
        page.addView(top, lp(MATCH, WRAP))
        page.addView(label(Txt.lessonsTaken(done.count { it in bundle.order }, bundle.lessons.size), 14f, pal.accent, 700), lp(MATCH, WRAP, t = dp(6)))
        page.addView(label(Txt.MY_LESSONS_HINT, 13f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(4)))
        for (s in Section.values()) {
            page.addView(label(if (s == Section.BASE) Txt.SECTION_BASE else Txt.SECTION_WORK, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(20)))
            for (l in bundle.lessons.filter { it.section == s }) page.addView(line(l, l.id in done, l.id == now), lp(MATCH, WRAP, t = dp(8)))
        }
        val width = if (resources.displayMetrics.widthPixels > dp(680)) dp(640) else MATCH
        scroll.removeAllViews()
        scroll.addView(page, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
    }

    private fun line(l: Lesson, done: Boolean, now: Boolean): View {
        val open = done || now
        val r = row().apply {
            background = ripple(pal.card, pal.accent, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = l.titleAr
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (opening) return@setOnClickListener
                opening = true
                startActivity(
                    Intent(this@LessonsActivity, LessonActivity::class.java)
                        .putExtra(LessonActivity.EXTRA_LESSON, l.id)
                        .putExtra(PracticeActivity.EXTRA_REVIEW, done || !now),
                )
            }
        }
        val dot = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = circle(if (done) pal.green else if (now) pal.accent else pal.bg)
            if (done) addView(icon(R.drawable.ic_check, pal.onGreen, 14), lp(dp(14), dp(14)))
            else addView(label(l.pos.toString(), 12f, if (now) pal.onAccent else pal.quiet, 700), lp(WRAP, WRAP))
        }
        r.addView(dot, lp(dp(28), dp(28), r = dp(12)))
        val t = column()
        t.addView(label(mixed(l.titleAr), 15f, if (open) pal.ink else pal.quiet, 700, 2), lp(MATCH, WRAP))
        t.addView(label(mixed(l.shortAr), 13f, pal.quiet, 400, 2).apply { setLineHeight(sp(20f)) }, lp(MATCH, WRAP, t = dp(3)))
        r.addView(t, lp(0, WRAP, 1f))
        val state = if (done) Txt.LESSON_TAKEN else if (now) Txt.LESSON_TODAY else Txt.LESSON_LATER
        r.addView(label(state, 11f, if (done) pal.green else if (now) pal.accent else pal.quiet, 700), lp(WRAP, WRAP, l = dp(8)))
        return r
    }
}
