package com.merchdept.thor404

import android.graphics.Paint
import android.view.KeyEvent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * FORECAST page. Top: the sky over the chosen city (animated from the real weather), the weather
 * readings and what each one does to the sound, and the patch it makes. Bottom: city, places,
 * FREEZE, DEPTH / TEXTURE, a two-octave keyboard, presets and MAKE SYNTH.
 * While FROZEN you can drag any reading to make your own weather.
 */
class ForecastUI : ModeUI() {
    private val top = CtlSet()
    private val bot = CtlSet()
    val wheel = WheelPicker()
    var weather = Forecast.Weather()
    private var target = Patch()
    private val scratch = Patch("FORECAST", CAT)
    @Volatile private var fetching = false
    private var fetchedAt = 0L
    private var lastErr = ""
    var frozen = false
    var depth = 0.8f
    var texture = 0.5f
    private var octave = 0
    private var started = false
    /** Is the current place starred (cached; refreshed when the place changes). */
    private var fav = false
    private fun checkFav() { fav = try { Forecast.isFavorite(weather) } catch (e: Exception) { false } }

    companion object { const val CAT = 30 }

    private val onPad: Boolean get() = Thor.cursorPad.synth?.cat == CAT
    private fun patch(): Patch = if (onPad) Thor.cursorPad.synth!! else scratch

    private fun regen(snap: Boolean) {
        target = Forecast.patchFor(weather, depth, texture)
        target.cat = CAT
        if (snap) { val p = patch(); p.copyFrom(target); if (onPad) Thor.cursorPad.name = target.name }
    }

    override fun onEnter() {
        if (!started) {
            started = true
            regen(true)
            refresh(true)
        } else regen(false)
        checkFav()
        if (!onPad) Thor.toast("FORECAST · MAKE SYNTH PUTS ${weather.city} ON ${Thor.cursorPad.label}")
    }

    // ---------------------------------------------------------------- weather

    private fun refresh(announce: Boolean) {
        if (fetching) return
        fetching = true
        val w0 = weather.copy()
        Thread {
            try {
                val w = Forecast.fetch(w0)
                val changed = !Forecast.same(w, weather)
                weather = w
                lastErr = ""
                fetchedAt = System.currentTimeMillis()
                regen(false)
                if (announce || changed) Thor.toast("${w.city} · ${Forecast.sky(w.code)} · ${w.temp.roundToInt()}°C")
            } catch (e: Exception) {
                lastErr = "NO SIGNAL"
                if (announce) Thor.toast("COULDN'T GET THE WEATHER · PLAYING THE LAST ONE")
            }
            fetching = false
        }.start()
    }

    private fun goCity(name: String) {
        if (fetching) return
        fetching = true
        Thor.toast("LOOKING FOR $name")
        Thread {
            try {
                val w = Forecast.find(name)
                weather = w
                checkFav()
                frozen = false
                lastErr = ""
                fetchedAt = System.currentTimeMillis()
                regen(true)
                audition()
                Thor.toast("${w.city}, ${w.country} · ${Forecast.sky(w.code)} · ${w.temp.roundToInt()}°C")
            } catch (e: IllegalArgumentException) {
                Thor.toast(e.message ?: "NOT FOUND")
            } catch (e: Exception) {
                lastErr = "NO SIGNAL"
                Thor.toast("NO SIGNAL · CHECK THE CONNECTION")
            }
            fetching = false
        }.start()
    }

    /** A starred place: straight to its weather (no search needed). */
    private fun goPlace(pl: Forecast.Place) {
        if (fetching) return
        fetching = true
        Thor.toast("GETTING ${pl.city}")
        Thread {
            try {
                val w = Forecast.fetch(Forecast.Weather(city = pl.city, country = pl.country, lat = pl.lat, lon = pl.lon))
                weather = w
                fav = true
                frozen = false
                lastErr = ""
                fetchedAt = System.currentTimeMillis()
                regen(true)
                audition()
                Thor.toast("FAV ${w.city} · ${Forecast.sky(w.code)} · ${w.temp.roundToInt()}°C")
            } catch (e: Exception) {
                lastErr = "NO SIGNAL"
                Thor.toast("NO SIGNAL · CHECK THE CONNECTION")
            }
            fetching = false
        }.start()
    }

