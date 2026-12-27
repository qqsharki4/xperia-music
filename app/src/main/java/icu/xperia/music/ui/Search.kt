package icu.xperia.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
fun SearchScreen() {
    val bot by Prefs.botName.collectAsState()
    val state by Playback.state.collectAsState()
    val account by Accounts.active.collectAsState()
    var targets by remember { mutableStateOf(false) }
    val toast = LocalToast.current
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

    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(16.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Искать через @$bot") },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Очистить") } },
        )
        if (account.chats.size > 1) Box(Modifier.padding(horizontal = 8.dp)) {
            TextButton({ targets = true }) { Text("Добавлять в: ${account.target?.title}") }
            DropdownMenu(targets, { targets = false }) {
                account.chats.forEach { c -> Item(c.title) { targets = false; Accounts.update(account.id) { it.copy(targetId = c.id) } } }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        page?.botButton?.let { TextButton({ context.openLink("https://t.me/$bot") }, Modifier.padding(horizontal = 8.dp)) { Text(it) } }
        if (page != null && items.isEmpty() && !busy && error == null) Text("Бот ничего не нашёл", Modifier.padding(16.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(items, key = { _, f -> f.resultId }) { i, f ->
                if (i == items.lastIndex && !page?.nextOffset.isNullOrEmpty()) LaunchedEffect(page) { load(page!!.nextOffset) }
                val t = f.track
                ListItem(
                    headlineContent = { Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (t != null && t.key == state.track?.key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    supportingContent = {
                        val length = t?.let { " · " + time(it.durationSec * 1000L) }.orEmpty()
                        Text(f.subtitle + length, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = {
                        if (t != null) Cover(t, RoundedCornerShape(12.dp), Modifier.size(48.dp))
                        else Icon(Icons.Rounded.MusicNote, null, Modifier.size(48.dp).padding(12.dp))
                    },
                    trailingContent = {
                        when (added[f.resultId]) {
                            null -> IconButton({ add(f, false) }) { Icon(Icons.Rounded.Add, "Добавить в мою музыку") }
                            false -> CircularProgressIndicator(Modifier.size(24.dp))
                            true -> Icon(Icons.Rounded.Check, "Добавлено")
                        }
                    },
                    modifier = Modifier.clickable {
                        if (t == null) add(f, true)
                        else {
                            val playable = items.mapNotNull { it.track }
                            Playback.play(playable, playable.indexOf(t))
                        }
                    },
                )
            }
        }
    }
}
