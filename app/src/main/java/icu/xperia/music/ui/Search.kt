package icu.xperia.music.ui

import icu.xperia.music.player.Origin
import icu.xperia.music.tg.Library
import icu.xperia.music.data.Owned
import android.os.SystemClock
import androidx.compose.material3.LoadingIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import icu.xperia.music.App
import icu.xperia.music.data.Prefs
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.Found
import icu.xperia.music.tg.InlineSearch
import icu.xperia.music.tg.SearchPage
import icu.xperia.music.tg.human
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Последняя выдача: переживает уход на другую вкладку, чтобы не искать заново. */
private object Results {
    var key = ""
    var at = 0L
    var items by mutableStateOf<List<Found>>(emptyList())
    var page by mutableStateOf<SearchPage?>(null)
    val added = mutableStateMapOf<String, Boolean>() // false: отправляется, true: в чате
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen() {
    val bot by Prefs.botName.collectAsState()
    val state by Playback.state.collectAsState()
    val account by Accounts.active.collectAsState()
    var targets by remember { mutableStateOf(false) }
    val toast = LocalToast.current
    val addTo = LocalAddTo.current
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = Results.items
    val page = Results.page
    val added = Results.added
    val library by Library.tracks.collectAsState()
    val owned = remember(library) { Owned(library) }
    var again by remember { mutableStateOf<Found?>(null) } // уже есть, но хотят добавить ещё раз

    suspend fun load(offset: String) {
        busy = true
        error = null
        try {
            val p = InlineSearch.search(query.trim(), offset)
            Results.page = p
            Results.items = (if (offset.isEmpty()) p.items else Results.items + p.items).distinctBy { it.resultId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.human()
        }
        busy = false
    }

    // Добавление не должно обрываться, если уйти с экрана, поэтому область всего приложения
    fun add(f: Found, thenPlay: Boolean) {
        if (added[f.resultId] != null) return
        added[f.resultId] = false
        App.scope.launch(Dispatchers.Main) {
            try {
                val track = InlineSearch.addToChat(f)
                added[f.resultId] = true
                if (track == null) toast("Отправил в чат, но бот пока не прислал трек")
                else if (thenPlay) Playback.play(listOf(track), 0) else toast("Добавлено: ${Accounts.get(f.account)?.target?.title.orEmpty()}")
            } catch (e: Exception) {
                added.remove(f.resultId)
                toast(e.human())
            }
        }
    }

    LaunchedEffect(query, bot) {
        val key = "$bot/${account.id}/${query.trim()}"
        // Старая выдача у бота со временем протухает, и трек из неё уже не добавить
        if (query.isNotBlank() && key == Results.key && SystemClock.elapsedRealtime() - Results.at < 10 * 60_000) { busy = false; return@LaunchedEffect }
        Results.key = ""
        Results.page = null
        added.clear()
        if (query.isBlank()) { Results.items = emptyList(); error = null; busy = false; return@LaunchedEffect }
        delay(500)
        load("")
        if (error == null) { Results.key = key; Results.at = SystemClock.elapsedRealtime() }
    }

    again?.let { f -> Confirm("Этот трек у тебя уже есть", "«${f.subtitle} - ${f.title}» лежит в твоей музыке. Всё равно добавить ещё раз?", "Добавить", { again = null }) { add(f, false) } }

    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().imePadding()) {
        Text("Поиск", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp), style = MaterialTheme.typography.displaySmall)
        SearchField(query, "Трек или исполнитель", Modifier.padding(horizontal = 16.dp)) { query = it }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (account.chats.size > 1) Box {
                Pill("В чат: ${account.target?.title}", false) { targets = true }
                Menu(targets, { targets = false }) { MenuGroup {
                    account.chats.forEach { m -> Item(m.title, selected = account.targetId == m.id) { targets = false; Accounts.update(account.id) { it.copy(targetId = m.id) } } }
                } }
            }
            page?.botButton?.let { Pill(it, true) { context.openLink("https://t.me/$bot") } }
        }
        if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        error?.let { Text(it, Modifier.padding(20.dp), color = c.error) }
        when {
            query.isBlank() -> Message("Что послушаем?", "Ищу через @$bot. Нажми на трек, чтобы включить, или «+», чтобы сохранить себе")
            page != null && items.isEmpty() && !busy && error == null -> Message("Ничего не нашлось", "Попробуй написать иначе")
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = LocalBottom.current)) {
            itemsIndexed(items, key = { _, f -> f.resultId }) { i, f ->
                if (i == items.lastIndex && !page?.nextOffset.isNullOrEmpty()) LaunchedEffect(page) { page?.nextOffset?.let { load(it) } }
                val t = f.track
                val own = if (t != null) owned.find(t) else owned.find(f.title, f.subtitle)
                val active = state.track != null && (t?.key == state.track?.key || own?.key == state.track?.key)
                GroupRow(
                    i, items.size, f.title, f.subtitle + t?.let { " · " + time(it.durationSec * 1000L) }.orEmpty(), selected = active,
                    onLongClick = t?.let { { addTo(listOf(it)) } },
                    onClick = {
                        if (t == null) { if (own != null) Origin.play(own, "") else add(f, true) }
                        else {
                            val playable = items.mapNotNull { it.track }
                            Playback.tap(playable, playable.indexOf(t))
                        }
                    },
                    leading = { if (t != null) PlayingCover(t, active, state.active) else Badge(Icons.Rounded.MusicNote, RoundedCornerShape(16.dp), size = 52.dp) },
                    trailing = {
                        val status = added[f.resultId] ?: if (own != null) true else null
                        Box(Modifier.padding(end = 8.dp).bouncy(CircleShape, enabled = added[f.resultId] == null) { if (own != null) again = f else add(f, false) }
                            .background(if (status == true) c.primary else c.secondaryContainer).size(44.dp), Alignment.Center) {
                            when (status) {
                                null -> Icon(Icons.Rounded.Add, "Добавить в мою музыку", tint = c.onSecondaryContainer)
                                false -> LoadingIndicator(Modifier.size(32.dp))
                                true -> Icon(Icons.Rounded.Check, if (own != null) "Уже в моей музыке" else "Добавлено", tint = c.onPrimary)
                            }
                        }
                    },
                )
            }
        }
    }
}
