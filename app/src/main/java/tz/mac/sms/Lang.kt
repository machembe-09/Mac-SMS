package tz.mac.sms

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Lugha ya app: "en" (English, ya msingi), "sw" (Kiswahili) au "system" (fuata simu).
 * Skrini zinabadilishwa na AppCompat; arifa zinatumia [localized] ili nazo zifuate lugha uliyochagua.
 */
object Lang {
    const val KEY = "app_language"

    fun tag(c: Context): String =
        c.applicationContext.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE)
            .getString(KEY, "en") ?: "en"

    /** Huweka lugha kwa app nzima (inahifadhiwa na Android hata app ikifungwa). */
    fun apply(c: Context) {
        val t = tag(c)
        val wanted = if (t == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(t)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != wanted.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(wanted)
        }
    }

    fun set(c: Context, newTag: String) {
        c.applicationContext.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY, newTag).apply()
        apply(c)
    }

    /** Context yenye lugha uliyochagua (kwa arifa na kazi za nyuma ambazo si skrini). */
    fun localized(c: Context): Context {
        val t = tag(c)
        if (t == "system") return c
        val conf = Configuration(c.resources.configuration)
        conf.setLocale(Locale.forLanguageTag(t))
        return c.createConfigurationContext(conf)
    }
}
