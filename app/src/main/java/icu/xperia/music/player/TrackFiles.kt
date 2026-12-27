package icu.xperia.music.player

import icu.xperia.music.data.Track
import icu.xperia.music.tg.Chats
import icu.xperia.music.tg.Td
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap

/** Находит файл TDLib по треку. Номера файлов живут только до перезапуска, поэтому на диск их не пишем. */
object TrackFiles {
    private val fileIds = ConcurrentHashMap<String, Int>()
    private val remoteIds = ConcurrentHashMap<String, String>()

    fun remember(track: Track, file: TdApi.File) {
        fileIds[track.key] = file.id
        if (track.remoteId.isNotEmpty()) remoteIds[track.key] = track.remoteId
    }

    suspend fun resolve(key: String): TdApi.File {
        fileIds[key]?.let { id -> runCatching { return Td.send(TdApi.GetFile(id)) } }
        val file = if (key.startsWith("m/")) {
            val (chat, message) = key.removePrefix("m/").split('/').map { it.toLong() }
            Chats.ensureLoaded(chat)
            val content = Td.send(TdApi.GetMessage(chat, message)).content
            (content as? TdApi.MessageAudio)?.audio?.audio ?: error("В сообщении больше нет трека")
        } else {
            Td.send(TdApi.GetRemoteFile(remoteIds[key] ?: error("Трек из поиска устарел"), TdApi.FileTypeAudio()))
        }
        fileIds[key] = file.id
        return file
    }
}
