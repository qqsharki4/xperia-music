package icu.xperia.music.player

import icu.xperia.music.Demo
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.common.Timeline
import android.os.SystemClock
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import icu.xperia.music.App
import icu.xperia.music.data.AlbumTag
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerState(
    val track: Track? = null,
    val index: Int = 0,
    val queue: List<Track> = emptyList(),
    /** Плейлист, альбом или чат, из которого включили музыку. */
    val source: List<Track> = emptyList(),
    /** Что это за место, см. Origin. */
    val origin: String = "",
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val artwork: ByteArray? = null,
    val error: String? = null,
    /** То же, что playing, но короткая подгрузка после перемотки его не сбрасывает: кнопка и волна не дёргаются. */
    val active: Boolean = playing,
)

/** Плеер и очередь. Вызывать только из главного потока. */
@OptIn(UnstableApi::class)
object Playback {
    val state = MutableStateFlow(PlayerState())

    val player: ExoPlayer by lazy {
        ExoPlayer.Builder(App.instance, Rhythm.Factory(App.instance))
            .setMediaSourceFactory(DefaultMediaSourceFactory(TdDataSource.Factory(), DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build().also {
                // До слушателя: он обращается к самому плееру, а тот ещё создаётся
                it.repeatMode = Prefs.repeat
                it.shuffleModeEnabled = Prefs.shuffle
                state.update { s -> s.copy(repeat = Prefs.repeat, shuffle = Prefs.shuffle) }
                it.addListener(listener)
                PlayTracker.attach(it)
            }
    }

    private val listener = object : Player.Listener {
        override fun onRepeatModeChanged(repeatMode: Int) { Prefs.repeat = repeatMode }
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { Prefs.shuffle = shuffleModeEnabled }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK && old.mediaItemIndex == new.mediaItemIndex) sought = SystemClock.elapsedRealtime()
            if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) Rhythm.jumped()
            // Мелкие поправки внутри самого плеера не перемотка
            if (reason != Player.DISCONTINUITY_REASON_INTERNAL || kotlin.math.abs(new.positionMs - old.positionMs) > 1000) jumps++
        }

