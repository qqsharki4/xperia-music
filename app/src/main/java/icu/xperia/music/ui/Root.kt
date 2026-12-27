package icu.xperia.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import icu.xperia.music.App
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.TdClient
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** Соединение аккаунта, который сейчас на экране. */
val LocalTd = staticCompositionLocalOf<TdClient> { error("Нет аккаунта") }

/** Короткое сообщение внизу экрана. */
val LocalToast = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
fun Root() {
    CrashDialog()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val account by Accounts.active.collectAsState()
        key(account.id) {
            val td = remember { Accounts.client(account.id) }
            CompositionLocalProvider(LocalTd provides td) {
                val auth by td.auth.collectAsState()
                when (val state = auth) {
                    is TdApi.AuthorizationStateReady -> {
                        var picking by remember { mutableStateOf(account.chats.isEmpty()) }
                        if (picking) ChatPicker(first = true) { picking = false } else Home()
                    }
                    null, is TdApi.AuthorizationStateClosing, is TdApi.AuthorizationStateClosed, is TdApi.AuthorizationStateLoggingOut ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    else -> LoginScreen(state)
                }
            }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Music("Музыка", Icons.Rounded.LibraryMusic),
    Search("Поиск", Icons.Rounded.Search),
    Stats("Статистика", Icons.Rounded.BarChart),
    Settings("Настройки", Icons.Rounded.Settings),
}

@Composable
private fun Home() {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val tab = Tab.entries[tabIndex]
    val state by Playback.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = remember {
        { text -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    }
    BackHandler(tabIndex != 0) { tabIndex = 0 }
    CompositionLocalProvider(LocalToast provides toast) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column {
                        if (state.track != null) MiniPlayer(state) { playerOpen = true }
                        NavigationBar {
                            Tab.entries.forEachIndexed { i, t ->
                                NavigationBarItem(
                                    selected = tabIndex == i, onClick = { tabIndex = i },
                                    icon = { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    when (tab) {
                        Tab.Music -> LibraryScreen()
                        Tab.Search -> SearchScreen()
                        Tab.Stats -> StatsScreen()
                        Tab.Settings -> SettingsScreen()
                    }
                }
            }
            AnimatedVisibility(
                playerOpen && state.track != null,
                enter = slideInVertically { it }, exit = slideOutVertically { it },
            ) { PlayerScreen(state) { playerOpen = false } }
        }
    }
}

@Composable
private fun CrashDialog() {
    var report by remember { mutableStateOf(App.crashFile.takeIf { it.exists() }?.readText()) }
    val context = LocalContext.current
    val text = report ?: return
    val close = { App.crashFile.delete(); report = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("В прошлый раз приложение упало") },
        text = { Text(text.take(3000), Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton({ context.copy(text); close() }) { Text("Скопировать") } },
        dismissButton = { TextButton(close) { Text("Закрыть") } },
    )
}
