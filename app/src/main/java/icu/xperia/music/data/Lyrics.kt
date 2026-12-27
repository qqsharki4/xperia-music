package icu.xperia.music.data

import icu.xperia.music.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/** Кусочек строки со своим временем: слово или слог. Пробел после него лежит в text. */
data class LyricWord(val text: String, val start: Long, val end: Long)

/** pause: проигрыш, вместо слов текут точки. */
data class LyricLine(val atMs: Long, val words: List<LyricWord>, val pause: Boolean = false) {
    val text: String get() = words.joinToString("") { it.text }
}

/** exact: время каждого слова настоящее, а не рассчитанное по длине строки. */
data class Lyrics(val lines: List<LyricLine>, val plain: String, val instrumental: Boolean, val exact: Boolean, val source: String)

/** Строка из базы как есть. words пустой, если известно только время строки. */
data class RawLine(val start: Long, val end: Long?, val text: String, val words: List<RawWord> = emptyList())
data class RawWord(val text: String, val start: Long, val end: Long?)

/** Разбор форматов. Без Android, чтобы проверять тестами. */
object LyricsFormat {
    private const val PAUSE = 5_000L
    private val stamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** Обычный LRC. У одной строки бывает несколько меток времени. */
    fun lrc(text: String): List<RawLine> = text.lines().flatMap { line ->
        val stamps = stamp.findAll(line).toList()
        val words = line.replace(stamp, "").replace(Regex("""<\d+:[\d.:]+>"""), "").trim()
        stamps.map { m ->
            val fraction = m.groupValues[3].let { if (it.isEmpty()) 0 else it.padEnd(3, '0').toLong() }
            RawLine(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + fraction, null, words)
        }
    }.sortedBy { it.start }

    /** Файл LRCLIB со словами: простое подмножество YAML, целая библиотека ради него не нужна. */
    fun lyricsFile(text: String): List<RawLine> {
        val pair = Regex("""^([a-z_]+):(?:\s+(.*))?$""")
        class Item { val fields = HashMap<String, String>(); val words = ArrayList<Item>(); var last = "" }
        val lines = ArrayList<Item>()
        var inside = false
        var base = -1
        var current: Item? = null
        for (raw in text.lines()) {
            if (raw.isBlank()) continue
            var indent = raw.length - raw.trimStart().length
            var row = raw.trim()
            val dash = row.startsWith("- ")
            if (indent == 0 && !dash) { inside = row == "lines:"; continue }
            if (!inside) continue
            if (dash) {
                if (base < 0) base = indent
                current = Item()
                if (indent <= base) lines.add(current) else lines.lastOrNull()?.words?.add(current)
                row = row.drop(2).trim(); indent += 2
            }
            val item = current ?: continue
            val m = pair.find(row)
            if (m != null) { item.last = m.groupValues[1]; item.fields[item.last] = m.groupValues[2] }
            else item.fields[item.last] = item.fields[item.last].orEmpty() + " " + row // длинная строка перенесена
            // «end_ms» строки может стоять после слов, тогда отступ возвращается к строке
            if (m != null && !dash && indent <= base + 2 && lines.lastOrNull() !== item) lines.last().fields[item.last] = item.fields.remove(item.last)!!
        }
        fun ms(i: Item, key: String) = i.fields[key]?.trim()?.toLongOrNull()
        return lines.mapNotNull { l ->
            RawLine(ms(l, "start_ms") ?: return@mapNotNull null, ms(l, "end_ms"), unquote(l.fields["text"].orEmpty()).trim(),
                l.words.mapNotNull { w -> RawWord(unquote(w.fields["text"].orEmpty()), ms(w, "start_ms") ?: return@mapNotNull null, ms(w, "end_ms")) })
        }
    }

    private fun unquote(s: String): String = when {
        s.length >= 2 && s.first() == '\'' && s.last() == '\'' -> s.substring(1, s.length - 1).replace("''", "'")
        s.length >= 2 && s.first() == '"' && s.last() == '"' -> Regex("""\\(x[0-9a-fA-F]{2}|u[0-9a-fA-F]{4}|.)""").replace(s.substring(1, s.length - 1)) {
            val e = it.groupValues[1]
            if (e.length > 1) e.drop(1).toInt(16).toChar().toString() else when (e) { "n" -> " "; "t" -> " "; else -> e }
        }
        else -> s
    }

