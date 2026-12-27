package icu.xperia.music.ui

import icu.xperia.music.data.LyricLine
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LongState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.Canvas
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
                else -> Message("Текста нет", "В открытых базах этой песни не нашлось") { TextButton({ attempt++ }) { Text("Поискать ещё раз") } }
            }
        }
    }
}

/** Строки идут сами, внутри строки слова заливаются цветом в такт. */
@Composable
private fun Synced(lyrics: Lyrics, track: Track) {
    val lines = lyrics.lines
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var free by remember { mutableStateOf(false) } // листают сами, текст не убегает
    // Время меняется каждый кадр. Его читает только рисование, поэтому список не пересобирается
    val clock = remember(track.key, lines) { mutableLongStateOf(position()) }
    val current by remember(track.key, lines) { derivedStateOf { lines.indexOfLast { it.atMs <= clock.longValue + LEAD } } }
    val state by Playback.state.collectAsState()
    LaunchedEffect(track.key, lines, state.playing) {
        while (true) {
            clock.longValue = position()
            if (state.playing) withFrameNanos {} else delay(150)
        }
    }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(dragged) { if (dragged) free = true else if (free) { delay(3500); free = false } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = maxHeight / 3
        var placed by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(current, free) {
            if (free) return@LaunchedEffect
            val target = current.coerceAtLeast(0)
            if (!placed) { list.scrollToItem(target); placed = true; return@LaunchedEffect }
            // Своя прокрутка вместо стандартной: та дёргается, а здесь строка мягко доезжает
            val item = list.layoutInfo.visibleItemsInfo.find { it.index == target }
            if (item != null) list.animateScrollBy(item.offset.toFloat(), spring(Spring.DampingRatioNoBouncy, 90f)) else list.animateScrollToItem(target)
        }
        LazyColumn(Modifier.fillMaxSize().fadeEdges(), list, contentPadding = PaddingValues(top = top, bottom = maxHeight * 2 / 3)) {
            itemsIndexed(lines) { i, line -> FlowingLine(line, i == current, i < current, free, clock) { Playback.player.seekTo(line.atMs); free = false } }
            item {
                Text("Текст: ${lyrics.source}" + if (lyrics.exact) "" else ". Время слов примерное, точного для этой песни нет", Modifier.padding(top = 32.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private const val LEAD = 180L

private fun position() = Playback.demoPosition ?: Playback.player.currentPosition

@Composable
private fun FlowingLine(line: LyricLine, on: Boolean, past: Boolean, free: Boolean, clock: LongState, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.headlineSmall
    val scale by animateFloatAsState(if (on) 1f else 0.92f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessLow), label = "lineScale")
    val dim by animateFloatAsState(if (on) 0.38f else if (free) 0.75f else if (past) 0.3f else 0.42f, tween(350), label = "dim")
    val glow by animateFloatAsState(if (on) 1f else 0f, tween(350), label = "glow") // спетая строка гаснет плавно
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 9.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0.5f) }
            .semantics { contentDescription = line.text },
    ) {
        val width = constraints.maxWidth
        val layout = remember(line, width, style) { measurer.measure(line.text, style, constraints = Constraints(maxWidth = width)) }
        val starts = remember(line) { line.words.runningFold(0) { at, w -> at + w.text.length } }
        val feather = with(density) { 16.dp.toPx() }
        Canvas(Modifier.fillMaxWidth().height(with(density) { layout.size.height.toDp() })) {
            drawText(layout, c.onSurface.copy(alpha = dim))
            if (glow <= 0f) return@Canvas
            val now = clock.longValue
            val k = line.words.indexOfLast { it.start <= now }
            if (k < 0) return@Canvas
            val word = line.words[k]
            val done = ((now - word.start).toFloat() / (word.end - word.start)).coerceIn(0f, 1f)
            // Пробел после слова в заливку не входит: на нём она стояла бы на месте
            val last = starts[k] + word.text.trimEnd().length
            val from = layout.getBoundingBox(starts[k].coerceAtMost(line.text.lastIndex))
            val to = layout.getBoundingBox((last - 1).coerceIn(0, line.text.lastIndex))
            val wrapped = to.top > from.top // очень длинное слово перенеслось на другую строку
            val split = if (wrapped) layout.getLineRight(layout.getLineForOffset(starts[k])) - from.left else 0f
            val path = (if (wrapped) split + to.right else to.right - from.left) * done
            val second = wrapped && path > split
            val row = layout.getLineForOffset(if (second) last - 1 else starts[k])
            val x = if (second) path - split else from.left + path
            val color = c.primary.copy(alpha = glow)
            val top = layout.getLineTop(row)
            if (row > 0) clipRect(bottom = top) { drawText(layout, color) }
            // Мягкий край идёт чуть впереди и к концу слова догоняет его полностью
            val edge = x + feather * done
            clipRect(top = top, bottom = layout.getLineBottom(row)) {
                drawText(layout, Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), startX = edge - feather, endX = edge + 0.1f), alpha = 1f) // без alpha осталась бы прозрачность бледного текста
            }
        }
    }
}

/** Верх и низ списка растворяются. */
private fun Modifier.fadeEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.1f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}
