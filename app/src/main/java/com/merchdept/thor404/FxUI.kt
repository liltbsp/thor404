package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** Draws and hit-tests the effect grid for one category (shared by the FX page and the picker). */
object FxGrid {
    fun tabs(g: Gfx, l: Float, t: Float, r: Float, b: Float, cat: Int) {
        val n = FxLib.CATS.size
        val w = (r - l - (n - 1) * 6f) / n
        for (i in 0 until n) {
            val x = l + i * (w + 6f)
            g.box(x, t, x + w, b, if (i == cat) Pal.OR else Pal.PANEL, 6f)
            if (i != cat) g.outline(x, t, x + w, b, Pal.BORDER, 1f, 6f)
            g.label(FxLib.CATS[i], x + w / 2f, (t + b) / 2f + 4f, 10.5f, if (i == cat) Pal.BG else Pal.TEXT, Paint.Align.CENTER, true)
        }
    }

    fun tabHit(x: Float, l: Float, r: Float): Int {
        val n = FxLib.CATS.size
        val w = (r - l - (n - 1) * 6f) / n
        val i = ((x - l) / (w + 6f)).toInt()
        return if (i in 0 until n) i else -1
    }

    fun grid(g: Gfx, l: Float, t: Float, r: Float, b: Float, cat: Int, cursor: Int, cols: Int, small: Boolean) {
        val list = FxLib.inCat(cat)
        val rows = (list.size + cols - 1) / cols
        val w = (r - l - (cols - 1) * 6f) / cols
        val h = (b - t - (rows - 1) * 6f) / rows
        for ((k, fx) in list.withIndex()) {
            val x = l + (k % cols) * (w + 6f)
            val y = t + (k / cols) * (h + 6f)
            val on = fx == cursor
            g.box(x, y, x + w, y + h, if (on) Pal.OR else Pal.PANEL, 8f)
            g.outline(x, y, x + w, y + h, if (on) Pal.OR else Pal.BORDER, 1f, 8f)
            val info = FxLib.ALL[fx]
            g.label(g.fit(info.name, if (small) 13 else 16), x + 10f, y + (if (small) h / 2f + 4f else 22f), if (small) 11.5f else 12.5f, if (on) Pal.BG else Pal.TEXT, bold = true)
            if (!small) g.label(g.fit(info.help, 24), x + 10f, y + 40f, 9.5f, if (on) Pal.BG else Pal.DIM)
            val tags = buildList {
                if (FxCfg.slot1 == fx) add("FX1")
                if (FxCfg.slot2 == fx) add("FX2")
                if (FxCfg.inputFx == fx) add("IN")
            }.joinToString(" ")
            if (tags.isNotEmpty()) g.label(tags, x + w - 8f, y + h - 8f, 9f, if (on) Pal.BG else Pal.OR2, Paint.Align.RIGHT, true)
        }
    }

    fun gridHit(x: Float, y: Float, l: Float, t: Float, r: Float, b: Float, cat: Int, cols: Int): Int {
        val list = FxLib.inCat(cat)
        val rows = (list.size + cols - 1) / cols
        val w = (r - l - (cols - 1) * 6f) / cols
        val h = (b - t - (rows - 1) * 6f) / rows
        if (x < l || x > r || y < t || y > b) return -1
        val c = ((x - l) / (w + 6f)).toInt()
        val rr = ((y - t) / (h + 6f)).toInt()
        val k = rr * cols + c
        return list.getOrElse(k) { -1 }
    }

    /** Cursor movement: left/right through every effect, up/down a row (4 wide) or to the next category. */
    fun move(cursor: Int, dx: Int, dy: Int, cols: Int): Int {
        val n = FxLib.ALL.size
        if (dx != 0) return ((cursor.coerceAtLeast(0) + dx) % n + n) % n
        val c = cursor.coerceAtLeast(0)
        val list = FxLib.inCat(FxLib.ALL[c].cat)
        val k = list.indexOf(c) + dy * cols
        return if (k in list.indices) list[k] else {
            val cat = ((FxLib.ALL[c].cat + dy) % FxLib.CATS.size + FxLib.CATS.size) % FxLib.CATS.size
            FxLib.inCat(cat).first()
        }
    }
}

