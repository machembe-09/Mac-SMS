package tz.mac.sms

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Menu
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File

/** Mandhari moja: rangi za orodha, mazungumzo na mandharinyuma. */
data class LookTheme(
    val id: String,
    val nameRes: Int,
    val dark: Boolean,
    val listBg: IntArray,      // rangi 1 = rangi moja; 2 = gradient
    val chatBg: IntArray,
    val toolbar: Int,
    val name_: Int,            // jina la mtu kwenye orodha
    val summary: Int,
    val time: Int,
    val avatar: Int,
    val avatarText: Int,
    val fab: Int,
    val inBg: Int, val inText: Int,
    val outBg: Int, val outText: Int,
    val inputBg: Int, val inputText: Int,
    val send: Int
)

/** Rangi zinazotumika sasa (mandhari + rangi ulizobadilisha mwenyewe). */
data class Palette(
    val dark: Boolean,
    val toolbar: Int, val name: Int, val summary: Int, val time: Int,
    val avatar: Int, val avatarText: Int, val fab: Int,
    val inBg: Int, val inText: Int, val outBg: Int, val outText: Int,
    val inputBg: Int, val inputText: Int, val send: Int
)

object Look {
    // ---------- Funguo ----------
    const val KEY_THEME = "look_theme"
    const val KEY_WP_TYPE = "wp_type"          // none | color | gradient | image
    const val KEY_WP_COLOR = "wp_color"
    const val KEY_WP_GRAD = "wp_grad"
    const val KEY_WP_DIM = "wp_dim"
    const val KEY_BUBBLE = "bubble_style"
    const val KEY_AVATAR = "avatar_style"
    const val KEY_AVATAR_MULTI = "avatar_multi"
    const val KEY_SWIPE_LEFT = "swipe_left"
    const val KEY_SWIPE_RIGHT = "swipe_right"

    /** Rangi unazoweza kubadilisha mwenyewe (Mapambo → Rangi). */
    val COLOR_KEYS = listOf(
        "col_toolbar", "col_name", "col_summary", "col_time", "col_avatar", "col_avatar_text", "col_fab",
        "col_in", "col_in_text", "col_out", "col_out_text", "col_input", "col_input_text", "col_send"
    )

    private const val BLUE = 0xFF002F94.toInt()
    private const val BLUE_DARK = 0xFF001B57.toInt()
    private const val GREEN = 0xFF16C955.toInt()
    private const val GREEN_DARK = 0xFF0B7A35.toInt()
    private const val RED = 0xFFD92D20.toInt()
    private const val WHITE = Color.WHITE

    private fun c(hex: String) = Color.parseColor(hex)

