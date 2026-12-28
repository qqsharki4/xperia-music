package icu.xperia.music.ui

import androidx.compose.animation.core.updateTransition
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Фон плеера, при смене вида старый растворяется в новом. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun Backdrop(c: PlayerColors, clock: PlayClock, track: Track?, artwork: ByteArray?, dim: () -> Float) {
    val change = updateTransition(Back.entries.getOrElse(Look.back) { Back.Live }, label = "backdrop")
    change.Crossfade(Modifier.fillMaxSize().drawBehind { if (change.isRunning) drawRect(c.background) }, tween(500)) { Backdrop(it, c, clock, track, artwork, dim = dim) }
}

/** Фон плеера. dim: насколько его приглушить под текстом и очередью (0..1). */
@Composable
internal fun Backdrop(kind: Back, c: PlayerColors, clock: PlayClock, track: Track?, artwork: ByteArray?, step: Dp = 22.dp, dim: () -> Float) {
    when (kind) {
        Back.Live -> Glow(c, clock, true, dim)
        Back.Smooth -> Glow(c, clock, false, dim)
        Back.Dots -> Dots(c, clock, step, dim)
        Back.Cover -> Blurred(c, track, artwork, dim)
        Back.Plain -> Canvas(Modifier.fillMaxSize()) { drawRect(c.background) }
    }
}

private const val LEVELS = 8

/** Сетка точек: по ней идут волны, а на басах точки растут. */
@Composable
private fun Dots(c: PlayerColors, clock: PlayClock, step: Dp, dim: () -> Float) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    // Точки разложены по размерам и рисуются восемью вызовами вместо тысячи
    val points = remember { Array(LEVELS) { FloatArray(256) } }
    val counts = remember { IntArray(LEVELS) }
    Canvas(Modifier.fillMaxSize()) {
        clock.slow.intValue
        drawRect(c.background)
        val gap = step.toPx()
        val columns = (size.width / gap).toInt() + 1; val rows = (size.height / gap).toInt() + 1
        val left = (size.width - (columns - 1) * gap) / 2; val top = (size.height - (rows - 1) * gap) / 2
        counts.fill(0)
        val time = clock.seconds
        for (row in 0 until rows) for (column in 0 until columns) {
            val far = hypot(column - columns / 2f, row - rows * 0.4f)
            val wave = 0.5f + 0.5f * sin(far * 0.55f - time * 1.6f)
            val high = (wave * (0.55f + 0.45f * clock.bass) + 0.35f * clock.beat * wave).coerceIn(0f, 1f)
            val i = (high * (LEVELS - 1)).roundToInt()
            val at = counts[i]
            if (at + 2 > points[i].size) points[i] = points[i].copyOf(points[i].size * 2)
            points[i][at] = left + column * gap; points[i][at + 1] = top + row * gap
            counts[i] = at + 2
        }
        val shown = 1 - 0.6f * dim()
        val color = c.accent.toArgb()
        for (i in 0 until LEVELS) if (counts[i] > 0) {
            val high = i / (LEVELS - 1f)
            paint.color = color
            paint.alpha = ((0.12f + 0.38f * high) * shown * 255).roundToInt()
            paint.strokeWidth = gap * (0.12f + 0.2f * high)
            drawContext.canvas.nativeCanvas.drawPoints(points[i], 0, counts[i], paint)
        }
    }
}

/** Сама обложка, сильно размытая. */
@Composable
private fun Blurred(c: PlayerColors, track: Track?, artwork: ByteArray?, dim: () -> Float) {
    val cover = if (track == null) null else rememberCover(track, artwork)
    val image by produceState<ImageBitmap?>(null, cover) { value = cover?.let { withContext(Dispatchers.Default) { soften(it) } } ?: value }
    Crossfade(image, Modifier.fillMaxSize().clipToBounds().drawBehind { drawRect(c.background) }, tween(600), label = "blurred") { now ->
        Canvas(Modifier.fillMaxSize()) {
            if (now != null) {
                // Края размытой картинки бледнее середины, поэтому она чуть больше экрана
                val side = (maxOf(size.width, size.height) * 1.1f).roundToInt()
                drawImage(now, dstOffset = IntOffset(((size.width - side) / 2).roundToInt(), ((size.height - side) / 2).roundToInt()), dstSize = IntSize(side, side), filterQuality = FilterQuality.High)
            }
            // Подложка, на которой читаются надписи
            drawRect(c.background, alpha = (0.62f - 0.07f * c.night + 0.22f * dim()).coerceIn(0f, 1f))
        }
    }
}

/** Уменьшает и трижды усредняет соседей: выходит почти настоящее размытие, и работает на любом Android. */
private fun soften(image: ImageBitmap): ImageBitmap {
    val side = 48; val reach = 5
    val small = Bitmap.createScaledBitmap(image.asAndroidBitmap(), side, side, true)
    var from = IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
    repeat(3) {
        for (along in 0..1) {
            val to = IntArray(side * side)
            for (y in 0 until side) for (x in 0 until side) {
                var r = 0; var g = 0; var b = 0
                for (d in -reach..reach) {
                    val color = if (along == 0) from[y * side + (x + d).coerceIn(0, side - 1)] else from[(y + d).coerceIn(0, side - 1) * side + x]
                    r += color shr 16 and 255; g += color shr 8 and 255; b += color and 255
                }
                val n = reach * 2 + 1
                to[y * side + x] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
            }
            from = to
        }
    }
    return Bitmap.createBitmap(from, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}
