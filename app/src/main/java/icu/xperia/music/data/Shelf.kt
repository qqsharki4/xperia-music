package icu.xperia.music.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import icu.xperia.music.App
import icu.xperia.music.player.Playback
import icu.xperia.music.player.TrackFiles
import icu.xperia.music.tg.human
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class Playlist(val id: Long, val name: String, val tracks: List<Track>)

data class AlbumTag(val album: String, val artist: String, val number: Int)

data class Album(val key: String, val title: String, val artist: String, val tracks: List<Track>)

/** Плейлисты и названия альбомов. Хранятся только на этом телефоне. */
object Shelf {
    const val FAVORITES = 1L

    private lateinit var helper: Helper
    private val disk = Dispatchers.IO.limitedParallelism(1)

    val playlists = MutableStateFlow<List<Playlist>>(emptyList())

    /** По uniqueId файла. Пустой альбом значит «проверили, в файле его нет». */
    val tags = MutableStateFlow<Map<String, AlbumTag>>(emptyMap())

    private class Helper(context: Context) : SQLiteOpenHelper(context, "shelf.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
            db.execSQL("CREATE TABLE items(playlist INTEGER NOT NULL, pos INTEGER NOT NULL, track TEXT NOT NULL)")
            db.execSQL("CREATE INDEX items_playlist ON items(playlist, pos)")
            db.execSQL("CREATE TABLE tags(id TEXT PRIMARY KEY, album TEXT NOT NULL, artist TEXT NOT NULL, number INTEGER NOT NULL)")
            db.execSQL("INSERT INTO playlists(id, name) VALUES($FAVORITES, 'Любимое')")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    }

