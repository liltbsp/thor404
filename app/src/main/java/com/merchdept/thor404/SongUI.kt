package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs

/**
 * Pattern sequencer: chain patterns into a song on a smooth-scrolling timeline.
 *
 * Top screen: the arrangement (drag to scroll, pinch to zoom, tap a part to select it,
 * tap the + block to add), with a playhead that follows the song. Below it, a close-up
 * of the selected part.
 * Bottom screen: all 32 patterns as a palette (the "brush"), and the edit buttons.
 */
class SongUI : ModeUI() {
    private val scroll = Scroller(16f, 4f, 96f)
    @Volatile var follow = true
    private var brush = 0
    private var clearArmed = 0L
    private val brushRep = Common.Repeater()

    private val TL = 14f
    private val TR = 946f
    private val HDR_T = 34f
    private val HDR_B = 56f
    private val RUL_T = 62f
    private val TRK_T = 82f
    private val TRK_B = 236f
    private val LOW_T = 248f

    private val footer = arrayOf("SONG", "FOLLOW", "EDIT PTN", "PLAY HERE", "BACK")

    override val ownsSticks: Boolean get() = true

    override fun onEnter() {
        brush = Seq.current
        if (Seq.songCursor >= Seq.song.size) Seq.songCursor = (Seq.song.size - 1).coerceAtLeast(0)
    }

    private fun effBpm(): Float = Thor.engine.bpm * if (Seq.halfTime) 0.5f else 1f

    private fun timeOf(bars: Float): String {
        val secs = (bars * 4f * 60f / effBpm()).toInt()
        return String.format("%d:%02d", secs / 60, secs % 60)
    }

    private fun color(p: Int): Int = when (p % 4) {
        0 -> Pal.OR
        1 -> Pal.BLUE
        2 -> Pal.OR2
        else -> Pal.GREEN
    }

    override fun tick(now: Long, dt: Float) {
        val starts = Seq.songStarts()
        scroll.length = starts.last() + 2f
        if (abs(Thor.rx) > 0.15f) scroll.animateTo(scroll.pos + Thor.rx * dt * scroll.span * 1.4f)
        if (abs(Thor.ly) > 0.2f) {
            scroll.span = (scroll.span * (1f + Thor.ly * dt * 1.5f))
            scroll.clampSpan()
        }
        val b = brushRep.step(-Thor.lx, now)
        if (b != 0) brush = (brush - b + Seq.PATTERNS) % Seq.PATTERNS
        val playing = Seq.playing && Seq.songMode && Seq.song.isNotEmpty()
        if (playing && follow && !scroll.dragging) {
            val i = Seq.songIndex.coerceIn(0, Seq.song.size - 1)
            scroll.follow(starts[i] + (Seq.stepPos / 16.0).toFloat(), dt)
        } else scroll.tick(dt)
    }

