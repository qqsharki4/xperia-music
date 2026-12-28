package icu.xperia.music.ui

import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.LoadingIndicator
import kotlinx.coroutines.Dispatchers
import icu.xperia.music.tg.human
import icu.xperia.music.data.Shelf
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import icu.xperia.music.App
import icu.xperia.music.Demo
import icu.xperia.music.data.Track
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
                    Demo.screen == "login:chats" -> ChatPicker(first = true) {}
                    Demo.login != null -> LoginScreen(Demo.login!!)
                    Demo.on && account.id == 0 -> Home()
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
    LaunchedEffect(track.uniqueId, state.artwork) { loadCover(track, state.artwork, FULL) { coverSeed.value = seedOf(it) } }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Music("Музыка", Icons.Rounded.LibraryMusic),
    Search("Поиск", Icons.Rounded.Search),
    Stats("Статистика", Icons.Rounded.BarChart),
    Settings("Настройки", Icons.Rounded.Settings),
}

/** Экраны со списками треков: под ними остаётся мини-плеер. */
private fun withPlayer(screen: String) = screen.substringBefore('/') in setOf("album", "artist", "playlist", "fill", "history")

@Composable
private fun Home() {
    var tab by rememberSaveable { mutableIntStateOf(if (Accounts.backToSettings) Tab.Settings.ordinal else Demo.screen.toIntOrNull() ?: 0) }
    var stack by rememberSaveable { mutableStateOf(Demo.layer?.let { listOf(it) } ?: emptyList()) }
    var playerOpen by rememberSaveable { mutableStateOf(Demo.screen in setOf("player", "queue", "lyrics", "flow")) }
    var adding by remember { mutableStateOf<List<Track>?>(null) }
    var bottom by remember { mutableStateOf(0.dp) }
    val state by Playback.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val toast: (String) -> Unit = remember {
        { text -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    }
    val open: (String) -> Unit = remember { { if (stack.lastOrNull() != it) stack = stack + it } }
    val addTo: (List<Track>) -> Unit = remember { { adding = it } }
    var unliking by remember { mutableStateOf<Track?>(null) }
    val sending = remember { HashSet<String>() }
    // Отправка не обрывается, если свернуть приложение
    val toChat: (Track) -> Unit = remember {
        { t ->
            if (sending.add(t.uniqueId)) App.scope.launch(Dispatchers.Main) {
                val chat = Accounts.get(t.account)?.target?.title.orEmpty()
                toast("Добавляю в «$chat»…")
                try { toast(if (Library.addToChat(t)) "Добавлено в «$chat»" else "Отправил в чат, но бот пока не прислал трек") } catch (e: Exception) { toast(e.human()) } finally { sending.remove(t.uniqueId) }
            }
        }
    }
    val like: (Track) -> Unit = remember {
        { t ->
            if (Shelf.playlists.value.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == t.uniqueId }) unliking = t
            else {
                Shelf.toggleFavorite(t)
                if (Library.canAdd(t, Library.tracks.value)) scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val chat = Accounts.get(t.account)?.target?.title.orEmpty()
                    if (snackbar.showSnackbar("В любимом. В «$chat» этого трека нет", "Добавить", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) toChat(t)
                }
            }
        }
    }
    LaunchedEffect(Unit) { Accounts.backToSettings = false; Playback.restore() }
    // Вкладка, с которой ушли, помнит поиск, прокрутку и выбранный раздел
    val tabs = rememberSaveableStateHolder()
    val tabBack = rememberBack(tab != 0) { tab = 0 }
    // Поле поиска под плеером или другим экраном не должно оставаться активным:
    // при возврате в приложение Android снова открыл бы ему клавиатуру
    val focus = LocalFocusManager.current
    LaunchedEffect(playerOpen, stack, adding) { focus.clearFocus() }
    val owner = LocalContext.current as? LifecycleOwner
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) focus.clearFocus() }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    if (Demo.screen == "play" || Demo.screen == "flow" || Demo.screen == "focus") LaunchedEffect(Unit) {
        Playback.play(Library.tracks.value, 1)
        if (Demo.screen == "flow") Playback.player.seekTo(50_000)
        if (Demo.screen == "focus") repeat(2) { kotlinx.coroutines.delay(8_000); Demo.stealSound() }
    }
    CompositionLocalProvider(LocalToast provides toast, LocalBottom provides bottom, LocalOpen provides open, LocalAddTo provides addTo, LocalLike provides like, LocalToChat provides toChat) {
        Box(Modifier.fillMaxSize()) {
            val top = stack.lastOrNull()
            val bar = top == null || withPlayer(top)
            Box(Modifier.fillMaxSize().drawWithContent { if (!PlayerSheet.covers) drawContent() }) {
            AnimatedContent(tab, Modifier.follow(tabBack), transitionSpec = {
                (fadeIn() + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 24 }) togetherWith fadeOut()
            }, label = "tab") { t ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    tabs.SaveableStateProvider(t) {
                        when (Tab.entries[t]) {
                            Tab.Music -> LibraryScreen()
                            Tab.Search -> SearchScreen()
                            Tab.Stats -> StatsScreen()
                            Tab.Settings -> SettingsScreen(open)
                        }
                    }
                }
            }
            stack.forEachIndexed { i, entry ->
                key(i, entry) {
                    Layer(onClosed = { stack = stack.filterIndexed { n, _ -> n != i } }) { close ->
                        val value = entry.substringAfter('/', "")
                        when (entry.substringBefore('/')) {
                            "chat" -> ChatPicker(first = false, close)
                            "proxy" -> ProxyScreen(close)
                            "plugins" -> PluginsScreen(value.ifEmpty { null }, { open("plugins/$it") }, close)
                            "album" -> AlbumScreen(value, close)
                            "artist" -> ArtistScreen(value, close)
                            "playlist" -> PlaylistScreen(value.toLong(), close)
                            "fill" -> FillScreen(value.toLong(), close)
                            "history" -> HistoryScreen(close)
                            "transfer" -> TransferScreen(close)
                            "icon" -> IconScreen(close)
                            "look" -> AppearanceScreen(open, close)
                        }
                    }
                }
            }
            val back = MaterialTheme.colorScheme.background
            if (bar && (top == null || state.track != null))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom).background(Brush.verticalGradient(listOf(Color.Transparent, back.copy(alpha = 0.92f), back))))
            // Промах мимо меню или мини-плеера не должен нажимать то, что под ними: полоса во всю ширину забирает касания себе
            if (bar && (top == null || state.track != null))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((bottom - 24.dp).coerceAtLeast(0.dp)).pointerInput(Unit) { detectTapGestures {} })
            Column(
                Modifier.align(Alignment.BottomCenter).onSizeChanged { bottom = with(density) { it.height.toDp() } }
                    .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(bar && state.track != null) { MiniPlayer(state) { playerOpen = true } }
                AnimatedVisibility(top == null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Box(Modifier.padding(top = 8.dp)) { NavBar(tab) { tab = it } }
                }
            }
            }
            if (playerOpen && state.track != null) Layer(vertical = true, onStill = { PlayerSheet.still = it }, onClosed = { playerOpen = false; scope.launch { PlayerSheet.pull.snapTo(0f) } }) { close -> PlayerScreen(state, close) }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (bar && !playerOpen) bottom else 24.dp))
            adding?.let { AddToSheet(it) { adding = null } }
            unliking?.let { t -> Confirm("Убрать из любимого?", "«${t.artist} - ${t.title}» исчезнет из любимого. Из чата трек не удалится.", "Убрать", { unliking = null }) {
                if (Shelf.playlists.value.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == t.uniqueId }) Shelf.toggleFavorite(t)
            } }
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
