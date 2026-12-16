package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.max

/** The file browser screens. Logic lives in [Browser]. */
class BrowserUI : ModeUI() {
    private val rowH = 30f
    private val rows = 14
    private val listTop = 74f
    private val footerMain = arrayOf("CHOP", "PACK>", "SAVE BK", "SAVE PJ", "UNDO", "SWAP", "CLOSE")
    // on the PROJECTS tab the first button starts a new project
    private val footerProj = arrayOf("NEW PJ", "PACK>", "SAVE BK", "SAVE PJ", "UNDO", "SWAP", "CLOSE")
    private val footer: Array<String> get() = when {
        Browser.pick != null -> arrayOf(Browser.pickLabel, "PACK>", "SAVE BK", "SAVE PJ", "UNDO", "SWAP", "CLOSE")
        Browser.tab == 2 -> footerProj
        else -> footerMain
    }
    private var scrollNext = 0L

    override val ownsSticks: Boolean get() = true

    override fun tick(now: Long, dt: Float) {
        val ry = Thor.ry
        if (kotlin.math.abs(ry) > 0.4f && now > scrollNext) {
            Browser.move(if (ry > 0) 1 else -1)
            scrollNext = now + if (kotlin.math.abs(ry) > 0.85f) 45L else 110L
        }
    }

    private fun firstVisible(n: Int): Int = (Browser.sel - rows / 2).coerceIn(0, max(0, n - rows))

    override fun drawTop(g: Gfx, now: Long) {
        g.rect(0f, 0f, 960f, 30f, Pal.BAR)
        g.label("THOR-404", 14f, 20f, 15f, Pal.OR, bold = true)
        g.label(if (Browser.pick != null) "FILES · PICK FOR BRAKR" else "FILES", 112f, 20f, 13f, if (Browser.pick != null) Pal.OR else Pal.TEXT, bold = true)
        g.label(g.fit(Browser.location(), if (Browser.pick != null) 44 else 64), if (Browser.pick != null) 330f else 176f, 20f, 12f, Pal.TEXT2)
        val busy = if (Browser.busy.isNotEmpty()) Browser.busy else Thor.busy
        if (busy.isNotEmpty()) g.label(busy, 946f, 20f, 12f, Pal.OR, Paint.Align.RIGHT, true)

        for (t in Browser.TABS.indices) {
            val top = 44f + t * 66f
            val on = t == Browser.tab
            g.box(14f, top, 170f, top + 56f, if (on) Pal.OR else Pal.PANEL)
            if (!on) g.outline(14f, top, 170f, top + 56f, Pal.LINE)
            g.label(Browser.TABS[t], 28f, top + 34f, 16f, if (on) Pal.BG else Pal.TEXT, bold = true)
        }
        g.label("D-PAD < >", 28f, 330f, 10f, Pal.DIM)
        g.label("CHANGES TAB", 28f, 344f, 10f, Pal.DIM)

        val list = Browser.entries
        g.box(184f, 44f, 640f, 526f, Pal.PANEL)
        g.outline(184f, 44f, 640f, 526f, Pal.LINE)
        g.label(if (Browser.dir != null) "< B  BACK" else Browser.TABS[Browser.tab], 196f, 64f, 11f, Pal.TEXT2, bold = true)
        g.label("${list.size} ITEMS", 628f, 64f, 11f, Pal.DIM, Paint.Align.RIGHT)
        if (list.isEmpty()) {
            val msg = when (Browser.tab) {
                0 -> arrayOf("NO PACKS YET", "Y  saves this bank as a pack", "or copy folders of WAVs into", "Android/data/com.merchdept.thor404/files/Packs")
                1 -> arrayOf("NO RECORDINGS YET", "hold X to sample, Y to resample;", "every take is saved here")
                2 -> arrayOf("NO SAVED PROJECTS", "Y  saves a new project", "your session also autosaves on exit")
                else -> arrayOf("NOTHING HERE", "no audio files in this folder")
            }
            for ((i, m) in msg.withIndex()) g.label(m, 412f, 220f + i * 24f, if (i == 0) 16f else 12f, if (i == 0) Pal.TEXT else Pal.TEXT2, Paint.Align.CENTER, i == 0)
        }
        val first = firstVisible(list.size)
        for (r in 0 until rows) {
            val i = first + r
            val e = list.getOrNull(i) ?: break
            val top = listTop + r * rowH
            val on = i == Browser.sel
            if (on) g.box(190f, top, 634f, top + rowH - 3f, Pal.OR, 4f)
            val tag = when (e.kind) { 1, 3 -> "[DIR]"; 2 -> "[PRJ]"; 4 -> "[ ! ]"; else -> "  ~ " }
            g.label(tag, 198f, top + 19f, 11f, if (on) Pal.BG else if (e.isFolder) Pal.OR2 else Pal.DIM, bold = true)
            g.label(g.fit(e.label, 34), 246f, top + 19f, 13f, if (on) Pal.BG else Pal.TEXT, bold = on)
            g.label(e.info, 626f, top + 19f, 10f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT)
        }
        if (list.size > rows) {
            val trackH = rows * rowH
            val thumbH = max(24f, trackH * rows / list.size)
            val ty = listTop + (trackH - thumbH) * first / max(1, list.size - rows)
            g.box(636f, listTop, 638f, listTop + trackH, Pal.LINE, 1f)
            g.box(635f, ty, 639f, ty + thumbH, Pal.OR, 2f)
        }

        g.box(654f, 44f, 946f, 526f, Pal.PANEL)
        g.outline(654f, 44f, 946f, 526f, Pal.LINE)
        val cur = Browser.current()
        if (cur != null) {
            g.label(g.fit(cur.label, 24), 666f, 70f, 14f, Pal.TEXT, bold = true)
            val kindName = when (cur.kind) { 0 -> "SAMPLE"; 1 -> "FOLDER"; 2 -> "PROJECT"; 3 -> "LOCATION"; else -> "PERMISSION" }
            g.label(kindName + if (cur.info.isNotEmpty()) "  ·  ${cur.info}" else "", 666f, 90f, 11f, Pal.TEXT2)
        }
        g.box(666f, 104f, 934f, 204f, Pal.BG, 4f)
        val ps = Browser.previewSample
        if (cur != null && cur.kind == 0 && ps != null) {
            Common.waveform(g, ps, 670f, 108f, 930f, 200f, 0, ps.data.size, Pal.TEXT2, Pal.TEXT2)
            g.label(String.format("%.2f s  ·  MONO  ·  ${Thor.sr / 1000} kHz", ps.seconds), 666f, 222f, 11f, Pal.TEXT2)
        } else if (cur != null && cur.kind == 0) {
            g.label("READING...", 800f, 160f, 12f, Pal.DIM, Paint.Align.CENTER)
        } else {
            g.label("SELECT A SAMPLE TO SEE IT", 800f, 160f, 11f, Pal.DIM, Paint.Align.CENTER)
        }
        val padL = Thor.cursorPad.label
        val bank = Thor.bankName(Thor.bank)
        val actions = when (cur?.kind) {
            0 -> listOf("A" to "PREVIEW", "TAP PAD" to "LOAD ONTO THAT PAD", "X" to "LOAD ONTO $padL", "SHFT+X" to "CHOP 16 > BANK $bank", "Y" to Browser.yLabel())
            1, 3 -> listOf("A / >" to "OPEN", "X" to "LOAD FOLDER > BANK $bank", "Y" to Browser.yLabel())
            2 -> listOf("A A" to "LOAD THIS PROJECT", "Y" to Browser.yLabel())
            4 -> listOf("A" to "ALLOW READING YOUR AUDIO")
            else -> listOf("Y" to Browser.yLabel())
        }
        var y = 256f
        for ((k, v) in actions) {
            g.box(666f, y - 15f, 736f, y + 5f, Pal.LINE, 4f)
            g.label(k, 701f, y, 11f, Pal.OR, Paint.Align.CENTER, true)
            g.label(g.fit(v, 26), 746f, y, 11f, Pal.TEXT)
            y += 28f
        }
        g.label("B  BACK / CLOSE", 666f, 476f, 10f, Pal.DIM)
        g.label("R-STICK  FAST SCROLL   SHIFT  PAGE", 666f, 492f, 10f, Pal.DIM)
        g.label("TARGET BANK $bank - TAP A BANK TO CHANGE", 666f, 508f, 10f, Pal.DIM)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (x in 14f..170f) {
            for (t in Browser.TABS.indices) {
                val top = 44f + t * 66f
                if (y in top..(top + 56f)) Browser.selectTab(t)
            }
            return
        }
        if (x in 184f..640f && y >= listTop) {
            val i = firstVisible(Browser.entries.size) + ((y - listTop) / rowH).toInt()
            if (i in Browser.entries.indices) {
                if (i == Browser.sel) Browser.activate() else Browser.move(i - Browser.sel)
            }
        }
    }

