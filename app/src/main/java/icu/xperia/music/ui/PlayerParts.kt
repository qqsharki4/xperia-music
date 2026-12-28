package icu.xperia.music.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import icu.xperia.music.player.Playback
import icu.xperia.music.player.PlayerState
import icu.xperia.music.player.Rhythm
import icu.xperia.music.player.Steady
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Пружины Material 3 Expressive: быстрые для нажатий, обычные для перемещений, ровные для прозрачности. */
internal fun <T> quick(): FiniteAnimationSpec<T> = spring(0.6f, 800f)
internal fun <T> moving(): FiniteAnimationSpec<T> = spring(0.8f, 380f)
internal fun <T> fading(): FiniteAnimationSpec<T> = spring(1f, 1600f)

// ---------- Цвета ----------

/** Краски плеера из цвета обложки. night: насколько тема тёмная, при смене темы бывает и посередине. */
internal class Tones(val night: Float, private val all: List<Color>) {
    val background get() = all[0]
    val container get() = all[1]
    val text get() = all[2]
    val second get() = all[3]
    val icon get() = all[4]
    val accent get() = all[5]
    val onAccent get() = all[6]
    val tonal get() = all[7]
    val onTonal get() = all[8]
    val track get() = all[9]
    val buffer get() = all[10]
    val glow = all.subList(11, 15)

    fun toward(b: Tones, t: Float) = if (t >= 1f) b else Tones(night + (b.night - night) * t, all.zip(b.all) { x, y -> lerp(x, y, t) })

    companion object {
        fun of(seed: Seed, dark: Boolean, black: Boolean): Tones {
            fun t(night: Int, day: Int, chroma: Float) = tone(if (dark) night else day, minOf(chroma, seed.chroma), seed.hue)
            val accent = t(80, 40, 0.17f)
            val track = t(24, 90, 0.045f)
            return Tones(if (dark) 1f else 0f, listOf(
                if (black) Color.Black else t(10, 98, 0.016f), t(17, 93, 0.022f), t(93, 10, 0.012f), t(70, 44, 0.028f), t(90, 14, 0.022f),
                accent, t(20, 100, 0.10f), t(30, 90, 0.065f), t(90, 30, if (dark) 0.065f else 0.10f), track, lerp(track, accent, 0.35f),
            ) + listOf(0f to (42 to 78), 0.87f to (48 to 84), -0.61f to (36 to 74), 0f to (60 to 88)).map { (turn, l) -> tone(if (dark) l.first else l.second, seed.chroma, seed.hue + turn) })
        }
    }
}

/** Цвета перетекают при смене трека. Читать только при рисовании: тогда экран не пересобирается. */
internal class PlayerColors(start: Tones) {
    var from by mutableStateOf(start)
    var to by mutableStateOf(start)
    val progress = Animatable(1f)
    fun mix(pick: (Tones) -> Color): Color = progress.value.let { if (it >= 1f) pick(to) else lerp(pick(from), pick(to), it) }
    val night get() = progress.value.let { from.night + (to.night - from.night) * it }
    val background get() = mix { it.background }
    val container get() = mix { it.container }
    val text get() = mix { it.text }
    val second get() = mix { it.second }
    val icon get() = mix { it.icon }
    val accent get() = mix { it.accent }
    val onAccent get() = mix { it.onAccent }
    val tonal get() = mix { it.tonal }
    val onTonal get() = mix { it.onTonal }
    val track get() = mix { it.track }
    val buffer get() = mix { it.buffer }
}

@Composable
internal fun rememberPlayerColors(): PlayerColors {
    val seed = rememberSeed(player = true)
    val dark = isDark()
    val black = Look.theme == 3
    val target = remember(seed, dark, black) { Tones.of(seed, dark, black) }
    val colors = remember { PlayerColors(target) }
    LaunchedEffect(target) {
        if (target === colors.to) return@LaunchedEffect
        colors.from = colors.from.toward(colors.to, colors.progress.value) // и посреди перехода без скачка
        colors.to = target
        colors.progress.snapTo(0f)
        colors.progress.animateTo(1f, tween(450, easing = LinearOutSlowInEasing))
    }
    return colors
}

// ---------- Время ----------

/**
 * Одни часы на весь плеер. Плеер отвечает, где он, с дрожанием в десятки миллисекунд, и текст от этого дёргался.
 * Здесь время идёт само, кадр за кадром, а к настоящему подтягивается незаметно.
 */
