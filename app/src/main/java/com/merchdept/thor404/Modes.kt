package com.merchdept.thor404

import android.graphics.Paint
import android.os.SystemClock
import kotlin.math.max

/** One screen pair (top + bottom) and its controls. */
abstract class ModeUI {
    open fun tick(now: Long, dt: Float) {}
    open fun drawTop(g: Gfx, now: Long) {}
    open fun drawBottom(g: Gfx, now: Long) {}
    open fun touchTop(x: Float, y: Float, action: Int, id: Int) {}
    open fun touchBottom(x: Float, y: Float, action: Int, id: Int) {}
    /** Return true if handled. */
    open fun key(code: Int, down: Boolean, shift: Boolean): Boolean = false
    /** If true, the sticks drive this screen instead of the stick FX. */
    open val ownsSticks: Boolean get() = false
    open fun onEnter() {}
}

object Modes {
    val perform = PerformUI()
    val edit = EditUI()
    val seq = SeqUI()
    val piano = PianoUI()
    val mixer = MixerUI()
    val fx = FxUI()
    val stems = StemsUI()
    val files = BrowserUI()
    val menu = MenuUI()
    val setup = SetupUI()
    val settings = SettingsUI()
    val song = SongUI()
    val playlist = PlaylistUI()
    val synth = SynthUI()
    val dig = DigUI()
    val hiscore = HiScoreUI()
    val forecast = ForecastUI()
    val breaker = BreakerUI()
    val pickerUI = FxPickerUI()
    val rename = RenameUI()
    @Volatile var renameOpen = false
    val bpm = BpmUI()
    @Volatile var bpmOpen = false
    val confirm = ConfirmUI()
    @Volatile var confirmOpen = false
    @Volatile var setupOpen = false
    @Volatile var picker = false
    private val all = arrayOf<ModeUI>(perform, edit, seq, piano, mixer, fx, stems, settings, song, playlist, synth, dig, hiscore, forecast, breaker)

    // Left-edge page drawer on the top screen
    @Volatile var drawerOpen = false
    private var drawerAnim = 0f
    private var edgeId = -1
    private var edgeX0 = 0f
    private val PAGES = arrayOf("PERFORM", "SAMPLE EDIT", "SEQUENCER", "PATTERN SEQ", "PLAYLIST", "PIANO ROLL", "NOVA SYNTH", "HI-SCORE", "FORECAST", "BRAKR", "DIG", "MIXER", "FX", "STEMS", "FILES", "SETTINGS")
    private val PAGE_HINT = arrayOf("SHIFT+A", "SHIFT+Y", "SHIFT+X", "SHIFT+X ×2", "SHIFT+X ×3", "", "VST", "VST", "VST", "VST", "VST", "SHIFT+B", "", "", "SHIFT+SEL", "")
    /** Mode for each drawer row (-1 = the file browser). */
    private val PAGE_MODE = intArrayOf(ModeId.PERFORM, ModeId.EDIT, ModeId.SEQ, ModeId.SONG, ModeId.PLAYLIST, ModeId.PIANO, ModeId.SYNTH, ModeId.HISCORE, ModeId.FORECAST, ModeId.BREAKER, ModeId.DIG, ModeId.MIXER,
        ModeId.FX, ModeId.STEMS, -1, ModeId.SETTINGS)
    private const val ROW = 30f

    fun openPicker(target: Int) = pickerUI.open(target)

    /** Drawer row picked with the controller (shown once the controller is used in the drawer). */
    var drawerSel = 0
    private var drawerKeys = false

    /** SELECT + ◀ opens the page drawer from anywhere. */
    fun openDrawer() {
        Thor.menuOpen = false
        drawerSel = (if (Browser.open) PAGE_MODE.indexOf(-1) else PAGE_MODE.indexOf(Thor.mode)).coerceAtLeast(0)
        drawerKeys = true
        drawerOpen = true
    }

