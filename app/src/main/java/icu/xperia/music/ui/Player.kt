package icu.xperia.music.ui

import icu.xperia.music.data.Shelf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import icu.xperia.music.Demo
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.player.PlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Позиция и длительность в миллисекундах. */
@Composable
private fun progress(state: PlayerState): Pair<Long, Long> {
    val p by produceState(0L to 0L, state.track?.key, state.playing) {
        while (true) {
            val listed = (state.track?.durationSec ?: 0) * 1000L
            val demo = Playback.demoPosition
            value = if (demo != null) demo to listed
            else Playback.player.currentPosition to (Playback.player.duration.takeIf { it > 0 } ?: listed)
            delay(250)
        }
    }
    return p
}

private fun fraction(p: Pair<Long, Long>) = if (p.second > 0) (p.first.toFloat() / p.second).coerceIn(0f, 1f) else 0f

@Composable
fun MiniPlayer(state: PlayerState, onOpen: () -> Unit) {
    val track = state.track ?: return
    val c = MaterialTheme.colorScheme
    val done by animateFloatAsState(fraction(progress(state)), tween(300, easing = LinearEasing), label = "mini")
    val fill = c.primary.copy(alpha = 0.22f)
    Row(
        Modifier.fillMaxWidth().bouncy(RoundedCornerShape(24.dp), onClick = onOpen).background(c.primaryContainer)
            .drawBehind { drawRect(fill, size = Size(size.width * done, size.height)) }.padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Cover(track, RoundedCornerShape(16.dp), Modifier.size(48.dp), state.artwork)
        Column(Modifier.weight(1f)) {
            Text(track.title, Modifier.basicMarquee(), maxLines = 1, color = c.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
            Text(state.error ?: track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.onPrimaryContainer.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
        }
        PlayButton(state, Modifier.size(48.dp), 16, 24, 24)
        IconButton({ Playback.player.seekToNext() }) { Icon(Icons.Rounded.SkipNext, "Дальше", tint = c.onPrimaryContainer) }
    }
}

/** Кнопка меняет форму: пауза угловатая, «играть» круглая. */
@Composable
private fun PlayButton(state: PlayerState, modifier: Modifier, playingCorner: Int, pausedCorner: Int, icon: Int, source: MutableInteractionSource = remember { MutableInteractionSource() }) {
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState((if (state.playing) playingCorner else pausedCorner).dp, spring(0.6f, Spring.StiffnessMediumLow), label = "play")
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(c.primary)
            .combinedClickable(source, ripple()) { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); Playback.toggle() },
        Alignment.Center,
    ) {
        if (state.buffering) CircularProgressIndicator(Modifier.size((icon * 0.85f).dp), color = c.onPrimary, strokeWidth = 3.dp)
        else AnimatedContent(state.playing, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "icon") { on ->
            Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Пауза" else "Играть", Modifier.size(icon.dp), c.onPrimary)
        }
    }
}

