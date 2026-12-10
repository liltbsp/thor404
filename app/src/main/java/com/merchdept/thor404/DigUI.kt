package com.merchdept.thor404

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.view.KeyEvent
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * DIG page. Top: the record being dug, where-to-dig filters, the whole record with its 7 chops, and
 * the 4 stems. Bottom: the 7 chop pads + NEXT RECORD, play controls, keep-to-bank and SETUP.
 */
class DigUI : ModeUI() {
    private var sel = 0
    /** Pad play mode: 0 ONE-SHOT, 1 GATE (plays while held), 2 CUT (a new pad stops the others). */
    private var padMode = 1
    private val gate: Boolean get() = padMode == 1
    private val MODE_NAMES = arrayOf("ONE-SHOT", "GATE", "CUT")
    private var keepBank = 3
    var showCrate = false
    var setupOpen = false
    /** The COUNTRY / STYLE scroll wheel. */
    val wheel = WheelPicker()
    private var lastBpm = 0f
    private var bpmChangedAt = 0L
    private val held = HashMap<Int, Int>() // pointer id -> pad

    private fun regionColor(i: Int): Int = when (i) {
        0 -> Pal.OR; 1 -> Pal.OR2; 2 -> Pal.DEEP; 3 -> Pal.PALE; 4 -> Pal.TEXT2; 5 -> Pal.RED; else -> Pal.BLUE
    }

    override fun onEnter() {
        if (Discogs.token.isEmpty() && Dig.source == 0) setupOpen = true
    }

    override fun tick(now: Long, dt: Float) {
        wheel.tick(dt)
        val bpm = Thor.engine.bpm
        if (bpm != lastBpm) { lastBpm = bpm; bpmChangedAt = now }
        val l = Dig.current
        if (l != null && !Dig.busy && abs(bpm - Dig.lockedBpm) > 0.05 && now - bpmChangedAt > 600) Dig.rerender()
    }

