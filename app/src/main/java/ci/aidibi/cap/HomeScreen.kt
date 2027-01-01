package ci.aidibi.cap

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * The «اليوم» tab, as artboard «1 · الرئيسية»: the date and greeting with Cap on the other side, the blue goal
 * card, the family board when there is a family (R71), then «مسار اليوم» as a timeline whose dots run down the right
 * side. Built again on every resume, since steps are done in other screens.
 */
class HomeScreen(
    private val ctx: Context,
    private val pal: Pal,
    private val db: Db,
    private val bundle: ContentBundle,
    private val onSettings: () -> Unit,
    /** «ابدأ» on the step to do now, with the number of the lesson to take (kept within the lessons that exist). */
    private val onStart: (Step, Int) -> Unit,
    /** «استعملتُها» on the mission card. */
    private val onMissionUsed: (Chunk) -> Unit,
    /** The speaker: says the French aloud; the speaker tapped shows «…» while the voice is fetched. */
    private val onSpeak: (String, View) -> Unit,
    /** A finished step touched: its screen opens again to look at it. */
    private val onReopen: (Step, Int) -> Unit,
    /** Word meanings and «لماذا هكذا؟» on the mission. */
    private val explainer: Explainer,
    /** Opens another screen: the lessons, the bedtime loop, a past day. */
    private val onOpen: (Intent) -> Unit,
    /** Something on this screen changed the day (a «يوم ورشة» taken or cancelled): it is built again. */
    private val onChanged: () -> Unit = {},
) {
    private fun dp(v: Int) = ctx.dp(v)
    private var today: LocalDate = LocalDate.now()

    fun build(): View {
        val now = LocalDateTime.now()
        today = now.toLocalDate()
        val first = Prefs.firstDay(ctx)
        val logs = db.days(first, today) // all history since first use: a few hundred rows at most
        val lightDays = Prefs.lightDays(ctx)
        val plan = DayPlan.build(HomeModel.dayInput(today, first, logs, Prefs.times(ctx), Prefs.passed(ctx, today), today in lightDays))
        val focus = (db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT).focusLessonIds
        val lessonNo = HomeModel.lessonOfDay(plan, logs, today, bundle.order, focus)
        val lesson = bundle.lesson(lessonNo)
        val taught = HomeModel.taught(logs, today, lessonNo)
        val practiceMin = HomeModel.practiceMin(logs, today)
        val hero = HomeModel.hero(plan, practiceMin, HomeModel.streak(logs, today))

        // The ring of the step to do now reaches past the timeline's edge into this padding.
        val page = ctx.column().apply {
            setPadding(dp(18), dp(20), dp(18), dp(10))
            clipChildren = false
            clipToPadding = false
        }
        page.addView(header(now), lp(MATCH, WRAP))
        keyWarning()?.let { page.addView(it, lp(MATCH, WRAP, t = dp(12))) }
        syncWarning(first)?.let { page.addView(it, lp(MATCH, WRAP, t = dp(12))) }
        page.addView(heroCard(hero), lp(MATCH, WRAP, t = dp(12)))
        page.addView(familySlot(logs, hero.streak), lp(MATCH, WRAP))
        lightCard(plan, lightDays, goalMet = plan.talkDone && practiceMin >= Learner.profile.goalMin)?.let { page.addView(it, lp(MATCH, WRAP, t = dp(10))) }
        for (m in Reviews.missing(db, today)) page.addView(missingCard(m), lp(MATCH, WRAP, t = dp(10)))
        page.addView(ctx.label(Txt.TODAY_PLAN, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(12)))
        page.addView(timeline(plan, lesson, lessonNo, missionChunk(lessonNo, today, taught)), lp(MATCH, WRAP, t = dp(12)))
        val more = ctx.row().apply { gravity = Gravity.TOP }
        more.addView(door(R.drawable.ic_book, Txt.MY_LESSONS, Txt.lessonsTaken(Curriculum.done(logs).count { it in bundle.order }, bundle.lessons.size), LessonsActivity::class.java), lp(0, MATCH, 1f))
        more.addView(door(R.drawable.ic_moon, Txt.NIGHT, Txt.NIGHT_CARD, NightActivity::class.java), lp(0, MATCH, 1f, l = dp(10)))
        page.addView(more, lp(MATCH, WRAP, t = dp(18), b = dp(8)))
        return page
    }

    /**
     * Today's mission: the one already given today, else [Mission.pick] from the shipped chunks (written and
     * reviewed in advance) whose grammar he has been taught, saved at once so that it does not change during the day.
     */
    private fun missionChunk(lessonNo: Int, today: LocalDate, taught: Set<Int>): Chunk? {
        val chunks = bundle.chunks.filter { Curriculum.ready(it, taught) }.ifEmpty { bundle.chunks }
        if (chunks.isEmpty()) return null
        db.missionFor(today)?.let { id -> bundle.chunks.firstOrNull { it.id == id }?.let { return it } }
        val c = Mission.pick(lessonNo, chunks, db.usedMissionIds(), today)
        db.saveMission(today, c.id)
        return c
    }

    /**
     * The step's name. A conversation still to do also names its scenario, as artboard 1's «محادثة: اجتماع مع
     * الرقابة»; on Sundays the conversation step is the test.
     */
    private fun name(s: Step, lesson: Lesson?): String {
        val plain = HomeModel.stepLabel(s, lesson)
        if (s.state == StepState.DONE) return plain
        val mode = TalkModel.modeFor(s.kind, today) ?: return plain
        return when (mode) {
            TalkMode.SUNDAY_TEST -> Txt.TEST_TITLE
            TalkMode.SCENARIO, TalkMode.MAKEUP ->
                TalkActivity.planned(ctx, db, bundle.scenarios, mode, today)?.let { plain + ": " + it.titleAr } ?: plain
            TalkMode.RACONTE -> plain
        }
    }

    private fun hint(s: Step): String =
        if (TalkModel.modeFor(s.kind, today) == TalkMode.SUNDAY_TEST) Txt.TEST_CARD_HINT else HomeModel.stepHint(s.kind)

    // header: date and greeting on the right, Cap and the gear on the left

    private fun header(now: LocalDateTime): View {
        val r = ctx.row().apply { gravity = Gravity.TOP }
        val hello = ctx.column()
        hello.addView(ctx.label(HomeModel.dateLine(now), 13f, pal.quiet, 500), lp(MATCH, WRAP))
        val name = Prefs.name(ctx)
        val greeting = if (name.isBlank()) Txt.HELLO else Txt.HELLO + " " + name
        hello.addView(ctx.label(greeting, 24f, pal.ink, 700), lp(MATCH, WRAP, t = dp(2)))
        r.addView(hello, lp(0, WRAP, 1f))

        val brand = ctx.column()
        brand.addView(ctx.fr(Brand.APP_NAME, 20f, pal.accent, 800, 1).apply {
            letterSpacing = -0.025f
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }, lp(MATCH, WRAP))
        brand.addView(ctx.fr(Brand.APP_TAGLINE, 10f, pal.quiet, 600, 1).apply {
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }, lp(MATCH, WRAP))
        r.addView(brand, lp(WRAP, WRAP, l = dp(8)))

        // The icon sits at the top of its 44 dp target, level with the first line of text.
        val gear = ctx.iconButton(R.drawable.ic_gear, 0, pal.quiet, Txt.SETTINGS, box = 44, glyph = 22).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
            setOnClickListener { onSettings() }
        }
        r.addView(gear, lp(dp(44), dp(44), l = dp(4)))
        return r
    }

    /** The Claude key is about to stop working, or has: said here, before a lesson fails on it. */
    private fun keyWarning(): View? {
        if (Prefs.claudeKey(ctx).isEmpty()) return null
        val days = HomeModel.keyWarningDays(Prefs.keyExpiry(ctx), today) ?: return null
        val c = ctx.card(pal, pal.orangeSoft).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onSettings() }
        }
        c.addView(ctx.label(Txt.keyExpiry(days), 14f, pal.orangeInk, 700, 4), lp(MATCH, WRAP))
        return c
    }

    /** Whether the last [build] showed the red sync card (R61): a sync that works then builds the screen again. */
    var warnedSync = false
        private set

    /** R61: the weekly teacher cannot see him (no token, or no sync that worked for a week); a touch opens Settings. */
    private fun syncWarning(first: LocalDate): View? {
        val ok = Prefs.lastSyncOk(ctx).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        val text = HomeModel.syncWarning(Prefs.githubToken(ctx).isNotBlank(), ok, first, today) ?: return null
        warnedSync = true
        val c = ctx.card(pal, pal.redSoft).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onSettings() }
        }
        c.addView(ctx.label(text, 14f, pal.red, 700, 4), lp(MATCH, WRAP))
        return c
    }

    /**
     * R60: «يوم ورشة». Offered while the full goal is not met and the week still has one; once taken, it says so
     * and can be cancelled the same day. When the week's are used up, a quiet line says why there is no offer.
     */
    private fun lightCard(plan: Plan, days: Set<LocalDate>, goalMet: Boolean): View? {
        val c = ctx.card(pal, pal.accentSoft)
        when {
            plan.light -> {
                c.addView(ctx.label(Txt.LIGHT_DAY, 14f, pal.accent, 700), lp(MATCH, WRAP))
                c.addView(ctx.pill(Txt.LIGHT_CANCEL, pal.card, pal.accent, 13f).apply { setOnClickListener { setLight(false) } }, lp(MATCH, dp(40), t = dp(8)))
            }
            LightDay.canTake(days, today, goalMet) -> {
                c.addView(ctx.label(Txt.LIGHT_OFFER, 14f, pal.ink, 600, 4), lp(MATCH, WRAP))
                c.addView(ctx.label(Txt.lightLeft(LightDay.left(days, today)), 12f, pal.quiet, 400, 2), lp(MATCH, WRAP, t = dp(4)))
                c.addView(ctx.pill(Txt.LIGHT_TAKE, pal.accent, pal.onAccent, 14f).apply { setOnClickListener { setLight(true) } }, lp(MATCH, dp(44), t = dp(10)))
            }
            !goalMet && !(today.dayOfWeek == DayOfWeek.SUNDAY && Learner.profile.sundayTest) -> return ctx.label(Txt.LIGHT_USED_UP, 12f, pal.quiet, 400, 2)
            else -> return null
        }
        return c
    }

    /** A screen built before midnight only shows the new day: the button of yesterday does nothing to today. */
    private fun setLight(on: Boolean) {
        if (LocalDate.now() == today) {
            Prefs.setLight(ctx, today, on)
            Reminders.stepDone(ctx) // the reminders and the widget follow the day's new goal
        }
        onChanged()
    }

    /** R71: fills the family card again; kept here, since [FamilyJob] holds it only weakly. */
    private var familyFill: (() -> Unit)? = null

    /** R71: the family card's place under the goal card, filled again when a fetch ([FamilyJob]) brings new data. */
    private fun familySlot(logs: List<DayLog>, streak: Int): View {
        val slot = FrameLayout(ctx)
        val fill: () -> Unit = fill@{
            slot.removeAllViews()
            val card = familyCard(logs, streak) ?: return@fill
            slot.addView(card, FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })
        }
        familyFill = fill
        fill()
        FamilyJob.run(ctx, fill)
        return slot
    }

    /**
     * R71: «العائلة» when the family is more than one: each member's today (a green tick or a grey dot), streak and
     * minutes this week; no mistake and no conversation. This phone's own line comes from the phone, the others' from
     * their last report.
     */
    private fun familyCard(logs: List<DayLog>, streak: Int): View? {
        val rows = FamilyBoard.rows(Prefs.familyBoard(ctx), today).ifEmpty { return null }
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val c = ctx.card(pal, pal.card, 14, 14)
        c.addView(ctx.label(TxtFamily.BOARD, 13f, pal.quiet, 700), lp(MATCH, WRAP))
        for (r in rows) {
            val shown = if (r.id != Learner.profile.id) r else r.copy(
                arrived = true,
                talkedToday = logs.any { it.date == today && it.talkDone },
                streak = streak,
                weekMinutes = logs.filter { it.date >= monday && it.date <= today }.sumOf { it.practiceSec / 60 },
            )
            c.addView(boardRow(shown), lp(MATCH, WRAP, t = dp(8)))
        }
        return c
    }

    /** «✓ الأم 🔥 3 · 45 د»: the dot, the role, then the streak and the week's minutes on the other side. */
    private fun boardRow(r: BoardRow): View {
        val line = ctx.row().apply { minimumHeight = dp(28) }
        val dot = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER
            contentDescription = if (r.talkedToday) TxtFamily.TALK_DONE else TxtFamily.TALK_NOT_YET
            if (r.talkedToday) {
                background = circle(pal.green)
                addView(ctx.icon(R.drawable.ic_check, pal.onGreen, 12), lp(dp(12), dp(12)))
            } else {
                addView(View(ctx).apply { background = circle(pal.muted) }, lp(dp(10), dp(10)))
            }
        }
        line.addView(dot, lp(dp(20), dp(20), r = dp(10)))
        line.addView(ctx.label(Profiles.find(r.id)?.boardAr ?: r.id, 14f, pal.ink, 600), lp(0, WRAP, 1f))
        if (!r.arrived) {
            line.addView(ctx.label(TxtFamily.NOTHING_YET, 12f, pal.quiet, 500), lp(WRAP, WRAP, l = dp(8)))
            return line
        }
        val flame = ctx.row().apply { contentDescription = TxtFamily.streak(r.streak) }
        flame.addView(ctx.icon(R.drawable.ic_flame, pal.orange, 14), lp(dp(14), dp(14)))
        flame.addView(ctx.label(r.streak.toString(), 13f, pal.ink, 700), lp(WRAP, WRAP, l = dp(4)))
        line.addView(flame, lp(WRAP, WRAP, l = dp(8)))
        line.addView(ctx.label(Txt.minutesShort(r.weekMinutes), 13f, pal.quiet, 600).apply {
            minWidth = dp(44)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            contentDescription = TxtFamily.weekMinutes(r.weekMinutes)
        }, lp(WRAP, WRAP, l = dp(12)))
        return line
    }

    /** A past day whose review or better version never came: said here until he asks for it. */
    private fun missingCard(m: Missing): View {
        val c = ctx.column().apply {
            background = ctx.ripple(pal.orangeSoft, pal.orangeInk, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen(DayActivity.of(ctx, m.date)) }
        }
        c.addView(ctx.label(Txt.missing(m.date, m.talks.isNotEmpty(), m.story), 14f, pal.orangeInk, 700, 4), lp(MATCH, WRAP))
        c.addView(ctx.label(Txt.OPEN_AND_ASK, 13f, pal.orangeInk, 500, 2), lp(MATCH, WRAP, t = dp(4)))
        return c
    }

    /** A way to another screen: an icon, its name, and a line on it. */
    private fun door(icon: Int, name: String, hint: String, screen: Class<*>): View {
        val c = ctx.column().apply {
            background = ctx.ripple(pal.card, pal.accent, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = name
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen(Intent(ctx, screen)) }
        }
        val top = ctx.row()
        top.addView(ctx.icon(icon, pal.accent, 18), lp(dp(18), dp(18), r = dp(8)))
        top.addView(ctx.label(name, 15f, pal.ink, 700), lp(0, WRAP, 1f))
        c.addView(top, lp(MATCH, WRAP))
        c.addView(ctx.label(hint, 12f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(6)))
        return c
    }

    // the goal card

    private fun heroCard(h: Hero): View {
        val c = ctx.column().apply {
            background = shape(pal.hero, dp(22).toFloat())
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        val top = ctx.row().apply { gravity = Gravity.TOP }
        val goal = ctx.column()
        goal.addView(ctx.label(Txt.GOAL_TODAY, 13f, alpha(pal.onHero, 230), 600), lp(MATCH, WRAP))
        goal.addView(ctx.label(minutesOfGoal(h), 30f, pal.onHero, 700), lp(MATCH, WRAP, t = dp(2)))
        top.addView(goal, lp(0, WRAP, 1f))
        top.addView(streakChip(h.streak), lp(WRAP, WRAP, l = dp(8)))
        c.addView(top, lp(MATCH, WRAP))
        c.addView(ctx.meter(h.minutes.toFloat() / h.target, pal.onHero, alpha(pal.onHero, 71)), lp(MATCH, dp(8), t = dp(10)))
        c.addView(ctx.label(h.line, 14f, pal.onHero, 400, 4).apply { setLineHeight(ctx.sp(21f)) }, lp(MATCH, WRAP, t = dp(10)))
        return c
    }

    /** «8 / 30 دقيقة»: the minutes large, the goal smaller and lighter. */
    private fun minutesOfGoal(h: Hero): CharSequence {
        val head = h.minutes.toString()
        val s = SpannableString(head + " / " + Txt.minutes(h.target))
        s.setSpan(AbsoluteSizeSpan(ctx.sp(16f)), head.length, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(TypefaceSpan(Fonts.arabic(ctx, 600)), head.length, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    private fun streakChip(days: Int): View = ctx.row().apply {
        background = shape(alpha(pal.onHero, 46), dp(999).toFloat())
        setPadding(dp(12), dp(7), dp(12), dp(7))
        addView(ctx.icon(R.drawable.ic_flame, pal.onHero, 16), lp(dp(16), dp(16)))
        addView(ctx.label(Txt.days(days), 13f, pal.onHero, 700), lp(WRAP, WRAP, l = dp(6)))
    }

    // «مسار اليوم»

    private fun timeline(plan: Plan, lesson: Lesson?, lessonNo: Int, mission: Chunk?): View {
        val col = ctx.column().apply { clipChildren = false }
        val whens = HomeModel.whens(plan.steps)
        plan.steps.forEachIndexed { i, s ->
            val row = when {
                s.state == StepState.DONE -> doneRow(s, lesson, lessonNo, whens[i])
                s.kind == StepKind.MISSION -> missionRow(whens[i], mission)
                s.state == StepState.NOW -> nowRow(s, lesson, lessonNo, whens[i])
                s.state == StepState.PASSED -> passedRow(s, lesson, lessonNo, whens[i])
                else -> laterRow(s, lesson, whens[i])
            }
            val below = when {
                i == plan.steps.lastIndex -> 0
                s.state == StepState.LATER && s.kind != StepKind.MISSION -> 8
                else -> 10
            }
            col.addView(row, lp(MATCH, WRAP, b = dp(below)))
        }
        return col
    }

    /** A dot on the right, 12 dp, then the step. */
    private fun stepRow(dot: View, dotLp: LinearLayout.LayoutParams, body: View, centred: Boolean = false): View = ctx.row().apply {
        gravity = if (centred) Gravity.CENTER_VERTICAL else Gravity.TOP
        clipChildren = false
        addView(dot, dotLp)
        addView(body, lp(0, WRAP, 1f))
    }

    private fun dotLp() = lp(dp(24), dp(24), r = dp(12))

    /** «7:05 · تمّ», «الظهر 13:00 · 7 دقائق · الآن»: small, bold, slightly spaced. */
    private fun tag(text: String, color: Int) = ctx.label(text, 11f, color, 700).apply { letterSpacing = 0.02f }

    /** A finished step; a touch opens it again, only to look at it. */
    private fun doneRow(s: Step, lesson: Lesson?, lessonNo: Int, whenText: String): View {
        val dot = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER
            background = circle(pal.green)
            addView(ctx.icon(R.drawable.ic_check, pal.onGreen, 14), lp(dp(14), dp(14)))
        }
        val body = ctx.row()
        body.addView(ctx.label(name(s, lesson), 14f, pal.ink, 600, 2), lp(0, WRAP, 1f))
        body.addView(tag(whenText, pal.green), lp(WRAP, WRAP, l = dp(8)))
        body.addView(ctx.icon(R.drawable.ic_chevron, pal.muted, 16).apply { rotation = 180f }, lp(dp(16), dp(16), l = dp(4)))
        return stepRow(dot, dotLp(), body, centred = true).apply {
            background = ctx.ripple(0, pal.accent, 10)
            minimumHeight = dp(40)
            isClickable = true
            isFocusable = true
            setOnClickListener { onReopen(s, lessonNo) }
        }
    }

    private fun missionRow(whenText: String, chunk: Chunk?): View {
        val dot = View(ctx).apply { background = circle(pal.card, pal.orange, dp(2)) }
        val body = ctx.column()
        body.addView(tag(whenText + HomeModel.SEP + Txt.STEP_MISSION, pal.orangeInk), lp(MATCH, WRAP))
        if (chunk != null) {
            val c = ctx.card(pal, pal.orangeSoft)
            c.addView(ctx.fr(chunk.fr, 16f, pal.ink, 600).apply {
                setLineHeight(ctx.sp(23f))
                explainer.attach(this, chunk.ar)
            }, lp(MATCH, WRAP))
            c.addView(ctx.label(chunk.ar, 13f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(4)))
            val buttons = ctx.row()
            buttons.addView(ctx.pill(Txt.MISSION_USED, pal.orange, pal.onOrange).apply { setOnClickListener { onMissionUsed(chunk) } }, lp(0, dp(44), 1f))
            buttons.addView(ctx.iconButton(R.drawable.ic_speaker, pal.card, pal.orangeInk, Txt.LISTEN_PHRASE).apply {
                setOnClickListener { onSpeak(chunk.fr, it) }
            }, lp(dp(44), dp(44), l = dp(8)))
            c.addView(buttons, lp(MATCH, WRAP, t = dp(10)))
            c.addView(ctx.pill(Txt.WHY, pal.card, pal.orangeInk, 13f).apply { setOnClickListener { explainer.open(chunk.fr, chunk.ar) } }, lp(MATCH, dp(40), t = dp(8)))
            body.addView(c, lp(MATCH, WRAP, t = dp(6)))
        }
        return stepRow(dot, dotLp(), body)
    }

    private fun nowRow(s: Step, lesson: Lesson?, lessonNo: Int, whenText: String): View {
        // A 24 dp dot with a 5 dp soft ring around it, drawn past the row's edges by negative margins.
        val ring = LayerDrawable(arrayOf<Drawable>(circle(pal.accentSoft), circle(pal.accent))).apply { setLayerInset(1, dp(5), dp(5), dp(5), dp(5)) }
        val dot = View(ctx).apply { background = ring }
        val dotLp = lp(dp(34), dp(34), l = -dp(5), t = -dp(5), r = dp(7), b = -dp(5))

        val body = ctx.column().apply { clipChildren = false }
        body.addView(tag(whenText, pal.accent), lp(MATCH, WRAP))
        val c = ctx.row().apply {
            background = shape(pal.card, dp(14).toFloat())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            if (!pal.night) elevation = dp(1).toFloat()
        }
        val texts = ctx.column()
        texts.addView(ctx.label(name(s, lesson), 15f, pal.ink, 700, 2), lp(MATCH, WRAP))
        texts.addView(ctx.label(hint(s), 13f, pal.quiet, 400, 2), lp(MATCH, WRAP, t = dp(2)))
        c.addView(texts, lp(0, WRAP, 1f))
        c.addView(ctx.pill(Txt.START, pal.accent, pal.onAccent).apply { setOnClickListener { onStart(s, lessonNo) } }, lp(WRAP, dp(44), l = dp(12)))
        body.addView(c, lp(MATCH, WRAP, t = dp(6)))
        return stepRow(dot, dotLp, body)
    }

    /** A network step he moved past today (R51): «فاتت» in orange, and «ابدأ» to try it again. */
    private fun passedRow(s: Step, lesson: Lesson?, lessonNo: Int, whenText: String): View {
        val dot = View(ctx).apply { background = circle(pal.card, pal.orange, dp(2)) }
        val body = ctx.row()
        val texts = ctx.column()
        texts.addView(tag(whenText, pal.orangeInk), lp(MATCH, WRAP))
        texts.addView(ctx.label(name(s, lesson), 15f, pal.ink, 700, 2), lp(MATCH, WRAP, t = dp(2)))
        body.addView(texts, lp(0, WRAP, 1f))
        body.addView(ctx.pill(Txt.START, pal.accentSoft, pal.accent).apply { setOnClickListener { onStart(s, lessonNo) } }, lp(WRAP, dp(44), l = dp(12)))
        return stepRow(dot, dotLp(), body)
    }

    private fun laterRow(s: Step, lesson: Lesson?, whenText: String): View {
        val dot = View(ctx).apply { background = circle(pal.card, pal.muted, dp(2)) }
        val body = ctx.column()
        body.addView(tag(whenText, pal.quiet), lp(MATCH, WRAP))
        body.addView(ctx.label(name(s, lesson), 15f, pal.ink, 700, 2), lp(MATCH, WRAP, t = dp(2)))
        return stepRow(dot, dotLp(), body)
    }
}
