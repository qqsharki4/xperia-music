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
    private fun jump(current: Char, to: Char, later: Boolean) = Order.jump(queue.indices.toList(), queue.indexOf(current), queue.indexOf(to), later).map { queue[it] }.joinToString("")

    @Test fun jumpForward() = assertEquals("ACDBEF", jump('B', 'E', false))
    @Test fun jumpForwardSkippedLater() = assertEquals("ABEFCD", jump('B', 'E', true))
    @Test fun jumpBack() = assertEquals("AEBCDF", jump('E', 'B', false))
    @Test fun jumpToTheNext() { assertEquals("ABCDEF", jump('B', 'C', false)); assertEquals("ABCDEF", jump('B', 'C', true)) }
    @Test fun jumpKeepsShuffledOrder() = assertEquals(listOf(4, 0, 5, 1, 2, 3), Order.jump(listOf(4, 5, 0, 1, 2, 3), 5, 1, false))

    @Test fun severalInTurn() {
        val order = queue.indices.toList()
        assertEquals(1, Order.tail(order, 1, 5) { false })
        assertEquals(3, Order.tail(order, 1, 5) { it in setOf(2, 3) })
        assertEquals(2, Order.tail(order, 1, 3) { it in setOf(2, 3) }) // последний из них же и переставляют: остаётся на месте
        assertEquals(1, Order.tail(order, 1, 5) { it == 4 }) // стоит отдельно, не считается
    }

    @Test fun nextAfterLast() = assertEquals("BCDEFA" to "BCDEFA", move('A', 'F', true, "ABCDEF"))
}