    // ---------------------------------------------------------------- top

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "DIG")
        val l = Dig.current
        val loading = Dig.busy && Dig.step >= 0
        if (loading || showCrate) {
            if (wheel.open) wheel.close()
            if (loading) drawLoading(g, now) else drawCrateHeader(g)
            drawCrate(g)
            return
        }
        drawNow(g, l)
        drawFilters(g)
        drawWave(g, l)
        drawStems(g, l)
        wheel.draw(g)
    }

    private fun panel(g: Gfx, l: Float, t: Float, r: Float, b: Float, title: String, right: String = "") {
        g.box(l, t, r, b, Pal.PANEL, 8f)
        g.outline(l, t, r, b, Pal.LINE, 1f, 8f)
        g.label(title, l + 14f, t + 22f, 11f, Pal.OR, bold = true)
        if (right.isNotEmpty()) g.label(right, r - 14f, t + 22f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
    }

    private fun vinyl(g: Gfx, cx: Float, cy: Float, r: Float, now: Long, spin: Boolean) {
        g.circle(cx, cy, r, Pal.BLACK)
        for (k in 1..8) g.ring(cx, cy, r - k * r * 0.07f, Pal.alpha(Pal.LINE, 200), 1f)
        g.circle(cx, cy, r * 0.36f, Pal.OR)
        val a = if (spin) (now % 1800) / 1800.0 * 2 * Math.PI else 0.0
        g.line(cx + (Math.cos(a) * r * 0.42).toFloat(), cy + (Math.sin(a) * r * 0.42).toFloat(),
            cx + (Math.cos(a) * r * 0.9).toFloat(), cy + (Math.sin(a) * r * 0.9).toFloat(), Pal.alpha(Pal.TEXT2, 90), 2f)
        g.pixel("33", cx, cy + 6f, r * 0.2f, Pal.BG, Paint.Align.CENTER)
        g.circle(cx, cy, 3.5f, Pal.BG)
    }

    private fun drawNow(g: Gfx, l: Dig.Loaded?) {
        panel(g, 14f, 40f, 560f, 250f, if (l == null) "DIG" else "NOW DIGGING", if (Dig.crate.isNotEmpty()) "RECORD ${Dig.crate.size} THIS SESSION" else "")
        vinyl(g, 108f, 158f, 80f, Common.now(), Thor.engine.digPlaying != 0)
        if (l == null) {
            g.pixel("CRATE DIGGING", 206f, 100f, 36f, Pal.OR)
            val lines = if (Discogs.token.isEmpty() && Dig.source == 0) arrayOf(
                "First add your Discogs token: SETUP (bottom right).",
                "Get one free at discogs.com/settings/developers",
                "(Generate new token), then copy it and tap PASTE.")
            else arrayOf(
                "Pick where to dig on the right, then hit NEXT RECORD.",
                "A real record lands chopped onto 7 pads, split into",
                "vox, drums, bass and music, locked to your tempo.")
            for ((k, s) in lines.withIndex()) g.label(s, 206f, 130f + k * 20f, 10.5f, Pal.TEXT2)
            if (Dig.error.isNotEmpty()) g.label(g.fit(Dig.error, 80), 206f, 206f, 11f, Pal.RED, bold = true)
            g.label("Samples aren't cleared: clearing them before release is up to you.", 206f, 236f, 9f, Pal.DIM)
            return
        }
        val m = l.meta
        g.pixel(g.fit(m.title.uppercase(Locale.US), 20), 206f, 100f, 38f, Pal.OR)
        g.label(g.fit(m.artist.uppercase(Locale.US), 40), 206f, 124f, 13f, Pal.TEXT, bold = true)
        val meta = listOf(m.year.takeIf { it > 0 }?.toString(), m.country.ifEmpty { null }, m.styles.take(2).joinToString(" / ").ifEmpty { null }, m.format.ifEmpty { null })
            .filterNotNull().joinToString(" · ").uppercase(Locale.US)
        g.label(g.fit(meta, 52), 206f, 146f, 10.5f, Pal.TEXT2)
        val tempo = String.format(Locale.US, "%.1f → %.1f", l.srcBpm, Thor.engine.bpm)
        val chips = arrayOf(
            Triple("TEMPO", tempo, if (l.tempoMul == 1.0) "TAP: ½× / 2×" else "×${l.tempoMul}"),
            Triple("KEY", Dig.keyText(l), if (Dig.keyLock) "KEY LOCK ON" else "VINYL SPEED"),
            Triple("LENGTH", String.format(Locale.US, "%d:%02d", l.seconds.toInt() / 60, l.seconds.toInt() % 60), if (l.hasVox) "4 STEMS" else "3 STEMS"))
        for ((k, c) in chips.withIndex()) {
            val x = 206f + k * 116f
            g.box(x, 160f, x + 108f, 228f, Pal.BG, 8f)
            g.outline(x, 160f, x + 108f, 228f, Pal.LINE, 1f, 8f)
            g.label(c.first, x + 10f, 177f, 9f, Pal.DIM, bold = true)
            g.pixel(c.second, x + 10f, 202f, if (c.second.length < 9) 22f else 18f, Pal.TEXT)
            g.label(c.third, x + 10f, 220f, 8.5f, Pal.OR, bold = true)
        }
        g.label(g.fit("DISCOGS #${m.id}" + (if (m.via.isNotEmpty()) " · VIA ${m.via}" else "") + " · ${m.track}", 70), 206f, 244f, 8.5f, Pal.DIM)
    }

    private val FL = 652f
    private val FR = 932f

    private fun drawFilters(g: Gfx) {
        panel(g, 568f, 40f, 946f, 250f, "WHERE TO DIG")
        cycler(g, 72f, "COUNTRY", Dig.COUNTRIES[Dig.country].uppercase(Locale.US))
        cycler(g, 112f, "STYLE", Dig.STYLES[Dig.style].uppercase(Locale.US))
        // years: two handles
        val y = 160f
        g.label("YEARS", 582f, y + 12f, 9.5f, Pal.TEXT2, bold = true)
        g.box(FL, y + 4f, FR, y + 14f, Pal.BG, 5f)
        val a0 = yearX(min(Dig.yearFrom, Dig.yearTo))
        val a1 = yearX(max(Dig.yearFrom, Dig.yearTo))
        g.box(a0, y + 4f, max(a0 + 4f, a1), y + 14f, Pal.OR, 5f)
        g.circle(a0, y + 9f, 9f, Pal.TEXT)
        g.circle(a1, y + 9f, 9f, Pal.TEXT)
        g.label("${min(Dig.yearFrom, Dig.yearTo)}", a0, y + 34f, 10f, Pal.TEXT, Paint.Align.CENTER, true)
        g.label("${max(Dig.yearFrom, Dig.yearTo)}", a1, y + 34f, 10f, Pal.TEXT, Paint.Align.CENTER, true)
        // hits <> obscure
        val y2 = 214f
        g.label("HITS", 582f, y2 + 12f, 9.5f, Pal.TEXT2, bold = true)
        val sl = FL
        val sr = FR - 70f
        g.box(sl, y2 + 4f, sr, y2 + 14f, Pal.BG, 5f)
        val ox = sl + (sr - sl) * Dig.obscurity
        g.box(sl, y2 + 4f, ox, y2 + 14f, Pal.OR2, 5f)
        g.circle(ox, y2 + 9f, 9f, Pal.TEXT)
        g.label("OBSCURE", FR, y2 + 14f, 9.5f, Pal.TEXT2, Paint.Align.RIGHT, true)
    }

    private fun yearX(y: Int): Float = FL + (FR - FL) * ((y - Dig.YEAR_MIN).toFloat() / (Dig.YEAR_MAX - Dig.YEAR_MIN)).coerceIn(0f, 1f)
    private fun xYear(x: Float): Int = (Dig.YEAR_MIN + ((x - FL) / (FR - FL)).coerceIn(0f, 1f) * (Dig.YEAR_MAX - Dig.YEAR_MIN)).toInt()

    private fun cycler(g: Gfx, t: Float, label: String, value: String) {
        g.label(label, 582f, t + 20f, 9.5f, Pal.TEXT2, bold = true)
        g.box(FL, t + 2f, FR, t + 30f, Pal.BG, 8f)
        g.outline(FL, t + 2f, FR, t + 30f, Pal.LINE, 1f, 8f)
        // tap to open the scroll wheel: a little down chevron on the right
        val cx = FR - 18f; val cy = t + 16f
        g.line(cx - 6f, cy - 3f, cx, cy + 3f, Pal.OR, 2f)
        g.line(cx, cy + 3f, cx + 6f, cy - 3f, Pal.OR, 2f)
        g.label(value, (FL + FR) / 2f, t + 21f, 12f, Pal.TEXT, Paint.Align.CENTER, true)
    }

    private val WL = 30f
    private val WR = 930f
    private val WT = 292f
    private val WB = 392f

    private fun drawWave(g: Gfx, l: Dig.Loaded?) {
        panel(g, 14f, 258f, 946f, 404f, "THE WHOLE RECORD · 7 CHOPS ON THE BEAT",
            if (l != null) String.format(Locale.US, "%d:%02d", l.seconds.toInt() / 60, l.seconds.toInt() % 60) else "")
        g.box(28f, 290f, 932f, 394f, Pal.BG, 6f)
        if (l == null) {
            g.label("no record yet", 480f, 346f, 11f, Pal.DIM, Paint.Align.CENTER)
            return
        }
        val total = l.peaks.size
        val per = l.seconds * Thor.sr / total
        val mid = (WT + WB) / 2f
        val h = (WB - WT) / 2f - 4f
        val w = (WR - WL) / total
        fun xOf(sample: Int) = WL + (WR - WL) * (sample / (l.seconds * Thor.sr)).coerceIn(0f, 1f)
        for ((k, c) in l.chops.withIndex()) {
            val x0 = xOf(c.start)
            val x1 = max(x0 + 3f, xOf((c.start + c.bars * l.grid.bar).toInt()))
            g.rect(x0, WT, x1, WB, Pal.alpha(regionColor(k), if (k == sel) 90 else 50))
            g.rect(x0, WT, x1, WT + 3f, regionColor(k))
            g.box(x0 + 2f, WT + 5f, x0 + 20f, WT + 19f, regionColor(k), 3f)
            g.label("${k + 1}", x0 + 11f, WT + 16f, 10f, Pal.BG, Paint.Align.CENTER, true)
        }
        val peakMax = (l.peaks.maxOrNull() ?: 1f).coerceAtLeast(1e-4f)
        for (i in 0 until total) {
            val v = (l.peaks[i] / peakMax).coerceIn(0.03f, 1f)
            val s = (i * per).toInt()
            val inr = l.chops.indexOfFirst { s >= it.start && s < it.start + it.bars * l.grid.bar }
            g.rect(WL + i * w, mid - v * h, WL + i * w + max(1f, w - 0.6f), mid + v * h, if (inr >= 0) regionColor(inr) else Pal.alpha(Pal.DIM, 150))
        }
    }

    private fun drawStems(g: Gfx, l: Dig.Loaded?) {
        val status = when {
            l == null -> ""
            Dig.busy -> "UPDATING PADS"
            else -> "DONE"
        }
        panel(g, 14f, 412f, 946f, 526f, "STEMS · SPLIT ON THE THOR", status)
        for (k in 0 until 4) {
            val x = 28f + k * 228f
            val avail = l != null && l.stems[k] != null
            val on = Dig.stemOn[k] && avail
            val solo = avail && Dig.stemOn.withIndex().all { (i, b) -> (i == k) == b || (l?.stems?.get(i) == null && i != k) }
            g.box(x, 446f, x + 216f, 512f, Pal.BG, 8f)
            g.outline(x, 446f, x + 216f, 512f, if (solo) Pal.OR else Pal.LINE, if (solo) 1.5f else 1f, 8f)
            g.pixel(Dig.STEMS[k], x + 12f, 472f, 22f, if (on) Pal.TEXT else Pal.DIM)
            if (!avail && l != null) g.label(if (k == 0) "VOCALS OFF / MONO" else "—", x + 12f, 500f, 9f, Pal.DIM)
            else for (j in 0 until 20) {
                val lit = on && j < 14
                g.rect(x + 12f + j * 9.5f, 484f, x + 19f + j * 9.5f, 500f, if (lit) (if (j < 12) Pal.OR else Pal.RED) else Pal.LINE)
            }
            g.button(x + 146f, 452f, x + 176f, 474f, "M", avail && !Dig.stemOn[k], Pal.RED, 11f)
            g.button(x + 180f, 452f, x + 210f, 474f, "S", solo, Pal.OR, 11f)
        }
    }

    private fun drawLoading(g: Gfx, now: Long) {
        panel(g, 14f, 40f, 946f, 300f, "DIGGING...", Dig.status)
        vinyl(g, 140f, 175f, 100f, now, true)
        val p = Dig.pending
        if (p != null) {
            g.pixel(g.fit(p.title.uppercase(Locale.US), 30), 290f, 70f, 26f, Pal.OR)
            g.label(g.fit("${p.artist} · ${p.year} · ${p.country}".uppercase(Locale.US), 70), 290f, 88f, 10f, Pal.TEXT2)
        }
        val desc = arrayOf("find a record in the catalogue", "pull its audio", "vox · drums · bass · music",
            "tempo, key, 5 loops, a break, a wild card", "stretch to ${String.format(Locale.US, "%.1f", Thor.engine.bpm)} BPM, keep the key")
        for (k in 0 until 5) {
            val y = 112f + k * 34f
            val done = k < Dig.step
            val cur = k == Dig.step
            g.circle(290f, y, 11f, if (done) Pal.OR else Pal.PANEL)
            g.ring(290f, y, 11f, if (cur) Pal.OR else Pal.LINE, 1.5f)
            if (done) g.label("✓", 290f, y + 5f, 12f, Pal.BG, Paint.Align.CENTER, true)
            g.pixel(Dig.STEPS[k], 312f, y + 8f, 22f, if (done || cur) Pal.TEXT else Pal.DIM)
            g.label(desc[k], 400f, y + 5f, 10.5f, if (done || cur) Pal.TEXT2 else Pal.DIM)
        }
        val frac = ((max(0, Dig.step) + Dig.stepProgress) / 5f).coerceIn(0f, 1f)
        g.box(290f, 282f, 930f, 290f, Pal.LINE, 4f)
        g.box(290f, 282f, 290f + 640f * frac, 290f, Pal.OR, 4f)
        g.label("${(frac * 100).toInt()}%", 930f, 274f, 11f, Pal.OR, Paint.Align.RIGHT, true)
    }

    private fun drawCrateHeader(g: Gfx) {
        panel(g, 14f, 40f, 946f, 300f, "CRATE", "TAP A RECORD TO GO BACK TO IT")
        val l = Dig.current
        if (l != null) {
            vinyl(g, 140f, 175f, 100f, Common.now(), false)
            g.pixel(g.fit(l.meta.title.uppercase(Locale.US), 30), 290f, 120f, 34f, Pal.OR)
            g.label(g.fit(l.meta.artist.uppercase(Locale.US), 50), 290f, 146f, 12f, Pal.TEXT, bold = true)
            g.label("ON THE PADS NOW", 290f, 170f, 10f, Pal.TEXT2)
        } else g.label("nothing dug yet", 480f, 175f, 12f, Pal.DIM, Paint.Align.CENTER)
        g.label("The last 24 records stay on the Thor (no download to go back).", 290f, 280f, 9.5f, Pal.DIM)
    }

    private fun drawCrate(g: Gfx) {
        panel(g, 14f, 308f, 946f, 526f, "THIS SESSION'S CRATE", "${Dig.crate.size} RECORDS")
        for ((k, it) in Dig.crate.take(4).withIndex()) {
            val y = 322f + k * 48f
            val cur = Dig.current?.file == it.file
            g.box(28f, y, 932f, y + 42f, Pal.BG, 6f)
            g.outline(28f, y, 932f, y + 42f, if (cur) Pal.OR else Pal.LINE, 1f, 6f)
            g.pixel(g.fit(it.meta.title.uppercase(Locale.US), 22), 44f, y + 28f, 22f, if (cur || it.kept.isNotEmpty()) Pal.TEXT else Pal.TEXT2)
            g.label(g.fit(it.meta.artist.uppercase(Locale.US), 26), 330f, y + 26f, 11f, Pal.TEXT2, bold = true)
            g.label("${it.meta.year} ${it.meta.country}".uppercase(Locale.US), 600f, y + 26f, 11f, Pal.DIM)
            g.label(it.kept.ifEmpty { if (cur) "ON THE PADS" else "" }, 916f, y + 26f, 11f, Pal.OR, Paint.Align.RIGHT, true)
        }
    }

    // ---- top touch
    private var drag = -1 // 0 year from, 1 year to, 2 obscurity

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (wheel.touch(x, y, action)) return
        if (action == VirtualView.MOVE && drag >= 0) { dragTo(x); return }
        if (action == VirtualView.UP) { if (drag >= 0) { drag = -1; Dig.save() }; return }
        if (action != VirtualView.DOWN) return
        val loading = Dig.busy && Dig.step >= 0
        if (loading || showCrate) {
            if (y in 322f..514f) {
                val k = ((y - 322f) / 48f).toInt()
                Dig.crate.getOrNull(k)?.let { showCrate = false; Dig.reopen(it) }
            }
            return
        }
        // filters
        if (x in FL..FR && y in 72f..104f) {
            wheel.show("WHERE TO DIG · COUNTRY", Dig.COUNTRIES, Dig.country) { Dig.country = it; Dig.save() }
            return
        }
        if (x in FL..FR && y in 112f..144f) {
            wheel.show("WHERE TO DIG · STYLE", Dig.STYLES, Dig.style) { Dig.style = it; Dig.save() }
            return
        }
        if (x in (FL - 12f)..(FR + 12f) && y in 150f..200f) {
            val a0 = yearX(Dig.yearFrom); val a1 = yearX(Dig.yearTo)
            drag = if (abs(x - a0) <= abs(x - a1)) 0 else 1
            dragTo(x); return
        }
        if (x in (FL - 12f)..(FR - 50f) && y in 204f..236f) { drag = 2; dragTo(x); return }
        val l = Dig.current ?: return
        // chips
        if (y in 160f..228f) {
            when (((x - 206f) / 116f).toInt()) {
                0 -> if (x >= 206f) { l.tempoMul = when (l.tempoMul) { 1.0 -> 2.0; 2.0 -> 0.5; else -> 1.0 }; Dig.rerender() }
                1 -> { Dig.keyLock = !Dig.keyLock; Dig.rerender() }
            }
            return
        }
        // waveform: tap a chop to play it
        if (y in WT..WB) {
            val s = ((x - WL) / (WR - WL) * l.seconds * Thor.sr).toInt()
            val k = l.chops.indexOfFirst { s >= it.start && s < it.start + it.bars * l.grid.bar }
            if (k >= 0) { sel = k; playPad(k, false) }
            return
        }
        // stems
        if (y in 446f..512f) {
            val k = ((x - 28f) / 228f).toInt().coerceIn(0, 3)
            if (l.stems[k] == null) return
            val bx = x - (28f + k * 228f)
            if (bx in 176f..216f) solo(k) else Dig.stemOn[k] = !Dig.stemOn[k]
            Dig.rerender()
        }
    }

    private fun dragTo(x: Float) {
        when (drag) {
            0 -> Dig.yearFrom = xYear(x)
            1 -> Dig.yearTo = xYear(x)
            2 -> Dig.obscurity = ((x - FL) / (FR - 70f - FL)).coerceIn(0f, 1f)
        }
    }

    private fun solo(k: Int) {
        val l = Dig.current ?: return
        val already = (0 until 4).all { Dig.stemOn[it] == (it == k) || l.stems[it] == null }
        for (i in 0 until 4) Dig.stemOn[i] = if (already) true else i == k
    }

    // ---------------------------------------------------------------- bottom

    private val PW = (512f - 3 * 10f) / 4f
    private val PH = 160f

    override fun drawBottom(g: Gfx, now: Long) {
        if (setupOpen) return drawSetup(g)
        val l = Dig.current
        val playing = Thor.engine.digPlaying
        for (i in 0 until 8) {
            val c = i % 4
            val r = i / 4
            val left = 14f + c * (PW + 10f)
            val t = 14f + r * (PH + 10f)
            if (i == 7) {
                val busy = Dig.busy && Dig.step >= 0
                g.box(left, t, left + PW, t + PH, if (busy) Pal.PANEL else Pal.OR, 12f)
                if (busy) {
                    g.pixel("DIGGING", left + PW / 2f, t + 70f, 26f, Pal.OR, Paint.Align.CENTER)
                    g.label("TAP TO STOP", left + PW / 2f, t + 96f, 10f, Pal.TEXT2, Paint.Align.CENTER, true)
                } else {
                    g.pixel("NEXT", left + PW / 2f, t + 66f, 30f, Pal.BG, Paint.Align.CENTER)
                    g.pixel("RECORD", left + PW / 2f, t + 94f, 30f, Pal.BG, Paint.Align.CENTER)
                    g.label(">>", left + PW / 2f, t + 130f, 18f, Pal.BG, Paint.Align.CENTER, true)
                }
                continue
            }
            val col = regionColor(i)
            val on = (playing shr i) and 1 == 1
            g.box(left, t, left + PW, t + PH, if (on) Pal.alpha(col, 70) else Pal.RUB_D, 12f)
            g.outline(left, t, left + PW, t + PH, if (i == sel) col else Pal.LINE, if (i == sel) 2f else 1f, 12f)
            g.box(left, t, left + PW, t + 6f, col, 3f)
            g.pixel("${i + 1}", left + 12f, t + 30f, 22f, col)
            val chop = l?.chops?.getOrNull(i)
            g.label(chop?.label ?: "", left + PW - 10f, t + 26f, 9.5f, Pal.TEXT2, Paint.Align.RIGHT, true)
            val d = l?.pads?.getOrNull(i)
            if (d != null) {
                val mid = t + 86f
                val n = 28
                val step = max(1, d.size / n)
                for (k in 0 until n) {
                    var m = 0f
                    val s0 = k * step
                    for (j in s0 until min(d.size, s0 + step) step 16) m = max(m, abs(d[j]))
                    val v = (m * 1.4f).coerceIn(0.03f, 1f)
                    val x = left + 10f + k * ((PW - 20f) / n)
                    g.rect(x, mid - v * 26f, x + 2.2f, mid + v * 26f, col)
                }
                g.label(chop?.barsText() + if (chop?.reverse == true) " REV" else "", left + 12f, t + PH - 14f, 10.5f, Pal.TEXT, bold = true)
            } else g.label("—", left + PW / 2f, t + 92f, 14f, Pal.DIM, Paint.Align.CENTER)
        }
        // play row
        val labels = arrayOf(MODE_NAMES[padMode], "KEY LOCK", "PITCH -", "PITCH +", "½× / 2×", "REROLL ${sel + 1}")
        val bw = (512f - 5 * 6f) / 6f
        for (k in 0 until 6) {
            val on = (k == 0 && padMode != 0) || (k == 1 && Dig.keyLock)
            g.button(14f + k * (bw + 6f), 356f, 14f + k * (bw + 6f) + bw, 396f, labels[k], on, if (k == 0 && padMode == 2) Pal.RED else Pal.OR, 10f)
        }
        if (Dig.semis != 0) g.label("PITCH ${if (Dig.semis > 0) "+" else ""}${Dig.semis}", 526f, 350f, 9.5f, Pal.OR, Paint.Align.RIGHT, true)
        // keep
        g.box(14f, 408f, 526f, 548f, Pal.PANEL, 8f)
        g.outline(14f, 408f, 526f, 548f, Pal.LINE, 1f, 8f)
        g.label("KEEP THIS RECORD", 28f, 432f, 11f, Pal.OR, bold = true)
        g.label("Chops land on pads 1-7, stems on 9-12 of the bank you pick.", 28f, 456f, 9.5f, Pal.TEXT2)
        g.label("They stay locked to the project tempo.", 28f, 474f, 9.5f, Pal.TEXT2)
        for (k in 0 until Thor.BANKS) {
            val cx = 40f + k * 49f
            val used = Thor.pads[k].any { !it.empty }
            val on = k == keepBank
            g.box(cx - 18f, 494f, cx + 18f, 530f, if (on) Pal.OR else Pal.PANEL, 8f)
            g.outline(cx - 18f, 494f, cx + 18f, 530f, Pal.LINE, 1f, 8f)
            g.label(Thor.bankName(k), cx, 518f, 16f, if (on) Pal.BG else if (used) Pal.DIM else Pal.TEXT, Paint.Align.CENTER, true)
        }
        Common.footer(g, arrayOf("NEXT", "KEEP > ${Thor.bankName(keepBank)}", "WAV OUT", if (showCrate) "PADS" else "CRATE", "SETUP"),
            { k -> (k == 1 && l != null) || (k == 3 && showCrate) })
    }

    private fun drawSetup(g: Gfx) {
        g.box(14f, 14f, 526f, 548f, Pal.PANEL, 10f)
        g.outline(14f, 14f, 526f, 548f, Pal.LINE, 1f, 10f)
        g.pixel("DIG SETUP", 28f, 50f, 32f, Pal.OR)
        g.label("DISCOGS", 28f, 86f, 11f, Pal.OR, bold = true)
        val tokenText = when {
            Dig.source == 1 -> "not needed for MY FILES"
            Discogs.token.isEmpty() -> "no token yet"
            Dig.account.isNotEmpty() -> "signed in as ${Dig.account}"
            else -> "token saved (checking...)"
        }
        g.label(tokenText, 28f, 106f, 11f, if (Discogs.token.isEmpty()) Pal.RED else Pal.TEXT)
        g.label("1. On discogs.com sign in, open Settings > Developers", 28f, 130f, 9.5f, Pal.TEXT2)
        g.label("   (discogs.com/settings/developers)", 28f, 146f, 9.5f, Pal.TEXT2)
        g.label("2. Generate new token, copy it, then tap PASTE TOKEN.", 28f, 162f, 9.5f, Pal.TEXT2)
        g.button(28f, 174f, 268f, 214f, "PASTE TOKEN", false, Pal.OR, 13f)
        g.button(276f, 174f, 512f, 214f, "FORGET TOKEN", false, Pal.RED, 13f)
        g.label("DIG FROM", 28f, 236f, 11f, Pal.OR, bold = true)
        for (k in 0..1) g.button(120f + k * 196f, 222f, 308f + k * 196f, 246f, Dig.SOURCES[k], Dig.source == k, Pal.OR, 11f)
        g.label("VOCALS", 28f, 268f, 11f, Pal.OR, bold = true)
        val sw = (484f - 2 * 6f) / 3f
        for (k in 0..2) {
            val l = 28f + k * (sw + 6f)
            g.button(l, 276f, l + sw, 306f, VocalSep.MODES[k], Dig.sepMode == k, Pal.OR, 13f)
        }
        val modeText = arrayOf(
            "Off: 3 stems (drums, bass, music). Fastest.",
            "Quick: seconds. Uses the stereo picture; can't do mono records.",
            "HQ: AI model, 1-3 minutes a record. Cleanest, works on mono.")
        g.label(modeText[Dig.sepMode], 28f, 324f, 9.5f, Pal.TEXT2)
        val mp = Dig.modelProgress
        when {
            mp >= 0f -> {
                g.label("DOWNLOADING HQ MODEL ${(mp * 100).toInt()}%", 28f, 352f, 10f, Pal.OR, bold = true)
                g.box(28f, 362f, 512f, 370f, Pal.LINE, 4f)
                g.box(28f, 362f, 28f + 484f * mp, 370f, Pal.OR, 4f)
            }
            VocalSep.hasModel() -> g.label("HQ model installed (67 MB).", 28f, 352f, 10f, Pal.TEXT)
            else -> {
                g.label("HQ needs a one-time 67 MB model download.", 28f, 352f, 10f, Pal.TEXT)
                g.button(28f, 364f, 268f, 400f, "GET HQ MODEL", false, Pal.OR, 12f)
            }
        }
        g.label("Records come from Discogs. Audio: the YouTube video on", 28f, 440f, 9.5f, Pal.DIM)
        g.label("each one, else archive.org, else a 30 s iTunes / Deezer", 28f, 456f, 9.5f, Pal.DIM)
        g.label("preview. Nothing is cleared: that's up to you.", 28f, 472f, 9.5f, Pal.DIM)
        Common.footer(g, arrayOf("DONE"), { true })
    }

    private fun playPad(i: Int, loop: Boolean) {
        val d = Dig.current?.pads?.getOrNull(i) ?: return
        sel = i
        if (padMode == 2) Thor.engine.digStopAll()   // CUT: the new pad cuts the others off
        Thor.engine.digPlay(i, d, loop)
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (setupOpen) { if (action == VirtualView.DOWN) touchSetup(x, y); return }
        if (action == VirtualView.UP) {
            held.remove(id)?.let { if (gate) Thor.engine.digStop(it) }
            return
        }
        if (action != VirtualView.DOWN) return
        if (y in 14f..344f) {
            val c = ((x - 14f) / (PW + 10f)).toInt().coerceIn(0, 3)
            val r = ((y - 14f) / (PH + 10f)).toInt().coerceIn(0, 1)
            val i = r * 4 + c
            if (i == 7) { if (Dig.busy && Dig.step >= 0) Dig.stop() else { showCrate = false; Dig.next() }; return }
            if (Dig.current == null) return
            if (!gate && (Thor.engine.digPlaying shr i) and 1 == 1) { Thor.engine.digStop(i); return }
            playPad(i, true)
            held[id] = i
            return
        }
        if (y in 356f..396f) {
            val bw = (512f - 5 * 6f) / 6f
            when (((x - 14f) / (bw + 6f)).toInt()) {
                0 -> { padMode = (padMode + 1) % 3; Thor.engine.digStopAll(); Thor.toast("PADS: ${MODE_NAMES[padMode]}") }
                5 -> Dig.reroll(sel)
                1 -> { Dig.keyLock = !Dig.keyLock; Dig.rerender() }
                2 -> { Dig.semis = (Dig.semis - 1).coerceAtLeast(-12); Dig.rerender() }
                3 -> { Dig.semis = (Dig.semis + 1).coerceAtMost(12); Dig.rerender() }
                4 -> Dig.current?.let { it.tempoMul = when (it.tempoMul) { 1.0 -> 2.0; 2.0 -> 0.5; else -> 1.0 }; Dig.rerender() }
            }
            return
        }
        if (y in 494f..530f) { keepBank = ((x - 22f) / 49f).toInt().coerceIn(0, Thor.BANKS - 1); return }
        when (Common.footerHit(x, y, 5)) {
            0 -> { showCrate = false; Dig.next() }
            1 -> Dig.keep(keepBank)
            2 -> Dig.exportWav()
            3 -> showCrate = !showCrate
            4 -> setupOpen = true
        }
    }

    private fun touchSetup(x: Float, y: Float) {
        if (Common.footerHit(x, y, 1) == 0) { setupOpen = false; return }
        if (y in 174f..214f) {
            if (x < 272f) pasteToken() else { Discogs.token = ""; Dig.account = ""; Dig.save(); Thor.toast("DISCOGS TOKEN FORGOTTEN") }
            return
        }
        if (y in 220f..248f && x >= 120f) {
            Dig.source = if (x < 312f) 0 else 1
            Dig.save()
            return
        }
        if (y in 274f..308f) {
            val sw = (484f - 2 * 6f) / 3f
            val k = ((x - 28f) / (sw + 6f)).toInt().coerceIn(0, 2)
            if (k == VocalSep.HQ && !VocalSep.hasModel()) { Thor.toast("GET THE HQ MODEL FIRST") ; return }
            Dig.sepMode = k
            Dig.save()
            return
        }
        if (y in 364f..400f && x < 272f && !VocalSep.hasModel()) Dig.downloadModel()
    }

    private fun pasteToken() {
        val t = try {
            val cm = Storage.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(Storage.appContext)?.toString() ?: ""
        } catch (e: Exception) { "" }
        if (t.isBlank()) { Thor.toast("CLIPBOARD IS EMPTY · COPY THE TOKEN FIRST"); return }
        Dig.setToken(t)
    }

    // ---------------------------------------------------------------- buttons

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (wheel.key(code, down)) return true
        if (setupOpen) {
            if (down && (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BUTTON_A)) setupOpen = false
            return code != KeyEvent.KEYCODE_BUTTON_START
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) sel = (sel + 6) % 7
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) sel = (sel + 1) % 7
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { Dig.semis = (Dig.semis + 1).coerceAtMost(12); Dig.rerender() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { Dig.semis = (Dig.semis - 1).coerceAtLeast(-12); Dig.rerender() }
            KeyEvent.KEYCODE_BUTTON_A -> if (down) playPad(sel, true) else if (gate) Thor.engine.digStop(sel)
            KeyEvent.KEYCODE_BUTTON_X -> if (down) { if (shift) Dig.reroll(sel) else { showCrate = false; Dig.next() } }
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) Dig.keep(keepBank)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) showCrate = !showCrate
            else -> return false
        }
        return true
    }
}
