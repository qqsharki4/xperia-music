package icu.xperia.music.ui

import androidx.compose.foundation.layout.imePadding
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.AlbumTag
import icu.xperia.music.data.Album
import icu.xperia.music.Demo
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.Library

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen() {
    val everything by Library.tracks.collectAsState()
    val account by Accounts.active.collectAsState()
    val loading by Library.loading.collectAsState()
    val error by Library.error.collectAsState()
    val state by Playback.state.collectAsState()
    var chat by rememberSaveable { mutableLongStateOf(0L) } // 0: все чаты вместе
    var filter by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Track?>(null) }
    var section by rememberSaveable { mutableStateOf(Demo.screen.takeIf { d -> SECTIONS.any { it.first == d } } ?: "tracks") }
    var choosing by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val lists by Shelf.playlists.collectAsState()
    val tags by Shelf.tags.collectAsState()
    val scan by Shelf.scan.collectAsState()
    val scanError by Shelf.scanError.collectAsState()
    val open = LocalOpen.current
    val c = MaterialTheme.colorScheme
    if (chat != 0L && account.chats.none { it.id == chat }) chat = 0L
    // Один и тот же файл может лежать в нескольких чатах, в общем списке он нужен один раз
    val all = remember(everything, chat) { if (chat == 0L) everything.distinctBy { it.uniqueId } else everything.filter { it.chatId == chat } }
    val title = account.chats.find { it.id == chat }?.title ?: account.chats.singleOrNull()?.title ?: "Моя музыка"
    val words = filter.trim()
    val shown = remember(all, words) { if (words.isEmpty()) all else all.filter { it.title.contains(words, true) || it.artist.contains(words, true) } }

    val albums = remember(all, tags, section) { if (section == "albums") Shelf.albums(all, tags) else emptyList() }
    val artists = remember(all, section) {
        if (section != "artists") emptyList()
        else all.groupBy { Shelf.mainArtist(it.artist).lowercase() }.values.sortedWith(compareByDescending<List<Track>> { it.size }.thenBy { it.first().artist.lowercase() })
    }

    PullToRefreshBox(loading, Library::refresh, Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottom.current)) {
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
                    // Несколько чатов: название открывает выбор, какой показывать
                    Box {
                        Row(if (account.chats.size > 1) Modifier.bouncy(RoundedCornerShape(16.dp)) { choosing = true } else Modifier, verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f, false), style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (account.chats.size > 1) Icon(Icons.Rounded.KeyboardArrowDown, "Выбрать чат", Modifier.padding(start = 6.dp).size(32.dp), c.primary)
                        }
                        DropdownMenu(choosing, { choosing = false }, shape = RoundedCornerShape(20.dp)) {
                            Item("Все чаты") { chat = 0L; choosing = false }
                            account.chats.forEach { m -> Item(m.title) { chat = m.id; choosing = false } }
                        }
                    }
                    Text("${plural(all.size, "трек", "трека", "треков")} · ${hours(all.sumOf { it.durationSec * 1000L })}", Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                    ConnectionLine(Modifier.padding(top = 4.dp))
                    error?.let { Text(it, Modifier.padding(top = 4.dp), color = c.error) }
                }
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SECTIONS) { (id, name) -> Pill(name, section == id) { section = id } }
                }
            }
            when (section) {
                "albums" -> { albums(albums, all, tags, scan, scanError, open); return@LazyColumn }
                "artists" -> { artists(artists, open); return@LazyColumn }
                "playlists" -> {
                    item { Spacer(Modifier.height(12.dp)) }
                    item { GroupRow(0, lists.size + 1, "Новый плейлист", "", onClick = { naming = true }, leading = { Badge(Icons.Rounded.Add, RoundedCornerShape(16.dp), size = 52.dp) }) }
                    itemsIndexed(lists, key = { _, p -> p.id }) { i, p -> PlaylistRow(p, i + 1, lists.size + 1) { open("playlist/${p.id}") } }
                    return@LazyColumn
                }
            }
            // Над полем ничего не должно меняться при вводе, иначе оно теряет фокус и клавиатура закрывается
            if (all.isNotEmpty()) item(key = "search") { SearchField(filter, "Найти в моей музыке", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { filter = it } }
            if (words.isNotEmpty()) item { Spacer(Modifier.height(12.dp)) }
            if (all.isNotEmpty() && words.isEmpty()) item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Tile(Icons.Rounded.Shuffle, "Вперемешку", Modifier.weight(1.4f), strong = true, enabled = shown.isNotEmpty()) { Playback.shuffleAll(shown) }
                    Tile(Icons.Rounded.PlayArrow, "Подряд", Modifier.weight(1f), enabled = shown.isNotEmpty()) {
                        Playback.player.shuffleModeEnabled = false
                        Playback.play(shown, 0)
                    }
                }
            }
            if (all.size > 6 && words.isEmpty()) {
                item { Heading("Недавно добавлено") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(all.take(12), key = { _, t -> t.key }) { i, t ->
                            Column(Modifier.width(148.dp).bouncy(RoundedCornerShape(26.dp)) { Playback.tap(all, i) }) {
                                Cover(t, RoundedCornerShape(26.dp), Modifier.size(148.dp))
                                Text(t.title, Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (all.isNotEmpty() && words.isEmpty()) item { Heading("Все треки") }
            if (all.isEmpty() && !loading && error == null) item {
                Message("Здесь пока пусто", "Найди музыку во вкладке «Поиск» и нажми «+», она появится тут", Modifier.fillParentMaxHeight(0.5f))
            }
            if (all.isNotEmpty() && shown.isEmpty()) item { Text("Ничего не нашлось", Modifier.padding(20.dp), color = c.onSurfaceVariant) }
            itemsIndexed(shown, key = { _, t -> "l" + t.key }) { i, t ->
                TrackRow(t, i, shown.size, { Playback.tap(shown, i) }) { close ->
                    TrackMenu(t, close) { Item("Удалить из чата") { deleting = t; close() } }
                }
            }
        }
    }
    if (naming) NameDialog("Новый плейлист", "", "Создать", { naming = false }) { name -> Shelf.create(name) { id -> open("playlist/$id"); open("fill/$id") } }
    deleting?.let { t ->
        Confirm("Удалить трек?", "«${t.artist} - ${t.title}» удалится из чата в Telegram у всех участников. Вернуть нельзя.", "Удалить", { deleting = null }) { Library.delete(t) }
    }
}

private val SECTIONS = listOf("tracks" to "Треки", "albums" to "Альбомы", "playlists" to "Плейлисты", "artists" to "Исполнители")

private fun LazyListScope.albums(albums: List<Album>, all: List<Track>, tags: Map<String, AlbumTag>, scan: Shelf.Scan?, error: String?, open: (String) -> Unit) {
    val unknown = all.count { it.uniqueId !in tags }
    if (unknown > 0 || scan != null) item {
        val c = MaterialTheme.colorScheme
        Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.secondaryContainer).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            if (scan != null) {
                Text("Проверено ${scan.done} из ${scan.total}", style = MaterialTheme.typography.titleMedium, color = c.onSecondaryContainer)
                LinearProgressIndicator({ if (scan.total == 0) 1f else scan.done.toFloat() / scan.total }, Modifier.fillMaxWidth())
                Tile(Icons.Rounded.Close, "Остановить", Modifier) { Shelf.stopScan() }
            } else {
                Text("Название альбома лежит внутри файла", style = MaterialTheme.typography.titleMedium, color = c.onSecondaryContainer)
                Text("Не проверено: ${plural(unknown, "трек", "трека", "треков")}. Скачаю начало каждого, это от ${(unknown * Shelf.HEAD / 1_000_000).coerceAtLeast(1)} МБ. Что уже играло, добавляется само",
                    style = MaterialTheme.typography.bodyMedium, color = c.onSecondaryContainer.copy(alpha = 0.8f))
                error?.let { Text("Часть файлов не прочиталась: $it", style = MaterialTheme.typography.bodySmall, color = c.error) }
                Tile(Icons.Rounded.Search, "Найти альбомы", Modifier, strong = true) { Shelf.startScan(all) }
            }
        }
    } else item { Spacer(Modifier.height(12.dp)) }
    val (full, single) = albums.partition { it.tracks.size > 1 }
    items(full.chunked(2)) { AlbumPair(it, open) }
    if (single.isNotEmpty()) {
        item { Heading("По одному треку") }
        items(single.chunked(2)) { AlbumPair(it, open) }
    }
    if (albums.isEmpty() && unknown == 0 && scan == null) item { Text("В этих файлах альбомы не подписаны", Modifier.padding(20.dp)) }
}

