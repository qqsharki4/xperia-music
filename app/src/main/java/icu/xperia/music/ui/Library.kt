package icu.xperia.music.ui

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
    val toast = LocalToast.current
    val c = MaterialTheme.colorScheme
    if (chat != 0L && account.chats.none { it.id == chat }) chat = 0L
    // Один и тот же файл может лежать в нескольких чатах, в общем списке он нужен один раз
    val all = remember(everything, chat) { if (chat == 0L) everything.distinctBy { it.uniqueId } else everything.filter { it.chatId == chat } }
    val title = account.chats.find { it.id == chat }?.title ?: account.chats.singleOrNull()?.title ?: "Моя музыка"
    val words = filter.trim()
    val shown = remember(all, words) { if (words.isEmpty()) all else all.filter { it.title.contains(words, true) || it.artist.contains(words, true) } }

    PullToRefreshBox(loading, Library::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottom.current)) {
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
                    Text(title, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${plural(all.size, "трек", "трека", "треков")} · ${hours(all.sumOf { it.durationSec * 1000L })}", Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                    ConnectionLine(Modifier.padding(top = 4.dp))
                    error?.let { Text(it, Modifier.padding(top = 4.dp), color = c.error) }
                }
            }
            if (account.chats.size > 1) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { Pill("Всё", chat == 0L) { chat = 0L } }
                    items(account.chats) { m -> Pill(m.title, chat == m.id) { chat = m.id } }
                }
            }
            if (all.isNotEmpty()) item {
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
                            Column(Modifier.width(148.dp).bouncy(RoundedCornerShape(26.dp)) { Playback.play(all, i) }) {
                                Cover(t, RoundedCornerShape(26.dp), Modifier.size(148.dp))
                                Text(t.title, Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (all.isNotEmpty()) {
                item { Heading("Все треки") }
                item { SearchField(filter, "Найти в моей музыке", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) { filter = it } }
            }
            if (all.isEmpty() && !loading && error == null) item {
                Message("Здесь пока пусто", "Найди музыку во вкладке «Поиск» и нажми «+», она появится тут", Modifier.fillParentMaxHeight(0.5f))
            }
            if (all.isNotEmpty() && shown.isEmpty()) item { Text("Ничего не нашлось", Modifier.padding(20.dp), color = c.onSurfaceVariant) }
            itemsIndexed(shown, key = { _, t -> "l" + t.key }) { i, t ->
                TrackRow(t, i, shown.size, { Playback.play(shown, i) }) { close ->
                    Item("Играть следующим") { Playback.playNext(t); close(); toast("Сыграет следующим") }
                    Item("В конец очереди") { Playback.enqueue(t); close(); toast("Добавлено в очередь") }
                    Item("Удалить из чата") { deleting = t; close() }
                }
            }
        }
    }
    deleting?.let { t ->
        Confirm("Удалить трек?", "«${t.artist} - ${t.title}» удалится из чата в Telegram у всех участников. Вернуть нельзя.", "Удалить", { deleting = null }) { Library.delete(t) }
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