    private fun toggleFav() {
        try {
            fav = Forecast.toggleFavorite(weather)
            Thor.toast(if (fav) "${weather.city} ADDED TO FAVORITES" else "${weather.city} REMOVED FROM FAVORITES")
        } catch (e: Exception) { Thor.toast("COULDN'T SAVE FAVORITES") }
    }

    private fun savePreset() {
        Modes.rename.openText("NAME THIS PRESET", "${weather.city} ${Forecast.sky(weather.code)}") { name ->
            try {
                val existed = Forecast.presets().any { it.nameWithoutExtension == name }
                Forecast.savePreset(name, weather, depth, texture, octave)
                Thor.toast(if (existed) "SAVED OVER $name" else "SAVED $name · IN PRESETS")
            } catch (e: Exception) { Thor.toast("COULDN'T SAVE") }
        }
    }

    override fun tick(now: Long, dt: Float) {
        wheel.tick(dt)
        if (!started) return
        // live: refresh every 10 minutes and morph the sound slowly toward the new weather
        if (!frozen && !fetching && System.currentTimeMillis() - fetchedAt > 10 * 60_000L && fetchedAt > 0) refresh(false)
        val p = patch()
        val k = (dt * 0.25f).coerceAtMost(1f)
        for (i in 0 until P.COUNT) {
            val kd = P.defs[i].kind
            if (kd == P.INT || kd == P.BOOL) p[i] = target[i]
            else if (abs(p[i] - target[i]) > 1e-4f) p[i] += (target[i] - p[i]) * k
        }
        if (p.name != target.name && !onPad) p.name = target.name
    }

    // ---------------------------------------------------------------- top screen

