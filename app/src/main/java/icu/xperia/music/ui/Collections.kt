package icu.xperia.music.ui

import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoveDown
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.History
import icu.xperia.music.data.Playlist
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.QueueRules
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.data.ArtistLook
import icu.xperia.music.player.Playback
import icu.xperia.music.plugins.PluginHost
import icu.xperia.music.plugins.PluginUi
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Открыть экран поверх: album/…, artist/…, playlist/…, fill/…, history. */
val LocalOpen = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Показать выбор плейлиста для этих треков. */
val LocalAddTo = staticCompositionLocalOf<(List<Track>) -> Unit> { {} }

/** Поставить или снять сердечко. */
val LocalLike = staticCompositionLocalOf<(Track) -> Unit> { {} }

/** Отправить трек в чат с музыкой. */
val LocalToChat = staticCompositionLocalOf<(Track) -> Unit> { {} }

/** Пункты меню, общие для трека в любом списке. */
@Composable
fun TrackMenu(t: Track, close: () -> Unit, header: Boolean = true, extra: @Composable () -> Unit = {}) {
    val toast = LocalToast.current
    val open = LocalOpen.current
    val addTo = LocalAddTo.current
    val like = LocalLike.current
    val toChat = LocalToChat.current
    val lists by Shelf.playlists.collectAsState()
    val tags by Shelf.tags.collectAsState()
    val library by Library.tracks.collectAsState()
    val who by Library.artists.collectAsState()
    val liked = lists.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == t.uniqueId }
    if (header) MenuTrack(t)
    MenuGroup {
        val rules by Prefs.queue.collectAsState()
        val next: (Boolean) -> Unit = { onward ->
            toast(when (Playback.playNext(t, onward)) {
                Playback.Placed.ONWARD -> "Сыграет следующим, дальше очередь пойдёт от него"
                Playback.Placed.NEXT -> "Сыграет следующим"
                Playback.Placed.PLAYING -> "Этот трек сейчас играет"
            })
            close()
        }
        if (rules.after == QueueRules.ASK) {
            Item("Следующим, потом вернуться", Icons.AutoMirrored.Rounded.PlaylistPlay) { next(false) }
            Item("Следующим и дальше от него", Icons.Rounded.MoveDown) { next(true) }
        } else Item("Играть следующим", Icons.AutoMirrored.Rounded.PlaylistPlay) { next(rules.after == QueueRules.ONWARD) }
        Item("В конец очереди", Icons.AutoMirrored.Rounded.QueueMusic) { toast(if (Playback.enqueue(t)) "Сыграет в конце очереди" else "Этот трек сейчас играет"); close() }
        Item("В плейлист", Icons.AutoMirrored.Rounded.PlaylistAdd) { close(); addTo(listOf(t)) }
        Item(if (liked) "В любимом" else "В любимое", if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, selected = liked) { close(); like(t) }
        if (Library.canAdd(t, library)) Item("Добавить в чат музыки", Icons.Rounded.LibraryAdd) { close(); toChat(t) }
    }
    MenuGroup {
        if (!tags[t.uniqueId]?.album.isNullOrBlank()) Item("Альбом", Icons.Rounded.Album) {
            close()
            Shelf.albums(library, tags).find { a -> a.tracks.any { it.uniqueId == t.uniqueId } }?.let { open("album/${it.key}") }
        }
        val names = remember(who, library, t) { who.of(t.artist, t.title).filter { n -> library.any { who.has(n, it.artist, it.title) } } }
        names.forEach { n -> Item(if (names.size == 1) "Исполнитель" else n, Icons.Rounded.Person) { close(); open("artist/$n") } }
    }
    val own = PluginUi.buttons.filter { !it.screen }
    if (own.isNotEmpty()) MenuGroup { own.forEach { b -> Item(b.title, pluginIcon(b.icon)) { close(); PluginHost.menu(b, t) } } }
    MenuGroup { extra() }
}

