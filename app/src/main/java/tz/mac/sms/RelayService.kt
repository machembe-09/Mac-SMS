package tz.mac.sms

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Huduma ya nyuma: kila sekunde 15 huangalia foleni ya SMS za kampuni na kuzituma. */
class RelayService : Service() {
    @Volatile private var running = false
    private var wl: android.os.PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Relay.active(this)) {
            running = false; watchdog(this); androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(CH, "SMS za kampuni", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, RelayActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_message).setContentTitle(if (Relay.on(this)) "SMS za kampuni zinawaka" else "Mac Ofisi inawaka")
            .setContentText(listOfNotNull(if (Relay.on(this)) "Inatuma SMS za Machembe POS" else null, if (OfficeLog.on(this)) "Inatuma kumbukumbu za SMS na simu kwa Mkurugenzi" else null).joinToString(". "))
            .setOngoing(true).setContentIntent(open).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1701, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1701, n)
        watchdog(this)
        RelayWorker.schedule(this)
        if (wl == null) wl = getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MacSMS:relay").apply { setReferenceCounted(false) }
        if (!running) {
            running = true
            Thread {
                while (running && Relay.active(this)) {
                    // Simu isilale: bila hivi duru husimama skrini ikizimwa (Mac Ofisi huonyesha simu haionekani)
                    try { wl?.acquire(2 * 60_000L) } catch (_: Exception) { }
                    if (Relay.on(this)) try { Relay.poll(this) } catch (e: Exception) { Relay.setStatus(this, "Hakuna mtandao") }
                    try { Retry.run(this, 2); if (Relay.on(this)) Relay.report(this) } catch (_: Exception) { }
                    try { OfficeLog.sync(this) } catch (e: Exception) { }
                    try { Callers.sync(this) } catch (e: Exception) { }
                    try { Thread.sleep(15000) } catch (_: InterruptedException) { }
                }
                running = false
                try { wl?.release() } catch (_: Exception) { }
            }.start()
        }
        return START_STICKY
    }

    override fun onDestroy() { running = false; try { wl?.release() } catch (_: Exception) { }; super.onDestroy() }

    companion object {
        const val CH = "relay"
        const val ACTION_STOP = "tz.mac.sms.RELAY_STOP"
        /** Mlinzi: kila dakika 15 huiamsha huduma kama simu iliizima. */
        fun watchdog(c: Context) {
            try {
                val am = c.getSystemService(android.app.AlarmManager::class.java)
                val pi = PendingIntent.getBroadcast(c, 17, Intent(c, RelayBootReceiver::class.java).setAction(ACTION_WAKE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                if (!Relay.active(c)) { am.cancel(pi); return }
                am.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + 15 * 60_000L, pi)
            } catch (_: Exception) { }
        }
        const val ACTION_WAKE = "tz.mac.sms.RELAY_WAKE"
        fun sync(c: Context) {
            if (Relay.active(c)) ContextCompat.startForegroundService(c, Intent(c, RelayService::class.java))
            else c.startService(Intent(c, RelayService::class.java).setAction(ACTION_STOP))
        }
    }
}

class RelayBootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != RelayService.ACTION_WAKE) Retry.boot(c)
        if (Relay.active(c)) {
            RelayWorker.schedule(c)
            try { RelayService.sync(c) } catch (_: Exception) { RelayService.watchdog(c) }
        }
    }
}
