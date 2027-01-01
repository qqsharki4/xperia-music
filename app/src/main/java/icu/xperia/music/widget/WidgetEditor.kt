package icu.xperia.music.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.RectF
import android.os.Bundle
import android.util.SizeF
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Shelf
import icu.xperia.music.player.Playback
import icu.xperia.music.ui.AppTheme
import icu.xperia.music.ui.Badge
import icu.xperia.music.ui.Block
import icu.xperia.music.ui.Choice
import icu.xperia.music.ui.GroupRow
import icu.xperia.music.ui.HUES
import icu.xperia.music.ui.Header
import icu.xperia.music.ui.Heading
import icu.xperia.music.ui.HueSlider
import icu.xperia.music.ui.LocalBottom
import icu.xperia.music.ui.LocalToast
import icu.xperia.music.ui.Pill
import icu.xperia.music.ui.Swatch
import icu.xperia.music.ui.SwitchRow
import icu.xperia.music.ui.bouncy
import icu.xperia.music.ui.card
import icu.xperia.music.ui.tint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Настройка из лаунчера: при добавлении или по долгому нажатию на виджет. */
class WidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0) ?: 0
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val kind = Widgets.kind(id)
        if (kind == null) { finish(); return }
        setContent {
            AppTheme {
                LaunchedEffect(Unit) { Playback.ready() }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.navigationBarsPadding()) {
                        WidgetScreen(kind.name, id) { setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish() }
                    }
                }
            }
        }
    }
}

/** Нарисованный виджет вместе с ползунком. */
private class Shown(val picture: ImageBitmap, val line: ImageBitmap?, val bar: RectF?, val size: SizeF)

/** Ровно та же картинка, что на рабочем столе. */
@Composable
private fun rememberWidget(kind: WidgetKind, look: WidgetLook, size: SizeF, zoom: Float = 1f): Shown? {
    val state by Playback.state.collectAsState()
    val lists by Shelf.playlists.collectAsState()
    val density = LocalDensity.current.density
    val needs = listOf(look.period, look.items, look.queue)
    val data by produceState<WidgetData?>(null, state.track, state.active, state.shuffle, state.repeat, state.queue, lists, needs) {
        value = withContext(Dispatchers.Default) { Widgets.gather(kind, look, if (value == null) 400 else 4_000) }
        value = withContext(Dispatchers.Default) { Widgets.gather(kind, look, 8_000) }
    }
    val shown by produceState<Shown?>(null, data, look, size) {
        val d = data ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val art = WidgetArt(kind, look, d, Widgets.colors(look, d.cover), size.width, size.height, density * zoom)
            Shown(art.bitmap.asImageBitmap(), art.slider(d.fraction)?.asImageBitmap(), art.bar, size)
        }
    }
    return shown
}

/** Виджет, вписанный в ширину width. */
@Composable
private fun Picture(kind: WidgetKind, look: WidgetLook, size: SizeF, width: Dp, height: Dp) {
    val k = min(1f, min(width.value / size.width, height.value / size.height))
    val w = rememberWidget(kind, look, size, k.coerceAtLeast(0.3f))
    Box(Modifier.size((size.width * k).dp, (size.height * k).dp)) {
        if (w == null) return@Box
        Image(w.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        val bar = w.bar
        if (bar != null && w.line != null) Image(w.line, null, Modifier.offset((bar.left * k).dp, (bar.top * k).dp).size((bar.width() * k).dp, (bar.height() * k).dp), contentScale = ContentScale.FillBounds)
    }
}

/** Кусочек рабочего стола: на нём видно прозрачность и форму. */
@Composable
private fun Desk(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(modifier.clip(card(30)).background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer, c.secondaryContainer))), Alignment.Center) { content() }
}

