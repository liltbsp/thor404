package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * PLAYLIST: an FL Studio style arrangement.
 *
 * Top screen (touch): 12 tracks on a timeline. Drag the empty grid to scroll, pinch to zoom,
 * tap a lane to drop the current brush, drag a clip to move it (also between tracks), drag its
 * right edge to resize, tap the ruler to set where playback starts. Track headers: tap the name
 * to change which mixer channel its audio goes to, M to mute.
 * Bottom screen: the brush pickers (PATTERNS, PADS, FILES) and the selected CLIP's controls.
 */
class PlaylistUI : ModeUI() {
    private val scroll = Scroller(64f, 16f, 512f)
    @Volatile var follow = true
    private var erase = false
    @Volatile var sel: Clip? = null
    private var curTrack = 0
    private var curStep = 0

    // brush: what a tap drops
    private var brushKind = Clip.PATTERN
    private var brushPattern = 0
    private var brushBank = 0
    private var brushPad = 0
    @Volatile private var brushFile: File? = null
    @Volatile private var brushSample: Sample? = null

    private val TABS = arrayOf("PATTERNS", "PADS", "FILES", "CLIP")
    private var tab = 0

    override val ownsSticks: Boolean get() = true

    // ---------------------------------------------------------------- geometry
    private val HL = 116f
    private val GL = 120f
    private val GR = 946f
    private val BAR_T = 34f
    private val BAR_B = 56f
    private val RUL_T = 60f
    private val RUL_B = 78f
    private val TT = 82f
    private val TB = 528f
    private val LANE = (TB - TT) / Playlist.TRACKS

    private val cw: Float get() = (GR - GL) / scroll.span
    private fun sx(step: Float) = GL + (step - scroll.pos) * cw
    private fun stepAt(x: Float) = scroll.pos + (x - GL) / cw
    private fun trackAt(y: Float) = ((y - TT) / LANE).toInt().coerceIn(0, Playlist.TRACKS - 1)
    private fun laneT(t: Int) = TT + t * LANE

    private fun snapRound(v: Float): Int {
        val s = Playlist.snapSteps
        return ((v / s).roundToInt() * s).coerceAtLeast(0)
    }

    private fun color(c: Clip): Int = when (c.kind) {
        Clip.PATTERN -> when (c.pattern % 4) { 0 -> Pal.OR; 1 -> Pal.BLUE; 2 -> Pal.OR2; else -> Pal.GREEN }
        Clip.PAD -> Pal.OR2
        else -> Pal.BLUE
    }

    private fun timeOf(steps: Int): String {
        val bpm = Thor.engine.bpm * if (Seq.halfTime) 0.5f else 1f
        val secs = (steps * 15f / bpm).toInt()
        return String.format("%d:%02d", secs / 60, secs % 60)
    }

    // ---------------------------------------------------------------- tick
    override fun onEnter() {
        brushPattern = Seq.current
        brushBank = Thor.bank
        brushPad = Thor.cursor
    }

    override fun tick(now: Long, dt: Float) {
        scroll.length = Playlist.end() + 64f
        if (abs(Thor.rx) > 0.15f) scroll.animateTo(scroll.pos + Thor.rx * dt * scroll.span * 1.4f)
        if (abs(Thor.ly) > 0.2f) {
            scroll.span = scroll.span * (1f + Thor.ly * dt * 1.5f)
            scroll.clampSpan()
        }
        if (Seq.playing && Playlist.active && follow && gId < 0 && !scroll.dragging) scroll.follow(Playlist.pos.toFloat(), dt)
        else scroll.tick(dt)
    }

