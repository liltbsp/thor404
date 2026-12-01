package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Sample Edit. The waveform lives on the bottom screen and is edited by touch:
 * pinch to zoom, drag to scroll, drag the S / E / L handles, tap to place the
 * cursor, or switch to PLAY and tap a slice to hear it. The top screen shows
 * the whole sample, the numbers, and every tool as a touch button.
 */
class EditUI : ModeUI() {
    private val MARKERS = arrayOf("START", "END", "LOOP", "CURSOR")
    private val TOOLS = arrayOf(
        "AUTO 16", "GRID 16", "CLEAR SLICES", "SLICES > BANK",
        "NORMALIZE", "REVERSE", "FADE IN/OUT", "CROP",
        "FIT TO BARS", "MODE", "PITCH -", "PITCH +",
        "GAIN -", "GAIN +", "KEYS", "UNDO"
    )
    private var marker = 3
    private var tool = 0
    private var viewStart = 0.0
    private var spp = 1000.0
    private var cursorPos = 0
    private var playMode = false
    private var lastPad: Pad? = null

    // bottom-screen waveform geometry
    private val WL = 14f
    private val WR = 526f
    private val WT = 46f
    private val WB = 420f
    private val cols: Double get() = (WR - WL).toDouble()

    // touch gesture state
    private class Touch(var x: Float, var y: Float, var x0: Float, var y0: Float)
    private val touches = HashMap<Int, Touch>()
    private var dragMarker = -1
    private var scrolling = false
    private var pinchDist = 0f
    private var pinchSpp = 0.0
    private var pinchAnchor = 0.0
    private var viewAtDown = 0.0
    private var overviewDrag = -1
    private val footer = arrayOf("PLAY", "SLICE+", "AUTO 16", "> BANK", "UNDO")

    override val ownsSticks: Boolean get() = true

    override fun onEnter() = fitView(pad())

    private fun pad(): Pad = Thor.cursorPad

    private fun fitView(p: Pad) {
        spp = max(1, p.length) / cols
        viewStart = 0.0
        cursorPos = p.start
        lastPad = p
    }

    private fun clampView(p: Pad) {
        val len = max(1, p.length)
        spp = spp.coerceIn(0.25, max(1.0, len / cols))
        viewStart = viewStart.coerceIn(0.0, max(0.0, len - spp * cols))
    }

    private fun markerPos(p: Pad, m: Int): Int = when (m) {
        0 -> p.start
        1 -> p.end
        2 -> p.loopStart
        else -> cursorPos
    }

    private fun setMarker(p: Pad, m: Int, v: Int) {
        val len = p.length
        when (m) {
            0 -> p.start = v.coerceIn(0, max(0, p.end - 64))
            1 -> p.end = v.coerceIn(min(len, p.start + 64), len)
            2 -> p.loopStart = v.coerceIn(p.start, max(p.start, p.end - 64))
            else -> cursorPos = v.coerceIn(0, len)
        }
    }

    private fun xOf(pos: Int): Float = WL + ((pos - viewStart) / spp).toFloat()
    private fun posOf(x: Float): Int = (viewStart + (x - WL) * spp).roundToInt()

    private fun keepVisible(pos: Int) {
        val visible = spp * cols
        if (pos < viewStart) viewStart = pos.toDouble()
        if (pos > viewStart + visible) viewStart = pos - visible
    }

    override fun tick(now: Long, dt: Float) {
        val p = pad()
        if (p !== lastPad) fitView(p)
        if (p.sample == null) return
        Thor.engine.watchBank = p.bank
        Thor.engine.watchPad = p.index
        val visible = spp * cols
        if (abs(Thor.rx) > 0.1f) viewStart += Thor.rx * dt * visible * 1.2
        if (abs(Thor.ry) > 0.1f) {
            val center = viewStart + visible / 2
            spp *= exp(Thor.ry * dt * 3.0)
            clampView(p)
            viewStart = center - spp * cols / 2
        }
        if (abs(Thor.lx) > 0.1f) {
            setMarker(p, marker, markerPos(p, marker) + (Thor.lx * dt * visible * 0.6).roundToInt())
            keepVisible(markerPos(p, marker))
        }
        clampView(p)
    }