    private fun drawSky(g: Gfx, l: Float, t: Float, r: Float, b: Float, now: Long) {
        val w = weather
        val k = Forecast.kind(w.code)
        val sec = now / 1000f
        val skyCol = when {
            !w.day -> 0xFF0B1020.toInt()
            k == 5 -> 0xFF2A2833.toInt()
            k == 3 || k == 2 -> 0xFF3A4250.toInt()
            k == 4 -> 0xFF8C98A8.toInt()
            k == 1 -> 0xFF59708A.toInt()
            else -> 0xFF2F86C8.toInt()
        }
        g.box(l, t, r, b, skyCol, 10f)
        g.c.save()
        g.c.clipRect(l, t, r, b)
        // sun / moon
        val cx = r - 90f
        val cy = t + 70f
        if (w.day) {
            if (k <= 1) { g.circle(cx, cy, 36f, 0xFFFFD25A.toInt()); for (a in 0 until 8) { val an = a * PI / 4 + sec * 0.2; g.line(cx + (cos(an) * 44).toFloat(), cy + (sin(an) * 44).toFloat(), cx + (cos(an) * 56).toFloat(), cy + (sin(an) * 56).toFloat(), 0xFFFFD25A.toInt(), 3f) } }
        } else {
            g.circle(cx, cy, 30f, 0xFFE8E4D0.toInt()); g.circle(cx + 12f, cy - 8f, 26f, skyCol)
            val rnd = java.util.Random(7)
            for (i in 0 until 26) g.circle(l + rnd.nextFloat() * (r - l), t + rnd.nextFloat() * (b - t) * 0.6f, 1.2f, Pal.alpha(0xFFFFFFFF.toInt(), 90 + ((sin(sec * 2 + i) + 1) * 60).toInt()))
        }
        // clouds drift with the wind
        val nClouds = (w.cloud / 100f * 7).roundToInt()
        val drift = (w.wind * 3f + 8f) * (if (Forecast.compass(w.dir).contains('E')) -1f else 1f)
        val cc = if (k == 5 || k == 3) 0xFF6F7480.toInt() else if (w.day) 0xFFF2F4F8.toInt() else 0xFF2A3046.toInt()
        for (i in 0 until nClouds) {
            val span = r - l + 200f
            val x = l - 100f + ((i * 173f + sec * drift) % span + span) % span
            val y = t + 40f + (i * 37 % 120)
            for (j in 0 until 4) g.circle(x + j * 26f, y + (if (j % 2 == 0) 0f else -12f), 24f + (j % 2) * 8f, Pal.alpha(cc, 225))
        }
        // fog
        if (k == 2) for (i in 0 until 5) { val y = t + 90f + i * 40f; g.box(l, y + sin(sec + i) * 6f, r, y + 22f + sin(sec + i) * 6f, Pal.alpha(0xFFCFD6DF.toInt(), 70), 10f) }
        // rain / snow
        val drops = when (k) { 3 -> (40 + w.precip * 60).toInt().coerceAtMost(160); 5 -> 140; 4 -> 70; else -> (w.precip * 40).toInt() }
        val slant = w.wind * 0.4f * (if (Forecast.compass(w.dir).contains('E')) -1f else 1f)
        val rnd = java.util.Random(3)
        for (i in 0 until drops) {
            val x0 = l + rnd.nextFloat() * (r - l)
            val sp = if (k == 4) 30f + rnd.nextFloat() * 20f else 260f + rnd.nextFloat() * 160f
            val y = t + ((rnd.nextFloat() * (b - t) + sec * sp) % (b - t))
            val x = x0 + slant * (y - t) / 100f
            if (k == 4) g.circle(((x - l) % (r - l) + (r - l)) % (r - l) + l + sin(sec * 2 + i) * 4f, y, 2.2f, 0xFFFFFFFF.toInt())
            else g.line(x, y, x + slant * 0.12f, y + 12f, Pal.alpha(0xFFB8D4FF.toInt(), 170), 1.5f)
        }
        // wind streaks
        val streaks = (w.wind / 8f).toInt().coerceAtMost(10)
        for (i in 0 until streaks) {
            val y = t + 60f + i * 21f
            val span = r - l
            val x = l + ((i * 97f + sec * (120f + w.gust * 6f)) % span)
            g.line(x, y, x + 40f + w.gust, y, Pal.alpha(0xFFFFFFFF.toInt(), 70), 2f)
        }
        // lightning
        if (k == 5 && (now / 140) % 23 == 0L) { g.rect(l, t, r, b, Pal.alpha(0xFFFFFFFF.toInt(), 90)); val x = l + (now / 3220 % 5) * 90f + 80f; g.line(x, t, x - 30f, t + 90f, 0xFFFFF7B0.toInt(), 4f); g.line(x - 30f, t + 90f, x + 10f, t + 100f, 0xFFFFF7B0.toInt(), 4f); g.line(x + 10f, t + 100f, x - 20f, t + 200f, 0xFFFFF7B0.toInt(), 4f) }
        g.c.restore()
        // text
        g.box(l + 12f, b - 112f, l + 360f, b - 12f, Pal.alpha(0xFF000000.toInt(), 120), 8f)
        if (fav) W.star(g, l + 38f, b - 80f, 13f, 0xFFFFD25A.toInt(), true)
        g.pixel(w.city, l + (if (fav) 58f else 24f), b - 66f, 40f, if (fav) 0xFFFFD25A.toInt() else 0xFFFFFFFF.toInt())
        g.label("${w.country} · ${Forecast.sky(w.code)} · ${if (w.day) "DAY" else "NIGHT"}", l + 26f, b - 44f, 11f, 0xFFDDE6F0.toInt(), bold = true)
        val badge = when { fetching -> "UPDATING…"; frozen -> "FROZEN"; lastErr.isNotEmpty() -> "NO SIGNAL · LAST WEATHER"; fetchedAt > 0 -> "LIVE · ${((System.currentTimeMillis() - fetchedAt) / 60000)} MIN AGO"; else -> "OFFLINE" }
        g.label(badge, l + 26f, b - 24f, 10f, if (frozen) 0xFF8FD3FF.toInt() else if (lastErr.isNotEmpty()) Pal.RED else 0xFFB8F5B0.toInt(), bold = true)
        g.pixel("${w.temp.roundToInt()}°", r - 24f, b - 26f, 64f, 0xFFFFFFFF.toInt(), Paint.Align.RIGHT)
    }

