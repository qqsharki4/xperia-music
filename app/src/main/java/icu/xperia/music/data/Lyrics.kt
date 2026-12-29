package icu.xperia.music.data

import icu.xperia.music.App
import icu.xperia.music.plugins.PluginHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

    /** Формат NetEase со словами: «[начало,длина](начало,длина,0)слово(…)слово», всё в миллисекундах. */
    fun yrc(text: String): List<RawLine> = text.lines().mapNotNull { row ->
        val head = Regex("""^\[(\d+),(\d+)]""").find(row) ?: return@mapNotNull null
        val marks = Regex("""\((\d+),(\d+),-?\d+\)""").findAll(row, head.range.last + 1).toList()
        val words = marks.mapIndexed { i, m ->
            val start = m.groupValues[1].toLong()
            RawWord(row.substring(m.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: row.length), start, start + m.groupValues[2].toLong())
        }.filter { it.text.isNotEmpty() }
        val start = head.groupValues[1].toLong()
        RawLine(start, start + head.groupValues[2].toLong(), words.joinToString("") { it.text }.trim(), words)
    }

    /** Строка вида «作词 : имя»: авторы, а не слова песни. */
    fun credit(line: String) = Regex("""^[\p{IsHan}\s/·]{1,16}[:：]""").containsMatchIn(line)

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

/** Откуда берём текст. Порядок важен: при равном качестве побеждает первый. */
enum class LyricsSource(val title: String) {
    BETTER("Better Lyrics"), BINIMUM("Binimum"), LRCLIB("LRCLIB"), DEEZER("Deezer"), YOUTUBE("YouTube Music"), KUGOU("KuGou"), NETEASE("NetEase"),
}

/** Открытые базы текстов. Наружу уходят только исполнитель, название и длина. */
object LyricsWeb {
    /** rank: 0 точные слова, 1 строки, 2 текст без времени, 3 пометка «без слов». */
    private class Hit(val rank: Int, val lyrics: Lyrics)

    class Result(val lyrics: Lyrics?, val complete: Boolean)

    // Запрос нельзя прервать на полпути, поэтому он живёт отдельно: опоздавшую базу никто не ждёт
    private val net = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val LIMIT = 15_000L // дольше не ждём никого
    private const val GRACE = 1_500L // точный текст уже есть, но база получше ещё может ответить

    private fun ask(source: LyricsSource, rawTitle: String, rawArtist: String, seconds: Int): Deferred<kotlin.Result<Hit?>> {
        val title = LyricsFormat.clean(rawTitle)
        val artist = LyricsFormat.clean(rawArtist).split(Regex("""\s*[,;]\s*""")).first()
        return net.async {
            runCatching {
                when (source) {
                    LyricsSource.BETTER -> better(title, artist, seconds)
                    LyricsSource.BINIMUM -> binimum(title, artist, seconds)
                    LyricsSource.LRCLIB -> lrclib(title, artist, seconds)
                    LyricsSource.DEEZER -> lrcmux(title, artist, seconds, "deezer", source.title)
                    LyricsSource.YOUTUBE -> lrcmux(title, artist, seconds, "ytmusic", source.title)
                    LyricsSource.KUGOU -> lrcmux(title, artist, seconds, "kugou", source.title)
                    LyricsSource.NETEASE -> netease(title, artist, seconds)
                }?.takeIf { fits(it.lyrics, seconds) }
            }
        }
    }

    /** Текст длиннее самой песни: это другая версия. */
    private fun fits(l: Lyrics, seconds: Int) = seconds == 0 || l.lines.isEmpty() || l.lines.last().atMs <= (seconds + 5) * 1000L

    /** Текст из одной базы. null: там его нет. */
    suspend fun from(source: LyricsSource, title: String, artist: String, seconds: Int): Lyrics? = ask(source, title, artist, seconds).await().getOrThrow()?.lyrics

    /** Спрашивает все базы разом и берёт лучшее. */
    suspend fun find(title: String, artist: String, seconds: Int): Result = coroutineScope {
        val sources = LyricsSource.entries
        val answers = Channel<Pair<Int, kotlin.Result<Hit?>>>(Channel.UNLIMITED)
        val waits = sources.mapIndexed { i, source -> launch { answers.send(i to ask(source, title, artist, seconds).await()) } }
        val got = arrayOfNulls<kotlin.Result<Hit?>>(sources.size)
        fun best() = got.withIndex().filter { it.value?.getOrNull() != null }.minByOrNull { it.value!!.getOrNull()!!.rank }
        val began = System.nanoTime()
        fun passed() = (System.nanoTime() - began) / 1_000_000
        var until = LIMIT
        while (got.any { it == null }) {
            val (i, answer) = withTimeoutOrNull((until - passed()).coerceAtLeast(1)) { answers.receive() } ?: break
            got[i] = answer
            val top = best() ?: continue
            if (top.value!!.getOrNull()!!.rank > 0) { if (top.value!!.getOrNull()!!.rank == 1) until = minOf(until, passed() + 4 * GRACE); continue }
            if ((0 until top.index).all { got[it] != null }) break
            until = minOf(until, passed() + GRACE)
        }
        waits.forEach { it.cancel() }
        val top = best()?.value?.getOrNull()
        val failure = got.firstNotNullOfOrNull { it?.exceptionOrNull() }
        if (top == null && got.none { it?.isSuccess == true }) throw failure ?: IOException("Базы текстов не отвечают")
        Result(top?.lyrics, got.count { it?.isSuccess == true } >= sources.size - 2) // одна-две базы лежат почти всегда
    }