    // ---------------------------------------------------------------- top screen
    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "PLAYLIST")
        val span = scroll.span
        val end = Playlist.end()
        // toolbar
        g.pixel("PLAYLIST", 14f, BAR_B - 2f, 28f, Pal.OR)
        chip(g, 150f, 262f, if (Playlist.active) "PLAYLIST ON" else "PLAYLIST OFF", Playlist.active)
        chip(g, 268f, 338f, if (erase) "ERASE" else "DRAW", erase, if (erase) Pal.RED else Pal.OR)
        chip(g, 344f, 424f, "SNAP ${Playlist.SNAPS[Playlist.snap]}", false)
        chip(g, 430f, 500f, "FOLLOW", follow)
        chip(g, 506f, 566f, "LOOP", Playlist.loop)
        g.label("${Playlist.clips.size} CLIPS · ${end / 16} BARS · ${timeOf(end)}", 946f, BAR_B - 6f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)

        // ruler
        g.box(GL, RUL_T, GR, RUL_B, Pal.BAR, 3f)
        g.c.save()
        g.c.clipRect(GL, RUL_T, GR, TB)
        val first = scroll.pos.toInt().coerceAtLeast(0)
        val last = (scroll.pos + span).toInt() + 1
        val barEvery = listOf(1, 2, 4, 8, 16).first { it * 16 * cw >= 34f }
        for (s in (first / 16 * 16)..last step 16) {
            val x = sx(s.toFloat())
            val bar = s / 16
            if (bar % barEvery == 0) {
                g.rect(x, RUL_T + 8f, x + 1f, RUL_B, Pal.TEXT2)
                g.label("${bar + 1}", x + 3f, RUL_T + 13f, 9.5f, Pal.TEXT2, bold = true)
            }
        }
        // play-from marker
        val px = sx(Playlist.startStep.toFloat())
        g.rect(px - 1f, RUL_T, px + 1f, RUL_B, Pal.OR)
        g.circle(px, RUL_T + 4f, 4f, Pal.OR)

        // lanes (marked as occupied so style decorations never land on the timeline)
        g.mark(GL, RUL_T, GR, TB, true)
        for (t in 0 until Playlist.TRACKS) {
            val y = laneT(t)
            g.rect(GL, y, GR, y + LANE, if (t % 2 == 0) Pal.alpha(Pal.PANEL, 200) else Pal.alpha(Pal.BAR, 200))
        }
        // grid lines
        for (s in first..last) {
            val x = sx(s.toFloat())
            when {
                s % 16 == 0 -> g.rect(x, TT, x + 1f, TB, Pal.BORDER)
                s % 4 == 0 && cw * 4f > 10f -> g.rect(x, TT, x + 1f, TB, Pal.LINE)
                cw > 9f -> g.rect(x, TT, x + 0.5f, TB, Pal.alpha(Pal.LINE, 120))
            }
        }
        // arrangement end
        val ex = sx(end.toFloat())
        g.rect(ex, RUL_T, ex + 2f, TB, Pal.alpha(Pal.OR, 160))

        // clips
        for (c in Playlist.clips) drawClip(g, c)

        // controller cursor
        val cx0 = sx(curStep.toFloat())
        g.outline(cx0, laneT(curTrack) + 1f, cx0 + Playlist.snapSteps * cw, laneT(curTrack) + LANE - 1f, Pal.TEXT, 1.5f, 3f)

        // playhead
        if (Seq.playing && Playlist.active) {
            val x = sx(Playlist.pos.toFloat())
            g.rect(x - 1f, RUL_T, x + 1f, TB, Pal.GREEN)
        }
        g.c.restore()
        if (scroll.pos > 0.05f) g.rect(GL, TT, GL + 3f, TB, Pal.OR)

        // track headers
        for (t in 0 until Playlist.TRACKS) {
            val y = laneT(t)
            val muted = Playlist.trackMute[t]
            g.box(14f, y + 1f, HL, y + LANE - 1f, if (t == curTrack) Pal.LINE else Pal.PANEL, 4f)
            g.label("T${t + 1}", 22f, y + LANE / 2f + 4f, 11f, if (muted) Pal.DIM else Pal.TEXT, bold = true)
            g.label("> ${Thor.bankName(Playlist.route[t])}", 50f, y + LANE / 2f + 4f, 9.5f, Pal.TEXT2)
            g.box(HL - 26f, y + 6f, HL - 5f, y + LANE - 6f, if (muted) Pal.RED else Pal.BG, 3f)
            g.label("M", HL - 15.5f, y + LANE / 2f + 4f, 9f, if (muted) Pal.BG else Pal.DIM, Paint.Align.CENTER, true)
        }
        g.label("TRACK", 14f, RUL_B - 4f, 9f, Pal.DIM, bold = true)

        if (Playlist.clips.isEmpty()) {
            g.box(300f, 260f, 800f, 330f, Pal.PANEL, 10f)
            g.label("EMPTY PLAYLIST", 550f, 288f, 14f, Pal.TEXT, Paint.Align.CENTER, true)
            g.label("pick a pattern, pad or file on the bottom screen, then tap a lane", 550f, 312f, 10.5f, Pal.TEXT2, Paint.Align.CENTER)
        }
    }

    private fun chip(g: Gfx, l: Float, r: Float, text: String, on: Boolean, color: Int = Pal.OR) {
        g.box(l, BAR_T + 2f, r, BAR_B - 2f, if (on) color else Pal.BAR, 9f)
        if (!on) g.outline(l, BAR_T + 2f, r, BAR_B - 2f, Pal.LINE, 1f, 9f)
        g.label(text, (l + r) / 2f, BAR_B - 8f, 9.5f, if (on) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)
    }

    private fun drawClip(g: Gfx, c: Clip) {
        val x0 = sx(c.start.toFloat())
        val x1 = sx(c.end.toFloat())
        if (x1 < GL || x0 > GR) return
        val t = laneT(c.track) + 2f
        val b = laneT(c.track) + LANE - 2f
        val col = color(c)
        val selected = c === sel
        g.box(x0 + 1f, t, x1 - 1f, b, Pal.LINE, 4f)
        g.box(x0 + 1f, t, x1 - 1f, t + 11f, col, 4f)
        if (x1 - x0 > 26f) g.label(g.fit(c.name, ((x1 - x0) / 7f).toInt().coerceAtLeast(2)), x0 + 5f, t + 9f, 8.5f, Pal.BG, bold = true)
        val it = t + 13f
        val ib = b - 2f
        if (c.kind == Clip.PATTERN) {
            val pat = Seq.patterns[c.pattern.coerceIn(0, Seq.PATTERNS - 1)]
            val l = pat.length.coerceAtLeast(1)
            // repeats
            var r = l - c.offset
            while (r < c.len) {
                val x = sx((c.start + r).toFloat())
                g.rect(x, it, x + 1f, ib, Pal.alpha(col, 120))
                r += l
            }
            if (cw > 1.2f) for (e in pat.events) {
                var s = e.step - c.offset
                while (s < c.len) {
                    if (s >= 0) {
                        val x = sx((c.start + s).toFloat())
                        val y = it + (ib - it) * (e.pad / 16f)
                        g.rect(x, y, x + maxOf(1.5f, cw * 0.6f), y + maxOf(1.5f, (ib - it) / 16f), Pal.alpha(col, (120 + 135 * e.vel).toInt()))
                    }
                    s += l
                }
            }
        } else {
            val src = Playlist.source(c)
            if (src == null) {
                g.label(if (c.kind == Clip.FILE) "LOADING / MISSING" else "EMPTY PAD", x0 + 5f, ib - 3f, 8f, Pal.DIM)
            } else {
                val s = if (c.kind == Clip.PAD) Thor.pads[c.bank][c.pad].sample else c.sample
                if (s != null) {
                    val sps = Playlist.samplesPerStep()
                    val from = (src.second + c.offset * sps).toInt()
                    val to = minOf(src.third, (src.second + (c.offset + c.len) * sps).toInt())
                    val visL = maxOf(x0 + 2f, GL)
                    val visR = minOf(x0 + 2f + (to - from) / sps.toFloat() * cw, minOf(x1 - 2f, GR))
                    if (visR > visL + 2f && to > from) {
                        val a = from + ((visL - x0 - 2f) / cw * sps).toInt()
                        val e = from + ((visR - x0 - 2f) / cw * sps).toInt()
                        Common.waveform(g, s, visL, it, visR, ib, a.coerceIn(0, s.data.size - 1), e.coerceIn(a + 1, s.data.size), col, Pal.alpha(col, 80))
                    }
                }
            }
        }
        // resize grip
        g.rect(x1 - 5f, t + 13f, x1 - 3f, b - 3f, Pal.alpha(Pal.TEXT, 140))
        if (c.mute) g.box(x0 + 1f, t, x1 - 1f, b, Pal.alpha(Pal.BG, 150), 4f)
        if (selected) g.outline(x0, t - 1f, x1, b + 1f, Pal.TEXT, 2f, 5f)
    }

    // ---------------------------------------------------------------- top touch
    private var gId = -1
    private var gResize = false
    private var gClip: Clip? = null
    private var gDownX = 0f
    private var gDownY = 0f
    private var gStart = 0
    private var gLen = 0
    private var gMoved = false

    private fun clipAt(x: Float, y: Float): Clip? {
        if (y !in TT..TB || x < GL) return null
        val t = trackAt(y)
        val s = stepAt(x)
        return Playlist.clips.lastOrNull { it.track == t && s >= it.start && s < it.end }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        val now = Common.now()
        if (action == VirtualView.DOWN) {
            if (y in BAR_T..BAR_B) {
                when {
                    x in 150f..262f -> togglePlaylist()
                    x in 268f..338f -> erase = !erase
                    x in 344f..424f -> cycleSnap()
                    x in 430f..500f -> follow = !follow
                    x in 506f..566f -> {
                        Playlist.loop = !Playlist.loop
                        Thor.toast(if (Playlist.loop) "LOOP ON" else "LOOP OFF")
                    }
                }
                return
            }
            if (y in (RUL_T - 2f)..(RUL_B + 2f) && x >= GL) {
                Playlist.startStep = Playlist.snapDown(stepAt(x).toInt().coerceAtLeast(0))
                curStep = Playlist.startStep
                Thor.toast("PLAY FROM BAR ${Playlist.startStep / 16 + 1}")
                return
            }
            if (x < HL && y in TT..TB) {
                val t = trackAt(y)
                curTrack = t
                if (x > HL - 30f) Playlist.trackMute[t] = !Playlist.trackMute[t]
                else {
                    Playlist.route[t] = (Playlist.route[t] + 1) % 10
                    Thor.toast("T${t + 1} AUDIO > CHANNEL ${Thor.bankName(Playlist.route[t])}")
                }
                return
            }
            if (y !in TT..TB) return
            val c = if (gId < 0) clipAt(x, y) else null
            if (c != null) {
                if (erase) {
                    Playlist.remove(c)
                    if (sel === c) sel = null
                    return
                }
                gId = id
                gClip = c
                sel = c
                tab = 3
                gDownX = x
                gDownY = y
                gStart = c.start
                gLen = c.len
                gMoved = false
                gResize = x > sx(c.end.toFloat()) - 16f
                curTrack = c.track
                return
            }
        }
        if (id == gId) {
            val c = gClip ?: return
            if (action == VirtualView.MOVE) {
                if (!gMoved && abs(x - gDownX) + abs(y - gDownY) > 8f) gMoved = true
                if (!gMoved) return
                val d = (x - gDownX) / cw
                if (gResize) {
                    val minLen = if (c.kind == Clip.PATTERN) 1 else 1
                    var newEnd = snapRound(gStart + gLen + d)
                    if (newEnd - c.start < minLen) newEnd = c.start + maxOf(minLen, Playlist.snapSteps)
                    var len = newEnd - c.start
                    if (c.isAudio) len = len.coerceAtMost(maxOf(1, Playlist.sourceSteps(c) - c.offset))
                    c.len = len
                } else {
                    c.start = snapRound(gStart + d)
                    c.track = trackAt(y)
                    curTrack = c.track
                }
            } else if (action == VirtualView.UP) {
                gId = -1
                gClip = null
                curStep = c.start
            }
            return
        }
        // empty grid: scroll / pinch / tap-to-place
        if (scroll.touch(x, y, action, id, GL, GR - GL, now) && !erase) {
            val tx = scroll.tapX
            val ty = scroll.tapY
            if (ty in TT..TB && tx >= GL) place(trackAt(ty), Playlist.snapDown(stepAt(tx).toInt().coerceAtLeast(0)))
        }
    }

    // ---------------------------------------------------------------- actions
    private fun brushClip(track: Int, step: Int): Clip? = when (brushKind) {
        Clip.PATTERN -> Playlist.newPatternClip(brushPattern, track, step)
        Clip.PAD -> {
            if (Thor.pads[brushBank][brushPad].isSynth) {
                Thor.toast("SYNTH PADS PLAY FROM PATTERNS")
                null
            } else if (Thor.pads[brushBank][brushPad].sample == null) {
                Thor.toast("PAD ${Thor.bankName(brushBank)}${brushPad + 1} IS EMPTY")
                null
            } else Playlist.newPadClip(brushBank, brushPad, track, step)
        }
        else -> {
            val f = brushFile
            val s = brushSample
            when {
                f == null -> { Thor.toast("PICK A FILE FIRST"); null }
                s == null -> { Thor.toast("STILL DECODING - TRY AGAIN"); null }
                else -> Playlist.newFileClip(f, s, track, step)
            }
        }
    }

    private fun place(track: Int, step: Int) {
        val c = brushClip(track, step) ?: return
        Playlist.add(c)
        sel = c
        curTrack = track
        curStep = step
        if (!Playlist.active && Playlist.clips.size == 1) Playlist.enable(true)
    }

    private fun togglePlaylist() {
        Playlist.enable(!Playlist.active)
        Thor.toast(if (Playlist.active) "PLAYLIST ON - START PLAYS THE ARRANGEMENT" else "PLAYLIST OFF")
    }

    private fun cycleSnap() {
        Playlist.snap = (Playlist.snap + 1) % Playlist.SNAPS.size
        Thor.toast("SNAP ${Playlist.SNAPS[Playlist.snap]}")
    }

    private fun playHere() {
        Playlist.enable(true)
        Playlist.startStep = sel?.start ?: curStep
        if (Seq.playing) Seq.togglePlay()
        Seq.togglePlay()
    }

    private fun deleteSel() {
        val c = sel ?: Playlist.at(curTrack, curStep) ?: return
        Playlist.remove(c)
        sel = null
        Thor.toast("CLIP REMOVED")
    }

    private fun duplicateSel() {
        val c = sel ?: return
        val d = c.copy(start = c.end)
        Playlist.add(d)
        sel = d
        curStep = d.start
        scroll.reveal(d.end.toFloat(), 4f)
    }

    private fun editSel() {
        val c = sel ?: return
        when (c.kind) {
            Clip.PATTERN -> {
                if (!Seq.playing) Seq.current = c.pattern
                Modes.go(ModeId.SEQ)
            }
            Clip.PAD -> {
                Thor.selectBank(c.bank)
                Thor.cursor = c.pad
                Modes.go(ModeId.EDIT)
            }
            else -> Thor.toast("LOAD THE FILE ONTO A PAD TO EDIT IT")
        }
    }

    // ---------------------------------------------------------------- bottom screen
    private val C_T = 54f

    override fun drawBottom(g: Gfx, now: Long) {
        val tw = (512f - 3f * 6f) / 4f
        for (k in TABS.indices) {
            val l = 14f + k * (tw + 6f)
            g.button(l, 12f, l + tw, 46f, TABS[k], k == tab, Pal.OR, 12f)
        }
        when (tab) {
            0 -> drawPatterns(g)
            1 -> drawPads(g)
            2 -> drawFiles(g)
            else -> drawClipInfo(g)
        }
        val footer = arrayOf(if (erase) "ERASE" else "DRAW", "SNAP ${Playlist.SNAPS[Playlist.snap]}", "PLAY HERE", if (Playlist.active) "ON" else "OFF", "BACK")
        Common.footer(g, footer, { k -> (k == 0 && erase) || (k == 3 && Playlist.active) }, { k -> if (k == 0 && erase) Pal.RED else Pal.OR })
    }

    private fun brushLine(): String = when (brushKind) {
        Clip.PATTERN -> "BRUSH: PATTERN ${brushPattern + 1}"
        Clip.PAD -> "BRUSH: PAD ${Thor.bankName(brushBank)}${brushPad + 1} ${Thor.pads[brushBank][brushPad].name}"
        else -> "BRUSH: " + (brushFile?.let { Storage.prettyName(it) } ?: "NO FILE") + if (brushFile != null && brushSample == null) " (DECODING)" else ""
    }

    private fun actionRow(g: Gfx, t: Float) {
        g.label(g.fit(brushLine(), 44), 14f, t + 14f, 10.5f, Pal.TEXT2, bold = true)
        g.button(14f, t + 22f, 266f, 548f, "ADD AT CURSOR", false, Pal.OR, 13f)
        g.button(274f, t + 22f, 526f, 548f, if (tab == 0) "EDIT PATTERN" else "PREVIEW", false, Pal.OR, 13f)
    }

    // PATTERNS
    private val PCW = (512f - 7f * 6f) / 8f
    private val PCH = (420f - C_T - 3f * 6f) / 4f

    private fun drawPatterns(g: Gfx) {
        for (p in 0 until Seq.PATTERNS) {
            val l = 14f + (p % 8) * (PCW + 6f)
            val t = C_T + (p / 8) * (PCH + 6f)
            val pat = Seq.patterns[p]
            val on = brushKind == Clip.PATTERN && p == brushPattern
            g.box(l, t, l + PCW, t + PCH, if (on) Pal.OR else Pal.PANEL, 8f)
            if (!on) g.outline(l, t, l + PCW, t + PCH, Pal.BORDER, 1f, 8f)
            g.pixel("${p + 1}", l + 8f, t + 28f, 26f, if (on) Pal.BG else if (pat.events.isEmpty()) Pal.DIM else Pal.TEXT)
            g.label("${(pat.length + 15) / 16}B", l + PCW - 6f, t + 16f, 9f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT, true)
            val used = Playlist.clips.any { it.kind == Clip.PATTERN && it.pattern == p }
            if (used) g.circle(l + PCW - 10f, t + PCH - 12f, 3.5f, if (on) Pal.BG else Pal.OR)
        }
        actionRow(g, 428f)
    }

    // PADS
    private val PADW = (512f - 30f) / 4f
    private val PADT = 96f
    private val PADH = (420f - PADT - 30f) / 4f

    private fun drawPads(g: Gfx) {
        val bw = (512f - 9f * 4f) / 10f
        for (b in 0 until Thor.BANKS) {
            val l = 14f + b * (bw + 4f)
            g.button(l, C_T, l + bw, C_T + 34f, Thor.bankName(b), b == brushBank, Pal.OR, 13f)
        }
        for (i in 0 until Thor.PADS) {
            val l = 14f + (i % 4) * (PADW + 10f)
            val t = PADT + (i / 4) * (PADH + 10f)
            val pad = Thor.pads[brushBank][i]
            val on = brushKind == Clip.PAD && i == brushPad
            g.box(l, t, l + PADW, t + PADH, if (on) Pal.OR else if (pad.empty) Pal.PANEL else Pal.RUB, 8f)
            g.label("${i + 1}", l + 8f, t + 18f, 11f, if (on) Pal.BG else Pal.TEXT2)
            g.label(g.fit(pad.name, 11), l + 8f, t + PADH - 10f, 11f, if (on) Pal.BG else if (pad.empty) Pal.DIM else Pal.TEXT, bold = true)
            pad.sample?.let { s ->
                val secs = (pad.end - pad.start).coerceAtLeast(0) / Thor.sr.toFloat()
                g.label(String.format("%.1fs", secs), l + PADW - 8f, t + 18f, 9f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT)
            }
        }
        actionRow(g, 428f)
    }

    // FILES
    private val SRC = arrayOf("PACKS", "RECS", "DEVICE")
    private var fileSrc = 0
    private var fileDir: File? = null
    private var files: List<File> = emptyList()
    private var fileTop = 0f
    private var fileListed = false
    private val ROW = 32f
    private val LIST_T = 120f
    private val LIST_B = 420f

    private fun roots(): List<File> = when (fileSrc) {
        0 -> listOf(Storage.packs)
        1 -> listOf(Storage.recordings)
        else -> if (Browser.hasDevicePermission()) Storage.deviceRoots().map { it.second }.filter { it.exists() } else emptyList()
    }

    private fun listFiles() {
        fileListed = true
        fileTop = 0f
        val d = fileDir
        files = if (d == null) {
            val r = roots()
            if (r.size == 1) (r[0].listFiles()?.toList() ?: emptyList()).filter { it.isDirectory || Storage.isAudio(it) } else r
        } else (d.listFiles()?.toList() ?: emptyList()).filter { (it.isDirectory && !it.name.startsWith(".")) || Storage.isAudio(it) }
        files = files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.US) }))
    }

    private fun drawFiles(g: Gfx) {
        if (!fileListed) listFiles()
        val sw = (512f - 2f * 6f) / 3f
        for (k in SRC.indices) {
            val l = 14f + k * (sw + 6f)
            g.button(l, C_T, l + sw, C_T + 30f, SRC[k], k == fileSrc, Pal.OR, 12f)
        }
        g.button(14f, 90f, 90f, 114f, "◀ UP", false, Pal.OR, 11f)
        g.label(g.fit(fileDir?.name?.uppercase(Locale.US) ?: SRC[fileSrc], 36), 100f, 107f, 11f, Pal.TEXT2, bold = true)
        g.box(14f, LIST_T, 526f, LIST_B, Pal.BG, 6f)
        g.c.save()
        g.c.clipRect(14f, LIST_T, 526f, LIST_B)
        if (fileSrc == 2 && !Browser.hasDevicePermission()) {
            g.label("TAP TO ALLOW AUDIO ACCESS", 270f, LIST_T + 40f, 12f, Pal.OR, Paint.Align.CENTER, true)
        } else if (files.isEmpty()) {
            g.label("NO AUDIO HERE", 270f, LIST_T + 40f, 12f, Pal.DIM, Paint.Align.CENTER, true)
        }
        for ((i, f) in files.withIndex()) {
            val y = LIST_T + 4f + i * ROW - fileTop
            if (y + ROW < LIST_T || y > LIST_B) continue
            val on = !f.isDirectory && f == brushFile && brushKind == Clip.FILE
            g.box(20f, y, 520f, y + ROW - 4f, if (on) Pal.OR else if (f.isDirectory) Pal.LINE else Pal.PANEL, 5f)
            g.label(g.fit(if (f.isDirectory) f.name.uppercase(Locale.US) + " >" else f.name, 46), 30f, y + 18f, 11f, if (on) Pal.BG else Pal.TEXT, bold = f.isDirectory)
        }
        g.c.restore()
        actionRow(g, 428f)
    }

    private var fileDragId = -1
    private var fileDragY = 0f
    private var fileDragMoved = false

    private fun fileTap(y: Float) {
        if (fileSrc == 2 && !Browser.hasDevicePermission()) {
            Browser.requestDevicePermission()
            return
        }
        val i = ((y - LIST_T - 4f + fileTop) / ROW).toInt()
        val f = files.getOrNull(i) ?: return
        if (f.isDirectory) {
            fileDir = f
            listFiles()
            return
        }
        brushKind = Clip.FILE
        brushFile = f
        brushSample = null
        Storage.io.execute {
            val d = Storage.decodeFile(f, Thor.sr)
            if (brushFile == f) {
                if (d == null) Thor.toast("CAN'T READ THAT FILE") else {
                    brushSample = Sample(d, Thor.sr)
                    Thor.engine.preview(d)
                }
            }
        }
    }

    // CLIP
    private val CLIP_BTNS = arrayOf("DELETE", "DUPLICATE", "MUTE", "◀ NUDGE", "NUDGE ▶", "EDIT", "LEN −", "LEN +", "▲ TRACK", "▼ TRACK", "TRIM −", "TRIM +")

    private fun drawClipInfo(g: Gfx) {
        val c = sel
        if (c == null) {
            g.box(14f, C_T, 526f, 200f, Pal.PANEL, 8f)
            g.label("NO CLIP SELECTED", 270f, C_T + 50f, 13f, Pal.TEXT, Paint.Align.CENTER, true)
            g.label("tap a clip on the top screen", 270f, C_T + 74f, 10.5f, Pal.TEXT2, Paint.Align.CENTER)
            g.label("drag it to move · drag its right edge to resize", 270f, C_T + 94f, 10.5f, Pal.TEXT2, Paint.Align.CENTER)
            return
        }
        g.box(14f, C_T, 526f, 196f, Pal.PANEL, 8f)
        g.pixel(g.fit(c.name, 14), 28f, C_T + 34f, 30f, color(c))
        val kind = when (c.kind) { Clip.PATTERN -> "PATTERN ${c.pattern + 1}"; Clip.PAD -> "PAD ${Thor.bankName(c.bank)}${c.pad + 1}"; else -> "AUDIO FILE" }
        var y = C_T + 56f
        fun row(k: String, v: String) {
            g.label(k, 28f, y, 10.5f, Pal.TEXT2)
            g.label(v, 512f, y, 10.5f, Pal.TEXT, Paint.Align.RIGHT, true)
            y += 19f
        }
        row("TYPE", kind)
        row("TRACK", "T${c.track + 1}" + if (c.isAudio) " > CHANNEL ${Thor.bankName(Playlist.route[c.track])}" else "")
        row("START", "BAR ${c.start / 16 + 1} · BEAT ${(c.start % 16) / 4 + 1} · ${timeOf(c.start)}")
        row("LENGTH", "${c.len / 16} BAR ${(c.len % 16) / 4} BEAT ${c.len % 4} ST")
        row("TRIM", if (c.offset > 0) "${c.offset} STEPS" else "-")
        val bw = (512f - 2f * 6f) / 3f
        val bh = (548f - 204f - 3f * 6f) / 4f
        for ((i, name) in CLIP_BTNS.withIndex()) {
            val l = 14f + (i % 3) * (bw + 6f)
            val t = 204f + (i / 3) * (bh + 6f)
            g.button(l, t, l + bw, t + bh, if (i == 2 && c.mute) "UNMUTE" else name, (i == 2 && c.mute), if (i == 0) Pal.RED else Pal.OR, 13f)
        }
    }

    private fun clipButton(i: Int) {
        val c = sel ?: return
        val s = Playlist.snapSteps
        when (i) {
            0 -> deleteSel()
            1 -> duplicateSel()
            2 -> c.mute = !c.mute
            3 -> c.start = (c.start - s).coerceAtLeast(0)
            4 -> c.start += s
            5 -> editSel()
            6 -> c.len = (c.len - s).coerceAtLeast(1)
            7 -> c.len = if (c.isAudio) (c.len + s).coerceAtMost(maxOf(1, Playlist.sourceSteps(c) - c.offset)) else c.len + s
            8 -> c.track = (c.track - 1).coerceAtLeast(0)
            9 -> c.track = (c.track + 1).coerceAtMost(Playlist.TRACKS - 1)
            10 -> if (c.offset > 0) {
                val d = minOf(s, c.offset)
                c.offset -= d
                c.start = (c.start - d).coerceAtLeast(0)
                c.len += d
            }
            11 -> if (c.len > s) {
                c.offset += s
                c.start += s
                c.len -= s
            }
        }
        curTrack = c.track
        curStep = c.start
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        // file list drag-scroll
        if (tab == 2 && (id == fileDragId || (action == VirtualView.DOWN && y in LIST_T..LIST_B))) {
            when (action) {
                VirtualView.DOWN -> { fileDragId = id; fileDragY = y; fileDragMoved = false }
                VirtualView.MOVE -> {
                    if (abs(y - fileDragY) > 8f) fileDragMoved = true
                    if (fileDragMoved) {
                        val max = (files.size * ROW - (LIST_B - LIST_T) + 8f).coerceAtLeast(0f)
                        fileTop = (fileTop - (y - fileDragY)).coerceIn(0f, max)
                        fileDragY = y
                    }
                }
                VirtualView.UP -> {
                    fileDragId = -1
                    if (!fileDragMoved) fileTap(y)
                }
            }
            return
        }
        if (action != VirtualView.DOWN) return
        if (y in 12f..46f) {
            val tw = (512f - 3f * 6f) / 4f
            tab = ((x - 14f) / (tw + 6f)).toInt().coerceIn(0, 3)
            return
        }
        when (Common.footerHit(x, y, 5)) {
            0 -> { erase = !erase; return }
            1 -> { cycleSnap(); return }
            2 -> { playHere(); return }
            3 -> { togglePlaylist(); return }
            4 -> { Modes.go(ModeId.PERFORM); return }
        }
        // shared action row
        if (tab in 0..2 && y in 450f..548f) {
            if (x < 270f) place(curTrack, curStep) else when (tab) {
                0 -> { if (!Seq.playing) Seq.current = brushPattern; Modes.go(ModeId.SEQ) }
                1 -> Thor.engine.trigger(brushBank, brushPad, 0.85f, false, 0)
                else -> brushSample?.let { Thor.engine.preview(it.data) }
            }
            return
        }
        when (tab) {
            0 -> if (y in C_T..420f) {
                val col = ((x - 14f) / (PCW + 6f)).toInt()
                val row = ((y - C_T) / (PCH + 6f)).toInt()
                if (col in 0..7 && row in 0..3) {
                    brushKind = Clip.PATTERN
                    brushPattern = row * 8 + col
                }
            }
            1 -> {
                if (y in C_T..(C_T + 34f)) {
                    val bw = (512f - 9f * 4f) / 10f
                    brushBank = ((x - 14f) / (bw + 4f)).toInt().coerceIn(0, Thor.BANKS - 1)
                } else if (y in PADT..420f) {
                    val col = ((x - 14f) / (PADW + 10f)).toInt()
                    val row = ((y - PADT) / (PADH + 10f)).toInt()
                    if (col in 0..3 && row in 0..3) {
                        brushKind = Clip.PAD
                        brushPad = row * 4 + col
                        Thor.engine.trigger(brushBank, brushPad, 0.85f, false, 0)
                    }
                }
            }
            2 -> {
                if (y in C_T..(C_T + 30f)) {
                    val sw = (512f - 2f * 6f) / 3f
                    fileSrc = ((x - 14f) / (sw + 6f)).toInt().coerceIn(0, 2)
                    fileDir = null
                    listFiles()
                } else if (y in 88f..116f && x < 94f) {
                    val d = fileDir
                    if (d != null) {
                        val r = roots()
                        val parent = d.parentFile
                        fileDir = when {
                            r.any { it == d } -> null
                            r.size == 1 && parent == r[0] -> null
                            else -> parent
                        }
                        listFiles()
                    }
                }
            }
            else -> if (sel != null && y >= 204f) {
                val bw = (512f - 2f * 6f) / 3f
                val bh = (548f - 204f - 3f * 6f) / 4f
                val col = ((x - 14f) / (bw + 6f)).toInt()
                val row = ((y - 204f) / (bh + 6f)).toInt()
                if (col in 0..2 && row in 0..3) clipButton(row * 3 + col)
            }
        }
    }

    // ---------------------------------------------------------------- controller
    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return code in setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y)
        val s = Playlist.snapSteps
        val c = sel
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (shift && c != null) clipButton(3) else curStep = (curStep - s).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (shift && c != null) clipButton(4) else curStep += s
            KeyEvent.KEYCODE_DPAD_UP -> if (shift && c != null) clipButton(8) else curTrack = (curTrack - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (shift && c != null) clipButton(9) else curTrack = (curTrack + 1).coerceAtMost(Playlist.TRACKS - 1)
            KeyEvent.KEYCODE_BUTTON_A -> {
                val hit = Playlist.at(curTrack, curStep)
                if (hit != null && hit !== sel) {
                    sel = hit
                    tab = 3
                } else place(curTrack, curStep)
            }
            KeyEvent.KEYCODE_BUTTON_X -> deleteSel()
            KeyEvent.KEYCODE_BUTTON_Y -> duplicateSel()
            KeyEvent.KEYCODE_BUTTON_B -> Modes.go(ModeId.PERFORM)
            else -> return false
        }
        scroll.reveal(curStep.toFloat(), 4f)
        return true
    }
}
