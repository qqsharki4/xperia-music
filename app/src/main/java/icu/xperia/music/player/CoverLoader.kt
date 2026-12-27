package icu.xperia.music.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import icu.xperia.music.App
import icu.xperia.music.R
import icu.xperia.music.data.Track
import icu.xperia.music.ui.CARD
import icu.xperia.music.ui.coverSeed
import icu.xperia.music.ui.loadCover
import icu.xperia.music.ui.seedColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** Обложки для шторки, экрана блокировки, часов и Bluetooth. Источники те же, что в приложении. */
@UnstableApi
class CoverLoader : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")
    override fun decodeBitmap(data: ByteArray) = load { decode(data) ?: error("Не картинка") }
    override fun loadBitmap(uri: Uri) = load { error("Обложки по ссылке не используются") }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> = load {
        metadata.artworkData?.let(::decode)
            ?: metadata.extras?.getString(TRACK)?.let(tracks::get)?.let { cover(it) }
            ?: placeholder()
    }

    private fun load(block: suspend () -> Bitmap): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        App.scope.launch(Dispatchers.IO) { runCatching { block() }.onSuccess(future::set).onFailure(future::setException) }
        return future
    }

    /** loadCover отдаёт картинки по нарастающей качества, берём последнюю. Без сети хватит и миниатюры. */
    private suspend fun cover(track: Track): Bitmap? {
        var best: Bitmap? = null
        withTimeoutOrNull(6_000) { loadCover(track, null, CARD) { best = it.asAndroidBitmap() } }
        return best?.let(::fit)
    }

    private fun decode(data: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIDE) sample *= 2
        return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })?.let(::fit)
    }

    /** Большая картинка не пролезет в уведомление, а крошечную система не сгладит сама. */
    private fun fit(b: Bitmap): Bitmap {
        val side = minOf(b.width, b.height)
        val square = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
        return if (side in 256..SIDE) square else Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
    }

    private fun placeholder(): Bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also { b ->
        val canvas = Canvas(b)
        canvas.drawColor(seedColor(coverSeed.value).toArgb())
        App.instance.getDrawable(R.drawable.ic_note)!!.apply { setBounds(0, 0, SIDE, SIDE) }.draw(canvas)
    }

    companion object {
        const val TRACK = "track"

        /** Треки очереди по ключу. В самих метаданных только ключ: они уходят системе целиком. */
        val tracks = ConcurrentHashMap<String, Track>()
        private const val SIDE = 512
    }
}
