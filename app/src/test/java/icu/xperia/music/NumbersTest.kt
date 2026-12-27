package icu.xperia.music

import icu.xperia.music.data.Numbers
import icu.xperia.music.data.Play
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class NumbersTest {
    private val today = LocalDate.of(2026, 12, 27) // воскресенье
    private fun play(ago: Long, artist: String, title: String = "t", hour: Int = 10, min: Long = 3, counted: Boolean = true) =
        Play(0, title, artist, 180, today.minusDays(ago).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), min * 60_000, counted)
    private fun numbers(all: List<Play>, from: LocalDate?) =
        Numbers.of(all.sortedBy { it.startedAt }, from, today, ZoneOffset.UTC, today.atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli())

    @Test fun week() {
        val n = numbers(listOf(play(0, "A"), play(0, "A", hour = 22, min = 5), play(1, "B"), play(2, "B", counted = false, min = 1), play(8, "A", min = 6), play(20, "C"), play(21, "C"), play(22, "C"), play(23, "C")), today.minusDays(6))
        assertEquals(12 * 60_000L, n.totalMs)
        assertEquals(6 * 60_000L, n.beforeMs)
        assertEquals(3, n.counted)
        assertEquals(2, n.tracks)
        assertEquals(listOf("B"), n.newArtists)
        assertEquals(25, n.skippedPercent)
        assertEquals(3, n.streak)
        assertEquals(4, n.bestStreak)
        assertEquals(today to 8 * 60_000L, n.bestDay)
        assertEquals(5 * 60_000L, n.byHour[22])
        assertEquals(8 * 60_000L, n.byWeekday[6])
        assertEquals(12 * 60_000L / 7, n.perDayMs)
    }

    @Test fun shortHistory() {
        val n = numbers(listOf(play(1, "A")), today.minusDays(29))
        assertNull(n.beforeMs)
        assertEquals(emptyList<String>(), n.newArtists)
        assertEquals(90_000L, n.perDayMs) // делим на два дня, а не на тридцать
        assertEquals(1, n.streak)
    }

    @Test fun empty() = assertEquals(0, numbers(emptyList(), null).skippedPercent)
}
