package tz.mac.sms

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Base64
import androidx.appcompat.app.AppCompatDelegate
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Mipangilio ya app: mandhari, SIM, namba za Private na nenosiri. */
object Prefs {
    private const val FILE = "mac_sms_prefs"
    const val FILE_NAME = "mac_sms_prefs"
    // Funguo za skrini ya Mipangilio (res/xml/settings.xml)
    const val KEY_THEME = "theme_mode"                 // "-1" mfumo, "1" mwanga, "2" giza
    const val KEY_SIM = "default_sim_id"               // subscriptionId, "-1" = ya kwanza
    const val KEY_DELIVERY = "delivery_reports"
    const val KEY_TEXT_SCALE = "text_scale"            // asilimia 80..160
    const val KEY_FONT = "font_family"
    const val KEY_ENTER_SENDS = "enter_sends"
    const val KEY_SHOW_COUNTER = "show_counter"
    const val KEY_SIGNATURE = "signature"
    const val KEY_NOTIF_ON = "notif_enabled"
    const val KEY_NOTIF_PREVIEW = "notif_preview"
    const val KEY_PRIVATE_ICON = "private_icon"
    const val KEY_PRIVATE_TITLE = "private_title"
    const val KEY_PRIVATE_TIMEOUT = "private_timeout"  // sekunde
    const val KEY_PRIVATE_BIOMETRIC = "private_biometric"
    private const val KEY_PRIVATE = "private_numbers"
    private const val KEY_PASS_HASH = "pass_hash"
    private const val KEY_PASS_SALT = "pass_salt"
    private const val KEY_FAILS = "pass_fails"
    private const val KEY_LOCKED_UNTIL = "pass_locked_until"

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- Mandhari (hali ya giza) ----------
    fun themeMode(c: Context): Int =
        sp(c).getString(KEY_THEME, null)?.toIntOrNull() ?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

