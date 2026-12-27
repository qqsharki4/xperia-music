package icu.xperia.music

import icu.xperia.music.data.Play
import icu.xperia.music.data.Run
import org.junit.Assert.assertEquals
import org.junit.Test

class RunTest {
    private val minute = 60_000L
    private fun play(title: String, atMin: Int, timed: Boolean = true) = Play(atMin.toLong(), title, "A", 180, atMin * minute, 3 * minute, true, timed)

    @Test fun repeatsBecomeOne() {
        val runs = Run.of((29 downTo 0).map { play("a", it * 3) })
        assertEquals(1, runs.size)
        assertEquals(30, runs[0].plays.size)
        assertEquals(90 * minute, runs[0].listenedMs)
        assertEquals(0L, runs[0].first.startedAt)
        assertEquals(90 * minute, runs[0].endedAt)
    }
    @Test fun otherTrackSplits() = assertEquals(listOf(1, 1, 2), Run.of(listOf(play("a", 9), play("b", 6), play("a", 3), play("a", 0))).map { it.plays.size })
    @Test fun longBreakSplits() = assertEquals(listOf(1, 1), Run.of(listOf(play("a", 300), play("a", 0))).map { it.plays.size })
    @Test fun fileNotMixedWithReal() = assertEquals(listOf(1, 2), Run.of(listOf(play("a", 6), play("a", 3, false), play("a", 0, false))).map { it.plays.size })
}
