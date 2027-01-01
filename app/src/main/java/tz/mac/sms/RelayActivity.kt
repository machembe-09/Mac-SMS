package tz.mac.sms

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** Skrini ya "SMS za kampuni": ingia kwa akaunti ya mkurugenzi na uwashe kupokea SMS kutoka Machembe POS. */
class RelayActivity : AppCompatActivity() {
    private lateinit var st: TextView
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { st.text = (if (getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) "Betri: imeruhusiwa isizimwe ✓\n" else "Betri: bado inaweza kuzimwa na simu (bonyeza kitufe cha betri chini)\n") + "SMS za kampuni: " + Relay.status(this@RelayActivity) + "\nZilizotumwa: " + Relay.sent(this@RelayActivity) + Retry.waiting(this@RelayActivity).size.let { if (it > 0) "\nZinasubiri kujaribiwa tena: $it" else "" } + "\n\nMac Ofisi: " + OfficeLog.status(this@RelayActivity) + "\nKumbukumbu zilizotumwa: " + OfficeLog.sent(this@RelayActivity) + "\n\nWateja wa Mac-POS kwa Mac-Call: " + Callers.count(this@RelayActivity) + (Callers.lastAt(this@RelayActivity).takeIf { it > 0 }?.let { " (" + java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(java.util.Date(it)) + ")" } ?: ""); h.postDelayed(this, 2000) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "SMS za kampuni"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        Look.styleBars(this)
        val p = (20 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }
        fun tv(t: String, sz: Float = 15f) = TextView(this).apply { text = t; textSize = sz; setPadding(0, p / 3, 0, p / 3) }
        col.addView(tv("Simu hii itatuma SMS zote ambazo wafanyakazi wanatuma kupitia Machembe POS, kwa kutumia SIM ya simu hii.\n\nIngia kwa akaunti ya mkurugenzi ya Machembe POS (username na password ile ile ya kwenye app ya mauzo)."))
        val u = EditText(this).apply { hint = "Username"; setText(Relay.user(this@RelayActivity)); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        val pw = EditText(this).apply { hint = "Password"; setText(Relay.pass(this@RelayActivity)); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        col.addView(u); col.addView(pw)
        val sw = Switch(this).apply { text = "Washa SMS za kampuni"; isChecked = Relay.on(this@RelayActivity); setPadding(0, p, 0, p) }
        col.addView(sw)
        val ofs = Switch(this).apply { text = "Tuma kumbukumbu za SMS na simu za simu hii kwa Mkurugenzi (Mac Ofisi)"; isChecked = OfficeLog.on(this@RelayActivity); setPadding(0, p / 2, 0, p) }
        col.addView(ofs)
        col.addView(tv("Mac Ofisi: SMS zinazoingia na kutoka, na simu zote za simu hii, zinaonekana kwenye app ya Mac Ofisi ya Mkurugenzi. Zinaanza kutumwa tangu ulipowasha. SMS za Private hazitumwi. Wajulishe wanaotumia simu hii.", 13f))
        val cal = Switch(this).apply { text = "Onyesha jina na deni la mteja kwenye Mac-Call simu inapoita"; isChecked = Callers.enabled(this@RelayActivity); setPadding(0, p / 2, 0, p / 2) }
        col.addView(cal)
        col.addView(tv("Inahitaji username na password hapo juu tu. Si lazima kuwasha SMS za kampuni kwenye simu hii; iwake kwenye simu ya ofisi pekee.", 13f))
        val save = Button(this).apply { text = "Hifadhi" }
        col.addView(save)
        st = tv("", 14f); col.addView(st)
        col.addView(tv("Ili isizimwe na simu: bonyeza kitufe hapa chini kisha uchague \"Ruhusu\" / \"Isizuiliwe\" kwa app hii.", 13f))
        val bat = Button(this).apply { text = "Ruhusu isizimwe (betri)" }
        col.addView(bat)
        setContentView(ScrollView(this).apply { addView(col) })

        save.setOnClickListener {
            if ((sw.isChecked || ofs.isChecked) && (u.text.isBlank() || pw.text.isBlank())) {
                Toast.makeText(this, "Weka username na password", Toast.LENGTH_LONG).show(); return@setOnClickListener
            }
            Relay.save(this, sw.isChecked, u.text.toString(), pw.text.toString())
            Callers.setOn(this, cal.isChecked)
            if (Callers.on(this)) {
                RelayWorker.schedule(this)
                val app = applicationContext
                Thread {
                    val ok = try { Callers.sync(app, true) } catch (_: Exception) { false }
                    h.post { Toast.makeText(app, if (ok) "Wateja " + Callers.count(app) + " wa Mac-POS wamepakuliwa" else "Wateja hawajapakuliwa: angalia username, password na mtandao", Toast.LENGTH_LONG).show() }
                }.start()
            }
            val need = ArrayList<String>()
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.SEND_SMS)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.POST_NOTIFICATIONS)
            if (ofs.isChecked) for (q in arrayOf(Manifest.permission.READ_SMS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS,
                    if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO" else Manifest.permission.READ_EXTERNAL_STORAGE))
                if (ContextCompat.checkSelfPermission(this, q) != PackageManager.PERMISSION_GRANTED) need.add(q)
            OfficeLog.setOn(this, ofs.isChecked)
            if (need.isNotEmpty() && (sw.isChecked || ofs.isChecked)) ActivityCompat.requestPermissions(this, need.toTypedArray(), 7)
            try { RelayService.sync(this) } catch (e: Exception) { Toast.makeText(this, "Imeshindwa kuwasha: " + e.message, Toast.LENGTH_LONG).show() }
            Relay.setStatus(this, if (sw.isChecked) "Inaanza..." else "Imezimwa")
            if (!ofs.isChecked) try { RelayService.sync(this) } catch (_: Exception) { }
            Toast.makeText(this, "Imehifadhiwa", Toast.LENGTH_SHORT).show()
        }
        bat.setOnClickListener {
            val pm = getSystemService(android.os.PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(packageName)) try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + packageName))); return@setOnClickListener } catch (_: Exception) { }
            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) { }
        }
    }
    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r); try { RelayService.sync(this) } catch (_: Exception) { }
    }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
