package icu.xperia.music.ui

import android.graphics.Path
import android.os.Build
import android.view.RoundedCorner
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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

/** Где и какого размера экран прямо сейчас. */
private class Pose(val left: Float = 0f, val top: Float = 0f, val scale: Float = 1f, val corner: Float = 0f, val alpha: Float = 1f)

/**
 * Экран поверх других и его движение. Их два вида.
 * Сдвиг: экран едет вбок за пальцем или сам, предыдущий выезжает из-под него медленнее.
 * Карточка (системный жест от края): экран сжимается и ходит за пальцем вверх и вниз, рядом видна карточка предыдущего.
 * Размеры и кривые карточки такие же, как у перехода между экранами в самом Android.
 */
class Route(start: Float) {
    val shown = Animatable(start) // 1: стоит на месте, 0: уехал за правый край
    var lean by mutableFloatStateOf(0f) // куда увели палец по вертикали: -1..1
    var held by mutableStateOf(false) // экран превращён в карточку
    var swiping = false
    var leaving by mutableStateOf(false)
    private val grip = Animatable(0f)
    private val gone = Animatable(0f) // палец отпустили, карточка уходит
    private var dim by mutableFloatStateOf(1f)
    private var fromLeft = true
    private var startY = 0f
    private var y by mutableFloatStateOf(0f)

    /** Закрывает собой всё, что ниже. */
    val still get() = !held && shown.value >= 1f
    val free get() = !leaving && !swiping && !held && shown.value > 0.98f

    suspend fun hold(e: BackEventCompat) {
        grip.snapTo(0f); gone.snapTo(0f); shown.snapTo(1f)
        dim = 1f; fromLeft = e.swipeEdge != BackEventCompat.EDGE_RIGHT; startY = e.touchY; y = e.touchY; held = true
    }

    suspend fun move(e: BackEventCompat) { y = e.touchY; grip.snapTo(e.progress.coerceIn(0f, 1f)) }

    val pulled get() = grip.value > 0f

    /** Передумали: карточка снова становится экраном. */
    suspend fun release() {
        val from = grip.value
        if (from > 0f) grip.animateTo(0f, tween((220 * from).toInt().coerceAtLeast(120), easing = Settle)) { dim = value / from }
        held = false
    }

    suspend fun commit() = gone.animateTo(1f, tween(375, easing = LinearEasing))

    private fun drift(d: Density, height: Float, scale: Float): Float {
        val way = (y - startY).takeUnless { it.isNaN() } ?: return 0f
        val far = 1 - (abs(way) / (height / 2)).coerceAtMost(1f)
        return sign(way) * (1 - far * far) * ((height - height * scale) / 2 - 8 * d.density).coerceAtLeast(0f)
    }

    private fun front(d: Density, w: Float, h: Float, corner: Float): Pose {
        if (!held) {
            val p = 1 - shown.value
            if (p == 0f) return Pose()
            val s = mix(1f, 0.85f, p)
            return Pose(p * w + w * (1 - s) / 2, h * (1 - s) / 2 + lean * (h * (1 - s) / 2 - 8 * d.density).coerceAtLeast(0f), s, corner)
        }
        val g = Pull.transform(grip.value)
        val s = mix(1f, 0.85f, g)
        val left = (if (fromLeft) w * 0.15f - 8 * d.density else w * 0.075f) * g
        val top = h * (1 - s) / 2 + drift(d, h, s)
        val round = maxOf(corner, 40 * d.density)
        val t = gone.value
        if (t == 0f) return Pose(left, top, s, mix(corner, round, g))
        val q = Leave.transform(t)
        return Pose(mix(left, left + 96 * d.density, q), mix(top, 0f, q), mix(s, 1f, q), mix(round, corner, q), (1 - t * 5).coerceAtLeast(0f))
    }

