package icu.xperia.music.tg

import icu.xperia.music.data.Artists
import icu.xperia.music.data.Owned
import icu.xperia.music.data.Shelf
import icu.xperia.music.player.TrackFiles
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineStart
import icu.xperia.music.App
import icu.xperia.music.Demo
import icu.xperia.music.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import java.io.File

/** Треки из музыкальных чатов активного аккаунта. Кэш на диске позволяет открываться сразу и без сети. */
@OptIn(ExperimentalCoroutinesApi::class)
object Library {
    private data class Scope(val account: Int, val chats: List<Long>, val ready: Boolean)

    /** Ключ карты: ID чата. */
    private val byChat = MutableStateFlow<Map<Long, List<Track>>>(emptyMap())
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    /** Кто есть кто в этой музыке: разбирает фиты. */
    val artists = MutableStateFlow(Artists(emptyList()))
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    @Volatile private var scope = Scope(-1, emptyList(), false)
    private var job: Job? = null
    private val disk = Dispatchers.IO.limitedParallelism(1)

    fun init() {
        App.scope.launch { tracks.collect { all -> artists.value = Artists(all.map { it.artist to it.title }) } }
        App.scope.launch { byChat.collect { m -> tracks.value = m.values.flatten().sortedByDescending { it.date } } }
        App.scope.launch {
            Accounts.active.map { it.id }.distinctUntilChanged().flatMapLatest { id ->
                combine(Accounts.active, Accounts.client(id).auth) { a, state ->
                    Scope(id, a.chats.map { it.id }, state is TdApi.AuthorizationStateReady)
                }
            }.distinctUntilChanged().collect(::onScope)
        }
        App.scope.launch {
            Accounts.active.map { it.id }.distinctUntilChanged().flatMapLatest { Accounts.client(it).messages }.collect(::onUpdate)
        }
    }

    private suspend fun onScope(next: Scope) {
        if (Demo.on) return
        val previous = scope
        job?.cancel()
        scope = next
        val old = if (previous.account == next.account) byChat.value else emptyMap()
        byChat.value = next.chats.associateWith { old[it] ?: readCache(next.account, it) }
        if (next.ready) refresh() else loading.value = false
    }

    /** Для демо-режима. */
    fun showDemo(list: List<Track>) { byChat.value = list.groupBy { it.chatId } }

