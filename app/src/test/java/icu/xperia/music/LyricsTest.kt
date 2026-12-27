package icu.xperia.music

import icu.xperia.music.data.LyricsFormat
import icu.xperia.music.data.LyricsWeb
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LyricsTest {
    @Test fun lrc() {
        val lines = LyricsFormat.lrc("[ar:Кино]\n[00:12.5] Раз\n[00:05.25][01:02.123] Припев\nбез времени\n[00:20] ")
        assertEquals(listOf(5250L, 12500L, 20000L, 62123L), lines.map { it.start })
        assertEquals("Припев", lines.last().text)
    }

    @Test fun lyricsFile() {
        val raw = LyricsFormat.lyricsFile("""
version: '1.0'
metadata:
  title: Песня
lines:
- text: 'Don''t: место, но'
  start_ms: 45500
  words:
  - text: 'Don''t: '
    start_ms: 45500
  - text: 'место, '
    start_ms: 46000
    end_ms: 46400
  - text: "\u043dо"
    start_ms: 47000
  end_ms: 51082
- text: очень длинная строка, которую
    перенесли
  start_ms: 60000
plain: text
""".trimIndent())
        assertEquals(2, raw.size)
        assertEquals("Don't: место, но", raw[0].text)
        assertEquals(listOf("Don't: ", "место, ", "но"), raw[0].words.map { it.text })
        assertEquals(51082L, raw[0].end)
        assertEquals("очень длинная строка, которую перенесли", raw[1].text)
        val lines = LyricsFormat.build(raw)
        assertEquals(listOf(true, false, true, false), lines.map { it.pause }) // вступление и проигрыш
        assertEquals(46000L, lines[1].words[0].end)
        assertEquals(46400L, lines[1].words[1].end)
        assertEquals(51082L, lines[1].words[2].end)
    }

    @Test fun ttml() {
        val xml = """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body dur="4:07.633"><div><p begin="14.865" end="18.295"><span begin="14.865" end="15.273">Like</span> <span begin="15.5" end="15.779">le</span><span begin="15.779" end="16.014">gend</span><span ttm:role="x-bg"><span begin="16" end="17">(ooh)</span></span></p><p begin="1:02.5" end="1:04">Просто строка</p></div></body></tt>"""
        val raw = LyricsFormat.ttml(xml)
        assertEquals("Like legend", raw[0].text)
        assertEquals(listOf("Like ", "le", "gend"), raw[0].words.map { it.text })
        assertEquals(15273L, raw[0].words[0].end)
        assertEquals(62500L, raw[1].start)
        assertTrue(LyricsFormat.ttml("<!DOCTYPE x>" + xml).isEmpty())
    }

    @Test fun yrc() {
        val raw = LyricsFormat.yrc("{\"t\":0}\n[1000,900](1000,300,0)Раз (1300,600,0)два")
        assertEquals("Раз два", raw.single().text)
        assertEquals(listOf(1000L, 1300L), raw.single().words.map { it.start })
        assertEquals(1900L, raw.single().words.last().end)
        assertTrue(LyricsFormat.credit("作词 : Кто-то")); assertFalse(LyricsFormat.credit("Он сказал: пора"))
    }

    @Test fun guessedWordsFillTheLine() {
        val line = LyricsFormat.build(LyricsFormat.lrc("[00:01.00] раз двадцать\n[00:03.00] дальше")).first()
        assertEquals("раз двадцать", line.text)
        assertEquals(1000L, line.words.first().start)
        assertTrue(line.words[0].end - line.words[0].start < line.words[1].end - line.words[1].start)
        assertTrue(line.words.last().end <= 3000)
    }

    @Test fun matching() {
        assertEquals("Get Lucky", LyricsFormat.clean("Get Lucky (feat. Pharrell Williams) [Official Audio]"))
        assertEquals("(Скобки)", LyricsFormat.clean("(Скобки)"))
        assertTrue(LyricsFormat.same("Судно", 141, "Судно (Борис Рыжий)", 141.0))
        assertFalse(LyricsFormat.same("Судно", 141, "Судно", 160.0))
        assertFalse(LyricsFormat.same("Minor", 176, "Major", 176.0))
    }

    /** Настоящие базы. Они могут не ответить, поэтому в сборке этот тест идёт отдельным необязательным шагом. */
    @Test fun live() = runBlocking {
        assumeTrue(System.getenv("LIVE_LYRICS") == "1")
        val songs = listOf(Triple("Группа крови", "Кино", 286), Triple("Minor", "Miyagi & Andy Panda", 176), Triple("Малый повзрослел", "Макс Корж", 207), Triple("Положение", "Скриптонит", 283),
            Triple("Get Lucky", "Daft Punk", 248), Triple("Девочка с каре", "Мукка", 157), Triple("Кукла колдуна", "Король и Шут", 204), Triple("Дико, например", "Pharaoh", 168))
        val exact = songs.count { (title, artist, seconds) ->
            val l = LyricsWeb.find(title, artist, seconds).lyrics
            val sample = l?.lines?.firstOrNull { !it.pause }
            println("LIVE $artist - $title: ${l?.source} exact=${l?.exact} lines=${l?.lines?.size} ${sample?.words?.take(4)}")
            l?.exact == true
        }
        println("LIVE exact $exact of ${songs.size}")
        assertTrue(exact >= songs.size / 2)
        for (source in icu.xperia.music.data.LyricsSource.entries) {
            val l = runCatching { LyricsWeb.from(source, "порезы на руках", "FORTUNA 812, elox1m", 144) }
            println("LIVE source ${source.title}: ${l.exceptionOrNull() ?: l.getOrNull()?.let { "exact=${it.exact} lines=${it.lines.size} plain=${it.plain.length}" }}")
        }
        // У этой песни в базах нет времени строк, но сам текст показать надо
        val plain = LyricsWeb.find("я ненавижу себя", "ink street 101", 186).lyrics
        println("LIVE plain ${plain?.source} ${plain?.plain?.lines()?.size}")
        assertTrue(plain != null && (plain.lines.isNotEmpty() || plain.plain.isNotBlank()))
    }
}
