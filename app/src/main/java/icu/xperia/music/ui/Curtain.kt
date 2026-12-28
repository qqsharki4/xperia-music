package icu.xperia.music.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot

/**
 * Смена темы кругом от пальца. Поверх нового вида лежит снимок старого, и в нём растёт дыра:
 * приложение перекрашивается один раз, а не на каждом кадре, поэтому ничего не дёргается.
 */
object Curtain {
    private var image by mutableStateOf<ImageBitmap?>(null)
    private var from = Offset.Zero
    private val grown = Animatable(0f)
    val closed get() = image != null

    suspend fun change(window: Window?, at: Offset, apply: () -> Unit) {
        val shot = if (closed) null else window?.let { shoot(it) }
        if (shot == null) return apply()
        try {
            from = at
            grown.snapTo(0f)
            image = shot.asImageBitmap()
            withFrameNanos {}
            apply()
            repeat(3) { withFrameNanos {} } // новый вид должен успеть нарисоваться под снимком
            grown.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        } finally { image = null }
    }

    private suspend fun shoot(window: Window): Bitmap? = suspendCancellableCoroutine { wait ->
        val view = window.decorView
        try {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, bitmap, { result -> if (wait.isActive) wait.resume(bitmap.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) { wait.resume(null) }
    }

    @Composable
    fun Cover() {
        val shot = image ?: return
        Canvas(Modifier.fillMaxSize()) {
            val radius = grown.value * maxOf(hypot(from.x, from.y), hypot(size.width - from.x, from.y), hypot(from.x, size.height - from.y), hypot(size.width - from.x, size.height - from.y))
            clipPath(Path().apply { addOval(Rect(from, radius)) }, ClipOp.Difference) { drawImage(shot) }
        }
    }
}
