package com.merchdept.thor404

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * CHROME Y2K style: hard, cold, opaque polished metal. Every control is a chrome pill or a
 * chrome-bezelled dark LCD screen (think early-2000s media player skins), lit things are
 * tail-light lenses, and big type is chrome-plated. No translucency: that's Liquid Glass.
 */
object Chrome {
    val on: Boolean get() = Theme.style == Theme.CHROME_Y2K

    private val WHITE = 0xFFFFFFFF.toInt()
    /** Engraved ink for labels sitting on chrome. */
    const val INK = 0xFF1A2029.toInt()
    /** Cold LCD black that screens are made of. */
    private const val LCD = 0xFF0A0F16.toInt()

    // Cold polished chrome, top to bottom, with a hard dark horizon just above the middle.
    private val STOPS = floatArrayOf(0f, 0.16f, 0.40f, 0.47f, 0.54f, 0.80f, 1f)
    private val COLS = intArrayOf(0xFFF8FBFD.toInt(), 0xFFD3DBE3.toInt(), 0xFF97A3B0.toInt(), 0xFF2B333D.toInt(),
        0xFFAAB6C2.toInt(), 0xFFE8EEF3.toInt(), 0xFF7F8B98.toInt())

    private val vCache = HashMap<Long, Shader>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rf = RectF()
    private val path = Path()

    /** Vertical chrome gradient spanning t..b (cached: the layout barely moves). */
    fun vertical(t: Float, b: Float): Shader {
        val key = (t.toInt().toLong() shl 20) or (b.toInt().toLong() and 0xFFFFF)
        return vCache.getOrPut(key) {
            if (vCache.size > 900) vCache.clear()
            LinearGradient(0f, t, 0f, max(b, t + 1f), COLS, STOPS, Shader.TileMode.CLAMP)
        }
    }

    private fun lum(c: Int): Float = (0.3f * ((c shr 16) and 255) + 0.59f * ((c shr 8) and 255) + 0.11f * (c and 255)) / 255f

    private fun isSurface(c: Int) = c == Pal.PANEL || c == Pal.BAR || c == Pal.LINE || c == Pal.RUB || c == Pal.RUB_D || c == Pal.RUB_M

    // ---------------------------------------------------------------- boxes

    fun box(g: Gfx, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float) {
        val w = r - l
        val h = b - t
        val small = w < 12f || h < 10f
        when {
            color == Pal.BG -> well(g, l, t, r, b, radius, small)
            isSurface(color) || lum(color) < 0.14f -> screen(g, l, t, r, b, color, radius, small)
            lum(color) > 0.80f -> metal(g, l, t, r, b, radius, small)
            else -> lens(g, l, t, r, b, color, radius, small)
        }
    }

    /** Solid chrome slab (knobs, caps, pills). */
    fun metal(g: Gfx, l: Float, t: Float, r: Float, b: Float, radius: Float, small: Boolean = false, mark: Boolean = true) {
        if (mark) g.mark(l, t, r, b, false)
        rf.set(l, t, r, b)
        paint.shader = vertical(t, b)
        paint.alpha = 255
        g.c.drawRoundRect(rf, radius, radius, paint)
        paint.shader = null
        if (small) return
        strokeP.strokeWidth = 1f
        strokeP.color = 0xFF39414B.toInt()
        rf.set(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f)
        g.c.drawRoundRect(rf, radius, radius, strokeP)
        strokeP.color = Pal.alpha(WHITE, 200)
        g.c.drawLine(l + radius * 0.8f, t + 1.5f, r - radius * 0.8f, t + 1.5f, strokeP)
    }

    /** Dark LCD screen set into a chrome bezel. */
    private fun screen(g: Gfx, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float, small: Boolean) {
        if (Backdrop.veil < 255 && !small && Backdrop.isSurface(color)) {
            // over a background picture: tinted LCD glass in a thin chrome rim, picture showing through
            g.mark(l, t, r, b, true)
            rf.set(l, t, r, b)
            paint.color = Backdrop.see(Pal.mix(color, LCD, 0.62f))
            g.c.drawRoundRect(rf, radius, radius, paint)
            strokeP.strokeWidth = 2f
            strokeP.color = WHITE
            strokeP.shader = vertical(t, b)
            rf.set(l + 1f, t + 1f, r - 1f, b - 1f)
            g.c.drawRoundRect(rf, radius, radius, strokeP)
            strokeP.shader = null
            return
        }
        if (small) {
            g.mark(l, t, r, b, true)
            rf.set(l, t, r, b)
            paint.color = Pal.mix(color, LCD, 0.5f)
            g.c.drawRoundRect(rf, radius, radius, paint)
            return
        }
        val bz = if (min(r - l, b - t) > 40f) 3f else 2f
        metal(g, l, t, r, b, radius, true, false)
        g.mark(l + bz, t + bz, r - bz, b - bz, true)
        // inner shadow ring then the screen
        rf.set(l + bz, t + bz, r - bz, b - bz)
        val ir = max(1f, radius - bz)
        paint.color = 0xFF05080C.toInt()
        g.c.drawRoundRect(rf, ir, ir, paint)
        rf.set(l + bz + 1f, t + bz + 1.5f, r - bz - 1f, b - bz - 1f)
        val hi = color == Pal.LINE
        paint.color = Pal.mix(Pal.mix(color, LCD, if (hi) 0.35f else 0.62f), Pal.OR, if (hi) 0.10f else 0f)
        g.c.drawRoundRect(rf, ir, ir, paint)
        // glass reflection across the upper part of the screen
        paint.color = Pal.alpha(WHITE, 12)
        rf.set(l + bz + 1f, t + bz + 1.5f, r - bz - 1f, t + bz + (b - t) * 0.34f)
        g.c.drawRoundRect(rf, ir, ir, paint)
        // outer lip
        strokeP.strokeWidth = 1f
        strokeP.color = 0xFF39414B.toInt()
        rf.set(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f)
        g.c.drawRoundRect(rf, radius, radius, strokeP)
    }

