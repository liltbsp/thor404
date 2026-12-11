package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import java.io.File

/**
 * Pops up right after a project (or pack) is saved: type a name on the themed keyboard
 * on the bottom screen, or keep the automatic one.
 *
 * Touch the keys, or use the controller: D-pad moves, A types, X deletes, Y adds a space,
 * Start saves the name, B keeps the automatic name. A Bluetooth/USB keyboard works too.
 */
class RenameUI : ModeUI() {
    @Volatile private var dir: File? = null
    @Volatile private var kind = "PROJECT"
    private var onDone: (() -> Unit)? = null
    private val text = StringBuilder()
    private var row = 1
    private var col = 0
    private var openedAt = 0L

    private val ROWS = arrayOf("1234567890", "QWERTYUIOP", "ASDFGHJKL-", "ZXCVBNM_()")
    // Bottom row: SPACE (cols 0-4), DEL (5-7), CLEAR (8-9)
    private val footer = arrayOf("KEEP NAME", "SAVE NAME")
    private val MAX = 24

    /** Free text entry (no file): [done] gets the typed text, B cancels. */
    private var textDone: ((String) -> Unit)? = null

    fun openText(title: String, initial: String, done: (String) -> Unit) {
        open(File(initial.ifEmpty { " " }), title, null)
        textDone = done
        text.setLength(0)
        text.append(initial)
    }

    fun open(d: File, what: String, done: (() -> Unit)? = null) {
        textDone = null
        dir = d
        kind = what
        onDone = done
        text.setLength(0)
        text.append(d.name)
        row = 1
        col = 0
        openedAt = Common.now()
        Modes.renameOpen = true
    }

    private fun close() {
        Modes.renameOpen = false
        dir = null
    }

    private val isText: Boolean get() = textDone != null

    private fun type(ch: Char) {
        if (text.length >= MAX) {
            Thor.toast("$MAX CHARACTERS MAX")
            return
        }
        // The first key after opening replaces the automatic name.
        if (Common.now() - openedAt < 60_000 && text.toString() == dir?.name) text.setLength(0)
        text.append(ch)
    }

    private fun backspace() {
        if (text.isNotEmpty()) text.setLength(text.length - 1)
    }

    private fun clean(s: String): String =
        s.uppercase().filter { it.isLetterOrDigit() || it in " -_()" }.trim().take(MAX)

    private fun commit() {
        textDone?.let { cb -> val s = clean(text.toString()); textDone = null; close(); if (s.isNotEmpty()) cb(s); return }
        val d = dir ?: return close()
        val name = clean(text.toString())
        val done = onDone
        close()
        if (name.isEmpty() || name == d.name) {
            Thor.toast("SAVED ${d.name}")
            done?.invoke()
            return
        }
        Storage.io.execute {
            var target = File(d.parentFile, name)
            var n = 2
            while (target.exists()) target = File(d.parentFile, "$name ${n++}")
            if (d.renameTo(target)) {
                if (Project.current == d) Project.current = target
                Thor.toast("SAVED AS ${target.name}")
            }
            else Thor.toast("COULDN'T RENAME - KEPT ${d.name}")
            done?.invoke()
        }
    }

    private fun keep() {
        if (textDone != null) { textDone = null; close(); return }
        val d = dir
        val done = onDone
        close()
        if (d != null) Thor.toast("SAVED ${d.name}")
        done?.invoke()
    }

    // ---- Top screen: the dialog

    override fun drawTop(g: Gfx, now: Long) {
        g.rect(0f, 30f, 960f, 540f, Pal.alpha(Pal.BG, 225))
        val p = ((now - openedAt) / 220f).coerceIn(0f, 1f)
        val pop = 1f + 2.70158f * (p - 1f) * (p - 1f) * (p - 1f) + 1.70158f * (p - 1f) * (p - 1f)
        val h = 260f * pop
        val t = 285f - h / 2f
        val b = 285f + h / 2f
        g.box(150f, t, 810f, b, Pal.PANEL, 14f)
        g.outline(150f, t, 810f, b, Pal.OR, 2f, 14f)
        if (pop < 0.8f) return
        g.pixel(if (isText) kind else "NAME YOUR $kind", 180f, t + 52f, 40f, Pal.OR)
        if (!isText) g.label("saved as ${dir?.name ?: ""}", 780f, t + 44f, 10.5f, Pal.DIM, Paint.Align.RIGHT)
        // text box
        g.box(180f, t + 76f, 780f, t + 146f, Pal.BG, 8f)
        g.outline(180f, t + 76f, 780f, t + 146f, Pal.BORDER, 1.5f, 8f)
        val shown = text.toString()
        g.pixel(shown, 198f, t + 128f, 52f, Pal.TEXT)
        val cw = g.text.apply { typeface = Fonts.pixel; textSize = 52f }.measureText(shown)
        if ((now / 450) % 2 == 0L) g.rect(200f + cw, t + 88f, 204f + cw, t + 134f, Pal.OR)
        g.label("${shown.length}/$MAX", 770f, t + 140f, 9.5f, Pal.DIM, Paint.Align.RIGHT)
        g.label("type on the bottom screen · D-PAD + A types · X delete · Y space", 180f, t + 178f, 11f, Pal.TEXT2)
        g.label(if (isText) "START  ok" else "START  save name", 180f, t + 204f, 11f, Pal.OR, bold = true)
        g.label(if (isText) "B  cancel" else "B  keep ${dir?.name ?: ""}", 400f, t + 204f, 11f, Pal.TEXT2, bold = true)
    }