    /** Текст от плагина: LRC, а если меток времени нет, то просто слова. */
    fun own(text: String, source: String): Lyrics? = (hit(LyricsFormat.lrc(text), source) ?: plain(text, source))?.lyrics

    private fun hit(raw: List<RawLine>, source: String): Hit? {
        val lines = LyricsFormat.build(raw)
        if (lines.none { !it.pause }) return null
        val sung = raw.filter { it.text.isNotBlank() }
        val exact = sung.count { it.words.size > 1 || (it.words.isNotEmpty() && ' ' !in it.text) } * 10 >= sung.size * 8
        // Слова со звёздочками вместо мата хуже, чем честный текст по строкам
        val censored = sung.any { "**" in it.text }
        return Hit(if (exact && !censored) 0 else 1, Lyrics(lines, "", false, exact, source))
    }

    private fun plain(text: String, source: String) = if (text.isBlank()) null else Hit(2, Lyrics(emptyList(), text.trim(), false, false, source))
    private fun wordless(source: String) = Hit(3, Lyrics(emptyList(), "", true, false, source))

    private fun lrclib(title: String, artist: String, seconds: Int): Hit? {
        fun search(q: String) = JSONArray(get("https://lrclib.net/api/search?$q") ?: "[]").let { a -> List(a.length()) { a.getJSONObject(it) } }
            .filter { seconds == 0 || abs(it.optDouble("duration", 0.0) - seconds) <= 15 }.sortedBy { abs(it.optDouble("duration", 0.0) - seconds) }
        val found = search("artist_name=${enc(artist)}&track_name=${enc(title)}").ifEmpty { search("q=${enc("$artist $title")}") }
        fun text(o: JSONObject, key: String) = if (o.isNull(key)) "" else o.optString(key)
        // Другая версия песни собьёт подсветку, поэтому слова берём только при близкой длине
        val close = found.filter { seconds == 0 || abs(it.optDouble("duration", 0.0) - seconds) <= 4 }
        close.filter { it.optBoolean("hasWordSync") }.take(5).firstNotNullOfOrNull { o ->
            runCatching { hit(LyricsFormat.lyricsFile(text(o, "lyricsfile")), "LRCLIB") }.getOrNull()?.takeIf { it.lyrics.exact }
        }?.let { return it }
        found.firstOrNull { text(it, "syncedLyrics").isNotBlank() }?.let { o -> hit(LyricsFormat.lrc(text(o, "syncedLyrics")), "LRCLIB")?.let { return it } }
        found.firstOrNull { it.optBoolean("instrumental") }?.let { return wordless("LRCLIB") }
        return found.firstOrNull { text(it, "plainLyrics").isNotBlank() }?.let { plain(text(it, "plainLyrics"), "LRCLIB") }
    }

    /** Сборщик, который ходит в несколько сервисов. Просим каждый отдельно, чтобы можно было выбирать. */
    private fun lrcmux(title: String, artist: String, seconds: Int, id: String, name: String): Hit? {
        val o = JSONObject(get("https://api.lrcmux.dev/get?sources=$id&title=${enc(title)}&artist=${enc(artist)}" + if (seconds > 0) "&duration=$seconds" else "") ?: return null)
        val track = o.getJSONObject("track")
        if (!LyricsFormat.same(title, seconds, track.optString("title"), track.optDouble("duration", 0.0))) return null
        if (o.optJSONObject("meta")?.optBoolean("instrumental") == true) return wordless(name)
        val lines = o.optJSONArray("lines")?.let { a -> List(a.length()) { a.getJSONObject(it) } } ?: return null
        val raw = lines.filter { it.has("start") }.map { l ->
            val words = l.optJSONArray("words") ?: JSONArray()
            RawLine(l.getLong("start"), l.optLong("end").takeIf { it > 0 }, l.optString("text").trim(),
                List(words.length()) { words.getJSONObject(it) }.map { RawWord(it.getString("text"), it.getLong("start"), it.optLong("end").takeIf { e -> e > 0 }) })
        }
        hit(raw, name)?.let { return it }
        // У многих песен есть только слова, без времени строк
        return plain(lines.joinToString("\n") { it.optString("text").trim() }, name)
    }

    private fun better(title: String, artist: String, seconds: Int): Hit? {
        val o = JSONObject(get("https://lyrics-api.boidu.dev/getLyrics?s=${enc(title)}&a=${enc(artist)}" + if (seconds > 0) "&d=$seconds" else "") ?: return null)
        return if (o.isNull("ttml")) null else hit(LyricsFormat.ttml(o.getString("ttml")), "Better Lyrics")
    }

