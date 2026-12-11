package com.merchdept.thor404

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import java.util.Random
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time engine: 48 voices -> 10 stereo bank channels (insert FX, level,
 * balance, delay/reverb sends) -> returns -> mic input channel (with its FX)
 * -> master (two stick FX, lo-fi, compressor, soft clip). Also runs the
 * sequencer clock, Roll, metronome and resampling. The UI only posts commands.
 */
class AudioEngine(val sr: Int) {

    private sealed class Cmd {
        class Trigger(val bank: Int, val pad: Int, val vel: Float, val loop: Boolean, val pitch: Int, val quantize: Boolean) : Cmd()
        class Region(val bank: Int, val pad: Int, val start: Int, val end: Int) : Cmd()
        class Many(val bank: Int, val pads: IntArray) : Cmd()
        class Release(val bank: Int, val pad: Int, val pitch: Int) : Cmd()
        object StopAll : Cmd()
        object StopLoops : Cmd()
        class Preview(val data: FloatArray) : Cmd()
        object StopPreview : Cmd()
        class DigPlay(val idx: Int, val data: FloatArray, val loop: Boolean) : Cmd()
        class DigStop(val idx: Int) : Cmd()
        class SynthPrev(val patch: Patch?, val bank: Int, val note: Int, val on: Boolean, val len: Int) : Cmd()
    }

    private class Voice {
        var data: FloatArray? = null
        var pos = 0.0
        var rate = 1.0
        var gain = 0f
        var end = 0
        var loopStart = 0
        var loop = false
        var bank = -1
        var pad = -1
        var pitch = 0
        var age = 0L
        var fade = -1
        var fadeLen = 96
        var delay = 0
        var releaseAt = -1
        /** CUTOFF: samples left (after delay) before another pad cuts this voice off; -1 = never. */
        var killIn = -1
        /** render() call this voice was started in (hits started together never cut each other). */
        var born = 0L
    }

    private class Pending {
        var active = false
        var time = 0
        var bank = 0
        var pad = 0
        var vel = 0f
        var pitch = 0
        var releaseAfter = -1
    }

    private val queue = ConcurrentLinkedQueue<Cmd>()
    private val voices = Array(48) { Voice() }
    private val pending = Array(512) { Pending() }
    private var ageCounter = 0L
    private var renderCount = 0L
    private val synthBorn = Array(10) { LongArray(Thor.PADS) { -1L } }
    private val block = 192
    private val rnd = Random()

    private val bankL = Array(10) { FloatArray(block) }
    /** NOVA instances for synth pads, created on first note (audio thread only). */
    private val synths = Array(10) { arrayOfNulls<SynthInst>(Thor.PADS) }
    /** Audition instrument for the synth page when the cursor pad is not a synth. */
    private var prevSynth: SynthInst? = null
    /** BRAKR loop player (plays into the current bank's channel). */
    val breaker = BreakPlayer(sr)
    private var prevPatch: Patch? = null
    private var prevBank = 0
    private val bankR = Array(10) { FloatArray(block) }
    private val direct = FloatArray(block)
    private val busA = FloatArray(block)
    private val busB = FloatArray(block)
    private val outL = FloatArray(block)
    // channel strips: EQ + compressor per strip, limiter on the master
    private val eqP = Array(Mix.STRIPS) { EqProc(sr) }
    private val dynP = Array(Mix.STRIPS) { DynProc(sr) }
    private val limP = LimProc(sr)
    private val retL = FloatArray(block)
    private val retR = FloatArray(block)
    private var histTick = 0
    private val outR = FloatArray(block)
    private val inL = FloatArray(block)
    private val inR = FloatArray(block)
    private val out = FloatArray(block * 2)

    @Volatile private var running = false
    private var thread: Thread? = null

    // Transport
    @Volatile var bpm = 92f
    @Volatile var metronome = false
    @Volatile var beat = 0
    private var freeBeat = 0.0
    private var beatClock = 0.0
    private var transport = false
    private var stepIdx = 0
    private var plStep = 0
    private var nextStep = 0.0
    private val clickHi = SampleFactory.click(sr, 1600f)
    private val clickLo = SampleFactory.click(sr, 1000f)

    // Roll
    private var rollCounter = 0.0
    @Volatile var rollName = "1/16"

    // Effects: stick slots, input slot, channel inserts
    val ctx = FxCtx(block)
    private val stick1 = FxSlot(block)
    private val stick2 = FxSlot(block)
    private val inputSlot = FxSlot(block)
    private val inserts = Array(Mix.INSERTS) { FxSlot(block) }
    private var lofiHold = 0f
    private var lofiHoldR = 0f
    private var lofiCount = 0

    // Sends
    private val dlL = FloatArray(sr * 3)
    private val dlR = FloatArray(sr * 3)
    private var dw = 0
    private var dDampL = 0f
    private var dDampR = 0f
    private val verb = Reverb(sr)


