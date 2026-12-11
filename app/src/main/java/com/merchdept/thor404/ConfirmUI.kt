package com.merchdept.thor404

import java.io.File
import android.graphics.Paint
import android.view.KeyEvent

/**
 * A pop-up question with a few big answers (used by NEW PROJECT). The question sits on the top
 * screen over the page; the answers are big buttons on the bottom screen.
 * Controller: D-pad ▲▼ pick, A choose, B cancel (the last answer).
 */
class ConfirmUI : ModeUI() {
    private var title = ""
    private var lines: Array<String> = emptyArray()
    private var answers: Array<String> = emptyArray()
    private var actions: Array<() -> Unit> = emptyArray()
    private var sel = 0
    private var danger = -1

    /** Ask a question. The last answer is the cancel (B). [danger] marks an answer in red. */
    fun ask(title: String, lines: Array<String>, answers: Array<String>, actions: Array<() -> Unit>, danger: Int = -1, start: Int = 0) {
        this.title = title
        this.lines = lines
        this.answers = answers
        this.actions = actions
        this.danger = danger
        sel = start.coerceIn(0, answers.size - 1)
        Modes.drawerOpen = false
        Modes.confirmOpen = true
    }

    private fun choose(i: Int) {
        Modes.confirmOpen = false
        actions.getOrNull(i)?.invoke()
    }

    override fun drawTop(g: Gfx, now: Long) {
        g.rect(0f, 30f, 960f, 540f, Pal.alpha(Pal.BG, 225))
        val l = 200f
        val r = 760f
        val t = 150f
        val b = 390f
        g.box(l, t, r, b, Pal.PANEL, 14f)
        g.outline(l, t, r, b, Pal.OR, 2f, 14f)
        g.pixel(title, (l + r) / 2f, t + 56f, 44f, Pal.OR, Paint.Align.CENTER)
        for ((k, s) in lines.withIndex()) g.label(s, (l + r) / 2f, t + 100f + k * 24f, 13f, Pal.TEXT2, Paint.Align.CENTER)
        g.label("ANSWER ON THE BOTTOM SCREEN · A CHOOSE · B CANCEL", (l + r) / 2f, b - 18f, 10f, Pal.DIM, Paint.Align.CENTER, true)
    }

    private val BT = 40f
    private val GAP = 14f

    private fun rowH(): Float = (520f - BT - GAP * (answers.size - 1)) / answers.size.coerceAtLeast(1)

    override fun drawBottom(g: Gfx, now: Long) {
        val h = rowH()
        for ((k, a) in answers.withIndex()) {
            val t = BT + k * (h + GAP)
            val col = if (k == danger) Pal.RED else Pal.OR
            g.button(14f, t, 526f, t + h, a, k == sel, col, 22f)
            if (k == sel) g.outline(10f, t - 4f, 530f, t + h + 4f, col, 2f, 12f)
        }
        g.label("▲▼ pick · A choose · B cancel", 270f, 590f, 11f, Pal.DIM, Paint.Align.CENTER)
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (action != VirtualView.DOWN) return
        val h = rowH()
        for (k in answers.indices) {
            val t = BT + k * (h + GAP)
            if (y in t..(t + h) && x in 14f..526f) { sel = k; choose(k); return }
        }
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {}

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (!down) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> sel = (sel + answers.size - 1) % answers.size
            KeyEvent.KEYCODE_DPAD_DOWN -> sel = (sel + 1) % answers.size
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START -> choose(sel)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> choose(answers.size - 1)
        }
        return true
    }
}

/** Whole-project actions. */
object Project {
    /** Set on the io thread after SAVE & NEW has saved; the UI thread then clears the session. */
    @Volatile var pendingNew = false

    /** The saved project this session was loaded from or last saved as (null = never saved). */
    @Volatile var current: File? = null

    /** [current], if that folder still holds a project. */
    fun currentOk(): File? = current?.takeIf { Storage.isProject(it) && it.name != Storage.AUTOSAVE }

    fun askNew() {
        val cur = currentOk()
        Modes.confirm.ask(
            "NEW PROJECT",
            arrayOf("Start a clean session: default kit on bank A, empty banks,",
                "patterns, pattern sequencer and playlist, mixer reset, 92 BPM.",
                if (cur != null) "SAVE & NEW saves over ${cur.name} first." else "Theme, style, background pictures and buttons stay."),
            arrayOf("SAVE & NEW", "NEW WITHOUT SAVING", "CANCEL"),
            arrayOf({ saveAndNew() }, { newProject() }, { Thor.toast("KEPT YOUR PROJECT") }),
            danger = 1
        )
    }

    private fun saveAndNew() {
        Thor.busy = "SAVING PROJECT"
        Storage.io.execute {
            try {
                val cur = currentOk()
                val d = cur ?: Storage.uniqueDir(Storage.projects, "BEAT")
                Storage.saveProject(d)
                Thor.toast(if (cur != null) "SAVED OVER ${d.name}" else "SAVED AS ${d.name}")
                pendingNew = true
            } catch (e: Exception) {
                Thor.toast("SAVE FAILED · PROJECT KEPT")
            }
            Thor.busy = ""
        }
    }

    /** Called every frame on the UI thread. */
    fun tick() {
        if (pendingNew) {
            pendingNew = false
            newProject()
        }
    }

    /** Clear the session (UI thread). Undo brings the old one back. */
    fun newProject() {
        History.settle()
        Thor.engine.stopAll()
        Seq.playing = false
        Seq.recording = false
        Seq.queued = -1
        for (b in Thor.pads) for (p in b) { p.clear(); p.undo = null }
        current = null
        SampleFactory.applyDefaultBank()
        for (p in Seq.patterns) { p.length = 16; p.events = emptyArray() }
        Seq.current = 0
        Seq.song = IntArray(0)
        Seq.songIndex = 0
        Seq.songCursor = 0
        Seq.songFrom = 0
        Seq.songMode = false
        Seq.swing = 50
        Seq.halfTime = false
        Seq.page = 0
        Seq.cursorStep = 0
        Playlist.reset()
        Modes.playlist.sel = null
        Mix.reset()
        FxCfg.syncAll()
        Thor.engine.bpm = 92f
        Key.root = 0
        Key.scale = 0
        Thor.bank = 0
        Thor.cursor = 0
        History.settle("NEW PROJECT")
        Modes.go(ModeId.PERFORM)
        Thor.toast("NEW PROJECT")
    }
}
