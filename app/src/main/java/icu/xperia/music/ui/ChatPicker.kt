package icu.xperia.music.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPicker(first: Boolean, onDone: () -> Unit) {
    BackHandler(!first, onDone)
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
            TopAppBar(title = { Text("Где моя музыка?") }, navigationIcon = {
                if (!first) IconButton(onDone) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
            })
        },
        bottomBar = {
            if (first) Button(onDone, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), enabled = selected.isNotEmpty()) {
                Text(if (selected.isEmpty()) "Отметь хотя бы один чат" else "Готово, чатов: ${selected.size}")
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Название или ID чата") }, singleLine = true, shape = RoundedCornerShape(28.dp),
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Очистить") } },
            )
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                FilterChip(!onlyMusic, { onlyMusic = false }, { Text("Все чаты") })
                FilterChip(onlyMusic, { onlyMusic = true }, { Text("Где есть музыка") })
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.fillMaxSize()) {
                if (picked.isNotEmpty()) item { Header(if (account.chats.size > 1) "Выбрано. Звезда: сюда добавляются новые треки" else "Выбрано") }
                items(picked, key = { "p${it.id}" }) { c ->
                    ListItem(
                        headlineContent = { Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { MusicCount(c.id, "", counts, limit) },
                        leadingContent = { Checkbox(true, null) },
                        trailingContent = {
                            if (account.chats.size > 1) IconButton({ Accounts.update(account.id) { it.copy(targetId = c.id) } }) {
                                val target = account.target?.id == c.id
                                Icon(if (target) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Добавлять новые треки сюда",
                                    tint = if (target) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        modifier = Modifier.clickable { toggle(c) },
                    )
                }
                if (picked.isNotEmpty() && shown.isNotEmpty()) item { Header("Остальные") }
                if (asId != null) item {
                    ListItem(
                        headlineContent = { Text("Добавить чат с ID $asId") },
                        leadingContent = { Icon(Icons.Rounded.Tag, null) },
                        modifier = Modifier.clickable {
                            scope.launch {
                                error = null
                                guarded {
                                    val c = Chats.byId(td, asId)
                                    if (c.id !in selected) Accounts.toggleChat(account.id, c.asMusic())
                                    query = ""
                                }
                            }
                        },
                    )
                }
                items(shown, key = { it.id }) { chat ->
                    val kind = when (val t = chat.type) {
                        is TdApi.ChatTypeSupergroup -> if (t.isChannel) "Канал" else "Группа"
                        is TdApi.ChatTypeBasicGroup -> "Группа"
                        else -> "Личный чат"
                    }
                    ListItem(
                        headlineContent = { Text(chat.asMusic().title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { MusicCount(chat.id, kind, counts, limit) },
                        leadingContent = { Avatar(chat) },
                        trailingContent = { Checkbox(false, null) },
                        modifier = Modifier.clickable { toggle(chat.asMusic()) },
                    )
                }
                if (!busy && shown.isEmpty() && picked.isEmpty() && asId == null) item { Text("Ничего не нашлось", Modifier.padding(16.dp)) }
            }
        }
    }
}

private fun TdApi.Chat.asMusic() = MusicChat(id, title.ifEmpty { "Без названия" })

@Composable
private fun Header(text: String) =
    Text(text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

/** Сколько треков в чате. Спрашиваем только для строк, на которых задержались при прокрутке. */
@Composable
private fun MusicCount(chatId: Long, prefix: String, counts: MutableMap<Long, Int>, limit: Semaphore) {
    val td = LocalTd.current
    LaunchedEffect(chatId) {
        if (chatId in counts) return@LaunchedEffect
        delay(400)
        limit.withPermit { runCatching { Chats.musicCount(td, chatId) }.onSuccess { counts[chatId] = it } }
    }
    val n = counts[chatId]
    val music = when (n) { null -> ""; 0 -> "музыки нет"; else -> "треков: $n" }
    Text(listOf(prefix, music).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "…" }, maxLines = 1)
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
