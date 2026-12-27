package icu.xperia.music.player

/**
 * Ровное время песни. Плеер отвечает, где он, рывками и иногда чуть раньше прошлого ответа.
 * Здесь время идёт само, отставший звук ждёт на месте, а назад прыгает только после настоящей перемотки.
 */
class Steady {
    var ms = 0f; private set
    private var seen = -1

    fun set(to: Float) { ms = to }

    /** [jumps] растёт на каждой перемотке и смене трека. Вернёт true, если время перескочило, а не дошло само. */
    fun step(dt: Float, real: Float, speed: Float, playing: Boolean, jumps: Int): Boolean {
        val moved = jumps != seen
        seen = jumps
        val off = real - ms
        val far = if (playing) 350 * maxOf(1f, speed) else 40f
        if (moved || off > far || off < -LOST) {
            ms = real
            return true
        }
        if (playing) ms += (dt * speed + off * (dt / 300f)).coerceAtLeast(0f)
        return false
    }

    private companion object { const val LOST = 2000f } // так далеко звук не отстаёт, значит, перемотку мы пропустили
}
