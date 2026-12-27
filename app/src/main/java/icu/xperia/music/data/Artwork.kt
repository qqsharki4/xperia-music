package icu.xperia.music.data

import icu.xperia.music.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** Большие обложки в интернете. В Telegram они не больше 320 пикселей, а у части треков их нет совсем. */
object ArtworkWeb {
    class Song(val title: String, val artist: String, val seconds: Double, val url: String)

    private const val LATIN = "a b v g d e zh z i y k l m n o p r s t u f h ts ch sh sch  y  e yu ya"
    private val latin = LATIN.split(' ')

    /** Одними латинскими буквами: «ФОРТУНА 812» и «FORTUNA 812» это одно и то же. */
    fun letters(s: String): String = buildString {
        for (c in s.lowercase().replace('ё', 'е')) if (c in 'а'..'я') append(latin[c - 'а']) else if (c.isLetterOrDigit()) append(c)
    }

    /** Чужая обложка хуже, чем никакой, поэтому должны сойтись и название, и исполнитель, и длина. */
    fun pick(songs: List<Song>, title: String, artist: String, seconds: Int): Song? {
        val names = artist.split(Regex("""(?i)\s*(?:[,;&/]|\sfeat\.?\s|\sft\.?\s|\sx\s)\s*""")).map(::letters).filter { it.isNotEmpty() }
        return songs.filter { s ->
            val found = letters(s.artist)
            s.url.startsWith("https://") && found.isNotEmpty() && LyricsFormat.same(title, seconds, s.title, s.seconds) &&
                names.any { it == found || minOf(it.length, found.length) >= 3 && (it in found || found in it) }
        }.minWithOrNull(compareBy({ letters(it.title) != letters(title) }, { abs(it.seconds - seconds) }))
    }

    /** Картинка для песни. null: её нет ни в одной базе. Ошибка: базы не ответили, стоит спросить потом. */
    fun find(rawTitle: String, rawArtist: String, seconds: Int): ByteArray? {
        var title = LyricsFormat.clean(rawTitle)
        var artist = LyricsFormat.clean(rawArtist)
        if (artist.isBlank() || artist == "Неизвестный исполнитель") {
            // Файл без тегов часто назван «Исполнитель - Песня»
            val parts = title.split(" - ", limit = 2)
            if (parts.size < 2) return null
            artist = parts[0].trim(); title = parts[1].trim()
        }
        val q = URLEncoder.encode("${artist.split(Regex("""\s*[,;]\s*""")).first()} $title", "UTF-8")
        var failure: Throwable? = null
        for (source in listOf(::deezer, ::itunes)) {
            try { pick(source(q), title, artist, seconds)?.let { return get(it.url) } } catch (e: Exception) { failure = e }
        }
        failure?.let { throw it }
        return null
    }

    private fun list(a: JSONArray?): List<JSONObject> = if (a == null) emptyList() else List(a.length()) { a.getJSONObject(it) }

    private fun deezer(q: String): List<Song> {
        val o = JSONObject(get("https://api.deezer.com/search?limit=10&q=$q").decodeToString())
        o.optJSONObject("error")?.let { throw IOException("Deezer: ${it.optString("message")}") }
        return list(o.optJSONArray("data")).map {
            // У альбома без картинки в ссылке пустое место вместо номера
            val url = it.optJSONObject("album")?.optString("cover_xl").orEmpty().takeUnless { u -> "/cover//" in u }.orEmpty()
            Song(it.optString("title"), it.optJSONObject("artist")?.optString("name").orEmpty(), it.optDouble("duration", 0.0), url)
        }
    }

    private fun itunes(q: String) = list(JSONObject(get("https://itunes.apple.com/search?entity=song&limit=10&term=$q").decodeToString()).optJSONArray("results")).map {
        Song(it.optString("trackName"), it.optString("artistName"), it.optLong("trackTimeMillis") / 1000.0, it.optString("artworkUrl100").replace("100x100bb", "1200x1200bb"))
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "XperiaMusic")
        try {
            if (c.responseCode != 200) throw IOException("${c.url.host} ответил ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }
}

/** Хорошие обложки на диске: из самих файлов и из интернета. Папка временная, Android может её почистить. */
object ArtworkStore {
    private const val LIMIT = 200L shl 20
    private const val AGAIN = 3L * 24 * 60 * 60 * 1000 // через сколько снова искать то, чего не нашлось
    private val turn = Semaphore(3)
    private val busy = Array(16) { Mutex() }
    private val dir by lazy {
        File(App.instance.cacheDir, "covers").apply {
            mkdirs()
            var total = 0L
            listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { total += it.length(); if (total > LIMIT) it.delete() }
        }
    }

    private fun file(t: Track, end: String) = File(dir, t.uniqueId.replace(Regex("[^A-Za-z0-9_-]"), "_") + end)

    fun saved(t: Track): File? = file(t, ".img").takeIf { it.length() > 0 }

    fun save(t: Track, data: ByteArray) {
        val to = file(t, ".img")
        if (to.length() == data.size.toLong()) return
        runCatching {
            val part = File.createTempFile("new", null, dir)
            part.writeBytes(data)
            if (!part.renameTo(to)) part.delete()
        }
    }

    /** Ищет в интернете и оставляет на диске. */
    suspend fun find(t: Track): File? = withContext(Dispatchers.IO) {
        busy[(t.uniqueId.hashCode() and 0x7fffffff) % busy.size].withLock {
            saved(t)?.let { return@withLock it }
            val none = file(t, ".none")
            if (System.currentTimeMillis() - none.lastModified() < AGAIN) return@withLock null
            val answer = turn.withPermit { runCatching { ArtworkWeb.find(t.title, t.artist, t.durationSec) } }
            val data = answer.getOrNull()
            if (data != null) save(t, data) else if (answer.isSuccess) runCatching { none.writeText("") ; none.setLastModified(System.currentTimeMillis()) }
            saved(t)
        }
    }
}
