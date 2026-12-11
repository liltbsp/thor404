package com.merchdept.thor404

import android.graphics.Paint
import android.graphics.Path
import android.view.KeyEvent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * HI-SCORE page: the video-game lead synth + sampler.
 * Top: preset cartridge, two chip oscillators, two sample slots, six CRAFT macros, a game-style scope.
 * Bottom: PLAY (chord lock, WATERFALL, keyboard) · CHORDS (slot editor, quick progressions) · ARP · FX.
 * Edits the cursor pad when it is a HI-SCORE pad; otherwise a scratch sound you put on the pad with MAKE SYNTH.
 */
class HiScoreUI : ModeUI() {
    private val TABS = arrayOf("PLAY", "CHORDS", "ARP", "FX")
    var tab = 0
    private val scratch = HiScore.PRESETS[0].copy()
    private var octave = 0
    private var hold = false
    private var editSlot = 0
    private var slotPage = 0
    /** Slot last played (lit on the chord cards). */
    private var playingSlot = -1
    private var combo = 0
    private var score = 0
    private var lastNoteAt = 0L
    val wheel = WheelPicker()

    private fun isHi(p: Patch?) = p != null && p[P.ENGINE] > 0.5f
    private val onPad: Boolean get() = isHi(Thor.cursorPad.synth)
    private fun patch(): Patch = if (onPad) Thor.cursorPad.synth!! else scratch
    /** The HI-SCORE pad last open on this page (where TO HS sends pads). */
    private var lastPad: Pad? = null

    /** Put pad [b]/[p]'s audio in sample slot A (0) or B (1) of the HI-SCORE sound you're working on. */
    fun sendPad(b: Int, p: Int, slot: Int) {
        val src = Thor.pads[b][p]
        if (src.sample == null) { Thor.toast("${src.label} HAS NO AUDIO"); return }
        val lp = lastPad?.takeIf { isHi(it.synth) }
        val pt = lp?.synth ?: scratch
        if (lp != null) Thor.markUndo(lp)
        val param = if (slot == 0) P.S_A else P.S_B
        val lvl = if (slot == 0) P.S_A_LVL else P.S_B_LVL
        pt[param] = HiScore.padRef(b, p).toFloat()
        if (pt[lvl] < 0.05f) pt[lvl] = 0.5f
        Thor.toast("${src.label} ${src.name} → HI-SCORE SLOT ${if (slot == 0) "A" else "B"}" + if (lp != null) " ON ${lp.label}" else " · MAKE SYNTH TO KEEP IT")
    }

    // ---------------------------------------------------------------- touch targets (rebuilt every frame)

    private class Hit(val l: Float, val t: Float, val r: Float, val b: Float, val param: Int = -1, val macro: Int = -1,
                      val scale: Float = 1f, val tap: (() -> Unit)? = null)
    private val topHits = ArrayList<Hit>()
    private val botHits = ArrayList<Hit>()
    private class Drag(val hit: Hit, val y0: Float, val v0: Float) { var moved = false }
    private val drags = HashMap<Int, Drag>()

    private fun hitAt(list: List<Hit>, x: Float, y: Float): Hit? = list.lastOrNull { x in it.l..it.r && y in it.t..it.b }

    private fun startDrag(list: List<Hit>, x: Float, y: Float, id: Int): Boolean {
        val h = hitAt(list, x, y) ?: return false
        val pt = patch()
        val v0 = when {
            h.macro >= 0 -> HiScore.MACROS[h.macro].get(pt)
            h.param >= 0 -> P.norm(h.param, pt[h.param])
            else -> 0f
        }
        drags[id] = Drag(h, y, v0)
        return true
    }

    private fun moveDrag(y: Float, id: Int) {
        val d = drags[id] ?: return
        if (!d.moved && abs(y - d.y0) < 8f) return
        if (!d.moved) { d.moved = true; if (onPad) Thor.markUndo(Thor.cursorPad) }
        val h = d.hit
        val nv = (d.v0 + (d.y0 - y) / 160f * h.scale).coerceIn(0f, 1f)
        val pt = patch()
        if (h.macro >= 0) HiScore.MACROS[h.macro].set(pt, nv)
        else if (h.param >= 0) {
            val df = P.defs[h.param]
            pt[h.param] = P.denorm(h.param, nv)
            if (df.kind == P.INT) pt[h.param] = pt[h.param].roundToInt().toFloat()
        }
    }

    private fun endDrag(id: Int) {
        val d = drags.remove(id) ?: return
        if (d.moved) return
        // a tap: actions run, steppy parameters step
        val h = d.hit
        h.tap?.let { it(); return }
        if (h.param >= 0) {
            val df = P.defs[h.param]
            val pt = patch()
            if (onPad) Thor.markUndo(Thor.cursorPad)
            if (df.kind == P.BOOL) pt[h.param] = if (pt[h.param] > 0.5f) 0f else 1f
            else if (df.kind == P.INT) pt[h.param] = if (pt[h.param] >= df.max) df.min else pt[h.param] + 1f
        }
    }

    // ---------------------------------------------------------------- drawing helpers

