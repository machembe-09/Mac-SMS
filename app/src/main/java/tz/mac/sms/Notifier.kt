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
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat

object Notifier {
    /** Arifa za ujumbe wa kawaida. */
    const val CHANNEL_ID = "ujumbe_mpya"
    /** Arifa za Private: zina jina la kawaida ("Arifa") ili zisijulikane. */
    const val CHANNEL_PRIVATE = "arifa_jumla"

    const val KEY_REPLY_TEXT = "reply_text"
    const val EXTRA_NOTIF_ID = "notif_id"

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

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val context = Lang.localized(ctx)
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
    fun showIncoming(ctx: Context, address: String, body: String) {
        val context = Lang.localized(ctx)
        if (!Prefs.notificationsOn(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        createChannels(context)

        val threadId = SmsRepository.threadIdFor(context, address)
        val isPrivate = Prefs.isPrivate(context, address)

        // Ujumbe wa Private: arifa inafungua orodha ya ujumbe wa kawaida tu (bila nenosiri wala mazungumzo).
        // Private inaingiwa kwa ⋮ → Private peke yake.
        // Ujumbe wa Private: kuigusa arifa hakufungui chochote — arifa inaondoka na simu inarudi home.
        val open = (if (isPrivate)
            Intent(context, DismissActivity::class.java)
        else
            Intent(context, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_THREAD_ID, threadId)
                .putExtra(ConversationActivity.EXTRA_ADDRESS, address)
        ).apply {
            flags = if (isPrivate) Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    else Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, threadId.toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder: NotificationCompat.Builder
        if (isPrivate) {
            // Private: kichwa tu ("New notification") - hakuna jina, namba wala maandishi
            builder = NotificationCompat.Builder(context, CHANNEL_PRIVATE)
                .setSmallIcon(privateIconRes(Prefs.privateIcon(context)))
                .setContentTitle(Prefs.privateTitle(context))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        } else {
            val title = SmsRepository.contactName(context, address)
            val text = if (Prefs.notificationPreview(context)) body
                       else context.getString(R.string.notif_hidden_text)
            builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_message)
                .setLargeIcon(smsBadge(context))
                .setColor(ContextCompat.getColor(context, R.color.primary))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            addQuickActions(context, builder, address, threadId)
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

    /**
     * Vitufe vya arifa: "Jibu" (unaandika jibu moja kwa moja kwenye arifa)
     * na "Imesomwa". Havionyeshwi kwa ujumbe wa Private, ili usiri ubaki.
     */
    private fun addQuickActions(
        context: Context, builder: NotificationCompat.Builder, address: String, threadId: Long
    ) {
        val notifId = threadId.toInt()

        val remoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
            .setLabel(context.getString(R.string.reply_hint))
            .build()
        val replyIntent = Intent(context, ReplyReceiver::class.java)
            .setAction(ReplyReceiver.ACTION_REPLY)
            .putExtra(ConversationActivity.EXTRA_ADDRESS, address)
            .putExtra(ConversationActivity.EXTRA_THREAD_ID, threadId)
            .putExtra(EXTRA_NOTIF_ID, notifId)
        // Lazima iwe MUTABLE ili Android iweke maandishi uliyoandika ndani yake
        val replyPi = PendingIntent.getBroadcast(
            context, notifId * 2, replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_send, context.getString(R.string.reply), replyPi
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val readIntent = Intent(context, ReplyReceiver::class.java)
            .setAction(ReplyReceiver.ACTION_MARK_READ)
            .putExtra(ConversationActivity.EXTRA_THREAD_ID, threadId)
            .putExtra(EXTRA_NOTIF_ID, notifId)
        val readPi = PendingIntent.getBroadcast(
            context, notifId * 2 + 1, readIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readAction = NotificationCompat.Action.Builder(
            R.drawable.ic_n_info, context.getString(R.string.mark_read), readPi
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        builder.addAction(replyAction).addAction(readAction)
    }

    /** Baada ya kujibu: arifa inaonyesha jibu lako kwa muda mfupi, kisha inajiondoa. */
    @SuppressLint("MissingPermission")
    fun showReplied(ctx: Context, notifId: Int, address: String, reply: String) {
        val context = Lang.localized(ctx)
        createChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_message)
            .setColor(ContextCompat.getColor(context, R.color.primary))
            .setContentTitle(SmsRepository.contactName(context, address))
            .setContentText(context.getString(R.string.you_replied, reply))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(4000)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notifId, n)
        } catch (_: SecurityException) { }
    }

    /** Duara la kijani lenye alama ya ujumbe: ili SMS za kawaida zitambulike kwenye arifa. */
    private var badge: android.graphics.Bitmap? = null
    private fun smsBadge(context: Context): android.graphics.Bitmap? {
        badge?.let { return it }
        return try {
            val size = (64 * context.resources.displayMetrics.density).toInt()
            val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = ContextCompat.getColor(context, R.color.primary)
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
            ContextCompat.getDrawable(context, R.drawable.ic_message)?.let { d ->
                val pad = size / 4
                d.setBounds(pad, pad, size - pad, size - pad)
                d.draw(canvas)
            }
            bmp.also { badge = it }
        } catch (_: Exception) { null }
    }

    fun cancel(context: Context, threadId: Long) {
        NotificationManagerCompat.from(context).cancel(threadId.toInt())
    }
}
