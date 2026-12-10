package tz.mac.sms

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/** Mtindo mmoja wa maandishi: wa simu ("sans-serif") au uliowekwa ndani ya app ("res:lato"). */
data class FontChoice(val key: String, val label: String)

/** Hutumia ukubwa na mtindo wa maandishi uliochaguliwa (Mapambo → Maandishi). */
object Style {
    private val cache = HashMap<String, Typeface>()

    /** Mitindo ya simu yenyewe (ipo kwenye kila Android). */
    private val SYSTEM_FONTS = listOf(
        FontChoice("sans-serif", "Kawaida"),
        FontChoice("sans-serif-medium", "Nene kidogo"),
        FontChoice("sans-serif-light", "Nyembamba"),
        FontChoice("sans-serif-condensed", "Iliyobanwa"),
        FontChoice("serif", "Serif"),
        FontChoice("monospace", "Monospace"),
        FontChoice("casual", "Casual"),
        FontChoice("cursive", "Cursive"),
    )

    /** Mitindo ya Google Fonts (inapakuliwa na GitHub wakati wa kujenga app; inaonekana ikiwa imepakuliwa). */
    private val BUNDLED_FONTS = listOf(
        "merienda" to "Merienda", "lato" to "Lato", "poppins" to "Poppins", "montserrat" to "Montserrat",
        "nunito" to "Nunito", "lexend" to "Lexend", "manrope" to "Manrope", "rubik" to "Rubik",
        "josefin_sans" to "Josefin Sans", "comfortaa" to "Comfortaa", "oxanium" to "Oxanium",
        "mali" to "Mali", "cinzel" to "Cinzel", "lobster" to "Lobster", "pacifico" to "Pacifico",
        "satisfy" to "Satisfy", "dancing_script" to "Dancing Script", "caveat" to "Caveat",
    )

    @SuppressLint("DiscouragedApi")
    private fun fontRes(c: Context, name: String): Int =
        c.resources.getIdentifier(name, "font", c.packageName)

    /** Mitindo yote inayopatikana kwenye toleo hili la app. */
    fun available(c: Context): List<FontChoice> =
        SYSTEM_FONTS + BUNDLED_FONTS.filter { fontRes(c, it.first) != 0 }
            .map { FontChoice("res:" + it.first, it.second) }

    fun typefaceFor(c: Context, key: String, bold: Boolean = false): Typeface {
        val ck = "$key/$bold"
        return cache.getOrPut(ck) {
            val base: Typeface? = if (key.startsWith("res:")) {
                val id = fontRes(c, key.removePrefix("res:"))
                if (id != 0) try { ResourcesCompat.getFont(c, id) } catch (_: Exception) { null } else null
            } else Typeface.create(key, Typeface.NORMAL)
            Typeface.create(base ?: Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    fun typeface(c: Context, bold: Boolean = false): Typeface = typefaceFor(c, Prefs.fontFamily(c), bold)

    /** baseSp = ukubwa wa kawaida wa maandishi hayo (mf. 15 kwa ujumbe). */
    fun apply(tv: TextView, baseSp: Float, bold: Boolean = false) {
        val c = tv.context
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp * Prefs.textScale(c))
        tv.typeface = typeface(c, bold)
    }
}
