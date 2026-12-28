package tz.mac.sms

import android.content.Context
import org.json.JSONArray

/**
 * Kundi la "Ofisi (Wateja)" kwenye orodha kuu. Mazungumzo ni ya ofisi ikiwa namba ni ya mteja wa Mac POS,
 * au iliwahi kutumiwa SMS ya kampuni. Uamuzi wako mwenyewe (Hamisha) hushinda yote.
 */
object Office {
    private const val EVERY = 10 * 60_000L
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("office_prefs", Context.MODE_PRIVATE)
    private fun set(c: Context, k: String): Set<String> = sp(c).getStringSet(k, emptySet()) ?: emptySet()

    var tab: Int = -1
    fun tab(c: Context): Int { if (tab < 0) tab = sp(c).getInt("tab", 0); return tab }
    fun setTab(c: Context, t: Int) { tab = t; sp(c).edit().putInt("tab", t).apply() }

    /** Hukagua kwa mkupuo: seti zinasomwa mara moja kwa orodha nzima. */
    fun checker(c: Context): (String) -> Boolean {
        val nums = set(c, "nums"); val yes = set(c, "in"); val no = set(c, "out")
        return { address ->
            val k = Prefs.normalize(address)
            when {
                address.contains(",") -> false // mazungumzo ya watu wengi
                k in no -> false
                k in yes || k in nums -> true
                else -> Callers.find(c, address) != null
            }
        }
    }

    /** Mtumiaji amehamisha mwenyewe. */
    fun move(c: Context, address: String, office: Boolean) {
        val k = Prefs.normalize(address)
        val yes = HashSet(set(c, "in")); val no = HashSet(set(c, "out"))
        if (office) { yes.add(k); no.remove(k) } else { no.add(k); yes.remove(k) }
        sp(c).edit().putStringSet("in", yes).putStringSet("out", no).apply()
    }

    /** SMS ya kampuni inatumwa kwa namba hizi. Hurudisha true kama kuna mpya. */
    @Synchronized fun add(c: Context, numbers: Collection<String>): Boolean {
        val s = HashSet(set(c, "nums")); var ch = false
        numbers.forEach { val k = Prefs.normalize(it); if (k.length == 9 && s.add(k)) ch = true }
        if (ch) sp(c).edit().putStringSet("nums", s).apply()
        return ch
    }

    /** Huleta wateja wa Mac POS na namba zilizotumiwa SMS za kampuni. true = orodha ijengwe upya. */
    fun sync(c: Context): Boolean {
        if (Relay.user(c).isBlank() || Relay.pass(c).isBlank()) return false
        var ch = try { Callers.sync(c) } catch (_: Exception) { false }
        val now = System.currentTimeMillis()
        if (now - sp(c).getLong("at", 0) !in 0 until EVERY) try {
            val r = Relay.api(c, "GET", "/rest/v1/sms_queue?select=to_num&order=created_at.desc&limit=1000", null)
            if (r.first in 200..299) {
                val a = JSONArray(r.second)
                if (add(c, (0 until a.length()).map { a.getJSONObject(it).optString("to_num") })) ch = true
                sp(c).edit().putLong("at", now).apply()
            }
        } catch (_: Exception) { }
        return ch
    }
}
