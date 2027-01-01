package ci.aidibi.cap

import android.content.Context
import java.time.LocalDate

/** Claude as every screen calls it: his key, the teacher file, and the grammar he has been taught by [day]. */
object Brain {
    fun of(ctx: Context, db: Db, bundle: ContentBundle, day: LocalDate): Claude {
        val teacher = db.teacherJson()?.let { TeacherJson.parse(it) } ?: TeacherJson.DEFAULT
        val day1 = Prefs.firstDay(ctx)
        val logs = db.days(minOf(day1, day), day)
        val today = today(ctx, bundle, logs, day, teacher)
        val app = ctx.applicationContext
        return Claude(
            key = Prefs.claudeKey(ctx),
            teacher = teacher,
            grammar = Prompts.grammar(bundle.lessons, HomeModel.taught(logs, day, today), today),
            lessons = bundle.order.toSet(),
            onBad = { task, stop, text -> keep(app, BadAnswer(day, task, stop, text)) },
        )
    }

    /** Today's lesson for [day], as the home shows it. [logs]: every day since first use. */
    fun today(ctx: Context, bundle: ContentBundle, logs: List<DayLog>, day: LocalDate, teacher: Teacher): Int {
        val plan = DayPlan.build(HomeModel.dayInput(day, Prefs.firstDay(ctx), logs, Prefs.times(ctx), light = day in Prefs.lightDays(ctx)))
        return HomeModel.lessonOfDay(plan, logs, day, bundle.order, teacher.focusLessonIds)
    }

    /** Called off the main thread, maybe after the screen is gone: it opens the database for itself. */
    private fun keep(app: Context, b: BadAnswer) {
        try {
            val db = Db(app)
            try { db.addBadAnswer(b) } finally { db.close() }
        } catch (e: Exception) {
            // a trace for the review, never worth a crash
        }
    }
}
