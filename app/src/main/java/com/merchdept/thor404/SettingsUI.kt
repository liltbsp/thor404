package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** SETTINGS: themes, mic monitoring, extra buttons, screens, tempo. */
class SettingsUI : ModeUI() {
    private var sel = 0
    private val rows = arrayOf("STYLE", "MIC MONITOR", "MIC LEVEL", "EXTRA BUTTONS", "SWAP SCREENS", "BOTTOM SCREEN", "TAP TEMPO", "METRONOME", "BACKGROUND")
    private val T get() = Theme.NAMES.size
    private val ROW = 37f
    /** Bottom screen page: 0 themes, 1 background pictures. */
    var bottomTab = 0
    private val footer = arrayOf("MIC MON", "BUTTONS", "SWAP", "TAP BPM", "BACK")

    private fun rowValue(i: Int): String = when (i) {
        0 -> Theme.STYLES[Theme.style]
        1 -> if (InputMon.on) "ON" else "OFF"
        2 -> "${(FxCfg.inputLevel * 100).toInt()}%"
        3 -> "SET UP >"
        4 -> "FLIP"
        5 -> if (Theme.stretchBottom) "STRETCH" else "KEEP SHAPE"
        6 -> String.format("%.1f BPM", Thor.engine.bpm)
        7 -> if (Thor.engine.metronome) "ON" else "OFF"
        else -> Backdrop.summary()
    }

    private fun nextStyle(dir: Int) {
        var k = Theme.style
        do { k = (k + dir + Theme.STYLES.size) % Theme.STYLES.size } while (!Theme.STYLE_READY[k])
        Theme.chooseStyle(Storage.appContext, k)
    }

    private fun activate(i: Int, dir: Int = 1) {
        if (i < T) return Theme.choose(Storage.appContext, i)
        when (i - T) {
            0 -> nextStyle(dir)
            1 -> Thor.toggleMonitor()
            2 -> FxCfg.inputLevel = (FxCfg.inputLevel + 0.1f * dir).let { if (it > 1.21f) 0f else if (it < -0.01f) 1.2f else it }
            3 -> Modes.setupOpen = true
            4 -> Thor.onSwapScreens?.invoke()
            5 -> Theme.toggleStretch(Storage.appContext)
            6 -> Thor.tapTempo()
            7 -> {
                Thor.engine.metronome = !Thor.engine.metronome
                Thor.toast(if (Thor.engine.metronome) "METRONOME ON" else "METRONOME OFF")
            }
            8 -> {
                bottomTab = 1
                Thor.toast("BACKGROUND PICTURES: BOTTOM SCREEN")
            }
        }
    }

