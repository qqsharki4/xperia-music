package icu.xperia.music.ui

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.plugins.PluginHost
import icu.xperia.music.plugins.PluginTree
import icu.xperia.music.plugins.PluginUi
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL

// Рисует то, что описал плагин. Описание приходит из Python словарём, см. xmusic_ui.py.

/** Значки, доступные плагинам по имени. */
internal val pluginIcons: Map<String, ImageVector> by lazy {
    mapOf(
        "extension" to Icons.Rounded.Extension, "play" to Icons.Rounded.PlayArrow, "pause" to Icons.Rounded.Pause, "next" to Icons.Rounded.SkipNext, "previous" to Icons.Rounded.SkipPrevious,
        "shuffle" to Icons.Rounded.Shuffle, "repeat" to Icons.Rounded.Repeat, "queue" to Icons.AutoMirrored.Rounded.QueueMusic, "playlist" to Icons.AutoMirrored.Rounded.PlaylistPlay,
        "note" to Icons.Rounded.MusicNote, "library" to Icons.Rounded.LibraryMusic, "album" to Icons.Rounded.Album, "person" to Icons.Rounded.Person, "heart" to Icons.Rounded.Favorite,
        "heart_empty" to Icons.Rounded.FavoriteBorder, "star" to Icons.Rounded.Star, "search" to Icons.Rounded.Search, "settings" to Icons.Rounded.Settings, "home" to Icons.Rounded.Home,
        "stats" to Icons.Rounded.BarChart, "share" to Icons.Rounded.Share, "send" to Icons.AutoMirrored.Rounded.Send, "link" to Icons.Rounded.Link, "download" to Icons.Rounded.Download, "upload" to Icons.Rounded.Upload,
        "add" to Icons.Rounded.Add, "remove" to Icons.Rounded.Remove, "close" to Icons.Rounded.Close, "check" to Icons.Rounded.Check, "delete" to Icons.Rounded.Delete, "edit" to Icons.Rounded.Edit,
        "copy" to Icons.Rounded.ContentCopy, "refresh" to Icons.Rounded.Refresh, "sync" to Icons.Rounded.Sync, "back" to Icons.AutoMirrored.Rounded.ArrowBack, "more" to Icons.Rounded.MoreVert, "menu" to Icons.Rounded.Menu,
        "down" to Icons.Rounded.KeyboardArrowDown, "up" to Icons.Rounded.KeyboardArrowUp, "info" to Icons.Rounded.Info, "warning" to Icons.Rounded.Warning, "error" to Icons.Rounded.Error, "clock" to Icons.Rounded.Schedule,
        "timer" to Icons.Rounded.Timer, "alarm" to Icons.Rounded.Alarm, "bolt" to Icons.Rounded.Bolt, "fire" to Icons.Rounded.LocalFireDepartment, "moon" to Icons.Rounded.DarkMode, "sun" to Icons.Rounded.LightMode,
        "palette" to Icons.Rounded.Palette, "image" to Icons.Rounded.Image, "text" to Icons.Rounded.FormatQuote, "volume" to Icons.AutoMirrored.Rounded.VolumeUp, "headphones" to Icons.Rounded.Headphones,
        "mic" to Icons.Rounded.Mic, "radio" to Icons.Rounded.Radio, "speed" to Icons.Rounded.Speed, "equalizer" to Icons.Rounded.Equalizer, "cloud" to Icons.Rounded.Cloud, "code" to Icons.Rounded.Code, "robot" to Icons.Rounded.SmartToy,
        "game" to Icons.Rounded.SportsEsports, "trophy" to Icons.Rounded.EmojiEvents, "face" to Icons.Rounded.Face, "bell" to Icons.Rounded.Notifications, "lock" to Icons.Rounded.Lock, "key" to Icons.Rounded.Key,
    )
}

