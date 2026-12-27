package icu.xperia.music.data

/** Запрос и он же латиницей: «порезы» находит и «Porezy». */
fun searchTerms(query: String): List<String> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    return listOf(q, q.map { LATIN[it] ?: it.toString() }.joinToString("")).filter { it.isNotEmpty() }.distinct()
}

/** Куски текста, которые совпали с запросом. */
fun matches(text: String, terms: List<String>): List<IntRange> = terms.firstNotNullOfOrNull { q ->
    generateSequence(text.indexOf(q, ignoreCase = true)) { text.indexOf(q, it + q.length, ignoreCase = true) }.takeWhile { it >= 0 }.map { it until it + q.length }.toList().ifEmpty { null }
}.orEmpty()

private val LATIN = "а a б b в v г g д d е e ё e ж zh з z и i й y к k л l м m н n о o п p р r с s т t у u ф f х h ц c ч ch ш sh щ sch ы y э e ю yu я ya"
    .split(' ').chunked(2).associate { (from, to) -> from[0] to to } + mapOf('ь' to "", 'ъ' to "")
