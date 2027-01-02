package icu.xperia.music.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * after: что играет после поставленного трека. [BACK] старая очередь, [ONWARD] то, что стояло за ним, [ASK] выбирают в меню.
 * later: перепрыгнутые сыграют в конце. inTurn: несколько поставленных играют в порядке добавления. twice: трек остаётся и на своём месте.
 */
data class QueueRules(val after: Int = BACK, val later: Boolean = false, val inTurn: Boolean = false, val twice: Boolean = false) {
    companion object { const val BACK = 0; const val ONWARD = 1; const val ASK = 2 }
}

/** Общие настройки. Всё, что относится к аккаунту, лежит в tg/Accounts. */
object Prefs {
    private lateinit var p: SharedPreferences
    val botName = MutableStateFlow(DEFAULT_BOT)

    /** Как закрашивается строка текста: 0 целиком, 1 по словам, 2 сверху вниз. */
    val fill = MutableStateFlow(1)

    /** Как ведёт себя очередь, когда трек ставят следующим. */
    val queue = MutableStateFlow(QueueRules())

    fun setQueue(rules: QueueRules) {
        p.edit { putInt("queue_after", rules.after); putBoolean("queue_later", rules.later); putBoolean("queue_in_turn", rules.inTurn); putBoolean("queue_twice", rules.twice) }
        queue.value = rules
    }

    /** Блоки главной в том порядке, в каком они стоят. */
    val home = MutableStateFlow(HomeBlock.start)

    fun setHome(blocks: List<HomeBlock>) { p.edit { putString("home", HomeBlock.write(blocks)) }; home.value = blocks }

    /** Альбомы на странице исполнителя. */
    val artist = MutableStateFlow(ArtistLook())

    fun setArtist(look: ArtistLook) {
        p.edit { putInt("artist_style", look.style); putInt("artist_order", look.order); putBoolean("artist_below", look.below) }
        artist.value = look
    }

    fun init(context: Context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        botName.value = p.getString("bot", DEFAULT_BOT)!!
        fill.value = p.getInt("fill", 1)
        home.value = HomeBlock.read(p.getString("home", "")!!)
        artist.value = ArtistLook(p.getInt("artist_style", 0), p.getInt("artist_order", 0), p.getBoolean("artist_below", false))
        queue.value = QueueRules(p.getInt("queue_after", 0), p.getBoolean("queue_later", false), p.getBoolean("queue_in_turn", false), p.getBoolean("queue_twice", false))
    }

    var accounts: String
        get() = p.getString("accounts", "[]")!!
        set(value) = p.edit(commit = true) { putString("accounts", value) }

    /** Аккаунт, в который сейчас входят. -1: никакой. */
    var addingAccount: Int
        get() = p.getInt("adding", -1)
        set(value) = p.edit { putInt("adding", value) }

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

    fun setFill(mode: Int) { p.edit { putInt("fill", mode) }; fill.value = mode }

    fun setBot(name: String) {
        val clean = name.trim().removePrefix("https://t.me/").removePrefix("@").ifEmpty { DEFAULT_BOT }
        p.edit { putString("bot", clean) }
        botName.value = clean
    }

    private const val DEFAULT_BOT = "musicqvxzfbot"
}
