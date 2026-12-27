package icu.xperia.music.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Плеер поверх приложения. Пока он закрывает экран целиком, всё под ним не рисуется. */
object PlayerSheet {
    val pull = Animatable(0f)
    var still by mutableStateOf(false)
    val covers get() = still && pull.value == 0f
}

/** Насколько палец утянул экран жестом «назад» (0..1) и с какого края. */
class BackGesture {
    val progress = Animatable(0f)
    var fromLeft by mutableStateOf(true)
}

/** Жест «назад» с предпросмотром. settle: после выполнения вернуть содержимое на место (экран остаётся, меняется начинка). */
@Composable
fun rememberBack(enabled: Boolean, settle: Boolean = true, onBack: () -> Unit): BackGesture {
    val g = remember { BackGesture() }
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { e ->
                g.fromLeft = e.swipeEdge == BackEventCompat.EDGE_LEFT
                g.progress.snapTo(e.progress)
            }
        } catch (e: CancellationException) {
            scope.launch { g.progress.animateTo(0f, spring(visibilityThreshold = FINE)) } // передумал и вернул палец
            throw e
        }
        action()
        if (settle) scope.launch { g.progress.animateTo(0f, spring(visibilityThreshold = FINE)) }
    }
    return g
}

/** Содержимое слегка сжимается вслед за пальцем. */
fun Modifier.follow(g: BackGesture): Modifier = graphicsLayer {
    val p = g.progress.value
    scaleX = 1 - 0.08f * p
    scaleY = 1 - 0.08f * p
    translationX = (if (g.fromLeft) 1 else -1) * p * 12.dp.toPx()
    alpha = 1 - 0.35f * p
}

/** Экран поверх остальных: въезжает, тянется за жестом «назад» и уезжает. Сам решает, когда его можно убрать. */
@Composable
fun Layer(vertical: Boolean = false, onStill: (Boolean) -> Unit = {}, onClosed: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    var entered by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (entered) 1f else 0f) }
    var leaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val closed by rememberUpdatedState(onClosed)
    val close: () -> Unit = remember {
        {
            if (!leaving) {
                leaving = true
                scope.launch { shown.animateTo(0f, tween(220, easing = FastOutLinearInEasing)); closed() }
            }
        }
    }
    LaunchedEffect(Unit) {
        entered = true
        shown.animateTo(1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, FINE))
    }
    val g = rememberBack(!leaving, settle = false, onBack = close)
    LaunchedEffect(Unit) { snapshotFlow { shown.value >= 1f && g.progress.value == 0f }.collect { onStill(it) } }
    DisposableEffect(Unit) { onDispose { onStill(false) } }
    Box(Modifier.fillMaxSize().drawBehind { if (shown.value < 1f || g.progress.value > 0f || vertical && PlayerSheet.pull.value > 0f) drawRect(Color.Black, alpha = (0.45f * shown.value * (1 - 0.5f * g.progress.value)).coerceIn(0f, 1f)) }) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = g.progress.value
                val away = 1 - shown.value
                scaleX = 1 - 0.1f * p
                scaleY = 1 - 0.1f * p
                if (vertical) translationY = away * size.height + p * 24.dp.toPx()
                else translationX = away * size.width + (if (g.fromLeft) 1 else -1) * p * 16.dp.toPx()
                shape = RoundedCornerShape(36.dp * maxOf(p * 2, away * 4).coerceIn(0f, 1f))
                clip = p > 0 || away > 0
            }.then(if (vertical) Modifier else Modifier.background(MaterialTheme.colorScheme.background)).pointerInput(Unit) { detectTapGestures {} } // нажатия не проходят вниз
        ) { content(close) }
    }
}
