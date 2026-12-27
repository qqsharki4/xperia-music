package icu.xperia.music.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import icu.xperia.music.plugins.PluginHost
import icu.xperia.music.plugins.PluginInfo
import icu.xperia.music.plugins.PluginSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(onBack: () -> Unit) {
    val list by PluginHost.plugins.collectAsState()
    var openId by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Pair<PluginInfo, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val opened = list.find { it.id == openId }
    BackHandler { if (opened != null) openId = null else onBack() }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            error = null
            try {
                val source = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.also { require(it.size < 5_000_000) { "Файл слишком большой" } }.decodeToString()
                }
                pending = PluginHost.inspect(source) to source
            } catch (e: Exception) { error = e.message ?: "Не удалось прочитать файл" }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(opened?.name ?: "Плагины") },
                navigationIcon = { IconButton({ if (opened != null) openId = null else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
            )
        },
        floatingActionButton = {
            if (opened == null) ExtendedFloatingActionButton(
                text = { Text("Установить .py") }, icon = { Icon(Icons.Rounded.Add, null) }, onClick = { pick.launch(arrayOf("*/*")) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())) {
            if (opened != null) PluginPage(opened) { openId = null }
            else {
                error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                if (list.isEmpty()) {
                    Text("Плагин это файл .py. Он узнаёт, что играет, и может, например, отправлять это на твой сервер.", Modifier.padding(16.dp))
                    TextButton({ context.openLink("https://github.com/qqsharki4/xperia-music/blob/main/PLUGINS.md") }, Modifier.padding(horizontal = 8.dp)) {
                        Text("Как написать свой и готовые примеры")
                    }
                }
                list.forEach { p ->
                    ListItem(
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text(p.description.ifEmpty { p.id }, maxLines = 2) },
                        trailingContent = { Switch(p.enabled, { PluginHost.setEnabled(p.id, it) }) },
                        modifier = Modifier.clickable { openId = p.id },
                    )
                }
            }
        }
    }

    pending?.let { (info, source) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Установить «${info.name}»?") },
            text = {
                Text("Версия ${info.version}, автор: ${info.author.ifEmpty { "не указан" }}.\n\n${info.description}\n\n" +
                    "Плагин получает полный доступ к приложению, в том числе к твоей сессии Telegram, и может выходить в интернет. " +
                    "Ставь только те, чьему автору доверяешь.")
            },
            confirmButton = { TextButton({ pending = null; scope.launch { PluginHost.install(info, source) } }) { Text("Установить") } },
            dismissButton = { TextButton({ pending = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun PluginPage(p: PluginInfo, onRemoved: () -> Unit) {
    var settings by remember { mutableStateOf<List<PluginSetting>>(emptyList()) }
    var removing by remember { mutableStateOf(false) }
    val logs by PluginHost.logs.collectAsState()
    LaunchedEffect(p.id, p.enabled) { settings = if (p.enabled) runCatching { PluginHost.settings(p.id) }.getOrDefault(emptyList()) else emptyList() }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(p.description)
        Text("Версия ${p.version} · ${p.author.ifEmpty { "автор не указан" }}", style = MaterialTheme.typography.bodySmall)
        if (!p.enabled) Text("Плагин выключен. Включи его в списке, чтобы увидеть настройки.")
        settings.forEach { s ->
            when (s.kind) {
                "switch" -> {
                    var on by remember(s) { mutableStateOf(s.value == true) }
                    ListItem(
                        headlineContent = { Text(s.title) },
                        supportingContent = if (s.hint.isEmpty()) null else ({ Text(s.hint) }),
                        trailingContent = { Switch(on, { on = it; PluginHost.set(p.id, s.key, it) }) },
                    )
                }
                "button" -> OutlinedButton({ PluginHost.press(p.id, s.key) }, Modifier.fillMaxWidth()) { Text(s.title) }
                else -> {
                    var text by remember(s) { mutableStateOf(s.value?.toString().orEmpty()) }
                    OutlinedTextField(
                        text, { text = it; PluginHost.set(p.id, s.key, it) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(s.title) }, supportingText = { Text(s.hint) },
                        visualTransformation = if (s.kind == "secret") PasswordVisualTransformation() else VisualTransformation.None,
                    )
                }
            }
        }
        OutlinedButton({ removing = true }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Delete, null); Text(" Удалить плагин") }
        val log = logs[p.id].orEmpty()
        if (log.isNotEmpty()) {
            Text("Журнал", style = MaterialTheme.typography.titleMedium)
            SelectionContainer { Text(log.joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
        }
    }
    if (removing) Confirm("Удалить плагин?", "Его настройки тоже удалятся.", "Удалить", { removing = false }) { PluginHost.remove(p.id); onRemoved() }
}
