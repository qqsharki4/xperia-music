package icu.xperia.music.ui

import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.LoadingIndicator
import kotlinx.coroutines.Dispatchers
import icu.xperia.music.tg.human
import icu.xperia.music.MainActivity
import icu.xperia.music.widget.WidgetScreen
import icu.xperia.music.widget.WidgetsScreen
import icu.xperia.music.data.Moving
import icu.xperia.music.data.Shelf
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import icu.xperia.music.player.PlayerState
import icu.xperia.music.plugins.PluginHost
import icu.xperia.music.plugins.PluginUi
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
    if (PluginHost.safe) SafeMode()
    CoverPalette()
    val moving by Moving.stage.collectAsState()
    if (moving != Moving.Stage.Idle) { MovingCover(moving); return }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val active by Accounts.active.collectAsState()
        // Смена аккаунта и шаги первого запуска перетекают друг в друга, а не перескакивают
        AnimatedContent(active.id, transitionSpec = { flow() }, label = "account") { id ->
            val td = remember { Accounts.client(id) }
            CompositionLocalProvider(LocalTd provides td) {
                val auth by td.auth.collectAsState()
                var last by remember { mutableStateOf<TdApi.AuthorizationState?>(null) } // состояние входа, пока его экран исчезает
                val state = auth
                if (state != null && !state.away && state !is TdApi.AuthorizationStateReady) SideEffect { last = state }
                var picking by remember { mutableStateOf(Accounts.get(id)?.chats.isNullOrEmpty()) }
                val step = when {
                    Demo.screen == "login:chats" -> Step.Chats
                    Demo.login != null -> Step.Login
                    Demo.on && id == 0 -> Step.Home
                    state is TdApi.AuthorizationStateReady -> if (picking) Step.Chats else Step.Home
                    state == null || state.away -> Step.Wait
                    else -> Step.Login
                }
                AnimatedContent(step, transitionSpec = { flow() }, label = "step") { s ->
                    when (s) {
                        Step.Wait -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
                        Step.Login -> (Demo.login ?: state?.takeIf { !it.away && it !is TdApi.AuthorizationStateReady } ?: last)?.let { LoginScreen(it) }
                        Step.Chats -> ChatPicker(first = true) { picking = false }
                        Step.Home -> Home()
                    }
                }
            }
        }
    }
}

private enum class Step { Wait, Login, Chats, Home }

/** Соединение закрывается или перезапускается: показывать пока нечего. */
private val TdApi.AuthorizationState.away get() = this is TdApi.AuthorizationStateClosing || this is TdApi.AuthorizationStateClosed || this is TdApi.AuthorizationStateLoggingOut

private fun flow() = (fadeIn(tween(260, 60)) + slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 10 }) togetherWith fadeOut(tween(160))

