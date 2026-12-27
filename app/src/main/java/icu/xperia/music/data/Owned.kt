package icu.xperia.music.data

import kotlin.math.abs

/**
 * Ищет, есть ли уже такой трек в музыке. Нужен именно тот же файл: у одной песни бывают разные версии,
 * с гостем и без, с другой обложкой, и это разные треки.
 */
class Owned(library: List<Track>) {
    private val files = library.associateBy { it.uniqueId }
    private val names = library.groupBy { clean(it.title) to clean(it.artist) }

    fun find(t: Track): Track? = files[t.uniqueId] ?: same(t.title, t.artist).firstOrNull {
        // Тот же файл могли залить заново: тогда совпадает и размер до байта. Размер 0: бот дал ссылку, а не файл
        if (t.size > 0) it.size == t.size else t.durationSec > 0 && abs(it.durationSec - t.durationSec) <= 1
    }

    /** Бот показал только подпись, без самого трека: сравнить можно лишь её, зато целиком. */
    fun find(title: String, artist: String): Track? = same(title, artist).firstOrNull()

    private fun same(title: String, artist: String) = (clean(title) to clean(artist)).let { if (it.first.isEmpty() || it.second.isEmpty()) emptyList() else names[it].orEmpty() }

    private fun clean(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }
}
