package ci.aidibi.cap

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A French sentence with its Arabic meaning. */
data class Phrase(val fr: String, val ar: String)

/** The mistake he is likely to make (wrongFr), its correct form, and a short Arabic note. */
data class Trap(val wrongFr: String, val rightFr: String, val noteAr: String)

/** The foundations of the grammar, then what his work needs. */
enum class Section { BASE, WORK }

/** One step of a lesson's explanation. */
sealed class Block {
    /** A few words in Arabic. */
    data class Say(val ar: String) : Block()
    /** A sentence taken apart: each piece in its colour with its meaning under it. */
    data class Show(val line: Line) : Block()
    /** Pieces that make one: de + le → du. */
    data class Sum(val items: List<Part>, val result: Part) : Block()
    /** Short lines side by side: je suis, tu es, il est… */
    data class Rows(val lines: List<Line>) : Block()
}

/**
 * One morning lesson: one rule, told in Arabic step by step ([introAr], [blocks]), a French template, two examples
 * from his work, one trap, and one sentence to try aloud. [shortAr] is the rule in one line, shown wherever a
 * sentence that follows it is explained. [ruleFr] is a short French label of the structure, given to Claude so the
 * evening conversation makes him use it. [id] never changes; [pos] is its place among the lessons, from 1.
 */
data class Lesson(
    val id: Int,
    val pos: Int,
    val section: Section,
    val titleAr: String,
    val introAr: String,
    val blocks: List<Block>,
    val template: Line,
    val examples: List<Line>,
    val trap: Trap,
    val shortAr: String,
    val tryPromptAr: String,
    val expected: Marked,
    val ruleFr: String,
) {
    val templateFr: String get() = template.fr
    val templateAr: String get() = template.ar
    val tryExpectedFr: String get() = expected.fr
}

/** Where a chunk comes from: a lesson, a conversation, an incident report, the test of 21 Dec, or a meeting. */
enum class Source { LESSON, TALK, REPORT, TEST, MEETING }

/**
 * A ready-made phrase to learn and review. [lessonId] links it to the lesson it practises, if any; [rules] are the
 * other lessons it needs: it waits for all of them ([Curriculum.ready]).
 */
data class Chunk(val id: String, val fr: String, val ar: String, val source: Source, val lessonId: Int?, val rules: List<Int> = emptyList())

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

/** [lessons] are in the order they are taught. [marks]: every shipped sentence taken apart, by [Markup.key]. */
data class ContentBundle(
    val lessons: List<Lesson>,
    val chunks: List<Chunk>,
    val scenarios: List<Scenario>,
    val marks: Map<String, Breakdown> = emptyMap(),
) {
    /** The lesson ids in the order they are taught. */
    val order: List<Int> get() = lessons.map { it.id }

    fun lesson(id: Int): Lesson? = lessons.firstOrNull { it.id == id }
}

/** The fixed content shipped in assets/content: written and reviewed in advance, never generated. */
object Content {
    private const val DIR = "content"

    private var read: ContentBundle? = null

