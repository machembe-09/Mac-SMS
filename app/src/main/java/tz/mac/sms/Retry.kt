package tz.mac.sms

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.Telephony
import androidx.core.app.NotificationCompat

/**
 * Meseji zilizoshindikana (mtandao au salio) hujaribiwa tena zenyewe hadi ziende.
 * Kila meseji inayotumwa huwekwa hapa; ikifanikiwa huondolewa. Majaribio: baada ya dakika 2, 5, 10, 20, kisha kila 30
 * (kila saa baada ya siku moja), hadi siku 7. Zikishindwa 3 mfululizo kwa namba tofauti, laini ndiyo yenye tatizo: zote husubiri dakika 10.
 */
object Retry {
    const val KEY = "auto_retry"
    private const val DAY = 86_400_000L
    private const val MIN = 60_000L
    private const val WINDOW = 30 * MIN
    /** Android huzuia app ikituma zaidi ya 30 ndani ya dakika 30: tunabaki chini yake. */
    private const val MAX_AUTO = 25
    /** Makosa ambayo kurudia hakuwezi kusaidia (namba isiyoruhusiwa, ujumbe usiosomeka). */
    private val HOPELESS = setOf(6, 7, 8, 11, 18, 20)

    class Row(val k: String, val num: String, val body: String, val sub: Int, val qid: String?, val n: Int, val ok: Int, val att: Int,
              val st: String, val next: Long, val exp: Long, val first: Long, val sentAt: Long, val rep: String?, val why: String?)

