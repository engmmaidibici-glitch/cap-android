package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** A stored line of a review: a sure correction, or ([unsure]) a doubt, whose line is in [Point.saidFr]. */
data class PointRow(val point: Point, val unsure: Boolean)

/** The better version of one evening story. */
data class StoryLine(val date: LocalDate, val betterFr: String)

/** One Sunday test as the review reads it. [transcript] is what was heard, "" when it was never sent. */
data class TestLine(val date: LocalDate, val words: Int, val seconds: Int, val pauses: Int, val transcript: String)

/**
 * The weekly report: what the scheduled Claude review reads every Sunday night to rewrite the teacher file.
 * It holds the numbers as measured and everything the review needs, since it sees nothing else of the week.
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
            .put("wpm", JSONObject().put("value", w.wpm).put("delta", w.wpmDelta))
            .put("pauses", JSONObject().put("perMinDeltaPct", w.pausesPerMinDeltaPct))
            .put("missions", JSONObject().put("used", w.missionsUsed).put("given", w.missionsGiven))
            .put("corrections", array(points.map { JSONObject().put("said", it.saidFr).put("better", it.betterFr).put("why", it.whyAr) }))
            .put("toCheck", array(unsure))
            .put("raconte", array(raconte.map { JSONObject().put("date", it.date.toString()).put("better", it.betterFr) }))
            .put("tests", array(tests.map {
                JSONObject().put("date", it.date.toString()).put("words", it.words).put("seconds", it.seconds)
                    .put("pauses", it.pauses).put("transcript", it.transcript)
            }))
            .toString(2)

    private fun array(items: List<Any>): JSONArray = JSONArray().apply { items.forEach { put(it) } }
}

/** Puts the report of the 7 days ending on a date together from the database. */
object ReportBuilder {
    /** [firstDay]: the day the app was first opened (Prefs.firstDay); without it, the earliest day stored. */
    fun build(db: Db, end: LocalDate, firstDay: LocalDate? = null): String {
        val from = end.minusDays(6)
        val week = Stats.week(db.days(end.minusDays(13), end), end, firstDay ?: db.firstStoredDay())
        val (points, unsure) = Report.split(db.pointsBetween(from, end))
        val tests = db.tests().filter { it.date >= from && it.date <= end }
            .map { TestLine(it.date, it.words, it.seconds, it.pauses, it.transcript) }
        return Report.weekly(Stats.weekId(end), week, points, unsure, db.raconteBetween(from, end), tests)
    }
}
