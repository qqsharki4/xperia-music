package icu.xperia.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Части окна входа. Размеры, отступы, цвета и движения те же, что на входе exteraGram с темой Monet.

/** Цвета входа. */
internal class Ink(
    val back: Color, val text: Color, val hint: Color, val gray: Color, val field: Color, val active: Color, val link: Color,
    val key: Color, val error: Color, val onFab: Color, val popup: Color, val popupIcon: Color,
)

@Composable
internal fun ink(): Ink {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    fun gray(t: Float) = lerp(c.background, c.onBackground, t)
    return Ink(
        c.background, c.onBackground, gray(if (dark) 0.74f else 0.43f), gray(if (dark) 0.63f else 0.43f),
        if (dark) gray(0.39f) else lerp(c.primary, c.background, 0.5f), c.primary, if (dark) c.primary else lerp(c.primary, c.onBackground, 0.3f),
        c.outlineVariant.copy(alpha = 0.6f), c.error, if (dark) c.onPrimary else c.primaryContainer, if (dark) c.surfaceContainerHigh else c.background, c.secondary,
    )
}

/** Размер текста в dp, как в Telegram: от системного размера шрифта не зависит, поэтому вёрстка не разъезжается. */
@Composable
internal fun words(size: Int, color: Color, bold: Boolean = false, align: TextAlign = TextAlign.Start): TextStyle = with(LocalDensity.current) {
    TextStyle(color = color, fontSize = size.dp.toSp(), lineHeight = if (size <= 15) 1.32.em else 1.25.em, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, textAlign = align, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
}

internal val EaseOutQuint = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
internal val SpeedUpSlowDown = Easing { (cos((it + 1) * PI) / 2 + 0.5).toFloat() }
private val Usual = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/** Заголовок шага. */
@Composable
internal fun Title(text: String, top: Dp = 0.dp) = Text(text, Modifier.padding(start = 32.dp, end = 32.dp, top = top).fillMaxWidth(), style = words(18, ink().text, true, TextAlign.Center))

/** Рамка поля: подпись стоит в разрыве линии, а у пустого неактивного поля опускается внутрь. */
@Composable
internal fun Frame(
    label: String, active: Boolean, up: Boolean, wrong: Boolean, modifier: Modifier = Modifier, quiet: Boolean = false,
    onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit,
) {
    val c = ink()
    val move = spring(1f, 500f, 0.001f)
    val on by animateFloatAsState(if (active) 1f else 0f, move, label = "on")
    val title by animateFloatAsState(if (up) 1f else 0f, move, label = "title")
    val bad by animateFloatAsState(if (wrong) 1f else 0f, move, label = "bad")
    val measured = rememberTextMeasurer().measure(label, words(16, c.text), maxLines = 1)
    val press = if (onClick == null) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = label, onClick = onClick)
    Row(
        modifier.fillMaxWidth().height(58.dp).then(press).drawBehind {
            val stroke = (if (quiet) 0.5.dp.toPx() else 0.5.dp.toPx() + (1.6667.dp - 0.5.dp).toPx() * on).coerceAtLeast(2f)
            val line = lerp(lerp(c.field, c.active, if (quiet) 0f else on), c.error, bad)
            val size16 = 1 - 0.25f * title
            val width = measured.size.width * size16
            val top = 6.dp.toPx() + stroke
            val from = 10.dp.toPx()
            val to = from + (width + 9.dp.toPx())
            val middle = (from + to) / 2
            clipRect(middle + (from - middle) * title, 0f, middle + (to - middle) * title, top + stroke, ClipOp.Difference) {
                drawRoundRect(line, Offset(stroke, top), Size(size.width - stroke * 2, size.height - top - stroke), CornerRadius(8.dp.toPx()), Stroke(stroke))
            }
            val high = measured.size.height * size16
            val y = (6.dp.toPx() + (size.height - 6.dp.toPx()) / 2) * (1 - title) + top * title - high / 2
            translate(16.dp.toPx() * (1 - title) + 15.dp.toPx() * title, y) {
                scale(size16, Offset.Zero) { drawText(measured, lerp(lerp(c.hint, c.active, if (quiet || !active) 0f else on), c.error, bad)) }
            }
        }.padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

/** Кнопка 32dp в углу: «назад» и «ещё». */
@Composable
internal fun Corner(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(32.dp).clickable(remember { MutableInteractionSource() }, ripple(false, 20.dp), onClick = onClick), Alignment.Center) { Icon(icon, label, Modifier.size(24.dp), ink().text) }

/** Кнопка «дальше»: стрелка превращается в галочку, пока открыт вопрос про номер, и в кружок, пока Telegram думает. */
@Composable
internal fun Fab(shown: Boolean, check: Float, busy: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = ink()
    val here by animateFloatAsState(if (shown) 1f else 0f, tween(380, easing = EaseOutQuint), label = "fab")
    val wait by animateFloatAsState(if (busy) 1f else 0f, tween(380, easing = EaseOutQuint), label = "busy")
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.6f, 600f), label = "press")
    if (here == 0f) return
    Box(
        modifier.graphicsLayer { val s = (0.4f + 0.6f * here) * press; scaleX = s; scaleY = s; alpha = here; translationY = 40.dp.toPx() * (1 - here) }
            .shadow(1.dp, RoundedCornerShape(16.dp)).background(c.active, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
            .clickable(source, ripple(), enabled = shown && !busy, onClick = onClick).size(56.dp).semantics { contentDescription = "Готово" },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1 - wait; scaleX = 0.4f + 0.6f * (1 - wait); scaleY = scaleX }) { arrow(c.onFab, check) }
        if (wait > 0f) CircularProgressIndicator(Modifier.size(20.dp).graphicsLayer { alpha = wait; scaleX = 0.4f + 0.6f * wait; scaleY = scaleX }, c.onFab, 2.dp, Color.Transparent)
    }
}

