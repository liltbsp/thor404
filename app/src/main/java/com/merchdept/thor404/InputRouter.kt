package com.merchdept.thor404

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One owner for every physical control. Both screens forward their key and
 * motion events here, so the controller keeps working whichever screen was
 * touched last. Global controls are handled here; everything else goes to
 * the current screen.
 */
object InputRouter {
    private var lastL1 = 0L
    // SELECT opens the menu when released, so SELECT + ◀ can open the page drawer instead
    private var selectHeld = false
    private var selectArmed = false
    private var selectCombo = false
    private var hatX = 0
    private var hatY = 0
    private var analogL2 = false
    private var analogR2 = false

    private val ours = setOf(
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
    )

    fun onKey(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN && e.action != KeyEvent.ACTION_UP) return false
        var code = e.keyCode
        // Some handhelds send BACK for the B button; treat it as B when it comes from the gamepad.
        if (code == KeyEvent.KEYCODE_BACK && (e.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) {
            code = KeyEvent.KEYCODE_BUTTON_B
        }
        val down = e.action == KeyEvent.ACTION_DOWN
        History.poke()
        // hardware keyboard: Ctrl+Z undo, Ctrl+Shift+Z / Ctrl+Y redo
        if (e.isCtrlPressed && (code == KeyEvent.KEYCODE_Z || code == KeyEvent.KEYCODE_Y)) {
            if (down && e.repeatCount == 0) { if (code == KeyEvent.KEYCODE_Y || e.isShiftPressed) History.redo() else History.undo() }
            return true
        }
        if (Modes.renameOpen && code !in ours && Modes.rename.typeKey(e)) return true
        if (code !in ours) {
            if (down && e.repeatCount > 0) return code !in Buttons.blocked && (Buttons.learning >= 0 || Buttons.map.containsKey(code))
            if (down) Thor.lastInput = Buttons.name(code) + " DN"
            return try { Buttons.onKey(code, down) } catch (ex: Exception) { false }
        }
        if (down && e.repeatCount > 0) return true
        if (Buttons.learning >= 0) {
            if (down && code == KeyEvent.KEYCODE_BUTTON_B) {
                Buttons.learning = -1
                Thor.toast("LEARN CANCELLED")
            } else if (down) {
                Thor.toast("THAT'S A MAIN BUTTON - PRESS AN EXTRA ONE")
            }
            return true
        }
        Thor.lastInput = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_") +
            if (down) " DN" else " UP"
        try {
            handle(code, down)
        } catch (ex: Exception) {
        }
        return true
    }

    fun handle(code: Int, down: Boolean) {
        // Shift is always global.
        if (code == KeyEvent.KEYCODE_BUTTON_L1) {
            if (down) {
                val now = SystemClock.uptimeMillis()
                if (now - lastL1 < 300) {
                    Thor.shiftLock = !Thor.shiftLock
                    Thor.toast(if (Thor.shiftLock) "SHIFT LOCK" else "SHIFT UNLOCK")
                }
                lastL1 = now
            }
            Thor.shift = down
            if (down) {
                Thor.shiftDownAt = SystemClock.uptimeMillis()
                Thor.comboUsed = false
            }
            return
        }
        if (Thor.shift && down) Thor.comboUsed = true
        val shift = Thor.shiftOn

        if (code == KeyEvent.KEYCODE_BUTTON_SELECT) {
            if (down) { selectHeld = true; selectCombo = false; selectArmed = false } else selectHeld = false
        }
        val modal = Modes.confirmOpen || Modes.renameOpen || Modes.bpmOpen || Modes.setupOpen || Modes.picker
        // SELECT + ◀: page drawer, from any page
        if (selectHeld && down && code == KeyEvent.KEYCODE_DPAD_LEFT && !modal) {
            selectCombo = true
            if (Modes.drawerOpen) Modes.drawerOpen = false else Modes.openDrawer()
            return
        }
        if (Modes.confirmOpen) {
            Modes.confirm.key(code, down, shift)
            return
        }

        // Button mode: D-pad and face buttons play pads (Shift + button keeps its usual job).
        if (ButtonMode.handle(code, down, shift)) return

        if (Modes.renameOpen) {
            Modes.rename.key(code, down, shift)
            return
        }
        if (Modes.bpmOpen) {
            Modes.bpm.key(code, down, shift)
            return
        }
        if (Modes.setupOpen) {
            Modes.setup.key(code, down, shift)
            return
        }
        if (Modes.picker) {
            Modes.pickerUI.key(code, down, shift)
            return
        }
        if (Modes.drawerOpen && code != KeyEvent.KEYCODE_BUTTON_START && Modes.drawerKey(code, down)) {
            if (code == KeyEvent.KEYCODE_BUTTON_SELECT) selectArmed = false
            return
        }

        if (Thor.menuOpen) {
            Modes.menu.key(code, down, shift)
            return
        }

        // Global shortcuts
        if (code == KeyEvent.KEYCODE_BUTTON_SELECT) {
            if (down) {
                if (shift) Browser.toggle() else selectArmed = true
            } else if (selectArmed && !selectCombo) {
                // a plain SELECT press (released without ◀): the mode menu
                selectArmed = false
                if (Browser.open) Browser.close()
                Thor.menuOpen = true
            }
            return
        }
        if (code == KeyEvent.KEYCODE_BUTTON_START) {
            if (down) {
                if (shift) Seq.toggleRecord() else Seq.togglePlay()
            }
            return
        }
        if (shift && down && !Browser.open) {
            when (code) {
                KeyEvent.KEYCODE_BUTTON_A -> { Modes.go(ModeId.PERFORM); return }
                KeyEvent.KEYCODE_BUTTON_B -> { Modes.go(ModeId.MIXER); return }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    // SEQUENCER > PATTERN SEQ > PLAYLIST > SEQUENCER
                    Modes.go(when (Thor.mode) { ModeId.SEQ -> ModeId.SONG; ModeId.SONG -> ModeId.PLAYLIST; else -> ModeId.SEQ })
                    return
                }
                KeyEvent.KEYCODE_BUTTON_Y -> { Modes.go(ModeId.EDIT); return }
            }
        }

