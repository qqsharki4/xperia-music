package icu.xperia.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Person
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyListState
import icu.xperia.music.data.searchTerms
import icu.xperia.music.data.matches
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.interaction.DragInteraction
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import android.graphics.BitmapShader
import android.graphics.Camera
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import icu.xperia.music.tg.Library
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.util.lerp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import icu.xperia.music.Demo
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.player.PlayerState
import icu.xperia.music.tg.Accounts
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Позиция и длительность в миллисекундах. */
@Composable
internal fun progress(state: PlayerState): Pair<Long, Long> {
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

internal fun fraction(p: Pair<Long, Long>) = if (p.second > 0) (p.first.toFloat() / p.second).coerceIn(0f, 1f) else 0f

@Composable
fun MiniPlayer(state: PlayerState, onOpen: () -> Unit) {
    val track = state.track ?: return
    val c = MaterialTheme.colorScheme
    val done by animateFloatAsState(fraction(progress(state)), tween(300, easing = LinearEasing), label = "mini")
    val fill = c.primary.copy(alpha = 0.22f)
    Row(
        Modifier.fillMaxWidth().bouncy(card(24), onClick = onOpen).background(c.primaryContainer)
            .drawBehind { drawRect(fill, size = Size(size.width * done, size.height)) }.padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Cover(track, card(16), Modifier.size(48.dp), state.artwork)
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
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun PlayButton(state: PlayerState, modifier: Modifier, playingCorner: Int, pausedCorner: Int, icon: Int, source: MutableInteractionSource = remember { MutableInteractionSource() }) {
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState((if (state.active) playingCorner else pausedCorner).dp, spring(0.6f, Spring.StiffnessMediumLow), label = "play")
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(c.primary)
            .combinedClickable(source, ripple()) { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); Playback.toggle() },
        Alignment.Center,
    ) {
        if (state.buffering) LoadingIndicator(Modifier.size((icon * 1.5f).dp), color = c.onPrimary)
        else AnimatedContent(state.active, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "icon") { on ->
            Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Пауза" else "Играть", Modifier.size(icon.dp), c.onPrimary)
        }
    }
}

@Composable
fun Round(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val back = tint(on, c.primary, c.surfaceContainerHighest.copy(alpha = 0.6f))
    Box(Modifier.bouncy(CircleShape, onClick = onClick).background(back).size(44.dp), Alignment.Center) {
        Icon(icon, label, tint = if (on) c.onPrimary else c.onSurface)
    }
}

// ---------- Большой плеер ----------

private const val COVER = 0
private const val LYRICS = 1
private const val QUEUE = 2

/** Где что стоит, в пикселях. Обложка забирает всё свободное место, управление всегда внизу на одних и тех же расстояниях. */
private class Places(d: Density, val width: Int, height: Int, top: Int, bottom: Int, keyboard: Int) {
    val typing = keyboard > 0
    val wide = width > height
    private val u = d.density
    private val pane = if (wide) width / 2f else 0f // лёжа управление справа
    val left = pane + 20 * u
    val right = width - 20 * u
    val header = top.toFloat()
    val headerBottom = top + 56 * u
    val stageTop = headerBottom + 8 * u
    val stageWidth = if (wide && !typing) width / 2f else width.toFloat()
    val stageBottom: Float
    val coverLeft: Float
    val coverTop: Float
    val cover: Float
    val title: Float
    val line: Float
    val times: Float
    val transport: Float
    val toolbar: Float
    val small = 50 * u

    init {
        val floor = height - bottom - 8 * u
        val lowest = floor - 56 * u
        if (wide) {
            val lift = ((lowest - (8 + 72 + 12 + 18 + 14 + 9 + 24 + 50) * u - headerBottom) / 2).coerceAtLeast(0f)
            toolbar = lowest - lift
            transport = toolbar - (8 + 72) * u
            times = transport - (12 + 18) * u
            cover = minOf(width / 2f - 40 * u, floor - headerBottom - 16 * u).coerceAtLeast(0f)
            coverLeft = (width / 2f - cover) / 2
            coverTop = headerBottom + (floor - headerBottom - cover) / 2
        } else {
            val under = (24 + 50 + 24 + 9 + 14 + 18 + 12 + 72 + 8) * u
            val first = headerBottom + 16 * u
            val full = width - 40 * u
            val spare = (lowest - first - under - full).coerceAtLeast(0f)
            toolbar = lowest - minOf(spare / 4, 12 * u)
            cover = minOf(full, toolbar - under - first).coerceAtLeast(0f)
            val extra = (toolbar - first - cover - under).coerceAtLeast(0f)
            val above = minOf(extra, 12 * u)
            transport = toolbar - 8 * u - minOf(extra - above, 32 * u) - 72 * u
            times = transport - 12 * u - above - 18 * u
            coverLeft = (width - cover) / 2
            coverTop = headerBottom + (times - (14 + 9 + 24 + 50) * u - headerBottom - cover) / 2
        }
        line = times - 14 * u
        title = line - (9 + 24 + 50) * u
        stageBottom = if (typing) height - keyboard - 16 * u else if (wide) height - bottom - 16 * u else title - 16 * u
    }
}

/** Обложка, готовая к рисованию со скруглением. */
private class Art(image: ImageBitmap) {
    private val bitmap = image.asAndroidBitmap().apply { setHasMipMap(true); prepareToDraw() }
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also { it.shader = shader }
    private val matrix = Matrix()
    fun draw(canvas: android.graphics.Canvas, x: Float, y: Float, side: Float, r: Float, alpha: Float) {
        val scale = side / minOf(bitmap.width, bitmap.height)
        matrix.setScale(scale, scale)
        matrix.postTranslate(x + (side - bitmap.width * scale) / 2, y + (side - bitmap.height * scale) / 2)
        shader.setLocalMatrix(matrix)
        paint.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        canvas.drawRoundRect(x, y, x + side, y + side, r, r, paint)
    }
}

/** Лента обложек: соседние едут рядом под пальцем и при переключении кнопками. */
private class Reel(private val scope: CoroutineScope) {
    var shown by mutableStateOf<Track?>(null)
    var leaving by mutableStateOf<Track?>(null)
    var direction = 1
    var pending = 0
    var offset by mutableFloatStateOf(0f)
    var swap by mutableFloatStateOf(1f)
    var tilt by mutableFloatStateOf(0f)
    private var index = 0
    private var job: Job? = null
    private var lean: Job? = null

    fun hold() { job?.cancel(); if (swap < 1f) { swap = 1f }; leaving = null }

    fun settle() { job?.cancel(); job = scope.launch { animate(offset, 0f, 0f, moving()) { v, _ -> offset = v }; leaving = null } }

    /** Просили переключить. Если трек так и не сменился (конец очереди), обложка вернётся. */
    fun ask(to: Int) { pending = to; job?.cancel(); job = scope.launch { delay(500); pending = 0; animate(offset, 0f, 0f, moving()) { v, _ -> offset = v } } }

    fun lean(to: Float) { lean?.cancel(); lean = scope.launch { animate(tilt, to, 0f, spring(0.75f, 380f)) { v, _ -> tilt = v } } }

    fun show(t: Track, at: Int, page: Float, small: Boolean) {
        val old = shown
        if (old?.key == t.key) { shown = t; index = at; return }
        direction = if (pending != 0) pending else if (at >= index) 1 else -1
        pending = 0; index = at; shown = t
        if (old == null) return
        job?.cancel()
        leaving = old
        if (small) {
            offset = 0f; swap = 0f
            job = scope.launch { animate(0f, 1f, 0f, spring(0.8f, 380f, FINE)) { v, _ -> swap = v }; swap = 1f; leaving = null }
        } else {
            offset += direction * page
            settle()
        }
    }
}

@Composable
fun PlayerScreen(state: PlayerState, onClose: () -> Unit) {
    // Плагин может нарисовать весь плеер сам
    pluginInstead("ui_player")?.let { tree ->
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Show(tree, Modifier.fillMaxSize().systemBarsPadding()) }
        return
    }
    // Размеры как в макете, крупный системный шрифт раскладку не ломает
    val real = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(real.density, 1f)) { Sheet(state, onClose) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sheet(state: PlayerState, onClose: () -> Unit) {
    val track = state.track ?: return
    val c = rememberPlayerColors()
    val clock = rememberClock(state)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val open = LocalOpen.current
    val like = LocalLike.current
    var mode by rememberSaveable { mutableIntStateOf(Prefs.stage) }
    // Что было открыто, запоминается до следующего раза. Жест «назад» просто сворачивает плеер
    fun select(to: Int) { mode = to; Prefs.stage = to }
    var settings by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var sources by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) } // поле поиска активно
    var rate by remember { mutableFloatStateOf(0f) } // идёт перемотка удержанием
    val pull = PlayerSheet.pull
    val shade = remember { Shade(scope, pull) }
    val lists by Shelf.playlists.collectAsState()
    val liked = lists.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == track.uniqueId }

    val m = glide(if (mode == COVER) 0f else 1f, moving(), "mode")
    val words = glide(if (mode == LYRICS) 1f else 0f, fading(), "lyrics")
    val list = glide(if (mode == QUEUE) 1f else 0f, fading(), "queue")
    val showWords by remember { derivedStateOf { words.value > 0.01f } }
    val showList by remember { derivedStateOf { list.value > 0.01f } }

    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    val keyboard = if (mode == QUEUE) WindowInsets.imeAnimationTarget.getBottom(density) else 0

    BoxWithConstraints(
        Modifier.fillMaxSize().then(remember { shade.gesture() }).offset { IntOffset(0, pull.value.roundToInt()) }
            .graphicsLayer { clip = pull.value > 0f; shape = RoundedCornerShape(28.dp * (pull.value / 28.dp.toPx()).coerceIn(0f, 1f)) }
            .pointerInput(Unit) { detectTapGestures {} }, // нажатия не проходят вниз
    ) {
        val g = remember(constraints, density, top, bottom, keyboard) { Places(density, constraints.maxWidth, constraints.maxHeight, top, bottom, keyboard) }
        fun x(px: Float) = with(density) { px.toDp() }
        fun Modifier.at(left: Float, y: Float) = offset { IntOffset(left.roundToInt(), y.roundToInt()) }

        SideEffect {
            shade.close = onClose
            shade.zone = { at ->
                when {
                    g.typing -> if (at.y < g.headerBottom) Shade.Zone.FREE else Shade.Zone.NONE
                    mode == QUEUE && searching && at.y in g.stageTop..g.stageBottom && at.x < g.stageWidth -> Shade.Zone.NONE // список только листается
                    mode != COVER && at.y in g.stageTop..g.stageBottom && at.x < g.stageWidth -> Shade.Zone.SHARED
                    abs(at.y - g.line) <= 24 * density.density && at.x >= g.left - 20 * density.density -> Shade.Zone.NONE
                    else -> Shade.Zone.FREE
                }
            }
        }

        Backdrop(c, clock, track, state.artwork) { m.value.coerceIn(0f, 1f) }

        // Обложки. Тянуть вбок: другой трек
        val page = g.cover + 24 * density.density
        val reel = remember { Reel(scope) }
        LaunchedEffect(track, page) { reel.show(track, state.index, page, mode != COVER) }
        val around = remember(state.queue, state.index, state.shuffle, state.repeat) {
            val p = if (Playback.demoPosition == null) Playback.player else null
            (p?.previousMediaItemIndex ?: (state.index - 1)).let(state.queue::getOrNull) to (p?.nextMediaItemIndex ?: (state.index + 1)).let(state.queue::getOrNull)
        }
        Covers(reel, track, around, state, c, g, m, page)
        val place by rememberUpdatedState(Triple(mode == COVER, around, page))
        Box(Modifier.size(x(g.width.toFloat()), x(if (g.wide) constraints.maxHeight.toFloat() else g.line - 24 * density.density)).pointerInput(Unit) {
            var way = 0f
            var start = 0f
            val speed = VelocityTracker()
            detectHorizontalDragGestures(
                onDragStart = { way = 0f; speed.resetTracking(); if (place.first) { reel.hold(); start = reel.offset } },
                onDragCancel = { if (place.first) { reel.settle(); reel.lean(0f) } },
                onDragEnd = {
                    val (moves, near, wide) = place
                    if (moves) {
                        val v = speed.calculateVelocity().x
                        val fling = 600.dp.toPx()
                        reel.lean(0f)
                        val to = when {
                            v < -fling || reel.offset < -wide * 0.3f && v < fling -> 1
                            v > fling || reel.offset > wide * 0.3f && v > -fling -> -1
                            else -> 0
                        }
                        if (to != 0 && (if (to > 0) near.second else near.first) != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            reel.ask(to)
                            if (to > 0) Playback.player.seekToNextMediaItem() else Playback.player.seekToPreviousMediaItem()
                        } else reel.settle()
                    }
                },
            ) { change, delta ->
                val (moves, near, wide) = place
                if (!moves) return@detectHorizontalDragGestures
                change.consume()
                speed.addPointerInputChange(change)
                way += delta
                val raw = start + way
                val blocked = if (raw < 0) near.second == null else near.first == null
                val rubber = 56.dp.toPx()
                reel.offset = if (blocked) sign(raw) * rubber * abs(raw) / (abs(raw) + rubber * 2) else raw.coerceIn(-wide, wide)
                reel.lean((speed.calculateVelocity().x / 2400.dp.toPx()).coerceIn(-1f, 1f) * 10f)
            }
        })

        // Шапка: откуда музыка и какой трек по счёту
        Row(Modifier.at(0f, g.header).fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Key(Glyphs.down, "Свернуть", c, onClick = onClose)
            Column(Modifier.weight(1f)) {
                val source = Accounts.get(track.account)?.chats?.find { it.id == track.chatId }?.title ?: if (track.messageId == 0L) "Из поиска" else "Музыка"
                Line(source, plain(16, 600, TextAlign.Center), Modifier.fillMaxWidth()) { c.text }
                val number = if (state.queue.size > 1) "Трек ${state.index + 1} из ${state.queue.size}" else null
                (state.error?.let { "Ошибка: $it" } ?: number)?.let { Line(it, plain(13, 400, TextAlign.Center), Modifier.fillMaxWidth().padding(top = 1.dp)) { c.second } }
            }
            Box {
                var menu by remember { mutableStateOf(false) }
                Key(Glyphs.more, "Ещё", c) { menu = true }
                Menu(menu, { menu = false }) {
                    // Экран альбома или исполнителя открывается под плеером, поэтому плеер уходит
                    CompositionLocalProvider(LocalOpen provides { onClose(); open(it) }) {
                        TrackMenu(track, { menu = false }, header = false) {
                            Item("Источник текста", Icons.Rounded.Lyrics) { menu = false; sources = true }
                            Item("О файле", Icons.Rounded.Info) { menu = false; about = true }
                            Item("Настройки плеера", Icons.Rounded.Tune) { menu = false; settings = true }
                        }
                    }
                }
            }
        }

        // Текст и очередь появляются на месте обложки, а она уезжает к названию
        val stage = Modifier.at(0f, g.stageTop).size(x(g.stageWidth), x((g.stageBottom - g.stageTop).coerceAtLeast(64 * density.density)))
        fun Modifier.panel(shown: () -> Float) = graphicsLayer {
            val t = m.value.coerceIn(0f, 1f)
            alpha = shown().coerceIn(0f, 1f) * t * t * (3 - 2 * t)
            translationY = (1 - shown()) * 16.dp.toPx()
        }
        if (mode == LYRICS || showWords) Box(stage.nestedScroll(shade.scroll).panel { words.value }) { LyricsPane(track, clock, c) { sources = true } }
        if (mode == QUEUE || showList) Box(stage.nestedScroll(shade.scroll).panel { list.value }) { Queue(state, c, mode == QUEUE) { searching = it } }

        if (!g.typing) {
            // Название сдвигается вправо, когда обложка встаёт рядом
            fun Modifier.beside(extra: Int = 0) = layout { child, _ ->
                val shift = ((g.small + 16.dp.toPx()) * m.value).roundToInt()
                val w = (g.right - g.left - 48.dp.toPx()).roundToInt()
                val p = child.measure(Constraints.fixedWidth((w - shift + extra * 2).coerceAtLeast(0)))
                layout(w, p.height) { p.place(shift - extra, 0) }
            }
            val change: @Composable (String, @Composable (String) -> Unit) -> Unit = { text, line ->
                AnimatedContent(text, transitionSpec = {
                    val d = reel.direction
                    (fadeIn(tween(220, 60)) + slideInHorizontally(moving()) { it / 6 * d }) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(moving()) { -it / 6 * d })
                }, label = "title") { line(it) }
            }
            Box(Modifier.at(g.left, g.title).beside()) { change(track.title) { Line(it, plain(20, 600), Modifier.fillMaxWidth().height(28.dp)) { c.text } } }
            Box(Modifier.at(g.left, g.title + 26 * density.density).beside(with(density) { 6.dp.roundToPx() })) {
                change(track.artist) {
                    Box {
                        // У фита несколько исполнителей: спрашиваем, к кому перейти
                        var choose by remember { mutableStateOf(false) }
                        val names = Library.artists.collectAsState().value.of(track.artist, track.title)
                        fun go(name: String) { onClose(); open("artist/$name") }
                        Menu(choose, { choose = false }) { MenuGroup { names.forEach { n -> Item(n, Icons.Rounded.Person) { choose = false; go(n) } } } }
                        Line(it, plain(15, 400), Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (names.size > 1) { choose = true } else { go(names.first()) } }.padding(horizontal = 6.dp, vertical = 4.dp)) { c.second }
                    }
                }
            }
            Key(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Убрать из любимого" else "В любимое", c,
                Modifier.at(g.right - 40 * density.density, g.title + 5 * density.density), corner = 8.dp, on = liked) { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); like(track) }

            val span = Modifier.width(x(g.right - g.left))
            SeekBar(clock, state.active, c, Modifier.at(g.left, g.line - 52 * density.density).then(span))
            Times(clock, c, Modifier.at(g.left, g.times).then(span))

            Row(Modifier.at(g.left, g.transport).then(span).height(72.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Key(Glyphs.shuffle, "Вперемешку", c, glyph = 28.dp, corner = 8.dp, on = state.shuffle, dot = true) { Playback.player.shuffleModeEnabled = !state.shuffle }
                Transport(state, c, onSkip = { to ->
                    reel.pending = to
                    scope.launch { delay(500); reel.pending = 0 }
                    if (to > 0) Playback.player.seekToNext() else { if (Playback.player.currentPosition > 3000) reel.pending = 0; Playback.player.seekToPrevious() }
                }, onRate = { rate = it })
                Key(if (state.repeat == Player.REPEAT_MODE_ONE) Glyphs.repeatOne else Glyphs.repeatAll, "Повтор", c, glyph = 28.dp, corner = 8.dp, on = state.repeat != Player.REPEAT_MODE_OFF, dot = true) { Playback.cycleRepeat() }
            }
            Row(Modifier.at(g.left, g.toolbar).then(span).height(56.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Box {
                    var menu by remember { mutableStateOf(false) }
                    SpeedKey(state.speed, c, { menu = true }) {
                        val next = listOf(1f, 1.5f, 2f).firstOrNull { it > state.speed + 0.05f } ?: 1f
                        Playback.player.setPlaybackSpeed(next)
                    }
                    Menu(menu, { menu = false }, 136.dp) { MenuGroup {
                        for (v in listOf(0.5f, 1f, 1.2f, 1.5f, 1.7f, 2f)) Item(speedText(v), selected = abs(v - state.speed) < 0.01f) { menu = false; Playback.player.setPlaybackSpeed(v) }
                    } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Segment(Icons.Rounded.FormatQuote, "Текст песни", c, mode == LYRICS, left = true) { select(if (mode == LYRICS) COVER else LYRICS) }
                    Segment(Glyphs.queue, "Очередь", c, mode == QUEUE, left = false) { select(if (mode == QUEUE) COVER else QUEUE) }
                }
            }
            // Плашка со скоростью перемотки над кнопками
            val plate = glide(if (rate != 0f) 1f else 0f, moving(), "plate")
            var last by remember { mutableFloatStateOf(0f) }
            if (rate != 0f) last = rate
            Box(Modifier.at(g.left, g.transport - 44 * density.density).then(span).graphicsLayer {
                alpha = plate.value.coerceIn(0f, 1f); translationY = 15.dp.toPx() * (1 - plate.value); scaleX = 0.6f + 0.4f * plate.value; scaleY = scaleX
            }, Alignment.Center) {
                Line(if (last < 0) "◀◀  ${speedText(-last)}" else "${speedText(last)}  ▶▶", plain(13, 600), Modifier.drawBehind { drawRoundRect(c.text, cornerRadius = CornerRadius(size.height / 2), alpha = 0.94f) }.padding(horizontal = 14.dp, vertical = 7.dp)) { c.background }
            }
        }
    }
    if (settings) PlayerSettings { settings = false }
    if (about) AboutFile(track) { about = false }
    if (sources) LyricsPicker(track) { picked -> sources = false; if (picked) select(LYRICS) }
}