    private class Row(val name: String, val value: String, val route: String, val get: () -> Float, val set: (Float) -> Unit, val tap: (() -> Unit)? = null)

    private fun rows(): List<Row> {
        val w = weather
        val codes = intArrayOf(0, 2, 3, 45, 61, 71, 95)
        fun ed(f: () -> Unit) { f(); regen(false) }
        return listOf(
            Row("TEMP", "${"%.1f".format(w.temp)}°C", "brightness + wave", { (w.temp + 20f) / 65f }, { v -> ed { w.temp = -20f + v * 65f } }),
            Row("HUMIDITY", "${w.humid.roundToInt()}%", "reverb, chorus, tails", { w.humid / 100f }, { v -> ed { w.humid = v * 100f } }),
            Row("WIND", "${w.wind.roundToInt()} km/h ${Forecast.compass(w.dir)}", "wind layer + wobble", { w.wind / 80f }, { v -> ed { w.wind = v * 80f } }),
            Row("GUSTS", "${w.gust.roundToInt()} km/h", "gust speed + detune", { w.gust / 120f }, { v -> ed { w.gust = v * 120f } }),
            Row("DIRECTION", "${w.dir.roundToInt()}° · ${Forecast.intervalName(w)}", "osc B interval", { w.dir / 360f }, { v -> ed { w.dir = v * 360f } }),
            Row("RAIN", "${"%.1f".format(w.precip)} mm", "rain layer + echoes", { w.precip / 10f }, { v -> ed { w.precip = v * 10f } }),
            Row("CLOUD", "${w.cloud.roundToInt()}%", "darkness + slow attack", { w.cloud / 100f }, { v -> ed { w.cloud = v * 100f } }),
            Row("PRESSURE", "${w.pressure.roundToInt()} hPa", "sub weight + filter env", { (w.pressure - 960f) / 90f }, { v -> ed { w.pressure = 960f + v * 90f } }),
            Row("SKY", Forecast.sky(w.code), "wavetables + drive", { 0f }, { }, { ed { val i = codes.indexOfFirst { Forecast.kind(it) == Forecast.kind(w.code) }; w.code = codes[(i + 1) % codes.size] } }),
            Row("DAY/NIGHT", if (w.day) "DAY" else "NIGHT", "osc B octave", { 0f }, { }, { ed { w.day = !w.day } })
        )
    }