    /** Controller in the open drawer: ▲▼ pick, A / ▶ open, B / ◀ / SELECT close. */
    fun drawerKey(code: Int, down: Boolean): Boolean {
        if (!down) return true
        when (code) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> { drawerKeys = true; drawerSel = (drawerSel + PAGES.size - 1) % PAGES.size }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { drawerKeys = true; drawerSel = (drawerSel + 1) % PAGES.size }
            android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> goPage(drawerSel)
            android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_DPAD_LEFT,
            android.view.KeyEvent.KEYCODE_BUTTON_SELECT -> drawerOpen = false
            else -> return false
        }
        return true
    }

    private fun goPage(i: Int) {
        drawerOpen = false
        val m = PAGE_MODE[i]
        if (m < 0) {
            Thor.menuOpen = false; setupOpen = false; picker = false
            if (!Browser.open) Browser.toggle()
        } else go(m)
    }

    // Left-edge swipe zone; a tap there that never became a swipe is passed on to the page.
    private const val EDGE = 34f
    private const val DRAWER_W = 320f
    private var edgeY0 = 0f
    private var edgeMoved = false

    fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        // The button-mode toggle in the status bar works on every page.
        if (confirmOpen) {
            confirm.touchTop(x, y, action, id)
            return
        }
        if (renameOpen) {
            rename.touchTop(x, y, action, id)
            return
        }
        if (bpmOpen) {
            bpm.touchTop(x, y, action, id)
            return
        }
        // Tap the BPM in the status bar: tempo pop-up
        if (action == VirtualView.DOWN && Common.bpmHit(x, y)) {
            drawerOpen = false
            bpm.open()
            return
        }
        if (action == VirtualView.DOWN && Common.btnToggleHit(x, y)) {
            ButtonMode.toggle()
            return
        }
        if (action == VirtualView.DOWN) when (Common.undoHit(x, y)) {
            0 -> { History.undo(); return }
            1 -> { History.redo(); return }
        }
        if (drawerOpen) {
            if (action != VirtualView.DOWN) return
            if (x > DRAWER_W) {
                drawerOpen = false
                return
            }
            val i = ((y - 46f) / ROW).toInt()
            if (y >= 46f && i in PAGES.indices) goPage(i)
            return
        }
        if (action == VirtualView.DOWN && x < EDGE && y > 30f) {
            edgeId = id
            edgeX0 = x
            edgeY0 = y
            edgeMoved = false
            return
        }
        if (id == edgeId) {
            if (action == VirtualView.MOVE) {
                if (x - edgeX0 > 70f) {
                    drawerOpen = true
                    edgeId = -1
                } else if (kotlin.math.abs(x - edgeX0) > 8f || kotlin.math.abs(y - edgeY0) > 8f) edgeMoved = true
            } else if (action == VirtualView.UP) {
                edgeId = -1
                if (x - edgeX0 > 40f) drawerOpen = true
                else if (!edgeMoved) {
                    current().touchTop(edgeX0, edgeY0, VirtualView.DOWN, id)
                    current().touchTop(x, y, VirtualView.UP, id)
                }
            }
            return
        }
        current().touchTop(x, y, action, id)
    }

    private fun drawDrawer(g: Gfx, dt: Float) {
        drawerAnim += ((if (drawerOpen) 1f else 0f) - drawerAnim) * (dt * 14f).coerceAtMost(1f)
        // edge handle so people know it's there
        if (Chrome.on) g.box(10f, 230f, 15f, 310f, Pal.alpha(Pal.OR, 200), 3f)
        else g.box(4f, 230f, 9f, 310f, Pal.alpha(Pal.OR, 120), 3f)
        if (drawerAnim < 0.01f) {
            if (!drawerOpen) drawerKeys = false
            return
        }
        val w = DRAWER_W
        val x1 = w * drawerAnim
        val x0 = x1 - w
        g.rect(x1, 0f, 960f, 540f, Pal.alpha(Pal.BG, (150 * drawerAnim).toInt()))
        g.rect(0f, 0f, x1, 540f, Pal.PANEL)
        g.rect(x1 - 2f, 0f, x1, 540f, Pal.OR)
        g.pixel("PAGES", x0 + 20f, 36f, 28f, Pal.OR)
        g.label("swipe from the edge · SELECT+◀", x1 - 16f, 32f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
        val cur = if (Browser.open) PAGE_MODE.indexOf(-1) else PAGE_MODE.indexOf(Thor.mode)
        if (!drawerKeys) drawerSel = cur.coerceAtLeast(0)
        for ((i, p) in PAGES.withIndex()) {
            val y = 46f + i * ROW
            val on = i == cur
            g.box(x0 + 14f, y, x1 - 14f, y + ROW - 5f, if (on) Pal.OR else Pal.BAR, 8f)
            if (i == drawerSel && drawerKeys) g.outline(x0 + 10f, y - 3f, x1 - 10f, y + ROW - 2f, Pal.OR2, 2f, 10f)
            g.pixel(p, x0 + 28f, y + 19f, 18f, if (on) Pal.BG else Pal.TEXT)
            if (PAGE_HINT[i].isNotEmpty()) g.label(PAGE_HINT[i], x1 - 26f, y + 16f, 9.5f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT, true)
        }
    }
    private var last = 0L

    fun current(): ModeUI = when {
        confirmOpen -> confirm
        renameOpen -> rename
        bpmOpen -> bpm
        setupOpen -> setup
        picker -> pickerUI
        Thor.menuOpen -> menu
        Browser.open -> files
        else -> all[Thor.mode.coerceIn(0, all.size - 1)]
    }

    fun drawTop(g: Gfx, now: Long) {
        val dt = if (last == 0L) 0.016f else ((now - last) / 1000f).coerceIn(0f, 0.1f)
        last = now
        History.tick(now)
        Project.tick()
        val m = current()
        m.tick(now, dt)
        if (renameOpen || bpmOpen || confirmOpen) {
            // keep the page underneath visible behind the dialog
            val under = when {
                setupOpen -> setup
                picker -> pickerUI
                Thor.menuOpen -> menu
                Browser.open -> files
                else -> all[Thor.mode.coerceIn(0, all.size - 1)]
            }
            under.drawTop(g, now)
            m.drawTop(g, now)
            Common.overlays(g, now)
            return
        }
        m.drawTop(g, now)
        drawDrawer(g, dt)
        if (Thor.shift && !Thor.shiftLock && !Thor.comboUsed && now - Thor.shiftDownAt > 450) Common.shiftMap(g)
        Common.overlays(g, now)
    }

    fun go(mode: Int) {
        bpmOpen = false
        Thor.menuOpen = false
        setupOpen = false
        picker = false
        drawerOpen = false
        if (Browser.open) Browser.close()
        Thor.mode = mode
        all[mode].onEnter()
        Thor.toast(ModeId.NAMES[mode])
    }
}

