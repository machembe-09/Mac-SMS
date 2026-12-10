package tz.mac.sms

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.TextView

/** Hutumia ukubwa na mtindo wa maandishi uliochaguliwa kwenye Mipangilio. */
object Style {
    private val cache = HashMap<String, Typeface>()

    fun typeface(c: Context, bold: Boolean = false): Typeface {
        val family = Prefs.fontFamily(c)
        val key = "$family/$bold"
        return cache.getOrPut(key) {
            Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    /** baseSp = ukubwa wa kawaida wa maandishi hayo (mf. 15 kwa ujumbe). */
    fun apply(tv: TextView, baseSp: Float, bold: Boolean = false) {
        val c = tv.context
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp * Prefs.textScale(c))
        tv.typeface = typeface(c, bold)
    }
}