private fun DrawScope.arrow(color: Color, check: Float) {
    val from = 21.dp.toPx(); val to = size.width - from; val y = size.height / 2
    val side = sin(PI / 4).toFloat()
    fun line(x: Float, dy: Float, length: Float) = drawLine(color, Offset(x, y), Offset(x - length * side, y + dy * length * side), 2.dp.toPx(), StrokeCap.Round)
    translate(-2.dp.toPx() * check) {
        rotate(90f * check) {
            if (check < 1f) drawLine(color, Offset(from + (to - from) * check, y), Offset(to, y), 2.dp.toPx(), StrokeCap.Round)
            line(to, 1f, (9 - check).dp.toPx())
            line(to, -1f, (9 + 7 * check).dp.toPx())
        }
    }
}

/** Клавиатура с цифрами высотой 230dp. Долгое нажатие на «стереть» стирает подряд. */
@Composable
internal fun Keypad(onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    val c = ink()
    val haptic = LocalHapticFeedback.current
    val letters = listOf("", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ", "", "+")
    val erase by rememberUpdatedState(onDelete)
    val scope = rememberCoroutineScope()
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
    Column(Modifier.fillMaxWidth().height(230.dp).padding(10.dp, 10.dp), Arrangement.spacedBy(6.dp)) {
        for (row in 0..3) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (col in 0..2) {
                val i = row * 3 + col
                if (i == 9) { Spacer(Modifier.weight(1f)); continue }
                fun round(corner: Boolean) = if (corner) 24.dp else 12.dp
                val shape = RoundedCornerShape(round(i == 0), round(i == 2), round(i == 11), round(false))
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val s by animateFloatAsState(if (pressed) 0.98f else 1f, spring(0.6f, 800f), label = "key")
                val cell = Modifier.weight(1f).height(47.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(shape).background(c.key)
                if (i == 11) Box(
                    cell.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            val job = scope.launch { tick(); erase(); delay(200); while (true) { tick(); erase(); delay(50) } }
                            try { waitForUpOrCancellation() } finally { job.cancel() }
                        }
                    }.semantics { contentDescription = "Стереть"; onClick { erase(); true } }, Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Outlined.Backspace, null, Modifier.size(24.dp), c.text) }
                else {
                    val digit = if (i == 10) '0' else '1' + i
                    // Цифра стоит на четверти кнопки, буквы на 70%
                    Row(cell.clickable(source, ripple()) { tick(); onDigit(digit) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(digit.toString(), Modifier.weight(0.5f), style = words(24, c.text, align = TextAlign.Center))
                        Text(letters[i], Modifier.weight(0.4f), style = words(14, c.hint, align = TextAlign.Center), maxLines = 1, softWrap = false)
                        Spacer(Modifier.weight(0.1f))
                    }
                }
            }
        }
    }
}

