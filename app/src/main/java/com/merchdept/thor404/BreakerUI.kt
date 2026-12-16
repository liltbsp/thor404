package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * BRAKR page. Top: the break with its slices (tap one to hear it / fix what it is) and the
 * KICK / SNARE / HAT / BREAK / FX lanes. Bottom: PLAY (genre, pattern, PATTERN, FX, AMOUNT and the
 * four performance pads) · SOUND (sample rate, filter, drive, crush, reverb, pitch) · STEP (per-step edit).
 */
class BreakerUI : ModeUI() {
    private val TABS = arrayOf("PLAY", "SOUND", "STEP")
    var tab = 0
    private val top = CtlSet()
    private val bot = CtlSet()
    val wheel = WheelPicker()
    private var sel = 0
    private var lastVer = -1
    private var lastBpm = 0f
    private var peaks = FloatArray(0)
    private var peaksFor: FloatArray? = null
    private val rnd = java.util.Random()

    private val WL = 24f
    private val WR = 936f
    private val WT = 66f
    private val WB = 158f
    private val GL = 104f
    private val GR = 946f
    private val ROW_T = 210f
    private val ROW_H = 40f
    private val LANES = arrayOf("KICK", "SNARE", "HAT", "BREAK", "FX")

    private fun laneColor(l: Int) = when (l) { 0 -> Pal.RED; 1 -> Pal.OR; 2 -> Pal.BLUE; 3 -> Pal.GREEN; else -> Pal.OR2 }
    private fun classColor(c: Int) = when (c) { 0 -> Pal.RED; 1 -> Pal.OR; 2 -> Pal.BLUE; 3 -> Pal.TEXT2; 5 -> OPEN_COL; else -> Pal.LINE }
    private val OPEN_COL = 0xFF5AD2C8.toInt()
    /** KIT slot -> the class colour of what it is. */
    private fun slotColor(k: Int) = classColor(intArrayOf(0, 1, 2, 3, 0, 1, 2, 5)[k])

    private val player get() = Thor.engine.breaker

    fun rebuild() {
        val e = Thor.engine
        player.loop = if (Breaker.loaded) Breaker.render(Thor.sr, e.bpm) else null
        lastVer = Breaker.version
        lastBpm = e.bpm
    }

    /** Work handed over from other threads (file decode, break making), run on the UI thread. */
    @Volatile private var pending: (() -> Unit)? = null
    private fun post(f: () -> Unit) { pending = f }

    override fun tick(now: Long, dt: Float) {
        wheel.tick(dt)
        pending?.let { pending = null; it() }
        if (Breaker.version != lastVer || Thor.engine.bpm != lastBpm) rebuild()
    }

    override fun onEnter() {
        if (!Breaker.loaded) loadKit(0)
        Thor.toast("BRAKR · ${Breaker.srcName}")
    }

    // ---------------------------------------------------------------- loading

    private fun loadKit(i: Int) {
        Thor.busy = "MAKING BREAK"
        Thread {
            try {
                val d = BreakKit.make(i, Thor.sr)
                post { Breaker.load(d, Thor.sr, BreakKit.DEFS[i].name, Thor.engine.bpm) }
            } catch (e: Exception) { Thor.toast("COULDN'T MAKE THAT BREAK") }
            Thor.busy = ""
        }.start()
    }

    private fun loadPad(b: Int, p: Int) {
        val pad = Thor.pads[b][p]
        val s = pad.sample ?: return
        val a = pad.start.coerceIn(0, s.data.size - 2)
        val e = if (pad.end > a + 1 && pad.end <= s.data.size) pad.end else s.data.size
        Breaker.load(s.data.copyOfRange(a, e), s.sr, pad.name, Thor.engine.bpm)
        loadedToast(pad.label)
    }

    private fun loadedToast(what: String) {
        val st = Breaker.repitchSemis(Thor.engine.bpm)
        Thor.toast("$what · ${Breaker.bars} BARS AT ${Breaker.origBpm.roundToInt()} BPM · %+.1f ST".format(st))
    }

    /** Any audio file: the file browser opens in pick mode and hands the file back here. */
    private fun browseBreak() {
        Browser.openPick("TO BRAKR") { f, s ->
            post {
                Breaker.load(s.data, s.sr, Storage.prettyName(f).uppercase(), Thor.engine.bpm)
                loadedToast(Breaker.srcName)
            }
        }
    }