internal fun pluginIcon(name: String): ImageVector = when {
    name.startsWith("path:") -> drawnIcons.getOrPut(name) {
        runCatching { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(addPathNodes(name.drop(5)), fill = SolidColor(Color.White)).build() }.getOrDefault(Icons.Rounded.Extension)
    }
    else -> pluginIcons[name] ?: Icons.Rounded.Extension
}
private val drawnIcons = HashMap<String, ImageVector>()

private val roles: Map<String, (ColorScheme) -> Color> = mapOf(
    "primary" to { it.primary }, "onPrimary" to { it.onPrimary }, "primaryContainer" to { it.primaryContainer }, "onPrimaryContainer" to { it.onPrimaryContainer },
    "secondary" to { it.secondary }, "onSecondary" to { it.onSecondary }, "secondaryContainer" to { it.secondaryContainer }, "onSecondaryContainer" to { it.onSecondaryContainer },
    "tertiary" to { it.tertiary }, "onTertiary" to { it.onTertiary }, "tertiaryContainer" to { it.tertiaryContainer }, "onTertiaryContainer" to { it.onTertiaryContainer },
    "background" to { it.background }, "surface" to { it.surface }, "onSurface" to { it.onSurface }, "onSurfaceVariant" to { it.onSurfaceVariant }, "outline" to { it.outline }, "outlineVariant" to { it.outlineVariant },
    "surfaceContainerLow" to { it.surfaceContainerLow }, "surfaceContainer" to { it.surfaceContainer }, "surfaceContainerHigh" to { it.surfaceContainerHigh }, "surfaceContainerHighest" to { it.surfaceContainerHighest },
    "error" to { it.error }, "onError" to { it.onError },
)

/** Перекраска темы плагином: заменяет только названные цвета. */
internal fun ColorScheme.painted(by: Map<String, Int>): ColorScheme {
    fun c(name: String, was: Color) = by[name]?.let { Color(it) } ?: was
    return copy(
        primary = c("primary", primary), onPrimary = c("onPrimary", onPrimary), primaryContainer = c("primaryContainer", primaryContainer), onPrimaryContainer = c("onPrimaryContainer", onPrimaryContainer),
        secondary = c("secondary", secondary), onSecondary = c("onSecondary", onSecondary), secondaryContainer = c("secondaryContainer", secondaryContainer), onSecondaryContainer = c("onSecondaryContainer", onSecondaryContainer),
        tertiary = c("tertiary", tertiary), onTertiary = c("onTertiary", onTertiary), tertiaryContainer = c("tertiaryContainer", tertiaryContainer), onTertiaryContainer = c("onTertiaryContainer", onTertiaryContainer),
        background = c("background", background), onBackground = c("onSurface", onBackground), surface = c("surface", c("background", surface)), onSurface = c("onSurface", onSurface), onSurfaceVariant = c("onSurfaceVariant", onSurfaceVariant),
        outline = c("outline", outline), outlineVariant = c("outlineVariant", outlineVariant), surfaceContainerLow = c("surfaceContainerLow", surfaceContainerLow), surfaceContainer = c("surfaceContainer", surfaceContainer),
        surfaceContainerHigh = c("surfaceContainerHigh", surfaceContainerHigh), surfaceContainerHighest = c("surfaceContainerHighest", surfaceContainerHighest), error = c("error", error), onError = c("onError", onError),
    )
}

@Composable
private fun color(name: String): Color? = when {
    name.isEmpty() -> null
    name.startsWith("#") -> remember(name) { runCatching { Color(android.graphics.Color.parseColor(name)) }.getOrNull() }
    else -> roles[name]?.invoke(MaterialTheme.colorScheme)
}

/** Место, куда плагины ставят своё. Пустое ничего не занимает. */
@Composable
fun PluginPlace(place: String, modifier: Modifier = Modifier) {
    val trees = PluginUi.at(place)
    if (trees.isNotEmpty()) Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { trees.forEach { t -> key(t.plugin) { Show(t) } } }
}

/** Плагин, который рисует это место целиком сам. null: никто. */
@Composable
fun pluginInstead(place: String): PluginTree? = PluginUi.at(place).firstOrNull()