/** Shared pieces of screen furniture. */
object Common {
    const val FOOT_T = 558f
    const val FOOT_B = 606f

    fun status(g: Gfx, title: String) {
        val e = Thor.engine
        g.rect(0f, 0f, 960f, 30f, Pal.BAR)
        if (Chrome.on) Chrome.rail(g, 0f, 29f, 960f, 34f)
        if (Flat.on) g.rect(0f, 29f, 960f, 32f, Pal.BORDER)
        g.label("THOR-404", 14f, 20f, 15f, Pal.OR, bold = true)
        g.label(title, 106f, 20f, 13f, Pal.TEXT, bold = true)
        g.label("BANK ${Thor.bankName(Thor.bank)}", 250f, 20f, 12f, Pal.TEXT2)
        // BPM is a button: tap it for the tempo pop-up
        g.box(BPM_L, 4f, BPM_R, 26f, if (Modes.bpmOpen) Pal.OR else Pal.PANEL, 6f)
        g.pixel(String.format("%05.1f", e.bpm), 330f, 23f, 24f, if (Modes.bpmOpen) Pal.BG else Pal.OR)
        if (Seq.halfTime) g.label("½T", 386f, 20f, 10f, if (Modes.bpmOpen) Pal.BG else Pal.OR, bold = true)
        else g.label("BPM", 384f, 20f, 9f, if (Modes.bpmOpen) Pal.BG else Pal.DIM)
        g.pixel("P" + (Seq.current + 1).toString().padStart(2, '0') + if (Seq.queued >= 0) ">${Seq.queued + 1}" else "", 430f, 23f, 24f, Pal.TEXT)
        val play = Seq.playing
        if (Seq.recording) g.label("REC", 520f, 20f, 12f, Pal.RED, bold = true)
        else g.label(if (play) "PLAY" else "STOP", 520f, 20f, 12f, if (play) Pal.OR else Pal.DIM, bold = play)
        for (k in 0 until 4) g.box(564f + k * 13f, 11f, 573f + k * 13f, 20f, if (k == e.beat) Pal.OR else Pal.LINE, 2f)
        if (e.metronome) g.label("MET", 622f, 20f, 11f, Pal.OR2)
        if (Thor.shiftOn) g.label(if (Thor.shiftLock) "SHIFT LOCK" else "SHIFT", 660f, 20f, 12f, Pal.OR, bold = true)
        if (Thor.busy.isNotEmpty()) g.label(g.fit(Thor.busy, 15), BTN_L - 8f, 20f, 11f, Pal.OR, Paint.Align.RIGHT, true)
        btnToggle(g)
        undoButtons(g)
    }

