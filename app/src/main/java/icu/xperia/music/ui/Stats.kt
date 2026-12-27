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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.History
import icu.xperia.music.data.Play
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

private fun hours(ms: Long): String {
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Статистика", style = MaterialTheme.typography.headlineMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Неделя", "Месяц", "Год", "Всё").forEachIndexed { i, name -> FilterChip(period == i, { period = i }, { Text(name) }) }
        }
        if (plays.isEmpty()) {
            Text("Включи музыку, и здесь появятся цифры. Считается только реально прослушанное время.")
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Number(hours(shown.sumOf { it.listenedMs }), "прослушано", Modifier.weight(1f))
            Number("${shown.count { it.counted }}", "треков", Modifier.weight(1f))
        }
        val byDay = remember(plays) { plays.groupBy { it.day() }.mapValues { (_, v) -> v.sumOf { it.listenedMs } } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Number("${streak(byDay.keys, today)}", "дней подряд", Modifier.weight(1f))
            Number(hours(byDay.values.max()), "рекорд за день", Modifier.weight(1f))
        }
        if (period < 3) Chart(remember(shown, period) { bars(shown, period, today) })
        val counted = shown.filter { it.counted }
        Top("Треки", counted.groupBy { "${it.artist} - ${it.title}" })
        Top("Исполнители", counted.groupBy { it.artist })
    }
}

@Composable
private fun Number(value: String, label: String, modifier: Modifier) = Card(modifier) {
    Column(Modifier.padding(16.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Chart(bars: List<Bar>) {
    val max = bars.maxOf { it.ms }.coerceAtLeast(1)
    Column {
        Text("Максимум ${hours(max)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().height(140.dp), Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp), Alignment.Bottom) {
            bars.forEach { b ->
                Box(
                    Modifier.weight(1f).fillMaxHeight((b.ms.toFloat() / max).coerceAtLeast(0.02f)).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (b.ms > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                )
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp)) {
            bars.forEach { b ->
                Box(Modifier.weight(1f), Alignment.Center) {
                    Text(b.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                }
            }
        }
    }
}

@Composable
private fun Top(title: String, groups: Map<String, List<Play>>) {
    if (groups.isEmpty()) return
    val top = groups.entries.sortedWith(compareByDescending<Map.Entry<String, List<Play>>> { it.value.size }.thenByDescending { e -> e.value.sumOf { it.listenedMs } }).take(10)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        top.forEachIndexed { i, (name, list) ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", color = MaterialTheme.colorScheme.primary)
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${list.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
