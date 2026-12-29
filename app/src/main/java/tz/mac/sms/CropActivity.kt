package tz.mac.sms

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.*
import android.widget.*
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Kukata (crop) picha kabla ya kuitumia: vuta pembe au kingo, sogeza, zungusha.
 * Ingizo: data = Uri ya picha. Huanza HURU; ASPECT = umbo la ziada kwenye orodha (Skrini), FIXED = lazimisha ASPECT, EN = Kiingereza.
 * Matokeo: RESULT_OK na data = faili la JPEG ndani ya cache ya app.
 */
class CropActivity : Activity() {
    companion object {
        const val ASPECT = "aspect"; const val FIXED = "fixed"; const val EN = "en"
        fun intent(c: Context, u: Uri, aspect: Float = 0f, fixed: Boolean = false, en: Boolean = false): Intent =
            Intent(c, CropActivity::class.java).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(ASPECT, aspect).putExtra(FIXED, fixed).putExtra(EN, en)
    }
    private lateinit var view: CropView
    private val chips = ArrayList<Pair<TextView, Float>>()
    private var en = false
    private fun t(s: String, e: String) = if (en) e else s
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        en = intent.getBooleanExtra(EN, false)
        val aspect = intent.getFloatExtra(ASPECT, 0f); val fixed = intent.getBooleanExtra(FIXED, false); val navy = Color.parseColor("#000C24")
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(navy))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(navy) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16f), dp(10f), dp(10f), dp(10f)) }
        val ttl = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ttl.addView(text(t("Kata picha", "Crop photo"), 19f, Color.WHITE, true)); ttl.addView(text(t("Vuta pembe au kingo", "Drag a corner or an edge"), 13.5f, Color.parseColor("#AAB8DC"), false))
        head.addView(ttl, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(btn(t("Zungusha", "Rotate"), "#12265A", Color.WHITE) { view.rotate(); mark() })
        root.addView(head)
        view = CropView(this); root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        if (!fixed) {
            val row = LinearLayout(this).apply { setPadding(dp(10f), dp(10f), dp(10f), 0) }; val m = resources.displayMetrics
            val opts = arrayListOf(t("Huru", "Free") to 0f); if (aspect > 0f && aspect != 1f) opts.add(t("Skrini", "Screen") to aspect)
            opts.addAll(listOf(t("Mraba", "Square") to 1f, "4:3" to 4f / 3, "3:4" to 3f / 4, "16:9" to 16f / 9))
            for ((n, v) in opts) { val c = btn(n, "#12265A", Color.WHITE) { view.aspect(v); mark() }; chips.add(c to v); row.addView(c, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(4f); marginEnd = dp(4f) }) }
            root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }
        val foot = LinearLayout(this).apply { setPadding(dp(10f), dp(12f), dp(10f), dp(14f)) }
        fun add(v: View) = foot.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4f); marginEnd = dp(4f) })
        add(btn(t("Ghairi", "Cancel"), "#12265A", Color.WHITE) { finish() })
        if (!fixed) add(btn(t("Picha nzima", "Whole photo"), "#12265A", Color.WHITE) { done(false) })
        add(btn(t("Kata", "Crop"), "#16C955", Color.parseColor("#001B57")) { done(true) })
        root.addView(foot); setContentView(root)
        root.setOnApplyWindowInsetsListener { v, i ->
            if (Build.VERSION.SDK_INT >= 30) { val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); v.setPadding(s.left, s.top, s.right, s.bottom) }
            else @Suppress("DEPRECATION") v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i }
        val u = intent.data
        Thread { val bm = try { u?.let { decode(it) } } catch (_: Throwable) { null }
            runOnUiThread { if (isFinishing) return@runOnUiThread
                if (bm == null) { Toast.makeText(this, t("Picha haisomeki. Jaribu nyingine.", "Could not read the photo. Try another."), Toast.LENGTH_LONG).show(); finish() } else { view.set(bm, if (fixed) aspect else 0f); mark() } } }.start()
    }
    private fun mark() = chips.forEach { (c, v) -> val on = v == view.asp; c.background = shape(if (on) "#FFFFFF" else "#12265A"); c.setTextColor(if (on) Color.parseColor("#001B57") else Color.WHITE); c.isSelected = on }
    private fun shape(h: String) = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply { cornerRadius = dp(15f).toFloat(); setColor(Color.parseColor(h)) }, null)
    private fun text(s: String, z: Float, col: Int, bold: Boolean) = TextView(this).apply { text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, z); setTextColor(col); if (bold) typeface = Typeface.DEFAULT_BOLD }
    private fun btn(s: String, bg: String, col: Int, on: () -> Unit) = text(s, 15.5f, col, true).apply { gravity = Gravity.CENTER; minHeight = dp(48f); setPadding(dp(14f), dp(6f), dp(14f), dp(6f)); background = shape(bg); isClickable = true; isFocusable = true; setOnClickListener { on() } }

    private fun done(cut: Boolean) { val b = view.result(cut) ?: return
        Thread { val f = File(cacheDir, "crop-${System.currentTimeMillis()}.jpg")
            val ok = try { cacheDir.listFiles { x -> x.name.startsWith("crop-") }?.forEach { it.delete() }; f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } } catch (_: Throwable) { false }
            runOnUiThread { if (ok) setResult(RESULT_OK, Intent().setData(Uri.fromFile(f))) else Toast.makeText(this, t("Imeshindikana kuhifadhi picha.", "Could not save the photo."), Toast.LENGTH_LONG).show(); finish() } }.start() }

    /** Husoma picha ikiwa imesimama sawa (EXIF), upande mrefu usiozidi 2400. */
    private fun decode(u: Uri): Bitmap? {
        val mx = 2400
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, i, _ ->
            val s = mx.toFloat() / max(i.size.width, i.size.height); if (s < 1f) d.setTargetSize(max(1, (i.size.width * s).toInt()), max(1, (i.size.height * s).toInt())); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        var n = 1; while (max(o.outWidth, o.outHeight) / n > mx) n *= 2
        val b = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) } ?: return null
        val deg = if (Build.VERSION.SDK_INT >= 24) contentResolver.openInputStream(u)?.use { when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 } } ?: 0 else 0
        return if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
    }
}

