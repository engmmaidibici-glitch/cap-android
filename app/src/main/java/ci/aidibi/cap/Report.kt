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

/**
 * The weekly report: what the scheduled Claude review reads every Sunday night to rewrite the teacher file.
 * It holds the numbers as measured and everything the review needs, since it sees nothing else of the week.
 * A number that was not measured or could not be compared is null, never 0.
 */
object Report {
    /** The sure corrections, and apart from them the doubts as Claude wrote them: a doubt is never a correction. */
    fun split(rows: List<PointRow>): Pair<List<Point>, List<String>> =
        rows.filter { !it.unsure }.map { it.point } to rows.filter { it.unsure }.map { it.point.saidFr }

    fun weekly(id: String, w: Week, points: List<Point>, unsure: List<String>, raconte: List<StoryLine>, tests: List<TestLine>): String =
        JSONObject()
            .put("week", id)
            .put("minutes", JSONObject().put("perDay", array(w.minutesPerDay)).put("total", w.total))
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
            .toString(2)

    /** JSONObject drops a key given a Kotlin null; the review must see it. */
    private fun orNull(v: Any?): Any = v ?: JSONObject.NULL

    private fun array(items: List<Any>): JSONArray = JSONArray().apply { items.forEach { put(it) } }
}

/** Puts the report of the 7 days ending on a date together from the database. */
object ReportBuilder {
    /** [firstDay]: the day the app was first opened (Prefs.firstDay). */
    fun build(db: Db, end: LocalDate, firstDay: LocalDate): String {
        val from = end.minusDays(6)
        val week = Stats.week(db.days(end.minusDays(13), end), end, firstDay)
        val (points, unsure) = Report.split(db.pointsBetween(from, end))
        val tests = db.tests().filter { it.date >= from && it.date <= end }
            .map { TestLine(it.date, it.words, it.seconds, it.pauses, it.transcript) }
        return Report.weekly(Stats.weekId(end), week, points, unsure, db.raconteBetween(from, end), tests)
    }
}