internal class PlayClock {
    val position = mutableLongStateOf(0L)
    val duration = mutableLongStateOf(0L)
    val buffered = mutableFloatStateOf(0f)

    /** Растёт на каждом кадре. Кто его прочитал при рисовании, тот перерисуется. */
    val frame = mutableIntStateOf(0)

    /** То же, но не чаще 30 раз в секунду. */
    val slow = mutableIntStateOf(0)
    private var since = 0f
    var seconds = 0f; private set
    var turn = 0f; private set
    var bass = 0f; private set
    var beat = 0f; private set
    private var usual = 0f
    private val steady = Steady()
    private var jump = 0f
    private var ready = false

    val fraction: Float get() = (raw() + jump).coerceIn(0f, 1f)
    private fun raw() = if (duration.longValue > 0) (position.longValue.toFloat() / duration.longValue).coerceIn(0f, 1f) else 0f

    private fun real() = Playback.demoPosition ?: Playback.player.currentPosition

    fun seek(to: Float) {
        val ms = (to * duration.longValue).toLong()
        Playback.player.seekTo(ms)
        steady.set(ms.toFloat()); position.longValue = ms; jump = 0f
    }

    private fun follow(dt: Float, playing: Boolean, speed: Float) {
        val before = fraction
        val leapt = steady.step(dt, real().toFloat(), speed, playing && Playback.demoPosition == null, Playback.jumps)
        position.longValue = steady.ms.toLong()
        if (!leapt) return
        val gap = before - raw()
        jump = if (ready && abs(gap) > 0.05f) gap else 0f // ползунок доезжает, а не прыгает
        ready = true
    }

    suspend fun run(playing: Boolean, listedMs: Long) {
        val player = if (Playback.demoPosition == null) Playback.player else null // демо настоящий плеер не трогает
        var last = 0L
        while (true) {
            duration.longValue = player?.duration?.takeIf { it > 0 } ?: listedMs
            if (player != null) buffered.floatValue = if (duration.longValue > 0) (player.bufferedPosition.toFloat() / duration.longValue).coerceIn(0f, 1f) else 0f
            if (!playing && jump == 0f && beat < 0.01f && bass < 0.01f) {
                follow(0f, false, 1f)
                if (jump == 0f) delay(120)
                last = 0L
                continue
            }
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e6f).coerceIn(0f, 60f)
                last = now
                step(dt, playing, player?.playbackParameters?.speed ?: 1f)
            }
        }
    }

    private fun step(dt: Float, playing: Boolean, speed: Float) {
        follow(dt, playing, speed)
        jump *= exp(-dt / 70f)
        if (abs(jump) < 0.001f) jump = 0f
        val level = if (playing) Rhythm.now() else 0f
        fun ease(from: Float, target: Float, ms: Float) = from + (target - from) * (1 - exp(-dt / ms))
        if (level - usual > 0.2f) beat = maxOf(beat, level)
        beat *= exp(-dt / 220f)
        usual = ease(usual, level, 260f)
        bass = ease(bass, level, if (level > bass) 40f else 220f)
        if (playing) { seconds += dt / 1000f; turn += dt / 1000f * (0.16f + 0.25f * bass + 0.5f * beat) }
        frame.intValue++
        since += dt
        if (since >= 30f) { since = 0f; slow.intValue++ }
    }
}

@Composable
internal fun rememberClock(state: PlayerState): PlayClock {
    val clock = remember { PlayClock() }
    val listed = (state.track?.durationSec ?: 0) * 1000L
    LaunchedEffect(state.playing, listed) { clock.run(state.playing, listed) }
    return clock
}

// ---------- Фон ----------

