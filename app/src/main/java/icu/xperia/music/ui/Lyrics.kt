package icu.xperia.music.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import icu.xperia.music.data.LyricLine
import icu.xperia.music.data.Lyrics
import icu.xperia.music.data.LyricsStore
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private sealed interface LyricsState {
    data object Loading : LyricsState
    data class Ready(val lyrics: Lyrics?) : LyricsState
    data class Failed(val reason: String) : LyricsState
}

/** Текст песни. Синхронный идёт сам, по нажатию на строку перематывает. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsPane(track: Track, clock: PlayClock, c: PlayerColors, onSource: () -> Unit) {
    val changes by LyricsStore.changes.collectAsState()
    var attempt by remember(track.uniqueId) { mutableIntStateOf(0) }
    val found by produceState<LyricsState>(LyricsState.Loading, track.uniqueId, attempt, changes) {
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
                l != null && l.lines.isNotEmpty() -> Synced(l, clock, c, onSource)
                l != null && l.plain.isNotBlank() -> {
                    val scroll = rememberScrollState()
                    Column(Modifier.fillMaxSize().fadeEdges(48.dp, scroll).verticalScroll(scroll).padding(horizontal = 20.dp).padding(top = 32.dp, bottom = 48.dp)) {
                        BasicText(l.plain, style = plain(18, 500).copy(lineHeight = 26.sp), color = { c.text.copy(alpha = 0.92f) })
                        Origin(l, c, onSource)
                    }
                }
                l?.instrumental == true -> Message("Здесь без слов", "Это инструментал") { TextButton(onSource) { Text("Другой источник") } }
                else -> Message("Текста нет", "В открытых базах этой песни не нашлось") { TextButton({ attempt++ }) { Text("Поискать ещё раз") } }
            }
        }
    }
}

/** Строка с готовой вёрсткой: измеряется один раз в фоне, при прокрутке и смене строк ничего не пересчитывается. */
private class Verse(val line: LyricLine, val layout: TextLayoutResult, val top: Float, val height: Float) {
    val starts = line.words.runningFold(0) { at, w -> at + w.text.length }.toIntArray()
}

private const val LEAD = 300L // строка выходит вперёд чуть раньше первого слова

/** Строки идут сами, внутри строки слова заливаются цветом в такт. */
@Composable
private fun Synced(lyrics: Lyrics, clock: PlayClock, c: PlayerColors, onSource: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val style = plain(22, 700).copy(lineHeight = 29.sp)
    val width = constraints.maxWidth - with(density) { 40.dp.roundToPx() }
    val viewport = constraints.maxHeight
    val rows by produceState<List<Verse>?>(null, lyrics, width) {
        value = withContext(Dispatchers.Default) {
            val measurer = TextMeasurer(fonts, density, direction, 0)
            var y = with(density) { 32.dp.toPx() }
            lyrics.lines.map { line ->
                val layout = measurer.measure(line.text, style, constraints = Constraints(maxWidth = width))
                Verse(line, layout, y, layout.size.height + with(density) { 14.dp.roundToPx() }.toFloat()).also { y += it.height }
            }
        }
    }
    rows?.let { Flow(it, lyrics, clock, c, viewport, onSource) }
}

@Composable
private fun Flow(rows: List<Verse>, lyrics: Lyrics, clock: PlayClock, c: PlayerColors, viewport: Int, onSource: () -> Unit) {
    val current by remember(rows) { derivedStateOf { val now = clock.position.longValue + LEAD; rows.indexOfLast { it.line.atMs <= now } } }
    fun target(i: Int) = rows[i.coerceIn(rows.indices)].let { (it.top + it.height / 2 - viewport / 2f).toInt().coerceAtLeast(0) }
    val scroll = remember(rows) { ScrollState(target(current)) }
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    var free by remember { mutableStateOf(false) } // листают сами, текст не убегает
    val fill by Prefs.fill.collectAsState()
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(dragged) { if (dragged) free = true else if (free) { delay(3000); free = false } }
    LaunchedEffect(current, free, viewport, rows) { if (!free) scroll.animateScrollTo(target(current), spring(0.9f, 180f)) }

    Column(Modifier.fillMaxSize().fadeEdges(48.dp, scroll).verticalScroll(scroll).padding(horizontal = 20.dp).padding(top = 32.dp, bottom = 48.dp)) {
        rows.forEachIndexed { i, row ->
            FlowingLine(row, i == current, fill, clock, c) {
                Playback.player.seekTo(row.line.atMs)
                if (!Playback.player.playWhenReady) Playback.toggle()
                free = false
            }
        }
        Origin(lyrics, c, onSource)
    }
}

