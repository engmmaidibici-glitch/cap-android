package ci.aidibi.cap

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Base64
import java.util.Locale

/** The bodies of GitHub's contents API and the other pure decisions of the sync. */
object SyncReq {
    private const val EVERY_MS = 10 * 60 * 1000L

    /**
     * Whether an unasked sync may run at [now], the last one having started at [last] (0: never): at most
     * one in 10 minutes. A [last] ahead of the clock (it was set back) does not hold it.
     */
    fun due(now: Long, last: Long): Boolean = last <= 0 || now < last || now - last >= EVERY_MS

    /** [sha]: the file's current one when it is replaced, null when it is new. */
    fun putBody(content: ByteArray, message: String, sha: String?): String {
        val o = JSONObject().put("message", message).put("content", Base64.getEncoder().encodeToString(content))
        if (sha != null) o.put("sha", sha)
        return o.toString()
    }

    fun shaOf(getBody: String): String? = try {
        (JSONObject(getBody).opt("sha") as? String)?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    /** GitHub wraps the base64 text in lines. Throws on a body that is not a file. */
    fun contentOf(getBody: String): String {
        val b64 = JSONObject(getBody).getString("content").replace("\n", "").replace("\r", "")
        return String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
    }

    fun isObject(text: String): Boolean = try {
        JSONObject(text.removePrefix("\uFEFF"))
        true
    } catch (e: Exception) {
        false
    }

    /** The Sunday whose week is reported: [today] on a Sunday, else the one before it. */
    fun lastSunday(today: LocalDate): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

    /**
     * The Sundays whose weeks a sync sends (R62): the last finished week, so that its late changes still reach the
     * teacher, and the week in progress up to [today], so that the teacher and the midweek check see it without
     * waiting for Sunday. A week that ended before [firstDay] has nothing to say and must not replace a real report.
     */
    fun weeksToSend(today: LocalDate, firstDay: LocalDate): List<LocalDate> =
        listOf(lastSunday(today), today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))).distinct().filter { !it.isBefore(firstDay) }

    /** What is remembered of an uploaded report; with the repo, so that another repo gets it too. */
    fun hash(repo: String, report: String): String =
        MessageDigest.getInstance("SHA-256").digest("$repo\n$report".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun changed(repo: String, report: String, lastHash: String): Boolean = hash(repo, report) != lastHash

    /** R70: the family's learners, in the data repo. */
    const val FAMILY_PATH = "family.json"

    /**
     * R70: the learners of `family.json`, `{"members":[{"id":…,"track":…}]}`, the owner always first even when the file
     * forgets him; a missing or broken file is the owner alone. An entry without an id, or named twice, counts once.
     */
    fun family(text: String?): List<FamilyMember> {
        val out = ArrayList<FamilyMember>()
        val a = obj(text)?.optJSONArray("members")
        if (a != null) for (i in 0 until a.length()) {
            val m = a.optJSONObject(i) ?: continue
            val id = (m.opt("id") as? String)?.takeIf { it.isNotBlank() } ?: continue
            if (out.none { it.id == id }) out.add(FamilyMember(id, (m.opt("track") as? String) ?: ""))
        }
        val owner = out.firstOrNull { it.id == Profiles.OWNER.id } ?: FamilyMember(Profiles.OWNER.id, trackName(Profiles.OWNER))
        return listOf(owner) + out.filter { it.id != Profiles.OWNER.id }
    }

    /** The name a track goes by in `family.json`: "work", "home". */
    fun trackName(p: Profile): String = p.track.name.lowercase(Locale.ROOT)

    /**
     * R70: `family.json` with [p] in it on its track (updated when it is there already), and the owner always in it,
     * first. Every other field, of the file or of an entry, is kept; a file that is not a JSON object starts again.
     */
    fun familyWith(text: String?, p: Profile): String {
        val root = obj(text) ?: JSONObject()
        val old = root.optJSONArray("members") ?: JSONArray()
        val entries = (0 until old.length()).map { old.opt(it) }
        fun idOf(e: Any?): String? = (e as? JSONObject)?.opt("id") as? String
        val owner = entries.firstOrNull { idOf(it) == Profiles.OWNER.id } as? JSONObject ?: JSONObject().put("id", Profiles.OWNER.id)
        if (p == Profiles.OWNER || owner.opt("track") !is String) owner.put("track", trackName(Profiles.OWNER))
        val members = JSONArray().put(owner)
        var listed = p == Profiles.OWNER
        for (e in entries) {
            val id = idOf(e)
            if (id == Profiles.OWNER.id) continue
            if (id == p.id) {
                if (listed) continue // named twice: once is enough
                (e as JSONObject).put("track", trackName(p))
                listed = true
            }
            members.put(e)
        }
        if (!listed) members.put(JSONObject().put("id", p.id).put("track", trackName(p)))
        return root.put("members", members).toString(2)
    }

    private fun obj(text: String?): JSONObject? = try {
        text?.let { JSONObject(it.removePrefix("\uFEFF")) }
    } catch (e: Exception) {
        null
    }
}