/** Меню из трёх точек: вырастает из правого верхнего угла. */
@Composable
internal fun CornerMenu(open: Boolean, onClose: () -> Unit, modifier: Modifier, items: List<Triple<ImageVector, String, () -> Unit>>, under: String? = null) {
    val c = ink()
    if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    AnimatedVisibility(open, modifier, fadeIn(tween(150)) + scaleIn(tween(220, easing = EaseOutQuint), 0.5f, TransformOrigin(1f, 0f)), fadeOut(tween(120)) + scaleOut(tween(150), 0.8f, TransformOrigin(1f, 0f))) {
        Column(Modifier.padding(8.dp).shadow(6.dp, RoundedCornerShape(14.dp)).background(c.popup, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).padding(vertical = 8.dp).width(IntrinsicSize.Max)) {
            items.forEachIndexed { i, (icon, text, act) ->
                val note = under.takeIf { i == 0 }
                Row(Modifier.fillMaxWidth().widthIn(min = 196.dp).clickable { onClose(); act() }.height(if (note != null) 56.dp else 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(24.dp), c.popupIcon)
                    Column(Modifier.padding(start = 19.dp)) {
                        Text(text, style = words(16, c.text), maxLines = 1, softWrap = false)
                        if (note != null) Text(note, style = words(13, c.hint), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** Вопрос «Правильно ли указан номер?» над кнопкой. */
@Composable
internal fun Sure(number: String, shown: Float, modifier: Modifier, onEdit: () -> Unit, onYes: () -> Unit) {
    val c = ink()
    Box(modifier.graphicsLayer { alpha = shown; scaleX = 0.5f + 0.5f * shown; scaleY = scaleX }.padding(horizontal = 24.dp).fillMaxWidth().height(140.dp).background(c.back, RoundedCornerShape(12.dp)).pointerInput(Unit) { detectTapGestures {} }) {
        Text("Правильно ли указан номер?", Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp), style = words(14, c.gray), maxLines = 1)
        Text(number, Modifier.padding(start = 24.dp, top = 48.dp, end = 24.dp), style = words(18, c.text, true), maxLines = 1)
        Word("Изменить", Modifier.align(Alignment.BottomStart).padding(8.dp), onEdit)
        Word("Да", Modifier.align(Alignment.BottomEnd).padding(8.dp), onYes)
    }
}

/** Кнопка-слово. */
@Composable
internal fun Word(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Text(text, modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), style = words(16, ink().active, true), maxLines = 1, softWrap = false)

/** Окошко с заголовком, текстом и кнопками. */
@Composable
internal fun Ask(title: String, text: String, onClose: () -> Unit, content: @Composable () -> Unit = {}, buttons: @Composable RowScope.() -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
    val c = ink()
    Column(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp).fillMaxWidth().background(c.popup, RoundedCornerShape(20.dp)).padding(top = 20.dp, bottom = 10.dp)) {
        Text(title, Modifier.padding(horizontal = 24.dp), style = words(20, c.text, true))
        Text(text, Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp), style = words(16, c.text))
        content()
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp), Arrangement.End, Alignment.CenterVertically, buttons)
    }
}

/** Клеточка кода 34×42. Цифра выезжает снизу. */
@Composable
internal fun Cell(digit: Char?, focused: Boolean, wrong: Boolean) {
    val c = ink()
    val on by animateFloatAsState(if (focused) 1f else 0f, spring(1f, 400f), label = "cell")
    val bad by animateFloatAsState(if (wrong) 1f else 0f, spring(1f, 400f), label = "bad")
    val rise = remember { Animatable(1f) }
    var last by remember { mutableStateOf(digit) }
    LaunchedEffect(digit) {
        if (digit != null) { last = digit; rise.snapTo(0f); rise.animateTo(1f, tween(350, easing = { val t = it - 1; t * t * (2.5f * t + 1.5f) + 1 })) }
        else if (last != null) { rise.snapTo(1f); rise.animateTo(0f, tween(220)); last = null }
    }
    Box(
        Modifier.size(34.dp, 42.dp).drawBehind {
            val w = 1.5.dp.toPx()
            drawRoundRect(lerp(lerp(c.field, c.active, on), c.error, bad), Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), CornerRadius(4.dp.toPx()), Stroke(w))
        }.clip(RoundedCornerShape(4.dp)), Alignment.Center,
    ) {
        Text(last?.toString().orEmpty(), Modifier.graphicsLayer {
            if (digit != null) translationY = 42.dp.toPx() * (1 - rise.value)
            else { alpha = rise.value; scaleX = 0.5f + 0.5f * rise.value; scaleY = scaleX }
        }, style = words(20, c.text, true))
    }
}

/** Картинки над заголовком. Свои рисунки: анимации Telegram ему и принадлежат. */
internal enum class Picture { LAPTOP, SMS, LOCK, MAIL }

@Composable
internal fun Drawn(kind: Picture, size: Dp, modifier: Modifier = Modifier) {
    val c = ink()
    val colors = MaterialTheme.colorScheme
    val pop = remember { Animatable(0f) }
    LaunchedEffect(kind) { delay(250); pop.animateTo(1f, spring(0.55f, 260f)) }
    val t by rememberInfiniteTransition(label = "picture").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "t")
    Canvas(modifier.size(size)) {
        val u = this.size.width / 128f
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) = drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))
        fun dot(x: Float, y: Float, r: Float, color: Color) = drawCircle(color, r * u, Offset(x * u, y * u))
        /** Три точки по очереди подпрыгивают. */
        fun dots(x: Float, y: Float, step: Float, r: Float, color: Color) { for (i in 0..2) dot(x + i * step, y - 3f * maxOf(0f, sin((t * 2 - i * 0.14f) * 2 * PI).toFloat()), r, color) }
        val soft = lerp(c.active, c.back, 0.72f)
        when (kind) {
            Picture.LAPTOP -> {
                box(24f, 34f, 80f, 56f, 7f, c.active); box(29f, 39f, 70f, 46f, 3.5f, soft)
                box(12f, 91f, 104f, 8f, 4f, c.active); box(52f, 91f, 24f, 3f, 1.5f, soft)
                scale(pop.value, Offset(44f * u, 74f * u)) {
                    box(38f, 48f, 52f, 26f, 10f, c.active)
                    drawPath(Path().apply { moveTo(42f * u, 66f * u); lineTo(36f * u, 78f * u); lineTo(54f * u, 73f * u); close() }, c.active)
                    dots(52f, 62.5f, 12f, 3.2f, c.onFab)
                }
            }
            Picture.SMS -> {
                box(34f, 8f, 60f, 112f, 13f, c.active); box(40f, 18f, 48f, 88f, 5f, soft); box(56f, 111f, 16f, 3.5f, 1.7f, soft)
                scale(pop.value, Offset(64f * u, 60f * u)) { box(22f, 40f, 84f, 38f, 14f, colors.secondary); dots(46f, 60.5f, 18f, 5f, c.back) }
            }
            Picture.LOCK -> {
                val lift = 9f * (1 - pop.value)
                drawArc(c.active, 180f, 180f, false, Offset(43f * u, (18f - lift) * u), Size(42f * u, 42f * u), style = Stroke(10f * u))
                box(38f, 38f - lift, 10f, 24f, 0f, c.active); box(80f, 38f - lift, 10f, 20f, 0f, c.active)
                box(26f, 54f, 76f, 58f, 14f, c.active); box(38f, 72f, 52f, 22f, 11f, soft); dots(52f, 84.5f, 12f, 3.6f, c.active)
            }
            Picture.MAIL -> {
                box(18f, 34f, 92f, 66f, 11f, c.active)
                val lid = Path().apply { moveTo(26f * u, 44f * u); lineTo(64f * u, (44f + 32f * pop.value) * u); lineTo(102f * u, 44f * u) }
                drawPath(lid, soft, style = Stroke(6f * u, cap = StrokeCap.Round))
            }
        }
    }
}