    private fun openLoad() {
        if (Breaker.kitMode) {
            val opts = arrayOf("TAP A KIT SLOT TO CHOOSE ONE SOUND", "FILL KIT FROM THE BREAK'S MARKERS", "FILL KIT WITH THOR DRUMS", "BACK TO BREAK MODE")
            wheel.show("KIT", opts, 0) { i ->
                when (i) {
                    1 -> if (Breaker.breakLoaded) { Breaker.kitFromBreak(); Thor.toast("KIT = YOUR MARKERS") } else Thor.toast("LOAD A BREAK FIRST")
                    2 -> { fillThorKit(); Thor.toast("KIT = THOR DRUMS") }
                    3 -> setKitMode(false)
                }
            }
            return
        }
        val names = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        names.add("BROWSE FILES (ANY WAV / MP3)…"); acts.add { browseBreak() }
        val cur = Thor.cursorPad
        if (cur.sample != null) { names.add("CURSOR PAD · ${cur.label} ${cur.name}"); acts.add { loadPad(Thor.bank, Thor.cursor) } }
        for (i in BreakKit.DEFS.indices) { names.add("STARTER · ${BreakKit.DEFS[i].name}"); acts.add { loadKit(i) } }
        for (b in 0 until 10) for (p in 0 until Thor.PADS) {
            val pad = Thor.pads[b][p]
            if (pad.sample != null && !(b == Thor.bank && p == Thor.cursor)) { names.add("${pad.label} · ${pad.name}"); acts.add { loadPad(b, p) } }
        }
        wheel.show("LOAD A BREAK", names.toTypedArray(), 0) { acts[it]() }
    }

    private fun openPatterns() {
        val list = BreakPatterns.of(Breaker.genre)
        wheel.show("${BreakPatterns.GENRES[Breaker.genre]} PATTERNS", list.map { it.name }.toTypedArray(), Breaker.patIdx) { Breaker.selectPattern(Breaker.genre, it) }
    }

    // ---------------------------------------------------------------- output

    private fun toPad() {
        if (!Breaker.loaded) return
        val pad = Thor.cursorPad
        val data = Breaker.bounce(Thor.sr, Thor.engine.bpm)
        Thor.markUndo(pad)
        pad.assign(Sample(data, Thor.sr), "BRK " + Breaker.pattern().name.take(10), 1)
        Thor.toast("${pad.label} = ${Breaker.pattern().name} · 2 BARS AT ${Thor.engine.bpm.roundToInt()} BPM")
    }

    private fun toKit() {
        if (!Breaker.loaded) return
        val bank = Thor.bank
        Modes.confirm.ask(
            "SEND TO KIT",
            arrayOf("Puts the slices this chop uses on bank ${Thor.bankName(bank)} pads 1-16",
                "and writes the chop into sequencer pattern ${Seq.current + 1}.",
                "Undo brings back the pads and the pattern."),
            arrayOf("SEND TO BANK ${Thor.bankName(bank)}", "CANCEL"),
            arrayOf({ doKit(bank) }, { Thor.toast("KEPT YOUR PADS") }),
            danger = 0
        )
    }

    private fun doKit(bank: Int) {
        val used = Breaker.usedSlices()
        val semis = Breaker.repitchSemis(Thor.engine.bpm)
        for ((i, sl) in used.withIndex()) {
            val pad = Thor.pads[bank][i]
            Thor.markUndo(pad)
            if (Breaker.kitMode) pad.assign(Sample(Breaker.sliceAudio(sl), Breaker.kitSr[sl]), "${Breaker.KIT_NAMES[sl]} " + Breaker.kitName[sl].take(8), 1)
            else pad.assign(Sample(Breaker.sliceAudio(sl), Breaker.srcSr), "${Breaker.CLASS_LETTERS[Breaker.cls[sl]]}${sl + 1} " + Breaker.srcName.take(6), 1)
            pad.pitch = semis
        }
        val evs = ArrayList<Ev>()
        var last = -1
        for (s in 0 until Breaker.N) {
            val h = Breaker.stepHit(s, last) ?: continue
            last = h.first
            val padIdx = used.indexOf(h.first)
            if (padIdx < 0) continue
            var j = s + 1
            while (j < Breaker.N && Breaker.seq[j].tok == '.') j++
            evs.add(Ev(s, bank, padIdx, (0.85f * h.second).coerceIn(0.1f, 1f), h.third, j - s))
        }
        val pat = Seq.patterns[Seq.current]
        pat.length = Breaker.N
        pat.events = evs.toTypedArray()
        Thor.toast("${used.size} SLICES ON BANK ${Thor.bankName(bank)} · CHOP IN PATTERN ${Seq.current + 1}")
    }

    private fun togglePlay() {
        val p = player
        if (p.playing) { p.playing = false; return }
        rebuild()
        p.restart()
        p.playing = true
    }

    // ---------------------------------------------------------------- top screen

    private fun buildPeaks() {
        val d = Breaker.src ?: return
        if (peaksFor === d) return
        val cols = (WR - WL).toInt()
        peaks = FloatArray(cols)
        for (c in 0 until cols) {
            val a = (c.toLong() * d.size / cols).toInt()
            val b = ((c + 1).toLong() * d.size / cols).toInt().coerceAtMost(d.size)
            var m = 0f
            for (i in a until b) m = max(m, abs(d[i]))
            peaks[c] = m
        }
        peaksFor = d
    }