        if (Modes.current().key(code, down, shift)) return

        // Fallbacks shared by every screen
        when (code) {
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (down) {
                    if (shift) Thor.toggleHoldTo(!Thor.hold) else Thor.rollButton = true
                } else {
                    Thor.rollButton = false
                }
            }
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (down) {
                if (shift) Modes.openPicker(0) else {
                    Thor.fx1Latch = !Thor.fx1Latch
                    Thor.toast(if (Thor.fx1Latch) "FX1 LATCHED" else "FX1 FREE")
                }
            }
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if (down) {
                if (shift) Modes.openPicker(1) else {
                    Thor.fx2Latch = !Thor.fx2Latch
                    Thor.toast(if (Thor.fx2Latch) "FX2 LATCHED" else "FX2 FREE")
                }
            }
            KeyEvent.KEYCODE_BUTTON_L2 -> if (!analogL2) Thor.l2 = if (down) 1f else 0f
            KeyEvent.KEYCODE_BUTTON_R2 -> if (!analogR2) Thor.r2 = if (down) 1f else 0f
            KeyEvent.KEYCODE_BUTTON_B -> if (down && Thor.mode != ModeId.PERFORM) Modes.go(ModeId.PERFORM)
        }
    }

    fun onMotion(ev: MotionEvent): Boolean {
        if ((ev.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) return false
        if (ev.action != MotionEvent.ACTION_MOVE) return false
        History.poke()
        val dev = ev.device
        val useRxRy = dev != null && dev.getMotionRange(MotionEvent.AXIS_Z) == null &&
            dev.getMotionRange(MotionEvent.AXIS_RX) != null

        val lx = dz(ev.getAxisValue(MotionEvent.AXIS_X))
        val ly = dz(ev.getAxisValue(MotionEvent.AXIS_Y))
        val rx = dz(ev.getAxisValue(if (useRxRy) MotionEvent.AXIS_RX else MotionEvent.AXIS_Z))
        val ry = dz(ev.getAxisValue(if (useRxRy) MotionEvent.AXIS_RY else MotionEvent.AXIS_RZ))
        val lt = max(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = max(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
        if (lt > 0.02f) analogL2 = true
        if (rt > 0.02f) analogR2 = true
        if (analogL2) {
            Thor.l2 = lt.coerceIn(0f, 1f)
            if (ButtonMode.active()) ButtonMode.lower = lt > 0.4f
        }
        if (analogR2) Thor.r2 = rt.coerceIn(0f, 1f)

        Thor.lx = lx
        Thor.ly = ly
        Thor.rx = rx
        Thor.ry = ry
        val owned = Modes.current().ownsSticks
        if (!Thor.fx1Latch && !(FxCfg.touching && FxCfg.focus == 0)) {
            Thor.fx1x = if (owned) 0f else lx
            Thor.fx1y = if (owned) 0f else ly
        }
        if (!Thor.fx2Latch && !(FxCfg.touching && FxCfg.focus == 1)) {
            Thor.fx2x = if (owned) 0f else rx
            Thor.fx2y = if (owned) 0f else ry
        }
        if (abs(lx) + abs(ly) + abs(rx) + abs(ry) > 0.3f) Thor.lastInput = "STICKS"

        // D-pads that report as a hat switch.
        val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X).roundToInt()
        val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y).roundToInt()
        if (hx != hatX) {
            if (hatX == -1) handle(KeyEvent.KEYCODE_DPAD_LEFT, false)
            if (hatX == 1) handle(KeyEvent.KEYCODE_DPAD_RIGHT, false)
            if (hx == -1) handle(KeyEvent.KEYCODE_DPAD_LEFT, true)
            if (hx == 1) handle(KeyEvent.KEYCODE_DPAD_RIGHT, true)
            hatX = hx
        }
        if (hy != hatY) {
            if (hatY == -1) handle(KeyEvent.KEYCODE_DPAD_UP, false)
            if (hatY == 1) handle(KeyEvent.KEYCODE_DPAD_DOWN, false)
            if (hy == -1) handle(KeyEvent.KEYCODE_DPAD_UP, true)
            if (hy == 1) handle(KeyEvent.KEYCODE_DPAD_DOWN, true)
            hatY = hy
        }
        return true
    }

    private fun dz(v: Float): Float = if (abs(v) < 0.08f) 0f else v.coerceIn(-1f, 1f)
}