    override fun drawTop(g: Gfx, now: Long) {
        Common.status(g, "FORECAST")
        top.clear()
        drawSky(g, 14f, 38f, 560f, 342f, now)
        // readings
        W.panel(g, 568f, 38f, 946f, 342f, "THE WEATHER", if (frozen) "FROZEN · DRAG TO CHANGE" else "LIVE · FREEZE TO EDIT")
        val rs = rows()
        for ((i, rw) in rs.withIndex()) {
            val y = 74f + i * 26.5f
            g.label(rw.name, 582f, y, 10f, Pal.TEXT2, bold = true)
            g.label(rw.value, 760f, y, 11f, Pal.TEXT, Paint.Align.RIGHT, true)
            g.label("→ ${rw.route}", 770f, y, 9f, Pal.DIM)
            if (frozen) {
                if (rw.tap != null) top.add(Ctl(568f, y - 16f, 946f, y + 8f, tap = rw.tap))
                else top.add(Ctl(568f, y - 16f, 946f, y + 8f, rw.get, rw.set, scale = 0.7f))
            }
        }
        g.label("Weather data by Open-Meteo.com (CC BY 4.0)", 932f, 334f, 8.5f, Pal.DIM, Paint.Align.RIGHT)
        // the patch
        W.panel(g, 14f, 350f, 946f, 530f, "THE SOUND · ${patch().name}", if (onPad) "ON ${Thor.cursorPad.label}" else "MAKE SYNTH PUTS IT ON ${Thor.cursorPad.label}")
        val p = patch()
        g.label("WAVES  ${Wavetables.NAMES[p[P.A_TABLE].toInt()]} + ${Wavetables.NAMES[p[P.B_TABLE].toInt()]} ${"%+d".format(p[P.B_SEMI].toInt() + 12 * p[P.B_OCT].toInt())} ST", 30f, 398f, 12f, Pal.TEXT, bold = true)
        g.label("unison ${p[P.A_UNI].toInt()} · ${P.F_TYPES[p[P.F_TYPE].toInt()]} filter · lfo ${P.LFO_SHAPES[p[P.L1_SHAPE].toInt()].lowercase()} on cutoff", 30f, 418f, 10f, Pal.TEXT2)
        val meters = listOf(
            "BRIGHT" to p[P.CUT], "ATTACK" to p[P.AA], "TAIL" to p[P.AR], "SUB" to p[P.SUB], "WOBBLE" to p[P.L1_AMT],
            "REVERB" to p[P.FX_REVERB], "ECHO" to p[P.FX_DELAY], "WIND" to p[P.WX_WIND], "RAIN" to p[P.WX_RAIN], "DRIFT" to p[P.WX_DRIFT]
        )
        val mw = (900f - 9 * 10f) / 10f
        for ((i, m) in meters.withIndex()) {
            val l = 30f + i * (mw + 10f)
            val t = 436f
            val b = 500f
            g.box(l, t, l + mw, b, Pal.RUB_D, 6f)
            val v = m.second.coerceIn(0f, 1f)
            g.box(l, b - (b - t) * v, l + mw, b, if (i >= 7) 0xFF5AB4FF.toInt() else Pal.OR, 6f)
            g.label(m.first, l + mw / 2f, 518f, 9f, Pal.TEXT2, Paint.Align.CENTER, true)
        }
        wheel.draw(g)
    }

    override fun touchTop(x: Float, y: Float, action: Int, id: Int) {
        if (wheel.touch(x, y, action)) return
        when (action) {
            VirtualView.DOWN -> if (!top.down(x, y, id) && x in 568f..946f && y in 38f..342f && !frozen) Thor.toast("FREEZE THE WEATHER TO EDIT IT")
            VirtualView.MOVE -> top.move(y, id)
            VirtualView.UP -> top.up(id)
        }
    }

    // ---------------------------------------------------------------- bottom screen

