package icu.xperia.music.tg

import icu.xperia.music.App
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import java.io.File

/** Треки из выбранного чата. Список кэшируется на диске, чтобы открываться сразу и без сети. */
object Library {
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    private var job: Job? = null

    fun init() {
        App.scope.launch {
            combine(Prefs.chatId, Td.auth) { id, state -> id to (state is TdApi.AuthorizationStateReady) }
                .distinctUntilChanged()
                .collect { (id, ready) ->
                    if (id == 0L) tracks.value = emptyList()
                    else {
                        if (tracks.value.firstOrNull()?.chatId != id) tracks.value = readCache(id)
                        if (ready) refresh()
                    }
                }
        }
        App.scope.launch { Td.messages.collect(::onUpdate) }
    }

    fun refresh() {
        val chatId = Prefs.chatId.value
        if (chatId == 0L) return
        job?.cancel()
        job = App.scope.launch {
            loading.value = true
            error.value = null
            try {
                Chats.ensureLoaded(chatId)
                val showProgress = tracks.value.isEmpty()
                val all = LinkedHashMap<Long, Track>()
                var from = 0L
                while (true) {
                    val page = Td.send(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, 100, TdApi.SearchMessagesFilterAudio()))
                    page.messages.forEach { m -> m.toTrack()?.let { all[m.id] = it } }
                    if (showProgress) tracks.value = all.values.toList()
                    if (page.nextFromMessageId == 0L || page.nextFromMessageId == from) break
                    from = page.nextFromMessageId
                }
                tracks.value = all.values.toList()
                writeCache(chatId)
            } catch (e: TdException) {
                error.value = e.human()
            } finally {
                loading.value = false
            }
        }
    }

    private fun TdApi.Message.toTrack(): Track? =
        (content as? TdApi.MessageAudio)?.let { Track.from(it.audio, chatId, id) }

    private fun onUpdate(u: TdApi.Update) {
        val chatId = Prefs.chatId.value
        when (u) {
            is TdApi.UpdateNewMessage -> if (u.message.chatId == chatId && u.message.sendingState == null) put(u.message.toTrack())
            is TdApi.UpdateMessageSendSucceeded -> if (u.message.chatId == chatId) put(u.message.toTrack())
            is TdApi.UpdateMessageContent -> if (u.chatId == chatId) {
                // Часть ботов сначала шлёт заглушку, а потом подменяет её настоящим треком
                (u.newContent as? TdApi.MessageAudio)?.let { put(Track.from(it.audio, u.chatId, u.messageId)) }
            }
            is TdApi.UpdateDeleteMessages -> if (u.chatId == chatId && u.isPermanent && !u.fromCache) {
                val ids = u.messageIds.toSet()
                if (tracks.value.any { it.messageId in ids }) {
                    tracks.update { list -> list.filterNot { it.messageId in ids } }
                    App.scope.launch { writeCache(chatId) }
                }
            }
        }
    }

    private fun put(track: Track?) {
        track ?: return
        tracks.update { list ->
            val i = list.indexOfFirst { it.messageId == track.messageId }
            if (i >= 0) list.toMutableList().also { it[i] = track }
            else (list + track).sortedByDescending { it.messageId }
        }
        App.scope.launch { writeCache(track.chatId) }
    }

    fun delete(track: Track) = Td.post(TdApi.DeleteMessages(track.chatId, longArrayOf(track.messageId), true))

    private fun cacheFile(chatId: Long) = File(App.instance.filesDir, "library_$chatId.json")

    private suspend fun readCache(chatId: Long): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val a = JSONArray(cacheFile(chatId).readText())
            List(a.length()) { Track.fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private suspend fun writeCache(chatId: Long) = withContext(Dispatchers.IO) {
        val snapshot = tracks.value
        synchronized(this@Library) {
            runCatching {
                val tmp = File(App.instance.filesDir, "library.tmp")
                tmp.writeText(JSONArray().apply { snapshot.forEach { put(it.toJson()) } }.toString())
                tmp.renameTo(cacheFile(chatId))
            }
        }
        Unit
    }
}