/** Вход в новый аккаунт поверх прежнего: открывается и уводится жестом, как остальные экраны. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AddAccount(id: Int, onClosed: () -> Unit) {
    val td = remember { Accounts.client(id) }
    val auth by td.auth.collectAsState()
    val state = auth
    var last by remember { mutableStateOf<TdApi.AuthorizationState?>(null) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(state) { if (state is TdApi.AuthorizationStateReady) Accounts.added(id) }
    Layer(onClosed = { onClosed(); if (td.auth.value !is TdApi.AuthorizationStateReady) td.remove() }, swipe = { first }) { close ->
        CompositionLocalProvider(LocalTd provides td) {
            // После входа этот экран ещё миг виден, пока появляется новый аккаунт
            val shown = if (state is TdApi.AuthorizationStateReady) last else state?.takeIf { !it.away }
            SideEffect { if (shown != null) last = shown }
            if (shown != null) LoginScreen(shown, close) { first = it }
            else Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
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
private fun withPlayer(screen: String) = screen.substringBefore('/') in setOf("plugin", "album", "artist", "playlist", "fill", "history")

@Composable
private fun Home() {
    var tab by rememberSaveable { mutableIntStateOf(if (Accounts.backToSettings) Tab.Settings.ordinal else Demo.screen.toIntOrNull() ?: 0) }
    var stack by rememberSaveable { mutableStateOf(Demo.layer?.let { listOf("0#$it") } ?: emptyList()) }
    var playerOpen by rememberSaveable { mutableStateOf(Demo.screen in setOf("player", "queue", "lyrics", "flow")) }
    var adding by remember { mutableStateOf<List<Track>?>(null) }
    val bottoms = remember { mutableStateMapOf<Ground, Dp>() }
    val routes = remember { mutableStateListOf<Route>() }
    val state by Playback.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    // Закрывает вход сам его экран, когда доедет. После удачного входа исчезает вместе со всем этим аккаунтом
    var login by remember { mutableStateOf(Accounts.adding.value) }
    LaunchedEffect(Unit) { Accounts.adding.collect { if (it != null) login = it } }
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = remember {
        { text -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    }
    val open: (String) -> Unit = remember {
        // Номер отличает два открытия одного и того же экрана
        { if (stack.lastOrNull()?.substringAfter('#') != it) stack = stack + "${(stack.maxOfOrNull { s -> s.substringBefore('#').toIntOrNull() ?: 0 } ?: 0) + 1}#$it" }
    }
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
    LaunchedEffect(Unit) {
        MainActivity.door.collect { where ->
            if (where == null) return@collect
            MainActivity.door.value = null
            when (where) {
                "player" -> playerOpen = true
                "search", "stats" -> { playerOpen = false; stack = emptyList(); tab = (if (where == "search") Tab.Search else Tab.Stats).ordinal }
            }
        }
    }
    LaunchedEffect(PluginUi.asked) { PluginUi.asked?.let { PluginUi.asked = null; playerOpen = false; open(it) } }
    LaunchedEffect(Unit) { Accounts.backToSettings = false; Playback.restore() }
    // Вкладка, с которой ушли, помнит поиск, прокрутку и выбранный раздел
    val tabs = rememberSaveableStateHolder()
    val tabBack = rememberBack(tab != 0) { tab = 0 }
    // Поле поиска под плеером или другим экраном не должно оставаться активным:
    // при возврате в приложение Android снова открыл бы ему клавиатуру
    val focus = LocalFocusManager.current
    LaunchedEffect(playerOpen, stack, adding, login) { focus.clearFocus() }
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
    CompositionLocalProvider(LocalToast provides toast, LocalRoutes provides routes, LocalOpen provides open, LocalAddTo provides addTo, LocalLike provides like, LocalToChat provides toChat) {
        Box(Modifier.fillMaxSize()) {
            val ground = groundOf(stack.lastOrNull()?.substringAfter('#'))
            // Мини-плеер и меню лежат на своём экране и ездят вместе с ним
            val floor: @Composable BoxScope.(Ground) -> Unit = { g -> Floor(g, state, { bottoms[g] = it }, bottoms[g] ?: 0.dp, { playerOpen = true }) { if (g == Ground.Tabs) NavBar(tab) { tab = it } } }
            Box(Modifier.fillMaxSize().drawWithContent { if (!PlayerSheet.covers) drawContent() }) {
                Box(Modifier.fillMaxSize().under { routes.firstOrNull() }.background(MaterialTheme.colorScheme.background)) {
                    AnimatedContent(tab, Modifier.follow(tabBack), transitionSpec = {
                        (fadeIn() + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 24 }) togetherWith fadeOut()
                    }, label = "tab") { t ->
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            CompositionLocalProvider(LocalBottom provides (bottoms[Ground.Tabs] ?: 0.dp)) {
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
                    }
                    floor(Ground.Tabs)
                }
                stack.forEach { item ->
                    key(item) {
                        Layer(onClosed = { stack = stack - item }) { close ->
                            val entry = item.substringAfter('#')
                            val value = entry.substringAfter('/', "")
                            val here = groundOf(entry)
                            CompositionLocalProvider(LocalBottom provides (bottoms[here] ?: 0.dp)) {
                                when (entry.substringBefore('/')) {
                                    "chat" -> ChatPicker(first = false, close)
                                    "proxy" -> ProxyScreen(close)
                                    "plugin" -> PluginScreen(value.substringBefore('/'), value.substringAfter('/'), close)
                                    "plugins" -> PluginsScreen(value.ifEmpty { null }, { open("plugins/$it") }, close)
                                    "album" -> AlbumScreen(value, close)
                                    "artist" -> ArtistScreen(value, close)
                                    "playlist" -> PlaylistScreen(value.toLong(), close)
                                    "fill" -> FillScreen(value.toLong(), close)
                                    "history" -> HistoryScreen(close)
                                    "transfer" -> TransferScreen(close)
                                    "icon" -> IconScreen(close)
                                    "move" -> MoveScreen(true, close)
                                    "home" -> HomeEditor(close)
                                    "widgets" -> WidgetsScreen(open, close)
                                    "widget" -> WidgetScreen(value.substringBefore('/'), value.substringAfter('/', "").toIntOrNull(), close)
                                    "look" -> AppearanceScreen(open, close)
                                }
                            }
                            Box(Modifier.fillMaxSize()) { floor(here) }
                        }
                    }
                }
                login?.let { id -> key(id) { AddAccount(id) { login = null } } }
            }
            if (playerOpen && state.track != null) Sheet(onStill = { PlayerSheet.still = it }, onClosed = { playerOpen = false; scope.launch { PlayerSheet.pull.snapTo(0f) } }) { close -> PlayerScreen(state, close) }
            PluginPlace("ui_overlay", Modifier.statusBarsPadding())
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (ground != Ground.Bare && !playerOpen) bottoms[ground] ?: 24.dp else 24.dp))
            adding?.let { AddToSheet(it) { adding = null } }
            unliking?.let { t -> Confirm("Убрать из любимого?", "«${t.artist} - ${t.title}» исчезнет из любимого. Из чата трек не удалится.", "Убрать", { unliking = null }) {
                if (Shelf.playlists.value.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == t.uniqueId }) Shelf.toggleFavorite(t)
            } }
        }
    }
}

/** Низ экрана: мини-плеер с меню, только мини-плеер или ничего. */
private enum class Ground { Tabs, Player, Bare }

