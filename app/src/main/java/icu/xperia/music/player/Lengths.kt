package icu.xperia.music.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import icu.xperia.music.App

/** Длина треков, у которых её не указали ни в Telegram, ни в самом файле. Узнаём один раз и помним. */
object Lengths {
    private val saved by lazy { App.instance.getSharedPreferences("lengths", Context.MODE_PRIVATE) }

    /** В секундах, 0: пока неизвестно. */
    fun known(uniqueId: String): Int = saved.getInt(uniqueId, 0)

    fun save(uniqueId: String, seconds: Int) = saved.edit().putInt(uniqueId, seconds).apply()

    /** Длина скачанного файла в миллисекундах. Если её нет в заголовке, проходит файл до конца. */
    fun measure(path: String): Long {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(path)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
            } finally { r.release() }
        }
        return runCatching {
            val e = MediaExtractor()
            try {
                e.setDataSource(path)
                val i = (0 until e.trackCount).first { e.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                e.selectTrack(i)
                var last = 0L
                while (e.sampleTime >= 0) { last = maxOf(last, e.sampleTime); if (!e.advance()) break }
                last / 1000
            } finally { e.release() }
        }.getOrDefault(0L)
    }
}