    private val path by lazy { Path() }
    private val arcP by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }

    private fun arc(g: Gfx, cx: Float, cy: Float, r: Float, from: Float, to: Float, color: Int, w: Float) {
        if (to - from < 0.004f) return
        path.reset()
        val steps = max(2, ((to - from) * 36).toInt())
        for (i in 0..steps) {
            val n = from + (to - from) * i / steps
            val a = (135.0 + 270.0 * n) * PI / 180.0
            val x = cx + (cos(a) * r).toFloat()
            val y = cy + (sin(a) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        arcP.color = color
        arcP.strokeWidth = w
        g.c.drawPath(path, arcP)
    }

    private fun panel(g: Gfx, l: Float, t: Float, r: Float, b: Float, title: String, right: String = "") {
        g.box(l, t, r, b, Pal.PANEL, 8f)
        g.outline(l, t, r, b, Pal.LINE, 1f, 8f)
        g.label(title, l + 14f, t + 22f, 11f, Pal.OR, bold = true)
        if (right.isNotEmpty()) g.label(right, r - 14f, t + 22f, 9f, Pal.DIM, Paint.Align.RIGHT)
    }

    private fun knob(g: Gfx, hits: MutableList<Hit>, cx: Float, cy: Float, r: Float, v: Float, name: String, value: String,
                     param: Int = -1, macro: Int = -1, sel: Boolean = false) {
        arc(g, cx, cy, r + 6f, 0f, 1f, Pal.LINE, 4.5f)
        arc(g, cx, cy, r + 6f, 0f, v.coerceIn(0f, 1f), Pal.OR, 4.5f)
        g.circle(cx, cy, r, Pal.RUB_D)
        g.ring(cx, cy, r, if (sel) Pal.OR2 else Pal.RUB_D_B, if (sel) 2f else 1f)
        val a = (135.0 + 270.0 * v) * PI / 180.0
        g.line(cx + (cos(a) * r * 0.3).toFloat(), cy + (sin(a) * r * 0.3).toFloat(), cx + (cos(a) * (r - 4)).toFloat(), cy + (sin(a) * (r - 4)).toFloat(), Pal.OR, 3f)
        g.label(name, cx, cy + r + 20f, 9f, Pal.TEXT2, Paint.Align.CENTER, true)
        g.label(value, cx, cy + r + 33f, 10f, Pal.TEXT, Paint.Align.CENTER)
        hits.add(Hit(cx - r - 14f, cy - r - 12f, cx + r + 14f, cy + r + 36f, param, macro))
    }

    /** Small label + big value cell you drag up / down (or tap to step). */
    private fun cell(g: Gfx, hits: MutableList<Hit>, l: Float, t: Float, w: Float, name: String, value: String, param: Int, tap: (() -> Unit)? = null) {
        g.label(name, l, t + 9f, 8.5f, Pal.DIM, bold = true)
        g.pixel(value, l, t + 30f, 20f, Pal.TEXT)
        hits.add(Hit(l - 4f, t - 4f, l + w, t + 36f, param, tap = tap))
    }

    private fun chipWave(g: Gfx, l: Float, t: Float, r: Float, b: Float, wave: Int, shape: Float, color: Int, steps: Int = 32) {
        val mid = (t + b) / 2f
        val h = (b - t) / 2f - 3f
        val w = (r - l) / steps
        var py = Float.NaN
        val rnd = java.util.Random(7)
        for (i in 0 until steps) {
            val x = (i + 0.5) / steps
            val v = when (wave) {
                0 -> if (x < 0.125 + shape * 0.375) 1f else -1f
                1 -> (Math.round((4.0 * abs(x - 0.5) - 1.0 + 1.0) * 7.5) / 7.5 - 1.0).toFloat()
                2 -> (Math.round((2.0 * x - 1.0) * 7.5) / 7.5).toFloat()
                3 -> if (rnd.nextBoolean()) 0.8f else -0.8f
                else -> HiScore.table(shape, x) / 0.85f
            }
            val y = mid - v * h
            val x0 = l + i * w
            if (!py.isNaN()) g.line(x0, py, x0, y, color, 2.2f)
            g.line(x0, y, x0 + w, y, color, 2.2f)
            py = y
        }
    }

    // ---------------------------------------------------------------- top screen

    override fun drawTop(g: Gfx, now: Long) {
        if (onPad) lastPad = Thor.cursorPad
        Common.status(g, "HI-SCORE")
        topHits.clear()
        val pt = patch()
        drawCart(g, pt)
        drawOsc(g, pt)
        drawSlots(g, pt)
        drawCraft(g, pt)
        drawScope(g, pt, now)
        wheel.draw(g)
    }

    private fun drawCart(g: Gfx, pt: Patch) {
        g.box(14f, 40f, 470f, 248f, Pal.PANEL, 8f)
        g.outline(14f, 40f, 470f, 248f, Pal.LINE, 1f, 8f)
        g.box(28f, 54f, 456f, 198f, Pal.BG, 10f)
        g.outline(28f, 54f, 456f, 198f, Pal.OR, 1.5f, 10f)
        for (k in 0 until 7) g.rect(44f + k * 26f, 54f, 58f + k * 26f, 62f, Pal.LINE)
        val list = HiScore.PRESETS
        val idx = list.indexOfFirst { it.name == pt.name }
        val cat = HiScore.CATS[HiScore.catOf(pt)]
        g.label((if (idx >= 0) "PRESET ${(idx + 1).toString().padStart(3, '0')} / ${list.size}" else "EDITED") + " · $cat" +
            (if (onPad) " · ON ${Thor.cursorPad.label}" else ""), 42f, 84f, 9.5f, Pal.DIM, bold = true)
        g.pixel(g.fit(pt.name, 15), 42f, 132f, 46f, Pal.OR)
        val desc = buildString {
            append(P.CHIP_WAVES[pt[P.CHIP_A].toInt()].lowercase())
            if (pt[P.B_ON] > 0.5f) append(" + ").append(P.CHIP_WAVES[pt[P.CHIP_B].toInt()].lowercase())
            if (pt[P.S_A] > 0.5f) append(" + ").append(HiScore.sampleName(pt[P.S_A].toInt()).lowercase())
            if (pt[P.CL] > 0.5f) append(" · chord lock")
            if (pt[P.ARP] > 0.5f && pt[P.WF] > 0.5f) append(" · waterfall")
        }
        g.label(g.fit(desc, 60), 42f, 156f, 10f, Pal.TEXT2)
        g.button(42f, 166f, 112f, 190f, "PREV", false, Pal.OR, 10f)
        g.button(118f, 166f, 188f, 190f, "NEXT", false, Pal.OR, 10f)
        g.label("TAP THE NAME FOR THE LIST", 442f, 186f, 8.5f, Pal.DIM, Paint.Align.RIGHT, true)
        topHits.add(Hit(42f, 166f, 112f, 190f, tap = { step(-1) }))
        topHits.add(Hit(118f, 166f, 188f, 190f, tap = { step(1) }))
        topHits.add(Hit(28f, 90f, 456f, 160f, tap = { openPresets() }))
        var x = 28f
        val cur = HiScore.catOf(pt)
        for ((k, c) in HiScore.CATS.withIndex()) {
            val w = 14f + c.length * 7.4f
            g.button(x, 210f, x + w, 236f, c, k == cur, Pal.OR, 9.5f)
            val kk = k
            topHits.add(Hit(x, 206f, x + w, 240f, tap = { HiScore.inCat(kk).firstOrNull()?.let { load(it) } }))
            x += w + 5f
        }
    }

    private fun drawOsc(g: Gfx, pt: Patch) {
        panel(g, 478f, 40f, 946f, 248f, "OSCILLATORS", "CHIP · ${pt[P.A_UNI].toInt()} VOICE UNISON")
        for (o in 0..1) {
            val y = 74f + o * 86f
            val on = o == 0 || pt[P.B_ON] > 0.5f
            val wave = pt[if (o == 0) P.CHIP_A else P.CHIP_B].toInt()
            val shape = pt[if (o == 0) P.SHAPE_A else P.SHAPE_B]
            g.box(492f, y, 932f, y + 78f, Pal.BG, 8f)
            g.outline(492f, y, 932f, y + 78f, if (o == 0) Pal.OR else Pal.LINE, 1.2f, 8f)
            g.label("OSC ${o + 1}", 504f, y + 18f, 10f, if (on) Pal.OR else Pal.DIM, bold = true)
            if (o == 1) {
                g.button(556f, y + 6f, 600f, y + 24f, if (on) "ON" else "OFF", on, Pal.OR, 8.5f)
                topHits.add(Hit(552f, y + 2f, 604f, y + 28f, P.B_ON))
            }
            chipWave(g, 504f, y + 28f, 640f, y + 72f, wave, shape, if (on) Pal.OR else Pal.DIM, 24)
            var x = 652f
            for ((k, wv) in P.CHIP_WAVES.withIndex()) {
                g.button(x, y + 6f, x + 52f, y + 28f, wv, k == wave && on, Pal.OR, 8f)
                val pi = if (o == 0) P.CHIP_A else P.CHIP_B
                val kk = k
                topHits.add(Hit(x, y + 4f, x + 52f, y + 30f, tap = { edit { it[pi] = kk.toFloat() } }))
                x += 56f
            }
            val shName = when (wave) { 0 -> "DUTY"; 1 -> "SMOOTH"; 2 -> "GRIT"; 3 -> "MODE"; else -> "MORPH" }
            val shVal = when (wave) {
                0 -> "${(12.5f + shape * 37.5f).roundToInt()}%"
                3 -> if (shape > 0.5f) "METAL" else "WHITE"
                4 -> "${(shape * 7).roundToInt() + 1}/8"
                else -> "${(shape * 100).roundToInt()}%"
            }
            val oct = if (o == 0) P.A_OCT else P.B_OCT
            val fine = if (o == 0) P.A_FINE else P.B_FINE
            val lvl = if (o == 0) P.A_LVL else P.B_LVL
            cell(g, topHits, 652f, y + 38f, 64f, shName, shVal, if (o == 0) P.SHAPE_A else P.SHAPE_B)
            cell(g, topHits, 722f, y + 38f, 64f, "OCT", P.text(oct, pt[oct]), oct)
            cell(g, topHits, 792f, y + 38f, 64f, "FINE", "${pt[fine].roundToInt()}c", fine)
            cell(g, topHits, 862f, y + 38f, 64f, "LEVEL", "${(pt[lvl] * 100).roundToInt()}%", lvl)
        }
    }

    private fun drawSlots(g: Gfx, pt: Patch) {
        panel(g, 14f, 256f, 470f, 404f, "SAMPLE SLOTS", "TAP A NAME · PACK OR ANY PAD")
        for (k in 0..1) {
            val y = 288f + k * 56f
            val ref = pt[if (k == 0) P.S_A else P.S_B].toInt()
            val lvlP = if (k == 0) P.S_A_LVL else P.S_B_LVL
            val pitP = if (k == 0) P.S_A_PITCH else P.S_B_PITCH
            val stP = if (k == 0) P.S_A_START else P.S_B_START
            val rvP = if (k == 0) P.S_A_REV else P.S_B_REV
            g.box(28f, y, 456f, y + 50f, Pal.BG, 8f)
            g.outline(28f, y, 456f, y + 50f, Pal.LINE, 1f, 8f)
            g.box(36f, y + 8f, 68f, y + 42f, if (ref > 0) (if (k == 0) Pal.OR2 else Pal.OR) else Pal.LINE, 6f)
            g.pixel(if (k == 0) "A" else "B", 52f, y + 33f, 22f, Pal.BG, Paint.Align.CENTER)
            g.label(g.fit(HiScore.sampleName(ref), 24), 78f, y + 19f, 11f, if (ref > 0) Pal.TEXT else Pal.DIM, bold = true)
            topHits.add(Hit(28f, y, 270f, y + 24f, tap = { pickSample(k) }))
            // small drag cells: pitch, start, mix, reverse
            val cells = arrayOf("PITCH" to String.format("%+d", pt[pitP].toInt()), "START" to "${(pt[stP] * 100).roundToInt()}%",
                "MIX" to "${(pt[lvlP] * 100).roundToInt()}%", "REV" to if (pt[rvP] > 0.5f) "ON" else "OFF")
            val ps = intArrayOf(pitP, stP, lvlP, rvP)
            for ((i, c) in cells.withIndex()) {
                val x = 78f + i * 50f
                g.label(c.first, x, y + 34f, 7.5f, Pal.DIM, bold = true)
                g.label(c.second, x, y + 46f, 9.5f, Pal.TEXT, bold = true)
                topHits.add(Hit(x - 2f, y + 26f, x + 48f, y + 50f, ps[i]))
            }
            val smp = HiScore.sample(ref)
            if (smp != null) {
                val d = smp.data
                val cols = 60
                val per = max(1, d.size / cols)
                for (c in 0 until cols) {
                    var m = 0f
                    var j = c * per
                    val end = min(d.size, j + per)
                    while (j < end) { m = max(m, abs(d[j])); j += 8 }
                    g.rect(300f + c * 2.4f, y + 25f - m * 18f, 301.4f + c * 2.4f, y + 25f + m * 18f + 1f, if (k == 0) Pal.OR2 else Pal.OR)
                }
            }
        }
    }

    private fun drawCraft(g: Gfx, pt: Patch) {
        panel(g, 478f, 256f, 946f, 404f, "CRAFT", "MACROS · DRAG OR USE THE STICKS")
        for ((k, m) in HiScore.MACROS.withIndex()) {
            knob(g, topHits, 522f + k * 76f, 322f, 20f, m.get(pt).coerceIn(0f, 1f), m.name, m.text(pt), macro = k, sel = k == stickMacro)
        }
    }

    private fun drawScope(g: Gfx, pt: Patch, now: Long) {
        panel(g, 14f, 412f, 946f, 526f, "STAGE ${1 + score / 2000}-${1 + (score / 400) % 5} · SCOPE",
            "COMBO ×$combo   SCORE ${score.toString().padStart(6, '0')}")
        g.box(28f, 442f, 932f, 512f, Pal.BG, 6f)
        val lvl = if (onPad) Thor.engine.synthLevel(Thor.bank, Thor.cursor) else Thor.engine.previewLevel
        val amp = (lvl * 1.6f).coerceIn(0.04f, 1f)
        for (k in 0 until 37) g.rect(28f + k * 24.4f, 500f, 50f + k * 24.4f, 510f, Pal.LINE)
        // a scrolling, stepped trace of oscillator 1
        val wave = pt[P.CHIP_A].toInt()
        val shape = pt[P.SHAPE_A]
        val shift = (now / 30L) % 32L
        var py = Float.NaN
        val rnd = java.util.Random(now / 120L)
        for (i in 0 until 112) {
            val x = ((i + shift) % 16) / 16.0
            val v = when (wave) {
                0 -> if (x < 0.125 + shape * 0.375) 1f else -1f
                1 -> (Math.round((4.0 * abs(x - 0.5)) * 7.5) / 7.5 - 1.0).toFloat()
                2 -> (Math.round((2.0 * x - 1.0) * 7.5) / 7.5).toFloat()
                3 -> if (rnd.nextBoolean()) 0.8f else -0.8f
                else -> HiScore.table(shape, x) / 0.85f
            }
            val y = 472f - v * amp * 24f
            val x0 = 28f + i * 8.07f
            if (!py.isNaN()) g.line(x0, py, x0, y, Pal.OR, 2f)
            g.line(x0, y, x0 + 8.07f, y, Pal.OR, 2f)
            py = y
        }
        // coins for recent notes
        val coins = min(6, combo)
        for (k in 0 until 6) {
            val cx = 180f + k * 120f
            if (k < coins) g.circle(cx, 452f, 6f, Pal.OR2) else g.ring(cx, 452f, 6f, Pal.OR2, 1.5f)
        }
        g.rect(28f, 514f, 932f, 518f, Pal.LINE)
        g.rect(28f, 514f, 28f + 904f * ((score % 400) / 400f), 518f, Pal.OR)
    }

    // ---------------------------------------------------------------- top touch

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (wheel.touch(x, y, action)) return
        when (action) {
            VirtualView.DOWN -> startDrag(topHits, x, y, id)
            VirtualView.MOVE -> moveDrag(y, id)
            VirtualView.UP -> endDrag(id)
        }
    }

    override fun tick(now: Long, dt: Float) {
        wheel.tick(dt)
        if (combo > 0 && now - lastNoteAt > 2500) combo = 0
    }

    // ---------------------------------------------------------------- bottom screen

    private val KEY_T = 330f
    private val KEY_B = 500f
    private val keyDown = IntArray(128)
    private val keyOf = HashMap<Int, Int>()
    private val sustained = HashSet<Int>()
    private val IVORY = 0xFFEDE6DA.toInt()
    private val EBONY = 0xFF17181B.toInt()
    private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)

    override fun drawBottom(g: Gfx, now: Long) {
        botHits.clear()
        for ((k, t) in TABS.withIndex()) {
            g.button(14f + k * 130f, 12f, 136f + k * 130f, 44f, t, k == tab, Pal.OR, 12f)
            val kk = k
            botHits.add(Hit(14f + k * 130f, 8f, 136f + k * 130f, 48f, tap = { tab = kk }))
        }
        val pt = patch()
        when (tab) {
            0 -> drawPlay(g, pt)
            1 -> drawChords(g, pt)
            2 -> drawArp(g, pt)
            else -> drawFx(g, pt)
        }
    }

    private fun toggleChip(g: Gfx, x: Float, y: Float, param: Int, pt: Patch) {
        val on = pt[param] > 0.5f
        g.button(x, y, x + 54f, y + 20f, if (on) "ON" else "OFF", on, Pal.OR, 9.5f)
        botHits.add(Hit(x - 4f, y - 4f, x + 58f, y + 24f, param))
    }

    private fun chordCard(g: Gfx, l: Float, t: Float, r: Float, b: Float, s: Int, pt: Patch, lit: Boolean, big: Float) {
        val notes = HiScore.slotNotes(pt, s)
        g.box(l, t, r, b, if (lit) Pal.OR else Pal.BG, 10f)
        g.outline(l, t, r, b, if (lit) Pal.OR else Pal.LINE, 1.2f, 10f)
        g.pixel(g.fit(HiScore.chordName(notes), 6), (l + r) / 2f, (t + b) / 2f + big * 0.2f, big, if (lit) Pal.BG else Pal.TEXT, Paint.Align.CENTER)
        g.label("SLOT ${s + 1}" + if (lit) " · PLAYING" else "", (l + r) / 2f, b - 8f, 8.5f, if (lit) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)
    }

    private fun drawPlay(g: Gfx, pt: Patch) {
        val lock = pt[P.CL] > 0.5f
        panel(g, 14f, 56f, 526f, 184f, "CHORD LOCK", if (lock) "ONE KEY = ONE CHORD" else "OFF · KEYS PLAY NOTES")
        toggleChip(g, 120f, 64f, P.CL, pt)
        g.button(184f, 64f, 238f, 84f, if (slotPage == 0) "1-4" else "5-8", false, Pal.OR, 9f)
        botHits.add(Hit(180f, 60f, 242f, 88f, tap = { slotPage = 1 - slotPage }))
        for (k in 0 until 4) {
            val s = slotPage * 4 + k
            val l = 28f + k * 124f
            chordCard(g, l, 94f, l + 114f, 174f, s, pt, lock && s == playingSlot, 28f)
            botHits.add(Hit(l, 94f, l + 114f, 174f, tap = { editSlot = s; playSlot(s) }))
        }
        val wf = pt[P.WF] > 0.5f && pt[P.ARP] > 0.5f
        panel(g, 14f, 192f, 526f, 320f, "WATERFALL", if (wf) "NOTES CASCADE AND RING" else "OFF")
        g.button(120f, 200f, 174f, 220f, if (wf) "ON" else "OFF", wf, Pal.OR, 9.5f)
        botHits.add(Hit(116f, 196f, 178f, 224f, tap = { edit { val on = !(it[P.WF] > 0.5f && it[P.ARP] > 0.5f); it[P.WF] = if (on) 1f else 0f; it[P.ARP] = if (on) 1f else 0f } }))
        // the cascade picture
        for (k in 0 until 10) {
            val n = intArrayOf(0, 3, 7, 10, 14, 17, 14, 10, 7, 3)[k]
            val x = 28f + k * 26f
            val yy = 300f - n * 3.4f
            val w = (26f * pt[P.WF_RING]).coerceAtMost(300f - x)
            g.rect(x, yy - 8f, x + w, yy + 2f, Pal.alpha(if (wf) Pal.OR else Pal.DIM, 70))
            g.rect(x, yy - 8f, x + 10f, yy + 2f, if (wf) Pal.OR else Pal.DIM)
        }
        cell(g, botHits, 372f, 230f, 74f, "RATE", P.ARP_RATES[pt[P.ARP_RATE].toInt()], P.ARP_RATE)
        cell(g, botHits, 450f, 230f, 74f, "RING", "${pt[P.WF_RING].toInt()} NOTES", P.WF_RING)
        cell(g, botHits, 372f, 274f, 74f, "RANGE", "${pt[P.ARP_OCT].toInt()} OCT", P.ARP_OCT)
        cell(g, botHits, 450f, 274f, 74f, "SWING", "${(pt[P.ARP_SWING] * 200).roundToInt()}%", P.ARP_SWING)
        keyboard(g, pt)
        footer(g)
    }

    private fun footer(g: Gfx) {
        val pad = Thor.cursorPad
        val labels = arrayOf("OCT -", "OCT +", "HOLD", if (onPad) "${pad.label} SYNTH" else "MAKE SYNTH", "BACK")
        Common.footer(g, labels, { k -> (k == 2 && hold) || (k == 3 && onPad) })
    }

    private fun drawChords(g: Gfx, pt: Patch) {
        panel(g, 14f, 56f, 526f, 120f, "SLOTS", "PICK ONE TO EDIT")
        for (s in 0 until 8) {
            val l = 28f + s * 62f
            val notes = HiScore.slotNotes(pt, s)
            g.button(l, 82f, l + 56f, 112f, g.fit(HiScore.chordName(notes), 6), s == editSlot, Pal.OR, 10f)
            botHits.add(Hit(l, 78f, l + 58f, 116f, tap = { editSlot = s; playSlot(s) }))
        }
        panel(g, 14f, 128f, 526f, 330f, "EDIT SLOT ${editSlot + 1} · ${HiScore.chordName(HiScore.slotNotes(pt, editSlot))}", "TAP KEYS TO ADD / REMOVE")
        // two-octave editor keyboard from C3
        val notes = HiScore.slotNotes(pt, editSlot).toSet()
        miniKeys(g, 28f, 158f, 512f, 268f, 48, notes)
        val acts = arrayOf("−1", "+1", "INVERT", "+OCT", "CLEAR")
        for ((k, a) in acts.withIndex()) {
            val l = 28f + k * 98f
            g.button(l, 280f, l + 90f, 318f, a, false, Pal.OR, 12f)
            val kk = k
            botHits.add(Hit(l, 276f, l + 92f, 322f, tap = { slotAction(kk) }))
        }
        panel(g, 14f, 338f, 526f, 548f, "QUICK PROGRESSIONS", "SETS ALL 8 SLOTS")
        for ((k, pr) in HiScore.PROGS.withIndex()) {
            val l = 28f + (k % 2) * 248f
            val t = 366f + (k / 2) * 60f
            g.box(l, t, l + 238f, t + 52f, Pal.BG, 10f)
            g.outline(l, t, l + 238f, t + 52f, Pal.LINE, 1.2f, 10f)
            g.pixel(pr.name, l + 12f, t + 26f, 20f, Pal.TEXT)
            g.label(pr.roman, l + 12f, t + 44f, 10f, Pal.TEXT2, bold = true)
            botHits.add(Hit(l, t, l + 238f, t + 52f, tap = { edit { HiScore.applyProg(it, pr); it[P.CL] = 1f }; Thor.toast("${pr.name} · CHORD LOCK ON") }))
        }
        Common.footer(g, arrayOf(if (pt[P.CL] > 0.5f) "LOCK ON" else "LOCK OFF", "PLAY SLOT", "BACK"), { k -> k == 0 && pt[P.CL] > 0.5f })
    }

    private fun miniKeys(g: Gfx, l: Float, t: Float, r: Float, b: Float, base: Int, lit: Set<Int>) {
        val ww = (r - l) / 14f
        var wi = 0
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = l + wi * ww
            val n = base + s
            g.box(x + 1f, t, x + ww - 1f, b, if (n in lit) Pal.OR else IVORY, 4f)
            val nn = n
            botHits.add(Hit(x, t + (b - t) * 0.6f, x + ww, b, tap = { toggleNote(nn) }))
            wi++
        }
        wi = 0
        for (s in 0 until 24) {
            if (!BLACK[s % 12]) { wi++; continue }
            val x = l + wi * ww - ww * 0.3f
            val n = base + s
            g.box(x, t, x + ww * 0.6f, t + (b - t) * 0.6f, if (n in lit) Pal.OR2 else EBONY, 3f)
            val nn = n
            botHits.add(Hit(x, t, x + ww * 0.6f, t + (b - t) * 0.6f, tap = { toggleNote(nn) }))
        }
        // white-key hits behind the black keys
        wi = 0
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = l + wi * ww
            val nn = base + s
            botHits.add(0, Hit(x, t, x + ww, b, tap = { toggleNote(nn) }))
            wi++
        }
    }

    private fun drawArp(g: Gfx, pt: Patch) {
        panel(g, 14f, 56f, 526f, 196f, "ARP", if (pt[P.ARP] > 0.5f) "ON" else "OFF")
        toggleChip(g, 70f, 64f, P.ARP, pt)
        g.label("WATERFALL", 150f, 78f, 10f, Pal.TEXT2, bold = true)
        toggleChip(g, 230f, 64f, P.WF, pt)
        g.label("LATCH", 312f, 78f, 10f, Pal.TEXT2, bold = true)
        val lat = latched()
        g.button(360f, 64f, 414f, 84f, if (lat) "ON" else "OFF", lat, Pal.OR, 9.5f)
        botHits.add(Hit(356f, 60f, 418f, 88f, tap = { setLatch(!latched()) }))
        for ((k, m) in P.ARP_MODES.withIndex()) {
            val l = 28f + k * 124f
            g.button(l, 100f, l + 116f, 136f, m, pt[P.ARP_MODE].toInt() == k, Pal.OR, 12f)
            val kk = k
            botHits.add(Hit(l, 96f, l + 116f, 140f, tap = { edit { it[P.ARP_MODE] = kk.toFloat() } }))
        }
        for ((k, m) in P.ARP_RATES.withIndex()) {
            val l = 28f + k * 124f
            g.button(l, 146f, l + 116f, 182f, m, pt[P.ARP_RATE].toInt() == k, Pal.OR2, 12f)
            val kk = k
            botHits.add(Hit(l, 142f, l + 116f, 186f, tap = { edit { it[P.ARP_RATE] = kk.toFloat() } }))
        }
        panel(g, 14f, 206f, 526f, 380f, "FEEL")
        knob(g, botHits, 80f, 280f, 24f, P.norm(P.ARP_OCT, pt[P.ARP_OCT]), "RANGE", "${pt[P.ARP_OCT].toInt()} OCT", P.ARP_OCT)
        knob(g, botHits, 196f, 280f, 24f, P.norm(P.WF_RING, pt[P.WF_RING]), "RING", "${pt[P.WF_RING].toInt()} STEPS", P.WF_RING)
        knob(g, botHits, 312f, 280f, 24f, P.norm(P.ARP_SWING, pt[P.ARP_SWING]), "SWING", "${(pt[P.ARP_SWING] * 200).roundToInt()}%", P.ARP_SWING)
        knob(g, botHits, 428f, 280f, 24f, P.norm(P.ARP_GATE, pt[P.ARP_GATE]), "GATE", "${(pt[P.ARP_GATE] * 100).roundToInt()}%", P.ARP_GATE)
        panel(g, 14f, 390f, 526f, 548f, "HOW IT PLAYS")
        val lines = arrayOf("Hold keys (or chord-lock one key) and the arp", "walks the notes. WATERFALL lets each note ring",
            "for RING steps, so they pile into a wash.", "SWING delays every other step. LATCH keeps it going.")
        for ((k, s) in lines.withIndex()) g.label(s, 28f, 424f + k * 26f, 11f, Pal.TEXT2)
        footer(g)
    }

    private fun drawFx(g: Gfx, pt: Patch) {
        panel(g, 14f, 56f, 526f, 548f, "TONE · ENVELOPE · FX")
        val ps = intArrayOf(P.CUT, P.RES, P.F_ENV, P.DRIVE, P.AA, P.AD, P.AS, P.AR, P.FX_CHORUS, P.FX_DELAY, P.FX_FB, P.FX_REVERB,
            P.CRUSH, P.VIB_RATE, P.VOL, P.PAN)
        for ((k, p) in ps.withIndex()) {
            val cx = 80f + (k % 4) * 128f
            val cy = 110f + (k / 4) * 112f
            knob(g, botHits, cx, cy, 24f, P.norm(p, pt[p]), P.defs[p].name, g.fit(P.text(p, pt[p]), 10), p)
        }
        footer(g)
    }

    // ---------------------------------------------------------------- keyboard

    /** Chord lock starts the keyboard at C4 so its first key is slot 1. */
    private fun base(): Int = (if (patch()[P.CL] > 0.5f) 60 else 48) + 12 * octave

    private fun keyboard(g: Gfx, pt: Patch) {
        val ww = 512f / 14f
        var wi = 0
        val lock = pt[P.CL] > 0.5f
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = 14f + wi * ww
            val n = base() + s
            val down = n in 0..127 && keyDown[n] > 0
            g.box(x + 1.5f, KEY_T, x + ww - 1.5f, KEY_B, if (down) Pal.OR else IVORY, 5f)
            if (lock) g.label("${HiScore.slotOf(n) + 1}", x + ww / 2f, KEY_B - 12f, 10f, if (down) Pal.BG else 0xFF6A6258.toInt(), Paint.Align.CENTER, true)
            else if (s % 12 == 0) g.label("C${(n / 12) - 1}", x + ww / 2f, KEY_B - 12f, 10f, if (down) Pal.BG else 0xFF6A6258.toInt(), Paint.Align.CENTER, true)
            wi++
        }
        wi = 0
        for (s in 0 until 24) {
            if (!BLACK[s % 12]) { wi++; continue }
            val x = 14f + wi * ww - ww * 0.32f
            val n = base() + s
            val down = n in 0..127 && keyDown[n] > 0
            g.box(x, KEY_T, x + ww * 0.64f, KEY_T + (KEY_B - KEY_T) * 0.6f, if (down) Pal.OR2 else EBONY, 4f)
        }
        val last = keyDown.indexOfLast { it > 0 }
        val txt = when {
            last < 0 -> if (lock) "WHITE KEYS PLAY SLOTS 1-8 · FROM C${4 + octave}" else "C${3 + octave} · TWO OCTAVES"
            lock -> "${HiScore.noteName(last)}${last / 12 - 1} · SLOT ${HiScore.slotOf(last) + 1} · ${HiScore.chordName(HiScore.lockChord(pt, last))}"
            else -> "${HiScore.noteName(last)}${last / 12 - 1}"
        }
        g.label(txt, 270f, 528f, 11f, Pal.TEXT2, Paint.Align.CENTER, true)
    }

    private fun keyAt(x: Float, y: Float): Int {
        if (y !in KEY_T..KEY_B || x !in 14f..526f) return -1
        val ww = 512f / 14f
        val wi = ((x - 14f) / ww).toInt().coerceIn(0, 13)
        val whiteSemis = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        if (y < KEY_T + (KEY_B - KEY_T) * 0.6f) {
            val fx = (x - 14f) / ww - wi
            val s = whiteSemis[wi % 7] + 12 * (wi / 7)
            if (fx < 0.32f && s % 12 != 0 && s % 12 != 5) return base() + s - 1
            if (fx > 0.68f && s % 12 != 4 && s % 12 != 11) return base() + s + 1
        }
        return base() + whiteSemis[wi % 7] + 12 * (wi / 7)
    }

    private fun noteOn(n: Int) {
        if (n !in 0..127) return
        if (sustained.remove(n)) { keyDown[n] = 0; release(n) }
        keyDown[n]++
        val pt = patch()
        if (pt[P.CL] > 0.5f) playingSlot = HiScore.slotOf(n)
        combo++
        score += 10 * combo.coerceAtMost(20)
        lastNoteAt = System.nanoTime() / 1_000_000L
        if (onPad) Thor.playNote(Thor.cursor, n - 60 - Thor.cursorPad.pitch.roundToInt())
        else Thor.engine.synthPreview(scratch, Thor.bank, n, true)
    }

    private fun noteOff(n: Int) {
        if (n !in 0..127) return
        if (keyDown[n] > 0) keyDown[n]--
        if (keyDown[n] > 0) return
        if (hold) { sustained.add(n); keyDown[n] = 1; return }
        release(n)
    }

    private fun release(n: Int) {
        if (onPad) Thor.releaseNote(Thor.cursor, n - 60 - Thor.cursorPad.pitch.roundToInt())
        else Thor.engine.synthPreview(scratch, Thor.bank, n, false)
    }

    private fun setHold(on: Boolean) {
        hold = on
        if (!on) {
            for (n in sustained) { keyDown[n] = 0; release(n) }
            sustained.clear()
        }
    }

    /** Hear a chord slot (the key that plays it, around C4). */
    private fun playSlot(s: Int) {
        val pt = patch()
        val notes = HiScore.slotNotes(pt, s)
        if (notes.isEmpty()) return
        playingSlot = s
        Thor.engine.synthPreview(null, 0, 0, false)
        val tmp = pt.copy()
        tmp[P.CL] = 0f; tmp[P.ARP] = 0f; tmp[P.CHORD] = 0f
        for (nn in notes) Thor.engine.synthPreview(tmp, Thor.bank, nn, true, (Thor.sr * 0.7f).toInt())
    }

    private fun toggleNote(n: Int) {
        edit { pt ->
            val cur = HiScore.slotNotes(pt, editSlot).toMutableList()
            if (n in cur) cur.remove(n) else if (cur.size < P.CL_N) cur.add(n) else { Thor.toast("6 NOTES MAX"); return@edit }
            cur.sort()
            for (k in 0 until P.CL_N) pt[P.slot(editSlot, k)] = (cur.getOrNull(k) ?: -1).toFloat()
        }
        playSlot(editSlot)
    }

    private fun slotAction(k: Int) {
        edit { pt ->
            val cur = HiScore.slotNotes(pt, editSlot).sorted().toMutableList()
            when (k) {
                0 -> for (i in cur.indices) cur[i] = (cur[i] - 1).coerceAtLeast(0)
                1 -> for (i in cur.indices) cur[i] = (cur[i] + 1).coerceAtMost(127)
                2 -> if (cur.isNotEmpty()) { val lo = cur.removeAt(0); cur.add((lo + 12).coerceAtMost(127)) }
                3 -> if (cur.isNotEmpty() && cur.size < P.CL_N) cur.add((cur[0] + 12 * (1 + (cur.last() - cur[0]) / 12)).coerceAtMost(127))
                else -> cur.clear()
            }
            cur.sort()
            for (i in 0 until P.CL_N) pt[P.slot(editSlot, i)] = (cur.getOrNull(i) ?: -1).toFloat()
        }
        playSlot(editSlot)
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (tab == 0 && y in KEY_T..KEY_B) {
            when (action) {
                VirtualView.DOWN -> { val n = keyAt(x, y); if (n >= 0) { keyOf[id] = n; noteOn(n) } }
                VirtualView.MOVE -> { val old = keyOf[id] ?: return; val n = keyAt(x, y); if (n != old && n >= 0) { noteOff(old); keyOf[id] = n; noteOn(n) } }
                VirtualView.UP -> keyOf.remove(id)?.let { noteOff(it) }
            }
            return
        }
        if (action == VirtualView.MOVE) {
            val old = keyOf[id]
            if (old != null) return
            moveDrag(y, id); return
        }
        if (action == VirtualView.UP) {
            keyOf.remove(id)?.let { noteOff(it); return }
            endDrag(id); return
        }
        if (action != VirtualView.DOWN) return
        if (tab == 1) {
            when (Common.footerHit(x, y, 3)) {
                0 -> { edit { it[P.CL] = if (it[P.CL] > 0.5f) 0f else 1f }; return }
                1 -> { playSlot(editSlot); return }
                2 -> { Modes.go(ModeId.PERFORM); return }
            }
        } else {
            when (Common.footerHit(x, y, 5)) {
                0 -> { octave = (octave - 1).coerceAtLeast(-2); return }
                1 -> { octave = (octave + 1).coerceAtMost(3); return }
                2 -> { setHold(!hold); return }
                3 -> { makeSynth(); return }
                4 -> { Modes.go(ModeId.PERFORM); return }
            }
        }
        startDrag(botHits, x, y, id)
    }

    // ---------------------------------------------------------------- presets, pads, samples

    /** Change the sound (with undo when it is on a pad). */
    private fun edit(f: (Patch) -> Unit) {
        if (onPad) Thor.markUndo(Thor.cursorPad)
        f(patch())
    }

    private fun load(pr: Patch, audition: Boolean = true) {
        val pad = Thor.cursorPad
        if (onPad) {
            Thor.markUndo(pad)
            pad.synth!!.copyFrom(pr)
            pad.name = pr.name
            pad.pitch = HiScore.padPitch(pr)
        } else scratch.copyFrom(pr)
        if (audition) audition()
    }

    private fun audition() {
        val pt = patch()
        val low = HiScore.catOf(pt) == 5
        val arp = pt[P.ARP] > 0.5f
        Thor.engine.synthPreview(null, 0, 0, false)
        Thor.engine.synthPreview(pt, Thor.bank, if (low) 36 else 60, true, (Thor.sr * if (arp) 1.8f else 0.6f).toInt())
    }

    private fun step(d: Int) {
        val all = HiScore.PRESETS
        val cur = all.indexOfFirst { it.name == patch().name }
        val n = if (cur < 0) 0 else (cur + d + all.size) % all.size
        load(all[n])
        Thor.toast(all[n].name)
    }

    private fun openPresets() {
        val all = HiScore.PRESETS
        val names = all.map { "${HiScore.CATS[HiScore.catOf(it)]} · ${it.name}" }.toTypedArray()
        wheel.show("HI-SCORE PRESETS", names, max(0, all.indexOfFirst { it.name == patch().name })) { load(all[it]) }
    }

    private fun pickSample(k: Int) {
        // the pack first, then every pad that holds audio
        val refs = ArrayList<Int>()
        refs.add(0)
        for (i in 1..HiScore.PACK.size) refs.add(i)
        for (b in 0 until 10) for (p in 0 until Thor.PADS) if (Thor.pads[b][p].sample != null) refs.add(HiScore.padRef(b, p))
        val names = refs.map { r ->
            if (r in 1..HiScore.PACK.size) "${HiScore.PACK_CATS[HiScore.PACK[r - 1].cat]} · ${HiScore.PACK[r - 1].name}" else HiScore.sampleName(r)
        }.toTypedArray()
        val param = if (k == 0) P.S_A else P.S_B
        val cur = refs.indexOf(patch()[param].toInt()).coerceAtLeast(0)
        wheel.show("SAMPLE SLOT ${if (k == 0) "A" else "B"}", names, cur) { i ->
            edit { it[param] = refs[i].toFloat(); if (refs[i] > 0 && it[if (k == 0) P.S_A_LVL else P.S_B_LVL] < 0.05f) it[if (k == 0) P.S_A_LVL else P.S_B_LVL] = 0.5f }
            audition()
        }
    }

    private fun makeSynth() {
        val pad = Thor.cursorPad
        if (onPad) { Thor.toast("${pad.label} IS HI-SCORE · PICK A PRESET"); return }
        Thor.markUndo(pad)
        Thor.engine.synthPreview(null, 0, 0, false)
        pad.makeSynth(scratch)
        pad.pitch = HiScore.padPitch(scratch)
        Thor.toast("${pad.label} = ${scratch.name}")
    }

    private fun latched(): Boolean = Thor.engine.synthLatched(if (onPad) Thor.bank else -1, Thor.cursor)
    private fun setLatch(on: Boolean) {
        Thor.engine.synthLatch(if (onPad) Thor.bank else -1, Thor.cursor, on)
        if (on) Thor.toast("ARP LATCH ON")
    }

    override fun onEnter() {
        if (!onPad) Thor.toast("PICK A SOUND · MAKE SYNTH PUTS IT ON ${Thor.cursorPad.label}")
        Thread { try { HiScore.buildAll(); HiScore.exportPack(Storage.packs) } catch (e: Exception) { } }.start()
    }

    // ---------------------------------------------------------------- buttons

    override val ownsSticks: Boolean get() = true
    private var stickMacro = 2

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (wheel.key(code, down)) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) stickMacro = (stickMacro + 5) % 6
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) stickMacro = (stickMacro + 1) % 6
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (down) {
                val m = HiScore.MACROS[stickMacro]
                edit { m.set(it, (m.get(it) + (if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1) * (if (shift) 0.01f else 0.05f)).coerceIn(0f, 1f)) }
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) tab = (tab + if (shift) 3 else 1) % 4
            KeyEvent.KEYCODE_BUTTON_A -> if (down) noteOn(60) else noteOff(60)
            KeyEvent.KEYCODE_BUTTON_X -> if (down) step(-1)
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) step(1)
            else -> return false
        }
        return true
    }
}