    val THEMES: List<LookTheme> = listOf(
        LookTheme("system", R.string.theme_n_system, false, intArrayOf(WHITE), intArrayOf(c("#EEF3FC")), BLUE,
            BLUE_DARK, c("#5B6785"), c("#5B6785"), BLUE, WHITE, GREEN,
            c("#DFE8FA"), BLUE_DARK, BLUE, WHITE, c("#EEF3FC"), BLUE_DARK, GREEN),
        LookTheme("light", R.string.theme_n_light, false, intArrayOf(WHITE), intArrayOf(c("#EEF3FC")), BLUE,
            BLUE_DARK, c("#5B6785"), c("#5B6785"), BLUE, WHITE, GREEN,
            c("#DFE8FA"), BLUE_DARK, BLUE, WHITE, c("#EEF3FC"), BLUE_DARK, GREEN),
        LookTheme("dark", R.string.theme_n_dark, true, intArrayOf(c("#000F33")), intArrayOf(c("#000B26")), BLUE,
            c("#EEF3FC"), c("#A5B3D3"), c("#A5B3D3"), c("#2B5FD0"), WHITE, GREEN,
            c("#12275C"), c("#EEF3FC"), c("#1E4FC2"), WHITE, c("#0A1D4A"), c("#EEF3FC"), GREEN),
        LookTheme("machembe", R.string.theme_n_machembe, true, intArrayOf(BLUE, BLUE_DARK), intArrayOf(BLUE, BLUE_DARK), BLUE,
            WHITE, c("#D3DDF0"), c("#8CEBAE"), GREEN_DARK, WHITE, GREEN,
            WHITE, BLUE_DARK, GREEN, BLUE_DARK, WHITE, BLUE_DARK, GREEN),
        LookTheme("bahari", R.string.theme_n_bahari, true, intArrayOf(c("#0E4C92"), c("#1CA7EC")), intArrayOf(c("#0E4C92"), c("#1CA7EC")), c("#0E4C92"),
            WHITE, c("#E1F2FF"), c("#FFE082"), WHITE, c("#0E4C92"), c("#FF7A59"),
            WHITE, c("#0E2A47"), c("#FF7A59"), WHITE, c("#E8F4FD"), c("#0E2A47"), c("#FF7A59")),
        LookTheme("machweo", R.string.theme_n_machweo, true, intArrayOf(c("#FF7E5F"), c("#6A3093")), intArrayOf(c("#FF7E5F"), c("#6A3093")), c("#6A3093"),
            WHITE, c("#FFE3D6"), c("#FFD166"), c("#FFD166"), c("#6A3093"), c("#FFD166"),
            WHITE, c("#3A1F4D"), c("#6A3093"), WHITE, WHITE, c("#3A1F4D"), c("#6A3093")),
        LookTheme("usiku", R.string.theme_n_usiku, true, intArrayOf(c("#0F0C29"), c("#302B63")), intArrayOf(c("#0F0C29"), c("#302B63")), c("#0F0C29"),
            c("#00E5FF"), c("#E0E0FF"), c("#FFEA00"), c("#FF2E88"), WHITE, c("#FF2E88"),
            c("#24224A"), WHITE, c("#00B8D4"), c("#001A20"), c("#1B1940"), WHITE, c("#FF2E88")),
        LookTheme("msitu", R.string.theme_n_msitu, true, intArrayOf(c("#134E5E"), c("#71B280")), intArrayOf(c("#134E5E"), c("#71B280")), c("#134E5E"),
            WHITE, c("#E4F5E9"), c("#F4D35E"), c("#F4D35E"), c("#134E5E"), c("#F4D35E"),
            WHITE, c("#12343B"), c("#0B3C49"), WHITE, WHITE, c("#12343B"), c("#0B3C49")),
        LookTheme("kifalme", R.string.theme_n_kifalme, true, intArrayOf(BLUE, GREEN_DARK), intArrayOf(BLUE, GREEN_DARK), BLUE,
            WHITE, c("#DDF6E6"), c("#B9F5CC"), WHITE, BLUE, WHITE,
            WHITE, BLUE_DARK, BLUE_DARK, WHITE, WHITE, BLUE_DARK, GREEN),
    )

    /** Rangi za mandharinyuma (Mapambo → Mandharinyuma). */
    val GRADIENTS: List<IntArray> = listOf(
        intArrayOf(BLUE, BLUE_DARK), intArrayOf(BLUE, GREEN_DARK), intArrayOf(c("#0E4C92"), c("#1CA7EC")),
        intArrayOf(c("#FF7E5F"), c("#6A3093")), intArrayOf(c("#0F0C29"), c("#302B63")),
        intArrayOf(c("#134E5E"), c("#71B280")), intArrayOf(c("#F7971E"), c("#FFD200")),
        intArrayOf(c("#EE0979"), c("#FF6A00")), intArrayOf(c("#8E2DE2"), c("#4A00E0")),
        intArrayOf(c("#00C9FF"), c("#92FE9D")), intArrayOf(c("#232526"), c("#414345")),
        intArrayOf(c("#FFDEE9"), c("#B5FFFC")),
    )

    /** Rangi za kuchagua kwa haraka (rangi za Machembe kwanza). */
    val SWATCHES: IntArray = intArrayOf(
        BLUE, GREEN, WHITE, Color.BLACK, BLUE_DARK, GREEN_DARK,
        c("#2E7DD7"), c("#4FC3F7"), c("#00BCD4"), c("#009688"), c("#4CAF50"), c("#8BC34A"),
        c("#CDDC39"), c("#FFEB3B"), c("#FFC107"), c("#FF9800"), RED, c("#E91E63"),
        c("#C2185B"), c("#9C27B0"), c("#673AB7"), c("#3F51B5"), c("#795548"), c("#9E9E9E"),
        c("#607D8B"), c("#37474F"), c("#ECEFF1"), c("#FFCDD2"), c("#C8E6C9"), c("#BBDEFB"),
    )

