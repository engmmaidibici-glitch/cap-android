package ci.aidibi.cap

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Placeholder screen until the home screen is built. */
class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(line(Brand.APP_TAGLINE, 28f, R.color.accent))
        root.addView(line(Txt.TODAY_PLAN, 18f, R.color.ink))
        setContentView(root)
    }

    private fun line(s: String, size: Float, color: Int) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(getColor(color))
        gravity = Gravity.CENTER
    }
}
