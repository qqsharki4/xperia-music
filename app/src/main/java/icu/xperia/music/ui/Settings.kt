package icu.xperia.music.ui

import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.MoveUp
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import icu.xperia.music.BuildConfig
import icu.xperia.music.data.Prefs
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.human
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(open: (String) -> Unit) {
    val td = LocalTd.current
    val account by Accounts.active.collectAsState()
    val all by Accounts.list.collectAsState()
    val adding by Accounts.adding.collectAsState()
    val accounts = all.filter { it.id != adding } // куда ещё не вошли, того в списке нет
    val bot by Prefs.botName.collectAsState()
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf("") }
    var cacheVersion by remember { mutableIntStateOf(0) }
    var cache by remember { mutableStateOf("считаю…") }
    LaunchedEffect(cacheVersion) {
        runCatching { cache = "Занято ${td.send(TdApi.GetStorageStatisticsFast()).filesSize / 1_000_000} МБ, играет без сети" }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current)) {
        Text("Настройки", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), style = MaterialTheme.typography.displaySmall)
        Heading("Аккаунты")
        accounts.forEachIndexed { i, a ->
            val on = a.id == account.id
            GroupRow(
                i, accounts.size + 1, a.label, "api_id ${if (a.hasApi) a.apiId else "не указан"} · ${plural(a.chats.size, "чат", "чата", "чатов")} с музыкой",
                selected = on, onClick = { if (!on) { Accounts.backToSettings = true; Accounts.switchTo(a.id) } },
                leading = {
                    val c = MaterialTheme.colorScheme
                    Box(Modifier.size(44.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(if (on) c.primary else c.secondaryContainer), Alignment.Center) {
                        Text(a.label.take(1).uppercase(), color = if (on) c.onPrimary else c.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
                    }
                },
                trailing = { if (on) Icon(Icons.Rounded.Check, "Выбран", Modifier.padding(end = 16.dp), MaterialTheme.colorScheme.onPrimaryContainer) },
            )
        }
        Row(accounts.size, accounts.size + 1, "Добавить аккаунт", "По номеру телефона или QR-коду", Icons.Rounded.PersonAdd) { Accounts.add() }
        Heading("Музыка")
        Row(0, 5, "Где моя музыка", account.chats.joinToString { it.title }.ifEmpty { "Чаты не выбраны" }, Icons.Rounded.LibraryMusic) { open("chat") }
        Row(1, 5, "Бот для поиска", "@$bot", Icons.Rounded.SmartToy) { dialog = "bot" }
        Row(2, 5, "Плагины", "Скробблеры и всё, что напишут на Python", Icons.Rounded.Extension) { open("plugins") }
        Row(3, 5, "Перенос статистики", "Max Music Stats и другой телефон", Icons.Rounded.SyncAlt) { open("transfer") }
        Row(4, 5, "Очередь", "Что играет после «Играть следующим»", Icons.AutoMirrored.Rounded.QueueMusic) { dialog = "queue" }
        Heading("Вид")
        Row(0, 4, "Оформление", "Тема, цвета, иконка, карточки, фон плеера", Icons.Rounded.Palette) { open("look") }
        Row(1, 4, "Главная", "Какие блоки стоят над списком треков", Icons.Rounded.DashboardCustomize) { open("home") }
        Row(2, 4, "Страница исполнителя", "Как показывать альбомы", Icons.Rounded.Person) { dialog = "artist" }
        Row(3, 4, "Виджеты", "Плеер и статистика на рабочем столе", Icons.Rounded.Widgets) { open("widgets") }
        Heading("Связь и память")
        Row(0, 4, "Прокси", "Только для «${account.label}»", Icons.Rounded.VpnKey) { open("proxy") }
        Row(1, 4, "Полный перенос", "Аккаунты, настройки и статистика в одном файле", Icons.Rounded.MoveUp) { open("move") }
        Row(2, 4, "Очистить скачанное", cache, Icons.Rounded.CleaningServices) { dialog = "cache" }
        Row(3, 4, "Выйти из аккаунта", account.label, Icons.AutoMirrored.Rounded.Logout) { dialog = "logout" }
        Text("Omut ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Modifier.padding(20.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    when (dialog) {
        "queue" -> QueueSettings { dialog = "" }
        "artist" -> ArtistSettings { dialog = "" }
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
                    td.send(TdApi.OptimizeStorage(0, 0, 0, 0, null, null, null, false, 0))
                    toast("Очищено")
                } catch (e: Exception) { toast(e.human()) }
                cacheVersion++
            }
        }
        "logout" -> Confirm("Выйти из аккаунта?", "Сессия и скачанные файлы удалятся с телефона. Статистика останется.", "Выйти", { dialog = "" }) {
            Playback.stop()
            td.remove()
        }
    }
}

@Composable
private fun Row(index: Int, count: Int, title: String, text: String, icon: ImageVector, onClick: () -> Unit) =
    GroupRow(index, count, title, text, onClick = onClick, leading = { Badge(icon) })

@Composable
fun Confirm(title: String, text: String, action: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(action) } },
    dismissButton = { TextButton(onClose) { Text("Отмена") } },
)