/** FX page: browse the library, assign effects to FX1 / FX2 / mic input, play them on the touch pad. */
class FxUI : ModeUI() {
    private var cursor = 0
    private var touchId = -1
    private val footer = arrayOf("FX1", "FX2", "INPUT", "LATCH", "MIC MON", "BACK")

    private fun target(): Int = FxCfg.focus

    override fun onEnter() {
        val t = FxCfg.typeOf(target())
        if (t >= 0) cursor = t
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "FX")
        val cat = FxLib.ALL[cursor].cat
        FxGrid.tabs(g, 14f, 40f, 640f, 70f, cat)
        FxGrid.grid(g, 14f, 78f, 640f, 412f, cat, cursor, 4, false)
        val info = FxLib.ALL[cursor]
        g.box(14f, 420f, 640f, 526f, Pal.PANEL)
        g.outline(14f, 420f, 640f, 526f, Pal.LINE)
        g.pixel(info.name, 28f, 456f, 34f, Pal.OR)
        g.label(info.help, 28f, 478f, 11f, Pal.TEXT2)
        g.label("X: ${info.x}", 28f, 500f, 11f, Pal.TEXT, bold = true)
        g.label("Y: ${info.y}", 260f, 500f, 11f, Pal.TEXT, bold = true)
        g.label("A assign to ${FxCfg.targetName(target()).substringBefore(" ·")} · Y next target · X latch · SHIFT+◀▶ category", 28f, 518f, 9.5f, Pal.DIM)