/** Четыре пятна света цветов обложки. Живые плавают по кругу и вздрагивают от баса. */
@Composable
internal fun Glow(c: PlayerColors, clock: PlayClock, live: Boolean, dim: () -> Float) {
    val presence = remember { Animatable(0f) }
    LaunchedEffect(Unit) { presence.animateTo(1f, tween(500)) }
    val lights = remember { arrayOfNulls<Pair<Color, android.graphics.Paint>>(4) }
    // Без дизеринга: растянутый, он виден как сетка
    fun paint(shader: android.graphics.Shader) = android.graphics.Paint().apply { isDither = false; this.shader = shader }
    fun light(i: Int, color: Color) = lights[i]?.takeIf { it.first == color }?.second ?: paint(android.graphics.RadialGradient(
        0f, 0f, 100f, floatArrayOf(1f, 0.88f, 0.6f, 0.32f, 0.12f, 0f).map { color.copy(alpha = it).toArgb() }.toIntArray(), null, android.graphics.Shader.TileMode.CLAMP,
    )).also { lights[i] = color to it }
    // Рисуется в восемь раз мельче, растягивается и обновляется 30 раз в секунду: пятнам это не видно, а видеочип почти свободен
    val shrink = 8
    Canvas(Modifier.fillMaxSize().layout { m, limits ->
        val p = m.measure(Constraints.fixed((limits.maxWidth / shrink).coerceAtLeast(1), (limits.maxHeight / shrink).coerceAtLeast(1)))
        layout(limits.maxWidth, limits.maxHeight) {
            p.placeWithLayer(0, 0) {
                scaleX = limits.maxWidth.toFloat() / p.width; scaleY = limits.maxHeight.toFloat() / p.height
                transformOrigin = TransformOrigin(0f, 0f); compositingStrategy = CompositingStrategy.Offscreen
            }
        }
    }) {
        if (live) clock.slow.intValue
        val beat = if (live) clock.beat else 0f
        val bass = if (live) clock.bass else 0f
        val turn = if (live) clock.turn else 0.6f
        val w = size.width; val h = size.height
        val strength = presence.value * (1 - 0.55f * dim())
        val back = c.background
        drawRect(back) // непрозрачный слой: бледные цвета не округляются
        val canvas = drawContext.canvas.nativeCanvas
        for (i in 0..3) {
            val a = turn * GLOW_SPIN[i] + i * PI.toFloat() / 2
            val r = w * GLOW_SIZE[i] * (1 + 0.05f * beat + 0.1f * bass)
            val alpha = (0.22f + 0.10f * c.night - 0.025f * i + 0.10f * beat + 0.08f * bass) * strength
            val paint = light(i, c.mix { it.glow[i] })
            paint.alpha = (alpha * 255).roundToInt().coerceIn(0, 240)
            val saved = canvas.save()
            canvas.translate(w * (0.5f + cos(a) * GLOW_X[i]), h * (0.42f + sin(a) * GLOW_Y[i]))
            canvas.scale(r / 100f, r / 100f)
            canvas.drawCircle(0f, 0f, 100f, paint)
            canvas.restoreToCount(saved)
        }
        canvas.drawRect(0f, h / 2, w, h, paint(android.graphics.LinearGradient(0f, h / 2, 0f, h, back.copy(alpha = 0f).toArgb(), back.copy(alpha = 0.72f).toArgb(), android.graphics.Shader.TileMode.CLAMP)))
    }
}

private val GLOW_X = floatArrayOf(0.30f, 0.34f, 0.26f, 0.38f)
private val GLOW_Y = floatArrayOf(0.26f, 0.30f, 0.22f, 0.34f)
private val GLOW_SIZE = floatArrayOf(1f, 0.94f, 0.96f, 0.86f)
private val GLOW_SPIN = floatArrayOf(1f, 0.75f, -1.25f, 0.6f)

// ---------- Значки ----------

