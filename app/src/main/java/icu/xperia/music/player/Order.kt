package icu.xperia.music.player

/** Порядок игры при перемешивании: места треков в очереди, первым тот, что играет раньше. */
object Order {
    /** Куда встанет трек с места from: сразу за играющим или в конец. Считается без него самого, как в Player.moveMediaItem. */
    fun target(size: Int, current: Int, from: Int, next: Boolean) = if (!next) size - 1 else if (from < current) current else current + 1

    /**
     * Прыжок: после играющего идёт трек to и всё, что стояло за ним. order: порядок игры.
     * Перепрыгнутые уходят в конец (later) или встают перед играющим, будто уже сыграли.
     */
    fun jump(order: List<Int>, current: Int, to: Int, later: Boolean): List<Int> {
        val a = order.indexOf(current); val b = order.indexOf(to)
        if (b < a) return order.take(b) + current + order.subList(b, a) + order.drop(a + 1)
        val skipped = order.subList(a + 1, b)
        return if (later) order.take(a + 1) + order.drop(b) + skipped else order.take(a) + skipped + current + order.drop(b)
    }

    /** За кем вставать, если поставленные следующими играют в том порядке, в каком их добавляли. */
    fun tail(order: List<Int>, current: Int, moving: Int, queued: (Int) -> Boolean): Int =
        order.drop(order.indexOf(current) + 1).takeWhile(queued).lastOrNull { it != moving } ?: current

    /** Порядок после того, как трек переехал с места from на to. */
    fun moved(order: List<Int>, current: Int, from: Int, to: Int, next: Boolean): IntArray {
        val rest = order.filter { it != from }
        val at = if (next) rest.indexOf(current) + 1 else rest.size
        val places = (order.indices - from).toMutableList().apply { add(to, from) }
        val now = IntArray(order.size).also { places.forEachIndexed { place, old -> it[old] = place } }
        return (rest.take(at) + from + rest.drop(at)).map { now[it] }.toIntArray()
    }
}
