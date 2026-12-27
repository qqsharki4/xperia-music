package icu.xperia.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import icu.xperia.music.BuildConfig
import icu.xperia.music.data.Prefs
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Td
import icu.xperia.music.tg.human
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@Composable
fun SettingsScreen() {
    var screen by remember { mutableStateOf("") }
    when (screen) {
        "chat" -> return ChatPicker({ screen = "" }) { screen = "" }
        "plugins" -> return PluginsScreen { screen = "" }
        "proxy" -> return ProxyScreen { screen = "" }
    }
    val chat by Prefs.chatTitle.collectAsState()
    val bot by Prefs.botName.collectAsState()
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf("") }
    var cacheVersion by remember { mutableIntStateOf(0) }
    var cache by remember { mutableStateOf("считаю…") }
    var me by remember { mutableStateOf("") }
    LaunchedEffect(cacheVersion) {
        runCatching { cache = "Занято ${Td.send(TdApi.GetStorageStatisticsFast()).filesSize / 1_000_000} МБ. Это скачанные треки, они играют без сети" }
        runCatching { Td.send(TdApi.GetMe()).let { me = "${it.firstName} ${it.lastName}".trim() } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Настройки", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium)
        Row("Где моя музыка", chat, Icons.Rounded.LibraryMusic) { screen = "chat" }
        Row("Бот для поиска", "@$bot", Icons.Rounded.SmartToy) { dialog = "bot" }
        Row("Прокси", "MTProto, SOCKS5, HTTP", Icons.Rounded.VpnKey) { screen = "proxy" }
        Row("Плагины", "Скробблеры и всё, что напишут на Python", Icons.Rounded.Extension) { screen = "plugins" }
        Row("Очистить скачанное", cache, Icons.Rounded.CleaningServices) { dialog = "cache" }
        Row("Выйти из аккаунта", me, Icons.AutoMirrored.Rounded.Logout) { dialog = "logout" }
        Text("Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    when (dialog) {
        "bot" -> {
            var name by remember { mutableStateOf(bot) }
            AlertDialog(
                onDismissRequest = { dialog = "" }, title = { Text("Бот для поиска") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true, prefix = { Text("@") }, supportingText = { Text("Любой инлайн-бот, который отдаёт музыку") }) },
                confirmButton = { TextButton({ Prefs.setBot(name); dialog = "" }) { Text("Сохранить") } },
                dismissButton = { TextButton({ dialog = "" }) { Text("Отмена") } },
            )
        }
        "cache" -> Confirm("Удалить скачанные файлы?", "Музыка в чате останется, при прослушивании скачается заново.", "Удалить", { dialog = "" }) {
            Playback.stop()
            scope.launch {
                try {
                    Td.send(TdApi.OptimizeStorage(0, 0, 0, 0, null, null, null, false, 0))
                    toast("Очищено")
                } catch (e: Exception) { toast(e.human()) }
                cacheVersion++
            }
        }
        "logout" -> Confirm("Выйти из аккаунта?", "Сессия и скачанные файлы удалятся с телефона. Статистика останется.", "Выйти", { dialog = "" }) {
            Playback.stop()
            Prefs.setChat(0, "")
            Td.post(TdApi.LogOut())
        }
    }
}

@Composable
private fun Row(title: String, text: String, icon: ImageVector, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(title) }, supportingContent = { Text(text) }, leadingContent = { Icon(icon, null) },
    modifier = Modifier.clickable(onClick = onClick),
)

@Composable
fun Confirm(title: String, text: String, action: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(action) } },
    dismissButton = { TextButton(onClose) { Text("Отмена") } },
)
