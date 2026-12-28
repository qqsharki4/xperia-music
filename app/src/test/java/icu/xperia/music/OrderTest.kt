package icu.xperia.music

import icu.xperia.music.player.Order
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderTest {
    private val queue = "ABCDEF".toList()

    /** Очередь по порядку и порядок при перемешивании после переезда. */
    private fun move(track: Char, current: Char, next: Boolean, shuffled: String): Pair<String, String> {
        val from = queue.indexOf(track); val cur = queue.indexOf(current)
        val to = Order.target(queue.size, cur, from, next)
        val order = Order.moved(shuffled.map { queue.indexOf(it) }, cur, from, to, next)
        val line = queue.toMutableList().apply { removeAt(from); add(to, track) }
        return line.joinToString("") to order.map { line[it] }.joinToString("")
    }

    @Test fun laterTrackGoesNext() = assertEquals("ABECDF" to "FBEDAC", move('E', 'B', true, "FBDAEC"))
    @Test fun playedTrackGoesNext() = assertEquals("BCDAEF" to "FDABEC", move('A', 'D', true, "AFDBEC"))
    @Test fun alreadyNext() = assertEquals("ABCDEF" to "BCFDAE", move('C', 'B', true, "BFDCAE"))
    @Test fun toTheEnd() = assertEquals("ACDEFB" to "FDAECB", move('B', 'D', false, "FBDAEC"))
    @Test fun nextAfterLast() = assertEquals("BCDEFA" to "BCDEFA", move('A', 'F', true, "ABCDEF"))
}
