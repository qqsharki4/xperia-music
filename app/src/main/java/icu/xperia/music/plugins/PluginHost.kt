package icu.xperia.music.plugins

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import icu.xperia.music.App
import icu.xperia.music.data.Track
import icu.xperia.music.player.PlayEvent
import icu.xperia.music.player.PlayTracker
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds

data class PluginInfo(
    val id: String, val name: String, val version: String, val author: String, val description: String, val enabled: Boolean,
)

data class PluginSetting(val kind: String, val key: String, val title: String, val hint: String, val value: Any?)

/** Хранит плагины и запускает их. Python стартует, только если есть включённые плагины. */
object PluginHost {
    val plugins = MutableStateFlow<List<PluginInfo>>(emptyList())
    val logs = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    private val thread = Dispatchers.IO.limitedParallelism(1)
    private val dir get() = File(App.instance.filesDir, "plugins")
    private val prefs by lazy { App.instance.getSharedPreferences("plugins", 0) }

    private val host: PyObject by lazy {
        if (!Python.isStarted()) Python.start(AndroidPlatform(App.instance))
        Python.getInstance().getModule("xmusic_host")
    }

    fun init() {
        PlayTracker.listeners += ::onEvent
        // Музыка догрузилась или изменилась: плагины рисуют свои места заново
        App.scope.launch { Library.tracks.collectLatest { delay(700); redraw() } }
        // Трек мог смениться и без события: после запуска прошлый стоит на паузе
        App.scope.launch { Playback.state.map { Triple(it.track?.uniqueId, it.index, it.playing) }.distinctUntilChanged().collectLatest { delay(250); redraw() } }
        App.scope.launch(thread) {
            val a = JSONArray(prefs.getString("list", "[]"))
            plugins.value = List(a.length()) { a.getJSONObject(it).toInfo(a.getJSONObject(it).getBoolean("enabled")) }
            val on = plugins.value.filter { it.enabled }
            if (on.isEmpty()) return@launch
            // Плагин может уронить приложение при запуске. Два таких раза подряд, и на третий запускаемся без плагинов
            val fell = if (crashed()) prefs.getInt("starting", 0) else 0
            if (fell >= 2) {
                App.scope.launch(Dispatchers.Main) { safe = true }
                on.forEach { log(it.id, "Не запущен: приложение дважды закрылось сразу после старта") }
                return@launch
            }
            prefs.edit().putInt("starting", fell + 1).commit()
            on.forEach { start(it.id) }
            App.scope.launch { delay(12.seconds); prefs.edit().putInt("starting", 0).apply() }
        }
    }

    private fun redraw() {
        if (!safe && plugins.value.any { it.enabled }) App.scope.launch(thread) { runCatching { host.callAttr("refresh_all") } }
    }

    /** Прошлый запуск закончился падением, а не тем, что приложение закрыли. */
    private fun crashed(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return true
        val last = App.instance.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return true
        return last.reason in setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
    }

    /** Приложение запустилось без плагинов, потому что с ними падало. */
    var safe by mutableStateOf(false)
        private set

    /** Снова запустить все включённые. */
    fun retry() {
        safe = false
        prefs.edit().putInt("starting", 0).commit()
        App.scope.launch(thread) { plugins.value.filter { it.enabled }.forEach { start(it.id) } }
    }

    private fun JSONObject.toInfo(enabled: Boolean) = PluginInfo(
        getString("id"), getString("name"), getString("version"), getString("author"), getString("description"), enabled,
    )

    private fun source(id: String) = File(dir, "$id.py")

    private fun start(id: String) {
        try {
            host.callAttr("load", source(id).readText(), File(dir, id).path, PluginBridge)
        } catch (e: Exception) {
            log(id, e.message ?: e.toString())
        }
    }

    private fun onEvent(e: PlayEvent) {
        if (plugins.value.none { it.enabled }) return
        val name = when (e) {
            is PlayEvent.Started -> "start"
            is PlayEvent.Paused -> "pause"
            is PlayEvent.Resumed -> "resume"
            is PlayEvent.Scrobble -> "scrobble"
            is PlayEvent.Finished -> "finish"
        }
        val data = e.track.brief().put("started_at", e.startedAt / 1000).put("listened", e.listenedMs / 1000).toString()
        App.scope.launch(thread) { runCatching { host.callAttr("dispatch", name, data) } }
    }

