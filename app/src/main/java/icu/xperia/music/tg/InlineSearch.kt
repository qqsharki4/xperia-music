package icu.xperia.music.tg

import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Track
import icu.xperia.music.player.TrackFiles
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi

/** Строка выдачи. track == null, если бот отдаёт сам трек только после отправки в чат. */
data class Found(val queryId: Long, val resultId: String, val title: String, val subtitle: String, val track: Track?)

data class SearchPage(val items: List<Found>, val nextOffset: String, val botButton: String?)

/** Поиск музыки через инлайн-бота, как @bot запрос в самом Telegram. */
object InlineSearch {
    private var cachedBot: Pair<String, Long>? = null

    private suspend fun botId(): Long {
        val name = Prefs.botName.value
        cachedBot?.let { if (it.first == name) return it.second }
        val chat = Td.send(TdApi.SearchPublicChat(name))
        val id = (chat.type as? TdApi.ChatTypePrivate)?.userId ?: throw TdException(0, "@$name не бот")
        cachedBot = name to id
        return id
    }

    suspend fun search(query: String, offset: String = ""): SearchPage {
        val chatId = Prefs.chatId.value
        Chats.ensureLoaded(chatId)
        val r = Td.send(TdApi.GetInlineQueryResults(botId(), chatId, null, query, offset))
        val items = r.results.mapNotNull { item ->
            when (item) {
                is TdApi.InlineQueryResultAudio -> {
                    val track = Track.from(item.audio)
                    TrackFiles.remember(track, item.audio.audio)
                    // Крошечный файл вместо трека это заглушка: настоящий придёт после отправки
                    val real = track.size == 0L || track.size > 150_000
                    Found(r.inlineQueryId, item.id, track.title, track.artist, track.takeIf { real })
                }
                is TdApi.InlineQueryResultArticle -> Found(r.inlineQueryId, item.id, item.title.orEmpty(), item.description.orEmpty(), null)
                is TdApi.InlineQueryResultDocument -> Found(r.inlineQueryId, item.id, item.title.orEmpty(), item.description.orEmpty(), null)
                else -> null
            }
        }
        return SearchPage(items, r.nextOffset.orEmpty(), r.button?.text)
    }

    /** Отправляет результат в чат с музыкой и ждёт, пока там появится сам трек. */
    suspend fun addToChat(found: Found): Track? = coroutineScope {
        val chatId = Prefs.chatId.value
        val ids = HashSet<Long>()
        val subscribed = CompletableDeferred<Unit>()
        val early = ArrayList<TdApi.Update>()
        val sent = CompletableDeferred<Long>()
        val waiter = async {
            withTimeoutOrNull(60_000) {
                Td.messages.onSubscription { subscribed.complete(Unit) }.mapNotNull { u ->
                    early += u
                    if (sent.isCompleted) {
                        ids += sent.await()
                        val hit = early.firstNotNullOfOrNull { match(it, chatId, ids) }
                        early.clear()
                        hit
                    } else null
                }.first()
            }
        }
        subscribed.await()
        val message = try {
            Td.send(TdApi.SendInlineQueryResultMessage(chatId, null, null, null, found.queryId, found.resultId, false))
        } catch (e: Throwable) {
            waiter.cancel()
            throw e
        }
        sent.complete(message.id)
        waiter.await()
    }

    private fun match(u: TdApi.Update, chatId: Long, ids: MutableSet<Long>): Track? = when (u) {
        is TdApi.UpdateMessageSendSucceeded -> if (u.message.chatId == chatId && u.oldMessageId in ids) {
            ids += u.message.id
            (u.message.content as? TdApi.MessageAudio)?.let { Track.from(it.audio, chatId, u.message.id) }?.takeIf { it.size > 150_000 }
        } else null
        is TdApi.UpdateMessageSendFailed -> if (u.message.chatId == chatId && u.oldMessageId in ids)
            throw TdException(u.error.code, u.error.message) else null
        is TdApi.UpdateMessageContent -> if (u.chatId == chatId && u.messageId in ids)
            (u.newContent as? TdApi.MessageAudio)?.let { Track.from(it.audio, chatId, u.messageId) }?.takeIf { it.size > 150_000 } else null
        else -> null
    }
}