    private val AVATAR_COLORS = intArrayOf(
        BLUE, GREEN_DARK, c("#3E6FD9"), c("#0E7490"), c("#5B6785"), c("#96590A"), c("#334E9E"), c("#4A63B8")
    )

    // ---------- Akiba (cache) ----------
    /** Huongezeka kila mpangilio unapobadilika; akiba zote hujisasisha. */
    @Volatile var version = 0
        private set
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** Huitwa mara moja app inapoanza (MacSmsApp). */
    fun init(c: Context) {
        if (listener != null) return
        listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        sp(c).registerOnSharedPreferenceChangeListener(listener)
    }

    private var cachedPalette: Palette? = null
    private var cachedKey = ""
    private var wpBitmap: android.graphics.Bitmap? = null
    private var wpStamp = 0L

    // ---------- Kusoma ----------
    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(Prefs.FILE_NAME, Context.MODE_PRIVATE)

    fun themeId(c: Context): String = sp(c).getString(KEY_THEME, "system") ?: "system"

    fun theme(c: Context): LookTheme {
        val id = themeId(c)
        if (id == "system") {
            val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            return THEMES.first { it.id == if (night) "dark" else "light" }
        }
        return THEMES.firstOrNull { it.id == id } ?: THEMES[1]
    }

    private fun col(p: SharedPreferences, key: String, def: Int): Int =
        if (p.contains(key)) p.getInt(key, def) else def

    fun palette(c: Context): Palette {
        val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val key = "$version/$night"
        cachedPalette?.let { if (key == cachedKey) return it }
        return buildPalette(c).also { cachedPalette = it; cachedKey = key }
    }

    private fun buildPalette(c: Context): Palette {
        val t = theme(c)
        val p = sp(c)
        return Palette(
            dark = t.dark,
            toolbar = col(p, "col_toolbar", t.toolbar),
            name = col(p, "col_name", t.name_),
            summary = col(p, "col_summary", t.summary),
            time = col(p, "col_time", t.time),
            avatar = col(p, "col_avatar", t.avatar),
            avatarText = col(p, "col_avatar_text", t.avatarText),
            fab = col(p, "col_fab", t.fab),
            inBg = col(p, "col_in", t.inBg), inText = col(p, "col_in_text", t.inText),
            outBg = col(p, "col_out", t.outBg), outText = col(p, "col_out_text", t.outText),
            inputBg = col(p, "col_input", t.inputBg), inputText = col(p, "col_input_text", t.inputText),
            send = col(p, "col_send", t.send)
        )
    }

    /** Rangi ya awali ya mandhari (bila ulichobadilisha) kwa ufunguo fulani. */
    fun themeDefault(c: Context, key: String): Int {
        val t = theme(c)
        return when (key) {
            "col_toolbar" -> t.toolbar; "col_name" -> t.name_; "col_summary" -> t.summary
            "col_time" -> t.time; "col_avatar" -> t.avatar; "col_avatar_text" -> t.avatarText
            "col_fab" -> t.fab; "col_in" -> t.inBg; "col_in_text" -> t.inText
            "col_out" -> t.outBg; "col_out_text" -> t.outText; "col_input" -> t.inputBg
            "col_input_text" -> t.inputText; "col_send" -> t.send
            else -> Color.GRAY
        }
    }

    fun color(c: Context, key: String): Int = col(sp(c), key, themeDefault(c, key))
    fun setColor(c: Context, key: String, value: Int?) {
        val e = sp(c).edit()
        if (value == null) e.remove(key) else e.putInt(key, value)
        e.apply()
    }

    fun bubbleStyle(c: Context) = sp(c).getInt(KEY_BUBBLE, 0)
    fun avatarStyle(c: Context) = sp(c).getInt(KEY_AVATAR, 0)
    fun avatarMulti(c: Context) = sp(c).getBoolean(KEY_AVATAR_MULTI, false)
    fun swipeLeft(c: Context) = sp(c).getString(KEY_SWIPE_LEFT, "delete") ?: "delete"
    fun swipeRight(c: Context) = sp(c).getString(KEY_SWIPE_RIGHT, "read") ?: "read"