    /** Читает сведения из файла, не запуская его. */
    suspend fun inspect(source: String): PluginInfo = withContext(thread) {
        try {
            JSONObject(host.callAttr("inspect_source", source).toString()).toInfo(true)
        } catch (e: PyException) {
            throw IllegalArgumentException(e.message?.removePrefix("ValueError: "))
        }
    }

    suspend fun install(info: PluginInfo, source: String) = withContext(thread) {
        dir.mkdirs()
        source(info.id).writeText(source)
        plugins.update { list -> list.filterNot { it.id == info.id } + info.copy(enabled = true) }
        save()
        start(info.id)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        App.scope.launch(thread) {
            plugins.update { list -> list.map { if (it.id == id) it.copy(enabled = enabled) else it } }
            save()
            if (enabled) start(id) else host.callAttr("unload", id)
        }
    }

    fun remove(id: String) {
        App.scope.launch(thread) {
            val wasEnabled = plugins.value.any { it.id == id && it.enabled }
            plugins.update { list -> list.filterNot { it.id == id } }
            save()
            if (wasEnabled) host.callAttr("unload", id)
            source(id).delete()
            File(dir, id).deleteRecursively()
            logs.update { it - id }
        }
    }

    suspend fun settings(id: String): List<PluginSetting> = withContext(thread) {
        val a = JSONArray(host.callAttr("describe", id).toString())
        List(a.length()) {
            val o = a.getJSONObject(it)
            PluginSetting(o.getString("kind"), o.getString("key"), o.getString("title"), o.getString("hint"), o.opt("value"))
        }
    }

    fun set(id: String, key: String, value: Any) {
        val json = if (value is String) JSONObject.quote(value) else value.toString()
        App.scope.launch(thread) { host.callAttr("set_value", id, key, json) }
    }

    fun press(id: String, method: String) {
        App.scope.launch(thread) { host.callAttr("press", id, method) }
    }

    /** Нажатие в интерфейсе плагина. value: JSON или null, если это просто нажатие. */
    fun event(tree: PluginTree, key: String, value: String? = null) {
        App.scope.launch(thread) { host.callAttr("ui_event", tree.plugin, tree.place, tree.version, key, value) }
    }

    /** Пункт меню трека. */
    fun menu(b: PluginButton, t: Track) { App.scope.launch(thread) { host.callAttr("menu", b.plugin, b.method, t.brief().toString()) } }

    fun screen(plugin: String, method: String, opened: Boolean) { App.scope.launch(thread) { host.callAttr("screen", plugin, method, opened) } }

    /** View от плагина. Вызывать из главного потока. */
    fun view(tree: PluginTree, key: String, context: android.content.Context): android.view.View? = try {
        host.callAttr("make_view", tree.plugin, tree.place, tree.version, key, context)?.toJava(android.view.View::class.java)
    } catch (e: Exception) { log(tree.plugin, e.message ?: e.toString()); null }

    /** Текст от плагина: LRC или простой. null: ни у кого нет. */
    suspend fun lyrics(title: String, artist: String, seconds: Int): Pair<String, String>? {
        for (id in PluginUi.singers) {
            // Поток у каждого вопроса свой: медленный плагин не задерживает остальные
            val answer = App.scope.async(Dispatchers.IO) { runCatching { host.callAttr("lyrics", id, title, artist, seconds)?.toString() }.getOrNull() }
            val text = withTimeoutOrNull(10.seconds) { answer.await() }
            if (!text.isNullOrBlank()) return (plugins.value.find { it.id == id }?.name ?: id) to text
        }
        return null
    }

    fun log(id: String, text: String) {
        val line = "${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)} $text"
        logs.update { it + (id to (it[id].orEmpty() + line).takeLast(100)) }
    }

    private fun save() {
        val a = JSONArray()
        plugins.value.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("version", it.version).put("author", it.author)
                .put("description", it.description).put("enabled", it.enabled))
        }
        prefs.edit().putString("list", a.toString()).apply()
    }
}

/** Трек для плагина. */
fun Track.brief(): JSONObject = JSONObject().put("title", title).put("artist", artist).put("duration", durationSec).put("key", key)

/** То, что плагин может попросить у приложения. Вызывается из Python, из потока плагина. */
object PluginBridge {
    private val main = Handler(Looper.getMainLooper())

    fun log(plugin: String, text: String) = PluginHost.log(plugin, text)

    fun toast(text: String) { main.post { Toast.makeText(App.instance, text, Toast.LENGTH_LONG).show() } }

