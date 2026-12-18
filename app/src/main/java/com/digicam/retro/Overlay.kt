package com.digicam.retro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random

/** Draws everything that sits ON TOP of the photo: leaks, vignette, dust, grain, date stamp, frame. */
class OverlayRenderer {

    private val noiseShader: BitmapShader
    private val dustShader: BitmapShader
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        noiseShader = BitmapShader(buildNoise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        dustShader = BitmapShader(buildDust(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun draw(c: Canvas, w: Float, h: Float, l: Look, seed: Long) {
        val rnd = Random(seed)
        if (l.leak > 0) leak(c, w, h, l.leak, l.leakAmt)
        if (l.vignette > 0f) vignette(c, w, h, l.vignette)
        if (l.dust > 0f) texture(c, w, h, dustShader, l.dust, rnd, 1.4f)
        if (l.grain > 0f) texture(c, w, h, noiseShader, l.grain, rnd, 1f)
        when (l.date) {
            DateStyle.DIGICAM_ORANGE -> digicamDate(c, w, h, Color.rgb(255, 138, 30))
            DateStyle.DIGICAM_WHITE -> digicamDate(c, w, h, Color.rgb(245, 245, 238))
            DateStyle.VHS -> videoDate(c, w, h, false)
            DateStyle.CAMCORDER -> videoDate(c, w, h, true)
            DateStyle.NONE -> {}
        }
        when (l.frame) {
            FrameStyle.POLAROID -> polaroid(c, w, h)
            FrameStyle.FILMSTRIP -> filmstrip(c, w, h)
            FrameStyle.BLACK_BORDER -> blackBorder(c, w, h)
            FrameStyle.ROUNDED -> rounded(c, w, h)
            FrameStyle.NONE -> {}
        }
    }

    // ------------------------------------------------------------ textures

    private fun buildNoise(): Bitmap {
        val n = 256
        val px = IntArray(n * n)
        val r = Random(7)
        for (i in px.indices) {
            val v = r.nextInt(256)
            px[i] = Color.argb(30 + r.nextInt(150), v, v, v)
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    private fun buildDust(): Bitmap {
        val n = 512
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = Random(11)
        val q = Paint(Paint.ANTI_ALIAS_FLAG)
        // dark specks
        q.style = Paint.Style.FILL
        q.color = Color.argb(225, 15, 12, 10)
        for (i in 0 until 70) c.drawCircle(r.nextFloat() * n, r.nextFloat() * n, 0.8f + r.nextFloat() * 2.4f, q)
        // light specks
        q.color = Color.argb(190, 255, 250, 240)
        for (i in 0 until 40) c.drawCircle(r.nextFloat() * n, r.nextFloat() * n, 0.7f + r.nextFloat() * 1.8f, q)
        // scratches
        q.style = Paint.Style.STROKE
        q.strokeWidth = 1.1f
        q.color = Color.argb(150, 255, 250, 240)
        for (i in 0 until 8) {
            val x = r.nextFloat() * n
            val pa = Path()
            pa.moveTo(x, r.nextFloat() * n * 0.4f)
            pa.quadTo(x + r.nextFloat() * 14f - 7f, n * 0.5f, x + r.nextFloat() * 20f - 10f, n * 0.5f + r.nextFloat() * n * 0.5f)
            c.drawPath(pa, q)
        }
        // dark hairs
        q.strokeWidth = 1.4f
        q.color = Color.argb(200, 20, 16, 12)
        for (i in 0 until 8) {
            val x = r.nextFloat() * n
            val y = r.nextFloat() * n
            val pa = Path()
            pa.moveTo(x, y)
            pa.quadTo(x + r.nextFloat() * 40f - 20f, y + r.nextFloat() * 40f - 20f, x + r.nextFloat() * 50f - 25f, y + r.nextFloat() * 50f - 25f)
            c.drawPath(pa, q)
        }
        return bmp
    }

    private fun texture(c: Canvas, w: Float, h: Float, sh: BitmapShader, amt: Float, rnd: Random, mul: Float) {
        val s = maxOf(1f, minOf(w, h) / 540f) * mul
        val m = Matrix()
        m.setScale(if (rnd.nextBoolean()) s else -s, if (rnd.nextBoolean()) s else -s)
        m.postTranslate(rnd.nextFloat() * 512f, rnd.nextFloat() * 512f)
        sh.setLocalMatrix(m)
        p.reset()
        p.isAntiAlias = true
        p.isFilterBitmap = true
        p.shader = sh
        p.alpha = (amt * 255f).toInt().coerceIn(0, 255)
        c.drawRect(0f, 0f, w, h, p)
    }

    // ------------------------------------------------------------ light + vignette

    private fun vignette(c: Canvas, w: Float, h: Float, amt: Float) {
        val radius = Math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
        p.reset()
        p.shader = RadialGradient(
            w / 2f, h / 2f, radius,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((amt * 235f).toInt().coerceIn(0, 255), 0, 0, 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun screenPaint(a: Float): Paint {
        p.reset()
        p.isAntiAlias = true
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        p.alpha = (a * 255f).toInt().coerceIn(0, 255)
        return p
    }

    private fun radial(c: Canvas, w: Float, h: Float, cx: Float, cy: Float, r: Float, col: Int, a: Float) {
        val pp = screenPaint(a)
        pp.shader = RadialGradient(cx, cy, r, col, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, pp)
    }

    private fun linear(c: Canvas, w: Float, h: Float, x0: Float, y0: Float, x1: Float, y1: Float, col: Int, a: Float) {
        val pp = screenPaint(a)
        pp.shader = LinearGradient(x0, y0, x1, y1, col, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, pp)
    }

    private fun leak(c: Canvas, w: Float, h: Float, type: Int, a: Float) {
        when (type) {
            1 -> radial(c, w, h, 0f, h * 0.35f, w * 0.75f, Color.rgb(255, 120, 20), a)
            2 -> radial(c, w, h, w, 0f, w * 0.85f, Color.rgb(255, 40, 30), a)
            3 -> linear(c, w, h, 0f, h, 0f, h * 0.55f, Color.rgb(255, 30, 20), a)
            4 -> {
                linear(c, w, h, w, h * 0.5f, w * 0.35f, h * 0.5f, Color.rgb(255, 140, 30), a)
                radial(c, w, h, w, h, w * 0.7f, Color.rgb(255, 210, 60), a * 0.6f)
            }
            5 -> {
                radial(c, w, h, w * 0.05f, h * 0.9f, w * 0.8f, Color.rgb(230, 40, 200), a)
                radial(c, w, h, w, h * 0.1f, w * 0.5f, Color.rgb(110, 60, 230), a * 0.6f)
            }
            6 -> {
                val pp = screenPaint(a)
                pp.shader = LinearGradient(
                    w * 0.45f, h * 0.02f, w, h * 0.42f,
                    intArrayOf(
                        Color.argb(0, 255, 255, 255), Color.rgb(255, 32, 32), Color.rgb(255, 144, 32),
                        Color.rgb(255, 224, 32), Color.rgb(32, 208, 96), Color.rgb(32, 128, 255),
                        Color.rgb(128, 64, 255), Color.argb(0, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.15f, 0.3f, 0.45f, 0.6f, 0.75f, 0.88f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, w, h, pp)
            }
            7 -> radial(c, w, h, w * 0.5f, 0f, w * 0.9f, Color.rgb(255, 120, 170), a)
            8 -> radial(c, w, h, 0f, h, w * 0.85f, Color.rgb(255, 190, 60), a)
        }
    }

    // ------------------------------------------------------------ date stamps

    private val SEG = arrayOf("abcdef", "bc", "abdeg", "abcdg", "bcfg", "acdfg", "acdefg", "abc", "abcdefg", "abcdfg")

    private fun adv(ch: Char, dw: Float, gap: Float): Float = when {
        ch.isDigit() -> dw + gap
        ch == '\'' -> dw * 0.4f + gap
        else -> dw * 0.7f
    }

    private fun seg(c: Canvas, s: Char, x0: Float, x1: Float, y0: Float, ym: Float, y1: Float, g: Float) {
        when (s) {
            'a' -> c.drawLine(x0 + g, y0, x1 - g, y0, p)
            'b' -> c.drawLine(x1, y0 + g, x1, ym - g, p)
            'c' -> c.drawLine(x1, ym + g, x1, y1 - g, p)
            'd' -> c.drawLine(x0 + g, y1, x1 - g, y1, p)
            'e' -> c.drawLine(x0, ym + g, x0, y1 - g, p)
            'f' -> c.drawLine(x0, y0 + g, x0, ym - g, p)
            'g' -> c.drawLine(x0 + g, ym, x1 - g, ym, p)
        }
    }

    /** 7-segment, slightly slanted, glowing date like on old digicams: '26 12 18 */
    private fun digicamDate(c: Canvas, w: Float, h: Float, color: Int) {
        val m = minOf(w, h)
        val dh = m * 0.05f
        val dw = dh * 0.55f
        val t = dh * 0.14f
        val gap = dw * 0.45f
        val text = "'" + SimpleDateFormat("yy MM dd", Locale.US).format(Date())
        var total = 0f
        for (ch in text) total += adv(ch, dw, gap)
        val startX = w - m * 0.06f - total
        val baseY = h - m * 0.07f

        for (pass in 0..1) {
            p.reset()
            p.isAntiAlias = true
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            if (pass == 0) {
                p.color = Color.argb(70, Color.red(color), Color.green(color), Color.blue(color))
                p.strokeWidth = t * 2.8f
            } else {
                p.color = color
                p.strokeWidth = t
            }
            c.save()
            c.translate(0f, baseY)
            c.skew(-0.1f, 0f)
            var x = startX
            for (ch in text) {
                if (ch.isDigit()) {
                    val segs = SEG[ch - '0']
                    for (s in segs) seg(c, s, x, x + dw, -dh, -dh / 2f, 0f, t * 0.6f)
                } else if (ch == '\'') {
                    c.drawLine(x + dw * 0.25f, -dh, x + dw * 0.1f, -dh * 0.7f, p)
                }
                x += adv(ch, dw, gap)
            }
            c.restore()
        }
    }

    /** VHS ("PLAY" + time/date) or camcorder (REC dot + battery + time/date). */
    private fun videoDate(c: Canvas, w: Float, h: Float, camcorder: Boolean) {
        val m = minOf(w, h)
        val ts = m * 0.045f
        val now = Date()
        p.reset()
        p.isAntiAlias = true
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        p.textSize = ts
        p.color = Color.WHITE
        p.setShadowLayer(ts * 0.1f, ts * 0.06f, ts * 0.06f, Color.argb(180, 0, 0, 0))
        c.drawText(SimpleDateFormat("h:mm a", Locale.US).format(now), m * 0.06f, h - m * 0.12f, p)
        c.drawText(SimpleDateFormat("MM/dd/yyyy", Locale.US).format(now), m * 0.06f, h - m * 0.07f, p)

        val topY = m * 0.09f
        if (camcorder) {
            val on = (System.currentTimeMillis() / 600L) % 2L == 0L
            if (on) {
                p.clearShadowLayer()
                p.color = Color.rgb(235, 30, 30)
                c.drawCircle(m * 0.075f, topY - ts * 0.3f, ts * 0.35f, p)
            }
            p.setShadowLayer(ts * 0.1f, ts * 0.06f, ts * 0.06f, Color.argb(180, 0, 0, 0))
            p.color = Color.WHITE
            c.drawText("REC", m * 0.115f, topY, p)
            // battery
            val bx = w - m * 0.06f - ts * 1.6f
            p.clearShadowLayer()
            p.style = Paint.Style.STROKE
            p.strokeWidth = ts * 0.08f
            c.drawRect(bx, topY - ts * 0.8f, bx + ts * 1.5f, topY, p)
            p.style = Paint.Style.FILL
            c.drawRect(bx + ts * 1.5f, topY - ts * 0.5f, bx + ts * 1.65f, topY - ts * 0.3f, p)
            c.drawRect(bx + ts * 0.12f, topY - ts * 0.68f, bx + ts * 1.0f, topY - ts * 0.12f, p)
        } else {
            path.reset()
            path.moveTo(m * 0.06f, topY - ts * 0.8f)
            path.lineTo(m * 0.06f, topY)
            path.lineTo(m * 0.06f + ts * 0.75f, topY - ts * 0.4f)
            path.close()
            p.clearShadowLayer()
            c.drawPath(path, p)
            p.setShadowLayer(ts * 0.1f, ts * 0.06f, ts * 0.06f, Color.argb(180, 0, 0, 0))
            c.drawText("PLAY", m * 0.06f + ts * 1.1f, topY, p)
        }
    }

    // ------------------------------------------------------------ frames

    private fun polaroid(c: Canvas, w: Float, h: Float) {
        val side = w * 0.05f
        val bottom = w * 0.2f
        p.reset()
        p.color = Color.rgb(246, 243, 236)
        c.drawRect(0f, 0f, w, side, p)
        c.drawRect(0f, 0f, side, h, p)
        c.drawRect(w - side, 0f, w, h, p)
        c.drawRect(0f, h - bottom, w, h, p)
    }

    private fun blackBorder(c: Canvas, w: Float, h: Float) {
        val b = minOf(w, h) * 0.035f
        p.reset()
        p.color = Color.BLACK
        c.drawRect(0f, 0f, w, b, p)
        c.drawRect(0f, h - b, w, h, p)
        c.drawRect(0f, 0f, b, h, p)
        c.drawRect(w - b, 0f, w, h, p)
    }

    private fun rounded(c: Canvas, w: Float, h: Float) {
        val inset = minOf(w, h) * 0.025f
        p.reset()
        p.color = Color.BLACK
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, w, h, Path.Direction.CW)
        path.addRoundRect(RectF(inset, inset, w - inset, h - inset), w * 0.07f, w * 0.07f, Path.Direction.CW)
        c.drawPath(path, p)
    }

    private fun filmstrip(c: Canvas, w: Float, h: Float) {
        val bar = w * 0.09f
        p.reset()
        p.color = Color.rgb(12, 11, 10)
        c.drawRect(0f, 0f, bar, h, p)
        c.drawRect(w - bar, 0f, w, h, p)
        c.drawRect(0f, 0f, w, h * 0.012f, p)
        c.drawRect(0f, h - h * 0.012f, w, h, p)
        val hw = bar * 0.5f
        val hh = hw * 1.3f
        val step = hh * 2.1f
        p.color = Color.rgb(222, 208, 168)
        var y = step * 0.5f
        while (y < h) {
            c.drawRoundRect(RectF(bar * 0.25f, y, bar * 0.25f + hw, y + hh), hw * 0.25f, hw * 0.25f, p)
            c.drawRoundRect(RectF(w - bar * 0.25f - hw, y, w - bar * 0.25f, y + hh), hw * 0.25f, hw * 0.25f, p)
            y += step
        }
    }
}

/** Transparent view that sits on top of the camera preview and shows the overlays live. */
class OverlayView(ctx: Context) : View(ctx) {

    var look: Look = Presets.original
        set(value) {
            field = value
            invalidate()
        }

    /** Returns a small snapshot (w x h) of the raw camera preview, used for the live glow. */
    var sampler: ((Int, Int) -> Bitmap?)? = null

    private val renderer = OverlayRenderer()
    private val rnd = Random()
    private val tick = Runnable { invalidate() }
    private var bloomBmp: Bitmap? = null
    private var lastBloom = 0L
    private val bloomPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun updateBloom(l: Look) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBloom < 120L) return
        lastBloom = now
        val sw = maxOf(1, width / 10)
        val sh = maxOf(1, height / 10)
        val raw = try { sampler?.invoke(sw, sh) } catch (e: Exception) { null } ?: return
        val th = ColorMatrix(FilterEngine.colorMatrix(l))
        val k = 2.4f
        val o = -k * 140f
        th.postConcat(ColorMatrix(floatArrayOf(
            k, 0f, 0f, 0f, o,
            0f, k, 0f, 0f, o,
            0f, 0f, k, 0f, o,
            0f, 0f, 0f, 1f, 0f
        )))
        val bright = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val tp = Paint(Paint.FILTER_BITMAP_FLAG)
        tp.colorFilter = ColorMatrixColorFilter(th)
        Canvas(bright).drawBitmap(raw, 0f, 0f, tp)
        val tiny = Bitmap.createScaledBitmap(bright, maxOf(1, sw / 4), maxOf(1, sh / 4), true)
        val soft = Bitmap.createScaledBitmap(tiny, sw, sh, true)
        if (tiny !== soft) tiny.recycle()
        bright.recycle()
        if (raw !== bright) raw.recycle()
        bloomBmp?.recycle()
        bloomBmp = soft
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val l = look
        val w = width.toFloat()
        val h = height.toFloat()
        if (l.bloom > 0f) {
            updateBloom(l)
            val b = bloomBmp
            if (b != null && !b.isRecycled) {
                bloomPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                bloomPaint.alpha = (l.bloom * 255f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(b, null, RectF(0f, 0f, w, h), bloomPaint)
            }
        }
        renderer.draw(canvas, w, h, l, rnd.nextLong())
        removeCallbacks(tick)
        if (l.grain > 0f || l.dust > 0f || l.bloom > 0f || l.date == DateStyle.CAMCORDER) {
            postDelayed(tick, 110)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
}