    // Undo / redo, always at the right end of the status bar.
    const val UNDO_L = 856f
    const val UNDO_R = 898f
    const val REDO_L = 904f
    const val REDO_R = 946f

    /** 0 = undo, 1 = redo, -1 = neither. */
    fun undoHit(x: Float, y: Float): Int = when {
        y >= 32f -> -1
        x in (UNDO_L - 4f)..(UNDO_R + 2f) -> 0
        x in (REDO_L - 2f)..(REDO_R + 8f) -> 1
        else -> -1
    }

    private fun undoButtons(g: Gfx) {
        for (k in 0..1) {
            val l = if (k == 0) UNDO_L else REDO_L
            val r = if (k == 0) UNDO_R else REDO_R
            val live = if (k == 0) History.canUndo else History.canRedo
            g.box(l, 5f, r, 25f, Pal.PANEL, 10f)
            g.outline(l, 5f, r, 25f, if (live) Pal.BORDER else Pal.LINE, 1f, 10f)
            undoIcon(g, (l + r) / 2f, 15f, k == 1, if (live) Pal.OR else Pal.DIM)
        }
    }

    /** A hooked arrow: pointing left for undo, right (mirrored) for redo. */
    fun undoIcon(g: Gfx, cx: Float, cy: Float, redo: Boolean, color: Int, s: Float = 1f) {
        val d = if (redo) -1f else 1f
        val p = g.path
        p.reset()
        p.moveTo(cx - 5f * d * s, cy - 3f * s)
        p.lineTo(cx + 3f * d * s, cy - 3f * s)
        p.cubicTo(cx + 9f * d * s, cy - 3f * s, cx + 9f * d * s, cy + 6f * s, cx + 3f * d * s, cy + 6f * s)
        p.lineTo(cx - 2f * d * s, cy + 6f * s)
        g.stroke.color = color
        g.stroke.strokeWidth = 2f * s
        g.c.drawPath(p, g.stroke)
        p.reset()
        p.moveTo(cx - 10f * d * s, cy - 3f * s)
        p.lineTo(cx - 4f * d * s, cy - 8f * s)
        p.lineTo(cx - 4f * d * s, cy + 2f * s)
        p.close()
        g.fill.color = color
        g.c.drawPath(p, g.fill)
    }

    const val BPM_L = 324f
    const val BPM_R = 412f

    fun bpmHit(x: Float, y: Float): Boolean = y < 32f && x in (BPM_L - 4f)..(BPM_R + 6f)

    // Button-mode toggle, always in the status bar just left of the IN readout.
    const val BTN_L = 770f
    const val BTN_R = 846f

    fun btnToggleHit(x: Float, y: Float): Boolean = y < 32f && x in (BTN_L - 6f)..(BTN_R + 4f)

