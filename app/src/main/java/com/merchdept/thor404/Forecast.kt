package com.merchdept.thor404

import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * FORECAST: a synth whose patch is made from the live weather somewhere in the world.
 * Pick a city; temperature, humidity, wind, gusts, wind direction, rain, cloud, pressure, the sky
 * (clear, fog, rain, snow, thunder) and day / night each push part of the sound.
 * Weather comes from Open-Meteo (free, no account), refreshed every 10 minutes unless FROZEN.
 */
object Forecast {
    class Weather(
        var city: String = "LONDON", var country: String = "UNITED KINGDOM", var lat: Double = 51.5085, var lon: Double = -0.1257,
        var temp: Float = 11f, var humid: Float = 78f, var wind: Float = 18f, var gust: Float = 34f, var dir: Float = 240f,
        var precip: Float = 0.4f, var cloud: Float = 85f, var pressure: Float = 1009f, var code: Int = 61, var day: Boolean = true,
        var time: String = ""
    ) {
        fun copy() = Weather(city, country, lat, lon, temp, humid, wind, gust, dir, precip, cloud, pressure, code, day, time)
        fun json(): JSONObject = JSONObject().put("city", city).put("country", country).put("lat", lat).put("lon", lon)
            .put("temp", temp.toDouble()).put("humid", humid.toDouble()).put("wind", wind.toDouble()).put("gust", gust.toDouble())
            .put("dir", dir.toDouble()).put("precip", precip.toDouble()).put("cloud", cloud.toDouble()).put("pressure", pressure.toDouble())
            .put("code", code).put("day", day).put("time", time)
        companion object {
            fun of(o: JSONObject) = Weather(o.optString("city", "LONDON"), o.optString("country", ""), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0),
                o.optDouble("temp", 10.0).toFloat(), o.optDouble("humid", 60.0).toFloat(), o.optDouble("wind", 10.0).toFloat(),
                o.optDouble("gust", 20.0).toFloat(), o.optDouble("dir", 0.0).toFloat(), o.optDouble("precip", 0.0).toFloat(),
                o.optDouble("cloud", 50.0).toFloat(), o.optDouble("pressure", 1013.0).toFloat(), o.optInt("code", 0),
                o.optBoolean("day", true), o.optString("time", ""))
        }
    }

    /** Quick picks: very different weather around the world. */
    val CITIES = arrayOf("LONDON", "TOKYO", "REYKJAVIK", "MUMBAI", "NEW YORK", "CAIRO", "SEATTLE", "SYDNEY",
        "ANCHORAGE", "LAGOS", "BERLIN", "RIO DE JANEIRO", "SINGAPORE", "DENVER", "NEW ORLEANS", "OSLO")

    fun sky(code: Int): String = when (code) {
        0 -> "CLEAR"
        1, 2 -> "PARTLY CLOUDY"
        3 -> "OVERCAST"
        45, 48 -> "FOG"
        in 51..57 -> "DRIZZLE"
        in 61..67 -> "RAIN"
        in 71..77 -> "SNOW"
        in 80..82 -> "SHOWERS"
        85, 86 -> "SNOW SHOWERS"
        in 95..99 -> "THUNDER"
        else -> "WEATHER"
    }

    /** 0 clear · 1 cloud · 2 fog · 3 rain · 4 snow · 5 thunder */
    fun kind(code: Int): Int = when (code) {
        0, 1 -> 0
        2, 3 -> 1
        45, 48 -> 2
        in 51..67, in 80..82 -> 3
        in 71..77, 85, 86 -> 4
        in 95..99 -> 5
        else -> 1
    }

    fun compass(deg: Float): String = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8]

    // ---------------------------------------------------------------- network (Open-Meteo, no key)

    private const val UA = "THOR404 (+https://github.com/liltbsp/thor404)"

    /** City name -> place (blocking: call off the UI thread). */
    fun find(name: String): Weather = fetch(place(name, Net.request(
        "https://geocoding-api.open-meteo.com/v1/search?name=${Net.enc(name)}&count=1&language=en&format=json", mapOf("User-Agent" to UA))))

    /** Open-Meteo geocoding answer -> the place (no weather yet). */
    fun place(name: String, body: String): Weather {
        val js = JSONObject(body)
        val r = js.optJSONArray("results")?.optJSONObject(0) ?: throw IllegalArgumentException("NO PLACE CALLED ${name.uppercase()}")
        val w = Weather()
        w.city = r.optString("name", name).uppercase()
        w.country = r.optString("country", "").uppercase()
        w.lat = r.optDouble("latitude", Double.NaN)
        w.lon = r.optDouble("longitude", Double.NaN)
        if (w.lat.isNaN() || w.lon.isNaN()) throw IllegalArgumentException("NO PLACE CALLED ${name.uppercase()}")
        return w
    }

    /** Current weather for [w]'s place (blocking). */
    fun fetch(w: Weather): Weather {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${w.lat}&longitude=${w.lon}" +
            "&current=temperature_2m,relative_humidity_2m,is_day,precipitation,weather_code,cloud_cover,pressure_msl," +
            "wind_speed_10m,wind_direction_10m,wind_gusts_10m&wind_speed_unit=kmh&timezone=auto"
        return parse(w, Net.request(url, mapOf("User-Agent" to UA)))
    }

    /** Open-Meteo "current" block -> weather for [w]'s place. */
    fun parse(w: Weather, body: String): Weather {
        val c = JSONObject(body).optJSONObject("current") ?: throw java.io.IOException("NO WEATHER IN THE ANSWER")
        val o = w.copy()
        o.temp = c.optDouble("temperature_2m", 10.0).toFloat()
        o.humid = c.optDouble("relative_humidity_2m", 60.0).toFloat()
        o.day = c.optInt("is_day", 1) == 1
        o.precip = c.optDouble("precipitation", 0.0).toFloat()
        o.code = c.optInt("weather_code", 0)
        o.cloud = c.optDouble("cloud_cover", 50.0).toFloat()
        o.pressure = c.optDouble("pressure_msl", 1013.0).toFloat()
        o.wind = c.optDouble("wind_speed_10m", 10.0).toFloat()
        o.dir = c.optDouble("wind_direction_10m", 0.0).toFloat()
        o.gust = c.optDouble("wind_gusts_10m", o.wind * 1.6).toFloat()
        o.time = c.optString("time", "")
        return o
    }

    // ---------------------------------------------------------------- weather -> sound

    /** What each part of the weather is doing to the sound (for the screen). */
    val ROUTES = arrayOf(
        "TEMP" to "brightness + wave",
        "HUMIDITY" to "reverb, chorus, tails",
        "WIND" to "wind layer + wobble",
        "GUSTS" to "gust speed + detune",
        "DIRECTION" to "osc B interval",
        "RAIN" to "rain layer + echoes",
        "CLOUD" to "darkness + slow attack",
        "PRESSURE" to "sub weight + filter env",
        "SKY" to "wavetables + drive",
        "DAY/NIGHT" to "osc B octave"
    )

    private val INTERVALS = intArrayOf(0, 7, 12, 5, 0, -5, -12, 7)
    private val INTERVAL_NAMES = arrayOf("UNISON", "+5TH", "+OCT", "+4TH", "UNISON", "-4TH", "-OCT", "+5TH")
    fun intervalName(w: Weather): String = INTERVAL_NAMES[(((w.dir % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8]

    private fun c01(x: Float) = x.coerceIn(0f, 1f)

    /** The neutral pad DEPTH blends away from. */
    private val neutral: Patch by lazy {
        Patch("FORECAST", 0).also { p ->
            p[P.A_TABLE] = 10f; p[P.A_POS] = 0.3f; p[P.B_ON] = 1f; p[P.B_TABLE] = 0f; p[P.B_LVL] = 0.4f
            p[P.CUT] = 0.62f; p[P.RES] = 0.15f; p[P.AA] = 0.35f; p[P.AD] = 0.5f; p[P.AS] = 0.7f; p[P.AR] = 0.5f
            p[P.FX_REVERB] = 0.3f; p[P.FX_CHORUS] = 0.25f; p[P.VOL] = 0.62f
        }
    }

    /**
     * The patch for [w]. [depth] 0..1: how far the weather pushes it from a plain pad.
     * [texture] 0..1: how loud the wind and rain layers are. [seed] varies wave choices per place.
     */
    fun patchFor(w: Weather, depth: Float, texture: Float, seed: Int = w.city.hashCode()): Patch {
        val rnd = java.util.Random(seed.toLong())
        val tN = c01((w.temp + 15f) / 50f)
        val hN = c01(w.humid / 100f)
        val wN = c01(w.wind / 60f)
        val gN = c01(w.gust / 90f)
        val pN = c01(w.precip / 6f)
        val cN = c01(w.cloud / 100f)
        val prN = c01((w.pressure - 975f) / 60f)
        val k = kind(w.code)
        val m = Patch("${w.city.take(12)} ${sky(w.code)}", 0)
        val tables = when (k) {
            0 -> if (tN > 0.5f) intArrayOf(2, 10) else intArrayOf(8, 6)
            1 -> intArrayOf(10, 3)
            2 -> intArrayOf(10, 0)
            3 -> intArrayOf(1, 3)
            4 -> intArrayOf(8, 4)
            else -> intArrayOf(7, 11)
        }
        val swap = rnd.nextBoolean()
        m[P.A_TABLE] = (if (swap) tables[1] else tables[0]).toFloat()
        m[P.B_TABLE] = (if (swap) tables[0] else tables[1]).toFloat()
        m[P.B_ON] = 1f
        m[P.A_POS] = c01(tN * 0.8f + rnd.nextFloat() * 0.1f)
        m[P.B_POS] = c01(hN * 0.8f + rnd.nextFloat() * 0.1f)
        m[P.A_LVL] = 0.75f
        m[P.B_LVL] = 0.35f + 0.25f * hN
        m[P.B_SEMI] = INTERVALS[(((w.dir % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8].toFloat()
        m[P.B_OCT] = if (w.day || m[P.B_SEMI] <= -12f) 0f else -1f
        m[P.A_UNI] = (1 + (wN * 4f).roundToInt()).toFloat()
        m[P.A_DET] = 0.08f + gN * 0.5f
        m[P.B_UNI] = (1 + (gN * 2f).roundToInt()).toFloat()
        m[P.B_DET] = 0.1f + wN * 0.3f
        m[P.SUB] = c01(0.1f + 0.55f * (1f - prN) + (if (k == 5) 0.2f else 0f))
        m[P.NOISE] = 0.01f + 0.05f * cN
        m[P.F_TYPE] = if (k == 4) 2f else 1f
        m[P.CUT] = c01(0.3f + 0.42f * tN + 0.2f * (1f - cN) - (if (k == 2) 0.15f else 0f) - (if (!w.day) 0.06f else 0f))
        m[P.RES] = c01(0.08f + 0.45f * (1f - hN))
        m[P.DRIVE] = if (k == 5) 0.45f else 0.05f * wN
        m[P.F_ENV] = ((prN - 0.5f) * 0.9f).coerceIn(-1f, 1f)
        m[P.F_KEY] = 0.3f
        m[P.AA] = c01(0.1f + 0.5f * cN * (1f - wN * 0.5f) + (if (k == 2) 0.15f else 0f))
        m[P.AD] = 0.35f + 0.25f * tN
        m[P.AS] = 0.5f + 0.4f * hN
        m[P.AR] = c01(0.35f + 0.35f * hN + (if (k == 4) 0.1f else 0f))
        m[P.MA] = 0.2f; m[P.MD] = 0.55f; m[P.MS] = 0.2f; m[P.MR] = 0.5f
        m[P.L1_DEST] = 2f
        m[P.L1_RATE] = c01(0.22f + 0.5f * wN)
        m[P.L1_AMT] = c01(0.08f + 0.45f * gN)
        m[P.L1_SHAPE] = if (k == 5 || gN > 0.6f) 4f else 0f
        m[P.L2_DEST] = 5f
        m[P.L2_RATE] = c01(0.2f + 0.3f * wN)
        m[P.L2_AMT] = c01(wN * 0.6f)
        m[P.GLIDE] = wN * 0.2f
        m[P.FX_CHORUS] = c01(0.12f + 0.5f * hN)
        m[P.FX_REVERB] = c01(0.15f + 0.5f * hN + (if (k == 2) 0.2f else 0f))
        m[P.FX_SIZE] = c01(0.4f + 0.5f * cN)
        m[P.FX_DELAY] = c01(pN * 0.5f + (if (k == 4) 0.25f else 0f))
        m[P.FX_FB] = (0.3f + 0.4f * pN).coerceIn(0f, 0.85f)
        m[P.FX_DRIVE] = if (k == 5) 0.35f else 0f
        m[P.CRUSH] = if (k == 4) 0.18f else 0f
        m[P.VOL] = 0.5f
        // the weather you can hear
        val wet = when (k) { 3 -> 0.25f; 4 -> 0.12f; 5 -> 0.3f; else -> 0f }
        m[P.WX_WIND] = c01(texture * (0.04f + 0.9f * wN))
        m[P.WX_GUST] = gN
        m[P.WX_RAIN] = c01(texture * (pN * 1.4f + wet))
        m[P.WX_DRIFT] = c01(hN * 0.5f + (1f - prN) * 0.35f)
        // DEPTH: continuous settings blend from the plain pad
        val d = c01(depth)
        val n = neutral
        for (i in 0 until P.COUNT) {
            if (i == P.WX_WIND || i == P.WX_RAIN || i == P.WX_GUST || i == P.WX_DRIFT) continue
            val kd = P.defs[i].kind
            if (kd == P.INT || kd == P.BOOL) { if (d < 0.25f) m[i] = n[i]; continue }
            m[i] = n[i] + (m[i] - n[i]) * d
        }
        m[P.WX_DRIFT] = m[P.WX_DRIFT] * d
        return m
    }

    // ---------------------------------------------------------------- favorite places (Forecast/favorites.json)

    class Place(val city: String, val country: String, val lat: Double, val lon: Double)

    private val favFile: File get() = File(dir, "favorites.json")

    fun favorites(): List<Place> = try {
        val a = org.json.JSONArray(favFile.readText())
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Place(o.optString("city", "?"), o.optString("country", ""), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0))
        }
    } catch (e: Exception) { emptyList() }

    private fun writeFavs(list: List<Place>) {
        dir.mkdirs()
        val a = org.json.JSONArray()
        for (p in list) a.put(JSONObject().put("city", p.city).put("country", p.country).put("lat", p.lat).put("lon", p.lon))
        favFile.writeText(a.toString())
    }

    fun isFavorite(w: Weather): Boolean = favorites().any { it.city == w.city && abs(it.lat - w.lat) < 0.05 && abs(it.lon - w.lon) < 0.05 }

    /** Star / unstar [w]'s place. Returns true if it's now a favorite. */
    fun toggleFavorite(w: Weather): Boolean {
        val list = favorites().toMutableList()
        val i = list.indexOfFirst { it.city == w.city && abs(it.lat - w.lat) < 0.05 && abs(it.lon - w.lon) < 0.05 }
        return if (i >= 0) { list.removeAt(i); writeFavs(list); false } else { list.add(0, Place(w.city, w.country, w.lat, w.lon)); writeFavs(list); true }
    }

    // ---------------------------------------------------------------- presets (Forecast/<name>.json)

    val dir: File get() = File(Storage.root, "Forecast")

    fun savePreset(name: String, w: Weather, depth: Float, texture: Float, octave: Int): File {
        dir.mkdirs()
        val f = File(dir, "$name.json")
        f.writeText(JSONObject().put("name", name).put("weather", w.json()).put("depth", depth.toDouble())
            .put("texture", texture.toDouble()).put("octave", octave).toString())
        return f
    }

    fun presets(): List<File> = dir.listFiles()?.filter { it.extension == "json" && it.name != "favorites.json" }?.sortedByDescending { it.lastModified() } ?: emptyList()

    class Preset(val name: String, val w: Weather, val depth: Float, val texture: Float, val octave: Int)

    fun loadPreset(f: File): Preset {
        val o = JSONObject(f.readText())
        return Preset(o.optString("name", f.nameWithoutExtension), Weather.of(o.optJSONObject("weather") ?: throw java.io.IOException("NO WEATHER")),
            o.optDouble("depth", 0.8).toFloat(), o.optDouble("texture", 0.5).toFloat(), o.optInt("octave", 0))
    }

    /** True if [a] and [b] are close enough that a refresh shouldn't be announced. */
    fun same(a: Weather, b: Weather) = abs(a.temp - b.temp) < 0.3f && abs(a.wind - b.wind) < 1f && a.code == b.code && abs(a.humid - b.humid) < 2f
}
