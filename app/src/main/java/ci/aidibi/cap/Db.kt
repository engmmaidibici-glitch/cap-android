package ci.aidibi.cap

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate

/**
 * Bump on every schema change, and add its step to [Db.onUpgrade]. Version 4 is the first release (R50): from
 * there on his data is never dropped.
 */
private const val DB_VERSION = 5

/** What was done on one day. [doneSteps] holds step names such as "LESSON" or "TALK". */
data class DayLog(
    val date: LocalDate,
    val practiceSec: Int = 0,
    val spokenSec: Int = 0,
    val words: Int = 0,
    val pauses: Int = 0,
    val doneSteps: Set<String> = emptySet(),
    val lessonId: Int = 0,
    val missionUsed: Boolean = false,
) {
    val talkDone: Boolean get() = "TALK" in doneSteps
}

/** One stored line of a session: [fromMe] is him; [ar] is the other side's Arabic ("" for his lines). */
data class TurnRow(val fromMe: Boolean, val fr: String, val ar: String, val unclear: List<String>)

/**
 * A Sunday test: its recording (a path under filesDir), the French words heard, the seconds of speech, the pauses
 * and what was heard ("" until it is sent).
 */
data class TestRow(val date: LocalDate, val audioFile: String, val words: Int, val seconds: Int, val pauses: Int, val transcript: String = "")

/** The sentences to listen to on [date] (chunk ids in order) and those already repeated. */
data class ListenDay(val date: LocalDate, val lessonId: Int, val ids: List<String>, val counted: Set<String>)

/**
 * The app's only database. Dates are ISO text, lists are comma-separated text, and the
 * started, ended and used_ts columns are epoch milliseconds.
 */
