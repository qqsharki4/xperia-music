package icu.xperia.music.data

import icu.xperia.music.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(val atMs: Long, val text: String)

/** lines с временем, если текст синхронный. Иначе только plain. */
data class Lyrics(val lines: List<LyricLine>, val plain: String, val instrumental: Boolean) {
    val empty get() = lines.isEmpty() && plain.isBlank()

    companion object {
        private val stamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")

        /** Одна строка может повторяться и иметь несколько меток времени. */
        fun parseLrc(text: String): List<LyricLine> = text.lines().flatMap { line ->
            val stamps = stamp.findAll(line).toList()
            val words = line.replace(stamp, "").trim()
            stamps.map { m ->
                val fraction = m.groupValues[3].let { if (it.isEmpty()) 0 else it.padEnd(3, '0').toLong() }
                LyricLine(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + fraction, words)
            }
        }.sortedBy { it.atMs }

        /** В названиях из Telegram много мусора: «(feat. …)», «[Official]», «prod. …». Для поиска он только мешает. */
        fun clean(s: String): String = s.replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
            .replace(Regex("""(?i)\s(feat\.?|ft\.?|prod\.?)\s.*$"""), " ").replace(Regex("""\s+"""), " ").trim().ifEmpty { s.trim() }
    }
}

/** Тексты из открытой базы lrclib.net. Туда уходят только исполнитель и название. Найденное хранится на телефоне. */
object LyricsStore {
    private fun file(t: Track) = File(File(App.instance.filesDir, "lyrics").apply { mkdirs() }, t.uniqueId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    /** null: в базе нет такого текста. Без сети бросает исключение, чтобы можно было повторить. */
    suspend fun get(track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        val cache = file(track)
        if (!force && cache.exists()) runCatching { return@withContext read(JSONObject(cache.readText())) }
        val found = find(track)
        if (found != null) cache.writeText(found.toString())
        found?.let(::read)
    }

    private fun read(o: JSONObject): Lyrics {
        fun text(key: String) = if (o.isNull(key)) "" else o.optString(key)
        return Lyrics(Lyrics.parseLrc(text("syncedLyrics")), text("plainLyrics"), o.optBoolean("instrumental"))
    }

    private fun find(t: Track): JSONObject? {
        val title = Lyrics.clean(t.title)
        val artist = Lyrics.clean(t.artist).split(Regex("""\s*[,;&]\s*""")).first()
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val exact = search("artist_name=${enc(artist)}&track_name=${enc(title)}")
        return best(exact, t) ?: best(search("q=${enc("$artist $title")}"), t)
    }

    /** Другая версия песни собьёт подсветку, поэтому важнее всего совпадение длины. */
    private fun best(a: JSONArray, t: Track): JSONObject? = List(a.length()) { a.getJSONObject(it) }
        .filter { it.optBoolean("instrumental") || !it.isNull("syncedLyrics") || !it.isNull("plainLyrics") }
        .map { it to abs(it.optDouble("duration", 0.0) - t.durationSec) }
        .filter { t.durationSec == 0 || it.second <= 15 }
        .minByOrNull { (o, diff) -> diff + (if (o.isNull("syncedLyrics")) 6 else 0) }?.first

    private fun search(query: String): JSONArray {
        val c = URL("https://lrclib.net/api/search?$query").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "XperiaMusic")
        try {
            if (c.responseCode == 404) return JSONArray()
            if (c.responseCode != 200) throw java.io.IOException("База текстов ответила ${c.responseCode}")
            return JSONArray(c.inputStream.use { it.readBytes() }.decodeToString())
        } finally {
            c.disconnect()
        }
    }
}