    override fun drawBottom(g: Gfx, now: Long) {
        Common.bankStrip(g)
        Common.padGrid(g, now, 58f, 548f)
        val cur = Browser.current()
        if (cur != null && cur.kind == 0) g.box(14f, 51f, 526f, 55f, Pal.OR, 2f)
        Common.footer(g, footer, { k -> k == 6 })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val pad = Common.padHit(x, y, 58f, 548f)
        if (pad >= 0) {
            Browser.loadToPad(pad)
            return
        }
        val b = Common.bankHit(x, y)
        if (b >= 0) {
            Thor.selectBank(b)
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> if (Browser.pick != null) Browser.pickSelected() else if (Browser.tab == 2) Project.askNew() else Browser.chopSelected()
            1 -> Browser.loadFolderToBank()
            2 -> Browser.saveBankAsPack()
            3 -> Browser.saveProject()
            4 -> Browser.undo()
            5 -> Thor.onSwapScreens?.invoke()
            6 -> Browser.close()
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) Browser.move(if (shift) -8 else -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) Browser.move(if (shift) 8 else 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down && !Browser.back()) Browser.selectTab(Browser.tab - 1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                val c = Browser.current()
                if (c != null && c.isFolder) Browser.activate() else Browser.selectTab(Browser.tab + 1)
            }
            KeyEvent.KEYCODE_BUTTON_A -> if (down) Browser.activate()
            KeyEvent.KEYCODE_BUTTON_B -> if (down && !Browser.back()) Browser.close()
            KeyEvent.KEYCODE_BUTTON_X -> if (down) { if (shift) Browser.chopSelected() else Browser.xAction() }
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) Browser.yAction()
            else -> return false
        }
        return true
    }
}
