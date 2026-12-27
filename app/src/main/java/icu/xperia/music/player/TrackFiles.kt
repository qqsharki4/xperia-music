package icu.xperia.music.player

import icu.xperia.music.Demo
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Chats
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.TdClient
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap

/** Находит файл TDLib по треку. Номера файлов живут только до перезапуска, поэтому на диск их не пишем. */
@OptIn(UnstableApi::class)
object TrackFiles {
    private val fileIds = ConcurrentHashMap<String, Int>()
    private val remoteIds = ConcurrentHashMap<String, String>()

    fun remember(track: Track, file: TdApi.File) {
        fileIds[track.key] = file.id
        if (track.remoteId.isNotEmpty()) remoteIds[track.key] = track.remoteId
    }

    /**
     * Картинка трека из Telegram. Ссылка на неё со временем протухает, а у части картинок её нет вовсе,
     * тогда спрашиваем само сообщение.
     */
    suspend fun cover(track: Track): String? {
        val td = Accounts.clientOrNull(track.account) ?: return null
        if (track.thumbRemoteId.isNotEmpty()) td.downloadByRemoteId(track.thumbRemoteId)?.let { return it }
        if (track.messageId == 0L) return null
        return runCatching {
            Chats.ensureLoaded(td, track.chatId)
            val audio = (td.send(TdApi.GetMessage(track.chatId, track.messageId)).content as? TdApi.MessageAudio)?.audio
            (audio?.albumCoverThumbnail ?: audio?.externalAlbumCovers?.maxByOrNull { it.width })?.file?.let { td.download(it) }
        }.getOrNull()
    }

    /** Путь к файлу, если он уже скачан целиком. */
    suspend fun downloaded(track: Track): String? {
        val file = Demo.file() ?: runCatching {
            val td = Accounts.clientOrNull(track.account)
            fileIds[track.key]?.let { id -> td?.files?.get(id) ?: td?.send(TdApi.GetFile(id)) }
        }.getOrNull()
        return file?.local?.takeIf { it.isDownloadingCompleted }?.path?.ifEmpty { null }
    }

    suspend fun resolve(key: String): Pair<TdClient, TdApi.File> {
        Demo.file()?.let { return Accounts.client(0) to it }
        val parts = key.split('/', limit = 3)
        val td = Accounts.clientOrNull(parts[1].toInt()) ?: error("Аккаунт с этим треком удалён")
        fileIds[key]?.let { id -> runCatching { return td to td.send(TdApi.GetFile(id)) } }
        val file = if (parts[0] == "m") {
            val (chat, message) = parts[2].split('/').map { it.toLong() }
            Chats.ensureLoaded(td, chat)
            val content = td.send(TdApi.GetMessage(chat, message)).content
            (content as? TdApi.MessageAudio)?.audio?.audio ?: error("В сообщении больше нет трека")
        } else {
            td.send(TdApi.GetRemoteFile(remoteIds[key] ?: CoverLoader.tracks[key]?.remoteId ?: error("Трек из поиска устарел"), TdApi.FileTypeAudio()))
        }
        fileIds[key] = file.id
        return td to file
    }
}
