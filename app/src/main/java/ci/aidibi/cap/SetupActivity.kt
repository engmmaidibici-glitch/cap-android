package ci.aidibi.cap

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.time.LocalDate

/**
 * R69, on a family member's phone: a setup link, opened by the camera (`cap://setup?d=…`) or pasted in Settings
 * ([EXTRA_LINK]). It shows who the phone will be for and which keys the code holds (masked), and sets nothing before
 * a confirmation; a phone that already holds someone else's practice days asks a second time. A link older than 10
 * minutes, or broken, says so.
 */
class SetupActivity : Activity() {
    private lateinit var pal: Pal
    private lateinit var scroll: ScrollView
    private var setup: Setup? = null
    private var problem = ""
    private var link = ""

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        paintBars(pal, pal.bg)
        scroll = ScrollView(this).apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isFillViewport = true
        }
        setContentView(scroll)
        link = intent.dataString ?: intent.getStringExtra(EXTRA_LINK) ?: ""
        val now = System.currentTimeMillis()
        setup = SetupLink.decode(link, now)
        problem = when {
            setup != null -> ""
            SetupLink.expired(link, now) -> TxtFamily.CODE_EXPIRED
            else -> TxtFamily.CODE_BROKEN
        }
        render()
    }

    private fun render() {
        val page = column().apply { setPadding(dp(18), dp(10), dp(18), dp(24)) }
        val top = row()
        top.addView(iconButton(R.drawable.ic_chevron, 0, pal.ink, Txt.BACK, glyph = 22).apply { setOnClickListener { finish() } }, lp(dp(44), dp(44)))
        top.addView(label(TxtFamily.SETUP_TITLE, 20f, pal.ink, 700), lp(0, WRAP, 1f, l = dp(8)))
        page.addView(top, lp(MATCH, WRAP))

        val s = setup
        val p = s?.let { Profiles.find(it.profileId) }
        if (s == null || p == null) {
            val c = card(pal, pal.redSoft, 16, 14)
            c.addView(label(problem, 15f, pal.red, 700, 5), lp(MATCH, WRAP))
            page.addView(c, lp(MATCH, WRAP, t = dp(16)))
            page.addView(pill(Txt.BACK, pal.accentSoft, pal.accent).apply { setOnClickListener { finish() } }, lp(MATCH, dp(44), t = dp(16)))
        } else {
            page.addView(details(s, p), lp(MATCH, WRAP, t = dp(16)))
            val same = Learner.profile == p
            page.addView(label(if (same) TxtFamily.sameLearner(p.boardAr) else TxtFamily.SETUP_NOTE, 13f, pal.quiet, 400, 4), lp(MATCH, WRAP, t = dp(12)))
            page.addView(pill(TxtFamily.CONFIRM, pal.accent, pal.onAccent).apply { setOnClickListener { confirm(s, p) } }, lp(MATCH, dp(44), t = dp(16)))
            page.addView(pill(Txt.CANCEL, pal.accentSoft, pal.accent).apply { setOnClickListener { finish() } }, lp(MATCH, dp(44), t = dp(10)))
        }

        val width = if (resources.displayMetrics.widthPixels > dp(680)) dp(640) else MATCH
        scroll.removeAllViews()
        scroll.addView(page, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
    }

    /** Who, then each key as «••••abcd» or absent, the expiry, and the repo the reports will go to. */
    private fun details(s: Setup, p: Profile): LinearLayout {
        val c = card(pal, pal.card, 16, 14)
        fun line(name: String, value: String, present: Boolean = true) {
            val r = row().apply { minimumHeight = dp(40) }
            r.addView(View(this).apply { background = circle(if (present) pal.green else pal.muted) }, lp(dp(12), dp(12), r = dp(10)))
            r.addView(label(mixed(name), 15f, pal.ink, 600), lp(0, WRAP, 1f))
            r.addView(label(value, 13f, pal.quiet, 500), lp(WRAP, WRAP, l = dp(8)))
            c.addView(r, lp(MATCH, WRAP))
        }
        fun key(name: String, k: String) = line(name, if (k.isEmpty()) TxtFamily.NOT_IN_CODE else ltr(SetupLink.mask(k)), k.isNotEmpty())
        line(TxtFamily.SETUP_FOR, p.boardAr)
        key(Txt.CLAUDE_KEY, s.claudeKey)
        if (s.claudeKey.isNotEmpty()) line(Txt.KEY_EXPIRY, s.keyExpiry?.let { ltr(it.toString()) } ?: Txt.NOT_SET, s.keyExpiry != null)
        key(Txt.GEMINI_KEY, s.geminiKey)
        key(Txt.GITHUB_TOKEN, s.githubToken)
        line(Txt.DATA_REPO, if (s.dataRepo.isEmpty()) TxtFamily.NOT_IN_CODE else "", s.dataRepo.isNotEmpty())
        if (s.dataRepo.isNotEmpty()) c.addView(fr(s.dataRepo, 13f, pal.quiet).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }, lp(MATCH, WRAP))
        return c
    }

    /**
     * A phone with practice days that were someone else's asks once more: they stay on the phone, but from now on the
     * app, its track and its reports are [p]'s. The same learner again (new keys) only updates the keys.
     */
    private fun confirm(s: Setup, p: Profile) {
        // The code may have waited on this screen: still fresh at the touch, or refused.
        if (SetupLink.decode(link, System.currentTimeMillis()) == null) {
            setup = null
            problem = TxtFamily.CODE_EXPIRED
            render()
            return
        }
        val practised = hasPracticeDays()
        if (Learner.profile == Profiles.OWNER && p != Profiles.OWNER && practised) {
            // His own phone, with his practice: never someone else's (a pasted code, a link from a page).
            setup = null
            problem = TxtFamily.OWNER_PHONE
            render()
            return
        }
        val same = Learner.profile == p
        val elsewhere = (s.githubToken.isNotEmpty() && Prefs.githubToken(this).isNotEmpty() && s.githubToken != Prefs.githubToken(this)) ||
            (s.dataRepo.isNotEmpty() && s.dataRepo != Prefs.dataRepo(this))
        when {
            same && elsewhere -> ask(TxtFamily.SETUP_TITLE, TxtFamily.REPO_CHANGES) { save(s, p) }
            same || !practised -> save(s, p)
            else -> ask(TxtFamily.HISTORY_TITLE, TxtFamily.historyNote(p.boardAr)) { save(s, p) }
        }
    }

    /** A second confirmation, in a dialog. */
    private fun ask(title: String, message: String, yes: () -> Unit) {
        val d = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(TxtFamily.CONTINUE) { _, _ -> yes() }
            .setNegativeButton(Txt.CANCEL, null)
            .create()
        d.show()
        d.window?.decorView?.layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun hasPracticeDays(): Boolean {
        val db = Db(this)
        return try {
            db.days(LocalDate.of(2000, 1, 1), LocalDate.now().plusDays(1)).any { it.practiceSec > 0 || it.doneSteps.isNotEmpty() }
        } finally {
            db.close()
        }
    }

    /**
     * Saves what the code holds with the usual setters (a key it does not hold stays as it is), makes [p] this phone's
     * learner, reads their track from now on, sets the reminders again, and opens the app afresh.
     */
    private fun save(s: Setup, p: Profile) {
        val other = Learner.profile != p
        if (s.claudeKey.isNotEmpty()) {
            Prefs.setClaudeKey(this, s.claudeKey)
            Prefs.setKeyExpiry(this, s.keyExpiry)
        }
        if (s.geminiKey.isNotEmpty()) Prefs.setGeminiKey(this, s.geminiKey)
        if (s.githubToken.isNotEmpty()) Prefs.setGithubToken(this, s.githubToken)
        if (s.dataRepo.isNotEmpty()) Prefs.setDataRepo(this, s.dataRepo)
        if (other) {
            // The last learner's teacher file and sent reports are not this one's: the next sync brings theirs (R70).
            val db = Db(this)
            try {
                db.saveTeacherJson("{}")
            } finally {
                db.close()
            }
            Prefs.forgetReportHashes(this)
            Prefs.setFirstDay(this, LocalDate.now()) // a new learner's days start today: no debt, no pressure from before
        }
        Prefs.setProfile(this, p.id)
        Content.forget()
        Prefs.setFamilyFetched(this, 0L)
        Reminders.schedule(this)
        Widget.update(this)
        SyncJob.run(this, force = true)
        Toast.makeText(this, TxtFamily.SETUP_DONE, Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    /** Numbers and Latin ends kept in their own order inside the right-to-left line. */
    private fun ltr(s: String) = "\u2066$s\u2069"

    companion object {
        /** The link or code pasted in Settings, when the camera could not open the app. */
        const val EXTRA_LINK = "link"
    }
}