    fun control(action: String) {
        main.post {
            val p = Playback.player
            if (action.startsWith("seek:")) return@post p.seekTo((action.drop(5).toDouble() * 1000).toLong().coerceAtLeast(0))
            if (action.startsWith("speed:")) return@post p.setPlaybackSpeed(action.drop(6).toFloat().coerceIn(0.25f, 4f))
            when (action) {
                "toggle" -> Playback.toggle()
                "play" -> if (!Playback.going && p.mediaItemCount > 0) Playback.resume()
                "pause" -> p.pause()
                "next" -> p.seekToNext()
                "previous" -> p.seekToPrevious()
            }
        }
    }

    fun library(): String = JSONArray().also { a ->
        Library.tracks.value.forEach { a.put(it.brief()) }
    }.toString()

    fun queue(): String = JSONArray().also { a -> Playback.state.value.queue.forEach { a.put(it.brief()) } }.toString()

    fun now(): String {
        val s = Playback.state.value
        val t = s.track ?: return "{}"
        return t.brief().put("index", s.index).put("playing", s.playing).put("position", (Playback.demoPosition ?: wait { Playback.player.currentPosition }) / 1000.0).toString()
    }

    /** Включить трек, поставить его следующим или последним. */
    fun track(how: String, key: String): Boolean = wait {
        val all = Library.tracks.value.distinctBy { it.uniqueId }
        val queue = Playback.state.value.queue
        val t = (all + queue).find { it.key == key } ?: Library.tracks.value.find { it.key == key } ?: return@wait false
        when (how) {
            "next" -> Playback.playNext(t, false) != Playback.Placed.PLAYING
            "last" -> Playback.enqueue(t)
            else -> {
                val list = if (all.any { it.uniqueId == t.uniqueId }) all else queue
                Playback.play(list, list.indexOfFirst { it.uniqueId == t.uniqueId })
                true
            }
        }
    }

    /** Плеер живёт на главном потоке: спрашиваем там и ждём ответа. */
    private fun <T> wait(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val task = java.util.concurrent.FutureTask(block)
        main.post(task)
        return task.get(5, java.util.concurrent.TimeUnit.SECONDS)
    }

    // ---------- Интерфейс ----------

    fun show(plugin: String, place: String, version: Int, json: String) {
        val root = if (json.isEmpty()) null else JSONObject(json)
        main.post { if (root == null) PluginUi.trees.remove(plugin to place) else PluginUi.trees[plugin to place] = PluginTree(plugin, place, version, root) }
    }

    /** Плагин запустился: вот его кнопки и экраны. */
    fun ready(plugin: String, json: String, lyrics: Boolean) {
        val a = JSONArray(json)
        val own = List(a.length()) { a.getJSONObject(it) }.map { PluginButton(plugin, it.getString("kind") == "screen", it.getString("key"), it.getString("title"), it.optString("hint"), it.optString("icon")) }
        if (lyrics) PluginUi.singers += plugin
        main.post { PluginUi.buttons.removeAll { it.plugin == plugin }; PluginUi.buttons += own }
    }

    /** Плагин выключили: убрать за ним всё. */
    fun gone(plugin: String) {
        Hooks.removeAll(plugin)
        PluginUi.singers -= plugin
        main.post {
            PluginUi.trees.keys.filter { it.first == plugin }.forEach { PluginUi.trees.remove(it) }
            PluginUi.buttons.removeAll { it.plugin == plugin }
            PluginUi.colors -= plugin
        }
    }

    fun open(plugin: String, method: String) { main.post { PluginUi.asked = "plugin/$plugin/$method" } }

    fun theme(plugin: String, json: String) {
        val o = JSONObject(json)
        val map = o.keys().asSequence().associateWith { Color.parseColor(o.getString(it)) }
        main.post { PluginUi.colors = if (map.isEmpty()) PluginUi.colors - plugin else PluginUi.colors + (plugin to map) }
    }

    private var window = WeakReference<android.app.Activity>(null)
    fun attach(activity: android.app.Activity) { window = WeakReference(activity) }
    fun activity(): android.app.Activity? = window.get()?.takeIf { !it.isDestroyed }

    fun onUi(plugin: String, function: PyObject) {
        main.post { try { function.call() } catch (e: Exception) { PluginHost.log(plugin, e.message ?: e.toString()) } }
    }

    // ---------- Перехват ----------

    fun hook(plugin: String, cls: String, method: String, args: String?, handler: PyObject) = Hooks.add(plugin, cls, method, args, handler)
    fun deoptimize(cls: String, method: String) = Hooks.deoptimize(cls, method)
}