    private fun behind(d: Density, w: Float, h: Float, corner: Float): Pose {
        if (!held) return if (shown.value <= 0f) Pose() else Pose(-0.35f * w * shown.value, 0f, 1f, corner)
        val g = Pull.transform(grip.value)
        val first = ((h - 2 * corner) / h).coerceIn(0.85f, 0.95f)
        val s = first * mix(1f, 0.85f, g)
        val left = w * (1 - s) / 2 - maxOf(w * first * 0.15f, 96 * d.density)
        val top = h * (1 - s) / 2 + drift(d, h, mix(1f, 0.85f, g))
        val round = maxOf(corner, 40 * d.density)
        val t = gone.value
        if (t == 0f) return Pose(left, top, s, mix(corner, round, g))
        val q = Leave.transform(t)
        return Pose(mix(left, 0f, q), mix(top, 0f, q), mix(s, 1f, q), mix(round, corner, q))
    }

    /** Затемнение предыдущего экрана. */
    fun shade(dark: Boolean): Float = (if (dark) 0.8f else 0.2f) * (if (held) dim * (1 - gone.value) else shown.value.coerceIn(0f, 0.8f))

    fun GraphicsLayerScope.placeFront(corner: Float) = put(front(this, size.width, size.height, corner))
    fun GraphicsLayerScope.placeBehind(corner: Float) = put(behind(this, size.width, size.height, corner))

    private fun GraphicsLayerScope.put(p: Pose) {
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = p.left; translationY = p.top
        scaleX = p.scale; scaleY = p.scale; alpha = p.alpha
        shape = RoundedCornerShape(CornerSize(p.corner / p.scale))
        clip = p.corner > 0f
    }

    companion object {
        /** Жёсткость, с которой экраны выезжают и возвращаются. */
        val glide = spring(Spring.DampingRatioNoBouncy, 900f, 0.0005f)
        private val Pull = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
        private val Settle = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
        private val Leave = PathInterpolator(Path().apply {
            moveTo(0f, 0f)
            cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
            cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
        }).let { p -> Easing { p.getInterpolation(it) } }
        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    }
}

/** Экраны, лежащие стопкой на этом месте, снизу вверх. */
val LocalRoutes = staticCompositionLocalOf<SnapshotStateList<Route>> { error("Нет стопки экранов") }

/** Скругление углов самого телефона: движущийся экран повторяет его. */
@Composable
private fun screenCorner(): Float {
    val view = LocalView.current
    return remember(view) { if (Build.VERSION.SDK_INT >= 31) view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f else 0f }
}

/** Экран под другими: двигается вместе с тем, который его закрывает, а закрытый целиком не рисуется и не читается вслух. */
@Composable
fun Modifier.under(over: () -> Route?): Modifier {
    val corner = screenCorner()
    val now by rememberUpdatedState(over)
    val hidden by remember { derivedStateOf { now()?.still == true } }
    return drawWithContent { if (now()?.still != true) drawContent() }
        .graphicsLayer { now()?.run { placeBehind(corner) } }
        .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier)
}

/**
 * Экран поверх остальных. Уводится системным жестом «назад» или пальцем вправо с любого места, где нет своей прокрутки вбок.
 * Сам решает, когда его можно убрать. swipe: можно ли сейчас увести его пальцем не от края.
 */
