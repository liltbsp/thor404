package com.merchdept.thor404

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * LIQUID GLASS style: deep glowing gradients, translucent glass panels with bright rims,
 * glossy gel accents, and flowing light ribbons drifting behind everything.
 * The ribbon renderer is also used by the WAVE visualizer in Perform.
 */
object Glass {
    val on: Boolean get() = Theme.style == Theme.LIQUID_GLASS

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val edge = Path()
    private val ys1 = FloatArray(97)
    private val ys2 = FloatArray(97)

    /** The hue the glow is built from: the theme accent, or navy blue for low-colour themes (WHITE). */
    fun tint(): Int {
        val c = Pal.OR
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        return if (hsv[1] < 0.22f) 0xFF3D6FB8.toInt() else c
    }

    // ---- cached shaders (rebuilt when the theme or size changes)
    private class Cache(var key: String = "", var base: Shader? = null, var glow: Shader? = null, var band: Shader? = null)
    private val caches = HashMap<String, Cache>()

    private fun cache(w: Float, h: Float): Cache {
        val id = "${w.toInt()}x${h.toInt()}"
        val c = caches.getOrPut(id) { Cache() }
        val key = "${Pal.BG}/${Pal.OR}/${Theme.current}"
        if (c.key != key) {
            c.key = key
            val t = tint()
            // mostly deep and dark, lit from above, like the reference wallpapers
            val dark = Pal.mix(Pal.BG, Pal.BLACK, 0.5f)
            val top = Pal.mix(dark, t, 0.24f)
            c.base = LinearGradient(0f, 0f, 0f, h, intArrayOf(top, Pal.mix(dark, t, 0.07f), Pal.mix(dark, Pal.BLACK, 0.6f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.glow = RadialGradient(w * 0.32f, h * 0.02f, w * 0.75f, intArrayOf(Pal.alpha(t, 95), Pal.alpha(t, 30), Pal.alpha(t, 0)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            val white = 0xFFFFFFFF.toInt()
            c.band = LinearGradient(0f, 0f, w, 0f,
                intArrayOf(Pal.alpha(t, 30), Pal.alpha(t, 150), Pal.alpha(Pal.mix(t, white, 0.7f), 170), Pal.alpha(t, 130), Pal.alpha(t, 20)),
                floatArrayOf(0f, 0.25f, 0.5f, 0.78f, 1f), Shader.TileMode.CLAMP)
        }
        return c
    }

    /** Full-screen backdrop for the Liquid Glass style. [quiet] dims the ribbons (busy screens). */
    fun background(g: Gfx, w: Float, h: Float, now: Long, top: Boolean) {
        val c = cache(w, h)
        paint.shader = c.base
        paint.alpha = 255
        g.c.drawRect(0f, 0f, w, h, paint)
        paint.shader = c.glow
        g.c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val t = now / 1000f
        if (top) {
            ribbon(g, w, h * 0.66f, h * 0.12f, h * 0.10f, t * 0.22f, 0.75f, 1f, c.band, bloom = true)
            ribbon(g, w, h * 0.76f, h * 0.07f, h * 0.06f, t * 0.17f + 2.1f, 0.5f, 1.6f, c.band)
            ribbon(g, w, h * 0.28f, h * 0.06f, h * 0.03f, t * 0.12f + 4.3f, 0.3f, 0.7f, c.band)
        } else {
            ribbon(g, w, h * 0.78f, h * 0.07f, h * 0.06f, t * 0.2f + 1.3f, 0.5f, 1.2f, c.band, bloom = true)
        }
        bokeh(g, w, h, t, if (top) 12 else 7)
    }

    /** A dark gradient panel used behind visualizers in any style. */
    fun backdrop(g: Gfx, l: Float, t: Float, r: Float, b: Float) {
        g.mark(l, t, r, b, true)
        if (Flat.on) {
            // flat colour field with a dark keyline
            paint.shader = null
            paint.color = Pal.BAR
            g.c.drawRect(l, t, r, b, paint)
            return
        }
        val c = cache(r - l, b - t)
        g.c.save()
        g.c.translate(l, t)
        paint.shader = c.base
        paint.alpha = 255
        g.c.drawRect(0f, 0f, r - l, b - t, paint)
        paint.shader = c.glow
        g.c.drawRect(0f, 0f, r - l, b - t, paint)
        paint.shader = null
        g.c.restore()
    }

    fun bandShader(w: Float, h: Float): Shader? = cache(w, h).band

    /**
     * One flowing ribbon across [w]: a band between two wavy curves that twist through each
     * other, filled with a soft gradient and lit along its edges.
     * [amp] moves the centre line, [thick] the ribbon's width, [phase] animates it,
     * [alpha] 0..1 overall strength, [freq] how many swells across the screen.
     * [bump] optional extra displacement per x (0..1 across), e.g. ripples.
     */
    fun ribbon(g: Gfx, w: Float, yBase: Float, amp: Float, thick: Float, phase: Float, alpha: Float, freq: Float,
               shader: Shader?, bump: ((Float) -> Float)? = null, edgeColor: Int = 0xFFFFFFFF.toInt(), bloom: Boolean = false) {
        val n = ys1.size - 1
        val tw = (2 * PI).toFloat()
        for (i in 0..n) {
            val u = i / n.toFloat()
            val x = u * tw * freq
            val center = yBase + amp * (0.62f * sin(x * 0.9f + phase) + 0.28f * sin(x * 1.7f - phase * 1.3f + 1.1f) + 0.1f * sin(x * 3.1f + phase * 2.2f))
            val width = thick * (0.15f + 0.85f * sin(x * 0.55f + phase * 0.8f + 0.6f))
            val extra = bump?.invoke(u) ?: 0f
            ys1[i] = center - width * 0.5f - extra
            ys2[i] = center + width * 0.5f - extra * 0.6f
        }
        if (Flat.on) {
            flatRibbon(g, w, n, alpha, bloom)
            return
        }
        // fill between the curves
        path.reset()
        for (i in 0..n) {
            val x = w * i / n
            if (i == 0) path.moveTo(x, ys1[i]) else path.lineTo(x, ys1[i])
        }
        for (i in n downTo 0) path.lineTo(w * i / n, ys2[i])
        path.close()
        paint.shader = shader
        paint.alpha = (255 * alpha * 0.75f).toInt().coerceIn(0, 255)
        g.c.drawPath(path, paint)
        paint.shader = null
        // edges: wide soft glow + fine bright line
        for ((k, ys) in arrayOf(ys1, ys2).withIndex()) {
            edge.reset()
            for (i in 0..n) {
                val x = w * i / n
                if (i == 0) edge.moveTo(x, ys[i]) else edge.lineTo(x, ys[i])
            }
            val a = if (k == 0) 1f else 0.6f
            strokeP.shader = shader
            if (bloom) {
                // layered bloom: wide and faint to narrow and bright
                for ((wd, al) in arrayOf(22f to 22, 12f to 40, 6f to 80)) {
                    strokeP.strokeWidth = wd
                    strokeP.alpha = (al * alpha * a).toInt().coerceIn(0, 255)
                    g.c.drawPath(edge, strokeP)
                }
            } else {
                strokeP.strokeWidth = 7f
                strokeP.alpha = (90 * alpha * a).toInt().coerceIn(0, 255)
                g.c.drawPath(edge, strokeP)
            }
            strokeP.shader = null
            strokeP.color = Pal.alpha(edgeColor, (220 * alpha * a).toInt())
            strokeP.strokeWidth = if (k == 0) (if (bloom) 2.2f else 1.6f) else 1.1f
            g.c.drawPath(edge, strokeP)
        }
    }

    /** Flat Y2K ribbon: a solid band with thick dark keylines, no glow. */
    private fun flatRibbon(g: Gfx, w: Float, n: Int, alpha: Float, bloom: Boolean) {
        path.reset()
        for (i in 0..n) {
            val x = w * i / n
            if (i == 0) path.moveTo(x, ys1[i]) else path.lineTo(x, ys1[i])
        }
        for (i in n downTo 0) path.lineTo(w * i / n, ys2[i])
        path.close()
        paint.shader = null
        paint.color = when {
            bloom && alpha > 0.7f -> Pal.PANEL
            bloom -> Pal.PALE
            alpha > 0.5f -> Pal.OR
            else -> Pal.OR2
        }
        g.c.drawPath(path, paint)
        strokeP.shader = null
        strokeP.color = Pal.BORDER
        strokeP.strokeWidth = if (bloom) 3f else 2f
        g.c.drawPath(path, strokeP)
    }

    private fun bokeh(g: Gfx, w: Float, h: Float, t: Float, count: Int) {
        val c = tint()
        for (i in 0 until count) {
            val sx = ((i * 0.618034f) % 1f)
            val sy = ((i * 0.381966f + 0.17f) % 1f)
            val x = (sx * w + t * (6f + i % 5 * 3f)) % (w + 60f) - 30f
            val y = sy * h + sin(t * 0.4f + i) * 12f
            val r = 4f + (i * 7 % 11)
            val a = (18 + (i * 13 % 30) * (0.6f + 0.4f * sin(t * 0.7f + i * 1.7f))).toInt()
            g.circle(x, y, r, Pal.alpha(c, a))
            g.ring(x, y, r, Pal.alpha(0xFFFFFFFF.toInt(), a / 2), 1f)
        }
    }

    /** Gaussian bump for a ripple travelling across the ribbon (u and center 0..1). */
    fun gauss(u: Float, center: Float, width: Float): Float {
        val d = (u - center) / width
        return exp(-d * d)
    }

    fun clamp01(v: Float) = max(0f, minOf(1f, v))
}
