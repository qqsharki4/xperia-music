package icu.xperia.music.ui

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Lyrics
import icu.xperia.music.data.LyricsSource
import icu.xperia.music.data.LyricsStore
import icu.xperia.music.data.LyricsWeb
import icu.xperia.music.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Какой текст показывать у этого трека: спрашивает каждую базу и показывает, что в ней есть. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsPicker(track: Track, onClose: (picked: Boolean) -> Unit) = ModalBottomSheet({ onClose(false) }) {
    val scope = rememberCoroutineScope()
    val answers = remember(track.uniqueId) { mutableStateMapOf<LyricsSource, Result<Lyrics?>>() }
    val chosen by produceState<String?>(null, track.uniqueId) { value = LyricsStore.picked(track) }
    LaunchedEffect(track.uniqueId) {
        for (source in LyricsSource.entries) launch {
            answers[source] = try { Result.success(LyricsWeb.from(source, track.title, track.artist, track.durationSec)) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { Result.failure(e) }
        }
    }
    fun choose(l: Lyrics?) { scope.launch { LyricsStore.pick(track, l); onClose(true) } }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(4.dp)) {
        Text("Источник текста", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleLarge)
        Text("Только для «${track.title}»", Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Source("Авто", "Самый точный из найденных", "", chosen == null) { choose(null) }
        for (source in LyricsSource.entries) {
            val answer = answers[source]
            val l = answer?.getOrNull()
            val about = when {
                answer == null -> null
                answer.isFailure -> "Не отвечает"
                l == null -> "Текста нет"
                l.instrumental -> "Помечено как инструментал"
                l.exact -> "Время каждого слова"
                l.lines.isNotEmpty() -> "Время каждой строки"
                else -> "Без времени, листать самому"
            }
            val sample = l?.let { x -> x.lines.filter { !it.pause }.map { it.text }.ifEmpty { x.plain.lines().filter { it.isNotBlank() } }.take(2).joinToString(" / ") }.orEmpty()
            Source(source.title, about, sample, chosen == source.title, l?.let { { choose(it) } })
        }
    }
}

@Composable
private fun Source(name: String, about: String?, sample: String, on: Boolean, onClick: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) c.secondaryContainer else Color.Transparent)
            .clickable(enabled = onClick != null) { onClick?.invoke() }.padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, color = if (onClick == null) c.onSurfaceVariant else c.onSurface, style = t.titleMedium)
            Text(about ?: "Ищу…", color = c.onSurfaceVariant, style = t.bodyMedium)
            if (sample.isNotEmpty()) Text(sample, color = c.onSurfaceVariant, style = t.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (about == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else if (on) Icon(Icons.Rounded.Check, "Выбрано", tint = c.primary)
    }
}
