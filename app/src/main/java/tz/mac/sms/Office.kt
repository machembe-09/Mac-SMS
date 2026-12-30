package tz.mac.sms

import android.content.Context
import org.json.JSONArray

/**
 * Makundi ya orodha kuu: Binafsi, Wateja, Wasambazaji na Wafanyakazi (waliosajiliwa Mac-Employers). Mazungumzo ni ya wateja ikiwa namba ni ya mteja wa Mac POS
 * au iliwahi kutumiwa SMS ya kampuni; ni ya wasambazaji ikiwa namba iko kwenye Wasambazaji wa Mac POS. Uamuzi wako mwenyewe (Hamisha) hushinda yote.
 */
object Office {
    private const val EVERY = 10 * 60_000L
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("office_prefs", Context.MODE_PRIVATE)
    private fun set(c: Context, k: String): Set<String> = sp(c).getStringSet(k, emptySet()) ?: emptySet()

    var tab: Int = -1
    fun tab(c: Context): Int { if (tab < 0) tab = sp(c).getInt("tab", 0); return tab }
    fun setTab(c: Context, t: Int) { tab = t; sp(c).edit().putInt("tab", t).apply() }

    const val PERSONAL = 0; const val CUSTOMERS = 1; const val SUPPLIERS = 2; const val STAFF = 3

    /** Hukagua kwa mkupuo: seti zinasomwa mara moja kwa orodha nzima. Mfanyakazi hutangulia msambazaji, naye hutangulia mteja. */
    fun checker(c: Context): (String) -> Int {
        val nums = set(c, "nums"); val yes = set(c, "in"); val no = set(c, "out"); val sup = set(c, "sup"); val pos = suppliers(c)
        val emp = set(c, "emp"); val team = staff(c)
        return { address ->
            val k = Prefs.normalize(address)
            when {
                address.contains(",") -> PERSONAL // mazungumzo ya watu wengi
                k in no -> PERSONAL
                k in emp -> STAFF
                k in sup -> SUPPLIERS
                k in yes -> CUSTOMERS
                k in team -> STAFF
                k in pos -> SUPPLIERS
                k in nums || Callers.find(c, address) != null -> CUSTOMERS
                else -> PERSONAL
            }
        }
    }

    /** Mtumiaji amehamisha mwenyewe: namba hukaa kwenye kundi moja tu. */
    fun move(c: Context, addresses: Collection<String>, group: Int) {
        val ks = addresses.filter { !it.contains(",") }.map { Prefs.normalize(it) }.toSet()
        val e = sp(c).edit()
        listOf("out", "in", "sup", "emp").forEachIndexed { g, key -> e.putStringSet(key, if (g == group) set(c, key) + ks else set(c, key) - ks) }
        e.apply()
    }

    /** Wasambazaji wa Mac POS: namba (tarakimu 9) na jina. */
    @Volatile private var sup: Map<String, String>? = null
    fun suppliers(c: Context): Map<String, String> = sup ?: (try {
        val o = org.json.JSONObject(sp(c).getString("suppliers", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }).also { sup = it }

    private fun syncSuppliers(c: Context): Boolean {
        val r = Relay.api(c, "GET", "/rest/v1/records?collection=eq.suppliers&deleted=is.false&select=data&limit=2000", null)
        if (r.first !in 200..299) return false
        val a = JSONArray(r.second); val m = HashMap<String, String>()
        for (i in 0 until a.length()) {
            val d = a.getJSONObject(i).optJSONObject("data") ?: continue
            val k = Callers.key(d.optString("ph")); if (k.length == 9) m[k] = d.optString("n").trim()
        }
        if (m == suppliers(c)) return false
        sp(c).edit().putString("suppliers", org.json.JSONObject(m as Map<*, *>).toString()).apply(); sup = m
        return true
    }

    /** Wafanyakazi wa Mac-Employers: namba (tarakimu 9) na jina. */
    @Volatile private var team: Map<String, String>? = null
    fun staff(c: Context): Map<String, String> = team ?: (try {
        val o = org.json.JSONObject(sp(c).getString("staff", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }).also { team = it }

    private fun syncStaff(c: Context): Boolean {
        val r = Relay.api(c, "POST", "/rest/v1/rpc/sms_staff", "{}")
        if (r.first !in 200..299) return false
        val a = JSONArray(r.second); val m = HashMap<String, String>()
        for (i in 0 until a.length()) {
            val d = a.getJSONObject(i)
            val k = Callers.key(d.optString("ph")); if (k.length == 9) m[k] = d.optString("n").trim()
        }
        val old = staff(c)
        sp(c).edit().putString("staff", org.json.JSONObject(m as Map<*, *>).toString()).apply(); team = m
        return m != old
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
        if (now - sp(c).getLong("at", 0) !in 0 until EVERY || !sp(c).contains("staff")) try {
            val r = Relay.api(c, "GET", "/rest/v1/sms_queue?select=to_num&order=created_at.desc&limit=1000", null)
            if (r.first in 200..299) {
                val a = JSONArray(r.second)
                if (add(c, (0 until a.length()).map { a.getJSONObject(it).optString("to_num") })) ch = true
                sp(c).edit().putLong("at", now).apply()
            }
            if (syncSuppliers(c)) ch = true
            if (syncStaff(c)) ch = true
        } catch (_: Exception) { }
        return ch
    }
}
