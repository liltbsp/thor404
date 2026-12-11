package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** The mode menu (Select). */
class MenuUI : ModeUI() {
    private val mainItems = arrayOf(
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
        "SAVE" to "save the project",
        "SETTINGS" to "themes, mic, buttons",
        "VSTS" to "synths + instruments",
        "NEW PROJECT" to "start a clean session"
    )
    private val mainHints = arrayOf("SHIFT+A", "SHIFT+Y", "SHIFT+X", "", "SHIFT+B", "", "", "SHIFT+SEL", "SHIFT+X ×3", "SHIFT+X ×2", "", "", "5 INSIDE", "")
    /** The VSTS tab: the instruments, each a page of its own. */
    private val vstItems = arrayOf(
        "NOVA SYNTH" to "wavetable synth",
        "HI-SCORE" to "game lead synth + sampler",
        "FORECAST" to "live weather synth",
        "BRAKR" to "break chopper",
        "DIG" to "crate digging",
        "< BACK" to "main menu"
    )
    private val vstModes = intArrayOf(ModeId.SYNTH, ModeId.HISCORE, ModeId.FORECAST, ModeId.BREAKER, ModeId.DIG, -1)
    private var page = 0
    private val items get() = if (page == 1) vstItems else mainItems
    private val hints get() = if (page == 1) arrayOf("VST", "VST", "VST", "VST", "VST", "B") else mainHints
    private var sel = 0

    override fun onEnter() {}

    fun openVsts() { page = 1; sel = 0 }

    private fun choose(i: Int) {
        if (page == 1) {
            val m = vstModes.getOrNull(i) ?: return
            if (m < 0) { page = 0; sel = 12; return }
            page = 0
            sel = 12
            Modes.go(m)
            return
        }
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
            12 -> openVsts()
            13 -> {
                Thor.menuOpen = false
                Project.askNew()
            }
        }
    }

    private fun isCurrent(i: Int): Boolean =
        if (page == 1) vstModes.getOrNull(i)?.let { it >= 0 && it == Thor.mode } == true
        else (i < 7 && i == Thor.mode) || (i == 9 && Thor.mode == ModeId.SONG) || (i == 8 && Thor.mode == ModeId.PLAYLIST) ||
            (i == 12 && Thor.mode in intArrayOf(ModeId.SYNTH, ModeId.HISCORE, ModeId.FORECAST, ModeId.BREAKER, ModeId.DIG))

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, if (page == 1) "MENU · VSTS" else "MENU")
        val w = (932f - 3f * 12f) / 4f
        val h = (482f - 3f * 10f) / 4f
        for ((i, it) in items.withIndex()) {
            val l = 14f + (i % 4) * (w + 12f)
            val t = 44f + (i / 4) * (h + 10f)
            val on = i == sel
            val current = isCurrent(i)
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
        if (page == 1) Common.footer(g, arrayOf("BACK", "CLOSE"), { it == 1 }) else Common.footer(g, arrayOf("CLOSE"), { true })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (page == 1) {
            when (Common.footerHit(x, y, 2)) {
                0 -> { page = 0; sel = 12; return }
                1 -> { page = 0; Thor.menuOpen = false; return }
            }
        } else if (Common.footerHit(x, y, 1) == 0) {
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
        if (col in 0..3 && row in 0..3 && row * 4 + col < items.size) {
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
            KeyEvent.KEYCODE_BUTTON_B -> if (page == 1) { page = 0; sel = 12 } else Thor.menuOpen = false
            KeyEvent.KEYCODE_BUTTON_SELECT -> { page = 0; Thor.menuOpen = false }
        }
        return true
    }
}
