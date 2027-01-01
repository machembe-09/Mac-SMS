package tz.mac.sms

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** SMS za kampuni: hupokea ujumbe kutoka Machembe POS (foleni ya seva) na kuutuma kwa SIM ya simu hii. */
object Relay {
    private const val SBU = "https://tajxjovqsagjxdxrdjrm.supabase.co"
    private const val SBK = "sb_publishable_2g_gKeXCe6QpETo6jmi4Uw_ti7vnrTO"
    private const val EM = "@machembe.app"
    private const val FILE = "relay_prefs"

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun on(c: Context) = sp(c).getBoolean("on", false)
    fun user(c: Context) = sp(c).getString("user", "") ?: ""
    fun pass(c: Context) = sp(c).getString("pass", "") ?: ""
    fun sent(c: Context) = sp(c).getInt("sent", 0)
    fun status(c: Context) = sp(c).getString("status", "Haijaanza") ?: ""
    fun save(c: Context, on: Boolean, user: String, pass: String) {
        if (user.trim().lowercase() != user(c) || pass != pass(c)) token = null // akaunti imebadilika: ingia upya
        sp(c).edit().putBoolean("on", on).putString("user", user.trim().lowercase()).putString("pass", pass).apply()
    }
    fun setStatus(c: Context, s: String) =
        sp(c).edit().putString("status", s + " (" + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + ")").apply()
    private fun addSent(c: Context) = sp(c).edit().putInt("sent", sent(c) + 1).apply()

    private var token: String? = null
    private const val Q = "/rest/v1/sms_queue?status=eq.pending&order=created_at.asc&limit=20&select=id,to_num,body,exp"
    private fun fmt() = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    private fun iso(ms: Long): String = fmt().format(java.util.Date(ms)) + "Z"
    private fun ms(s: String): Long = try { fmt().parse(s.take(19))?.time ?: 0L } catch (_: Exception) { 0L }

