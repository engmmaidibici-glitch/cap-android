package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** A stored line of a review: a sure correction, or ([unsure]) a doubt, whose line is in [Point.saidFr]. */
data class PointRow(val point: Point, val unsure: Boolean)

/**
 * One evening story: Claude's better version, and what was heard of it; [betterFr] is "" when Claude never
 * answered (R58), so the review still sees what he said.
 */
data class StoryLine(val date: LocalDate, val betterFr: String, val heardFr: String = "")

/** One Sunday test as the review reads it. [transcript] is what was heard, "" when it was never sent. */
data class TestLine(val date: LocalDate, val words: Int, val seconds: Int, val pauses: Int, val transcript: String)

/** A lesson taken, as the review reads it. */
data class LessonLine(val date: LocalDate, val id: Int, val titleAr: String)

/** One conversation, line by line: [reviewed] is false when Claude's review never came, so nobody has judged it yet. */
data class TalkLine(val date: LocalDate, val scenario: String, val kind: String, val reviewed: Boolean, val errorLines: Int, val lines: List<Turn>)

/** What v1.1 adds to the report: his first tries as they were, whole conversations, and what went wrong with Claude. */
data class Details(
    val lessons: List<LessonLine> = emptyList(),
    /** The lesson that comes next in the app's order, null when all are done. */
    val nextLesson: Int? = null,
    val tries: List<TryRow> = emptyList(),
    val talks: List<TalkLine> = emptyList(),
    val unreadable: List<BadAnswer> = emptyList(),
    /** R62: the last day the report covers; before Sunday while the week is in progress. Null: not said (older reports). */
    val asOf: LocalDate? = null,
    /** How many of the week's 7 days are measured: the days after [asOf] are null in `perDay`, never 0. */
    val daysMeasured: Int = 7,
    /** R60: the «يوم ورشة» days of the week, whose goal was the conversation alone. */
    val lightDays: List<LocalDate> = emptyList(),
    /** R71: the days the day's conversation step was done (the Sunday test included): the family board's ticks and streaks. */
    val talkDays: List<LocalDate> = emptyList(),
)

/**
 * The weekly report: what the scheduled Claude review reads every Sunday night to rewrite the teacher file.
 * It holds the numbers as measured and everything the review needs, since it sees nothing else of the week.
 * A number that was not measured or could not be compared is null, never 0.
 */
object Report {
    /** The sure corrections, and apart from them the doubts as Claude wrote them: a doubt is never a correction. */
    fun split(rows: List<PointRow>): Pair<List<Point>, List<String>> =
        rows.filter { !it.unsure }.map { it.point } to rows.filter { it.unsure }.map { it.point.saidFr }

    fun weekly(id: String, w: Week, points: List<Point>, unsure: List<String>, raconte: List<StoryLine>, tests: List<TestLine>, more: Details = Details()): String =
        JSONObject()
            .put("week", id)
            .put("asOf", orNull(more.asOf?.toString()))
            .put("minutes", JSONObject().put("perDay", array(w.minutesPerDay.mapIndexed { i, m -> if (i < more.daysMeasured) m else JSONObject.NULL })).put("total", w.total))
            .put("daysMet", w.daysMet)
            .put("wpm", JSONObject().put("value", orNull(w.wpm)).put("delta", orNull(w.wpmDelta)).put("spokenMinutes", w.spokenMinutes))
            .put("pauses", JSONObject().put("perMinDeltaPct", orNull(w.pausesPerMinDeltaPct)).put("perMin", orNull(w.pausesPerMin)))
            .put("missions", JSONObject().put("used", w.missionsUsed).put("given", w.missionsGiven))
            .put("corrections", array(points.map { JSONObject().put("said", it.saidFr).put("better", it.betterFr).put("why", it.whyAr) }))
            .put("toCheck", array(unsure))
            .put("raconte", array(raconte.map { JSONObject().put("date", it.date.toString()).put("better", it.betterFr).put("heard", it.heardFr) }))
            .put("tests", array(tests.map {
                JSONObject().put("date", it.date.toString()).put("words", it.words).put("seconds", it.seconds)
                    .put("pauses", it.pauses).put("transcript", it.transcript)
            }))
            .put("lessons", array(more.lessons.map { JSONObject().put("date", it.date.toString()).put("id", it.id).put("title", it.titleAr) }))
            .put("nextLesson", orNull(more.nextLesson))
            .put("tries", array(more.tries.map {
                JSONObject().put("date", it.date.toString()).put("kind", it.kind).put("lesson", it.lessonId).put("first", it.first)
                    .put("target", it.targetFr).put("heard", it.heardFr)
                    .put("verdict", orNull(it.verdict?.kind?.code)).put("better", it.verdict?.betterFr ?: "").put("why", it.verdict?.whyAr ?: "")
            }))
            .put("talks", array(more.talks.map { t ->
                JSONObject().put("date", t.date.toString()).put("scenario", t.scenario).put("kind", t.kind).put("reviewed", t.reviewed)
                    .put("errorLines", if (t.errorLines < 0) JSONObject.NULL else t.errorLines)
                    .put("lines", array(t.lines.map { (if (it.fromMe) "Moi: " else "Lui: ") + it.fr }))
            }))
            .put("unreadable", array(more.unreadable.map {
                JSONObject().put("date", it.date.toString()).put("task", it.task).put("stop", it.stop).put("text", it.text)
            }))
            .put("lightDays", array(more.lightDays.map { it.toString() }))
            .put("talkDays", array(more.talkDays.map { it.toString() }))
            .toString(2)

