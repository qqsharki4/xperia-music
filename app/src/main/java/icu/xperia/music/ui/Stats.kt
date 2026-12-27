package icu.xperia.music.ui

import icu.xperia.music.data.Artists
import icu.xperia.music.player.Origin
import icu.xperia.music.data.searchTerms
import icu.xperia.music.data.matches
import icu.xperia.music.data.Run
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.animation.animateContentSize
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap
import icu.xperia.music.data.AlbumTag
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.LazyListScope
import kotlin.math.abs
import java.time.format.DateTimeFormatter
import java.time.DayOfWeek
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Numbers
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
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

/** detail: что написать, когда столбик выбран. */
private data class Bar(val label: String, val ms: Long, val detail: String)

private val RU = Locale.forLanguageTag("ru")
private val ZONE get() = ZoneId.systemDefault()

private fun Play.day(): LocalDate = Numbers.day(this, ZONE)
private fun LocalDate.pretty(): String = format(DateTimeFormatter.ofPattern(if (year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy", RU))

private fun bars(plays: List<Play>, period: Int, today: LocalDate): List<Bar> {
    val byDay = plays.groupBy { it.day() }.mapValues { (_, v) -> v.sumOf { it.listenedMs } }
    return when (period) {
        0 -> (6L downTo 0L).map { today.minusDays(it) }.map { d -> Bar(d.dayOfWeek.getDisplayName(TextStyle.SHORT, RU), byDay[d] ?: 0, d.pretty()) }
        1 -> (29L downTo 0L).map { today.minusDays(it) }.map { d -> Bar(if (d.dayOfMonth % 5 == 0) "${d.dayOfMonth}" else "", byDay[d] ?: 0, d.pretty()) }
        else -> {
            val first = if (period == 2) today.withDayOfMonth(1).minusMonths(11) else maxOf(byDay.keys.minOrNull() ?: today, today.minusMonths(35)).withDayOfMonth(1)
            generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= today }.toList().let { months ->
                months.mapIndexed { i, m ->
                    Bar(if (months.size <= 12 || i % 6 == 0) m.month.getDisplayName(TextStyle.NARROW_STANDALONE, RU) else "",
                        byDay.filterKeys { it.year == m.year && it.month == m.month }.values.sum(), m.month.getDisplayName(TextStyle.FULL_STANDALONE, RU) + " ${m.year}")
                }
            }
        }
    }
}

fun hours(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60} ч ${m % 60} мин" else "$m мин"
}

private class TopRow(val key: Pair<String, String>, val count: Int, val ms: Long, val track: Track?)

/** Всё, что показывает экран. Считается в фоне: с перенесённой историей это тысячи строк, и на главном потоке экран открывался бы рывком. */
private class Report(val period: Int, val since: LocalDate?, val numbers: Numbers, val bars: List<Bar>, val tracks: List<TopRow>, val artists: List<TopRow>, val albums: List<TopRow>) {
    companion object {
        /** Готовые отчёты: при новом заходе экран виден сразу, а цифры обновятся следом. */
        val ready = ConcurrentHashMap<Int, Report>()
        @Volatile var last: Report? = null

        fun make(period: Int, library: List<Track>, tags: Map<String, AlbumTag>, who: Artists): Report {
            val today = LocalDate.now()
            val from = when (period) { 0 -> today.minusDays(6); 1 -> today.minusDays(29); 2 -> today.withDayOfMonth(1).minusMonths(11); else -> null }
            val plays = History.since(0)
            val n = Numbers.of(plays, from, today, ZONE, System.currentTimeMillis()) { who.of(it.artist, it.title) }
            val counted = n.plays.filter { it.counted }
            val byName = library.associateBy { it.artist to it.title }
            val byArtist = HashMap<String, Track>(); val byAlbum = HashMap<String, Track>()
            library.forEach { t -> who.of(t.artist, t.title).forEach { byArtist.putIfAbsent(Artists.same(it), t) }; tags[t.uniqueId]?.let { byAlbum.putIfAbsent(it.album, t) } }
            val shown = HashMap<String, String>() // одно имя в разном регистре это один исполнитель
            fun top(cover: (Pair<String, String>) -> Track?, keys: (Play) -> List<Pair<String, String>>): List<TopRow> {
                val groups = HashMap<Pair<String, String>, LongArray>()
                for (p in counted) for (k in keys(p)) { val sum = groups.getOrPut(k) { LongArray(2) }; sum[0]++; sum[1] += p.listenedMs }
                return groups.entries.sortedWith(compareByDescending<Map.Entry<Pair<String, String>, LongArray>> { it.value[0] }.thenByDescending { it.value[1] })
                    .take(50).map { (k, v) -> TopRow(k, v[0].toInt(), v[1], cover(k)) }
            }
            return Report(
                period, plays.firstOrNull()?.day(), n, bars(n.plays, period, today),
                top({ byName[it.second to it.first] }) { listOf(it.title to it.artist) },
                top({ byArtist[Artists.same(it.first)] }) { p -> who.of(p.artist, p.title).map { shown.getOrPut(Artists.same(it)) { it } to "" } },
                top({ byAlbum[it.first] }) { p -> listOfNotNull(byName[p.artist to p.title]?.let { t -> tags[t.uniqueId]?.takeIf { it.album.isNotBlank() }?.let { it.album to it.artist.ifEmpty { Shelf.mainArtist(t.artist) } } }) },
            ).also { ready[period] = it; last = it }
        }
    }
}

@Composable
fun StatsScreen() {
    var period by rememberSaveable { mutableIntStateOf(0) }
    val playing by remember { Playback.state.map { it.track?.key to it.playing }.distinctUntilChanged() }.collectAsState(Playback.state.value.let { it.track?.key to it.playing })
    val changes by History.changes.collectAsState()
    val library by Library.tracks.collectAsState()
    val tags by Shelf.tags.collectAsState()
    val who by Library.artists.collectAsState()
    var report by remember { mutableStateOf(Report.ready[period] ?: Report.last) }
    LaunchedEffect(period, playing, changes, library, tags, who) {
        Report.ready[period]?.let { report = it }
        report = withContext(Dispatchers.Default) { Report.make(period, library, tags, who) }
    }
    val tracksLimit = rememberSaveable(period) { mutableIntStateOf(5) }
    val artistsLimit = rememberSaveable(period) { mutableIntStateOf(5) }
    val albumsLimit = rememberSaveable(period) { mutableIntStateOf(5) }
    var picked by remember(period) { mutableIntStateOf(-1) }
    val c = MaterialTheme.colorScheme
    val open = LocalOpen.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottom.current)) {
        item(key = "head") {
            Text("Статистика", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp), style = MaterialTheme.typography.displaySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
                listOf("Неделя", "Месяц", "Год", "Всё").forEachIndexed { i, name -> Pill(name, period == i) { period = i } }
            }
        }
        val r = report ?: return@LazyColumn
        val n = r.numbers
        if (r.since == null) {
            item(key = "empty") {
                Message("Пока нечего считать", "Включи музыку, и здесь появятся цифры. Считается только реально прослушанное время", Modifier.heightIn(max = 360.dp))
                GroupRow(0, 1, "Перенести статистику", "Из плагина Max Music Stats или с другого телефона", onClick = { open("transfer") }, leading = { Badge(Icons.Rounded.SyncAlt) })
            }
            return@LazyColumn
        }
        item(key = "total") {
            Spacer(Modifier.height(8.dp))
            Card(c.primaryContainer) {
                val soft = c.onPrimaryContainer.copy(alpha = 0.75f)
                val bar = r.bars.getOrNull(picked)
                Text(bar?.detail ?: "Прослушано", style = MaterialTheme.typography.titleMedium, color = soft)
                Text(hours(bar?.ms ?: n.totalMs), style = MaterialTheme.typography.displayMedium, color = c.onPrimaryContainer, maxLines = 1)
                n.beforeMs?.let { before ->
                    val percent = ((n.totalMs - before) * 100 / before).toInt()
                    val ago = when (r.period) { 0 -> "за неделю до этого"; 1 -> "за 30 дней до этого"; else -> "за год до этого" }
                    Text(if (percent == 0) "Столько же, сколько $ago" else "На ${abs(percent)}% ${if (percent > 0) "больше" else "меньше"}, чем $ago", style = MaterialTheme.typography.bodyMedium, color = soft)
                }
                Chart(r.bars, picked) { picked = if (picked == it) -1 else it }
            }
        }
        item(key = "numbers") {
            Pair2({ Number("${n.counted}", "прослушиваний", c.secondaryContainer, c.onSecondaryContainer, it) }, { Number("${n.streak}", if (n.streak in 1..<n.bestStreak || n.streak == 0) "дней подряд, рекорд ${n.bestStreak}" else "дней подряд, это рекорд", c.tertiaryContainer, c.onTertiaryContainer, it) })
            Pair2({ Number("${n.tracks}", "разных треков", c.surfaceContainer, c.onSurface, it) }, { Number("${n.artists}", "исполнителей", c.surfaceContainer, c.onSurface, it) })
            Pair2({ Number(hours(n.perDayMs), "в среднем за день", c.surfaceContainer, c.onSurface, it) }, { Number("${n.skippedPercent}%", "пропущено раньше половины", c.surfaceContainer, c.onSurface, it) })
            n.bestDay?.let { (day, ms) -> Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Number(hours(ms), "самый музыкальный день: ${day.pretty()}", c.surfaceContainer, c.onSurface, Modifier.fillMaxWidth()) } }
        }
        top("Любимые треки", r.tracks, tracksLimit, RoundedCornerShape(16.dp)) { row -> if (row.track != null) Origin.play(row.track, "") else open("artist/${who.of(row.key.second, row.key.first).first()}") }
        top("Любимые исполнители", r.artists, artistsLimit, CircleShape) { row -> open("artist/${row.key.first}") }
        top("Любимые альбомы", r.albums, albumsLimit, RoundedCornerShape(16.dp)) { row ->
            Shelf.albums(library, tags).find { a -> a.tracks.any { it.uniqueId == row.track?.uniqueId } }?.let { open("album/${it.key}") }
        }
        item(key = "when") {
            Heading("Когда ты слушаешь")
            val hour = n.byHour.indices.maxBy { n.byHour[it] }
            val part = when (hour) { in 5..11 -> "утром"; in 12..17 -> "днём"; in 18..22 -> "вечером"; else -> "ночью" }
            if (n.byHour.any { it > 0 }) Card(c.surfaceContainer) {
                Text("Чаще всего $part, около $hour:00", style = MaterialTheme.typography.titleMedium)
                Chart(n.byHour.mapIndexed { i, ms -> Bar(if (i % 6 == 0) "$i:00" else "", ms, "") }, hour, c.onSurface)
            }
            Card(c.surfaceContainer) {
                val best = n.byWeekday.indices.maxBy { n.byWeekday[it] }
                Text("Любимый день: " + DayOfWeek.of(best + 1).getDisplayName(TextStyle.FULL_STANDALONE, RU), style = MaterialTheme.typography.titleMedium)
                Chart(n.byWeekday.mapIndexed { i, ms -> Bar(DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT, RU), ms, "") }, best, c.onSurface)
            }
        }
        item(key = "rest") {
            if (n.newArtists.isNotEmpty()) {
                Heading("Новые для тебя")
                Card(c.tertiaryContainer) {
                    Text("${n.newArtists.size}", style = MaterialTheme.typography.headlineLarge, color = c.onTertiaryContainer)
                    Text("Впервые за этот период: " + n.newArtists.take(6).joinToString() + if (n.newArtists.size > 6) " и другие" else "", style = MaterialTheme.typography.bodyMedium, color = c.onTertiaryContainer)
                }
            }
            Heading("Всё, что играло")
            GroupRow(0, 2, "История", "По дням, с ${r.since.pretty()}", onClick = { open("history") }, leading = { Badge(Icons.Rounded.History) })
            GroupRow(1, 2, "Перенести статистику", "В плагин Max Music Stats, из него или на другой телефон", onClick = { open("transfer") }, leading = { Badge(Icons.Rounded.SyncAlt) })
        }
    }
}