    private fun binimum(title: String, artist: String, seconds: Int): Hit? {
        val a = JSONObject(get("https://lyrics-api.binimum.org/?track=${enc(title)}&artist=${enc(artist)}" + if (seconds > 0) "&duration=$seconds" else "") ?: return null).optJSONArray("results") ?: return null
        val best = List(a.length()) { a.getJSONObject(it) }
            .filter { it.optString("lyricsUrl").startsWith("https://") && LyricsFormat.same(title, seconds, it.optString("track_name"), it.optDouble("duration", 0.0)) }
            .minWithOrNull(compareBy({ it.optString("timing_type") != "word" }, { abs(it.optDouble("duration", 0.0) - seconds) })) ?: return null
        return hit(LyricsFormat.ttml(get(best.getString("lyricsUrl")) ?: return null), "Binimum")
    }

    private fun netease(title: String, artist: String, seconds: Int): Hit? {
        fun letters(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val name = "NetEase"
        val found = JSONObject(get("https://music.163.com/api/cloudsearch/pc?type=1&limit=10&s=${enc("$artist $title")}") ?: return null).optJSONObject("result")?.optJSONArray("songs") ?: return null
        val song = List(found.length()) { found.getJSONObject(it) }.filter { o ->
            val singers = o.optJSONArray("ar") ?: JSONArray()
            LyricsFormat.same(title, seconds, o.optString("name"), o.optLong("dt") / 1000.0) &&
                (artist.isBlank() || (0 until singers.length()).map { letters(singers.getJSONObject(it).optString("name")) }.any { it.isNotEmpty() && (it in letters(artist) || letters(artist) in it) })
        }.minByOrNull { abs(it.optLong("dt") / 1000.0 - seconds) } ?: return null
        val o = JSONObject(get("https://music.163.com/api/song/lyric?id=${song.getLong("id")}&lv=-1&kv=-1&tv=-1&yv=-1&rv=-1") ?: return null)
        fun text(key: String) = o.optJSONObject(key)?.let { if (it.isNull("lyric")) "" else it.optString("lyric") }.orEmpty()
        if ("纯音乐" in text("lrc")) return wordless(name)
        fun clean(raw: List<RawLine>) = raw.filterNot { LyricsFormat.credit(it.text) }
        hit(clean(LyricsFormat.yrc(text("yrc"))), name)?.let { return it }
        hit(clean(LyricsFormat.lrc(text("lrc"))), name)?.let { return it }
        return plain(text("lrc").lines().filterNot { LyricsFormat.credit(it) || it.startsWith("[") }.joinToString("\n"), name)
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

    /** Растёт, когда текст трека сменили вручную. */
    val changes = MutableStateFlow(0)

    /** null: такой песни нет ни в одной базе. Без сети бросает исключение, чтобы можно было повторить. */
    suspend fun get(track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        val cache = file(track)
        val old = if (cache.exists()) runCatching { JSONObject(cache.readText()) }.getOrNull() else null
        val saved = old?.let { runCatching { read(it) }.getOrNull() }
        // Плагин со своей базой текстов главнее общих, но не главнее выбора вручную
        if (old?.optBoolean("picked") != true) PluginHost.lyrics(track.title, track.artist, track.durationSec)?.let { (name, text) -> LyricsWeb.own(text, name)?.let { return@withContext it } }
        // Неточный текст, найденный ещё до новых баз, один раз ищем заново
        if (!force && saved != null && (saved.exact || old.optBoolean("picked") || old.optInt("bases") >= BASES)) return@withContext saved
        val found = try { LyricsWeb.find(track.title, track.artist, track.durationSec) }
            catch (e: Exception) { if (e is CancellationException || saved == null) throw e; return@withContext saved }
        // Если ответили не все, текст сохраняем для работы без сети, но в следующий раз попробуем найти лучше
        if (found.lyrics != null) cache.writeText(write(found.lyrics).put("bases", if (found.complete) BASES else 0).toString())
        found.lyrics ?: saved
    }

    /** Источник, выбранный для трека вручную. null: выбирает приложение. */
    suspend fun picked(track: Track): String? = withContext(Dispatchers.IO) {
        runCatching { JSONObject(file(track).readText()) }.getOrNull()?.takeIf { it.optBoolean("picked") }?.optString("source")
    }

    /** Запоминает текст для трека. null: снова выбирает приложение. */
    suspend fun pick(track: Track, lyrics: Lyrics?) {
        withContext(Dispatchers.IO) { if (lyrics == null) file(track).delete() else file(track).writeText(write(lyrics).put("picked", true).toString()) }
        changes.value++
    }

    private const val BASES = 7 // сколько баз было, когда искали

    private fun write(l: Lyrics) = JSONObject().put("bases", BASES).put("plain", l.plain).put("instrumental", l.instrumental).put("exact", l.exact).put("source", l.source)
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