private fun drawn(size: Float, line: Float, strokes: String, fills: String = ""): ImageVector =
    ImageVector.Builder(defaultWidth = size.dp, defaultHeight = size.dp, viewportWidth = size, viewportHeight = size).apply {
        val white = SolidColor(Color.White)
        if (strokes.isNotEmpty()) addPath(addPathNodes(strokes), stroke = white, strokeLineWidth = line, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        if (fills.isNotEmpty()) addPath(addPathNodes(fills), fill = white, stroke = white, strokeLineWidth = 1f, strokeLineJoin = StrokeJoin.Round)
    }.build()

internal object Glyphs {
    val shuffle by lazy { drawn(28f, 1.6f, "M5.9 18.6C10.6 17.4 12.2 14.6 14 12C15.5 9.9 17 9.4 19 9.4M14.8 16.3C16 17.7 17.2 18.3 19 18.3M6.1 9.4C8.4 9.9 10 10.8 11.2 12", "M19.7 7.2L22.5 9.4L19.7 11.6ZM19.7 16.1L22.5 18.3L19.7 20.5Z") }
    val repeatAll by lazy { drawn(28f, 1.6f, "M5.9 15.6C5.2 11 7.9 8.3 11.2 8.3H18M22.1 12.4C22.8 17 20.1 19.7 16.8 19.7H10", "M18.7 6.1L21.5 8.3L18.7 10.5ZM9.3 17.5L6.5 19.7L9.3 21.9Z") }
    val repeatOne by lazy { drawn(28f, 1.6f, "M5.9 15.6C5.2 11 7.9 8.3 11.2 8.3H14.2M22.8 15.2C22 18.2 19.7 19.7 16.8 19.7H10M20.6 8.2L22.8 6.9V12", "M14.8 6.1L17.6 8.3L14.8 10.5ZM9.3 17.5L6.5 19.7L9.3 21.9Z") }
    val queue by lazy { drawn(24f, 1.7f, "M4.2 6.3H15.6M4.2 12H13M4.2 17.7H11.4M19.8 6.3V16.6", "M15.3 18.4A2.6 1.8 -25 1 0 20 16.2A2.6 1.8 -25 1 0 15.3 18.4Z") }
    val down by lazy { drawn(24f, 2f, "M5.6 9.2L12 15.6L18.4 9.2") }
    val more by lazy { drawn(24f, 0f, "", "M10.5 6A1.5 1.5 0 1 0 13.5 6A1.5 1.5 0 1 0 10.5 6ZM10.5 12A1.5 1.5 0 1 0 13.5 12A1.5 1.5 0 1 0 10.5 12ZM10.5 18A1.5 1.5 0 1 0 13.5 18A1.5 1.5 0 1 0 10.5 18Z") }
    val order by lazy { drawn(24f, 1.7f, "M4.2 7H11M4.2 12H11M4.2 17H11M17.5 6V18M14 14.6L17.5 18L21 14.6") }
}

internal fun DrawScope.icon(painter: Painter, side: Float, color: Color, center: Offset = this.center) =
    translate(center.x - side / 2, center.y - side / 2) { with(painter) { draw(Size(side, side), colorFilter = ColorFilter.tint(color)) } }

// ---------- Надписи ----------

@Composable
internal fun plain(size: Int, weight: Int, align: TextAlign = TextAlign.Start): TextStyle =
    MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp, lineHeight = TextUnit.Unspecified, fontWeight = FontWeight(weight), letterSpacing = 0.sp, textAlign = align)

@Composable
internal fun Line(text: String, style: TextStyle, modifier: Modifier = Modifier, color: () -> Color) =
    BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = 1, color = { color() })

// ---------- Кнопки ----------

/** Круглая кнопка без фона: при нажатии круг становится скруглённым квадратом. Включённая красится, под ней точка. */
@Composable
internal fun Key(
    image: ImageVector, label: String, c: PlayerColors, modifier: Modifier = Modifier, side: Dp = 40.dp, glyph: Dp = 24.dp, corner: Dp = 12.dp,
    on: Boolean = false, dot: Boolean = false, onLong: (() -> Unit)? = null, tint: ((PlayerColors) -> Color)? = null, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = glide(if (pressed) 1f else 0f, quick(), "press")
    val chosen = glide(if (on) 1f else 0f, fading(), "chosen")
    val painter = rememberVectorPainter(image)
    Box(modifier.size(side).combinedClickable(source, null, role = Role.Button, onLongClick = onLong, onClick = onClick).semantics { contentDescription = label }.drawBehind {
        val color = tint?.invoke(c) ?: lerp(c.icon, c.accent, chosen.value)
        val p = press.value
        if (p > 0.01f) {
            val r = lerp(size.minDimension / 2, corner.toPx(), p.coerceIn(0f, 1f))
            drawRoundRect(color, cornerRadius = CornerRadius(r), alpha = 0.12f * p.coerceIn(0f, 1f))
        }
        icon(painter, glyph.toPx(), color)
        if (dot && chosen.value > 0.01f) drawCircle(c.accent, 2.dp.toPx() * (0.5f + 0.5f * chosen.value), center + Offset(0f, 15.dp.toPx()), chosen.value)
    })
}

