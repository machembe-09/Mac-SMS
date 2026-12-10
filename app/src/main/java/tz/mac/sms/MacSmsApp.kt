package tz.mac.sms

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class MacSmsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(Prefs.themeMode(this))
    }
}
