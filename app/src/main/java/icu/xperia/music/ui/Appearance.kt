package icu.xperia.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import icu.xperia.music.AppIcon
import icu.xperia.music.player.Playback
import kotlin.math.roundToInt

private val HUES = listOf("Красный" to 25, "Оранжевый" to 55, "Жёлтый" to 95, "Зелёный" to 145, "Мятный" to 175, "Голубой" to 225, "Синий" to 262, "Фиолетовый" to 295, "Розовый" to 350, "Серый" to -1)

/** Настройки оформления. Сам экран и есть пример: он меняется вместе с ними. */
@Composable
fun AppearanceScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val icon by AppIcon.current.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 24.dp)) {
        Header("Оформление", onBack)

        Heading("Тема", Modifier.padding(top = 0.dp))
        Choice(listOf("Авто" to Icons.Rounded.BrightnessAuto, "Светлая" to Icons.Rounded.LightMode, "Тёмная" to Icons.Rounded.DarkMode, "Чёрная" to Icons.Rounded.Contrast), Look.theme) { Look.theme = it }

        Heading("Цвета")
        val own = Look.source == 2
        SwitchRow(0, if (Look.source == 0) 1 else 2, "Динамические цвета", if (own) "Сейчас цвет выбран вручную" else "Меняются сами", Icons.Rounded.Palette, !own) { Look.source = if (it) 0 else 2 }
        if (Look.source != 0) SwitchRow(1, 2, "Плеер в цвет обложки", "Даже если у приложения другой цвет", Icons.Rounded.Album, Look.coverPlayer == 1) { Look.coverPlayer = if (it) 1 else 0 }
        AnimatedVisibility(!own && Look.wallpaper) {
            Choice(listOf("Из обложки" to Icons.Rounded.Album, "Из обоев" to Icons.Rounded.Wallpaper), Look.source, Modifier.padding(top = 8.dp)) { Look.source = it }
        }
        AnimatedVisibility(own) {
            Block(Modifier.padding(top = 8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    HUES.forEach { (name, hue) -> Swatch(name, hue, Look.hue == hue) { Look.hue = hue } }
                }
                val rainbow = remember { Brush.horizontalGradient(List(25) { tone(62, 0.15f, Math.toRadians(it * 15.0).toFloat()) }) }
                Text("Свой оттенок", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall)
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(rainbow))
                    Slider(
                        Look.hue.coerceAtLeast(0).toFloat(), { Look.hue = it.roundToInt() }, Modifier.semantics { contentDescription = "Свой оттенок" }, valueRange = 0f..359f,
                        colors = SliderDefaults.colors(thumbColor = c.onSurface, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                    )
                }
            }
        }

        Heading("Иконка")
        GroupRow(0, 1, "Иконка приложения", icon.label, onClick = { open("icon") }, leading = { IconPicture(icon, 44.dp) })

        Heading("Карточки")
        Block {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Скругление", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("${Look.corner} dp", color = c.primary, style = MaterialTheme.typography.titleMedium)
            }
            Slider(Look.corner.toFloat(), { Look.corner = (it / 2).roundToInt() * 2 }, Modifier.semantics { contentDescription = "Скругление" }, valueRange = 0f..Look.MAX_CORNER.toFloat(), steps = Look.MAX_CORNER / 2 - 1)
        }
        Choice(listOf("Слитно" to null, "С зазором" to null), Look.gap, Modifier.padding(top = 8.dp)) { Look.gap = it }

        Heading("Фон проигрывателя")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            Back.entries.forEach { kind -> Sample(kind, Look.back == kind.ordinal) { Look.back = kind.ordinal } }
        }

        AnimatedVisibility(Look.changed) {
            TextButton({ Look.reset() }, Modifier.padding(start = 8.dp, top = 16.dp)) { Text("Вернуть как было") }
        }
    }
}

@Composable
private fun Block(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(card(26)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp), content = content)

