package ci.aidibi.cap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalTime

/** A restart or an update of the app drops the alarms: they are set again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Reminders.schedule(ctx)
        // The evening reminder was lost with the restart: it is put back if it should still be there.
        val now = LocalTime.now()
        if (now >= Prefs.times(ctx).evening && now <= LocalTime.of(23, 0)) Reminders.show(ctx, Slot.EVENING)
        Widget.update(ctx)
    }
}