    fun refresh() {
        val s = scope
        if (s.chats.isEmpty() || !s.ready) return
        job?.cancel()
        job = App.scope.launch {
            loading.value = true
            error.value = null
            // Чаты грузим независимо: недоступный не должен мешать остальным
            val failed = coroutineScope {
                s.chats.map { id ->
                    async {
                        try { load(s.account, id); null } catch (e: TdException) {
                            val title = Accounts.get(s.account)?.chats?.find { it.id == id }?.title ?: id.toString()
                            "$title: ${e.human()}"
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            error.value = failed.joinToString("\n").ifEmpty { null }
            loading.value = false
        }
    }

    private suspend fun load(account: Int, chatId: Long) {
        val td = Accounts.client(account)
        Chats.ensureLoaded(td, chatId)
        val showProgress = byChat.value[chatId].isNullOrEmpty()
        val all = LinkedHashMap<Long, Track>()
        var from = 0L
        while (true) {
            val page = td.send(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, 100, TdApi.SearchMessagesFilterAudio()))
            page.messages.forEach { m -> m.toTrack(account)?.let { all[m.id] = it } }
            if (showProgress) set(account, chatId, all.values.toList())
            if (page.nextFromMessageId == 0L || page.nextFromMessageId == from) break
            from = page.nextFromMessageId
        }
        set(account, chatId, all.values.toList())
        writeCache(account, chatId)
    }

    private fun set(account: Int, chatId: Long, list: List<Track>) {
        if (scope.account == account) byChat.update { if (chatId in it) it + (chatId to list) else it }
    }

    private fun TdApi.Message.toTrack(account: Int): Track? =
        (content as? TdApi.MessageAudio)?.let { Track.from(account, it.audio, chatId, id, date) }

    private fun onUpdate(u: TdApi.Update) {
        val account = scope.account
        when (u) {
            is TdApi.UpdateNewMessage -> if (u.message.sendingState == null) put(u.message.toTrack(account))
            is TdApi.UpdateMessageSendSucceeded -> put(u.message.toTrack(account))
            is TdApi.UpdateMessageContent -> (u.newContent as? TdApi.MessageAudio)?.let {
                // Часть ботов сначала шлёт заглушку, а потом подменяет её настоящим треком
                val now = (System.currentTimeMillis() / 1000).toInt()
                val date = byChat.value[u.chatId]?.find { t -> t.messageId == u.messageId }?.date ?: now
                put(Track.from(account, it.audio, u.chatId, u.messageId, date))
            }
            is TdApi.UpdateDeleteMessages -> if (u.isPermanent && !u.fromCache) {
                val list = byChat.value[u.chatId] ?: return
                val ids = u.messageIds.toSet()
                if (list.any { it.messageId in ids }) {
                    set(account, u.chatId, list.filterNot { it.messageId in ids })
                    App.scope.launch { writeCache(account, u.chatId) }
                }
            }
        }
    }

    private fun put(track: Track?) {
        val list = byChat.value[track?.chatId ?: return] ?: return
        val i = list.indexOfFirst { it.messageId == track.messageId }
        set(track.account, track.chatId, if (i >= 0) list.toMutableList().also { it[i] = track } else listOf(track) + list)
        App.scope.launch { writeCache(track.account, track.chatId) }
    }

    /** Трека нет ни в одном из музыкальных чатов, и есть куда его добавить. */
    fun canAdd(t: Track, library: List<Track>): Boolean {
        val account = Accounts.get(t.account) ?: return false
        return account.id == scope.account && account.target != null && !loading.value && account.chats.none { it.id == t.chatId } && Owned(library).find(t) == null
    }

    /** Отправляет трек в чат с музыкой через бота, точно как «+» в поиске. false: бот пока не прислал трек. */
    suspend fun addToChat(t: Track): Boolean {
        for (fresh in listOf(false, true)) {
            val found = try { InlineSearch.find(t, fresh) } catch (e: TdException) { null } ?: continue
            val track = try { InlineSearch.addToChat(found) } catch (e: TdException) { continue }
            track?.let { Shelf.settle(t, it) }
            return track != null
        }
        sendFile(t)
        return true
    }

    /** Запасной путь, если бот трек больше не находит: Telegram берёт свой же файл, заново ничего не качается. */
    private suspend fun sendFile(t: Track) = coroutineScope {
        val chat = Accounts.get(t.account)?.target?.id ?: throw TdException(0, "Сначала выбери чат с музыкой")
        val (td, file) = TrackFiles.resolve(t.key)
        fun mine(m: TdApi.Message) = m.chatId == chat && (m.content as? TdApi.MessageAudio)?.audio?.audio?.let { it.id == file.id || it.remote.uniqueId == t.uniqueId } == true
        val sent = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(60_000) {
                td.messages.first { it is TdApi.UpdateMessageSendSucceeded && mine(it.message) || it is TdApi.UpdateMessageSendFailed && mine(it.message) }
            }
        }
        try {
            val audio = TdApi.InputAudio(TdApi.InputFileId(file.id), null, t.durationSec, t.title, t.artist)
            td.send(TdApi.SendMessage(chat, null, null, null, null, TdApi.InputMessageAudio(audio, null)))
        } catch (e: Exception) { sent.cancel(); throw e }
        when (val u = sent.await()) {
            null -> throw TdException(0, "Telegram не ответил, проверь чат")
            is TdApi.UpdateMessageSendFailed -> throw TdException(u.error.code, u.error.message)
            is TdApi.UpdateMessageSendSucceeded -> u.message.toTrack(t.account)?.let { Shelf.settle(t, it) }
            else -> Unit
        }
    }

    /** Стала известна длина трека. */
    fun measured(track: Track) {
        val list = byChat.value[track.chatId] ?: return
        if (list.none { it.uniqueId == track.uniqueId && it.durationSec == 0 }) return
        byChat.update { m -> m + (track.chatId to m[track.chatId].orEmpty().map { if (it.uniqueId == track.uniqueId && it.durationSec == 0) it.copy(durationSec = track.durationSec) else it }) }
        if (!Demo.on) App.scope.launch { writeCache(track.account, track.chatId) }
    }

    /** Удаляет сообщения с треками. У всех, если можно, иначе хотя бы у себя. */
    suspend fun delete(tracks: List<Track>) {
        for ((place, group) in tracks.groupBy { it.account to it.chatId }) {
            val (account, chatId) = place
            val gone = HashSet<Long>()
            try {
                if (Demo.on) { gone += group.map { it.messageId }; continue }
                val td = Accounts.clientOrNull(account) ?: throw TdException(0, "Аккаунт с этим треком удалён")
                Chats.ensureLoaded(td, chatId)
                for (t in group) {
                    // Без этого Telegram может не знать про старое сообщение и молча ничего не удалить
                    try { td.send(TdApi.GetMessage(chatId, t.messageId)) } catch (e: TdException) {
                        if (e.code == 404) { gone += t.messageId; continue } // уже удалили в другом месте
                        throw e
                    }
                    val can = td.send(TdApi.GetMessageProperties(chatId, t.messageId))
                    if (!can.canBeDeletedForAllUsers && !can.canBeDeletedOnlyForSelf) throw TdException(0, "У тебя нет прав удалять сообщения в этом чате")
                    td.send(TdApi.DeleteMessages(chatId, longArrayOf(t.messageId), can.canBeDeletedForAllUsers))
                    gone += t.messageId
                }
            } finally {
                if (gone.isNotEmpty()) {
                    byChat.update { m -> m[chatId]?.let { list -> m + (chatId to list.filterNot { it.account == account && it.messageId in gone }) } ?: m }
                    if (!Demo.on) App.scope.launch { writeCache(account, chatId) }
                }
            }
        }
    }

    private fun cacheFile(account: Int, chatId: Long) = File(App.instance.filesDir, "library_${account}_$chatId.json")

    private suspend fun readCache(account: Int, chatId: Long): List<Track> = withContext(disk) {
        runCatching {
            val a = JSONArray(cacheFile(account, chatId).readText())
            List(a.length()) { Track.fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private suspend fun writeCache(account: Int, chatId: Long) = withContext(disk) {
        val list = byChat.value[chatId]
        if (scope.account != account || list == null) return@withContext
        runCatching {
            val json = JSONArray()
            list.forEach { json.put(it.toJson()) }
            val tmp = File(App.instance.filesDir, "library.tmp")
            tmp.writeText(json.toString())
            tmp.renameTo(cacheFile(account, chatId))
        }
        Unit
    }
}
