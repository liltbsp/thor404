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
import kotlin.math.sqrt

/**
 * NOVA synth page. Top: the instrument (OSC / FILTER / MOD / FX-ARP pages of touch knobs with live
 * wavetable, filter, envelope and LFO displays). Bottom: preset browser and a playable keyboard.
 * Edits the cursor pad's synth; when the cursor pad is not a synth yet it edits a scratch patch
 * you can audition and then put on the pad with MAKE SYNTH.
 */
class SynthUI : ModeUI() {
    private val TABS = arrayOf("OSC", "FILTER", "MOD", "FX / ARP")
    var tab = 0
    private var focus = 0
    private val scratch = SynthPresets.ALL[0].copy()
    private var browseCat = 0
    private var octave = 0
    private var hold = false

    private fun patch(): Patch = Thor.cursorPad.synth ?: scratch
    private val onPad: Boolean get() = Thor.cursorPad.isSynth

    // ---------------------------------------------------------------- layout

    private class K(val p: Int, val cx: Float, val t: Float, val w: Float)
    private class Tog(val p: Int, val l: Float, val t: Float, val r: Float, val b: Float)

    private val CT = 94f
    private val CB = 528f
    private val KH = 96f

    private fun row(out: MutableList<K>, l: Float, r: Float, t: Float, vararg ps: Int) {
        val cw = (r - l) / ps.size
        for ((i, p) in ps.withIndex()) if (p >= 0) out.add(K(p, l + cw * (i + 0.5f), t, cw))
    }

    private val layouts: Array<List<K>> by lazy {
        with(P) {
            val osc = ArrayList<K>()
            row(osc, 24f, 362f, 300f, A_TABLE, A_POS, A_UNI, A_DET)
            row(osc, 24f, 362f, 400f, A_OCT, A_SEMI, A_FINE, A_LVL)
            row(osc, 390f, 728f, 300f, B_TABLE, B_POS, B_UNI, B_DET)
            row(osc, 390f, 728f, 400f, B_OCT, B_SEMI, B_FINE, B_LVL)
            row(osc, 752f, 940f, 128f, SUB, SUB_OCT)
            row(osc, 752f, 940f, 228f, NOISE, -1)
            val fil = ArrayList<K>()
            row(fil, 24f, 466f, 300f, F_TYPE, CUT, RES, DRIVE)
            row(fil, 24f, 466f, 400f, F_ENV, F_KEY, GLIDE, MONO)
            row(fil, 494f, 936f, 200f, AA, AD, AS, AR)
            row(fil, 494f, 936f, 420f, MA, MD, MS, MR, M_POS, M_PITCH)
            val mod = ArrayList<K>()
            row(mod, 24f, 466f, 344f, L1_RATE, L1_SYNC, L1_SHAPE, L1_DEST, L1_AMT)
            row(mod, 494f, 936f, 344f, L2_RATE, L2_SYNC, L2_SHAPE, L2_DEST, L2_AMT)
            val fx = ArrayList<K>()
            row(fx, 24f, 590f, 124f, FX_DRIVE, FX_CHORUS, FX_DELAY, FX_FB)
            row(fx, 24f, 590f, 224f, FX_REVERB, FX_SIZE, VOL, PAN)
            row(fx, 618f, 936f, 124f, ARP_MODE, ARP_RATE, ARP_OCT)
            row(fx, 618f, 936f, 224f, ARP_GATE, CHORD, -1)
            arrayOf(osc, fil, mod, fx)
        }
    }

    /** On/off switches drawn in panel headers. */
    private val toggles: Array<List<Tog>> = arrayOf(
        listOf(Tog(P.B_ON, 666f, 100f, 728f, 120f)),
        emptyList(), emptyList(),
        listOf(Tog(P.ARP, 874f, 100f, 936f, 120f))
    )

    // ---------------------------------------------------------------- drawing helpers

