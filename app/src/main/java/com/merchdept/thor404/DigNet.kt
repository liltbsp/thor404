package com.merchdept.thor404

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

/** Small HTTP helpers for DIG (no libraries). */
object Net {
    class HttpError(val code: Int, msg: String) : IOException(msg)

    fun request(url: String, headers: Map<String, String> = emptyMap(), body: String? = null, timeoutMs: Int = 15000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = try { c.errorStream?.bufferedReader()?.readText() ?: "" } catch (e: Exception) { "" }
                throw HttpError(code, "HTTP $code ${err.take(200)}")
            }
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Plain GET into a file (redirects followed), up to [maxBytes]. */
    fun download(url: String, to: File, maxBytes: Long, progress: (Float) -> Unit) {
        to.parentFile?.mkdirs()
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", Discogs.UA)
            if (c.responseCode !in 200..299) throw HttpError(c.responseCode, "HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: maxBytes
            val buf = ByteArray(64 shl 10)
            var got = 0L
            c.inputStream.use { inp ->
                to.outputStream().use { out ->
                    while (got < maxBytes) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        progress((got.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Discogs: the catalogue DIG digs through (search + release details, which list the record's
 * videos). Needs a personal access token from discogs.com/settings/developers.
 */
object Discogs {
    const val UA = "THOR404/0.8.12 +https://github.com/liltbsp/thor404"
    @Volatile var token = ""

    class Record(
        val id: Long, val title: String, val artist: String, val year: Int, val country: String,
        val styles: List<String>, val format: String, val have: Int, val videoId: String, val track: String,
        /** The song title to look for on archive.org / iTunes / Deezer when YouTube won't play. */
        val song: String
    )

    private fun get(path: String): JSONObject {
        val headers = mapOf("User-Agent" to UA, "Authorization" to "Discogs token=$token")
        var tries = 0
        while (true) {
            try {
                return JSONObject(Net.request("https://api.discogs.com$path", headers))
            } catch (e: Net.HttpError) {
                // 60 requests a minute: wait and try again when Discogs says slow down
                if (e.code == 429 && tries < 3) { tries++; Thread.sleep(2500L * tries); continue }
                throw e
            }
        }
    }

    /** Check the token works: returns the Discogs user name. */
    fun whoAmI(): String = get("/oauth/identity").optString("username", "")

    /**
     * Find a random record matching the filters that has a usable video.
     * [obscurity] 0 = hits (many owners) .. 1 = obscure (few owners).
     */
    fun dig(country: String, style: String, yearFrom: Int, yearTo: Int, obscurity: Float, seen: Set<Long>,
            status: (String) -> Unit): Record? {
        val rnd = Random(System.nanoTime())
        repeat(10) { attempt ->
            val year = if (yearTo > yearFrom) rnd.nextInt(yearFrom, yearTo + 1) else yearFrom
            val q = StringBuilder("/database/search?type=release&per_page=50&year=$year")
            if (country != "ANY") q.append("&country=").append(Net.enc(country))
            if (style != "ANY") q.append("&style=").append(Net.enc(style))
            status("SEARCHING $year" + (if (country != "ANY") " · $country" else "") + (if (style != "ANY") " · $style" else ""))
            val first = get(q.toString())
            val pages = first.optJSONObject("pagination")?.optInt("pages", 1) ?: 1
            if (pages < 1 || (first.optJSONArray("results")?.length() ?: 0) == 0) return@repeat
            val page = 1 + rnd.nextInt(minOf(pages, 40))
            val res = if (page == 1) first else get("$q&page=$page")
            val items = res.optJSONArray("results") ?: return@repeat
            val pool = ArrayList<JSONObject>()
            for (i in 0 until items.length()) {
                val it = items.optJSONObject(i) ?: continue
                val id = it.optLong("id")
                if (id in seen) continue
                val have = it.optJSONObject("community")?.optInt("have", 0) ?: 0
                val ok = when {
                    obscurity < 0.34f -> have >= 250
                    obscurity > 0.66f -> have <= 60
                    else -> true
                }
                if (ok || attempt >= 6) pool.add(it)
            }
            pool.shuffle(rnd)
            for (it in pool.take(4)) {
                val id = it.optLong("id")
                val rel = try { get("/releases/$id") } catch (e: Net.HttpError) { if (e.code == 404) continue else throw e }
                val videos = rel.optJSONArray("videos") ?: continue
                val pick = pickVideo(videos, rnd) ?: continue
                val vid = YouTubeAudio.videoId(pick.optString("uri")) ?: continue
                val artists = rel.optJSONArray("artists")
                val artist = (0 until (artists?.length() ?: 0)).joinToString(", ") {
                    artists!!.optJSONObject(it)?.optString("name", "")?.replace(Regex(" \\(\\d+\\)$"), "") ?: ""
                }.ifEmpty { "UNKNOWN ARTIST" }
                val styles = rel.optJSONArray("styles")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
                val fmt = rel.optJSONArray("formats")?.optJSONObject(0)?.optString("name", "") ?: ""
                val vTitle = pick.optString("title", "")
                return Record(id, rel.optString("title", "UNTITLED"), artist, rel.optInt("year", year),
                    rel.optString("country", ""), styles, fmt,
                    rel.optJSONObject("community")?.optInt("have", 0) ?: 0, vid, vTitle,
                    songFor(rel.optJSONArray("tracklist"), vTitle, artist))
            }
        }
        return null
    }

    /** The tracklist entry the video plays (its title appears in the video title), else the first track. */
    private fun songFor(tracklist: JSONArray?, videoTitle: String, artist: String): String {
        val titles = ArrayList<String>()
        for (i in 0 until (tracklist?.length() ?: 0)) {
            val t = tracklist!!.optJSONObject(i) ?: continue
            if (t.optString("type_", "track") != "track") continue
            val title = t.optString("title", "").trim()
            if (title.isNotEmpty()) titles.add(title)
        }
        val v = Match.norm(videoTitle)
        titles.filter { Match.norm(it).length >= 3 && v.contains(Match.norm(it)) }.maxByOrNull { it.length }?.let { return it }
        titles.firstOrNull()?.let { return it }
        // "Artist - Song (1971)" -> "Song"
        return videoTitle.substringAfter(" - ", videoTitle).replace(Regex("\\(.*?\\)|\\[.*?]"), "").trim()
            .ifEmpty { artist }
    }

    /** A track-length video (not a whole-album upload), picked at random. */
    private fun pickVideo(videos: JSONArray, rnd: Random): JSONObject? {
        val ok = ArrayList<JSONObject>()
        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            val d = v.optInt("duration", 0)
            if (!v.optString("uri").contains("youtu")) continue
            if (d in 60..480 && !v.optString("title").contains("full album", true)) ok.add(v)
        }
        return if (ok.isEmpty()) null else ok[rnd.nextInt(ok.size)]
    }
}

/**
 * Audio for a YouTube video. [NewPipeYT] (NewPipe Extractor) is tried first; [stream] here is the
 * older hand-made InnerTube fallback. [download] fetches either kind in 1 MB ranges.
 */
object YouTubeAudio {
    class Stream(val url: String, val mime: String, val bitrate: Int, val length: Long, val ua: String,
                 val post: Boolean = false, val headers: Map<String, String> = emptyMap())

    private class Client(val name: String, val version: String, val id: Int, val ua: String, val extra: Map<String, Any>)

    private val CLIENTS = listOf(
        Client("ANDROID_VR", "1.60.19", 28,
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "androidSdkVersion" to 32, "osName" to "Android", "osVersion" to "12L")),
        Client("IOS", "20.10.4", 5,
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82")),
        Client("ANDROID", "20.10.38", 3,
            "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip",
            mapOf("androidSdkVersion" to 30, "osName" to "Android", "osVersion" to "11"))
    )

    fun videoId(uri: String): String? {
        val m = Regex("(?:v=|youtu\\.be/|/embed/|/shorts/)([A-Za-z0-9_-]{11})").find(uri) ?: return null
        return m.groupValues[1]
    }

    fun stream(videoId: String): Stream? {
        var last: Exception? = null
        for (c in CLIENTS) {
            try {
                player(videoId, c)?.let { return it }
            } catch (e: Exception) {
                last = e
            }
        }
        if (last != null) throw last
        return null
    }

    private fun player(videoId: String, c: Client): Stream? {
        val client = JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("hl", "en").put("gl", "US")
        for ((k, v) in c.extra) client.put(k, v)
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true)
        val headers = mapOf(
            "Content-Type" to "application/json", "User-Agent" to c.ua, "Origin" to "https://www.youtube.com",
            "X-YouTube-Client-Name" to c.id.toString(), "X-YouTube-Client-Version" to c.version
        )
        val js = JSONObject(Net.request("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", headers, body.toString()))
        val status = js.optJSONObject("playabilityStatus")?.optString("status", "") ?: ""
        if (status != "OK") return null
        val formats = js.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: return null
        var best: Stream? = null
        var bestScore = -1
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            if (!mime.startsWith("audio/")) continue
            val url = f.optString("url", "")
            if (url.isEmpty()) continue // ciphered: needs the web player's script, not handled here
            val br = f.optInt("bitrate", 0)
            // AAC in MP4 decodes everywhere; then Opus; then the higher bitrate (up to ~160k)
            val score = (if (mime.contains("mp4")) 2_000_000 else 1_000_000) + minOf(br, 170_000)
            if (score > bestScore) {
                bestScore = score
                best = Stream(url, mime, br, f.optString("contentLength", "0").toLongOrNull() ?: 0L, c.ua)
            }
        }
        return best
    }

    /** Download in 1 MB ranges (one big request gets throttled). */
    fun download(s: Stream, to: File, maxBytes: Long, progress: (Float) -> Unit) {
        val total = if (s.length > 0) minOf(s.length, maxBytes) else maxBytes
        val chunk = 1L shl 20
        to.parentFile?.mkdirs()
        to.outputStream().use { out ->
            var pos = 0L
            var req = 0
            while (pos < total) {
                val end = minOf(pos + chunk, total) - 1
                val sep = if (s.url.contains('?')) "&" else "?"
                val rn = if (s.post) "&rn=${req++}" else ""
                val c = URL("${s.url}${sep}range=$pos-$end$rn").openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 20000
                c.setRequestProperty("User-Agent", s.ua)
                for ((k, v) in s.headers) c.setRequestProperty(k, v)
                if (s.post) {
                    // what the NewPipe app sends for videoplayback ranges
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setFixedLengthStreamingMode(2)
                    c.outputStream.use { it.write(byteArrayOf(0x78, 0)) }
                }
                try {
                    if (c.responseCode !in 200..299) throw Net.HttpError(c.responseCode, "audio HTTP ${c.responseCode}")
                    val got = c.inputStream.use { it.copyTo(out) }
                    if (got <= 0) break
                    pos += got
                } finally {
                    c.disconnect()
                }
                progress((pos.toFloat() / total).coerceIn(0f, 1f))
                if (s.length <= 0 && pos % chunk != 0L) break // unknown size and a short read: done
            }
        }
    }
}