@Composable
private fun Covers(reel: Reel, track: Track, around: Pair<Track?, Track?>, state: PlayerState, c: PlayerColors, g: Places, m: androidx.compose.runtime.State<Float>, page: Float) {
    val arts = remember { mutableStateMapOf<String, Art>() }
    val needed = listOfNotNull(track, around.first, around.second).distinctBy { it.uniqueId }
    for (t in needed) {
        androidx.compose.runtime.key(t.uniqueId) {
            val file = if (t.key == track.key) state.artwork else null
            LaunchedEffect(file) { if (file != null || t.uniqueId !in arts) loadCover(t, file, FULL) { arts[t.uniqueId] = Art(it) } }
        }
    }
    LaunchedEffect(track.key) { delay(1500); arts.keys.retainAll(needed.map { it.uniqueId }.toSet()) }
    val calm = glide(if (state.active) 1f else 0.94f, moving(), "calm")
    val note = rememberVectorPainter(Icons.Rounded.MusicNote)
    val camera = remember { Camera() }
    val matrix = remember { Matrix() }
    Canvas(Modifier.fillMaxSize().then(if (g.wide) Modifier.clipToBounds() else Modifier)) {
        val now = reel.shown ?: return@Canvas
        val t = m.value
        if (g.typing) return@Canvas
        val side = lerp(g.cover, g.small, t)
        val x = lerp(g.coverLeft, g.left, t); val y = lerp(g.coverTop, g.title, t)
        val radius = lerp(rounded(28).toPx(), rounded(14).toPx(), t)

        fun one(item: Track, dx: Float, scale: Float, alpha: Float) {
            if (alpha <= 0.004f || x + dx > size.width || x + dx + side < 0) return
            val s = side * scale; val left = x + dx + (side - s) / 2; val up = y + (side - s) / 2
            val lean = reel.tilt * (1 - t)
            drawIntoCanvas { canvas ->
                val n = canvas.nativeCanvas
                val saved = n.save()
                if (abs(lean) > 0.05f) {
                    camera.save()
                    camera.setLocation(0f, 0f, -maxOf(8f, s * 4 / 72f))
                    camera.rotateY(lean)
                    camera.getMatrix(matrix)
                    camera.restore()
                    val cx = left + s / 2; val cy = up + s / 2
                    matrix.preTranslate(-cx, -cy); matrix.postTranslate(cx, cy)
                    n.concat(matrix)
                }
                val art = arts[item.uniqueId]
                if (art != null) art.draw(n, left, up, s, radius * scale, alpha)
                else {
                    drawRoundRect(c.tonal, Offset(left, up), Size(s, s), CornerRadius(radius * scale), alpha = alpha.coerceIn(0f, 1f))
                    icon(note, s * 0.3f, c.onTonal.copy(alpha = alpha.coerceIn(0f, 1f)), Offset(left + s / 2, up + s / 2))
                }
                n.restoreToCount(saved)
            }
        }
        // Чем дальше от середины, тем меньше и бледнее
        fun slot(item: Track, at: Float, scale: Float) {
            val far = (abs(at) / page).coerceIn(0f, 1f)
            one(item, at, lerp(1f, 0.86f, far) * scale, lerp(1f, 0.55f, far))
        }
        val rest = lerp(calm.value, 1f, t)
        val old = reel.leaving
        if (old != null && reel.swap < 1f) {
            val s = reel.swap; val shift = 28.dp.toPx() * reel.direction
            one(old, -shift * s, 1f, 1 - s)
            one(now, shift * (1 - s), rest * lerp(0.94f, 1f, s), s)
            return@Canvas
        }
        if (t < 0.99f) {
            if (old != null) slot(old, reel.offset - reel.direction * page, 1f)
            else if (reel.offset > 0) around.first?.let { slot(it, reel.offset - page, 1f) }
            else if (reel.offset < 0) around.second?.let { slot(it, reel.offset + page, 1f) }
        }
        slot(now, reel.offset, rest)
    }
}

