package icu.xperia.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Lyrics
import icu.xperia.music.data.LyricsStore
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private sealed interface LyricsState {
    data object Loading : LyricsState
    data class Ready(val lyrics: Lyrics?) : LyricsState
    data class Failed(val reason: String) : LyricsState
}

/** Текст песни. Синхронный идёт сам, по нажатию на строку перематывает. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsPane(track: Track) {
    var attempt by remember(track.uniqueId) { mutableIntStateOf(0) }
    val found by produceState<LyricsState>(LyricsState.Loading, track.uniqueId, attempt) {
        value = LyricsState.Loading
        value = try { LyricsState.Ready(LyricsStore.get(track, attempt > 0)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { LyricsState.Failed(e.message ?: "Нет связи") }
    }
    when (val f = found) {
        LyricsState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        is LyricsState.Failed -> Message("Текст не загрузился", "Проверь интернет") { TextButton({ attempt++ }) { Text("Повторить") } }
        is LyricsState.Ready -> {
            val l = f.lyrics
            when {
                l != null && l.lines.isNotEmpty() -> Synced(l, track)
                l != null && l.plain.isNotBlank() -> Text(l.plain, Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), style = MaterialTheme.typography.titleLarge)
                l?.instrumental == true -> Message("Здесь без слов", "Это инструментал")
                else -> Message("Текста нет", "В открытой базе LRCLIB этой песни не нашлось") { TextButton({ attempt++ }) { Text("Поискать ещё раз") } }
            }
        }
    }
}

@Composable
private fun Synced(lyrics: Lyrics, track: Track) {
    val lines = lyrics.lines
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var free by remember { mutableStateOf(false) } // листают сами, текст не убегает
    val current by produceState(-1, track.key, lines) {
        while (true) {
            val at = (Playback.demoPosition ?: Playback.player.currentPosition) + 200
            value = lines.indexOfLast { it.atMs <= at }
            delay(100)
        }
    }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(dragged) { if (dragged) free = true else if (free) { delay(3500); free = false } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val half = maxHeight / 3
        LaunchedEffect(current, free) { if (!free) list.animateScrollToItem(current.coerceAtLeast(0)) }
        LazyColumn(Modifier.fillMaxSize().fadeEdges(), list, contentPadding = PaddingValues(top = half, bottom = maxHeight * 2 / 3)) {
            itemsIndexed(lines) { i, line ->
                val on = i == current
                val c = MaterialTheme.colorScheme
                val color by animateColorAsState(if (on) c.primary else c.onSurface.copy(alpha = if (free) 0.75f else if (i < current) 0.35f else 0.5f), label = "line")
                val scale by animateFloatAsState(if (on) 1f else 0.92f, label = "lineScale")
                Text(
                    line.text.ifEmpty { "♪" },
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { Playback.player.seekTo(line.atMs); free = false }
                        .padding(vertical = 9.dp).graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0.5f) },
                    color = color, style = MaterialTheme.typography.headlineSmall,
                )
            }
        }
    }
}

/** Верх и низ списка растворяются. */
private fun Modifier.fadeEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.1f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}
