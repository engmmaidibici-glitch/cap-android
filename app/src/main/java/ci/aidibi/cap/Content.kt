package ci.aidibi.cap

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A French sentence with its Arabic meaning. */
data class Phrase(val fr: String, val ar: String)

/** The mistake he is likely to make (wrongFr), its correct form, and a short Arabic note. */
data class Trap(val wrongFr: String, val rightFr: String, val noteAr: String)

/**
 * One morning lesson: one rule explained in Arabic, a French template, two examples from his work,
 * one trap, and one sentence to try aloud. [ruleFr] is a short French label of the structure,
 * given to Claude so the evening conversation makes him use it.
 */
data class Lesson(
    val id: Int,
    val titleAr: String,
    val explainAr: String,
    val templateFr: String,
    val templateAr: String,
    val examples: List<Phrase>,
    val trap: Trap,
    val tryPromptAr: String,
    val tryExpectedFr: String,
    val ruleFr: String,
)

/** Where a chunk comes from: a lesson, a conversation, an incident report, the test of 21 Dec, or a meeting. */
enum class Source { LESSON, TALK, REPORT, TEST, MEETING }

/** A ready-made phrase to learn and review. [lessonId] links it to the lesson it practises, if any. */
data class Chunk(val id: String, val fr: String, val ar: String, val source: Source, val lessonId: Int?)

/** A work situation for the evening conversation: who speaks to him, their first line, and his goal. Pressure 1..3. */
data class Scenario(
    val id: String,
    val titleAr: String,
    val roleFr: String,
    val roleAr: String,
    val openingFr: String,
    val goalAr: String,
    val pressure: Int,
)

data class ContentBundle(val lessons: List<Lesson>, val chunks: List<Chunk>, val scenarios: List<Scenario>)

/** The fixed content shipped in assets/content: written and reviewed in advance, never generated. */
object Content {
    private const val DIR = "content"

    fun fromAssets(ctx: Context): ContentBundle {
        fun read(name: String) = ctx.assets.open("$DIR/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parse(read("lessons.json"), read("chunks.json"), read("scenarios.json"))
    }

    /** Parses the three JSON arrays. A missing field or an unknown source throws, so broken content fails the tests. */
    fun parse(lessons: String, chunks: String, scenarios: String): ContentBundle {
        val b = ContentBundle(
            lessons = objects(lessons).map { lesson(it) }.sortedBy { it.id },
            chunks = objects(chunks).map { chunk(it) },
            scenarios = objects(scenarios).map { scenario(it) },
        )
        unique("lesson", b.lessons.map { it.id.toString() })
        unique("chunk", b.chunks.map { it.id })
        unique("scenario", b.scenarios.map { it.id })
        return b
    }

    private fun objects(json: String): List<JSONObject> {
        val a = JSONArray(json)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun phrase(o: JSONObject) = Phrase(o.getString("fr"), o.getString("ar"))

    private fun lesson(o: JSONObject): Lesson {
        val t = o.getJSONObject("trap")
        val examples = o.getJSONArray("examples")
        return Lesson(
            id = o.getInt("id"),
            titleAr = o.getString("titleAr"),
            explainAr = o.getString("explainAr"),
            templateFr = o.getString("templateFr"),
            templateAr = o.getString("templateAr"),
            examples = (0 until examples.length()).map { phrase(examples.getJSONObject(it)) },
            trap = Trap(t.getString("wrongFr"), t.getString("rightFr"), t.getString("noteAr")),
            tryPromptAr = o.getString("tryPromptAr"),
            tryExpectedFr = o.getString("tryExpectedFr"),
            ruleFr = o.getString("ruleFr"),
        )
    }

    private fun chunk(o: JSONObject) = Chunk(
        id = o.getString("id"),
        fr = o.getString("fr"),
        ar = o.getString("ar"),
        source = Source.valueOf(o.getString("source")),
        lessonId = if (o.isNull("lessonId")) null else o.getInt("lessonId"),
    )

    private fun scenario(o: JSONObject) = Scenario(
        id = o.getString("id"),
        titleAr = o.getString("titleAr"),
        roleFr = o.getString("roleFr"),
        roleAr = o.getString("roleAr"),
        openingFr = o.getString("openingFr"),
        goalAr = o.getString("goalAr"),
        pressure = o.getInt("pressure"),
    )

    private fun unique(kind: String, ids: List<String>) {
        val twice = ids.groupBy { it }.filterValues { it.size > 1 }.keys
        require(twice.isEmpty()) { "duplicate $kind id: $twice" }
    }
}
