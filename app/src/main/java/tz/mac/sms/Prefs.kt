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
    private const val KEY_THEME = "theme"              // -1 mfumo, 1 mwanga, 2 giza
    private const val KEY_SIM = "default_sim"          // subscriptionId, -1 = ya kwanza
    private const val KEY_PRIVATE = "private_numbers"
    private const val KEY_PASS_HASH = "pass_hash"
    private const val KEY_PASS_SALT = "pass_salt"
    private const val KEY_FAILS = "pass_fails"
    private const val KEY_LOCKED_UNTIL = "pass_locked_until"

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- Mandhari (hali ya giza) ----------
    fun themeMode(c: Context): Int = sp(c).getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun setThemeMode(c: Context, mode: Int) {
        sp(c).edit().putInt(KEY_THEME, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    // ---------- SIM ----------
    fun defaultSim(c: Context): Int = sp(c).getInt(KEY_SIM, -1)
    fun setDefaultSim(c: Context, subId: Int) = sp(c).edit().putInt(KEY_SIM, subId).apply()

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

/** Hufuatilia kama Private iko wazi. Hujifunga baada ya dakika 2 bila kutumika, au ukirudi skrini kuu. */
object PrivateLock {
    private const val TIMEOUT_MS = 2 * 60 * 1000L
    private var unlockedAt = 0L

    fun unlock() { unlockedAt = SystemClock.elapsedRealtime() }
    fun lock() { unlockedAt = 0L }
    fun isUnlocked(): Boolean =
        unlockedAt != 0L && SystemClock.elapsedRealtime() - unlockedAt < TIMEOUT_MS

    /** Huongeza muda kila unapotumia skrini za Private. */
    fun touch() { if (isUnlocked()) unlock() }
}
