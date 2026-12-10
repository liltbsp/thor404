package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class PerformUI : ModeUI() {
    private val pointerPad = HashMap<Int, Int>()
    private var aPad = -1
    private val footer = arrayOf("REC", "RSMP", "HOLD", "ROLL", "VIS", "CUTOFF", "FN")
    private val fnFooter = arrayOf("MUTE", "DELETE", "QUANT", "COPY", "CUTOFF", "UNMUTE", "DONE")
    private val FN_HELP = arrayOf("TAP PADS TO MUTE / UNMUTE", "TAP A PAD, TAP AGAIN TO DELETE", "PADS LAND ON THE NEXT STEP", "TAP SOURCE PAD, THEN TARGET", "TAP PADS · CUTOFF PADS CUT EACH OTHER")
    @Volatile var fnPage = false
    private var fn = 0
    private var fnArmed = -1

    /** Open the FN page straight on the CUTOFF tool (or close it if already there). */
    fun cutoffPage() {
        if (Thor.mode != ModeId.PERFORM || Thor.menuOpen || Browser.open) Modes.go(ModeId.PERFORM)
        if (fnPage && fn == 4) { fnPage = false; Thor.toast("PADS"); return }
        fnPage = true
        fn = 4
        fnArmed = -1
        Thor.toast("CUTOFF · TAP PADS TO ADD / REMOVE")
    }

    fun toggleFn() {
        if (Thor.mode != ModeId.PERFORM || Thor.menuOpen || Browser.open) Modes.go(ModeId.PERFORM)
        fnPage = !fnPage
        fnArmed = -1
        Thor.toast(if (fnPage) "FN PAGE" else "PADS")
    }
    private val fft = FFT(1024)
    private val re = FloatArray(1024)
    private val im = FloatArray(1024)
    private val bands = FloatArray(32)

    // ---- Visual modes: tabs along the top, swipe the top screen, VIS on the pads, or an extra button
    companion object {
        val VIS_NAMES = arrayOf("BANK VIEW", "SPECTRUM", "TAPE DECK", "SCOPE", "WAVE", "HISTORY")
        val VIS_TABS = arrayOf("BANK", "SPECTRUM", "TAPE", "SCOPE", "WAVE", "HISTORY")
        const val TAB_T = 34f
        const val TAB_B = 56f
        const val TAB_R = 646f
    }
    private var visAt = -10_000L
    private var swipeId = -1
    private var swipeX = 0f
    private var swipeY = 0f
    private val hist = FloatArray(452)
    private val histBeat = BooleanArray(452)
    private var histW = 0
    private var lastBeat = -1

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "PERFORM")
        pushHistory()
        // Chrome Y2K: visualizers play on a dark screen set into the chrome
        if (Chrome.on && Thor.visMode != 0) g.box(8f, 60f, 952f, 532f, Pal.PANEL, 14f)
        when (Thor.visMode) {
            1 -> spectrum(g, now)
            2 -> tape(g, now)
            3 -> scope(g, now)
            4 -> wave(g, now)
            5 -> history(g)
            else -> {
                bankView(g, now)
                panel(g)
            }
        }
        visTabs(g)
        visBanner(g, now)
    }

    private fun visTabs(g: Gfx) {
        val n = VIS_TABS.size
        val w = (TAB_R - 14f - (n - 1) * 5f) / n
        for (k in 0 until n) {
            val l = 14f + k * (w + 5f)
            val on = k == Thor.visMode
            g.box(l, TAB_T, l + w, TAB_B, if (on) Pal.OR else Pal.BAR, 5f)
            if (!on) g.outline(l, TAB_T, l + w, TAB_B, Pal.LINE, 1f, 5f)
            g.label(VIS_TABS[k], l + w / 2f, TAB_B - 7f, 10f, if (on) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)
        }
        if (Thor.visMode != 0) g.label("swipe ◀ ▶ to change visual", 946f, TAB_B - 7f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
    }

    /** Big name flash in the middle of the top screen when the visual changes. */
    private fun visBanner(g: Gfx, now: Long) {
        val t = now - visAt
        if (t !in 0..1100) return
        val a = if (t < 800) 1f else 1f - (t - 800) / 300f
        val p = (t / 220f).coerceAtMost(1f)
        val pop = 1f + 2.70158f * (p - 1f) * (p - 1f) * (p - 1f) + 1.70158f * (p - 1f) * (p - 1f)
        val name = VIS_NAMES[Thor.visMode]
        val w = (name.length * 30f + 80f) * pop
        val cx = 480f
        val cy = 290f
        g.box(cx - w / 2f, cy - 50f, cx + w / 2f, cy + 40f, Pal.alpha(Pal.BG, (230 * a).toInt()), 12f)
        g.outline(cx - w / 2f, cy - 50f, cx + w / 2f, cy + 40f, Pal.alpha(Pal.OR, (255 * a).toInt()), 2f, 12f)
        if (pop > 0.85f) {
            g.pixel(name, cx, cy + 16f, 64f, Pal.alpha(Pal.OR, (255 * a).toInt()), Paint.Align.CENTER)
            g.label("${Thor.visMode + 1} / ${VIS_NAMES.size}", cx, cy + 32f, 10f, Pal.alpha(Pal.TEXT2, (255 * a).toInt()), Paint.Align.CENTER, true)
        }
    }

    fun setVis(m: Int) {
        val n = VIS_NAMES.size
        Thor.visMode = ((m % n) + n) % n
        visAt = Common.now()
    }

    private fun bankView(g: Gfx, now: Long) {
        val b = Thor.bank
        val tw = (632f - 30f) / 4f
        val th = (526f - TILE_T - 30f) / 4f
        for (i in 0 until Thor.PADS) {
            val l = 14f + (i % 4) * (tw + 10f)
            val t = TILE_T + (i / 4) * (th + 10f)
            val r = l + tw
            val bt = t + th
            val pad = Thor.pads[b][i]
            val s = pad.sample
            g.box(l, t, r, bt, Pal.PANEL)
            val fl = Thor.flashLevel(i, now)
            if (fl > 0.01f) g.box(l, t, r, bt, Pal.alpha(Pal.OR, (fl * 110).toInt()))
            val cur = i == Thor.cursor
            g.outline(l, t, r, bt, if (cur) Pal.OR else Pal.LINE, if (cur) 2f else 1f)
            g.label(g.fit(pad.name, 14), l + 9f, t + 20f, 12f, if (s == null) Pal.DIM else Pal.TEXT, bold = true)
            g.label(pad.label, r - 8f, t + 20f, 10f, Pal.DIM, Paint.Align.RIGHT)
            if (s != null) {
                val color = when (pad.kind) { 1 -> Pal.OR2; 2 -> Pal.BLUE; else -> Pal.TEXT2 }
                Common.waveform(g, s, l + 9f, t + 28f, r - 9f, bt - 22f, 0, s.data.size, color, Pal.alpha(color, 70), pad.start, pad.end)
                g.label(String.format("%.2fs", (pad.end - pad.start) / Thor.sr.toFloat()), l + 9f, bt - 8f, 10f, Pal.DIM)
                val tag = when {
                    pad.mute -> "MUTE"
                    Thor.engine.isLooping(b, i) -> "LOOP"
                    pad.chromatic -> "KEYS"
                    pad.mode == 1 -> "GATE"
                    pad.mode == 2 -> "LOOP"
                    else -> ""
                }
                if (tag.isNotEmpty()) g.label(tag, r - 8f, bt - 8f, 10f, if (pad.mute) Pal.RED else Pal.OR, Paint.Align.RIGHT, true)
            } else {
                g.label("X = SAMPLE", l + 9f, bt - 8f, 10f, Pal.DIM)
            }
            if (Thor.deleteArmed == i) g.outline(l, t, r, bt, Pal.RED, 3f)
        }
    }

    private val TILE_T = 64f

    private fun panel(g: Gfx) {
        val e = Thor.engine
        Common.xyBox(g, 660f, 44f, 798f, 190f, FxLib.name(FxCfg.slot1), "L-STICK", Thor.fx1x, Thor.fx1y, Thor.fx1Latch, Pal.OR, e.readout(0))
        Common.xyBox(g, 808f, 44f, 946f, 190f, FxLib.name(FxCfg.slot2), "R-STICK", Thor.fx2x, Thor.fx2y, Thor.fx2Latch, Pal.BLUE, e.readout(1))
        g.box(660f, 200f, 946f, 326f, Pal.PANEL)
        g.outline(660f, 200f, 946f, 326f, Pal.LINE)
        Common.meter(g, "R2  LO-FI", Thor.r2, 668f, 222f, 270f, Pal.OR, "${(Thor.r2 * 100).toInt()}%")
        Common.meter(g, if (Thor.roll) "L2  ROLL RATE" else "L2  VELOCITY", Thor.l2, 668f, 262f, 270f, Pal.BLUE,
            if (Thor.roll) e.rollName else "${(Thor.velocity() * 127).toInt()}")
        Common.meter(g, "MASTER", e.level, 668f, 302f, 270f, Pal.TEXT2, if (e.level > 0.98f) "CLIP" else "")
        g.box(660f, 336f, 946f, 526f, Pal.PANEL)
        g.outline(660f, 336f, 946f, 526f, Pal.LINE)
        var y = 358f
        fun row(k: String, v: String, on: Boolean) {
            g.label(k, 672f, y, 11f, Pal.TEXT2)
            g.label(v, 934f, y, 11f, if (on) Pal.OR else Pal.TEXT, Paint.Align.RIGHT, on)
            y += 21f
        }
        row("ROLL (R1)", if (Thor.roll) e.rollName else "OFF", Thor.roll)
        row("HOLD (SHIFT+R1)", if (Thor.hold) "ON" else "OFF", Thor.hold)
        row("PAD", Thor.cursorPad.label + " " + g.fit(Thor.cursorPad.name, 12), false)
        row("PATTERN", "${Seq.current + 1}  ${Seq.pattern.length} STEPS", Seq.playing)
        g.label("A play  X sample  Y resample  B stop", 672f, 470f, 10f, Pal.DIM)
        g.label("START play  SELECT menu  SHIFT+SEL files", 672f, 488f, 10f, Pal.DIM)
        g.label("SHIFT+L3 / R3: pick a different stick FX", 672f, 506f, 10f, Pal.DIM)
    }

    // ---- Visualizers

    private fun bigBpm(g: Gfx) {
        val e = Thor.engine
        g.pixel(String.format("%05.1f", e.bpm), 30f, 178f, 160f, Pal.OR)
        g.label("BPM", 40f, 198f, 14f, Pal.TEXT2, bold = true)
        for (k in 0 until 4) g.box(660f + k * 70f, 74f, 714f + k * 70f, 124f, if (k == e.beat) Pal.OR else Pal.LINE, 4f)
        g.label("FX1 ${e.readout(0)}   FX2 ${e.readout(1)}", 660f, 152f, 12f, Pal.TEXT2)
        g.label("LO-FI ${(Thor.r2 * 100).toInt()}%   PTN ${Seq.current + 1}", 660f, 172f, 12f, Pal.TEXT2)
    }

    private fun hitBars(g: Gfx, now: Long) {
        val bw = (900f - 15f * 6f) / 16f
        for (i in 0 until Thor.PADS) {
            val x = 30f + i * (bw + 6f)
            val fl = Thor.flashLevel(i, now)
            g.box(x, 450f, x + bw, 524f, Pal.PANEL, 3f)
            val h = 74f * fl
            if (h > 1f) g.box(x, 524f - h, x + bw, 524f, if (fl > 0.6f) Pal.OR else Pal.OR2, 3f)
        }
    }

    private fun spectrum(g: Gfx, now: Long) {
        bigBpm(g)
        computeBands()
        val bw = (900f - 31f * 5f) / 32f
        for (bnd in 0 until 32) {
            val x = 30f + bnd * (bw + 5f)
            val h = bands[bnd] * 210f
            var y = 434f
            while (y > 434f - h) {
                g.rect(x, y - 6f, x + bw, y, if (bnd > 26) Pal.OR else Pal.TEXT2)
                y -= 9f
            }
        }
        hitBars(g, now)
    }

    private fun tape(g: Gfx, now: Long) {
        val e = Thor.engine
        val t = now / 1000f
        g.outline(190f, 66f, 770f, 360f, Pal.DIM, 3f, 18f)
        g.outline(240f, 86f, 720f, 150f, Pal.BORDER, 2f, 6f)
        g.label(g.fit(Thor.cursorPad.name, 18) + " - SIDE A", 256f, 116f, 26f, Pal.TEXT, bold = true)
        g.label("PTN ${Seq.current + 1} · ${e.bpm.toInt()} BPM · TYPE II", 256f, 138f, 13f, Pal.TEXT2)
        g.outline(260f, 180f, 700f, 320f, Pal.BORDER, 2f, 70f)
        val speed = if (Seq.playing) 1.6f else 0.5f
        for ((cx, dir) in listOf(330f to 1f, 630f to 1.3f)) {
            g.ring(cx, 250f, 48f, Pal.TEXT2, 3f)
            g.ring(cx, 250f, 20f, Pal.TEXT2, 3f)
            for (k in 0 until 3) {
                val a = t * speed * dir * 2f * PI.toFloat() + k * 2.094f
                g.line(cx + cos(a) * 20f, 250f + sin(a) * 20f, cx + cos(a) * 46f, 250f + sin(a) * 46f, Pal.TEXT2, 3f)
            }
        }
        g.box(400f, 228f, 560f, 272f, Pal.LINE, 4f)
        val secs = (Seq.stepPos * 15.0 / e.bpm).toInt()
        g.pixel(String.format("%02d:%02d", secs / 60, secs % 60), 480f, 264f, 40f, Pal.OR, Paint.Align.CENTER)
        for ((i, x) in listOf(250f, 560f).withIndex()) {
            g.outline(x, 390f, x + 150f, 470f, Pal.BORDER, 2f, 6f)
            g.label(if (i == 0) "VU L" else "VU R", x + 8f, 408f, 12f, Pal.TEXT2)
            val v = (e.level * (if (i == 0) 1f else 0.94f)).coerceIn(0f, 1f)
            val a = (-0.75f + v * 1.5f) - PI.toFloat() / 2f
            g.line(x + 75f, 464f, x + 75f + cos(a) * 58f, 464f + sin(a) * 58f, Pal.TEXT, 2f)
        }
        g.pixel(String.format("%05.1f BPM", e.bpm), 480f, 516f, 28f, Pal.TEXT2, Paint.Align.CENTER)
    }

    private fun scope(g: Gfx, now: Long) {
        bigBpm(g)
        val e = Thor.engine
        val l = 30f
        val t = 214f
        val r = 930f
        val b = 434f
        g.box(l, t, r, b, Pal.PANEL, 6f)
        for (k in 1 until 10) g.rect(l + k * 90f, t, l + k * 90f + 1f, b, Pal.LINE)
        for (k in 1 until 4) g.rect(l, t + k * 55f, r, t + k * 55f + 1f, Pal.LINE)
        g.path.reset()
        val w0 = e.scopeW
        val n = 512
        for (k in 0 until n) {
            val v = e.scope[(w0 - n + k + 1024) and 1023]
            val x = l + (r - l) * k / (n - 1).toFloat()
            val yy = (t + b) / 2f - v * (b - t) * 0.45f
            if (k == 0) g.path.moveTo(x, yy) else g.path.lineTo(x, yy)
        }
        g.stroke.color = Pal.OR
        g.stroke.strokeWidth = 2.5f
        g.c.drawPath(g.path, g.stroke)
        hitBars(g, now)
    }

    private fun pushHistory() {
        val e = Thor.engine
        hist[histW] = e.level.coerceIn(0f, 1f)
        histBeat[histW] = e.beat != lastBeat && e.beat == 0 && Seq.playing
        lastBeat = e.beat
        histW = (histW + 1) % hist.size
    }

    // ---- WAVE: glowing ribbons that ride the music (bass swells, mids/highs shimmer, hits ripple)
    private val ripT = LongArray(10)
    private val ripA = FloatArray(10)
    private var ripI = 0
    private var lastHit = 0L
    private var lastLevel = 0f
    private var waveLow = 0f
    private var waveMid = 0f
    private var waveHigh = 0f
    private var wavePhase = 0f
    private var waveLast = 0L

    private fun ripple(now: Long, a: Float) {
        ripT[ripI] = now
        ripA[ripI] = a
        ripI = (ripI + 1) % ripT.size
    }

    /** Fill [bands] (32 log bands, 0..1) from the master scope. */
    private fun computeBands() {
        val e = Thor.engine
        val w0 = e.scopeW
        for (i in 0 until 1024) {
            val win = 0.5f - 0.5f * cos(2f * PI.toFloat() * i / 1023f)
            re[i] = e.scope[(w0 + i) and 1023] * win
            im[i] = 0f
        }
        fft.run(re, im, false)
        for (bnd in 0 until 32) {
            val lo = (2.0 * Math.pow(256.0, bnd / 32.0)).toInt().coerceIn(1, 511)
            val hi = (2.0 * Math.pow(256.0, (bnd + 1) / 32.0)).toInt().coerceIn(lo + 1, 512)
            var m = 0f
            for (k in lo until hi) m = max(m, sqrt(re[k] * re[k] + im[k] * im[k]))
            val db = (20f * log10(m + 1e-6f) + 10f) / 50f
            bands[bnd] = max(db.coerceIn(0f, 1f), bands[bnd] - 0.02f)
        }
    }

    private fun wave(g: Gfx, now: Long) {
        val e = Thor.engine
        val dt = if (waveLast == 0L) 0.016f else ((now - waveLast) / 1000f).coerceIn(0f, 0.1f)
        waveLast = now
        computeBands()
        var lo = 0f; var mid = 0f; var hi = 0f
        for (k in 0 until 6) lo += bands[k]
        for (k in 6 until 19) mid += bands[k]
        for (k in 19 until 32) hi += bands[k]
        waveLow += (lo / 6f - waveLow) * (dt * 6f).coerceAtMost(1f)
        waveMid += (mid / 13f - waveMid) * (dt * 8f).coerceAtMost(1f)
        waveHigh += (hi / 13f - waveHigh) * (dt * 10f).coerceAtMost(1f)
        // drift with the tempo: one slow swell per bar
        val bpm = e.bpm * if (Seq.halfTime) 0.5f else 1f
        wavePhase += dt * (0.35f + bpm / 60f * 0.35f) * (if (Seq.playing) 1f else 0.5f)
        // ripples: pad hits and transients in the mix
        if (Thor.lastHitAt > lastHit) {
            lastHit = Thor.lastHitAt
            ripple(now, 0.6f + 0.6f * Thor.lastHitVel)
        }
        val lvl = e.level
        if (lvl > 0.12f && lvl > lastLevel * 1.5f) ripple(now, (lvl * 1.2f).coerceAtMost(1.2f))
        lastLevel = lvl * 0.9f + lastLevel * 0.1f

        val top = if (Chrome.on) 63f else 60f
        val h = (if (Chrome.on) 529f else 540f) - top
        val vl = if (Chrome.on) 11f else 0f
        val vr = if (Chrome.on) 949f else 960f
        Glass.backdrop(g, vl, top, vr, top + h)
        g.c.save()
        g.c.clipRect(vl, top, vr, top + h)
        g.c.translate(0f, top)
        val sh = Glass.bandShader(960f, h)
        val bump: (Float) -> Float = { u ->
            var sum = 0f
            for (k in ripT.indices) {
                val age = (now - ripT[k]) / 1000f
                if (age < 0f || age > 1.6f) continue
                val center = age / 1.3f
                sum += ripA[k] * (1f - age / 1.6f) * Glass.gauss(u, center, 0.07f) * 46f
            }
            sum
        }
        val glow = (0.55f + lvl * 0.9f).coerceIn(0.4f, 1f)
        // back: wide soft ribbon (bass)
        Glass.ribbon(g, 960f, h * 0.55f, h * (0.08f + waveLow * 0.22f), h * (0.18f + waveLow * 0.2f), wavePhase * 0.8f, 0.6f * glow, 0.8f, sh, bump, bloom = true)
        // main ribbon (bass + mids), the brightest
        Glass.ribbon(g, 960f, h * 0.52f, h * (0.06f + waveLow * 0.16f + waveMid * 0.06f), h * (0.12f + waveMid * 0.16f), wavePhase + 1.7f, glow, 1.1f, sh, bump, bloom = true)
        // thin shimmering strands (highs)
        Glass.ribbon(g, 960f, h * 0.50f, h * (0.04f + waveHigh * 0.12f), h * (0.02f + waveHigh * 0.05f), wavePhase * 1.9f + 3.1f, 0.45f + waveHigh * 0.5f, 1.7f, sh, { u -> bump(u) * 0.6f })
        Glass.ribbon(g, 960f, h * 0.57f, h * (0.03f + waveMid * 0.08f), h * 0.015f, -wavePhase * 1.4f + 0.4f, 0.35f + waveMid * 0.4f, 2.3f, sh, { u -> bump(u) * 0.4f })
        // sparks where hits ripple through
        val c = Glass.tint()
        for (k in ripT.indices) {
            val age = (now - ripT[k]) / 1000f
            if (age < 0f || age > 1.0f) continue
            val x = 960f * (age / 1.3f)
            val a = ((1f - age) * 255 * ripA[k]).toInt().coerceIn(0, 255)
            g.circle(x, h * 0.52f - ripA[k] * 30f * (1f - age), 3f + 5f * (1f - age), Pal.alpha(0xFFFFFFFF.toInt(), a))
            g.ring(x, h * 0.52f - ripA[k] * 30f * (1f - age), 10f + 30f * age, Pal.alpha(c, a / 2), 1.5f)
        }
        g.c.restore()
        // HUD
        g.pixel(String.format("%05.1f", e.bpm), 30f, 516f, 40f, Pal.alpha(Pal.TEXT, 220))
        g.label(if (Seq.halfTime) "BPM · HALF TIME" else "BPM", 30f, 530f, 9.5f, Pal.TEXT2, bold = true)
        g.label("PTN ${Seq.current + 1} · ${if (Seq.playing) "PLAYING" else "STOPPED"}", 930f, 516f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)
        g.label("FX1 ${e.readout(0)}  ·  FX2 ${e.readout(1)}", 930f, 530f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
    }

    /** The last few seconds of the master, scrolling like a Serato overview. */
    private fun history(g: Gfx) {
        val e = Thor.engine
        val l = 30f
        val r = 930f
        val mid = 300f
        val half = 190f
        g.box(l, mid - half - 10f, r, mid + half + 10f, Pal.PANEL, 8f)
        g.rect(l, mid - 0.5f, r, mid + 0.5f, Pal.LINE)
        val n = hist.size
        val step = (r - l) / n
        for (k in 0 until n) {
            val idx = (histW + k) % n
            val v = hist[idx]
            val x = l + k * step
            if (histBeat[idx]) g.rect(x, mid - half, x + 1f, mid + half, Pal.alpha(Pal.TEXT2, 90))
            val h = max(0.5f, v * half)
            val c = Pal.mix(Pal.DEEP, Pal.PALE, (k / n.toFloat()))
            g.rect(x, mid - h, x + step, mid + h, if (k > n - 8) Pal.OR else c)
        }
        g.rect(r - 2f, mid - half, r, mid + half, Pal.OR)
        g.pixel(String.format("%05.1f", e.bpm), l + 8f, 520f, 36f, Pal.OR)
        g.label("BPM · PTN ${Seq.current + 1} · ${if (Seq.playing) "PLAYING" else "STOPPED"}", l + 110f, 514f, 11f, Pal.TEXT2, bold = true)
        g.label("lines mark each bar", r, 514f, 10f, Pal.DIM, Paint.Align.RIGHT)
    }

    // ---- Bottom screen

    override fun drawBottom(g: Gfx, now: Long) {
        if (fnPage) {
            g.box(14f, 14f, 526f, 48f, Pal.OR, 6f)
            g.label("FN · " + fnFooter[fn] + " · " + FN_HELP[fn], 270f, 37f, 12f, Pal.BG, Paint.Align.CENTER, true)
            Common.padGrid(g, now, 58f, 548f) { pad ->
                when {
                    pad.index == fnArmed -> if (fn == 3) "SOURCE" else "AGAIN?"
                    pad.mute -> "MUTE"
                    fn == 4 && pad.cut -> "CUTOFF"
                    else -> null
                }
            }
            if (fnArmed >= 0) {
                val pw = (512f - 30f) / 4f
                val ph = (490f - 30f) / 4f
                val l = 14f + (fnArmed % 4) * (pw + 10f)
                val t = 58f + (fnArmed / 4) * (ph + 10f)
                g.outline(l, t, l + pw, t + ph, if (fn == 1) Pal.RED else Pal.GREEN, 4f, 10f)
            }
            Common.footer(g, fnFooter, { k -> k == fn || k == 6 }, { k -> if (k == 1) Pal.RED else if (k == 4) Pal.BLUE else Pal.OR })
            return
        }
        Common.bankStrip(g)
        Common.padGrid(g, now, 58f, 548f)
        Common.footer(g, footer, { k ->
            when (k) {
                0 -> Thor.recPad >= 0
                1 -> Thor.rsmpPad >= 0
                2 -> Thor.hold
                3 -> Thor.rollLatch
                4 -> Thor.visMode > 0
                5 -> Thor.pads[Thor.bank].any { it.cut }
                6 -> fnPage
                else -> false
            }
        }, { k -> if (k <= 1) Pal.RED else if (k == 3 || k == 5) Pal.BLUE else Pal.OR })
    }

    private fun fnTap(pad: Int) {
        val b = Thor.bank
        val p = Thor.pads[b][pad]
        when (fn) {
            0 -> {
                p.mute = !p.mute
                Thor.cursor = pad
            }
            1 -> if (fnArmed == pad) {
                Thor.markUndo(p)
                p.clear()
                fnArmed = -1
                Thor.toast("${p.label} DELETED (UNDO TO RESTORE)")
            } else {
                fnArmed = pad
            }
            2 -> {
                Thor.cursor = pad
                Thor.held[pad]++
                Thor.flash(pad)
                Thor.engine.trigger(b, pad, Thor.velocity(), false, 0, quantize = Seq.playing)
            }
            3 -> if (fnArmed < 0) {
                if (p.sample == null) Thor.toast("PICK A PAD WITH A SAMPLE") else fnArmed = pad
            } else if (fnArmed != pad) {
                val src = Thor.pads[b][fnArmed]
                Thor.markUndo(p)
                p.restore(src.snapshot())
                p.mute = src.mute
                p.cut = src.cut
                Thor.toast("${src.label} COPIED TO ${p.label}")
                fnArmed = -1
            }
            4 -> {
                Thor.markUndo(p)
                p.cut = !p.cut
                Thor.cursor = pad
                val n = Thor.pads[b].count { it.cut }
                Thor.toast("${p.label} CUTOFF ${if (p.cut) "ON" else "OFF"} · $n IN GROUP")
            }
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        // tabs
        if (action == VirtualView.DOWN && y in TAB_T..TAB_B && x < TAB_R) {
            val n = VIS_TABS.size
            val w = (TAB_R - 14f - (n - 1) * 5f) / n
            setVis(((x - 14f) / (w + 5f)).toInt().coerceIn(0, n - 1))
            return
        }
        // horizontal swipe anywhere below the tabs changes the visual
        when (action) {
            VirtualView.DOWN -> {
                swipeId = id
                swipeX = x
                swipeY = y
            }
            VirtualView.UP -> if (id == swipeId) {
                swipeId = -1
                val dx = x - swipeX
                if (abs(dx) > 110f && abs(y - swipeY) < 90f) {
                    setVis(Thor.visMode + if (dx < 0) 1 else -1)
                    return
                }
            }
        }
        if (action != VirtualView.DOWN || Thor.visMode != 0) return
        if (x < 646f && y > TILE_T) {
            val tw = (632f - 30f) / 4f
            val th = (526f - TILE_T - 30f) / 4f
            val col = ((x - 14f) / (tw + 10f)).toInt()
            val row = ((y - TILE_T) / (th + 10f)).toInt()
            if (col in 0..3 && row in 0..3) Thor.cursor = row * 4 + col
            return
        }
        if (y in 44f..190f) {
            if (x in 660f..798f) Thor.fx1Latch = !Thor.fx1Latch
            if (x in 808f..946f) Thor.fx2Latch = !Thor.fx2Latch
        }
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (fnPage) {
            when (action) {
                VirtualView.DOWN -> {
                    val pad = Common.padHit(x, y, 58f, 548f)
                    if (pad >= 0) {
                        if (fn == 2) pointerPad[id] = pad
                        fnTap(pad)
                        return
                    }
                    when (val k = Common.footerHit(x, y, fnFooter.size)) {
                        in 0..4 -> {
                            fn = k
                            fnArmed = -1
                        }
                        5 -> {
                            for (p in Thor.pads[Thor.bank]) p.mute = false
                            Thor.toast("BANK ${Thor.bankName(Thor.bank)} UNMUTED")
                        }
                        6 -> toggleFn()
                    }
                }
                VirtualView.UP -> pointerPad.remove(id)?.let { Thor.release(it) }
            }
            return
        }
        when (action) {
            VirtualView.DOWN -> {
                val pad = Common.padHit(x, y, 58f, 548f)
                if (pad >= 0) {
                    pointerPad[id] = pad
                    Thor.press(pad)
                    return
                }
                val b = Common.bankHit(x, y)
                if (b >= 0) {
                    Thor.selectBank(b)
                    return
                }
                when (Common.footerHit(x, y, footer.size)) {
                    0 -> if (Thor.recPad >= 0) Thor.stopRecord() else Thor.startRecord()
                    1 -> if (Thor.rsmpPad >= 0) Thor.stopResample() else Thor.startResample()
                    2 -> Thor.toggleHoldTo(!Thor.hold)
                    3 -> Thor.rollLatch = !Thor.rollLatch
                    4 -> cycleVis()
                    5 -> cutoffPage()
                    6 -> toggleFn()
                }
            }
            VirtualView.UP -> pointerPad.remove(id)?.let { Thor.release(it) }
        }
    }

    fun cycleVis() {
        if (Thor.mode != ModeId.PERFORM || Thor.menuOpen || Browser.open) Modes.go(ModeId.PERFORM)
        setVis(Thor.visMode + 1)
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        val e = Thor.engine
        when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> {
                if (down) {
                    if (Thor.confirmDelete()) return true
                    aPad = Thor.cursor
                    Thor.press(aPad)
                } else if (aPad >= 0) {
                    Thor.release(aPad)
                    aPad = -1
                }
            }
            KeyEvent.KEYCODE_BUTTON_B -> if (down) {
                when {
                    fnPage -> toggleFn()
                    Thor.deleteArmed >= 0 -> {
                        Thor.deleteArmed = -1
                        Thor.toast("DELETE CANCELLED")
                    }
                    Thor.recPad >= 0 -> Thor.stopRecord()
                    Thor.rsmpPad >= 0 -> Thor.stopResample()
                    else -> {
                        e.stopAll()
                        Thor.toast("ALL STOP")
                    }
                }
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (down) Thor.startRecord() else Thor.stopRecord()
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) Thor.startResample() else Thor.stopResample()
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) {
                if (shift) Seq.selectPattern((if (Seq.queued >= 0) Seq.queued else Seq.current) - 1) else Thor.selectBank(Thor.bank - 1)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                if (shift) Seq.selectPattern((if (Seq.queued >= 0) Seq.queued else Seq.current) + 1) else Thor.selectBank(Thor.bank + 1)
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (down) {
                if (shift) e.bpm = min(240f, e.bpm + 1f) else Thor.moveCursor(-1)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) {
                if (shift) e.bpm = max(40f, e.bpm - 1f) else Thor.moveCursor(1)
            }
            else -> return false
        }
        return true
    }
}
