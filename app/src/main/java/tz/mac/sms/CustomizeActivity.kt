package tz.mac.sms

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.button.MaterialButton
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Mapambo: Mandhari · Mandharinyuma · Maandishi · Rangi · Vibubujiko · Duara za majina.
 * Juu kuna onyesho la moja kwa moja; chini kuna chaguo.
 */
class CustomizeActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val THEMES = "themes"
        const val WALLPAPER = "wallpaper"
        const val FONTS = "fonts"
        const val COLORS = "colors"
        const val BUBBLES = "bubbles"
        const val AVATARS = "avatars"

        fun open(c: Context, mode: String) =
            c.startActivity(Intent(c, CustomizeActivity::class.java).putExtra(EXTRA_MODE, mode))
    }

    private lateinit var mode: String
    private lateinit var previewBox: FrameLayout
    private lateinit var options: LinearLayout
    private var colorsChatTab = false
    private val io = Executors.newSingleThreadExecutor()

    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { val m = resources.displayMetrics
            cropImage.launch(CropActivity.intent(this, uri, minOf(m.widthPixels, m.heightPixels).toFloat() / maxOf(m.widthPixels, m.heightPixels), false, resources.configuration.locale.language != "sw")) }
    }
    private val cropImage = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val u = r.data?.data
        if (r.resultCode == RESULT_OK && u != null) saveWallpaper(u)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_customize)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        mode = intent.getStringExtra(EXTRA_MODE) ?: THEMES
        colorsChatTab = savedInstanceState?.getBoolean("chatTab") ?: false
        setTitle(when (mode) {
            WALLPAPER -> R.string.cz_wallpaper; FONTS -> R.string.cz_fonts; COLORS -> R.string.cz_colors
            BUBBLES -> R.string.cz_bubbles; AVATARS -> R.string.cz_avatars; else -> R.string.cz_themes
        })
        previewBox = findViewById(R.id.previewBox)
        options = findViewById(R.id.optionsBox)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("chatTab", colorsChatTab)
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    /** Huchora upya onyesho na chaguo baada ya kila badiliko. */
    private fun render() {
        Look.styleBars(this)
        renderPreview()
        options.removeAllViews()
        when (mode) {
            WALLPAPER -> buildWallpaper()
            FONTS -> buildFonts()
            COLORS -> buildColors()
            BUBBLES -> buildBubbles()
            AVATARS -> buildAvatars()
            else -> buildThemes()
        }
    }

    // ================= ONYESHO =================
    private fun renderPreview() {
        previewBox.removeAllViews()
        val chat = mode == BUBBLES || (mode == COLORS && colorsChatTab)
        previewBox.background = Look.background(this, chat)
        val p = Look.palette(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        previewBox.addView(col, FrameLayout.LayoutParams(-1, -1))

        // Utepe wa juu wa mfano
        col.addView(TextView(this).apply {
            text = if (chat) "Amina" else getString(R.string.app_name)
            setTextColor(Look.onColor(p.toolbar)); setBackgroundColor(p.toolbar)
            textSize = 17f; setPadding(dp(16), dp(10), dp(16), dp(10))
            typeface = Style.typeface(context, true)
        })

        val inflater = LayoutInflater.from(this)
        if (chat) {
            listOf(true to getString(R.string.preview_msg_in), false to getString(R.string.preview_msg_out)).forEach { (incoming, text) ->
                val v = inflater.inflate(R.layout.item_message, col, false) as LinearLayout
                v.findViewById<TextView>(R.id.body).text = text
                v.findViewById<TextView>(R.id.meta).text = if (incoming) "10:21" else "10:22 · " + getString(R.string.delivered)
                Bind.message(v, v.findViewById(R.id.bubble), v.findViewById(R.id.body), v.findViewById(R.id.meta), incoming)
                col.addView(v)
            }
            // Sehemu ya kuandika ya mfano
            val bar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            bar.addView(TextView(this).apply {
                text = getString(R.string.hint_message); setTextColor(Look.alpha(p.inputText, 0x90))
                background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(p.inputBg) }
                setPadding(dp(16), dp(10), dp(16), dp(10)); typeface = Style.typeface(context)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            bar.addView(TextView(this).apply {
                text = "➤"; gravity = Gravity.CENTER; setTextColor(Look.onColor(p.send))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.send) }
            }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8) })
            col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
            col.addView(bar)
        } else {
            val now = System.currentTimeMillis()
            listOf(
                Triple("Amina", getString(R.string.preview_list_1), 2),
                Triple("Baraka", getString(R.string.preview_list_2), 0),
                Triple("Neema", getString(R.string.preview_list_3), 0),
            ).forEachIndexed { i, (n, s, u) ->
                val v = inflater.inflate(R.layout.item_thread, col, false)
                Bind.thread(RowVH(v), n, s, now - i * 3_600_000L, u)
                col.addView(v)
            }
            // Kitufe cha kalamu cha mfano
            val fab = TextView(this).apply {
                text = "✎"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Look.onColor(p.fab))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.fab) }
            }
            previewBox.addView(fab, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(16), dp(12))
            })
        }
    }

    // ================= VIPANDE VYA KUJENGA =================
    private fun header(text: String) {
        options.addView(TextView(this).apply {
            this.text = text; textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(16), dp(4), dp(8))
        })
    }

    private fun grid(columns: Int, count: Int, cell: (Int) -> View) {
        var i = 0
        while (i < count) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0 until columns) {
                val k = i + j
                val lp = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }
                row.addView(if (k < count) cell(k) else View(this), lp)
            }
            options.addView(row)
            i += columns
        }
    }

    private fun selectedFrame(v: View, selected: Boolean, radius: Int = 14) {
        v.foreground = if (selected) GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat(); setStroke(dp(3), Look.palette(this@CustomizeActivity).fab)
        } else null
    }

    private fun label(text: String, selected: Boolean) = TextView(this).apply {
        this.text = if (selected) "✓ $text" else text
        gravity = Gravity.CENTER; textSize = 13f; setPadding(0, dp(6), 0, 0)
        if (selected) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun colorRow(title: String, key: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(14), dp(8), dp(14))
            isClickable = true
            setBackgroundResource(android.R.drawable.list_selector_background)
        }
        row.addView(TextView(this).apply { text = title; textSize = 15f }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Look.color(context, key)); setStroke(dp(1), Color.LTGRAY)
            }
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        row.setOnClickListener {
            ColorPicker.show(this, title, Look.color(this, key)) { picked ->
                Look.setColor(this, key, picked); render()
            }
        }
        options.addView(row)
    }

    private fun button(text: String, onClick: () -> Unit) {
        options.addView(MaterialButton(this).apply {
            this.text = text; isAllCaps = false; setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
    }

    // ================= MANDHARI =================
    private fun buildThemes() {
        header(getString(R.string.cz_themes_hint))
        val current = Look.themeId(this)
        val themes = Look.THEMES
        grid(2, themes.size) { i ->
            val t = if (themes[i].id == "system") Look.theme(this) else themes[i]
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Look.colors(t.listBg).let { bg ->
                    if (bg is GradientDrawable) bg.apply { cornerRadius = dp(14).toFloat() }
                    else GradientDrawable().apply { setColor(t.listBg[0]); cornerRadius = dp(14).toFloat() }
                }
                clipToOutline = true
                setPadding(0, 0, 0, dp(8))
            }
            card.addView(View(this).apply { setBackgroundColor(t.toolbar) }, LinearLayout.LayoutParams(-1, dp(20)))
            fun mini(incoming: Boolean) = View(this).apply {
                background = BubbleDrawable(0, if (incoming) t.inBg else t.outBg, incoming, d * 0.6f)
            }
            card.addView(mini(true), LinearLayout.LayoutParams(dp(80), dp(22)).apply { setMargins(dp(8), dp(12), 0, 0) })
            card.addView(mini(false), LinearLayout.LayoutParams(dp(90), dp(22)).apply {
                gravity = Gravity.END; setMargins(0, dp(8), dp(8), 0)
            })
            card.addView(View(this).apply {
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(t.inputBg) }
            }, LinearLayout.LayoutParams(-1, dp(16)).apply { setMargins(dp(8), dp(14), dp(8), 0) })
            box.addView(card, LinearLayout.LayoutParams(-1, dp(130)))
            val sel = themes[i].id == current
            selectedFrame(card, sel)
            box.addView(label(getString(themes[i].nameRes), sel))
            box.setOnClickListener {
                Look.applyTheme(this, themes[i].id)
                render()
            }
            box
        }
        options.addView(TextView(this).apply {
            text = getString(R.string.cz_themes_note); textSize = 12f; alpha = 0.7f; setPadding(dp(4), dp(10), dp(4), 0)
        })
    }

    // ================= MANDHARINYUMA =================
    private fun buildWallpaper() {
        val p = getSharedPreferences(Prefs.FILE_NAME, MODE_PRIVATE)
        val type = p.getString(Look.KEY_WP_TYPE, "none")
        button(if (type == "none") "✓ " + getString(R.string.cz_wp_theme) else getString(R.string.cz_wp_theme)) {
            Look.set(this, Look.KEY_WP_TYPE, "none"); render()
        }

        header(getString(R.string.cz_wp_color))
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun swatch(bg: android.graphics.drawable.Drawable, sel: Boolean, text: String = "", click: () -> Unit) {
            val v = TextView(this).apply {
                background = bg; gravity = Gravity.CENTER; this.text = text; textSize = 20f
                setOnClickListener { click() }
            }
            selectedFrame(v, sel)
            strip.addView(v, LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        swatch(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE); setStroke(dp(1), Color.LTGRAY) }, false, "🎨") {
            ColorPicker.show(this, getString(R.string.cz_wp_color), p.getInt(Look.KEY_WP_COLOR, 0xFF002F94.toInt()), allowReset = false) { c ->
                if (c != null) { Look.set(this, Look.KEY_WP_COLOR, c); Look.set(this, Look.KEY_WP_TYPE, "color"); render() }
            }
        }
        val wpColor = p.getInt(Look.KEY_WP_COLOR, 0)
        Look.SWATCHES.take(14).forEach { c ->
            swatch(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(c); setStroke(dp(1), Color.LTGRAY) },
                type == "color" && wpColor == c) {
                Look.set(this, Look.KEY_WP_COLOR, c); Look.set(this, Look.KEY_WP_TYPE, "color"); render()
            }
        }
        options.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })

        header(getString(R.string.cz_wp_gradient))
        val gi = p.getInt(Look.KEY_WP_GRAD, -1)
        grid(4, Look.GRADIENTS.size) { i ->
            View(this).apply {
                background = Look.gradient(Look.GRADIENTS[i]).apply { cornerRadius = dp(14).toFloat() }
                minimumHeight = dp(70)
                selectedFrame(this, type == "gradient" && gi == i)
                setOnClickListener { Look.set(this@CustomizeActivity, Look.KEY_WP_GRAD, i); Look.set(this@CustomizeActivity, Look.KEY_WP_TYPE, "gradient"); render() }
            }
        }

        header(getString(R.string.cz_wp_picture))
        button((if (type == "image") "✓ " else "") + getString(R.string.cz_wp_pick)) { pickImage.launch("image/*") }
        options.addView(SwitchCompat(this).apply {
            text = getString(R.string.cz_wp_dim); isChecked = p.getBoolean(Look.KEY_WP_DIM, true)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnCheckedChangeListener { _, on -> Look.set(this@CustomizeActivity, Look.KEY_WP_DIM, on); renderPreview() }
        })
    }

    /** Hupunguza ukubwa wa picha na kuihifadhi ndani ya app. */
    private fun saveWallpaper(uri: Uri) {
        io.execute {
            val ok = try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val maxSide = maxOf(resources.displayMetrics.heightPixels, 1280)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 1.5) sample *= 2
                val bmp = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp != null) {
                    FileOutputStream(Look.wallpaperFile(this)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    true
                } else false
            } catch (_: Throwable) { false }
            runOnUiThread {
                if (ok) { Look.set(this, Look.KEY_WP_TYPE, "image"); render() }
                else Toast.makeText(this, R.string.cz_wp_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ================= MAANDISHI =================
    private fun buildFonts() {
        header(getString(R.string.cz_font_size))
        val steps = intArrayOf(85, 100, 120, 140)
        val names = resources.getStringArray(R.array.font_size_names).toList()
        val cur = (Prefs.textScale(this) * 100).toInt()
        val idx = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - cur) } ?: 1
        options.addView(SeekBar(this).apply {
            max = 3; progress = idx
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    getSharedPreferences(Prefs.FILE_NAME, MODE_PRIVATE).edit().putInt(Prefs.KEY_TEXT_SCALE, steps[v]).apply()
                    renderPreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) { render() }
            })
        })
        val labels = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        names.forEachIndexed { i, n ->
            labels.addView(TextView(this).apply {
                text = n; gravity = Gravity.CENTER; textSize = 12f + i * 2
                if (i == idx) setTypeface(typeface, android.graphics.Typeface.BOLD) else alpha = 0.7f
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        options.addView(labels)

        header(getString(R.string.cz_fonts))
        val fonts = Style.available(this)
        val current = Prefs.fontFamily(this)
        grid(2, fonts.size) { i ->
            val f = fonts[i]
            val sel = f.key == current
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(8), dp(14), dp(8), dp(14))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat(); setColor(Look.alpha(Color.GRAY, 0x40))
                }
                addView(TextView(context).apply {
                    text = if (sel) "✓ ${f.label}" else f.label; textSize = 16f; gravity = Gravity.CENTER
                    typeface = Style.typefaceFor(context, f.key, sel)
                })
                addView(TextView(context).apply {
                    text = "AaBbCcDdEe"; textSize = 14f; alpha = 0.75f; gravity = Gravity.CENTER
                    typeface = Style.typefaceFor(context, f.key)
                })
                selectedFrame(this, sel)
                setOnClickListener {
                    getSharedPreferences(Prefs.FILE_NAME, MODE_PRIVATE).edit().putString(Prefs.KEY_FONT, f.key).apply()
                    render()
                }
            }
        }
    }

    // ================= RANGI =================
    private fun buildColors() {
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(false to getString(R.string.cz_tab_list), true to getString(R.string.cz_tab_chat)).forEach { (chat, name) ->
            tabs.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = name; isAllCaps = false
                if (chat == colorsChatTab) {
                    backgroundTintList = android.content.res.ColorStateList.valueOf(Look.palette(context).toolbar)
                    setTextColor(Look.onColor(Look.palette(context).toolbar))
                }
                setOnClickListener { colorsChatTab = chat; render() }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        options.addView(tabs)
        if (!colorsChatTab) {
            colorRow(getString(R.string.col_toolbar), "col_toolbar")
            colorRow(getString(R.string.col_avatar), "col_avatar")
            colorRow(getString(R.string.col_avatar_text), "col_avatar_text")
            colorRow(getString(R.string.col_name), "col_name")
            colorRow(getString(R.string.col_summary), "col_summary")
            colorRow(getString(R.string.col_time), "col_time")
            colorRow(getString(R.string.col_fab), "col_fab")
        } else {
            colorRow(getString(R.string.col_toolbar), "col_toolbar")
            colorRow(getString(R.string.col_in), "col_in")
            colorRow(getString(R.string.col_in_text), "col_in_text")
            colorRow(getString(R.string.col_out), "col_out")
            colorRow(getString(R.string.col_out_text), "col_out_text")
            colorRow(getString(R.string.col_input), "col_input")
            colorRow(getString(R.string.col_input_text), "col_input_text")
            colorRow(getString(R.string.col_send), "col_send")
        }
        button(getString(R.string.cz_reset_colors)) {
            Look.COLOR_KEYS.forEach { Look.setColor(this, it, null) }
            render()
        }
    }

    // ================= VIBUBUJIKO =================
    private fun buildBubbles() {
        header(getString(R.string.cz_bubble_style))
        val current = Look.bubbleStyle(this)
        val p = Look.palette(this)
        grid(2, BubbleDrawable.STYLE_COUNT) { i ->
            val sel = i == current
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val bubbleColor = if (sel) p.outBg else 0xFF6E6E6E.toInt()
            box.addView(TextView(this).apply {
                text = resources.getStringArray(R.array.bubble_names).getOrElse(i) { "" }
                background = BubbleDrawable(i, bubbleColor, i % 2 == 0, d)
                setTextColor(if (i == 7) bubbleColor else if (sel) p.outText else Color.WHITE)
                gravity = Gravity.CENTER; minHeight = dp(46)
                if (sel) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(-1, -2))
            box.setOnClickListener { Look.set(this, Look.KEY_BUBBLE, i); render() }
            box
        }
        header(getString(R.string.cz_bubble_colors))
        colorRow(getString(R.string.col_in), "col_in")
        colorRow(getString(R.string.col_in_text), "col_in_text")
        colorRow(getString(R.string.col_out), "col_out")
        colorRow(getString(R.string.col_out_text), "col_out_text")
    }

    // ================= DUARA ZA MAJINA =================
    private fun buildAvatars() {
        header(getString(R.string.cz_avatar_style))
        val current = Look.avatarStyle(this)
        val p = Look.palette(this)
        grid(3, AvatarDrawable.STYLE_COUNT) { i ->
            val sel = i == current
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            box.addView(TextView(this).apply {
                text = if (i == AvatarDrawable.HIDDEN) "∅" else "A"
                gravity = Gravity.CENTER; textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                if (i != AvatarDrawable.HIDDEN) {
                    background = AvatarDrawable(i, p.avatar, d)
                    setTextColor(if (i == 2) p.avatar else p.avatarText)
                }
            }, LinearLayout.LayoutParams(dp(60), dp(60)))
            box.addView(label(resources.getStringArray(R.array.avatar_names).getOrElse(i) { "" }, sel))
            selectedFrame(box, sel)
            box.setPadding(0, dp(8), 0, dp(8))
            box.setOnClickListener { Look.set(this, Look.KEY_AVATAR, i); render() }
            box
        }
        options.addView(SwitchCompat(this).apply {
            text = getString(R.string.cz_avatar_multi); isChecked = Look.avatarMulti(context)
            setPadding(dp(8), dp(14), dp(8), dp(8))
            setOnCheckedChangeListener { _, on -> Look.set(this@CustomizeActivity, Look.KEY_AVATAR_MULTI, on); renderPreview() }
        })
        colorRow(getString(R.string.col_avatar), "col_avatar")
        colorRow(getString(R.string.col_avatar_text), "col_avatar_text")
    }
}
