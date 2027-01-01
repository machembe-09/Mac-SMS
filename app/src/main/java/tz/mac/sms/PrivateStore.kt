package tz.mac.sms

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.Telephony
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Hifadhi ya ujumbe wa Private NDANI ya Mac - SMS (siyo kwenye hifadhi ya SMS ya simu),
 * ili app nyingine za SMS zisiuone. Namba moja inaweza kuwa na mazungumzo ya kawaida
 * (hifadhi ya simu) na ya Private (hapa) bila kuingiliana.
 */
object PrivateStore {

    /** Jibu ndani ya muda huu baada ya wewe kutuma ujumbe wa KAWAIDA → linabaki la kawaida. */
    const val NORMAL_REPLY_WINDOW_MS = 5 * 60 * 1000L
    private const val KEY_MIGRATED = "private_store_migrated"

    private class Db(c: Context) : SQLiteOpenHelper(c, "private.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE messages(
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                address TEXT NOT NULL, norm TEXT NOT NULL, body TEXT NOT NULL,
                date INTEGER NOT NULL, type INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0,
                status INTEGER NOT NULL DEFAULT -1, sub_id INTEGER NOT NULL DEFAULT -1)""")
            db.execSQL("CREATE INDEX idx_norm_date ON messages(norm, date)")
        }
        override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase =
        (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    // ---------- Wasikilizaji (skrini za Private zijisasishe) ----------
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun changed() { listeners.forEach { try { it() } catch (_: Exception) { } } }

    // ---------- Kusoma ----------
    fun threads(c: Context): List<Conversation> {
        val out = ArrayList<Conversation>()
        val names = SmsRepository.contactMap(c)
        db(c).rawQuery(
            """SELECT m.norm, m.address, m.body, m.date,
                 (SELECT COUNT(*) FROM messages u WHERE u.norm = m.norm AND u.read = 0 AND u.type = 1)
               FROM messages m
               WHERE m._id = (SELECT _id FROM messages x WHERE x.norm = m.norm ORDER BY date DESC, _id DESC LIMIT 1)
               ORDER BY m.date DESC""", null
        ).use { cur ->
            while (cur.moveToNext()) {
                val norm = cur.getString(0); val address = cur.getString(1)
                val name = if (address.any { it.isLetter() }) address
                    else names[norm] ?: SmsRepository.contactName(c, address)
                out.add(Conversation(threadKey(norm), address, name, cur.getString(2), cur.getLong(3), cur.getInt(4)))
            }
        }
        return out
    }

    /** Kitambulisho cha mazungumzo ya Private (hasi, ili kisigongane na vya simu). */
    fun threadKey(norm: String): Long = -1L - (norm.hashCode().toLong() and 0x7fffffffL)

    fun messages(c: Context, address: String, limit: Int = Int.MAX_VALUE): List<Message> {
        val list = ArrayList<Message>()
        db(c).query("messages", arrayOf("_id", "body", "date", "type", "sub_id", "status"),
            "norm = ?", arrayOf(Prefs.normalize(address)), null, null, "date DESC, _id DESC",
            if (limit == Int.MAX_VALUE) null else limit.toString()
        ).use { cur ->
            while (cur.moveToNext()) list.add(Message(cur.getLong(0), cur.getString(1), cur.getLong(2),
                cur.getInt(3), cur.getInt(4), cur.getInt(5)))
        }
        list.reverse()
        return list
    }

    fun hasMessages(c: Context, address: String): Boolean =
        db(c).rawQuery("SELECT 1 FROM messages WHERE norm = ? LIMIT 1", arrayOf(Prefs.normalize(address)))
            .use { it.moveToFirst() }

    /** Ujumbe uleule (kwa kizuizi cha ujumbe unaojirudia). */
    fun isDuplicate(c: Context, address: String, body: String, windowMs: Long): Boolean {
        if (windowMs <= 0) return false
        val since = System.currentTimeMillis() - windowMs
        val norm = Prefs.normalize(address)
        val text = body.trim().replace(Regex("\\s+"), " ").lowercase()
        db(c).query("messages", arrayOf("body"), "norm = ? AND type = 1 AND date > ?",
            arrayOf(norm, since.toString()), null, null, null).use { cur ->
            while (cur.moveToNext()) {
                if (cur.getString(0).trim().replace(Regex("\\s+"), " ").lowercase() == text) return true
            }
        }
        return false
    }

    // ---------- Kuandika ----------
    fun insert(c: Context, address: String, body: String, date: Long, type: Int,
               read: Boolean, status: Int = -1, subId: Int = -1): Long {
        val id = db(c).insert("messages", null, ContentValues().apply {
            put("address", address); put("norm", Prefs.normalize(address)); put("body", body)
            put("date", date); put("type", type); put("read", if (read) 1 else 0)
            put("status", status); put("sub_id", subId)
        })
        changed()
        return id
    }

    fun exists(c: Context, id: Long): Boolean =
        db(c).rawQuery("SELECT 1 FROM messages WHERE _id = ? AND type <> 2", arrayOf(id.toString())).use { it.moveToFirst() }

    fun setType(c: Context, id: Long, type: Int) {
        db(c).update("messages", ContentValues().apply { put("type", type) }, "_id = ?", arrayOf(id.toString()))
        changed()
    }

    fun setStatus(c: Context, id: Long, status: Int) {
        db(c).update("messages", ContentValues().apply { put("status", status) }, "_id = ?", arrayOf(id.toString()))
        changed()
    }

    fun markRead(c: Context, address: String) {
        val n = db(c).update("messages", ContentValues().apply { put("read", 1) },
            "norm = ? AND read = 0", arrayOf(Prefs.normalize(address)))
        if (n > 0) changed()
    }

    fun delete(c: Context, id: Long) {
        db(c).delete("messages", "_id = ?", arrayOf(id.toString())); changed()
    }

    fun deleteNumber(c: Context, address: String) {
        db(c).delete("messages", "norm = ?", arrayOf(Prefs.normalize(address))); changed()
    }

    fun clearAll(c: Context) { db(c).delete("messages", null, null); changed() }

    // ---------- Kuamua ujumbe unaoingia uende wapi ----------
    /**
     * Ujumbe kutoka namba ya Private unaenda Private, ISIPOKUWA kama ndani ya dakika 5 zilizopita
     * ulimtumia ujumbe wa KAWAIDA (yaani anakujibu kwenye mazungumzo ya kawaida).
     */
    fun incomingGoesToPrivate(c: Context, address: String): Boolean {
        if (!Prefs.isPrivate(c, address)) return false
        val since = System.currentTimeMillis() - NORMAL_REPLY_WINDOW_MS
        val last9 = Prefs.normalize(address)
        return try {
            c.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
                "${Telephony.Sms.TYPE} IN (2,4,5,6) AND ${Telephony.Sms.DATE} > ? AND ${Telephony.Sms.ADDRESS} LIKE ?",
                arrayOf(since.toString(), "%$last9"), null
            )?.use { !it.moveToFirst() } ?: true
        } catch (_: Exception) { true }
    }

    // ---------- Kuhamisha ujumbe ----------
    /** Huhamisha ujumbe WOTE wa namba hii kutoka hifadhi ya simu kwenda Private. */
    fun moveToPrivate(c: Context, address: String): Boolean {
        if (!SmsRepository.isDefaultSmsApp(c)) return false
        val last9 = Prefs.normalize(address)
        val ids = ArrayList<Long>()
        val database = db(c)
        try {
            c.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
                    Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.STATUS, Telephony.Sms.SUBSCRIPTION_ID),
                "${Telephony.Sms.ADDRESS} LIKE ?", arrayOf("%$last9"), "${Telephony.Sms.DATE} ASC"
            )?.use { cur ->
                database.beginTransaction()
                try {
                    while (cur.moveToNext()) {
                        val addr = cur.getString(1) ?: continue
                        if (Prefs.normalize(addr) != last9) continue
                        // Ukihamishwa mara ya pili usijirudie
                        if (database.rawQuery("SELECT 1 FROM messages WHERE norm = ? AND date = ? AND type = ? AND body = ? LIMIT 1",
                                arrayOf(last9, cur.getLong(3).toString(), cur.getInt(4).toString(), cur.getString(2) ?: "")).use { it.moveToFirst() }) { ids.add(cur.getLong(0)); continue }
                        database.insert("messages", null, ContentValues().apply {
                            put("address", addr); put("norm", last9); put("body", cur.getString(2) ?: "")
                            put("date", cur.getLong(3)); put("type", cur.getInt(4)); put("read", cur.getInt(5))
                            put("status", if (cur.isNull(6)) -1 else cur.getInt(6))
                            put("sub_id", if (cur.isNull(7)) -1 else cur.getInt(7))
                        })
                        ids.add(cur.getLong(0))
                    }
                    database.setTransactionSuccessful()
                } finally { database.endTransaction() }
            }
        } catch (_: Exception) { return false }
        SmsRepository.deleteMessages(c, ids)
        changed()
        return true
    }

    /**
     * Huhamisha ujumbe wa Private wa namba hii kurudi kwenye hifadhi ya simu (ujumbe wa kawaida).
     * Nakala ya Private hufutwa PALE TU simu ikithibitisha kwamba imeandika ujumbe huo. Hurudisha idadi iliyobaki Private.
     */
    fun moveToNormal(c: Context, address: String): Int {
        val all = messages(c, address)
        if (!SmsRepository.isDefaultSmsApp(c)) return all.size
        // Mazungumzo yasiyo na namba halisi hayaruhusiwi na simu; laini iliyoondolewa hukataliwa: jaribu tena bila laini
        val done = ArrayList<Long>()
        all.forEach { m -> if (toPhone(c, address, m, true) || toPhone(c, address, m, false)) done.add(m.id) }
        val database = db(c)
        database.beginTransaction()
        try {
            done.forEach { database.delete("messages", "_id = ?", arrayOf(it.toString())) }
            database.setTransactionSuccessful()
        } finally { database.endTransaction() }
        changed()
        return all.size - done.size
    }

    private fun toPhone(c: Context, address: String, m: Message, withSim: Boolean): Boolean {
        if (withSim && m.subId < 0) return false
        return try {
            // Ujumbe uliokuwa unatumwa unarudi kama ulioshindikana, usibaki "unatumwa" milele
            val type = if (m.type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || m.type == Telephony.Sms.MESSAGE_TYPE_QUEUED) Telephony.Sms.MESSAGE_TYPE_FAILED else m.type
            val u = c.contentResolver.insert(Telephony.Sms.CONTENT_URI, ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address); put(Telephony.Sms.BODY, m.body)
                put(Telephony.Sms.DATE, m.date); put(Telephony.Sms.TYPE, type)
                put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1)
                if (m.status != -1) put(Telephony.Sms.STATUS, m.status)
                if (withSim) put(Telephony.Sms.SUBSCRIPTION_ID, m.subId)
            }) ?: return false
            // Uri peke yake haitoshi: hakikisha ujumbe unasomeka kweli
            c.contentResolver.query(u, arrayOf(Telephony.Sms._ID), null, null, null)?.use { it.moveToFirst() } ?: false
        } catch (_: Exception) { false }
    }

    /** Ongeza namba kwenye Private na kuhamisha ujumbe wake wa zamani. */
    fun makePrivate(c: Context, address: String) {
        Prefs.addPrivate(c, address)
        moveToPrivate(c, address)
    }

    /** Ondoa namba kwenye Private; ujumbe wake wa Private unarudi kuwa wa kawaida. */
    fun makeNormal(c: Context, address: String): Boolean {
        if (!SmsRepository.isDefaultSmsApp(c)) return false
        // Ujumbe mpya uanze kuingia kwenye mazungumzo ya kawaida hata kama wa zamani umekataliwa
        Prefs.removePrivate(c, address)
        return moveToNormal(c, address) == 0
    }

    /** Mara moja tu: ujumbe wa zamani wa namba zote za Private unahamia hifadhi hii. */
    fun migrateIfNeeded(c: Context) {
        val sp = c.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE)
        if (sp.getBoolean(KEY_MIGRATED, false)) return
        if (!SmsRepository.isDefaultSmsApp(c)) return // itajaribu tena app ikifunguliwa
        var ok = true
        Prefs.privateNumbers(c).forEach { norm -> if (!moveToPrivate(c, norm)) ok = false }
        if (ok) sp.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    fun migrated(c: Context) =
        c.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE).getBoolean(KEY_MIGRATED, false)

    /** Kitambulisho cha ujumbe wa Private kinachobebwa na ripoti ya kutuma/kufika. */
    fun uriFor(id: Long): String = "private:$id"
    fun idFrom(uri: String): Long? = if (uri.startsWith("private:")) uri.removePrefix("private:").toLongOrNull() else null
}