    /** Deep recess (meters, tracks, text boxes). */
    private fun well(g: Gfx, l: Float, t: Float, r: Float, b: Float, radius: Float, small: Boolean) {
        g.mark(l, t, r, b, true)
        rf.set(l, t, r, b)
        if (small) {
            paint.color = 0xFF020406.toInt()
            g.c.drawRoundRect(rf, radius, radius, paint)
            strokeP.strokeWidth = 1f
            strokeP.color = 0xFF7E8995.toInt()
            g.c.drawRoundRect(rf, radius, radius, strokeP)
            return
        }
        metal(g, l, t, r, b, radius, true, false)
        rf.set(l + 1.5f, t + 1.5f, r - 1.5f, b - 1.5f)
        paint.color = 0xFF020406.toInt()
        g.c.drawRoundRect(rf, max(1f, radius - 1.5f), max(1f, radius - 1.5f), paint)
    }

    /** Tail-light lens: saturated, lit from inside, ribbed, in a chrome ring. */
    fun lens(g: Gfx, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float, small: Boolean) {
        if (small) {
            rf.set(l, t, r, b)
            paint.color = color
            g.c.drawRoundRect(rf, radius, radius, paint)
            return
        }
        val w = r - l
        val h = b - t
        metal(g, l, t, r, b, radius, true)
        g.mark(l, t, r, b, false)
        val bz = if (min(w, h) > 40f) 3f else 2f
        rf.set(l + bz, t + bz, r - bz, b - bz)
        val ir = max(1f, radius - bz)
        paint.shader = RadialGradient(l + w * 0.38f, t + h * 0.32f, max(w, h) * 0.85f,
            intArrayOf(Pal.mix(color, WHITE, 0.55f), color, Pal.mix(color, Pal.BLACK, 0.5f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = 255
        g.c.drawRoundRect(rf, ir, ir, paint)
        paint.shader = null
        // fine horizontal ribs like a real lamp lens
        if (h > 22f) {
            strokeP.strokeWidth = 1f
            strokeP.color = Pal.alpha(Pal.BLACK, 26)
            var y = t + bz + 3f
            while (y < b - bz - 2f) {
                g.c.drawLine(l + bz + 2f, y, r - bz - 2f, y, strokeP)
                y += 3f
            }
        }
        // hot specular
        paint.color = Pal.alpha(WHITE, 120)
        rf.set(l + w * 0.12f, t + bz + 2f, l + w * 0.12f + min(w * 0.42f, 60f), t + bz + 2f + min(h * 0.18f, 8f))
        g.c.drawRoundRect(rf, 4f, 4f, paint)
    }

    // ---------------------------------------------------------------- buttons, circles, text

    fun button(g: Gfx, l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean, onColor: Int, size: Float) {
        val h = b - t
        val radius = if (h <= 64f) h / 2f else 14f
        if (on) {
            lens(g, l, t, r, b, onColor, radius, false)
            g.label(label, (l + r) / 2f, (t + b) / 2f + size / 3f + 1f, size, Pal.alpha(WHITE, 110), Paint.Align.CENTER, true)
            g.label(label, (l + r) / 2f, (t + b) / 2f + size / 3f, size, Pal.mix(onColor, Pal.BLACK, 0.8f), Paint.Align.CENTER, true)
        } else {
            metal(g, l, t, r, b, radius)
            engraved(g, label, (l + r) / 2f, (t + b) / 2f + size / 3f, size)
        }
    }

    /** Dark ink stamped into chrome, with a light lower lip. */
    fun engraved(g: Gfx, s: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.CENTER) {
        g.label(s, x, y + 1f, size, Pal.alpha(WHITE, 150), align, true)
        g.label(s, x, y, size, INK, align, true)
    }

    fun circle(g: Gfx, x: Float, y: Float, r: Float, color: Int) {
        val light = lum(color) > 0.80f
        paint.shader = if (light) RadialGradient(x - r * 0.35f, y - r * 0.45f, r * 1.5f,
            intArrayOf(WHITE, 0xFFB8C2CC.toInt(), 0xFF3A424C.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        else RadialGradient(x - r * 0.3f, y - r * 0.4f, r * 1.4f,
            intArrayOf(Pal.mix(color, WHITE, 0.6f), color, Pal.mix(color, Pal.BLACK, 0.55f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = 255
        g.c.drawCircle(x, y, r, paint)
        paint.shader = null
        strokeP.strokeWidth = max(1f, r * 0.14f)
        strokeP.shader = vertical(y - r, y + r)
        g.c.drawCircle(x, y, r, strokeP)
        strokeP.shader = null
    }

    /** Chrome-plated display type: metal gradient fill with a dark drop edge. */
    fun chromeText(g: Gfx, s: String, x: Float, y: Float, size: Float, align: Paint.Align, maxW: Float) {
        val p = g.text
        p.typeface = Fonts.chromeWide
        p.textAlign = align
        p.textSize = size
        val w = p.measureText(s)
        if (w > maxW && w > 0f) p.textSize = size * maxW / w
        p.color = 0xE0000000.toInt()
        g.c.drawText(s, x + 1.5f, y + 2f, p)
        val sz = p.textSize
        p.shader = vertical(y - sz * 0.78f, y + sz * 0.05f)
        p.alpha = 255
        g.c.drawText(s, x, y, p)
        p.shader = null
    }

    // ---------------------------------------------------------------- screen dressing

    private val bgCache = HashMap<String, Shader>()

    fun background(g: Gfx, w: Float, h: Float, now: Long, top: Boolean) {
        // polished chrome chassis: vertical bands of light like a rolled metal sheet
        val key = "${w.toInt()}x${h.toInt()}"
        val bands = bgCache.getOrPut("b$key") {
            LinearGradient(0f, 0f, w, 0f,
                intArrayOf(0xFF4E5965.toInt(), 0xFFE6ECF1.toInt(), 0xFF8994A1.toInt(), 0xFFF5F8FA.toInt(), 0xFFC4CDD6.toInt(),
                    0xFFFFFFFF.toInt(), 0xFFA9B4BF.toInt(), 0xFFEEF2F5.toInt(), 0xFF6C7884.toInt(), 0xFF3B4450.toInt()),
                floatArrayOf(0f, 0.04f, 0.09f, 0.2f, 0.42f, 0.58f, 0.76f, 0.9f, 0.96f, 1f), Shader.TileMode.CLAMP)
        }
        val shade = bgCache.getOrPut("s$key") {
            LinearGradient(0f, 0f, 0f, h, intArrayOf(0x40FFFFFF, 0x00FFFFFF, 0x1A3A5A80, 0x66101820),
                floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        }
        paint.shader = bands
        paint.alpha = 255
        g.c.drawRect(0f, 0f, w, h, paint)
        paint.shader = shade
        g.c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        // fine brushing
        strokeP.strokeWidth = 1f
        var y = 2f
        var k = 0
        while (y < h) {
            strokeP.color = if (k % 2 == 0) 0x0CFFFFFF else 0x0A000000
            g.c.drawLine(0f, y, w, y, strokeP)
            y += 3f
            k++
        }
        // cold sky reflection sweeping slowly across
        val t = now / 1000f
        val sx = (t * 40f) % (w + 600f) - 300f
        path.reset()
        path.moveTo(sx, 0f)
        path.lineTo(sx + 160f, 0f)
        path.lineTo(sx + 60f, h)
        path.lineTo(sx - 100f, h)
        path.close()
        paint.color = Pal.alpha(0xFF7FA8E0.toInt(), 28)
        g.c.drawPath(path, paint)
    }

    /** Thick chrome frame around the whole screen, drawn last. */
    fun frame(g: Gfx, w: Float, h: Float) {
        strokeP.shader = vertical(0f, h)
        strokeP.strokeWidth = 8f
        g.c.drawRect(0f, 0f, w, h, strokeP)
        strokeP.strokeWidth = 5f
        rf.set(4f, 4f, w - 4f, h - 4f)
        g.c.drawRoundRect(rf, 14f, 14f, strokeP)
        strokeP.shader = null
        strokeP.strokeWidth = 1f
        strokeP.color = 0xFF20262E.toInt()
        rf.set(6f, 6f, w - 6f, h - 6f)
        g.c.drawRoundRect(rf, 12f, 12f, strokeP)
        // corner screws
        for ((x, y) in listOf(10f to 10f, w - 10f to 10f, 10f to h - 10f, w - 10f to h - 10f)) {
            paint.color = 0xFF59636E.toInt()
            g.c.drawCircle(x, y, 2.2f, paint)
        }
    }

    /** Chrome rail under the status bar. */
    fun rail(g: Gfx, l: Float, t: Float, r: Float, b: Float) {
        paint.shader = vertical(t, b)
        paint.alpha = 255
        g.c.drawRect(l, t, r, b, paint)
        paint.shader = null
    }
}
