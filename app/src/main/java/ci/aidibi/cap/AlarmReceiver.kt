package ci.aidibi.cap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * A slot's alarm, or the return of a swiped reminder. The next alarm is set first: a failure in showing the
 * reminder or the widget must never stop the chain of reminders.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // A return leaves the slot alarm as it is.
        if (intent.action == Reminders.ACTION_SLOT) Reminders.schedule(ctx)
        try {
            val slot = Reminders.slotOf(intent)
            if (slot != null && Reminders.isForToday(intent)) Reminders.show(ctx, slot)
        } catch (e: Exception) {
            // no reminder this time; the next one is set
        }
        try {
            Widget.update(ctx)
        } catch (e: Exception) {
            // the widget catches up at the next change
        }
    }
}

/** The evening reminder was swiped away: it comes back later (nothing is shown then if the evening got done). */
class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val slot = Reminders.slotOf(intent) ?: return
        if (Reminders.isForToday(intent)) Reminders.scheduleRepost(ctx, slot)
    }
}
