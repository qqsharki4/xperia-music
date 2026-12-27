package icu.xperia.music.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import icu.xperia.music.App
import icu.xperia.music.Demo
import icu.xperia.music.player.Playback
import icu.xperia.music.player.TrackFiles
import icu.xperia.music.tg.Library
import icu.xperia.music.tg.human
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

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

    private val loaded = CompletableDeferred<Unit>()

    fun init(context: Context) {
        helper = Helper(context)
        if (!Demo.on) collectAlbums(context)
        App.scope.launch(disk) {
            val db = helper.readableDatabase
            val saved = db.rawQuery("SELECT id, album, artist, number FROM tags", null).use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0), AlbumTag(c.getString(1), c.getString(2), c.getInt(3))) }
            }
            tags.update { saved + it }
            loaded.complete(Unit)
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

    /** Трек из поиска теперь лежит в чате: в плейлистах меняем его на тот, что не устареет. */
    fun settle(old: Track, new: Track) = playlists.value.forEach { p ->
        if (p.tracks.any { it.uniqueId == old.uniqueId && it.messageId == 0L }) edit(p.id) { all -> all.map { if (it.uniqueId == old.uniqueId && it.messageId == 0L) new else it }.distinctBy { it.uniqueId } }
    }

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
    fun mainArtist(s: String): String = s.split(Regex("""(?i)\s*(?:,|;| feat\.? | ft\.? | x )\s*""")).first().ifBlank { s }.trim()

    /** latest: последние находки, свежая первой. */
    data class Scan(val done: Int, val total: Int, val latest: List<Track> = emptyList())

    val scan = MutableStateFlow<Scan?>(null)
    val scanError = MutableStateFlow<String?>(null)
    private var scanJob: Job? = null
    @Volatile private var auto = false // нынешний поиск запущен сам, а не кнопкой
    @Volatile private var stopped = false // остановили кнопкой: до перезапуска сам не начнётся
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Альбомы собираются сами, когда есть Wi-Fi: сначала вся музыка, потом каждый новый трек. */
    @OptIn(FlowPreview::class)
    private fun collectAlbums(context: Context) {
        App.scope.launch {
            loaded.await()
            launch { unmetered(context).collect { free -> if (!free && auto) scanJob?.cancel() } }
            combine(Library.tracks, Library.loading, unmetered(context), scan.map { it == null }.distinctUntilChanged()) { tracks, loading, free, idle ->
                if (!loading && free && idle) tracks else emptyList()
            }.debounce(3_000).collect { if (it.isNotEmpty() && !stopped && !Demo.on) startScan(it, true) }
        }
    }

    /** Есть ли сеть, за которую не платят по мегабайтам. */
    private fun unmetered(context: Context): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) { trySend(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) }
            override fun onLost(network: Network) { trySend(false) }
        }
        trySend(false)
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    /** Скачивает начало каждого непроверенного файла и читает из него альбом. */
    @Synchronized
    fun startScan(tracks: List<Track>, byItself: Boolean = false) {
        if (scanJob?.isActive == true) return
        if (!byItself) { failed.clear(); stopped = false }
        val playing = Playback.state.value.track?.uniqueId
        val todo = tracks.distinctBy { it.uniqueId }.filter { it.uniqueId !in tags.value && it.uniqueId !in failed && it.uniqueId != playing }
        if (todo.isEmpty()) return
        auto = byItself
        scanError.value = null
        scanJob = App.scope.launch(Dispatchers.IO) {
            val limit = Semaphore(3)
            scan.value = Scan(0, todo.size)
            try {
                coroutineScope {
                    todo.map { t ->
                        async {
                            limit.withPermit {
                                // Один битый файл не повод останавливаться. Он останется непроверенным
                                // Играющий трек качает плеер, второй запрос сбил бы ему загрузку. Его альбом плеер прочитает сам
                                runCatching { t.key != Playback.state.value.track?.key && readTag(t) }.onSuccess { if (it) found(t) }
                                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else { failed.add(t.uniqueId); scanError.value = it.human() } }
                                scan.update { it?.copy(done = it.done + 1) }
                            }
                        }
                    }.awaitAll()
                }
                kotlinx.coroutines.delay(500) // чтобы на экране успело показаться «всё проверено»
            } finally {
                scan.value = null
            }
        }
    }

    /** В стопку находок кладём только новый альбом. */
    private fun found(t: Track) {
        val album = tags.value[t.uniqueId]?.album ?: return
        scan.update { s -> if (s == null || s.latest.any { tags.value[it.uniqueId]?.album == album }) s else s.copy(latest = (listOf(t) + s.latest).take(4)) }
    }

    /** Для демо-режима: поиск понарошку, чтобы посмотреть анимацию. */
    fun demoScan(tracks: List<Track>) {
        App.scope.launch {
            loaded.await()
            val real = tags.value
            tags.value = emptyMap()
            kotlinx.coroutines.delay(4_000)
            scan.value = Scan(0, tracks.size)
            for (t in tracks) {
                kotlinx.coroutines.delay(600)
                real[t.uniqueId]?.let { tag -> tags.update { it + (t.uniqueId to tag) }; found(t) }
                scan.update { it?.copy(done = it.done + 1) }
            }
            kotlinx.coroutines.delay(500)
            scan.value = null
        }
    }

    fun stopScan() { stopped = true; scanJob?.cancel() }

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