@Composable
fun Show(tree: PluginTree, modifier: Modifier = Modifier) = Box(modifier) { Node(tree, tree.root, Modifier) }

/** Экран плагина. */
@Composable
fun PluginScreen(plugin: String, method: String, onBack: () -> Unit) {
    val button = PluginUi.buttons.find { it.plugin == plugin && it.method == method }
    // Экран мог открыться раньше, чем запустился плагин
    DisposableEffect(plugin, method, button != null) { if (button != null) PluginHost.screen(plugin, method, true); onDispose { PluginHost.screen(plugin, method, false) } }
    val title = button?.title.orEmpty()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(title, onBack)
        val tree = PluginUi.trees[plugin to method]
        if (tree == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 16.dp)) { Show(tree) }
    }
}

private fun JSONObject.number(key: String): Float? = if (has(key)) optDouble(key).takeIf { !it.isNaN() }?.toFloat() else null

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.look(tree: PluginTree, n: JSONObject, fill: Boolean = false, shape: Boolean = true): Modifier {
    var m = this
    fun side(key: String, dp: (Float) -> Modifier, all: () -> Modifier) { if (n.opt(key) == "fill") m = m.then(all()) else n.number(key)?.let { m = m.then(dp(it.coerceAtLeast(0f))) } }
    side("size", { Modifier.size(it.dp) }, { Modifier.fillMaxSize() })
    side("width", { Modifier.width(it.dp) }, { Modifier.fillMaxWidth() })
    side("height", { Modifier.height(it.dp) }, { Modifier.fillMaxHeight() })
    if (fill && !n.has("width") && !n.has("size")) m = m.fillMaxWidth()
    val spin = n.optString("animate")
    if (spin.isNotEmpty()) {
        val t = rememberInfiniteTransition(label = "plugin")
        val v = t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (spin == "spin") 8000 else 900, easing = LinearEasing), if (spin == "spin") RepeatMode.Restart else RepeatMode.Reverse), label = "v")
        m = m.graphicsLayer { if (spin == "spin") rotationZ = 360 * v.value else { scaleX = 0.94f + 0.06f * v.value; scaleY = scaleX } }
    }
    val alpha = n.number("alpha"); val turn = n.number("rotate")
    if (alpha != null || turn != null) {
        val a by animateFloatAsState(alpha ?: 1f, label = "alpha"); val r by animateFloatAsState(turn ?: 0f, label = "turn")
        m = m.graphicsLayer { this.alpha = a.coerceIn(0f, 1f); rotationZ = r }
    }
    if (shape) n.number("radius")?.let { m = m.clip(RoundedCornerShape(it.coerceAtLeast(0f).dp)) }
    color(n.optString("background"))?.let { m = m.background(it) }
    val click = n.optString("on_click"); val long = n.optString("on_long_click")
    if (shape && (click.isNotEmpty() || long.isNotEmpty())) m = m.combinedClickable(onLongClick = if (long.isEmpty()) null else ({ PluginHost.event(tree, long) })) { if (click.isNotEmpty()) PluginHost.event(tree, click) }
    n.number("pad")?.let { m = m.padding(it.coerceAtLeast(0f).dp) }
    return m
}

private fun JSONObject.kids(): List<JSONObject> = optJSONArray("c")?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() }.orEmpty()

@Composable
private fun ColumnScope.Kids(tree: PluginTree, n: JSONObject) = n.kids().forEachIndexed { i, k -> key(i) { Node(tree, k, k.number("weight")?.takeIf { it > 0 }?.let { Modifier.weight(it) } ?: Modifier) } }

@Composable
private fun RowScope.RowKids(tree: PluginTree, n: JSONObject) = n.kids().forEachIndexed { i, k -> key(i) { Node(tree, k, k.number("weight")?.takeIf { it > 0 }?.let { Modifier.weight(it) } ?: Modifier) } }

