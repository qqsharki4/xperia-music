package icu.xperia.music.player

/** Порядок игры при перемешивании: места треков в очереди, первым тот, что играет раньше. */
object Order {
    /** Куда встанет трек с места from: сразу за играющим или в конец. Считается без него самого, как в Player.moveMediaItem. */
    fun target(size: Int, current: Int, from: Int, next: Boolean) = if (!next) size - 1 else if (from < current) current else current + 1

    /** Порядок после того, как трек переехал с места from на to. */
    fun moved(order: List<Int>, current: Int, from: Int, to: Int, next: Boolean): IntArray {
        val rest = order.filter { it != from }
        val at = if (next) rest.indexOf(current) + 1 else rest.size
        val places = (order.indices - from).toMutableList().apply { add(to, from) }
        val now = IntArray(order.size).also { places.forEachIndexed { place, old -> it[old] = place } }
        return (rest.take(at) + from + rest.drop(at)).map { now[it] }.toIntArray()
    }
}
