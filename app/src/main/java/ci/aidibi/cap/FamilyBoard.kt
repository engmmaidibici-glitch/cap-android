package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** One learner listed in `family.json` (R70): a [Profile] id and the track's name ("work", "home"). */
data class FamilyMember(val id: String, val track: String)

/**
 * One line of the family board (R71). [arrived] false: no report of the two weeks read has reached the repo yet, and
 * the numbers are 0. [asOf]: the last day a report of this learner covers, which is when their app last sent one.
 */
data class BoardRow(
    val id: String,
    val arrived: Boolean,
    val talkedToday: Boolean = false,
    val streak: Int = 0,
    val weekMinutes: Int = 0,
    val lightDays: Int = 0,
    val asOf: LocalDate? = null,
)

/**
 * R71: the family board, read from each member's weekly reports in the data repo: today's conversation done or not,
 * the streak, this week's minutes and light days, and when the app last sent. Nothing private is read or kept: no
 * mistakes, no conversation lines. Pure, tested on the JVM.
 */
object FamilyBoard {
    /** The Sundays that end the two weeks read on [today], as [SyncReq.weeksToSend] names them: this one, then the one before. */
    fun weekEnds(today: LocalDate): List<LocalDate> {
        val end = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        return listOf(end, end.minusDays(7))
    }

    /**
     * The board's part of a report, in the report's own keys (week, asOf, minutes.perDay, talkDays, lightDays), so
     * that [row] reads it as it reads a whole report; null when [report] is none or not a report.
     */
    fun digest(report: String?): String? {
        val o = obj(report) ?: return null
        val talks = JSONArray()
        for (d in talkDates(o)) talks.put(d.toString())
        val light = JSONArray()
        for (d in dates(o.optJSONArray("lightDays"))) light.put(d.toString())
        return JSONObject()
            .put("week", (o.opt("week") as? String) ?: "")
            .put("asOf", date(o, "asOf")?.toString() ?: JSONObject.NULL)
            .put("minutes", JSONObject().put("perDay", o.optJSONObject("minutes")?.optJSONArray("perDay") ?: JSONArray()))
            .put("talkDays", talks)
            .put("lightDays", light)
            .toString()
    }

    /**
     * The row of learner [id] from the reports of this week ([current]) and the week before ([previous]), either one
     * whole or [digest]ed, null when it never arrived. The streak is the days in a row with a conversation ending today or
     * yesterday ([Streak.count], as on the home screen), seen through these two weeks only.
     */
    fun row(id: String, current: String?, previous: String?, today: LocalDate): BoardRow {
        val cur = obj(current)
        val prev = obj(previous)
        if (cur == null && prev == null) return BoardRow(id, arrived = false)
        val talks = listOfNotNull(cur, prev).flatMap { talkDates(it) }.toSet()
        return BoardRow(
            id = id,
            arrived = true,
            talkedToday = today in talks,
            streak = Streak.count(talks.associateWith { true }, today),
            weekMinutes = cur?.let { minutes(it) } ?: 0,
            lightDays = cur?.let { dates(it.optJSONArray("lightDays")).size } ?: 0,
            asOf = listOfNotNull(cur, prev).mapNotNull { date(it, "asOf") }.maxOrNull(),
        )
    }

    /** What a fetch keeps for the home screen: the family's members, and each report's [digest] by its path (null: none there). */
    fun cache(members: List<FamilyMember>, digests: Map<String, String?>): String {
        val m = JSONArray()
        for (mem in members) m.put(JSONObject().put("id", mem.id).put("track", mem.track))
        val r = JSONObject()
        for ((path, d) in digests) r.put(path, obj(d) ?: JSONObject.NULL)
        return JSONObject().put("members", m).put("reports", r).toString()
    }

    /**
     * The board on [today] from a [cache]: one row per member this app knows, in the family's order, the owner first.
     * Empty when the family is one learner or nothing was fetched yet: there is no board to show.
     */
    fun rows(cache: String, today: LocalDate): List<BoardRow> {
        val o = obj(cache) ?: return emptyList()
        val members = SyncReq.family(cache).mapNotNull { Profiles.find(it.id) }
        if (members.size < 2) return emptyList()
        val reports = o.optJSONObject("reports") ?: JSONObject()
        fun report(p: Profile, end: LocalDate): String? {
            val path = p.reportPath(Stats.weekId(end))
            return if (reports.isNull(path)) null else reports.optJSONObject(path)?.toString()
        }
        val (cur, prev) = weekEnds(today)
        return members.map { row(it.id, report(it, cur), report(it, prev), today) }
    }

    /** The paths of the reports a fetch on [today] reads for [p]: this week's and the one before. */
    fun paths(p: Profile, today: LocalDate): List<String> = weekEnds(today).map { p.reportPath(Stats.weekId(it)) }

    private fun minutes(o: JSONObject): Int {
        val per = o.optJSONObject("minutes")?.optJSONArray("perDay") ?: return 0
        // A day after asOf is null, not 0: it is not counted, and neither is anything that is not a number.
        return (0 until per.length()).sumOf { i -> (per.opt(i) as? Number)?.toInt() ?: 0 }
    }

    /**
     * The days the day's conversation step was done: `talkDays` (v2: the step itself, the Sunday test included);
     * an older report has only its conversations, `talks[].date`.
     */
    private fun talkDates(o: JSONObject): List<LocalDate> {
        o.optJSONArray("talkDays")?.let { return dates(it) }
        val a = o.optJSONArray("talks") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { date(it, "date") } }
    }

    private fun dates(a: JSONArray?): List<LocalDate> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i -> (a.opt(i) as? String)?.let { parseDate(it) } }
    }

    private fun date(o: JSONObject, k: String): LocalDate? = (o.opt(k) as? String)?.let { parseDate(it) }

    private fun parseDate(s: String): LocalDate? = try {
        LocalDate.parse(s)
    } catch (e: Exception) {
        null
    }

    private fun obj(text: String?): JSONObject? = try {
        text?.let { JSONObject(it.removePrefix("\uFEFF")) }
    } catch (e: Exception) {
        null
    }
}
