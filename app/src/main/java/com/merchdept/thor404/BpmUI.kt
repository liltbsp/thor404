package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Tempo pop-up: tap the BPM in the status bar on any page.
 *
 * Top screen: the big BPM (drag it left/right to scrub), fine-step buttons and the beat.
 * Bottom screen: presets 60-150 in steps of ten, HALF TIME, TAP, METRO, CANCEL / DONE.
 * Controller: D-pad ◀▶ ±1 (Shift ±0.1), ▲▼ ±10, X half time, Y tap, A done, B cancel.
 */
class BpmUI : ModeUI() {
    private var startBpm = 120f
    private var startHalf = false
    private var openedAt = 0L
    private var scrubId = -1
    private var scrubX = 0f
    private var scrubBpm = 0f

    private val PRESETS = intArrayOf(60, 70, 80, 90, 100, 110, 120, 130, 140, 150)
    private val STEPS = floatArrayOf(-10f, -1f, -0.1f, 0.1f, 1f, 10f)
    private val STEP_LABEL = arrayOf("−10", "−1", "−0.1", "+0.1", "+1", "+10")
    private val footer = arrayOf("CANCEL", "DONE")

    fun open() {
        startBpm = Thor.engine.bpm
        startHalf = Seq.halfTime
        openedAt = Common.now()
        Modes.bpmOpen = true
    }

    private fun set(v: Float) {
        Thor.engine.bpm = ((v * 10f).roundToInt() / 10f).coerceIn(40f, 240f)
    }

    private fun done() {
        Modes.bpmOpen = false
        Thor.toast(String.format("%.1f BPM", Thor.engine.bpm) + if (Seq.halfTime) " · HALF TIME" else "")
    }

    private fun cancel() {
        Thor.engine.bpm = startBpm
        Seq.halfTime = startHalf
        Modes.bpmOpen = false
        Thor.toast("TEMPO UNCHANGED")
    }

    private fun toggleHalf() {
        Seq.halfTime = !Seq.halfTime
        Thor.toast(if (Seq.halfTime) "HALF TIME ON" else "HALF TIME OFF")
    }

    // ---- Top screen

    private val NUM_T = 120f
    private val NUM_B = 330f