    // ---- Bottom screen: keyboard

    private val KW = (512f - 9f * 5f) / 10f
    private val KH = 80f
    private fun keyTop(r: Int) = 76f + r * (KH + 6f)

    override fun drawBottom(g: Gfx, now: Long) {
        g.box(14f, 14f, 526f, 64f, Pal.BG, 8f)
        g.outline(14f, 14f, 526f, 64f, Pal.OR, 1.5f, 8f)
        val shown = g.fit(text.toString(), 22)
        g.pixel(shown, 26f, 52f, 34f, Pal.TEXT)
        for ((r, keys) in ROWS.withIndex()) {
            val t = keyTop(r)
            for ((c, ch) in keys.withIndex()) {
                val l = 14f + c * (KW + 5f)
                val cur = r == row && c == col
                g.button(l, t, l + KW, t + KH, ch.toString(), cur, Pal.OR, 20f)
            }
        }
        val t = keyTop(4)
        val cur = row == 4
        g.button(14f, t, 14f + 5 * KW + 4 * 5f, t + KH, "SPACE", cur && col <= 4, Pal.OR, 15f)
        g.button(14f + 5 * (KW + 5f), t, 14f + 8 * KW + 7 * 5f, t + KH, "DEL", cur && col in 5..7, Pal.RED, 15f)
        g.button(14f + 8 * (KW + 5f), t, 526f, t + KH, "CLR", cur && col >= 8, Pal.RED, 15f)
        Common.footer(g, if (isText) arrayOf("CANCEL", "OK") else footer, { k -> k == 1 }, { k -> if (k == 1) Pal.GREEN else Pal.OR })
    }

    private fun pressKey(r: Int, c: Int) {
        if (r in 0..3) type(ROWS[r][c])
        else when {
            c <= 4 -> if (text.isNotEmpty()) type(' ')
            c <= 7 -> backspace()
            else -> text.setLength(0)
        }
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        when (Common.footerHit(x, y, footer.size)) {
            0 -> return keep()
            1 -> return commit()
        }
        if (y < keyTop(0) || y > keyTop(4) + KH) return
        val r = ((y - keyTop(0)) / (KH + 6f)).toInt().coerceIn(0, 4)
        val c = ((x - 14f) / (KW + 5f)).toInt().coerceIn(0, 9)
        row = r
        col = c
        pressKey(r, c)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {}

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> row = (row + 4) % 5
            KeyEvent.KEYCODE_DPAD_DOWN -> row = (row + 1) % 5
            KeyEvent.KEYCODE_DPAD_LEFT -> col = (col + 9) % 10
            KeyEvent.KEYCODE_DPAD_RIGHT -> col = (col + 1) % 10
            KeyEvent.KEYCODE_BUTTON_A -> pressKey(row, col)
            KeyEvent.KEYCODE_BUTTON_X -> backspace()
            KeyEvent.KEYCODE_BUTTON_Y -> if (text.isNotEmpty()) type(' ')
            KeyEvent.KEYCODE_BUTTON_START -> commit()
            KeyEvent.KEYCODE_BUTTON_B -> keep()
        }
        return true
    }

    /** A hardware keyboard: letters, digits, space, backspace, enter. Returns true if used. */
    fun typeKey(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return true
        when (e.keyCode) {
            KeyEvent.KEYCODE_DEL -> backspace()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> commit()
            KeyEvent.KEYCODE_ESCAPE -> keep()
            else -> {
                val ch = e.unicodeChar.toChar().uppercaseChar()
                if (ch.isLetterOrDigit() || ch in " -_()") type(ch) else return false
            }
        }
        return true
    }
}