    private val arcP by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }
    private val fillP by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    private val path by lazy { Path() }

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

    private fun stroke(g: Gfx, color: Int, w: Float) {
        arcP.color = color
        arcP.strokeWidth = w
        g.c.drawPath(path, arcP)
    }

    private fun fill(g: Gfx, color: Int) {
        fillP.color = color
        g.c.drawPath(path, fillP)
    }

    private fun panel(g: Gfx, l: Float, t: Float, r: Float, b: Float, title: String, accent: Int = Pal.OR) {
        g.box(l, t, r, b, Pal.PANEL, 10f)
        g.outline(l, t, r, b, Pal.LINE, 1f, 10f)
        g.rect(l + 12f, t + 9f, l + 15f, t + 23f, accent)
        g.label(title, l + 22f, t + 21f, 11.5f, Pal.TEXT, bold = true)
    }

    private fun valueText(i: Int, pt: Patch): String {
        if ((i == P.L1_RATE && pt[P.L1_SYNC] > 0.5f) || (i == P.L2_RATE && pt[P.L2_SYNC] > 0.5f))
            return P.SYNC_DIVS[(pt[i] * 7.99f).toInt().coerceIn(0, 7)]
        return P.text(i, pt[i])
    }

    private fun knob(g: Gfx, k: K, pt: Patch, sel: Boolean, dim: Boolean) {
        val d = P.defs[k.p]
        val v = pt[k.p]
        val n = P.norm(k.p, v)
        val cx = k.cx
        val cy = k.t + 34f
        val acc = if (dim) Pal.DIM else Pal.OR
        if (d.kind == P.BOOL) {
            val on = v > 0.5f
            g.box(cx - 24f, cy - 13f, cx + 24f, cy + 13f, if (on) acc else Pal.BG, 13f)
            g.outline(cx - 24f, cy - 13f, cx + 24f, cy + 13f, if (sel) Pal.OR2 else Pal.LINE, if (sel) 2f else 1f, 13f)
            g.circle(if (on) cx + 11f else cx - 11f, cy, 9f, if (on) Pal.BG else Pal.DIM)
        } else {
            arc(g, cx, cy, 25f, 0f, 1f, Pal.LINE, 4f)
            if (d.min < 0f && d.kind != P.INT) arc(g, cx, cy, 25f, min(0.5f, n), max(0.5f, n), acc, 4f)
            else arc(g, cx, cy, 25f, 0f, n, acc, 4f)
            g.circle(cx, cy, 18f, Pal.RUB_D)
            g.ring(cx, cy, 18f, if (sel) Pal.OR2 else Pal.RUB_D_B, if (sel) 2f else 1f)
            val a = (135.0 + 270.0 * n) * PI / 180.0
            g.line(cx + (cos(a) * 6).toFloat(), cy + (sin(a) * 6).toFloat(), cx + (cos(a) * 15).toFloat(), cy + (sin(a) * 15).toFloat(), Pal.TEXT, 2.5f)
        }
        g.label(d.name, cx, k.t + 74f, 9.5f, if (sel) Pal.OR else Pal.TEXT2, Paint.Align.CENTER, true)
        g.label(g.fit(valueText(k.p, pt), ((k.w - 6f) / 6.2f).toInt().coerceAtLeast(4)), cx, k.t + 89f, 10f,
            if (dim) Pal.DIM else Pal.TEXT, Paint.Align.CENTER)
    }

    private fun toggle(g: Gfx, t: Tog, pt: Patch) {
        val on = pt[t.p] > 0.5f
        g.box(t.l, t.t, t.r, t.b, if (on) Pal.OR else Pal.BG, 10f)
        g.outline(t.l, t.t, t.r, t.b, Pal.LINE, 1f, 10f)
        g.label(if (on) "ON" else "OFF", (t.l + t.r) / 2f, t.b - 6f, 9.5f, if (on) Pal.BG else Pal.DIM, Paint.Align.CENTER, true)
    }

    // ---------------------------------------------------------------- top screen

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "NOVA SYNTH")
        val pt = patch()
        val pad = Thor.cursorPad
        // header: what we are editing
        g.box(14f, 40f, 470f, 88f, Pal.PANEL, 10f)
        g.outline(14f, 40f, 470f, 88f, Pal.LINE, 1f, 10f)
        val where = if (onPad) "${pad.label} · ${SynthPresets.CATS[pt.cat.coerceIn(0, 8)]}" else "PREVIEW · NOT ON A PAD YET"
        g.label(where, 26f, 56f, 10f, if (onPad) Pal.TEXT2 else Pal.DIM, bold = true)
        g.pixel(g.fit(pt.name, 16), 26f, 82f, 30f, Pal.OR)
        g.button(386f, 48f, 424f, 80f, "<", false, Pal.OR, 15f)
        g.button(428f, 48f, 466f, 80f, ">", false, Pal.OR, 15f)
        val tw = (946f - 482f - 3f * 6f) / 4f
        for (k in TABS.indices) {
            val l = 482f + k * (tw + 6f)
            g.button(l, 44f, l + tw, 84f, TABS[k], k == tab, Pal.OR, 13f)
        }
        val lay = layouts[tab]
        when (tab) {
            0 -> drawOsc(g, pt, now)
            1 -> drawFilter(g, pt)
            2 -> drawMod(g, pt, now)
            else -> drawFx(g, pt, now)
        }
        val bOff = pt[P.B_ON] < 0.5f
        val arpOff = pt[P.ARP] < 0.5f
        for ((i, k) in lay.withIndex()) {
            val dim = (tab == 0 && bOff && k.p in P.B_TABLE..P.B_LVL) || (tab == 3 && arpOff && k.p in P.ARP_MODE..P.ARP_GATE)
            knob(g, k, pt, i == focus, dim)
        }
        for (t in toggles[tab]) toggle(g, t, pt)
        if (!Wavetables.ready) g.label("BUILDING WAVETABLES...", 480f, 300f, 14f, Pal.OR, Paint.Align.CENTER, true)
    }

    private fun drawOsc(g: Gfx, pt: Patch, now: Long) {
        panel(g, 14f, CT, 372f, CB, "OSC A")
        panel(g, 380f, CT, 738f, CB, "OSC B", if (pt[P.B_ON] > 0.5f) Pal.OR else Pal.DIM)
        panel(g, 746f, CT, 946f, CB, "SUB · NOISE")
        wavetable(g, 24f, 124f, 362f, 290f, pt[P.A_TABLE].toInt(), pt[P.A_POS], true)
        wavetable(g, 390f, 124f, 728f, 290f, pt[P.B_TABLE].toInt(), pt[P.B_POS], pt[P.B_ON] > 0.5f)
        // output meter and voices for the instrument
        val lvl = if (onPad) Thor.engine.synthLevel(Thor.bank, Thor.cursor) else Thor.engine.previewLevel
        val voices = if (onPad) Thor.engine.synthVoices(Thor.bank, Thor.cursor) else 0
        g.label("OUTPUT", 760f, 360f, 10f, Pal.TEXT2, bold = true)
        g.box(760f, 370f, 932f, 384f, Pal.BG, 7f)
        val m = (sqrt(lvl.coerceIn(0f, 1.2f)) / sqrt(1.2f)) * 172f
        if (m > 1f) g.box(760f, 370f, 760f + m, 384f, if (lvl > 0.95f) Pal.RED else Pal.OR, 7f)
        if (onPad) g.label("VOICES $voices / 12", 760f, 408f, 10f, Pal.TEXT2)
        g.label("OUTPUT FEEDS", 760f, 446f, 9.5f, Pal.DIM, bold = true)
        g.label("MIXER CH ${Thor.bankName(Thor.bank)}", 760f, 462f, 10.5f, Pal.TEXT2, bold = true)
        g.label("drag knobs up / down", 760f, 496f, 9.5f, Pal.DIM)
        g.label("double tap = default", 760f, 512f, 9.5f, Pal.DIM)
    }

    /** Morphing wavetable: every frame stacked in depth, the current position bright in front. */
    private fun wavetable(g: Gfx, l: Float, t: Float, r: Float, b: Float, table: Int, pos: Float, on: Boolean) {
        g.box(l, t, r, b, Pal.BG, 8f)
        g.label(Wavetables.NAMES[table.coerceIn(0, Wavetables.NAMES.size - 1)], l + 10f, t + 16f, 10f, if (on) Pal.TEXT else Pal.DIM, bold = true)
        g.label("POS ${(pos * 100).toInt()}%", r - 10f, t + 16f, 10f, if (on) Pal.TEXT2 else Pal.DIM, Paint.Align.RIGHT, true)
        val tb = Wavetables.table(table) ?: return
        val F = Wavetables.FRAMES
        val dx = 7f
        val dy = 9f
        val w = (r - l) - 28f - dx * (F - 1)
        val amp = 26f
        val pts = 56
        fun yOf(f: Float) = b - 36f - f * dy
        fun xOf(f: Float) = l + 14f + f * dx
        for (f in F - 1 downTo 0) {
            val wave = tb[f][0]
            path.reset()
            for (i in 0..pts) {
                val s = wave[(i * Wavetables.N / pts).coerceAtMost(Wavetables.N)]
                val x = xOf(f.toFloat()) + w * i / pts
                val y = yOf(f.toFloat()) - s * amp
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            stroke(g, Pal.alpha(if (on) Pal.TEXT2 else Pal.DIM, if (on) 70 else 40), 1f)
        }
        // the current (interpolated) frame
        val fp = pos * (F - 1)
        val f0 = fp.toInt().coerceIn(0, F - 2)
        val fr = fp - f0
        val a = tb[f0][0]
        val c = tb[f0 + 1][0]
        path.reset()
        for (i in 0..pts * 2) {
            val k = (i * Wavetables.N / (pts * 2)).coerceAtMost(Wavetables.N)
            val s = a[k] + (c[k] - a[k]) * fr
            val x = xOf(fp) + w * i / (pts * 2)
            val y = yOf(fp) - s * amp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        stroke(g, if (on) Pal.OR else Pal.DIM, 2.2f)
    }

    private fun drawFilter(g: Gfx, pt: Patch) {
        panel(g, 14f, CT, 476f, CB, "FILTER · VOICE")
        panel(g, 484f, CT, 946f, 306f, "AMP ENVELOPE")
        panel(g, 484f, 316f, 946f, CB, "MOD ENVELOPE  > WT POS / PITCH / CUTOFF")
        filterCurve(g, 24f, 124f, 466f, 290f, pt)
        env(g, 494f, 122f, 936f, 196f, pt[P.AA], pt[P.AD], pt[P.AS], pt[P.AR], Pal.OR)
        env(g, 494f, 344f, 936f, 418f, pt[P.MA], pt[P.MD], pt[P.MS], pt[P.MR], Pal.OR2)
    }

    private fun filterMag(type: Int, w: Double, res: Float): Double {
        fun lp(k: Double): Double { val re = 1 - w * w; val im = k * w; return 1.0 / sqrt(re * re + im * im) }
        val k = 2.0 - 1.96 * res
        val re = 1 - w * w
        val im = k * w
        val den = sqrt(re * re + im * im)
        return when (type) {
            0 -> lp(k)
            1 -> lp(k) * lp(2.0 - 1.96 * res * 0.5)
            2 -> w / den
            else -> w * w / den
        }
    }

    private fun filterCurve(g: Gfx, l: Float, t: Float, r: Float, b: Float, pt: Patch) {
        g.box(l, t, r, b, Pal.BG, 8f)
        val type = pt[P.F_TYPE].toInt().coerceIn(0, 3)
        val fc = P.hz(pt[P.CUT]).toDouble()
        val res = pt[P.RES]
        // grid: 100 Hz, 1k, 10k
        for (f in doubleArrayOf(100.0, 1000.0, 10000.0)) {
            val x = l + (r - l) * (Math.log10(f / 20.0) / 3.0).toFloat()
            g.rect(x, t + 22f, x + 1f, b - 8f, Pal.LINE)
            g.label(if (f >= 1000) "${(f / 1000).toInt()}k" else "${f.toInt()}", x + 4f, b - 10f, 9f, Pal.DIM)
        }
        fun yOf(db: Double) = (t + 30f + (b - t - 48f) * ((12.0 - db) / 48.0).coerceIn(0.0, 1.0)).toFloat()
        g.rect(l + 6f, yOf(0.0), r - 6f, yOf(0.0) + 1f, Pal.LINE)
        path.reset()
        val n = 90
        for (i in 0..n) {
            val f = 20.0 * Math.pow(1000.0, i / n.toDouble())
            val db = 20 * Math.log10(max(1e-6, filterMag(type, f / fc, res)))
            val x = l + 6f + (r - l - 12f) * i / n
            if (i == 0) path.moveTo(x, yOf(db)) else path.lineTo(x, yOf(db))
        }
        stroke(g, Pal.OR, 2.2f)
        path.lineTo(r - 6f, b - 8f); path.lineTo(l + 6f, b - 8f); path.close()
        fill(g, Pal.alpha(Pal.OR, 40))
        g.label(P.F_TYPES[type], l + 10f, t + 16f, 10f, Pal.TEXT, bold = true)
        g.label("${P.text(P.CUT, pt[P.CUT])} · RES ${(res * 100).toInt()}%", r - 10f, t + 16f, 10f, Pal.TEXT2, Paint.Align.RIGHT, true)
    }

    private fun env(g: Gfx, l: Float, t: Float, r: Float, b: Float, a: Float, d: Float, s: Float, rel: Float, color: Int) {
        g.box(l, t, r, b, Pal.BG, 8f)
        fun w(v: Float) = sqrt(P.seconds(v)) + 0.03f
        val wa = w(a); val wd = w(d); val wr = w(rel)
        val total = wa + wd + wr + 0.9f
        val sx = (r - l - 20f) / total
        val x0 = l + 10f
        val yb = b - 8f
        val yt = t + 10f
        val ys = yb - (yb - yt) * s
        val xa = x0 + wa * sx
        val xd = xa + wd * sx
        val xs = xd + 0.9f * sx
        val xr = xs + wr * sx
        path.reset()
        path.moveTo(x0, yb); path.lineTo(xa, yt)
        path.quadTo(xa + (xd - xa) * 0.15f, ys, xd, ys)
        path.lineTo(xs, ys)
        path.quadTo(xs + (xr - xs) * 0.15f, yb, xr, yb)
        stroke(g, color, 2.2f)
        path.close()
        fill(g, Pal.alpha(color, 36))
        for (x in floatArrayOf(xa, xd, xs)) g.circle(x, if (x == xa) yt else ys, 3.5f, color)
    }

    private val lfoPh = DoubleArray(2)

    override fun tick(now: Long, dt: Float) {
        val pt = patch()
        for (i in 0..1) {
            val rate = if (i == 0) P.L1_RATE else P.L2_RATE
            val sync = if (i == 0) P.L1_SYNC else P.L2_SYNC
            val hz = if (pt[sync] > 0.5f) Thor.engine.bpm / 60.0 / P.SYNC_BEATS[(pt[rate] * 7.99f).toInt().coerceIn(0, 7)]
                     else P.lfoHz(pt[rate]).toDouble()
            lfoPh[i] = (lfoPh[i] + hz * dt) % 1.0
        }
        // right stick turns the focused knob
        val ry = if (abs(Thor.ry) > abs(Thor.ly)) Thor.ry else Thor.ly
        if (abs(ry) > 0.12f) {
            val lay = layouts[tab]
            if (focus in lay.indices) {
                val p = lay[focus].p
                val d = P.defs[p]
                if (d.kind == P.CONT || d.kind == P.TIME || d.kind == P.FREQ) {
                    pt[p] = P.denorm(p, P.norm(p, pt[p]) - ry * dt * 0.5f)
                }
            }
        }
    }

    private fun lfoVal(shape: Int, ph: Double): Float = when (shape) {
        0 -> sin(2 * PI * ph).toFloat()
        1 -> (1.0 - 4.0 * abs(ph - 0.5)).toFloat()
        2 -> (2.0 * ph - 1.0).toFloat()
        3 -> if (ph < 0.5) 1f else -1f
        else -> { val k = (ph * 8).toInt(); (((k * 7919 + 13) % 17) / 8f - 1f) }
    }

    private fun drawMod(g: Gfx, pt: Patch, now: Long) {
        for (i in 0..1) {
            val l = if (i == 0) 14f else 484f
            val r = l + 462f
            val shapeP = if (i == 0) P.L1_SHAPE else P.L2_SHAPE
            val destP = if (i == 0) P.L1_DEST else P.L2_DEST
            val amtP = if (i == 0) P.L1_AMT else P.L2_AMT
            val dest = pt[destP].toInt()
            val live = dest > 0 && pt[amtP] > 0.001f
            panel(g, l, CT, r, CB, "LFO ${i + 1}", if (live) Pal.OR else Pal.DIM)
            val dl = l + 10f
            val dr = r - 10f
            val t = 124f
            val b = 330f
            g.box(dl, t, dr, b, Pal.BG, 8f)
            val shape = pt[shapeP].toInt()
            val mid = (t + b) / 2f + 6f
            val amp = (b - t) / 2f - 26f
            path.reset()
            val n = 120
            for (k in 0..n) {
                val ph = (k / n.toDouble() * 2.0) % 1.0
                val x = dl + 12f + (dr - dl - 24f) * k / n
                val y = mid - lfoVal(shape, ph) * amp
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            stroke(g, if (live) Pal.OR else Pal.DIM, 2f)
            val ph = lfoPh[i]
            val px = dl + 12f + (dr - dl - 24f) * (ph / 2.0).toFloat()
            g.circle(px, mid - lfoVal(shape, ph) * amp, 6f, if (live) Pal.OR2 else Pal.DIM)
            g.circle(px + (dr - dl - 24f) / 2f, mid - lfoVal(shape, ph) * amp, 6f, if (live) Pal.OR2 else Pal.DIM)
            g.label(P.LFO_SHAPES[shape.coerceIn(0, 4)], dl + 10f, t + 16f, 10f, Pal.TEXT, bold = true)
            g.label(if (live) "> ${P.LFO_DESTS[dest]} ${(pt[amtP] * 100).toInt()}%" else "NOT ROUTED", dr - 10f, t + 16f, 10f,
                if (live) Pal.OR else Pal.DIM, Paint.Align.RIGHT, true)
            g.label("Pick a DEST and raise AMOUNT. SYNC locks the rate to the BPM.", l + 14f, 470f, 9.5f, Pal.DIM)
            g.label("WT POS morphs the wavetables, CUTOFF wobbles, PITCH = vibrato.", l + 14f, 486f, 9.5f, Pal.DIM)
        }
    }

    private fun drawFx(g: Gfx, pt: Patch, now: Long) {
        panel(g, 14f, CT, 600f, CB, "FX RACK")
        panel(g, 608f, CT, 946f, CB, "ARP · CHORD", if (pt[P.ARP] > 0.5f) Pal.OR else Pal.DIM)
        // chain view
        val names = arrayOf("DISTORT", "CHORUS", "DELAY", "REVERB")
        val ps = intArrayOf(P.FX_DRIVE, P.FX_CHORUS, P.FX_DELAY, P.FX_REVERB)
        val t = 344f
        val b = 500f
        val bw = (566f - 3f * 22f) / 4f
        g.label("SIGNAL FLOW", 24f, 334f, 9.5f, Pal.DIM, bold = true)
        for (i in 0..3) {
            val l = 24f + i * (bw + 22f)
            val v = pt[ps[i]]
            val on = v > 0.01f
            g.box(l, t, l + bw, b, if (on) Pal.RUB_D else Pal.BG, 10f)
            g.outline(l, t, l + bw, b, if (on) Pal.OR else Pal.LINE, if (on) 2f else 1f, 10f)
            g.label(names[i], l + bw / 2f, t + 24f, 11f, if (on) Pal.TEXT else Pal.DIM, Paint.Align.CENTER, true)
            val h = (b - t - 56f) * v.coerceIn(0f, 1f)
            g.box(l + bw / 2f - 9f, b - 14f - (b - t - 56f), l + bw / 2f + 9f, b - 14f, Pal.BG, 5f)
            if (h > 1f) g.box(l + bw / 2f - 9f, b - 14f - h, l + bw / 2f + 9f, b - 14f, Pal.OR, 5f)
            if (i < 3) g.label(">", l + bw + 11f, (t + b) / 2f + 5f, 14f, Pal.DIM, Paint.Align.CENTER, true)
        }
        // latch + chord keyboard
        val latched = Thor.engine.synthLatched(if (onPad) Thor.bank else -1, Thor.cursor)
        g.button(618f, 330f, 772f, 366f, if (latched) "LATCH ON" else "LATCH", latched, Pal.OR, 12f)
        g.label("CHORD · " + P.CHORDS[pt[P.CHORD].toInt().coerceIn(0, P.CHORDS.size - 1)], 936f, 354f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)
        val notes = P.CHORD_NOTES[pt[P.CHORD].toInt().coerceIn(0, P.CHORD_NOTES.size - 1)]
        miniKeys(g, 618f, 380f, 936f, 516f, notes.map { it + 12 }.toSet())
    }

    // keys keep real piano colours in every style (themes can flip TEXT / BG light and dark)
    private val IVORY = 0xFFEDE6DA.toInt()
    private val EBONY = 0xFF17181B.toInt()
    private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)

    /** Two octaves of keys from C, [lit] given in semitones from the first C. */
    private fun miniKeys(g: Gfx, l: Float, t: Float, r: Float, b: Float, lit: Set<Int>) {
        val whites = 14
        val ww = (r - l) / whites
        var wi = 0
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = l + wi * ww
            g.box(x + 1f, t, x + ww - 1f, b, if (s in lit) Pal.OR else IVORY, 3f)
            wi++
        }
        wi = 0
        for (s in 0 until 24) {
            if (!BLACK[s % 12]) { wi++; continue }
            val x = l + wi * ww - ww * 0.3f
            g.box(x, t, x + ww * 0.6f, t + (b - t) * 0.6f, if (s in lit) Pal.OR2 else EBONY, 3f)
        }
    }

    // ---------------------------------------------------------------- top touch

    private class Grab(val kind: Int, val p: Int, val x0: Float, val y0: Float, val n0: Float)
    private val grabs = HashMap<Int, Grab>()
    private var lastTapP = -1
    private var lastTapAt = 0L

    private fun knobAt(x: Float, y: Float): Int {
        val lay = layouts[tab]
        for ((i, k) in lay.withIndex()) if (abs(x - k.cx) < min(44f, k.w / 2f) && y in k.t..(k.t + KH)) return i
        return -1
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        val pt = patch()
        when (action) {
            VirtualView.DOWN -> {
                if (y in 44f..84f && x >= 482f) {
                    val tw = (946f - 482f - 3f * 6f) / 4f
                    goTab(((x - 482f) / (tw + 6f)).toInt().coerceIn(0, 3))
                    return
                }
                if (y in 48f..80f && x in 386f..424f) { step(-1); return }
                if (y in 48f..80f && x in 428f..466f) { step(1); return }
                for (t in toggles[tab]) if (x in (t.l - 6f)..(t.r + 6f) && y in (t.t - 6f)..(t.b + 6f)) {
                    pt[t.p] = if (pt[t.p] > 0.5f) 0f else 1f
                    if (t.p == P.ARP && pt[P.ARP] < 0.5f) setLatch(false)
                    return
                }
                if (tab == 3 && x in 618f..772f && y in 330f..366f) { setLatch(!latched()); return }
                val i = knobAt(x, y)
                if (i >= 0) {
                    focus = i
                    val p = layouts[tab][i].p
                    val now = Common.now()
                    if (p == lastTapP && now - lastTapAt < 320) {
                        pt[p] = P.defs[p].def
                        lastTapP = -1
                        return
                    }
                    lastTapP = p
                    lastTapAt = now
                    if (P.defs[p].kind == P.BOOL) { pt[p] = if (pt[p] > 0.5f) 0f else 1f; return }
                    grabs[id] = Grab(0, p, x, y, P.norm(p, pt[p]))
                    return
                }
                // direct drags on the displays
                if (tab == 0 && y in 124f..290f) {
                    val p = if (x < 376f) P.A_POS else if (x < 742f) P.B_POS else return
                    grabs[id] = Grab(1, p, x, y, pt[p])
                    return
                }
                if (tab == 1 && y in 124f..290f && x < 476f) {
                    grabs[id] = Grab(2, P.CUT, x, y, pt[P.CUT])
                    filterDrag(pt, x, y)
                }
            }
            VirtualView.MOVE -> {
                val gr = grabs[id] ?: return
                when (gr.kind) {
                    0 -> {
                        val d = P.defs[gr.p]
                        val span = if (d.kind == P.INT) max(110f, min(260f, (d.max - d.min) * 22f)) else 170f
                        pt[gr.p] = P.denorm(gr.p, gr.n0 + (gr.y0 - y) / span + (x - gr.x0) / 600f)
                    }
                    1 -> pt[gr.p] = (gr.n0 + (x - gr.x0) / 320f).coerceIn(0f, 1f)
                    2 -> filterDrag(pt, x, y)
                }
            }
            VirtualView.UP -> grabs.remove(id)
        }
    }

    private fun filterDrag(pt: Patch, x: Float, y: Float) {
        pt[P.CUT] = ((x - 30f) / (466f - 30f - 6f)).coerceIn(0f, 1f)
        pt[P.RES] = (1f - (y - 140f) / 140f).coerceIn(0f, 0.95f)
    }

    private fun goTab(t: Int) {
        tab = t
        focus = 0
    }

    private fun latched(): Boolean = Thor.engine.synthLatched(if (onPad) Thor.bank else -1, Thor.cursor)

    private fun setLatch(on: Boolean) {
        Thor.engine.synthLatch(if (onPad) Thor.bank else -1, Thor.cursor, on)
        if (on) Thor.toast("ARP LATCH ON")
    }

    // ---------------------------------------------------------------- presets

    private fun load(pr: Patch, audition: Boolean = true) {
        val pad = Thor.cursorPad
        val syn = pad.synth
        if (syn != null) {
            Thor.markUndo(pad)
            syn.copyFrom(pr)
            pad.name = pr.name
            pad.pitch = SynthPresets.padPitch(pr)
        } else scratch.copyFrom(pr)
        browseCat = pr.cat
        if (audition) audition()
    }

    private fun audition() {
        val pt = patch()
        val low = pt.cat == SynthPresets.C_BASS || pt.cat == SynthPresets.C_SUB
        val arp = pt[P.ARP] > 0.5f
        Thor.engine.synthPreview(null, 0, 0, false)
        Thor.engine.synthPreview(pt, Thor.bank, if (low) 36 else 60, true, (Thor.sr * if (arp) 1.6f else 0.5f).toInt())
    }

    private fun step(d: Int) {
        val all = SynthPresets.ALL
        val cur = all.indexOfFirst { it.name == patch().name }
        val n = if (cur < 0) 0 else (cur + d + all.size) % all.size
        load(all[n])
        Thor.toast(all[n].name)
    }

    private fun makeSynth() {
        val pad = Thor.cursorPad
        if (pad.isSynth) {
            Thor.toast("${pad.label} IS A SYNTH · PICK A PRESET")
            return
        }
        Thor.markUndo(pad)
        Thor.engine.synthPreview(null, 0, 0, false)
        pad.makeSynth(scratch)
        Thor.toast("${pad.label} = ${scratch.name}")
    }

    private fun init() {
        val pt = patch()
        val fresh = Patch("INIT", pt.cat)
        if (onPad) {
            Thor.markUndo(Thor.cursorPad)
            Thor.cursorPad.name = "INIT"
        }
        pt.copyFrom(fresh)
        Thor.toast("INIT PATCH")
    }

    override fun onEnter() {
        Thor.cursorPad.synth?.let { browseCat = it.cat.coerceIn(0, 8) }
        if (!onPad) Thor.toast("PICK A SOUND · MAKE SYNTH PUTS IT ON ${Thor.cursorPad.label}")
    }

    // ---------------------------------------------------------------- bottom screen

    private val LIST_T = 52f
    private val ROW_H = 34f
    private val CTRL_T = 306f
    private val CTRL_B = 340f
    private val KEY_T = 348f
    private val KEY_B = 548f
    private val keyDown = IntArray(128)
    private val keyOf = HashMap<Int, Int>()
    private val sustained = HashSet<Int>()

    override fun drawBottom(g: Gfx, now: Long) {
        val cw = (512f - 8f * 4f) / 9f
        for (c in 0 until 9) {
            val l = 14f + c * (cw + 4f)
            g.button(l, 12f, l + cw, 44f, SynthPresets.CATS[c], c == browseCat, Pal.OR, 9.5f)
        }
        val items = SynthPresets.inCat(browseCat)
        val cur = patch().name
        val iw = (512f - 8f) / 2f
        for ((i, pr) in items.withIndex()) {
            val l = 14f + (i % 2) * (iw + 8f)
            val t = LIST_T + (i / 2) * ROW_H
            g.button(l, t, l + iw, t + ROW_H - 4f, pr.name, pr.name == cur, Pal.OR, 12f)
        }
        // keyboard controls
        val bw = (512f - 4f * 6f) / 5f
        val lbl = arrayOf("OCT -", "C${3 + octave}", "OCT +", "HOLD", "LATCH")
        for (k in 0 until 5) {
            val l = 14f + k * (bw + 6f)
            val on = (k == 3 && hold) || (k == 4 && latched())
            if (k == 1) {
                g.box(l, CTRL_T, l + bw, CTRL_B, Pal.BG, 8f)
                g.label(lbl[k], l + bw / 2f, CTRL_B - 10f, 13f, Pal.TEXT, Paint.Align.CENTER, true)
            } else g.button(l, CTRL_T, l + bw, CTRL_B, lbl[k], on, Pal.OR, 12f)
        }
        keyboard(g)
        val pad = Thor.cursorPad
        Common.footer(g, arrayOf(if (pad.isSynth) "${pad.label} SYNTH" else "MAKE SYNTH", "INIT", "PANIC", "BACK"), { k -> k == 0 && pad.isSynth })
    }

    private fun base(): Int = 48 + 12 * octave

    private fun keyboard(g: Gfx) {
        val ww = 512f / 14f
        var wi = 0
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = 14f + wi * ww
            val n = base() + s
            val down = n in 0..127 && keyDown[n] > 0
            g.box(x + 1.5f, KEY_T, x + ww - 1.5f, KEY_B, if (down) Pal.OR else IVORY, 5f)
            if (s % 12 == 0) g.label("C${(n / 12) - 1}", x + ww / 2f, KEY_B - 10f, 10f, if (down) Pal.BG else 0xFF6A6258.toInt(), Paint.Align.CENTER, true)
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
    }

    private fun keyAt(x: Float, y: Float): Int {
        if (y !in KEY_T..KEY_B || x !in 14f..526f) return -1
        val ww = 512f / 14f
        val wi = ((x - 14f) / ww).toInt().coerceIn(0, 13)
        if (y < KEY_T + (KEY_B - KEY_T) * 0.6f) {
            // black keys sit on the boundary to the left / right of a white key
            val fx = (x - 14f) / ww - wi
            val whiteSemis = intArrayOf(0, 2, 4, 5, 7, 9, 11)
            val s = whiteSemis[wi % 7] + 12 * (wi / 7)
            if (fx < 0.32f && s % 12 != 0 && s % 12 != 5) return base() + s - 1
            if (fx > 0.68f && s % 12 != 4 && s % 12 != 11) return base() + s + 1
        }
        val whiteSemis = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        return base() + whiteSemis[wi % 7] + 12 * (wi / 7)
    }

    private fun noteOn(n: Int) {
        if (n !in 0..127) return
        if (sustained.remove(n)) { keyDown[n] = 0; release(n) }
        keyDown[n]++
        val pad = Thor.cursorPad
        if (pad.isSynth) Thor.playNote(Thor.cursor, n - 60 - pad.pitch.roundToInt())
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
        val pad = Thor.cursorPad
        if (pad.isSynth) Thor.releaseNote(Thor.cursor, n - 60 - pad.pitch.roundToInt())
        else Thor.engine.synthPreview(scratch, Thor.bank, n, false)
    }

    private fun setHold(on: Boolean) {
        hold = on
        if (!on) {
            for (n in sustained) { keyDown[n] = 0; release(n) }
            sustained.clear()
        }
    }

    private fun panic() {
        Thor.engine.stopAll()
        Thor.engine.synthPreview(null, 0, 0, false)
        java.util.Arrays.fill(keyDown, 0)
        keyOf.clear()
        sustained.clear()
        setLatch(false)
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.DOWN && y in KEY_T..KEY_B) {
            val n = keyAt(x, y)
            if (n >= 0) { keyOf[id] = n; noteOn(n) }
            return
        }
        if (action == VirtualView.MOVE) {
            val old = keyOf[id] ?: return
            val n = keyAt(x, y)
            if (n != old && n >= 0) { noteOff(old); keyOf[id] = n; noteOn(n) }
            return
        }
        if (action == VirtualView.UP) {
            keyOf.remove(id)?.let { noteOff(it) }
            return
        }
        if (action != VirtualView.DOWN) return
        if (y in 12f..44f) {
            val cw = (512f - 8f * 4f) / 9f
            browseCat = ((x - 14f) / (cw + 4f)).toInt().coerceIn(0, 8)
            return
        }
        val items = SynthPresets.inCat(browseCat)
        if (y in LIST_T..(LIST_T + 7 * ROW_H)) {
            val iw = (512f - 8f) / 2f
            val col = if (x < 14f + iw + 4f) 0 else 1
            val i = ((y - LIST_T) / ROW_H).toInt() * 2 + col
            if (i in items.indices) load(items[i])
            return
        }
        if (y in CTRL_T..CTRL_B) {
            val bw = (512f - 4f * 6f) / 5f
            when (((x - 14f) / (bw + 6f)).toInt()) {
                0 -> octave = (octave - 1).coerceAtLeast(-2)
                2 -> octave = (octave + 1).coerceAtMost(3)
                3 -> setHold(!hold)
                4 -> setLatch(!latched())
            }
            return
        }
        when (Common.footerHit(x, y, 4)) {
            0 -> makeSynth()
            1 -> init()
            2 -> panic()
            3 -> Modes.go(ModeId.PERFORM)
        }
    }

    // ---------------------------------------------------------------- buttons

    override val ownsSticks: Boolean get() = true

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        val lay = layouts[tab]
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) focus = (focus - 1 + lay.size) % lay.size
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) focus = (focus + 1) % lay.size
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (down) nudge(if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1, shift)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) goTab((tab + if (shift) 3 else 1) % 4)
            KeyEvent.KEYCODE_BUTTON_A -> if (down) noteOn(60) else noteOff(60)
            KeyEvent.KEYCODE_BUTTON_X -> if (down) step(-1)
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) step(1)
            else -> return false
        }
        return true
    }

    private fun nudge(dir: Int, fine: Boolean) {
        val lay = layouts[tab]
        if (focus !in lay.indices) return
        val p = lay[focus].p
        val pt = patch()
        val d = P.defs[p]
        pt[p] = if (d.kind == P.INT || d.kind == P.BOOL) (pt[p] + dir).coerceIn(d.min, d.max)
                else P.denorm(p, P.norm(p, pt[p]) + dir * if (fine) 0.005f else 0.02f)
    }
}
