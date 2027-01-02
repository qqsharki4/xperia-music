package icu.xperia.music.data

/** Как альбомы стоят на странице исполнителя. */
data class ArtistLook(val style: Int = BIG, val order: Int = COUNT, val below: Boolean = false) {
    /** tracks идут от новых к старым, альбомы уже стоят по числу треков. */
    fun sort(albums: List<Album>, tracks: List<Track>): List<Album> = when (order) {
        FRESH -> {
            val place = HashMap<String, Int>().apply { tracks.forEachIndexed { i, t -> putIfAbsent(t.uniqueId, i) } }
            albums.sortedBy { a -> a.tracks.minOf { place[it.uniqueId] ?: Int.MAX_VALUE } }
        }
        NAME -> albums.sortedBy { it.title.lowercase() }
        else -> albums
    }

    companion object {
        const val BIG = 0; const val SMALL = 1; const val GRID = 2; const val LIST = 3; const val HIDDEN = 4
        const val COUNT = 0; const val FRESH = 1; const val NAME = 2
    }
}
