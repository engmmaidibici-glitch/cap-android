package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** The weekly note to him from the Sunday review, in Arabic. */
data class Note(val date: LocalDate, val textAr: String)

/**
 * The teacher file: written each Sunday by the scheduled Claude review into the private cap-data repo,
 * synced to the phone, and sent whole with every request to Claude, so the app never guesses on its own.
 * [level] and [target] are CEFR levels of his speaking; [recurring] are his recurring errors, in Arabic.
 */
data class Teacher(
    val level: String,
    val target: String,
    val focusLessonIds: List<Int>,
    val recurring: List<String>,
    val rulesAr: String,
    val note: Note?,
)

/** Reads and writes the teacher file. Reading never fails: the app must start even with a bad file. */
object TeacherJson {
    /**
     * The file before the first weekly review (R66): the owner's, from the test of 21 Dec 2026; a new learner's starts
     * from zero, with the first lessons of the track and no recurring errors yet.
     */
    val DEFAULT: Teacher get() = if (Learner.profile == Profiles.OWNER) OWNER_DEFAULT else BEGINNER

    private val OWNER_DEFAULT = Teacher(
        level = "A2",
        target = "B1",
        focusLessonIds = listOf(1, 2, 3, 4),
        recurring = listOf(
            "جمل بلا فعل، على طريقة العربية: «je besoin».",
            "الضمير بعد الفعل: «transmettre moi» بدل «me transmettre».",
            "الماضي غائب: «nous monge» بدل «nous avons mangé».",
            "قوالب ناقصة: reporter à، sans + فعل، il y avait، j'ai besoin de، correspondre à.",
        ),
        rulesAr = listOf(
            "1. لا تصحيح بلا شرح: كل تصحيح معه الصيغة الصحيحة والسبب.",
            "2. إذا لم يكن Claude متأكداً، يكتب «للتحقق» ويضعه في التقرير، وأحسمه أنا في المراجعة الأسبوعية.",
            "3. الدروس والقوالب الثابتة مكتوبة ومراجَعة مسبقاً، لا تُولَّد عشوائياً.",
            "4. كل أرقام التقدّم محسوبة من تسجيلاتك الحقيقية.",
        ).joinToString("\n"),
        note = null,
    )

    /** A learner starting from zero: the same four rules, no focus yet (every lesson comes round), no recurring errors. */
    private val BEGINNER: Teacher get() = OWNER_DEFAULT.copy(level = "A0", target = "A1", focusLessonIds = emptyList(), recurring = emptyList())

    /**
     * A field that is missing, null, blank or of the wrong type takes DEFAULT's value; a file that is not
     * a JSON object gives DEFAULT. A list that is present stays as written, even empty.
     */
    fun parse(s: String): Teacher {
        val o = try {
            JSONObject(s.removePrefix("\uFEFF"))
        } catch (e: Exception) {
            return DEFAULT
        }
        return try {
            Teacher(
                level = text(o, "level") ?: DEFAULT.level,
                target = text(o, "target") ?: DEFAULT.target,
                focusLessonIds = ints(o.optJSONArray("focusLessonIds")) ?: DEFAULT.focusLessonIds,
                recurring = texts(o.optJSONArray("recurring")) ?: DEFAULT.recurring,
                rulesAr = text(o, "rulesAr") ?: DEFAULT.rulesAr,
                note = note(o.optJSONObject("note")) ?: DEFAULT.note,
            )
        } catch (e: Exception) {
            DEFAULT
        }
    }

    /** The file as the weekly review writes it: {"level", "target", "focusLessonIds", "recurring", "rulesAr", "note": {"date", "textAr"} | null}. */
    fun write(t: Teacher): String {
        val note: Any = t.note?.let { JSONObject().put("date", it.date.toString()).put("textAr", it.textAr) } ?: JSONObject.NULL
        return JSONObject()
            .put("level", t.level)
            .put("target", t.target)
            .put("focusLessonIds", JSONArray().apply { t.focusLessonIds.forEach { put(it) } })
            .put("recurring", JSONArray().apply { t.recurring.forEach { put(it) } })
            .put("rulesAr", t.rulesAr)
            .put("note", note)
            .toString(2)
    }

    private fun text(o: JSONObject, name: String): String? = (o.opt(name) as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private fun ints(a: JSONArray?): List<Int>? = a?.let {
        (0 until it.length()).mapNotNull { i ->
            when (val v = it.opt(i)) {
                is Int -> v
                is Long -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }
    }

    private fun texts(a: JSONArray?): List<String>? = a?.let {
        (0 until it.length()).mapNotNull { i -> (it.opt(i) as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
    }

    /** A note needs a date (YYYY-MM-DD, a time after it is ignored) and some text; otherwise there is none. */
    private fun note(o: JSONObject?): Note? {
        if (o == null) return null
        val text = text(o, "textAr") ?: return null
        val date = text(o, "date")?.take(10)?.let { d ->
            try {
                LocalDate.parse(d)
            } catch (e: Exception) {
                null
            }
        } ?: return null
        return Note(date, text)
    }
}
