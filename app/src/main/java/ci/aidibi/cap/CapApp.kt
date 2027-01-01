package ci.aidibi.cap

import android.app.Application

/** Before any screen, alarm or widget of the process: who learns on this phone (R66), and how the app speaks to them. */
class CapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.applyProfile(this)
    }
}
