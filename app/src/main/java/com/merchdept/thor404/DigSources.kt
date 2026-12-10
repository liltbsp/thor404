package com.merchdept.thor404

import org.json.JSONObject
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * Where DIG gets a record's audio, in order:
 *  1. YouTube through NewPipe Extractor (the library the NewPipe app uses, kept up to date as YouTube changes)
 *  2. YouTube through DIG's own InnerTube client (older fallback)
 *  3. archive.org (full tracks, mostly older records)
 *  4. a 30-second iTunes preview
 *  5. a 30-second Deezer preview
 */
object AudioSources {
    class Got(val file: File, val via: String)

    /** Why the last record failed, one short word per source (shown in the error). */
    @Volatile var lastWhy = ""

    fun fetch(rec: Discogs.Record, dir: File, status: (String) -> Unit, progress: (Float) -> Unit): Got? {
        val why = ArrayList<String>()
        val maxBytes = 30L shl 20

        if (rec.videoId.isNotEmpty()) {
            // 1 + 2: YouTube
            status("ASKING YOUTUBE")
            var stream: YouTubeAudio.Stream? = null
            try {
                stream = NewPipeYT.stream(rec.videoId)
                if (stream == null) why.add("YT NO AUDIO")
            } catch (e: Exception) {
                why.add("YT " + short(e))
            } catch (e: LinkageError) {
                why.add("YT LIB")
            }
            if (stream == null) {
                try { stream = YouTubeAudio.stream(rec.videoId) } catch (e: Exception) { }
            }
            if (stream != null) {
                val ext = if (stream.mime.contains("mp4")) "m4a" else "webm"
                val f = File(dir, "${rec.videoId}.$ext")
                if (f.isFile && f.length() > 10_000) return Got(f, "YOUTUBE")
                try {
                    status("PULLING THE AUDIO · YOUTUBE")
                    YouTubeAudio.download(stream, f, maxBytes, progress)
                    if (f.length() > 10_000) return Got(f, "YOUTUBE")
                    why.add("YT EMPTY")
                } catch (e: Exception) {
                    why.add("YT DL " + short(e))
                }
                f.delete()
            }
        }

        val artist = rec.artist
        val song = rec.song
        val various = Match.norm(artist).let { it.isEmpty() || it == "various" || it == "unknown artist" }

        // 3: archive.org
        if (!various) {
            status("TRYING ARCHIVE.ORG")
            try {
                val url = ArchiveOrg.find(artist, song, rec.title)
                if (url == null) why.add("IA NONE") else {
                    val f = File(dir, "ia_${rec.id}.${url.substringAfterLast('.', "mp3").take(4)}")
                    if (f.isFile && f.length() > 10_000) return Got(f, "ARCHIVE.ORG")
                    status("PULLING THE AUDIO · ARCHIVE.ORG")
                    Net.download(url, f, maxBytes, progress)
                    if (f.length() > 10_000) return Got(f, "ARCHIVE.ORG")
                    f.delete(); why.add("IA EMPTY")
                }
            } catch (e: Exception) {
                why.add("IA " + short(e))
            }
        }

        // 4 + 5: 30-second previews
        status("LOOKING FOR A PREVIEW")
        for ((name, finder) in listOf<Pair<String, (String, String) -> String?>>(
            "ITUNES" to Previews::itunes, "DEEZER" to Previews::deezer
        )) {
            if (various) break
            try {
                val url = finder(artist, song)
                if (url == null) { why.add("$name NONE"); continue }
                val f = File(dir, "${name.lowercase()}_${rec.id}.${if (name == "ITUNES") "m4a" else "mp3"}")
                val via = "$name PREVIEW · 30 S"
                if (f.isFile && f.length() > 10_000) return Got(f, via)
                Net.download(url, f, 4L shl 20, progress)
                if (f.length() > 10_000) return Got(f, via)
                f.delete(); why.add("$name EMPTY")
            } catch (e: Exception) {
                why.add("$name " + short(e))
            }
        }
        lastWhy = why.joinToString(" · ")
        return null
    }