/** Половинка сдвоенной кнопки «текст | очередь». Выбранная становится пилюлей, нажатая раздаётся вширь. */
@Composable
internal fun Segment(image: ImageVector, label: String, c: PlayerColors, on: Boolean, left: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = glide(if (pressed) 1f else 0f, quick(), "press")
    val shape = glide(if (on) 1f else 0f, quick(), "shape")
    val chosen = glide(if (on) 1f else 0f, fading(), "chosen")
    val painter = rememberVectorPainter(image)
    val path = remember { Path() }
    Box(Modifier.layout { m, _ ->
        val w = (64.dp.toPx() + 8.dp.toPx() * press.value.coerceAtLeast(0f)).roundToInt()
        val p = m.measure(Constraints.fixed(w, 48.dp.roundToPx()))
        layout(p.width, p.height) { p.place(0, 0) }
    }.combinedClickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }.drawBehind {
        val full = CornerRadius(size.height / 2)
        val inner = CornerRadius(lerp(8.dp.toPx(), size.height / 2, shape.value).coerceIn(0f, size.height / 2))
        path.rewind()
        path.addRoundRect(if (left) RoundRect(0f, 0f, size.width, size.height, full, inner, inner, full) else RoundRect(0f, 0f, size.width, size.height, inner, full, full, inner))
        drawPath(path, lerp(c.container, c.accent, chosen.value))
        val content = lerp(c.icon, c.onAccent, chosen.value)
        if (press.value > 0.01f) drawPath(path, content, alpha = (0.12f * press.value).coerceIn(0f, 0.12f))
        icon(painter, 24.dp.toPx(), content)
    })
}

/** Скорость в обводке: нажатие меняет по кругу, удержание открывает список. */
@Composable
internal fun SpeedKey(speed: Float, c: PlayerColors, onLong: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = glide(if (pressed) 1f else 0f, quick(), "press")
    val chosen = glide(if (abs(speed - 1f) > 0.05f) 1f else 0f, fading(), "chosen")
    Box(Modifier.size(64.dp, 48.dp).combinedClickable(source, null, role = Role.Button, onLongClick = onLong, onClick = onClick).semantics { contentDescription = "Скорость ${speedText(speed)}" }.drawBehind {
        val h = 36.dp.toPx(); val line = 1.5.dp.toPx()
        val r = lerp(h / 2, 12.dp.toPx(), press.value).coerceIn(0f, h / 2)
        val at = Offset(line / 2, (size.height - h + line) / 2)
        val box = Size(size.width - line, h - line)
        if (press.value > 0.01f) drawRoundRect(c.icon, at, box, CornerRadius(r), alpha = (0.12f * press.value).coerceIn(0f, 0.12f))
        drawRoundRect(lerp(c.second.copy(alpha = 0.5f), c.accent, chosen.value), at, box, CornerRadius(r), Stroke(line))
    }, Alignment.Center) { Line(speedText(speed), plain(16, 600)) { lerp(c.icon, c.accent, chosen.value) } }
}

internal fun speedText(v: Float) = "%.2f".format(java.util.Locale.US, v).trimEnd('0').trimEnd('.') + "x"