    private class H(c: Context) : SQLiteOpenHelper(c, "outbox.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) = d.execSQL("CREATE TABLE o(k TEXT PRIMARY KEY,num TEXT,body TEXT,sub INTEGER,qid TEXT,n INTEGER,ok INTEGER,att INTEGER,st TEXT,next INTEGER,exp INTEGER,first INTEGER,sentAt INTEGER,rep TEXT,why TEXT)")
        override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {}
    }
    @Volatile private var h: H? = null
    private fun db(c: Context): SQLiteDatabase = (h ?: synchronized(this) { h ?: H(c.applicationContext).also { h = it } }).writableDatabase
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("retry_prefs", Context.MODE_PRIVATE)
    fun on(c: Context) = c.applicationContext.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE).getBoolean(KEY, true)

    private fun rows(c: Context, where: String, vararg a: String): List<Row> {
        val l = ArrayList<Row>()
        db(c).query("o", null, where, a, null, null, "next,first").use { q ->
            while (q.moveToNext()) l.add(Row(q.getString(0), q.getString(1), q.getString(2), q.getInt(3), q.getString(4), q.getInt(5), q.getInt(6), q.getInt(7),
                q.getString(8), q.getLong(9), q.getLong(10), q.getLong(11), q.getLong(12), q.getString(13), q.getString(14)))
        }
        return l
    }
    private fun row(c: Context, k: String) = rows(c, "k=?", k).firstOrNull()
    private fun set(c: Context, k: String, f: ContentValues.() -> Unit) = db(c).update("o", ContentValues().apply(f), "k=?", arrayOf(k))
    private fun del(c: Context, k: String) { db(c).delete("o", "k=?", arrayOf(k)) }

    /** Jaribio jipya linaanza. Hurudisha namba ya jaribio (matokeo ya jaribio la zamani hayahesabiki). */
    @Synchronized fun begin(c: Context, k: String, num: String, body: String, sub: Int, qid: String?, exp: Long, parts: Int): Int {
        val now = System.currentTimeMillis(); val o = row(c, k)
        if (o == null) {
            db(c).insert("o", null, ContentValues().apply {
                put("k", k); put("num", num); put("body", body); put("sub", sub); put("qid", qid); put("n", parts); put("ok", 0); put("att", 1)
                put("st", "go"); put("next", 0L); put("exp", exp); put("first", now); put("sentAt", now)
            }); return 1
        }
        set(c, k) { put("n", parts); put("ok", 0); put("att", o.att + 1); put("st", "go"); put("sentAt", now) }
        return o.att + 1
    }

    fun reason(code: Int) = when (code) {
        2 -> "simu iko kwenye flight mode au mtandao umezimwa"
        4, SmsSender.CODE_THROWN -> "hakuna mtandao wa simu"
        5 -> "simu imezuia kutuma nyingi kwa mara moja"
        in HOPELESS -> "namba au ujumbe haukubaliki"
        else -> "mtandao umekataa (angalia salio la SMS)"
    }

    /** Matokeo ya kipande kimoja cha jaribio. code = null: kimekwenda. Hurudisha false kama meseji haifuatiliwi hapa. */
    @Synchronized fun result(c: Context, k: String, att: Int, code: Int?): Boolean {
        val o = row(c, k) ?: return false
        if (o.att != att || o.st != "go") return true
        val now = System.currentTimeMillis()
        if (code == null) {
            if (o.ok + 1 < o.n) { set(c, k) { put("ok", o.ok + 1) }; return true }
            setType(c, k, Telephony.Sms.MESSAGE_TYPE_SENT, if (att > 1) now else 0L)
            sp(c).edit().putInt("streak", 0).putLong("pause", 0L).apply(); note(c, 0)
            if (o.qid == null) del(c, k) else set(c, k) { put("st", "done"); put("rep", "sent"); put("sentAt", now) }
            return true
        }
        val why = reason(code)
        val last = code in HOPELESS || (o.exp in 1..now) || now - o.first > 7 * DAY || (o.qid == null && !on(c))
        setType(c, k, Telephony.Sms.MESSAGE_TYPE_FAILED, 0L)
        if (last) { if (o.qid == null) del(c, k) else set(c, k) { put("st", "done"); put("rep", "failed"); put("why", why) } }
        else set(c, k) { put("st", "wait"); put("next", now + delay(o.att, now - o.first)); put("why", why); if (o.qid != null) put("rep", "retry") }
        if (code !in HOPELESS && sp(c).getString("lastNum", "") != o.num) {
            val s = sp(c).getInt("streak", 0) + 1
            sp(c).edit().putInt("streak", s).putString("lastNum", o.num).putLong("pause", if (s >= 3) now + 10 * MIN else 0L).apply()
            if (s >= 3) note(c, rows(c, "st='wait'").size, why)
        }
        schedule(c); return true
    }

    private fun delay(att: Int, age: Long) = if (age > DAY) 60 * MIN else when (att) { 1 -> 2 * MIN; 2 -> 5 * MIN; 3 -> 10 * MIN; 4 -> 20 * MIN; else -> 30 * MIN }

    fun paused(c: Context) = sp(c).getLong("pause", 0L) > System.currentTimeMillis()
    /** Wakati laini ina tatizo, ikifika muda wa kujaribu hutumwa moja tu ya kupima. */
    private fun probing(c: Context) = sp(c).getInt("streak", 0) >= 3
    @Synchronized private fun log(c: Context): List<Long> { val t = System.currentTimeMillis(); return (sp(c).getString("auto", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.filter { it in (t - WINDOW)..t } }
    fun canAuto(c: Context) = log(c).size < MAX_AUTO
    @Synchronized fun auto(c: Context) { sp(c).edit().putString("auto", (log(c) + System.currentTimeMillis()).joinToString(",")).apply() }

    /** Hujaribu tena zilizofikia muda wake (chache kwa mara moja). */
    @Synchronized fun run(c: Context, max: Int = 3, force: Boolean = false) {
        if (force) sp(c).edit().putLong("pause", 0L).apply()
        if (!paused(c)) {
            var left = if (probing(c)) 1 else max
            for (o in rows(c, "st='wait' AND next<=?", System.currentTimeMillis().toString())) {
                if (left <= 0 || !canAuto(c)) break
                if (o.exp in 1..System.currentTimeMillis()) { if (o.qid == null) del(c, o.k) else set(c, o.k) { put("st", "done"); put("rep", "failed"); put("why", "muda wake umepita") }; continue }
                if (!alive(c, o.k)) { drop(c, o.k); continue } // imefutwa au kutumwa upya na mtu
                left--; auto(c)
                SmsSender.again(c, o)
            }
        }
        schedule(c)
    }

    /** Mtu amebonyeza "tuma tena": jaribu sasa hivi. */
    fun now(c: Context, k: String): Boolean {
        val o = row(c, k) ?: return false
        if (o.st != "wait" || !alive(c, k)) return false
        SmsSender.again(c, o); return true
    }
    /** Acha kujaribu meseji hii. */
    @Synchronized fun drop(c: Context, k: String) { val o = row(c, k) ?: return; if (o.qid == null) del(c, k) else set(c, k) { put("st", "done"); put("rep", "failed"); put("why", "imesitishwa kwenye simu") } }
    fun forget(c: Context, k: String) = del(c, k)

    /** Muda wa jaribio lijalo kwa kila meseji inayosubiri. */
    fun waiting(c: Context): Map<String, Long> = try { val p = sp(c).getLong("pause", 0L); rows(c, "st='wait'").associate { it.k to maxOf(it.next, p) } } catch (_: Exception) { emptyMap() }

    // ---------- Seva (SMS za kampuni) ----------
    fun reports(c: Context) = rows(c, "rep IS NOT NULL")
    fun reported(c: Context, o: Row) { if (o.rep == "retry") db(c).execSQL("UPDATE o SET rep=NULL WHERE k=? AND rep='retry'", arrayOf<Any>(o.k)) else del(c, o.k) }

    /** Simu ikizimwa katikati ya kutuma, matokeo hayaji: zilizotumwa kabla ya simu kuwashwa zirudishwe kwenye foleni. */
    fun boot(c: Context) {
        val up = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
        try { db(c).execSQL("UPDATE o SET st='wait',next=?,why='simu ilizimwa' WHERE st='go' AND sentAt<?", arrayOf<Any>(System.currentTimeMillis() + MIN, up)) } catch (_: Exception) { }
        schedule(c)
    }

    private fun alive(c: Context, k: String): Boolean {
        PrivateStore.idFrom(k)?.let { return PrivateStore.exists(c, it) }
        if (!k.startsWith("content:")) return true
        return try { c.contentResolver.query(Uri.parse(k), arrayOf(Telephony.Sms.TYPE), null, null, null)?.use { it.moveToFirst() && it.getInt(0) != Telephony.Sms.MESSAGE_TYPE_SENT } ?: false } catch (_: Exception) { true }
    }
    fun setType(c: Context, k: String, type: Int, date: Long = 0L) {
        PrivateStore.idFrom(k)?.let { PrivateStore.setType(c, it, type); return }
        if (!k.startsWith("content:")) return
        try { c.contentResolver.update(Uri.parse(k), ContentValues().apply { put(Telephony.Sms.TYPE, type); if (date > 0) put(Telephony.Sms.DATE, date) }, null, null) } catch (_: Exception) { }
    }

    fun schedule(c: Context) {
        try {
            val am = c.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(c, 23, Intent(c, RetryReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val t = rows(c, "st='wait'").firstOrNull()?.next
            if (t == null) { am.cancel(pi); return }
            val full = if (canAuto(c)) 0L else (log(c).minOrNull() ?: 0L) + WINDOW
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(t, sp(c).getLong("pause", 0L), full, System.currentTimeMillis() + 5_000), pi)
        } catch (_: Exception) { }
    }

    private fun note(c: Context, n: Int, why: String = "") {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (n <= 0) { nm.cancel(1702); return }
            if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(android.app.NotificationChannel("retry", "Meseji zilizoshindikana", NotificationManager.IMPORTANCE_DEFAULT))
            val t = "Sababu: $why. Zitajaribiwa tena zenyewe."
            nm.notify(1702, NotificationCompat.Builder(c, "retry").setSmallIcon(R.drawable.ic_message).setContentTitle("Meseji $n hazijatumwa").setContentText(t)
                .setStyle(NotificationCompat.BigTextStyle().bigText(t)).setOnlyAlertOnce(true).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 24, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        } catch (_: Exception) { }
    }
}

class RetryReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = goAsync(); val a = c.applicationContext
        Thread { try { Retry.run(a) } catch (_: Exception) { } finally { p.finish() } }.start()
    }
}
