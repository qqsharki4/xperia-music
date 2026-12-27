package icu.xperia.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.ArtworkStore
import icu.xperia.music.data.Track
import icu.xperia.music.player.TrackFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Сторона картинки: строка списка, карточка альбома, большой плеер. */
const val SMALL = 320
const val CARD = 640
const val FULL = 1280

private val covers = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 5).coerceAtMost(96L shl 20).toInt()) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

private fun decode(side: Int, read: (BitmapFactory.Options) -> Bitmap?): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    read(o)
    val large = maxOf(o.outWidth, o.outHeight)
    var sample = 1
    while (large / (sample * 2) >= side) sample *= 2
    val b = read(BitmapFactory.Options().apply { inSampleSize = sample })!!
    val k = side.toFloat() / maxOf(b.width, b.height)
    if (k > 0.8f) b.asImageBitmap() else Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true).asImageBitmap()
}.getOrNull()

private fun decode(bytes: ByteArray, side: Int) = decode(side) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
private fun decode(path: String, side: Int) = decode(side) { BitmapFactory.decodeFile(path, it) }
private fun side(image: ImageBitmap) = maxOf(image.width, image.height)

/**
 * Обложка по нарастающей качества: размытая миниатюра, картинка из Telegram, большая из файла или из интернета.
 * Для строки списка картинки из Telegram хватает, интернет нужен, только если её нет.
 */
suspend fun loadCover(track: Track, artwork: ByteArray?, size: Int = SMALL, onImage: (ImageBitmap) -> Unit) = withContext(Dispatchers.IO) {
    val key = "${track.uniqueId}/$size"
    fun done(image: ImageBitmap) { covers.put(key, image); onImage(image) }

    val inside = artwork?.let { decode(it, size) }
    if (artwork != null && inside != null && side(inside) >= minOf(size, CARD)) {
        if (size > SMALL) ArtworkStore.save(track, artwork)
        done(inside)
        return@withContext
    }
    covers[key]?.let { onImage(it); return@withContext }
    ArtworkStore.saved(track)?.let { decode(it.path, size) }?.let { done(it); return@withContext }

    var best = inside ?: covers["${track.uniqueId}/$SMALL"]
    if (best != null) onImage(best)
    else {
        track.mini.takeIf { it.isNotEmpty() }?.let { decode(Base64.decode(it, Base64.NO_WRAP), size) }?.let(onImage)
        best = TrackFiles.cover(track)?.let { decode(it, size) }
        if (best != null) { covers.put("${track.uniqueId}/$SMALL", best); onImage(best) }
    }
    if (best != null && size == SMALL) return@withContext
    // У играющего трека вот-вот может найтись картинка в самом файле, она вернее
    if (size == FULL && artwork == null) delay(700)
    ArtworkStore.find(track)?.let { decode(it.path, size) }?.let { if (best == null || side(it) > side(best)) done(it) }
}

@Composable
fun rememberCover(track: Track, artwork: ByteArray? = null, size: Int = SMALL): ImageBitmap? {
    val image by produceState(covers["${track.uniqueId}/$size"] ?: covers["${track.uniqueId}/$SMALL"], track.uniqueId, artwork, size) { loadCover(track, artwork, size) { value = it } }
    return image
}

@Composable
fun Cover(track: Track, shape: Shape, modifier: Modifier = Modifier, artwork: ByteArray? = null, size: Int = SMALL) {
    val image = rememberCover(track, artwork, size)
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.45f), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
fun Message(title: String, text: String = "", modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text.isNotEmpty()) Text(
            text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        action()
    }
}

/** 1 трек, 2 трека, 5 треков. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val word = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}

fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun Context.openLink(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Xperia Music", text))
}
