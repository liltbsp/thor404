package com.merchdept.thor404

import android.view.KeyEvent

/**
 * Button mode: the D-pad and face buttons play pads, like finger drumming on the controller.
 *
 * Each cluster is turned 45° into a 2x2 block so its layout matches the pad grid:
 *
 *     D-PAD            FACE BUTTONS
 *     ◀  ▲             X  Y          pads 1 2 | 3 4
 *     ▼  ▶             A  B          pads 5 6 | 7 8
 *
 * Hold L2 for the bottom half (pads 9-16). Shift (L1) + any button still does its usual
 * Shift job, and Select, Start, R1, R2, L3 and R3 keep working, so you can leave the mode
 * from anywhere. The toggle lives in the status bar, left of the IN readout.
 */
object ButtonMode {
    @Volatile var on = false
    /** L2 held: play pads 9-16. */
    @Volatile var lower = false

    private val pos = mapOf(
        KeyEvent.KEYCODE_DPAD_LEFT to 0, KeyEvent.KEYCODE_DPAD_UP to 1,
        KeyEvent.KEYCODE_BUTTON_X to 2, KeyEvent.KEYCODE_BUTTON_Y to 3,
        KeyEvent.KEYCODE_DPAD_DOWN to 4, KeyEvent.KEYCODE_DPAD_RIGHT to 5,
        KeyEvent.KEYCODE_BUTTON_A to 6, KeyEvent.KEYCODE_BUTTON_B to 7
    )
    private val GLYPH = arrayOf("◀", "▲", "X", "Y", "▼", "▶", "A", "B")

    /** Which pad each button is currently holding (so release finds it even if L2 changed). */
    private val holding = HashMap<Int, Int>()
    private var holdBank = 0

    fun toggle() {
        releaseAll()
        on = !on
        lower = false
        Thor.toast(if (on) "BUTTON MODE: PADS" else "BUTTON MODE OFF")
    }

    /** Is this key one we turn into a pad? */
    fun claims(code: Int): Boolean = on && (code in pos || code == KeyEvent.KEYCODE_BUTTON_L2)

    /** Whether button mode should take input right now (not while a menu or picker is up). */
    fun active(): Boolean = on && !Modes.confirmOpen && !Modes.renameOpen && !Modes.bpmOpen && !Modes.setupOpen && !Modes.picker && !Thor.menuOpen && !Browser.open && !Modes.drawerOpen

    /** Returns true if the key was played as a pad. */
    fun handle(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down && holding.containsKey(code)) {
            val pad = holding.remove(code)!!
            if (holdBank == Thor.bank) Thor.release(pad)
            return true
        }
        if (!active()) return false
        if (code == KeyEvent.KEYCODE_BUTTON_L2) {
            lower = down
            return false // still let L2 reach the rest of the app (roll rate)
        }
        if (!down) return pos.containsKey(code)
        if (shift) return false
        val p = pos[code] ?: return false
        val pad = p + if (lower) 8 else 0
        holding[code] = pad
        holdBank = Thor.bank
        Thor.press(pad)
        return true
    }

    fun releaseAll() {
        if (holdBank == Thor.bank) for (pad in holding.values) Thor.release(pad)
        holding.clear()
    }

    /** Label for a pad while button mode is on, e.g. "▲" or "L2+▲". */
    fun glyph(pad: Int): String? {
        if (!on) return null
        val half = pad / 8
        val r = pad % 8
        return (if (half == 1) "L2+" else "") + GLYPH[r]
    }

    /** True if this pad is in the half the buttons currently play. */
    fun live(pad: Int): Boolean = on && (pad / 8 == if (lower) 1 else 0)
}
