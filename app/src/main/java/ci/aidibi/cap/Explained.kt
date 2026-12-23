package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject

/**
 * A breakdown as JSON, both as Claude answers it and as the database keeps it: {"ar", "tense", "lessons": [ids],
 * "note", "parts": [{"fr", "role", "ar"}]}. Pure, tested on the JVM.
 */
object Explained {
    private val roles = mapOf(
        "who" to Role.WHO, "verb" to Role.VERB, "small" to Role.SMALL, "thing" to Role.THING, "time" to Role.TIME, "key" to Role.KEY,
    )
    private val tenses = mapOf(
        "present" to Tense.PRESENT, "past" to Tense.PAST, "future" to Tense.FUTURE, "order" to Tense.ORDER, "polite" to Tense.POLITE,
    )

    /**
     * The breakdown of [fr] in [o], or null when its pieces do not cover the sentence. [ar] is the meaning already
     * shown, used when [o] gives none; a lesson that is not one of [lessons] is left out.
     */
    fun read(o: JSONObject, fr: String, ar: String, lessons: Set<Int>): Breakdown? {
        val a = o.optJSONArray("parts") ?: return null
        val parts = (0 until a.length()).mapNotNull { i ->
            val p = a.optJSONObject(i) ?: return@mapNotNull null
            val text = str(p, "fr") ?: return@mapNotNull null
            val gloss = str(p, "ar") ?: return@mapNotNull null
            Part(text, roles[str(p, "role")?.lowercase()] ?: Role.THING, gloss)
        }
        val marked = Markup.place(fr, parts) ?: return null
        val ids = o.optJSONArray("lessons")?.let { l -> (0 until l.length()).mapNotNull { (l.opt(it) as? Number)?.toInt() } }.orEmpty()
        return Breakdown(
            marked = marked,
            ar = str(o, "ar") ?: ar,
            tense = tenses[str(o, "tense")?.lowercase()],
            lessonIds = ids.filter { it in lessons }.distinct().take(MAX_LESSONS),
            noteAr = str(o, "note") ?: "",
        )
    }

    fun write(b: Breakdown): String = JSONObject()
        .put("ar", b.ar)
        .put("tense", tenses.entries.firstOrNull { it.value == b.tense }?.key ?: "none")
        .put("lessons", JSONArray().apply { b.lessonIds.forEach { put(it) } })
        .put("note", b.noteAr)
        .put("parts", JSONArray().apply {
            for (p in b.marked.parts) put(JSONObject().put("fr", p.part.fr).put("role", roles.entries.first { it.value == p.part.role }.key).put("ar", p.part.ar))
        })
        .toString()

    private fun str(o: JSONObject, name: String): String? = (o.opt(name) as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private const val MAX_LESSONS = 3
}
