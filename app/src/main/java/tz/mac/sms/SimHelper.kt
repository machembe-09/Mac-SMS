package tz.mac.sms

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfo(val subId: Int, val slot: Int, val label: String)

/** Laini (SIM) zilizopo kwenye simu, kwa simu zenye laini mbili. */
object SimHelper {

    @SuppressLint("MissingPermission")
    fun activeSims(context: Context): List<SimInfo> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) return emptyList()
        return try {
            val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
            (sm.activeSubscriptionInfoList ?: emptyList())
                .sortedBy { it.simSlotIndex }
                .map {
                    val carrier = it.displayName?.toString()?.takeIf { n -> n.isNotBlank() }
                        ?: it.carrierName?.toString() ?: ""
                    SimInfo(it.subscriptionId, it.simSlotIndex, "SIM ${it.simSlotIndex + 1}" +
                            if (carrier.isNotEmpty()) " · $carrier" else "")
                }
        } catch (_: Exception) { emptyList() }
    }

    /** SIM itakayotumika: iliyochaguliwa kwenye mipangilio, au ya kwanza. */
    fun preferredSim(context: Context, sims: List<SimInfo> = activeSims(context)): SimInfo? {
        if (sims.isEmpty()) return null
        val saved = Prefs.defaultSim(context)
        return sims.firstOrNull { it.subId == saved } ?: sims.first()
    }

    fun shortLabel(sim: SimInfo) = "SIM ${sim.slot + 1}"

    fun smsManagerFor(context: Context, subId: Int?): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subId != null && subId >= 0) base.createForSubscriptionId(subId) else base
        } else {
            @Suppress("DEPRECATION")
            if (subId != null && subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId)
            else SmsManager.getDefault()
        }
    }
}