@Composable
private fun Times(clock: PlayClock, c: PlayerColors, modifier: Modifier) {
    var left by rememberSaveable { mutableStateOf(false) }
    val now by remember { derivedStateOf { clock.position.longValue / 1000 } }
    val total = clock.duration.longValue / 1000
    Row(modifier.height(18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Line(time(now * 1000), plain(12, 400)) { c.second }
        Line(if (left) "-" + time((total - now) * 1000) else time(total * 1000), plain(12, 400), Modifier.clickable(remember { MutableInteractionSource() }, null) { left = !left }) { c.second }
    }
}

// ---------- Очередь ----------

/** Поиск ведёт себя как в exteraGram: нажатый трек включается, а запрос и найденное остаются, пока их не сотрут. */
@Composable
private fun Queue(state: PlayerState, c: PlayerColors, active: Boolean, onSearch: (Boolean) -> Unit) = Column(Modifier.fillMaxSize()) {
    var query by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    var sought by remember { mutableStateOf("") } // по чему отобран список
    var focused by remember { mutableStateOf(false) }
    // Без rememberLazyListState: он после перезапуска вернул бы старое место, а открываться надо на играющем треке
    val list = remember { LazyListState((state.index - 2).coerceAtLeast(0)) }
    val index by rememberUpdatedState(state.index)
    fun toPlaying() = list.requestScrollToItem((index - 2).coerceAtLeast(0))
    val terms = remember(sought) { searchTerms(sought) }
    val library by Library.tracks.collectAsState()
    // Ищем во всём плейлисте, а не только в том, что осталось в очереди. Одиночный трек ищет по всей музыке
    val source = remember(state.source, library) { if (state.source.size > 1) state.source else library.distinctBy { it.uniqueId } }
    val rows = remember(state.queue, source, terms) {
        if (terms.isEmpty()) state.queue.withIndex().toList()
        else {
            val places = HashMap<String, Int>()
            state.queue.forEachIndexed { i, t -> places.putIfAbsent(t.key, i) }
            (source + state.queue).distinctBy { it.key }.filter { matches(it.title, terms).isNotEmpty() || matches(it.artist, terms).isNotEmpty() }.map { IndexedValue(places[it.key] ?: -1, it) }
        }
    }
    val keys = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        val look = rememberVectorPainter(Icons.Rounded.Search)
        Row(Modifier.weight(1f).height(40.dp).drawBehind { drawRoundRect(c.container, cornerRadius = CornerRadius(size.height / 2)) }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).drawBehind { icon(look, 20.dp.toPx(), c.second) })
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (query.isEmpty()) Line("Поиск по плейлисту", plain(15, 400)) { c.second }
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }, singleLine = true, textStyle = plain(15, 400).copy(color = c.to.text),
                    cursorBrush = SolidColor(c.to.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
            }
            if (query.isNotEmpty()) Key(Icons.Rounded.Close, "Очистить", c, Modifier.padding(horizontal = 4.dp), 32.dp, 18.dp, 10.dp) { query = "" }
        }
        Key(Glyphs.order, "Обратный порядок", c, corner = 8.dp) { Playback.reverse() }
        Key(Icons.Rounded.Tune, "Настройки очереди", c, corner = 8.dp) { settings = true }
    }
    if (settings) QueueSettings { settings = false }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            if (sought.isNotEmpty()) { sought = ""; toPlaying() }
        } else if (query.trim() != sought) {
            delay(300)
            list.requestScrollToItem(0)
            sought = query.trim()
        }
    }
    fun leave() { query = ""; focus.clearFocus() }
    LaunchedEffect(active) { if (active) toPlaying() else leave() }
    // Вернулись в приложение, а играет уже другой трек: показываем его
    val owner = LocalContext.current as? LifecycleOwner
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START && sought.isEmpty()) toPlaying() }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(focused) { onSearch(focused) }
    DisposableEffect(Unit) { onDispose { onSearch(false) } }
    // Пока поле активно, «назад» заканчивает поиск, а не закрывает плеер
    BackHandler(focused) { leave() }
    // Потянули список: клавиатура уходит, запрос остаётся
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) keys?.hide() } }
    if (rows.isEmpty() && terms.isNotEmpty()) Line("Ничего не нашлось: $sought", plain(14, 400, TextAlign.Center), Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp)) { c.second }
    LazyColumn(Modifier.padding(top = 8.dp).fillMaxSize().fadeEdges(16.dp, { if (list.canScrollBackward) 1f else 0f }, { if (list.canScrollForward) 1f else 0f }), list) {
        items(rows, { (i, t) -> "$i ${t.key}" }) { (i, t) -> QueueRow(state, i, t, c, terms) { Playback.jump(t, source) } }
    }
}

