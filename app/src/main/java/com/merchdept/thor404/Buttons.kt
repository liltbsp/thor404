package com.merchdept.thor404

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent

/**
 * The Thor's extra buttons. Map them to this app in the Thor's settings, then
 * teach them here (MENU > SETUP): pick a function, press the button.
 */
object Buttons {
    val FUNCS = arrayOf(
        "FN PAD PAGE", "UNDO", "MODE MENU", "FILES", "TAP TEMPO", "SAVE PROJECT",
        "METRONOME", "PLAY / STOP", "REC ARM", "NEXT VISUAL", "SHIFT LOCK", "NEXT BANK", "BUTTON MODE", "REDO"
    )
    private val DEFAULTS = mapOf(
        KeyEvent.KEYCODE_BUTTON_C to 0, KeyEvent.KEYCODE_BUTTON_Z to 1,
        KeyEvent.KEYCODE_BUTTON_1 to 0, KeyEvent.KEYCODE_BUTTON_2 to 1,
        KeyEvent.KEYCODE_F1 to 0, KeyEvent.KEYCODE_F2 to 1,
        KeyEvent.KEYCODE_BUTTON_MODE to 2
    )
    val blocked = setOf(
        KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_BACK
    )
    val map = HashMap<Int, Int>()
    @Volatile var learning = -1
    private var prefs: SharedPreferences? = null

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("buttons", Context.MODE_PRIVATE)
        prefs = p
        map.clear()
        val all = p.all
        if (all.isEmpty()) map.putAll(DEFAULTS)
        else for ((k, v) in all) {
            val code = k.toIntOrNull() ?: continue
            if (v is Int) map[code] = v
        }
    }

    private fun save() {
        val e = prefs?.edit() ?: return
        e.clear()
        for ((k, v) in map) e.putInt(k.toString(), v)
        e.apply()
    }

    fun reset() {
        map.clear()
        map.putAll(DEFAULTS)
        save()
        Thor.toast("BUTTONS RESET")
    }

    fun name(code: Int): String = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_")

    fun keysFor(f: Int): String = map.filter { it.value == f }.keys.joinToString(" ") { name(it) }.ifEmpty { "-" }

    /** Learns or runs an extra button. Returns true if it used the key. */
    fun onKey(code: Int, down: Boolean): Boolean {
        if (code in blocked) return false
        val l = learning
        if (l >= 0) {
            if (down) {
                map.entries.removeAll { it.value == l || it.key == code }
                map[code] = l
                save()
                learning = -1
                Thor.toast("${FUNCS[l]} = ${name(code)}")
            }
            return true
        }
        val f = map[code] ?: return false
        if (down) run(f)
        return true
    }

    fun run(f: Int) {
        when (f) {
            0 -> Modes.perform.toggleFn()
            1 -> if (Thor.shiftOn) History.redo() else History.undo()
            2 -> Thor.menuOpen = !Thor.menuOpen
            3 -> Browser.toggle()
            4 -> Thor.tapTempo()
            5 -> Browser.saveProject()
            6 -> {
                Thor.engine.metronome = !Thor.engine.metronome
                Thor.toast(if (Thor.engine.metronome) "METRONOME ON" else "METRONOME OFF")
            }
            7 -> Seq.togglePlay()
            8 -> Seq.toggleRecord()
            9 -> Modes.perform.cycleVis()
            10 -> {
                Thor.shiftLock = !Thor.shiftLock
                Thor.toast(if (Thor.shiftLock) "SHIFT LOCK" else "SHIFT UNLOCK")
            }
            11 -> Thor.selectBank(Thor.bank + 1)
            12 -> ButtonMode.toggle()
            13 -> History.redo()
        }
    }
}
