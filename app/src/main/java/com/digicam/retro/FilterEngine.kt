package com.digicam.retro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF

object FilterEngine {

    private fun scaleOffset(r: Float, g: Float, b: Float, ro: Float, go: Float, bo: Float) = ColorMatrix(
        floatArrayOf(
            r, 0f, 0f, 0f, ro,
            0f, g, 0f, 0f, go,
            0f, 0f, b, 0f, bo,
            0f, 0f, 0f, 1f, 0f
        )
    )

    /** Colour grade used for BOTH the live preview and the saved photo, so they match. */
    fun colorMatrix(l: Look): ColorMatrix {
        val m = ColorMatrix()
        m.setSaturation(l.sat)

        if (l.toneAmt > 0f && l.tone != 0) {
            val a = l.toneAmt
            val sr = 1f + a * (Color.red(l.tone) / 255f - 1f)
            val sg = 1f + a * (Color.green(l.tone) / 255f - 1f)
            val sb = 1f + a * (Color.blue(l.tone) / 255f - 1f)
            val mx = maxOf(sr, sg, sb)
            m.postConcat(scaleOffset(sr / mx, sg / mx, sb / mx, 0f, 0f, 0f))
        }

        // warmth + tint
        m.postConcat(scaleOffset(1f + l.warm * 0.2f, 1f - l.tint * 0.15f, 1f - l.warm * 0.2f, 0f, 0f, 0f))

        // contrast + brightness
        val s = l.con
        val off = 128f * (1f - s) + l.bri * 255f
        m.postConcat(scaleOffset(s, s, s, off, off, off))

        // fade (lifted blacks)
        if (l.fade > 0f) {
            val k = 1f - l.fade
            val o = l.fade * 90f
            m.postConcat(scaleOffset(k, k, k, o, o, o))
        }

        // shadow colour push
        if (l.liftR != 0f || l.liftG != 0f || l.liftB != 0f) {
            m.postConcat(scaleOffset(1f, 1f, 1f, l.liftR, l.liftG, l.liftB))
        }
        return m
    }

    private fun downscale(src: Bitmap, div: Int): Bitmap {
        val w = maxOf(1, src.width / div)
        val h = maxOf(1, src.height / div)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    /** Applies the full look to a captured photo and returns a new bitmap. */
    fun apply(src: Bitmap, l: Look): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val cm = colorMatrix(l)
        val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())

        val base = Paint(Paint.FILTER_BITMAP_FLAG)
        base.colorFilter = ColorMatrixColorFilter(cm)
        c.drawBitmap(src, 0f, 0f, base)

        // soft focus: blend a heavily downscaled copy over the sharp one
        if (l.blur > 0f) {
            val d = (8 + l.blur * 14f).toInt()
            val s1 = downscale(src, d)
            val s2 = Bitmap.createScaledBitmap(s1, maxOf(1, w / 4), maxOf(1, h / 4), true)
            val bp = Paint(Paint.FILTER_BITMAP_FLAG)
            bp.colorFilter = ColorMatrixColorFilter(cm)
            bp.alpha = (l.blur * 230f).toInt().coerceIn(0, 255)
            c.drawBitmap(s2, null, dst, bp)
            if (s1 !== src) s1.recycle()
            if (s2 !== src) s2.recycle()
        }

        // bloom: blur only the bright parts, add them back with SCREEN
        if (l.bloom > 0f) {
            val sw = maxOf(1, w / 10)
            val sh = maxOf(1, h / 10)
            val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            val th = ColorMatrix(cm)
            th.postConcat(scaleOffset(2.4f, 2.4f, 2.4f, -2.4f * 140f, -2.4f * 140f, -2.4f * 140f))
            val tp = Paint(Paint.FILTER_BITMAP_FLAG)
            tp.colorFilter = ColorMatrixColorFilter(th)
            Canvas(small).drawBitmap(src, null, RectF(0f, 0f, sw.toFloat(), sh.toFloat()), tp)
            val tiny = Bitmap.createScaledBitmap(small, maxOf(1, sw / 4), maxOf(1, sh / 4), true)
            val soft = Bitmap.createScaledBitmap(tiny, sw, sh, true)
            val gp = Paint(Paint.FILTER_BITMAP_FLAG)
            gp.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            gp.alpha = (l.bloom * 255f).toInt().coerceIn(0, 255)
            c.drawBitmap(soft, null, dst, gp)
            small.recycle(); tiny.recycle(); soft.recycle()
        }

        // leaks, vignette, dust, grain, date stamp, frame
        OverlayRenderer().draw(c, w.toFloat(), h.toFloat(), l, System.nanoTime())
        return out
    }
}
