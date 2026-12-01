package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/** Piano roll for the cursor pad (played chromatically), plus a scale-locked note grid. */
class PianoUI : ModeUI() {
    private var cursorStep = 0
    private var cursorNote = 0
    private var viewLow = -7
    private var octave = 0
    private var scale: Int
        get() = Key.scale
        set(v) { Key.scale = v }
    private var root: Int
        get() = Key.root
        set(v) { Key.root = v }
    private var chord = false
    private var scaleLock = true
    private var page = 0
    private val stepRep = Common.Repeater()
    private val noteRep = Common.Repeater()
    private val lenRep = Common.Repeater()
    private val velRep = Common.Repeater()
    private val pointerNotes = HashMap<Int, IntArray>()
    private val footer = arrayOf("CHORD", "LOCK", "CLR PAD", "METRO", "BACK")

    private val GL = 64f
    private val GR = 700f
    private val GT = 44f
    private val GB = 452f
    private val ROWS = 24
    private val COLS = 32

    override val ownsSticks: Boolean get() = true

    override fun onEnter() {
        val p = Thor.cursorPad
        if (p.sample != null && !p.chromatic) {
            p.chromatic = true
            Thor.toast("${p.label} IS NOW KEYS")
        }
    }

    override fun tick(now: Long, dt: Float) {
        val s = stepRep.step(Thor.rx, now)
        if (s != 0) moveStep(s)
        val n = noteRep.step(-Thor.ry, now)
        if (n != 0) moveNote(n)
        val l = lenRep.step(Thor.lx, now)
        if (l != 0) editNote { it.copy(len = (it.len + l).coerceIn(1, 64)) }
        val v = velRep.step(-Thor.ly, now)
        if (v != 0) editNote { it.copy(vel = (it.vel + v * 0.05f).coerceIn(0.05f, 1f)) }
    }

    private fun moveStep(d: Int) {
        val len = Seq.pattern.length
        cursorStep = ((cursorStep + d) % len + len) % len
        page = cursorStep / COLS
    }

    private fun moveNote(d: Int) {
        var n = cursorNote + d
        if (scaleLock) {
            var guard = 0
            while (!Scales.inScale(n, root, scale) && guard < 12) {
                n += d
                guard++
            }
        }
        cursorNote = n.coerceIn(-36, 36)
        if (cursorNote < viewLow) viewLow = cursorNote
        if (cursorNote >= viewLow + ROWS) viewLow = cursorNote - ROWS + 1
    }

    private fun noteAt(step: Int, note: Int): Ev? =
        Seq.pattern.events.firstOrNull { it.bank == Thor.bank && it.pad == Thor.cursor && it.pitch == note && step >= it.step && step < it.step + it.len }

    private fun editNote(f: (Ev) -> Ev) {
        val e = noteAt(cursorStep, cursorNote) ?: return
        Seq.replace(e, f(e))
    }

    private fun toggleNote() {
        val e = noteAt(cursorStep, cursorNote)
        if (e != null) {
            Seq.remove(e)
        } else {
            Seq.add(Ev(cursorStep, Thor.bank, Thor.cursor, 0.85f, cursorNote, 2))
            Thor.playNote(Thor.cursor, cursorNote)
        }
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "PIANO ROLL")
        val pat = Seq.pattern
        val rh = (GB - GT) / ROWS
        val cw = (GR - GL) / COLS
        val first = page * COLS
        val play = if (Seq.playing) Seq.stepPos.toInt() else -1
        for (r in 0 until ROWS) {
            val note = viewLow + ROWS - 1 - r
            val y = GT + r * rh
            val pc = ((note % 12) + 12) % 12
            val black = pc in intArrayOf(1, 3, 6, 8, 10)
            val inScale = Scales.inScale(note, root, scale)
            g.rect(14f, y, GL - 4f, y + rh - 1f, if (black) Pal.LINE else Pal.TEXT2)
            if (pc == 0 || note == cursorNote) g.label(Scales.name(note), 18f, y + rh - 3f, 9f, if (black) Pal.TEXT else Pal.BG, bold = true)
            g.rect(GL, y, GR, y + rh - 1f, if (pc == ((root % 12) + 12) % 12) Pal.alpha(Pal.OR, 26) else if (inScale) Pal.PANEL else Pal.BG)
        }
        for (c in 0..COLS) {
            val x = GL + c * cw
            val st = first + c
            g.rect(x, GT, x + 1f, GB, if (st % 16 == 0) Pal.BORDER else if (st % 4 == 0) Pal.LINE else Pal.alpha(Pal.LINE, 90))
        }
        if (play in first until first + COLS) {
            val x = GL + (play - first) * cw
            g.rect(x, GT, x + cw, GB, Pal.alpha(Pal.GREEN, 40))
        }
        if (pat.length < first + COLS) {
            val x = GL + (pat.length - first).coerceAtLeast(0) * cw
            g.rect(x, GT, GR, GB, Pal.alpha(Pal.BG, 190))
        }
        val notes = Seq.notesFor(Thor.bank, Thor.cursor)
        for (e in notes) {
            val r = viewLow + ROWS - 1 - e.pitch
            if (r !in 0 until ROWS) continue
            val x0 = GL + (e.step - first) * cw
            val x1 = x0 + e.len * cw
            if (x1 < GL || x0 > GR) continue
            val y = GT + r * rh
            g.box(maxOf(GL, x0) + 1f, y + 1f, minOf(GR, x1) - 1f, y + rh - 2f, Pal.alpha(Pal.OR, (110 + 145 * e.vel).toInt()), 3f)
        }
        val cy = GT + (viewLow + ROWS - 1 - cursorNote) * rh
        val cx = GL + (cursorStep - first) * cw
        g.outline(cx, cy, cx + cw, cy + rh, Pal.TEXT, 2f, 2f)

