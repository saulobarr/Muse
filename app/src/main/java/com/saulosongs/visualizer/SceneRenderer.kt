package com.saulosongs.visualizer

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Shared scene: preview and MP4 export draw exactly the same frame.
 * Balanced exposure by design: dark plates, capped alphas, no additive stacking.
 */
class SceneRenderer(private val skull: Bitmap, private val logo: Bitmap) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setShadowLayer(12f, 0f, 4f, Color.BLACK)
    }
    private var shakeX = 0f; private var shakeY = 0f; private var lastKickAt = -1f
    private val rng = Random(42)

    fun draw(c: Canvas, w: Int, h: Int, timeSec: Float, bars: FloatArray, bass: Float, kick: Float, title: String) {
        val cx = w / 2f; val cy = h * 0.46f
        val unit = min(w, h).toFloat()
        // Beat shake: random direction, timing/strength from the kick, decays fast.
        if (kick > 0.55f && timeSec - lastKickAt > 0.12f) {
            lastKickAt = timeSec
            val a = rng.nextFloat() * 2f * PI.toFloat()
            shakeX = cos(a) * unit * 0.018f * kick; shakeY = sin(a) * unit * 0.018f * kick
        } else { shakeX *= 0.72f; shakeY *= 0.72f }
        c.save()
        val punch = 1f + kick * 0.035f
        c.translate(cx + shakeX, cy + shakeY); c.scale(punch, punch); c.translate(-cx, -cy)

        c.drawColor(Color.rgb(8, 4, 6))
        drawBackground(c, w, h, timeSec, bass)
        drawMirrorEdges(c, w, h)
        drawParticles(c, w, h, timeSec, bass)
        drawRings(c, cx, cy, unit, kick)
        drawBars(c, cx, cy, unit, bars)
        drawLogo(c, cx, cy, unit, bass, kick)
        c.restore()

        drawGrain(c, w, h, timeSec)
        drawVignette(c, w, h)
        // Title block
        textPaint.textSize = unit * 0.045f
        c.drawText("SAULO SONGS", cx, h * 0.085f, textPaint)
        textPaint.textSize = unit * 0.052f
        val t = title.ifBlank { "MONTAGEM" }.uppercase()
        c.drawText(if (t.length > 34) t.take(34) else t, cx, h * 0.86f, textPaint)
        paint.color = Color.rgb(220, 30, 40)
        c.drawRect(cx - unit * 0.16f, h * 0.885f, cx + unit * 0.16f, h * 0.885f + unit * 0.008f, paint)
    }

    private fun drawBackground(c: Canvas, w: Int, h: Int, t: Float, bass: Float) {
        // Cover-fit skull column, slow one-direction zoom, liquify = sine-warped slices on bass.
        val zoom = 1.08f + (t % 30f) / 30f * 0.10f
        val scale = max(w.toFloat() / skull.width, h.toFloat() / skull.height) * zoom
        val dw = skull.width * scale; val dh = skull.height * scale
        val left = (w - dw) / 2f; val top = (h - dh) / 2f
        paint.colorFilter = PorterDuffColorFilter(Color.rgb(120, 28, 34), PorterDuff.Mode.MULTIPLY)
        paint.alpha = 150
        val slices = 36; val sliceH = dh / slices
        for (i in 0 until slices) {
            val srcTop = (skull.height * i / slices)
            val src = Rect(0, srcTop, skull.width, srcTop + skull.height / slices + 1)
            val warp = sin(i * 0.55f + t * 6f) * bass * w * 0.012f
            val dst = RectF(left + warp, top + i * sliceH, left + dw + warp, top + (i + 1) * sliceH + 1)
            c.drawBitmap(skull, src, dst, paint)
        }
        paint.colorFilter = null; paint.alpha = 255
        paint.color = Color.argb(120, 0, 0, 0); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun drawMirrorEdges(c: Canvas, w: Int, h: Int) {
        paint.color = Color.argb(46, 180, 20, 30)
        val ew = w * 0.07f
        c.drawRect(0f, 0f, ew, h.toFloat(), paint); c.drawRect(w - ew, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun drawParticles(c: Canvas, w: Int, h: Int, t: Float, bass: Float) {
        val r = Random(7)
        for (i in 0 until 90) {
            val x0 = r.nextFloat(); val speed = 0.02f + r.nextFloat() * 0.05f
            val y = 1f - ((r.nextFloat() + t * speed) % 1f)
            val x = x0 + sin(t + i) * 0.008f
            paint.color = Color.argb((60 + bass * 120).toInt().coerceIn(0, 180), 255, 120, 120)
            c.drawCircle(x * w, y * h, 1.5f + r.nextFloat() * 3f, paint)
        }
    }

    private fun drawRings(c: Canvas, cx: Float, cy: Float, unit: Float, kick: Float) {
        if (kick <= 0.05f) return
        paint.style = Paint.Style.STROKE; paint.strokeWidth = unit * 0.006f
        paint.color = Color.argb((kick * 150).toInt(), 255, 60, 70)
        c.drawCircle(cx, cy, unit * (0.34f + (1f - kick) * 0.20f), paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawBars(c: Canvas, cx: Float, cy: Float, unit: Float, bars: FloatArray) {
        val n = bars.size; val r0 = unit * 0.335f
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until n) {
            // Mirror left/right like Avee
            val idx = if (i < n / 2) i * 2 else (n - 1 - i) * 2
            val v = bars[idx.coerceIn(0, n - 1)]
            val ang = (i.toFloat() / n) * 2f * PI.toFloat() - PI.toFloat() / 2f
            val len = unit * (0.02f + v * 0.17f)
            val x0 = cx + cos(ang) * r0; val y0 = cy + sin(ang) * r0
            val x1 = cx + cos(ang) * (r0 + len); val y1 = cy + sin(ang) * (r0 + len)
            paint.strokeWidth = unit * 0.009f
            paint.color = if (v > 0.72f) Color.rgb(255, 45, 55) else Color.WHITE
            paint.alpha = 235
            c.drawLine(x0, y0, x1, y1, paint)
        }
        paint.alpha = 255
    }

    private fun drawLogo(c: Canvas, cx: Float, cy: Float, unit: Float, bass: Float, kick: Float) {
        val discR = unit * 0.315f * (1f + bass * 0.03f)
        // Edge glow, capped alpha (no additive blowout)
        paint.color = Color.argb((50 + kick * 70).toInt(), 255, 30, 45)
        c.drawCircle(cx, cy, discR * 1.06f, paint)
        paint.color = Color.argb(235, 5, 5, 8)
        c.drawCircle(cx, cy, discR, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = unit * 0.005f
        paint.color = Color.argb(160, 255, 70, 80); c.drawCircle(cx, cy, discR, paint)
        paint.style = Paint.Style.FILL
        // Logo padded inside disc: 72% of disc diameter, never cropped.
        val size = discR * 2f * 0.72f * (1f + bass * 0.045f)
        val dst = RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
        if (kick > 0.35f) { // RGB split on kick
            val off = unit * 0.008f * kick
            paint.colorFilter = PorterDuffColorFilter(Color.RED, PorterDuff.Mode.SRC_IN); paint.alpha = 110
            c.drawBitmap(logo, null, RectF(dst.left - off, dst.top, dst.right - off, dst.bottom), paint)
            paint.colorFilter = PorterDuffColorFilter(Color.CYAN, PorterDuff.Mode.SRC_IN)
            c.drawBitmap(logo, null, RectF(dst.left + off, dst.top, dst.right + off, dst.bottom), paint)
            paint.colorFilter = null; paint.alpha = 255
        }
        c.drawBitmap(logo, null, dst, paint)
    }

    private fun drawGrain(c: Canvas, w: Int, h: Int, t: Float) {
        val r = Random((t * 30).toInt())
        paint.color = Color.argb(26, 255, 255, 255)
        repeat(350) { c.drawPoint(r.nextFloat() * w, r.nextFloat() * h, paint) }
    }

    private fun drawVignette(c: Canvas, w: Int, h: Int) {
        val g = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.argb(170, 0, 0, 0)), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
        paint.shader = g; c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint); paint.shader = null
    }
}