    /** TTML: строки <p>, внутри слова или слоги <span>. Подпевки (x-bg) пропускаем, они накладываются на основной голос. */
    fun ttml(xml: String): List<RawLine> {
        // DOCTYPE в таких файлах не бывает, а разбирать его из чужого файла небезопасно
        if (xml.contains("<!DOCTYPE", true)) return emptyList()
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        val p = document.getElementsByTagName("p")
        return List(p.length) { p.item(it) as Element }.mapNotNull { e ->
            val words = ArrayList<RawWord>()
            val text = StringBuilder()
            fun walk(node: Node) {
                val children = node.childNodes
                for (i in 0 until children.length) {
                    val child = children.item(i)
                    if (child is Element) {
                        if (child.getAttribute("ttm:role") == "x-bg") continue
                        val start = clock(child.getAttribute("begin"))
                        if (start != null && child.getElementsByTagName("span").length == 0) {
                            words.add(RawWord(child.textContent, start, clock(child.getAttribute("end"))))
                            text.append(child.textContent)
                        } else walk(child)
                    } else if (child.nodeType == Node.TEXT_NODE) {
                        val s = child.nodeValue.replace(Regex("""\s+"""), " ")
                        if (s.isBlank() && words.isEmpty()) continue
                        text.append(s)
                        words.lastOrNull()?.let { words[words.lastIndex] = it.copy(text = it.text + s) }
                    }
                }
            }
            walk(e)
            RawLine(clock(e.getAttribute("begin")) ?: words.firstOrNull()?.start ?: return@mapNotNull null, clock(e.getAttribute("end")), text.toString().trim(), words)
        }.filter { it.text.isNotEmpty() }
    }

    /** «14.865», «4:07.633», «1:02:03.5», «12.5s». */
    private fun clock(s: String): Long? {
        if (s.isBlank()) return null
        var seconds = 0.0
        for (part in s.trim().removeSuffix("s").split(':')) seconds = seconds * 60 + (part.toDoubleOrNull() ?: return null)
        return Math.round(seconds * 1000)
    }

    /** Приводит к виду для экрана: у каждого слова есть начало и конец, в длинных паузах стоят точки. */
    fun build(raw: List<RawLine>): List<LyricLine> {
        val sorted = raw.sortedBy { it.start }
        val out = ArrayList<LyricLine>()
        var free = 0L // когда закончилось предыдущее слово
        sorted.forEachIndexed { i, line ->
            if (line.text.isBlank()) return@forEachIndexed // пустая строка только ограничивает предыдущую
            val next = sorted.getOrNull(i + 1)?.start?.takeIf { it > line.start } ?: Long.MAX_VALUE
            if (line.start - free >= PAUSE) out.add(pause(free, line.start))
            val words = if (line.words.isNotEmpty()) timed(line, next) else guessed(line, next)
            out.add(LyricLine(minOf(line.start, words.first().start), words))
            free = maxOf(free, words.last().end)
        }
        return out
    }

    private fun timed(line: RawLine, next: Long): List<LyricWord> {
        val w = line.words.sortedBy { it.start }
        return w.mapIndexed { i, word ->
            val limit = w.getOrNull(i + 1)?.start ?: line.end ?: minOf(next, word.start + 150L * word.text.length + 300)
            LyricWord(word.text, word.start, (word.end ?: limit).coerceAtLeast(word.start + 1))
        }.let { list -> list.dropLast(1) + list.last().let { it.copy(text = it.text.trimEnd()) } }
    }

    /** Время слов неизвестно: делим строку по длине слов. Поют обычно не всю паузу до следующей строки. */
    private fun guessed(line: RawLine, next: Long): List<LyricWord> {
        val parts = line.text.trim().split(Regex("""\s+"""))
        val end = line.end ?: minOf(next, line.start + maxOf(1_200L, line.text.length * 130L))
        val total = parts.sumOf { it.length + 1 }
        var done = 0
        return parts.mapIndexed { i, p ->
            val from = line.start + (end - line.start) * done / total
            done += p.length + 1
            LyricWord(if (i < parts.lastIndex) "$p " else p, from, (line.start + (end - line.start) * done / total).coerceAtLeast(from + 1))
        }
    }

