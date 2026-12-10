package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs

/** Step sequencer: 16 lanes (the pads of the current bank), a smooth-scrolling grid on top, one bar of steps on the pads. */
class SeqUI : ModeUI() {
    private val stepRep = Common.Repeater()
    private val laneRep = Common.Repeater()
    private val paramRep = Common.Repeater()
    private val valueRep = Common.Repeater()
    private val footer = arrayOf("LENGTH", "SWING", "COPY BAR", "CLEAR", "SONG+", "PTN SEQ", "METRO")
    private var clearArmed = 0L

    private val GL = 128f
    private val GR = 700f
    private val GT = 60f
    private val GB = 520f

    override val ownsSticks: Boolean get() = true

    // Smooth-scrolling grid: drag / fling / pinch on the top screen, follows the playhead.
    private val scroll = Scroller(32f, 8f, 64f)
    @Volatile var follow = true
    private val OV_T = 36f
    private val OV_B = 50f
    private var ovDrag = -1

    override fun tick(now: Long, dt: Float) {
        val s = stepRep.step(Thor.rx, now)
        if (s != 0) moveStep(s)
        val l = laneRep.step(Thor.ry, now)
        if (l != 0) Thor.moveCursor(l)
        val pr = paramRep.step(Thor.lx, now)
        if (pr != 0) Seq.lockParam = (Seq.lockParam + pr + Seq.LOCKS.size) % Seq.LOCKS.size
        val v = valueRep.step(-Thor.ly, now)
        if (v != 0) adjustLock(v)
        val len = Seq.pattern.length.toFloat()
        scroll.length = len
        if (Seq.playing && follow && !scroll.dragging) {
            scroll.follow(Seq.stepPos.toFloat(), dt)
            Seq.page = (Seq.stepPos.toInt() / 16).coerceIn(0, Seq.pages - 1)
        } else {
            scroll.tick(dt)
            if (scroll.dragging) Seq.page = (((scroll.pos + scroll.span / 2f) / 16f).toInt()).coerceIn(0, Seq.pages - 1)
        }
    }

    private fun moveStep(d: Int) {
        val len = Seq.pattern.length
        Seq.cursorStep = ((Seq.cursorStep + d) % len + len) % len
        Seq.page = Seq.cursorStep / 16
        scroll.reveal(Seq.cursorStep.toFloat(), 2f)
    }

    private fun adjustLock(dir: Int) {
        val e = Seq.find(Thor.bank, Thor.cursor, Seq.cursorStep)
        if (e == null) {
            Thor.toast("NO STEP HERE - A TO ADD")
            return
        }
        val n = Seq.adjust(e, Seq.lockParam, dir)
        Seq.replace(e, n)
    }

    /** Overlay for an empty step: odd beats warm (accent), odd bars light, both where they meet. 0 = none. */
    private fun stepTint(step: Int): Int {
        val oddBeat = (step / 4) % 2 == 1
        val oddBar = (step / 16) % 2 == 1
        return when {
            oddBeat && oddBar -> Pal.alpha(Pal.mix(Pal.OR, Pal.TEXT, 0.35f), 44)
            oddBeat -> Pal.alpha(Pal.OR, 34)
            oddBar -> Pal.alpha(Pal.TEXT, 16)
            else -> 0
        }
    }