/** Подпись под текстом. По нажатию можно взять текст из другой базы. */
@Composable
private fun Origin(lyrics: Lyrics, c: PlayerColors, onSource: () -> Unit) = BasicText(
    "Текст: ${lyrics.source}" + (if (lyrics.lines.isEmpty() || lyrics.exact) "" else ". Время слов примерное") + "\nСменить источник",
    Modifier.padding(top = 20.dp).clickable(onClick = onSource).padding(vertical = 8.dp), plain(13, 400).copy(lineHeight = 20.sp), color = { c.second },
)

/** Перерисовывается только поющаяся строка, остальные лежат готовой картинкой и просто едут. */
@Composable
private fun FlowingLine(row: Verse, on: Boolean, fill: Int, clock: PlayClock, c: PlayerColors, onClick: () -> Unit) {
    val live = animateFloatAsState(if (on) 1f else 0f, tween(350, easing = FastOutSlowInEasing), label = "live")
    val height = with(LocalDensity.current) { row.height.toDp() }
    Spacer(
        Modifier.fillMaxWidth().height(height)
            .graphicsLayer { val s = 0.95f + 0.05f * live.value; scaleX = s; scaleY = s; transformOrigin = TransformOrigin(0f, 0.5f) }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .semantics { contentDescription = row.line.text }
            .drawBehind {
                val a = live.value
                val color = c.text
                translate(0f, 7.dp.toPx()) {
                    if (row.line.pause) dots(row, a, clock, color)
                    else {
                        drawText(row.layout, color.copy(alpha = lerp(0.3f, if (fill == 0) 1f else 0.45f, a)))
                        if (a > 0f && fill != 0) sung(row, fill, clock.position.longValue, color.copy(alpha = a))
                    }
                }
            }
    )
}