/**
 * The files of the private data repo. Blocking calls: run them off the main thread. They throw [Offline]
 * or [ApiError] with an Arabic message.
 */
class Sync(token: String, private val repo: String, private val http: Http = Http()) {
    private val token = token.trim()

    /** Refuses a repo that cannot be seen or is public: reports go only to a private one. */
    fun checkRepo() {
        val resp = http.get(repoUrl(), headers())
        if (resp.code == 404) throw ApiError(Txt.REPO_MISSING)
        if (resp.code != 200) throw error(resp.code)
        val private = try {
            JSONObject(resp.body).optBoolean("private", false)
        } catch (e: Exception) {
            false
        }
        if (!private) throw ApiError(Txt.REPO_PUBLIC)
    }

    /** The file's text, or null when there is no such file. */
    fun get(path: String): String? {
        val body = read(path) ?: return null
        return try {
            SyncReq.contentOf(body)
        } catch (e: Exception) {
            throw ApiError(Txt.GITHUB_BAD_ANSWER)
        }
    }

    /** Writes the file, new or not. A sha that changed in between is read again, once. */
    fun put(path: String, content: ByteArray, message: String) {
        var resp = write(path, content, message)
        if (resp.code == 409 || resp.code == 422) resp = write(path, content, message)
        if (resp.code == 404) throw ApiError(Txt.REPO_MISSING)
        if (resp.code != 200 && resp.code != 201) throw error(resp.code)
    }

    /**
     * Read-modify-write of a text file (R70): [change] gets its text, null when there is none, and gives the new one;
     * the same text writes nothing. A write that lost a race with another phone reads and changes the file again, once.
     */
    fun update(path: String, message: String, change: (String?) -> String) {
        for (attempt in 1..2) {
            val body = read(path)
            val old = body?.let {
                try {
                    SyncReq.contentOf(it)
                } catch (e: Exception) {
                    throw ApiError(Txt.GITHUB_BAD_ANSWER)
                }
            }
            val new = change(old)
            if (new == old) return
            val sha = body?.let { SyncReq.shaOf(it) }
            val resp = http.put(fileUrl(path), headers(), SyncReq.putBody(new.toByteArray(Charsets.UTF_8), message, sha))
            if (resp.code == 200 || resp.code == 201) return
            if (resp.code == 404) throw ApiError(Txt.REPO_MISSING)
            if (attempt == 2 || (resp.code != 409 && resp.code != 422)) throw error(resp.code)
        }
    }

    private fun write(path: String, content: ByteArray, message: String): Resp {
        val sha = read(path)?.let { SyncReq.shaOf(it) }
        return http.put(fileUrl(path), headers(), SyncReq.putBody(content, message, sha))
    }

    private fun read(path: String): String? {
        val resp = http.get(fileUrl(path), headers())
        if (resp.code == 404) return null
        if (resp.code != 200) throw error(resp.code)
        return resp.body
    }

    private fun repoUrl(): String {
        if (!REPO.matches(repo)) throw ApiError(Txt.REPO_MISSING)
        return "https://api.github.com/repos/$repo"
    }

