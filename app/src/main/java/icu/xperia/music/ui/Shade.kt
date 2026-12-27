package icu.xperia.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Плеер тянется вниз за любое место: обложку, кнопки, название, нижнюю панель.
 * На тексте и списке сначала идёт прокрутка, а когда она упёрлась в начало, тот же палец тянет плеер.
 */
internal class Shade(private val scope: CoroutineScope, private val pull: Animatable<Float, AnimationVector1D>) {
    /** Что под пальцем. */
    enum class Zone {
        FREE, // тянем сразу
        SHARED, // сначала прокрутка, если она там есть
        NONE, // полоса перемотки
    }

    var zone: (Offset) -> Zone = { Zone.FREE }
    var close: () -> Unit = {}
    private var y = 0f
    private var taken = false

    private fun take(by: Float) { if (!taken) { taken = true; y = pull.value }; move(by) }

    private fun move(by: Float) {
        y = (y + by).coerceAtLeast(0f)
        val to = y
        scope.launch { pull.snapTo(to) }
    }

    /** Прокрутка дошла до начала, а палец тянет дальше. */
    val scroll = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f || !shared) return Offset.Zero
            take(available.y)
            return Offset(0f, available.y)
        }
    }
    private var shared = false

    fun gesture() = Modifier.pointerInput(Unit) {
        val speed = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val place = zone(down.position)
            taken = false
            shared = place == Zone.SHARED
            speed.resetTracking()
            speed.addPointerInputChange(down)
            var lost = place == Zone.NONE // жест достался кому-то другому
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                speed.addPointerInputChange(change)
                if (taken) { move(change.positionChangeIgnoreConsumed().y); change.consume() }
                if (!change.pressed) break
                if (taken || lost) continue
                val way = change.position - down.position
                if (abs(way.x) > viewConfiguration.touchSlop || way.y < -viewConfiguration.touchSlop) { lost = true; continue }
                if (way.y < viewConfiguration.touchSlop || way.y / 3 < abs(way.x)) continue
                if (shared) {
                    // Даём прокрутке забрать жест. Если её здесь нет, тянем сами
                    val after = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                    if (after.isConsumed) { lost = true; continue }
                }
                if (!taken) take(0f)
                change.consume()
            }
            shared = false
            if (!taken) return@awaitEachGesture
            taken = false
            val v = speed.calculateVelocity().y
            // Как в Telegram: хватает 8 мм или резкого движения, а рывок вверх возвращает плеер на место
            if (v > -FLING && (y >= 50.dp.toPx() || v >= FLING)) close()
            else scope.launch { pull.animateTo(0f, moving()) }
        }
    }

    private companion object { const val FLING = 3500f }
}