    private fun pause(from: Long, to: Long): LyricLine {
        val step = (to - from) / 3
        return LyricLine(from, List(3) { LyricWord("●  ".take(if (it < 2) 3 else 1), from + step * it, from + step * (it + 1)) }, true)
    }

    /** В названиях из Telegram много мусора: «(feat. …)», «[Official]», «prod. …». Для поиска он только мешает. */
    fun clean(s: String): String = s.replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
        .replace(Regex("""(?i)\s(feat\.?|ft\.?|prod\.?)\s.*$"""), " ").replace(Regex("""\s+"""), " ").trim().ifEmpty { s.trim() }

    /** Та ли это песня: название совпадает, длина отличается не больше чем на 4 секунды. */
    fun same(title: String, seconds: Int, foundTitle: String, foundSeconds: Double): Boolean {
        fun letters(s: String) = clean(s).lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }
        val a = letters(title); val b = letters(foundTitle)
        val named = a == b || (minOf(a.length, b.length) >= 4 && (a in b || b in a))
        return named && (seconds == 0 || foundSeconds <= 0 || abs(foundSeconds - seconds) <= 4)
    }
}

/** Открытые базы текстов. Наружу уходят только исполнитель, название и длина. */
object LyricsWeb {
    /** rank: 0 точные слова, 1 строки, 2 текст без времени. */
    private class Hit(val rank: Int, val lyrics: Lyrics)

    class Result(val lyrics: Lyrics?, val complete: Boolean)

    suspend fun find(rawTitle: String, rawArtist: String, seconds: Int): Result = coroutineScope {
        val title = LyricsFormat.clean(rawTitle)
        val artist = LyricsFormat.clean(rawArtist).split(Regex("""\s*[,;]\s*""")).first()
        // Порядок важен: при равном качестве берём первую
        val answers = listOf(::binimum, ::lrclib, ::lrcmux).map { source ->
            async(Dispatchers.IO) { runCatching { source(title, artist, seconds) }.onFailure { if (it is CancellationException) throw it } }
        }.awaitAll()
        if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        Result(answers.mapNotNull { it.getOrNull() }.minByOrNull { it.rank }?.lyrics, answers.all { it.isSuccess })
    }

    private fun hit(raw: List<RawLine>, source: String): Hit? {
        val lines = LyricsFormat.build(raw)
        if (lines.none { !it.pause }) return null
        val sung = raw.filter { it.text.isNotBlank() }
        val exact = sung.count { it.words.size > 1 || (it.words.isNotEmpty() && ' ' !in it.text) } * 10 >= sung.size * 8
        return Hit(if (exact) 0 else 1, Lyrics(lines, "", false, exact, source))
    }

    private fun lrclib(title: String, artist: String, seconds: Int): Hit? {
        fun search(q: String) = JSONArray(get("https://lrclib.net/api/search?$q") ?: "[]").let { a -> List(a.length()) { a.getJSONObject(it) } }
            .filter { seconds == 0 || abs(it.optDouble("duration", 0.0) - seconds) <= 15 }.sortedBy { abs(it.optDouble("duration", 0.0) - seconds) }
        val found = search("artist_name=${enc(artist)}&track_name=${enc(title)}").ifEmpty { search("q=${enc("$artist $title")}") }
        fun text(o: JSONObject, key: String) = if (o.isNull(key)) "" else o.optString(key)
        // Другая версия песни собьёт подсветку, поэтому слова берём только при близкой длине
        val close = found.filter { seconds == 0 || abs(it.optDouble("duration", 0.0) - seconds) <= 4 }
        close.filter { it.optBoolean("hasWordSync") }.take(5).firstNotNullOfOrNull { o ->
            runCatching { hit(LyricsFormat.lyricsFile(text(o, "lyricsfile")), "LRCLIB") }.getOrNull()?.takeIf { it.rank == 0 }
        }?.let { return it }
        found.firstOrNull { text(it, "syncedLyrics").isNotBlank() }?.let { o -> hit(LyricsFormat.lrc(text(o, "syncedLyrics")), "LRCLIB")?.let { return it } }
        found.firstOrNull { it.optBoolean("instrumental") }?.let { return Hit(2, Lyrics(emptyList(), "", true, false, "LRCLIB")) }
        return found.firstOrNull { text(it, "plainLyrics").isNotBlank() }?.let { Hit(2, Lyrics(emptyList(), text(it, "plainLyrics"), false, false, "LRCLIB")) }
    }

