package icu.xperia.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Artists
import icu.xperia.music.data.BlockKind
import icu.xperia.music.data.History
import icu.xperia.music.data.HomeBlock
import icu.xperia.music.data.Playlist
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Прошлые подборки и музыка, из которой они собраны. */
private var remembered: Pair<List<Track>, Map<BlockKind, List<Track>>> = emptyList<Track>() to emptyMap()

/** Треки для включённых блоков. Историю читаем с диска, только если она кому-то нужна. */
@Composable
internal fun rememberBlockTracks(blocks: List<HomeBlock>, all: List<Track>, lists: List<Playlist>, luck: Int): Map<BlockKind, List<Track>> {
    val changes by History.changes.collectAsState()
    val kinds = blocks.filter { it.on }.map { it.kind }.toSet()
    val liked = lists.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty()
    // «Недавно добавлено» готово сразу, чтобы главная не прыгала при открытии
    // и при возвращении на вкладку всё стоит на своих местах, а не собирается заново
    val pool by produceState(remembered.takeIf { it.first == all }?.second.orEmpty() + (BlockKind.Recent to all.take(12)), kinds, all, liked, luck, changes) {
        value = withContext(Dispatchers.IO) {
            val plays = if (kinds.any { it == BlockKind.Last || it == BlockKind.Often || it == BlockKind.Forgotten }) History.since(0) else emptyList()
            kinds.associateWith { HomeBlock.tracks(it, all, plays, liked, System.currentTimeMillis(), luck) }
        }
        remembered = all to value
    }
    return pool
}

/** Одна карточка блока: трек, плейлист или исполнитель. */
internal class Piece(val key: String, val title: String, val text: String, val active: Boolean, val cover: @Composable (Shape, Modifier) -> Unit, val onClick: () -> Unit)

@Composable
internal fun BlockView(b: HomeBlock, all: List<Track>, origin: String, found: List<Track>?, lists: List<Playlist>, who: Artists, reroll: () -> Unit) {
    val open = LocalOpen.current
    val state by Playback.state.collectAsState()
    val playing = state.track?.uniqueId
    if (b.kind == BlockKind.Buttons) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            Tile(Icons.Rounded.Shuffle, "Вперемешку", Modifier.weight(1.4f), strong = true) { Playback.shuffleAll(all, origin) }
            Tile(Icons.Rounded.PlayArrow, "Подряд", Modifier.weight(1f)) {
                Playback.player.shuffleModeEnabled = false
                Playback.play(all, 0, origin)
            }
        }
        return
    }
    val tracks = found.orEmpty()
    // Ещё считается: место уже занято, чтобы список потом не дёрнулся
    if (found == null && b.kind != BlockKind.Playlists && b.kind != BlockKind.Artists) return Spacer(Modifier.height(if (b.style == 1) 200.dp else 262.dp))
    val pieces = when (b.kind) {
        BlockKind.Playlists -> lists.map { p ->
            Piece("p${p.id}", p.name, plural(p.tracks.size, "трек", "трека", "треков"), false, { shape, m -> Mosaic(p.tracks, shape, m, p.id == Shelf.FAVORITES) }) { open("playlist/${p.id}") }
        }
        BlockKind.Artists -> remember(all, who) {
            val groups = LinkedHashMap<String, Pair<String, ArrayList<Track>>>()
            all.forEach { t -> who.of(t.artist, t.title).forEach { name -> groups.getOrPut(Artists.same(name)) { name to ArrayList() }.second += t } }
            groups.values.sortedByDescending { it.second.size }.take(12)
        }.map { (name, list) -> Piece("a$name", name, plural(list.size, "трек", "трека", "треков"), false, { _, m -> Cover(list.first(), CircleShape, m, size = CARD) }) { open("artist/$name") } }
        else -> tracks.takeIf { b.kind != BlockKind.Recent || all.size > 6 }.orEmpty().mapIndexed { i, t ->
            Piece(t.key, t.title, t.artist, t.uniqueId == playing, { shape, m -> Cover(t, shape, m, size = if (b.style == 0) CARD else SMALL) }) {
                // «Недавно добавлено» это начало всей музыки, остальные подборки играют сами по себе
                if (b.kind == BlockKind.Recent) Playback.tap(all, all.indexOf(t), origin) else Playback.tap(tracks, i)
            }
        }
    }
    if (pieces.isEmpty()) return
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(b.kind.title, Modifier.weight(1f))
            if (b.kind == BlockKind.Random) IconButton(reroll, Modifier.padding(end = 12.dp, top = 14.dp)) { Icon(Icons.Rounded.Casino, "Другие треки", tint = MaterialTheme.colorScheme.primary) }
        }
        when (b.style) {
            2 -> Tiles(pieces.take(6))
            else -> {
                val side = if (b.style == 0) 148.dp else 96.dp
                val round = b.kind == BlockKind.Artists
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(if (b.style == 0) 12.dp else 8.dp)) { items(pieces, { it.key }) { Square(it, side, round) } }
            }
        }
    }
}

@Composable
internal fun Square(p: Piece, side: androidx.compose.ui.unit.Dp, round: Boolean) {
    val c = MaterialTheme.colorScheme
    val large = side > 120.dp
    val shape = card(if (large) 26 else 20)
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(Modifier.width(side).bouncy(shape, onClick = p.onClick)) {
        p.cover(shape, Modifier.size(side))
        Text(p.title, Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp), if (p.active) c.primary else c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = align, style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium)
        Text(p.text, Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 6.dp), c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align, style = MaterialTheme.typography.bodySmall)
    }
}

/** Плитки в два столбца: обложка слева, название справа. */
@Composable
private fun Tiles(pieces: List<Piece>) = Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
    val c = MaterialTheme.colorScheme
    pieces.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { p ->
                Row(Modifier.weight(1f).bouncy(card(18), onClick = p.onClick).background(if (p.active) c.primaryContainer else c.surfaceContainer).height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(6.dp)) { p.cover(card(13), Modifier.size(48.dp)) }
                    Text(p.title, Modifier.padding(start = 4.dp, end = 10.dp), if (p.active) c.onPrimaryContainer else c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