@Composable
private fun Node(tree: PluginTree, n: JSONObject, outer: Modifier) {
    val c = MaterialTheme.colorScheme
    val state by Playback.state.collectAsState()
    val gap = (n.number("gap") ?: 0f).coerceAtLeast(0f).dp
    val front = color(n.optString("color"))
    fun tap(key: String = "on_click", value: String? = null) { n.optString(key).takeIf { it.isNotEmpty() }?.let { PluginHost.event(tree, it, value) } }
    val across = when (n.optString("align")) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }
    CompositionLocalProvider(LocalContentColor provides (front ?: LocalContentColor.current)) {
        when (n.optString("t")) {
            "column" -> Column(outer.look(tree, n), if (n.optString("spread") == "between") Arrangement.SpaceBetween else Arrangement.spacedBy(gap, if (n.optBoolean("middle")) Alignment.CenterVertically else Alignment.Top), across) { Kids(tree, n) }
            // Внутри экрана, который прокручивается сам, вторая прокрутка невозможна: тогда это обычная колонка
            "scroll" -> BoxWithConstraints(outer) { Column(Modifier.look(tree, n).then(if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(gap), across) { Kids(tree, n) } }
            "row" -> Row(outer.look(tree, n), if (n.optString("spread") == "between") Arrangement.SpaceBetween else Arrangement.spacedBy(gap, across), Alignment.CenterVertically) { RowKids(tree, n) }
            "box" -> Box(outer.look(tree, n), if (n.optString("align", "center") == "center") Alignment.Center else Alignment.TopStart) { n.kids().forEachIndexed { i, k -> key(i) { Node(tree, k, Modifier) } } }
            "card" -> {
                val shape = card((n.number("radius") ?: 26f).toInt())
                Column(outer.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(color(n.optString("background")) ?: c.surfaceContainer).look(tree, n.without("background", "pad", "radius"), fill = true).padding((n.number("pad") ?: 16f).dp), Arrangement.spacedBy(if (n.has("gap")) gap else 8.dp), across) { Kids(tree, n) }
            }
            "text" -> {
                val t = MaterialTheme.typography
                val style = when (n.optString("style")) { "display" -> t.displaySmall; "headline" -> t.headlineMedium; "title" -> t.titleLarge; "small" -> t.bodySmall; "label" -> t.labelLarge; else -> t.bodyLarge }
                Text(n.optString("text"), outer.look(tree, n), front ?: Color.Unspecified, style = style, fontWeight = if (n.optBoolean("bold")) FontWeight.Bold else null,
                    textAlign = if (n.optBoolean("center")) TextAlign.Center else null, maxLines = n.optInt("max_lines", Int.MAX_VALUE).coerceAtLeast(1), overflow = TextOverflow.Ellipsis)
            }
            "icon" -> Icon(pluginIcon(n.optString("icon")), null, outer.look(tree, if (n.has("size")) n else n.with("size", 24)), front ?: LocalContentColor.current)
            "icon_button" -> IconButton({ tap() }, outer.look(tree, n, shape = false)) { Icon(pluginIcon(n.optString("icon")), n.optString("icon"), Modifier.size(((n.number("size") ?: 48f) * 0.5f).dp), front ?: LocalContentColor.current) }
            "image" -> rememberPluginImage(n.optString("src"))?.let { Image(it, null, outer.look(tree, n), contentScale = if (n.optBoolean("fit")) ContentScale.Fit else ContentScale.Crop) } ?: Spacer(outer.look(tree, n))
            "cover" -> {
                val key = n.optString("key")
                val t = if (key.isEmpty()) state.track else find(key)
                val shape = RoundedCornerShape((n.number("radius") ?: 16f).coerceAtLeast(0f).dp)
                if (t != null) Cover(t, shape, outer.look(tree, if (n.has("size") || n.has("width")) n else n.with("size", 56)), if (key.isEmpty()) state.artwork else null, if ((n.number("size") ?: 400f) > 120) FULL else CARD)
            }
            "button" -> {
                val inside: @Composable RowScope.() -> Unit = { n.optString("icon").takeIf { it.isNotEmpty() }?.let { Icon(pluginIcon(it), null, Modifier.padding(end = 8.dp).size(20.dp)) }; Text(n.optString("text")) }
                val m = outer.look(tree, n, shape = false)
                when (n.optString("style")) { "tonal" -> FilledTonalButton({ tap() }, m, content = inside); "text" -> TextButton({ tap() }, m, content = inside); else -> Button({ tap() }, m, content = inside) }
            }
            "chip" -> Box(outer.look(tree, n, shape = false)) { Pill(n.optString("text"), n.optBoolean("selected")) { tap() } }
            "item" -> GroupRow(n.optInt("index", 0), n.optInt("count", 1), n.optString("text"), n.optString("subtitle"), outer, onClick = { tap() }, leading = n.optString("icon").takeIf { it.isNotEmpty() }?.let { i -> { Badge(pluginIcon(i)) } })
            "track" -> find(n.optString("key"))?.let { t -> GroupRow(n.optInt("index", 0), n.optInt("count", 1), n.optString("text"), n.optString("subtitle"), outer, selected = state.track?.uniqueId == t.uniqueId, onClick = { tap() }, leading = { Cover(t, card(14), Modifier.size(48.dp)) }) }
            "switch" -> {
                var on by remember(n) { mutableStateOf(n.optBoolean("value")) }
                Row(outer.look(tree, n, fill = true, shape = false), verticalAlignment = Alignment.CenterVertically) {
                    Text(n.optString("text"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(on, { on = it; tap("on_change", it.toString()) })
                }
            }
            "slider" -> {
                var at by remember(n) { mutableFloatStateOf(n.number("value") ?: 0f) }
                val low = n.number("min") ?: 0f; val high = maxOf(n.number("max") ?: 1f, low + 0.0001f)
                Slider(at.coerceIn(low, high), { at = it }, outer.look(tree, n, shape = false), valueRange = low..high, onValueChangeFinished = { tap("on_change", at.toString()) })
            }
            "input" -> {
                var text by remember(n.optString("value")) { mutableStateOf(n.optString("value")) }
                OutlinedTextField(text, { text = it }, outer.look(tree, n, fill = true, shape = false), singleLine = true, label = { Text(n.optString("hint")) }, shape = card(16),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { tap("on_change", JSONObject.quote(text)); defaultKeyboardAction(ImeAction.Done) }))
            }
            "progress" -> n.number("value").let { v -> if (v == null) CircularProgressIndicator(outer.look(tree, n)) else { val shown by animateFloatAsState(v.coerceIn(0f, 1f), label = "progress"); LinearProgressIndicator({ shown }, outer.look(tree, n, fill = true), front ?: c.primary) } }
            "bars" -> Bars(n, front ?: c.primary, outer.look(tree, n, fill = true))
            "draw" -> Drawing(n, outer.look(tree, if (n.has("size") || n.has("height")) n else n.with("size", 100)))
            "seek" -> Seek(outer.look(tree, n, fill = true, shape = false))
            "time" -> {
                val now = progress(state)
                Text(time(if (n.optBoolean("left")) (now.second - now.first).coerceAtLeast(0) else now.first), outer.look(tree, n), front ?: Color.Unspecified, style = MaterialTheme.typography.labelLarge)
            }
            "play" -> PlayButton(state, outer.look(tree, if (n.has("size")) n else n.with("size", 72)), 24, ((n.number("size") ?: 72f) / 2).toInt(), ((n.number("size") ?: 72f) * 0.45f).toInt())
            "equalizer" -> Equalizer(state.playing, front ?: c.primary, outer.look(tree, n))
            "spacer" -> Spacer(outer.look(tree, n))
            "divider" -> HorizontalDivider(outer.look(tree, n))
            "view" -> AndroidView({ context -> PluginHost.view(tree, n.optString("on_view"), context) ?: android.view.View(context) }, outer.look(tree, n))
        }
    }
}

private fun JSONObject.with(key: String, value: Any) = JSONObject(this, keys().asSequence().toList().toTypedArray()).put(key, value)
private fun JSONObject.without(vararg names: String) = JSONObject(this, keys().asSequence().filterNot { it in names }.toList().toTypedArray())

private fun find(key: String): Track? = Library.tracks.value.find { it.key == key } ?: Playback.state.value.queue.find { it.key == key }

private val pictures = object : LruCache<String, ImageBitmap>(24_000_000) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }

