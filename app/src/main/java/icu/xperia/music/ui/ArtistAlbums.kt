package icu.xperia.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Album
import icu.xperia.music.data.ArtistLook
import icu.xperia.music.data.Prefs

/** Альбомы на странице исполнителя в том виде, какой выбран в настройках. */
@Composable
internal fun ArtistAlbums(albums: List<Album>, look: ArtistLook, open: (String) -> Unit) = Column {
    Heading("Альбомы")
    fun count(a: Album) = plural(a.tracks.size, "трек", "трека", "треков")
    when (look.style) {
        ArtistLook.GRID -> albums.chunked(2).forEach { AlbumPair(it, open) }
        ArtistLook.LIST -> albums.forEachIndexed { i, a ->
            GroupRow(i, albums.size, a.title, count(a), onClick = { open("album/${a.key}") }, leading = { Cover(a.tracks.first(), card(16), Modifier.size(52.dp)) })
        }
        else -> key(look) { // другой вид или порядок: листаем с начала
            val large = look.style == ArtistLook.BIG
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(if (large) 12.dp else 8.dp)) {
                items(albums, { it.key }) { a ->
                    Square(Piece(a.key, a.title, count(a), false, { shape, m -> Cover(a.tracks.first(), shape, m, size = if (large) CARD else SMALL) }) { open("album/${a.key}") }, if (large) 148.dp else 96.dp, false)
                }
            }
        }
    }
}

/** Настройка видна сразу: шторка открывается прямо над страницей исполнителя. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistSettings(onClose: () -> Unit) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val look by Prefs.artist.collectAsState()
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(20.dp)) {
        Text("Альбомы исполнителя", style = MaterialTheme.typography.titleLarge)
        Rule("Вид", listOf("Крупно", "Мелко", "Сеткой", "Списком", "Скрыть"), look.style, when (look.style) {
            ArtistLook.BIG -> "Большие обложки, листаются вбок"
            ArtistLook.SMALL -> "Обложки поменьше, листаются вбок"
            ArtistLook.GRID -> "По два в ряд, все видны сразу"
            ArtistLook.LIST -> "Строками, длинные названия видны лучше"
            else -> "На странице останутся только треки"
        }) { Prefs.setArtist(look.copy(style = it)) }
        if (look.style != ArtistLook.HIDDEN) {
            Rule("Порядок", listOf("Больше треков", "Недавние", "По алфавиту"), look.order, when (look.order) {
                ArtistLook.FRESH -> "Первыми те, куда треки добавлены последними"
                ArtistLook.NAME -> "По названию альбома"
                else -> "Первыми те, из которых у тебя больше всего треков"
            }) { Prefs.setArtist(look.copy(order = it)) }
            Rule("Место", listOf("Над треками", "Под треками"), if (look.below) 1 else 0,
                if (look.below) "Сначала все треки, альбомы в самом низу" else "Сначала альбомы, потом все треки") { Prefs.setArtist(look.copy(below = it == 1)) }
        }
    }
}