    fun init(context: Context) {
        helper = Helper(context)
        App.scope.launch(disk) {
            val db = helper.readableDatabase
            val saved = db.rawQuery("SELECT id, album, artist, number FROM tags", null).use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0), AlbumTag(c.getString(1), c.getString(2), c.getInt(3))) }
            }
            tags.update { saved + it }
            val items = HashMap<Long, MutableList<Track>>()
            db.rawQuery("SELECT playlist, track FROM items ORDER BY playlist, pos", null).use { c ->
                while (c.moveToNext()) runCatching { items.getOrPut(c.getLong(0)) { ArrayList() }.add(Track.fromJson(JSONObject(c.getString(1)))) }
            }
            playlists.value = db.rawQuery("SELECT id, name FROM playlists ORDER BY id", null).use { c ->
                buildList { while (c.moveToNext()) add(Playlist(c.getLong(0), c.getString(1), items[c.getLong(0)].orEmpty())) }
            }
        }
    }

    // --- Плейлисты ---

    fun create(name: String, tracks: List<Track> = emptyList(), then: (Long) -> Unit = {}) {
        App.scope.launch(disk) {
            val id = helper.writableDatabase.insert("playlists", null, ContentValues().apply { put("name", name.trim()) })
            playlists.update { it + Playlist(id, name.trim(), emptyList()) }
            setTracks(id) { tracks }
            withContext(Dispatchers.Main) { then(id) }
        }
    }

    fun rename(id: Long, name: String) {
        App.scope.launch(disk) {
            helper.writableDatabase.update("playlists", ContentValues().apply { put("name", name.trim()) }, "id=?", arrayOf("$id"))
            playlists.update { all -> all.map { if (it.id == id) it.copy(name = name.trim()) else it } }
        }
    }

    fun delete(id: Long) {
        if (id == FAVORITES) return
        App.scope.launch(disk) {
            helper.writableDatabase.delete("items", "playlist=?", arrayOf("$id"))
            helper.writableDatabase.delete("playlists", "id=?", arrayOf("$id"))
            playlists.update { all -> all.filterNot { it.id == id } }
        }
    }

    fun edit(id: Long, change: (List<Track>) -> List<Track>) { App.scope.launch(disk) { setTracks(id, change) } }

    /** Повторно один и тот же трек в плейлист не кладём. */
    fun add(id: Long, tracks: List<Track>) = edit(id) { old -> (old + tracks).distinctBy { it.uniqueId } }

    fun toggleFavorite(t: Track) = edit(FAVORITES) { old ->
        if (old.any { it.uniqueId == t.uniqueId }) old.filterNot { it.uniqueId == t.uniqueId } else listOf(t) + old
    }

    private fun setTracks(id: Long, change: (List<Track>) -> List<Track>) {
        val list = change(playlists.value.find { it.id == id }?.tracks ?: return)
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("items", "playlist=?", arrayOf("$id"))
            list.forEachIndexed { i, t ->
                db.insert("items", null, ContentValues().apply { put("playlist", id); put("pos", i); put("track", t.toJson().toString()) })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        playlists.update { all -> all.map { if (it.id == id) it.copy(tracks = list) else it } }
    }

    // --- Альбомы ---

    fun saveTag(t: Track, tag: AlbumTag) {
        if (tags.value[t.uniqueId] == tag) return
        tags.update { it + (t.uniqueId to tag) }
        App.scope.launch(disk) {
            helper.writableDatabase.insertWithOnConflict("tags", null, ContentValues().apply {
                put("id", t.uniqueId); put("album", tag.album); put("artist", tag.artist); put("number", tag.number)
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun albums(tracks: List<Track>, tags: Map<String, AlbumTag>): List<Album> = tracks.distinctBy { it.uniqueId }
        .filter { !tags[it.uniqueId]?.album.isNullOrBlank() }
        .groupBy { t -> tags.getValue(t.uniqueId).let { it.album.lowercase() + "\n" + it.artist.ifEmpty { mainArtist(t.artist) }.lowercase() } }
        .map { (key, list) ->
            val tag = tags.getValue(list.first().uniqueId)
            Album(key, tag.album, tag.artist.ifEmpty { mainArtist(list.first().artist) }, list.sortedBy { tags.getValue(it.uniqueId).number })
        }.sortedWith(compareByDescending<Album> { it.tracks.size }.thenBy { it.title.lowercase() })

    /** Первый исполнитель без гостей. */
    fun mainArtist(s: String): String = s.split(Regex("""(?i)\s*(?:,|;| & | feat\.? | ft\.? | x )\s*""")).first().ifBlank { s }.trim()

    data class Scan(val done: Int, val total: Int, val found: Int)

    val scan = MutableStateFlow<Scan?>(null)
    val scanError = MutableStateFlow<String?>(null)
    private var scanJob: Job? = null

    /** Скачивает начало каждого непроверенного файла и читает из него альбом. */
    fun startScan(tracks: List<Track>) {
        if (scanJob?.isActive == true) return
        val todo = tracks.distinctBy { it.uniqueId }.filter { it.uniqueId !in tags.value }
        scanError.value = null
        scanJob = App.scope.launch(Dispatchers.IO) {
            val done = AtomicInteger(); val found = AtomicInteger(); val limit = Semaphore(3)
            scan.value = Scan(0, todo.size, 0)
            try {
                coroutineScope {
                    todo.map { t ->
                        async {
                            limit.withPermit {
                                // Один битый файл не повод останавливаться. Он останется непроверенным
                                // Играющий трек качает плеер, второй запрос сбил бы ему загрузку. Его альбом плеер прочитает сам
                                runCatching { t.key != Playback.state.value.track?.key && readTag(t) }.onSuccess { if (it) found.incrementAndGet() }
                                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else scanError.value = it.human() }
                                scan.value = Scan(done.incrementAndGet(), todo.size, found.get())
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                scan.value = null
            }
        }
    }

    fun stopScan() { scanJob?.cancel() }

    private suspend fun readTag(t: Track): Boolean {
        val (td, file) = TrackFiles.resolve(t.key)
        suspend fun head(size: Long): ByteArray {
            var f = file
            if (!f.local.isDownloadingCompleted) f = td.send(TdApi.DownloadFile(file.id, 1, 0, size, true))
            return File(f.local.path).inputStream().use { input ->
                val buffer = ByteArray(size.toInt())
                var n = 0
                while (n < buffer.size) { val r = input.read(buffer, n, buffer.size - n); if (r < 0) break; n += r }
                buffer.copyOf(n)
            }
        }
        val first = head(HEAD)
        var tag = TagReader.read(first)
        // Большая обложка может стоять раньше названия альбома, тогда дочитываем теги до конца
        val whole = TagReader.id3Size(first)
        if (tag == null && whole > HEAD) tag = TagReader.read(head(minOf(whole.toLong(), 2_000_000)))
        saveTag(t, AlbumTag(tag?.album.orEmpty(), tag?.albumArtist.orEmpty(), tag?.number ?: 0))
        return tag != null
    }

    const val HEAD = 131_072L
}