@Composable
private fun rememberPluginImage(src: String): ImageBitmap? {
    val image by produceState(pictures.get(src), src) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    src.startsWith("data:") -> Base64.decode(src.drop(5), Base64.DEFAULT)
                    src.startsWith("https://") || src.startsWith("http://") -> URL(src).openConnection().run { connectTimeout = 8000; readTimeout = 15000; getInputStream().use { it.readBytes() } }
                    else -> File(src).readBytes()
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val options = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()?.also { pictures.put(src, it) }
            }.getOrNull()
        }
    }
    return image
}

@Composable
private fun Seek(modifier: Modifier) {
    val state by Playback.state.collectAsState()
    val now = progress(state)
    var drag by remember { mutableStateOf<Float?>(null) }
    Slider(drag ?: fraction(now), { drag = it }, modifier, enabled = now.second > 0, onValueChangeFinished = { drag?.let { Playback.player.seekTo((it * now.second).toLong()) }; drag = null })
}

@Composable
private fun Bars(n: JSONObject, color: Color, modifier: Modifier) {
    val values = n.optJSONArray("values")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat() } }.orEmpty()
    val labels = n.optJSONArray("labels") ?: JSONArray()
    val top = values.maxOrNull()?.takeIf { it > 0 } ?: 1f
    Row(modifier.then(if (n.has("height")) Modifier else Modifier.height(140.dp)), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            val high by animateFloatAsState((v / top).coerceIn(0.02f, 1f), label = "bar")
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Bottom, Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f), Alignment.BottomCenter) { Box(Modifier.fillMaxWidth().fillMaxHeight(high).background(color, RoundedCornerShape(6.dp))) }
                if (labels.length() > i) Text(labels.optString(i), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Drawing(n: JSONObject, modifier: Modifier) {
    val shapes = n.optJSONArray("shapes")?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() }.orEmpty()
    val colors = shapes.map { color(it.optString("color")) ?: LocalContentColor.current }
    val paths = remember(n) { shapes.map { s -> s.optString("path").takeIf { it.isNotEmpty() && it != "null" }?.let { runCatching { PathParser().parsePathString(it).toPath() }.getOrNull() } } }
    val field = n.optJSONArray("view")
    val w = field?.optDouble(0, 100.0)?.toFloat() ?: 100f; val h = field?.optDouble(1, 100.0)?.toFloat() ?: 100f
    Canvas(modifier) {
        val k = minOf(size.width / w, size.height / h)
        scale(k, Offset.Zero) {
            shapes.forEachIndexed { i, s ->
                val a = s.optJSONArray("n") ?: JSONArray()
                fun v(at: Int) = a.optDouble(at, 0.0).toFloat()
                val how = if (s.optBoolean("fill", true)) Fill else Stroke((s.number("line") ?: 2f), cap = StrokeCap.Round)
                when (s.optString("k")) {
                    "line" -> drawLine(colors[i], Offset(v(0), v(1)), Offset(v(2), v(3)), s.number("line") ?: 2f, StrokeCap.Round)
                    "circle" -> drawCircle(colors[i], v(2), Offset(v(0), v(1)), style = how)
                    "rect" -> drawRoundRect(colors[i], Offset(v(0), v(1)), Size(v(2), v(3)), CornerRadius(v(4)), how)
                    "arc" -> drawArc(colors[i], v(3), v(4), how == Fill, Offset(v(0) - v(2), v(1) - v(2)), Size(v(2) * 2, v(2) * 2), style = how)
                    "path" -> paths[i]?.let { drawPath(it, colors[i], style = how) }
                }
            }
        }
    }
}
