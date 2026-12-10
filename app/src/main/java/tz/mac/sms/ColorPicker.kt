package tz.mac.sms

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * Kichagua rangi: rangi tayari (za Machembe kwanza), vitelezi vya kuchanganya rangi (Rangi/Ukali/Mwanga),
 * na kuandika namba ya rangi (#123B70). onPick(null) = rudisha rangi ya mandhari.
 */
object ColorPicker {

    fun show(a: Activity, title: String, current: Int, allowReset: Boolean = true, onPick: (Int?) -> Unit) {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        var color = current
        val hsv = FloatArray(3).also { Color.colorToHSV(current, it) }
        var updating = false

        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }

        val preview = View(a)
        root.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))

        val hex = EditText(a).apply {
            filters = arrayOf(InputFilter.LengthFilter(7))
            gravity = Gravity.CENTER
            textSize = 16f
            isSingleLine = true
        }
        root.addView(hex, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val seekH = SeekBar(a).apply { max = 360 }
        val seekS = SeekBar(a).apply { max = 100 }
        val seekV = SeekBar(a).apply { max = 100 }

        fun refresh(fromHex: Boolean = false, fromSeek: Boolean = false) {
            updating = true
            preview.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat(); setColor(color); setStroke(dp(1), Color.LTGRAY)
            }
            if (!fromHex) hex.setText(String.format("#%06X", 0xFFFFFF and color))
            if (!fromSeek) {
                Color.colorToHSV(color, hsv)
                seekH.progress = hsv[0].toInt(); seekS.progress = (hsv[1] * 100).toInt(); seekV.progress = (hsv[2] * 100).toInt()
            }
            updating = false
        }

        // Vitelezi vya kuchanganya rangi
        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (updating || !fromUser) return
                hsv[0] = seekH.progress.toFloat(); hsv[1] = seekS.progress / 100f; hsv[2] = seekV.progress / 100f
                color = Color.HSVToColor(hsv); refresh(fromSeek = true)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        }
        listOf(a.getString(R.string.cp_hue) to seekH, a.getString(R.string.cp_sat) to seekS,
            a.getString(R.string.cp_val) to seekV).forEach { (label, sb) ->
            root.addView(TextView(a).apply { text = label; textSize = 12f; setPadding(0, dp(6), 0, 0) })
            sb.setOnSeekBarChangeListener(seekListener)
            root.addView(sb)
        }

        hex.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (updating) return
                val t = s?.toString()?.trim() ?: return
                if (t.length == 7 && t.startsWith("#")) {
                    try { color = Color.parseColor(t); refresh(fromHex = true) } catch (_: Exception) { }
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a1: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a1: Int, b: Int, c: Int) {}
        })

        // Rangi tayari: safu za 6
        root.addView(TextView(a).apply { text = a.getString(R.string.cp_ready); textSize = 12f; setPadding(0, dp(10), 0, dp(4)) })
        val sw = Look.SWATCHES
        var i = 0
        while (i < sw.size) {
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0 until 6) {
                val k = i + j
                val cell = View(a)
                if (k < sw.size) {
                    val sc = sw[k]
                    cell.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(sc); setStroke(dp(1), Color.LTGRAY)
                    }
                    cell.setOnClickListener { color = sc; refresh() }
                }
                row.addView(cell, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            root.addView(row)
            i += 6
        }

        refresh()
        val scroll = ScrollView(a).apply { addView(root) }
        val b = AlertDialog.Builder(a)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton(R.string.cp_apply) { _, _ -> onPick(color) }
            .setNegativeButton(R.string.cancel, null)
        if (allowReset) b.setNeutralButton(R.string.cp_reset) { _, _ -> onPick(null) }
        b.show()
    }
}
