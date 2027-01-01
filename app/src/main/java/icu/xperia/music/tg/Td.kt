package icu.xperia.music.tg

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import android.os.Build
import icu.xperia.music.App
import icu.xperia.music.BuildConfig
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TdException(val code: Int, message: String) : Exception(message)

/** Соединение с Telegram для одного аккаунта. У каждого своя база, сессия, ключи и прокси. */
class TdClient(val accountId: Int) {
    @Volatile private var client: Client? = null

    val auth = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val connection = MutableStateFlow<TdApi.ConnectionState?>(null)

    /** Новые, изменённые и удалённые сообщения. */
    val messages = MutableSharedFlow<TdApi.Update>(extraBufferCapacity = 2048, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Последнее известное состояние файлов; на fileLock ждёт источник данных плеера. */
    val files = ConcurrentHashMap<Int, TdApi.File>()
    val fileLock = Object()

    /** Страницы веб-прокси. */
    private val carriers = WebCarriers(App.instance, ::post)

    /** После закрытия удалить аккаунт с телефона, а не запускать заново. */
    @Volatile private var removeOnClose = false

    fun start() {
        if (BuildConfig.HOOK_TEST || Accounts.asleep || client != null) return
        runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
        client = Client.create(::onUpdate, null, null)
    }

    /** Закрывает соединение. Вернётся, когда файлы больше никто не держит. */
    suspend fun halt() {
        if (client == null) return
        client?.send(TdApi.Close(), null)
        withTimeoutOrNull(30_000) { while (client != null) delay(50) } ?: throw TdException(0, "Telegram не закрылся, попробуй ещё раз")
    }

    private fun onUpdate(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> onAuth(update.authorizationState)
            is TdApi.UpdateConnectionState -> connection.value = update.state
            is TdApi.UpdateWebProxyCarrierOpened, is TdApi.UpdateWebProxyCarrierData, is TdApi.UpdateWebProxyCarrierClosed -> carriers.onUpdate(update as TdApi.Update)
            is TdApi.UpdateFile -> {
                files[update.file.id] = update.file
                synchronized(fileLock) { fileLock.notifyAll() }
            }
            is TdApi.UpdateNewMessage, is TdApi.UpdateMessageContent, is TdApi.UpdateDeleteMessages,
            is TdApi.UpdateMessageSendSucceeded, is TdApi.UpdateMessageSendFailed -> messages.tryEmit(update as TdApi.Update)
        }
    }

    private fun onAuth(state: TdApi.AuthorizationState) {
        auth.value = state
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> if (Accounts.get(accountId)?.hasApi == true) sendParameters()
            is TdApi.AuthorizationStateReady -> client?.send(TdApi.GetMe()) { me ->
                if (me is TdApi.User) Accounts.update(accountId) { it.copy(name = "${me.firstName} ${me.lastName}".trim()) }
            }
            is TdApi.AuthorizationStateClosed -> {
                carriers.closeAll()
                files.clear()
                client = null
                if (removeOnClose) {
                    removeOnClose = false
                    val last = Accounts.list.value.size == 1
                    Accounts.drop(accountId)
                    if (last) {
                        Accounts.update(accountId) { it.copy(name = "", chats = emptyList(), targetId = 0) }
                        start()
                    }
                } else start()
            }
        }
    }

    private fun sendParameters() {
        val account = Accounts.get(accountId) ?: return
        val dir = Accounts.folder(accountId)
        val params = TdApi.SetTdlibParameters().apply {
            databaseDirectory = dir.path
            filesDirectory = File(dir, "files").path
            databaseEncryptionKey = ByteArray(0)
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            apiId = account.apiId
            apiHash = account.apiHash
            systemLanguageCode = Locale.getDefault().language.ifEmpty { "en" }
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
            systemVersion = "Android ${Build.VERSION.RELEASE}"
            applicationVersion = BuildConfig.VERSION_NAME
        }
        client?.send(params) { if (it is TdApi.Error) paramsError.value = it.message }
    }

    val paramsError = MutableStateFlow<String?>(null)

    /** Сохраняет ключи. Если TDLib уже запущен с другими ключами, перезапускает его. */
    fun setApi(id: Int, hash: String) {
        Accounts.update(accountId) { it.copy(apiId = id, apiHash = hash) }
        paramsError.value = null
        if (auth.value is TdApi.AuthorizationStateWaitTdlibParameters) sendParameters()
        else client?.send(TdApi.Close(), null)
    }

    /** Выходит из аккаунта (или просто закрывает, если вход не завершён) и стирает его данные с телефона. */
    fun remove() {
        removeOnClose = true
        client?.send(if (auth.value is TdApi.AuthorizationStateReady) TdApi.LogOut() else TdApi.Close(), null)
    }

    suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>): T = suspendCancellableCoroutine { cont ->
        val c = client ?: return@suspendCancellableCoroutine cont.resumeWithException(TdException(0, "Telegram не запущен"))
        c.send(function) { result ->
            if (!cont.isActive) return@send
            if (result is TdApi.Error) cont.resumeWithException(TdException(result.code, result.message))
            else @Suppress("UNCHECKED_CAST") cont.resume(result as T)
        }
    }

    fun post(function: TdApi.Function<*>) { client?.send(function, null) }

    /** Скачивает маленький файл (обложку) целиком и возвращает путь. */
    suspend fun downloadByRemoteId(remoteId: String): String? = runCatching { download(send(TdApi.GetRemoteFile(remoteId, null))) }.getOrNull()

    suspend fun download(file: TdApi.File): String? = runCatching {
        if (file.local.isDownloadingCompleted) file.local.path
        else send(TdApi.DownloadFile(file.id, 5, 0, 0, true)).local.path
    }.getOrNull()?.ifEmpty { null }
}

fun Throwable.human(): String {
    val m = message.orEmpty()
    return when {
        "API_ID_INVALID" in m -> "Неверные api_id или api_hash"
        "PHONE_NUMBER_INVALID" in m -> "Неверный номер телефона"
        "PHONE_CODE_INVALID" in m -> "Неверный код"
        "PHONE_CODE_EXPIRED" in m -> "Код устарел, запроси новый"
        "PASSWORD_HASH_INVALID" in m -> "Неверный пароль"
        "Too Many Requests" in m || "FLOOD_WAIT" in m -> "Слишком много попыток. $m"
        "Chat not found" in m -> "Чат не найден"
        "CHAT_SEND_INLINE_FORBIDDEN" in m -> "В этом чате запрещены инлайн-боты"
        "BOT_RESPONSE_TIMEOUT" in m -> "Бот не ответил, попробуй ещё раз"
        else -> m.ifEmpty { javaClass.simpleName }
    }
}
