package tz.mac.sms

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony

object SmsSender {

    const val EXTRA_MESSAGE_URI = "message_uri"
    private var requestCode = 0

    /**
     * Hutuma SMS kupitia SIM iliyochaguliwa (subId), au SIM ya chaguo-msingi kama ni null.
     * Ujumbe mrefu hugawanywa kiotomatiki.
     */
    /** privateMode = true: ujumbe unahifadhiwa kwenye Private (ndani ya app), siyo kwenye hifadhi ya simu. */
    fun send(context: Context, address: String, body: String, subId: Int? = null, privateMode: Boolean = false) {
        val text = body.trim()
        if (address.isBlank() || text.isEmpty()) return
        val sim = subId ?: SimHelper.preferredSim(context)?.subId
        val wantReport = Prefs.deliveryReports(context)

        var savedUri: Uri? = null
        if (privateMode) {
            val id = PrivateStore.insert(context, address, text, System.currentTimeMillis(),
                Telephony.Sms.MESSAGE_TYPE_OUTBOX, read = true,
                status = if (wantReport) Telephony.Sms.STATUS_PENDING else -1, subId = sim ?: -1)
            savedUri = Uri.parse(PrivateStore.uriFor(id))
        } else if (SmsRepository.isDefaultSmsApp(context)) {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, text)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                if (sim != null && sim >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, sim)
                if (wantReport) put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
            }
            savedUri = try {
                context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values)
            } catch (_: Exception) { null }
        }

        val smsManager = SimHelper.smsManagerFor(context, sim)

        val statusIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            savedUri?.let { putExtra(EXTRA_MESSAGE_URI, it.toString()) }
        }
        val sentPi = PendingIntent.getBroadcast(
            context, requestCode++, statusIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Ripoti ya kufika (delivery report): mtandao unatuambia ujumbe umemfikia mpokeaji
        val deliveredPi: PendingIntent? = if (wantReport && savedUri != null) {
            PendingIntent.getBroadcast(
                context, requestCode++,
                Intent(context, SmsDeliveryReceiver::class.java)
                    .putExtra(EXTRA_MESSAGE_URI, savedUri.toString()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
        } else null

        val parts = smsManager.divideMessage(text)
        if (parts.size <= 1) {
            smsManager.sendTextMessage(address, null, text, sentPi, deliveredPi)
        } else {
            val sentIntents = ArrayList<PendingIntent?>(parts.size)
            val deliveryIntents = ArrayList<PendingIntent?>(parts.size)
            for (i in parts.indices) {
                sentIntents.add(if (i == parts.lastIndex) sentPi else null)
                deliveryIntents.add(if (i == parts.lastIndex) deliveredPi else null)
            }
            smsManager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveryIntents)
        }
    }

    /** Hufuta ujumbe ulioshindikana (kabla ya kuutuma tena). */
    fun deleteMessage(context: Context, id: Long) {
        if (!SmsRepository.isDefaultSmsApp(context)) return
        try {
            context.contentResolver.delete(
                Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null
            )
        } catch (_: Exception) { }
    }
}