    private fun btnToggle(g: Gfx) {
        val on = ButtonMode.on
        if (on) {
            g.box(BTN_L, 5f, BTN_R, 25f, Pal.OR, 10f)
            g.circle(BTN_L + 11f, 15f, 3.5f, Pal.BG)
            g.label("BTN PADS", BTN_L + 19f, 19f, 9.5f, Pal.BG, bold = true)
        } else {
            g.box(BTN_L, 5f, BTN_R, 25f, Pal.PANEL, 10f)
            g.outline(BTN_L, 5f, BTN_R, 25f, Pal.LINE, 1f, 10f)
            g.circle(BTN_L + 11f, 15f, 3.5f, Pal.DIM)
            g.label("BTN MODE", BTN_L + 19f, 19f, 9.5f, Pal.TEXT2, bold = true)
        }
    }

    /** Hold Shift: what every control does on this page (normal and with Shift). */
    fun shiftMap(g: Gfx) {
        val h = Help.current()
        g.rect(0f, 0f, 960f, 540f, Pal.alpha(Pal.BG, 238))
        g.pixel("SHIFT MAP · ${h.title}", 24f, 46f, 38f, Pal.OR)
        g.label(h.sub, 24f, 68f, 11f, Pal.TEXT2)
        g.label("release L1 to close", 936f, 46f, 11f, Pal.DIM, Paint.Align.RIGHT)
        for ((i, it) in h.items.withIndex()) {
            val col = i / 6
            val row = i % 6
            val x = 24f + col * 466f
            val y = 86f + row * 68f
            g.box(x, y, x + 452f, y + 62f, Pal.PANEL, 8f)
            g.circle(x + 18f, y + 18f, 11f, Pal.OR)
            g.label("${i + 1}", x + 18f, y + 22f, 10f, Pal.BG, Paint.Align.CENTER, true)
            g.label(it[0], x + 38f, y + 22f, 11f, Pal.OR, bold = true)
            val main = it[1].split("\n")
            g.label(g.fit(main[0], 52), x + 120f, y + 22f, 10.5f, Pal.TEXT)
            if (main.size > 1) g.label(g.fit(main[1], 52), x + 120f, y + 38f, 10.5f, Pal.TEXT)
            if (it[2].isNotEmpty()) {
                g.box(x + 38f, y + 42f, x + 84f, y + 56f, Pal.OR2, 3f)
                g.label("SHIFT", x + 61f, y + 53f, 8.5f, Pal.BG, Paint.Align.CENTER, true)
                g.label(g.fit(it[2], 56), x + 92f, y + 54f, 10.5f, Pal.OR2)
            }
        }
        val combo = h.cards.firstOrNull { it[0] == "COMBOS" || it[0] == "FN PAGE" } ?: h.cards[0]
        g.label(combo[0] + ": " + combo[1].replace("\n", "  ·  "), 24f, 506f, 10.5f, Pal.TEXT2)
    }