/** Обложка плейлиста: четыре первые картинки или одна. */
@Composable
fun Mosaic(tracks: List<Track>, shape: Shape, modifier: Modifier, favorites: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Box(modifier.clip(shape).background(if (favorites) c.tertiaryContainer else c.secondaryContainer), Alignment.Center) {
        val four = tracks.distinctBy { it.uniqueId }.take(4)
        when {
            favorites -> Icon(Icons.Rounded.Favorite, null, Modifier.fillMaxSize(0.45f), c.onTertiaryContainer)
            four.isEmpty() -> Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.fillMaxSize(0.45f), c.onSecondaryContainer)
            four.size < 4 -> Cover(four[0], shape, Modifier.fillMaxSize(), size = CARD)
            else -> Column { four.chunked(2).forEach { pair -> Row(Modifier.weight(1f)) { pair.forEach { Cover(it, RoundedCornerShape(0.dp), Modifier.weight(1f).fillMaxSize()) } } } }
        }
    }
}

/** Общий вид альбома, исполнителя и плейлиста. */
@Composable
private fun CollectionScreen(
    origin: String, title: String, subtitle: String, tracks: List<Track>, onBack: () -> Unit, cover: @Composable (Modifier) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}, onSubtitle: (() -> Unit)? = null, before: @Composable () -> Unit = {}, empty: @Composable () -> Unit = {}, after: @Composable () -> Unit = {},
    extra: @Composable (Int, Track, () -> Unit) -> Unit = { _, _, _ -> },
) {
    val c = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf("") }
    val words = filter.trim()
    val shown = remember(tracks, words) { tracks.withIndex().filter { (_, t) -> words.isEmpty() || t.title.contains(words, true) || t.artist.contains(words, true) } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), contentPadding = PaddingValues(bottom = LocalBottom.current + 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", false, onBack)
                    Box(Modifier.weight(1f))
                    actions()
                }
                cover(Modifier.fillMaxWidth(0.6f).aspectRatio(1f))
                Text(title, Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(subtitle, Modifier.padding(top = 4.dp).then(if (onSubtitle != null) Modifier.bouncy(RoundedCornerShape(8.dp), onClick = onSubtitle) else Modifier),
                    style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                if (tracks.isNotEmpty()) Row(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(8.dp)) {
                    Tile(Icons.Rounded.PlayArrow, "Играть", Modifier.weight(1f), strong = true) { Playback.player.shuffleModeEnabled = false; Playback.play(tracks, 0, origin) }
                    Tile(Icons.Rounded.Shuffle, "Вперемешку", Modifier.weight(1f)) { Playback.shuffleAll(tracks, origin) }
                }
            }
        }
        item { before() }
        if (tracks.isEmpty()) item { empty() }
        if (tracks.size > 6) item(key = "search") { SearchField(filter, "Найти здесь", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { filter = it } }
        if (tracks.isNotEmpty() && shown.isEmpty()) item { Text("Ничего не нашлось", Modifier.padding(20.dp), color = c.onSurfaceVariant) }
        itemsIndexed(shown) { row, (i, t) -> TrackRow(t, row, shown.size, { Playback.tap(tracks, i, origin) }) { close -> TrackMenu(t, close) { extra(i, t, close) } } }
        if (words.isEmpty()) item(key = "after") { after() }
    }
}

private fun summary(tracks: List<Track>) = "${plural(tracks.size, "трек", "трека", "треков")} · ${hours(tracks.sumOf { it.durationSec * 1000L })}"

@Composable
fun AlbumScreen(key: String, onBack: () -> Unit) {
    val library by Library.tracks.collectAsState()
    val tags by Shelf.tags.collectAsState()
    val open = LocalOpen.current
    val album = remember(library, tags, key) { Shelf.albums(library, tags).find { it.key == key } }
    if (album == null) { Message("Альбома больше нет", "Его треки удалены из чатов") { TextButton(onBack) { Text("Назад") } }; return }
    CollectionScreen("album/$key", album.title, "${album.artist}\n${summary(album.tracks)}", album.tracks, onBack,
        { Cover(album.tracks.first(), card(32), it, size = CARD) },
        actions = { val addTo = LocalAddTo.current; Round(Icons.AutoMirrored.Rounded.PlaylistAdd, "В плейлист", false) { addTo(album.tracks) } },
        onSubtitle = { open("artist/${Library.artists.value.main(album.artist)}") })
}