@Composable
fun PlayerScreen(state: PlayerState, onClose: () -> Unit) {
    val track = state.track ?: return
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var stage by rememberSaveable { mutableStateOf(Demo.screen.takeIf { it == "queue" || it == "lyrics" }.orEmpty()) }
    val pull = remember { Animatable(0f) }
    val stageBack = rememberBack(stage.isNotEmpty()) { stage = "" }
    val open = LocalOpen.current
    val addTo = LocalAddTo.current
    val lists by Shelf.playlists.collectAsState()
    val liked = lists.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == track.uniqueId }
    val artist = { onClose(); open("artist/${Shelf.mainArtist(track.artist)}") }

    // Обложку можно тянуть: вбок переключает трек, вниз закрывает плеер
    val gestures = Modifier.pointerInput(Unit) {
        var sum = Offset.Zero
        detectDragGestures(
            onDragStart = { sum = Offset.Zero },
            onDragCancel = { scope.launch { pull.animateTo(0f) } },
            onDragEnd = {
                val sideways = abs(sum.x) > abs(sum.y)
                val closing = !sideways && sum.y > 160.dp.toPx()
                when {
                    sideways && sum.x < -size.width / 5 -> Playback.player.seekToNext()
                    sideways && sum.x > size.width / 5 -> Playback.player.seekToPreviousMediaItem()
                    closing -> onClose()
                }
                if (!closing) scope.launch { pull.animateTo(0f, spring(0.8f, Spring.StiffnessMediumLow)) }
            },
        ) { change, delta ->
            change.consume()
            sum += delta
            if (abs(sum.y) > abs(sum.x)) scope.launch { pull.snapTo(sum.y.coerceAtLeast(0f)) }
        }
    }

    Box(Modifier.fillMaxSize().offset { IntOffset(0, pull.value.roundToInt()) }.clip(RoundedCornerShape(if (pull.value > 0) 32.dp else 0.dp)).background(c.surface)
        // Не пропускаем нажатия на экран под плеером
        .pointerInput(Unit) { detectTapGestures {} }) {
        Glow(track, state)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Round(Icons.Rounded.KeyboardArrowDown, "Свернуть", false, onClose)
                Text(when (stage) { "queue" -> "Очередь"; "lyrics" -> "Текст"; else -> "Сейчас играет" }, Modifier.weight(1f).padding(start = 52.dp), textAlign = TextAlign.Center, maxLines = 1, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                Round(Icons.Rounded.Lyrics, "Текст песни", stage == "lyrics") { stage = if (stage == "lyrics") "" else "lyrics" }
                Round(Icons.AutoMirrored.Rounded.QueueMusic, "Очередь", stage == "queue") { stage = if (stage == "queue") "" else "queue" }
            }
            AnimatedContent(stage, Modifier.weight(1f).fillMaxWidth().follow(stageBack), transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.94f))
            }, label = "stage") { shown ->
                if (shown.isNotEmpty()) Column(Modifier.fillMaxSize()) {
                    Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Cover(track, RoundedCornerShape(16.dp), Modifier.size(60.dp), state.artwork)
                        Titles(track, compact = true, onArtist = artist)
                    }
                    if (shown == "queue") Queue(state) else LyricsPane(track)
                } else Column(Modifier.fillMaxSize().then(gestures)) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                        val scale by animateFloatAsState(if (state.playing) 1f else 0.86f, spring(0.62f, Spring.StiffnessLow), label = "scale")
                        val corner by animateDpAsState(if (state.playing) 32.dp else 56.dp, label = "corner")
                        AnimatedContent(track, transitionSpec = {
                            (fadeIn() + scaleIn(spring(0.7f, Spring.StiffnessMediumLow), 0.85f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.9f))
                        }, contentKey = { it.key }, label = "cover") { t ->
                            Cover(t, RoundedCornerShape(corner), Modifier.graphicsLayer { scaleX = scale; scaleY = scale }.aspectRatio(1f, matchHeightConstraintsFirst = false),
                                if (t.key == track.key) state.artwork else null)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Titles(track, compact = false, Modifier.weight(1f), artist)
                        Round(Icons.AutoMirrored.Rounded.PlaylistAdd, "В плейлист", false) { addTo(listOf(track)) }
                        Round(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Убрать из любимого" else "В любимое", liked) { Shelf.toggleFavorite(track) }
                    }
                }
            }
            state.error?.let { Text(it, Modifier.padding(top = 8.dp), color = c.error, style = MaterialTheme.typography.bodySmall) }

            val p = progress(state)
            var drag by remember(track.key) { mutableFloatStateOf(-1f) }
            val shown = if (drag >= 0) drag else fraction(p)
            WavySeekBar(shown, state.playing, { drag = it }) { Playback.player.seekTo((it * p.second).toLong()); drag = -1f }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(time((shown * p.second).toLong()), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                Text(time(p.second), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            Transport(state)
            Modes(state)
        }
    }
}

/** Мягкое свечение цветами обложки за верхней частью плеера. */
@Composable
private fun Glow(track: Track, state: PlayerState) {
    if (android.os.Build.VERSION.SDK_INT < 31) return // размытия до Android 12 нет
    val image = rememberCover(track, state.artwork) ?: return
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth().aspectRatio(0.8f)) {
        Image(image, null, Modifier.fillMaxSize().blur(80.dp).graphicsLayer { alpha = 0.5f }, contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(surface.copy(alpha = 0.25f), surface.copy(alpha = 0.7f), surface))))
    }
}

@Composable
private fun Titles(track: Track, compact: Boolean, modifier: Modifier = Modifier, onArtist: () -> Unit) = Column(modifier) {
    val t = MaterialTheme.typography
    Text(track.title, Modifier.basicMarquee(), style = if (compact) t.titleLarge else t.headlineLarge, maxLines = 1)
    Text(track.artist, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onArtist), style = if (compact) t.bodyMedium else t.titleLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Round(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val back by animateColorAsState(if (on) c.primary else c.surfaceContainerHighest.copy(alpha = 0.6f), label = "round")
    Box(Modifier.bouncy(CircleShape, onClick = onClick).background(back).size(44.dp), Alignment.Center) {
        Icon(icon, label, tint = if (on) c.onPrimary else c.onSurface)
    }
}

/** Нажатая кнопка раздаётся вширь и теснит соседей. */
@Composable
private fun Transport(state: PlayerState) {
    val c = MaterialTheme.colorScheme
    val sources = remember { List(3) { MutableInteractionSource() } }
    val weights = sources.mapIndexed { i, s ->
        val pressed by s.collectIsPressedAsState()
        val base = if (i == 1) 1.5f else 1f
        animateFloatAsState(if (pressed) base + 0.35f else base, spring(0.5f, Spring.StiffnessMedium), label = "weight").value
    }
    @Composable
    fun Side(i: Int, icon: ImageVector, label: String, modifier: Modifier, action: () -> Unit) = Box(
        modifier.height(84.dp).clip(RoundedCornerShape(28.dp)).background(c.secondaryContainer).combinedClickable(sources[i], ripple(), onClick = action),
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(36.dp), c.onSecondaryContainer) }

    Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
        Side(0, Icons.Rounded.SkipPrevious, "Назад", Modifier.weight(weights[0])) { Playback.player.seekToPrevious() }
        PlayButton(state, Modifier.weight(weights[1]).height(84.dp), 28, 42, 44, sources[1])
        Side(2, Icons.Rounded.SkipNext, "Дальше", Modifier.weight(weights[2])) { Playback.player.seekToNext() }
    }
}

