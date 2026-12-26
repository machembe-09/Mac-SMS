package tz.mac.sms

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class MacSmsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Look.init(this)
        Lang.apply(this)
        AppCompatDelegate.setDefaultNightMode(Prefs.themeMode(this))
        PrivateLock.timeoutMs = Prefs.privateTimeoutMs(this)
        Notifier.createChannels(this)
        RelayWorker.schedule(this)
    }
}
