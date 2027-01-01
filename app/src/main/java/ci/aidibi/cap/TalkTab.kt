package ci.aidibi.cap

import android.content.Context
import android.view.View
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The «تحدّث» tab (R37): every conversation scenario, with its role and its pressure for this week, to practise
 * freely; a conversation started here counts towards the day's conversation and minutes. On Sundays (R38) the
 * day's conversation is the test: its card comes first, and conversations add practice minutes only. Built
 * again on every resume.
 */
class TalkTab(
    private val ctx: Context,
    private val pal: Pal,
    private val bundle: ContentBundle,
    /** Opens a talk screen: the mode, and the scenario chosen (null for the test). */
    private val onOpen: (TalkMode, String?) -> Unit,
) {
    private fun dp(v: Int) = ctx.dp(v)

    fun build(): View {
        val today = LocalDate.now()
        val week = TalkModel.weekIndex(Prefs.firstDay(ctx), today)
        val page = ctx.column().apply { setPadding(dp(16), dp(20), dp(16), dp(16)) }
        page.addView(ctx.label(Txt.TAB_TALK, 24f, pal.ink, 700), lp(MATCH, WRAP))
        val sunday = today.dayOfWeek == DayOfWeek.SUNDAY && Learner.profile.sundayTest // R66
        // R38: on Sundays the day's conversation is the test; conversations here add practice minutes only.
        page.addView(ctx.label(if (sunday) Txt.TALK_TAB_SUNDAY else Txt.TALK_TAB_HINT, 14f, pal.quiet, 400, 3).apply { setLineHeight(ctx.sp(21f)) }, lp(MATCH, WRAP, t = dp(6)))
        var gap = 16
        if (sunday) {
            page.addView(testCard(), lp(MATCH, WRAP, t = dp(gap)))
            gap = 10
        }
        for (s in bundle.scenarios.filter { it.id != TalkModel.TEST_ID }) {
            page.addView(scenarioCard(TalkModel.effective(s, week)), lp(MATCH, WRAP, t = dp(gap)))
            gap = 10
        }
        return page
    }

    private fun scenarioCard(s: Scenario): View {
        val c = ctx.row().apply {
            background = ctx.ripple(pal.card, pal.accent, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            contentDescription = s.titleAr
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen(TalkMode.SCENARIO, s.id) }
        }
        val t = ctx.column()
        t.addView(ctx.label(s.titleAr, 15f, pal.ink, 700, 2), lp(MATCH, WRAP))
        t.addView(ctx.label(s.roleAr, 13f, pal.quiet, 400, 2), lp(MATCH, WRAP, t = dp(2)))
        c.addView(t, lp(0, WRAP, 1f))
        c.addView(ctx.chip(Txt.pressure(s.pressure), pal.orangeSoft, pal.orangeInk), lp(WRAP, WRAP, l = dp(10)))
        return c
    }

    private fun testCard(): View {
        val c = ctx.column().apply {
            background = ctx.ripple(pal.accentSoft, pal.accent, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            contentDescription = Txt.TEST_TITLE
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen(TalkMode.SUNDAY_TEST, null) }
        }
        c.addView(ctx.label(Txt.TEST_TITLE + HomeModel.SEP + Txt.minutes(TalkModel.TEST_TARGET_SEC / 60), 15f, pal.accent, 700), lp(MATCH, WRAP))
        c.addView(ctx.label(Txt.TEST_CARD_HINT, 13f, pal.ink, 400, 2), lp(MATCH, WRAP, t = dp(2)))
        return c
    }
}
