package icu.xperia.music.ui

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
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
    var items by remember { mutableStateOf<List<Found>>(emptyList()) }
    var page by remember { mutableStateOf<SearchPage?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val added = remember { mutableStateMapOf<String, Boolean>() } // false: отправляется, true: в чате

    suspend fun load(offset: String) {
        busy = true
        error = null
        try {
            val p = InlineSearch.search(query.trim(), offset)
            page = p
            items = (if (offset.isEmpty()) p.items else items + p.items).distinctBy { it.resultId }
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
        page = null
        added.clear()
        if (query.isBlank()) { items = emptyList(); error = null; busy = false; return@LaunchedEffect }
        delay(500)
        load("")
    }

    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().imePadding()) {
        Text("Поиск", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp), style = MaterialTheme.typography.displaySmall)
        SearchField(query, "Трек или исполнитель", Modifier.padding(horizontal = 16.dp)) { query = it }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (account.chats.size > 1) Box {
                Pill("В чат: ${account.target?.title}", false) { targets = true }
                DropdownMenu(targets, { targets = false }, shape = RoundedCornerShape(20.dp)) {
                    account.chats.forEach { m -> Item(m.title) { targets = false; Accounts.update(account.id) { it.copy(targetId = m.id) } } }
                }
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
                if (i == items.lastIndex && !page?.nextOffset.isNullOrEmpty()) LaunchedEffect(page) { load(page!!.nextOffset) }
                val t = f.track
                val active = t != null && t.key == state.track?.key
                GroupRow(
                    i, items.size, f.title, f.subtitle + t?.let { " · " + time(it.durationSec * 1000L) }.orEmpty(), selected = active,
                    onLongClick = t?.let { { addTo(listOf(it)) } },
                    onClick = {
                        if (t == null) add(f, true)
                        else {
                            val playable = items.mapNotNull { it.track }
                            Playback.tap(playable, playable.indexOf(t))
                        }
                    },
                    leading = { if (t != null) PlayingCover(t, active, state.playing) else Badge(Icons.Rounded.MusicNote, RoundedCornerShape(16.dp), size = 52.dp) },
                    trailing = {
                        val status = added[f.resultId]
                        Box(Modifier.padding(end = 8.dp).bouncy(CircleShape, enabled = status == null) { add(f, false) }
                            .background(if (status == true) c.primary else c.secondaryContainer).size(44.dp), Alignment.Center) {
                            when (status) {
                                null -> Icon(Icons.Rounded.Add, "Добавить в мою музыку", tint = c.onSecondaryContainer)
                                false -> LoadingIndicator(Modifier.size(32.dp))
                                true -> Icon(Icons.Rounded.Check, "Добавлено", tint = c.onPrimary)
                            }
                        }
                    },
                )
            }
        }
    }
}