    private fun fileUrl(path: String) = repoUrl() + "/contents/" + path

    private fun error(code: Int): ApiError =
        ApiError(if (code == 401 || code == 403) Txt.GITHUB_BAD_TOKEN else "${Txt.GITHUB_ERROR} $code")

    /** A pasted token with a line break or Arabic letters would crash the request: refuse it here. */
    private fun headers(): Map<String, String> {
        if (token.isEmpty()) throw ApiError(Txt.GITHUB_NO_TOKEN)
        if (token.any { it !in '!'..'~' }) throw ApiError(Txt.GITHUB_BAD_TOKEN)
        return mapOf(
            "Authorization" to "Bearer $token",
            "Accept" to "application/vnd.github+json",
            "X-GitHub-Api-Version" to "2022-11-28",
            "User-Agent" to "Cap",
        )
    }

    private companion object {
        val REPO = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")
    }
}

/**
 * The teacher file in, the weekly report out. Runs on its own thread and only one at a time; a call made
 * while it runs makes it run once more, so that what was just saved is not left behind. A failure is kept
 * quiet (the next start tries again) and told only to a caller that asks, on the main thread.
 */
object SyncJob {
    private var running = false
    private var again = false
    private val waiting = mutableListOf<(String?) -> Unit>()

    /**
     * Starts a sync and returns at once. Without [force] it does nothing within 10 minutes of the last one
     * (see [SyncReq.due]). [done] gets null when all went well, else the reason in Arabic.
     */
    fun run(ctx: Context, force: Boolean = false, done: ((String?) -> Unit)? = null) {
        val app = ctx.applicationContext
        // Without a token nothing is sent, and the time is not taken: the first sync after it is pasted runs.
        if (!force && Prefs.githubToken(app).isBlank()) return
        synchronized(this) {
            val now = System.currentTimeMillis()
            if (!force && !SyncReq.due(now, Prefs.lastSync(app))) return
            Prefs.setLastSync(app, now)
            if (done != null) waiting.add(done)
            if (running) {
                again = true
                return
            }
            running = true
        }
        Thread {
            while (true) {
                val failed = try {
                    sync(app)
                    null
                } catch (e: ApiError) {
                    e.userMessageAr
                } catch (e: Offline) {
                    Txt.NO_NETWORK
                } catch (e: Exception) {
                    Txt.UNEXPECTED
                }
                val told = synchronized(this) {
                    if (again) {
                        again = false
                        null
                    } else {
                        running = false
                        waiting.toList().also { waiting.clear() }
                    }
                } ?: continue
                Handler(Looper.getMainLooper()).post { told.forEach { it(failed) } }
                break
            }
        }.start()
    }

    private fun sync(ctx: Context) {
        val token = Prefs.githubToken(ctx)
        if (token.isBlank()) return
        val repo = Prefs.dataRepo(ctx)
        val sync = Sync(token, repo)
        sync.checkRepo()
        val db = Db(ctx)
        try {
            // A bad teacher file must not keep the report from going out: its failure is told afterwards.
            var teacherFailed: Exception? = null
            try {
                val text = sync.get(Learner.profile.teacherPath) // R70
                if (text != null) {
                    if (!SyncReq.isObject(text)) throw ApiError(Txt.TEACHER_BAD)
                    db.saveTeacherJson(text.removePrefix("\uFEFF"))
                }
            } catch (e: Exception) {
                teacherFailed = e
            }
            upload(ctx, db, sync, repo)
            // R61: the reports are out, whatever the teacher file did; a forced run without a token never gets here.
            Prefs.setLastSyncOk(ctx, System.currentTimeMillis())
            teacherFailed?.let { throw it }
        } finally {
            db.close()
        }
    }

