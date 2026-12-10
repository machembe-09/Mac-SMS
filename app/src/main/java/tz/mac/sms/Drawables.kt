package tz.mac.sms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Picha ya mandharinyuma: inajaza skrini bila kunyooshwa; dim = giza juu yake (0..255). */
class CenterCropDrawable(private val bmp: Bitmap, private val dim: Int) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val scale = max(b.width() / bmp.width.toFloat(), b.height() / bmp.height.toFloat())
        val dx = (b.width() - bmp.width * scale) / 2f
        val dy = (b.height() - bmp.height * scale) / 2f
        m.setScale(scale, scale)
        m.postTranslate(b.left + dx, b.top + dy)
        canvas.save()
        canvas.clipRect(b)
        canvas.drawBitmap(bmp, m, paint)
        if (dim > 0) canvas.drawColor(Color.argb(dim, 0, 0, 0))
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/**
 * Kibubujiko cha ujumbe. Mitindo:
 * 0 Mviringo · 1 Kidonge · 2 Mkia chini · 3 Mraba · 4 Mkia juu · 5 Mkia wa wingu · 6 Pembe kali juu · 7 Mpaka tu
 */
class BubbleDrawable(
    private val style: Int,
    private val color: Int,
    private val incoming: Boolean,
    private val density: Float
) : Drawable() {
    companion object {
        const val STYLE_COUNT = 8
        val NAMES = listOf("Mviringo", "Kidonge", "Mkia chini", "Mraba", "Mkia juu", "Mkia wa wingu", "Pembe kali", "Mpaka tu")
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = this@BubbleDrawable.color
        if (this@BubbleDrawable.style == 7) { this.style = Paint.Style.STROKE; strokeWidth = 2f * density }
    }
    private val path = Path()
    private fun dp(v: Float) = v * density
    private val hasTail get() = style == 2 || style == 4 || style == 5

    private fun tail() = if (hasTail) dp(8f) else 0f

    override fun getPadding(padding: Rect): Boolean {
        val h = dp(14f).toInt(); val v = dp(8f).toInt(); val t = tail().toInt()
        padding.set(if (incoming) h + t else h, v, if (incoming) h else h + t, v - dp(2f).toInt())
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = RectF(bounds)
        if (b.isEmpty) return
        val half = if (style == 7) paint.strokeWidth / 2 else 0f
        b.inset(half, half)
        val t = tail()
        val body = RectF(b.left + if (incoming) t else 0f, b.top, b.right - if (incoming) 0f else t, b.bottom)
        path.reset()
        val big = dp(18f)
        val small = dp(4f)
        val r = when (style) {
            1 -> min(body.height() / 2f, dp(24f))
            3, 4 -> dp(6f)
            else -> big
        }
        // Pembe: [kushotoJuu, kuliaJuu, kuliaChini, kushotoChini]
        val corners = floatArrayOf(r, r, r, r)
        when (style) {
            0 -> if (incoming) corners[3] = small else corners[2] = small
            2, 5 -> if (incoming) corners[3] = 0f else corners[2] = 0f
            4 -> if (incoming) corners[0] = 0f else corners[1] = 0f
            6 -> if (incoming) corners[0] = small else corners[1] = small
        }
        val radii = floatArrayOf(
            corners[0], corners[0], corners[1], corners[1],
            corners[2], corners[2], corners[3], corners[3]
        )
        path.addRoundRect(body, radii, Path.Direction.CW)

        // Mkia
        if (hasTail) {
            val tp = Path()
            if (style == 4) { // juu
                if (incoming) { tp.moveTo(body.left, body.top); tp.lineTo(b.left, body.top); tp.lineTo(body.left, body.top + dp(10f)) }
                else { tp.moveTo(body.right, body.top); tp.lineTo(b.right, body.top); tp.lineTo(body.right, body.top + dp(10f)) }
            } else if (style == 5) { // wingu (mkia uliopinda)
                if (incoming) {
                    tp.moveTo(body.left + dp(6f), body.bottom)
                    tp.quadTo(body.left - dp(2f), body.bottom, b.left, body.bottom)
                    tp.quadTo(body.left, body.bottom - dp(4f), body.left, body.bottom - dp(14f))
                } else {
                    tp.moveTo(body.right - dp(6f), body.bottom)
                    tp.quadTo(body.right + dp(2f), body.bottom, b.right, body.bottom)
                    tp.quadTo(body.right, body.bottom - dp(4f), body.right, body.bottom - dp(14f))
                }
            } else { // chini
                if (incoming) { tp.moveTo(body.left, body.bottom - dp(12f)); tp.lineTo(b.left, body.bottom); tp.lineTo(body.left + dp(6f), body.bottom) }
                else { tp.moveTo(body.right, body.bottom - dp(12f)); tp.lineTo(b.right, body.bottom); tp.lineTo(body.right - dp(6f), body.bottom) }
            }
            tp.close()
            path.op(tp, Path.Op.UNION)
        }
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * Duara la herufi ya jina. Mitindo:
 * 0 Duara · 1 Duara la gradient · 2 Pete · 3 Duara na pete · 4 Mraba laini · 5 Pembe sita · 6 Moyo · 7 Kiputo kinachong'aa · 8 Ficha
 */
class AvatarDrawable(private val style: Int, private val color: Int, private val density: Float) : Drawable() {
    companion object {
        const val STYLE_COUNT = 9
        const val HIDDEN = 8
        val NAMES = listOf("Duara", "Gradient", "Pete", "Pete mbili", "Mraba laini", "Pembe sita", "Moyo", "Kiputo", "Ficha")
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = RectF(bounds)
        if (b.isEmpty) return
        val s = min(b.width(), b.height())
        val cx = b.centerX(); val cy = b.centerY(); val r = s / 2f
        paint.reset(); paint.isAntiAlias = true; paint.color = color; paint.style = Paint.Style.FILL
        when (style) {
            1 -> {
                paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    color, Look.darken(color, 0.55f), Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, r, paint)
            }
            2 -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f * density
                canvas.drawCircle(cx, cy, r - paint.strokeWidth, paint)
            }
            3 -> {
                canvas.drawCircle(cx, cy, r - 5f * density, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * density
                canvas.drawCircle(cx, cy, r - paint.strokeWidth / 2, paint)
            }
            4 -> canvas.drawRoundRect(RectF(cx - r, cy - r, cx + r, cy + r), r * 0.35f, r * 0.35f, paint)
            5 -> {
                val p = Path()
                for (i in 0 until 6) {
                    val a = Math.toRadians((60 * i - 30).toDouble())
                    val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close(); canvas.drawPath(p, paint)
            }
            6 -> {
                val p = Path()
                p.moveTo(cx, cy + r * 0.9f)
                p.cubicTo(cx - r * 1.3f, cy + r * 0.1f, cx - r * 0.75f, cy - r * 1.05f, cx, cy - r * 0.45f)
                p.cubicTo(cx + r * 0.75f, cy - r * 1.05f, cx + r * 1.3f, cy + r * 0.1f, cx, cy + r * 0.9f)
                p.close(); canvas.drawPath(p, paint)
            }
            7 -> {
                canvas.drawCircle(cx, cy, r, paint)
                paint.color = Color.argb(90, 255, 255, 255)
                canvas.drawOval(RectF(cx - r * 0.6f, cy - r * 0.85f, cx + r * 0.3f, cy - r * 0.2f), paint)
            }
            else -> canvas.drawCircle(cx, cy, r, paint)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
