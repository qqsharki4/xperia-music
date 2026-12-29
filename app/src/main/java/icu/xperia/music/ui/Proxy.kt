package icu.xperia.music.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.TdException
import icu.xperia.music.tg.human
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyScreen(onBack: () -> Unit) {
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

    Scaffold(topBar = { Box(Modifier.statusBarsPadding()) { Header("Прокси", onBack) } }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(modifier = Modifier.padding(horizontal = 20.dp), text = "Прокси «${accounts.find { it.id == td.accountId }?.label.orEmpty()}». У других аккаунтов свои.", style = MaterialTheme.typography.bodyMedium)
            ConnectionLine(Modifier.padding(horizontal = 20.dp))
            Column {
                val c = MaterialTheme.colorScheme
                @Composable
                fun Mark(on: Boolean, icon: ImageVector) = Badge(if (on) Icons.Rounded.Check else icon, color = if (on) c.primary else c.secondaryContainer, tint = if (on) c.onPrimary else c.onSecondaryContainer)
                val none = list.none { it.isEnabled }
                GroupRow(0, list.size + 1, "Без прокси", "Напрямую", selected = none, leading = { Mark(none, Icons.Rounded.Public) }, onClick = { act { td.send(TdApi.DisableProxy()) } })
                list.forEachIndexed { i, p ->
                    val type = when (p.proxy.type) {
                        is TdApi.ProxyTypeMtproto -> "MTProto"
                        is TdApi.ProxyTypeSocks5 -> "SOCKS5"
                        is TdApi.ProxyTypeHttp -> "HTTP"
                        else -> "WEB"
                    }
                    GroupRow(i + 1, list.size + 1, (p.proxy.type as? TdApi.ProxyTypeWeb)?.let { listOf(p.proxy.server, it.path).filter(String::isNotEmpty).joinToString("/") } ?: "${p.proxy.server}:${p.proxy.port}", "$type · ${pings[p.id].orEmpty()}", selected = p.isEnabled,
                        leading = { Mark(p.isEnabled, Icons.Rounded.VpnKey) }, onClick = { act { td.send(TdApi.EnableProxy(p.id)) } },
                        trailing = { IconButton({ act { td.send(TdApi.RemoveProxy(p.id)) } }) { Icon(Icons.Rounded.Delete, "Удалить") } })
                }
            }
            error?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }

            accounts.filter { it.id != td.accountId }.forEach { other ->
                OutlinedButton({
                    act {
                        val theirs = Accounts.client(other.id).send(TdApi.GetProxies()).proxies
                        if (theirs.isEmpty()) throw TdException(0, "У «${other.label}» нет прокси")
                        theirs.forEach { td.send(TdApi.AddProxy(it.proxy, it.isEnabled, "")) }
                    }
                }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Скопировать прокси из «${other.label}»") }
            }

            Heading("Добавить")
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
                listOf("Ссылка", "MTProto", "SOCKS5", "HTTP", "WEB").forEachIndexed { i, name ->
                    Pill(name, kind == i) { kind = i }
                }
            }
            if (kind == 0) {
                Input(link, "Ссылка tg://… или t.me/…", single = false) { link = it }
            } else {
                Input(host, if (kind == 4) "Адрес сайта, например proxy.example.com" else "Сервер") { host = it }
                if (kind != 4) Input(port, "Порт") { port = it }
                if (kind == 2 || kind == 3) Input(user, "Логин, если есть") { user = it }
                Input(pass, if (kind == 1 || kind == 4) "Секрет" else "Пароль, если есть") { pass = it }
            }
            BigButton("Добавить и включить", if (kind == 0) link.isNotBlank() else host.isNotBlank() && if (kind == 4) pass.isNotBlank() else port.isNotBlank()) {
                act {
                    val proxy = if (kind == 0 || kind == 4) {
                        // У веб-прокси адрес с путём и секрет в двух видах: их разбирает сама TDLib
                        val site = host.trim().removePrefix("https://").trim('/')
                        val address = if (kind == 0) link.trim() else "tg://webproxy?server=${Uri.encode(site)}&secret=${Uri.encode(pass.trim())}"
                        val target = td.send<TdApi.InternalLinkType>(TdApi.GetInternalLinkType(address))
                        (target as? TdApi.InternalLinkTypeProxy)?.proxy ?: throw TdException(0, if (kind == 0) "Это не ссылка на прокси" else "Проверь адрес и секрет")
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
            }
        }
    }
}
