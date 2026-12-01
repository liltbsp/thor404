package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent

/**
 * Stem split (harmonic/percussive separation): the cursor pad's start-end
 * region becomes DRUMS / BASS / MELODIC / ORIGINAL on pads 1-4 of the next bank.
 */
class StemsUI : ModeUI() {
    private val NAMES = arrayOf("DRUMS", "BASS", "MELODIC", "ORIGINAL")
    @Volatile private var progress = -1f
    @Volatile private var target = -1
    private var sel = 0
    private val footer = arrayOf("SPLIT", "PLAY ALL", "STOP", "BACK")

    private fun targetBank(): Int = if (target >= 0) target else (Thor.bank + 1) % Thor.BANKS

    private fun hasResult(): Boolean {
        val b = targetBank()
        return Thor.pads[b][0].name == "DRUMS" && Thor.pads[b][0].sample != null
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "STEMS")
        val src = Thor.cursorPad
        g.box(14f, 44f, 690f, 526f, Pal.PANEL)
        g.outline(14f, 44f, 690f, 526f, Pal.LINE)
        g.label("SOURCE  ${src.label}  ${g.fit(src.name, 20)}", 28f, 70f, 13f, Pal.TEXT, bold = true)
        val s = src.sample
        if (s != null) {
            g.box(28f, 80f, 676f, 140f, Pal.BG, 4f)
            Common.waveform(g, s, 30f, 82f, 674f, 138f, 0, s.data.size, Pal.TEXT2, Pal.DIM, src.start, src.end)
            g.label(String.format("REGION %.2fs (start to end markers)", (src.end - src.start) / Thor.sr.toFloat()), 28f, 156f, 10.5f, Pal.DIM)
        } else {
            g.label("cursor pad is empty - pick a pad with a song or loop on it", 28f, 110f, 12f, Pal.RED)
        }
        val p = progress
        if (p >= 0f) {
            g.label("SPLITTING... ${(p * 100).toInt()}%", 28f, 196f, 14f, Pal.OR, bold = true)
            g.box(28f, 206f, 676f, 218f, Pal.LINE, 6f)
            g.box(28f, 206f, 28f + 648f * p, 218f, Pal.OR, 6f)
        }
        val b = targetBank()
        if (hasResult()) {
            for (i in 0 until 4) {
                val pad = Thor.pads[b][i]
                val ps = pad.sample ?: continue
                val t = 238f + i * 70f
                val on = !pad.mute
                g.label(NAMES[i], 28f, t + 14f, 12f, if (i == sel) Pal.OR else if (on) Pal.TEXT else Pal.DIM, bold = true)
                g.label(pad.label + if (pad.mute) "  MUTED" else "", 676f, t + 14f, 10.5f, if (pad.mute) Pal.RED else Pal.DIM, Paint.Align.RIGHT)
                g.box(28f, t + 20f, 676f, t + 62f, Pal.BG, 4f)
                val col = when (i) { 0 -> Pal.OR; 1 -> Pal.OR2; 2 -> Pal.BLUE; else -> Pal.TEXT2 }
                Common.waveform(g, ps, 30f, t + 22f, 674f, t + 60f, 0, ps.data.size, if (on) col else Pal.DIM, Pal.DIM)
            }
        } else if (p < 0f) {
            g.label("X or SPLIT to separate this pad into stems.", 28f, 260f, 12f, Pal.TEXT2)
            g.label("Results land on pads 1-4 of bank ${Thor.bankName(b)}.", 28f, 280f, 12f, Pal.TEXT2)
        }