    private fun short(e: Throwable): String {
        if (e is Net.HttpError) return "HTTP ${e.code}"
        val m = (e.message ?: e.javaClass.simpleName).uppercase()
        return when {
            "BOT" in m || "SIGN IN" in m || "LOGIN" in m -> "BOT CHECK"
            "RECAPTCHA" in m -> "RATE LIMIT"
            "UNAVAILABLE" in m || "PRIVATE" in m || "BLOCKED" in m || "COUNTRY" in m -> "UNAVAILABLE"
            "AGE" in m -> "AGE LOCK"
            else -> e.javaClass.simpleName.uppercase().removeSuffix("EXCEPTION").take(14)
        }
    }
}

/** YouTube through NewPipe Extractor. */
object NewPipeYT {
    /** The desktop browser the NewPipe app also presents itself as. */
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

    @Volatile private var ready = false

    @Synchronized private fun init() {
        if (!ready) { NewPipe.init(ThorDownloader()); ready = true }
    }

    fun stream(videoId: String): YouTubeAudio.Stream? {
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val best = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl && !it.content.isNullOrEmpty() }
            // AAC in MP4 decodes everywhere; then Opus; then the higher bitrate (up to ~160k)
            .maxByOrNull { (if (it.format == MediaFormat.M4A) 2_000 else 1_000) + minOf(it.averageBitrate, 170) }
            ?: return null
        val url = best.content
        val headers = HashMap<String, String>()
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            headers["Origin"] = "https://www.youtube.com"
            headers["Referer"] = "https://www.youtube.com"
            headers["Sec-Fetch-Dest"] = "empty"
            headers["Sec-Fetch-Mode"] = "cors"
            headers["Sec-Fetch-Site"] = "cross-site"
        }
        val ua = if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) YoutubeParsingHelper.getVisionOsUserAgent(null) else UA
        val len = try { best.itagItem?.contentLength ?: 0L } catch (e: Exception) { 0L }
        return YouTubeAudio.Stream(url, best.format?.mimeType ?: "audio/mp4", best.averageBitrate, maxOf(len, 0L), ua,
            post = true, headers = headers)
    }
}

/** NewPipe Extractor's network hook (plain HttpURLConnection, no extra libraries). */
class ThorDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val c = URL(request.url()).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20000
            c.readTimeout = 20000
            c.instanceFollowRedirects = true
            c.requestMethod = request.httpMethod()
            c.setRequestProperty("User-Agent", NewPipeYT.UA)
            for ((k, vs) in request.headers()) {
                if (vs.isEmpty()) continue
                c.setRequestProperty(k, vs[0])
                for (v in vs.drop(1)) c.addRequestProperty(k, v)
            }
            val body = request.dataToSend()
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            if (code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            val text = try {
                val raw = (if (code >= 400) c.errorStream else c.inputStream)
                val inp = if (raw != null && c.contentEncoding.equals("gzip", true)) GZIPInputStream(raw) else raw
                inp?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) { null }
            val headers = HashMap<String, List<String>>()
            for ((k, v) in c.headerFields) if (k != null) headers[k] = v
            return Response(code, c.responseMessage ?: "", headers, text, c.url.toString())
        } finally {
            c.disconnect()
        }
    }
}

/** Loose title / artist matching for the fallback sources. */
object Match {
    private val STOP = setOf("the", "and", "los", "las", "les", "der", "die", "das", "his", "her", "orchestra", "band", "trio", "quartet")

    fun norm(s: String): String = s.lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    fun title(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        if (x.length < 2 || y.length < 2) return false
        return x == y || (minOf(x.length, y.length) >= 4 && (x.contains(y) || y.contains(x)))
    }

    fun artist(a: String, b: String): Boolean {
        val x = norm(a).split(' ').filter { it.length >= 3 && it !in STOP }.toSet()
        val y = norm(b).split(' ').filter { it.length >= 3 && it !in STOP }.toSet()
        if (x.isEmpty() || y.isEmpty()) return norm(a) == norm(b)
        return x.intersect(y).isNotEmpty()
    }
}

/** archive.org: search the audio collection for the song, then pick its file. */
object ArchiveOrg {
    private fun clean(s: String) = s.replace(Regex("[\"\\\\:()\\[\\]{}^~*?!+&|/-]"), " ").replace(Regex("\\s+"), " ").trim()