        override fun onEvents(player: Player, events: Player.Events) {
            Rhythm.moved(player.isPlaying, player.playbackParameters.speed)
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) player.currentMediaItem?.track?.let { queued -= it.key } // дождался своей очереди
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                state.update { s -> s.copy(queue = List(player.mediaItemCount) { player.getMediaItemAt(it).track!! }) }
            }
            state.update {
                it.copy(
                    track = player.currentMediaItem?.track,
                    index = player.currentMediaItemIndex,
                    playing = player.isPlaying,
                    active = player.isPlaying || loading(player),
                    shuffle = player.shuffleModeEnabled,
                    repeat = player.repeatMode,
                    speed = if (rewinding) it.speed else player.playbackParameters.speed,
                    artwork = player.mediaMetadata.artworkData,
                    error = if (player.playerError == null) null else it.error,
                )
            }
            showLoading()
            measure()
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_STATE_CHANGED)) keepPlace()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) keepQueue() }

        /** Альбом из тегов играющего файла запоминаем: так полка пополняется сама. */
        override fun onMediaMetadataChanged(metadata: MediaMetadata) {
            val t = player.currentMediaItem?.track ?: return
            val album = metadata.albumTitle?.toString()?.trim().orEmpty()
            if (album.isNotEmpty()) Shelf.saveTag(t, AlbumTag(album, metadata.albumArtist?.toString()?.trim().orEmpty(), metadata.trackNumber ?: 0))
        }

        override fun onPlayerError(error: PlaybackException) {
            state.update { it.copy(error = error.cause?.message ?: error.message) }
        }
    }

    private var keeping: Job? = null
    private var ticking: Job? = null
    private var restored = false
    private var restoring: Job? = null

    /** Ждёт, пока вернётся сохранённая очередь. */
    suspend fun ready() = withContext(Dispatchers.Main) { restore(); restoring?.join() }

    val position: Long get() = demoPosition ?: if (state.value.track == null) 0 else player.currentPosition

    /** Ближайшие треки в том порядке, в каком они сыграют, с местами в очереди. */
    fun upcoming(count: Int): List<Pair<Int, Track>> {
        val s = state.value
        if (s.track == null) return emptyList()
        if (demoPosition != null) return s.queue.withIndex().drop(s.index + 1).take(count).map { it.index to it.value }
        val at = player.currentMediaItemIndex
        val line = if (player.shuffleModeEnabled) order().let { it.drop(it.indexOf(at) + 1) } else (at + 1 until player.mediaItemCount).toList()
        return line.take(count).mapNotNull { i -> player.getMediaItemAt(i).track?.let { i to it } }
    }

    private fun keepQueue() {
        keeping?.cancel()
        keeping = App.scope.launch(Dispatchers.Main) {
            delay(300) // очередь часто меняется в несколько шагов подряд
            Resume.queue(List(player.mediaItemCount) { player.getMediaItemAt(it).track!! }, state.value.source, order().toIntArray(), state.value.origin)
        }
    }

    private fun keepPlace() {
        val t = player.currentMediaItem?.track ?: return
        Resume.place(t, player.currentMediaItemIndex, if (player.playbackState == Player.STATE_ENDED) 0 else player.currentPosition)
        if (player.isPlaying && ticking?.isActive != true) ticking = App.scope.launch(Dispatchers.Main) {
            while (player.isPlaying) { delay(5_000); if (player.isPlaying) keepPlace() }
        }
    }

    /** Возвращает очередь и место, где остановились в прошлый раз. Само не играет и ничего не качает, пока не нажмут «играть». */
    fun restore() {
        if (restored || Demo.on && Demo.screen != "resume") return
        restored = true
        restoring = App.scope.launch(Dispatchers.Main) {
            val saved = Resume.load() ?: return@launch
            if (player.mediaItemCount > 0) return@launch // уже успели что-то включить
            state.update { it.copy(source = saved.source, origin = saved.origin) }
            player.setMediaItems(saved.queue.map(::item), saved.index, saved.positionMs)
            saved.order?.let { player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(it, System.nanoTime())) }
        }
    }

    private var waitingForData: Job? = null
    private var sought = 0L

    private fun loading(p: Player) = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady && p.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

    /** Кружок загрузки только для настоящего ожидания. Перемотка обычно подгружается за миг, и ради неё он не нужен. */
    private fun showLoading() {
        if (!loading(player)) {
            waitingForData?.cancel(); waitingForData = null
            if (state.value.buffering) state.update { it.copy(buffering = false) }
        } else if (waitingForData == null) {
            val patience = if (SystemClock.elapsedRealtime() - sought < 500) 3_000L else 400L
            waitingForData = App.scope.launch(Dispatchers.Main) { delay(patience); state.update { it.copy(buffering = true) } }
        }
    }

    private var measuring: Job? = null
    private var measured: String? = null

    /** У трека не указана длина: берём её у плеера, а если и он не знает, меряем файл, когда тот скачается. */
    private fun measure() {
        val t = player.currentMediaItem?.track
        if (measured == t?.key) return
        measuring?.cancel()
        measured = t?.key
        if (t == null || t.durationSec > 0) return
        measuring = App.scope.launch(Dispatchers.Main) {
            var tries = 0
            while (tries < 3) {
                delay(1000)
                var ms = player.duration
                if (ms <= 0) {
                    val path = TrackFiles.downloaded(t) ?: continue
                    ms = withContext(Dispatchers.IO) { Lengths.measure(path) }
                    tries++
                }
                if (ms <= 0) continue
                val known = t.copy(durationSec = (ms / 1000).toInt().coerceAtLeast(1))
                Lengths.save(t.uniqueId, known.durationSec)
                Library.measured(known)
                // Адрес у трека тот же, поэтому музыка не прерывается, меняется только подпись
                for (i in 0 until player.mediaItemCount) if (player.getMediaItemAt(i).track?.key == t.key) player.replaceMediaItem(i, item(known))
                break
            }
        }
    }

    /** Только для демо-режима: где стоит ползунок, когда плеер на самом деле молчит. */
    var demoPosition: Long? = null

    /** Сколько раз перематывали или меняли трек. */
    var jumps = 0; private set

    /** Кнопку «дальше» или «назад» держат: скорость временная, в настройках её не показываем. */
    private var rewinding = false

    /** Пока вызов не отменят, быстро крутит вперёд или назад и всё сильнее разгоняется. */
    suspend fun rewind(direction: Int, onRate: (Float) -> Unit) {
        val before = player.playbackParameters
        val steps = if (direction > 0) listOf(4f, 6f, 8f) else listOf(3f, 6f, 12f)
        var held = 0L
        rewinding = true
        try {
            while (true) {
                val rate = steps[(held / 2000).toInt().coerceAtMost(2)]
                onRate(rate)
                if (direction > 0 && player.isPlaying) player.setPlaybackSpeed(rate)
                else player.seekTo((player.currentPosition + (direction * rate * 200).toLong()).coerceIn(0, player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE))
                delay(200)
                held += 200
            }
        } finally {
            rewinding = false
            player.playbackParameters = before
            state.update { it.copy(speed = before.speed) }
        }
    }

    /** Переворачивает очередь, играющий трек не прерывается. */
    fun reverse() {
        val at = player.currentMediaItemIndex
        val all = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        if (all.size < 2) return
        player.removeMediaItems(at + 1, all.size)
        player.removeMediaItems(0, at)
        player.addMediaItems(all.drop(at + 1).reversed())
        player.moveMediaItem(player.currentMediaItemIndex, player.mediaItemCount - 1)
        player.addMediaItems(all.take(at).reversed())
    }

    val MediaItem.track: Track? get() = localConfiguration?.tag as? Track

    private fun item(t: Track): MediaItem = MediaItem.Builder().also { CoverLoader.tracks[t.key] = t }
        .setMediaId(t.key).setUri(Uri.parse(t.uri)).setTag(t)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setIsPlayable(true)
            .setExtras(Bundle().apply { putString(CoverLoader.TRACK, t.key) }).build())
        .build()

    fun play(queue: List<Track>, index: Int, origin: String = "") {
        startService()
        queued.clear()
        state.update { it.copy(source = queue, origin = origin) }
        player.setMediaItems(queue.map(::item), index, 0)
        player.prepare()
        resume()
    }

    /** Нажатие на трек в списке: играющий ставит на паузу и продолжает, любой другой включает. */
    fun tap(queue: List<Track>, index: Int, origin: String = "") {
        val current = player.currentMediaItem?.track
        if (current != null && current.key == queue.getOrNull(index)?.key && player.playbackState != Player.STATE_ENDED) toggle() else play(queue, index, origin)
    }

    /** Трек, найденный поиском в плеере. Если его уже нет в очереди, плейлист включается заново с этого места. */
    fun jump(t: Track, list: List<Track>) {
        val at = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).track?.key == t.key }
        when {
            at == null -> play(list, list.indexOfFirst { it.key == t.key }.coerceAtLeast(0), if (state.value.source.size > 1) state.value.origin else "")
            at == player.currentMediaItemIndex -> resume()
            else -> { player.seekToDefaultPosition(at); resume() }
        }
    }

    fun shuffleAll(queue: List<Track>, origin: String = "") {
        if (queue.isEmpty()) return
        player.shuffleModeEnabled = true
        play(queue, queue.indices.random(), origin)
    }

    /** Кого поставили следующими вручную. */
    private val queued = HashSet<String>()

    enum class Placed { PLAYING, NEXT, ONWARD }

    /** onward: дальше играет то, что стояло за этим треком. Если в очереди его не было, продолжать не с чего, и он просто встаёт следующим. */
    fun playNext(t: Track, onward: Boolean): Placed = when {
        onward && leap(t) -> Placed.ONWARD
        place(t, true) -> Placed.NEXT
        else -> Placed.PLAYING
    }

    private fun leap(t: Track): Boolean {
        if (player.mediaItemCount == 0) return false
        val current = player.currentMediaItemIndex
        val order = order()
        val at = order.indexOf(current)
        if (same(current, t)) return false
        val to = (order.drop(at + 1) + order.take(at)).firstOrNull { same(it, t) } ?: return false
        val later = Prefs.queue.value.later
        if (player.shuffleModeEnabled) {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(Order.jump(order, current, to, later).toIntArray(), System.nanoTime()))
            return true
        }
        val line = Order.jump(order.indices.toList(), current, to, later)
        when {
            to < current -> player.moveMediaItem(current, to)
            to == current + 1 -> {}
            later -> player.moveMediaItems(current + 1, to, player.mediaItemCount - (to - current - 1))
            else -> player.moveMediaItems(current + 1, to, current)
        }
        val now = IntArray(line.size).also { line.forEachIndexed { place, old -> it[old] = place } }
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.map { now[it] }.toIntArray(), System.nanoTime()))
        return true
    }

    private fun same(i: Int, t: Track) = player.getMediaItemAt(i).track.let { it?.key == t.key || it?.uniqueId == t.uniqueId }

    /** false: этот трек и так сейчас играет. */
    fun enqueue(t: Track) = place(t, false)

    /**
     * Ставит трек сразу за играющим или в конец. Если он уже есть в очереди, переезжает, а не повторяется.
     * Сам плейлист не меняется: включишь его заново, и порядок прежний.
     */
    private fun place(t: Track, next: Boolean): Boolean {
        if (player.mediaItemCount == 0) { play(listOf(t), 0); return true }
        val current = player.currentMediaItemIndex
        val rules = Prefs.queue.value
        if (!rules.twice && same(current, t)) return false
        // Плейлист может держать трек и дважды: переезжает тот, что сыграл бы раньше
        val before = order()
        val at = before.indexOf(current)
        val from = (before.drop(at + 1) + before.take(at)).firstOrNull { !rules.twice && same(it, t) } ?: player.mediaItemCount.also { player.addMediaItem(item(t)) }
        val order = order()
        val after = if (next && rules.inTurn) Order.tail(if (player.shuffleModeEnabled) order else order.indices.toList(), current, from) { player.getMediaItemAt(it).track?.key in queued } else current
        if (next) queued += t.key
        val to = Order.target(order.size, after, from, next)
        if (to != from) player.moveMediaItem(from, to)
        // Иначе при перемешивании трек попал бы на случайное место
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(Order.moved(order, after, from, to, next), System.nanoTime()))
        return true
    }

    /** В каком порядке очередь играет при перемешивании. */
    private fun order(): List<Int> {
        val timeline = player.currentTimeline
        return generateSequence(timeline.getFirstWindowIndex(true).takeIf { it != C.INDEX_UNSET }) { i ->
            timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true).takeIf { it != C.INDEX_UNSET }
        }.toList()
    }

    /** Просили играть, но звук забрало другое приложение: плеер молча ждёт. */
    private val waiting get() = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE

    /** Играет или вот-вот заиграет, и нажатие должно поставить паузу. */
    val going get() = player.playWhenReady && !waiting && player.playbackState != Player.STATE_ENDED && player.playerError == null

    fun toggle() { if (going) player.pause() else resume() }

    /** Включает музыку, даже если звук сейчас у другого приложения. */
    fun resume() {
        startService()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(player.currentMediaItemIndex)
        if (waiting) player.pause() // иначе плеер считает, что уже играет, и звук обратно не просит
        player.play()
    }

    fun cycleRepeat() {
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Ставит паузу, если плеер вообще успели создать. */
    fun hush() { if (state.value.active || state.value.playing) player.pause() }

    fun stop() {
        player.stop()
        player.clearMediaItems()
    }

    private fun startService() {
        val service = Intent(App.instance, PlaybackService::class.java)
        // Из фона Android может отказать. Если нажали на виджет, он разрешит службу с уведомлением, а если на наушники, служба уже работает
        runCatching { App.instance.startService(service) }
            .onFailure { runCatching { App.instance.startForegroundService(service.putExtra(PlaybackService.SHOW, true)) } }
    }
}