/** Назад, играть, дальше. Нажатая раздаётся и теснит соседей, удержание перематывает. */
@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun Transport(state: PlayerState, c: PlayerColors, onSkip: (Int) -> Unit, onRate: (Float) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableIntStateOf(-1) }
    val side = 56f
    val play = if (state.active) 96f else 72f
    val grow = 0.15f
    val widths = when (pressed) {
        1 -> listOf(side - play * grow / 2, play * (1 + grow), side - play * grow / 2)
        0 -> listOf(side * (1 + grow), play - side * grow, side)
        2 -> listOf(side, play - side * grow, side * (1 + grow))
        else -> listOf(side, play, side)
    }
    val corners = listOf(if (pressed == 0) 12f else side / 2, if (pressed == 1) 16f else if (state.active) 24f else 36f, if (pressed == 2) 12f else side / 2)
    val w = List(3) { glide(widths[it], quick(), "width") }
    val r = List(3) { glide(corners[it], quick(), "corner") }
    val slides = remember { List(2) { Animatable(1f) } }
    val pause = glide(if (state.active) 1f else 0f, spring(0.8f, 700f), "pause")
    val skip by rememberUpdatedState(onSkip)
    val rate by rememberUpdatedState(onRate)

    fun act(i: Int) {
        if (i == 1) { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); Playback.toggle(); return }
        scope.launch { slides[i / 2].snapTo(0f); slides[i / 2].animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
        skip(if (i == 0) -1 else 1)
    }

    @Composable
    fun Part(i: Int, height: Float, label: String, content: @Composable () -> Unit = {}, draw: DrawScope.() -> Unit) = Box(
        Modifier.layout { m, _ ->
            val p = m.measure(Constraints.fixed(w[i].value.dp.roundToPx().coerceAtLeast(1), height.dp.roundToPx()))
            layout(p.width, p.height) { p.place(0, 0) }
        }.semantics { contentDescription = label; role = Role.Button; onClick { act(i); true } }
            .pointerInput(i) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = i
                    var left = false // палец ушёл с кнопки
                    val up = if (i == 1) waitForUpOrCancellation() else withTimeoutOrNull(300L) { waitForUpOrCancellation().also { left = it == null } }
                    if (up != null) { up.consume(); pressed = -1; act(i) }
                    else if (i != 1 && !left) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val job: Job = scope.launch { try { Playback.rewind(if (i == 0) -1 else 1) { rate(if (i == 0) -it else it) } } finally { rate(0f) } }
                        do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                        job.cancel()
                    }
                    pressed = -1
                }
            }.drawBehind {
                drawRoundRect(if (i == 1) c.accent else c.tonal, cornerRadius = CornerRadius(minOf(r[i].value.dp.toPx(), size.minDimension / 2)))
                draw()
            }, Alignment.Center,
    ) { content() }

    val path = remember { Path() }
    Row(modifier, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Part(0, side, "Назад") { skipIcon(path, c.onTonal, slides[0].value, back = true) }
        Part(1, 72f, if (state.active) "Пауза" else "Играть", content = {
            if (state.buffering) LoadingIndicator(Modifier.size(48.dp), color = c.onAccent)
        }) { if (!state.buffering) playIcon(path, c.onAccent, pause.value) }
        Part(2, side, "Дальше") { skipIcon(path, c.onTonal, slides[1].value, back = false) }
    }
}

/** Треугольник с чертой. После нажатия треугольник улетает за черту, а с другой стороны въезжает новый. */
private fun DrawScope.skipIcon(path: Path, color: Color, slide: Float, back: Boolean) {
    val u = 20.dp.toPx() / 20f
    val round = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    withTransform({ translate(center.x - 10 * u, center.y - 10 * u); if (back) scale(-1f, 1f, Offset(10 * u, 10 * u)) }) {
        clipRect(1.2f * u, 0f, 14.4f * u, 20 * u) {
            for (shift in if (slide >= 1f) listOf(0f) else listOf(slide * 14, slide * 14 - 14)) {
                path.rewind()
                path.moveTo((3.4f + shift) * u, 4.4f * u); path.lineTo((12.2f + shift) * u, 10 * u); path.lineTo((3.4f + shift) * u, 15.6f * u); path.close()
                drawPath(path, color); drawPath(path, color, style = round)
            }
        }
        val kick = sin(slide * PI.toFloat()) * 1.4f
        drawLine(color, Offset((16.4f + kick) * u, 4.4f * u), Offset((16.4f + kick) * u, 15.6f * u), 2.6f * u, StrokeCap.Round)
    }
}

