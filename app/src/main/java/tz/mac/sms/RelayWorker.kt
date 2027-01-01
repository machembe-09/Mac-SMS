package tz.mac.sms

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Mlinzi wa ziada wa relay. WorkManager huendesha huu kila ~dakika 15, hata app ikiuawa,
 * simu ikilala, au baada ya kuwasha upya. Hufanya duru moja ya kutuma SMS + heartbeat moja
 * kwa moja (bila kutegemea huduma ya mbele), kisha hujaribu kuamsha huduma ya wakati halisi.
 *
 * Hii ndiyo inayozuia Mac Ofisi kuonyesha "simu haijaonekana" pale mfumo wa simu unapoua
 * huduma ya nyuma usiku.
 */
class RelayWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        try { Callers.sync(c) } catch (_: Exception) {}
        try { Retry.run(c); if (Relay.user(c).isNotBlank()) Relay.report(c) } catch (_: Exception) {}
        if (!Relay.active(c)) return Result.success()
        // Duru ya moja kwa moja: heartbeat + SMS huenda hata kama huduma ya mbele imeuawa
        try { if (Relay.on(c)) Relay.poll(c) } catch (_: Exception) {}
        try { OfficeLog.sync(c) } catch (_: Exception) {}
        // Jaribu kuamsha huduma ya wakati halisi (si tatizo ikishindwa ikiwa app ipo nyuma)
        try { RelayService.sync(c) } catch (_: Exception) {}
        try { RelayService.watchdog(c) } catch (_: Exception) {}
        return Result.success()
    }

    companion object {
        private const val NAME = "relay-watchdog"
        fun schedule(c: Context) {
            try {
                val req = PeriodicWorkRequestBuilder<RelayWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .build()
                WorkManager.getInstance(c)
                    .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
            } catch (_: Exception) {}
        }
    }
}
