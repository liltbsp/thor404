package com.merchdept.thor404

import android.graphics.Paint
import android.graphics.Path
import kotlin.math.min

/**
 * FLAT Y2K style: late-90s / early-2000s vector graphic design. Flat colour fields, thick dark
 * outlines, chamfered corners (top-left and bottom-right cut), hard sticker shadows, circuit-track
 * bands, chevron arrows, barcode ticks, hazard stripes and tiny corporate type. No gradients.
 * Uses its own light palettes (see Theme.FLAT).
 */
object Flat {
    val on: Boolean get() = Theme.style == Theme.FLAT_Y2K

    private val WHITE = 0xFFFFFFFF.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER }
    private val path = Path()

    private fun lum(c: Int): Float = (0.3f * ((c shr 16) and 255) + 0.59f * ((c shr 8) and 255) + 0.11f * (c and 255)) / 255f

    /** Ink that reads on [c]: white on dark/saturated colours, the outline colour on light ones. */
    fun inkOn(c: Int): Int = if (lum(c) < 0.62f) WHITE else Pal.BORDER

    /** A rectangle with its top-left and bottom-right corners cut at 45 degrees. */
    fun chamfer(l: Float, t: Float, r: Float, b: Float, radius: Float): Path {
        val c = min(radius * 1.2f, min(r - l, b - t) / 3f).coerceAtLeast(0f)
        path.reset()
        path.moveTo(l + c, t)
        path.lineTo(r, t)
        path.lineTo(r, b - c)
        path.lineTo(r - c, b)
        path.lineTo(l, b)
        path.lineTo(l, t + c)
        path.close()
        return path
    }

    fun box(g: Gfx, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float) {
        val w = r - l
        val h = b - t
        g.mark(l, t, r + 3f, b + 3f, false)
        if (w < 12f || h < 10f) {
            fill.color = color
            g.c.drawRect(l, t, r, b, fill)
            return
        }
        val surface = color == Pal.PANEL || color == Pal.BAR || color == Pal.LINE || color == Pal.BG ||
            color == Pal.RUB || color == Pal.RUB_D || color == Pal.RUB_M
        val outline = w > 16f && h > 14f
        if (!surface && outline) {
            // hard sticker shadow under anything lit
            g.c.save()
            g.c.translate(3f, 3f)
            fill.color = Pal.BORDER
            g.c.drawPath(chamfer(l, t, r, b, radius), fill)
            g.c.restore()
        }
        fill.color = Backdrop.seeSurface(color)
        g.c.drawPath(chamfer(l, t, r, b, radius), fill)
        if (outline) {
            stroke.color = Pal.BORDER
            stroke.strokeWidth = if (min(w, h) > 40f) 2.5f else 2f
            g.c.drawPath(chamfer(l + 1f, t + 1f, r - 1f, b - 1f, radius), stroke)
        }
    }

    fun outline(g: Gfx, l: Float, t: Float, r: Float, b: Float, color: Int, width: Float, radius: Float) {
        stroke.color = if (color == Pal.LINE) Pal.BORDER else color
        stroke.strokeWidth = maxOf(2f, width)
        g.c.drawPath(chamfer(l, t, r, b, radius), stroke)
    }

    fun button(g: Gfx, l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean, onColor: Int, size: Float) {
        box(g, l, t, r, b, if (on) onColor else Pal.PANEL, 8f)
        g.label(label, (l + r) / 2f, (t + b) / 2f + size / 3f, size, if (on) inkOn(onColor) else Pal.TEXT, Paint.Align.CENTER, true)
    }

    fun circle(g: Gfx, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        g.c.drawCircle(x, y, r, fill)
        stroke.color = Pal.BORDER
        stroke.strokeWidth = 2f
        g.c.drawCircle(x, y, r, stroke)
    }

    // ---------------------------------------------------------------- backdrop graphics

    /** The flat field, with a halftone patch and barcode ticks right at the edges. */
    fun background(g: Gfx, w: Float, h: Float, now: Long, top: Boolean) {
        val c = g.c
        fill.color = Pal.BG
        c.drawRect(0f, 0f, w, h, fill)
        for (row in 0 until 7) for (col in 0 until 12) {
            val rad = 3f * (1f - col / 12f) * (1f - row / 9f)
            if (rad < 0.4f) continue
            fill.color = Pal.alpha(Pal.BORDER, 34)
            c.drawCircle(w - 18f - col * 10f, 44f + row * 10f, rad, fill)
        }
        var x = 30f
        var i = 0
        while (x < w - 30f) {
            val bw = floatArrayOf(2f, 1f, 4f, 1f, 2f, 6f, 1f, 3f)[i % 8]
            fill.color = Pal.alpha(Pal.BORDER, 170)
            if (i % 11 != 10) c.drawRect(x, h - 8f, x + bw, h - 4f, fill)
            x += bw + floatArrayOf(2f, 3f, 2f, 5f, 2f, 2f, 7f, 3f)[i % 8]
            i++
        }
    }

    // ---- graphic "stickers" placed only in empty space, after the interface is drawn
    private class Spot(var type: Int = 0, var x: Float = 0f, var y: Float = 0f)
    private val spots = HashMap<Boolean, Array<Spot>>()
    private val spotN = HashMap<Boolean, Int>()
    private val spotAt = HashMap<Boolean, Long>()
    private val spotMarks = HashMap<Boolean, Int>()
    // width, height of each sticker type: track, chevrons, dots, hazard, tag
    private val SW = floatArrayOf(190f, 170f, 64f, 34f, 150f)
    private val SH = floatArrayOf(92f, 22f, 16f, 34f, 12f)

    fun stickers(g: Gfx, w: Float, h: Float, now: Long, top: Boolean) {
        val arr = spots.getOrPut(top) { Array(6) { Spot() } }
        if (now - (spotAt[top] ?: 0L) > 700 || spotMarks[top] != g.marks) {
            spotAt[top] = now
            spotMarks[top] = g.marks
            g.buildOccupancy(w, h)
            var n = 0
            for ((order, type) in intArrayOf(0, 1, 3, 2, 4, 3).withIndex()) {
                val sw = SW[type]
                val sh = SH[type]
                var found = false
                // alternate the scan direction so stickers spread out
                val fromRight = order % 2 == 0
                var y = h - 16f - sh
                while (y > 40f && !found) {
                    var x = if (fromRight) w - 16f - sw else 16f
                    while ((if (fromRight) x > 16f else x < w - 16f - sw) && !found) {
                        val clear = g.free(x - 8f, y - 8f, x + sw + 8f, y + sh + 8f) &&
                            (0 until n).none { k -> val o = arr[k]; x < o.x + SW[o.type] + 14f && x + sw + 14f > o.x && y < o.y + SH[o.type] + 14f && y + sh + 14f > o.y }
                        if (clear) {
                            arr[n].type = type; arr[n].x = x; arr[n].y = y
                            n++
                            found = true
                        }
                        x += if (fromRight) -16f else 16f
                    }
                    y -= 14f
                }
                if (n >= arr.size) break
            }
            spotN[top] = n
        }
        val t = now / 1000f
        for (k in 0 until (spotN[top] ?: 0)) {
            val o = arr[k]
            when (o.type) {
                0 -> track(g, o.x, o.y, SW[0], SH[0])
                1 -> {
                    val shift = (t * 14f) % 26f
                    g.c.save()
                    g.c.clipRect(o.x, o.y - 2f, o.x + SW[1], o.y + SH[1] + 2f)
                    for (i in -1 until 6) chevron(g, o.x + i * 26f + shift, o.y + 3f, 16f, Pal.BORDER)
                    g.c.restore()
                }
                2 -> {
                    stroke.strokeWidth = 2f
                    stroke.color = Pal.BORDER
                    for (i in 0 until 3) g.c.drawCircle(o.x + 8f + i * 22f, o.y + 8f, 6f, stroke)
                    fill.color = Pal.OR
                    g.c.drawCircle(o.x + 8f + ((t * 2f).toInt() % 3) * 22f, o.y + 8f, 3f, fill)
                }
                3 -> hazard(g, o.x + SW[3] / 2f, o.y + SH[3] / 2f, SW[3])
                4 -> g.label(if (top) "THOR-404 // SAMPLING SYSTEMS™" else "I/O DEVICE · FLAT EDITION", o.x, o.y + 10f, 8.5f, Pal.BORDER, bold = true)
            }
        }
    }

    /** A piece of circuit track: white road, dark kerbs, a 45-degree bend. */
    private fun track(g: Gfx, x: Float, y: Float, w: Float, h: Float) {
        g.c.save()
        g.c.clipRect(x, y, x + w, y + h)
        path.reset()
        path.moveTo(x - 10f, y + h - 18f)
        path.lineTo(x + w * 0.42f, y + h - 18f)
        path.lineTo(x + w * 0.42f + (h - 36f), y + 18f)
        path.lineTo(x + w + 10f, y + 18f)
        for ((sw, col) in arrayOf(30f to Pal.BORDER, 22f to Pal.PANEL, 8f to Pal.BORDER, 4f to Pal.BAR)) {
            stroke.strokeWidth = sw
            stroke.color = col
            g.c.drawPath(path, stroke)
        }
        g.c.restore()
        fill.color = Pal.BORDER
        g.c.drawCircle(x + w - 6f, y + 18f, 5f, fill)
    }

    /** "↗" style chevron arrow. */
    fun chevron(g: Gfx, x: Float, y: Float, s: Float, color: Int) {
        path.reset()
        path.moveTo(x, y + s)
        path.lineTo(x + s * 0.62f, y + s * 0.38f)
        path.lineTo(x + s * 0.18f, y + s * 0.38f)
        path.lineTo(x + s * 0.18f, y)
        path.lineTo(x + s, y)
        path.lineTo(x + s, y + s * 0.82f)
        path.lineTo(x + s * 0.82f, y + s * 0.82f)
        path.lineTo(x + s * 0.82f, y + s * 0.38f + 2f)
        path.lineTo(x + s * 0.2f, y + s)
        path.close()
        fill.color = color
        g.c.drawPath(path, fill)
    }

    /** Square of diagonal hazard stripes in the accent colour. */
    fun hazard(g: Gfx, cx: Float, cy: Float, s: Float) {
        val c = g.c
        c.save()
        c.clipRect(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
        fill.color = Pal.BG
        c.drawRect(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f, fill)
        stroke.color = Pal.OR
        stroke.strokeWidth = s / 7f
        var k = -s
        while (k < s) {
            c.drawLine(cx - s / 2f + k, cy + s / 2f, cx - s / 2f + k + s, cy - s / 2f, stroke)
            k += s / 3.5f
        }
        c.restore()
    }

    /** Thin print border around each screen. */
    fun frame(g: Gfx, w: Float, h: Float) {
        stroke.color = Pal.BORDER
        stroke.strokeWidth = 3f
        g.c.drawRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, stroke)
    }
}
