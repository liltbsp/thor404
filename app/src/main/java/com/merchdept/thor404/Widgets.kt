package com.merchdept.thor404

import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Touch controls for the VST pages (FORECAST, BREAKER): each frame the page draws its knobs and
 * buttons and registers a [Ctl] for each; drags move values up / down, taps run actions or step values.
 */
class Ctl(
    val l: Float, val t: Float, val r: Float, val b: Float,
    val get: (() -> Float)? = null, val set: ((Float) -> Unit)? = null,
    val tap: (() -> Unit)? = null, val scale: Float = 1f,
    val press: ((Boolean) -> Unit)? = null
)

class CtlSet {
    val list = ArrayList<Ctl>()
    private class Drag(val c: Ctl, val y0: Float, val v0: Float) { var moved = false }
    private val drags = HashMap<Int, Drag>()

    fun clear() = list.clear()
    fun add(c: Ctl) { list.add(c) }
    fun at(x: Float, y: Float): Ctl? = list.lastOrNull { x in it.l..it.r && y in it.t..it.b }

    /** Returns true when the touch landed on a control. */
    fun down(x: Float, y: Float, id: Int): Boolean {
        val c = at(x, y) ?: return false
        c.press?.invoke(true)
        drags[id] = Drag(c, y, c.get?.invoke() ?: 0f)
        return true
    }

    fun move(y: Float, id: Int): Boolean {
        val d = drags[id] ?: return false
        val set = d.c.set ?: return true
        if (!d.moved && abs(y - d.y0) < 8f) return true
        d.moved = true
        set(((d.v0 + (d.y0 - y) / 160f * d.c.scale)).coerceIn(0f, 1f))
        return true
    }

    fun up(id: Int): Boolean {
        val d = drags.remove(id) ?: return false
        d.c.press?.invoke(false)
        if (!d.moved) d.c.tap?.invoke()
        return true
    }

    fun owns(id: Int) = drags.containsKey(id)
}

object W {
    private val path by lazy { Path() }
    private val arcP by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }

    fun arc(g: Gfx, cx: Float, cy: Float, r: Float, from: Float, to: Float, color: Int, w: Float) {
        if (to - from < 0.004f) return
        path.reset()
        val steps = max(2, ((to - from) * 36).toInt())
        for (i in 0..steps) {
            val n = from + (to - from) * i / steps
            val a = (135.0 + 270.0 * n) * PI / 180.0
            val x = cx + (cos(a) * r).toFloat()
            val y = cy + (sin(a) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        arcP.color = color
        arcP.strokeWidth = w
        g.c.drawPath(path, arcP)
    }

    fun panel(g: Gfx, l: Float, t: Float, r: Float, b: Float, title: String = "", right: String = "") {
        g.box(l, t, r, b, Pal.PANEL, 8f)
        g.outline(l, t, r, b, Pal.LINE, 1f, 8f)
        if (title.isNotEmpty()) g.label(title, l + 14f, t + 22f, 11f, Pal.OR, bold = true)
        if (right.isNotEmpty()) g.label(right, r - 14f, t + 22f, 9f, Pal.DIM, Paint.Align.RIGHT)
    }

    /** A knob you drag up / down; [v] is 0..1. */
    fun knob(g: Gfx, cs: CtlSet, cx: Float, cy: Float, r: Float, name: String, value: String,
             get: () -> Float, set: (Float) -> Unit, tap: (() -> Unit)? = null, color: Int = Pal.OR) {
        val v = get().coerceIn(0f, 1f)
        g.mark(cx - r - 10f, cy - r - 10f, cx + r + 10f, cy + r + 38f, true)
        arc(g, cx, cy, r + 6f, 0f, 1f, Pal.LINE, 4.5f)
        arc(g, cx, cy, r + 6f, 0f, v, color, 4.5f)
        g.circle(cx, cy, r, Pal.RUB_D)
        g.ring(cx, cy, r, Pal.RUB_D_B, 1f)
        val a = (135.0 + 270.0 * v) * PI / 180.0
        g.line(cx + (cos(a) * r * 0.3).toFloat(), cy + (sin(a) * r * 0.3).toFloat(), cx + (cos(a) * (r - 4)).toFloat(), cy + (sin(a) * (r - 4)).toFloat(), color, 3f)
        g.label(name, cx, cy + r + 20f, 9f, Pal.TEXT2, Paint.Align.CENTER, true)
        g.label(value, cx, cy + r + 33f, 10f, Pal.TEXT, Paint.Align.CENTER)
        cs.add(Ctl(cx - r - 14f, cy - r - 12f, cx + r + 14f, cy + r + 36f, get, set, tap))
    }

    /** A horizontal fader you drag up / down (or left / right). */
    fun fader(g: Gfx, cs: CtlSet, l: Float, t: Float, r: Float, b: Float, name: String, value: String,
              get: () -> Float, set: (Float) -> Unit, color: Int = Pal.OR) {
        val v = get().coerceIn(0f, 1f)
        g.mark(l - 8f, t - 22f, r + 8f, b + 12f, true)
        g.label(name, l, t - 6f, 9.5f, Pal.TEXT2, bold = true)
        g.label(value, r, t - 6f, 10f, color, Paint.Align.RIGHT, true)
        g.box(l, t, r, b, Pal.RUB_D, (b - t) / 2f)
        g.box(l, t, l + (r - l) * v, b, color, (b - t) / 2f)
        val kx = l + (r - l) * v
        g.circle(kx, (t + b) / 2f, (b - t) * 0.75f, Pal.TEXT)
        cs.add(Ctl(l - 8f, t - 22f, r + 8f, b + 12f, get, set))
    }

    private val starP by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    /** A five-point star (the fonts have no star character). */
    fun star(g: Gfx, cx: Float, cy: Float, r: Float, color: Int, filled: Boolean) {
        path.reset()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (cos(a) * rr).toFloat()
            val y = cy + (sin(a) * rr).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        starP.color = color
        starP.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
        starP.strokeWidth = 2.5f
        starP.strokeJoin = Paint.Join.ROUND
        g.c.drawPath(path, starP)
    }

    fun button(g: Gfx, cs: CtlSet, l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean,
               tap: () -> Unit, color: Int = Pal.OR, size: Float = 12f) {
        g.button(l, t, r, b, label, on, color, size)
        cs.add(Ctl(l, t, r, b, tap = tap))
    }

    /** A button that acts while held (performance pads). */
    fun hold(g: Gfx, cs: CtlSet, l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean,
             press: (Boolean) -> Unit, color: Int = Pal.OR, size: Float = 14f) {
        g.button(l, t, r, b, label, on, color, size)
        cs.add(Ctl(l, t, r, b, press = press))
    }
}