/** Две половинки: на паузе складываются в треугольник, при игре расходятся в столбики. */
private fun DrawScope.playIcon(path: Path, color: Color, pause: Float) {
    val u = 28.dp.toPx() / 28f
    fun mix(a: Float, b: Float) = lerp(a, b, pause)
    translate(center.x - 14 * u, center.y - 14 * u) {
        path.rewind()
        path.moveTo(mix(9.2f, 7.2f) * u, mix(5.6f, 5.8f) * u); path.lineTo(mix(15.6f, 10.4f) * u, mix(9.7f, 5.8f) * u)
        path.lineTo(mix(15.6f, 10.4f) * u, mix(18.3f, 22.2f) * u); path.lineTo(mix(9.2f, 7.2f) * u, mix(22.4f, 22.2f) * u); path.close()
        path.moveTo(mix(15.4f, 17.6f) * u, mix(9.6f, 5.8f) * u); path.lineTo(mix(22.2f, 20.8f) * u, mix(14f, 5.8f) * u)
        path.lineTo(mix(22.2f, 20.8f) * u, mix(14f, 22.2f) * u); path.lineTo(mix(15.4f, 17.6f) * u, mix(18.4f, 22.2f) * u); path.close()
        drawPath(path, color); drawPath(path, color, style = Stroke(2.2f * u, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

// ---------- Перемотка ----------

/** Волна до ручки, прямая после. На паузе и под пальцем волна распрямляется, над ручкой всплывает время. */
@Composable
internal fun SeekBar(clock: PlayClock, playing: Boolean, c: PlayerColors, modifier: Modifier = Modifier) {
    var held by remember { mutableStateOf(false) }
    val finger = remember { mutableFloatStateOf(0f) }
    val wave = glide(if (playing && !held) 1f else 0f, spring(1f, 260f), "wave")
    val handle = glide(if (held) 2f else 4f, quick(), "handle")
    val bubble = glide(if (held) 1f else 0f, quick(), "bubble")
    val path = remember { Path() }
    val measurer = rememberTextMeasurer()
    val style = plain(13, 600)
    Canvas(modifier.fillMaxWidth().height(68.dp).semantics { contentDescription = "Перемотка" }.pointerInput(Unit) {
        fun at(x: Float) = ((x - 2.dp.toPx()) / (size.width - 4.dp.toPx())).coerceIn(0f, 1f)
        awaitEachGesture {
            val down = awaitFirstDown()
            if (abs(down.position.y - (size.height - 16.dp.toPx())) > 24.dp.toPx()) return@awaitEachGesture
            down.consume()
            finger.floatValue = at(down.position.x)
            held = true
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                finger.floatValue = at(change.position.x)
                change.consume()
                if (!change.pressed) { clock.seek(finger.floatValue); break }
            }
            held = false
        }
    }) {
        clock.frame.intValue
        val y = size.height - 16.dp.toPx()
        val from = 2.dp.toPx(); val to = size.width - from
        val line = 4.dp.toPx()
        val share = if (held) finger.floatValue else clock.fraction
        val x = lerp(from, to, share)
        val gap = handle.value.dp.toPx() / 2 + 4.dp.toPx()
        val rest = x + gap
        if (rest < to) {
            val loaded = lerp(from, to, maxOf(clock.buffered.floatValue, share))
            drawLine(c.track, Offset(rest, y), Offset(to, y), line, StrokeCap.Round)
            if (loaded > rest) drawLine(c.buffer, Offset(rest, y), Offset(loaded, y), line, StrokeCap.Round)
        }
        val end = x - gap
        val color = c.accent
        if (end > from) {
            // У краёв волна сходит на нет
            val height = 3.dp.toPx() * wave.value * (minOf(share, 1 - share) / 0.1f).coerceIn(0f, 1f)
            if (height < 0.25f) drawLine(color, Offset(from, y), Offset(end, y), line, StrokeCap.Round)
            else {
                val k = 2 * PI.toFloat() / 40.dp.toPx()
                val phase = (clock.seconds * 24f / 40f % 1f) * 2 * PI.toFloat()
                val step = 1.5.dp.toPx()
                path.rewind()
                path.moveTo(from, y + height * sin(from * k + phase))
                var i = from + step
                while (i < end) { path.lineTo(i, y + height * sin(i * k + phase)); i += step }
                path.lineTo(end, y + height * sin(end * k + phase))
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        val thick = handle.value.dp.toPx(); val tall = 18.dp.toPx()
        drawRoundRect(color, Offset(x - thick / 2, y - tall / 2), Size(thick, tall), CornerRadius(thick / 2))
        val b = bubble.value.coerceIn(0f, 1f)
        if (b > 0.01f) {
            val label = measurer.measure(time((share * clock.duration.longValue).toLong()), style)
            val w = label.size.width + 20.dp.toPx(); val h = 26.dp.toPx()
            val left = (x - w / 2).coerceIn(-4.dp.toPx(), size.width - w + 4.dp.toPx()); val top = y - 41.dp.toPx()
            scale(0.6f + 0.4f * bubble.value, Offset(left + w / 2, top + h)) {
                drawRoundRect(c.text, Offset(left, top), Size(w, h), CornerRadius(h / 2), alpha = 0.94f * b)
                drawText(label, c.background, Offset(left + (w - label.size.width) / 2, top + (h - label.size.height) / 2), b)
            }
        }
    }
}