    /** Recording banner and toast, drawn on top of every screen. */
    fun overlays(g: Gfx, now: Long) {
        if (Thor.recPad >= 0 || Thor.rsmpPad >= 0) {
            val blink = (now / 350) % 2 == 0L
            val what = if (Thor.recPad >= 0) "REC MIC" else "RESAMPLE"
            val target = if (Thor.recPad >= 0) Thor.pads[Thor.recBank][Thor.recPad].label else Thor.pads[Thor.rsmpBank][Thor.rsmpPad].label
            g.box(300f, 4f, 660f, 26f, if (blink) Pal.RED else Pal.alpha(Pal.RED, 150), 4f)
            val lvl = if (Thor.recPad >= 0) "  ${(Thor.recorder.level * 100).toInt()}%" else ""
            g.label("$what > $target$lvl   release / B to stop", 480f, 20f, 12f, Pal.TEXT, Paint.Align.CENTER, true)
        }
        // Notification pill in the status bar, left of the button toggle (so IN stays visible).
        // It pops open from its right end with an overshoot, flashes twice, drains, then snaps shut.
        val t = now - Thor.messageTime
        if (t in 0..1800 && Thor.message.isNotEmpty()) {
            val msg = g.fit(Thor.message, 26)
            val w = (msg.length * 6.7f + 30f).coerceIn(84f, 200f)
            val p = (t / 260f).coerceAtMost(1f)
            val ease = 1f + 2.70158f * (p - 1f) * (p - 1f) * (p - 1f) + 1.70158f * (p - 1f) * (p - 1f)
            val close = if (t > 1580) ((t - 1580) / 220f).coerceIn(0f, 1f) else 0f
            val ww = (w * ease * (1f - close * close)).coerceAtLeast(0f)
            if (ww > 2f) {
                val x1 = BTN_L - 8f
                val x0 = x1 - ww
                val flash = t < 520 && ((t - 40) / 120) % 2 == 0L
                g.rect(x0 - 6f, 2f, x1 + 3f, 28f, Pal.BAR)
                // glow ring for the first beat
                if (t < 360) g.outline(x0 - 3f, 1f, x1 + 3f, 29f, Pal.alpha(Pal.OR, (255 * (1f - t / 360f)).toInt()), 2f, 14f)
                g.box(x0, 4f, x1, 26f, if (flash) Pal.GREEN else Pal.OR, 11f)
                g.c.save()
                g.c.clipRect(x0 + 4f, 4f, x1 - 4f, 26f)
                // a light sweep passes across the pill once it opens
                val sweep = ((t - 260) / 420f)
                if (sweep in 0f..1f) {
                    val sx = x0 + (ww + 40f) * sweep - 20f
                    g.rect(sx, 4f, sx + 14f, 26f, Pal.alpha(Pal.PALE, 110))
                }
                g.circle(x1 - ww + 12f, 15f, 3.5f, Pal.BG)
                g.label(msg, x1 - ww + 22f, 19.5f, 10.5f, Pal.BG, bold = true)
                g.c.restore()
                val left = (1f - t / 1800f).coerceIn(0f, 1f)
                g.rect(x0 + 10f, 26f, x0 + 10f + (ww - 20f) * left, 28f, Pal.OR2)
            }
        }
    }

    // ---- Bottom screen pieces

    private const val BW = (512f - 9f * 6f) / 10f

    fun bankStrip(g: Gfx) {
        for (b in 0 until Thor.BANKS) {
            val l = 14f + b * (BW + 6f)
            val sel = b == Thor.bank
            g.box(l, 14f, l + BW, 48f, if (sel) Pal.OR else Pal.PANEL)
            if (!sel) g.outline(l, 14f, l + BW, 48f, Pal.LINE)
            g.label(Thor.bankName(b), l + BW / 2f, 37f, 16f, if (sel) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)
        }
    }

    fun bankHit(x: Float, y: Float): Int {
        if (y !in 14f..48f) return -1
        val b = ((x - 14f) / (BW + 6f)).toInt()
        return if (b in 0 until Thor.BANKS) b else -1
    }

