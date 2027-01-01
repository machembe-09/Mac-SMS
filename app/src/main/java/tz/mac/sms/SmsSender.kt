package tz.mac.sms

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony

object SmsSender {

    const val EXTRA_MESSAGE_URI = "message_uri"
    const val EXTRA_ATTEMPT = "attempt"
    const val CODE_THROWN = -99
    private fun canSend(c: Context) = androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.SEND_SMS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    private var requestCode = 0

    /**
     * Hutuma SMS kupitia SIM iliyochaguliwa (subId), au SIM ya chaguo-msingi kama ni null.
     * Ujumbe mrefu hugawanywa kiotomatiki.
     */
    /** privateMode = true: ujumbe unahifadhiwa kwenye Private (ndani ya app), siyo kwenye hifadhi ya simu.
     *  qid = namba ya ujumbe kwenye foleni ya kampuni; exp = muda ambao ujumbe hauna maana tena (0 = hakuna). */
    fun send(context: Context, address: String, body: String, subId: Int? = null, privateMode: Boolean = false, qid: String? = null, exp: Long = 0L) {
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
        val key = savedUri?.toString() ?: ("x:" + java.util.UUID.randomUUID())
        try { dispatch(context, key, address, text, sim, qid, exp, wantReport && savedUri != null) }
        // Bila mtandao, baadhi ya Android (14) hurusha kosa badala ya kuleta matokeo: nalo huhesabiwa kama jaribio lililoshindikana
        catch (e: Exception) {
            if (e !is IllegalArgumentException && canSend(context) && Retry.result(context, key, 1, CODE_THROWN)) return
            Retry.forget(context, key); Retry.setType(context, key, Telephony.Sms.MESSAGE_TYPE_FAILED); throw e
        }
    }

    /** Jaribio jingine la ujumbe uleule (hauongezwi mpya kwenye mazungumzo). */
    fun again(context: Context, o: Retry.Row) {
        // Laini iliyotumika awali ikiwa haipo tena, tumia iliyochaguliwa sasa
        val sims = SimHelper.activeSims(context)
        val sim = if (sims.isEmpty() || sims.any { it.subId == o.sub }) o.sub.takeIf { it >= 0 } else SimHelper.preferredSim(context, sims)?.subId
        Retry.setType(context, o.k, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
        try { dispatch(context, o.k, o.num, o.body, sim, o.qid, o.exp, Prefs.deliveryReports(context) && !o.k.startsWith("x:")) }
        catch (_: Exception) { Retry.result(context, o.k, o.att + 1, CODE_THROWN) }
    }

    private fun dispatch(context: Context, key: String, address: String, text: String, sim: Int?, qid: String?, exp: Long, report: Boolean) {
        val smsManager = SimHelper.smsManagerFor(context, sim)
        val parts = smsManager.divideMessage(text)
        val att = Retry.begin(context, key, address, text, sim ?: -1, qid, exp, maxOf(1, parts.size))
        // Anwani (data) ya kipekee: bila hivi matokeo ya meseji mbili yangechanganyika app ikiwashwa upya
        fun pi(cls: Class<*>, part: Int, mutable: Boolean) = PendingIntent.getBroadcast(context, requestCode++,
            Intent(context, cls).setData(Uri.fromParts("macsms", "$key#$att.$part", null)).putExtra(EXTRA_MESSAGE_URI, key).putExtra(EXTRA_ATTEMPT, att),
            PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
        // Ripoti ya kufika (delivery report): mtandao unatuambia ujumbe umemfikia mpokeaji
        val delivered = if (report) pi(SmsDeliveryReceiver::class.java, 0, true) else null
        if (parts.size <= 1) {
            smsManager.sendTextMessage(address, null, text, pi(SmsStatusReceiver::class.java, 0, false), delivered)
        } else {
            val sentIntents = ArrayList<PendingIntent?>(parts.indices.map { pi(SmsStatusReceiver::class.java, it, false) })
            val deliveryIntents = ArrayList<PendingIntent?>(parts.indices.map { if (it == parts.lastIndex) delivered else null })
            smsManager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveryIntents)
        }
    }

    /** Hufuta ujumbe ulioshindikana (kabla ya kuutuma tena). */
    fun deleteMessage(context: Context, id: Long) {
        if (!SmsRepository.isDefaultSmsApp(context)) return
        Retry.drop(context, Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()).toString())
        try {
            context.contentResolver.delete(
                Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null
            )
        } catch (_: Exception) { }
    }
}