    // ---- Top screen

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "PATTERN SEQ")
        val song = Seq.song
        val starts = Seq.songStarts()
        val total = starts.last()
        scroll.length = total + 2f
        val span = scroll.span
        val bw = (TR - TL) / span
        fun bx(bar: Float) = TL + (bar - scroll.pos) * bw

        // Header
        g.pixel("PATTERN SEQ", TL, HDR_B - 2f, 30f, Pal.OR)
        chip(g, 220f, 330f, if (Seq.songMode) "SONG ON" else "SONG OFF", Seq.songMode)
        chip(g, 338f, 420f, "FOLLOW", follow)
        chip(g, 428f, 510f, if (Seq.halfTime) "HALF TIME" else "FULL TIME", Seq.halfTime)
        g.label("${song.size} PARTS · $total BARS · ${timeOf(total.toFloat())}", TR, HDR_B - 6f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)

        // Ruler
        val step = listOf(1, 2, 4, 8, 16, 32).first { it * bw >= 34f }
        g.box(TL, RUL_T, TR, RUL_T + 16f, Pal.BAR, 3f)
        g.c.save()
        g.c.clipRect(TL, RUL_T, TR, TRK_B)
        val first = scroll.pos.toInt().coerceAtLeast(0)
        val last = (scroll.pos + span).toInt() + 1
        for (bar in first..last) {
            val x = bx(bar.toFloat())
            if (bar % step == 0) {
                g.rect(x, RUL_T + 8f, x + 1f, RUL_T + 16f, Pal.TEXT2)
                g.label("${bar + 1}", x + 3f, RUL_T + 12f, 9.5f, Pal.TEXT2, bold = true)
                if (bw * step > 70f) g.label(timeOf(bar.toFloat()), x + 3f + 26f, RUL_T + 12f, 8.5f, Pal.DIM)
            } else g.rect(x, RUL_T + 12f, x + 1f, RUL_T + 16f, Pal.LINE)
        }

        // Track
        g.box(TL, TRK_T, TR, TRK_B, Pal.BG, 4f)
        val curPlay = if (Seq.playing && Seq.songMode && song.isNotEmpty()) Seq.songIndex.coerceIn(0, song.size - 1) else -1
        for (i in song.indices) {
            val x0 = bx(starts[i].toFloat())
            val x1 = bx(starts[i + 1].toFloat())
            if (x1 < TL || x0 > TR) continue
            part(g, song[i], x0 + 1.5f, TRK_T + 4f, x1 - 1.5f, TRK_B - 4f, i == Seq.songCursor, i == curPlay, now)
        }
        // + block to add at the end
        run {
            val x0 = bx(total.toFloat()) + 2f
            val x1 = bx(total + 2f) - 2f
            if (x1 > TL && x0 < TR) {
                g.outline(x0, TRK_T + 4f, x1, TRK_B - 4f, Pal.alpha(Pal.OR, 140), 1.5f, 8f)
                g.label("+", (x0 + x1) / 2f, (TRK_T + TRK_B) / 2f + 6f, 28f, Pal.alpha(Pal.OR, 180), Paint.Align.CENTER, true)
                g.label("ADD P${brush + 1}", (x0 + x1) / 2f, TRK_B - 18f, 9.5f, Pal.alpha(Pal.OR, 180), Paint.Align.CENTER, true)
            }
        }
        // playhead
        if (curPlay >= 0) {
            val px = bx(starts[curPlay] + (Seq.stepPos / 16.0).toFloat())
            g.rect(px - 1f, RUL_T, px + 1f, TRK_B, Pal.GREEN)
            g.circle(px, RUL_T + 2f, 4f, Pal.GREEN)
        }
        g.c.restore()
        if (scroll.pos > 0.02f) g.rect(TL, TRK_T, TL + 3f, TRK_B, Pal.OR)
        if (scroll.pos < scroll.maxPos - 0.02f) g.rect(TR - 3f, TRK_T, TR, TRK_B, Pal.OR)

        if (song.isEmpty()) {
            g.label("EMPTY SONG", (TL + TR) / 2f, (TRK_T + TRK_B) / 2f - 6f, 16f, Pal.TEXT2, Paint.Align.CENTER, true)
            g.label("pick a pattern on the pads below and tap ADD (or the + block)", (TL + TR) / 2f, (TRK_T + TRK_B) / 2f + 16f, 11f, Pal.DIM, Paint.Align.CENTER)
        }

        lower(g, starts)
    }

    private fun chip(g: Gfx, l: Float, r: Float, text: String, on: Boolean) {
        g.box(l, HDR_T + 2f, r, HDR_B - 2f, if (on) Pal.OR else Pal.BAR, 9f)
        if (!on) g.outline(l, HDR_T + 2f, r, HDR_B - 2f, Pal.LINE, 1f, 9f)
        g.label(text, (l + r) / 2f, HDR_B - 8f, 9.5f, if (on) Pal.BG else Pal.TEXT2, Paint.Align.CENTER, true)
    }

    /** One part on the timeline: a clip with a mini preview of its pattern. */
    private fun part(g: Gfx, ptn: Int, l: Float, t: Float, r: Float, b: Float, sel: Boolean, playing: Boolean, now: Long) {
        val col = color(ptn)
        val pat = Seq.patterns[ptn]
        g.box(l, t, r, b, Pal.alpha(col, if (playing) 90 else 55), 8f)
        g.box(l, t, r, t + 20f, col, 8f)
        g.rect(l, t + 12f, r, t + 20f, col)
        if (r - l > 30f) g.pixel("P${ptn + 1}", l + 6f, t + 17f, 20f, Pal.BG)
        if (r - l > 90f) g.label("${(pat.length + 15) / 16} BAR", r - 6f, t + 15f, 9f, Pal.BG, Paint.Align.RIGHT, true)
        // mini preview: one dot row per pad
        val pt = t + 26f
        val pb = b - 6f
        val rowH = (pb - pt) / 16f
        val len = pat.length.coerceAtLeast(1)
        for (e in pat.events) {
            if (e.step >= len) continue
            val x = l + 3f + (r - l - 6f) * e.step / len
            val y = pt + e.pad * rowH
            g.rect(x, y, x + 2f.coerceAtLeast((r - l) / len * 0.6f), y + rowH - 0.5f, Pal.alpha(Pal.TEXT, (110 + 140 * e.vel).toInt()))
        }
        if (playing) {
            val pulse = ((now / 250) % 2 == 0L)
            g.outline(l, t, r, b, if (pulse) Pal.GREEN else Pal.alpha(Pal.GREEN, 150), 2f, 8f)
        }
        if (sel) g.outline(l - 1.5f, t - 1.5f, r + 1.5f, b + 1.5f, Pal.TEXT, 2.5f, 9f)
    }

    /** Close-up of the selected part and its details. */
    private fun lower(g: Gfx, starts: IntArray) {
        val song = Seq.song
        val i = Seq.songCursor
        g.box(TL, LOW_T, 640f, 526f, Pal.PANEL, 6f)
        g.outline(TL, LOW_T, 640f, 526f, Pal.LINE, 1f, 6f)
        g.box(652f, LOW_T, TR, 526f, Pal.PANEL, 6f)
        g.outline(652f, LOW_T, TR, 526f, Pal.LINE, 1f, 6f)
        if (i !in song.indices) {
            g.label("NO PART SELECTED", 327f, 390f, 13f, Pal.DIM, Paint.Align.CENTER, true)
            hints(g, 0)
            return
        }
        val ptn = song[i]
        val pat = Seq.patterns[ptn]
        val len = pat.length.coerceAtLeast(1)
        g.label("PART ${i + 1} · PATTERN ${ptn + 1}", TL + 12f, LOW_T + 22f, 12f, color(ptn), bold = true)
        // close-up grid
        val l = TL + 12f
        val r = 628f
        val t = LOW_T + 34f
        val b = 514f
        val rowH = (b - t) / 16f
        for (k in 0 until len) if (k % 4 == 0) {
            val x = l + (r - l) * k / len
            g.rect(x, t, x + 1f, b, if (k % 16 == 0) Pal.BORDER else Pal.LINE)
        }
        for (e in pat.events) {
            if (e.step >= len) continue
            val x = l + (r - l) * e.step / len
            val y = t + e.pad * rowH
            val w = ((r - l) / len).coerceAtLeast(2f)
            val c = if (e.bank % 2 == 0) Pal.OR else Pal.BLUE
            g.box(x + 0.5f, y + 0.5f, x + w - 0.5f, y + rowH - 0.5f, Pal.alpha(c, (90 + 165 * e.vel).toInt()), 1.5f)
        }
        if (Seq.playing && Seq.songMode && Seq.songIndex == i) {
            val px = l + (r - l) * (Seq.stepPos / len).toFloat()
            g.rect(px - 1f, t, px + 1f, b, Pal.GREEN)
        }
        if (pat.events.isEmpty()) g.label("pattern ${ptn + 1} is empty · EDIT PTN to fill it", 327f, 390f, 11f, Pal.DIM, Paint.Align.CENTER)
        // details
        var y = LOW_T + 26f
        fun row(k: String, v: String) {
            g.label(k, 664f, y, 10.5f, Pal.TEXT2)
            g.label(v, TR - 12f, y, 10.5f, Pal.TEXT, Paint.Align.RIGHT, true)
            y += 19f
        }
        val banks = pat.events.map { it.bank }.distinct().sorted().joinToString(" ") { Thor.bankName(it) }
        row("PART", "${i + 1} of ${song.size}")
        row("PATTERN", "${ptn + 1}")
        row("LENGTH", "${(len + 15) / 16} BAR" + if (len > 16) "S" else "")
        row("STARTS", "BAR ${starts[i] + 1} · ${timeOf(starts[i].toFloat())}")
        row("EVENTS", "${pat.events.size}")
        row("BANKS", banks.ifEmpty { "-" })
        hints(g, y.toInt())
    }

    private fun hints(g: Gfx, @Suppress("UNUSED_PARAMETER") y: Int) {
        g.label("D-PAD ◀▶ part · ▲▼ brush", 664f, 452f, 9.5f, Pal.DIM)
        g.label("A add after · Y insert · X delete", 664f, 468f, 9.5f, Pal.DIM)
        g.label("SHIFT+◀▶ move part · R-STICK scroll", 664f, 484f, 9.5f, Pal.DIM)
        g.label("L-STICK ▲▼ zoom · ◀▶ brush", 664f, 500f, 9.5f, Pal.DIM)
        g.label("SHIFT+X back to the step sequencer", 664f, 516f, 9.5f, Pal.DIM)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.DOWN && y in HDR_T..HDR_B) {
            when {
                x in 220f..330f -> toggleSong()
                x in 338f..420f -> toggleFollow()
                x in 428f..510f -> {
                    Seq.halfTime = !Seq.halfTime
                    Thor.toast(if (Seq.halfTime) "HALF TIME" else "FULL TIME")
                }
            }
            return
        }
        if (action == VirtualView.DOWN && (y !in RUL_T..TRK_B)) return
        if (scroll.touch(x, y, action, id, TL, TR - TL, Common.now())) {
            val bar = scroll.pos + (scroll.tapX - TL) / ((TR - TL) / scroll.span)
            val starts = Seq.songStarts()
            val i = (0 until Seq.song.size).firstOrNull { bar >= starts[it] && bar < starts[it + 1] }
            when {
                i != null -> Seq.songCursor = i
                bar >= starts.last() && bar < starts.last() + 2f -> add(Seq.song.size)
            }
        }
    }

    // ---- Bottom screen

    private val PAL_T = 56f
    private val PAL_B = 336f
    private val CW = (512f - 7f * 6f) / 8f
    private val CH = (PAL_B - PAL_T - 3f * 6f) / 4f

    override fun drawBottom(g: Gfx, now: Long) {
        g.pixel("PATTERNS", 14f, 42f, 26f, Pal.OR)
        val bp = Seq.patterns[brush]
        g.label("BRUSH P${brush + 1} · ${(bp.length + 15) / 16} BAR · ${bp.events.size} HITS", 526f, 38f, 11f, Pal.TEXT2, Paint.Align.RIGHT, true)
        val used = Seq.song.toSet()
        for (p in 0 until Seq.PATTERNS) {
            val l = 14f + (p % 8) * (CW + 6f)
            val t = PAL_T + (p / 8) * (CH + 6f)
            val pat = Seq.patterns[p]
            val on = p == brush
            val col = color(p)
            g.box(l, t, l + CW, t + CH, if (on) col else Pal.PANEL, 8f)
            g.outline(l, t, l + CW, t + CH, if (p == Seq.current) Pal.OR2 else if (on) col else Pal.BORDER, if (p == Seq.current) 2f else 1f, 8f)
            g.pixel("${p + 1}", l + 8f, t + 26f, 24f, if (on) Pal.BG else if (pat.events.isEmpty()) Pal.DIM else Pal.TEXT)
            g.label("${(pat.length + 15) / 16}B", l + CW - 6f, t + 16f, 9f, if (on) Pal.BG else Pal.DIM, Paint.Align.RIGHT, true)
            // density bar
            val d = (pat.events.size / 32f).coerceIn(0f, 1f)
            g.box(l + 6f, t + CH - 10f, l + CW - 6f, t + CH - 6f, if (on) Pal.alpha(Pal.BG, 90) else Pal.LINE, 2f)
            if (d > 0f) g.box(l + 6f, t + CH - 10f, l + 6f + (CW - 12f) * d, t + CH - 6f, if (on) Pal.BG else col, 2f)
            if (p in used) g.circle(l + CW - 9f, t + CH - 20f, 3f, if (on) Pal.BG else col)
        }
        val r1 = arrayOf("ADD", "INSERT", "REPLACE")
        btnRow(g, 346f, 410f, r1, { false }, 17f)
        val r2 = arrayOf("◀ MOVE", "MOVE ▶", "DUP", "DELETE")
        btnRow(g, 418f, 482f, r2, { false }, 14f)
        val armed = System.currentTimeMillis() - clearArmed < 2500
        btnRow(g, 490f, 548f, arrayOf("ZOOM −", "ZOOM +", if (armed) "SURE?" else "CLEAR ALL"), { k -> k == 2 && armed }, 13f)
        Common.footer(g, footer, { k -> (k == 0 && Seq.songMode) || (k == 1 && follow) })
    }

    private fun btnRow(g: Gfx, t: Float, b: Float, labels: Array<String>, on: (Int) -> Boolean, size: Float) {
        val n = labels.size
        val w = (512f - (n - 1) * 6f) / n
        for (k in 0 until n) {
            val l = 14f + k * (w + 6f)
            val red = labels[k] == "DELETE" || labels[k] == "SURE?" || labels[k] == "CLEAR ALL"
            g.button(l, t, l + w, b, labels[k], on(k), if (red) Pal.RED else Pal.OR, size)
        }
    }

    private fun rowHit(x: Float, n: Int): Int {
        val w = (512f - (n - 1) * 6f) / n
        val k = ((x - 14f) / (w + 6f)).toInt()
        return if (k in 0 until n) k else -1
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        if (y in PAL_T..PAL_B) {
            val c = ((x - 14f) / (CW + 6f)).toInt()
            val r = ((y - PAL_T) / (CH + 6f)).toInt()
            if (c in 0..7 && r in 0..3) {
                val p = r * 8 + c
                if (p == brush) {
                    // tap the brush again to hear where it sits: select its first part
                    val i = Seq.song.indexOf(p)
                    if (i >= 0) {
                        Seq.songCursor = i
                        scroll.reveal(Seq.songStarts()[i].toFloat(), 1f)
                    }
                }
                brush = p
            }
            return
        }
        when {
            y in 346f..410f -> when (rowHit(x, 3)) {
                0 -> add(Seq.songCursor + 1)
                1 -> add(Seq.songCursor)
                2 -> replace()
            }
            y in 418f..482f -> when (rowHit(x, 4)) {
                0 -> move(-1)
                1 -> move(1)
                2 -> dup()
                3 -> delete()
            }
            y in 490f..548f -> when (rowHit(x, 3)) {
                0 -> zoom(1.5f)
                1 -> zoom(1f / 1.5f)
                2 -> clearAll()
            }
            else -> when (Common.footerHit(x, y, footer.size)) {
                0 -> toggleSong()
                1 -> toggleFollow()
                2 -> editPattern()
                3 -> playHere()
                4 -> Modes.go(ModeId.PERFORM)
            }
        }
    }

    // ---- Actions

    private fun revealCursor() {
        val st = Seq.songStarts()
        val i = Seq.songCursor
        if (i in Seq.song.indices) scroll.reveal(st[i].toFloat(), 1f)
        else scroll.reveal(st.last().toFloat(), 1f)
    }

    private fun add(at: Int) {
        val i = if (Seq.song.isEmpty()) 0 else at
        Seq.songInsert(i, brush)
        if (!Seq.songMode) {
            Seq.songMode = true
            Playlist.active = false
        }
        Thor.toast("P${brush + 1} > PART ${Seq.songCursor + 1}")
        revealCursor()
    }

    private fun replace() {
        if (Seq.songCursor !in Seq.song.indices) return add(0)
        Seq.songSet(Seq.songCursor, brush)
        Thor.toast("PART ${Seq.songCursor + 1} = P${brush + 1}")
    }

    private fun move(d: Int) {
        val before = Seq.songCursor
        Seq.songMove(before, d)
        if (Seq.songCursor != before) revealCursor()
    }

    private fun dup() {
        val i = Seq.songCursor
        if (i !in Seq.song.indices) return
        Seq.songInsert(i + 1, Seq.song[i])
        Thor.toast("DUPLICATED PART ${i + 1}")
        revealCursor()
    }

    private fun delete() {
        val i = Seq.songCursor
        if (i !in Seq.song.indices) return
        Seq.songRemove(i)
        Thor.toast("PART ${i + 1} REMOVED")
        if (Seq.song.isEmpty()) Seq.songMode = false
    }

    private fun clearAll() {
        val now = System.currentTimeMillis()
        if (now - clearArmed < 2500) {
            Seq.song = IntArray(0)
            Seq.songCursor = 0
            Seq.songMode = false
            clearArmed = 0L
            Thor.toast("SONG CLEARED")
        } else {
            clearArmed = now
            Thor.toast("TAP CLEAR ALL AGAIN")
        }
    }

    private fun zoom(f: Float) {
        scroll.span = scroll.span * f
        scroll.clampSpan()
    }

    private fun toggleSong() {
        Seq.songMode = !Seq.songMode
        if (Seq.songMode) Playlist.active = false
        if (Seq.songMode && Seq.song.isEmpty()) {
            Seq.song = intArrayOf(Seq.current)
            Seq.songCursor = 0
        }
        Thor.toast(if (Seq.songMode) "SONG MODE ON" else "SONG MODE OFF")
    }

    private fun toggleFollow() {
        follow = !follow
        Thor.toast(if (follow) "FOLLOW ON" else "FOLLOW OFF")
    }

    private fun editPattern() {
        val i = Seq.songCursor
        val p = if (i in Seq.song.indices) Seq.song[i] else brush
        if (!Seq.playing) Seq.current = p else if (!Seq.songMode) Seq.queued = p
        Modes.go(ModeId.SEQ)
    }

    private fun playHere() {
        if (Seq.song.isEmpty()) return add(0)
        Seq.songMode = true
        Playlist.active = false
        if (Seq.playing) Seq.togglePlay()
        Seq.songFrom = Seq.songCursor.coerceIn(0, Seq.song.size - 1)
        Seq.togglePlay()
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y -> true
            else -> false
        }
        val n = Seq.song.size
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (shift) move(-1) else if (n > 0) {
                Seq.songCursor = (Seq.songCursor - 1 + n) % n
                revealCursor()
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (shift) move(1) else if (n > 0) {
                Seq.songCursor = (Seq.songCursor + 1) % n
                revealCursor()
            }
            KeyEvent.KEYCODE_DPAD_UP -> brush = (brush + (if (shift) 8 else 1)) % Seq.PATTERNS
            KeyEvent.KEYCODE_DPAD_DOWN -> brush = (brush - (if (shift) 8 else 1) + Seq.PATTERNS) % Seq.PATTERNS
            KeyEvent.KEYCODE_BUTTON_A -> add(Seq.songCursor + 1)
            KeyEvent.KEYCODE_BUTTON_Y -> add(Seq.songCursor)
            KeyEvent.KEYCODE_BUTTON_X -> delete()
            KeyEvent.KEYCODE_BUTTON_B -> Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