class Db(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "cap.db", null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE cards (chunk_id TEXT PRIMARY KEY, box INTEGER NOT NULL, due TEXT NOT NULL)")
        db.execSQL("CREATE TABLE extra_chunks (id TEXT PRIMARY KEY, fr TEXT NOT NULL, ar TEXT NOT NULL, source TEXT NOT NULL, lesson_id INTEGER)")
        db.execSQL("CREATE TABLE days (date TEXT PRIMARY KEY, practice_sec INTEGER NOT NULL DEFAULT 0, spoken_sec INTEGER NOT NULL DEFAULT 0, words INTEGER NOT NULL DEFAULT 0, pauses INTEGER NOT NULL DEFAULT 0, done_steps TEXT NOT NULL DEFAULT '', lesson_id INTEGER NOT NULL DEFAULT 0, makeup_done INTEGER NOT NULL DEFAULT 0, mission_used INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT NOT NULL, kind TEXT NOT NULL, scenario_id TEXT, started INTEGER NOT NULL, ended INTEGER, active_sec INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE turns (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL, from_me INTEGER NOT NULL, fr TEXT NOT NULL, ar TEXT NOT NULL, audio_file TEXT, unclear TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE points (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL, said_fr TEXT NOT NULL, better_fr TEXT NOT NULL, why_ar TEXT NOT NULL, unsure INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE missions (date TEXT PRIMARY KEY, chunk_id TEXT NOT NULL, used_ts INTEGER)")
        db.execSQL("CREATE TABLE tests (date TEXT PRIMARY KEY, audio_file TEXT NOT NULL, words INTEGER NOT NULL, seconds INTEGER NOT NULL, pauses INTEGER NOT NULL, transcript TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE teacher (id INTEGER PRIMARY KEY CHECK (id = 1), json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE raconte (date TEXT PRIMARY KEY, heard_fr TEXT NOT NULL, better_fr TEXT NOT NULL)")
        db.execSQL("CREATE TABLE listen_day (date TEXT PRIMARY KEY, lesson_id INTEGER NOT NULL, ids TEXT NOT NULL, counted TEXT NOT NULL DEFAULT '')")
    }

    /**
     * The rule for every future version (R50): versions before 4 were test builds made before the first release,
     * so their tables are dropped and made again. From version 4 on, nothing is ever dropped: each new version
     * adds one `if (oldVersion < N)` step below that changes the schema in place (ALTER TABLE … ADD COLUMN,
     * CREATE TABLE …), and [onCreate] makes the newest schema directly. The steps run in order, so a phone that
     * skipped versions climbs them one by one.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) {
            for (t in listOf("cards", "extra_chunks", "days", "sessions", "turns", "points", "missions", "tests", "teacher", "raconte", "listen_day"))
                db.execSQL("DROP TABLE IF EXISTS $t")
            onCreate(db)
            return
        }
        // 5: a conversation goes on across visits of its day (R54), so its active seconds are kept with it.
        if (oldVersion < 5) db.execSQL("ALTER TABLE sessions ADD COLUMN active_sec INTEGER NOT NULL DEFAULT 0")
    }

    private fun <T> query(sql: String, vararg args: String, row: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c ->
            val out = ArrayList<T>()
            while (c.moveToNext()) out.add(row(c))
            out
        }

    private fun replace(table: String, v: ContentValues) {
        writableDatabase.insertWithOnConflict(table, null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // days
    private val dayCols = "date, practice_sec, spoken_sec, words, pauses, done_steps, lesson_id, mission_used"

    private fun readDay(c: Cursor) = DayLog(
        date = LocalDate.parse(c.getString(0)),
        practiceSec = c.getInt(1),
        spokenSec = c.getInt(2),
        words = c.getInt(3),
        pauses = c.getInt(4),
        doneSteps = c.getString(5).split(",").filter { it.isNotEmpty() }.toSet(),
        lessonId = c.getInt(6),
        missionUsed = c.getInt(7) != 0,
    )

    fun day(date: LocalDate): DayLog =
        query("SELECT $dayCols FROM days WHERE date = ?", date.toString()) { readDay(it) }.firstOrNull() ?: DayLog(date)

    /** The stored days from [from] to [to], both included, oldest first. */
    fun days(from: LocalDate, to: LocalDate): List<DayLog> =
        query("SELECT $dayCols FROM days WHERE date BETWEEN ? AND ? ORDER BY date", from.toString(), to.toString()) { readDay(it) }

    fun saveDay(d: DayLog) {
        val v = ContentValues().apply {
            put("date", d.date.toString())
            put("practice_sec", d.practiceSec)
            put("spoken_sec", d.spokenSec)
            put("words", d.words)
            put("pauses", d.pauses)
            put("done_steps", d.doneSteps.joinToString(","))
            put("lesson_id", d.lessonId)
            put("mission_used", if (d.missionUsed) 1 else 0)
        }
        // Updated in place, so that makeup_done, which DayLog does not carry, is kept.
        if (writableDatabase.update("days", v, "date = ?", arrayOf(d.date.toString())) == 0) writableDatabase.insert("days", null, v)
    }

    // cards
    fun cards(): List<Card> =
        query("SELECT chunk_id, box, due FROM cards") { Card(it.getString(0), it.getInt(1), LocalDate.parse(it.getString(2))) }

    fun saveCard(c: Card) = replace("cards", ContentValues().apply {
        put("chunk_id", c.chunkId)
        put("box", c.box)
        put("due", c.due.toString())
    })

    // chunks
    /** The shipped chunks, then those learnt from sessions. A shipped chunk wins over a learnt one with the same id. */
    fun allChunks(b: ContentBundle): List<Chunk> {
        val shipped = b.chunks.map { it.id }.toSet()
        val extra = query("SELECT id, fr, ar, source, lesson_id FROM extra_chunks ORDER BY rowid") {
            Chunk(it.getString(0), it.getString(1), it.getString(2), Source.valueOf(it.getString(3)), if (it.isNull(4)) null else it.getInt(4))
        }
        return b.chunks + extra.filter { it.id !in shipped }
    }

    fun addChunk(c: Chunk) = replace("extra_chunks", ContentValues().apply {
        put("id", c.id)
        put("fr", c.fr)
        put("ar", c.ar)
        put("source", c.source.name)
        put("lesson_id", c.lessonId)
    })

    // sessions
    /** Starts a session counted for [date] and returns its id. [kind] is one of the KIND_ names. */
    fun newSession(kind: String, scenarioId: String?, date: LocalDate): Long =
        writableDatabase.insertOrThrow("sessions", null, ContentValues().apply {
            put("date", date.toString())
            put("kind", kind)
            put("scenario_id", scenarioId)
            put("started", System.currentTimeMillis())
        })

    fun addTurn(sessionId: Long, fromMe: Boolean, fr: String, ar: String, audioFile: String?, unclear: List<String>) {
        writableDatabase.insert("turns", null, ContentValues().apply {
            put("session_id", sessionId)
            put("from_me", if (fromMe) 1 else 0)
            put("fr", fr)
            put("ar", ar)
            put("audio_file", audioFile)
            // A comma inside an item would split it in two.
            put("unclear", unclear.joinToString(",") { it.replace(',', ' ') })
        })
    }

    /** The lines of a session, in the order they were said. */
    fun turns(sessionId: Long): List<TurnRow> =
        query("SELECT from_me, fr, ar, unclear FROM turns WHERE session_id = ? ORDER BY id", sessionId.toString()) {
            TurnRow(it.getInt(0) != 0, it.getString(1), it.getString(2), it.getString(3).split(",").map { w -> w.trim() }.filter { w -> w.isNotEmpty() })
        }

    fun endSession(id: Long, ts: Long) {
        writableDatabase.update("sessions", ContentValues().apply { put("ended", ts) }, "id = ?", arrayOf(id.toString()))
    }

    /** The newest session of [kind] and [scenarioId] counted for [date] that was not ended (no review yet), if any. */
    fun openSession(kind: String, scenarioId: String, date: LocalDate): Long? =
        query(
            "SELECT id FROM sessions WHERE date = ? AND kind = ? AND scenario_id = ? AND ended IS NULL ORDER BY id DESC LIMIT 1",
            date.toString(), kind, scenarioId,
        ) { it.getLong(0) }.firstOrNull()

    /** The active seconds of a session over all its visits (R54). */
    fun sessionSec(id: Long): Int =
        query("SELECT active_sec FROM sessions WHERE id = ?", id.toString()) { it.getInt(0) }.firstOrNull() ?: 0

    fun saveSessionSec(id: Long, sec: Int) {
        writableDatabase.update("sessions", ContentValues().apply { put("active_sec", sec) }, "id = ?", arrayOf(id.toString()))
    }

    /** The scenario of the last conversation started on [date] (a talk or a makeup), if any. */
    fun lastScenarioId(date: LocalDate): String? =
        query(
            "SELECT scenario_id FROM sessions WHERE date = ? AND kind IN (?, ?) AND scenario_id IS NOT NULL ORDER BY id DESC LIMIT 1",
            date.toString(), KIND_TALK, KIND_MAKEUP,
        ) { it.getString(0) }.firstOrNull()

    /** The corrections of a session: the sure ones shown after it, or ([unsure]) those kept for the weekly «للتحقق». */
    fun points(sessionId: Long, unsure: Boolean = false): List<Point> =
        query("SELECT said_fr, better_fr, why_ar FROM points WHERE session_id = ? AND unsure = ? ORDER BY id", sessionId.toString(), if (unsure) "1" else "0") {
            Point(it.getString(0), it.getString(1), it.getString(2))
        }

    fun addPoint(sessionId: Long, saidFr: String, betterFr: String, whyAr: String, unsure: Boolean) {
        writableDatabase.insert("points", null, ContentValues().apply {
            put("session_id", sessionId)
            put("said_fr", saidFr)
            put("better_fr", betterFr)
            put("why_ar", whyAr)
            put("unsure", if (unsure) 1 else 0)
        })
    }

    /** The corrections and doubts of the sessions counted for [from] to [to], both included, oldest first. */
    fun pointsBetween(from: LocalDate, to: LocalDate): List<PointRow> =
        query(
            "SELECT p.said_fr, p.better_fr, p.why_ar, p.unsure FROM points p JOIN sessions s ON s.id = p.session_id " +
                "WHERE s.date BETWEEN ? AND ? ORDER BY s.date, p.id",
            from.toString(), to.toString(),
        ) { PointRow(Point(it.getString(0), it.getString(1), it.getString(2)), it.getInt(3) != 0) }

    // missions
    /** The chunk id of the mission given on [date], if one was. */
    fun missionFor(date: LocalDate): String? =
        query("SELECT chunk_id FROM missions WHERE date = ?", date.toString()) { it.getString(0) }.firstOrNull()

    /** Keeps the first mission given on [date]: once shown, the day's mission never changes. */
    fun saveMission(date: LocalDate, chunkId: String) {
        writableDatabase.insertWithOnConflict("missions", null, ContentValues().apply {
            put("date", date.toString())
            put("chunk_id", chunkId)
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** «استعملتُها»: the time he said the day's mission to a real person, epoch milliseconds. */
    fun markMissionUsed(date: LocalDate, ts: Long) {
        writableDatabase.update("missions", ContentValues().apply { put("used_ts", ts) }, "date = ?", arrayOf(date.toString()))
    }

    /** The chunks he has already used as a mission, on any day. */
    fun usedMissionIds(): Set<String> =
        query("SELECT DISTINCT chunk_id FROM missions WHERE used_ts IS NOT NULL") { it.getString(0) }.toSet()

    // Sunday tests
    /** One test per date: a new one replaces it. */
    fun saveTest(t: TestRow) = replace("tests", ContentValues().apply {
        put("date", t.date.toString())
        put("audio_file", t.audioFile)
        put("words", t.words)
        put("seconds", t.seconds)
        put("pauses", t.pauses)
        put("transcript", t.transcript)
    })

    fun test(date: LocalDate): TestRow? =
        query("SELECT $testCols FROM tests WHERE date = ?", date.toString()) { readTest(it) }.firstOrNull()

    /** Every test, oldest first. */
    fun tests(): List<TestRow> = query("SELECT $testCols FROM tests ORDER BY date") { readTest(it) }

    private val testCols = "date, audio_file, words, seconds, pauses, transcript"

    private fun readTest(c: Cursor) = TestRow(LocalDate.parse(c.getString(0)), c.getString(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getString(5))

    // raconte
    /**
     * The evening story of [date]: what Gemini heard and Claude's better version ("" until Claude answers), read
     * by the next morning's Mon jour.
     */
    fun saveRaconte(date: LocalDate, heardFr: String, betterFr: String) = replace("raconte", ContentValues().apply {
        put("date", date.toString())
        put("heard_fr", heardFr)
        put("better_fr", betterFr)
    })

    /** (heardFr, betterFr) of [date], or null when he told no story that evening. */
    fun raconteFor(date: LocalDate): Pair<String, String>? =
        query("SELECT heard_fr, better_fr FROM raconte WHERE date = ?", date.toString()) { it.getString(0) to it.getString(1) }.firstOrNull()

    /** The stories told from [from] to [to], both included, oldest first: the better version and what was heard. */
    fun raconteBetween(from: LocalDate, to: LocalDate): List<StoryLine> =
        query("SELECT date, better_fr, heard_fr FROM raconte WHERE date BETWEEN ? AND ? ORDER BY date", from.toString(), to.toString()) {
            StoryLine(LocalDate.parse(it.getString(0)), it.getString(1), it.getString(2))
        }

    // listening
    fun listenDay(date: LocalDate): ListenDay? =
        query("SELECT lesson_id, ids, counted FROM listen_day WHERE date = ?", date.toString()) {
            ListenDay(date, it.getInt(0), csv(it.getString(1)), csv(it.getString(2)).toSet())
        }.firstOrNull()

    fun saveListenDay(l: ListenDay) = replace("listen_day", ContentValues().apply {
        put("date", l.date.toString())
        put("lesson_id", l.lessonId)
        put("ids", l.ids.joinToString(","))
        put("counted", l.counted.joinToString(","))
    })

    private fun csv(s: String) = s.split(",").filter { it.isNotEmpty() }

    // teacher
    fun teacherJson(): String? = query("SELECT json FROM teacher WHERE id = 1") { it.getString(0) }.firstOrNull()

    fun saveTeacherJson(s: String) = replace("teacher", ContentValues().apply {
        put("id", 1)
        put("json", s)
    })

    companion object {
        /** The kinds of sessions: a conversation (the day's or a free one), a makeup, the evening story, Sunday's test. */
        const val KIND_TALK = "TALK"
        const val KIND_MAKEUP = "MAKEUP"
        const val KIND_RACONTE = "RACONTE"
        const val KIND_TEST = "TEST"
    }
}
