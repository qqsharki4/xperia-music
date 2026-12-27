package icu.xperia.music.tg

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.drinkless.tdlib.TdApi

object Chats {
    /** TDLib знает только загруженные чаты, поэтому при промахе подгружаем список. */
    suspend fun ensureLoaded(td: TdClient, chatId: Long): TdApi.Chat {
        runCatching { return td.send(TdApi.GetChat(chatId)) }
        loadAll(td) {}
        return td.send(TdApi.GetChat(chatId))
    }

    private suspend fun loadAll(td: TdClient, onPage: suspend () -> Unit) {
        for (list in listOf(TdApi.ChatListMain(), TdApi.ChatListArchive())) {
            try {
                while (true) {
                    td.send(TdApi.LoadChats(list, 100))
                    onPage()
                }
            } catch (e: TdException) {
                if (e.code != 404) throw e // 404 значит, что список кончился
            }
        }
        onPage()
    }

    /** Все чаты аккаунта вместе с архивом. Список растёт по мере загрузки. */
    fun all(td: TdClient): Flow<List<TdApi.Chat>> = flow {
        val known = LinkedHashMap<Long, TdApi.Chat>()
        suspend fun collectKnown(): List<TdApi.Chat> {
            for (list in listOf(TdApi.ChatListMain(), TdApi.ChatListArchive())) {
                td.send(TdApi.GetChats(list, 20_000)).chatIds.forEach { id -> if (id !in known) known[id] = td.send(TdApi.GetChat(id)) }
            }
            return known.values.toList()
        }
        loadAll(td) { emit(collectKnown()) }
    }

    /** Публичные и давно забытые чаты, которых нет в общем списке. */
    suspend fun onServer(td: TdClient, query: String): List<TdApi.Chat> =
        td.send(TdApi.SearchChatsOnServer(query, null, 30)).chatIds.toList().mapNotNull { runCatching { td.send(TdApi.GetChat(it)) }.getOrNull() }

    /** Чаты, где есть музыка: смотрим, откуда последние треки. Сверху те, где их больше. */
    suspend fun withMusic(td: TdClient): List<TdApi.Chat> {
        val counts = LinkedHashMap<Long, Int>()
        var offset = ""
        for (i in 0 until 8) {
            val page = td.send(TdApi.SearchMessages(null, "", offset, 100, TdApi.SearchMessagesFilterAudio(), null, 0, 0))
            page.messages.forEach { counts.merge(it.chatId, 1, Int::plus) }
            offset = page.nextOffset.orEmpty()
            if (offset.isEmpty()) break
        }
        return counts.entries.sortedByDescending { it.value }.mapNotNull { runCatching { td.send(TdApi.GetChat(it.key)) }.getOrNull() }
    }

    suspend fun musicCount(td: TdClient, chatId: Long): Int =
        td.send(TdApi.GetChatMessageCount(chatId, null, TdApi.SearchMessagesFilterAudio(), false)).count

    /** Боты и клиенты показывают ID по-разному: -100123…, -123… или просто 123…. Пробуем все варианты. */
    suspend fun byId(td: TdClient, input: String): TdApi.Chat {
        val raw = input.trim().toLongOrNull() ?: throw TdException(0, "ID чата должен быть числом")
        val digits = raw.toString().removePrefix("-")
        val variants = listOfNotNull(raw, "-100$digits".toLongOrNull(), "-$digits".toLongOrNull()).distinct()
        variants.forEach { id -> runCatching { return td.send(TdApi.GetChat(id)) } }
        loadAll(td) {}
        variants.forEach { id -> runCatching { return td.send(TdApi.GetChat(id)) } }
        throw TdException(0, "Чат не найден. Этот аккаунт должен в нём состоять")
    }

    private fun normal(s: String) = s.lowercase().replace('ё', 'е')

    /** Поиск по названию: слова в любом порядке, можно начало слова. Лучшие совпадения сверху. */
    fun filter(chats: List<TdApi.Chat>, query: String): List<TdApi.Chat> {
        val words = normal(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return chats
        return chats.mapNotNull { chat ->
            val title = normal(chat.title)
            val parts = title.split(Regex("[^\\p{L}\\p{N}]+"))
            when {
                words.any { it !in title } -> null
                title.startsWith(words.joinToString(" ")) -> chat to 0
                words.all { w -> parts.any { it.startsWith(w) } } -> chat to 1
                else -> chat to 2
            }
        }.sortedBy { it.second }.map { it.first }
    }
}
