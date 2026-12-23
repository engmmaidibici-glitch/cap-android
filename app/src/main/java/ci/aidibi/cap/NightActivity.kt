package ci.aidibi.cap

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** «قبل النوم»: what to hear and for how long, then the start; the sound itself is [NightService]'s, so the screen may go. */
class NightActivity : Activity() {
    private lateinit var pal: Pal
    private lateinit var status: TextView
    private lateinit var remark: TextView
    private lateinit var button: TextView
    private lateinit var choices: LinearLayout
    private var pick = NightPick.TODAY
    private var minutes = 30
    private val clock = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            clock.postDelayed(this, 500L)
        }
    }

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        pick = Prefs.nightPick(this)
        minutes = Prefs.nightMinutes(this)
        paintBars(pal, pal.bg)
        build()
    }

    override fun onResume() {
        super.onResume()
        clock.post(tick)
    }

    override fun onPause() {
        clock.removeCallbacks(tick)
        super.onPause()
    }

    private fun build() {
        val page = column().apply { setPadding(dp(16), dp(10), dp(16), dp(24)) }
        val top = row()
        top.addView(iconButton(R.drawable.ic_chevron, 0, pal.ink, Txt.BACK, glyph = 22).apply { setOnClickListener { finish() } }, lp(dp(44), dp(44)))
        top.addView(label(Txt.NIGHT, 20f, pal.ink, 700), lp(0, WRAP, 1f, l = dp(8)))
        page.addView(top, lp(MATCH, WRAP))
        page.addView(label(Txt.NIGHT_HINT, 15f, pal.ink, 400, 6).apply { setLineHeight(sp(25f)) }, lp(MATCH, WRAP, t = dp(8)))
        choices = column()
        page.addView(choices, lp(MATCH, WRAP))
        choose()
        button = pill(Txt.NIGHT_START, pal.accent, pal.onAccent, 16f, 16).apply { setOnClickListener { tapped() } }
        page.addView(button, lp(MATCH, dp(56), t = dp(24)))
        status = label("", 15f, pal.ink, 600, 3).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        page.addView(status, lp(MATCH, WRAP, t = dp(14)))
        remark = label("", 13f, pal.orangeInk, 600, 5).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        page.addView(remark, lp(MATCH, WRAP, t = dp(8)))
        page.addView(label(Txt.NIGHT_FADES + " " + Txt.NIGHT_PHONES, 13f, pal.quiet, 400, 5).apply { setLineHeight(sp(21f)) }, lp(MATCH, WRAP, t = dp(18)))
        val scroll = ScrollView(this).apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isFillViewport = true
        }
        val width = if (resources.displayMetrics.widthPixels > dp(680)) dp(640) else MATCH
        scroll.addView(page, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        setContentView(scroll)
    }

    /** The two questions, the chosen answers filled. */
    private fun choose() {
        choices.removeAllViews()
        choices.addView(label(Txt.NIGHT_WHAT, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(22)))
        for ((p, name) in listOf(NightPick.TODAY to Txt.NIGHT_TODAY, NightPick.ALL to Txt.NIGHT_ALL)) {
            choices.addView(option(name, p == pick) {
                pick = p
                Prefs.setNight(this, pick, minutes)
                choose()
            }, lp(MATCH, dp(48), t = dp(8)))
        }
        choices.addView(label(Txt.NIGHT_HOW_LONG, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(22)))
        val r = row()
        NightPlan.MINUTES.forEachIndexed { i, m ->
            r.addView(option(m.toString(), m == minutes) {
                minutes = m
                Prefs.setNight(this, pick, minutes)
                choose()
            }, lp(0, dp(48), 1f, l = if (i == 0) 0 else dp(8)))
        }
        choices.addView(r, lp(MATCH, WRAP, t = dp(8)))
    }

    private fun option(name: String, on: Boolean, click: () -> Unit): View =
        pill(name, if (on) pal.accent else pal.card, if (on) pal.onAccent else pal.ink, 15f, 14).apply {
            setPadding(dp(8), 0, dp(8), 0)
            isSelected = on
            setOnClickListener { click() }
        }

    private fun tapped() {
        when (NightState.phase) {
            NightState.Phase.PREPARING, NightState.Phase.PLAYING -> NightService.stop(this)
            else -> {
                NightState.phase = NightState.Phase.PREPARING
                NightService.start(this, pick, minutes)
            }
        }
        refresh()
    }

    private fun refresh() {
        val on = NightState.phase == NightState.Phase.PREPARING || NightState.phase == NightState.Phase.PLAYING
        val name = if (on) Txt.STOP_PLAY else Txt.NIGHT_START
        if (button.text.toString() != name) {
            button.text = name
            button.setTextColor(if (on) pal.red else pal.onAccent)
            button.background = ripple(if (on) pal.redSoft else pal.accent, if (on) pal.red else pal.onAccent, 16)
        }
        choices.alpha = if (on) 0.5f else 1f
        status.text = when (NightState.phase) {
            NightState.Phase.PREPARING -> Txt.NIGHT_PREPARING + if (NightState.total > 0) " " + Txt.position(NightState.done, NightState.total) else ""
            NightState.Phase.PLAYING -> Txt.nightLeft(((NightState.until - SystemClock.elapsedRealtime() + 59_999L) / 60_000L).toInt())
            else -> ""
        }
        remark.text = mixed(NightState.message)
        remark.visibility = if (NightState.message.isEmpty()) View.GONE else View.VISIBLE
    }
}
