package com.fluidisland.app.service

import com.fluidisland.app.core.LrcLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LrcParser {
    private val stamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(raw: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        for (line in raw.lines()) {
            val stamps = stamp.findAll(line).toList()
            if (stamps.isEmpty()) continue
            val text = line.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracStr = m.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                out.add(LrcLine(min * 60_000L + sec * 1000L + frac, text))
            }
        }
        out.sortBy { it.timeMs }
        return out
    }
}

/** Synced lyrics from LRCLIB (free, no key). Results are cached per track. */
class LyricsEngine {
    private val cache = object : LinkedHashMap<String, List<LrcLine>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LrcLine>>?): Boolean = size > 24
    }

    private fun key(title: String, artist: String) = "${title.lowercase()}|${artist.lowercase()}"

    private fun clean(title: String): String =
        title.replace(Regex("""\s*[(\[][^)\]]*(feat|ft\.|remaster|live|version|edit|official)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+-\s+(remaster(ed)?|live|single version|radio edit).*$""", RegexOption.IGNORE_CASE), "")
            .trim()

    /** Returns synced lines, or an empty list when nothing was found / the network is unavailable. */
    suspend fun fetch(title: String, artist: String, album: String, durationMs: Long): List<LrcLine> {
        if (title.isBlank()) return emptyList()
        val k = key(title, artist)
        synchronized(cache) { cache[k] }?.let { return it }
        val lines = withContext(Dispatchers.IO) {
            try {
                var raw = getExact(title, artist, album, durationMs)
                if (raw.isNullOrBlank()) {
                    val ct = clean(title)
                    if (ct != title) raw = getExact(ct, artist, album, durationMs)
                }
                if (raw.isNullOrBlank()) raw = search(clean(title), artist, durationMs)
                if (raw.isNullOrBlank()) emptyList<LrcLine>() else LrcParser.parse(raw)
            } catch (e: Exception) {
                null
            }
        }
        // network errors are not cached so the next track change can retry
        if (lines == null) return emptyList()
        synchronized(cache) { cache[k] = lines }
        return lines
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "FluidIsland/1.0 (https://github.com/Kaiisenn/FluidIsland)")
        c.setRequestProperty("Accept", "application/json")
        return c
    }

    private fun readBody(c: HttpURLConnection): String? {
        return try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun getExact(title: String, artist: String, album: String, durationMs: Long): String? {
        val sb = StringBuilder("https://lrclib.net/api/get?track_name=").append(enc(title))
        sb.append("&artist_name=").append(enc(artist))
        if (album.isNotBlank()) sb.append("&album_name=").append(enc(album))
        if (durationMs > 0) sb.append("&duration=").append(durationMs / 1000L)
        val body = readBody(open(sb.toString())) ?: return null
        return JSONObject(body).optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
    }

    private fun search(title: String, artist: String, durationMs: Long): String? {
        val url = "https://lrclib.net/api/search?track_name=" + enc(title) + "&artist_name=" + enc(artist)
        val body = readBody(open(url)) ?: return null
        val arr = JSONArray(body)
        var best: String? = null
        var bestDiff = Long.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val synced = o.optString("syncedLyrics", "")
            if (synced.isBlank() || synced == "null") continue
            val dur = (o.optDouble("duration", 0.0) * 1000.0).toLong()
            val diff = if (durationMs > 0 && dur > 0) kotlin.math.abs(dur - durationMs) else 0L
            if (diff < bestDiff) {
                bestDiff = diff
                best = synced
            }
        }
        // refuse matches that are clearly a different recording
        return if (durationMs > 0 && bestDiff > 8000L) null else best
    }
}
