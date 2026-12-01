package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Mixer.
 * Top screen: volume only. 13 touch faders (banks A-J, delay, reverb, master) with meters.
 * Bottom screen: the selected channel, in pages:
 *   FX    insert effects (2 per bank, 3 on master) with XY pads, sends / return settings
 *   EQ    6-band parametric EQ with a live analyzer (drag the nodes)
 *   DYN   compressor with transfer curve and gain-reduction history
 *   LIMIT look-ahead limiter on the master
 *   INFO  pan, sends, meters and a summary of the strip
 */
class MixerUI : ModeUI() {
    private val TABS = arrayOf("FX", "EQ", "DYN", "LIMIT", "INFO")
    @Volatile var tab = 0
    private val footer = arrayOf("◀ CH", "CH ▶", "MUTE", "SOLO", "BACK")
    private var eqBand = 2

    override val ownsSticks: Boolean get() = true

    // ---------------------------------------------------------------- controller

    override fun tick(now: Long, dt: Float) {
        val s = Mix.sel
        clampSlot()
        val n = Mix.insIndex(s, Mix.insSlot)
        if (Thor.shift && n >= 0 && Mix.insert[n] >= 0) {
            // SHIFT + left stick: the selected insert's X / Y
            if (abs(Thor.lx) > 0.12f) Mix.insertX[n] = (Mix.insertX[n] + Thor.lx * dt).coerceIn(-1f, 1f)
            if (abs(Thor.ly) > 0.12f) Mix.insertY[n] = (Mix.insertY[n] - Thor.ly * dt).coerceIn(-1f, 1f)
            return
        }
        if (abs(Thor.ly) > 0.12f) Mix.level[s] = (Mix.level[s] - Thor.ly * dt * 0.8f).coerceIn(0f, 1.2f)
        if (abs(Thor.lx) > 0.12f) Mix.pan[s] = (Mix.pan[s] + Thor.lx * dt * 1.2f).coerceIn(-1f, 1f)
        val rx = if (abs(Thor.rx) > 0.15f) Thor.rx else 0f
        val ry = if (abs(Thor.ry) > 0.15f) -Thor.ry else 0f
        if (rx == 0f && ry == 0f) return
        when (tab) {
            1 -> { // EQ: right stick moves the selected band
                val e = Mix.eq[s]
                val b = e.bands[eqBand]
                b.on = true
                b.freq = MixMath.xf(MixMath.fx(b.freq) + rx * dt * 0.5f)
                if (b.type != EqState.LOW_CUT && b.type != EqState.HIGH_CUT && b.type != EqState.NOTCH)
                    b.gain = (b.gain + ry * dt * 18f).coerceIn(-18f, 18f)
                e.touch()
            }
            2 -> { // DYN: Y threshold, X ratio
                val d = Mix.dyn[s]
                d.on = true
                d.threshold = (d.threshold + ry * dt * 30f).coerceIn(-60f, 0f)
                d.ratio = (d.ratio * (1f + rx * dt * 1.5f)).coerceIn(1f, 20f)
            }
            3 -> { // LIMIT: Y drive, X ceiling
                val l = Mix.lim
                l.gain = (l.gain + ry * dt * 12f).coerceIn(0f, 24f)
                l.ceiling = (l.ceiling + rx * dt * 6f).coerceIn(-12f, 0f)
            }
            else -> if (s < 10) {
                Mix.sendA[s] = (Mix.sendA[s] + rx * dt * 0.8f).coerceIn(0f, 1f)
                Mix.sendB[s] = (Mix.sendB[s] + ry * dt * 0.8f).coerceIn(0f, 1f)
            }
        }
    }

    // ---------------------------------------------------------------- top: faders

    private val SW = (932f - 12f * 6f) / 13f
    private val NAME_T = 38f
    private val NAME_B = 62f
    private val F_T = 82f
    private val F_B = 462f
    private val grab = HashMap<Int, Int>()
    private val grabY = HashMap<Int, Float>()
    private val grabPos = HashMap<Int, Float>()
    private var lastTapStrip = -1
    private var lastTapAt = 0L