@Composable
fun ArtistScreen(name: String, onBack: () -> Unit) {
    val library by Library.tracks.collectAsState()
    val tags by Shelf.tags.collectAsState()
    val open = LocalOpen.current
    val who by Library.artists.collectAsState()
    val tracks = remember(library, name, who) { library.distinctBy { it.uniqueId }.filter { who.has(name, it.artist, it.title) } }
    val look by Prefs.artist.collectAsState()
    val albums = remember(tracks, tags, look.order) { look.sort(Shelf.albums(tracks, tags), tracks) }
    var tuning by rememberSaveable { mutableStateOf(false) }
    val visible = albums.isNotEmpty() && look.style != ArtistLook.HIDDEN
    val listened by produceState("", name, who) {
        value = withContext(Dispatchers.IO) {
            val p = History.since(0).filter { who.has(name, it.artist, it.title) }
            if (p.isEmpty()) "" else "\nСлушал ${hours(p.sumOf { it.listenedMs })}, ${plural(p.count { it.counted }, "раз", "раза", "раз")}"
        }
    }
    CollectionScreen("artist/$name", name, summary(tracks) + listened, tracks, onBack, { m -> Mosaic(tracks, RoundedCornerShape(percent = 50), m) },
        actions = { if (albums.isNotEmpty()) Round(Icons.Rounded.Tune, "Вид альбомов", false) { tuning = true } },
        before = {
            if (visible && !look.below) Column {
                ArtistAlbums(albums, look, open)
                Heading("Все треки")
            }
        },
        after = { if (visible && look.below) ArtistAlbums(albums, look, open) },
        empty = { Text("В твоей музыке этого исполнителя сейчас нет", Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center) })
    if (tuning) ArtistSettings { tuning = false }
}

@Composable
fun AlbumPair(pair: List<icu.xperia.music.data.Album>, open: (String) -> Unit, live: Boolean = false) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
    pair.forEach { a ->
        Column(Modifier.weight(1f).popIn(a.key, live).bouncy(card(26)) { open("album/${a.key}") }) {
            Cover(a.tracks.first(), card(26), Modifier.fillMaxWidth().aspectRatio(1f), size = CARD)
            Text(a.title, Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${a.artist} · ${plural(a.tracks.size, "трек", "трека", "треков")}", Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (pair.size == 1) Box(Modifier.weight(1f))
}

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val lists by Shelf.playlists.collectAsState()
    val list = lists.find { it.id == id } ?: return
    val open = LocalOpen.current
    var dialog by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<Track?>(null) }
    val favorites = id == Shelf.FAVORITES
    fun swap(i: Int, j: Int) = Shelf.edit(id) { old -> old.toMutableList().apply { if (i in indices && j in indices) add(j, removeAt(i)) } }
    CollectionScreen("playlist/$id", list.name, summary(list.tracks), list.tracks, onBack, { Mosaic(list.tracks, card(32), it, favorites) },
        actions = {
            if (!favorites) {
                Round(Icons.Rounded.Delete, "Удалить плейлист", false) { dialog = "delete" }
                Round(Icons.Rounded.Edit, "Переименовать", false) { dialog = "rename" }
            }
            Round(Icons.Rounded.Add, "Добавить треки", false) { open("fill/$id") }
        },
        empty = {
            Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Text(if (favorites) "Нажми на сердечко в плеере, и трек появится здесь" else "Пока пусто", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Tile(Icons.Rounded.Add, "Добавить треки", Modifier, strong = true) { open("fill/$id") }
            }
        },
        extra = { i, t, close ->
            if (i > 0) Item("Выше", Icons.Rounded.KeyboardArrowUp) { swap(i, i - 1); close() }
            if (i < list.tracks.lastIndex) Item("Ниже", Icons.Rounded.KeyboardArrowDown) { swap(i, i + 1); close() }
            Item("Убрать из плейлиста", Icons.Rounded.PlaylistRemove, danger = true) { removing = t; close() }
        })
    removing?.let { t ->
        Confirm(if (favorites) "Убрать из любимого?" else "Убрать из плейлиста?", "«${t.artist} - ${t.title}» исчезнет из «${list.name}». Из чата трек не удалится.", "Убрать", { removing = null }) {
            Shelf.edit(id) { old -> old.filterNot { it.uniqueId == t.uniqueId } }
        }
    }
    if (dialog == "rename") NameDialog("Переименовать", list.name, "Сохранить", { dialog = "" }) { Shelf.rename(id, it) }
    if (dialog == "delete") Confirm("Удалить плейлист?", "«${list.name}» удалится с телефона. Сами треки останутся в чатах.", "Удалить", { dialog = "" }) { onBack(); Shelf.delete(id) }
}

