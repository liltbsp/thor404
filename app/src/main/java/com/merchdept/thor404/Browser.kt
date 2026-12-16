package com.merchdept.thor404

import android.os.SystemClock
import java.io.File
import java.util.Locale
import kotlin.math.max

/** kind: 0 audio file, 1 folder, 2 project, 3 device root, 4 permission prompt */
class Entry(val file: File, val label: String, val info: String, val kind: Int) {
    val isFolder: Boolean get() = kind == 1 || kind == 3
}

/** The in-app file browser: packs, recordings, projects and shared storage. */
object Browser {
    val TABS = arrayOf("PACKS", "RECS", "PROJECTS", "DEVICE")

    @Volatile var open = false
    @Volatile var tab = 0
    @Volatile var dir: File? = null
    @Volatile var entries: List<Entry> = emptyList()
    @Volatile var sel = 0
    @Volatile var previewFile: File? = null
    @Volatile var previewSample: Sample? = null
    @Volatile var busy = ""

    var hasDevicePermission: () -> Boolean = { false }
    var requestDevicePermission: () -> Unit = {}

    private var confirmFile: File? = null
    private var confirmTime = 0L
    private var lastLoaded: Pad? = null

    fun current(): Entry? = entries.getOrNull(sel)

    fun toggle() {
        if (open) close() else {
            open = true
            refresh()
        }
    }

    /** Set while another page (BRAKR) is choosing a file: X / the first footer button hands it over. */
    @Volatile var pick: ((File, Sample) -> Unit)? = null
    var pickLabel = ""

    fun openPick(label: String, cb: (File, Sample) -> Unit) {
        pick = cb
        pickLabel = label
        if (!open) { open = true; refresh() }
        Thor.toast("PICK A FILE · A HEARS IT · ${label} LOADS IT")
    }

    fun pickSelected() {
        val e = current()
        if (e == null || e.kind != 0) { Thor.toast("PICK AN AUDIO FILE"); return }
        val f = e.file
        withSample(f) { s ->
            val cb = pick
            pick = null
            open = false
            Thor.engine.stopPreview()
            cb?.invoke(f, s)
        }
    }

    fun close() {
        pick = null
        open = false
        Thor.engine.stopPreview()
    }

    fun selectTab(t: Int) {
        tab = (t + TABS.size) % TABS.size
        dir = null
        sel = 0
        refresh()
    }

    private fun tabRoot(t: Int): File = when (t) {
        0 -> Storage.packs
        1 -> Storage.recordings
        else -> Storage.projects
    }

    fun location(): String {
        val d = dir
        return when {
            d != null -> d.absolutePath.removePrefix("/storage/emulated/0/")
            tab == 3 -> "SHARED STORAGE"
            else -> tabRoot(tab).absolutePath.removePrefix("/storage/emulated/0/")
        }
    }

    fun refresh() {
        val list = ArrayList<Entry>()
        val d = dir
        when {
            tab == 3 && d == null -> {
                if (!hasDevicePermission()) {
                    list.add(Entry(Storage.root, "ALLOW AUDIO ACCESS", "PRESS A", 4))
                } else {
                    for ((label, f) in Storage.deviceRoots()) if (f.exists()) list.add(Entry(f, label, "", 3))
                }
            }
            tab == 2 && d == null -> {
                val kids = Storage.projects.listFiles()?.filter { it.isDirectory && Storage.isProject(it) } ?: emptyList()
                val auto = kids.filter { it.name == "_AUTOSAVE" }
                val rest = kids.filter { it.name != "_AUTOSAVE" }.sortedByDescending { it.lastModified() }
                for (k in auto + rest) {
                    val label = if (k.name == "_AUTOSAVE") "AUTOSAVE (LAST SESSION)" else k.name.uppercase(Locale.US)
                    list.add(Entry(k, label, ago(k.lastModified()), 2))
                }
            }
            else -> {
                val base = d ?: tabRoot(tab)
                val kids = base.listFiles()?.toList() ?: emptyList()
                kids.filter { it.isDirectory && !it.name.startsWith(".") }
                    .sortedBy { it.name.lowercase(Locale.US) }
                    .forEach { list.add(Entry(it, it.name.uppercase(Locale.US), "${countAudio(it)} SAMPLES", 1)) }
                kids.filter { Storage.isAudio(it) }
                    .sortedBy { it.name.lowercase(Locale.US) }
                    .forEach { list.add(Entry(it, it.name, sizeStr(it.length()), 0)) }
            }
        }
        entries = list
        sel = sel.coerceIn(0, max(0, list.size - 1))
        onSelectionChanged()
    }