    private fun stripL(i: Int) = 14f + i * (SW + 6f)

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "MIXER")
        val ticks = floatArrayOf(1.2f, 1f, 0.5f, 0.25f, 0.125f, 0.0316f)
        val tickNames = arrayOf("+1.6", "0", "-6", "-12", "-18", "-30")
        for (i in 0 until Mix.STRIPS) {
            val l = stripL(i)
            val r = l + SW
            val cx = (l + r) / 2f
            val sel = i == Mix.sel
            val bus = i >= 10
            g.box(l, 34f, r, 530f, if (i == Mix.MASTER) Pal.LINE else Pal.PANEL, 6f)
            g.outline(l, 34f, r, 530f, if (sel) Pal.OR else Pal.LINE, if (sel) 2f else 1f, 6f)
            // name (tap to select)
            g.box(l + 3f, NAME_T, r - 3f, NAME_B, if (sel) Pal.OR else Pal.BAR, 4f)
            val name = Mix.stripName(i)
            g.label(name, cx, NAME_B - 7f, if (name.length > 2) 9.5f else 14f, if (sel) Pal.BG else if (bus) Pal.BLUE else Pal.TEXT, Paint.Align.CENTER, true)
            // dB scale
            for ((k, t) in ticks.withIndex()) {
                val y = F_B - (F_B - F_T) * MixMath.posOf(t)
                g.rect(cx + 12f, y, cx + 18f, y + 1f, if (k == 1) Pal.TEXT2 else Pal.LINE)
                if (i == 0 || sel) g.label(tickNames[k], r - 3f, y + 3f, 7.5f, Pal.DIM, Paint.Align.RIGHT)
            }
            // meter
            val mtr = MixMath.posOf(Mix.meter[i].coerceIn(0f, 1.2f))
            g.box(l + 6f, F_T, l + 12f, F_B, Pal.BG, 3f)
            val mh = (F_B - F_T) * mtr
            if (mh > 1f) g.box(l + 6f, F_B - mh, l + 12f, F_B, if (Mix.meter[i] > 0.98f) Pal.RED else Pal.GREEN, 3f)
            // gain reduction (compressor / limiter) as a red bar from the top
            val grDb = if (i == Mix.MASTER) max(Mix.gr[i], Mix.limGr) else Mix.gr[i]
            if (grDb > 0.2f) g.box(l + 14f, F_T, l + 17f, F_T + (F_B - F_T) * (grDb / 24f).coerceAtMost(1f), Pal.RED, 1.5f)
            // fader track and cap
            g.box(cx - 3f, F_T, cx + 3f, F_B, Pal.BG, 3f)
            val pos = MixMath.posOf(Mix.level[i])
            val capY = F_B - (F_B - F_T) * pos
            g.box(cx - 3f, capY, cx + 3f, F_B, if (sel) Pal.alpha(Pal.OR, 160) else Pal.alpha(Pal.TEXT2, 90), 3f)
            val held = grab.values.any { it == i }
            g.box(cx - 16f, capY - 11f, cx + 16f, capY + 11f, if (held) Pal.OR else Pal.TEXT, 5f)
            g.rect(cx - 16f, capY - 1f, cx + 16f, capY + 1f, Pal.BG)
            // value
            val db = MixMath.db(Mix.level[i])
            g.label(if (db < -60f) "-INF" else String.format("%+.1f", db), cx, 484f, 10f, if (sel) Pal.OR else Pal.TEXT, Paint.Align.CENTER, true)
            // mute / solo (small, tappable)
            val muted = Mix.mute[i]
            g.box(l + 4f, 498f, cx - 1f, 524f, if (muted) Pal.RED else Pal.BG, 3f)
            g.label("M", (l + 4f + cx - 1f) / 2f, 515f, 10f, if (muted) Pal.BG else Pal.DIM, Paint.Align.CENTER, true)
            if (i < 10) {
                val solo = Mix.solo[i]
                g.box(cx + 1f, 498f, r - 4f, 524f, if (solo) Pal.BLUE else Pal.BG, 3f)
                g.label("S", (cx + 1f + r - 4f) / 2f, 515f, 10f, if (solo) Pal.BG else Pal.DIM, Paint.Align.CENTER, true)
            }
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        when (action) {
            VirtualView.DOWN -> {
                val i = ((x - 14f) / (SW + 6f)).toInt()
                if (i !in 0 until Mix.STRIPS || y < 34f) return
                val l = stripL(i)
                when {
                    y in NAME_T..NAME_B + 6f -> select(i)
                    y in 494f..528f -> {
                        if (x < l + SW / 2f) Mix.mute[i] = !Mix.mute[i] else if (i < 10) Mix.solo[i] = !Mix.solo[i]
                        select(i)
                    }
                    y in (F_T - 16f)..(F_B + 16f) -> {
                        val now = Common.now()
                        if (i == lastTapStrip && now - lastTapAt < 300) {
                            Mix.level[i] = 1f // double-tap: back to 0 dB
                            Thor.toast("${Mix.stripName(i)} 0 dB")
                            lastTapStrip = -1
                            return
                        }
                        lastTapStrip = i
                        lastTapAt = now
                        grab[id] = i
                        grabY[id] = y
                        grabPos[id] = MixMath.posOf(Mix.level[i])
                        select(i)
                    }
                }
            }
            VirtualView.MOVE -> {
                val i = grab[id] ?: return
                val p = (grabPos[id] ?: 0f) - (y - (grabY[id] ?: y)) / (F_B - F_T)
                Mix.level[i] = MixMath.levelOf(p)
            }
            VirtualView.UP -> {
                grab.remove(id)
                grabY.remove(id)
                grabPos.remove(id)
            }
        }
    }

    private fun select(i: Int) {
        Mix.sel = i
        clampSlot()
    }

    // ---------------------------------------------------------------- bottom: pages

    private val C_T = 58f
    private val C_B = 548f

    override fun drawBottom(g: Gfx, now: Long) {
        val s = Mix.sel
        g.pixel(Mix.stripName(s), 14f, 42f, if (Mix.stripName(s).length > 2) 22f else 34f, if (s >= 10) Pal.BLUE else Pal.OR)
        val tw = (526f - 120f - 4f * 5f) / 5f
        for (k in TABS.indices) {
            val l = 120f + k * (tw + 5f)
            val on = k == tab
            g.box(l, 12f, l + tw, 46f, if (on) Pal.OR else Pal.PANEL, 8f)
            if (!on) g.outline(l, 12f, l + tw, 46f, Pal.BORDER, 1f, 8f)
            g.label(TABS[k], l + tw / 2f, 34f, 12f, if (on) Pal.BG else Pal.TEXT, Paint.Align.CENTER, true)
            val active = when (k) {
                1 -> Mix.eq[s].bands.any { it.on } && Mix.eq[s].on
                2 -> Mix.dyn[s].on
                3 -> Mix.lim.on
                0 -> (0 until Mix.slotsOf(s)).any { Mix.insert[Mix.insIndex(s, it)] >= 0 }
                else -> false
            }
            if (active) g.circle(l + tw - 8f, 19f, 3f, if (on) Pal.BG else Pal.GREEN)
        }
        when (tab) {
            0 -> drawFx(g)
            1 -> drawEq(g)
            2 -> drawDyn(g)
            3 -> drawLim(g)
            else -> drawInfo(g)
        }
        Common.footer(g, footer, { k -> (k == 2 && Mix.mute[s]) || (k == 3 && s < 10 && Mix.solo[s]) },
            { k -> if (k == 2) Pal.RED else if (k == 3) Pal.BLUE else Pal.OR })
    }

    private var sliderId = -1
    private var sliderRow = -1
    private var nodeId = -1
    private var xyId = -1
    private var xySlot = -1

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action == VirtualView.UP) {
            if (id == sliderId) { sliderId = -1; sliderRow = -1 }
            if (id == nodeId) nodeId = -1
            if (id == xyId) { xyId = -1; xySlot = -1 }
            return
        }
        if (action == VirtualView.MOVE) {
            when (id) {
                sliderId -> sliderDrag(sliderRow, x)
                nodeId -> eqDrag(x, y)
                xyId -> xyDrag(xySlot, x, y)
            }
            return
        }
        // DOWN
        if (y in 12f..46f && x >= 120f) {
            val tw = (526f - 120f - 4f * 5f) / 5f
            tab = ((x - 120f) / (tw + 5f)).toInt().coerceIn(0, TABS.size - 1)
            return
        }
        val f = Common.footerHit(x, y, footer.size)
        if (f >= 0) {
            val s = Mix.sel
            when (f) {
                0 -> select((s + Mix.STRIPS - 1) % Mix.STRIPS)
                1 -> select((s + 1) % Mix.STRIPS)
                2 -> Mix.mute[s] = !Mix.mute[s]
                3 -> if (s < 10) Mix.solo[s] = !Mix.solo[s]
                4 -> Modes.go(ModeId.PERFORM)
            }
            return
        }
        when (tab) {
            0 -> fxDown(x, y, id)
            1 -> eqDown(x, y, id)
            2 -> dynDown(x, y, id)
            3 -> limDown(x, y, id)
            else -> infoDown(x, y, id)
        }
    }

    // ---- shared slider rows

    private fun slider(g: Gfx, t: Float, b: Float, label: String, v: Float, text: String, color: Int = Pal.OR, center: Boolean = false) {
        val l = 96f
        val r = 440f
        g.label(label, 14f, (t + b) / 2f + 4f, 10.5f, Pal.TEXT2, bold = true)
        val my = (t + b) / 2f
        g.box(l, my - 5f, r, my + 5f, Pal.BG, 5f)
        val vx = l + (r - l) * v.coerceIn(0f, 1f)
        if (center) {
            val cx = (l + r) / 2f
            g.box(minOf(cx, vx), my - 5f, maxOf(cx, vx), my + 5f, color, 5f)
            g.rect(cx - 0.5f, my - 8f, cx + 0.5f, my + 8f, Pal.TEXT2)
        } else g.box(l, my - 5f, vx, my + 5f, color, 5f)
        g.circle(vx, my, 9f, Pal.TEXT)
        g.label(text, 526f, my + 4f, 11f, Pal.TEXT, Paint.Align.RIGHT, true)
    }

    private fun sliderValue(x: Float): Float = ((x - 96f) / (440f - 96f)).coerceIn(0f, 1f)

    private fun startSlider(row: Int, id: Int, x: Float) {
        sliderId = id
        sliderRow = row
        sliderDrag(row, x)
    }

    /** Rows are numbered per page: FX 100+, EQ 200+, DYN 300+, LIMIT 400+, INFO 500+. */
    private fun sliderDrag(row: Int, x: Float) {
        val v = sliderValue(x)
        val s = Mix.sel
        when (row) {
            100, 501 -> if (s < 10) Mix.sendA[s] = v
            101, 502 -> if (s < 10) Mix.sendB[s] = v
            110 -> Mix.delayFb = v * 0.92f
            111 -> Mix.reverbSize = v
            200, 201, 202 -> {
                val e = Mix.eq[s]
                val b = e.bands[eqBand]
                b.on = true
                when (row) {
                    200 -> b.freq = MixMath.xf(v)
                    201 -> b.gain = -18f + 36f * v
                    else -> b.q = (0.1f * Math.pow(180.0, v.toDouble()).toFloat()).coerceIn(0.1f, 18f)
                }
                e.touch()
            }
            in 300..306 -> {
                val d = Mix.dyn[s]
                d.on = true
                when (row) {
                    300 -> d.threshold = -60f + 60f * v
                    301 -> d.ratio = (1f + 19f * v * v).coerceIn(1f, 20f)
                    302 -> d.attack = (0.1f * Math.pow(1000.0, v.toDouble())).toFloat()
                    303 -> d.release = (10f * Math.pow(200.0, v.toDouble())).toFloat()
                    304 -> d.knee = 24f * v
                    305 -> { d.makeup = 24f * v; d.auto = false }
                    306 -> d.mix = v
                }
            }
            400 -> Mix.lim.gain = 24f * v
            401 -> Mix.lim.ceiling = -12f + 12f * v
            402 -> Mix.lim.release = Math.pow(500.0, v.toDouble()).toFloat().coerceAtLeast(1f)
            403 -> Mix.lim.lookahead = 5f * v
            500 -> Mix.pan[s] = -1f + 2f * v
        }
    }

    // ---------------------------------------------------------------- FX page

    private fun cardH(n: Int) = if (n == 3) 118f else 140f

    private fun drawFx(g: Gfx) {
        val s = Mix.sel
        val n = Mix.slotsOf(s)
        var y = C_T
        for (k in 0 until n) {
            val idx = Mix.insIndex(s, k)
            val h = cardH(n)
            val on = Mix.insert[idx] >= 0
            val cur = k == Mix.insSlot
            g.box(14f, y, 526f, y + h, Pal.PANEL, 10f)
            g.outline(14f, y, 526f, y + h, if (cur) Pal.OR else Pal.LINE, if (cur) 2f else 1f, 10f)
            g.label(if (s == Mix.MASTER) "MASTER FX ${k + 1}" else "INSERT ${k + 1}", 28f, y + 22f, 10.5f, Pal.TEXT2, bold = true)
            if (on) {
                val info = FxLib.ALL[Mix.insert[idx]]
                g.pixel(g.fit(info.name, 16), 28f, y + 56f, 30f, Pal.OR)
                g.label(FxLib.CATS[info.cat], 28f, y + 74f, 10f, Pal.DIM, bold = true)
                g.label(g.fit("X ${info.x} · Y ${info.y}", 30), 28f, y + 90f, 9.5f, Pal.TEXT2)
                if (h > 120f) g.label(g.fit(Thor.engine.readout(10 + idx), 26), 28f, y + 106f, 10f, Pal.TEXT)
            } else {
                g.pixel("EMPTY", 28f, y + 56f, 30f, Pal.DIM)
                g.label("tap CHANGE to pick one of 48 effects", 28f, y + 78f, 10f, Pal.DIM)
            }
            g.button(28f, y + h - 34f, 136f, y + h - 8f, "CHANGE", false, Pal.OR, 11f)
            g.button(144f, y + h - 34f, 214f, y + h - 8f, "OFF", false, Pal.RED, 11f)
            // XY pad
            val pl = 526f - h + 4f
            val pt = y + 8f
            val pr = 518f
            val pb = y + h - 8f
            g.box(pl, pt, pr, pb, Pal.BG, 8f)
            g.rect((pl + pr) / 2f - 0.5f, pt, (pl + pr) / 2f + 0.5f, pb, Pal.LINE)
            g.rect(pl, (pt + pb) / 2f - 0.5f, pr, (pt + pb) / 2f + 0.5f, Pal.LINE)
            if (on) {
                val px = (pl + pr) / 2f + Mix.insertX[idx] * (pr - pl) / 2f
                val py = (pt + pb) / 2f - Mix.insertY[idx] * (pb - pt) / 2f
                g.circle(px, py, 9f, Pal.OR)
                g.ring(px, py, 14f, Pal.alpha(Pal.OR, 120), 2f)
            } else g.label("XY", (pl + pr) / 2f, (pt + pb) / 2f + 4f, 11f, Pal.DIM, Paint.Align.CENTER, true)
            y += h + 8f
        }
        when {
            s < 10 -> {
                y += 6f
                slider(g, y, y + 40f, "DLY SEND", Mix.sendA[s], "${(Mix.sendA[s] * 100).toInt()}%", Pal.BLUE)
                slider(g, y + 46f, y + 86f, "REV SEND", Mix.sendB[s], "${(Mix.sendB[s] * 100).toInt()}%", Pal.BLUE)
                g.label("insert effects run before the EQ and compressor", 14f, y + 112f, 9.5f, Pal.DIM)
            }
            s == Mix.SEND_A -> {
                g.label("DELAY RETURN", 14f, C_T + 22f, 13f, Pal.BLUE, bold = true)
                g.label("TIME", 14f, C_T + 74f, 10.5f, Pal.TEXT2, bold = true)
                val w = (430f - 3f * 8f) / 4f
                for (k in Mix.DELAY_DIVS.indices) {
                    val l = 96f + k * (w + 8f)
                    g.button(l, C_T + 46f, l + w, C_T + 92f, Mix.DELAY_DIVS[k], k == Mix.delayDiv, Pal.BLUE, 15f)
                }
                slider(g, C_T + 110f, C_T + 150f, "FEEDBACK", Mix.delayFb / 0.92f, "${(Mix.delayFb / 0.92f * 100).toInt()}%", Pal.BLUE)
                g.label("synced to the tempo · EQ and DYN pages shape the echoes", 14f, C_T + 186f, 9.5f, Pal.DIM)
            }
            s == Mix.SEND_B -> {
                g.label("REVERB RETURN", 14f, C_T + 22f, 13f, Pal.BLUE, bold = true)
                slider(g, C_T + 50f, C_T + 90f, "SIZE", Mix.reverbSize, "${(Mix.reverbSize * 100).toInt()}%", Pal.BLUE)
                g.label("tip: low-cut the reverb on the EQ page to keep the low end clean", 14f, C_T + 126f, 9.5f, Pal.DIM)
            }
            else -> g.label("master FX run on the whole mix, before the stick FX", 14f, C_B - 6f, 9.5f, Pal.DIM)
        }
    }

    private fun fxDown(x: Float, y: Float, id: Int) {
        val s = Mix.sel
        val n = Mix.slotsOf(s)
        var t = C_T
        for (k in 0 until n) {
            val h = cardH(n)
            if (y in t..(t + h)) {
                Mix.insSlot = k
                val idx = Mix.insIndex(s, k)
                when {
                    x >= 526f - h -> {
                        if (Mix.insert[idx] < 0) Modes.openPicker(10 + idx)
                        else { xyId = id; xySlot = k; xyDrag(k, x, y) }
                    }
                    y >= t + h - 36f && x in 28f..136f -> Modes.openPicker(10 + idx)
                    y >= t + h - 36f && x in 144f..214f -> FxCfg.set(10 + idx, -1)
                    y < t + h - 36f -> Modes.openPicker(10 + idx)
                }
                return
            }
            t += h + 8f
        }
        when {
            s < 10 -> {
                val y0 = t + 6f
                if (y in y0..(y0 + 40f)) startSlider(100, id, x)
                else if (y in (y0 + 46f)..(y0 + 86f)) startSlider(101, id, x)
            }
            s == Mix.SEND_A -> {
                if (y in (C_T + 46f)..(C_T + 92f) && x >= 96f) {
                    val w = (430f - 3f * 8f) / 4f
                    Mix.delayDiv = ((x - 96f) / (w + 8f)).toInt().coerceIn(0, Mix.DELAY_DIVS.size - 1)
                } else if (y in (C_T + 110f)..(C_T + 150f)) startSlider(110, id, x)
            }
            s == Mix.SEND_B -> if (y in (C_T + 50f)..(C_T + 90f)) startSlider(111, id, x)
        }
    }

    private fun xyDrag(k: Int, x: Float, y: Float) {
        val s = Mix.sel
        val n = Mix.slotsOf(s)
        if (k !in 0 until n) return
        val h = cardH(n)
        val t = C_T + k * (h + 8f)
        val pl = 526f - h + 4f
        val pt = t + 8f
        val pr = 518f
        val pb = t + h - 8f
        val idx = Mix.insIndex(s, k)
        Mix.insertX[idx] = (((x - pl) / (pr - pl)) * 2f - 1f).coerceIn(-1f, 1f)
        Mix.insertY[idx] = (1f - ((y - pt) / (pb - pt)) * 2f).coerceIn(-1f, 1f)
    }

    // ---------------------------------------------------------------- EQ page

    private val G_L = 14f
    private val G_R = 526f
    private val G_T = 58f
    private val G_B = 356f
    private val EQ_RANGE = 18f
    private val curve = FloatArray(256)
    private var curveFor = -1
    private var curveVer = -1
    private val fft = FFT(1024)
    private val re = FloatArray(1024)
    private val im = FloatArray(1024)
    private val spec = FloatArray(128)

    private fun bandCol(i: Int): Int = when (i) {
        0 -> Pal.RED
        1 -> Pal.OR2
        2 -> Pal.OR
        3 -> Pal.GREEN
        4 -> Pal.BLUE
        else -> Pal.PALE
    }

    private fun gx(f: Float) = G_L + (G_R - G_L) * MixMath.fx(f)
    private fun gy(db: Float) = (G_T + G_B) / 2f - db / EQ_RANGE * (G_B - G_T) / 2f * 0.92f

    private fun drawEq(g: Gfx) {
        val s = Mix.sel
        val e = Mix.eq[s]
        val sr = Thor.sr
        g.box(G_L, G_T, G_R, G_B, Pal.BG, 8f)
        for (f in floatArrayOf(50f, 100f, 200f, 500f, 1000f, 2000f, 5000f, 10000f)) {
            val x = gx(f)
            g.rect(x, G_T, x + 1f, G_B, Pal.LINE)
            g.label(MixMath.hz(f), x + 2f, G_B - 4f, 8f, Pal.DIM)
        }
        for (d in intArrayOf(-12, -6, 0, 6, 12)) {
            val y = gy(d.toFloat())
            g.rect(G_L, y, G_R, y + 1f, if (d == 0) Pal.BORDER else Pal.LINE)
            g.label(if (d > 0) "+$d" else "$d", G_R - 4f, y - 2f, 8f, Pal.DIM, Paint.Align.RIGHT)
        }
        // analyzer: the strip after its EQ
        val w0 = Mix.selScopeW
        for (i in 0 until 1024) {
            val win = 0.5f - 0.5f * cos(2f * Math.PI.toFloat() * i / 1023f)
            re[i] = Mix.selScope[(w0 - 1024 + i + 2048) and 2047] * win
            im[i] = 0f
        }
        fft.run(re, im, false)
        g.path.reset()
        g.path.moveTo(G_L, G_B)
        for (k in spec.indices) {
            val f = MixMath.xf(k / (spec.size - 1f))
            val bin = (f / sr * 1024f).toInt().coerceIn(1, 511)
            val bin2 = (MixMath.xf((k + 1) / (spec.size - 1f)) / sr * 1024f).toInt().coerceIn(bin + 1, 512)
            var m = 0f
            for (b in bin until bin2) m = max(m, sqrt(re[b] * re[b] + im[b] * im[b]))
            val db = 20f * log10(m + 1e-6f) - 6f
            val v = ((db + 72f) / 72f).coerceIn(0f, 1f)
            spec[k] = max(v, spec[k] - 0.025f)
            g.path.lineTo(G_L + (G_R - G_L) * k / (spec.size - 1f), G_B - spec[k] * (G_B - G_T) * 0.9f)
        }
        g.path.lineTo(G_R, G_B)
        g.path.close()
        g.fill.color = Pal.alpha(Pal.TEXT2, 45)
        g.c.drawPath(g.path, g.fill)
        // curve, recomputed only when the EQ changes
        if (curveFor != s || curveVer != e.version) {
            curveFor = s
            curveVer = e.version
            for (k in curve.indices) {
                val f = MixMath.xf(k / (curve.size - 1f))
                var sum = 0f
                for (b in e.bands) sum += EqState.bandDb(b, f, sr)
                curve[k] = sum
            }
        }
        g.path.reset()
        for (k in curve.indices) {
            val x = G_L + (G_R - G_L) * k / (curve.size - 1f)
            val y = gy(curve[k].coerceIn(-EQ_RANGE * 1.05f, EQ_RANGE * 1.05f))
            if (k == 0) g.path.moveTo(x, y) else g.path.lineTo(x, y)
        }
        g.stroke.color = if (e.on) Pal.OR else Pal.DIM
        g.stroke.strokeWidth = 2.5f
        g.c.drawPath(g.path, g.stroke)
        for ((i, b) in e.bands.withIndex()) {
            val x = gx(b.freq)
            val y = nodeY(b)
            val sel = i == eqBand
            val c = bandCol(i)
            if (b.on) g.circle(x, y, if (sel) 11f else 8f, c) else g.ring(x, y, if (sel) 11f else 8f, Pal.alpha(c, 160), 2f)
            if (sel) g.ring(x, y, 16f, Pal.alpha(c, 140), 2f)
            g.label("${i + 1}", x, y + 4f, 9f, if (b.on) Pal.BG else c, Paint.Align.CENTER, true)
        }
        if (!e.on) g.label("EQ BYPASSED", (G_L + G_R) / 2f, G_T + 24f, 13f, Pal.RED, Paint.Align.CENTER, true)
        else if (e.bands.none { it.on }) g.label("drag a numbered node to start shaping", (G_L + G_R) / 2f, G_T + 22f, 10.5f, Pal.DIM, Paint.Align.CENTER)
        // band controls
        val b = e.bands[eqBand]
        val c = bandCol(eqBand)
        val y0 = G_B + 8f
        g.button(14f, y0, 74f, y0 + 32f, "◀", false, Pal.OR, 14f)
        g.box(80f, y0, 280f, y0 + 32f, Pal.PANEL, 8f)
        g.circle(96f, y0 + 16f, 6f, c)
        g.label("BAND ${eqBand + 1} · ${EqState.TYPE_NAMES[b.type]}", 110f, y0 + 21f, 11f, Pal.TEXT, bold = true)
        g.button(286f, y0, 346f, y0 + 32f, "▶", false, Pal.OR, 14f)
        g.button(352f, y0, 430f, y0 + 32f, if (b.on) "ON" else "OFF", b.on, c, 12f)
        g.button(436f, y0, 526f, y0 + 32f, "TYPE", false, Pal.OR, 12f)
        slider(g, y0 + 38f, y0 + 70f, "FREQ", MixMath.fx(b.freq), MixMath.hz(b.freq) + " Hz", c)
        val noGain = b.type == EqState.LOW_CUT || b.type == EqState.HIGH_CUT || b.type == EqState.NOTCH
        slider(g, y0 + 72f, y0 + 104f, "GAIN", (b.gain + 18f) / 36f, if (noGain) "-" else String.format("%+.1f dB", b.gain), c, center = true)
        val qv = (log10(b.q / 0.1f) / log10(180f)).coerceIn(0f, 1f)
        slider(g, y0 + 106f, y0 + 138f, if (b.type == EqState.LOW_CUT || b.type == EqState.HIGH_CUT) "RESO" else "Q", qv, String.format("%.2f", b.q), c)
        val by = y0 + 144f
        g.button(14f, by, 180f, C_B, if (e.on) "EQ ON" else "EQ BYPASS", e.on, Pal.OR, 12f)
        g.button(186f, by, 352f, C_B, "RESET BAND", false, Pal.OR, 12f)
        g.button(358f, by, 526f, C_B, "FLAT", false, Pal.RED, 12f)
    }

    private fun nodeY(b: EqBand): Float = when (b.type) {
        EqState.LOW_CUT, EqState.HIGH_CUT, EqState.NOTCH -> gy(0f)
        else -> gy(b.gain)
    }

    private fun eqDown(x: Float, y: Float, id: Int) {
        val s = Mix.sel
        val e = Mix.eq[s]
        if (y in G_T..G_B) {
            var best = -1
            var bd = 34f
            for ((i, b) in e.bands.withIndex()) {
                val d = hypot(x - gx(b.freq), y - nodeY(b))
                if (d < bd) { bd = d; best = i }
            }
            if (best >= 0) {
                eqBand = best
                nodeId = id
            }
            return
        }
        val y0 = G_B + 8f
        val b = e.bands[eqBand]
        when {
            y in y0..(y0 + 32f) -> when {
                x < 76f -> eqBand = (eqBand + 5) % 6
                x in 284f..348f -> eqBand = (eqBand + 1) % 6
                x in 350f..432f -> { b.on = !b.on; e.touch() }
                x > 434f -> {
                    if (eqBand in 1..4) {
                        val t = EqState.MID_TYPES
                        b.type = t[(t.indexOf(b.type) + 1) % t.size]
                        b.on = true
                        e.touch()
                        Thor.toast("BAND ${eqBand + 1}: ${EqState.TYPE_NAMES[b.type]}")
                    } else Thor.toast("CUT FILTERS ARE 24 dB/OCT")
                }
            }
            y in (y0 + 38f)..(y0 + 70f) -> startSlider(200, id, x)
            y in (y0 + 72f)..(y0 + 104f) -> startSlider(201, id, x)
            y in (y0 + 106f)..(y0 + 138f) -> startSlider(202, id, x)
            y >= y0 + 144f -> when {
                x < 182f -> { e.on = !e.on; e.touch() }
                x < 354f -> { b.copyFrom(EqState.defaults()[eqBand]); e.touch() }
                else -> { e.reset(); Thor.toast("${Mix.stripName(s)} EQ FLAT") }
            }
        }
    }

    private fun eqDrag(x: Float, y: Float) {
        val e = Mix.eq[Mix.sel]
        val b = e.bands[eqBand]
        b.on = true
        b.freq = MixMath.xf(((x - G_L) / (G_R - G_L)).coerceIn(0f, 1f)).coerceIn(20f, 20000f)
        if (b.type != EqState.LOW_CUT && b.type != EqState.HIGH_CUT && b.type != EqState.NOTCH) {
            val mid = (G_T + G_B) / 2f
            b.gain = (-(y - mid) / ((G_B - G_T) / 2f * 0.92f) * EQ_RANGE).coerceIn(-EQ_RANGE, EQ_RANGE)
        }
        e.touch()
    }

    // ---------------------------------------------------------------- DYN page

    private val DYN_ROWS = arrayOf("THRESH", "RATIO", "ATTACK", "RELEASE", "KNEE", "MAKEUP", "MIX")
    private val DYN_SZ = 186f

    private fun drawDyn(g: Gfx) {
        val s = Mix.sel
        val d = Mix.dyn[s]
        val l = 14f
        val t = C_T
        val sz = DYN_SZ
        g.box(l, t, l + sz, t + sz, Pal.BG, 8f)
        for (k in 1 until 6) {
            val p = sz * k / 6f
            g.rect(l + p, t, l + p + 1f, t + sz, Pal.LINE)
            g.rect(l, t + p, l + sz, t + p + 1f, Pal.LINE)
        }
        g.line(l, t + sz, l + sz, t, Pal.BORDER, 1f)
        g.path.reset()
        for (k in 0..60) {
            val xin = -60f + k
            val yout = DynState.curve(d, xin)
            val px = l + sz * (xin + 60f) / 60f
            val py = t + sz - sz * ((yout + 60f) / 60f).coerceIn(0f, 1f)
            if (k == 0) g.path.moveTo(px, py) else g.path.lineTo(px, py)
        }
        g.stroke.color = if (d.on) Pal.OR else Pal.DIM
        g.stroke.strokeWidth = 2.5f
        g.c.drawPath(g.path, g.stroke)
        val thx = l + sz * (d.threshold + 60f) / 60f
        g.rect(thx, t, thx + 1f, t + sz, Pal.alpha(Pal.OR, 120))
        val lastIn = Mix.histIn[(Mix.histW - 1 + Mix.HIST) % Mix.HIST].coerceIn(-60f, 0f)
        if (d.on) {
            val px = l + sz * (lastIn + 60f) / 60f
            val py = t + sz - sz * ((DynState.curve(d, lastIn) + 60f) / 60f).coerceIn(0f, 1f)
            g.circle(px, py, 5f, Pal.TEXT)
        }
        g.label("IN →", l + 6f, t + sz - 6f, 8.5f, Pal.DIM)
        // history: level (light) and gain reduction (red, from the top)
        val hl = 208f
        val hr = 526f
        g.box(hl, t, hr, t + sz, Pal.BG, 8f)
        val n = Mix.HIST
        val bw = (hr - hl) / n
        val thrY = t + sz - sz * ((d.threshold + 60f) / 60f)
        for (k in 0 until n) {
            val i = (Mix.histW + k) % n
            val x = hl + k * bw
            val lv = ((Mix.histIn[i] + 60f) / 60f).coerceIn(0f, 1f)
            g.rect(x, t + sz - sz * lv, x + bw + 0.5f, t + sz, Pal.alpha(Pal.TEXT2, 70))
            val gr = (Mix.histGr[i] / 24f).coerceIn(0f, 1f)
            if (gr > 0.003f) g.rect(x, t, x + bw + 0.5f, t + sz * gr, Pal.alpha(Pal.RED, 200))
        }
        g.rect(hl, thrY, hr, thrY + 1f, Pal.OR)
        g.box(hr - 96f, t + 4f, hr - 4f, t + 24f, Pal.BG, 5f)
        g.label(String.format("GR %.1f dB", Mix.gr[s]), hr - 10f, t + 18f, 11f, if (Mix.gr[s] > 0.5f) Pal.TEXT else Pal.TEXT2, Paint.Align.RIGHT, true)
        g.label("THRESHOLD", hl + 6f, thrY - 4f, 8.5f, Pal.OR)
        val sy = t + sz + 8f
        val w = (512f - 4f * 6f) / 5f
        for (k in 0 until 4) {
            val bl = 14f + k * (w + 6f)
            g.button(bl, sy, bl + w, sy + 32f, DynState.STYLES[k], d.on && d.style == k, Pal.OR, 11f)
        }
        g.button(14f + 4 * (w + 6f), sy, 526f, sy + 32f, if (d.on) "ON" else "OFF", d.on, Pal.GREEN, 12f)
        var y = sy + 38f
        val rh = (C_B - y) / 7f
        val autoMk = DynState.autoGain(d)
        val vals = floatArrayOf(
            (d.threshold + 60f) / 60f, sqrt(((d.ratio - 1f) / 19f).coerceIn(0f, 1f)),
            (log10(d.attack / 0.1f) / 3f), (log10(d.release / 10f) / log10(200f)), d.knee / 24f,
            (if (d.auto) autoMk else d.makeup) / 24f, d.mix
        )
        val texts = arrayOf(
            String.format("%.1f dB", d.threshold), if (d.ratio >= 19.5f) "∞:1" else String.format("%.1f:1", d.ratio),
            MixMath.ms(d.attack), MixMath.ms(d.release), String.format("%.1f dB", d.knee),
            (if (d.auto) "AUTO " else "") + String.format("+%.1f", if (d.auto) autoMk else d.makeup), "${(d.mix * 100).toInt()}%"
        )
        for (k in 0 until 7) {
            slider(g, y, y + rh - 2f, DYN_ROWS[k], vals[k], texts[k])
            y += rh
        }
    }

    private fun dynDown(x: Float, y: Float, id: Int) {
        val d = Mix.dyn[Mix.sel]
        val sy = C_T + DYN_SZ + 8f
        if (y in sy..(sy + 32f)) {
            val w = (512f - 4f * 6f) / 5f
            val k = ((x - 14f) / (w + 6f)).toInt().coerceIn(0, 4)
            if (k < 4) {
                d.applyStyle(k)
                d.on = true
                Thor.toast("COMP: ${DynState.STYLES[k]}")
            } else d.on = !d.on
            return
        }
        val y0 = sy + 38f
        if (y < y0) return
        val rh = (C_B - y0) / 7f
        val row = ((y - y0) / rh).toInt().coerceIn(0, 6)
        if (row == 5 && x > 444f) {
            d.auto = !d.auto
            Thor.toast(if (d.auto) "AUTO MAKEUP ON" else "AUTO MAKEUP OFF")
            return
        }
        startSlider(300 + row, id, x)
    }

    // ---------------------------------------------------------------- LIMIT page

    private val LIM_H = 222f

    private fun drawLim(g: Gfx) {
        val l = Mix.lim
        val t = C_T
        val b = t + LIM_H
        val hl = 14f
        val hr = 452f
        g.box(hl, t, hr, b, Pal.BG, 8f)
        fun yOf(db: Float) = b - (b - t) * ((db + 36f) / 36f).coerceIn(0f, 1f)
        for (d in intArrayOf(-30, -24, -18, -12, -6)) {
            val y = yOf(d.toFloat())
            g.rect(hl, y, hr, y + 1f, Pal.LINE)
            g.label("$d", hr - 4f, y - 2f, 8f, Pal.DIM, Paint.Align.RIGHT)
        }
        val n = Mix.HIST
        val bw = (hr - hl) / n
        for (k in 0 until n) {
            val i = (Mix.limW + k) % n
            val x = hl + k * bw
            val y = yOf(MixMath.db(Mix.limPk[i]))
            g.rect(x, y, x + bw + 0.5f, b, Pal.alpha(Pal.OR2, 150))
            val gr = Mix.limHGr[i]
            if (gr > 0.05f) g.rect(x, t, x + bw + 0.5f, t + (b - t) * (gr / 12f).coerceAtMost(1f), Pal.alpha(Pal.RED, 210))
        }
        val cy = yOf(l.ceiling)
        g.rect(hl, cy, hr, cy + 1.5f, Pal.OR)
        g.label(String.format("CEILING %.1f", l.ceiling), hl + 8f, cy - 4f, 9f, Pal.OR, bold = true)
        g.label("MASTER BUS", hl + 8f, t + 16f, 10f, Pal.BLUE, bold = true)
        // meters
        val ml = 460f
        g.box(ml, t, 526f, b, Pal.PANEL, 8f)
        val grH = (b - t - 40f) * (Mix.limGr / 12f).coerceIn(0f, 1f)
        g.box(ml + 8f, t + 24f, ml + 26f, b - 16f, Pal.BG, 3f)
        if (grH > 0.5f) g.box(ml + 8f, t + 24f, ml + 26f, t + 24f + grH, Pal.RED, 3f)
        val op = ((MixMath.db(Mix.limOut) + 36f) / 36f).coerceIn(0f, 1f)
        g.box(ml + 36f, t + 24f, ml + 54f, b - 16f, Pal.BG, 3f)
        g.box(ml + 36f, b - 16f - (b - t - 40f) * op, ml + 54f, b - 16f, Pal.GREEN, 3f)
        g.label("GR", ml + 17f, t + 16f, 8.5f, Pal.DIM, Paint.Align.CENTER, true)
        g.label("OUT", ml + 45f, t + 16f, 8.5f, Pal.DIM, Paint.Align.CENTER, true)
        g.label(String.format("%.1f", Mix.limGr), ml + 17f, b - 4f, 8.5f, Pal.TEXT, Paint.Align.CENTER, true)
        g.label(String.format("%.0f", MixMath.db(Mix.limOut).coerceAtLeast(-60f)), ml + 45f, b - 4f, 8.5f, Pal.TEXT, Paint.Align.CENTER, true)
        val sy = b + 8f
        val w = (512f - 3f * 6f) / 4f
        for (k in 0 until 3) {
            val bl = 14f + k * (w + 6f)
            g.button(bl, sy, bl + w, sy + 32f, LimState.STYLES[k], l.on && l.style == k, Pal.OR, if (k == 0) 9.5f else 11f)
        }
        g.button(14f + 3 * (w + 6f), sy, 526f, sy + 32f, if (l.on) "ON" else "OFF", l.on, Pal.GREEN, 12f)
        var y = sy + 40f
        val rh = (C_B - 30f - y) / 4f
        slider(g, y, y + rh - 4f, "GAIN", l.gain / 24f, String.format("+%.1f dB", l.gain)); y += rh
        slider(g, y, y + rh - 4f, "CEILING", (l.ceiling + 12f) / 12f, String.format("%.1f dB", l.ceiling)); y += rh
        slider(g, y, y + rh - 4f, "RELEASE", (log10(l.release.coerceAtLeast(1f)) / log10(500f)), MixMath.ms(l.release)); y += rh
        slider(g, y, y + rh - 4f, "LOOKAHEAD", l.lookahead / 5f, MixMath.ms(l.lookahead))
        g.label(String.format("RMS %.1f dB · PEAK %.1f dB", MixMath.db(Mix.rms).coerceAtLeast(-60f), MixMath.db(Mix.limOut).coerceAtLeast(-60f)), 14f, C_B - 8f, 10f, Pal.TEXT2, bold = true)
        g.label("keeps the whole mix under the ceiling", 526f, C_B - 8f, 9f, Pal.DIM, Paint.Align.RIGHT)
    }

    private fun limDown(x: Float, y: Float, id: Int) {
        val l = Mix.lim
        val sy = C_T + LIM_H + 8f
        if (y in sy..(sy + 32f)) {
            val w = (512f - 3f * 6f) / 4f
            val k = ((x - 14f) / (w + 6f)).toInt().coerceIn(0, 3)
            if (k < 3) { l.applyStyle(k); l.on = true; Thor.toast("LIMITER: ${LimState.STYLES[k]}") } else l.on = !l.on
            return
        }
        val y0 = sy + 40f
        val rh = (C_B - 30f - y0) / 4f
        if (y in y0..(y0 + 4 * rh)) startSlider(400 + ((y - y0) / rh).toInt().coerceIn(0, 3), id, x)
    }

    // ---------------------------------------------------------------- INFO page

    private fun drawInfo(g: Gfx) {
        val s = Mix.sel
        val db = MixMath.db(Mix.level[s])
        g.pixel(if (db < -60f) "-INF" else String.format("%+.1f dB", db), 14f, C_T + 46f, 46f, Pal.OR)
        g.label("FADER", 14f, C_T + 64f, 9.5f, Pal.DIM, bold = true)
        val pk = MixMath.db(Mix.meter[s])
        val v = ((pk + 48f) / 48f).coerceIn(0f, 1f)
        g.box(260f, C_T + 14f, 526f, C_T + 32f, Pal.BG, 4f)
        g.box(260f, C_T + 14f, 260f + 266f * v, C_T + 32f, if (pk > -1f) Pal.RED else Pal.GREEN, 4f)
        g.label(String.format("PEAK %.1f", pk.coerceAtLeast(-60f)), 526f, C_T + 50f, 10f, Pal.TEXT2, Paint.Align.RIGHT, true)
        var y = C_T + 80f
        val pan = Mix.pan[s]
        slider(g, y, y + 40f, "PAN", (pan + 1f) / 2f,
            if (abs(pan) < 0.02f) "C" else if (pan < 0) "L${(-pan * 100).toInt()}" else "R${(pan * 100).toInt()}", Pal.OR, center = true)
        y += 46f
        if (s < 10) {
            slider(g, y, y + 40f, "DLY SEND", Mix.sendA[s], "${(Mix.sendA[s] * 100).toInt()}%", Pal.BLUE); y += 46f
            slider(g, y, y + 40f, "REV SEND", Mix.sendB[s], "${(Mix.sendB[s] * 100).toInt()}%", Pal.BLUE); y += 46f
        }
        y += 10f
        g.box(14f, y, 526f, C_B, Pal.PANEL, 8f)
        var ly = y + 24f
        fun line(k: String, v: String, c: Int = Pal.TEXT) {
            g.label(k, 28f, ly, 10.5f, Pal.TEXT2, bold = true)
            g.label(g.fit(v, 44), 512f, ly, 10.5f, c, Paint.Align.RIGHT, true)
            ly += 22f
        }
        val ins = (0 until Mix.slotsOf(s)).map { FxLib.name(Mix.insert[Mix.insIndex(s, it)]) }
        line("INSERTS", if (ins.isEmpty()) "-" else ins.joinToString(" · "))
        val e = Mix.eq[s]
        val bands = e.bands.count { it.on }
        line("EQ", if (!e.on) "BYPASSED" else if (bands == 0) "FLAT" else "$bands BANDS")
        val d = Mix.dyn[s]
        line("COMPRESSOR", if (!d.on) "OFF" else String.format("%s · %.0f dB · %.1f:1 · GR %.1f", DynState.STYLES[d.style], d.threshold, d.ratio, Mix.gr[s]),
            if (d.on && Mix.gr[s] > 0.5f) Pal.RED else Pal.TEXT)
        if (s == Mix.MASTER) line("LIMITER", if (!Mix.lim.on) "OFF (SOFT CLIP)" else String.format("%s · CEIL %.1f · GR %.1f", LimState.STYLES[Mix.lim.style], Mix.lim.ceiling, Mix.limGr))
        line("MUTE / SOLO", (if (Mix.mute[s]) "MUTED" else "ON") + if (s < 10 && Mix.solo[s]) " · SOLO" else "", if (Mix.mute[s]) Pal.RED else Pal.TEXT)
        line("SIGNAL FLOW", if (s < 10) "INSERTS > EQ > COMP > FADER > SENDS" else if (s == Mix.MASTER) "FX > EQ > COMP > FADER > LIMIT" else "RETURN > EQ > COMP > FADER")
    }

    private fun infoDown(x: Float, y: Float, id: Int) {
        val s = Mix.sel
        var t = C_T + 80f
        if (y in t..(t + 40f)) return startSlider(500, id, x)
        t += 46f
        if (s < 10) {
            if (y in t..(t + 40f)) return startSlider(501, id, x)
            t += 46f
            if (y in t..(t + 40f)) return startSlider(502, id, x)
        }
    }

    // ---------------------------------------------------------------- slots / keys

    private fun clampSlot() {
        val n = Mix.slotsOf(Mix.sel)
        if (n > 0 && Mix.insSlot >= n) Mix.insSlot = n - 1
    }

    private fun nextSlot() {
        val n = Mix.slotsOf(Mix.sel)
        if (n == 0) {
            Thor.toast("NO INSERTS ON THIS RETURN")
            return
        }
        Mix.insSlot = (Mix.insSlot + 1) % n
        val i = Mix.insIndex(Mix.sel, Mix.insSlot)
        Thor.toast("${Mix.stripName(Mix.sel)} FX ${Mix.insSlot + 1}: ${FxLib.name(Mix.insert[i])}")
    }

    private fun pickInsert() {
        clampSlot()
        val n = Mix.insIndex(Mix.sel, Mix.insSlot)
        if (n < 0) {
            Thor.toast("PICK A BANK OR MASTER")
            return
        }
        Modes.openPicker(10 + n)
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        val s = Mix.sel
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) {
                if (shift) tab = (tab + TABS.size - 1) % TABS.size else select((s + Mix.STRIPS - 1) % Mix.STRIPS)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                if (shift) tab = (tab + 1) % TABS.size else select((s + 1) % Mix.STRIPS)
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (down) {
                if (shift) { if (tab == 1) eqBand = (eqBand + 1) % 6 else nextSlot() }
                else Mix.level[s] = (Mix.level[s] + 0.05f).coerceAtMost(1.2f)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) {
                if (shift) { if (tab == 1) eqBand = (eqBand + 5) % 6 else nextSlot() }
                else Mix.level[s] = (Mix.level[s] - 0.05f).coerceAtLeast(0f)
            }
            KeyEvent.KEYCODE_BUTTON_A -> if (down) Mix.mute[s] = !Mix.mute[s]
            KeyEvent.KEYCODE_BUTTON_Y -> if (down && s < 10) Mix.solo[s] = !Mix.solo[s]
            KeyEvent.KEYCODE_BUTTON_X -> if (down) {
                when (tab) {
                    1 -> eqBand = (eqBand + 1) % 6
                    2 -> { val d = Mix.dyn[s]; d.on = !d.on; Thor.toast(if (d.on) "COMP ON" else "COMP OFF") }
                    3 -> { Mix.lim.on = !Mix.lim.on; Thor.toast(if (Mix.lim.on) "LIMITER ON" else "LIMITER OFF") }
                    else -> pickInsert()
                }
            }
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