private class HistoryDay(val day: LocalDate, val runs: List<Run>, val count: Int, val ms: Long)
private class HistoryPage(val days: List<HistoryDay>, val count: Int, val ms: Long)

private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

/** Все прослушивания по дням. Повторы подряд склеены в одну строку и раскрываются по нажатию. */
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val track by remember { Playback.state.map { it.track?.key }.distinctUntilChanged() }.collectAsState(null)
    val changes by History.changes.collectAsState()
    val library by Library.tracks.collectAsState()
    val byName = remember(library) { library.associateBy { it.artist to it.title } }
    var span by rememberSaveable { mutableIntStateOf(0) } // 0 всё, 1 сегодня, 2 вчера, 3 неделя, 4 месяц, 5 выбранный день
    var chosen by rememberSaveable { mutableLongStateOf(0L) }
    var query by rememberSaveable { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    val opened = remember { mutableStateListOf<Long>() }
    val all by produceState<List<Pair<LocalDate, List<Play>>>?>(null, track, changes) {
        value = withContext(Dispatchers.IO) { History.since(0).asReversed().groupBy { it.day() }.toList() }
    }
    val today = LocalDate.now()
    val page by produceState<HistoryPage?>(null, all, span, chosen, query, today) {
        val source = all ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val terms = searchTerms(query)
            val days = source.filter { (day, _) ->
                when (span) {
                    1 -> day == today
                    2 -> day == today.minusDays(1)
                    3 -> day >= today.minusDays(6)
                    4 -> day >= today.minusDays(29)
                    5 -> day.toEpochDay() == chosen
                    else -> true
                }
            }.mapNotNull { (day, plays) ->
                val fit = if (terms.isEmpty()) plays else plays.filter { matches(it.title, terms).isNotEmpty() || matches(it.artist, terms).isNotEmpty() }
                if (fit.isEmpty()) null else HistoryDay(day, Run.of(fit), fit.size, fit.sumOf { it.listenedMs })
            }
            HistoryPage(days, days.sumOf { it.count }, days.sumOf { it.ms })
        }
    }
    val list = rememberLazyListState()
    var shown by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(span, chosen, query) { val now = "$span $chosen $query"; if (shown.isNotEmpty() && shown != now) list.scrollToItem(0); shown = now }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Header("История", onBack)
        SearchField(query, "Трек или исполнитель", Modifier.padding(horizontal = 16.dp)) { query = it }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
            listOf("Всё", "Сегодня", "Вчера", "Неделя", "Месяц").forEachIndexed { i, name -> Pill(name, span == i) { span = i } }
            Pill(if (span == 5) LocalDate.ofEpochDay(chosen).pretty() else "Выбрать день", span == 5) { choosing = true }
        }
        val p = page ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = LocalBottom.current + 24.dp)) {
            if (p.days.isEmpty()) item(key = "empty") { Message("Ничего не нашлось", if (query.isNotBlank()) "Попробуй написать иначе или выбрать другие дни" else "В эти дни музыка не играла", Modifier.fillParentMaxHeight(0.6f)) }
            else if (p.days.size > 1) item(key = "sum") {
                Text("${plural(p.count, "прослушивание", "прослушивания", "прослушиваний")} · ${hours(p.ms)}", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.days.forEach { d ->
                item(key = d.day.toString()) {
                    Heading((when (d.day) { today -> "Сегодня"; today.minusDays(1) -> "Вчера"; else -> d.day.pretty() }) + " · " + hours(d.ms))
                }
                itemsIndexed(d.runs, key = { _, r -> r.first.id }) { i, r -> RunRow(r, i, d.runs.size, byName[r.last.artist to r.last.title], r.first.id in opened) { if (!opened.remove(r.first.id)) opened += r.first.id } }
            }
        }
    }
    if (choosing) DayPicker(all.orEmpty().mapTo(HashSet()) { it.first.toEpochDay() }, if (span == 5) chosen else null, { choosing = false }) { chosen = it; span = 5 }
}

