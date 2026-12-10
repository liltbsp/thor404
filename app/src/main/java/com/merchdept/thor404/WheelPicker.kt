package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * A tap-to-open scroll wheel (a drum picker) drawn over the top screen.
 * Drag or fling the list, tap a row to roll to it, tap the middle row (or PICK / A) to choose.
 * D-pad ▲▼ steps, L1 / R1 jump 5, B or a tap outside closes without changing anything.
 */
class WheelPicker {
    var open = false
        private set
    private var title = ""
    private var items: Array<String> = emptyArray()
    private var onPick: (Int) -> Unit = {}

    /** Scroll position in rows (0 = first item in the middle). */
    private var pos = 0f
    private var vel = 0f
    private var target = Float.NaN
    private var dragging = false
    private var moved = false
    private var downY = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var anim = 0f

    // layout (top screen, 960 x 540)
    private val L = 290f
    private val R = 670f
    private val T = 54f
    private val B = 500f
    private val ROW = 46f
    private val LIST_T = T + 52f
    private val LIST_B = B - 64f
    private val CY get() = (LIST_T + LIST_B) / 2f

    fun show(title: String, items: Array<String>, current: Int, onPick: (Int) -> Unit) {
        this.title = title
        this.items = items
        this.onPick = onPick
        pos = current.coerceIn(0, items.size - 1).toFloat()
        vel = 0f
        target = Float.NaN
        dragging = false
        anim = 0f
        open = true
    }

    fun close() { open = false; dragging = false }

    private fun pick() {
        val i = pos.roundToInt().coerceIn(0, items.size - 1)
        close()
        onPick(i)
    }

    private val maxPos get() = (items.size - 1).toFloat()

    fun tick(dt: Float) {
        if (!open) return
        anim = (anim + dt * 8f).coerceAtMost(1f)
        if (dragging) return
        if (!target.isNaN()) {
            pos += (target - pos) * (dt * 14f).coerceAtMost(1f)
            if (abs(target - pos) < 0.002f) { pos = target; target = Float.NaN }
            return
        }
        if (abs(vel) > 0.4f) {
            pos += vel * dt
            vel *= exp(-3.2f * dt)
            if (pos < 0f || pos > maxPos) { vel = 0f; target = pos.coerceIn(0f, maxPos).roundToInt().toFloat() }
        } else {
            vel = 0f
            val snap = pos.roundToInt().coerceIn(0, items.size - 1).toFloat()
            if (snap != pos) target = snap
        }
    }

    fun draw(g: Gfx) {
        if (!open) return
        val a = anim
        g.rect(0f, 0f, 960f, 540f, Pal.alpha(Pal.BG, (190 * a).toInt()))
        val lift = (1f - a) * 24f
        g.box(L, T + lift, R, B + lift, Pal.PANEL, 14f)
        g.outline(L, T + lift, R, B + lift, Pal.OR, 1.5f, 14f)
        g.label(title, L + 22f, T + 32f + lift, 12f, Pal.OR, bold = true)
        g.label("${pos.roundToInt().coerceIn(0, items.size - 1) + 1} / ${items.size}", R - 22f, T + 32f + lift, 10f, Pal.DIM, Paint.Align.RIGHT)

        // the drum: a highlighted middle row, rows above and below shrink and fade
        val cy = CY + lift
        g.box(L + 14f, cy - ROW / 2f, R - 14f, cy + ROW / 2f, Pal.alpha(Pal.OR, 46), 10f)
        g.outline(L + 14f, cy - ROW / 2f, R - 14f, cy + ROW / 2f, Pal.OR, 1f, 10f)
        val first = (pos - 6).toInt().coerceAtLeast(0)
        val last = (pos + 6).toInt().coerceAtMost(items.size - 1)
        for (i in first..last) {
            val d = i - pos
            val ad = abs(d)
            if (ad > 4.6f) continue
            val y = cy + d * ROW * (1f - 0.035f * ad)
            if (y < LIST_T + lift - 4f || y > LIST_B + lift + 4f) continue
            val size = 17f * (1f - 0.09f * ad).coerceAtLeast(0.55f)
            val alpha = (255 * (1f - ad / 4.8f)).toInt().coerceIn(30, 255)
            val col = if (ad < 0.5f) Pal.TEXT else Pal.TEXT2
            g.label(g.fit(items[i].uppercase(), 26), (L + R) / 2f, y + size * 0.36f, size, Pal.alpha(col, alpha), Paint.Align.CENTER, ad < 0.5f)
        }
        // fades at the drum's top and bottom
        for (k in 0 until 6) {
            val h = 10f
            val al = (150 * (1f - k / 6f)).toInt()
            g.rect(L + 2f, LIST_T + lift + k * h - 8f, R - 2f, LIST_T + lift + (k + 1) * h - 8f, Pal.alpha(Pal.PANEL, al))
            g.rect(L + 2f, LIST_B + lift - (k + 1) * h + 8f, R - 2f, LIST_B + lift - k * h + 8f, Pal.alpha(Pal.PANEL, al))
        }
        g.button(L + 18f, B - 52f + lift, (L + R) / 2f - 6f, B - 16f + lift, "CANCEL", false, Pal.OR, 12f)
        g.button((L + R) / 2f + 6f, B - 52f + lift, R - 18f, B - 16f + lift, "PICK", true, Pal.OR, 12f)
    }

    /** Returns true while open (the touch is used). */
    fun touch(x: Float, y: Float, action: Int): Boolean {
        if (!open) return false
        val now = System.nanoTime() / 1_000_000L
        when (action) {
            VirtualView.DOWN -> {
                if (x !in L..R || y !in T..B) { close(); return true }
                if (y >= B - 52f) {
                    if (x < (L + R) / 2f) close() else pick()
                    return true
                }
                dragging = true
                moved = false
                downY = y; lastY = y; lastT = now
                vel = 0f
                target = Float.NaN
            }
            VirtualView.MOVE -> if (dragging) {
                val dy = y - lastY
                if (abs(y - downY) > 8f) moved = true
                if (moved) {
                    var p = pos - dy / ROW
                    if (p < 0f) p = pos - dy / ROW * 0.35f        // rubber band past the ends
                    if (p > maxPos) p = pos - dy / ROW * 0.35f
                    pos = p
                    val t = (now - lastT).coerceAtLeast(1L) / 1000f
                    vel = vel * 0.6f + (-dy / ROW / t) * 0.4f
                }
                lastY = y; lastT = now
            }
            VirtualView.UP -> if (dragging) {
                dragging = false
                if (now - lastT > 80) vel = 0f
                vel = vel.coerceIn(-40f, 40f)
                if (!moved) {
                    // a tap: the middle row picks, any other row rolls to it
                    val d = ((y - CY) / ROW).roundToInt()
                    if (d == 0) pick() else target = (pos.roundToInt() + d).coerceIn(0, items.size - 1).toFloat()
                }
            }
        }
        return true
    }

    /** Returns true while open (the key is used). */
    fun key(code: Int, down: Boolean): Boolean {
        if (!open) return false
        if (!down) return code != KeyEvent.KEYCODE_BUTTON_START
        fun go(n: Int) { vel = 0f; target = ((if (target.isNaN()) pos.roundToInt() else target.toInt()) + n).coerceIn(0, items.size - 1).toFloat() }
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> go(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> go(1)
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_DPAD_LEFT -> go(-5)
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_RIGHT -> go(5)
            KeyEvent.KEYCODE_BUTTON_A -> pick()
            KeyEvent.KEYCODE_BUTTON_B -> close()
            KeyEvent.KEYCODE_BUTTON_START -> return false
        }
        return true
    }
}