    fun find(artist: String, song: String, album: String): String? {
        val q = "mediatype:audio AND creator:(\"${clean(artist)}\") AND " +
            "(title:(\"${clean(song)}\") OR title:(\"${clean(album)}\"))"
        val res = JSONObject(Net.request("https://archive.org/advancedsearch.php?q=${Net.enc(q)}&fl%5B%5D=identifier&rows=6&output=json",
            mapOf("User-Agent" to Discogs.UA)))
        val docs = res.optJSONObject("response")?.optJSONArray("docs") ?: return null
        for (i in 0 until minOf(docs.length(), 4)) {
            val id = docs.optJSONObject(i)?.optString("identifier", "") ?: continue
            if (id.isEmpty()) continue
            val meta = JSONObject(Net.request("https://archive.org/metadata/${Net.enc(id)}", mapOf("User-Agent" to Discogs.UA)))
            if (!Match.artist(artist, meta.optJSONObject("metadata")?.optString("creator", "") ?: "")) continue
            val itemTitle = meta.optJSONObject("metadata")?.optString("title", "") ?: ""
            val files = meta.optJSONArray("files") ?: continue
            data class F(val name: String, val title: String, val seconds: Double, val score: Int)
            val audio = ArrayList<F>()
            for (j in 0 until files.length()) {
                val f = files.optJSONObject(j) ?: continue
                val name = f.optString("name", "")
                val fmt = f.optString("format", "")
                val score = when {
                    fmt.contains("VBR MP3") -> 3
                    name.endsWith(".mp3", true) -> 2
                    name.endsWith(".ogg", true) -> 1
                    else -> 0
                }
                if (score == 0) continue
                audio.add(F(name, f.optString("title", name.substringAfterLast('/').substringBeforeLast('.')),
                    seconds(f.optString("length", "")), score))
            }
            val okLen = audio.filter { it.seconds <= 0 || it.seconds in 45.0..600.0 }
            val pick = okLen.filter { Match.title(it.title, song) }.maxByOrNull { it.score }
                ?: okLen.filter { Match.title(it.name.substringAfterLast('/').substringBeforeLast('.'), song) }.maxByOrNull { it.score }
                // a one-song item (78 rpm sides are often uploaded one per item)
                ?: okLen.takeIf { l -> l.map { it.title }.distinct().size == 1 && Match.title(itemTitle, song) }?.maxByOrNull { it.score }
                ?: continue
            val path = pick.name.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            return "https://archive.org/download/${Net.enc(id)}/$path"
        }
        return null
    }

    private fun seconds(s: String): Double {
        if (s.isEmpty()) return 0.0
        if (':' in s) return s.split(':').fold(0.0) { acc, p -> acc * 60 + (p.toDoubleOrNull() ?: 0.0) }
        return s.toDoubleOrNull() ?: 0.0
    }
}

/** 30-second previews from public search APIs (no key needed). */
object Previews {
    fun itunes(artist: String, song: String): String? {
        val js = JSONObject(Net.request("https://itunes.apple.com/search?term=${Net.enc("$artist $song")}&media=music&entity=song&limit=15"))
        val r = js.optJSONArray("results") ?: return null
        for (i in 0 until r.length()) {
            val t = r.optJSONObject(i) ?: continue
            val url = t.optString("previewUrl", "")
            if (url.isNotEmpty() && Match.artist(artist, t.optString("artistName")) && Match.title(t.optString("trackName"), song)) return url
        }
        return null
    }

    fun deezer(artist: String, song: String): String? {
        val q = "artist:\"${artist.replace("\"", "")}\" track:\"${song.replace("\"", "")}\""
        val js = JSONObject(Net.request("https://api.deezer.com/search?q=${Net.enc(q)}&limit=15"))
        val d = js.optJSONArray("data") ?: return null
        for (i in 0 until d.length()) {
            val t = d.optJSONObject(i) ?: continue
            val url = t.optString("preview", "")
            if (url.isNotEmpty() && Match.artist(artist, t.optJSONObject("artist")?.optString("name") ?: "") &&
                Match.title(t.optString("title"), song)) return url
        }
        return null
    }
}