    private val KEY_T = 286f
    private val KEY_B = 500f
    private val keyDown = IntArray(128)
    private val keyOf = HashMap<Int, Int>()
    private val IVORY = 0xFFEDE6DA.toInt()
    private val EBONY = 0xFF17181B.toInt()
    private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)

    override fun drawBottom(g: Gfx, now: Long) {
        bot.clear()
        W.button(g, bot, 14f, 14f, 222f, 58f, "CITY · ${g.fit(weather.city, 9)}", false, {
            Modes.rename.openText("PICK A CITY", weather.city) { goCity(it) }
        }, Pal.OR, 13f)
        W.button(g, bot, 230f, 14f, 340f, 58f, "PLACES", false, { openPlaces() }, Pal.OR, 13f)
        W.button(g, bot, 348f, 14f, 412f, 58f, "", fav, { toggleFav() }, 0xFFFFD25A.toInt(), 22f)
        W.star(g, 380f, 37f, 14f, if (fav) Pal.BG else 0xFFFFD25A.toInt(), fav)
        W.button(g, bot, 420f, 14f, 526f, 58f, if (frozen) "FROZEN" else "FREEZE", frozen, {
            frozen = !frozen
            Thor.toast(if (frozen) "WEATHER FROZEN · DRAG THE READINGS TO CHANGE IT" else "LIVE WEATHER")
            if (!frozen) refresh(true)
        }, 0xFF5AB4FF.toInt(), 13f)
        W.knob(g, bot, 70f, 112f, 28f, "DEPTH", "${(depth * 100).roundToInt()}%", { depth }, { depth = it; regen(false) })
        W.knob(g, bot, 190f, 112f, 28f, "TEXTURE", "${(texture * 100).roundToInt()}%", { texture }, { texture = it; regen(false) })
        W.button(g, bot, 270f, 70f, 526f, 104f, if (fetching) "UPDATING…" else "REFRESH WEATHER", false, { if (frozen) Thor.toast("UNFREEZE FIRST") else refresh(true) }, Pal.OR, 12f)
        W.button(g, bot, 270f, 110f, 526f, 144f, "SAVE PRESET", false, { savePreset() }, Pal.OR, 12f)
        W.button(g, bot, 270f, 150f, 526f, 184f, "HEAR IT", false, { audition() }, Pal.OR, 12f)
        g.label("DEPTH: how much the weather shapes it · TEXTURE: wind + rain you hear", 270f, 204f, 9.5f, Pal.DIM, Paint.Align.CENTER)
        // keyboard
        val ww = 512f / 14f
        var wi = 0
        val base = 48 + 12 * octave
        for (s in 0 until 24) {
            if (BLACK[s % 12]) continue
            val x = 14f + wi * ww
            val n = base + s
            val down = keyDown[n.coerceIn(0, 127)] > 0
            g.box(x + 1.5f, KEY_T, x + ww - 1.5f, KEY_B, if (down) Pal.OR else IVORY, 5f)
            if (s % 12 == 0) g.label("C${n / 12 - 1}", x + ww / 2f, KEY_B - 12f, 10f, if (down) Pal.BG else 0xFF6A6258.toInt(), Paint.Align.CENTER, true)
            wi++
        }
        wi = 0
        for (s in 0 until 24) {
            if (!BLACK[s % 12]) { wi++; continue }
            val x = 14f + wi * ww - ww * 0.32f
            val n = base + s
            g.box(x, KEY_T, x + ww * 0.64f, KEY_T + (KEY_B - KEY_T) * 0.6f, if (keyDown[n.coerceIn(0, 127)] > 0) Pal.OR2 else EBONY, 4f)
        }
        g.label("C${3 + octave} · TWO OCTAVES", 270f, 528f, 11f, Pal.TEXT2, Paint.Align.CENTER, true)
        val labels = arrayOf("OCT -", "OCT +", "PRESETS", if (onPad) "${Thor.cursorPad.label} SYNTH" else "MAKE SYNTH", "BACK")
        Common.footer(g, labels, { k -> k == 3 && onPad })
    }

    private fun keyAt(x: Float, y: Float): Int {
        if (y !in KEY_T..KEY_B || x !in 14f..526f) return -1
        val ww = 512f / 14f
        val wi = ((x - 14f) / ww).toInt().coerceIn(0, 13)
        val whiteSemis = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val base = 48 + 12 * octave
        if (y < KEY_T + (KEY_B - KEY_T) * 0.6f) {
            val fx = (x - 14f) / ww - wi
            val s = whiteSemis[wi % 7] + 12 * (wi / 7)
            if (fx < 0.32f && s % 12 != 0 && s % 12 != 5) return base + s - 1
            if (fx > 0.68f && s % 12 != 4 && s % 12 != 11) return base + s + 1
        }
        return base + whiteSemis[wi % 7] + 12 * (wi / 7)
    }

    private fun noteOn(n: Int) {
        if (n !in 0..127) return
        keyDown[n]++
        if (onPad) Thor.playNote(Thor.cursor, n - 60 - Thor.cursorPad.pitch.roundToInt())
        else Thor.engine.synthPreview(scratch, Thor.bank, n, true)
    }

    private fun noteOff(n: Int) {
        if (n !in 0..127) return
        if (keyDown[n] > 0) keyDown[n]--
        if (keyDown[n] > 0) return
        if (onPad) Thor.releaseNote(Thor.cursor, n - 60 - Thor.cursorPad.pitch.roundToInt())
        else Thor.engine.synthPreview(scratch, Thor.bank, n, false)
    }

    private fun audition() {
        Thor.engine.synthPreview(null, 0, 0, false)
        val p = patch()
        for (n in intArrayOf(48, 55, 60, 64)) Thor.engine.synthPreview(p, Thor.bank, n + 12 * octave, true, (Thor.sr * 1.6f).toInt())
    }

    private fun makeSynth() {
        val pad = Thor.cursorPad
        if (onPad) { Thor.toast("${pad.label} IS ALREADY ${pad.name}"); return }
        Thor.markUndo(pad)
        Thor.engine.synthPreview(null, 0, 0, false)
        scratch.cat = CAT
        pad.makeSynth(scratch)
        pad.synth?.cat = CAT
        Thor.toast("${pad.label} = ${scratch.name}")
    }

    private fun openPlaces() {
        val favs = try { Forecast.favorites() } catch (e: Exception) { emptyList() }
        val quick = Forecast.CITIES.filter { c -> favs.none { it.city == c } }
        val names = favs.map { "FAV · ${it.city}" + if (it.country.isNotEmpty()) " · ${it.country}" else "" } + quick
        val cur = names.indexOfFirst { it.removePrefix("FAV · ").startsWith(weather.city) }.coerceAtLeast(0)
        wheel.show(if (favs.isEmpty()) "PLACES · THE STAR SAVES A CITY" else "PLACES · FAVORITES FIRST", names.toTypedArray(), cur) { i ->
            if (i < favs.size) goPlace(favs[i]) else goCity(quick[i - favs.size])
        }
    }

    private fun openPresets() {
        val files = try { Forecast.presets() } catch (e: Exception) { emptyList() }
        if (files.isEmpty()) { Thor.toast("NO PRESETS YET · SAVE PRESET MAKES ONE"); return }
        val names = files.map { it.nameWithoutExtension }.toTypedArray()
        wheel.show("FORECAST PRESETS · NEWEST FIRST", names, 0) { i ->
            run {
                try {
                    val pr = Forecast.loadPreset(files[i])
                    weather = pr.w; depth = pr.depth; texture = pr.texture; octave = pr.octave
                    checkFav()
                    frozen = true
                    regen(true)
                    audition()
                    Thor.toast("${pr.name} · WEATHER FROZEN AS SAVED")
                } catch (e: Exception) { Thor.toast("PRESET DAMAGED") }
            }
        }
    }

    override fun touchBottom(x: Float, y: Float, action: Int, id: Int) {
        if (y in KEY_T..KEY_B) {
            when (action) {
                VirtualView.DOWN -> { val n = keyAt(x, y); if (n >= 0) { keyOf[id] = n; noteOn(n) } }
                VirtualView.MOVE -> { val old = keyOf[id] ?: return; val n = keyAt(x, y); if (n != old && n >= 0) { noteOff(old); keyOf[id] = n; noteOn(n) } }
                VirtualView.UP -> keyOf.remove(id)?.let { noteOff(it) }
            }
            return
        }
        when (action) {
            VirtualView.DOWN -> {
                when (Common.footerHit(x, y, 5)) {
                    0 -> { octave = (octave - 1).coerceAtLeast(-2); return }
                    1 -> { octave = (octave + 1).coerceAtMost(3); return }
                    2 -> { openPresets(); return }
                    3 -> { makeSynth(); return }
                    4 -> { Modes.go(ModeId.PERFORM); return }
                }
                bot.down(x, y, id)
            }
            VirtualView.MOVE -> { if (keyOf[id] == null) bot.move(y, id) }
            VirtualView.UP -> { keyOf.remove(id)?.let { noteOff(it); return }; bot.up(id) }
        }
    }

    override fun key(code: Int, down: Boolean, shift: Boolean): Boolean {
        if (wheel.key(code, down)) return true
        when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> if (down) noteOn(60) else noteOff(60)
            KeyEvent.KEYCODE_BUTTON_X -> if (down) openPlaces()
            KeyEvent.KEYCODE_BUTTON_Y -> if (down) { frozen = !frozen; Thor.toast(if (frozen) "WEATHER FROZEN" else "LIVE WEATHER") }
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { depth = (depth + 0.05f).coerceAtMost(1f); regen(false) }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { depth = (depth - 0.05f).coerceAtLeast(0f); regen(false) }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) octave = (octave - 1).coerceAtLeast(-2)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) octave = (octave + 1).coerceAtMost(3)
            else -> return false
        }
        return true
    }
}