@Composable
private fun Modes(state: PlayerState) {
    val c = MaterialTheme.colorScheme
    @Composable
    fun Segment(on: Boolean, left: Int, right: Int, modifier: Modifier, action: () -> Unit, content: @Composable (Color) -> Unit) {
        val back by animateColorAsState(if (on) c.tertiaryContainer else c.surfaceContainerHigh, label = "mode")
        val l by animateDpAsState(if (on) 24.dp else left.dp, label = "l")
        val r by animateDpAsState(if (on) 24.dp else right.dp, label = "r")
        Box(modifier.bouncy(RoundedCornerShape(l, r, r, l), onClick = action).background(back).height(48.dp), Alignment.Center) {
            content(if (on) c.onTertiaryContainer else c.onSurfaceVariant)
        }
    }
    val speeds = listOf(1f, 1.25f, 1.5f, 0.75f)
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(3.dp)) {
        Segment(state.shuffle, 24, 8, Modifier.weight(1f), { Playback.player.shuffleModeEnabled = !state.shuffle }) { Icon(Icons.Rounded.Shuffle, "Вперемешку", tint = it) }
        Segment(state.speed != 1f, 8, 8, Modifier.weight(1f), { Playback.player.setPlaybackSpeed(speeds[(speeds.indexOf(state.speed) + 1) % speeds.size]) }) {
            Text("${state.speed.toString().removeSuffix(".0")}×", color = it, style = MaterialTheme.typography.titleMedium)
        }
        Segment(state.repeat != Player.REPEAT_MODE_OFF, 8, 24, Modifier.weight(1f), Playback::cycleRepeat) {
            Icon(if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Повтор", tint = it)
        }
    }
}

@Composable
private fun Queue(state: PlayerState) {
    val list = rememberLazyListState()
    val c = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { list.scrollToItem((state.index - 1).coerceAtLeast(0)) }
    LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)), list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(state.queue) { i, t ->
            val on = i == state.index
            Row(
                Modifier.fillMaxWidth().bouncy(RoundedCornerShape(if (on) 24.dp else 8.dp)) { if (on) Playback.toggle() else { Playback.player.seekToDefaultPosition(i); Playback.player.play() } }
                    .background(if (on) c.primaryContainer else c.surfaceContainer.copy(alpha = 0.8f)).padding(8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Cover(t, RoundedCornerShape(12.dp), Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                if (on) Box(Modifier.size(48.dp), Alignment.Center) { Equalizer(state.playing, c.primary) }
                else IconButton({ if (i < Playback.player.mediaItemCount) Playback.player.removeMediaItem(i) }) { Icon(Icons.Rounded.Close, "Убрать", tint = c.onSurfaceVariant) }
            }
        }
    }
}

/** Волна слева от ручки, прямая справа. На паузе волна распрямляется. */
@Composable
private fun WavySeekBar(value: Float, playing: Boolean, onDrag: (Float) -> Unit, onDone: (Float) -> Unit) {
    var held by remember { mutableStateOf(false) }
    val amplitude by animateFloatAsState(if (playing && !held) 1f else 0f, spring(0.7f, Spring.StiffnessLow), label = "amplitude")
    val handle by animateDpAsState(if (held) 44.dp else 32.dp, spring(0.5f, Spring.StiffnessMedium), label = "handle")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "phase")
    val active = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.surfaceContainerHighest
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp)
            .pointerInput(Unit) { detectTapGestures { done((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(
                    onDragStart = { held = true; last = (it.x / size.width).coerceIn(0f, 1f); drag(last) },
                    onDragEnd = { held = false; done(last) }, onDragCancel = { held = false; done(last) },
                ) { change, _ ->
                    last = (change.position.x / size.width).coerceIn(0f, 1f)
                    drag(last)
                }
            }
    ) {
        val mid = size.height / 2
        val line = 8.dp.toPx(); val half = line / 2; val gap = 9.dp.toPx()
        val x = (size.width * value).coerceIn(half, size.width - half)
        if (x + gap + half < size.width - half) drawLine(rest, Offset(x + gap + half, mid), Offset(size.width - half, mid), line, StrokeCap.Round)
        val end = x - gap - half
        if (end > half) {
            val length = 34.dp.toPx(); val height = 5.dp.toPx() * amplitude
            val path = Path()
            var i = half
            while (true) {
                val y = mid + sin(i / length * 2 * PI.toFloat() - phase) * height
                if (i == half) path.moveTo(i, y) else path.lineTo(i, y)
                if (i >= end) break
                i = (i + 2f).coerceAtMost(end)
            }
            drawPath(path, active, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawLine(active, Offset(x, mid - handle.toPx() / 2), Offset(x, mid + handle.toPx() / 2), 5.dp.toPx(), StrokeCap.Round)
    }
}
