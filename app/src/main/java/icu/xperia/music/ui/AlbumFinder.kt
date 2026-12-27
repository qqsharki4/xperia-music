package icu.xperia.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import kotlinx.coroutines.delay

private enum class Phase { HIDDEN, IDLE, SEARCH, DONE }

/** Карточка поиска альбомов: предлагает начать, показывает находки и сообщает, что закончила. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AlbumFinder(unknown: Int, albums: Int, scan: Shelf.Scan?, error: String?, onStart: () -> Unit) {
    var last by remember { mutableStateOf(scan) } // пока карточка уезжает, на ней остаются последние числа
    var done by remember { mutableStateOf(false) }
    if (scan != null && scan != last) last = scan
    LaunchedEffect(scan == null) {
        if (scan != null) { done = false; return@LaunchedEffect }
        // Остановленный на полпути поиск не «готов»
        if (last?.let { it.total > 0 && it.done >= it.total } != true) return@LaunchedEffect
        done = true
        delay(4_500)
        done = false
    }
    val phase = when { scan != null -> Phase.SEARCH; done -> Phase.DONE; unknown > 0 -> Phase.IDLE; else -> Phase.HIDDEN }
    var shown by remember { mutableStateOf(phase) }
    if (phase != Phase.HIDDEN && shown != phase) shown = phase
    val c = MaterialTheme.colorScheme
    val bounce = spring<androidx.compose.ui.unit.IntSize>(0.75f, Spring.StiffnessMediumLow)
    AnimatedVisibility(phase != Phase.HIDDEN, enter = fadeIn() + expandVertically(bounce), exit = fadeOut() + shrinkVertically(bounce)) {
        Box(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.secondaryContainer)) {
            AnimatedContent(
                shown, label = "finder",
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(spring(0.7f, Spring.StiffnessMediumLow), 0.88f)) togetherWith (fadeOut(spring(stiffness = Spring.StiffnessMedium)) + scaleOut(targetScale = 0.94f)) using
                        SizeTransform(clip = false) { _, _ -> bounce }
                },
            ) { now ->
                Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(14.dp)) {
                    when (now) {
                        Phase.SEARCH -> last?.let { Searching(it, albums) }
                        Phase.DONE -> Head(Icons.Rounded.Check, "Готово", if (albums > 0) "В твоей музыке ${plural(albums, "альбом", "альбома", "альбомов")}" else "В этих файлах альбомы не подписаны", true)
                        else -> {
                            Head(Icons.Rounded.Album, "Собрать альбомы", "Не проверено: ${plural(unknown, "трек", "трека", "треков")}", false)
                            Text("По Wi-Fi альбомы собираются сами. Через мобильный интернет можно начать кнопкой, уйдёт от ${(unknown * Shelf.HEAD / 1_000_000).coerceAtLeast(1)} МБ",
                                style = MaterialTheme.typography.bodyMedium, color = c.onSecondaryContainer.copy(alpha = 0.8f))
                            error?.let { Text("Часть файлов не прочиталась: $it", style = MaterialTheme.typography.bodySmall, color = c.error) }
                            Tile(Icons.Rounded.Search, "Найти сейчас", Modifier.fillMaxWidth(), strong = true, onClick = onStart)
                        }
                    }
                }
            }
        }
    }
}

/** Значок впрыгивает с поворотом, рядом две строки. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Head(icon: ImageVector, title: String, text: String, strong: Boolean) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    val c = MaterialTheme.colorScheme
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(0.45f, 260f)) }
    Box(
        Modifier.size(56.dp).graphicsLayer { val s = 0.4f + 0.6f * pop.value; scaleX = s; scaleY = s; rotationZ = -120f * (1 - pop.value) }
            .clip(if (strong) MaterialShapes.Sunny.toShape() else MaterialShapes.Cookie9Sided.toShape()).background(c.primary), Alignment.Center,
    ) { Icon(icon, null, Modifier.size(28.dp), c.onPrimary) }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.onSecondaryContainer)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSecondaryContainer.copy(alpha = 0.8f))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Searching(scan: Shelf.Scan, albums: Int) {
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    val progress by animateFloatAsState(if (scan.total == 0) 0f else scan.done.toFloat() / scan.total, spring(1f, 60f), label = "progress")
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        ContainedLoadingIndicator(Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text("Ищу альбомы", style = t.titleLarge, color = c.onSecondaryContainer)
            Row {
                Text("Нашлось: ", style = t.bodyMedium, color = c.onSecondaryContainer.copy(alpha = 0.8f))
                Rolling(albums, t.bodyMedium, c.onSecondaryContainer)
            }
        }
        Stack(scan.latest)
    }
    LinearWavyProgressIndicator({ progress }, Modifier.fillMaxWidth(), trackColor = c.onSecondaryContainer.copy(alpha = 0.18f))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row {
            Rolling(scan.done, t.titleMedium, c.onSecondaryContainer)
            Text(" из ${scan.total}", style = t.titleMedium, color = c.onSecondaryContainer.copy(alpha = 0.7f))
        }
        Row(
            Modifier.bouncy(RoundedCornerShape(20.dp)) { Shelf.stopScan() }.background(c.onSecondaryContainer.copy(alpha = 0.1f)).padding(horizontal = 14.dp, vertical = 10.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), c.onSecondaryContainer)
            Text("Остановить", style = t.labelLarge, color = c.onSecondaryContainer)
        }
    }
}

/** Число, которое перекатывается вверх. */
@Composable
private fun Rolling(value: Int, style: TextStyle, color: Color) = AnimatedContent(
    value, label = "number",
    transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) using SizeTransform(clip = false) },
) { Text("$it", style = style, color = color) }

/** Стопка последних находок: новая обложка впрыгивает справа, старые сдвигаются под неё. */
@Composable
private fun Stack(tracks: List<Track>) = Box(Modifier.width(92.dp).height(56.dp)) {
    tracks.take(4).forEachIndexed { i, t ->
        key(t.uniqueId) {
            val pop = remember { Animatable(0f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spring(0.5f, 320f)) }
            val place by animateFloatAsState(i.toFloat(), spring(0.7f, 300f), label = "place")
            Cover(t, RoundedCornerShape(12.dp), Modifier.zIndex(-i.toFloat()).align(Alignment.CenterEnd).size(46.dp).graphicsLayer {
                translationX = -21.dp.toPx() * place
                rotationZ = -7f * place + 40f * (1 - pop.value)
                val s = (1 - 0.1f * place) * pop.value.coerceAtLeast(0f)
                scaleX = s; scaleY = s
                alpha = (3 - place).coerceIn(0f, 1f) * pop.value.coerceIn(0f, 1f)
            })
        }
    }
}

private val seen = HashSet<String>()

/** Альбом, найденный прямо сейчас, впрыгивает в сетку. Те, что уже показывались, стоят спокойно. */
@Composable
internal fun Modifier.popIn(id: String, live: Boolean): Modifier {
    val pop = remember(id) { Animatable(if (seen.add(id) && live) 0f else 1f) }
    LaunchedEffect(id) { pop.animateTo(1f, spring(0.55f, 240f)) }
    return graphicsLayer {
        val s = 0.6f + 0.4f * pop.value
        scaleX = s; scaleY = s; alpha = pop.value.coerceIn(0f, 1f)
    }
}
