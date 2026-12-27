package icu.xperia.music.tg

import icu.xperia.music.data.Owned
import java.util.concurrent.ConcurrentHashMap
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
data class Found(val account: Int, val queryId: Long, val resultId: String, val title: String, val subtitle: String, val track: Track?)

data class SearchPage(val items: List<Found>, val nextOffset: String, val botButton: String?)

/** Поиск музыки через инлайн-бота, как @bot запрос в самом Telegram. */
object InlineSearch {
    private var cachedBot: Triple<Int, String, Long>? = null

    /** Что бот уже показывал: из любимого трек уходит в чат так же, как по «+». */
    private val seen = ConcurrentHashMap<String, Found>()
    private fun key(t: Track) = "${t.account}/${t.uniqueId}"

    /** Тот же трек в выдаче бота. Старая выдача протухает, тогда ищем заново. */
    suspend fun find(t: Track, fresh: Boolean): Found? {
        if (!fresh) return seen[key(t)]
        if (t.account != Accounts.current.id) return null
        val items = search("${t.artist} ${t.title}").items
        return items.find { it.track?.uniqueId == t.uniqueId } ?: Owned(listOf(t)).let { one -> items.find { f -> (f.track?.let { one.find(it) } ?: if (f.track == null) one.find(f.title, f.subtitle) else null) != null } }
    }

    private suspend fun botId(td: TdClient): Long {
        val name = Prefs.botName.value
        cachedBot?.let { if (it.first == td.accountId && it.second == name) return it.third }
        val chat = td.send(TdApi.SearchPublicChat(name))
        val id = (chat.type as? TdApi.ChatTypePrivate)?.userId ?: throw TdException(0, "@$name не бот")
        cachedBot = Triple(td.accountId, name, id)
        return id
    }

    suspend fun search(query: String, offset: String = ""): SearchPage {
        val account = Accounts.current
        val td = Accounts.client(account.id)
        val chatId = account.target?.id ?: throw TdException(0, "Сначала выбери чат с музыкой")
        Chats.ensureLoaded(td, chatId)
        val r = td.send(TdApi.GetInlineQueryResults(botId(td), chatId, null, query, offset))
        val items = r.results.mapNotNull { item ->
            when (item) {
                is TdApi.InlineQueryResultAudio -> {
                    val track = Track.from(account.id, item.audio)
                    TrackFiles.remember(track, item.audio.audio)
                    // Крошечный файл вместо трека это заглушка: настоящий придёт после отправки
                    val real = track.size == 0L || track.size > 150_000
                    Found(account.id, r.inlineQueryId, item.id, track.title, track.artist, track.takeIf { real }).also { if (real) seen[key(track)] = it }
                }
                is TdApi.InlineQueryResultArticle -> Found(account.id, r.inlineQueryId, item.id, item.title.orEmpty(), item.description.orEmpty(), null)
                is TdApi.InlineQueryResultDocument -> Found(account.id, r.inlineQueryId, item.id, item.title.orEmpty(), item.description.orEmpty(), null)
                else -> null
            }
        }
        return SearchPage(items, r.nextOffset.orEmpty(), r.button?.text)
    }

    /** Отправляет результат в чат с музыкой и ждёт, пока там появится сам трек. */
    suspend fun addToChat(found: Found): Track? = coroutineScope {
        val account = Accounts.get(found.account) ?: throw TdException(0, "Аккаунт удалён")
        val td = Accounts.client(account.id)
        val chatId = account.target?.id ?: throw TdException(0, "Сначала выбери чат с музыкой")
        val ids = HashSet<Long>()
        val subscribed = CompletableDeferred<Unit>()
        val early = ArrayList<TdApi.Update>()
        val sent = CompletableDeferred<Long>()
        val waiter = async {
            withTimeoutOrNull(60_000) {
                td.messages.onSubscription { subscribed.complete(Unit) }.mapNotNull { u ->
                    early += u
                    if (sent.isCompleted) {
                        ids += sent.await()
                        val hit = early.firstNotNullOfOrNull { match(it, account.id, chatId, ids) }
                        early.clear()
                        hit
                    } else null
                }.first()
            }
        }
        subscribed.await()
        val message = try {
            td.send(TdApi.SendInlineQueryResultMessage(chatId, null, null, null, found.queryId, found.resultId, false))
        } catch (e: Throwable) {
            waiter.cancel()
            throw e
        }
        sent.complete(message.id)
        waiter.await()
    }

    private fun match(u: TdApi.Update, account: Int, chatId: Long, ids: MutableSet<Long>): Track? = when (u) {
        is TdApi.UpdateMessageSendSucceeded -> if (u.message.chatId == chatId && u.oldMessageId in ids) {
            ids += u.message.id
            (u.message.content as? TdApi.MessageAudio)?.let { Track.from(account, it.audio, chatId, u.message.id, u.message.date) }?.takeIf { it.size > 150_000 }
        } else null
        is TdApi.UpdateMessageSendFailed -> if (u.message.chatId == chatId && u.oldMessageId in ids)
            throw TdException(u.error.code, u.error.message) else null
        is TdApi.UpdateMessageContent -> if (u.chatId == chatId && u.messageId in ids)
            (u.newContent as? TdApi.MessageAudio)?.let { Track.from(account, it.audio, chatId, u.messageId) }?.takeIf { it.size > 150_000 } else null
        else -> null
    }
}