    /** 4x4 rubber pads for the current bank. */
    fun padGrid(g: Gfx, now: Long, top: Float, bottom: Float, sub: (Pad) -> String? = { null }) {
        val pw = (512f - 30f) / 4f
        val ph = (bottom - top - 30f) / 4f
        val bank = Thor.bank
        for (i in 0 until Thor.PADS) {
            val l = 14f + (i % 4) * (pw + 10f)
            val t = top + (i / 4) * (ph + 10f)
            val r = l + pw
            val b = t + ph
            val pad = Thor.pads[bank][i]
            val fl = Thor.flashLevel(i, now)
            val lit = Thor.held[i] > 0 || fl > 0.55f
            val base = when {
                pad.empty -> Pal.PANEL
                pad.kind == 1 -> Pal.RUB_D
                pad.kind == 2 -> Pal.RUB_M
                else -> Pal.RUB
            }
            val edge = when {
                pad.empty -> Pal.LINE
                pad.kind == 1 -> Pal.RUB_D_B
                pad.kind == 2 -> Pal.RUB_M_B
                else -> Pal.BORDER
            }
            g.box(l, t, r, b, if (lit) Pal.OR else base, 10f)
            if (!lit && fl > 0.02f) g.box(l, t, r, b, Pal.alpha(Pal.OR, (fl * 160).toInt()), 10f)
            if (Glass.on && fl > 0.02f) {
                // liquid ripple spreading out from the hit
                val cx = (l + r) / 2f
                val cy = (t + b) / 2f
                g.ring(cx, cy, 14f + (1f - fl) * 70f, Pal.alpha(Pal.OR, (fl * 220).toInt()), 2f)
                g.ring(cx, cy, 8f + (1f - fl) * 40f, Pal.alpha(0xFFFFFFFF.toInt(), (fl * 160).toInt()), 1.2f)
            }
            g.c.save()
            g.c.clipRect(l, b - 6f, r, b)
            g.box(l, t, r, b, Pal.alpha(Pal.BLACK, 120), 10f)
            g.c.restore()
            g.outline(l, t, r, b, if (lit) Pal.OR2 else edge, 1f, 10f)
            if (i == Thor.cursor && !lit) g.outline(l + 3f, t + 3f, r - 3f, b - 3f, Pal.alpha(Pal.OR, 160), 1.5f, 8f)
            if ((Thor.recPad == i && Thor.recBank == bank) || (Thor.rsmpPad == i && Thor.rsmpBank == bank)) {
                if ((now / 300) % 2 == 0L) g.outline(l, t, r, b, Pal.RED, 4f, 10f)
            }
            if (Thor.deleteArmed == i) g.outline(l, t, r, b, Pal.RED, 3f, 10f)
            val ink = if (lit) Pal.BG else Pal.TEXT2
            g.label("${i + 1}", l + 10f, t + 22f, 13f, ink)
            val tag = sub(pad) ?: when {
                pad.mute -> "MUTE"
                Thor.engine.isLooping(bank, i) -> "LOOP"
                pad.isSynth -> "SYNTH"
                pad.chromatic -> "KEYS"
                pad.mode == 1 -> "GATE"
                pad.mode == 2 -> "LOOP"
                else -> null
            }
            if (tag != null) g.label(tag, r - 10f, t + 22f, 11f, if (lit) Pal.BG else if (pad.mute) Pal.RED else Pal.OR, Paint.Align.RIGHT, true)
            g.label(g.fit(pad.name, 12), l + 10f, b - 16f, 13f, if (lit) Pal.BG else if (pad.empty) Pal.DIM else Pal.TEXT, bold = true)
            // Button mode legend: which controller button plays this pad
            ButtonMode.glyph(i)?.let { gl ->
                val live = ButtonMode.live(i)
                val ink2 = if (lit) Pal.BG else if (live) Pal.OR else Pal.alpha(Pal.TEXT2, 110)
                g.label(gl, (l + r) / 2f, (t + b) / 2f + 8f, if (gl.length > 1 && gl.startsWith("L2")) 17f else 24f, ink2, Paint.Align.CENTER, true)
            }
        }
    }

    fun padHit(x: Float, y: Float, top: Float, bottom: Float): Int {
        val pw = (512f - 30f) / 4f
        val ph = (bottom - top - 30f) / 4f
        if (y < top || y > bottom || x < 14f || x > 526f) return -1
        val col = ((x - 14f) / (pw + 10f)).toInt()
        val row = ((y - top) / (ph + 10f)).toInt()
        if (col !in 0..3 || row !in 0..3) return -1
        return row * 4 + col
    }

    fun footer(g: Gfx, labels: Array<String>, on: (Int) -> Boolean, color: (Int) -> Int = { Pal.OR }) {
        val n = labels.size
        val w = (512f - (n - 1) * 6f) / n
        val size = if (n >= 7) 12.5f else if (n == 6) 14f else 15f
        for (k in 0 until n) {
            val l = 14f + k * (w + 6f)
            g.button(l, FOOT_T, l + w, FOOT_B, labels[k], on(k), color(k), size)
        }
    }

