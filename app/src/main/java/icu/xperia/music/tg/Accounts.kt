package icu.xperia.music.tg

import icu.xperia.music.App
import icu.xperia.music.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class MusicChat(val id: Long, val title: String)

/** Аккаунт Telegram. Свои ключи API, свои чаты с музыкой, своя папка TDLib, а значит и свои прокси. */
data class Account(
    val id: Int,
    val apiId: Int = 0,
    val apiHash: String = "",
    val name: String = "",
    val chats: List<MusicChat> = emptyList(),
    val targetId: Long = 0,
) {
    val hasApi get() = apiId > 0 && apiHash.isNotEmpty()

    /** Чат, куда добавляются найденные треки. */
    val target: MusicChat? get() = chats.find { it.id == targetId } ?: chats.firstOrNull()
    val label get() = name.ifEmpty { "Новый аккаунт" }
}

object Accounts {
    val list = MutableStateFlow<List<Account>>(emptyList())
    private val activeId = MutableStateFlow(0)
    private val clients = ConcurrentHashMap<Int, TdClient>()

    val active: StateFlow<Account> by lazy {
        combine(list, activeId) { all, id -> all.find { it.id == id } ?: all.first() }
            .stateIn(App.scope, SharingStarted.Eagerly, current)
    }

    val current: Account get() = list.value.let { all -> all.find { it.id == activeId.value } ?: all.first() }

    fun init() {
        val a = JSONArray(Prefs.accounts)
        list.value = List(a.length()) { fromJson(a.getJSONObject(it)) }.ifEmpty { listOf(Account(0)) }
        activeId.value = Prefs.activeAccount
        // Пока ходили в Telegram за кодом, Android мог закрыть приложение: вход продолжится с того же места
        adding.value = Prefs.addingAccount.takeIf { id -> id != current.id && get(id) != null }
        list.value.forEach { client(it.id) }
    }

    fun get(id: Int): Account? = list.value.find { it.id == id }

    fun client(id: Int): TdClient = clients.computeIfAbsent(id) { TdClient(it).also(TdClient::start) }

    /** Клиент для трека: его аккаунт могли уже удалить. */
    fun clientOrNull(id: Int): TdClient? = if (get(id) == null) null else client(id)

    fun update(id: Int, change: (Account) -> Account) {
        list.update { all -> all.map { if (it.id == id) change(it) else it } }
        save()
    }

    fun switchTo(id: Int) {
        activeId.value = id
        Prefs.activeAccount = id
    }

    /** Соединения закрыты и сами не запускаются: данные переезжают. */
    @Volatile var asleep = false

    /** Закрывает все соединения и ждёт, пока Telegram допишет свои файлы. */
    suspend fun sleep() {
        asleep = true
        clients.values.forEach { it.halt() }
    }

    fun wake() {
        asleep = false
        list.value.forEach { client(it.id).start() }
    }

    /** Новый аккаунт, в который ещё входят. Приложение тем временем остаётся в прежнем. */
    val adding = MutableStateFlow<Int?>(null)

    /** Главный экран откроется сразу на настройках: оттуда уходили добавлять или удалять аккаунт. */
    var backToSettings = false

    /** Куда вернуться со входа. null: других аккаунтов нет. */
    fun returnFrom(id: Int): Account? = list.value.filter { it.id != id }.firstOrNull { it.name.isNotEmpty() }

    fun add() {
        val id = (list.value.maxOf { it.id }) + 1
        val from = current.takeIf { it.hasApi } ?: list.value.firstOrNull { it.hasApi }
        list.update { it + Account(id, from?.apiId ?: 0, from?.apiHash.orEmpty()) } // ключи общие, пока на входе не вписаны другие
        save()
        client(id)
        adding.value = id
        Prefs.addingAccount = id
    }

    /** Вошли: новый аккаунт становится текущим. */
    fun added(id: Int) {
        switchTo(id)
        forget(id)
    }

    private fun forget(id: Int) {
        if (adding.compareAndSet(id, null)) Prefs.addingAccount = -1
    }

    fun toggleChat(id: Int, chat: MusicChat) = update(id) { a ->
        if (a.chats.any { it.id == chat.id }) a.copy(chats = a.chats.filterNot { it.id == chat.id }) else a.copy(chats = a.chats + chat)
    }

    /** Вызывается, когда TDLib закрыт насовсем: файлы аккаунта больше никто не держит. */
    fun drop(id: Int) {
        if (list.value.size > 1) {
            // Сначала переключиться, иначе на миг открылся бы первый попавшийся аккаунт
            if (activeId.value == id) { backToSettings = true; switchTo((returnFrom(id) ?: list.value.first { it.id != id }).id) }
            list.update { all -> all.filterNot { it.id == id } }
            clients.remove(id)
            save()
            forget(id)
        }
        folder(id).deleteRecursively()
        App.instance.filesDir.listFiles { f -> f.name.startsWith("library_${id}_") }?.forEach { it.delete() }
    }

    fun folder(id: Int) = File(App.instance.filesDir, "tdlib_$id")

    @Synchronized
    private fun save() {
        val a = JSONArray()
        list.value.forEach { acc ->
            val chats = JSONArray()
            acc.chats.forEach { chats.put(JSONObject().put("id", it.id).put("title", it.title)) }
            a.put(JSONObject().put("id", acc.id).put("api_id", acc.apiId).put("api_hash", acc.apiHash).put("name", acc.name)
                .put("target", acc.targetId).put("chats", chats))
        }
        Prefs.accounts = a.toString()
    }

    private fun fromJson(o: JSONObject): Account {
        val chats = o.getJSONArray("chats")
        return Account(
            o.getInt("id"), o.getInt("api_id"), o.getString("api_hash"), o.getString("name"),
            List(chats.length()) { chats.getJSONObject(it).let { c -> MusicChat(c.getLong("id"), c.getString("title")) } },
            o.getLong("target"),
        )
    }
}
