package tz.mac.sms

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object Notifier {
    /** Arifa za ujumbe wa kawaida. */
    const val CHANNEL_ID = "ujumbe_mpya"
    /** Arifa za Private: zina jina la kawaida ("Arifa") ili zisijulikane. */
    const val CHANNEL_PRIVATE = "arifa_jumla"

    /** Icon za kuchagua kwa arifa za Private (kwenye Mipangilio). */
    fun privateIconRes(key: String): Int = when (key) {
        "mail" -> R.drawable.ic_n_mail
        "calendar" -> R.drawable.ic_n_calendar
        "cloud" -> R.drawable.ic_n_cloud
        "update" -> R.drawable.ic_n_update
        "battery" -> R.drawable.ic_n_battery
        "info" -> R.drawable.ic_n_info
        "message" -> R.drawable.ic_message
        else -> R.drawable.ic_n_bell
    }

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PRIVATE, context.getString(R.string.channel_private_name),
                NotificationManager.IMPORTANCE_HIGH)
        )
    }

    @SuppressLint("MissingPermission")
    fun showIncoming(context: Context, address: String, body: String) {
        if (!Prefs.notificationsOn(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        createChannels(context)

        val threadId = SmsRepository.threadIdFor(context, address)
        val isPrivate = Prefs.isPrivate(context, address)

        // Ujumbe wa Private: unafunguliwa kupitia skrini ya nenosiri
        val open = (if (isPrivate)
            Intent(context, LockActivity::class.java)
                .putExtra(LockActivity.EXTRA_TARGET, LockActivity.TARGET_CONVERSATION)
        else
            Intent(context, ConversationActivity::class.java)
        ).apply {
            putExtra(ConversationActivity.EXTRA_THREAD_ID, threadId)
            putExtra(ConversationActivity.EXTRA_ADDRESS, address)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, threadId.toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder: NotificationCompat.Builder
        if (isPrivate) {
            // Private: hakuna jina, namba wala maandishi; icon uliyochagua; rangi ya kawaida
            val text = context.getString(R.string.private_notification_text)
            builder = NotificationCompat.Builder(context, CHANNEL_PRIVATE)
                .setSmallIcon(privateIconRes(Prefs.privateIcon(context)))
                .setContentTitle(Prefs.privateTitle(context))
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
        } else {
            val title = SmsRepository.contactName(context, address)
            val text = if (Prefs.notificationPreview(context)) body
                       else context.getString(R.string.notif_hidden_text)
            builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_message)
                .setColor(ContextCompat.getColor(context, R.color.primary))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        }

        val notification = builder
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(threadId.toInt(), notification)
        } catch (_: SecurityException) { }
    }

    fun cancel(context: Context, threadId: Long) {
        NotificationManagerCompat.from(context).cancel(threadId.toInt())
    }
}