    /** The days of the week starting on [from] that are measured by [asOf]: 0 to 7. */
    fun daysMeasured(from: LocalDate, asOf: LocalDate): Int =
        (java.time.temporal.ChronoUnit.DAYS.between(from, asOf) + 1).coerceIn(0L, 7L).toInt()

    /** JSONObject drops a key given a Kotlin null; the review must see it. */
    private fun orNull(v: Any?): Any = v ?: JSONObject.NULL

    private fun array(items: List<Any>): JSONArray = JSONArray().apply { items.forEach { put(it) } }
}

/** Puts the report of the 7 days ending on a date together from the database. */
object ReportBuilder {
    /**
     * [firstDay]: the day the app was first opened (Prefs.firstDay). [asOf]: the last day measured, [end] for a
     * finished week, today for the week in progress (R62). [lightDays]: every «يوم ورشة» kept (R60).
     */
    fun build(db: Db, end: LocalDate, firstDay: LocalDate, bundle: ContentBundle, asOf: LocalDate = end, lightDays: Set<LocalDate> = emptySet()): String {
        val from = end.minusDays(6)
        val week = Stats.week(db.days(end.minusDays(13), end), end, firstDay, asOf)
        val (points, unsure) = Report.split(db.pointsBetween(from, end))
        val tests = db.tests().filter { it.date >= from && it.date <= end }
            .map { TestLine(it.date, it.words, it.seconds, it.pauses, it.transcript) }
        val more = details(db, from, end, firstDay, bundle).copy(
            asOf = asOf,
            daysMeasured = Report.daysMeasured(from, asOf),
            lightDays = LightDay.between(lightDays, from, minOf(end, asOf)),
            talkDays = db.days(from, minOf(end, asOf)).filter { it.talkDone }.map { it.date }.sorted(),
        )
        return Report.weekly(Stats.weekId(end), week, points, unsure, db.raconteBetween(from, end), tests, more)
    }

    private fun details(db: Db, from: LocalDate, end: LocalDate, firstDay: LocalDate, bundle: ContentBundle): Details {
        val logs = db.days(minOf(firstDay, from), end)
        val taken = logs.filter { it.date >= from && StepKind.LESSON.name in it.doneSteps && it.lessonId > 0 }
        return Details(
            lessons = taken.map { LessonLine(it.date, it.lessonId, bundle.lesson(it.lessonId)?.titleAr ?: "") },
            nextLesson = Curriculum.next(bundle.order, Curriculum.done(logs, end)),
            tries = Tries.forReport(db.tries(from, end)),
            talks = db.sessions(from, end).filter { it.kind == Db.KIND_TALK || it.kind == Db.KIND_MAKEUP }.mapNotNull { s ->
                val lines = db.turns(s.id).map { Turn(it.fromMe, it.fr) }
                if (lines.none { it.fromMe }) null
                else TalkLine(s.date, bundle.scenarios.firstOrNull { it.id == s.scenarioId }?.titleAr ?: "", s.kind, s.ended, s.errorLines, lines)
            },
            unreadable = db.badAnswers(from, end),
        )
    }
}
