package tz.mac.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mac Ofisi: hutuma kumbukumbu za SMS na simu za simu hii kwenye seva, ili Mkurugenzi azione kwenye app ya Mac Ofisi.
 * Huanza tangu ilipowashwa (haitumi historia ya zamani). SMS za Private hazitumwi.
 */
object OfficeLog {
    private const val FILE = "office_prefs"
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun on(c: Context) = sp(c).getBoolean("on", false)
    fun sent(c: Context) = sp(c).getInt("sent", 0)
    fun status(c: Context) = sp(c).getString("status", "Imezimwa") ?: ""
    private fun setStatus(c: Context, s: String) =
        sp(c).edit().putString("status", s + " (" + java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()) + ")").apply()

    private fun can(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    /** Kuwasha: kumbukumbu zilizopo zinarukwa; zinazokuja baada ya hapa ndizo zinatumwa. */
    fun setOn(c: Context, v: Boolean) {
        val e = sp(c).edit().putBoolean("on", v)
        if (v && !on(c)) {
            e.putLong("sms", maxId(c, Telephony.Sms.CONTENT_URI, Manifest.permission.READ_SMS))
            e.putLong("call", maxId(c, CallLog.Calls.CONTENT_URI, Manifest.permission.READ_CALL_LOG))
        }
        e.apply(); setStatus(c, if (v) "Inaanza..." else "Imezimwa")
    }

    private fun maxId(c: Context, u: Uri, perm: String): Long {
        if (!can(c, perm)) return -1L
        return try {
            c.contentResolver.query(u, arrayOf("_id"), null, null, "_id DESC")?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
        } catch (_: Exception) { -1L }
    }

    private fun dev(c: Context): String {
        sp(c).getString("dev", null)?.let { return it }
        val a = (Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID) ?: "")
            .filter { it.isLetterOrDigit() }.take(12).ifEmpty { java.util.UUID.randomUUID().toString().replace("-", "").take(12) }
        sp(c).edit().putString("dev", a).apply(); return a
    }

    private val names = HashMap<String, String>()
    private fun nameOf(c: Context, num: String): String {
        if (num.isBlank() || !can(c, Manifest.permission.READ_CONTACTS)) return ""
        return names.getOrPut(num) {
            try {
                c.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)),
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) ?: "" else "" } ?: ""
            } catch (_: Exception) { "" }
        }
    }

    private fun iso(ms: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))

    /** Duru moja: hutuma kumbukumbu mpya. Inaitwa na RelayService kila sekunde 15. */
    fun sync(c: Context) {
        if (!on(c)) return
        val d = dev(c)
        val rows = JSONArray()
        var smsLast = sp(c).getLong("sms", -1L)
        var callLast = sp(c).getLong("call", -1L)

        if (can(c, Manifest.permission.READ_SMS)) {
            if (smsLast < 0) smsLast = maxId(c, Telephony.Sms.CONTENT_URI, Manifest.permission.READ_SMS)
            else c.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("_id", "type", "address", "body", "date"),
                "_id > ?", arrayOf(smsLast.toString()), "_id ASC")?.use { q ->
                val fresh = System.currentTimeMillis() - 5 * 60_000
                var n = 0
                while (q.moveToNext() && n < 100) {
                    val id = q.getLong(0); val type = q.getInt(1); val date = q.getLong(4)
                    // Ujumbe unaotumwa bado: subiri usome hali yake ya mwisho
                    if ((type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED) && date > fresh) break
                    val dir = when (type) { Telephony.Sms.MESSAGE_TYPE_INBOX -> "in"; Telephony.Sms.MESSAGE_TYPE_SENT -> "out"; else -> null }
                    if (dir != null) {
                        val num = q.getString(2) ?: ""
                        rows.put(JSONObject().put("id", "s-$d-$id").put("kind", "sms").put("dir", dir).put("num", num.take(40))
                            .put("name", nameOf(c, num).take(120)).put("body", clean(q.getString(3) ?: "").take(5000)).put("dur", 0).put("at", iso(date)))
                        n++
                    }
                    smsLast = id
                }
            }
        }
        if (can(c, Manifest.permission.READ_CALL_LOG)) {
            if (callLast < 0) callLast = maxId(c, CallLog.Calls.CONTENT_URI, Manifest.permission.READ_CALL_LOG)
            else c.contentResolver.query(CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.TYPE, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DURATION, CallLog.Calls.DATE),
                "_id > ?", arrayOf(callLast.toString()), "_id ASC")?.use { q ->
                var n = 0
                while (q.moveToNext() && n < 100) {
                    val id = q.getLong(0)
                    val dir = when (q.getInt(1)) {
                        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> "in"
                        CallLog.Calls.OUTGOING_TYPE -> "out"
                        CallLog.Calls.MISSED_TYPE, CallLog.Calls.VOICEMAIL_TYPE -> "missed"
                        CallLog.Calls.REJECTED_TYPE -> "rejected"
                        CallLog.Calls.BLOCKED_TYPE -> "blocked"
                        else -> null
                    }
                    if (dir != null) {
                        val num = q.getString(2) ?: ""
                        val nm = (q.getString(3) ?: "").ifBlank { nameOf(c, num) }
                        rows.put(JSONObject().put("id", "c-$d-$id").put("kind", "call").put("dir", dir).put("num", num.take(40))
                            .put("name", nm.take(120)).put("body", "").put("dur", q.getLong(4).coerceIn(0, 86400)).put("at", iso(q.getLong(5))))
                        n++
                    }
                    callLast = id
                }
            }
        }

        var bad = 0
        if (rows.length() > 0) {
            val pre = "resolution=ignore-duplicates,return=minimal"
            val r = Relay.api(c, "POST", "/rest/v1/office_log", rows.toString(), pre)
            if (r.first == 400) {
                // Kumbukumbu moja ikikataliwa, isizuie nyingine zote: tuma moja moja, iliyokataliwa irukwe
                for (k in 0 until rows.length()) {
                    val x = Relay.api(c, "POST", "/rest/v1/office_log", JSONArray().put(rows.getJSONObject(k)).toString(), pre)
                    if (x.first == 400) bad++ else if (x.first !in 200..299) { heartbeat(c, d); setStatus(c, "Seva: HTTP ${x.first}"); return }
                }
            } else if (r.first !in 200..299) { heartbeat(c, d); setStatus(c, if (r.first == 401 || r.first == 0) "Imeshindwa kuingia" else "Seva: HTTP ${r.first}"); return }
            sp(c).edit().putInt("sent", sent(c) + rows.length() - bad).apply()
        }
        sp(c).edit().putLong("sms", smsLast).putLong("call", callLast).apply()

        heartbeat(c, d)
        val recMsg = try { boxSync(c, d) } catch (_: Exception) { null }
        try { recSync(c, d) } catch (_: Exception) { }
        setStatus(c, if (!can(c, Manifest.permission.READ_CALL_LOG)) "Inatuma SMS tu (ruhusa ya simu haijatolewa)" else if (recMsg != null) recMsg else if (bad > 0) "Imeruka $bad zilizokataliwa na seva" else if (rows.length() > 0) "Imetuma ${rows.length()}" else "Inaendelea")
    }

    /** Rekodi zinazosubiri ndani ya Mac-Call: hutumwa kwenye seva, kisha hufutwa kwenye simu papo hapo. Hurudisha ujumbe wa tatizo, au null. */
    private fun boxSync(c: Context, d: String): String? {
        val base = Uri.parse("content://tz.mac.call.rec/list")
        class R(val name: String, val at: Long, val dur: Long, val size: Long)
        val l = ArrayList<R>()
        c.contentResolver.query(base, null, null, null, null)?.use { q ->
            while (q.moveToNext()) l.add(R(q.getString(0), q.getLong(1), q.getLong(2), q.getLong(3)))
        }
        var big = 0; var n = 0
        for (r in l) {
            if (n >= 3) break
            if (r.size !in 1..(45L * 1024 * 1024)) { big++; continue }
            val u = Uri.parse("content://tz.mac.call.rec").buildUpon().appendPath(r.name).build()
            // Tayari iko seva (ilitumwa lakini haikufutwa): futa tu
            val done = Relay.api(c, "POST", "/rest/v1/rpc/office_rec_done", JSONObject().put("p_names", JSONArray().put(r.name)).toString())
            if (done.first !in 200..299) return "Rekodi: seva HTTP ${done.first}"
            if (JSONArray(done.second).length() == 0) {
                val obj = "$d/${r.at}-${r.at / 1000}.m4a"
                val code = Relay.upload(c, "office-rec/$obj", "audio/mp4", r.size) { c.contentResolver.openInputStream(u) }
                if (code !in 200..299 && code != 409) return "Rekodi: imeshindwa kupakia (HTTP $code)"
                val row = JSONObject().put("id", "r-$d-${r.at}").put("name", r.name.take(160)).put("at", iso(r.at))
                    .put("dur", (r.dur / 1000).coerceIn(0, 86400)).put("size", r.size).put("path", obj)
                val x = Relay.api(c, "POST", "/rest/v1/office_rec", JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
                if (x.first !in 200..299) return "Rekodi: seva HTTP ${x.first}"
            }
            c.contentResolver.delete(u, null, null); n++
        }
        return if (big > 0) "Rekodi $big ni ndefu mno kutumwa" else null
    }

    /** Rekodi za simu za Mac-Call (folda Recordings/Mac-Call): hupakiwa kwenye seva, moja moja. */
    private fun recSync(c: Context, d: String) {
        val perm = if (android.os.Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO" else Manifest.permission.READ_EXTERNAL_STORAGE
        if (!can(c, perm)) return
        val col = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        var last = sp(c).getLong("rec", -1L)
        val sel = "${android.provider.MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        if (last < 0) {
            last = c.contentResolver.query(col, arrayOf("_id"), sel, arrayOf("%Mac-Call%"), "_id DESC")?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
            sp(c).edit().putLong("rec", last).apply(); return
        }
        c.contentResolver.query(col, arrayOf("_id", "_display_name", "date_added", "duration", "_size"),
            "$sel AND _id > ? AND is_pending = 0", arrayOf("%Mac-Call%", last.toString()), "_id ASC")?.use { q ->
            var n = 0
            while (q.moveToNext() && n < 2) {
                val id = q.getLong(0); val name = q.getString(1) ?: ""; val at = q.getLong(2) * 1000; val dur = q.getLong(3); val size = q.getLong(4)
                if (size in 1..(45L * 1024 * 1024)) {
                    val obj = "$d/$id-${at / 1000}.m4a"
                    val u = android.content.ContentUris.withAppendedId(col, id)
                    val code = Relay.upload(c, "office-rec/$obj", "audio/mp4", size) { c.contentResolver.openInputStream(u) }
                    if (code !in 200..299 && code != 409) { setStatus(c, "Rekodi: imeshindwa kupakia (HTTP $code)"); return }
                    val row = JSONObject().put("id", "r-$d-$id").put("name", name.take(160)).put("at", iso(at))
                        .put("dur", (dur / 1000).coerceIn(0, 86400)).put("size", size).put("path", obj)
                    val r = Relay.api(c, "POST", "/rest/v1/office_rec", JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
                    if (r.first !in 200..299) { setStatus(c, "Rekodi: seva HTTP ${r.first}"); return }
                    n++
                }
                last = id; sp(c).edit().putLong("rec", last).apply()
            }
            // Mwambie Mac-Call ikague seva na kufuta rekodi zilizokwisha pakiwa
            if (n > 0) try { c.sendBroadcast(android.content.Intent("tz.mac.call.REC_SYNC").setPackage("tz.mac.call")) } catch (_: Exception) { }
        }
    }

    /** Herufi ambazo seva haizikubali (mf. \u0000) zinaondolewa. */
    private fun clean(t: String) = t.replace("\u0000", "")

    /** Mapigo ya moyo: Mkurugenzi aone simu ya ofisi ilionekana lini mara ya mwisho */
    private fun heartbeat(c: Context, d: String) {
        val info = JSONObject().put("model", android.os.Build.MODEL).put("sms", can(c, Manifest.permission.READ_SMS))
            .put("calls", can(c, Manifest.permission.READ_CALL_LOG))
        Relay.api(c, "POST", "/rest/v1/office_device?on_conflict=id",
            JSONObject().put("id", d).put("seen", iso(System.currentTimeMillis())).put("info", info).toString(), "resolution=merge-duplicates,return=minimal")
    }
}
