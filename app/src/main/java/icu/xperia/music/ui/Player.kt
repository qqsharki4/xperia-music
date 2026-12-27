package icu.xperia.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import icu.xperia.music.player.Playback
import icu.xperia.music.player.PlayerState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** Позиция и длительность в миллисекундах. */
@Composable
private fun progress(state: PlayerState): Pair<Long, Long> {
    val p by produceState(0L to 0L, state.track?.key, state.playing) {
        while (true) {
            val player = Playback.player
            val d = player.duration.takeIf { it > 0 } ?: ((state.track?.durationSec ?: 0) * 1000L)
            value = player.currentPosition to d
            delay(250)
        }
    }
    return p
}

@Composable
fun MiniPlayer(state: PlayerState, onOpen: () -> Unit) {
    val track = state.track ?: return
    val (pos, dur) = progress(state)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, RoundedCornerShape(14.dp), Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(state.error ?: track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(Playback::toggle) {
                    if (state.buffering) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    else Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Пауза" else "Играть")
                }
                IconButton({ Playback.player.seekToNext() }) { Icon(Icons.Rounded.SkipNext, "Дальше") }
            }
            LinearProgressIndicator({ if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth().height(3.dp))
        }
    }
}

@Composable
fun PlayerScreen(state: PlayerState, onClose: () -> Unit) {
    val track = state.track ?: return
    var queueOpen by remember { mutableStateOf(false) }
    BackHandler { if (queueOpen) queueOpen = false else onClose() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Свернуть") }
                Text(if (queueOpen) "Очередь" else "Сейчас играет", style = MaterialTheme.typography.titleMedium)
                IconToggleButton(queueOpen, { queueOpen = it }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Очередь") }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                if (queueOpen) Queue(state)
                else {
                    val corner by animateDpAsState(if (state.playing) 32.dp else 64.dp, label = "corner")
                    val scale by animateFloatAsState(if (state.playing) 1f else 0.9f, label = "scale")
                    Cover(track, RoundedCornerShape(corner), Modifier.fillMaxSize(scale).aspectRatio(1f), state.artwork)
                }
            }
            Text(track.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(track.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

            val (pos, dur) = progress(state)
            var drag by remember(track.key) { mutableFloatStateOf(-1f) }
            val fraction = if (drag >= 0) drag else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            WavySeekBar(fraction, state.playing, { drag = it }) {
                Playback.player.seekTo((it * dur).toLong())
                drag = -1f
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(time((fraction * dur).toLong()), style = MaterialTheme.typography.labelMedium)
                Text(time(dur), style = MaterialTheme.typography.labelMedium)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                FilledTonalIconButton({ Playback.player.seekToPrevious() }, Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipPrevious, "Назад", Modifier.size(32.dp)) }
                val corner by animateDpAsState(if (state.playing) 28.dp else 44.dp, label = "play")
                FilledIconButton(Playback::toggle, Modifier.size(88.dp), shape = RoundedCornerShape(corner)) {
                    if (state.buffering) CircularProgressIndicator(Modifier.size(36.dp), color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Пауза" else "Играть", Modifier.size(44.dp))
                }
                FilledTonalIconButton({ Playback.player.seekToNext() }, Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipNext, "Дальше", Modifier.size(32.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                val on = MaterialTheme.colorScheme.primary
                val off = MaterialTheme.colorScheme.onSurfaceVariant
                IconButton({ Playback.player.shuffleModeEnabled = !state.shuffle }) {
                    Icon(Icons.Rounded.Shuffle, "Вперемешку", tint = if (state.shuffle) on else off)
                }
                val speeds = listOf(1f, 1.25f, 1.5f, 0.75f)
                TextButton({ Playback.player.setPlaybackSpeed(speeds[(speeds.indexOf(state.speed) + 1) % speeds.size]) }) { Text("${state.speed}×") }
                IconButton(Playback::cycleRepeat) {
                    Icon(
                        if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Повтор",
                        tint = if (state.repeat == Player.REPEAT_MODE_OFF) off else on,
                    )
                }
            }
        }
    }
}

@Composable
private fun Queue(state: PlayerState) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { list.scrollToItem((state.index - 2).coerceAtLeast(0)) }
    LazyColumn(Modifier.fillMaxSize(), list) {
        itemsIndexed(state.queue) { i, t ->
            Row(Modifier.fillMaxWidth().clickable { Playback.player.seekToDefaultPosition(i); Playback.player.play() }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(t, RoundedCornerShape(12.dp), Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (i == state.index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ if (i < Playback.player.mediaItemCount) Playback.player.removeMediaItem(i) }) { Icon(Icons.Rounded.Close, "Убрать") }
            }
        }
    }
}

@Composable
private fun WavySeekBar(value: Float, playing: Boolean, onDrag: (Float) -> Unit, onDone: (Float) -> Unit) {
    val amplitude by animateFloatAsState(if (playing) 1f else 0f, label = "amplitude")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "phase"
    )
    val active = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.surfaceContainerHighest
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier.fillMaxWidth().padding(top = 12.dp).height(40.dp)
            .pointerInput(Unit) { detectTapGestures { done((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(onDragEnd = { done(last) }, onDragCancel = { done(last) }) { change, _ ->
                    last = (change.position.x / size.width).coerceIn(0f, 1f)
                    drag(last)
                }
            }
    ) {
        val mid = size.height / 2
        val x = size.width * value
        val width = 5.dp.toPx()
        if (x < size.width) drawLine(rest, Offset(x, mid), Offset(size.width, mid), width, StrokeCap.Round)
        val path = Path().apply {
            moveTo(0f, mid + sin(-phase) * 5.dp.toPx() * amplitude)
            var i = 0f
            while (i < x) {
                lineTo(i, mid + sin(i / 40.dp.toPx() * 2 * PI.toFloat() - phase) * 5.dp.toPx() * amplitude)
                i += 3f
            }
        }
        drawPath(path, active, style = Stroke(width, cap = StrokeCap.Round))
        drawLine(active, Offset(x, mid - 12.dp.toPx()), Offset(x, mid + 12.dp.toPx()), width, StrokeCap.Round)
    }
}
