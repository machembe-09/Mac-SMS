package tz.mac.sms

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Wateja wa Mac-POS kwa ajili ya Mac-Call: jina na deni la anayepiga.
 * Orodha huhifadhiwa ndani ya app hii tu, ili jina lionekane papo hapo hata bila mtandao.
 */
object Callers {
    data class C(val name: String, val debt: Long, val since: String)

    private const val FILE = "callers.json"
    private const val EVERY = 3 * 60_000L
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("callers_prefs", Context.MODE_PRIVATE)
    fun enabled(c: Context) = sp(c).getBoolean("on", true)
    fun setOn(c: Context, v: Boolean) { sp(c).edit().putBoolean("on", v).apply(); if (!v) clear(c) else at(c, 0) }
    /** Inafanya kazi ikiwa imewashwa na umeingia kwenye akaunti ya Mac-POS. */
    fun on(c: Context) = enabled(c) && Relay.user(c).isNotBlank() && Relay.pass(c).isNotBlank()
    fun lastAt(c: Context) = sp(c).getLong("at", 0)
    private fun at(c: Context, t: Long) = sp(c).edit().putLong("at", t).apply()

    fun key(n: String?): String = (n ?: "").filter { it.isDigit() }.takeLast(9)

    @Volatile private var map: Map<String, C>? = null
    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)
    fun parse(txt: String): Map<String, C> {
        val a = JSONArray(txt); val m = HashMap<String, C>(a.length() * 2)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i); val k = key(o.optString("ph"))
            if (k.length == 9 && o.optString("n").isNotBlank())
                m[k] = C(o.getString("n").trim(), Math.round(o.optDouble("debt", 0.0)), if (o.isNull("since")) "" else o.optString("since"))
        }
        return m
    }
    private fun all(c: Context): Map<String, C> = map ?: (try { parse(file(c).readText()) } catch (_: Exception) { emptyMap() }).also { map = it }
    fun count(c: Context) = all(c).size
    fun find(c: Context, number: String?): C? = if (!enabled(c)) null else key(number).takeIf { it.length == 9 }?.let { all(c)[it] }
    private fun clear(c: Context) { map = emptyMap(); try { file(c).delete() } catch (_: Exception) { }; at(c, 0) }

    /** Husasisha orodha nzima; huitwa mara kwa mara lakini hupakua kila baada ya dakika 3 tu. */
    @Synchronized fun sync(c: Context, force: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        if (!on(c) || (!force && now - lastAt(c) in 0 until EVERY)) return false
        val r = Relay.api(c, "POST", "/rest/v1/rpc/caller_list", "{}")
        if (r.first !in 200..299) return false
        val m = parse(r.second)
        val t = File(file(c).path + ".tmp"); t.writeText(r.second)
        if (!t.renameTo(file(c))) { file(c).writeText(r.second); t.delete() }
        map = m; at(c, now)
        return true
    }

    /** Deni la sasa hivi la namba moja (simu inapoita). Hurudisha null kama mtandao umeshindwa. */
    fun fresh(c: Context, number: String): C? {
        val k = key(number); if (!on(c) || k.length != 9) return null
        return try {
            val r = Relay.api(c, "POST", "/rest/v1/rpc/caller_list", JSONObject().put("p", k).toString())
            if (r.first !in 200..299) null else parse(r.second)[k]?.also { v -> map = HashMap(all(c)).apply { put(k, v) } }
        } catch (_: Exception) { null }
    }
}
