package icu.xperia.music.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import icu.xperia.music.App
import icu.xperia.music.data.History
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback.track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/** События для статистики и плагинов. */
sealed interface PlayEvent {
    val track: Track
    val startedAt: Long
    val listenedMs: Long

    data class Started(override val track: Track, override val startedAt: Long, override val listenedMs: Long = 0) : PlayEvent
    data class Paused(override val track: Track, override val startedAt: Long, override val listenedMs: Long) : PlayEvent
    data class Resumed(override val track: Track, override val startedAt: Long, override val listenedMs: Long) : PlayEvent

    /** Прослушано достаточно, чтобы засчитать: половина трека или 4 минуты, как у Last.fm. */
    data class Scrobble(override val track: Track, override val startedAt: Long, override val listenedMs: Long) : PlayEvent
    data class Finished(override val track: Track, override val startedAt: Long, override val listenedMs: Long) : PlayEvent
}

/** Считает реально прослушанное время: перемотка и паузы не в счёт. */
object PlayTracker : Player.Listener {
    val listeners = CopyOnWriteArrayList<(PlayEvent) -> Unit>()

    private class Session(var track: Track, val origin: String) {
        val startedAt = System.currentTimeMillis()
        var listened = 0L
        var counted = false
        var paused = false
        @Volatile var rowId = 0L
    }

    private lateinit var player: Player
    private val handler = Handler(Looper.getMainLooper())
    private val db = Dispatchers.IO.limitedParallelism(1)
    private var current: Session? = null
    private var lastTick = 0L
    private var lastSave = 0L

    fun attach(p: Player) {
        player = p
        p.addListener(this)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem?.track?.key == current?.track?.key && mediaItem != null) return
        finish()
        if (player.isPlaying) begin()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            val s = current
            if (s == null) begin()
            else {
                lastTick = SystemClock.elapsedRealtime()
                if (s.paused) {
                    s.paused = false
                    emit(PlayEvent.Resumed(s.track, s.startedAt, s.listened))
                }
            }
            handler.removeCallbacks(ticker)
            handler.postDelayed(ticker, 1000)
        } else {
            handler.removeCallbacks(ticker)
            accumulate()
            current?.let { s ->
                save(s)
                // Буферизация не пауза
                if (!player.playWhenReady) {
                    s.paused = true
                    emit(PlayEvent.Paused(s.track, s.startedAt, s.listened))
                }
            }
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) finish()
    }

    private val ticker = object : Runnable {
        override fun run() {
            accumulate()
            current?.let { if (it.listened - lastSave > 15_000) save(it) }
            handler.postDelayed(this, 1000)
        }
    }

    private fun begin() {
        val t = player.currentMediaItem?.track ?: return
        lastTick = SystemClock.elapsedRealtime()
        lastSave = 0
        current = Session(t, Playback.state.value.origin).also { emit(PlayEvent.Started(t, it.startedAt)) }
    }

    private fun accumulate() {
        val s = current ?: return
        if (lastTick == 0L) return
        val now = SystemClock.elapsedRealtime()
        s.listened += now - lastTick
        lastTick = if (player.isPlaying) now else 0
        // Длину могли узнать уже по ходу песни
        if (s.track.durationSec == 0) player.currentMediaItem?.track?.let { if (it.key == s.track.key) s.track = it }
        val duration = s.track.durationSec * 1000L
        val threshold = if (duration > 0) minOf(duration / 2, 240_000) else 240_000
        if (!s.counted && s.listened >= threshold && s.listened >= 15_000) {
            s.counted = true
            save(s)
            emit(PlayEvent.Scrobble(s.track, s.startedAt, s.listened))
        }
    }

    private fun finish() {
        accumulate()
        val s = current ?: return
        current = null
        save(s)
        emit(PlayEvent.Finished(s.track, s.startedAt, s.listened))
    }

    private fun save(s: Session) {
        if (s.listened < 3_000) return
        lastSave = s.listened
        val listened = s.listened
        val counted = s.counted
        App.scope.launch(db) {
            if (s.rowId == 0L) s.rowId = History.insert(s.track, s.startedAt, listened, counted, s.origin)
            else History.update(s.rowId, listened, counted)
        }
    }

    private fun emit(e: PlayEvent) = listeners.forEach { l -> runCatching { l(e) } }
}
