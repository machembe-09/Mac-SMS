package tz.mac.sms

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.provider.Telephony

/** Hupokea SMS mpya (Android huituma hapa tu kama app hii ndiyo ya msingi). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return

        // Ujumbe mrefu huja vipande vipande — tunaviunganisha kwa kila mtumaji
        val grouped = parts.filterNotNull().groupBy { it.displayOriginatingAddress ?: "" }
        for ((address, pieces) in grouped) {
            if (address.isBlank()) continue
            // Namba iliyozuiwa na mtumiaji: usipokee, usiarifu
            if (Prefs.isBlocked(context, address)) { Prefs.addBlockedCount(context); continue }
            val body = pieces.joinToString("") { it.displayMessageBody ?: "" }
            // Ujumbe uleule kutoka kwa mtu yuleyule ndani ya muda uliowekwa: zuia (usihifadhi, usiarifu)
            val window = Prefs.dedupeWindowMs(context)
            val dup = try {
                SmsRepository.isDuplicate(context, address, body, window) ||
                    PrivateStore.isDuplicate(context, address, body, window)
            } catch (_: Exception) { false }
            if (dup) { Prefs.addDedupeBlocked(context); continue }

            // Namba ya Private: ujumbe unaenda Private, isipokuwa kama ni jibu ndani ya dakika 5
            // baada ya wewe kumtumia ujumbe wa KAWAIDA.
            if (PrivateStore.incomingGoesToPrivate(context, address)) {
                PrivateStore.insert(context, address, body, System.currentTimeMillis(),
                    Telephony.Sms.MESSAGE_TYPE_INBOX, read = false)
                Notifier.showIncoming(context, address, body)
                continue
            }
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.DATE_SENT, pieces.first().timestampMillis)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
            try {
                context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            } catch (_: Exception) { }
            Notifier.showIncoming(context, address, body)
        }
    }
}

/** Hupokea taarifa kama ujumbe umetumwa au umeshindikana. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uriString = intent.getStringExtra(SmsSender.EXTRA_MESSAGE_URI) ?: return
        // Rekodi ya majaribio ndiyo inayoamua: imekwenda, au ijaribiwe tena baadaye
        if (Retry.result(context, uriString, intent.getIntExtra(SmsSender.EXTRA_ATTEMPT, 1), if (resultCode == Activity.RESULT_OK) null else resultCode)) return
        val newType = if (resultCode == Activity.RESULT_OK)
            Telephony.Sms.MESSAGE_TYPE_SENT else Telephony.Sms.MESSAGE_TYPE_FAILED
        PrivateStore.idFrom(uriString)?.let { PrivateStore.setType(context, it, newType); return }
        val values = ContentValues().apply { put(Telephony.Sms.TYPE, newType) }
        try {
            context.contentResolver.update(Uri.parse(uriString), values, null, null)
        } catch (_: Exception) { }
    }
}

/** Hupokea ripoti ya kufika (delivery report) kutoka kwa mtandao. */
class SmsDeliveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uriString = intent.getStringExtra(SmsSender.EXTRA_MESSAGE_URI) ?: return
        var status = Telephony.Sms.STATUS_COMPLETE
        val pdu = intent.getByteArrayExtra("pdu")
        if (pdu != null) {
            try {
                val msg = android.telephony.SmsMessage.createFromPdu(pdu, intent.getStringExtra("format"))
                val s = msg?.status ?: 0
                status = when {
                    s >= Telephony.Sms.STATUS_FAILED -> Telephony.Sms.STATUS_FAILED
                    s >= Telephony.Sms.STATUS_PENDING -> Telephony.Sms.STATUS_PENDING
                    else -> Telephony.Sms.STATUS_COMPLETE
                }
            } catch (_: Exception) { }
        }
        PrivateStore.idFrom(uriString)?.let { PrivateStore.setStatus(context, it, status); return }
        val values = ContentValues().apply { put(Telephony.Sms.STATUS, status) }
        try {
            context.contentResolver.update(Uri.parse(uriString), values, null, null)
        } catch (_: Exception) { }
    }
}

/** Hushughulikia vitufe vya arifa: "Jibu" na "Imesomwa". */
class ReplyReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REPLY = "tz.mac.sms.REPLY"
        const val ACTION_MARK_READ = "tz.mac.sms.MARK_READ"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(ConversationActivity.EXTRA_THREAD_ID, -1L)
        val notifId = intent.getIntExtra(Notifier.EXTRA_NOTIF_ID, threadId.toInt())
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    ACTION_REPLY -> {
                        val address = intent.getStringExtra(ConversationActivity.EXTRA_ADDRESS)
                        val typed = androidx.core.app.RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(Notifier.KEY_REPLY_TEXT)?.toString()?.trim()
                        if (!address.isNullOrBlank() && !typed.isNullOrEmpty()) {
                            var text: String = typed
                            val sig = Prefs.signature(context)
                            if (sig.isNotEmpty() && !text.endsWith(sig)) text = text + "\n" + sig
                            SmsSender.send(context, address, text)
                            if (threadId >= 0) SmsRepository.markRead(context, threadId)
                            Notifier.showReplied(context, notifId, address, typed)
                        } else {
                            Notifier.cancel(context, threadId)
                        }
                    }
                    ACTION_MARK_READ -> {
                        if (threadId >= 0) SmsRepository.markRead(context, threadId)
                        androidx.core.app.NotificationManagerCompat.from(context).cancel(notifId)
                    }
                }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** MMS (picha) haziungwi mkono kwa sasa; kipengele hiki kipo kwa sababu Android inakihitaji. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { }
}

/** Hutumika unapokataa simu na kuchagua "jibu kwa ujumbe". */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "android.intent.action.RESPOND_VIA_MESSAGE") {
            val address = intent.data?.schemeSpecificPart?.substringBefore('?')
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!address.isNullOrBlank() && !text.isNullOrBlank()) {
                SmsSender.send(this, address, text)
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