    // ---- Top screen: overview, numbers, tools

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "SAMPLE EDIT")
        val p = pad()
        val s = p.sample
        g.box(14f, 44f, 640f, 214f, Pal.PANEL)
        g.outline(14f, 44f, 640f, 214f, Pal.LINE)
        if (s == null) {
            g.label("${p.label} IS EMPTY", 327f, 124f, 18f, Pal.TEXT, Paint.Align.CENTER, true)
            g.label("Pick a pad in Perform, or load one from FILES", 327f, 150f, 12f, Pal.TEXT2, Paint.Align.CENTER)
        } else {
            val len = s.data.size
            Common.waveform(g, s, 22f, 64f, 632f, 206f, 0, len, Pal.OR, Pal.DIM, p.start, p.end, toned = true)
            fun ox(pos: Int) = 22f + 610f * pos / len.toFloat()
            for ((i, sl) in p.slices.withIndex()) {
                val x = ox(sl)
                g.rect(x, 52f, x + 1f, 206f, Pal.alpha(Pal.GREEN, 150))
                g.box(x, 48f, x + 18f, 62f, if (i % 2 == 0) Pal.OR else Pal.OR2, 2f)
                g.pixel("${i + 1}", x + 9f, 60f, 14f, Pal.BG, Paint.Align.CENTER)
            }
            g.rect(ox(p.start) - 1f, 48f, ox(p.start) + 1f, 210f, Pal.OR)
            g.rect(ox(p.end) - 1f, 48f, ox(p.end) + 1f, 210f, Pal.OR)
            val vx0 = ox(viewStart.toInt())
            val vx1 = ox((viewStart + spp * cols).toInt())
            g.outline(vx0, 46f, max(vx0 + 4f, vx1), 212f, Pal.GREEN, 1.5f, 3f)
            val ph = Thor.engine.watchPos
            if (ph >= 0) g.rect(ox(ph.toInt()), 46f, ox(ph.toInt()) + 1.5f, 212f, Pal.GREEN)
        }

        // Numbers
        g.box(14f, 224f, 640f, 526f, Pal.PANEL)
        g.outline(14f, 224f, 640f, 526f, Pal.LINE)
        g.label(p.label, 28f, 250f, 13f, Pal.OR, bold = true)
        g.label(g.fit(p.name, 22), 76f, 250f, 13f, Pal.TEXT, bold = true)
        val sr = Thor.sr.toFloat()
        val region = (p.end - p.start) / sr
        val bars = (p.end - p.start) / (sr * 60f / Thor.engine.bpm * 4f)
        g.label("REGION", 28f, 282f, 10f, Pal.DIM)
        g.pixel(String.format("%.3fs", region), 28f, 318f, 40f, Pal.OR)
        g.label("BARS @ ${Thor.engine.bpm.toInt()}", 240f, 282f, 10f, Pal.DIM)
        g.pixel(String.format("%.2f", bars), 240f, 318f, 40f, Pal.TEXT)
        g.label("SLICES", 420f, 282f, 10f, Pal.DIM)
        g.pixel("${p.slices.size}", 420f, 318f, 40f, Pal.TEXT)
        var y = 352f
        for (m in 0 until 4) {
            val on = m == marker
            val x = 28f + m * 152f
            g.box(x - 6f, y - 16f, x + 140f, y + 26f, if (on) Pal.OR else Pal.BAR, 6f)
            g.label(MARKERS[m], x, y, 10f, if (on) Pal.BG else Pal.DIM, bold = true)
            g.pixel(String.format("%.3fs", markerPos(p, m) / sr), x, y + 22f, 24f, if (on) Pal.BG else Pal.TEXT)
        }
        y = 408f
        fun kv(k: String, v: String, x: Float) {
            g.label(k, x, y, 10f, Pal.DIM)
            g.label(v, x, y + 18f, 13f, Pal.TEXT, bold = true)
        }
        kv("MODE", arrayOf("ONE-SHOT", "GATE", "LOOP")[p.mode.coerceIn(0, 2)], 28f)
        kv("PITCH", String.format("%+.0f ST", p.pitch), 178f)
        kv("GAIN", "${(p.gain * 100).toInt()}%", 300f)
        kv("KEYS", if (p.chromatic) "ON" else "OFF", 410f)
        kv("UNDO", if (p.undo != null) "READY" else "-", 510f)
        g.label("BOTTOM: pinch zoom · drag scroll · drag S/E/L · tap = cursor", 28f, 470f, 10f, Pal.TEXT2)
        g.label("L-STICK move marker · L3 next marker · R-STICK scroll/zoom · R3 fit", 28f, 488f, 10f, Pal.TEXT2)
        g.label("D-PAD ▲▼ tool · A run · X audition · Y slice at cursor · B back", 28f, 506f, 10f, Pal.TEXT2)

        // Tools
        val tw = (292f - 8f) / 2f
        val th = (482f - 7f * 6f) / 8f
        for ((i, t) in TOOLS.withIndex()) {
            val l = 654f + (i % 2) * (tw + 8f)
            val top = 44f + (i / 2) * (th + 6f)
            val on = i == tool
            val active = (i == 14 && p.chromatic) || (i == 9 && p.mode != 0)
            g.box(l, top, l + tw, top + th, if (on) Pal.OR else Pal.PANEL, 8f)
            g.outline(l, top, l + tw, top + th, if (active) Pal.OR2 else if (on) Pal.OR else Pal.BORDER, if (active) 2f else 1f, 8f)
            g.label(t, l + tw / 2f, top + th / 2f + 4f, 11.5f, if (on) Pal.BG else Pal.TEXT, Paint.Align.CENTER, true)
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val p = pad()
        if (x >= 654f && y >= 44f) {
            val tw = (292f - 8f) / 2f
            val th = (482f - 7f * 6f) / 8f
            val col = ((x - 654f) / (tw + 8f)).toInt()
            val row = ((y - 44f) / (th + 6f)).toInt()
            if (col in 0..1 && row in 0..7) {
                tool = row * 2 + col
                runTool(tool)
            }
            return
        }
        if (x in 14f..640f && y in 44f..214f && p.length > 0) {
            // jump the bottom view to the tapped spot
            val pos = ((x - 22f) / 610f * p.length).toDouble()
            viewStart = pos - spp * cols / 2
            clampView(p)
            return
        }
        if (y in 336f..380f) {
            val m = ((x - 22f) / 152f).toInt()
            if (m in 0..3) marker = m
        }
    }

    // ---- Bottom screen: the touch waveform

    override fun drawBottom(g: Gfx, now: Long) {
        val p = pad()
        val s = p.sample
        g.label("${p.label} ${g.fit(p.name, 14)}", 14f, 34f, 13f, Pal.TEXT, bold = true)
        g.label(if (playMode) "PLAY: TAP A SLICE" else "EDIT: ${MARKERS[marker]}", 526f, 34f, 12f, if (playMode) Pal.GREEN else Pal.OR, Paint.Align.RIGHT, true)
        g.box(WL, WT, WR, WB, Pal.PANEL, 6f)
        if (s == null) {
            g.label("EMPTY PAD", 270f, 230f, 16f, Pal.DIM, Paint.Align.CENTER, true)
            drawFooter(g)
            return
        }
        val from = viewStart.toInt()
        val to = (viewStart + spp * cols).toInt()
        g.c.save()
        g.c.clipRect(WL, WT, WR, WB)
        if (p.mode == 2) {
            val lx = max(WL, xOf(p.loopStart))
            val ex = min(WR, xOf(p.end))
            if (ex > lx) g.rect(lx, WT, ex, WB, Pal.alpha(Pal.OR, 20))
        }
        Common.waveform(g, s, WL, WT + 30f, WR, WB - 30f, from, to, Pal.OR, Pal.DIM, p.start, p.end, toned = true)
        for ((i, sl) in p.slices.withIndex()) {
            val x = xOf(sl)
            if (x < WL - 20 || x > WR) continue
            var yy = WT + 26f
            while (yy < WB - 26f) {
                g.rect(x, yy, x + 1f, yy + 5f, Pal.GREEN)
                yy += 9f
            }
            g.box(x, WT + 2f, x + 20f, WT + 20f, if (i % 2 == 0) Pal.OR else Pal.OR2, 3f)
            g.pixel("${i + 1}", x + 10f, WT + 17f, 16f, Pal.BG, Paint.Align.CENTER)
        }
        fun handle(pos: Int, label: String, idx: Int, top: Boolean) {
            val x = xOf(pos)
            if (x < WL - 24 || x > WR + 24) return
            val sel = marker == idx
            val col = if (idx == 2) Pal.BLUE else Pal.OR
            g.rect(x - (if (sel) 1.5f else 1f), WT, x + (if (sel) 1.5f else 1f), WB, col)
            val fy = if (top) WT else WB - 26f
            g.box(x - 13f, fy, x + 13f, fy + 26f, if (sel) col else Pal.BG, 4f)
            g.outline(x - 13f, fy, x + 13f, fy + 26f, col, 1.5f, 4f)
            g.pixel(label, x, fy + 21f, 22f, if (sel) Pal.BG else col, Paint.Align.CENTER)
        }
        handle(p.start, "S", 0, true)
        handle(p.end, "E", 1, true)
        if (p.mode == 2) handle(p.loopStart, "L", 2, false)
        val cx = xOf(cursorPos)
        if (cx in WL..WR) {
            g.rect(cx, WT, cx + 1.5f, WB, Pal.GREEN)
            g.path.reset()
            g.path.moveTo(cx - 9f, WB)
            g.path.lineTo(cx + 9f, WB)
            g.path.lineTo(cx, WB - 14f)
            g.path.close()
            g.fill.color = if (marker == 3) Pal.GREEN else Pal.DIM
            g.c.drawPath(g.path, g.fill)
        }
        val ph = Thor.engine.watchPos
        if (ph >= 0) {
            val x = xOf(ph.toInt())
            if (x in WL..WR) g.rect(x, WT, x + 2f, WB, Pal.alpha(Pal.GREEN, 200))
        }
        g.c.restore()

        // overview
        g.box(WL, 428f, WR, 468f, Pal.BAR, 4f)
        Common.waveform(g, s, WL + 3f, 430f, WR - 3f, 466f, 0, s.data.size, Pal.TEXT2, Pal.DIM, p.start, p.end, toned = true)
        val ox = WL + 3f + ((WR - WL - 6f) * (viewStart / s.data.size)).toFloat()
        val ow = max(4f, ((WR - WL - 6f) * (spp * cols / s.data.size)).toFloat())
        g.outline(ox, 427f, min(WR, ox + ow), 469f, Pal.GREEN, 1.5f, 3f)

        // marker readouts (tap to select)
        val cw = (512f - 18f) / 4f
        for (m in 0 until 4) {
            val l = 14f + m * (cw + 6f)
            val on = m == marker
            g.box(l, 478f, l + cw, 546f, if (on) Pal.OR else Pal.PANEL, 8f)
            if (!on) g.outline(l, 478f, l + cw, 546f, Pal.BORDER, 1f, 8f)
            g.label(MARKERS[m], l + 10f, 498f, 10f, if (on) Pal.BG else Pal.DIM, bold = true)
            g.pixel(String.format("%.3f", markerPos(p, m) / Thor.sr.toFloat()), l + 10f, 534f, 26f, if (on) Pal.BG else Pal.TEXT)
        }
        drawFooter(g)
    }

    private fun drawFooter(g: Gfx) {
        Common.footer(g, footer, { k -> k == 0 && playMode }, { k -> if (k == 0) Pal.GREEN else Pal.OR })
    }

    private fun handleAt(p: Pad, x: Float, y: Float): Int {
        val grab = 22f
        if (y < WT + 40f) {
            if (abs(x - xOf(p.start)) < grab) return 0
            if (abs(x - xOf(p.end)) < grab) return 1
        }
        if (p.mode == 2 && y > WB - 40f && abs(x - xOf(p.loopStart)) < grab) return 2
        if (abs(x - xOf(p.start)) < 10f) return 0
        if (abs(x - xOf(p.end)) < 10f) return 1
        return -1
    }

    private fun sliceRegionAt(p: Pad, pos: Int): Pair<Int, Int> {
        val pts = p.slices.filter { it in p.start until p.end }.sorted()
        var a = p.start
        var b = p.end
        for (sl in pts) {
            if (sl <= pos) a = sl else {
                b = sl
                break
            }
        }
        return a to b
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        val p = pad()
        when (action) {
            VirtualView.DOWN -> {
                if (y in WT..WB && p.sample != null) {
                    touches[id] = Touch(x, y, x, y)
                    if (touches.size == 2) {
                        val pts = touches.values.toList()
                        pinchDist = max(10f, abs(pts[0].x - pts[1].x))
                        pinchSpp = spp
                        val cx = (pts[0].x + pts[1].x) / 2f
                        pinchAnchor = viewStart + (cx - WL) * spp
                        dragMarker = -1
                        scrolling = false
                        return
                    }
                    if (playMode) {
                        val (a, b) = sliceRegionAt(p, posOf(x))
                        Thor.engine.triggerRegion(p.bank, p.index, a, b)
                        return
                    }
                    dragMarker = handleAt(p, x, y)
                    if (dragMarker >= 0) marker = dragMarker
                    scrolling = false
                    viewAtDown = viewStart
                    return
                }
                if (y in 428f..468f && p.sample != null) {
                    overviewDrag = id
                    centerOverview(p, x)
                    return
                }
                if (y in 478f..546f) {
                    val cw = (512f - 18f) / 4f
                    val m = ((x - 14f) / (cw + 6f)).toInt()
                    if (m in 0..3) {
                        marker = m
                        keepVisible(markerPos(p, m))
                        clampView(p)
                    }
                    return
                }
                when (Common.footerHit(x, y, footer.size)) {
                    0 -> playMode = !playMode
                    1 -> addSlice(p)
                    2 -> runTool(0)
                    3 -> runTool(3)
                    4 -> runTool(15)
                }
            }
            VirtualView.MOVE -> {
                if (id == overviewDrag) {
                    centerOverview(p, x)
                    return
                }
                val t = touches[id] ?: return
                t.x = x
                t.y = y
                if (playMode) return
                if (touches.size >= 2) {
                    val pts = touches.values.toList()
                    val d = max(10f, abs(pts[0].x - pts[1].x))
                    val cx = (pts[0].x + pts[1].x) / 2f
                    spp = pinchSpp * pinchDist / d
                    clampView(p)
                    viewStart = pinchAnchor - (cx - WL) * spp
                    clampView(p)
                    return
                }
                if (dragMarker >= 0) {
                    setMarker(p, dragMarker, posOf(x))
                    return
                }
                if (scrolling || abs(x - t.x0) > 10f) {
                    scrolling = true
                    viewStart = viewAtDown - (x - t.x0) * spp
                    clampView(p)
                }
            }
            VirtualView.UP -> {
                if (id == overviewDrag) {
                    overviewDrag = -1
                    return
                }
                val t = touches.remove(id) ?: return
                if (touches.isEmpty()) {
                    if (!playMode && dragMarker < 0 && !scrolling && hypot(x - t.x0, y - t.y0) < 12f) {
                        cursorPos = posOf(x).coerceIn(0, p.length)
                        marker = 3
                    }
                    dragMarker = -1
                    scrolling = false
                } else {
                    // one finger left after a pinch: carry on scrolling from here
                    val rest = touches.values.first()
                    rest.x0 = rest.x
                    rest.y0 = rest.y
                    viewAtDown = viewStart
                    dragMarker = -1
                    scrolling = true
                }
            }
        }
    }

    private fun centerOverview(p: Pad, x: Float) {
        if (p.length <= 0) return
        val pos = ((x - WL - 3f) / (WR - WL - 6f) * p.length).toDouble()
        viewStart = pos - spp * cols / 2
        clampView(p)
    }

    private fun addSlice(p: Pad) {
        if (p.sample == null) return
        Thor.markUndo(p)
        p.slices = (p.slices.toList() + cursorPos).distinct().sorted().toIntArray()
        Thor.toast("SLICE ${p.slices.indexOf(cursorPos) + 1} AT CURSOR")
    }

    // ---- Tools

    private fun edit(label: String, op: (Pad, Sample) -> Unit) {
        val p = pad()
        val s = p.sample
        if (s == null) {
            Thor.toast("PAD IS EMPTY")
            return
        }
        Thor.busy = label
        Storage.io.execute {
            try {
                op(p, s)
            } catch (e: OutOfMemoryError) {
                Thor.toast("NOT ENOUGH MEMORY")
            } catch (e: Exception) {
                Thor.toast("EDIT FAILED")
            }
            Thor.busy = ""
        }
    }

    private fun replaceData(p: Pad, data: FloatArray, keepMarkers: Boolean) {
        Thor.markUndo(p)
        val st = p.snapshot()
        p.sample = Sample(data, Thor.sr)
        p.builtin = -1
        if (keepMarkers) {
            p.start = st.start.coerceIn(0, data.size)
            p.end = st.end.coerceIn(p.start, data.size)
            p.loopStart = st.loopStart.coerceIn(p.start, p.end)
        } else {
            p.start = 0
            p.end = data.size
            p.loopStart = 0
            p.slices = IntArray(0)
        }
    }

    fun runTool(i: Int) {
        val p = pad()
        when (i) {
            0 -> edit("SLICING") { pp, s ->
                Thor.markUndo(pp)
                pp.slices = Dsp.transientPoints(s.data, Thor.sr, pp.start, pp.end, 16)
                Thor.toast("${pp.slices.size} SLICES")
            }
            1 -> {
                Thor.markUndo(p)
                p.slices = Dsp.gridPoints(p.start, p.end, 16)
                Thor.toast("16 EVEN SLICES")
            }
            2 -> {
                Thor.markUndo(p)
                p.slices = IntArray(0)
                Thor.toast("SLICES CLEARED")
            }
            3 -> slicesToBank()
            4 -> edit("NORMALIZING") { pp, s -> replaceData(pp, Dsp.normalize(s.data, pp.start, pp.end), true); Thor.toast("NORMALIZED") }
            5 -> edit("REVERSING") { pp, s -> replaceData(pp, Dsp.reverse(s.data, pp.start, pp.end), true); Thor.toast("REVERSED") }
            6 -> edit("FADING") { pp, s -> replaceData(pp, Dsp.fades(s.data, pp.start, pp.end), true); Thor.toast("FADES ADDED") }
            7 -> edit("CROPPING") { pp, s ->
                val keep = pp.slices.filter { it in pp.start until pp.end }.map { it - pp.start }.toIntArray()
                replaceData(pp, s.data.copyOfRange(pp.start, pp.end), false)
                pp.slices = keep
                cursorPos = 0
                lastPad = null
                Thor.toast("CROPPED TO START-END")
            }
            8 -> edit("STRETCHING") { pp, s ->
                val region = s.data.copyOfRange(pp.start, pp.end)
                val barLen = Thor.sr * 60.0 / Thor.engine.bpm * 4.0
                val bars = region.size / barLen
                var target = 1.0
                for (c in doubleArrayOf(0.25, 0.5, 1.0, 2.0, 4.0, 8.0, 16.0)) if (abs(c - bars) < abs(target - bars)) target = c
                val factor = target * barLen / region.size
                if (abs(factor - 1.0) < 0.005) {
                    Thor.toast("ALREADY ${fmtBars(target)}")
                } else {
                    val out = Dsp.stretch(region, factor) { f -> Thor.busy = "STRETCHING ${(f * 100).toInt()}%" }
                    replaceData(pp, out, false)
                    lastPad = null
                    Thor.toast("FIT TO ${fmtBars(target)} @ ${Thor.engine.bpm.toInt()}")
                }
            }
            9 -> {
                p.mode = (p.mode + 1) % 3
                if (p.mode == 2 && (p.loopStart < p.start || p.loopStart >= p.end)) p.loopStart = p.start
                Thor.toast(arrayOf("ONE-SHOT", "GATE", "LOOP")[p.mode])
            }
            10 -> { p.pitch = (p.pitch - 1f).coerceIn(-24f, 24f); Thor.toast(String.format("PITCH %+.0f", p.pitch)) }
            11 -> { p.pitch = (p.pitch + 1f).coerceIn(-24f, 24f); Thor.toast(String.format("PITCH %+.0f", p.pitch)) }
            12 -> { p.gain = (p.gain - 0.1f).coerceIn(0f, 2f); Thor.toast("GAIN ${(p.gain * 100).toInt()}%") }
            13 -> { p.gain = (p.gain + 0.1f).coerceIn(0f, 2f); Thor.toast("GAIN ${(p.gain * 100).toInt()}%") }
            14 -> { p.chromatic = !p.chromatic; Thor.toast(if (p.chromatic) "KEYS ON (PIANO ROLL)" else "KEYS OFF") }
            15 -> {
                Thor.undoPad(p)
                lastPad = null
            }
        }
    }

    private fun fmtBars(b: Double): String = if (b < 1) "1/${(1 / b).toInt()} BAR" else "${b.toInt()} BAR" + if (b > 1) "S" else ""

    private fun slicesToBank() {
        val p = pad()
        val s = p.sample
        if (s == null || p.slices.isEmpty()) {
            Thor.toast("MAKE SLICES FIRST")
            return
        }
        val target = (p.bank + 1) % Thor.BANKS
        val pts = p.slices.filter { it in p.start until p.end }.toIntArray()
        Thor.busy = "SLICING"
        Storage.io.execute {
            val slices = Dsp.slice(s.data, Thor.sr, pts, p.end).take(Thor.PADS)
            Thor.placeSlices(slices, target, p.name)
            Thor.busy = ""
            Thor.toast("${slices.size} SLICES > BANK ${Thor.bankName(target)}")
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        val p = pad()
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                val dir = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                val stepPx = if (shift) 10.0 else 1.0
                setMarker(p, marker, markerPos(p, marker) + (dir * max(1.0, spp * stepPx)).toInt())
                keepVisible(markerPos(p, marker))
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (down) tool = (tool + TOOLS.size - 1) % TOOLS.size
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) tool = (tool + 1) % TOOLS.size
            KeyEvent.KEYCODE_BUTTON_A -> if (down) runTool(tool)
            KeyEvent.KEYCODE_BUTTON_X -> if (down) Thor.press(Thor.cursor) else Thor.release(Thor.cursor)
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) addSlice(p)
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (down) marker = (marker + 1) % 4
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if (down) fitView(p)
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        clampView(p)
        return true
    }
}