    private fun themeCard(g: Gfx, i: Int, l: Float, t: Float, r: Float, b: Float, selected: Boolean) {
        val c = Theme.palette(i)
        g.box(l, t, r, b, c[0], 10f)
        g.outline(l, t, r, b, if (selected) Pal.OR else c[4], if (selected) 3f else 1f, 10f)
        g.rect(l + 10f, t + 10f, r - 10f, t + 28f, c[1])
        g.pixel(Theme.NAMES[i], l + 16f, t + 26f, 20f, c[8])
        val w = r - l - 20f
        val maxBar = (b - t - 64f).coerceIn(6f, 22f)
        for (k in 0 until 8) {
            val h = 4f + ((k * 37) % 23) / 22f * maxBar
            g.rect(l + 14f + k * (w / 8f), b - 30f - h, l + 10f + (k + 1) * (w / 8f), b - 30f, if (k % 3 == 0) c[18] else c[19])
        }
        g.box(l + 10f, b - 24f, l + 60f, b - 10f, c[8], 4f)
        g.label(Theme.SUBS[i], l + 68f, b - 13f, 9.5f, c[6])
        if (Theme.current == i) g.label("IN USE", r - 12f, t + 25f, 9.5f, c[8], Paint.Align.RIGHT, true)
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "SETTINGS")
        g.label("THEME", 14f, 54f, 12f, Pal.OR, bold = true)
        // style switch (Minimal is the current look; Y2K and glass styles are on the way)
        g.label("STYLE", 248f, 54f, 10f, Pal.TEXT2, bold = true)
        for (k in Theme.STYLES.indices) {
            val l = 292f + k * 87f
            val on = k == Theme.style
            val ready = Theme.STYLE_READY[k]
            g.box(l, 40f, l + 83f, 60f, if (on) Pal.OR else Pal.BAR, 8f)
            if (!on) g.outline(l, 40f, l + 83f, 60f, if (ready) Pal.BORDER else Pal.LINE, 1f, 8f)
            g.label(Theme.STYLES[k], l + 41.5f, 54f, 8.5f, if (on) Pal.BG else if (ready) Pal.TEXT else Pal.DIM, Paint.Align.CENTER, true)
        }
        for (i in 0 until T) {
            val l = 14f + (i % 3) * 212f
            val t = 66f + (i / 3) * 88f
            themeCard(g, i, l, t, l + 202f, t + 82f, sel == i)
        }
        g.box(654f, 44f, 946f, 526f, Pal.PANEL)
        g.outline(654f, 44f, 946f, 526f, Pal.LINE)
        g.label("SETUP", 668f, 70f, 12f, Pal.OR, bold = true)
        for ((k, name) in rows.withIndex()) {
            val i = k + T
            val y = 82f + k * ROW
            val on = sel == i
            g.box(664f, y, 936f, y + ROW - 5f, if (on) Pal.OR else Pal.BAR, 6f)
            g.label(name, 676f, y + 21f, 12f, if (on) Pal.BG else Pal.TEXT, bold = true)
            g.label(rowValue(k), 924f, y + 21f, 11f, if (on) Pal.BG else Pal.TEXT2, Paint.Align.RIGHT, true)
        }
        if (InputMon.on) {
            g.box(676f, 422f, 924f, 428f, Pal.LINE, 3f)
            g.box(676f, 422f, 676f + 248f * Thor.engine.inputLevel.coerceIn(0f, 1f), 428f, Pal.OR2, 3f)
        }
        g.label("THOR-404 v0.8.5 · ${Thor.sr / 1000} kHz", 668f, 448f, 10f, Pal.DIM)
        g.label("files: Android/data/com.merchdept.thor404", 668f, 466f, 9.5f, Pal.DIM)
        g.label("last input: " + g.fit(Thor.lastInput, 20), 668f, 480f, 9.5f, Pal.DIM)
        g.label("D-PAD pick · A choose · ◀▶ change value", 668f, 494f, 9.5f, Pal.DIM)
        g.label("swipe in from the left edge: pages", 668f, 512f, 9.5f, Pal.DIM)
        g.box(14f, 334f, 640f, 526f, Pal.PANEL)
        g.outline(14f, 334f, 640f, 526f, Pal.LINE)
        g.label("MIC MONITOR", 28f, 360f, 12f, Pal.OR, bold = true)
        val lines = arrayOf(
            "Turns on live mic input so the vocal FX (auto pitch, vocoder,",
            "harmony, guitar amp) and any other effect work in real time.",
            "Pick the input effect on the FX page (INPUT). While it's on,",
            "X samples the mic WITH its effect. Use headphones to avoid",
            "feedback. Bluetooth headphones add noticeable delay."
        )
        for ((k, t) in lines.withIndex()) g.label(t, 28f, 384f + k * 20f, 10.5f, Pal.TEXT2)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in 38f..62f && x in 292f..640f) {
            val k = ((x - 292f) / 87f).toInt().coerceIn(0, Theme.STYLES.size - 1)
            Theme.chooseStyle(Storage.appContext, k)
            return
        }
        if (x < 640f && y in 66f..326f) {
            val i = ((y - 66f) / 88f).toInt().coerceIn(0, 2) * 3 + ((x - 14f) / 212f).toInt().coerceIn(0, 2)
            if (i < T) {
                sel = i
                activate(i)
            }
            return
        }
        if (x >= 654f && y >= 82f) {
            val k = ((y - 82f) / ROW).toInt()
            if (k in rows.indices) {
                sel = k + T
                activate(sel)
            }
        }
    }

    private val CARD_T = 54f

    override fun drawBottom(g: Gfx, now: Long) {
        val tabs = arrayOf("THEMES", "BACKGROUND")
        val tw = (512f - 8f) / 2f
        for (k in 0..1) {
            val l = 14f + k * (tw + 8f)
            g.button(l, 12f, l + tw, 44f, tabs[k], bottomTab == k, Pal.OR, 12f)
        }
        if (bottomTab == 0) {
            val w = (512f - 10f) / 2f
            val h = (548f - CARD_T - 30f) / 4f
            for (i in 0 until T) {
                val l = 14f + (i % 2) * (w + 10f)
                val t = CARD_T + (i / 2) * (h + 10f)
                themeCard(g, i, l, t, l + w, t + h, Theme.current == i)
            }
        } else drawBackground(g)
        Common.footer(g, footer, { k -> k == 0 && InputMon.on })
    }

    // ---- BACKGROUND page (bottom screen)
    private val TH_T = 76f
    private val TH_B = 212f
    private val BT_T = 220f
    private val BT_B = 252f
    private val ROW_T = floatArrayOf(266f, 314f, 362f, 410f)
    private val ROW_H = 40f
    private val SEG_L = 150f

    private fun drawBackground(g: Gfx) {
        // one panel under the whole page so text never sits straight on the picture
        g.box(6f, 52f, 534f, 532f, Pal.PANEL, 10f)
        g.outline(6f, 52f, 534f, 532f, Pal.LINE, 1f, 10f)
        val cw = (512f - 12f) / 2f
        for (slot in 0..1) {
            val l = 14f + slot * (cw + 12f)
            val r = l + cw
            val img = if (slot == 0) Backdrop.top else Backdrop.bottom
            val usedBy = when {
                Backdrop.both == 1 && slot == 1 -> "SHOWS THE TOP PICTURE"
                Backdrop.both == 2 && slot == 0 -> "SHOWS THE BOTTOM PICTURE"
                else -> null
            }
            g.label(if (slot == 0) "TOP SCREEN" else "BOTTOM SCREEN", l, 68f, 11f, Pal.TEXT, bold = true)
            // thumbnail in the screen's own shape
            val boxW = if (slot == 0) cw else (TH_B - TH_T) * 540f / 620f
            val bl = if (slot == 0) l else l + (cw - boxW) / 2f
            g.box(bl, TH_T, bl + boxW, TH_B, Pal.BG, 6f)
            val shown = Backdrop.imageFor(slot == 0)
            if (shown != null) {
                g.c.save()
                g.c.clipRect(bl, TH_T, bl + boxW, TH_B)
                Backdrop.placeAndDraw(g, shown, bl, TH_T, bl + boxW, TH_B, 1f, 1f, Backdrop.fit)
                g.c.restore()
                if (usedBy != null) {
                    g.box(bl + 6f, TH_B - 24f, bl + boxW - 6f, TH_B - 6f, Pal.alpha(Pal.BG, 210), 5f)
                    g.label(if (slot == 1) "SAME AS TOP" else "SAME AS BOTTOM", bl + boxW / 2f, TH_B - 11f, 9.5f, Pal.OR, Paint.Align.CENTER, true)
                }
            } else {
                g.label("NO PICTURE", bl + boxW / 2f, (TH_T + TH_B) / 2f + 2f, 11f, Pal.DIM, Paint.Align.CENTER, true)
                g.label("style background", bl + boxW / 2f, (TH_T + TH_B) / 2f + 18f, 9.5f, Pal.DIM, Paint.Align.CENTER)
            }
            g.outline(bl, TH_T, bl + boxW, TH_B, Pal.LINE, 1f, 6f)
            val half = (cw - 6f) / 2f
            g.button(l, BT_T, l + half, BT_B, if (img == null) "CHOOSE" else "CHANGE", false, Pal.OR, 11.5f)
            g.button(l + half + 6f, BT_T, r, BT_B, "REMOVE", false, Pal.OR, 11.5f)
            if (img == null && usedBy == null) g.box(l + half + 6f, BT_T, r, BT_B, Pal.alpha(Pal.BG, 140), 8f)
        }
        segRow(g, 0, "ON BOTH", Backdrop.BOTH_NAMES, Backdrop.both)
        segRow(g, 1, "FIT", Backdrop.FIT_NAMES, Backdrop.fit)
        segRow(g, 3, "PANELS", Backdrop.PANEL_NAMES, Backdrop.panels)
        // DIM slider
        val t = ROW_T[2]
        val my = t + ROW_H / 2f
        g.label("DIM", 14f, my + 4f, 11f, Pal.TEXT2, bold = true)
        val sl = SEG_L + 8f
        val sr = 470f
        g.box(sl, my - 5f, sr, my + 5f, Pal.BG, 5f)
        val vx = sl + (sr - sl) * (Backdrop.dim / 0.85f)
        g.box(sl, my - 5f, vx, my + 5f, Pal.OR, 5f)
        g.circle(vx, my, 10f, Pal.TEXT)
        g.label("${(Backdrop.dim * 100).toInt()}%", 526f, my + 4f, 11f, Pal.TEXT, Paint.Align.RIGHT, true)
        if (Backdrop.busy) g.label("LOADING PICTURE...", 14f, 474f, 10f, Pal.OR, bold = true)
        else g.label("Pictures are copied into the app, so the originals can move.", 14f, 474f, 9.5f, Pal.TEXT2)
        g.label("ON BOTH: one picture on both screens, cropped to fit each.", 14f, 494f, 9.5f, Pal.TEXT2)
        g.label("PANELS: how much picture shows through. DIM: readability.", 14f, 514f, 9.5f, Pal.TEXT2)
    }

    private fun segRow(g: Gfx, row: Int, label: String, names: Array<String>, cur: Int) {
        val t = ROW_T[row]
        g.label(label, 14f, t + ROW_H / 2f + 4f, 11f, Pal.TEXT2, bold = true)
        val n = names.size
        val w = (526f - SEG_L - (n - 1) * 5f) / n
        for (k in 0 until n) {
            val l = SEG_L + k * (w + 5f)
            g.button(l, t + 4f, l + w, t + ROW_H - 4f, names[k], k == cur, Pal.OR, if (names[k].length > 8) 9.5f else 11f)
        }
    }

    private fun segHit(x: Float, n: Int): Int {
        val w = (526f - SEG_L - (n - 1) * 5f) / n
        val k = ((x - SEG_L) / (w + 5f)).toInt()
        return if (x >= SEG_L && k in 0 until n) k else -1
    }

    private var dimDrag = -1

    private fun touchBackground(x: Float, y: Float, action: Int, id: Int) {
        val ctx = Storage.appContext
        if (action == VirtualView.MOVE && id == dimDrag) {
            Backdrop.dim = ((x - SEG_L - 8f) / (470f - SEG_L - 8f) * 0.85f).coerceIn(0f, 0.85f)
            return
        }
        if (action == VirtualView.UP) {
            if (id == dimDrag) { dimDrag = -1; Backdrop.save(ctx) }
            return
        }
        if (action != VirtualView.DOWN) return
        val cw = (512f - 12f) / 2f
        val slot = if (x < 14f + cw + 6f) 0 else 1
        val l = 14f + slot * (cw + 12f)
        val half = (cw - 6f) / 2f
        if (y in TH_T..TH_B) { Backdrop.choose(slot); return }
        if (y in BT_T..BT_B) {
            if (x < l + half + 3f) Backdrop.choose(slot)
            else if ((if (slot == 0) Backdrop.top else Backdrop.bottom) != null) Backdrop.clear(ctx, slot)
            return
        }
        for (row in ROW_T.indices) {
            if (y !in ROW_T[row]..(ROW_T[row] + ROW_H)) continue
            when (row) {
                0 -> segHit(x, 3).let { k ->
                    if (k < 0) return
                    if (k == 1 && Backdrop.top == null) { Thor.toast("CHOOSE A TOP PICTURE FIRST"); return }
                    if (k == 2 && Backdrop.bottom == null) { Thor.toast("CHOOSE A BOTTOM PICTURE FIRST"); return }
                    Backdrop.both = k
                }
                1 -> segHit(x, 3).let { if (it >= 0) Backdrop.fit = it }
                2 -> { dimDrag = id; Backdrop.dim = ((x - SEG_L - 8f) / (470f - SEG_L - 8f) * 0.85f).coerceIn(0f, 0.85f) }
                3 -> segHit(x, Backdrop.PANEL_NAMES.size).let { if (it >= 0) Backdrop.panels = it }
            }
            Backdrop.save(ctx)
            return
        }
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.DOWN && y in 12f..44f) {
            bottomTab = if (x < 270f) 0 else 1
            return
        }
        if (bottomTab == 1 && y < Common.FOOT_T - 4f) {
            touchBackground(x, y, action, id)
            return
        }
        if (action != VirtualView.DOWN) return
        val w = (512f - 10f) / 2f
        val h = (548f - CARD_T - 30f) / 4f
        if (y in CARD_T..548f) {
            val col = ((x - 14f) / (w + 10f)).toInt()
            val row = ((y - CARD_T) / (h + 10f)).toInt()
            if (col in 0..1 && row in 0..3 && row * 2 + col < T) activate(row * 2 + col)
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> Thor.toggleMonitor()
            1 -> Modes.setupOpen = true
            2 -> Thor.onSwapScreens?.invoke()
            3 -> Thor.tapTempo()
            4 -> Modes.go(ModeId.PERFORM)
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        val n = T + rows.size
        val adj = sel == T || sel == T + 2  // STYLE and MIC LEVEL change with ◀▶
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) sel = (sel + n - 1) % n
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) sel = (sel + 1) % n
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) { if (adj) activate(sel, -1) else sel = (sel + n - 1) % n }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) { if (adj) activate(sel, 1) else sel = (sel + 1) % n }
            KeyEvent.KEYCODE_BUTTON_A -> if (down) activate(sel)
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