/** Выбор треков для плейлиста: вся музыка с поиском, нажатие добавляет или убирает. */
@Composable
fun FillScreen(id: Long, onBack: () -> Unit) {
    val lists by Shelf.playlists.collectAsState()
    val library by Library.tracks.collectAsState()
    val list = lists.find { it.id == id } ?: return
    var filter by remember { mutableStateOf("") }
    val words = filter.trim()
    val shown = remember(library, words) { library.distinctBy { it.uniqueId }.filter { words.isEmpty() || it.title.contains(words, true) || it.artist.contains(words, true) } }
    val inside = list.tracks.map { it.uniqueId }.toSet()
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Round(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", false, onBack)
            Column(Modifier.weight(1f)) {
                Text(list.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Выбрано: ${inside.size}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            Round(Icons.Rounded.Check, "Готово", true, onBack)
        }
        SearchField(filter, "Найти в моей музыке", Modifier.padding(16.dp, 8.dp)) { filter = it }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottom.current + 24.dp)) {
            itemsIndexed(shown, key = { _, t -> t.uniqueId }) { i, t ->
                val on = t.uniqueId in inside
                GroupRow(i, shown.size, t.title, t.artist, selected = on, onClick = {
                    if (on) Shelf.edit(id) { old -> old.filterNot { it.uniqueId == t.uniqueId } } else Shelf.add(id, listOf(t))
                }, leading = { Cover(t, card(16), Modifier.size(48.dp)) },
                    trailing = { if (on) Icon(Icons.Rounded.Check, "В плейлисте", Modifier.padding(end = 16.dp), c.onPrimaryContainer) })
            }
        }
    }
}

@Composable
fun NameDialog(title: String, start: String, action: String, onClose: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Название") }, shape = RoundedCornerShape(18.dp)) },
        confirmButton = { TextButton({ onName(name); onClose() }, enabled = name.isNotBlank()) { Text(action) } },
        dismissButton = { TextButton(onClose) { Text("Отмена") } },
    )
}

/** Шторка «в какой плейлист». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToSheet(tracks: List<Track>, onClose: () -> Unit) {
    val lists by Shelf.playlists.collectAsState()
    val toast = LocalToast.current
    var naming by remember { mutableStateOf(false) }
    ModalBottomSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Добавить в плейлист", Modifier.padding(start = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            GroupRow(0, lists.size + 1, "Новый плейлист", "", onClick = { naming = true }, leading = { Badge(Icons.Rounded.Add, card(16), size = 52.dp) })
            lists.forEachIndexed { i, p ->
                val has = tracks.all { t -> p.tracks.any { it.uniqueId == t.uniqueId } }
                PlaylistRow(p, i + 1, lists.size + 1, if (has) "Уже там" else summary(p.tracks)) {
                    if (!has) { Shelf.add(p.id, tracks); toast("Добавлено в «${p.name}»") }
                    onClose()
                }
            }
        }
    }
    if (naming) NameDialog("Новый плейлист", "", "Создать", { naming = false }) { Shelf.create(it, tracks); toast("Плейлист «${it.trim()}» создан"); onClose() }
}

@Composable
fun PlaylistRow(p: Playlist, index: Int, count: Int, subtitle: String = summary(p.tracks), size: Dp = 52.dp, onClick: () -> Unit) =
    GroupRow(index, count, p.name, subtitle, onClick = onClick, leading = { Mosaic(p.tracks, card(16), Modifier.size(size), p.id == Shelf.FAVORITES) })
