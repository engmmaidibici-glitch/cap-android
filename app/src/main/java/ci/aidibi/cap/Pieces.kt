package ci.aidibi.cap

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** What a role is called in the legend. */
fun roleName(r: Role): String = when (r) {
    Role.WHO -> Txt.ROLE_WHO
    Role.VERB -> Txt.ROLE_VERB
    Role.SMALL -> Txt.ROLE_SMALL
    Role.THING -> Txt.ROLE_THING
    Role.TIME -> Txt.ROLE_TIME
    Role.KEY -> Txt.ROLE_KEY
}

fun tenseName(t: Tense): String = when (t) {
    Tense.PRESENT -> Txt.TENSE_PRESENT
    Tense.PAST -> Txt.TENSE_PAST
    Tense.FUTURE -> Txt.TENSE_FUTURE
    Tense.ORDER -> Txt.TENSE_ORDER
    Tense.POLITE -> Txt.TENSE_POLITE
}

/**
 * The coloured pieces of a sentence, as the lessons and «لماذا هكذا؟» show them. French reads left to right, so
 * the pieces do too. A touch on a piece says it ([say]: the French, the view touched).
 */
class Pieces(private val ctx: Context, private val pal: Pal, private val say: (String, View) -> Unit) {
    private fun dp(v: Int) = ctx.dp(v)

    /** One piece: the French on its colour, and what it means under it unless [gloss] is false. */
    fun one(p: Part, sp: Float = 17f, gloss: Boolean = true): View {
        val c = ctx.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            contentDescription = p.fr + " " + p.ar
            isClickable = true
            isFocusable = true
            setOnClickListener { say(LexiconModel.speech(p.fr), it) }
        }
        c.addView(word(p.fr, sp, pal.roleInk(p.role), pal.roleSoft(p.role)), lp(WRAP, WRAP))
        if (gloss && p.ar.isNotEmpty()) c.addView(ctx.label(ctx.mixed(p.ar), 11.5f, pal.roleInk(p.role), 500, 2).apply {
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxWidth = dp(150)
        }, lp(WRAP, WRAP, t = dp(3)))
        return c
    }

    private fun word(text: String, sp: Float, ink: Int, soft: Int): TextView = ctx.fr(text, sp, ink, 600).apply {
        background = shape(soft, dp(9).toFloat())
        setPadding(dp(9), dp(6), dp(9), dp(6))
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        gravity = Gravity.CENTER
    }

    private fun flow(gap: Int): Flow = Flow(ctx, dp(gap)).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }

    /** A whole sentence in pieces. The words outside them («+ infinitif», «…») and a last «?» are kept, without colour. */
    fun sentence(m: Marked, sp: Float = 17f, gloss: Boolean = true): View {
        val f = flow(6)
        var at = 0
        fun between(to: Int) {
            val t = m.fr.substring(at, to).trim()
            if (t.any { it.isLetterOrDigit() || it in "…?+/·" }) f.addView(sign(t, sp))
        }
        for (p in m.parts) {
            between(p.start)
            f.addView(one(p.part, sp, gloss))
            at = p.end
        }
        between(m.fr.length)
        return f
    }

    private fun sign(t: String, sp: Float): View = ctx.fr(t, sp, pal.quiet, 600).apply {
        setPadding(dp(2), dp(6), dp(2), dp(6))
        gravity = Gravity.CENTER
    }

    /** de + le → du */
    fun sum(s: Block.Sum): View {
        val f = flow(6)
        s.items.forEachIndexed { i, p ->
            if (i > 0) f.addView(sign("+", 17f))
            f.addView(one(p, 16f))
        }
        f.addView(sign("→", 19f))
        f.addView(one(s.result, 17f))
        return f
    }

    /** Small squares with what each colour stands for, only for [roles]. */
    fun legend(roles: Collection<Role>): View {
        val f = Flow(ctx, dp(12))
        for (r in Role.values().filter { it in roles }) {
            val item = ctx.row()
            item.addView(View(ctx).apply { background = shape(pal.roleSoft(r), dp(3).toFloat(), pal.roleInk(r), dp(1)) }, lp(dp(12), dp(12)))
            item.addView(ctx.label(roleName(r), 12f, pal.quiet, 600), lp(WRAP, WRAP, l = dp(5)))
            f.addView(item)
        }
        return f
    }

    /** The time a sentence speaks of. */
    fun tense(t: Tense): View = ctx.chip(tenseName(t), pal.roleSoft(Role.VERB), pal.roleInk(Role.VERB))

    /** The tense beside a title line, when there is one. */
    fun titled(title: View, t: Tense?): LinearLayout = ctx.row().apply {
        addView(title, lp(0, WRAP, 1f))
        if (t != null) addView(tense(t), lp(WRAP, WRAP, l = dp(8)))
    }
}