    fun setThemeMode(c: Context, mode: Int) {
        sp(c).edit().putString(KEY_THEME, mode.toString()).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    // ---------- SIM ----------
    fun defaultSim(c: Context): Int = sp(c).getString(KEY_SIM, null)?.toIntOrNull() ?: -1
    fun setDefaultSim(c: Context, subId: Int) = sp(c).edit().putString(KEY_SIM, subId.toString()).apply()

    // ---------- Ujumbe ----------
    fun deliveryReports(c: Context) = sp(c).getBoolean(KEY_DELIVERY, false)
    fun enterSends(c: Context) = sp(c).getBoolean(KEY_ENTER_SENDS, false)
    fun showCounter(c: Context) = sp(c).getBoolean(KEY_SHOW_COUNTER, true)
    fun signature(c: Context): String = sp(c).getString(KEY_SIGNATURE, "")?.trim() ?: ""

    // ---------- Maandishi ----------
    fun textScale(c: Context): Float = sp(c).getInt(KEY_TEXT_SCALE, 100).coerceIn(70, 200) / 100f
    fun fontFamily(c: Context): String = sp(c).getString(KEY_FONT, "sans-serif") ?: "sans-serif"

    // ---------- Arifa ----------
    fun notificationsOn(c: Context) = sp(c).getBoolean(KEY_NOTIF_ON, true)
    fun notificationPreview(c: Context) = sp(c).getBoolean(KEY_NOTIF_PREVIEW, true)
    fun privateIcon(c: Context): String = sp(c).getString(KEY_PRIVATE_ICON, "bell") ?: "bell"
    fun privateTitle(c: Context): String =
        sp(c).getString(KEY_PRIVATE_TITLE, null)?.trim()?.takeIf { it.isNotEmpty() } ?: "New notification"
    fun privateBiometric(c: Context) = sp(c).getBoolean(KEY_PRIVATE_BIOMETRIC, true)
    // ---------- Ujumbe unaojirudia ----------
    const val KEY_DEDUPE = "dedupe_window"          // sekunde; "0" = zima
    private const val KEY_DEDUPE_COUNT = "dedupe_blocked"
    fun dedupeWindowMs(c: Context): Long =
        (sp(c).getString(KEY_DEDUPE, "86400")?.toLongOrNull() ?: 86400L) * 1000L
    fun dedupeBlocked(c: Context) = sp(c).getInt(KEY_DEDUPE_COUNT, 0)
    fun addDedupeBlocked(c: Context, n: Int = 1) =
        sp(c).edit().putInt(KEY_DEDUPE_COUNT, dedupeBlocked(c) + n).apply()

    fun privateTimeoutMs(c: Context): Long =
        (sp(c).getString(KEY_PRIVATE_TIMEOUT, "120")?.toLongOrNull() ?: 120L) * 1000L

    // ---------- Namba za Private ----------
    /** Tarakimu 9 za mwisho: 0712345678, +255712345678 na 255712345678 zinakuwa namba moja. */
    fun normalize(address: String): String {
        val digits = address.filter { it.isDigit() }
        return if (digits.length >= 9) digits.takeLast(9) else address.trim().lowercase()
    }

    fun privateNumbers(c: Context): Set<String> = sp(c).getStringSet(KEY_PRIVATE, emptySet()) ?: emptySet()

    fun isPrivate(c: Context, address: String): Boolean = privateNumbers(c).contains(normalize(address))

    fun addPrivate(c: Context, address: String) {
        val set = privateNumbers(c).toMutableSet().apply { add(normalize(address)) }
        sp(c).edit().putStringSet(KEY_PRIVATE, set).apply()
    }

    fun removePrivate(c: Context, address: String) {
        val set = privateNumbers(c).toMutableSet().apply { remove(normalize(address)) }
        sp(c).edit().putStringSet(KEY_PRIVATE, set).apply()
    }

    fun clearPrivate(c: Context) {
        sp(c).edit().remove(KEY_PRIVATE).remove(KEY_PASS_HASH).remove(KEY_PASS_SALT)
            .remove(KEY_FAILS).remove(KEY_LOCKED_UNTIL).apply()
    }

    // ---------- Namba zilizozuiwa (block) ----------
    private const val KEY_BLOCKED = "blocked_numbers"
    private const val KEY_BLOCKED_COUNT = "blocked_count"

    fun blockedNumbers(c: Context): Set<String> = sp(c).getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet()

    fun isBlocked(c: Context, address: String): Boolean =
        address.isNotBlank() && blockedNumbers(c).contains(normalize(address))

    fun addBlocked(c: Context, address: String) {
        if (address.isBlank()) return
        val set = blockedNumbers(c).toMutableSet().apply { add(normalize(address)) }
        sp(c).edit().putStringSet(KEY_BLOCKED, set).apply()
    }

    fun removeBlocked(c: Context, address: String) {
        val set = blockedNumbers(c).toMutableSet().apply { remove(normalize(address)) }
        sp(c).edit().putStringSet(KEY_BLOCKED, set).apply()
    }

    /** Idadi ya ujumbe uliozuiwa (kwa taarifa tu). */
    fun blockedCount(c: Context) = sp(c).getInt(KEY_BLOCKED_COUNT, 0)
    fun addBlockedCount(c: Context) = sp(c).edit().putInt(KEY_BLOCKED_COUNT, blockedCount(c) + 1).apply()

    // ---------- Nenosiri ----------
    fun hasPassword(c: Context): Boolean = sp(c).contains(KEY_PASS_HASH)

    fun setPassword(c: Context, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp(c).edit()
            .putString(KEY_PASS_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PASS_HASH, Base64.encodeToString(hash(password, salt), Base64.NO_WRAP))
            .putInt(KEY_FAILS, 0)
            .apply()
    }

    fun checkPassword(c: Context, password: String): Boolean {
        val salt = Base64.decode(sp(c).getString(KEY_PASS_SALT, "") ?: "", Base64.NO_WRAP)
        val stored = Base64.decode(sp(c).getString(KEY_PASS_HASH, "") ?: "", Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(stored, hash(password, salt))
        if (ok) {
            sp(c).edit().putInt(KEY_FAILS, 0).apply()
        } else {
            val fails = sp(c).getInt(KEY_FAILS, 0) + 1
            val e = sp(c).edit().putInt(KEY_FAILS, fails)
            // Baada ya makosa 5, subiri sekunde 30 (inaongezeka kila mara)
            if (fails >= 5) e.putLong(KEY_LOCKED_UNTIL, System.currentTimeMillis() + 30_000L * (fails - 4))
            e.apply()
        }
        return ok
    }

    /** Sekunde zilizobaki kabla ya kujaribu tena (0 = unaweza kujaribu). */
    fun waitSeconds(c: Context): Long {
        val until = sp(c).getLong(KEY_LOCKED_UNTIL, 0L)
        val left = until - System.currentTimeMillis()
        return if (left > 0) (left + 999) / 1000 else 0
    }

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 20_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
    }
}

/** Hufuatilia kama Private iko wazi. Hujifunga baada ya muda uliochagua bila kutumika, au ukirudi skrini kuu. */
object PrivateLock {
    /** Muda wa kujifunga; hubadilishwa kwenye Mipangilio. */
    var timeoutMs = 2 * 60 * 1000L
    private var unlockedAt = 0L

    fun unlock() { unlockedAt = SystemClock.elapsedRealtime() }
    fun lock() { unlockedAt = 0L }
    fun isUnlocked(): Boolean =
        unlockedAt != 0L && SystemClock.elapsedRealtime() - unlockedAt < timeoutMs

    /** Huongeza muda kila unapotumia skrini za Private. */
    fun touch() { if (isUnlocked()) unlock() }
}