/** Все виды виджетов и те, что уже стоят. */
@Composable
fun WidgetsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val changes by Widgets.changes.collectAsState()
    val placed = remember(changes) { Widgets.placed() }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 24.dp)) {
        Header("Виджеты", onBack)
        if (placed.isNotEmpty()) {
            Heading("На рабочем столе", Modifier.padding(top = 0.dp))
            placed.forEachIndexed { i, (id, kind) ->
                val size = Widgets.sizes(id, kind).first()
                GroupRow(i, placed.size, kind.title, "${size.width.roundToInt()} × ${size.height.roundToInt()}, нажми, чтобы настроить", onClick = { open("widget/${kind.name}/$id") }, leading = { Badge(Icons.Rounded.Tune) })
            }
            Heading("Добавить ещё")
        }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            WidgetKind.entries.forEach { kind ->
                val look = remember(changes) { Widgets.draft(kind) }
                Column(Modifier.fillMaxWidth().bouncy(card(30)) { open("widget/${kind.name}") }.background(MaterialTheme.colorScheme.surfaceContainer).padding(8.dp)) {
                    BoxWithConstraints { Desk(Modifier.fillMaxWidth().height(206.dp)) { Picture(kind, look, SizeF(kind.width, kind.height), this@BoxWithConstraints.maxWidth - 24.dp, 180.dp) } }
                    Text(kind.title, Modifier.padding(start = 12.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium)
                    Text(kind.about, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private val SIZES = listOf("Полоса" to SizeF(350f, 76f), "Средний" to SizeF(350f, 170f), "Большой" to SizeF(350f, 380f), "Квадрат" to SizeF(170f, 170f), "Кнопка" to SizeF(76f, 76f))

/** Настройка одного виджета. id == null: ещё не поставлен, правим заготовку. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetScreen(name: String, id: Int?, onBack: () -> Unit) {
    val kind = WidgetKind.entries.find { it.name == name } ?: return
    val c = MaterialTheme.colorScheme
    val toast = LocalToast.current
    val start = remember { if (id != null) Widgets.look(id, kind) else Widgets.draft(kind) }
    var saved by rememberSaveable { mutableStateOf(start.write()) }
    var look by remember { mutableStateOf(WidgetLook.read(saved) ?: start) }
    fun set(to: WidgetLook) { look = to; saved = to.write() }
    val mine = remember { if (id != null) Widgets.sizes(id, kind).first() else null }
    val sizes = remember { if (mine != null) listOf("Как стоит" to mine) + SIZES.take(3) else SIZES }
    var at by rememberSaveable { mutableIntStateOf(if (mine != null) 0 else sizes.indexOfFirst { it.second.width == kind.width && it.second.height == kind.height }) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(kind.title, onBack)
        // Пример всегда на виду, под ним прокручиваются настройки
        BoxWithConstraints(Modifier.padding(horizontal = 16.dp).animateContentSize()) {
            val size = sizes[at].second
            val k = min(1f, (maxWidth.value - 32) / size.width)
            Desk(Modifier.fillMaxWidth().height(((size.height * k).coerceAtMost(260f) + 32).dp)) { Picture(kind, look, size, maxWidth - 32.dp, 260.dp) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
            sizes.forEachIndexed { i, (label, _) -> Pill(label, at == i) { at = i } }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Heading("Готовые стили", Modifier.padding(top = 0.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
                WidgetLook.STYLES.forEach { (label, style) ->
                    val styled = WidgetLook.styled(look, style)
                    val on = look == styled
                    val ring = tint(on, c.primary, c.outlineVariant.copy(alpha = 0.6f))
                    Column(Modifier.semantics { contentDescription = "Стиль: $label"; selected = on }.bouncy(RoundedCornerShape(24.dp)) { set(styled) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.border(3.dp, ring, RoundedCornerShape(24.dp)).padding(6.dp)) {
                            Desk(Modifier.size(if (kind == WidgetKind.Cover) 100.dp else 168.dp, 100.dp)) { Picture(kind, styled, SizeF(kind.width, kind.height), 154.dp, 86.dp) }
                        }
                        Text(label, Modifier.padding(vertical = 6.dp), if (on) c.primary else c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (kind == WidgetKind.Player) {
                Heading("Расположение")
                Choice(listOf("Карточка", "Постер", "Плитки"), look.layout) { i, _ -> set(look.copy(layout = i)) }
            }
            if (kind == WidgetKind.Stats) {
                Heading("За какое время")
                Choice(listOf("Сегодня", "Неделя", "Месяц"), look.period) { i, _ -> set(look.copy(period = i)) }
            }
            if (kind == WidgetKind.Mixes) {
                val lists by Shelf.playlists.collectAsState()
                Heading("Что запускать")
                Text("Плитки встанут в том порядке, в каком ты их включишь.", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp), c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                val all = listOf("shuffle", "search", "stats").map { it to Widgets.mixName(it) } + lists.map { "list/${it.id}" to it.name }
                FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                    all.forEach { (action, label) ->
                        val n = look.items.indexOf(action)
                        Pill(if (n < 0) label else "${n + 1}. $label", n >= 0) {
                            if (n >= 0) set(look.copy(items = look.items - action))
                            else {
                                val alive = look.items.filter { i -> all.any { it.first == i } } // удалённые плейлисты места не занимают
                                if (alive.size < WidgetLook.MAX_ITEMS) set(look.copy(items = alive + action)) else toast("Больше ${WidgetLook.MAX_ITEMS} не поместится")
                            }
                        }
                    }
                }
            }

            Heading("Цвет")
            Choice(listOf("Обложка", "Обои", "Приложение", "Свой"), look.source) { i, _ -> set(look.copy(source = i)) }
            AnimatedVisibility(look.source == 3) {
                Block(Modifier.padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                        HUES.forEach { (label, hue) -> Swatch(label, hue, look.hue == hue) { set(look.copy(hue = hue)) } }
                    }
                    HueSlider(look.hue) { set(look.copy(hue = it)) }
                }
            }
            Choice(listOf("Авто", "Светлая", "Тёмная", "Чёрная"), look.theme, Modifier.padding(top = 8.dp)) { i, _ -> set(look.copy(theme = i)) }

            val plain = kind != WidgetKind.Cover && !(kind == WidgetKind.Player && look.layout == 1)
            AnimatedVisibility(plain) {
                Column {
                    Heading("Фон")
                    Choice(listOf("Спокойный", "Яркий", "Контраст", "Размытый"), look.back) { i, _ -> set(look.copy(back = i)) }
                    Measure("Непрозрачность", look.alpha, "%", 100, 5, Modifier.padding(top = 8.dp)) { set(look.copy(alpha = it)) }
                }
            }
            Heading("Форма")
            Measure("Скругление", look.corner, " dp", 48, 2) { set(look.copy(corner = it)) }
            if (kind != WidgetKind.Stats) {
                AnimatedVisibility(kind != WidgetKind.Player || look.layout != 1) { Shapes(if (kind == WidgetKind.Mixes) "Обложки плейлистов" else "Обложка", look.shape, WidgetShapes.names) { set(look.copy(shape = it)) } }
                if (kind != WidgetKind.Mixes) AnimatedVisibility(kind == WidgetKind.Cover || look.layout != 2) { Shapes("Кнопка «играть»", look.button, listOf("Меняется сама") + WidgetShapes.names.drop(1)) { set(look.copy(button = it)) } }
            }

            if (kind == WidgetKind.Player) {
                Heading("Кнопки")
                Text("Если в размер влезают не все, останутся самые нужные.", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp), c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                    WidgetLook.BUTTONS.forEach { (key, label) -> Pill(label, key in look.buttons) { set(look.copy(buttons = if (key in look.buttons) look.buttons - key else look.buttons + key)) } }
                }
                Heading("Ползунок")
                Choice(listOf("Без него", "Линия", "Волна"), look.progress) { i, _ -> set(look.copy(progress = i)) }
                Box(Modifier.padding(top = 8.dp)) { SwitchRow(0, 1, "Что дальше", "Ближайшие треки, если виджет высокий", Icons.AutoMirrored.Rounded.QueueMusic, look.queue) { set(look.copy(queue = it)) } }
            }
            if (kind != WidgetKind.Cover) {
                Heading("Текст")
                Choice(listOf("Мелкий", "Обычный", "Крупный"), look.text) { i, _ -> set(look.copy(text = i)) }
            }
            if (kind == WidgetKind.Player || kind == WidgetKind.Cover) {
                Heading("Нажатие мимо кнопок")
                Choice(listOf("Плеер", "Приложение", "Пауза"), look.tap) { i, _ -> set(look.copy(tap = i)) }
            }
            if (look != Widgets.start(kind)) TextButton({ set(Widgets.start(kind)) }, Modifier.padding(start = 8.dp, top = 16.dp)) { Text("Вернуть как было") }
        }
        Button({
            if (id != null) { Widgets.setLook(id, look); onBack() }
            else if (!Widgets.pin(kind, look)) toast("Этот лаунчер не умеет ставить виджеты отсюда. Вид сохранён: добавь виджет с рабочего стола")
        }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).navigationBarsPadding().fillMaxWidth().height(56.dp)) {
            Text(if (id != null) "Сохранить" else "На рабочий стол", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Measure(title: String, now: Int, unit: String, max: Int, step: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) = Block(modifier) {
    Row {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text("$now$unit", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
    Slider(now.toFloat(), { onChange((it / step).roundToInt() * step) }, Modifier.semantics { contentDescription = title }, valueRange = 0f..max.toFloat())
}

/** Фигуры в ряд: нажал, и она на виджете. */
@Composable
private fun Shapes(title: String, now: Int, names: List<String>, onPick: (Int) -> Unit) = Column {
    val c = MaterialTheme.colorScheme
    Text(title, Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, label ->
            val on = now == i
            val back = tint(on, c.primaryContainer, c.surfaceContainer)
            val front = tint(on, c.primary, c.onSurfaceVariant)
            Box(Modifier.semantics { contentDescription = "$title: $label"; selected = on }.bouncy(card(22)) { onPick(i) }.background(back).size(68.dp), Alignment.Center) {
                Canvas(Modifier.size(40.dp)) { drawPath(WidgetShapes.path(i, RectF(0f, 0f, size.width, size.height), size.width * 0.28f).asComposePath(), front) }
            }
        }
    }
}
