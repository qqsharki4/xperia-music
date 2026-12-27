package icu.xperia.music.data

import android.util.Base64
import icu.xperia.music.player.Lengths
import org.drinkless.tdlib.TdApi
import org.json.JSONObject

/** Трек из чата (messageId != 0) или из поиска через бота (messageId == 0). */
data class Track(
    val account: Int,
    val chatId: Long,
    val messageId: Long,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val remoteId: String,
    val uniqueId: String,
    val mini: String,
    val thumbRemoteId: String,
    val size: Long,
    val date: Int,
) {
    val key: String get() = if (messageId != 0L) "m/$account/$chatId/$messageId" else "r/$account/$uniqueId"
    val uri: String get() = "tdmusic://$key"

    fun toJson(): JSONObject = JSONObject()
        .put("i", account).put("w", date).put("c", chatId).put("m", messageId).put("t", title).put("a", artist).put("d", durationSec)
        .put("r", remoteId).put("u", uniqueId).put("p", mini).put("h", thumbRemoteId).put("s", size)

    companion object {
        fun fromJson(o: JSONObject) = Track(
            o.getInt("i"), o.getLong("c"), o.getLong("m"), o.getString("t"), o.getString("a"), o.getInt("d").takeIf { it > 0 } ?: Lengths.known(o.getString("u")),
            o.getString("r"), o.getString("u"), o.optString("p"), o.optString("h"), o.optLong("s"), o.optInt("w"),
        )

        fun from(account: Int, audio: TdApi.Audio, chatId: Long = 0, messageId: Long = 0, date: Int = 0): Track {
            val name = audio.fileName.orEmpty().substringBeforeLast('.')
            val file = audio.audio
            return Track(
                account, chatId, messageId,
                title = audio.title.orEmpty().ifBlank { name.ifBlank { "Без названия" } },
                artist = audio.performer.orEmpty().ifBlank { "Неизвестный исполнитель" },
                durationSec = audio.duration.takeIf { it > 0 } ?: Lengths.known(file.remote.uniqueId.orEmpty()),
                remoteId = file.remote.id.orEmpty(),
                uniqueId = file.remote.uniqueId.orEmpty().ifEmpty { "f${file.id}" },
                mini = audio.albumCoverMinithumbnail?.data?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(),
                thumbRemoteId = (audio.albumCoverThumbnail ?: audio.externalAlbumCovers?.maxByOrNull { it.width })
                    ?.file?.remote?.id.orEmpty(),
                size = if (file.size > 0) file.size else file.expectedSize,
                date = date,
            )
        }
    }
}