@Composable
private fun SwitchRow(index: Int, count: Int, title: String, text: String, icon: ImageVector, on: Boolean, onChange: (Boolean) -> Unit) =
    GroupRow(index, count, title, text, onClick = { onChange(!on) }, leading = { Badge(icon) }, trailing = { Switch(on, onChange, Modifier.padding(end = 12.dp)) })

/** Несколько вариантов в ряд, выбранный залит цветом. */
@Composable
private fun Choice(options: List<Pair<String, ImageVector?>>, now: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(modifier.padding(horizontal = 16.dp).fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, (name, icon) ->
            val on = i == now
            val corner by animateDpAsState(rounded(if (on) 26 else 14), label = "corner")
            val back by animateColorAsState(if (on) c.primary else c.surfaceContainer, label = "back")
            val ink by animateColorAsState(if (on) c.onPrimary else c.onSurfaceVariant, label = "ink")
            Column(
                Modifier.weight(1f).semantics { selected = on }.bouncy(RoundedCornerShape(corner)) { onPick(i) }.background(back).heightIn(min = 52.dp).padding(vertical = 10.dp),
                Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                if (icon != null) Icon(icon, null, tint = ink)
                Text(name, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** Кружок с тем, что даст этот цвет: главный, спокойный и дополнительный. */
@Composable
private fun Swatch(name: String, hue: Int, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = isDark()
    val seed = ownSeed(hue)
    val ring by animateColorAsState(if (on) c.primary else Color.Transparent, label = "ring")
    val main = tone(if (dark) 82 else 40, seed.chroma, seed.hue)
    Box(
        Modifier.semantics { contentDescription = name; selected = on }.bouncy(CircleShape, onClick = onClick).size(56.dp).border(3.dp, ring, CircleShape).padding(6.dp).clip(CircleShape),
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(tone(if (dark) 29 else 88, seed.chroma * 0.6f, seed.hue))
            drawRect(tone(if (dark) 60 else 70, seed.chroma * 0.75f, seed.hue + 1.05f), Offset(size.width / 2, size.height / 2))
            drawRect(main, size = Size(size.width, size.height / 2))
        }
        if (on) Box(Modifier.size(24.dp).background(c.primary, CircleShape), Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), c.onPrimary) }
    }
}

/** Плеер в миниатюре с этим фоном. */
@Composable
private fun Sample(kind: Back, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val state by Playback.state.collectAsState()
    val colors = rememberPlayerColors()
    val still = remember { PlayClock() }
    val ring by animateColorAsState(if (on) c.primary else c.outlineVariant.copy(alpha = 0.6f), label = "ring")
    Column(Modifier.width(104.dp).semantics { contentDescription = "Фон: ${kind.label}"; selected = on }.bouncy(RoundedCornerShape(24.dp), onClick = onClick).padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.58f).border(3.dp, ring, RoundedCornerShape(24.dp)).padding(6.dp).clip(RoundedCornerShape(18.dp))) {
            Backdrop(kind, colors, still, state.track, state.artwork, step = 9.dp) { 0f }
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.Center) {
                val track = state.track
                val art = Modifier.fillMaxWidth().aspectRatio(1f)
                if (track != null) Cover(track, card(10), art, state.artwork) else Box(art.clip(card(10)).background(c.secondaryContainer))
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().height(44.dp)) {
                    fun bar(y: Float, width: Float, color: Color) = drawRoundRect(color, Offset(0f, y.dp.toPx()), Size(size.width * width, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
                    bar(0f, 0.7f, colors.text); bar(8f, 0.45f, colors.second); bar(18f, 1f, colors.track); bar(18f, 0.4f, colors.accent)
                    drawCircle(colors.accent, 7.dp.toPx(), Offset(size.width / 2, 36.dp.toPx()))
                }
            }
        }
        Text(kind.label, Modifier.padding(top = 6.dp), color = if (on) c.primary else c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    }
}