/** QR-код 280dp со скруглёнными точками и логотипом посередине. */
@Composable
internal fun Qr(link: String) {
    val shape = remember(link) {
        val m = Encoder.encode(link, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
        val n = m.width
        val hole = (n / 4.65f).toInt().let { if (it % 2 == n % 2) it else it + 1 }
        val from = (n - hole) / 2
        fun on(x: Int, y: Int) = x in 0 until n && y in 0 until n && m.get(x, y).toInt() == 1 &&
            !(x < 7 && y < 7 || x >= n - 7 && y < 7 || x < 7 && y >= n - 7) && !(x in from until from + hole && y in from until from + hole)
        n to Path().apply {
            for (y in 0 until n) for (x in 0 until n) if (on(x, y)) {
                // Угол круглый там, где рядом нет соседей
                fun r(dx: Int, dy: Int) = if (on(x + dx, y) || on(x, y + dy)) CornerRadius.Zero else CornerRadius(0.5f)
                addRoundRect(RoundRect(Rect(x.toFloat(), y.toFloat(), x + 1.02f, y + 1.02f), r(-1, -1), r(1, -1), r(1, 1), r(-1, 1)))
            }
            for ((x, y) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                fun ring(inset: Float, r: Float) = addRoundRect(RoundRect(Rect(x + inset, y + inset, x + 7 - inset, y + 7 - inset), CornerRadius(r)))
                val outer = Path().apply { addRoundRect(RoundRect(Rect(x.toFloat(), y.toFloat(), x + 7f, y + 7f), CornerRadius(1.75f))) }
                val inner = Path().apply { addRoundRect(RoundRect(Rect(x + 1f, y + 1f, x + 6f, y + 6f), CornerRadius(1.3f))) }
                addPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, outer, inner))
                ring(2f, 0.94f)
            }
        }
    }
    val (n, path) = shape
    Box(Modifier.size(280.dp).background(Color.White, RoundedCornerShape(14.dp)).semantics { contentDescription = "QR-код для входа" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(9.dp)) { scale(size.width / n, Offset.Zero) { drawPath(path, Color.Black) } }
        Box(Modifier.size(52.dp).background(Color.Black, CircleShape), Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(30.dp), Color.White) }
    }
}

