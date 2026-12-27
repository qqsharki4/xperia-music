package icu.xperia.music.data

import kotlin.math.abs

/** Ищет, есть ли уже такой трек в музыке. Сначала тот же самый файл, потом то же название, исполнитель и длина: бот мог прислать другой файл. */
class Owned(library: List<Track>) {
    private val files = library.associateBy { it.uniqueId }
    private val names = library.groupBy { clean(it.title) }

    fun find(t: Track): Track? = files[t.uniqueId] ?: find(t.title, t.artist, t.durationSec)

    /** Длина 0: неизвестна, тогда сравниваем без неё. */
    fun find(title: String, artist: String, durationSec: Int = 0): Track? {
        val name = clean(title).ifEmpty { return null }
        val who = clean(artist).ifEmpty { return null }
        return names[name]?.firstOrNull { t ->
            val own = clean(t.artist)
            own.isNotEmpty() && (own in who || who in own) && (durationSec == 0 || t.durationSec == 0 || abs(durationSec - t.durationSec) <= 2)
        }
    }

    private fun clean(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }
}
