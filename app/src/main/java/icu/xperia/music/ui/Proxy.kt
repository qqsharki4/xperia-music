package icu.xperia.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.TdException
import icu.xperia.music.tg.human
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val td = LocalTd.current
    val accounts by Accounts.list.collectAsState()
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<TdApi.AddedProxy>>(emptyList()) }
    val pings = remember { mutableStateMapOf<Int, String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableIntStateOf(0) }
    var link by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    suspend fun reload() {
        list = td.send(TdApi.GetProxies()).proxies.toList()
        list.forEach { p ->
            scope.launch {
                pings[p.id] = "проверяю…"
                pings[p.id] = try { "${(td.send(TdApi.PingProxy(p.proxy)).seconds * 1000).toInt()} мс" } catch (_: Exception) { "не отвечает" }
            }
        }
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        error = null
        try { block(); reload() } catch (e: Exception) { error = e.human() }
    }
    LaunchedEffect(Unit) { act {} }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Прокси") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Прокси «${accounts.find { it.id == td.accountId }?.label.orEmpty()}». У других аккаунтов свои.", style = MaterialTheme.typography.bodyMedium)
            ConnectionLine()
            ListItem(
                headlineContent = { Text("Без прокси") },
                leadingContent = { RadioButton(list.none { it.isEnabled }, null) },
                modifier = Modifier.clickable { act { td.send(TdApi.DisableProxy()) } },
            )
            list.forEach { p ->
                val type = when (p.proxy.type) {
                    is TdApi.ProxyTypeMtproto -> "MTProto"
                    is TdApi.ProxyTypeSocks5 -> "SOCKS5"
                    is TdApi.ProxyTypeHttp -> "HTTP"
                    else -> "Веб"
                }
                ListItem(
                    headlineContent = { Text("${p.proxy.server}:${p.proxy.port}") },
                    supportingContent = { Text("$type · ${pings[p.id].orEmpty()}") },
                    leadingContent = { RadioButton(p.isEnabled, null) },
                    trailingContent = { IconButton({ act { td.send(TdApi.RemoveProxy(p.id)) } }) { Icon(Icons.Rounded.Delete, "Удалить") } },
                    modifier = Modifier.clickable { act { td.send(TdApi.EnableProxy(p.id)) } },
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            accounts.filter { it.id != td.accountId }.forEach { other ->
                OutlinedButton({
                    act {
                        val theirs = Accounts.client(other.id).send(TdApi.GetProxies()).proxies
                        if (theirs.isEmpty()) throw TdException(0, "У «${other.label}» нет прокси")
                        theirs.forEach { td.send(TdApi.AddProxy(it.proxy, it.isEnabled, "")) }
                    }
                }, Modifier.fillMaxWidth()) { Text("Скопировать прокси из «${other.label}»") }
            }

            Text("Добавить", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Ссылка", "MTProto", "SOCKS5", "HTTP").forEachIndexed { i, name ->
                    FilterChip(kind == i, { kind = i }, { Text(name) })
                }
            }
            if (kind == 0) {
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("tg://proxy… или t.me/proxy…") })
            } else {
                OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(), label = { Text("Сервер") }, singleLine = true)
                OutlinedTextField(port, { port = it }, Modifier.fillMaxWidth(), label = { Text("Порт") }, singleLine = true)
                if (kind != 1) OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text("Логин, если есть") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (kind == 1) "Секрет" else "Пароль, если есть") })
            }
            Button({
                act {
                    val proxy = if (kind == 0) {
                        val target = td.send<TdApi.InternalLinkType>(TdApi.GetInternalLinkType(link.trim()))
                        (target as? TdApi.InternalLinkTypeProxy)?.proxy ?: throw TdException(0, "Это не ссылка на прокси")
                    } else TdApi.Proxy(
                        host.trim(), port.trim().toIntOrNull() ?: throw TdException(0, "Порт должен быть числом"),
                        when (kind) {
                            1 -> TdApi.ProxyTypeMtproto(pass.trim())
                            2 -> TdApi.ProxyTypeSocks5(user.trim(), pass)
                            else -> TdApi.ProxyTypeHttp(user.trim(), pass, false)
                        },
                    )
                    td.send(TdApi.AddProxy(proxy, true, ""))
                    link = ""; host = ""; port = ""; user = ""; pass = ""
                }
            }, Modifier.fillMaxWidth(), enabled = if (kind == 0) link.isNotBlank() else host.isNotBlank() && port.isNotBlank()) {
                Text("Добавить и включить")
            }
        }
    }
}