        val l = 702f
        g.box(l, 44f, 946f, 526f, Pal.PANEL)
        g.outline(l, 44f, 946f, 526f, Pal.LINE)
        g.label("HOW IT WORKS", l + 12f, 70f, 13f, Pal.TEXT, bold = true)
        val lines = arrayOf(
            "Splits sound into hits",
            "(drums) and held tones,",
            "then cuts the tones at",
            "~150 Hz into bass and",
            "melodic.",
            "",
            "Runs on the device.",
            "Vocals stay in MELODIC;",
            "an AI vocal model can",
            "come in a later version.",
            "",
            "Long songs take a while:",
            "set start/end in SAMPLE",
            "EDIT to split a section."
        )
        for ((i, t) in lines.withIndex()) g.label(t, l + 12f, 96f + i * 17f, 10.5f, Pal.TEXT2)
        g.label("X split  A play all  B back", l + 12f, 470f, 10f, Pal.DIM)
        g.label("D-PAD pick stem  Y mute it", l + 12f, 488f, 10f, Pal.DIM)
        g.label("tap a stem pad to mute", l + 12f, 506f, 10f, Pal.DIM)
    }

    override fun drawBottom(g: Gfx, now: Long) {
        val b = targetBank()
        val ready = hasResult()
        val w = (512f - 10f) / 2f
        val h = (548f - 14f - 10f) / 2f
        for (i in 0 until 4) {
            val l = 14f + (i % 2) * (w + 10f)
            val t = 14f + (i / 2) * (h + 10f)
            val pad = Thor.pads[b][i]
            val on = ready && !pad.mute
            val fl = if (b == Thor.bank) Thor.flashLevel(i, now) else 0f
            g.box(l, t, l + w, t + h, if (!ready) Pal.PANEL else if (on) Pal.RUB_D else Pal.BG, 12f)
            if (fl > 0.05f) g.box(l, t, l + w, t + h, Pal.alpha(Pal.OR, (fl * 120).toInt()), 12f)
            g.outline(l, t, l + w, t + h, if (i == sel) Pal.OR else if (on) Pal.RUB_D_B else Pal.LINE, if (i == sel) 2f else 1f, 12f)
            g.label(NAMES[i], l + 18f, t + 42f, 26f, if (on) Pal.TEXT else Pal.DIM, bold = true)
            g.label(if (!ready) "SPLIT FIRST" else if (pad.mute) "MUTED - TAP TO UNMUTE" else "ON - TAP TO MUTE", l + 18f, t + h - 20f, 11f, if (pad.mute) Pal.RED else Pal.TEXT2)
        }
        Common.footer(g, footer, { k -> k == 0 && progress >= 0f })
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val w = (512f - 10f) / 2f
        val h = (548f - 14f - 10f) / 2f
        if (y in 14f..548f) {
            val col = ((x - 14f) / (w + 10f)).toInt()
            val row = ((y - 14f) / (h + 10f)).toInt()
            if (col in 0..1 && row in 0..1) {
                sel = row * 2 + col
                toggleMute(sel)
            }
            return
        }
        when (Common.footerHit(x, y, footer.size)) {
            0 -> split()
            1 -> playAll()
            2 -> Thor.engine.stopAll()
            3 -> Modes.go(ModeId.PERFORM)
        }
    }

    private fun toggleMute(i: Int) {
        if (!hasResult()) return
        val pad = Thor.pads[targetBank()][i]
        pad.mute = !pad.mute
    }

    private fun playAll() {
        if (!hasResult()) {
            Thor.toast("SPLIT FIRST")
            return
        }
        Thor.engine.triggerMany(targetBank(), intArrayOf(0, 1, 2, 3))
    }

    private fun split() {
        val src = Thor.cursorPad
        val s = src.sample
        if (s == null) {
            Thor.toast("CURSOR PAD IS EMPTY")
            return
        }
        if (progress >= 0f) return
        val tb = (src.bank + 1) % Thor.BANKS
        target = tb
        val region = s.data.copyOfRange(src.start.coerceIn(0, s.data.size), src.end.coerceIn(src.start, s.data.size))
        val maxLen = Thor.sr * 300
        val input = if (region.size > maxLen) region.copyOf(maxLen) else region
        progress = 0f
        Thor.busy = "SPLITTING"
        Storage.io.execute {
            try {
                val out = Dsp.splitStems(input, Thor.sr) { f -> progress = f }
                for (i in 0 until 3) Thor.pads[tb][i].assign(Sample(out[i], Thor.sr), NAMES[i], if (i == 0) 1 else 2)
                Thor.pads[tb][3].assign(Sample(input, Thor.sr), NAMES[3], 0)
                Thor.toast("STEMS > BANK ${Thor.bankName(tb)} 1-4")
            } catch (e: OutOfMemoryError) {
                Thor.toast("TOO LONG - TRIM IT FIRST")
            } catch (e: Exception) {
                Thor.toast("SPLIT FAILED")
            }
            progress = -1f
            Thor.busy = ""
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        when (code) {
            KeyEvent.KEYCODE_BUTTON_X -> if (down) split()
            KeyEvent.KEYCODE_BUTTON_A -> if (down) playAll()
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) toggleMute(sel)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> if (down) sel = (sel + 3) % 4
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) sel = (sel + 1) % 4
            KeyEvent.KEYCODE_BUTTON_B -> if (down) Modes.go(ModeId.PERFORM)
            else -> return false
        }
        return true
    }
}