    // Meters and scope
    val scope = FloatArray(1024)
    @Volatile var scopeW = 0
    @Volatile var level = 0f
    @Volatile var inputLevel = 0f

    // Playhead readout for the editor
    @Volatile var watchBank = -1
    @Volatile var watchPad = -1
    @Volatile var watchPos = -1.0

    // Resample / input capture
    @Volatile private var capture = FloatArray(0)
    @Volatile private var capturing = false
    @Volatile private var captureLen = 0
    @Volatile private var inputOnly = false

    // ---- Public API (UI thread) ----------------------------------------

    fun start() {
        if (running) return
        running = true
        if (!Wavetables.ready) Thread({ Wavetables.buildAll() }, "thor404-wavetables").apply { priority = Thread.MIN_PRIORITY; start() }
        thread = Thread({ runLoop() }, "thor404-audio").apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    fun trigger(bank: Int, pad: Int, vel: Float, loop: Boolean, pitch: Int, quantize: Boolean = false) {
        queue.add(Cmd.Trigger(bank, pad, vel, loop, pitch, quantize))
    }

    fun triggerRegion(bank: Int, pad: Int, start: Int, end: Int) { queue.add(Cmd.Region(bank, pad, start, end)) }
    fun triggerMany(bank: Int, pads: IntArray) { queue.add(Cmd.Many(bank, pads)) }
    fun release(bank: Int, pad: Int, pitch: Int = Int.MIN_VALUE) { queue.add(Cmd.Release(bank, pad, pitch)) }
    fun stopAll() { queue.add(Cmd.StopAll) }
    fun stopLoops() { queue.add(Cmd.StopLoops) }
    fun preview(data: FloatArray) { queue.add(Cmd.Preview(data)) }
    fun stopPreview() { queue.add(Cmd.StopPreview) }

    /** Builds the effect on this thread and hands it to the audio thread. */
    fun setFx(target: Int, type: Int) {
        val fx = if (type >= 0) FxLib.create(type, sr) else null
        when (target) {
            0 -> stick1.fx = fx
            1 -> stick2.fx = fx
            2 -> inputSlot.fx = fx
            else -> inserts.getOrNull(target - 10)?.fx = fx
        }
    }

    fun readout(target: Int): String = when (target) {
        0 -> stick1.fx?.readout
        1 -> stick2.fx?.readout
        2 -> inputSlot.fx?.readout
        else -> inserts.getOrNull(target - 10)?.fx?.readout
    } ?: "OFF"

    /** Racy read for display only. */
    fun isLooping(bank: Int, pad: Int): Boolean {
        for (v in voices) if (v.data != null && v.loop && v.bank == bank && v.pad == pad && v.fade < 0) return true
        return false
    }

    fun startCapture(inputOnly: Boolean = false) {
        captureLen = 0
        this.inputOnly = inputOnly
        capture = FloatArray(sr * 300)
        capturing = true
    }

    fun stopCapture(): FloatArray {
        capturing = false
        val o = capture.copyOf(captureLen)
        capture = FloatArray(0)
        return o
    }

    // ---- Audio thread ----------------------------------------------------

    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(max(minBuf, block * 2 * 4 * 2))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            running = false
            Thor.toast("AUDIO OUTPUT FAILED")
            return
        }
        track.play()
        while (running) {
            try {
                render()
            } catch (e: Exception) {
                java.util.Arrays.fill(out, 0f)
            }
            track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
        }
        track.pause()
        track.flush()
        track.release()
    }

    private fun render() {
        renderCount++
        while (true) {
            val c = queue.poll() ?: break
            when (c) {
                is Cmd.Trigger -> {
                    if (c.quantize && transport) schedule(nextStep.toInt(), c.bank, c.pad, c.vel, c.pitch, -1)
                    else startPad(c.bank, c.pad, c.vel, c.pitch, c.loop, 0, -1)
                }
                is Cmd.Region -> startRegion(c.bank, c.pad, c.start, c.end)
                is Cmd.Many -> for (p in c.pads) startPad(c.bank, p, 0.85f, 0, false, 0, -1)
                is Cmd.Release -> {
                    for (v in voices) {
                        if (v.data != null && v.bank == c.bank && v.pad == c.pad && v.fade < 0 &&
                            (c.pitch == Int.MIN_VALUE || v.pitch == c.pitch)) fadeOut(v, sr / 40)
                    }
                    releaseSynth(c.bank, c.pad, c.pitch)
                }
                is Cmd.StopAll -> {
                    for (v in voices) if (v.data != null) fadeOut(v, 96)
                    for (row in synths) for (x in row) x?.allOff()
                    prevSynth?.allOff()
                }
                is Cmd.StopLoops -> for (v in voices) if (v.data != null && v.loop) fadeOut(v, 96)
                is Cmd.Preview -> {
                    for (v in voices) if (v.data != null && v.bank == PREVIEW) fadeOut(v, 96)
                    startVoice(c.data, 0, c.data.size, 0, false, 1.0, 0.8f, PREVIEW, PREVIEW, 0, 0, -1)
                }
                is Cmd.StopPreview -> for (v in voices) if (v.data != null && v.bank == PREVIEW) fadeOut(v, 96)
                is Cmd.DigPlay -> {
                    for (v in voices) if (v.data != null && v.bank == DIG && (v.pad == c.idx || c.idx < 0)) fadeOut(v, 96)
                    startVoice(c.data, 0, c.data.size, 0, c.loop, 1.0, 0.9f, DIG, c.idx, 0, 0, -1)
                }
                is Cmd.DigStop -> for (v in voices) if (v.data != null && v.bank == DIG && (c.idx < 0 || v.pad == c.idx)) fadeOut(v, 240)
                is Cmd.SynthPrev -> {
                    val inst = prevSynth ?: SynthInst(sr).also { prevSynth = it }
                    val pp = c.patch
                    if (pp == null) inst.allOff()
                    else if (c.on) {
                        if (pp !== prevPatch) inst.panic()
                        prevPatch = pp
                        prevBank = c.bank.coerceIn(0, 9)
                        inst.noteOn(pp, c.note, 0.85f, 0, c.len)
                    } else inst.noteOff(pp, c.note)
                }
            }
        }

        for (p in pending) {
            if (!p.active) continue
            if (p.time < block) {
                p.active = false
                startPad(p.bank, p.pad, p.vel, p.pitch, false, p.time, p.releaseAfter)
            } else {
                p.time -= block
            }
        }

        val spb = sr * 60.0 / (if (Seq.halfTime) bpm * 0.5f else bpm)
        val sps = spb / 4.0
        ctx.spb = spb
        ctx.beatPos = beatClock
        ctx.root = Key.root
        ctx.scale = Key.scale

        if (Seq.playing) {
            if (!transport) {
                transport = true
                stepIdx = 0
                nextStep = 0.0
                beatClock = 0.0
                ctx.beatPos = 0.0
                if (Seq.songMode && Seq.song.isNotEmpty()) {
                    Seq.songIndex = Seq.songFrom.coerceIn(0, Seq.song.size - 1)
                    Seq.current = Seq.song[Seq.songIndex].coerceIn(0, Seq.PATTERNS - 1)
                }
                Seq.songFrom = 0
                if (Playlist.active) {
                    plStep = Playlist.startStep.coerceIn(0, Playlist.end() - 1)
                    startPlaylistMid(plStep, 0, sps)
                }
            }
            if (Playlist.active) {
                var t = nextStep
                while (t < block) {
                    firePlaylist(plStep, t.toInt(), sps)
                    if (metronome && plStep % 4 == 0) {
                        startVoice(if (plStep % 16 == 0) clickHi else clickLo, 0, clickHi.size, 0, false, 1.0, 0.45f, CLICK, CLICK, 0, t.toInt(), -1)
                    }
                    beat = (plStep / 4) % 4
                    plStep++
                    if (plStep >= Playlist.end()) {
                        if (Playlist.loop) plStep = 0 else {
                            Seq.playing = false
                            Thor.toast("END OF PLAYLIST")
                            break
                        }
                    }
                    t += sps
                }
                nextStep = t - block
                Playlist.pos = (plStep - 1).coerceAtLeast(0) + (sps - nextStep) / sps
                Seq.stepPos = Playlist.pos % Seq.patterns[Seq.current].length
            } else {
            var t = nextStep
            while (t < block) {
                fireStep(stepIdx, t.toInt(), sps)
                if (metronome && stepIdx % 4 == 0) {
                    startVoice(if (stepIdx % 16 == 0) clickHi else clickLo, 0, clickHi.size, 0, false, 1.0, 0.45f, CLICK, CLICK, 0, t.toInt(), -1)
                }
                beat = (stepIdx / 4) % 4
                stepIdx++
                val pat = Seq.patterns[Seq.current]
                if (stepIdx >= pat.length) {
                    stepIdx = 0
                    if (Seq.songMode && Seq.song.isNotEmpty()) {
                        Seq.songIndex = (Seq.songIndex + 1) % Seq.song.size
                        Seq.current = Seq.song[Seq.songIndex].coerceIn(0, Seq.PATTERNS - 1)
                    } else if (Seq.queued >= 0) {
                        Seq.current = Seq.queued
                        Seq.queued = -1
                    }
                }
                t += sps
            }
            nextStep = t - block
            val len = Seq.patterns[Seq.current].length
            val last = (stepIdx - 1 + len) % len
            Seq.stepPos = last + (sps - nextStep) / sps
            }
        } else {
            // stopping: let long playlist audio fade instead of running on
            if (transport) for (v in voices) if (v.data != null && v.pad >= PL_PAD) fadeOut(v, 480)
            transport = false
            freeBeat += block
            if (freeBeat >= spb) {
                freeBeat -= spb
                beat = (beat + 1) % 4
                if (metronome) startVoice(if (beat == 0) clickHi else clickLo, 0, clickHi.size, 0, false, 1.0, 0.45f, CLICK, CLICK, 0, 0, -1)
            }
        }
        beatClock += block / spb

        if (Thor.roll) {
            val l2 = Thor.l2
            val steps = when {
                l2 < 0.1f -> 4.0
                l2 < 0.55f -> 6.0
                l2 < 0.85f -> 8.0
                else -> 12.0
            }
            rollName = when (steps) { 4.0 -> "1/16"; 6.0 -> "1/16T"; 8.0 -> "1/32"; else -> "1/32T" }
            val stepLen = spb / steps
            rollCounter += block
            if (rollCounter >= stepLen) {
                rollCounter %= stepLen
                val b = Thor.bank
                for (i in 0 until Thor.PADS) {
                    if (Thor.held[i] > 0) {
                        startPad(b, i, 0.85f, 0, false, 0, -1)
                        Thor.flash(i)
                    }
                }
            }
        } else {
            rollCounter = 0.0
        }

        // ---- Voices into stereo bank channels
        for (b in 0 until 10) {
            java.util.Arrays.fill(bankL[b], 0f)
            java.util.Arrays.fill(bankR[b], 0f)
        }
        java.util.Arrays.fill(direct, 0f)
        var watch = -1.0
        var watchAge = -1L
        val wb = watchBank
        val wp = watchPad
        for (v in voices) {
            val d = v.data ?: continue
            val isBank = v.bank in 0..9
            val bl = if (isBank) bankL[v.bank] else direct
            val br = if (isBank) bankR[v.bank] else direct
            val padMuted = isBank && v.pad in 0..15 && Thor.pads[v.bank][v.pad].mute
            val g = if (padMuted) 0f else v.gain
            var i = 0
            if (v.delay > 0) {
                i = min(v.delay, block)
                v.delay -= i
                if (i >= block) continue
            }
            val lastIdx = d.size - 1
            while (i < block) {
                if (v.releaseAt >= 0) {
                    if (v.releaseAt == 0 && v.fade < 0) fadeOut(v, sr / 40)
                    v.releaseAt--
                }
                if (v.killIn >= 0) {
                    if (v.killIn == 0 && v.fade < 0) fadeOut(v, 96)
                    v.killIn--
                }
                if (v.pos >= v.end) {
                    if (v.loop && v.end - v.loopStart > 16) {
                        v.pos = v.loopStart + (v.pos - v.end)
                    } else {
                        v.data = null
                        break
                    }
                }
                if (v.pos < 0) v.pos = 0.0
                val k = v.pos.toInt()
                val fr = (v.pos - k).toFloat()
                val a = d[min(k, lastIdx)]
                var s = (a + (d[min(k + 1, lastIdx)] - a) * fr) * g
                if (v.fade >= 0) {
                    s *= v.fade / v.fadeLen.toFloat()
                    if (v.fade == 0) {
                        v.data = null
                        break
                    }
                    v.fade--
                }
                if (isBank) {
                    bl[i] += s
                    br[i] += s
                } else {
                    bl[i] += s
                }
                v.pos += v.rate
                i++
            }
            if (v.bank == wb && v.pad == wp && v.data != null && v.age > watchAge) {
                watch = v.pos
                watchAge = v.age
            }
        }
        watchPos = watch
        var dp = 0
        for (v in voices) if (v.data != null && v.bank == DIG && v.pad in 0..15 && v.fade < 0) dp = dp or (1 shl v.pad)
        digPlaying = dp

        // ---- NOVA synth pads into their bank channels
        for (b in 0 until 10) {
            val row = synths[b]
            for (i in row.indices) {
                val inst = row[i] ?: continue
                val pad = Thor.pads[b][i]
                val patch = pad.synth
                if (patch == null) { inst.panic(); continue }
                if (inst.idle) continue
                inst.render(patch, bankL[b], bankR[b], block, if (pad.mute) 0f else pad.gain, spb)
            }
        }
        val ps = prevSynth
        val pp = prevPatch
        if (ps != null && pp != null && !ps.idle) ps.render(pp, bankL[prevBank], bankR[prevBank], block, 1f, spb)
        val bb = Thor.bank.coerceIn(0, 9)
        breaker.render(bankL[bb], bankR[bb], block, spb, transport, beatClock - block / spb)

        // ---- Channels -> master and sends
        java.util.Arrays.fill(outL, 0f)
        java.util.Arrays.fill(outR, 0f)
        java.util.Arrays.fill(busA, 0f)
        java.util.Arrays.fill(busB, 0f)
        var anySolo = false
        for (b in 0 until 10) if (Mix.solo[b]) anySolo = true
        for (b in 0 until 10) {
            val l = bankL[b]
            val r = bankR[b]
            if (Mix.insert[b] >= 0) inserts[b].process(l, r, block, Mix.insertX[b], Mix.insertY[b], true, ctx)
            val b2 = b + Mix.SLOT2
            if (Mix.insert[b2] >= 0) inserts[b2].process(l, r, block, Mix.insertX[b2], Mix.insertY[b2], true, ctx)
            strip(b, l, r)
            val on = if (Mix.mute[b] || (anySolo && !Mix.solo[b])) 0f else 1f
            val lvl = Mix.level[b] * on
            val pan = Mix.pan[b]
            val gl = lvl * (if (pan > 0f) 1f - pan else 1f)
            val gr = lvl * (if (pan < 0f) 1f + pan else 1f)
            val sa = Mix.sendA[b] * lvl
            val sb = Mix.sendB[b] * lvl
            var pk = 0f
            for (i in 0 until block) {
                val a = l[i]
                val c = r[i]
                outL[i] += a * gl
                outR[i] += c * gr
                val m = (a + c) * 0.5f
                busA[i] += m * sa
                busB[i] += m * sb
                val ax = max(abs(a), abs(c))
                if (ax > pk) pk = ax
            }
            Mix.meter[b] = max(pk * lvl, Mix.meter[b] * 0.9f)
        }
        // vocoder carrier: the music before the master FX
        for (i in 0 until block) ctx.carrier[i] = (outL[i] + outR[i]) * 0.5f

        val dTime = (spb * Mix.DELAY_BEATS[Mix.delayDiv.coerceIn(0, 3)]).toInt().coerceIn(1, dlL.size - 1)
        val fb = Mix.delayFb.coerceIn(0f, 0.92f)
        val aOn = if (Mix.mute[Mix.SEND_A]) 0f else Mix.level[Mix.SEND_A]
        var apk = 0f
        for (i in 0 until block) {
            val r = (dw - dTime + dlL.size) % dlL.size
            val yl = dlL[r]
            val yr = dlR[r]
            dDampL += 0.45f * (yr - dDampL)
            dDampR += 0.45f * (yl - dDampR)
            dlL[dw] = busA[i] + dDampL * fb
            dlR[dw] = dDampR * fb
            dw = (dw + 1) % dlL.size
            retL[i] = yl
            retR[i] = yr
        }
        strip(Mix.SEND_A, retL, retR)
        for (i in 0 until block) {
            outL[i] += retL[i] * aOn
            outR[i] += retR[i] * aOn
            val ay = abs(retL[i]) + abs(retR[i])
            if (ay > apk) apk = ay
        }
        Mix.meter[Mix.SEND_A] = max(apk * 0.5f * aOn, Mix.meter[Mix.SEND_A] * 0.9f)

        val bOn = if (Mix.mute[Mix.SEND_B]) 0f else Mix.level[Mix.SEND_B]
        verb.room = 0.7f + 0.27f * Mix.reverbSize
        var bpk = 0f
        for (i in 0 until block) {
            verb.process(busB[i])
            retL[i] = verb.outL
            retR[i] = verb.outR
        }
        strip(Mix.SEND_B, retL, retR)
        for (i in 0 until block) {
            outL[i] += retL[i] * bOn
            outR[i] += retR[i] * bOn
            val ay = abs(retL[i])
            if (ay > bpk) bpk = ay
        }
        Mix.meter[Mix.SEND_B] = max(bpk * bOn, Mix.meter[Mix.SEND_B] * 0.9f)

        // ---- Mic input channel (monitoring + input FX)
        var ipk = 0f
        val monitoring = InputMon.on
        if (monitoring) {
            InputMon.pull(inL, block)
            System.arraycopy(inL, 0, inR, 0, block)
            if (FxCfg.inputFx >= 0) inputSlot.process(inL, inR, block, FxCfg.inputX, FxCfg.inputY, true, ctx)
            val il = FxCfg.inputLevel
            for (i in 0 until block) {
                outL[i] += inL[i] * il
                outR[i] += inR[i] * il
                val a = abs(inL[i])
                if (a > ipk) ipk = a
            }
        }
        inputLevel = max(ipk, inputLevel * 0.9f)

        // ---- Master FX 1..3 (whole mix, before the stick FX)
        for (k in 0 until 3) {
            val n = Mix.MFX + k
            if (Mix.insert[n] >= 0) inserts[n].process(outL, outR, block, Mix.insertX[n], Mix.insertY[n], true, ctx)
        }

        // ---- Master
        val on1 = Thor.fx1Latch || sqrt(Thor.fx1x * Thor.fx1x + Thor.fx1y * Thor.fx1y) > 0.12f
        val on2 = Thor.fx2Latch || sqrt(Thor.fx2x * Thor.fx2x + Thor.fx2y * Thor.fx2y) > 0.12f
        stick1.process(outL, outR, block, Thor.fx1x, Thor.fx1y, on1, ctx)
        stick2.process(outL, outR, block, Thor.fx2x, Thor.fx2y, on2, ctx)

        val crush = Thor.r2
        val crushOn = crush > 0.03f
        val levels = 2f.pow(16f - crush * 12f)
        val decim = 1 + (crush * 12f).toInt()

        val mOn = if (Mix.mute[Mix.MASTER]) 0f else Mix.level[Mix.MASTER]

        // direct (previews) + the R2 crusher, then the master strip: EQ, compressor, level, limiter
        for (i in 0 until block) {
            var l = outL[i] + direct[i]
            var r = outR[i] + direct[i]
            if (crushOn) {
                if (lofiCount <= 0) {
                    lofiHold = (l * levels).roundToInt() / levels
                    lofiHoldR = (r * levels).roundToInt() / levels
                    lofiCount = decim
                }
                lofiCount--
                l = lofiHold
                r = lofiHoldR
            }
            outL[i] = l
            outR[i] = r
        }
        strip(Mix.MASTER, outL, outR)
        for (i in 0 until block) {
            outL[i] *= mOn
            outR[i] *= mOn
        }
        val lim = Mix.lim
        if (lim.on) {
            limP.process(lim, outL, outR, block)
            Mix.limGr = limP.gr
        } else {
            for (i in 0 until block) {
                outL[i] = softClip(outL[i])
                outR[i] = softClip(outR[i])
            }
            Mix.limGr = 0f
        }

        var peak = 0f
        var sq = 0f
        var sw = scopeW
        val cap = capture
        val inOnly = inputOnly
        for (i in 0 until block) {
            var l = outL[i]
            var r = outR[i]
            if (l.isNaN() || r.isNaN() || l.isInfinite() || r.isInfinite()) { l = 0f; r = 0f }
            val m = (l + r) * 0.5f
            if (capturing && captureLen < cap.size) {
                cap[captureLen] = if (inOnly) (inL[i] + inR[i]) * 0.5f else m
                captureLen++
            }
            val a = max(abs(l), abs(r))
            if (a > peak) peak = a
            sq += m * m
            scope[sw] = m
            sw = (sw + 1) and 1023
            out[2 * i] = l
            out[2 * i + 1] = r
        }
        scopeW = sw
        level = max(peak, level * 0.92f)
        Mix.meter[Mix.MASTER] = level
        Mix.limOut = max(peak, Mix.limOut * 0.9f)
        Mix.rms = Mix.rms * 0.97f + 0.03f * sqrt(sq / block)
        // limiter history (about 4 per second at 48 kHz / 192 = 250 blocks a second, every 2nd block)
        if ((histTick and 1) == 0) {
            val w = Mix.limW
            Mix.limPk[w] = peak
            Mix.limHGr[w] = Mix.limGr
            Mix.limW = (w + 1) % Mix.HIST
        }
        histTick++
    }

    /** EQ and compressor for one strip, plus the selected strip's analyzer and history feeds. */
    private fun strip(s: Int, l: FloatArray, r: FloatArray) {
        eqP[s].process(Mix.eq[s], l, r, block)
        if (s == Mix.sel) {
            var w = Mix.selScopeW
            val sc = Mix.selScope
            for (i in 0 until block) {
                sc[w] = (l[i] + r[i]) * 0.5f
                w = (w + 1) and 2047
            }
            Mix.selScopeW = w
        }
        val d = dynP[s]
        d.process(Mix.dyn[s], l, r, block)
        Mix.gr[s] = d.gr
        if (s == Mix.sel && (histTick and 1) == 0) {
            val w = Mix.histW
            var pk = 0f
            for (i in 0 until block) { val a = max(abs(l[i]), abs(r[i])); if (a > pk) pk = a }
            Mix.histIn[w] = if (Mix.dyn[s].on) d.inDb else MixMath.db(pk)
            Mix.histGr[w] = d.gr
            Mix.histW = (w + 1) % Mix.HIST
        }
    }

    private fun fireStep(step: Int, off: Int, sps: Double) = fireEvents(Seq.patterns[Seq.current], step, off, sps)

    // ---- Playlist playback

    private fun firePlaylist(step: Int, off: Int, sps: Double) {
        val cl = Playlist.clips
        for (c in cl) {
            if (c.mute || Playlist.trackMute[c.track.coerceIn(0, Playlist.TRACKS - 1)]) continue
            if (step < c.start || step >= c.end) continue
            if (c.kind == Clip.PATTERN) {
                val pat = Seq.patterns[c.pattern.coerceIn(0, Seq.PATTERNS - 1)]
                val l = pat.length.coerceAtLeast(1)
                fireEvents(pat, (step - c.start + c.offset) % l, off, sps)
            } else if (step == c.start) startClip(c, 0.0, off, sps)
        }
    }

    /** Starting in the middle of the arrangement: pick up audio clips already under way. */
    private fun startPlaylistMid(step: Int, off: Int, sps: Double) {
        for (c in Playlist.clips) {
            if (!c.isAudio || c.mute || Playlist.trackMute[c.track.coerceIn(0, Playlist.TRACKS - 1)]) continue
            if (step > c.start && step < c.end) startClip(c, (step - c.start).toDouble(), off, sps)
        }
    }

    private fun startClip(c: Clip, intoSteps: Double, delay: Int, sps: Double) {
        val src = Playlist.source(c) ?: return
        val data = src.first
        val s0 = (src.second + (c.offset + intoSteps) * sps).toInt().coerceIn(0, data.size)
        val s1 = minOf(src.third, (src.second + (c.offset + c.len) * sps).toInt()).coerceIn(0, data.size)
        if (s1 - s0 < 2) return
        val gain = if (c.kind == Clip.PAD) Thor.pads[c.bank][c.pad].gain else 0.9f
        val track = c.track.coerceIn(0, Playlist.TRACKS - 1)
        startVoice(data, s0, s1, s0, false, 1.0, gain, Playlist.route[track].coerceIn(0, 9), PL_PAD + track, 0, delay,
            (s1 - s0 - sr / 40).coerceAtLeast(0))
    }

    private fun fireEvents(pat: Pattern, step: Int, off: Int, sps: Double) {
        // MPC-style swing: SWING% is the share of each 8th-note pair the first 16th gets, so the off-beat 16th
        // lands (swing - 50) / 50 of a step late: 50% straight, ~66% triplet feel, 75% half a step late.
        val swingDelay = if (step % 2 == 1) ((Seq.swing - 50) / 50.0 * sps).toInt() else 0
        for (e in pat.events) {
            if (e.step != step) continue
            if (e.prob < 100 && rnd.nextInt(100) >= e.prob) continue
            val d = max(0, off + swingDelay + (e.micro * sps / 24.0).toInt())
            val pad = Thor.pads[e.bank][e.pad]
            val rel = if (pad.mode == 1 || pad.chromatic || pad.isSynth) (e.len * sps).toInt() else -1
            schedule(d, e.bank, e.pad, e.vel, e.pitch, rel)
        }
    }

    private fun schedule(d: Int, bank: Int, pad: Int, vel: Float, pitch: Int, rel: Int) {
        if (d < block) {
            startPad(bank, pad, vel, pitch, false, d, rel)
            return
        }
        for (p in pending) {
            if (!p.active) {
                p.active = true
                p.time = d - block
                p.bank = bank
                p.pad = pad
                p.vel = vel
                p.pitch = pitch
                p.releaseAfter = rel
                return
            }
        }
    }

    private fun synthNote(p: Pad, pitch: Int) = (60 + p.pitch.roundToInt() + pitch).coerceIn(0, 127)

    private fun startPad(bank: Int, pad: Int, vel: Float, pitch: Int, loopToggle: Boolean, delay: Int, releaseAfter: Int) {
        val p = Thor.pads[bank][pad]
        if (Thor.cutoff && bank in 0..9 && pad in 0 until Thor.PADS) cutOff(bank, delay)
        val patch = p.synth
        if (patch != null) {
            if (bank !in 0..9 || pad !in 0 until Thor.PADS) return
            val inst = synths[bank][pad] ?: SynthInst(sr).also { synths[bank][pad] = it }
            inst.noteOn(patch, synthNote(p, pitch), vel, delay, releaseAfter)
            synthBorn[bank][pad] = renderCount
            return
        }
        val s = p.sample ?: return
        val size = s.data.size
        if (size < 2) return
        val start = p.start.coerceIn(0, size - 2)
        var end = p.end
        if (end <= start + 1 || end > size) end = size
        if (!p.chromatic) {
            var wasLooping = false
            for (v in voices) {
                if (v.data != null && v.bank == bank && v.pad == pad && v.fade < 0) {
                    if (v.loop) wasLooping = true
                    fadeOut(v, 96)
                }
            }
            if (loopToggle && wasLooping) return
        }
        val loop = loopToggle || p.mode == 2
        val ls = if (p.mode == 2) p.loopStart.coerceIn(start, end - 2) else start
        val rate = 2.0.pow((p.pitch + pitch) / 12.0)
        startVoice(s.data, start, end, ls, loop, rate, vel * p.gain, bank, pad, pitch, delay, releaseAfter)
    }

    /**
     * CUTOFF: a new pad hit at [delay] cuts every pad sound already going (in practice the last pad played),
     * including the same pad, which then starts again from the top. Hits that start together (same step,
     * same block) don't cut each other, so a kick and a hat on one step both play.
     * In BANK mode only pads in the same bank as the new hit get cut.
     */
    private fun cutOff(bank: Int, delay: Int) {
        val only = if (Thor.cutoffMode == 2) bank else -1
        for (v in voices) {
            if (v.data == null || v.bank !in 0..9 || v.pad !in 0 until Thor.PADS || v.fade >= 0) continue
            if (only >= 0 && v.bank != only) continue
            if (v.born == renderCount && v.delay >= delay) continue
            val k = max(0, delay - v.delay)
            v.killIn = if (v.killIn >= 0) min(v.killIn, k) else k
        }
        for (b in 0 until 10) for (op in 0 until Thor.PADS) {
            if (only >= 0 && b != only) continue
            val inst = synths[b][op] ?: continue
            if (synthBorn[b][op] >= 0 && synthBorn[b][op] < renderCount) { inst.allOff(); synthBorn[b][op] = -1L }
        }
    }

    private fun releaseSynth(bank: Int, pad: Int, pitch: Int) {
        if (bank !in 0..9 || pad !in 0 until Thor.PADS) return
        val p = Thor.pads[bank][pad]
        val patch = p.synth ?: return
        // a quantized hit still waiting to start gets a short gate instead of hanging
        for (q in pending) if (q.active && q.bank == bank && q.pad == pad && q.releaseAfter < 0) q.releaseAfter = sr / 12
        synths[bank][pad]?.noteOff(patch, synthNote(p, if (pitch == Int.MIN_VALUE) 0 else pitch))
    }

    /** Live level of a synth pad (for meters). */
    fun synthLevel(bank: Int, pad: Int): Float = synths.getOrNull(bank)?.getOrNull(pad)?.level ?: 0f
    fun synthVoices(bank: Int, pad: Int): Int = synths.getOrNull(bank)?.getOrNull(pad)?.activeVoices ?: 0

    /** DIG page: play chop [idx] (looping or once); a new play on the same pad replaces it. */
    fun digPlay(idx: Int, data: FloatArray, loop: Boolean) { queue.add(Cmd.DigPlay(idx, data, loop)) }
    fun digStop(idx: Int) { queue.add(Cmd.DigStop(idx)) }
    fun digStopAll() { queue.add(Cmd.DigStop(-1)) }
    /** Which DIG pads are sounding (bit i = pad i), for the UI. */
    @Volatile var digPlaying = 0

    /** Synth page audition (patch = null releases everything). len > 0 auto-releases after len samples. */
    fun synthPreview(patch: Patch?, bank: Int, note: Int, on: Boolean, len: Int = -1) { queue.add(Cmd.SynthPrev(patch, bank, note, on, len)) }
    val previewLevel: Float get() = prevSynth?.level ?: 0f

    /** Toggle the arpeggiator latch on a synth pad. */
    fun synthLatch(bank: Int, pad: Int, on: Boolean) {
        if (bank !in 0..9 || pad !in 0 until Thor.PADS) { prevSynth?.latch = on; return }
        (synths[bank][pad] ?: SynthInst(sr).also { synths[bank][pad] = it }).latch = on
    }
    fun synthLatched(bank: Int, pad: Int): Boolean = synths.getOrNull(bank)?.getOrNull(pad)?.latch ?: false

    private fun startRegion(bank: Int, pad: Int, start: Int, end: Int) {
        val p = Thor.pads[bank][pad]
        val s = p.sample ?: return
        val a = start.coerceIn(0, s.data.size - 1)
        val b = end.coerceIn(a + 1, s.data.size)
        for (v in voices) if (v.data != null && v.bank == bank && v.pad == pad) fadeOut(v, 96)
        startVoice(s.data, a, b, a, false, 2.0.pow(p.pitch / 12.0), 0.85f * p.gain, bank, pad, 0, 0, -1)
    }

    private fun startVoice(d: FloatArray, start: Int, end: Int, loopStart: Int, loop: Boolean, rate: Double,
                           gain: Float, bank: Int, pad: Int, pitch: Int, delay: Int, releaseAfter: Int) {
        var best = voices[0]
        for (v in voices) {
            if (v.data == null) {
                best = v
                break
            }
            if (v.age < best.age) best = v
        }
        best.data = d
        best.pos = start.toDouble()
        best.rate = rate
        best.gain = gain
        best.end = end
        best.loopStart = loopStart
        best.loop = loop
        best.bank = bank
        best.pad = pad
        best.pitch = pitch
        best.fade = -1
        best.fadeLen = 96
        best.delay = delay
        best.releaseAt = releaseAfter
        best.killIn = -1
        best.born = renderCount
        best.age = ++ageCounter
    }

    private fun fadeOut(v: Voice, len: Int) {
        if (v.fade >= 0 && v.fade < len) return
        v.fadeLen = max(1, len)
        v.fade = v.fadeLen
    }

    private fun softClip(x: Float): Float {
        val c = x.coerceIn(-3f, 3f)
        return c * (27f + c * c) / (27f + 9f * c * c)
    }

    companion object {
        private const val PREVIEW = -3
        /** DIG page pads play straight to the master (not through a bank channel). */
        private const val DIG = -4
        /** Playlist audio voices use pad ids from here up (100 + track). */
        private const val PL_PAD = 100
        private const val CLICK = -2
    }
}