private fun groundOf(screen: String?) = if (screen == null) Ground.Tabs else if (withPlayer(screen)) Ground.Player else Ground.Bare

@Composable
private fun BoxScope.Floor(ground: Ground, state: PlayerState, onHeight: (Dp) -> Unit, height: Dp, onPlayer: () -> Unit, menu: @Composable () -> Unit) {
    val density = LocalDensity.current
    val back = MaterialTheme.colorScheme.background
    if (ground == Ground.Tabs || ground == Ground.Player && state.track != null) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).background(Brush.verticalGradient(listOf(Color.Transparent, back.copy(alpha = 0.92f), back))))
        // Промах мимо меню или мини-плеера не должен нажимать то, что под ними: полоса во всю ширину забирает касания себе
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((height - 24.dp).coerceAtLeast(0.dp)).pointerInput(Unit) { detectTapGestures {} })
    }
    Column(
        Modifier.align(Alignment.BottomCenter).onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(ground != Ground.Bare && state.track != null) {
            val own = pluginInstead("ui_mini")
            if (own != null) Show(own, Modifier.fillMaxWidth().bouncy(card(24), onClick = onPlayer)) else MiniPlayer(state, onPlayer)
        }
        if (ground == Ground.Tabs) Box(Modifier.padding(top = 8.dp)) { menu() }
    }
}

/** Меню-пилюля: у выбранной вкладки раскрывается подпись. */
@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.background(c.surfaceContainerHigh, CircleShape).padding(6.dp), Arrangement.spacedBy(4.dp)) {
        Tab.entries.forEachIndexed { i, t ->
            val on = i == selected
            val back = tint(on, c.primary, c.primary.copy(alpha = 0f))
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

/** С плагинами приложение падало, поэтому оно открылось без них. */
@Composable
private fun SafeMode() {
    var shown by rememberSaveable { mutableStateOf(true) }
    if (shown) AlertDialog(
        onDismissRequest = { shown = false }, title = { Text("Плагины отключены") },
        text = { Text("Приложение дважды подряд закрылось сразу после запуска. Возможно, виноват плагин. Выключи лишние в Настройках или попробуй запустить их ещё раз.") },
        confirmButton = { TextButton({ shown = false; PluginHost.retry() }) { Text("Запустить снова") } },
        dismissButton = { TextButton({ shown = false }) { Text("Без плагинов") } },
    )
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