    private fun stepX(step: Float, cw: Float) = GL + (step - scroll.pos) * cw

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "SEQUENCER")
        val pat = Seq.pattern
        val bank = Thor.bank
        val len = pat.length
        scroll.length = len.toFloat()
        val span = scroll.span
        val cw = (GR - GL) / span
        val rh = (GB - GT) / 16f
        val playF = if (Seq.playing) Seq.stepPos.toFloat() else -1f
        val play = if (Seq.playing) Seq.stepPos.toInt() else -1

        // FOLLOW chip (above the lane names)
        g.box(14f, OV_T - 2f, GL - 8f, OV_B + 2f, if (follow) Pal.OR else Pal.BAR, 5f)
        if (!follow) g.outline(14f, OV_T - 2f, GL - 8f, OV_B + 2f, Pal.LINE, 1f, 5f)
        g.label("FOLLOW", (14f + GL - 8f) / 2f, OV_B - 3f, 9.5f, if (follow) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)

        // Overview of the whole pattern with the visible window
        val ow = GR - GL
        g.box(GL, OV_T, GR, OV_B, Pal.BAR, 3f)
        val evs = pat.events
        for (e in evs) {
            if (e.step >= len) continue
            val x = GL + ow * e.step / len
            g.rect(x, OV_T + 2f + (e.pad / 16f) * (OV_B - OV_T - 4f), x + 1.5f, OV_T + 4f + (e.pad / 16f) * (OV_B - OV_T - 4f),
                if (e.bank == bank) Pal.TEXT2 else Pal.DIM)
        }
        for (b in 1 until (len + 15) / 16) g.rect(GL + ow * b * 16f / len, OV_T, GL + ow * b * 16f / len + 1f, OV_B, Pal.LINE)
        val vx0 = GL + ow * (scroll.pos / len).coerceIn(0f, 1f)
        val vx1 = GL + ow * ((scroll.pos + span) / len).coerceIn(0f, 1f)
        g.outline(vx0, OV_T - 1f, vx1, OV_B + 1f, Pal.OR, 1.5f, 3f)
        if (playF >= 0) g.rect(GL + ow * playF / len, OV_T, GL + ow * playF / len + 2f, OV_B, Pal.GREEN)

        val first = scroll.pos.toInt().coerceAtLeast(0)
        val last = (scroll.pos + span).toInt().coerceAtMost(len - 1)
        g.c.save()
        g.c.clipRect(GL, 50f, GR, GB)
        // step numbers / bar labels
        for (step in first..last) {
            val x = stepX(step.toFloat(), cw)
            val isBar = step % 16 == 0
            val showNum = isBar || (cw > 22f && step % 4 == 0) || cw > 30f
            if (showNum) g.label(if (isBar) "BAR ${step / 16 + 1}" else "${step % 16 + 1}", x + 2f, 58f, if (isBar) 9.5f else 8.5f,
                if (step == play) Pal.OR else if (isBar) Pal.TEXT2 else Pal.DIM, bold = isBar)
        }
        g.c.restore()

        for (lane in 0 until 16) {
            val y = GT + lane * rh
            val pad = Thor.pads[bank][lane]
            val sel = lane == Thor.cursor
            g.box(14f, y + 1f, GL - 8f, y + rh - 1f, if (sel) Pal.LINE else Pal.BAR, 3f)
            if (sel) g.outline(14f, y + 1f, GL - 8f, y + rh - 1f, Pal.OR, 1f, 3f)
            if (pad.cut) g.box(14f, y + 2f, 17f, y + rh - 2f, Pal.BLUE, 1.5f)
            g.label(g.fit(pad.name, 10), 20f, y + rh / 2f + 4f, 10.5f, if (pad.empty) Pal.DIM else if (pad.mute) Pal.RED else Pal.TEXT, bold = sel)
        }
        g.c.save()
        g.c.clipRect(GL, GT, GR, GB)
        val gap = if (cw > 12f) 1f else 0.5f
        for (lane in 0 until 16) {
            val y = GT + lane * rh
            for (step in first..last) {
                val x = stepX(step.toFloat(), cw)
                val rad = if (cw > 10f) 3f else 1f
                g.box(x + gap, y + 1f, x + cw - gap, y + rh - 1f, if (step == play) Pal.LINE else Pal.PANEL, rad)
                // every other beat (4 steps) gets a warm tint, every other bar a light one, so beats and bars read at a glance
                if (step != play) {
                    val tint = stepTint(step)
                    if (tint != 0) g.box(x + gap, y + 1f, x + cw - gap, y + rh - 1f, tint, rad)
                }
            }
        }
        // bar lines
        for (step in first..last + 1) if (step % 16 == 0) {
            val x = stepX(step.toFloat(), cw)
            g.rect(x - 1f, GT, x + 1f, GB, Pal.BORDER)
        }
        for (e in evs) {
            if (e.bank != bank || e.step < first || e.step > last) continue
            val x = stepX(e.step.toFloat(), cw)
            val y = GT + e.pad * rh
            val pad = Thor.pads[bank][e.pad]
            val col = when (pad.kind) { 1 -> Pal.OR; 2 -> Pal.BLUE; else -> Pal.TEXT2 }
            val w = if (e.len > 1 && (pad.mode != 0 || pad.chromatic)) cw * e.len else cw
            g.box(x + gap + 1f, y + 2f, x + w - gap - 1f, y + rh - 2f, Pal.alpha(col, (90 + 165 * e.vel).toInt()), if (cw > 10f) 3f else 1f)
            if (e.locked && cw > 12f) g.circle(x + cw - 6f, y + 6f, 2.5f, Pal.BG)
            if (e.prob < 100 && cw > 18f) g.label("${e.prob}", x + 3f, y + rh - 4f, 8f, Pal.BG)
        }
        // Cursor
        val cx = stepX(Seq.cursorStep.toFloat(), cw)
        g.outline(cx, GT + Thor.cursor * rh, cx + cw, GT + (Thor.cursor + 1) * rh, Pal.TEXT, 2f, 3f)
        // Smooth playhead
        if (playF >= 0) {
            val px = stepX(playF, cw)
            g.rect(px - 1f, GT, px + 1f, GB, Pal.GREEN)
        }
        g.c.restore()
        // edge fades hint there's more to scroll to
        if (scroll.pos > 0.05f) g.rect(GL, GT, GL + 3f, GB, Pal.OR)
        if (scroll.pos < scroll.maxPos - 0.05f) g.rect(GR - 3f, GT, GR, GB, Pal.OR)
        g.label("drag to scroll · pinch to zoom · ${span.toInt()} steps shown", GL, GB + 14f, 9f, Pal.DIM)
        panel(g)
    }

    // ---- SWING knob (top-right panel): drag up / down, tap for the next preset amount
    private val SK_X = 890f
    private val SK_Y = 432f
    private val SK_R = 24f
    private var swingDrag = -1
    private var swingY0 = 0f
    private var swingV0 = 50
    private var swingMoved = false
    private val skPath by lazy { android.graphics.Path() }
    private val skPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }

    private fun skArc(g: Gfx, from: Float, to: Float, color: Int, w: Float) {
        if (to - from < 0.004f) return
        skPath.reset()
        val steps = maxOf(2, ((to - from) * 36).toInt())
        for (i in 0..steps) {
            val n = from + (to - from) * i / steps
            val a = Math.toRadians(135.0 + 270.0 * n)
            val px = SK_X + (Math.cos(a) * (SK_R + 7f)).toFloat()
            val py = SK_Y + (Math.sin(a) * (SK_R + 7f)).toFloat()
            if (i == 0) skPath.moveTo(px, py) else skPath.lineTo(px, py)
        }
        skPaint.color = color
        skPaint.strokeWidth = w
        g.c.drawPath(skPath, skPaint)
    }

    private fun swingKnob(g: Gfx, l: Float) {
        val v = ((Seq.swing - 50) / 25f).coerceIn(0f, 1f)
        g.label("SWING", l + 12f, SK_Y - 12f, 12f, if (swingDrag >= 0) Pal.OR else Pal.TEXT, bold = true)
        g.pixel("${Seq.swing}%", l + 12f, SK_Y + 22f, 30f, Pal.OR)
        g.label(if (Seq.swing == 50) "STRAIGHT" else if (Seq.swing <= 58) "LIGHT SHUFFLE" else if (Seq.swing <= 66) "SHUFFLE" else "HEAVY / TRIPLET",
            l + 92f, SK_Y + 18f, 9.5f, Pal.DIM, bold = true)
        skArc(g, 0f, 1f, Pal.LINE, 5f)
        skArc(g, 0f, v, Pal.OR, 5f)
        g.circle(SK_X, SK_Y, SK_R, Pal.RUB_D)
        g.ring(SK_X, SK_Y, SK_R, if (swingDrag >= 0) Pal.OR2 else Pal.RUB_D_B, if (swingDrag >= 0) 2f else 1f)
        val a = Math.toRadians(135.0 + 270.0 * v)
        g.line(SK_X + (Math.cos(a) * 7).toFloat(), SK_Y + (Math.sin(a) * 7).toFloat(),
            SK_X + (Math.cos(a) * (SK_R - 4)).toFloat(), SK_Y + (Math.sin(a) * (SK_R - 4)).toFloat(), Pal.OR, 3f)
    }

    /** True when the touch belongs to the swing knob. */
    private fun swingTouch(x: Float, y: Float, action: Int, id: Int): Boolean {
        when (action) {
            VirtualView.DOWN -> {
                if (x < 712f || y !in (SK_Y - SK_R - 26f)..(SK_Y + SK_R + 20f)) return false
                swingDrag = id; swingY0 = y; swingV0 = Seq.swing; swingMoved = false
                return true
            }
            VirtualView.MOVE -> {
                if (id != swingDrag) return false
                if (!swingMoved && kotlin.math.abs(y - swingY0) < 6f) return true
                swingMoved = true
                Seq.swing = (swingV0 + ((swingY0 - y) / 6f).toInt()).coerceIn(50, 75)
                return true
            }
            VirtualView.UP -> {
                if (id != swingDrag) return false
                swingDrag = -1
                if (!swingMoved) Seq.cycleSwing()
                return true
            }
        }
        return false
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (swingTouch(x, y, action, id)) return
        val now = Common.now()
        val rh = (GB - GT) / 16f
        // FOLLOW chip
        if (action == VirtualView.DOWN && y in (OV_T - 4f)..(OV_B + 4f) && x < GL - 4f) {
            follow = !follow
            Thor.toast(if (follow) "FOLLOW PLAYHEAD ON" else "FOLLOW OFF")
            return
        }
        // Overview strip: touch or drag to jump the view there
        if ((action == VirtualView.DOWN && y in (OV_T - 4f)..(OV_B + 6f) && x in GL..GR) || id == ovDrag) {
            if (action == VirtualView.UP) {
                ovDrag = -1
                return
            }
            ovDrag = id
            val len = Seq.pattern.length
            val at = (x - GL) / (GR - GL) * len
            scroll.animateTo(at - scroll.span / 2f)
            Seq.page = (at.toInt() / 16).coerceIn(0, Seq.pages - 1)
            return
        }
        // Lane names
        if (action == VirtualView.DOWN && x < GL && y in GT..GB) {
            Thor.cursor = ((y - GT) / rh).toInt().coerceIn(0, 15)
            return
        }
        // Grid: drag scrolls, pinch zooms, a tap toggles the cell
        if (action == VirtualView.DOWN && (y !in GT..GB || x !in GL..GR)) return
        if (scroll.touch(x, y, action, id, GL, GR - GL, now)) {
            val cw = (GR - GL) / scroll.span
            val tx = scroll.tapX
            val ty = scroll.tapY
            val step = (scroll.pos + (tx - GL) / cw).toInt()
            val lane = ((ty - GT) / rh).toInt().coerceIn(0, 15)
            if (step !in 0 until Seq.pattern.length) return
            Thor.cursor = lane
            Seq.cursorStep = step
            if (Seq.toggle(Thor.bank, lane, step)) Thor.engine.trigger(Thor.bank, lane, 0.85f, false, 0)
        }
    }

    private fun panel(g: Gfx) {
        val l = 712f
        val pat = Seq.pattern
        g.box(l, 44f, 946f, 526f, Pal.PANEL)
        g.outline(l, 44f, 946f, 526f, Pal.LINE)
        g.pixel("PATTERN ${Seq.current + 1}", l + 12f, 72f, 30f, Pal.OR)
        if (Seq.queued >= 0) g.label("NEXT ${Seq.queued + 1}", 934f, 68f, 11f, Pal.OR2, Paint.Align.RIGHT, true)
        var y = 92f
        fun row(k: String, v: String, on: Boolean = false) {
            g.label(k, l + 12f, y, 11f, if (on) Pal.OR else Pal.TEXT2, bold = on)
            g.label(v, 934f, y, 11f, if (on) Pal.OR else Pal.TEXT, Paint.Align.RIGHT, on)
            y += 19f
        }
        row("LENGTH", "${Seq.bars} BAR" + (if (Seq.bars > 1) "S" else "") + " · ${pat.length} STEPS")
        row("SWING", "${Seq.swing}%")
        row("EVENTS", "${pat.events.size}")
        row("RECORD", if (Seq.recording) "ARMED" else "OFF", Seq.recording)
        y += 8f
        val pad = Thor.cursorPad
        g.label("STEP ${Seq.cursorStep + 1} · ${pad.label}", l + 12f, y, 12f, Pal.TEXT, bold = true)
        if (pad.cut) g.label("CUTOFF", 934f, y, 11f, Pal.BLUE, Paint.Align.RIGHT, true)
        y += 20f
        val e = Seq.find(Thor.bank, Thor.cursor, Seq.cursorStep)
        if (e == null) {
            g.label("empty step - A adds it", l + 12f, y, 10.5f, Pal.DIM)
            y += 19f * 5
        } else {
            for (k in Seq.LOCKS.indices) row(Seq.LOCKS[k], Seq.lockValue(e, k), k == Seq.lockParam)
        }
        y += 6f
        g.label("PATTERN SEQ " + if (Seq.songMode) "ON" else "OFF", l + 12f, y, 12f, if (Seq.songMode) Pal.OR else Pal.TEXT2, bold = true)
        y += 18f
        val song = Seq.song
        if (song.isEmpty()) g.label("SONG+ adds this pattern to it", l + 12f, y, 10f, Pal.DIM)
        else {
            val txt = song.mapIndexed { i, p -> if (Seq.songMode && i == Seq.songIndex) "[${p + 1}]" else "${p + 1}" }.joinToString(" ")
            var line = 0
            for (chunk in txt.chunked(30)) {
                if (line > 2) break
                g.label(chunk, l + 12f, y + line * 14f, 10f, Pal.TEXT)
                line++
            }
        }
        swingKnob(g, l)
        g.label("A step  X rec  Y copy bar  B back", l + 12f, 488f, 9.5f, Pal.DIM)
        g.label("R-STICK cursor  L-STICK lock < > value", l + 12f, 502f, 9.5f, Pal.DIM)
        g.label("SHIFT+D-PAD < > pattern · SHIFT+X ptn seq", l + 12f, 516f, 9.5f, Pal.DIM)
    }

    override fun drawBottom(g: Gfx, now: Long) {
        val pat = Seq.pattern
        val pad = Thor.cursorPad
        g.label("${pad.label} ${g.fit(pad.name, 4)}", 14f, 36f, 13f, Pal.TEXT, bold = true)
        g.button(CUT_L, 14f, CUT_R, 48f, "CUTOFF", pad.cut, Pal.BLUE, 11.5f)
        g.button(206f, 14f, 244f, 48f, "<", false, Pal.OR, 15f)
        g.box(248f, 14f, 340f, 48f, Pal.PANEL, 8f)
        g.pixel("BAR ${Seq.page + 1}/${Seq.pages}", 294f, 40f, 22f, Pal.OR, Paint.Align.CENTER)
        g.button(344f, 14f, 382f, 48f, ">", false, Pal.OR, 15f)
        g.button(390f, 14f, 456f, 48f, "BAR -", false, Pal.OR, 12f)
        g.button(460f, 14f, 526f, 48f, "BAR +", false, Pal.OR, 12f)
        val w = (512f - 30f) / 4f
        val h = (548f - 58f - 30f) / 4f
        val play = if (Seq.playing) Seq.stepPos.toInt() else -1
        for (s in 0 until 16) {
            val step = Seq.page * 16 + s
            val l = 14f + (s % 4) * (w + 10f)
            val t = 58f + (s / 4) * (h + 10f)
            val e = Seq.find(Thor.bank, Thor.cursor, step)
            val inPat = step < pat.length
            val col = when (pad.kind) { 1 -> Pal.OR; 2 -> Pal.BLUE; else -> Pal.TEXT2 }
            g.box(l, t, l + w, t + h, if (e != null) col else Pal.PANEL, 10f)
            if (e == null) { val tint = stepTint(step); if (tint != 0) g.box(l, t, l + w, t + h, tint, 10f) }
            g.outline(l, t, l + w, t + h, if (step == play) Pal.GREEN else Pal.BORDER, if (step == play) 3f else 1f, 10f)
            if (step == Seq.cursorStep) g.outline(l + 4f, t + 4f, l + w - 4f, t + h - 4f, Pal.TEXT, 1.5f, 8f)
            g.label("${step + 1}", l + 10f, t + 22f, 14f, if (e != null) Pal.BG else Pal.TEXT2, bold = true)
            if (e != null && e.locked) g.label("LOCK", l + w - 10f, t + h - 12f, 10f, Pal.BG, Paint.Align.RIGHT, true)
            if (!inPat) g.box(l, t, l + w, t + h, Pal.alpha(Pal.BG, 170), 10f)
        }
        Common.footer(g, footer, { k ->
            when (k) {
                3 -> System.currentTimeMillis() - clearArmed < 2500
                5 -> false
                6 -> Thor.engine.metronome
                else -> false
            }
        })
    }

    private val CUT_L = 122f
    private val CUT_R = 200f

    /** CUTOFF on the cursor pad: CUTOFF pads in a bank cut each other off (hi-hat choke). */
    fun toggleCut() {
        val p = Thor.cursorPad
        Thor.markUndo(p)
        p.cut = !p.cut
        val n = Thor.pads[Thor.bank].count { it.cut }
        Thor.toast("${p.label} CUTOFF ${if (p.cut) "ON" else "OFF"} · $n IN GROUP")
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in 14f..48f && x in CUT_L..CUT_R) {
            toggleCut()
            return
        }
        if (y in 14f..48f && x >= 206f) {
            when {
                x < 246f -> gotoPage(Seq.page - 1)
                x in 344f..384f -> gotoPage(Seq.page + 1)
                x in 390f..456f -> Seq.setBars(Seq.bars - 1)
                x > 458f -> Seq.setBars(Seq.bars + 1)
            }
            return
        }
        val w = (512f - 30f) / 4f
        val h = (548f - 58f - 30f) / 4f
        if (y in 58f..548f) {
            val col = ((x - 14f) / (w + 10f)).toInt()
            val row = ((y - 58f) / (h + 10f)).toInt()
            if (col in 0..3 && row in 0..3) {
                val step = Seq.page * 16 + row * 4 + col
                if (step < Seq.pattern.length) {
                    Seq.cursorStep = step
                    if (Seq.toggle(Thor.bank, Thor.cursor, step)) Thor.engine.trigger(Thor.bank, Thor.cursor, 0.85f, false, 0)
                }
            }
            return
        }
        footerAction(Common.footerHit(x, y, footer.size))
    }

    private fun gotoPage(pg: Int) {
        val n = Seq.pages
        val p = ((pg % n) + n) % n
        Seq.page = p
        Seq.cursorStep = p * 16 + Seq.cursorStep % 16
        scroll.length = Seq.pattern.length.toFloat()
        scroll.animateTo(p * 16f - (scroll.span - 16f).coerceAtLeast(0f) / 2f)
    }

    private fun footerAction(k: Int) {
        when (k) {
            0 -> Seq.cycleLength()
            1 -> Seq.cycleSwing()
            2 -> Seq.copyPageForward()
            3 -> {
                val now = System.currentTimeMillis()
                if (now - clearArmed < 2500) {
                    Seq.clear()
                    clearArmed = 0L
                } else {
                    clearArmed = now
                    Thor.toast("TAP CLEAR AGAIN")
                }
            }
            4 -> {
                Seq.song = Seq.song + Seq.current
                Thor.toast("PATTERN SEQ: ${Seq.song.size} PARTS")
            }
            5 -> Modes.go(ModeId.SONG)
            6 -> {
                Thor.engine.metronome = !Thor.engine.metronome
                Thor.toast(if (Thor.engine.metronome) "METRONOME ON" else "METRONOME OFF")
            }
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) {
                if (shift) Seq.selectPattern((if (Seq.queued >= 0) Seq.queued else Seq.current) - 1) else moveStep(-1)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                if (shift) Seq.selectPattern((if (Seq.queued >= 0) Seq.queued else Seq.current) + 1) else moveStep(1)
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (down) Thor.moveCursor(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) Thor.moveCursor(1)
            KeyEvent.KEYCODE_BUTTON_A -> if (down) {
                if (Seq.toggle(Thor.bank, Thor.cursor, Seq.cursorStep)) Thor.engine.trigger(Thor.bank, Thor.cursor, 0.85f, false, 0)
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (down) Seq.toggleRecord()
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) Seq.copyPageForward()
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