private fun LazyListScope.artists(artists: List<List<Track>>, open: (String) -> Unit) {
    item { Spacer(Modifier.height(12.dp)) }
    itemsIndexed(artists) { i, list ->
        val name = Shelf.mainArtist(list.first().artist)
        GroupRow(i, artists.size, name, plural(list.size, "трек", "трека", "треков"), onClick = { open("artist/$name") }, leading = { Cover(list.first(), CircleShape, Modifier.size(52.dp)) })
    }
}

@Composable
fun Item(text: String, onClick: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = onClick)

@Composable
fun TrackRow(t: Track, index: Int, count: Int, onClick: () -> Unit, menu: @Composable (close: () -> Unit) -> Unit) {
    val state by Playback.state.collectAsState()
    val active = t.key == state.track?.key
    var open by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    GroupRow(
        index, count, t.title, "${t.artist} · ${time(t.durationSec * 1000L)}", selected = active, onLongClick = { open = true }, onClick = onClick,
        leading = { PlayingCover(t, active, state.playing) },
        trailing = {
            Box {
                IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, "Ещё", tint = if (active) c.onPrimaryContainer else c.onSurfaceVariant) }
                DropdownMenu(open, { open = false }, shape = RoundedCornerShape(20.dp)) { menu { open = false } }
            }
        },
    )
}

/** Обложка в списке. Поверх играющей прыгают полоски. */
@Composable
fun PlayingCover(t: Track, active: Boolean, playing: Boolean) = Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)), Alignment.Center) {
    Cover(t, RoundedCornerShape(16.dp), Modifier.fillMaxSize())
    if (active) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)))
        Equalizer(playing, MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
