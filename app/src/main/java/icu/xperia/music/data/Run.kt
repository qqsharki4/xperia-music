package icu.xperia.music.data

/** Один трек, сыгравший несколько раз подряд. В базе всё лежит по отдельности, склейка только для показа. Свежие первыми. */
data class Run(val plays: List<Play>) {
    val last get() = plays.first()
    val first get() = plays.last()
    val listenedMs get() = plays.sumOf { it.listenedMs }
    val endedAt get() = last.startedAt + last.listenedMs

    companion object {
        private const val PAUSE = 30 * 60_000L

        /** plays: свежие первыми. После получасового перерыва начинается новая строка. */
        fun of(plays: List<Play>): List<Run> {
            val runs = ArrayList<MutableList<Play>>()
            for (p in plays) {
                val later = runs.lastOrNull()?.last()
                val same = later != null && later.title == p.title && later.artist == p.artist && later.timed == p.timed &&
                    (!p.timed || later.startedAt - p.startedAt - p.listenedMs < PAUSE)
                if (same) runs.last() += p else runs += mutableListOf(p)
            }
            return runs.map { Run(it) }
        }
    }
}
