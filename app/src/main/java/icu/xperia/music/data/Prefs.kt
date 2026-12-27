package icu.xperia.music.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

/** Общие настройки. Всё, что относится к аккаунту, лежит в tg/Accounts. */
object Prefs {
    private lateinit var p: SharedPreferences
    val botName = MutableStateFlow(DEFAULT_BOT)

    fun init(context: Context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        botName.value = p.getString("bot", DEFAULT_BOT)!!
    }

    var accounts: String
        get() = p.getString("accounts", "[]")!!
        set(value) = p.edit(commit = true) { putString("accounts", value) }

    var activeAccount: Int
        get() = p.getInt("active", 0)
        set(value) = p.edit { putInt("active", value) }

    fun setBot(name: String) {
        val clean = name.trim().removePrefix("https://t.me/").removePrefix("@").ifEmpty { DEFAULT_BOT }
        p.edit { putString("bot", clean) }
        botName.value = clean
    }

    private const val DEFAULT_BOT = "musicqvxzfbot"
}