/** Строка, где совпавшее с запросом выделено цветом. */
@Composable
private fun Marked(text: String, terms: List<String>, style: TextStyle, c: PlayerColors, modifier: Modifier = Modifier, color: () -> Color) {
    val hits = remember(text, terms) { matches(text, terms) }
    if (hits.isEmpty()) return Line(text, style, modifier, color)
    val accent = c.to.accent
    val marked = remember(text, hits, accent) { AnnotatedString(text, spanStyles = hits.map { AnnotatedString.Range(SpanStyle(accent), it.first, it.last + 1) }) }
    BasicText(marked, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = 1, color = { color() })
}

@Composable
private fun QueueRow(state: PlayerState, i: Int, t: Track, c: PlayerColors, terms: List<String>, pick: () -> Unit) {
    val on = if (terms.isEmpty()) i == state.index else t.key == state.track?.key
    val shape = glide(if (on) 1f else 0f, quick(), "current")
    var menu by remember { mutableStateOf(false) }
    val glyph = rememberVectorPainter(if (on && state.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow)
    Row(
        Modifier.fillMaxWidth().height(56.dp).combinedClickable(remember { MutableInteractionSource() }, ripple(), onLongClick = { menu = true }) {
            if (on) Playback.toggle() else if (terms.isNotEmpty()) pick() else { Playback.player.seekToDefaultPosition(i); Playback.resume() }
        }.padding(start = 20.dp, end = 12.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        val image = rememberCover(t)
        val art = remember(image) { image?.let(::Art) }
        Canvas(Modifier.size(44.dp)) {
            val r = lerp(size.width / 2, 12.dp.toPx(), shape.value).coerceIn(0f, size.width / 2)
            if (art == null) drawRoundRect(c.tonal, cornerRadius = CornerRadius(r))
            else {
                drawIntoCanvas { art.draw(it.nativeCanvas, 0f, 0f, size.width, r, 1f) }
                drawRoundRect(Color.Black, cornerRadius = CornerRadius(r), alpha = 0.3f)
            }
            icon(glyph, 24.dp.toPx(), if (art == null) c.onTonal else Color.White)
        }
        Column(Modifier.weight(1f)) {
            Marked(t.title, terms, plain(15, 600), c) { c.text }
            Marked(t.artist, terms, plain(13, 400), c, Modifier.padding(top = 2.dp)) { c.second }
        }
        Box {
            Key(Glyphs.more, "Действия", c, tint = { it.second }) { menu = true }
            Menu(menu, { menu = false }) {
                TrackMenu(t, { menu = false }) { if (!on && i >= 0) Item("Убрать из очереди", Icons.Rounded.PlaylistRemove, danger = true) { menu = false; if (i < Playback.player.mediaItemCount) Playback.player.removeMediaItem(i) } }
            }
        }
    }
}

// ---------- Настройки и сведения ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSettings(onClose: () -> Unit) = ModalBottomSheet(onClose) {
    val fill by Prefs.fill.collectAsState()
    val t = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
        Text("Настройки плеера", style = t.titleLarge)
        Text("Фон", style = t.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Back.entries.forEach { kind -> Pill(kind.label, Look.back == kind.ordinal) { Look.back = kind.ordinal } } }
        Text("Закрашивание текста", style = t.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Строкой", "По словам", "Сверху вниз").forEachIndexed { i, name -> Pill(name, fill == i) { Prefs.setFill(i) } } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AboutFile(track: Track, onClose: () -> Unit) {
    val f = Playback.player.audioFormat
    val rows = listOfNotNull(
        f?.sampleMimeType?.substringAfter('/')?.let { "Формат" to (mapOf("mpeg" to "MP3", "mp4a-latm" to "AAC")[it] ?: it.uppercase()) },
        (f?.bitrate?.takeIf { it > 0 } ?: (if (track.durationSec > 0) (track.size * 8 / track.durationSec).toInt() else 0)).takeIf { it > 0 }?.let { "Битрейт" to "${it / 1000} кбит/с" },
        f?.sampleRate?.takeIf { it > 0 }?.let { "Частота" to "${"%.1f".format(it / 1000f)} кГц" },
        "Размер" to "${"%.1f".format(track.size / 1048576f)} МБ",
        "Длительность" to time(track.durationSec * 1000L),
    )
    AlertDialog(onClose, { TextButton(onClose) { Text("Закрыть") } }, title = { Text("О файле") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, value) in rows) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value) }
        }
    })
}