        for (t in 0..2) {
            val top = 40f + t * 164f
            val sel = t == target()
            val col = if (t == 1) Pal.BLUE else Pal.OR
            g.box(654f, top, 946f, top + 156f, Pal.PANEL, 8f)
            g.outline(654f, top, 946f, top + 156f, if (sel) col else Pal.LINE, if (sel) 2f else 1f, 8f)
            g.label(FxCfg.targetName(t), 668f, top + 22f, 11f, col, bold = true)
            val type = FxCfg.typeOf(t)
            g.pixel(FxLib.name(type), 668f, top + 52f, 28f, if (type >= 0) Pal.TEXT else Pal.DIM)
            if (type >= 0) {
                g.label("X ${FxLib.ALL[type].x}", 668f, top + 74f, 9.5f, Pal.TEXT2)
                g.label("Y ${FxLib.ALL[type].y}", 668f, top + 90f, 9.5f, Pal.TEXT2)
            }
            val (x, y, latched) = when (t) {
                0 -> Triple(Thor.fx1x, Thor.fx1y, Thor.fx1Latch)
                1 -> Triple(Thor.fx2x, Thor.fx2y, Thor.fx2Latch)
                else -> Triple(FxCfg.inputX, FxCfg.inputY, false)
            }
            g.box(860f, top + 30f, 934f, top + 104f, Pal.BG, 4f)
            g.circle(897f + x * 33f, top + 67f + y * 33f, 5f, col)
            val ro = if (t == 2 && !InputMon.on) "MIC MONITOR OFF" else Thor.engine.readout(t)
            g.label(g.fit(ro, 30), 668f, top + 120f, 10f, Pal.TEXT)
            if (latched) g.label("LATCHED", 932f, top + 22f, 9.5f, col, Paint.Align.RIGHT, true)
            if (t == 2) {
                g.box(668f, top + 132f, 932f, top + 138f, Pal.LINE, 3f)
                g.box(668f, top + 132f, 668f + 264f * Thor.engine.inputLevel.coerceIn(0f, 1f), top + 138f, Pal.OR2, 3f)
            }
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in 40f..70f && x <= 640f) {
            val c = FxGrid.tabHit(x, 14f, 640f)
            if (c >= 0) cursor = FxLib.inCat(c).first()
            return
        }
        if (x <= 640f) {
            val f = FxGrid.gridHit(x, y, 14f, 78f, 640f, 412f, FxLib.ALL[cursor].cat, 4)
            if (f >= 0) {
                cursor = f
                FxCfg.set(target(), f)
            }
            return
        }
        val t = ((y - 40f) / 164f).toInt()
        if (t in 0..2) FxCfg.focus = t
    }

    override fun drawBottom(g: Gfx, now: Long) {
        val t = target()
        val col = if (t == 1) Pal.BLUE else Pal.OR
        g.box(14f, 14f, 526f, 410f, Pal.PANEL, 10f)
        g.outline(14f, 14f, 526f, 410f, col, 1.5f, 10f)
        g.rect(270f, 14f, 271f, 410f, Pal.LINE)
        g.rect(14f, 212f, 526f, 213f, Pal.LINE)
        val type = FxCfg.typeOf(t)
        g.label("TOUCH: ${FxCfg.targetName(t).substringBefore(" ·")} ${FxLib.name(type)}", 26f, 36f, 12.5f, col, bold = true)
        if (type >= 0) {
            g.label("X ${FxLib.ALL[type].x}", 26f, 400f, 10f, Pal.TEXT2)
            g.label("Y ${FxLib.ALL[type].y}", 514f, 400f, 10f, Pal.TEXT2, Paint.Align.RIGHT)
        }
        val (x, y) = when (t) {
            0 -> Thor.fx1x to Thor.fx1y
            1 -> Thor.fx2x to Thor.fx2y
            else -> FxCfg.inputX to FxCfg.inputY
        }
        g.circle(270f + x * 240f, 212f + y * 190f, if (FxCfg.touching) 22f else 14f, col)
        g.pixel(g.fit(if (t == 2 && !InputMon.on) "MIC MONITOR OFF" else Thor.engine.readout(t), 26), 270f, 470f, 34f, Pal.TEXT, Paint.Align.CENTER)
        g.label(if (t == 2) "input FX stays where you leave it" else "lift your finger and the effect lets go", 270f, 500f, 10.5f, Pal.DIM, Paint.Align.CENTER)
        Common.footer(g, footer, { k ->
            when (k) {
                0, 1, 2 -> k == t
                3 -> if (t == 0) Thor.fx1Latch else if (t == 1) Thor.fx2Latch else false
                4 -> InputMon.on
                else -> false
            }
        }, { k -> if (k == 1) Pal.BLUE else Pal.OR })
    }

    private fun touchXY(x: Float, y: Float) {
        val nx = ((x - 270f) / 240f).coerceIn(-1f, 1f)
        val ny = ((y - 212f) / 190f).coerceIn(-1f, 1f)
        when (target()) {
            0 -> { Thor.fx1x = nx; Thor.fx1y = ny }
            1 -> { Thor.fx2x = nx; Thor.fx2y = ny }
            else -> { FxCfg.inputX = nx; FxCfg.inputY = ny }
        }
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.UP) {
            if (id == touchId) {
                touchId = -1
                FxCfg.touching = false
                val t = target()
                val latched = if (t == 0) Thor.fx1Latch else if (t == 1) Thor.fx2Latch else true
                if (!latched) touchXY(270f, 212f)
            }
            return
        }
        if (action == VirtualView.MOVE) {
            if (id == touchId) touchXY(x, y)
            return
        }
        if (y in 14f..410f) {
            touchId = id
            FxCfg.touching = true
            touchXY(x, y)
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> FxCfg.focus = 0
            1 -> FxCfg.focus = 1
            2 -> FxCfg.focus = 2
            3 -> toggleLatch()
            4 -> Thor.toggleMonitor()
            5 -> Modes.go(ModeId.PERFORM)
        }
    }

    private fun toggleLatch() {
        when (target()) {
            0 -> Thor.fx1Latch = !Thor.fx1Latch
            1 -> Thor.fx2Latch = !Thor.fx2Latch
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return code in setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_B)
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> cursor = if (shift) FxGrid.move(cursor, 0, -1, 99) else FxGrid.move(cursor, -1, 0, 4)
            KeyEvent.KEYCODE_DPAD_RIGHT -> cursor = if (shift) FxGrid.move(cursor, 0, 1, 99) else FxGrid.move(cursor, 1, 0, 4)
            KeyEvent.KEYCODE_DPAD_UP -> cursor = FxGrid.move(cursor, 0, -1, 4)
            KeyEvent.KEYCODE_DPAD_DOWN -> cursor = FxGrid.move(cursor, 0, 1, 4)
            KeyEvent.KEYCODE_BUTTON_A -> FxCfg.set(target(), cursor)
            KeyEvent.KEYCODE_BUTTON_Y -> FxCfg.focus = (FxCfg.focus + 1) % 3
            KeyEvent.KEYCODE_BUTTON_X -> toggleLatch()
            KeyEvent.KEYCODE_BUTTON_B -> Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}