private fun DrawScope.sung(row: Verse, fill: Int, now: Long, color: Color) {
    val words = row.line.words
    val layout = row.layout
    if (fill == 2) {
        val from = words.first().start; val to = words.last().end
        val feather = 10.dp.toPx()
        val edge = ((now - from).toFloat() / (to - from).coerceAtLeast(1)).coerceIn(0f, 1f) * (layout.size.height + feather)
        if (edge > 0f) clipRect(bottom = edge) { drawText(layout, Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), edge - feather, edge), alpha = 1f) }
        return
    }
    val k = words.indexOfLast { it.start <= now }
    if (k < 0) return
    val word = words[k]
    // Коротких пауз между словами не видно: слово тянется до начала следующего
    val end = words.getOrNull(k + 1)?.start?.takeIf { it - word.end in 0..250 } ?: word.end
    val done = ((now - word.start).toFloat() / (end - word.start).coerceAtLeast(1)).coerceIn(0f, 1f)
    val text = row.line.text
    fun first(i: Int) = row.starts[i].coerceIn(0, text.lastIndex)
    fun last(i: Int) = (row.starts[i] + words[i].text.trimEnd().length - 1).coerceIn(first(i), text.lastIndex)
    fun lineOf(at: Int) = layout.getLineForOffset(at)
    // Граница слов: докуда залито полностью и где кончается мягкий край. У соседних слов она общая,
    // поэтому конец одного и начало другого совпадают, и заливка не отскакивает назад
    val soft = 6.dp.toPx()
    fun border(i: Int, line: Int): Offset {
        val prev = if (i > 0 && lineOf(last(i - 1)) == line) layout.getBoundingBox(last(i - 1)).right else null
        val next = if (i < words.size && lineOf(first(i)) == line) layout.getBoundingBox(first(i)).left else null
        val solid = prev ?: (next!! - soft)
        return Offset(solid, maxOf(next ?: 0f, solid + soft))
    }
    val head = lineOf(first(k)); val tail = lineOf(last(k))
    val from = border(k, head); val to = border(k + 1, tail)
    var line = head
    val at = if (head == tail) from + (to - from) * done else {
        // Очень длинное слово перенеслось: сначала до края первой строки, потом с начала второй
        val right = layout.getLineRight(head); val left = layout.getLineLeft(tail)
        val a = right - from.x; val b = to.x - left + soft
        val path = (a + b) * done
        if (path <= a) from + (Offset(right, right + soft) - from) * (path / a.coerceAtLeast(1f))
        else { line = tail; Offset(left - soft, left) + (to - Offset(left - soft, left)) * ((path - a) / b.coerceAtLeast(1f)) }
    }
    val top = layout.getLineTop(line); val bottom = layout.getLineBottom(line)
    if (line > 0) clipRect(bottom = top) { drawText(layout, color) }
    val solid = at.x; val edge = maxOf(at.y, solid + 1f)
    if (solid > 0f) clipRect(0f, top, solid, bottom) { drawText(layout, color) }
    if (edge > 0f) clipRect(solid.coerceAtLeast(0f), top, edge, bottom) { drawText(layout, Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), solid, edge), alpha = 1f) }
}

/** Проигрыш: три точки загораются по очереди. */
private fun DrawScope.dots(row: Verse, live: Float, clock: PlayClock, color: Color) {
    val words = row.line.words
    val now = if (live > 0f) clock.position.longValue else 0L
    val r = 4.5.dp.toPx(); val step = 16.dp.toPx()
    for (i in 0..2) {
        val w = words.getOrNull(i) ?: return
        val done = if (live > 0f) ((now - w.start).toFloat() / (w.end - w.start).coerceAtLeast(1)).coerceIn(0f, 1f) * live else 0f
        drawCircle(color, r * (1 + 0.15f * done), Offset(r * 1.2f + i * step, row.layout.size.height / 2f), 0.3f + 0.7f * done)
    }
}

/** Верх и низ списка растворяются. Отдельный слой нужен только под две узкие полоски, а не под весь экран. */
internal fun Modifier.fadeEdges(length: Dp, before: () -> Float, after: () -> Float) = drawWithContent {
    val n = length.toPx().coerceAtMost(size.height / 2)
    val w = size.width; val h = size.height
    clipRect(0f, n, w, h - n) { this@drawWithContent.drawContent() }
    fun strip(top: Float, fade: Float, upper: Boolean) {
        if (fade <= 0f) { clipRect(0f, top, w, top + n) { this@drawWithContent.drawContent() }; return }
        val clear = Color.Black.copy(alpha = 1 - fade.coerceAtMost(1f))
        val area = Rect(0f, top, w, top + n)
        val canvas = drawContext.canvas
        canvas.save()
        canvas.clipRect(area)
        canvas.saveLayer(area, Paint())
        this@drawWithContent.drawContent()
        drawRect(Brush.verticalGradient(if (upper) listOf(clear, Color.Black) else listOf(Color.Black, clear), top, top + n), Offset(0f, top), Size(w, n), blendMode = BlendMode.DstIn)
        canvas.restore()
        canvas.restore()
    }
    strip(0f, before(), true)
    strip(h - n, after(), false)
}

private fun Modifier.fadeEdges(length: Dp, scroll: ScrollState): Modifier =
    fadeEdges(length, { scroll.value / 100f }, { (scroll.maxValue - scroll.value) / 100f })