    private fun upload(ctx: Context, db: Db, sync: Sync, repo: String) {
        val today = LocalDate.now()
        val first = Prefs.firstDay(ctx)
        val bundle = Content.fromAssets(ctx)
        val light = Prefs.lightDays(ctx)
        for (end in SyncReq.weeksToSend(today, first)) {
            // The week in progress is reported up to today (R62): the days after it are not measured yet.
            val report = ReportBuilder.build(db, end, first, bundle, asOf = minOf(end, today), lightDays = light)
            val week = Stats.weekId(end)
            if (!SyncReq.changed(repo, report, Prefs.reportHash(ctx, week))) continue
            val path = Learner.profile.reportPath(week) // R70: each learner's reports apart
            sync.put(path, report.toByteArray(Charsets.UTF_8), "Cap report " + path.removePrefix("reports/").removeSuffix(".json"))
            Prefs.setReportHash(ctx, week, SyncReq.hash(repo, report))
        }
    }
}

/**
 * R71: the family board's data, fetched in the background when the home screen opens, at most once in 10 minutes
 * ([SyncReq.due]) and only with a token: `family.json`, then this week's and last week's report of each member this
 * app knows. Only their [FamilyBoard.digest] is kept ([Prefs.familyBoard]). A failure is kept quiet: the board stays as
 * it was last fetched, and the next home screen after 10 minutes tries again.
 */
object FamilyJob {
    private var running = false
    /**
     * The home screen built last: a fetch already running tells it, not the screen that started the fetch. Held
     * weakly, so that a closed screen is not kept: the caller keeps it.
     */
    @Volatile private var changed: WeakReference<() -> Unit>? = null

    /** Starts a fetch and returns at once; [changed], kept by the caller, runs on the main thread when the data changed. */
    fun run(ctx: Context, changed: () -> Unit) {
        val app = ctx.applicationContext
        this.changed = WeakReference(changed)
        if (Prefs.githubToken(app).isBlank()) return
        synchronized(this) {
            val now = System.currentTimeMillis()
            if (running || !SyncReq.due(now, Prefs.familyFetched(app))) return
            Prefs.setFamilyFetched(app, now)
            running = true
        }
        Thread {
            val news = try {
                fetch(app)
            } catch (e: Exception) {
                false
            }
            synchronized(this) { running = false }
            if (news) Handler(Looper.getMainLooper()).post { this.changed?.get()?.invoke() }
        }.start()
    }

    private fun fetch(ctx: Context): Boolean {
        val sync = Sync(Prefs.githubToken(ctx), Prefs.dataRepo(ctx))
        val members = SyncReq.family(sync.get(SyncReq.FAMILY_PATH))
        val today = LocalDate.now()
        val digests = LinkedHashMap<String, String?>()
        // A family of one has no board: no report is read.
        if (members.size > 1) for (m in members) {
            val p = Profiles.find(m.id) ?: continue
            for (path in FamilyBoard.paths(p, today)) digests[path] = FamilyBoard.digest(sync.get(path))
        }
        val cache = FamilyBoard.cache(members, digests)
        if (cache == Prefs.familyBoard(ctx)) return false
        Prefs.setFamilyBoard(ctx, cache)
        return true
    }
}

/** What «اختبار المفاتيح» says of each key, from the answer to one cheap call. */
object KeyCheck {
    fun failed(why: String): String = "${Txt.KEY_FAILS}: $why"

    /** [body]: the answer to [ClaudeReq.probe], which names an empty credit balance or an unknown model. */
    fun claude(code: Int, body: String = ""): String = when {
        code == 400 && body.contains("credit balance", ignoreCase = true) -> failed(Txt.KEY_NO_CREDIT)
        code == 404 || (code == 400 && body.contains("model", ignoreCase = true)) -> failed(Txt.KEY_NO_MODEL)
        else -> answer(code, code == 401 || code == 403)
    }

    fun gemini(code: Int, body: String): String =
        answer(code, code == 401 || code == 403 || (code == 400 && (body.contains("API_KEY_INVALID") || body.contains("API key"))))

    private fun answer(code: Int, badKey: Boolean): String = when {
        code == 200 -> Txt.KEY_WORKS
        badKey -> failed(Txt.BAD_KEY)
        code == 429 -> failed(Txt.KEY_LIMIT)
        else -> failed("${Txt.ERROR_CODE} $code")
    }
}