class CropView(c: Context) : View(c) {
    var asp = 0f; private set
    private var bm: Bitmap? = null
    private val r = RectF()                       // eneo la kukata, kwa vipimo vya picha
    private var k = 1f; private var ox = 0f; private var oy = 0f
    private val d = resources.displayMetrics.density
    private val img = Paint(Paint.FILTER_BITMAP_FLAG); private val dim = Paint().apply { color = 0xAD00081A.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2 * d }
    private val grid = Paint().apply { color = 0x61FFFFFF; strokeWidth = d }; private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF16C955.toInt() }
    private var g = ""; private var sx = 0f; private var sy = 0f; private val s = RectF()
    init { contentDescription = "Eneo la kukata picha" }

    fun set(b: Bitmap, a: Float) { bm = b; r.set(0f, 0f, b.width.toFloat(), b.height.toFloat()); aspect(a); fit() }
    fun aspect(a: Float) { asp = a; val b = bm ?: return; if (a > 0f) { var w = b.width.toFloat(); var h = w / a; if (h > b.height) { h = b.height.toFloat(); w = h * a }; r.set((b.width - w) / 2, (b.height - h) / 2, (b.width + w) / 2, (b.height + h) / 2) }; invalidate() }
    fun rotate() { val b = bm ?: return; bm = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true); r.set(0f, 0f, bm!!.width.toFloat(), bm!!.height.toFloat()); aspect(asp); fit() }
    fun result(cut: Boolean): Bitmap? { val b = bm ?: return null; if (!cut) return b; val x = r.left.toInt().coerceIn(0, b.width - 1); val y = r.top.toInt().coerceIn(0, b.height - 1)
        return Bitmap.createBitmap(b, x, y, Math.round(r.width()).coerceIn(1, b.width - x), Math.round(r.height()).coerceIn(1, b.height - y)) }
    private fun fit() { val b = bm ?: return; if (width == 0) return; val m = 24 * d; k = min((width - 2 * m) / b.width, (height - 2 * m) / b.height); ox = (width - b.width * k) / 2; oy = (height - b.height * k) / 2; invalidate() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) = fit()

    override fun onDraw(c: Canvas) { val b = bm ?: return; val f = RectF(ox, oy, ox + b.width * k, oy + b.height * k); c.drawBitmap(b, null, f, img)
        val x = RectF(ox + r.left * k, oy + r.top * k, ox + r.right * k, oy + r.bottom * k)
        c.drawRect(f.left, f.top, f.right, x.top, dim); c.drawRect(f.left, x.bottom, f.right, f.bottom, dim); c.drawRect(f.left, x.top, x.left, x.bottom, dim); c.drawRect(x.right, x.top, f.right, x.bottom, dim)
        for (i in 1..2) { val gx = x.left + x.width() * i / 3; val gy = x.top + x.height() * i / 3; c.drawLine(gx, x.top, gx, x.bottom, grid); c.drawLine(x.left, gy, x.right, gy, grid) }
        c.drawRect(x, line); for ((_, px, py) in pts(x)) { c.drawCircle(px, py, 10 * d, dot); c.drawCircle(px, py, 10 * d, line) } }
    private fun pts(x: RectF) = listOf(Triple("nw", x.left, x.top), Triple("ne", x.right, x.top), Triple("sw", x.left, x.bottom), Triple("se", x.right, x.bottom)) +
        if (asp > 0f) emptyList() else listOf(Triple("n", x.centerX(), x.top), Triple("s", x.centerX(), x.bottom), Triple("w", x.left, x.centerY()), Triple("e", x.right, x.centerY()))

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { val b = bm ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { val x = RectF(ox + r.left * k, oy + r.top * k, ox + r.right * k, oy + r.bottom * k)
                val p = pts(x).minByOrNull { Math.hypot((it.second - e.x).toDouble(), (it.third - e.y).toDouble()) }!!; val near = Math.hypot((p.second - e.x).toDouble(), (p.third - e.y).toDouble()) < 32 * d
                g = if (near) p.first else if (x.contains(e.x, e.y)) "m" else ""; sx = e.x; sy = e.y; s.set(r); parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> if (g.isNotEmpty()) { val dx = (e.x - sx) / k; val dy = (e.y - sy) / k; val mn = min(48 * d / k, min(b.width, b.height).toFloat()); val W = b.width.toFloat(); val H = b.height.toFloat()
                if (g == "m") { val l = (s.left + dx).coerceIn(0f, max(0f, W - s.width())); val t = (s.top + dy).coerceIn(0f, max(0f, H - s.height())); r.set(l, t, l + s.width(), t + s.height()) }
                else { var l = s.left; var t = s.top; var rr = s.right; var bb = s.bottom
                    if ('w' in g) l = max(0f, min(rr - mn, l + dx)); if ('e' in g) rr = min(W, max(l + mn, rr + dx)); if ('n' in g) t = max(0f, min(bb - mn, t + dy)); if ('s' in g) bb = min(H, max(t + mn, bb + dy))
                    if (asp > 0f) { var w = max(rr - l, (bb - t) * asp); w = min(w, min(if ('w' in g) s.right else W - s.left, (if ('n' in g) s.bottom else H - s.top) * asp)); val h = w / asp
                        l = if ('w' in g) s.right - w else s.left; t = if ('n' in g) s.bottom - h else s.top; rr = l + w; bb = t + h }
                    r.set(l, t, rr, bb) }; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> g = "" }
        return true }
}
