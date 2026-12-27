package icu.xperia.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import icu.xperia.music.App
import icu.xperia.music.Demo
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.Library
import icu.xperia.music.tg.TdClient
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** Соединение аккаунта, который сейчас на экране. */
val LocalTd = staticCompositionLocalOf<TdClient> { error("Нет аккаунта") }

/** Короткое сообщение внизу экрана. */
val LocalToast = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Сколько места снизу занимают мини-плеер и меню: списки прокручиваются под ними. */
val LocalBottom = compositionLocalOf<Dp> { 0.dp }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Root() {
    CrashDialog()
    CoverPalette()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val account by Accounts.active.collectAsState()
        key(account.id) {
            val td = remember { Accounts.client(account.id) }
            CompositionLocalProvider(LocalTd provides td) {
                val auth by td.auth.collectAsState()
                val state = auth
                when {
                    Demo.on -> Home()
                    state is TdApi.AuthorizationStateReady -> {
                        var picking by remember { mutableStateOf(account.chats.isEmpty()) }
                        if (picking) ChatPicker(first = true) { picking = false } else Home()
                    }
                    state == null || state is TdApi.AuthorizationStateClosing || state is TdApi.AuthorizationStateClosed ||
                        state is TdApi.AuthorizationStateLoggingOut -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
                    else -> LoginScreen(state)
                }
            }
        }
    }
}

/** Перекрашивает приложение под обложку текущего трека. */
@Composable
private fun CoverPalette() {
    val state by Playback.state.collectAsState()
    val track = state.track ?: return
    LaunchedEffect(track.uniqueId, state.artwork) { loadCover(track, state.artwork) { coverSeed.value = seedOf(it) } }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Music("Музыка", Icons.Rounded.LibraryMusic),
    Search("Поиск", Icons.Rounded.Search),
    Stats("Статистика", Icons.Rounded.BarChart),
    Settings("Настройки", Icons.Rounded.Settings),
}

@Composable
private fun Home() {
    var tab by rememberSaveable { mutableIntStateOf(Demo.screen.toIntOrNull() ?: 0) }
    var screen by rememberSaveable { mutableStateOf(Demo.screen.takeIf { it == "proxy" || it == "plugins" }.orEmpty()) }
    var playerOpen by rememberSaveable { mutableStateOf(Demo.screen == "player" || Demo.screen == "queue") }
    var bottom by remember { mutableStateOf(0.dp) }
    val state by Playback.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val toast: (String) -> Unit = remember {
        { text -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    }
    BackHandler(tab != 0) { tab = 0 }
    if (Demo.screen == "play") LaunchedEffect(Unit) { Playback.play(Library.tracks.value, 1) }
    CompositionLocalProvider(LocalToast provides toast, LocalBottom provides bottom) {
        Box(Modifier.fillMaxSize()) {
            when (screen) {
                "chat" -> ChatPicker(first = false) { screen = "" }
                "proxy" -> ProxyScreen { screen = "" }
                "plugins" -> PluginsScreen { screen = "" }
                else -> {
                    AnimatedContent(tab, transitionSpec = {
                        (fadeIn() + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 24 }) togetherWith fadeOut()
                    }, label = "tab") { t ->
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            when (Tab.entries[t]) {
                                Tab.Music -> LibraryScreen()
                                Tab.Search -> SearchScreen()
                                Tab.Stats -> StatsScreen()
                                Tab.Settings -> SettingsScreen { screen = it }
                            }
                        }
                    }
                    val back = MaterialTheme.colorScheme.background
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom).background(Brush.verticalGradient(listOf(Color.Transparent, back.copy(alpha = 0.92f), back))))
                    Column(
                        Modifier.align(Alignment.BottomCenter).onSizeChanged { bottom = with(density) { it.height.toDp() } }
                            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(state.track != null) { MiniPlayer(state) { playerOpen = true } }
                        NavBar(tab) { tab = it }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (screen.isEmpty()) bottom else 24.dp))
            AnimatedVisibility(
                playerOpen && state.track != null,
                enter = slideInVertically(spring(0.85f, Spring.StiffnessMediumLow)) { it }, exit = slideOutVertically(spring(1f, Spring.StiffnessMediumLow)) { it },
            ) { PlayerScreen(state) { playerOpen = false } }
        }
    }
}

/** Меню-пилюля: у выбранной вкладки раскрывается подпись. */
@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.background(c.surfaceContainerHigh, CircleShape).padding(6.dp), Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEachIndexed { i, t ->
            val on = i == selected
            val back by animateColorAsState(if (on) c.primary else Color.Transparent, label = "tabBack")
            val front = if (on) c.onPrimary else c.onSurfaceVariant
            Row(
                Modifier.bouncy(CircleShape) { onSelect(i) }.background(back).height(48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(t.icon, t.label, tint = front)
                AnimatedVisibility(on, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    Text(t.label, Modifier.padding(start = 8.dp), color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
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
