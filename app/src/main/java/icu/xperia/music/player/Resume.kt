package icu.xperia.music.player

import android.content.Context
import androidx.core.content.edit
import icu.xperia.music.App
import icu.xperia.music.Demo
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Accounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Где остановились: очередь лежит в файле, а место в ней отдельно, потому что меняется каждые несколько секунд. */
object Resume {
    class Saved(val queue: List<Track>, val source: List<Track>, val order: IntArray?, val index: Int, val positionMs: Long, val origin: String)

    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val file get() = File(App.instance.filesDir, "queue.json")
    private val place get() = App.instance.getSharedPreferences("resume", Context.MODE_PRIVATE)

    fun place(track: Track, index: Int, positionMs: Long) = place.edit { putString("key", track.key); putInt("index", index); putLong("ms", positionMs) }

    /** order: порядок перемешивания, чтобы после перезапуска дальше шли те же треки. */
    fun queue(queue: List<Track>, source: List<Track>, order: IntArray, origin: String) {
        App.scope.launch(disk) {
            runCatching {
                if (queue.isEmpty()) { file.delete(); return@launch }
                val json = JSONObject().put("queue", pack(queue)).put("order", JSONArray(order.toList())).put("origin", origin)
                if (source != queue) json.put("source", pack(source))
                val tmp = File(App.instance.filesDir, "queue.tmp")
                tmp.writeText(json.toString())
                tmp.renameTo(file)
            }
        }
    }

    suspend fun load(): Saved? = withContext(disk) {
        runCatching {
            val json = JSONObject(file.readText())
            val all = unpack(json.getJSONArray("queue"))
            // Из аккаунта могли выйти, его треки больше не сыграть
            val queue = all.filter(::playable)
            if (queue.isEmpty()) return@runCatching null
            val key = place.getString("key", null)
            val index = place.getInt("index", 0).takeIf { queue.getOrNull(it)?.key == key } ?: queue.indexOfFirst { it.key == key }
            val order = json.optJSONArray("order")?.let { a -> IntArray(a.length()) { a.getInt(it) } }?.takeIf { it.size == queue.size && it.sorted() == queue.indices.toList() }
            Saved(queue, json.optJSONArray("source")?.let { unpack(it).filter(::playable) } ?: queue, order, index.coerceAtLeast(0), if (index >= 0) place.getLong("ms", 0) else 0, json.optString("origin"))
        }.getOrNull()
    }

    private fun playable(t: Track) = Demo.on || Accounts.get(t.account) != null
    private fun pack(list: List<Track>) = JSONArray().apply { list.forEach { put(it.toJson()) } }
    private fun unpack(a: JSONArray) = List(a.length()) { Track.fromJson(a.getJSONObject(it)) }
}
