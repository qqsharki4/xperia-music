package icu.xperia.music.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    var chat by rememberSaveable { mutableLongStateOf(0L) } // 0: все чаты вместе
    if (chat != 0L && account.chats.none { it.id == chat }) chat = 0L
    // Один и тот же файл может лежать в нескольких чатах, в общем списке он нужен один раз
    val all = remember(everything, chat) { if (chat == 0L) everything.distinctBy { it.uniqueId } else everything.filter { it.chatId == chat } }
    val loading by Library.loading.collectAsState()
    val error by Library.error.collectAsState()
    val title = account.chats.find { it.id == chat }?.title ?: account.chats.singleOrNull()?.title ?: "Моя музыка"
    val state by Playback.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Track?>(null) }
    val toast = LocalToast.current
    val shown = remember(all, filter) {
        if (filter.isBlank()) all else all.filter { it.title.contains(filter.trim(), true) || it.artist.contains(filter.trim(), true) }
    }

    PullToRefreshBox(loading, Library::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Треков: ${all.size} · ${time(all.sumOf { it.durationSec * 1000L })}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ConnectionLine()
                    if (account.chats.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(chat == 0L, { chat = 0L }, { Text("Всё") }) }
                        items(account.chats) { c -> FilterChip(chat == c.id, { chat = c.id }, { Text(c.title, maxLines = 1) }) }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(
                        filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
                        placeholder = { Text("Найти в моей музыке") },
                        trailingIcon = { if (filter.isNotEmpty()) IconButton({ filter = "" }) { Icon(Icons.Rounded.Close, "Очистить") } },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ Playback.player.shuffleModeEnabled = false; Playback.play(shown, 0) }, Modifier.weight(1f), enabled = shown.isNotEmpty()) {
                            Icon(Icons.Rounded.PlayArrow, null); Text(" Слушать")
                        }
                        FilledTonalButton({ Playback.shuffleAll(shown) }, Modifier.weight(1f), enabled = shown.isNotEmpty()) {
                            Icon(Icons.Rounded.Shuffle, null); Text(" Вперемешку")
                        }
                    }
                    if (all.isEmpty() && !loading && error == null) Text("В этом чате пока нет музыки. Найди что-нибудь во вкладке «Поиск».")
                }
            }
            itemsIndexed(shown, key = { _, t -> t.key }) { i, t ->
                TrackRow(t, t.key == state.track?.key, { Playback.play(shown, i) }) { close ->
                    Item("Играть следующим") { Playback.playNext(t); close(); toast("Сыграет следующим") }
                    Item("В конец очереди") { Playback.enqueue(t); close(); toast("Добавлено в очередь") }
                    Item("Удалить из чата") { deleting = t; close() }
                }
            }
        }
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить трек?") },
            text = { Text("«${t.artist} - ${t.title}» удалится из чата в Telegram у всех участников. Вернуть нельзя.") },
            confirmButton = { TextButton({ Library.delete(t); deleting = null }) { Text("Удалить") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Отмена") } },
        )
    }
}

@Composable
fun Item(text: String, onClick: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = onClick)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(t: Track, active: Boolean, onClick: () -> Unit, menu: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (active) MaterialTheme.colorScheme.primary else Color.Unspecified)
        },
        supportingContent = { Text("${t.artist} · ${time(t.durationSec * 1000L)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Cover(t, RoundedCornerShape(if (active) 24.dp else 12.dp), Modifier.size(48.dp)) },
        trailingContent = {
            Box {
                IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, "Ещё") }
                DropdownMenu(open, { open = false }) { menu { open = false } }
            }
        },
        colors = ListItemDefaults.colors(containerColor = if (active) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent),
        modifier = Modifier.combinedClickable(onLongClick = { open = true }, onClick = onClick),
    )
}