    private fun curStep(): Int = if (player.playing) (player.position * Breaker.N).toInt().coerceIn(0, Breaker.N - 1) else -1

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "BRAKR")
        top.clear()
        val bpm = Thor.engine.bpm
        // ---- the break (or the KIT)
        val kitM = Breaker.kitMode
        W.panel(g, 14f, 38f, 946f, 172f, if (kitM) "KIT · ${Breaker.kit.count { it != null }} SOUNDS" else "BREAK · ${g.fit(Breaker.srcName, 18)}")
        if (!kitM) g.label(if (Breaker.loaded) "${Breaker.bars} BARS · ${Breaker.slices} SLICES · ${Breaker.origBpm.roundToInt()} → ${bpm.roundToInt()} BPM" + (if (Breaker.repitch) " · %+.1f ST".format(Breaker.repitchSemis(bpm)) else " · KEEP PITCH") + " · TAP A MARKER" else "LOAD A BREAK",
            820f, 60f, 9f, Pal.DIM, Paint.Align.RIGHT)
        else g.label("TAP A SLOT TO CHOOSE ITS SOUND", 820f, 60f, 9f, Pal.DIM, Paint.Align.RIGHT)
        W.button(g, top, 830f, 44f, 884f, 66f, "BREAK", !kitM, { setKitMode(false) }, Pal.OR, 9.5f)
        W.button(g, top, 888f, 44f, 940f, 66f, "KIT", kitM, { setKitMode(true) }, Pal.OR, 9.5f)
        val d = Breaker.src
        val cs = curStep()
        val playing = if (cs >= 0) Breaker.stepSlice[cs] else -1
        if (kitM) {
            drawKit(g, playing)
        } else if (d != null && Breaker.loaded) {
            buildPeaks()
            val n = Breaker.slices
            val mid = (WT + WB) / 2f
            for (k in 0 until n) {
                val x0 = WL + Breaker.starts[k].toFloat() / d.size * (WR - WL)
                val x1 = if (k + 1 < n) WL + Breaker.starts[k + 1].toFloat() / d.size * (WR - WL) else WR
                val col = classColor(Breaker.cls[k])
                g.box(x0 + 0.5f, WB + 2f, x1 - 0.5f, WB + 8f, col, 2f)
                if (k == playing) g.box(x0, WT - 4f, x1, WB, Pal.alpha(Pal.OR, 50), 3f)
                g.line(x0, WT - 4f, x0, WB, Pal.alpha(col, 160), 1f)
                if (x1 - x0 > 12f) g.label(Breaker.CLASS_LETTERS[Breaker.cls[k]].toString(), (x0 + x1) / 2f, WT + 6f, 9f, col, Paint.Align.CENTER, true)
                top.add(Ctl(x0, WT, x1, WB + 10f, tap = { markSlice(k) }))
            }
            val h = (WB - WT) / 2f - 6f
            for (c in peaks.indices) {
                val a = peaks[c] * h
                g.line(WL + c, mid - a + 6f, WL + c, mid + a + 6f, Pal.TEXT2, 1f)
            }
        } else {
            g.label("LOAD A BREAK: a pad, or one of the 8 starter breaks", 480f, 112f, 12f, Pal.DIM, Paint.Align.CENTER)
        }

        // ---- lanes
        W.panel(g, 14f, 180f, 946f, 428f)
        val cw = (GR - GL) / Breaker.N
        for (s in 0 until Breaker.N) {
            val x = GL + s * cw
            if ((s / 4) % 2 == 1) g.rect(x, 186f, x + cw, ROW_T + ROW_H * 5, Pal.alpha(Pal.TEXT, 8))
            if (s % 16 == 0) g.line(x, 186f, x, ROW_T + ROW_H * 5, Pal.LINE, 1.5f)
            g.label("${s + 1}", x + cw / 2f, 202f, 8.5f, if (s == sel) Pal.OR else if (s % 4 == 0) Pal.TEXT2 else Pal.DIM, Paint.Align.CENTER, s % 4 == 0)
            val ss = s
            top.add(Ctl(x, 186f, x + cw, ROW_T, tap = { sel = ss; tab = 2 }))
        }
        for (l in 0 until 5) {
            val y = ROW_T + l * ROW_H
            g.label(LANES[l], 24f, y + ROW_H / 2f + 4f, 10.5f, laneColor(l), bold = true)
            g.line(GL, y, GR, y, Pal.alpha(Pal.LINE, 120), 1f)
        }
        // hits and how long they ring
        var lastLane = -1
        for (s in 0 until Breaker.N) {
            val st = Breaker.seq[s]
            val x = GL + s * cw
            // a break slice sits in the lane of what it is (kick / snare / hat), labelled with its number
            val ln = if (st.tok == '#') sliceLane(st.pos) else BreakPatterns.lane(st.tok)
            if (st.tok == '.' && lastLane >= 0) {
                val y = ROW_T + lastLane * ROW_H + ROW_H / 2f
                g.box(x - 2f, y - 3f, x + cw - 1f, y + 3f, Pal.alpha(laneColor(lastLane), 110), 2f)
            } else if (ln >= 0) {
                val y = ROW_T + ln * ROW_H
                val col = laneColor(ln)
                g.box(x + 1.5f, y + 5f, x + cw - 1.5f, y + ROW_H - 5f, col, 4f)
                g.label(if (st.tok == '#') "${st.pos + 1}" else st.tok.toString(), x + cw / 2f, y + ROW_H / 2f + 4f, if (st.tok == '#') 8.5f else 10f, Pal.BG, Paint.Align.CENTER, true)
                if (st.pitch != 0 || st.rev || st.stut > 1) g.circle(x + cw - 5f, y + 8f, 2.5f, Pal.TEXT)
                lastLane = ln
            } else if (st.tok == '-') lastLane = -1
            if (st.fx > 0) {
                val y = ROW_T + 4 * ROW_H
                g.box(x + 1.5f, y + 5f, x + cw - 1.5f, y + ROW_H - 5f, Pal.OR2, 4f)
                g.label("·SRXT"[st.fx].toString(), x + cw / 2f, y + ROW_H / 2f + 4f, 10f, Pal.BG, Paint.Align.CENTER, true)
            }
            for (l in 0 until 5) {
                val ll = l
                val y = ROW_T + l * ROW_H
                top.add(Ctl(x, y, x + cw, y + ROW_H, tap = { laneTap(ss(s), ll) }))
            }
        }
        if (cs >= 0) g.outline(GL + cs * cw, 186f, GL + (cs + 1) * cw, ROW_T + ROW_H * 5, Pal.GREEN, 2f, 3f)
        g.outline(GL + sel * cw, 186f, GL + (sel + 1) * cw, ROW_T + ROW_H * 5, Pal.TEXT, 1f, 3f)

        // ---- info
        W.panel(g, 14f, 436f, 946f, 530f)
        val pat = Breaker.pattern()
        g.pixel(pat.name, 30f, 482f, 34f, Pal.OR)
        g.label("${BreakPatterns.GENRES[Breaker.genre]} · ${Breaker.patIdx + 1}/${BreakPatterns.of(Breaker.genre).size} · AMOUNT ${(Breaker.amount * 100).roundToInt()}% · SUGGESTED ${BreakPatterns.SUGG_BPM[Breaker.genre]} BPM", 30f, 508f, 10.5f, Pal.TEXT2, bold = true)
        val perf = player.perf
        val pn = listOf(1 to "STUTTER", 2 to "REVERSE", 4 to "STRETCH", 8 to "TAPE STOP").filter { perf and it.first != 0 }.joinToString(" + ") { it.second }
        g.label(if (pn.isNotEmpty()) pn else if (player.playing) "PLAYING" else "STOPPED", 930f, 470f, 13f, if (pn.isNotEmpty()) Pal.RED else if (player.playing) Pal.GREEN else Pal.DIM, Paint.Align.RIGHT, true)
        g.label("RATE ${"%.1f".format(Breaker.rateK)} kHz · FILTER ${filterText()} · DRIVE ${(Breaker.drive * 100).roundToInt()} · CRUSH ${(Breaker.crush * 100).roundToInt()} · VERB ${(Breaker.verb * 100).roundToInt()}", 930f, 508f, 10f, Pal.DIM, Paint.Align.RIGHT)
        wheel.draw(g)
    }

    private fun ss(s: Int) = s

    /** Tap a marker: hear the slice and say what it is. */
    private val MARK_ORDER = intArrayOf(0, 1, 2, 5, 3, 4)
    private fun markSlice(k: Int) {
        Thor.engine.preview(Breaker.sliceAudio(k))
        val names = MARK_ORDER.map { Breaker.CLASS_NAMES[it] }.toTypedArray()
        wheel.show("SLICE ${k + 1} IS A…", names, MARK_ORDER.indexOf(Breaker.cls[k]).coerceAtLeast(0)) { i ->
            Breaker.setClass(k, MARK_ORDER[i])
            Thor.toast("SLICE ${k + 1} = ${Breaker.CLASS_NAMES[MARK_ORDER[i]]}")
        }
    }

    private fun setKitMode(on: Boolean) {
        if (Breaker.kitMode == on) return
        Breaker.kitMode = on
        if (on && Breaker.kit.all { it == null }) {
            if (Breaker.breakLoaded) { Breaker.kitFromBreak(); Thor.toast("KIT MADE FROM YOUR MARKERS · TAP A SLOT TO CHANGE IT") }
            else { fillThorKit(); Thor.toast("THOR DRUMS IN THE KIT · TAP A SLOT TO CHANGE IT") }
        } else Thor.toast(if (on) "KIT MODE · YOUR SOUNDS" else "BREAK MODE · ${Breaker.srcName}")
        Breaker.version++
    }

    private fun fillThorKit() {
        val map = intArrayOf(0, 1, 2, 3, -1, -1, 5, 4)
        for (k in 0 until 8) if (map[k] >= 0) Breaker.setKit(k, BreakKit.sound(map[k], Thor.sr), Thor.sr, BreakKit.SOUNDS[map[k]])
    }

    /** KIT: eight cards, one per sound (tap to choose it). */
    private fun drawKit(g: Gfx, playing: Int) {
        val cw = (WR - WL - 3 * 8f) / 4f
        val ch = 42f
        for (k in 0 until 8) {
            val l = WL + (k % 4) * (cw + 8f)
            val t = 70f + (k / 4) * (ch + 6f)
            val r = l + cw
            val b = t + ch
            val col = slotColor(k)
            val lit = k == playing
            g.box(l, t, r, b, if (lit) Pal.alpha(col, 90) else Pal.RUB_D, 6f)
            g.outline(l, t, r, b, if (Breaker.kit[k] != null) col else Pal.LINE, if (lit) 2f else 1f, 6f)
            val dd = Breaker.kit[k]
            if (dd != null && dd.isNotEmpty()) {
                val wx0 = l + cw * 0.45f
                val ww = cw * 0.52f
                val mid = (t + b) / 2f
                val cols = ww.toInt().coerceAtLeast(1)
                for (c in 0 until cols step 2) {
                    val a = (c.toLong() * dd.size / cols).toInt()
                    val e = ((c + 2).toLong() * dd.size / cols).toInt().coerceAtMost(dd.size)
                    var m = 0f
                    for (i in a until e step 8) m = max(m, abs(dd[i]))
                    g.line(wx0 + c, mid - m * 16f, wx0 + c, mid + m * 16f, Pal.alpha(col, 200), 1.5f)
                }
            }
            g.label(Breaker.KIT_NAMES[k], l + 10f, t + 17f, 10.5f, col, bold = true)
            g.label(g.fit(Breaker.kitName[k], 14), l + 10f, t + 34f, 9.5f, if (dd != null) Pal.TEXT else Pal.DIM)
            top.add(Ctl(l, t, r, b, tap = { pickKitSound(k) }))
        }
    }

    private fun pickKitSound(k: Int) {
        Breaker.kit[k]?.let { Thor.engine.preview(it) }
        val names = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        names.add("CLEAR"); acts.add { Breaker.setKit(k, null, Thor.sr, "") }
        for (i in BreakKit.SOUNDS.indices) { names.add(BreakKit.SOUNDS[i]); acts.add { Breaker.setKit(k, BreakKit.sound(i, Thor.sr), Thor.sr, BreakKit.SOUNDS[i]) } }
        if (Breaker.breakLoaded) for (s in 0 until Breaker.slices) {
            names.add("SLICE ${s + 1} · ${Breaker.CLASS_NAMES[Breaker.cls[s]]}")
            acts.add { Breaker.setKit(k, Breaker.sliceAudioOf(s), Breaker.srcSr, "SLICE ${s + 1}") }
        }
        for (b in 0 until 10) for (p in 0 until Thor.PADS) {
            val pad = Thor.pads[b][p]
            val smp = pad.sample ?: continue
            names.add("${pad.label} · ${pad.name}")
            acts.add {
                val a = pad.start.coerceIn(0, smp.data.size - 1)
                val e = if (pad.end > a + 1 && pad.end <= smp.data.size) pad.end else smp.data.size
                Breaker.setKit(k, smp.data.copyOfRange(a, e), smp.sr, "${pad.label} ${pad.name}")
            }
        }
        wheel.show("${Breaker.KIT_NAMES[k]} SOUND", names.toTypedArray(), 0) { i ->
            acts[i]()
            Breaker.kit[k]?.let { Thor.engine.preview(it) }
            Thor.toast("${Breaker.KIT_NAMES[k]} = ${Breaker.kitName[k]}")
        }
    }

    /** Tap a lane cell: put that lane's hit there, or tap again to change / clear it. */
    /** Lane for slice [p] of the break: what the slice is (BREAK lane in KIT mode or for tails). */
    private fun sliceLane(p: Int): Int {
        if (Breaker.kitMode || Breaker.cls.isEmpty()) return 3
        return when (Breaker.cls[((p % Breaker.cls.size) + Breaker.cls.size) % Breaker.cls.size]) { 0 -> 0; 1, 3 -> 1; 2, 5 -> 2; else -> 3 }
    }

    private fun laneTap(s: Int, lane: Int) {
        sel = s
        val st = Breaker.seq[s]
        if (lane == 4) {
            st.fx = (st.fx + 1) % 5
        } else if (lane == 3) {
            // BREAK lane: the break's own slice for this spot, or let the last hit ring
            if (st.tok == '#' && st.pos == s) { st.tok = '.'; st.pos = -1 } else { st.tok = '#'; st.pos = s }
        } else {
            val cycle = when (lane) { 0 -> "Kk."; 1 -> "SGR."; else -> "HhO." }
            val i = if (st.tok == '#') -1 else cycle.indexOf(st.tok)
            st.tok = if (i < 0) cycle[0] else cycle[(i + 1) % cycle.length]
            st.pos = -1
        }
        Breaker.version++
    }

    private fun filterText(): String = when {
        Breaker.filter < 0.48f -> "LP ${(180f * Math.pow(20000.0 / 180.0, (Breaker.filter / 0.48f).toDouble()).toFloat()).roundToInt()}"
        Breaker.filter > 0.52f -> "HP ${(20f * Math.pow(2500.0 / 20.0, ((Breaker.filter - 0.52f) / 0.48f).toDouble()).toFloat()).roundToInt()}"
        else -> "OPEN"
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (wheel.touch(x, y, action)) return
        when (action) {
            VirtualView.DOWN -> top.down(x, y, id)
            VirtualView.MOVE -> top.move(y, id)
            VirtualView.UP -> top.up(id)
        }
    }

    // ---------------------------------------------------------------- bottom screen

    override fun drawBottom(g: Gfx, now: Long) {
        bot.clear()
        val tw = (512f - 2 * 8f) / 3f
        for (i in TABS.indices) {
            val l = 14f + i * (tw + 8f)
            val ii = i
            W.button(g, bot, l, 14f, l + tw, 50f, TABS[i], tab == i, { tab = ii }, Pal.OR, 13f)
        }
        when (tab) {
            0 -> drawPlay(g)
            1 -> drawSound(g)
            else -> drawStep(g)
        }
        val labels = arrayOf("LOAD", if (player.playing) "STOP" else "PLAY", "TO PAD", "TO KIT", "BACK")
        Common.footer(g, labels, { k -> k == 1 && player.playing }, { k -> if (k == 1) Pal.GREEN else Pal.OR })
    }

    private fun drawPlay(g: Gfx) {
        val gw = (512f - 3 * 6f) / 4f
        for (i in 0 until 4) {
            val l = 14f + i * (gw + 6f)
            val ii = i
            W.button(g, bot, l, 62f, l + gw, 98f, BreakPatterns.SHORT[i], Breaker.genre == i, { Breaker.selectPattern(ii, 0) }, Pal.OR, 12f)
        }
        W.button(g, bot, 14f, 108f, 64f, 152f, "<", false, { Breaker.selectPattern(Breaker.genre, Breaker.patIdx - 1) })
        g.box(70f, 108f, 470f, 152f, Pal.PANEL, 8f)
        g.pixel(Breaker.pattern().name, 270f, 140f, 22f, Pal.OR, Paint.Align.CENTER)
        bot.add(Ctl(70f, 108f, 470f, 152f, tap = { openPatterns() }))
        W.button(g, bot, 476f, 108f, 526f, 152f, ">", false, { Breaker.selectPattern(Breaker.genre, Breaker.patIdx + 1) })
        W.button(g, bot, 14f, 162f, 256f, 222f, "PATTERN", false, { Breaker.reroll(rnd); Thor.toast("PATTERN · ${Breaker.pattern().name}") }, Pal.OR, 18f)
        W.button(g, bot, 264f, 162f, 420f, 222f, "FX", false, { Breaker.scatterFx(rnd); Thor.toast("FX SCATTERED") }, Pal.OR2, 18f)
        W.button(g, bot, 426f, 162f, 526f, 222f, "CLEAR FX", false, { Breaker.clearFx() }, Pal.OR2, 11f)
        W.fader(g, bot, 24f, 258f, 516f, 274f, "AMOUNT · how wild PATTERN and FX get", "${(Breaker.amount * 100).roundToInt()}%",
            { Breaker.amount }, { Breaker.amount = it })
        val pw = (512f - 10f) / 2f
        val ph = (548f - 296f - 10f) / 2f
        val names = arrayOf("STUTTER", "REVERSE", "STRETCH", "TAPE STOP")
        val bits = intArrayOf(1, 2, 4, 8)
        for (i in 0 until 4) {
            val l = 14f + (i % 2) * (pw + 10f)
            val t = 296f + (i / 2) * (ph + 10f)
            val bit = bits[i]
            W.hold(g, bot, l, t, l + pw, t + ph, names[i], player.perf and bit != 0, { on ->
                if (on && !player.playing) togglePlay()
                player.perf = if (on) player.perf or bit else player.perf and bit.inv()
            }, Pal.RED, 18f)
        }
    }

    private fun drawSound(g: Gfx) {
        val rk = Breaker.rateK
        W.fader(g, bot, 24f, 92f, 516f, 112f, "SAMPLE RATE · classic sampler grit", "${"%.1f".format(rk)} kHz",
            { (rk - 4f) / 40.1f }, { Breaker.rateK = (4f + it * 40.1f) })
        val presets = floatArrayOf(44.1f, 26.04f, 22.05f, 12f, 8f, 4f)
        val pn = arrayOf("44.1", "SP 26", "22", "12", "8", "4")
        val bw = (512f - 5 * 6f) / 6f
        for (i in presets.indices) {
            val l = 14f + i * (bw + 6f)
            val v = presets[i]
            W.button(g, bot, l, 128f, l + bw, 160f, pn[i], abs(rk - v) < 0.05f, { Breaker.rateK = v }, Pal.OR, 11f)
        }
        val ky = 232f
        val kx = floatArrayOf(80f, 210f, 340f, 470f)
        W.knob(g, bot, kx[0], ky, 30f, "FILTER", filterText(), { Breaker.filter }, { Breaker.filter = it }, { Breaker.filter = 0.5f })
        W.knob(g, bot, kx[1], ky, 30f, "DRIVE", "${(Breaker.drive * 100).roundToInt()}%", { Breaker.drive }, { Breaker.drive = it })
        W.knob(g, bot, kx[2], ky, 30f, "CRUSH", if (Breaker.crush < 0.01f) "OFF" else "${(16 - Breaker.crush * 12).roundToInt()} BIT", { Breaker.crush }, { Breaker.crush = it })
        W.knob(g, bot, kx[3], ky, 30f, "REVERB", "${(Breaker.verb * 100).roundToInt()}%", { Breaker.verb }, { Breaker.verb = it })
        val y2 = 392f
        W.knob(g, bot, kx[0], y2, 30f, "PITCH", "%+d ST".format(Breaker.pitch), { (Breaker.pitch + 12) / 24f },
            { Breaker.pitch = (it * 24 - 12).roundToInt(); Breaker.version++ }, { Breaker.pitch = 0; Breaker.version++ })
        val bpm = Thor.engine.bpm
        W.knob(g, bot, kx[1], y2, 30f, "BPM", "${bpm.roundToInt()}", { (bpm - 60f) / 140f },
            { Thor.engine.bpm = (60f + it * 140f).roundToInt().toFloat() }, { Thor.engine.bpm = BreakPatterns.SUGG_BPM[Breaker.genre].toFloat() })
        W.button(g, bot, 290f, 356f, 526f, 396f, if (Breaker.repitch) "REPITCH (JUNGLE)" else "KEEP PITCH", Breaker.repitch,
            { Breaker.repitch = !Breaker.repitch; Breaker.version++ }, Pal.OR, 12f)
        val bars = intArrayOf(1, 2, 4)
        val bw2 = (236f - 2 * 6f) / 3f
        for (i in bars.indices) {
            val l = 290f + i * (bw2 + 6f)
            val b = bars[i]
            W.button(g, bot, l, 404f, l + bw2, 440f, "$b BAR" + if (b > 1) "S" else "", Breaker.bars == b, { Breaker.changeBars(b) }, Pal.OR, 11f)
        }
        g.label("tap a knob to reset it · BPM sets the project tempo", 270f, 530f, 10f, Pal.DIM, Paint.Align.CENTER)
    }

    private val TOKENS = "KkSsGHhO#RTZrud~.-"

    private fun drawStep(g: Gfx) {
        val st = Breaker.seq[sel]
        W.button(g, bot, 14f, 62f, 64f, 104f, "<", false, { sel = (sel + Breaker.N - 1) % Breaker.N })
        g.box(70f, 62f, 470f, 104f, Pal.PANEL, 8f)
        g.pixel("STEP ${sel + 1}", 120f, 94f, 24f, Pal.OR)
        g.label("BAR ${sel / 16 + 1} · BEAT ${(sel % 16) / 4 + 1}.${sel % 4 + 1}", 460f, 90f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)
        W.button(g, bot, 476f, 62f, 526f, 104f, ">", false, { sel = (sel + 1) % Breaker.N })
        val names = arrayOf("KICK", "KICK 2", "SNARE", "SNARE 2", "GHOST", "HAT", "HAT 2", "OPEN HAT", "SLICE", "ROLL", "ROLL 3", "ROLL 4", "REV SN", "SN UP", "SN DOWN", "AGAIN", "RING", "CUT")
        val cols = 6
        val bw = (512f - (cols - 1) * 6f) / cols
        for (i in TOKENS.indices) {
            val l = 14f + (i % cols) * (bw + 6f)
            val t = 114f + (i / cols) * 44f
            val tk = TOKENS[i]
            W.button(g, bot, l, t, l + bw, t + 38f, names[i], st.tok == tk, {
                st.tok = tk
                st.pos = if (tk == '#') (if (st.pos >= 0) st.pos else sel) else -1
                Breaker.version++
            }, laneColor(max(0, BreakPatterns.lane(tk))), 10f)
        }
        val y = 268f
        val nSl = if (Breaker.kitMode) 32 else max(1, Breaker.slices)
        // SLICE: which slice of the break plays on this step (drag to pick, tap = this spot's own)
        W.knob(g, bot, 58f, y + 40f, 24f, "SLICE", if (st.tok == '#') "${st.pos + 1}" else "-", { if (st.tok == '#') st.pos / (nSl - 1f).coerceAtLeast(1f) else 0f },
            { st.tok = '#'; st.pos = (it * (nSl - 1)).roundToInt(); Breaker.version++ }, { st.tok = '#'; st.pos = sel % nSl; Breaker.version++ })
        W.knob(g, bot, 150f, y + 40f, 24f, "PITCH", "%+d".format(st.pitch), { (st.pitch + 12) / 24f },
            { st.pitch = (it * 24 - 12).roundToInt(); Breaker.version++ }, { st.pitch = 0; Breaker.version++ })
        W.knob(g, bot, 242f, y + 40f, 24f, "GATE", "${(st.gate * 100).roundToInt()}%", { st.gate },
            { st.gate = it.coerceAtLeast(0.1f); Breaker.version++ }, { st.gate = 1f; Breaker.version++ })
        W.button(g, bot, 306f, y + 8f, 526f, y + 48f, "REVERSE", st.rev, { st.rev = !st.rev; Breaker.version++ })
        for (k in 1..4) {
            val l = 306f + (k - 1) * 56f
            W.button(g, bot, l, y + 56f, l + 52f, y + 96f, if (k == 1) "x1" else "x$k", st.stut == k, { st.stut = k; Breaker.version++ }, Pal.OR, 12f)
        }
        val fx = arrayOf("NO FX", "STUTTER", "REVERSE", "STRETCH", "TAPE STOP")
        val fw = (512f - 4 * 6f) / 5f
        for (i in fx.indices) {
            val l = 14f + i * (fw + 6f)
            W.button(g, bot, l, 396f, l + fw, 440f, fx[i], st.fx == i, { st.fx = i; Breaker.version++ }, Pal.OR2, 10f)
        }
        W.button(g, bot, 14f, 452f, 264f, 494f, "HEAR STEP", false, { hearStep() })
        W.button(g, bot, 276f, 452f, 526f, 494f, "COPY TO BAR 2", false, {
            if (sel < 16) { Breaker.seq[sel + 16].set(st); Breaker.version++; Thor.toast("STEP ${sel + 1} → ${sel + 17}") } else Thor.toast("PICK A STEP IN BAR 1")
        })
        g.label("tap the lanes on the top screen to place hits", 270f, 530f, 10f, Pal.DIM, Paint.Align.CENTER)
    }

    private fun hearStep() {
        val loop = player.loop ?: return
        val sps = Thor.sr * 60.0 / Thor.engine.bpm / 4.0
        var j = sel + 1
        while (j < Breaker.N && Breaker.seq[j].tok == '.') j++
        val a = (sel * sps).toInt().coerceIn(0, loop.size)
        val b = (j * sps).toInt().coerceIn(a, loop.size)
        if (b > a) Thor.engine.preview(loop.copyOfRange(a, b))
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        when (action) {
            VirtualView.DOWN -> {
                when (Common.footerHit(x, y, 5)) {
                    0 -> { openLoad(); return }
                    1 -> { togglePlay(); return }
                    2 -> { toPad(); return }
                    3 -> { toKit(); return }
                    4 -> { Modes.go(ModeId.PERFORM); return }
                }
                bot.down(x, y, id)
            }
            VirtualView.MOVE -> bot.move(y, id)
            VirtualView.UP -> bot.up(id)
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (wheel.key(code, down)) return true
        if (!down) return when (code) { KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y -> true; else -> false }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> sel = (sel + Breaker.N - 1) % Breaker.N
            KeyEvent.KEYCODE_DPAD_RIGHT -> sel = (sel + 1) % Breaker.N
            KeyEvent.KEYCODE_DPAD_UP -> Breaker.selectPattern(Breaker.genre, Breaker.patIdx + if (shift) 5 else 1)
            KeyEvent.KEYCODE_DPAD_DOWN -> Breaker.selectPattern(Breaker.genre, Breaker.patIdx - if (shift) 5 else 1)
            KeyEvent.KEYCODE_BUTTON_A -> togglePlay()
            KeyEvent.KEYCODE_BUTTON_X -> { Breaker.reroll(rnd); Thor.toast("PATTERN · ${Breaker.pattern().name}") }
            KeyEvent.KEYCODE_BUTTON_Y -> { Breaker.scatterFx(rnd); Thor.toast("FX SCATTERED") }
            KeyEvent.KEYCODE_BUTTON_R1 -> tab = (tab + if (shift) 2 else 1) % 3
            else -> return false
        }
        return true
    }
}
