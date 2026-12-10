package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** The mode menu (Select). */
class MenuUI : ModeUI() {
    private val items = arrayOf(
        "PERFORM" to "pads + stick FX",
        "SAMPLE EDIT" to "chop, trim, stretch",
        "SEQUENCER" to "patterns + song",
        "PIANO ROLL" to "play pads as keys",
        "MIXER" to "levels, sends, FX",
        "FX" to "pick stick effects",
        "STEMS" to "split drums / bass",
        "FILES" to "packs + projects",
        "PLAYLIST" to "arrange clips",
        "PATTERN SEQ" to "chain patterns",
        "SAVE" to "save as new project",
        "SETTINGS" to "themes, mic, buttons",
        "NOVA SYNTH" to "wavetable synth",
        "NEW PROJECT" to "start a clean session",
        "DIG" to "crate digging",
        "HI-SCORE" to "game lead synth"
    )
    private val hints = arrayOf("SHIFT+A", "SHIFT+Y", "SHIFT+X", "", "SHIFT+B", "", "", "SHIFT+SEL", "SHIFT+X ×3", "SHIFT+X ×2", "", "", "", "", "", "")
    private var sel = 0

    override fun onEnter() {}

    private fun choose(i: Int) {
        when (i) {
            in 0..6 -> Modes.go(i)
            7 -> {
                Thor.menuOpen = false
                Browser.toggle()
            }
            8 -> Modes.go(ModeId.PLAYLIST)
            9 -> Modes.go(ModeId.SONG)
            10 -> {
                Thor.menuOpen = false
                Browser.saveProject()
            }
            11 -> Modes.go(ModeId.SETTINGS)
            12 -> Modes.go(ModeId.SYNTH)
            13 -> {
                Thor.menuOpen = false
                Project.askNew()
            }
            14 -> Modes.go(ModeId.DIG)
            15 -> Modes.go(ModeId.HISCORE)
        }
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "MENU")
        val w = (932f - 3f * 12f) / 4f
        val h = (482f - 3f * 10f) / 4f
        for ((i, it) in items.withIndex()) {
            val l = 14f + (i % 4) * (w + 12f)
            val t = 44f + (i / 4) * (h + 10f)
            val on = i == sel
            val current = (i < 7 && i == Thor.mode) || (i == 9 && Thor.mode == ModeId.SONG) || (i == 8 && Thor.mode == ModeId.PLAYLIST) || (i == 12 && Thor.mode == ModeId.SYNTH) || (i == 14 && Thor.mode == ModeId.DIG) || (i == 15 && Thor.mode == ModeId.HISCORE)
            g.box(l, t, l + w, t + h, if (on) Pal.OR else Pal.PANEL, 10f)
            g.outline(l, t, l + w, t + h, if (current) Pal.OR2 else Pal.LINE, if (current) 2f else 1f, 10f)
            g.pixel(it.first, l + 16f, t + 48f, 40f, if (on) Pal.BG else Pal.OR)
            g.label(it.second, l + 16f, t + 64f, 11f, if (on) Pal.BG else Pal.TEXT2)
            if (hints[i].isNotEmpty()) g.label(hints[i], l + w - 12f, t + h - 14f, 10f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT, true)
        }
    }

    override fun drawBottom(g: Gfx, now: Long) {
        val w = (512f - 3f * 8f) / 4f
        val h = (548f - 14f - 3f * 8f) / 4f
        for ((i, it) in items.withIndex()) {
            val l = 14f + (i % 4) * (w + 8f)
            val t = 14f + (i / 4) * (h + 8f)
            g.button(l, t, l + w, t + h, it.first, i == sel, Pal.OR, 12f)
        }
        Common.footer(g, arrayOf("CLOSE"), { true })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (Common.footerHit(x, y, 1) == 0) {
            Thor.menuOpen = false
            return
        }
        val w = (512f - 3f * 8f) / 4f
        val h = (548f - 14f - 3f * 8f) / 4f
        val col = ((x - 14f) / (w + 8f)).toInt()
        val row = ((y - 14f) / (h + 8f)).toInt()
        if (col in 0..3 && row in 0..3 && row * 4 + col < items.size) {
            sel = row * 4 + col
            choose(sel)
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val w = (932f - 3f * 12f) / 4f
        val h = (482f - 3f * 10f) / 4f
        val col = ((x - 14f) / (w + 12f)).toInt()
        val row = ((y - 44f) / (h + 10f)).toInt()
        if (col in 0..3 && row in 0..3) {
            sel = row * 4 + col
            choose(sel)
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> sel = (sel + items.size - 1) % items.size
            KeyEvent.KEYCODE_DPAD_RIGHT -> sel = (sel + 1) % items.size
            KeyEvent.KEYCODE_DPAD_UP -> sel = (sel + items.size - 4) % items.size
            KeyEvent.KEYCODE_DPAD_DOWN -> sel = (sel + 4) % items.size
            KeyEvent.KEYCODE_BUTTON_A -> choose(sel)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> Thor.menuOpen = false
        }
        return true
    }
}
