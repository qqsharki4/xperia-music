package icu.xperia.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import icu.xperia.music.data.Track
import icu.xperia.music.tg.Accounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val covers = LruCache<String, ImageBitmap>(200)

private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 900) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/** Обложка: сначала размытая миниатюра, потом картинка из Telegram, а если есть, то вшитая в файл. */
suspend fun loadCover(track: Track, artwork: ByteArray?, onImage: (ImageBitmap) -> Unit) = withContext(Dispatchers.IO) {
    artwork?.let(::decode)?.let { onImage(it); return@withContext }
    covers[track.uniqueId]?.let { onImage(it); return@withContext }
    track.mini.takeIf { it.isNotEmpty() }?.let { decode(Base64.decode(it, Base64.NO_WRAP)) }?.let(onImage)
    if (track.thumbRemoteId.isNotEmpty()) {
        val loaded = Accounts.clientOrNull(track.account)?.downloadByRemoteId(track.thumbRemoteId)?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() }
        if (loaded != null) { covers.put(track.uniqueId, loaded); onImage(loaded) }
    }
}

@Composable
fun rememberCover(track: Track, artwork: ByteArray? = null): ImageBitmap? {
    val image by produceState(covers[track.uniqueId], track.uniqueId, artwork) { loadCover(track, artwork) { value = it } }
    return image
}

@Composable
fun Cover(track: Track, shape: Shape, modifier: Modifier = Modifier, artwork: ByteArray? = null) {
    val image = rememberCover(track, artwork)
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