    override fun drawTop(g: Gfx, now: Long) {
        g.rect(0f, 30f, 960f, 540f, Pal.alpha(Pal.BG, 232))
        val p = ((now - openedAt) / 220f).coerceIn(0f, 1f)
        val pop = 1f + 2.70158f * (p - 1f) * (p - 1f) * (p - 1f) + 1.70158f * (p - 1f) * (p - 1f)
        val h = 470f * pop
        val t = 288f - h / 2f
        val b = 288f + h / 2f
        g.box(110f, t, 850f, b, Pal.PANEL, 16f)
        g.outline(110f, t, 850f, b, Pal.OR, 2f, 16f)
        if (pop < 0.85f) return
        val e = Thor.engine
        g.pixel("TEMPO", 140f, 96f, 34f, Pal.OR)
        g.label("drag the number to scrub · presets on the bottom screen", 820f, 90f, 10.5f, Pal.DIM, Paint.Align.RIGHT)
        // big number
        val scrubbing = scrubId >= 0
        g.box(170f, NUM_T, 790f, NUM_B, if (scrubbing) Pal.LINE else Pal.BG, 12f)
        g.outline(170f, NUM_T, 790f, NUM_B, if (scrubbing) Pal.OR else Pal.BORDER, if (scrubbing) 2f else 1f, 12f)
        g.pixel(String.format("%05.1f", e.bpm), 480f, NUM_B - 40f, 190f, Pal.OR, Paint.Align.CENTER)
        g.label("◀ drag ▶", 480f, NUM_B - 14f, 10f, Pal.DIM, Paint.Align.CENTER, true)
        // beat lights
        for (k in 0 until 4) g.box(196f + k * 26f, NUM_T + 16f, 214f + k * 26f, NUM_T + 30f, if (k == e.beat) Pal.OR else Pal.LINE, 3f)
        if (Seq.halfTime) {
            g.box(640f, NUM_T + 12f, 770f, NUM_T + 36f, Pal.OR, 10f)
            g.label("HALF TIME", 705f, NUM_T + 29f, 11f, Pal.BG, Paint.Align.CENTER, true)
            g.label(String.format("feels like %.1f", e.bpm / 2f), 770f, NUM_T + 54f, 10.5f, Pal.TEXT2, Paint.Align.RIGHT)
        }
        // step buttons
        val bw = (620f - 5f * 10f) / 6f
        for (k in 0 until 6) {
            val l = 170f + k * (bw + 10f)
            g.button(l, 346f, l + bw, 400f, STEP_LABEL[k], false, Pal.OR, 18f)
        }
        // tap + info row
        g.button(170f, 412f, 470f, 466f, "TAP", false, Pal.OR, 18f)
        g.button(490f, 412f, 790f, 466f, if (Seq.halfTime) "HALF TIME: ON" else "HALF TIME: OFF", Seq.halfTime, Pal.OR, 16f)
        g.label("◀▶ ±1 · SHIFT ±0.1 · ▲▼ ±10 · X half · Y tap · A done · B cancel", 480f, 500f, 10.5f, Pal.TEXT2, Paint.Align.CENTER)
        g.label(String.format("was %.1f", startBpm), 820f, 526f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        when (action) {
            VirtualView.DOWN -> {
                if (y in NUM_T..NUM_B && x in 170f..790f) {
                    scrubId = id
                    scrubX = x
                    scrubBpm = Thor.engine.bpm
                    return
                }
                if (y in 346f..400f && x in 170f..790f) {
                    val bw = (620f - 5f * 10f) / 6f
                    val k = ((x - 170f) / (bw + 10f)).toInt().coerceIn(0, 5)
                    set(Thor.engine.bpm + STEPS[k])
                    return
                }
                if (y in 412f..466f) {
                    if (x in 170f..470f) Thor.tapTempo()
                    else if (x in 490f..790f) toggleHalf()
                    return
                }
                if (x !in 110f..850f) cancel()
            }
            VirtualView.MOVE -> if (id == scrubId) {
                // 1 BPM per 6 px; slow drags near the start give fine control
                val dx = x - scrubX
                val fine = abs(dx) < 60f
                set(scrubBpm + if (fine) dx / 30f else (dx - 60f * Math.signum(dx)) / 6f + 2f * Math.signum(dx))
            }
            VirtualView.UP -> if (id == scrubId) scrubId = -1
        }
    }

    // ---- Bottom screen

    private val PT = 60f
    private val PB = 300f

    override fun drawBottom(g: Gfx, now: Long) {
        g.pixel("PRESETS", 14f, 44f, 28f, Pal.OR)
        g.pixel(String.format("%05.1f", Thor.engine.bpm), 526f, 46f, 36f, Pal.TEXT, Paint.Align.RIGHT)
        val w = (512f - 4f * 8f) / 5f
        val h = (PB - PT - 8f) / 2f
        for ((i, v) in PRESETS.withIndex()) {
            val l = 14f + (i % 5) * (w + 8f)
            val t = PT + (i / 5) * (h + 8f)
            val on = abs(Thor.engine.bpm - v) < 0.05f
            g.box(l, t, l + w, t + h, if (on) Pal.OR else Pal.PANEL, 10f)
            if (!on) g.outline(l, t, l + w, t + h, Pal.BORDER, 1f, 10f)
            g.pixel("$v", l + w / 2f, t + h / 2f + 14f, 44f, if (on) Pal.BG else Pal.TEXT, Paint.Align.CENTER)
            g.label("BPM", l + w / 2f, t + h - 10f, 9f, if (on) Pal.BG else Pal.DIM, Paint.Align.CENTER, true)
        }
        // half time, tap, metronome, -/+
        g.button(14f, 312f, 268f, 404f, if (Seq.halfTime) "HALF TIME ON" else "HALF TIME", Seq.halfTime, Pal.OR, 18f)
        g.button(276f, 312f, 526f, 404f, "TAP", false, Pal.OR, 22f)
        g.button(14f, 412f, 140f, 492f, "−1", false, Pal.OR, 20f)
        g.button(148f, 412f, 268f, 492f, "+1", false, Pal.OR, 20f)
        g.button(276f, 412f, 526f, 492f, if (Thor.engine.metronome) "METRO ON" else "METRO", Thor.engine.metronome, Pal.OR2, 16f)
        g.label("half time plays the sequencer and synced FX at half speed", 270f, 520f, 10f, Pal.DIM, Paint.Align.CENTER)
        Common.footer(g, footer, { k -> k == 1 }, { k -> if (k == 1) Pal.GREEN else Pal.OR })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        when (Common.footerHit(x, y, footer.size)) {
            0 -> return cancel()
            1 -> return done()
        }
        if (y in PT..PB) {
            val w = (512f - 4f * 8f) / 5f
            val h = (PB - PT - 8f) / 2f
            val c = ((x - 14f) / (w + 8f)).toInt()
            val r = ((y - PT) / (h + 8f)).toInt()
            if (c in 0..4 && r in 0..1) set(PRESETS[r * 5 + c].toFloat())
            return
        }
        when {
            y in 312f..404f -> if (x < 272f) toggleHalf() else Thor.tapTempo()
            y in 412f..492f -> when {
                x < 144f -> set(Thor.engine.bpm - 1f)
                x < 272f -> set(Thor.engine.bpm + 1f)
                else -> {
                    Thor.engine.metronome = !Thor.engine.metronome
                    Thor.toast(if (Thor.engine.metronome) "METRONOME ON" else "METRONOME OFF")
                }
            }
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        val b = Thor.engine.bpm
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> set(b - if (shift) 0.1f else 1f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> set(b + if (shift) 0.1f else 1f)
            KeyEvent.KEYCODE_DPAD_UP -> set(b + 10f)
            KeyEvent.KEYCODE_DPAD_DOWN -> set(b - 10f)
            KeyEvent.KEYCODE_BUTTON_X -> toggleHalf()
            KeyEvent.KEYCODE_BUTTON_Y -> Thor.tapTempo()
            KeyEvent.KEYCODE_BUTTON_A -> done()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> cancel()
            KeyEvent.KEYCODE_BUTTON_START -> Seq.togglePlay()
        }
        return true
    }
}