/** Quick picker (SHIFT+L3 / SHIFT+R3, or INSERT in the mixer). */
class FxPickerUI : ModeUI() {
    var target = 0
    private var cursor = 0
    private var cat = 0

    fun open(t: Int) {
        target = t
        val cur = FxCfg.typeOf(t)
        cursor = if (cur >= 0) cur else 0
        cat = FxLib.ALL[cursor].cat
        Modes.picker = true
    }

    private fun close() { Modes.picker = false }

    private fun choose(f: Int) {
        FxCfg.set(target, f)
        close()
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "PICK FX")
        cat = FxLib.ALL[cursor].cat
        g.pixel("PICK FX FOR ${FxCfg.targetName(target)}", 14f, 64f, 30f, Pal.OR)
        g.label("now: ${FxLib.name(FxCfg.typeOf(target))}", 946f, 60f, 12f, Pal.TEXT2, Paint.Align.RIGHT, true)
        FxGrid.tabs(g, 14f, 76f, 946f, 104f, cat)
        FxGrid.grid(g, 14f, 112f, 946f, 470f, cat, cursor, 5, false)
        val info = FxLib.ALL[cursor]
        g.label("${info.name}: ${info.help}  ·  X ${info.x}  ·  Y ${info.y}", 14f, 492f, 11f, Pal.TEXT, bold = true)
        g.label("D-PAD move · ▲▼ past the edge changes category · A choose · X turn off · B cancel", 14f, 514f, 10f, Pal.DIM)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in 76f..104f) {
            val c = FxGrid.tabHit(x, 14f, 946f)
            if (c >= 0) cursor = FxLib.inCat(c).first()
            return
        }
        val f = FxGrid.gridHit(x, y, 14f, 112f, 946f, 470f, cat, 5)
        if (f >= 0) choose(f)
    }

    override fun drawBottom(g: Gfx, now: Long) {
        FxGrid.tabs(g, 14f, 14f, 526f, 50f, cat)
        FxGrid.grid(g, 14f, 58f, 526f, 548f, cat, cursor, 3, true)
        Common.footer(g, arrayOf("OFF", "CANCEL"), { false })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in 14f..50f) {
            val c = FxGrid.tabHit(x, 14f, 526f)
            if (c >= 0) cursor = FxLib.inCat(c).first()
            return
        }
        val f = FxGrid.gridHit(x, y, 14f, 58f, 526f, 548f, cat, 3)
        if (f >= 0) {
            choose(f)
            return
        }
        when (Common.footerHit(x, y, 2)) {
            0 -> choose(-1)
            1 -> close()
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> cursor = FxGrid.move(cursor, -1, 0, 5)
            KeyEvent.KEYCODE_DPAD_RIGHT -> cursor = FxGrid.move(cursor, 1, 0, 5)
            KeyEvent.KEYCODE_DPAD_UP -> cursor = FxGrid.move(cursor, 0, -1, 5)
            KeyEvent.KEYCODE_DPAD_DOWN -> cursor = FxGrid.move(cursor, 0, 1, 5)
            KeyEvent.KEYCODE_BUTTON_A -> choose(cursor)
            KeyEvent.KEYCODE_BUTTON_X -> choose(-1)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> close()
        }
        return true
    }
}