    fun move(delta: Int) {
        if (entries.isEmpty()) return
        val n = (sel + delta).coerceIn(0, entries.size - 1)
        if (n != sel) {
            sel = n
            onSelectionChanged()
        }
    }

    /** Go up a folder. Returns false at the top of a tab. */
    fun back(): Boolean {
        val d = dir ?: return false
        val roots = if (tab == 3) Storage.deviceRoots().map { it.second } else listOf(tabRoot(tab))
        val parent = d.parentFile
        dir = if (roots.any { it == d } || parent == null || roots.any { it == parent && tab != 3 }) null else parent
        refresh()
        val i = entries.indexOfFirst { it.file == d }
        if (i >= 0) {
            sel = i
            onSelectionChanged()
        }
        return true
    }

    fun activate() {
        val e = current() ?: return
        when (e.kind) {
            4 -> requestDevicePermission()
            1, 3 -> {
                dir = e.file
                sel = 0
                refresh()
            }
            2 -> {
                val now = SystemClock.uptimeMillis()
                if (confirmFile == e.file && now - confirmTime < 3000) {
                    confirmFile = null
                    busy = "LOADING PROJECT"
                    Storage.io.execute {
                        val ok = Storage.loadProject(e.file)
                        if (ok) Project.current = e.file
                        busy = ""
                        Thor.toast(if (ok) "LOADED ${e.label}" else "PROJECT DAMAGED")
                    }
                } else {
                    confirmFile = e.file
                    confirmTime = now
                    Thor.toast("PRESS A AGAIN TO LOAD")
                }
            }
            else -> withSample(e.file) { s -> Thor.engine.preview(s.data) }
        }
    }

    private fun onSelectionChanged() {
        val e = current()
        if (e == null || e.kind != 0) {
            previewFile = null
            previewSample = null
            return
        }
        if (previewFile == e.file) return
        previewFile = e.file
        previewSample = null
        val f = e.file
        // Decode in the background for the waveform; skipped if the selection moves on.
        Storage.io.execute {
            if (previewFile != f) return@execute
            val d = Storage.decodeFile(f, Thor.sr)
            if (previewFile == f && d != null) previewSample = Sample(d, Thor.sr)
        }
    }

    private fun withSample(f: File, then: (Sample) -> Unit) {
        val cached = previewSample
        if (previewFile == f && cached != null) {
            then(cached)
            return
        }
        busy = "DECODING"
        Storage.io.execute {
            val d = Storage.decodeFile(f, Thor.sr)
            busy = ""
            if (d == null) {
                Thor.toast("CAN'T READ THAT FILE")
            } else {
                val s = Sample(d, Thor.sr)
                if (previewFile == f) previewSample = s
                then(s)
            }
        }
    }

    fun previewSelected() {
        val e = current()
        if (e != null && e.kind == 0) activate() else Thor.toast("PICK A SAMPLE")
    }

    /** Load the selected file onto a pad of the current bank. */
    fun loadToPad(p: Int) {
        val e = current()
        if (e == null || e.kind != 0) {
            Thor.toast("PICK A SAMPLE FIRST")
            return
        }
        val b = Thor.bank
        val f = e.file
        withSample(f) { s ->
            val pad = Thor.pads[b][p]
            Thor.markUndo(pad)
            pad.assign(s, Storage.prettyName(f), 0)
            lastLoaded = pad
            Thor.cursor = p
            Thor.flash(p)
            Thor.toast("${pad.name} > ${Thor.bankName(b)}${p + 1}")
        }
    }

    fun undo() {
        val pad = lastLoaded
        val u = pad?.undo
        if (pad == null || u == null) {
            Thor.toast("NOTHING TO UNDO")
            return
        }
        val now = pad.snapshot()
        pad.restore(u)
        pad.undo = now
        Thor.toast("UNDO ${pad.label}")
    }

    /** X on a folder (or inside one): load it as a pack onto the current bank. */
    fun loadFolderToBank() {
        val e = current()
        val folder = if (e != null && e.isFolder) e.file else dir
        if (folder == null) {
            Thor.toast("OPEN A PACK FOLDER")
            return
        }
        val b = Thor.bank
        busy = "LOADING PACK"
        Storage.io.execute {
            val n = Storage.loadPackIntoBank(folder, b)
            busy = ""
            Thor.toast(if (n > 0) "$n SAMPLES > BANK ${Thor.bankName(b)}" else "NO AUDIO IN THAT FOLDER")
        }
    }

