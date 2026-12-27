package icu.xperia.music

import icu.xperia.music.player.Steady
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyTest {
    private val frame = 16f

    @Test fun `звук дрожит и отстаёт, а время назад не идёт`() {
        val s = Steady()
        s.step(0f, 10_000f, 1f, true, 0)
        var before = s.ms
        for (i in 1..2000) {
            val stuck = if (i > 600) 700f else 0f // звук застрял на 0,7 с
            s.step(frame, 10_000f + i * frame - stuck + (i * 37 % 90 - 45), 1f, true, 0)
            assertTrue("кадр $i: ${s.ms} раньше $before", s.ms >= before)
            before = s.ms
        }
        assertEquals(10_000f + 2000 * frame - 700, s.ms, 80f)
    }

    @Test fun `пауза не отдёргивает назад`() {
        val s = Steady()
        s.step(0f, 5_000f, 1f, true, 0)
        repeat(10) { s.step(frame, 5_000f, 1f, true, 0) }
        val before = s.ms
        assertTrue(before > 5_040f)
        s.step(frame, 5_000f, 1f, false, 0)
        assertEquals(before, s.ms, 0f)
    }

    @Test fun `перемотка срабатывает сразу в обе стороны`() {
        val s = Steady()
        s.step(0f, 5_000f, 1f, true, 0)
        assertTrue(s.step(frame, 4_800f, 1f, true, 1)); assertEquals(4_800f, s.ms, 0f)
        assertTrue(s.step(frame, 60_000f, 1f, true, 2)); assertEquals(60_000f, s.ms, 0f)
        assertTrue(s.step(frame, 100f, 1f, false, 3)); assertEquals(100f, s.ms, 0f)
    }
}
