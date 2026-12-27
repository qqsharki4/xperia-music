package icu.xperia.music.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Все цифры статистики за период. Без Android, чтобы проверять тестами. */
data class Numbers(
    val plays: List<Play>,
    val totalMs: Long,
    /** Сколько было за такой же период до этого. null, если сравнивать не с чем. */
    val beforeMs: Long?,
    val counted: Int,
    val tracks: Int,
    val artists: Int,
    val newArtists: List<String>,
    /** Доля треков, которые выключили раньше половины, в процентах. */
    val skippedPercent: Int,
    val perDayMs: Long,
    val activeDays: Int,
    val byHour: List<Long>,
    val byWeekday: List<Long>,
    val bestDay: Pair<LocalDate, Long>?,
    val streak: Int,
    val bestStreak: Int,
) {
    companion object {
        fun day(p: Play, zone: ZoneId): LocalDate = Instant.ofEpochMilli(p.startedAt).atZone(zone).toLocalDate()

        /** from == null: за всё время. */
        fun of(all: List<Play>, from: LocalDate?, today: LocalDate, zone: ZoneId, now: Long, artists: (Play) -> List<String> = { listOf(it.artist) }): Numbers {
            val days = all.associateWith { day(it, zone) }
            val plays = if (from == null) all else all.filter { days.getValue(it) >= from }
            val first = days.values.minOrNull() ?: today
            val start = maxOf(from ?: first, first)
            val length = from?.let { today.toEpochDay() - it.toEpochDay() + 1 }
            val before = if (from == null || length == null) 0L
                else all.filter { val d = days.getValue(it); d < from && d >= from.minusDays(length) }.sumOf { it.listenedMs }
            val counted = plays.filter { it.counted }
            // Трек, который играет прямо сейчас, ещё не пропущен
            val finished = plays.filter { it.timed }.filter { it.counted || it.startedAt + it.durationSec * 1000L < now }
            val hours = LongArray(24); val week = LongArray(7)
            plays.forEach { p ->
                if (p.timed) hours[Instant.ofEpochMilli(p.startedAt).atZone(zone).hour] += p.listenedMs
                week[days.getValue(p).dayOfWeek.value - 1] += p.listenedMs
            }
            val byDay = plays.groupBy { days.getValue(it) }.mapValues { (_, v) -> v.sumOf { it.listenedMs } }
            val total = plays.sumOf { it.listenedMs }
            return Numbers(
                plays, total, before.takeIf { it > 0 }, counted.size,
                counted.distinctBy { it.artist to it.title }.size, counted.flatMapTo(HashSet()) { p -> artists(p).map { Artists.same(it) } }.size,
                if (from == null || first >= from) emptyList()
                else all.filter { it.counted }.flatMap { p -> artists(p).map { it to p } }.groupBy { Artists.same(it.first) }.values.filter { v -> v.minOf { days.getValue(it.second) } >= from }
                    .sortedByDescending { it.size }.map { it.first().first },
                if (finished.isEmpty()) 0 else finished.count { !it.counted } * 100 / finished.size,
                total / (today.toEpochDay() - start.toEpochDay() + 1).coerceAtLeast(1), byDay.size,
                hours.toList(), week.toList(), byDay.maxByOrNull { it.value }?.toPair(),
                streak(days.values.toSet(), today), bestStreak(days.values.toSet()),
            )
        }

        /** Сегодняшний день без музыки серию ещё не рвёт. */
        private fun streak(days: Set<LocalDate>, today: LocalDate): Int {
            var d = if (today in days) today else today.minusDays(1)
            var n = 0
            while (d in days) { n++; d = d.minusDays(1) }
            return n
        }

        private fun bestStreak(days: Set<LocalDate>): Int {
            var best = 0; var run = 0; var previous: LocalDate? = null
            days.sorted().forEach { d ->
                run = if (previous?.plusDays(1) == d) run + 1 else 1
                previous = d
                best = maxOf(best, run)
            }
            return best
        }
    }
}
