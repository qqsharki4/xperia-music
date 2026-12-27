package icu.xperia.music.plugins

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import icu.xperia.music.App
import icu.xperia.music.player.PlayEvent
import icu.xperia.music.player.PlayTracker
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalTime
import java.time.temporal.ChronoUnit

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
        App.scope.launch(thread) {
            val a = JSONArray(prefs.getString("list", "[]"))
            plugins.value = List(a.length()) { a.getJSONObject(it).toInfo(a.getJSONObject(it).getBoolean("enabled")) }
            plugins.value.filter { it.enabled }.forEach { start(it.id) }
        }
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
        val data = JSONObject().put("title", e.track.title).put("artist", e.track.artist).put("duration", e.track.durationSec)
            .put("started_at", e.startedAt / 1000).put("listened", e.listenedMs / 1000).toString()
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

/** То, что плагин может попросить у приложения. Вызывается из Python, из потока плагина. */
object PluginBridge {
    private val main = Handler(Looper.getMainLooper())

    fun log(plugin: String, text: String) = PluginHost.log(plugin, text)

    fun toast(text: String) { main.post { Toast.makeText(App.instance, text, Toast.LENGTH_LONG).show() } }

    fun control(action: String) {
        main.post {
            val p = Playback.player
            when (action) {
                "play" -> if (!p.playWhenReady && p.mediaItemCount > 0) Playback.toggle()
                "pause" -> p.pause()
                "next" -> p.seekToNext()
                "previous" -> p.seekToPrevious()
            }
        }
    }

    fun library(): String = JSONArray().also { a ->
        Library.tracks.value.forEach { a.put(JSONObject().put("title", it.title).put("artist", it.artist).put("duration", it.durationSec)) }
    }.toString()
}
