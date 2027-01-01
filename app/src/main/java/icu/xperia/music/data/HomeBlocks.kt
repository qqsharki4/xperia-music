package icu.xperia.music.data

import kotlin.random.Random

/** Из чего собрана главная над списком всех треков. */
enum class BlockKind(val id: String, val title: String, val about: String) {
    Buttons("buttons", "Вперемешку и подряд", "Две большие кнопки"),
    Recent("recent", "Недавно добавлено", "Последнее из твоих чатов"),
    Last("last", "Недавно играло", "То, что слушал последним"),
    Often("often", "Часто слушаешь", "Любимцы последних 30 дней"),
    Forgotten("forgotten", "Давно не слушал", "Играло больше месяца назад или ни разу"),
    Random("random", "Случайная подборка", "Каждый раз новая"),
    Liked("liked", "Любимое", "Треки с сердечком"),
    Playlists("playlists", "Плейлисты", "Твои и любимое"),
    Artists("artists", "Исполнители", "У кого больше всего треков"),
}

/** style: 0 крупно, 1 мелко, 2 плитками. */
data class HomeBlock(val kind: BlockKind, val on: Boolean, val style: Int = 0) {
    companion object {
        val start = BlockKind.entries.map { HomeBlock(it, it == BlockKind.Buttons || it == BlockKind.Recent) }

        fun write(blocks: List<HomeBlock>) = blocks.joinToString(",") { "${it.kind.id}:${if (it.on) 1 else 0}:${it.style}" }

        /** Блоки, которых не было, когда настройку сохраняли, встают в конец выключенными. */
        fun read(text: String): List<HomeBlock> {
            val known = text.split(',').mapNotNull { part ->
                val (id, on, style) = part.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
                val kind = BlockKind.entries.find { it.id == id } ?: return@mapNotNull null
                HomeBlock(kind, on == "1", (style.toIntOrNull() ?: 0).coerceIn(0, 2))
            }.distinctBy { it.kind }
            if (known.isEmpty()) return start
            return known + BlockKind.entries.filter { k -> known.none { it.kind == k } }.map { HomeBlock(it, false) }
        }

        private const val MONTH = 30L * 86_400_000

        /** Что лежит в блоке. plays идут от старых к новым, all от новых треков к старым. */
        fun tracks(kind: BlockKind, all: List<Track>, plays: List<Play>, liked: List<Track>, now: Long, luck: Int, count: Int = 12): List<Track> {
            fun id(title: String, artist: String) = title.lowercase() to artist.lowercase()
            val mine by lazy { HashMap<Pair<String, String>, Track>().apply { all.forEach { putIfAbsent(id(it.title, it.artist), it) } } }
            return when (kind) {
                BlockKind.Recent -> all.take(count)
                BlockKind.Last -> plays.asReversed().asSequence().mapNotNull { mine[id(it.title, it.artist)] }.distinctBy { it.uniqueId }.take(count).toList()
                BlockKind.Often -> plays.filter { it.counted && it.startedAt > now - MONTH }.groupingBy { id(it.title, it.artist) }.eachCount()
                    .entries.sortedByDescending { it.value }.mapNotNull { mine[it.key] }.take(count)
                BlockKind.Forgotten -> {
                    val fresh = plays.filter { it.startedAt > now - MONTH }.mapTo(HashSet()) { id(it.title, it.artist) }
                    all.filter { id(it.title, it.artist) !in fresh }.shuffled(Random(luck)).take(count)
                }
                BlockKind.Random -> all.shuffled(Random(luck)).take(count)
                BlockKind.Liked -> liked.take(count)
                else -> emptyList()
            }
        }
    }
}
