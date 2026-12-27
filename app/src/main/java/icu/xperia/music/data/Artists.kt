package icu.xperia.music.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Разбирает подпись трека на исполнителей: фит принадлежит каждому из них.
 * Запятая, «feat.» и «;» делят всегда. «&», «и», «/», «+» бывают и частью имени группы,
 * поэтому делят, только если кто-то из этих людей есть в музыке и отдельно.
 */
class Artists(music: List<Pair<String, String>>) {
    /** Кто встречается сам по себе. */
    private val known: Set<String> = music.flatMapTo(HashSet()) { (artist, title) -> (sure(artist) + guests(title)).filter { !SOFT.containsMatchIn(it) }.map { same(it) } }
    private val cache = ConcurrentHashMap<Pair<String, String>, List<String>>()

    /** Все исполнители, первый главный. Гости в названии «(feat. …)» тоже считаются. */
    fun of(artist: String, title: String = ""): List<String> = cache.getOrPut(artist to title) {
        (sure(artist).flatMap { soft(it, false) } + guests(title).flatMap { soft(it, true) }).distinctBy { same(it) }.ifEmpty { listOf(artist) }
    }

    fun main(artist: String): String = of(artist).first()

    fun has(name: String, artist: String, title: String): Boolean = same(name).let { n -> of(artist, title).any { same(it) == n } }

    private fun soft(name: String, always: Boolean): List<String> {
        if (same(name) in WHOLE || same(name) in known && !always) return listOf(name)
        val parts = name.split(SOFT).map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size > 1 && (always || parts.any { same(it) in known })) parts else listOf(name)
    }

    companion object {
        private val SURE = Regex("""(?i)\s*;\s*|\s*,\s+(?!the )|\s*,(?=[^\s\d])|\s*[(\[]?\s*\b(?:feat|ft|featuring)\b\.?\s+|\s*[(\[]?\s*(?:при уч\.|при участии)\s+""")
        private val SOFT = Regex("""(?i)\s+(?:&|и|and|\+|x|х|vs\.?|/)\s+|(?<=\S{3})/(?=\S{3})""")
        private val GUESTS = Regex("""(?i)[(\[]\s*(?:feat\.?|ft\.?|featuring|при уч\.|при участии)\s+([^)\]]+)[)\]]|\s(?:feat|ft)\.\s+([^(\[]+)""")
        private val WHOLE = setOf("earth, wind & fire", "simon & garfunkel")

        fun same(name: String) = name.trim().lowercase().replace('ё', 'е')

        private fun sure(artist: String) =
            if (same(artist) in WHOLE) listOf(artist.trim()) else artist.split(SURE).map { part -> if (part.none { it == '(' || it == '[' }) part.trim().trimEnd(')', ']').trim() else part.trim() }.filter { it.isNotEmpty() }

        private fun guests(title: String): List<String> =
            GUESTS.find(title)?.let { m -> sure(m.groupValues[1].ifEmpty { m.groupValues[2] }) }.orEmpty()
    }
}