@Composable
fun Layer(onClosed: () -> Unit, swipe: () -> Boolean = { true }, content: @Composable (close: () -> Unit) -> Unit) {
    var entered by rememberSaveable { mutableStateOf(false) }
    val route = remember { Route(if (entered) 1f else 0f) }
    val routes = LocalRoutes.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val closed by rememberUpdatedState(onClosed)
    val canSwipe by rememberUpdatedState(swipe)
    val corner = screenCorner()
    val back = MaterialTheme.colorScheme.background
    val dark = back.luminance() < 0.5f
    fun leave(speed: Float = 0f) {
        if (route.leaving) return
        route.leaving = true
        scope.launch { route.shown.animateTo(0f, Route.glide, speed); closed() }
    }
    val close: () -> Unit = remember { { leave() } }
    DisposableEffect(route) { routes += route; onDispose { routes -= route } }
    LaunchedEffect(Unit) { entered = true; route.shown.animateTo(1f, Route.glide) }
    PredictiveBackHandler(!route.leaving) { events ->
        var mine = false
        try {
            events.collect { e ->
                if (!mine) {
                    if (!route.free) return@collect
                    mine = true
                    focus.clearFocus()
                    route.hold(e)
                }
                route.move(e)
            }
        } catch (e: CancellationException) {
            if (mine) scope.launch { route.release() }
            throw e
        }
        if (mine && route.pulled) {
            route.leaving = true
            scope.launch { route.commit(); closed() }
        } else { // кнопка «назад»: жеста не было
            route.held = false
            leave()
        }
    }
    val over: () -> Route? = remember { { routes.indexOf(route).let { if (it < 0) null else routes.getOrNull(it + 1) } } }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val next = over()
            if (!route.still) drawRect(Color.Black, alpha = route.shade(dark))
            else if (next != null && !next.still) drawRect(back) // пока этот экран сам стал карточкой, нижние не просвечивают
        }.pointerInput(route) { swipeAway(route, scope, { canSwipe() }, { focus.clearFocus() }) { leave(it) } },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { route.run { placeFront(corner) } }.under(over).background(back)
                .pointerInput(Unit) { detectTapGestures {} }, // нажатия не проходят вниз
        ) { content(close) }
    }
}

/** Палец ведёт экран вправо. Кто внутри уже забрал движение себе (ползунок, список вбок), тому не мешаем. */
private suspend fun PointerInputScope.swipeAway(route: Route, scope: CoroutineScope, allowed: () -> Boolean, onStart: () -> Unit, onLeave: (Float) -> Unit) {
    val speed = VelocityTracker()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!route.free || !allowed()) return@awaitEachGesture
        speed.resetTracking()
        speed.addPointerInputChange(down)
        var from = down.position
        var taken = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            if (change == null) { if (taken) { route.swiping = false; scope.launch { route.shown.animateTo(1f, Route.glide) } }; return@awaitEachGesture }
            speed.addPointerInputChange(change)
            val way = change.position - from
            if (!taken) {
                if (!change.pressed || change.isConsumed || !route.free || abs(way.y) > viewConfiguration.touchSlop && way.x <= abs(way.y) * 3) return@awaitEachGesture
                if (way.x < 10.dp.toPx() || way.x <= abs(way.y) * 3) continue
                taken = true
                route.swiping = true
                route.lean = 0f
                from = change.position
                onStart()
                change.consume()
                continue
            }
            change.consume()
            if (change.pressed) {
                route.lean = (way.y / (size.height / 2f)).coerceIn(-1f, 1f)
                val to = 1 - way.x.coerceIn(0f, size.width.toFloat()) / size.width
                scope.launch { if (route.swiping) route.shown.snapTo(to) }
                continue
            }
            route.swiping = false
            val v = speed.calculateVelocity()
            val push = -v.x / size.width
            // Хватает четверти экрана или резкого движения
            if (way.x >= size.width / 4f || v.x >= 320.dp.toPx() && v.x >= abs(v.y)) onLeave(push)
            else scope.launch { route.shown.animateTo(1f, Route.glide, push) }
            return@awaitEachGesture
        }
    }
}

/** Плеер: выезжает снизу, а от жеста «назад» немного съезжает вниз и сворачивается. */
@Composable
fun Sheet(onStill: (Boolean) -> Unit, onClosed: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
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
    Box(Modifier.fillMaxSize().drawBehind { if (shown.value < 1f || g.progress.value > 0f || PlayerSheet.pull.value > 0f) drawRect(Color.Black, alpha = (0.45f * shown.value * (1 - g.progress.value)).coerceIn(0f, 1f)) }) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = g.progress.value
                val away = 1 - shown.value
                translationY = (away + p * 0.15f) * size.height
                shape = RoundedCornerShape(28.dp * maxOf(p * 6, away * 6).coerceIn(0f, 1f))
                clip = p > 0 || away > 0
            }.pointerInput(Unit) { detectTapGestures {} }, // нажатия не проходят вниз
        ) { content(close) }
    }
}