/** Ползунок списка стран: пока его тянут, слева от него буква. */
@Composable
internal fun Letters(modifier: Modifier, where: () -> Float, letter: () -> String, onMove: (Float) -> Unit) {
    val c = ink()
    var held by remember { mutableStateOf(false) }
    val bubble by animateFloatAsState(if (held) 1f else 0f, tween(200, easing = Usual), label = "bubble")
    val move by rememberUpdatedState(onMove)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxHeight().width(120.dp)) {
        val run = maxHeight - 54.dp
        val y = 12.dp + run * where().coerceIn(0f, 1f)
        if (bubble > 0f) Box(
            Modifier.offset(x = 10.dp, y = (y - 58.dp).coerceAtLeast(12.dp)).graphicsLayer { alpha = bubble; scaleX = bubble; scaleY = bubble; transformOrigin = TransformOrigin(1f, 1f) }
                .size(88.dp).background(c.active, RoundedCornerShape(44.dp, 44.dp, 4.dp, 44.dp)), Alignment.Center,
        ) { Text(letter(), style = words(45, c.onFab)) }
        Box(Modifier.align(Alignment.TopEnd).width(24.dp).fillMaxHeight().pointerInput(run) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val top = 12.dp.toPx() + run.toPx() * where().coerceIn(0f, 1f)
                if (down.position.y < top - 12.dp.toPx() || down.position.y > top + 42.dp.toPx()) return@awaitEachGesture
                down.consume(); held = true
                val grip = down.position.y - top
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    move(((change.position.y - grip - 12.dp.toPx()) / run.toPx()).coerceIn(0f, 1f))
                }
                held = false
            }
        })
        Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = y).size(5.dp, 30.dp).background(lerp(c.field, c.active, bubble), RoundedCornerShape(2.dp)))
    }
}
