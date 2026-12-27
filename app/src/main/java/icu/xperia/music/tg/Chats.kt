package icu.xperia.music.tg

import org.drinkless.tdlib.TdApi

object Chats {
    /** TDLib знает только загруженные чаты, поэтому при промахе подгружаем список. */
    suspend fun ensureLoaded(chatId: Long): TdApi.Chat {
        runCatching { return Td.send(TdApi.GetChat(chatId)) }
        loadAll()
        return Td.send(TdApi.GetChat(chatId))
    }

    private suspend fun loadAll() {
        for (list in listOf(TdApi.ChatListMain(), TdApi.ChatListArchive())) {
            try {
                while (true) Td.send(TdApi.LoadChats(list, 100))
            } catch (e: TdException) {
                if (e.code != 404) throw e // 404 значит, что список кончился
            }
        }
    }

    suspend fun list(query: String): List<TdApi.Chat> {
        val ids = if (query.isBlank()) {
            runCatching { Td.send(TdApi.LoadChats(TdApi.ChatListMain(), 100)) }
            Td.send(TdApi.GetChats(TdApi.ChatListMain(), 200)).chatIds.toList()
        } else {
            val local = Td.send(TdApi.SearchChats(query, null, 50)).chatIds.toList()
            val server = runCatching { Td.send(TdApi.SearchChatsOnServer(query, null, 50)).chatIds.toList() }.getOrDefault(emptyList())
            (local + server).distinct()
        }
        return ids.mapNotNull { runCatching { Td.send(TdApi.GetChat(it)) }.getOrNull() }
    }

    /** Боты и клиенты показывают ID по-разному: -100123…, -123… или просто 123…. Пробуем все варианты. */
    suspend fun byId(input: String): TdApi.Chat {
        val raw = input.trim().toLongOrNull() ?: throw TdException(0, "ID чата должен быть числом")
        val digits = raw.toString().removePrefix("-")
        val variants = listOfNotNull(raw, "-100$digits".toLongOrNull(), "-$digits".toLongOrNull()).distinct()
        variants.forEach { id -> runCatching { return Td.send(TdApi.GetChat(id)) } }
        loadAll()
        variants.forEach { id -> runCatching { return Td.send(TdApi.GetChat(id)) } }
        throw TdException(0, "Чат не найден. Твой аккаунт должен в нём состоять")
    }
}
