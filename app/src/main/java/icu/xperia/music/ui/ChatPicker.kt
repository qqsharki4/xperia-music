package icu.xperia.music.ui

import androidx.compose.foundation.layout.statusBarsPadding
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.Chats
import icu.xperia.music.tg.MusicChat
import icu.xperia.music.tg.human
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi

/** «Моя музыка где»: один или несколько чатов. Поиск по названию, по ID и по наличию музыки. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatPicker(first: Boolean, onDone: () -> Unit) {
    val td = LocalTd.current
    val account by Accounts.active.collectAsState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var onlyMusic by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf<List<TdApi.Chat>>(emptyList()) }
    var music by remember { mutableStateOf<List<TdApi.Chat>?>(null) }
    var server by remember { mutableStateOf<List<TdApi.Chat>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val counts = remember { mutableStateMapOf<Long, Int>() }
    val limit = remember { Semaphore(3) }
    val asId = query.trim().takeIf { it.toLongOrNull() != null && it.trimStart('-').length >= 5 }
    val selected = account.chats.map { it.id }.toSet()

    fun toggle(chat: MusicChat) {
        if (!first && selected == setOf(chat.id)) error = "Нужен хотя бы один чат. Сначала отметь другой"
        else { error = null; Accounts.toggleChat(account.id, chat) }
    }

    suspend fun guarded(block: suspend () -> Unit) {
        busy = true
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.human() }
        busy = false
    }

    LaunchedEffect(Unit) { guarded { Chats.all(td).collect { all = it } } }
    LaunchedEffect(onlyMusic) { if (onlyMusic && music == null) guarded { music = Chats.withMusic(td) } }
    LaunchedEffect(query) {
        server = emptyList()
        if (query.trim().length < 2) return@LaunchedEffect
        delay(400)
        server = try { Chats.onServer(td, query.trim()) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    val base = if (onlyMusic) music.orEmpty() else (all + server).distinctBy { it.id }
    val shown = remember(base, query, selected) { Chats.filter(base, query).filterNot { it.id in selected } }
    val picked = account.chats.filter { query.isBlank() || it.title.contains(query.trim(), true) }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                if (first) {
                    Text("Где твоя музыка?", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp), style = MaterialTheme.typography.displaySmall)
                    Text("Отметь чаты и каналы с треками. Потом их можно поменять в настройках", Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Header("Где моя музыка?", onDone)
            }
        },
        bottomBar = {
            if (first) Box(Modifier.navigationBarsPadding().padding(vertical = 16.dp)) {
                BigButton(if (selected.isEmpty()) "Отметь хотя бы один чат" else "Готово, ${plural(selected.size, "чат", "чата", "чатов")}", selected.isNotEmpty(), onClick = onDone)
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            SearchField(query, "Название или ID чата", Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { query = it }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp)) {
                Pill("Все чаты", !onlyMusic) { onlyMusic = false }
                Pill("Где есть музыка", onlyMusic) { onlyMusic = true }
            }
            if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
            error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.fillMaxSize()) {
                if (picked.isNotEmpty()) item {
                    Heading("Выбрано")
                    if (account.chats.size > 1) Text("В чат со звездой падают новые треки", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(picked, key = { _, m -> "p${m.id}" }) { i, m ->
                    LaunchedCount(m.id, counts, limit)
                    GroupRow(
                        i, picked.size, m.title, musicLabel("", counts[m.id]), selected = true, onClick = { toggle(m) },
                        leading = { Badge(Icons.Rounded.Check, color = MaterialTheme.colorScheme.primary, tint = MaterialTheme.colorScheme.onPrimary) },
                        trailing = {
                            if (account.chats.size > 1) IconButton({ Accounts.update(account.id) { it.copy(targetId = m.id) } }) {
                                Icon(if (account.target?.id == m.id) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Добавлять новые треки сюда",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        },
                    )
                }
                if (picked.isNotEmpty() && shown.isNotEmpty()) item { Heading("Остальные") }
                if (asId != null) item {
                    GroupRow(0, 1, "Добавить чат с ID $asId", "", leading = { Badge(Icons.Rounded.Tag) }, onClick = {
                        scope.launch {
                            error = null
                            guarded {
                                val found = Chats.byId(td, asId)
                                if (found.id !in selected) Accounts.toggleChat(account.id, found.asMusic())
                                query = ""
                            }
                        }
                    })
                }
                itemsIndexed(shown, key = { _, chat -> chat.id }) { i, chat ->
                    val kind = when (val t = chat.type) {
                        is TdApi.ChatTypeSupergroup -> if (t.isChannel) "Канал" else "Группа"
                        is TdApi.ChatTypeBasicGroup -> "Группа"
                        else -> "Личный чат"
                    }
                    LaunchedCount(chat.id, counts, limit)
                    GroupRow(i, shown.size, chat.asMusic().title, musicLabel(kind, counts[chat.id]), leading = { Avatar(chat) }, onClick = { toggle(chat.asMusic()) })
                }
                if (!busy && shown.isEmpty() && picked.isEmpty() && asId == null) item { Text("Ничего не нашлось", Modifier.padding(16.dp)) }
            }
        }
    }
}

private fun TdApi.Chat.asMusic() = MusicChat(id, title.ifEmpty { "Без названия" })

private fun musicLabel(kind: String, n: Int?): String {
    val music = when (n) { null -> ""; 0 -> "музыки нет"; else -> plural(n, "трек", "трека", "треков") }
    return listOf(kind, music).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "…" }
}

/** Сколько треков в чате. Спрашиваем только для строк, на которых задержались при прокрутке. */
@Composable
private fun LaunchedCount(chatId: Long, counts: MutableMap<Long, Int>, limit: Semaphore) {
    val td = LocalTd.current
    LaunchedEffect(chatId) {
        if (chatId in counts) return@LaunchedEffect
        delay(400)
        limit.withPermit { runCatching { Chats.musicCount(td, chatId) }.onSuccess { counts[chatId] = it } }
    }
}

@Composable
private fun Avatar(chat: TdApi.Chat) {
    val td = LocalTd.current
    val image by produceState<ImageBitmap?>(null, chat.id) {
        val file = chat.photo?.small ?: return@produceState
        value = withContext(Dispatchers.IO) { td.download(file)?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
    }
    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
        val current = image
        if (current != null) Image(current, null, Modifier.fillMaxSize())
        else Text(chat.title.take(1).uppercase(), color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