    fun footerHit(x: Float, y: Float, n: Int): Int {
        if (y !in FOOT_T..FOOT_B) return -1
        val w = (512f - (n - 1) * 6f) / n
        val k = ((x - 14f) / (w + 6f)).toInt()
        return if (k in 0 until n) k else -1
    }

    /** Waveform of [s] between sample positions [from, to). */
    /**
     * Waveform of [s] between sample positions [from, to). With [toned], each
     * column is tinted by its sound like Serato: deep orange for bass, pale amber for bright.
     */
    fun waveform(g: Gfx, s: Sample, l: Float, t: Float, r: Float, b: Float, from: Int, to: Int,
                 bright: Int, dim: Int, hiFrom: Int = Int.MIN_VALUE, hiTo: Int = Int.MAX_VALUE, toned: Boolean = false) {
        val cols = (r - l).toInt()
        if (cols <= 0 || to <= from) return
        val mid = (t + b) / 2f
        val half = (b - t) / 2f * 0.95f
        val spp = (to - from).toDouble() / cols
        for (x in 0 until cols) {
            val a = from + (x * spp).toInt()
            val e = from + ((x + 1) * spp).toInt().coerceAtLeast(a + 1)
            val pk = s.peak(a, e)
            val h = max(0.5f, pk * half)
            val inside = a >= hiFrom && a < hiTo
            val col = if (toned) {
                val c = Pal.mix(Pal.DEEP, Pal.PALE, s.toneAt(a, e))
                if (inside) c else Pal.alpha(c, 70)
            } else if (inside) bright else dim
            g.rect(l + x, mid - h, l + x + 1f, mid + h, col)
            if (toned && inside && h > 3f) g.rect(l + x, mid - h * 0.35f, l + x + 1f, mid + h * 0.35f, Pal.alpha(Pal.GREEN, 70))
        }
    }

    fun meter(g: Gfx, name: String, v: Float, x: Float, y: Float, w: Float, color: Int, value: String) {
        g.label(name, x, y, 10f, Pal.TEXT2)
        g.label(value, x + w, y, 10f, Pal.TEXT, Paint.Align.RIGHT)
        g.box(x, y + 6f, x + w, y + 12f, Pal.LINE, 3f)
        g.box(x, y + 6f, x + w * v.coerceIn(0f, 1f), y + 12f, color, 3f)
    }

    fun xyBox(g: Gfx, l: Float, t: Float, r: Float, b: Float, title: String, src: String,
              x: Float, y: Float, latched: Boolean, color: Int, readout: String) {
        g.box(l, t, r, b, Pal.PANEL)
        g.outline(l, t, r, b, Pal.LINE)
        g.label(g.fit(title, 13), l + 8f, t + 16f, 10f, color, bold = true)
        g.label(if (latched) "LATCH" else src, r - 8f, t + 16f, 10f, if (latched) color else Pal.DIM, Paint.Align.RIGHT)
        val sl = l + 8f
        val st = t + 24f
        val sr = r - 8f
        val sb = b - 22f
        g.box(sl, st, sr, sb, Pal.BG, 4f)
        val cx = (sl + sr) / 2f
        val cy = (st + sb) / 2f
        g.rect(cx - 0.5f, st, cx + 0.5f, sb, Pal.LINE)
        g.rect(sl, cy - 0.5f, sr, cy + 0.5f, Pal.LINE)
        g.circle(cx + x * (sr - sl) / 2f * 0.9f, cy + y * (sb - st) / 2f * 0.9f, 7f, color)
        g.label(g.fit(readout, 20), l + 8f, b - 7f, 10f, Pal.TEXT2)
    }

    /** Repeat helper: turns a held stick into discrete steps. */
    class Repeater {
        private var next = 0L
        fun step(v: Float, now: Long): Int {
            if (kotlin.math.abs(v) < 0.45f) {
                next = 0L
                return 0
            }
            if (now < next) return 0
            next = now + if (next == 0L) 260L else if (kotlin.math.abs(v) > 0.9f) 45L else 90L
            return if (v > 0) 1 else -1
        }
    }

    fun now(): Long = SystemClock.uptimeMillis()
}
