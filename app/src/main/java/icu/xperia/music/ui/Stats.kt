package icu.xperia.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.History
import icu.xperia.music.data.Play
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Library
import icu.xperia.music.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private data class Bar(val label: String, val ms: Long)

private fun Play.day(): LocalDate = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

private fun bars(plays: List<Play>, period: Int, today: LocalDate): List<Bar> {
    val byDay = plays.groupBy { it.day() }.mapValues { (_, v) -> v.sumOf { it.listenedMs } }
    val ru = Locale.forLanguageTag("ru")
    return when (period) {
        0 -> (6L downTo 0L).map { today.minusDays(it) }.map { d -> Bar(d.dayOfWeek.getDisplayName(TextStyle.SHORT, ru), byDay[d] ?: 0) }
        1 -> (29L downTo 0L).map { today.minusDays(it) }.map { d -> Bar(if (d.dayOfMonth % 5 == 0) "${d.dayOfMonth}" else "", byDay[d] ?: 0) }
        else -> (11L downTo 0L).map { today.withDayOfMonth(1).minusMonths(it) }.map { m ->
            Bar(m.month.getDisplayName(TextStyle.NARROW_STANDALONE, ru), byDay.filterKeys { it.year == m.year && it.month == m.month }.values.sum())
        }
    }
}

/** Сколько дней подряд слушали музыку. Сегодняшний день без музыки серию ещё не рвёт. */
private fun streak(days: Set<LocalDate>, today: LocalDate): Int {
    var d = if (today in days) today else today.minusDays(1)
    var n = 0
    while (d in days) { n++; d = d.minusDays(1) }
    return n
}

fun hours(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60} ч ${m % 60} мин" else "$m мин"
}

@Composable
fun StatsScreen() {
    var period by rememberSaveable { mutableIntStateOf(0) }
    val state by Playback.state.collectAsState()
    val all by produceState<List<Play>?>(null, state.track?.key, state.playing) { value = withContext(Dispatchers.IO) { History.since(0) } }
    val plays = all ?: return
    val today = LocalDate.now()
    val from = when (period) { 0 -> today.minusDays(6); 1 -> today.minusDays(29); 2 -> today.withDayOfMonth(1).minusMonths(11); else -> LocalDate.MIN }
    val shown = remember(plays, period) { plays.filter { it.day() >= from } }

    val c = MaterialTheme.colorScheme
    val library by Library.tracks.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current)) {
        Text("Статистика", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp), style = MaterialTheme.typography.displaySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
            listOf("Неделя", "Месяц", "Год", "Всё").forEachIndexed { i, name -> Pill(name, period == i) { period = i } }
        }
        if (plays.isEmpty()) {
            Message("Пока нечего считать", "Включи музыку, и здесь появятся цифры. Считается только реально прослушанное время", Modifier.heightIn(max = 360.dp))
            return@Column
        }
        val byDay = remember(plays) { plays.groupBy { it.day() }.mapValues { (_, v) -> v.sumOf { it.listenedMs } } }
        Column(Modifier.padding(16.dp).clip(RoundedCornerShape(32.dp)).background(c.primaryContainer).padding(22.dp)) {
            Text("Прослушано", style = MaterialTheme.typography.titleMedium, color = c.onPrimaryContainer.copy(alpha = 0.75f))
            Text(hours(shown.sumOf { it.listenedMs }), style = MaterialTheme.typography.displayMedium, color = c.onPrimaryContainer, maxLines = 1)
            if (period < 3) Chart(remember(shown, period) { bars(shown, period, today) })
        }
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Number("${shown.count { it.counted }}", "треков", c.secondaryContainer, c.onSecondaryContainer, Modifier.weight(1f))
            Number("${streak(byDay.keys, today)}", "дней подряд", c.tertiaryContainer, c.onTertiaryContainer, Modifier.weight(1f))
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Number(hours(byDay.values.max()), "рекорд за день", c.surfaceContainer, c.onSurface, Modifier.weight(1f))
        }
        val counted = shown.filter { it.counted }
        Top("Любимые треки", counted.groupBy { it.artist to it.title }, library) { it.second to it.first }
        Top("Любимые исполнители", counted.groupBy { it.artist to "" }, library) { it.first to "" }
    }
}

@Composable
private fun Number(value: String, label: String, back: Color, front: Color, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(28.dp)).background(back).padding(20.dp)) {
        Text(value, style = MaterialTheme.typography.headlineLarge, color = front, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = front.copy(alpha = 0.75f))
    }

@Composable
private fun Chart(bars: List<Bar>) {
    val c = MaterialTheme.colorScheme
    val max = bars.maxOf { it.ms }.coerceAtLeast(1)
    val gap = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp)
    Row(Modifier.fillMaxWidth().padding(top = 20.dp).height(132.dp), gap, Alignment.Bottom) {
        bars.forEach { b ->
            Box(
                Modifier.weight(1f).fillMaxHeight((b.ms.toFloat() / max).coerceAtLeast(0.05f)).clip(RoundedCornerShape(if (bars.size > 12) 4.dp else 12.dp))
                    .background(if (b.ms > 0) c.primary else c.onPrimaryContainer.copy(alpha = 0.15f))
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), gap) {
        bars.forEach { b ->
            Box(Modifier.weight(1f), Alignment.Center) {
                Text(b.label, Modifier.wrapContentWidth(unbounded = true), style = MaterialTheme.typography.labelMedium, color = c.onPrimaryContainer.copy(alpha = 0.75f), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Топ с обложками: картинку берём из библиотеки, если такой трек там есть. */
@Composable
private fun Top(title: String, groups: Map<Pair<String, String>, List<Play>>, library: List<Track>, label: (Pair<String, String>) -> Pair<String, String>) {
    if (groups.isEmpty()) return
    val top = groups.entries.sortedWith(compareByDescending<Map.Entry<Pair<String, String>, List<Play>>> { it.value.size }.thenByDescending { e -> e.value.sumOf { it.listenedMs } }).take(5)
    Heading(title)
    top.forEachIndexed { i, (key, list) ->
        val cover = library.find { it.artist == key.first && (key.second.isEmpty() || it.title == key.second) }
        val (name, sub) = label(key)
        val shape = if (key.second.isEmpty()) CircleShape else RoundedCornerShape(16.dp)
        GroupRow(
            i, top.size, name, listOf(sub, plural(list.size, "раз", "раза", "раз"), hours(list.sumOf { it.listenedMs })).filter { it.isNotEmpty() }.joinToString(" · "), onClick = {},
            leading = { if (cover != null) Cover(cover, shape, Modifier.size(52.dp)) else Badge(Icons.Rounded.MusicNote, shape, size = 52.dp) },
            trailing = { Text("${i + 1}", Modifier.padding(end = 18.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) },
        )
    }
}
