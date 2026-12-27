package icu.xperia.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Prefs
import icu.xperia.music.tg.Chats
import icu.xperia.music.tg.human
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** «Моя музыка где»: выбор чата из списка, поиском или по ID. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPicker(onDone: () -> Unit, onBack: (() -> Unit)?) {
    BackHandler(onBack != null) { onBack?.invoke() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var chats by remember { mutableStateOf<List<TdApi.Chat>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val asId = query.trim().takeIf { it.toLongOrNull() != null && it.trimStart('-').length >= 5 }

    fun choose(chat: TdApi.Chat) {
        Prefs.setChat(chat.id, chat.title.ifEmpty { "Избранное" })
        onDone()
    }

    LaunchedEffect(query) {
        if (query.isNotEmpty()) delay(300)
        busy = true
        error = null
        try { chats = Chats.list(query.trim()) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.human() }
        busy = false
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Где моя музыка?") }, navigationIcon = {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        })
    }) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Text("Название или ID чата") }, singleLine = true,
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            LazyColumn {
                if (asId != null) item {
                    ListItem(
                        headlineContent = { Text("Открыть по ID $asId") },
                        leadingContent = { Icon(Icons.Rounded.Tag, null) },
                        modifier = Modifier.clickable {
                            scope.launch {
                                busy = true
                                error = null
                                try { choose(Chats.byId(asId)) } catch (e: Exception) { error = e.human() }
                                busy = false
                            }
                        },
                    )
                }
                items(chats, key = { it.id }) { chat ->
                    val kind = when (val t = chat.type) {
                        is TdApi.ChatTypeSupergroup -> if (t.isChannel) "Канал" else "Группа"
                        is TdApi.ChatTypeBasicGroup -> "Группа"
                        else -> "Личный чат"
                    }
                    ListItem(
                        headlineContent = { Text(chat.title.ifEmpty { "Без названия" }, maxLines = 1) },
                        supportingContent = { Text("$kind · ${chat.id}") },
                        modifier = Modifier.clickable { choose(chat) },
                    )
                }
            }
        }
    }
}
