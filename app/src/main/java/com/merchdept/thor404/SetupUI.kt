package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** MENU > SETUP: teach the extra buttons, swap screens, tap tempo. */
class SetupUI : ModeUI() {
    private var sel = 0
    private val footer = arrayOf("LEARN", "CLEAR", "RESET", "SWAP SCR", "TAP BPM", "DONE")

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "SETUP")
        g.box(14f, 44f, 600f, 526f, Pal.PANEL)
        g.outline(14f, 44f, 600f, 526f, Pal.LINE)
        g.label("EXTRA BUTTONS", 30f, 72f, 14f, Pal.OR, bold = true)
        g.label("FUNCTION", 30f, 96f, 10f, Pal.DIM)
        g.label("BUTTON", 584f, 96f, 10f, Pal.DIM, Paint.Align.RIGHT)
        for ((i, f) in Buttons.FUNCS.withIndex()) {
            val y = 106f + i * 30f
            val on = i == sel
            val learning = Buttons.learning == i
            g.box(24f, y, 590f, y + 27f, if (learning) Pal.RED else if (on) Pal.OR else Pal.BAR, 6f)
            g.label(f, 36f, y + 18f, 12f, if (on || learning) Pal.BG else Pal.TEXT, bold = true)
            val keys = if (learning) "PRESS A BUTTON..." else Buttons.keysFor(i)
            g.label(keys, 578f, y + 18f, 11f, if (on || learning) Pal.BG else Pal.TEXT2, Paint.Align.RIGHT, learning)
        }
        g.box(614f, 44f, 946f, 526f, Pal.PANEL)
        g.outline(614f, 44f, 946f, 526f, Pal.LINE)
        g.label("HOW TO", 628f, 72f, 14f, Pal.OR, bold = true)
        val lines = arrayOf(
            "1. In the Thor's settings, map",
            "   its extra buttons for this app",
            "   (any gamepad button or key).",
            "2. Pick a function here.",
            "3. Press A (or LEARN), then press",
            "   the extra button.",
            "",
            "Defaults: BUTTON C / 1 / F1 = FN",
            "page, BUTTON Z / 2 / F2 = UNDO.",
            "",
            "Home, Back and volume can't be",
            "taken over.",
            "",
            "SWAP SCR flips the two screens."
        )
        for ((i, t) in lines.withIndex()) g.label(t, 628f, 100f + i * 19f, 11f, Pal.TEXT2)
        g.pixel(String.format("%05.1f", Thor.engine.bpm), 628f, 440f, 56f, Pal.OR)
        g.label("BPM · TAP BPM to set by tapping", 628f, 466f, 10f, Pal.DIM)
        g.label("D-PAD pick · A learn · X clear · B done", 628f, 506f, 10f, Pal.DIM)
    }

    override fun drawBottom(g: Gfx, now: Long) {
        val w = (512f - 6f) / 2f
        val h = rowH()
        for ((i, f) in Buttons.FUNCS.withIndex()) {
            val l = 14f + (i % 2) * (w + 6f)
            val t = 14f + (i / 2) * (h + 6f)
            val on = i == sel
            g.box(l, t, l + w, t + h, if (Buttons.learning == i) Pal.RED else if (on) Pal.OR else Pal.PANEL, 8f)
            if (!on) g.outline(l, t, l + w, t + h, Pal.BORDER, 1f, 8f)
            g.label(f, l + 12f, t + 26f, 13f, if (on) Pal.BG else Pal.TEXT, bold = true)
            g.label(Buttons.keysFor(i), l + 12f, t + h - 12f, 10f, if (on) Pal.BG else Pal.TEXT2)
        }
        Common.footer(g, footer, { k -> k == 0 && Buttons.learning >= 0 })
    }

    private fun rowH(): Float {
        val rows = (Buttons.FUNCS.size + 1) / 2
        return (548f - 14f - (rows - 1) * 6f) / rows
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val w = (512f - 6f) / 2f
        val h = rowH()
        if (y in 14f..548f) {
            val col = ((x - 14f) / (w + 6f)).toInt()
            val row = ((y - 14f) / (h + 6f)).toInt()
            val i = row * 2 + col
            if (col in 0..1 && row >= 0 && i < Buttons.FUNCS.size) sel = i
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> learn()
            1 -> clear()
            2 -> Buttons.reset()
            3 -> Thor.onSwapScreens?.invoke()
            4 -> Thor.tapTempo()
            5 -> close()
        }
    }

    private fun learn() {
        Buttons.learning = sel
        Thor.toast("PRESS THE EXTRA BUTTON")
    }

    private fun clear() {
        Buttons.map.entries.removeAll { it.value == sel }
        Buttons.learning = -1
        Thor.toast("${Buttons.FUNCS[sel]} CLEARED")
    }

    private fun close() {
        Buttons.learning = -1
        Modes.setupOpen = false
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        val n = Buttons.FUNCS.size
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> sel = (sel + n - 1) % n
            KeyEvent.KEYCODE_DPAD_DOWN -> sel = (sel + 1) % n
            KeyEvent.KEYCODE_DPAD_LEFT -> sel = (sel + n - 2) % n
            KeyEvent.KEYCODE_DPAD_RIGHT -> sel = (sel + 2) % n
            KeyEvent.KEYCODE_BUTTON_A -> learn()
            KeyEvent.KEYCODE_BUTTON_X -> clear()
            KeyEvent.KEYCODE_BUTTON_Y -> Thor.tapTempo()
            KeyEvent.KEYCODE_BUTTON_B -> if (Buttons.learning >= 0) Buttons.learning = -1 else close()
        }
        return true
    }
}
