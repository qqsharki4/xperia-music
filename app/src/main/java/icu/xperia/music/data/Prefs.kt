package icu.xperia.music.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

/** Общие настройки. Всё, что относится к аккаунту, лежит в tg/Accounts. */
object Prefs {
    private lateinit var p: SharedPreferences
    val botName = MutableStateFlow(DEFAULT_BOT)

    /** Живой фон плеера. */
    val glow = MutableStateFlow(true)

    /** Как закрашивается строка текста: 0 целиком, 1 по словам, 2 сверху вниз. */
    val fill = MutableStateFlow(1)

    fun init(context: Context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        botName.value = p.getString("bot", DEFAULT_BOT)!!
        glow.value = p.getBoolean("glow", true)
        fill.value = p.getInt("fill", 1)
    }

    var accounts: String
        get() = p.getString("accounts", "[]")!!
        set(value) = p.edit(commit = true) { putString("accounts", value) }

    var activeAccount: Int
        get() = p.getInt("active", 0)
        set(value) = p.edit { putInt("active", value) }

    /** Что показывал большой плеер: 0 обложку, 1 текст, 2 очередь. */
    var stage: Int
        get() = p.getInt("stage", 0)
        set(value) = p.edit { putInt("stage", value) }

    /** Повтор и перемешивание переживают перезапуск. */
    var repeat: Int
        get() = p.getInt("repeat", 0)
        set(value) = p.edit { putInt("repeat", value) }

    var shuffle: Boolean
        get() = p.getBoolean("shuffle", false)
        set(value) = p.edit { putBoolean("shuffle", value) }

    fun setGlow(on: Boolean) { p.edit { putBoolean("glow", on) }; glow.value = on }
    fun setFill(mode: Int) { p.edit { putInt("fill", mode) }; fill.value = mode }

    fun setBot(name: String) {
        val clean = name.trim().removePrefix("https://t.me/").removePrefix("@").ifEmpty { DEFAULT_BOT }
        p.edit { putString("bot", clean) }
        botName.value = clean
    }

    private const val DEFAULT_BOT = "musicqvxzfbot"
}