    private fun http(method: String, path: String, body: String?, auth: Boolean, prefer: String? = null): Pair<Int, String> {
        val h = URL(SBU + path).openConnection() as HttpURLConnection
        h.requestMethod = method
        h.connectTimeout = 15000; h.readTimeout = 20000
        h.setRequestProperty("apikey", SBK)
        h.setRequestProperty("Content-Type", "application/json")
        if (auth && token != null) h.setRequestProperty("Authorization", "Bearer $token")
        if (prefer != null) h.setRequestProperty("Prefer", prefer)
        if (body != null) { h.doOutput = true; h.outputStream.use { it.write(body.toByteArray()) } }
        val code = h.responseCode
        val txt = (if (code in 200..299) h.inputStream else h.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return code to txt
    }

    private fun login(c: Context): Boolean {
        val b = JSONObject().put("email", user(c) + EM).put("password", pass(c)).toString()
        val (code, t) = http("POST", "/auth/v1/token?grant_type=password", b, false)
        if (code !in 200..299) { token = null; return false }
        token = JSONObject(t).optString("access_token").ifEmpty { null }
        return token != null
    }

    /** Ombi kwa seva likiwa umeingia (huingia upya likikataliwa). 0 = imeshindwa kuingia. */
    fun api(c: Context, method: String, path: String, body: String?, prefer: String? = null): Pair<Int, String> {
        if (token == null && !login(c)) return 0 to ""
        var r = http(method, path, body, true, prefer)
        if (r.first == 401) { token = null; if (!login(c)) return 0 to ""; r = http(method, path, body, true, prefer) }
        return r
    }

    /** Hupakia faili (mf. rekodi ya simu) kwenye hifadhi ya Supabase. Hurudisha HTTP code (0 = imeshindwa kuingia). */
    fun upload(c: Context, obj: String, mime: String, len: Long, open: () -> java.io.InputStream?): Int {
        if (token == null && !login(c)) return 0
        for (k in 0..1) {
            val code = try {
                val h = URL("$SBU/storage/v1/object/$obj").openConnection() as HttpURLConnection
                h.requestMethod = "POST"; h.connectTimeout = 15000; h.readTimeout = 120000
                h.setRequestProperty("apikey", SBK); h.setRequestProperty("Authorization", "Bearer $token")
                h.setRequestProperty("Content-Type", mime); h.setRequestProperty("x-upsert", "false")
                h.doOutput = true; h.setFixedLengthStreamingMode(len)
                val src = open() ?: return -1
                src.use { i -> h.outputStream.use { o -> i.copyTo(o, 64 * 1024) } }
                val rc = h.responseCode
                val t = (if (rc in 200..299) h.inputStream else h.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                // Faili tayari lipo (lilipakiwa awali): hesabu kama limefanikiwa
                if (rc !in 200..299 && (t.contains("Duplicate", true) || t.contains("already exists", true))) 409 else rc
            } catch (_: Exception) { -2 }
            // Tokeni imeisha: ingia upya, jaribu mara moja tena
            if ((code == 401 || code == 403 || code == 400) && k == 0) { token = null; if (!login(c)) return 0; continue }
            return code
        }
        return -2
    }

    /** Huduma iwake kama SMS za kampuni au Mac Ofisi imewashwa. */
    fun active(c: Context) = on(c) || OfficeLog.on(c)

    /** Duru moja: huchukua ujumbe unaosubiri na kuutuma. Hurudisha idadi iliyotumwa. */
    fun poll(c: Context): Int {
        if (token == null && !login(c)) { setStatus(c, "Imeshindwa kuingia: angalia username/password"); return 0 }
        // Laini ikiwa haitumi (salio au mtandao), nyingine zibaki kwenye seva hadi irudi
        if (Retry.paused(c)) { setStatus(c, "Laini haitumi kwa sasa (angalia salio na mtandao). Itajaribu tena yenyewe"); return 0 }
        if (!Retry.canAuto(c)) { setStatus(c, "Inasubiri kidogo: zimetumwa nyingi ndani ya nusu saa"); return 0 }
        var r = http("GET", Q, null, true)
        if (r.first == 401) { token = null; if (!login(c)) { setStatus(c, "Imeshindwa kuingia"); return 0 }
            r = http("GET", Q, null, true) }
        if (r.first !in 200..299) { setStatus(c, "Seva: HTTP ${r.first}"); return 0 }
        val arr = JSONArray(r.second)
        if (arr.length() == 0) { setStatus(c, "Inasubiri ujumbe"); return 0 }
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.SEND_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!ok) { setStatus(c, "Hakuna ruhusa ya kutuma SMS"); return 0 }
        var n = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i); val id = o.getString("id")
            if (Retry.paused(c) || !Retry.canAuto(c)) break
            val exp = if (o.isNull("exp")) 0L else ms(o.getString("exp"))
            // Dai ujumbe (ili usitumwe mara mbili)
            val cl = http("PATCH", "/rest/v1/sms_queue?id=eq.$id&status=eq.pending", """{"status":"sending"}""", true, "return=representation")
            if (cl.first !in 200..299 || JSONArray(cl.second).length() == 0) continue
            try {
                Office.add(c, listOf(o.getString("to_num"))) // iingie kwenye kundi la Ofisi kabla haijaonekana
                if (exp in 1..System.currentTimeMillis()) throw Exception("muda wake umepita")
                // "sent" inaandikwa kwenye seva baada ya mtandao kuthibitisha (report), si hapa
                Retry.auto(c)
                SmsSender.send(c, o.getString("to_num"), o.getString("body"), null, qid = id, exp = exp); n++
            } catch (e: Exception) {
                http("PATCH", "/rest/v1/sms_queue?id=eq.$id",
                    JSONObject().put("status", "failed").put("err", (e.message ?: "kosa").take(200)).toString(), true)
            }
            Thread.sleep(1500)
        }
        setStatus(c, "Imetuma $n ujumbe")
        return n
    }

    /** Mwambie seva matokeo ya kweli ya kila SMS: imekwenda, inajaribiwa tena, au imeshindikana kabisa. */
    fun report(c: Context) {
        for (o in Retry.reports(c)) {
            val b = JSONObject()
            when (o.rep) {
                "sent" -> b.put("status", "sent").put("err", JSONObject.NULL).put("sent_at", iso(o.sentAt))
                "retry" -> b.put("err", ("Inajaribiwa tena: " + (o.why ?: "")).take(200))
                else -> b.put("status", "failed").put("err", (o.why ?: "imeshindikana").take(200))
            }
            val r = api(c, "PATCH", "/rest/v1/sms_queue?id=eq.${o.qid}", b.toString())
            if (r.first !in 200..299) return
            if (o.rep == "sent") addSent(c)
            Retry.reported(c, o)
        }
    }
}
