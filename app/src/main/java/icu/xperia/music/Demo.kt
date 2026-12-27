package icu.xperia.music

import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.player.PlayerState
import icu.xperia.music.tg.Library
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import java.io.File

/** Экраны с вымышленной музыкой для проверки дизайна на эмуляторе. Включается файлом demo.json, на обычном телефоне его нет. */
object Demo {
    var on = false
        private set

    /** Какой экран открыть сразу: номер вкладки, player, queue, proxy или plugins. */
    var screen = ""
        private set

    /** Шаги входа с вымышленными данными. */
    val login: TdApi.AuthorizationState? get() = when (screen) {
        "login:phone" -> TdApi.AuthorizationStateWaitPhoneNumber()
        "login:code" -> TdApi.AuthorizationStateWaitCode(TdApi.AuthenticationCodeInfo("70000000000", TdApi.AuthenticationCodeTypeTelegramMessage(5), TdApi.AuthenticationCodeTypeSms(5), 60))
        "login:password" -> TdApi.AuthorizationStateWaitPassword("кличка кота", false, false, "")
        "login:qr" -> TdApi.AuthorizationStateWaitOtherDeviceConfirmation("tg://login?token=demo-demo-demo-demo-demo-demo")
        else -> null
    }

    /** Экран поверх вкладок, например layer:history. */
    val layer: String? get() = when {
        screen == "back" -> "history"
        screen == "proxy" || screen == "plugins" -> screen
        screen.startsWith("layer:") -> screen.removePrefix("layer:").replace("|", "\n")
        else -> null
    }

    /** Вместо файла из Telegram все треки играют один локальный. */
    fun file(): TdApi.File? {
        if (!on) return null
        val f = File(App.instance.filesDir, "demo.wav")
        return TdApi.File(1, f.length(), f.length(), TdApi.LocalFile(f.path, true, true, false, true, 0, f.length(), f.length()), TdApi.RemoteFile("", "", false, true, 0))
    }

    /** Изображает другое приложение, которое на время забрало звук. */
    fun stealSound() {
        App.instance.getSystemService(android.media.AudioManager::class.java)
            .requestAudioFocus(android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setOnAudioFocusChangeListener {}.build())
    }

    fun init() {
        val file = File(App.instance.filesDir, "demo.json")
        if (!file.exists()) return
        on = true
        screen = File(App.instance.filesDir, "demo_screen.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
        icu.xperia.music.data.Prefs.stage = when (screen) { "lyrics", "flow" -> 1; "queue" -> 2; else -> 0 }
        val a = JSONArray(file.readText())
        val tracks = List(a.length()) { Track.fromJson(a.getJSONObject(it)) }
        Library.showDemo(tracks)
        if (screen == "scan") icu.xperia.music.data.Shelf.demoScan(tracks)
        if (screen == "play" || screen == "flow" || screen == "focus" || screen == "resume") return // настоящее воспроизведение, его запускает Home
        Playback.demoPosition = 83_000
        Playback.state.value = PlayerState(track = tracks[1], index = 1, queue = tracks, playing = true)
    }
}
