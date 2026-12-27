package icu.xperia.music.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

object Prefs {
    private lateinit var p: SharedPreferences

    val chatId = MutableStateFlow(0L)
    val chatTitle = MutableStateFlow("")
    val botName = MutableStateFlow(DEFAULT_BOT)

    fun init(context: Context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        chatId.value = p.getLong("chat_id", 0)
        chatTitle.value = p.getString("chat_title", "")!!
        botName.value = p.getString("bot", DEFAULT_BOT)!!
    }

    val apiId: Int get() = p.getInt("api_id", 0)
    val apiHash: String get() = p.getString("api_hash", "")!!
    val hasApi: Boolean get() = apiId > 0 && apiHash.isNotEmpty()

    fun setApi(id: Int, hash: String) = p.edit(commit = true) { putInt("api_id", id); putString("api_hash", hash) }

    fun setChat(id: Long, title: String) {
        p.edit { putLong("chat_id", id); putString("chat_title", title) }
        chatTitle.value = title
        chatId.value = id
    }

    fun setBot(name: String) {
        val clean = name.trim().removePrefix("https://t.me/").removePrefix("@").ifEmpty { DEFAULT_BOT }
        p.edit { putString("bot", clean) }
        botName.value = clean
    }

    private const val DEFAULT_BOT = "musicqvxzfbot"
}
