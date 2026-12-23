package ci.aidibi.cap

import java.time.LocalDate

/** What a day still waits for from Claude: a conversation without its review, a story without its better version. */
data class Missing(val date: LocalDate, val talks: List<SessionRow>, val story: Boolean)

/** Keeping Claude's reviews, whether they come at the end of a conversation or are asked for later. */
object Reviews {
    /**
     * The review of a conversation: the sure points, the doubts for the weekly «للتحقّق» (never shown), the
     * phrases as chunks «tk-<session>-<n>» with fresh cards ([today] decides when they come due), his lines with
     * an error, and the session closed. A phrase already known is not added twice.
     */
    fun keep(db: Db, bundle: ContentBundle, sessionId: Long, b: Bilan, today: LocalDate) {
        for (p in b.points) db.addPoint(sessionId, p.saidFr, p.betterFr, p.whyAr, false)
        for (u in b.unsure) db.addPoint(sessionId, u, "", "", true)
        val known = db.allChunks(bundle).map { Markup.key(it.fr) }.toHashSet()
        var n = 0
        for (p in b.chunks) {
            if (!known.add(Markup.key(p.fr))) continue
            n++
            val chunk = Chunk(BilanActivity.chunkPrefix(sessionId) + n, p.fr, p.ar, Source.TALK, null)
            db.addChunk(chunk)
            Lexicon.giveCards(db, listOf(chunk), today) // R56: at most 6 new a day
        }
        db.saveErrorLines(sessionId, b.errorLines)
        db.endSession(sessionId, System.currentTimeMillis())
    }

    /** The story of [date] with its better version, its points and its doubts. Returns its session. */
    fun keepStory(db: Db, date: LocalDate, sessionId: Long, heardFr: String, r: Raconte): Long {
        val id = if (sessionId != 0L) sessionId else storySession(db, date) ?: db.newSession(Db.KIND_RACONTE, null, date)
        for (p in r.points) db.addPoint(id, p.saidFr, p.betterFr, p.whyAr, false)
        for (u in r.unsure) db.addPoint(id, u, "", "", true)
        db.saveRaconte(date, heardFr, r.betterFr)
        return id
    }

    fun storySession(db: Db, date: LocalDate): Long? = db.sessions(date, date).lastOrNull { it.kind == Db.KIND_RACONTE }?.id

    /** The lesson he had learnt last by [date]: what a conversation of that day was steered towards. */
    fun lessonBy(db: Db, bundle: ContentBundle, firstDay: LocalDate, date: LocalDate): Lesson? =
        db.days(minOf(firstDay, date), date).lastOrNull { StepKind.LESSON.name in it.doneSteps }?.let { bundle.lesson(it.lessonId) }

    /**
     * Whether [s] waits for its review. Today's conversation does only once the day's step is done: until then it
     * is simply not over, and asking for the review would end it.
     */
    fun waits(db: Db, s: SessionRow, today: LocalDate): Boolean = !s.ended && (s.date < today || over(db, s))

    /** The days of the last week with something still missing, newest first. */
    fun missing(db: Db, today: LocalDate): List<Missing> {
        val from = today.minusDays(7)
        val talks = db.sessions(from, today).filter { s ->
            (s.kind == Db.KIND_TALK || s.kind == Db.KIND_MAKEUP) && waits(db, s, today) && db.turns(s.id).any { it.fromMe }
        }.groupBy { it.date }
        val stories = db.raconteBetween(from, today).filter { it.betterFr.isBlank() && it.heardFr.isNotBlank() }.map { it.date }.toSet()
        return (talks.keys + stories).sortedDescending().map { Missing(it, talks[it].orEmpty(), it in stories) }
    }

    /** Long enough to be reviewed: one more conversation, just begun, is not. */
    private fun over(db: Db, s: SessionRow): Boolean {
        val step = if (s.kind == Db.KIND_MAKEUP) StepKind.MAKEUP else StepKind.TALK
        return step.name in db.day(s.date).doneSteps && Completion.talk(db.turns(s.id).count { it.fromMe }, s.activeSec)
    }
}
