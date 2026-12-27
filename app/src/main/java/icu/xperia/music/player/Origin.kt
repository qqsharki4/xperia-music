package icu.xperia.music.player

import icu.xperia.music.App
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Откуда играла музыка: playlist/2, album/ключ, artist/имя, chat/ID. Пусто: вся музыка. */
object Origin {
    /**
     * Включает трек там, где он играл: в том же плейлисте, альбоме или чате, с этого места.
     * Если трека там больше нет или место неизвестно, играет вся музыка с этого трека.
     */
    fun play(track: Track, origin: String) {
        App.scope.launch(Dispatchers.Main) {
            val library = Library.tracks.value
            val tags = Shelf.tags.value
            val artists = Library.artists.value
            val lists = Shelf.playlists.value
            val (list, from) = withContext(Dispatchers.Default) {
                val name = origin.substringAfter('/', "")
                val all = library.distinctBy { it.uniqueId }
                val place = when (origin.substringBefore('/')) {
                    "playlist" -> lists.find { it.id.toString() == name }?.tracks
                    "album" -> Shelf.albums(library, tags).find { it.key == name }?.tracks
                    "artist" -> all.filter { artists.has(name, it.artist, it.title) }
                    "chat" -> library.filter { it.chatId.toString() == name }
                    else -> null
                }
                fun has(l: List<Track>) = l.any { it.uniqueId == track.uniqueId }
                when {
                    place != null && has(place) -> place to origin
                    has(all) -> all to ""
                    else -> listOf(track) to ""
                }
            }
            Playback.tap(list, list.indexOfFirst { it.uniqueId == track.uniqueId }, from)
        }
    }
}