        // velocity lane
        g.box(GL, 462f, GR, 522f, Pal.PANEL, 4f)
        g.label("VEL", 18f, 496f, 10f, Pal.DIM)
        for (e in notes) {
            val x = GL + (e.step - first) * cw
            if (x < GL || x > GR) continue
            val h = 52f * e.vel
            g.rect(x + 2f, 518f - h, x + 6f, 518f, Pal.OR2)
        }
        panel(g)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN || x !in GL..GR || y !in GT..GB) return
        val rh = (GB - GT) / ROWS
        val cw = (GR - GL) / COLS
        val note = viewLow + ROWS - 1 - ((y - GT) / rh).toInt()
        val step = page * COLS + ((x - GL) / cw).toInt()
        if (step >= Seq.pattern.length) return
        if (step == cursorStep && note == cursorNote) toggleNote() else {
            cursorStep = step
            cursorNote = note
        }
    }

    private fun panel(g: Gfx) {
        val l = 712f
        g.box(l, 44f, 946f, 526f, Pal.PANEL)
        g.outline(l, 44f, 946f, 526f, Pal.LINE)
        val p = Thor.cursorPad
        g.label(p.label + " " + g.fit(p.name, 12), l + 12f, 68f, 13f, Pal.OR, bold = true)
        var y = 94f
        fun row(k: String, v: String, on: Boolean = false) {
            g.label(k, l + 12f, y, 11f, Pal.TEXT2)
            g.label(v, 934f, y, 11f, if (on) Pal.OR else Pal.TEXT, Paint.Align.RIGHT, on)
            y += 20f
        }
        row("KEYS", if (p.chromatic) "ON" else "OFF", p.chromatic)
        row("SCALE", Scales.NAMES[scale])
        row("ROOT", Scales.NOTE[((root % 12) + 12) % 12])
        row("SCALE LOCK", if (scaleLock) "ON" else "OFF", scaleLock)
        row("CHORD", if (chord) "ON" else "OFF", chord)
        row("PATTERN", "${Seq.current + 1} · ${Seq.pattern.length} STEPS")
        y += 8f
        row("CURSOR", "${Scales.name(cursorNote)} · STEP ${cursorStep + 1}")
        val e = noteAt(cursorStep, cursorNote)
        if (e != null) {
            row("NOTE LENGTH", "${e.len} STEPS")
            row("VELOCITY", "${(e.vel * 127).toInt()}")
        } else {
            g.label("no note - A adds one", l + 12f, y, 10.5f, Pal.DIM)
        }
        if (p.empty) g.label("this pad is empty", l + 12f, 440f, 11f, Pal.RED)
        g.label("R-STICK move  L-STICK X length Y velocity", l + 12f, 474f, 9.5f, Pal.DIM)
        g.label("A add/delete  X delete  Y scale lock", l + 12f, 490f, 9.5f, Pal.DIM)
        g.label("D-PAD move  START play  B back", l + 12f, 506f, 9.5f, Pal.DIM)
    }

    private fun gridNotes(): IntArray = Scales.notes(root, scale, octave - 1, 16)

    override fun drawBottom(g: Gfx, now: Long) {
        val top = arrayOf("OCT -", "OCT +", Scales.NAMES[scale], "ROOT " + Scales.NOTE[((root % 12) + 12) % 12])
        val tw = (512f - 18f) / 4f
        for (i in 0 until 4) g.button(14f + i * (tw + 6f), 14f, 14f + i * (tw + 6f) + tw, 52f, top[i], false, Pal.OR, 12.5f)
        val notes = gridNotes()
        val w = (512f - 30f) / 4f
        val h = (548f - 62f - 30f) / 4f
        val held = pointerNotes.values.flatMap { it.toList() }.toSet()
        for (i in 0 until 16) {
            val row = 3 - i / 4
            val col = i % 4
            val l = 14f + col * (w + 10f)
            val t = 62f + row * (h + 10f)
            val n = notes[i]
            val isRoot = ((n - root) % 12 + 12) % 12 == 0
            val lit = n in held
            g.box(l, t, l + w, t + h, if (lit) Pal.OR else if (isRoot) Pal.RUB_D else Pal.RUB, 10f)
            g.outline(l, t, l + w, t + h, if (isRoot) Pal.RUB_D_B else Pal.BORDER, 1f, 10f)
            g.label(Scales.name(n), l + 10f, t + 26f, 16f, if (lit) Pal.BG else Pal.TEXT, bold = true)
            g.label(if (isRoot) "ROOT" else "", l + 10f, t + h - 12f, 10f, if (lit) Pal.BG else Pal.OR)
        }
        Common.footer(g, footer, { k -> (k == 0 && chord) || (k == 1 && scaleLock) || (k == 3 && Thor.engine.metronome) })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.UP) {
            pointerNotes.remove(id)?.forEach { Thor.releaseNote(Thor.cursor, it) }
            return
        }
        if (action != VirtualView.DOWN) return
        if (y in 14f..52f) {
            val tw = (512f - 18f) / 4f
            when (((x - 14f) / (tw + 6f)).toInt()) {
                0 -> octave = (octave - 1).coerceIn(-2, 2)
                1 -> octave = (octave + 1).coerceIn(-2, 2)
                2 -> { scale = (scale + 1) % Scales.NAMES.size; Thor.toast(Scales.NAMES[scale]) }
                3 -> { root = (root + 1) % 12; Thor.toast("ROOT ${Scales.NOTE[root]}") }
            }
            return
        }
        val w = (512f - 30f) / 4f
        val h = (548f - 62f - 30f) / 4f
        if (y in 62f..548f) {
            val col = ((x - 14f) / (w + 10f)).toInt()
            val row = ((y - 62f) / (h + 10f)).toInt()
            if (col !in 0..3 || row !in 0..3) return
            val i = (3 - row) * 4 + col
            val notes = gridNotes()
            val n = notes[i]
            val played = if (chord) intArrayOf(n, notes.getOrElse(i + 2) { n + 7 }, notes.getOrElse(i + 4) { n + 12 }) else intArrayOf(n)
            pointerNotes[id] = played
            for (nn in played) Thor.playNote(Thor.cursor, nn)
            cursorNote = n
            if (cursorNote < viewLow) viewLow = cursorNote
            if (cursorNote >= viewLow + ROWS) viewLow = cursorNote - ROWS + 1
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> chord = !chord
            1 -> scaleLock = !scaleLock
            2 -> {
                val p = Seq.pattern
                p.events = p.events.filter { !(it.bank == Thor.bank && it.pad == Thor.cursor) }.toTypedArray()
                Thor.toast("NOTES CLEARED")
            }
            3 -> Thor.engine.metronome = !Thor.engine.metronome
            4 -> Modes.go(ModeId.PERFORM)
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) moveStep(if (shift) -4 else -1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) moveStep(if (shift) 4 else 1)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) moveNote(if (shift) 12 else 1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) moveNote(if (shift) -12 else -1)
            KeyEvent.KEYCODE_BUTTON_A -> if (down) toggleNote()
            KeyEvent.KEYCODE_BUTTON_X -> if (down) noteAt(cursorStep, cursorNote)?.let { Seq.remove(it) }
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) {
                scaleLock = !scaleLock
                Thor.toast(if (scaleLock) "SCALE LOCK ON" else "SCALE LOCK OFF")
            }
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
