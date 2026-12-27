package icu.xperia.music.tg

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File

/** Файлы статистики в «Избранном»: через него их проще всего носить между прогами. */
object SavedFiles {
    class Found(val name: String, val date: Int, val file: TdApi.File)

    private suspend fun chat(td: TdClient): Long = td.send(TdApi.CreatePrivateChat(td.send(TdApi.GetMe()).id, false)).id

    private fun name(m: TdApi.Message) = (m.content as? TdApi.MessageDocument)?.document?.fileName.orEmpty()

    suspend fun send(td: TdClient, file: File) = coroutineScope {
        val chat = chat(td)
        val sent = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(60_000) {
                td.messages.first {
                    it is TdApi.UpdateMessageSendSucceeded && it.message.chatId == chat && name(it.message) == file.name ||
                        it is TdApi.UpdateMessageSendFailed && it.message.chatId == chat && name(it.message) == file.name
                }
            }
        }
        try {
            val document = TdApi.InputDocument(TdApi.InputFileLocal(file.path), null, true)
            td.send(TdApi.SendMessage(chat, null, null, null, null, TdApi.InputMessageDocument(document, null)))
        } catch (e: Exception) { sent.cancel(); throw e }
        when (val u = sent.await()) {
            null -> throw TdException(0, "Telegram не ответил, проверь «Избранное»")
            is TdApi.UpdateMessageSendFailed -> throw TdException(u.error.code, u.error.message)
            else -> Unit
        }
    }

    suspend fun find(td: TdClient): List<Found> =
        td.send(TdApi.SearchChatMessages(chat(td), null, "", null, 0, 0, 100, TdApi.SearchMessagesFilterDocument())).messages
            .filter { name(it).endsWith(".ms_backup", true) }.take(10)
            .map { Found(name(it), it.date, (it.content as TdApi.MessageDocument).document.document) }
}