    fun set(c: Context, key: String, value: Any?) {
        val e = sp(c).edit()
        when (value) {
            null -> e.remove(key)
            is Int -> e.putInt(key, value)
            is Boolean -> e.putBoolean(key, value)
            is String -> e.putString(key, value)
        }
        e.apply()
    }

    /** Kuchagua mandhari mpya: rangi ulizobadilisha na mandharinyuma vinarudi vya mandhari hiyo. */
    fun applyTheme(c: Context, id: String) {
        val e = sp(c).edit().putString(KEY_THEME, id)
        COLOR_KEYS.forEach { e.remove(it) }
        e.putString(KEY_WP_TYPE, "none")
        e.apply()
        val t = THEMES.first { it.id == id }
        Prefs.setThemeMode(c, when {
            id == "system" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            t.dark -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_NO
        })
    }

    fun avatarColorFor(c: Context, name: String): Int {
        if (!avatarMulti(c)) return palette(c).avatar
        val i = (name.hashCode() and 0x7fffffff) % AVATAR_COLORS.size
        return AVATAR_COLORS[i]
    }

    // ---------- Mandharinyuma ----------
    fun wallpaperFile(c: Context) = File(c.filesDir, "wallpaper.jpg")

    fun background(c: Context, chat: Boolean): Drawable {
        val p = sp(c)
        when (p.getString(KEY_WP_TYPE, "none")) {
            "color" -> return ColorDrawable(p.getInt(KEY_WP_COLOR, Color.WHITE))
            "gradient" -> {
                val g = GRADIENTS.getOrElse(p.getInt(KEY_WP_GRAD, 0)) { GRADIENTS[0] }
                return gradient(g)
            }
            "image" -> {
                val f = wallpaperFile(c)
                if (f.exists()) {
                    // Picha inasomwa mara moja tu, kisha inatumika kutoka akiba
                    val stamp = f.lastModified()
                    if (wpBitmap == null || wpStamp != stamp) {
                        wpBitmap = try { BitmapFactory.decodeFile(f.absolutePath) } catch (_: Throwable) { null }
                        wpStamp = stamp
                    }
                    wpBitmap?.let { return CenterCropDrawable(it, if (p.getBoolean(KEY_WP_DIM, true)) 0x66 else 0) }
                }
            }
        }
        val t = theme(c)
        return colors(if (chat) t.chatBg else t.listBg)
    }

    fun colors(arr: IntArray): Drawable = if (arr.size >= 2) gradient(arr) else ColorDrawable(arr[0])

    fun gradient(arr: IntArray): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, arr)

    // ---------- Rangi saidizi ----------
    fun isDark(color: Int) = ColorUtils.calculateLuminance(color) < 0.40
    fun onColor(color: Int) = if (isDark(color)) Color.WHITE else 0xFF001B57.toInt()
    fun darken(color: Int, f: Float = 0.25f) = ColorUtils.blendARGB(color, Color.BLACK, f)
    fun alpha(color: Int, a: Int) = ColorUtils.setAlphaComponent(color, a)

    /** Rangi za utepe wa juu, saa/betri na vitufe vyake. */
    fun styleBars(a: AppCompatActivity) {
        val bar = palette(a).toolbar
        val fg = onColor(bar)
        a.supportActionBar?.setBackgroundDrawable(ColorDrawable(bar))
        a.window.statusBarColor = darken(bar)
        WindowInsetsControllerCompat(a.window, a.window.decorView).isAppearanceLightStatusBars =
            !isDark(darken(bar))
        a.findViewById<androidx.appcompat.widget.Toolbar>(androidx.appcompat.R.id.action_bar)?.let { tb ->
            tb.setTitleTextColor(fg)
            tb.setSubtitleTextColor(alpha(fg, 200))
            tb.overflowIcon?.setTint(fg)
            tb.navigationIcon?.setTint(fg)
        }
    }

    fun tintMenu(c: Context, menu: Menu) {
        val fg = onColor(palette(c).toolbar)
        for (i in 0 until menu.size()) menu.getItem(i).icon?.mutate()?.setTint(fg)
    }
}
