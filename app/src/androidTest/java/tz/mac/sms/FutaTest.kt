package tz.mac.sms

import android.content.ContentValues
import android.provider.Telephony
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/** Hali halisi za kufuta na kutoa Private. Hatua ya 1 huandika; kati yake mtihani hubadilisha laini (sub_id) kuwa iliyoondolewa. */
@RunWith(AndroidJUnit4::class)
class FutaTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private fun say(s: String) { Log.i("MTIHANI", s) }
    private fun put(a: String, b: String, sub: Int?, type: Int = 1) = c.contentResolver.insert(Telephony.Sms.CONTENT_URI, ContentValues().apply {
        put("address", a); put("body", b); put("date", System.currentTimeMillis()); put("type", type); put("read", 1); if (sub != null) put("sub_id", sub) })
    private fun n(a: String) = c.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), "address = ?", arrayOf(a), null)?.use { it.count } ?: -1
    private fun listed(a: String) = SmsRepository.getThreads(c, Filter.NORMAL).any { it.address.filter { x -> x.isDigit() } == a }

    @Test fun a_weka() {
        say("default=" + SmsRepository.isDefaultSmsApp(c))
        for (i in 1..3) { put("0711000001", "kawaida $i", null, if (i == 2) 2 else 1); put("0711000002", "laini $i", null) }
        say("weka: " + n("0711000001") + " " + n("0711000002") + " orodha=" + listed("0711000001") + listed("0711000002"))
        // Private: ujumbe wa laini iliyoondolewa (99) na wa kawaida
        Prefs.addPrivate(c, "0711000003")
        for (i in 1..3) PrivateStore.insert(c, "0711000003", "siri $i", System.currentTimeMillis() + i, if (i == 2) 2 else 1, true, subId = if (i == 3) -1 else 99)
        c.getSharedPreferences(Prefs.FILE_NAME, 0).edit().putBoolean("private_store_migrated", true).apply()
    }
    @Test fun b_futa() {
        for (a in listOf("0711000001", "0711000002")) {
            val t = SmsRepository.threadIdFor(c, a)
            val r = SmsRepository.deleteThread(c, t)
            say("futa $a: jibu=$r zilizobaki=${n(a)} orodha=${listed(a)}")
        }
        put("0711000002", "mpya", null); say("ujumbe mpya unarudi: orodha=" + listed("0711000002"))
    }
    @Test fun c_toa() {
        PrivateStore.makeNormal(c, "0711000003")
        say("toa: kawaida=${n("0711000003")} private=${PrivateStore.messages(c, "0711000003").size} orodha=${listed("0711000003")} nambaPrivate=${Prefs.isPrivate(c, "0711000003")}")
        PrivateStore.makePrivate(c, "0711000003")
        say("rudisha private: kawaida=${n("0711000003")} private=${PrivateStore.messages(c, "0711000003").size}")
    }
}