    private fun lrcmux(title: String, artist: String, seconds: Int): Hit? {
        val o = JSONObject(get("https://api.lrcmux.dev/get?title=${enc(title)}&artist=${enc(artist)}" + if (seconds > 0) "&duration=$seconds" else "") ?: return null)
        val track = o.getJSONObject("track")
        if (!LyricsFormat.same(title, seconds, track.optString("title"), track.optDouble("duration", 0.0))) return null
        val lines = o.optJSONArray("lines")?.let { a -> List(a.length()) { a.getJSONObject(it) } } ?: return null
        val raw = lines.filter { it.has("start") }.map { l ->
            val words = l.optJSONArray("words") ?: JSONArray()
            RawLine(l.getLong("start"), l.optLong("end").takeIf { it > 0 }, l.optString("text").trim(),
                List(words.length()) { words.getJSONObject(it) }.map { RawWord(it.getString("text"), it.getLong("start"), it.optLong("end").takeIf { e -> e > 0 }) })
        }
        hit(raw, "lrcmux")?.let { return it }
        // У многих песен есть только слова, без времени строк
        val plain = lines.joinToString("\n") { it.optString("text").trim() }.trim()
        return if (plain.isEmpty()) null else Hit(2, Lyrics(emptyList(), plain, false, false, "lrcmux"))
    }

    private fun binimum(title: String, artist: String, seconds: Int): Hit? {
        val a = JSONObject(get("https://lyrics-api.binimum.org/?track=${enc(title)}&artist=${enc(artist)}" + if (seconds > 0) "&duration=$seconds" else "") ?: return null).optJSONArray("results") ?: return null
        val best = List(a.length()) { a.getJSONObject(it) }
            .filter { it.optString("timing_type") == "word" && it.optString("lyricsUrl").startsWith("https://") && LyricsFormat.same(title, seconds, it.optString("track_name"), it.optDouble("duration", 0.0)) }
            .minByOrNull { abs(it.optDouble("duration", 0.0) - seconds) } ?: return null
        return hit(LyricsFormat.ttml(get(best.getString("lyricsUrl")) ?: return null), "binimum")
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** null: такой песни нет. */
    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "XperiaMusic")
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode != 200) throw IOException("${c.url.host} ответил ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }.decodeToString()
        } finally {
            c.disconnect()
        }
    }
}

/** Найденные тексты хранятся на телефоне. */
object LyricsStore {
    private fun file(t: Track) = File(File(App.instance.filesDir, "lyrics").apply { mkdirs() }, t.uniqueId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".v2.json")

    /** null: такой песни нет ни в одной базе. Без сети бросает исключение, чтобы можно было повторить. */
    suspend fun get(track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        val cache = file(track)
        if (!force && cache.exists()) runCatching { return@withContext read(JSONObject(cache.readText())) }
        val found = LyricsWeb.find(track.title, track.artist, track.durationSec)
        // Если какая-то база не ответила, в следующий раз попробуем найти лучше
        if (found.lyrics != null && (found.lyrics.exact || found.complete)) cache.writeText(write(found.lyrics).toString())
        found.lyrics
    }

    private fun write(l: Lyrics) = JSONObject().put("plain", l.plain).put("instrumental", l.instrumental).put("exact", l.exact).put("source", l.source)
        .put("lines", JSONArray(l.lines.map { line ->
            JSONObject().put("t", line.atMs).put("p", line.pause).put("w", JSONArray(line.words.map { JSONArray(listOf(it.text, it.start, it.end)) }))
        }))

    private fun read(o: JSONObject): Lyrics {
        val lines = o.getJSONArray("lines")
        return Lyrics(List(lines.length()) { lines.getJSONObject(it) }.map { l ->
            val w = l.getJSONArray("w")
            LyricLine(l.getLong("t"), List(w.length()) { w.getJSONArray(it) }.map { LyricWord(it.getString(0), it.getLong(1), it.getLong(2)) }, l.optBoolean("p"))
        }, o.getString("plain"), o.getBoolean("instrumental"), o.getBoolean("exact"), o.getString("source"))
    }
}
