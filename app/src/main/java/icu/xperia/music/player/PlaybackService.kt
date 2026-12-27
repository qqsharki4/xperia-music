package icu.xperia.music.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import icu.xperia.music.MainActivity

/** Держит музыку живой в фоне: шторка, экран блокировки, кнопки наушников. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, Playback.player).setSessionActivity(open).setBitmapLoader(CoverLoader()).build().also(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!Playback.player.playWhenReady || Playback.player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // Плеер общий с интерфейсом, поэтому закрываем только сессию
        session?.release()
        session = null
        super.onDestroy()
    }
}