    /** Read once: it never changes while the app runs, and nobody writes in it. */
    @Synchronized
    fun fromAssets(ctx: Context): ContentBundle = read ?: run {
        // R67: the learner's track; the owner's content stays where it always was.
        val dir = Learner.profile.track.dir.let { if (it.isEmpty()) DIR else "$DIR/$it" }
        fun text(name: String) = ctx.assets.open("$dir/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
        parse(text("lessons.json"), text("chunks.json"), text("scenarios.json")).also { read = it }
    }

    /** R69: the phone was just set up for another learner: the next [fromAssets] reads that learner's track. */
    @Synchronized
    fun forget() {
        read = null
    }

    /**
     * Parses the three JSON arrays. A missing field, an unknown source or lesson, or a broken mark throws, so
     * broken content fails the tests.
     */
    fun parse(lessons: String, chunks: String, scenarios: String): ContentBundle {
        val marks = LinkedHashMap<String, Breakdown>()
        val all = objects(lessons).map { lesson(it, marks) }.sortedBy { it.pos }
        val b = ContentBundle(
            lessons = all,
            chunks = objects(chunks).map { chunk(it, marks) },
            scenarios = objects(scenarios).map { scenario(it) },
            marks = marks,
        )
        unique("lesson", b.lessons.map { it.id.toString() })
        unique("place", b.lessons.map { it.pos.toString() })
        unique("chunk", b.chunks.map { it.id })
        unique("scenario", b.scenarios.map { it.id })
        val known = b.order.toSet()
        for (c in b.chunks) require((c.rules + listOfNotNull(c.lessonId)).all { it in known }) { "unknown lesson in ${c.id}" }
        return b
    }

    private fun objects(json: String): List<JSONObject> {
        val a = JSONArray(json)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun line(fr: String, ar: String, tense: String? = null) = Line(Markup.parse(fr), ar, Tense.of(tense))

    /** Keeps a sentence's breakdown for wherever it is shown; the first one kept wins (a lesson's own examples). */
    private fun keep(l: Line, lessonIds: List<Int>, marks: MutableMap<String, Breakdown>) {
        if (l.marked.parts.isEmpty()) return
        val k = Markup.key(l.fr)
        if (k !in marks) marks[k] = Breakdown(l.marked, l.ar, l.tense, lessonIds)
    }

    private fun lesson(o: JSONObject, marks: MutableMap<String, Breakdown>): Lesson {
        val id = o.getInt("id")
        val t = o.getJSONObject("trap")
        val examples = o.getJSONArray("examples")
        val blocks = o.getJSONArray("blocks")
        val prompt = o.getString("tryPromptAr")
        val right = line(t.getString("rightFr"), "")
        val l = Lesson(
            id = id,
            pos = o.getInt("pos"),
            section = Section.valueOf(o.getString("section")),
            titleAr = o.getString("titleAr"),
            introAr = o.getString("introAr"),
            blocks = (0 until blocks.length()).map { block(blocks.getJSONObject(it)) },
            template = line(o.getString("templateFr"), o.getString("templateAr")),
            examples = (0 until examples.length()).map { i -> examples.getJSONObject(i).let { line(it.getString("fr"), it.getString("ar"), it.optString("tense")) } },
            trap = Trap(t.getString("wrongFr"), right.fr, t.getString("noteAr")),
            shortAr = o.getString("shortAr"),
            tryPromptAr = prompt,
            expected = Markup.parse(o.getString("tryExpectedFr")),
            ruleFr = o.getString("ruleFr"),
        )
        for (e in l.examples) keep(e, listOf(id), marks)
        keep(Line(l.expected, prompt.substringAfter(": ").trim()), listOf(id), marks)
        for (b in l.blocks) if (b is Block.Show) keep(b.line, listOf(id), marks)
        keep(right, listOf(id), marks)
        return l
    }

    private fun block(o: JSONObject): Block = when {
        o.has("say") -> Block.Say(o.getString("say"))
        o.has("show") -> Block.Show(line(o.getString("show"), o.getString("ar"), o.optString("tense")))
        o.has("sum") -> {
            val parts = Markup.parse(o.getString("sum")).parts.map { it.part }
            require(parts.size >= 3) { "a sum needs two pieces and a result: $o" }
            Block.Sum(parts.dropLast(1), parts.last())
        }
        o.has("rows") -> {
            val a = o.getJSONArray("rows")
            Block.Rows((0 until a.length()).map { i -> a.getJSONArray(i).let { line(it.getString(0), it.getString(1)) } })
        }
        else -> throw IllegalArgumentException("unknown block: $o")
    }

    private fun chunk(o: JSONObject, marks: MutableMap<String, Breakdown>): Chunk {
        val l = line(o.getString("fr"), o.getString("ar"), o.optString("tense"))
        val rules = o.optJSONArray("rules")
        val c = Chunk(
            id = o.getString("id"),
            fr = l.fr,
            ar = l.ar,
            source = Source.valueOf(o.getString("source")),
            lessonId = if (o.isNull("lessonId")) null else o.getInt("lessonId"),
            rules = if (rules == null) emptyList() else (0 until rules.length()).map { rules.getInt(it) },
        )
        keep(l, (listOfNotNull(c.lessonId) + c.rules).distinct(), marks)
        return c
    }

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
