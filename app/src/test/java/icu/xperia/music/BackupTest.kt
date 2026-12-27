package icu.xperia.music

import icu.xperia.music.data.Backup
import icu.xperia.music.data.Play
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BackupTest {
    private val zone = ZoneOffset.UTC
    private var id = 0L
    private fun play(day: String, title: String, hour: Int = 10, sec: Long = 100, counted: Boolean = true) =
        Play(++id, title, "Кино", 180, LocalDate.parse(day).atTime(hour, 0).toInstant(zone).toEpochMilli(), sec * 1000 + 400, counted)

    private fun apply(have: List<Play>, ch: Backup.Change) = have.filter { it.id !in ch.remove } + ch.add.map { it.copy(id = ++id) }
    private fun load(have: List<Play>, text: String) = apply(have, Backup.merge(have, Backup.read(text, zone), zone))
    private fun count(l: List<Play>) = l.count { it.counted }
    private fun sec(l: List<Play>) = l.sumOf { it.listenedMs } / 1000

    /** Как файл выглядит после плагина: он знает только свои поля. */
    private fun plugin(text: String) = JSONObject(text).apply { remove("xperia_plays") }.toString()

    private val mine = listOf(play("2026-12-20", "Группа крови"), play("2026-12-20", "Группа крови", 20), play("2026-12-20", "Кукушка", 11, 5, false), play("2026-12-21", "Кукушка"))

    @Test fun pluginFormat() {
        val o = JSONObject(Backup.write(mine, zone))
        assertEquals(3, o.getInt("total_tracks"))
        assertEquals("2026-12-20", o.getString("max_day_seconds_date"))
        val day = o.getJSONObject("days").getJSONObject("2026-12-20")
        assertEquals(2, day.getInt("tracks"))
        val song = day.getJSONArray("songs").getJSONObject(0)
        assertEquals("Группа крови", song.getString("title")); assertEquals(2, song.getInt("count")); assertEquals(200, song.getInt("listen_time")); assertEquals(180, song.getInt("track_duration"))
    }

    @Test fun ownFileIsExact() {
        val text = Backup.write(mine, zone)
        val moved = load(emptyList(), text)
        assertEquals(mine.map { it.copy(id = 0) }.toSet(), moved.map { it.copy(id = 0) }.toSet())
        assertTrue(Backup.merge(moved, Backup.read(text, zone), zone).add.isEmpty())
        // Два телефона с разной историей складываются
        val other = listOf(play("2026-12-20", "Группа крови", 15), play("2026-12-22", "Звезда"))
        assertEquals(5, count(load(other, text)))
    }

    @Test fun pluginAndBack() {
        // Наша же статистика после плагина не удваивается
        val text = plugin(Backup.write(mine, zone))
        assertTrue(Backup.merge(mine, Backup.read(text, zone), zone).add.isEmpty())
        // Пустая прога получает те же суммы, но без времени суток
        val moved = load(emptyList(), text)
        assertEquals(3, count(moved)); assertEquals(305, sec(moved).toInt()); assertTrue(moved.none { it.timed })
        assertTrue(Backup.merge(moved, Backup.read(text, zone), zone).add.isEmpty())
        // Потом пришёл точный файл: суммы заменяются настоящими прослушиваниями
        val exact = load(moved, Backup.write(mine, zone))
        assertEquals(3, count(exact)); assertEquals(4, exact.count { it.timed }); assertTrue(exact.none { !it.timed && it.counted })
    }

    @Test fun pluginHasMore() {
        val text = """{"days":{"2026-12-20":{"seconds":700,"tracks":5,"songs":[{"title":"Группа крови","artist":"Кино","count":5,"listen_time":700,"duration":700,"track_duration":180}]},"мусор":{"songs":[]}}}"""
        val now = load(mine, text)
        assertEquals(5 + 1, count(now))
        assertEquals(700, now.filter { it.title == "Группа крови" }.sumOf { it.listenedMs } / 1000)
    }

    @Test fun notStats() { assertThrows(Exception::class.java) { Backup.read("{}", zone) }; assertThrows(Exception::class.java) { Backup.read("привет", zone) } }
}
