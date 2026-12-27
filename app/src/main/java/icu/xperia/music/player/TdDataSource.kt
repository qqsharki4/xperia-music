package icu.xperia.music.player

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import icu.xperia.music.tg.TdClient
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/** Отдаёт плееру файл Telegram, пока тот ещё качается. Скачанное остаётся в кэше и играет без сети. */
@UnstableApi
class TdDataSource : BaseDataSource(true) {
    class Factory : DataSource.Factory { override fun createDataSource() = TdDataSource() }

    private var uri: Uri? = null
    private lateinit var td: TdClient
    private var fileId = 0
    private var raf: RandomAccessFile? = null
    private var position = 0L
    private var remaining = 0L
    private var readableUntil = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val (client, file) = blocking { TrackFiles.resolve(dataSpec.uri.toString().removePrefix("tdmusic://")) }
        td = client
        fileId = file.id
        td.files[fileId] = file
        val size = if (file.size > 0) file.size else file.expectedSize
        position = dataSpec.position
        readableUntil = position
        if (size > 0 && position > size) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size > 0 -> size - position
            else -> Long.MAX_VALUE
        }
        if (!file.local.isDownloadingCompleted) requestDownload()
        opened = true
        transferStarted(dataSpec)
        return if (remaining == Long.MAX_VALUE) C.LENGTH_UNSET.toLong() else remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (position >= readableUntil && !waitForData()) return C.RESULT_END_OF_INPUT
        val input = raf ?: throw IOException("Файл не открыт")
        val want = minOf(length.toLong(), remaining, readableUntil - position).toInt()
        input.seek(position)
        val n = input.read(buffer, offset, want)
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        if (remaining != Long.MAX_VALUE) remaining -= n
        bytesTransferred(n)
        return n
    }

    private fun requestDownload() = td.post(TdApi.DownloadFile(fileId, 32, position, 0, false))

    /** Ждёт, пока с текущей позиции появятся байты. false, если файл закончился. */
    private fun waitForData(): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        var nextKick = SystemClock.elapsedRealtime() + 5_000
        while (true) {
            val f = td.files[fileId] ?: blocking { td.send(TdApi.GetFile(fileId)) }.also { td.files[fileId] = it }
            val local = f.local
            if (local.isDownloadingCompleted) {
                openFile(local.path)
                readableUntil = raf!!.length()
                return position < readableUntil
            }
            val start = local.downloadOffset
            val end = start + local.downloadedPrefixSize
            val available = if (position in start until end) end - position
            else blocking { td.send(TdApi.GetFileDownloadedPrefixSize(fileId, position)) }.size
            if (available > 0 && local.path.isNotEmpty() && runCatching { openFile(local.path) }.isSuccess) {
                readableUntil = position + available
                return true
            }
            val now = SystemClock.elapsedRealtime()
            if (now > deadline) throw IOException("Telegram не отдаёт файл, проверь сеть или прокси")
            if (now > nextKick) {
                if (!local.isDownloadingActive) requestDownload()
                nextKick = now + 5_000
            }
            try {
                synchronized(td.fileLock) { td.fileLock.wait(300) }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            }
        }
    }

    private fun openFile(path: String) {
        // Уже открытый файл остаётся рабочим и после того, как TDLib его переименует
        if (raf == null) raf = RandomAccessFile(path, "r")
    }

    private fun <T> blocking(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException()
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException(e.message, e)
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        raf?.close()
        raf = null
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