    /** CHOP: slice the selected sample into 16 pads on the current bank. */
    fun chopSelected() {
        val e = current()
        if (e == null || e.kind != 0) {
            Thor.toast("PICK A SAMPLE TO CHOP")
            return
        }
        val b = Thor.bank
        val f = e.file
        withSample(f) { s ->
            busy = "CHOPPING"
            Storage.io.execute {
                val slices = Dsp.chop(s.data, Thor.sr, Thor.PADS)
                busy = ""
                if (slices.isEmpty()) {
                    Thor.toast("TOO SHORT TO CHOP")
                } else {
                    Thor.placeSlices(slices, b, Storage.prettyName(f))
                    Thor.toast("CHOPPED ${slices.size} > BANK ${Thor.bankName(b)}")
                }
            }
        }
    }

    fun saveBankAsPack() {
        val b = Thor.bank
        if (Thor.pads[b].none { it.sample != null || it.synth != null }) {
            Thor.toast("BANK ${Thor.bankName(b)} IS EMPTY")
            return
        }
        busy = "SAVING PACK"
        Storage.io.execute {
            val d = Storage.savePackFromBank(b)
            busy = ""
            if (open && tab == 0) refresh()
            Modes.rename.open(d, "PACK") { if (open && tab == 0) refresh() }
        }
    }

    /** SAVE PJ: working on a saved project → OVERWRITE it or SAVE AS NEW; otherwise save a new one. */
    fun saveProject() {
        val cur = Project.currentOk()
        if (cur == null) {
            saveProjectNew()
            return
        }
        Modes.confirm.ask(
            "SAVE PROJECT",
            arrayOf("You're working on ${cur.name}.",
                "OVERWRITE replaces it with what you have now.",
                "SAVE AS NEW keeps it and saves a new copy."),
            arrayOf("OVERWRITE " + cur.name.take(16), "SAVE AS NEW", "CANCEL"),
            arrayOf({ overwriteProject(cur) }, { saveProjectNew() }, { Thor.toast("NOT SAVED") }),
            danger = 0
        )
    }

    fun overwriteProject(d: File) {
        busy = "SAVING PROJECT"
        Storage.io.execute {
            try {
                Storage.saveProject(d)
                Project.current = d
                Thor.toast("SAVED OVER ${d.name}")
            } catch (e: Exception) {
                Thor.toast("SAVE FAILED")
            }
            busy = ""
            if (open && tab == 2) refresh()
        }
    }

    fun saveProjectNew() {
        busy = "SAVING PROJECT"
        Storage.io.execute {
            val d = Storage.uniqueDir(Storage.projects, "BEAT")
            Project.current = d
            Storage.saveProject(d)
            busy = ""
            if (open && tab == 2) refresh()
            Modes.rename.open(d, "PROJECT") { if (open && tab == 2) refresh() }
        }
    }

    fun importFolder() {
        val e = current()
        val folder = if (e != null && e.kind == 1) e.file else dir
        if (folder == null) {
            Thor.toast("PICK A FOLDER TO IMPORT")
            return
        }
        busy = "IMPORTING"
        Storage.io.execute {
            val d = Storage.copyFolderToPacks(folder)
            busy = ""
            Thor.toast("IMPORTED TO PACKS/${d.name}")
        }
    }

    fun xAction() {
        if (pick != null) { pickSelected(); return }
        val e = current()
        if (e != null && e.isFolder) loadFolderToBank()
        else if (e != null && e.kind == 0) loadToPad(Thor.cursor)
        else if (dir != null) loadFolderToBank()
    }

    fun yAction() {
        when (tab) {
            2 -> saveProject()
            3 -> importFolder()
            else -> saveBankAsPack()
        }
    }

    fun yLabel(): String = when (tab) {
        2 -> "SAVE NEW PROJECT"
        3 -> "IMPORT FOLDER TO PACKS"
        else -> "SAVE BANK ${Thor.bankName(Thor.bank)} AS PACK"
    }

    private fun countAudio(d: File): Int = d.listFiles()?.count { Storage.isAudio(it) } ?: 0

    private fun sizeStr(b: Long): String = when {
        b >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576f)
        else -> "${max(1L, b / 1024)} KB"
    }

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60000
        return when {
            m < 1 -> "JUST NOW"
            m < 60 -> "${m}M AGO"
            m < 1440 -> "${m / 60}H AGO"
            else -> "${m / 1440}D AGO"
        }
    }
}
