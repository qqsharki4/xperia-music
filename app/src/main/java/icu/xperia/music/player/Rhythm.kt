package icu.xperia.music.player

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Громкость баса в играющей музыке, чтобы фон плеера двигался в такт.
 * Звук приходит сюда раньше, чем слышен, поэтому уровни копятся с номером отрезка, а читаются по сыгранному времени.
 */
@OptIn(UnstableApi::class)
object Rhythm : TeeAudioProcessor.AudioBufferSink {
    private const val STEP_MS = 20
    private const val SIZE = 1024 // около 20 секунд, запас плеера намного меньше
    private val levels = FloatArray(SIZE)
    @Volatile private var written = 0L

    // Поток звука
    private var rate = 44_100
    private var channels = 2
    private var pcm16 = true
    private var low = 0f
    private var sum = 0f
    private var frames = 0
    private var peak = 0.02f

    // Главный поток: какой отрезок звучит сейчас
    private var mark = 0L
    private var played = 0f
    private var since = 0L
    private var speed = 0f

    class Factory(context: Context) : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(TeeAudioProcessor(Rhythm))).build()
    }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz.coerceAtLeast(8000); channels = channelCount.coerceAtLeast(1); pcm16 = encoding == C.ENCODING_PCM_16BIT
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!pcm16) return
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val smooth = (2 * PI * 140 / rate).toFloat().coerceAtMost(1f)
        val step = rate * STEP_MS / 1000
        while (b.remaining() >= channels * 2) {
            val v = b.short / 32768f
            b.position(b.position() + (channels - 1) * 2)
            low += (v - low) * smooth
            sum += low * low
            if (++frames < step) continue
            val level = sqrt(sum / frames)
            peak = maxOf(peak * 0.9995f, level, 0.02f)
            levels[(written % SIZE).toInt()] = level / peak
            written++
            sum = 0f; frames = 0
        }
    }

    private fun settle() {
        val now = SystemClock.elapsedRealtime()
        played += (now - since) * speed
        since = now
    }

    /** Плеер пошёл, встал или сменил скорость. */
    fun moved(playing: Boolean, rate: Float) { settle(); speed = if (playing) rate else 0f }

    /** Перемотка или другой трек: старый звук выброшен. */
    fun jumped() { settle(); played = 0f; mark = written }

    /** Бас от 0 до 1 в том, что слышно прямо сейчас. */
    fun now(): Float {
        settle()
        val i = mark + (played / STEP_MS).toLong()
        return if (speed > 0 && i < written && i > written - SIZE + 8) levels[(i % SIZE).toInt()] else 0f
    }
}
