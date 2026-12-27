package icu.xperia.music.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Насколько близко пружина подходит к цели. По умолчанию это 1%, и на большом сдвиге остаток проскакивал рывком. */
const val FINE = 0.0003f

/** [animateFloatAsState] без рывка в конце. */
@Composable
fun glide(target: Float, spec: AnimationSpec<Float>, label: String): State<Float> = animateFloatAsState(target, spec, FINE, label)

/** Нажатие с упругим сжатием. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bouncy(shape: Shape, onLongClick: (() -> Unit)? = null, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by glide(if (pressed) 0.96f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape)
        .combinedClickable(source, ripple(), enabled, onLongClick = onLongClick, onClick = onClick)
}

/** Строка группы: крайние углы круглые, между соседями тонкий зазор. Выбранная выделяется формой и цветом. */
@Composable
fun GroupRow(
    index: Int, count: Int, title: String, subtitle: String, modifier: Modifier = Modifier, selected: Boolean = false,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    val big = 26.dp; val small = 6.dp
    val top by animateDpAsState(if (selected || index == 0) big else small, label = "top")
    val bottom by animateDpAsState(if (selected || index == count - 1) big else small, label = "bottom")
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val c = MaterialTheme.colorScheme
    val back by animateColorAsState(if (selected) c.primaryContainer else c.surfaceContainer, label = "back")
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.5.dp).bouncy(shape, onLongClick, onClick = onClick)
            .background(back).heightIn(min = 68.dp).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                color = if (selected) c.onPrimaryContainer else c.onSurface)
            if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = if (selected) c.onPrimaryContainer.copy(alpha = 0.75f) else c.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** Иконка на цветной фигуре для строк настроек. */
@Composable
fun Badge(icon: ImageVector, shape: Shape = CircleShape, color: Color = MaterialTheme.colorScheme.secondaryContainer,
          tint: Color = MaterialTheme.colorScheme.onSecondaryContainer, size: Dp = 44.dp) =
    Box(Modifier.size(size).clip(shape).background(color), Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.5f), tint) }

/** Крупная кнопка-плитка. */
@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier, strong: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val back = if (strong) c.primary else c.secondaryContainer
    val front = if (strong) c.onPrimary else c.onSecondaryContainer
    Row(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }.bouncy(RoundedCornerShape(22.dp), enabled = enabled, onClick = onClick)
            .background(back).heightIn(min = 60.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = front)
        Text(text, color = front, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

@Composable
fun SearchField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface), cursorBrush = SolidColor(c.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { field ->
            Row(Modifier.clip(CircleShape).background(c.surfaceContainerHigh).heightIn(min = 56.dp).padding(start = 20.dp, end = 4.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = c.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(hint, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Очистить") }
            }
        },
    )
}

/** Кнопка-пилюля для выбора одного из вариантов. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (selected) 20.dp else 12.dp, label = "pill")
    val back by animateColorAsState(if (selected) c.primary else c.surfaceContainerHigh, label = "pillBack")
    Box(Modifier.bouncy(RoundedCornerShape(corner), onClick = onClick).background(back).heightIn(min = 40.dp).padding(horizontal = 16.dp), Alignment.Center) {
        Text(text, color = if (selected) c.onPrimary else c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Круговая загрузка Material 3: волна бежит по кругу. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Spinner(size: Dp, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val stroke = with(LocalDensity.current) { Stroke((size.toPx() / 11).coerceAtLeast(2.dp.toPx()), cap = StrokeCap.Round) }
    CircularWavyProgressIndicator(modifier.size(size), color, color.copy(alpha = 0.22f), stroke, stroke, wavelength = size / 3)
}

/** Прыгающие полоски у играющего трека. */
@Composable
fun Equalizer(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val bars = listOf(420, 610, 500).map { ms ->
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "bar")
    }
    Canvas(modifier.size(22.dp)) {
        val w = size.width / 5
        bars.forEachIndexed { i, v ->
            val h = size.height * if (playing) v.value else 0.25f
            drawRoundRect(color, Offset(i * w * 2, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
