package ci.aidibi.cap

/**
 * What a learner learns from (R67): his work French in `assets/content/`, her daily life in `assets/content/home/`.
 * [dir] is the folder under `assets/content/`, "" for the owner's.
 */
enum class Track(val dir: String) { WORK(""), HOME("home") }

/**
 * One learner of the family (R66), named by a role and never by a name. What differs between them: the track, how the
 * app addresses them ([female]), the day's steps and goal, the minutes shown for a step, when a conversation step
 * counts as done, whether Sunday is the test day, and how Claude is told who they are ([whoEn]; "" keeps the owner's
 * paragraph). [labelAr] is how the owner's screens name them; [boardAr] is the fixed role the family board shows on
 * every phone (R71), the same whoever looks at it.
 */
data class Profile(
    val id: String,
    val track: Track,
    val female: Boolean,
    val labelAr: String,
    val boardAr: String,
    val steps: Set<StepKind>,
    val goalMin: Int,
    val minutes: Map<StepKind, Int> = emptyMap(),
    val talkTurns: Int = 10,
    val talkSec: Int = 600,
    val sundayTest: Boolean = true,
    /** The most pressure a conversation may put on this learner (1..3); the weekly rise stops there. */
    val maxPressure: Int = 3,
    val whoEn: String = "",
) {
    /** The minutes shown for [kind] in this learner's day. */
    fun minutesOf(kind: StepKind): Int = minutes[kind] ?: kind.minutes

    /** Where this learner's weekly report goes in the data repo (R70); the owner's stay where they always were. */
    fun reportPath(weekId: String): String = if (this == Profiles.OWNER) "reports/$weekId.json" else "reports/$id/$weekId.json"

    /** This learner's teacher file in the data repo (R70). */
    val teacherPath: String get() = if (this == Profiles.OWNER) "teacher.json" else "teachers/$id.json"
}

/** The family's learners. Pure, tested on the JVM. */
object Profiles {
    val OWNER = Profile(
        id = "owner",
        track = Track.WORK,
        female = false,
        labelAr = "أنا",
        boardAr = "الأب",
        steps = StepKind.values().toSet(),
        goalMin = DayPlan.TARGET_MIN,
    )

    /**
     * His wife: French from zero, about her day at home and her children's school. Fifteen minutes: the lesson, the
     * listening, a short conversation and the review; no makeup, no spoken story and no Sunday test at this level.
     */
    val WIFE = Profile(
        id = "wife",
        track = Track.HOME,
        female = true,
        labelAr = "زوجتي",
        boardAr = "الأم",
        steps = setOf(StepKind.LESSON, StepKind.MISSION, StepKind.LISTEN, StepKind.TALK, StepKind.REVIEW),
        goalMin = 15,
        minutes = mapOf(StepKind.LESSON to 3, StepKind.LISTEN to 5, StepKind.TALK to 5, StepKind.REVIEW to 2),
        talkTurns = 6,
        talkSec = 300,
        sundayTest = false,
        maxPressure = 1,
        whoEn = "She is an Arabic speaker (Levantine) who lives in Côte d'Ivoire and keeps the home. " +
            "She is starting French from zero (she knows a little English, not enough to lean on) and learns about 15 " +
            "minutes a day. She needs French with the housekeeper, in taxis, at the supermarket and the market, at the " +
            "pharmacy and the doctor's, with the neighbours, and above all to follow her children's schooling (the " +
            "notebooks, homework, marks, the teachers). Speak to her slowly, in short, very common sentences, one small " +
            "step above what she says. In these instructions the learner is called \"he\": this learner is a woman, so " +
            "every word of Arabic you write to her addresses her in the feminine (أنتِ، قولي، أحسنتِ).",
    )

    val ALL = listOf(OWNER, WIFE)

    /** The profile saved under [id]; an unknown or missing one is the owner's, as on his phone before v2. */
    fun of(id: String?): Profile = ALL.firstOrNull { it.id == id } ?: OWNER

    /**
     * The profile named [id], or null when this version of the app does not know it: a setup link (R69) or a
     * `family.json` entry (R70) written by a newer one must not fall back to the owner.
     */
    fun find(id: String?): Profile? = ALL.firstOrNull { it.id == id }
}

/** The learner of this phone, set when the app starts ([CapApp]) and when it is set up (R69). The owner until then. */
object Learner {
    @Volatile var profile: Profile = Profiles.OWNER
}