@Composable
private fun RunRow(r: Run, i: Int, count: Int, t: Track?, open: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val many = r.plays.size > 1
    val at = when {
        !r.last.timed -> "из файла"
        many -> "${clock(r.first.startedAt)}–${clock(r.endedAt)}"
        else -> clock(r.last.startedAt)
    }
    val tail = if (many) " · " + (if (r.listenedMs < 60_000) "${r.listenedMs / 1000} сек" else hours(r.listenedMs)) else if (r.last.counted) "" else " · не дослушано"
    Column(Modifier.animateContentSize()) {
        GroupRow(i, count, r.last.title, "${r.last.artist} · $at$tail", onClick = { if (many) onToggle() else t?.let { Origin.play(it, r.last.origin) } },
            leading = { if (t != null) Cover(t, RoundedCornerShape(16.dp), Modifier.size(48.dp)) else Badge(Icons.Rounded.MusicNote, RoundedCornerShape(16.dp), size = 48.dp) },
            trailing = if (!many) null else { {
                Row(Modifier.padding(end = 10.dp).clip(CircleShape).background(c.secondaryContainer).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("×${r.plays.size}", style = MaterialTheme.typography.labelLarge, color = c.onSecondaryContainer)
                    Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Свернуть" else "Развернуть", Modifier.size(20.dp), c.onSecondaryContainer)
                }
            } })
        if (many && open) Column(Modifier.padding(start = 90.dp, end = 32.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
            if (t != null) Text("Включить", Modifier.clip(CircleShape).clickable { Origin.play(t, r.last.origin) }.background(c.primary).padding(horizontal = 16.dp, vertical = 8.dp), color = c.onPrimary, style = MaterialTheme.typography.labelLarge)
            r.plays.forEach { p ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(if (p.timed) clock(p.startedAt) else "из файла", style = MaterialTheme.typography.bodyMedium)
                    Text(time(p.listenedMs) + if (p.counted) "" else " · не дослушано", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

/** Календарь. Выбрать можно только дни, когда играла музыка. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(days: Set<Long>, now: Long?, onClose: () -> Unit, onPick: (Long) -> Unit) {
    val day = 86_400_000L
    val years = (days.minOrNull() ?: LocalDate.now().toEpochDay()).let { LocalDate.ofEpochDay(it).year }..LocalDate.now().year
    val state = rememberDatePickerState(initialSelectedDateMillis = (now ?: days.maxOrNull())?.let { it * day }, yearRange = years, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = Math.floorDiv(utcTimeMillis, day) in days
        override fun isSelectableYear(year: Int) = year in years
    })
    DatePickerDialog(onClose, { TextButton({ state.selectedDateMillis?.let { onPick(Math.floorDiv(it, day)) }; onClose() }, enabled = state.selectedDateMillis != null) { Text("Показать") } },
        dismissButton = { TextButton(onClose) { Text("Отмена") } }) { DatePicker(state, title = { Box(Modifier.height(20.dp)) }, showModeToggle = false) }
}

@Composable
private fun Card(back: Color, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(back).padding(22.dp), content = content)

/** Две плитки одной высоты. */
@Composable
private fun Pair2(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) =
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
        left(Modifier.weight(1f).fillMaxHeight()); right(Modifier.weight(1f).fillMaxHeight())
    }

@Composable
private fun Number(value: String, label: String, back: Color, front: Color, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(28.dp)).background(back).padding(20.dp)) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = front, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = front.copy(alpha = 0.75f))
    }

/** strong: выделенный столбик, остальные тогда бледнее. */
@Composable
private fun Chart(bars: List<Bar>, strong: Int, front: Color = MaterialTheme.colorScheme.onPrimaryContainer, onPick: ((Int) -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val max = bars.maxOf { it.ms }.coerceAtLeast(1)
    val gap = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp)
    Row(Modifier.fillMaxWidth().padding(top = 20.dp).height(120.dp), gap, Alignment.Bottom) {
        bars.forEachIndexed { i, b ->
            Box(Modifier.weight(1f).fillMaxHeight().then(if (onPick != null) Modifier.clickable(remember { MutableInteractionSource() }, null) { onPick(i) } else Modifier), Alignment.BottomCenter) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight((b.ms.toFloat() / max).coerceAtLeast(0.05f)).clip(RoundedCornerShape(if (bars.size > 12) 4.dp else 12.dp))
                        .background(if (b.ms > 0) c.primary.copy(alpha = if (strong < 0 || strong == i) 1f else 0.4f) else front.copy(alpha = 0.15f))
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), gap) {
        bars.forEach { b ->
            Box(Modifier.weight(1f), Alignment.Center) {
                Text(b.label, Modifier.wrapContentWidth(unbounded = true), style = MaterialTheme.typography.labelMedium, color = front.copy(alpha = 0.75f), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Топ с обложками. Картинка из библиотеки, если такой трек там есть. */
private fun LazyListScope.top(title: String, all: List<TopRow>, limit: MutableIntState, shape: Shape, onClick: (TopRow) -> Unit) {
    if (all.isEmpty()) return
    item(key = title) { Heading(title) }
    val rows = all.take(limit.intValue)
    itemsIndexed(rows, key = { i, _ -> "$title $i" }) { i, row ->
        GroupRow(
            i, rows.size, row.key.first, listOf(row.key.second, plural(row.count, "раз", "раза", "раз"), hours(row.ms)).filter { it.isNotEmpty() }.joinToString(" · "),
            onClick = { onClick(row) },
            leading = { if (row.track != null) Cover(row.track, shape, Modifier.size(52.dp)) else Badge(Icons.Rounded.MusicNote, shape, size = 52.dp) },
            trailing = { Text("${i + 1}", Modifier.padding(end = 18.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) },
        )
    }
    if (all.size > 5) item(key = "$title more") {
        TextButton({ limit.intValue = if (limit.intValue == 5) 50 else 5 }, Modifier.padding(horizontal = 12.dp)) { Text(if (limit.intValue == 5) "Показать больше" else "Свернуть") }
    }
}
