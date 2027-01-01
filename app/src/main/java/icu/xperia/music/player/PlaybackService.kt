package icu.xperia.music.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import icu.xperia.music.AppIcon
import icu.xperia.music.MainActivity

/** Держит музыку живой в фоне: шторка, экран блокировки, кнопки наушников. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        Playback.restore()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(AppIcon.current.value.shape.small) })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, controlled).setSessionActivity(open).setBitmapLoader(CoverLoader())
            .setCallback(callback).setMediaButtonPreferences(buttons()).build().also(::addSession)
        Playback.player.addListener(modes)
    }

    /** Кнопка «играть» в шторке и на наушниках тоже забирает звук обратно у другого приложения. */
    private val controlled = object : ForwardingPlayer(Playback.player) {
        override fun play() = Playback.resume()
        override fun getDuration(): Long = super.getDuration().takeIf { it > 0 }
            ?: (Playback.state.value.track?.durationSec ?: 0).takeIf { it > 0 }?.let { it * 1000L } ?: C.TIME_UNSET
        override fun setPlayWhenReady(on: Boolean) { if (on) Playback.resume() else super.setPlayWhenReady(false) }
    }

    /** Кнопки по краям от «назад, пауза, дальше»: в шторке, на экране блокировки и на часах. */
    private fun buttons(): List<CommandButton> {
        val p = Playback.player
        val shuffle = CommandButton.Builder(if (p.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(if (p.shuffleModeEnabled) "Вперемешку: включено" else "Вперемешку: выключено")
            .setSessionCommand(SHUFFLE).setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW).build()
        val (icon, name) = when (p.repeatMode) {
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to "Повтор: вся очередь"
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to "Повтор: один трек"
            else -> CommandButton.ICON_REPEAT_OFF to "Повтор: выключен"
        }
        val repeat = CommandButton.Builder(icon).setDisplayName(name).setSessionCommand(REPEAT)
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW).build()
        return listOf(shuffle, repeat)
    }

    private val modes = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { session?.setMediaButtonPreferences(buttons()) }
        override fun onRepeatModeChanged(repeatMode: Int) { session?.setMediaButtonPreferences(buttons()) }
    }

    private val callback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val base = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(base.availableSessionCommands.buildUpon().add(SHUFFLE).add(REPEAT).build())
                .setMediaButtonPreferences(buttons()).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                SHUFFLE.customAction -> Playback.player.shuffleModeEnabled = !Playback.player.shuffleModeEnabled
                REPEAT.customAction -> Playback.cycleRepeat()
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(SHOW, false) == true) showAtOnce()
        return super.onStartCommand(intent, flags, startId)
    }

    /** Запустили из фона: Android требует уведомление сразу, даже если музыка ещё не пошла. Дальше его ведёт Media3. */
    private fun showAtOnce() {
        val channel = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        getSystemService(NotificationManager::class.java).run {
            if (getNotificationChannel(channel) == null) createNotificationChannel(NotificationChannel(channel, "Музыка", NotificationManager.IMPORTANCE_LOW))
        }
        val note = Notification.Builder(this, channel).setSmallIcon(AppIcon.current.value.shape.small).setContentTitle("Включаю музыку").build()
        runCatching { startForeground(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, note) }
        Handler(Looper.getMainLooper()).postDelayed({ if (session != null && !Playback.player.playWhenReady) stopForeground(STOP_FOREGROUND_REMOVE) }, 3_000)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!Playback.player.playWhenReady || Playback.player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // Плеер общий с интерфейсом, поэтому закрываем только сессию
        Playback.player.removeListener(modes)
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        const val SHOW = "show"
        private val SHUFFLE = SessionCommand("icu.xperia.music.SHUFFLE", Bundle.EMPTY)
        private val REPEAT = SessionCommand("icu.xperia.music.REPEAT", Bundle.EMPTY)
    }
}
