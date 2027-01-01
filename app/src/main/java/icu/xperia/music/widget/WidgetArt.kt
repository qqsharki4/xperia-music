package icu.xperia.music.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.graphics.shapes.RoundedPolygon
import icu.xperia.music.App
import icu.xperia.music.R
import icu.xperia.music.ui.plural
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Всё, что виджет показывает. Картинки уже загружены. */
class WidgetData(
    val title: String, val artist: String, val cover: Bitmap?, val playing: Boolean, val shuffle: Boolean, val repeat: Int, val liked: Boolean,
    /** Ближайшие треки: место в очереди, название, исполнитель, обложка. */
    val next: List<Next>, val fraction: Float, val stats: Stats?, val mixes: List<Mix>,
) {
    class Next(val index: Int, val title: String, val artist: String, val cover: Bitmap?)
    class Stats(val total: String, val days: List<Long>, val names: List<String>, val streak: Int, val artist: String)
    class Mix(val action: String, val name: String, val cover: Bitmap?)
}

/** Куда можно нажать, в dp. */
class Spot(val box: RectF, val action: String, val label: String)

object WidgetShapes {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private val polygons: List<Pair<String, RoundedPolygon?>> by lazy {
        listOf(
            "Квадрат" to null, "Круг" to MaterialShapes.Circle, "Печенье" to MaterialShapes.Cookie9Sided, "Цветок" to MaterialShapes.Flower, "Клевер" to MaterialShapes.Clover4Leaf,
            "Солнце" to MaterialShapes.Sunny, "Арка" to MaterialShapes.Arch, "Сердце" to MaterialShapes.Heart, "Камень" to MaterialShapes.Gem, "Облако" to MaterialShapes.Puffy,
            "Ромашка" to MaterialShapes.Cookie12Sided, "Подушка" to MaterialShapes.Cookie4Sided, "Пилюля" to MaterialShapes.Pill, "Взрыв" to MaterialShapes.SoftBurst, "Пиксели" to MaterialShapes.PixelCircle,
        )
    }
    val names get() = polygons.map { it.first }

    /** Фигура, вписанная в прямоугольник. corner: скругление обычного квадрата. */
    fun path(shape: Int, box: RectF, corner: Float): Path {
        val polygon = polygons.getOrNull(shape)?.second ?: return Path().apply { addRoundRect(box, corner, corner, Path.Direction.CW) }
        val path = Path()
        polygon.cubics.forEachIndexed { i, c ->
            if (i == 0) path.moveTo(c.anchor0X, c.anchor0Y)
            path.cubicTo(c.control0X, c.control0Y, c.control1X, c.control1Y, c.anchor1X, c.anchor1Y)
        }
        path.close()
        val now = RectF().also { path.computeBounds(it, true) }
        path.transform(Matrix().apply { setRectToRect(now, box, Matrix.ScaleToFit.CENTER) })
        return path
    }
}

/** Какие кнопки влезут в ряд. */
object Keys {
    private const val SIDE = 42f
    private const val PLAY = 56f
    const val GAP = 6f
    private val leave = listOf("repeat", "back10", "forward10", "shuffle", "like", "previous", "next") // кого убирать первым

    fun width(count: Int) = PLAY + (count - 1) * (SIDE + GAP)

    fun fit(wanted: Set<String>, width: Float): List<String> {
        val names = WidgetLook.BUTTONS.map { it.first }
        val keep = names.filter { it in wanted }.toMutableList()
        for (k in leave) { if (width(keep.size + 1) <= width) break; keep.remove(k) }
        val at = keep.count { names.indexOf(it) <= names.indexOf("back10") }
        return keep.take(at) + "play" + keep.drop(at)
    }
}

/** Рисует виджет целиком на картинке. Все размеры в dp, scale: сколько точек картинки в одном dp. */
class WidgetArt(private val kind: WidgetKind, private val look: WidgetLook, private val d: WidgetData, private val s: ColorScheme, private val w: Float, private val h: Float, private val scale: Float) {
    val bitmap: Bitmap = Bitmap.createBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap).apply { scale(scale, scale) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val photo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val spots = ArrayList<Spot>()

    /** Где ползунок. Он лежит отдельной картинкой, чтобы обновлять только его. */
    var bar: RectF? = null; private set

    private class Ink(val back: Color, val text: Color, val second: Color, val key: Color, val onKey: Color, val play: Color, val onPlay: Color)

    private val ink = when {
        kind == WidgetKind.Player && look.layout == 1 -> Ink(Color.Black, Color.White, Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.2f), Color.White, s.primaryContainer, s.onPrimaryContainer)
        look.back == 1 -> Ink(s.primaryContainer, s.onPrimaryContainer, s.onPrimaryContainer.copy(alpha = 0.75f), lerp(s.primaryContainer, s.primary, 0.2f), s.onPrimaryContainer, s.primary, s.onPrimary)
        look.back == 2 -> Ink(s.primary, s.onPrimary, s.onPrimary.copy(alpha = 0.78f), lerp(s.primary, s.onPrimary, 0.16f), s.onPrimary, s.onPrimary, s.primary)
        look.back == 3 -> Ink(s.surfaceContainer, s.onSurface, s.onSurface.copy(alpha = 0.75f), s.onSurface.copy(alpha = 0.14f), s.onSurface, s.primary, s.onPrimary)
        else -> Ink(s.surfaceContainer, s.onSurface, s.onSurfaceVariant, s.secondaryContainer, s.onSecondaryContainer, s.primary, s.onPrimary)
    }
    private val size = when (look.text) { 0 -> 0.88f; 2 -> 1.16f; else -> 1f }
    private val corner = min(look.corner.toFloat(), min(w, h) / 2)
    private val inner get() = (corner - 10f).coerceIn(min(corner, 6f), 26f)

    init {
        spots += Spot(RectF(0f, 0f, w, h), when {
            kind == WidgetKind.Stats -> "open/stats"
            look.tap == 2 -> "toggle"
            look.tap == 1 || kind == WidgetKind.Mixes -> "open/app"
            else -> "open/player"
        }, "Xperia Music")
        when (kind) {
            WidgetKind.Player -> if (look.layout == 1) poster() else if (look.layout == 2 && w >= 200) tiles() else card()
            WidgetKind.Cover -> picture(RectF(0f, 0f, w, h))
            WidgetKind.Stats -> stats()
            WidgetKind.Mixes -> mixes()
        }
    }

    // ---------- Плеер ----------

    private fun card() {
        if (w < 130 && h < 130) return picture(RectF(0f, 0f, w, h))
        backdrop()
        val p = if (h < 90) 8f else if (min(w, h) < 180) 12f else 16f
        when {
            h < 125 -> strip(p)
            w < 230 -> column(p)
            h < 250 -> wide(p)
            else -> big(p)
        }
    }

    /** Низкая полоса: обложка, название, кнопки справа. */
    private fun strip(p: Float) {
        val side = h - 2 * p
        cover(RectF(p, p, p + side, h - p), d.cover, look.shape)
        val x = p + side + 12
        val room = w - x - p
        val names = Keys.fit(look.buttons, (room - 96).coerceAtLeast(56f).coerceAtMost(room * 0.62f).coerceAtLeast(56f))
        val keys = Keys.width(names.size)
        val high = min(52f, side)
        controls(RectF(w - p - keys, h / 2 - high / 2, w - p, h / 2 + high / 2), names)
        titles(x, p, room - keys - 10, side, center = true)
    }

    private fun column(p: Float) {
        val keys = 48f
        val line = if (look.progress > 0 && h > 220) 18f else 0f
        val words = (if (h < 200) 22f else 42f) * size // в маленьком квадрате только название
        val side = min(w - 2 * p, h - 2 * p - keys - words - 14 - line)
        if (side < 50) { // на обложку места нет
            titles(p, p, w - 2 * p, h - 2 * p - keys - 6, center = true)
        } else {
            cover(RectF(w / 2 - side / 2, p, w / 2 + side / 2, p + side), d.cover, look.shape)
            titles(p, p + side + 6, w - 2 * p, words, center = true, middle = true, lines = 1)
        }
        if (line > 0) bar = RectF(p, h - p - keys - 8 - line, w - p, h - p - keys - 8)
        controls(RectF(p, h - p - keys, w - p, h - p), Keys.fit(look.buttons, w - 2 * p))
    }

    private fun wide(p: Float) {
        val side = min(h - 2 * p, w * 0.42f)
        cover(RectF(p, h / 2 - side / 2, p + side, h / 2 + side / 2), d.cover, look.shape)
        val x = p + side + 14
        val keys = min(54f, (h - 2 * p) * 0.4f)
        val line = if (look.progress > 0 && h - 2 * p - keys - 46 * size > 22) 20f else 0f
        controls(RectF(x, h - p - keys, w - p, h - p), Keys.fit(look.buttons, w - p - x))
        if (line > 0) bar = RectF(x, h - p - keys - 6 - line, w - p, h - p - keys - 6)
        titles(x, p, w - p - x, h - 2 * p - keys - line - 8, center = true)
    }

    private fun big(p: Float) {
        val keys = 58f
        val line = if (look.progress > 0) 22f else 0f
        val rows = if (look.queue && d.next.isNotEmpty()) min(d.next.size, ((h - 2 * p - 92 - keys - line - 30) / 52).toInt()) else 0
        val below = if (rows > 0) rows * 52f + 10 else 0f
        val top = h - 2 * p - keys - line - 14 - below
        if (rows == 0 && top > 190) { // одна большая обложка
            val words = 50f * size
            val side = min(top - words - 10, w - 2 * p)
            cover(RectF(w / 2 - side / 2, p, w / 2 + side / 2, p + side), d.cover, look.shape)
            titles(p, p + side + 8, w - 2 * p, words, center = true, middle = true, lines = 1)
        } else {
            val side = min(top, w * 0.4f)
            cover(RectF(p, p + (top - side) / 2, p + side, p + (top + side) / 2), d.cover, look.shape)
            titles(p + side + 14, p, w - 2 * p - side - 14, top, center = true)
        }
        var y = p + top + 6
        if (line > 0) { bar = RectF(p, y, w - p, y + line); y += line }
        y += 4
        controls(RectF(p, y, w - p, y + keys), Keys.fit(look.buttons, w - 2 * p))
        y += keys + 10
        repeat(rows) { i ->
            val n = d.next[i]
            val box = RectF(p, y, w - p, y + 48)
            val round = 20f.coerceAtMost(inner + 4); val small = 6f
            val a = if (i == 0) round else small; val b = if (i == rows - 1) round else small
            fill.color = ink.key.copy(alpha = ink.key.alpha * 0.6f).toArgb()
            canvas.drawPath(Path().apply { addRoundRect(box, floatArrayOf(a, a, a, a, b, b, b, b), Path.Direction.CW) }, fill)
            cover(RectF(p + 6, y + 6, p + 42, y + 42), n.cover, 0, 10f)
            val each = w - 2 * p - 62
            val t = text(n.title, p + 52, y + 7, each, 13f, 600, ink.text, 1)
            text(n.artist, p + 52, y + 7 + t, each, 11.5f, 400, ink.second, 1)
            spots += Spot(box, "queue/${n.index}", "Включить ${n.title}")
            y += 52
        }
    }

    /** Обложка во весь виджет, снизу затемнение и кнопки. */
    private fun poster() {
        val all = RectF(0f, 0f, w, h)
        cover(all, d.cover, 0, corner)
        if (w < 130 && h < 130) { badge(all); return }
        val low = h < 125
        val p = if (low) 10f else 16f
        fill.shader = if (low) LinearGradient(0f, 0f, w, 0f, 0x99000000.toInt(), 0x66000000, Shader.TileMode.CLAMP)
            else LinearGradient(0f, h * 0.15f, 0f, h, intArrayOf(0, 0x8C000000.toInt(), 0xE0000000.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(all, corner, corner, fill); fill.shader = null
        if (low) {
            val names = Keys.fit(look.buttons, (w * 0.5f).coerceAtLeast(56f))
            val keys = Keys.width(names.size); val high = min(52f, h - 2 * p)
            controls(RectF(w - p - keys, h / 2 - high / 2, w - p, h / 2 + high / 2), names)
            return titles(p + 6, p, w - 2 * p - keys - 16, h - 2 * p, center = true)
        }
        val keys = min(56f, h * 0.3f)
        controls(RectF(p, h - p - keys, w - p, h - p), Keys.fit(look.buttons, w - 2 * p))
        var y = h - p - keys - 8
        if (look.progress > 0 && h > 150) { bar = RectF(p, y - 20, w - p, y); y -= 22 }
        val words = 48f * size
        titles(p, y - words, w - 2 * p, words, center = true, lines = 1)
    }

    /** Без общего фона: обложка, название и каждая кнопка лежат отдельными плитками. */
    private fun tiles() {
        val g = 8f
        val r = min(corner, 32f)
        fun tile(box: RectF, color: Color, radius: Float = r) { fill.color = color.copy(alpha = color.alpha * (0.25f + 0.75f * look.alpha / 100f)).toArgb(); canvas.drawRoundRect(box, radius, radius, fill) }
        fun pads(box: RectF) {
            val names = Keys.fit(look.buttons, box.width())
            val units = names.size - 1 + 1.7f
            val one = (box.width() - g * (names.size - 1)) / units
            var x = box.left
            names.forEachIndexed { i, name ->
                val wide = if (name == "play") one * 1.7f else one
                val b = RectF(x, box.top, x + wide, box.bottom); x += wide + g
                val (back, front) = if (name == "play") s.primary to s.onPrimary else if (on(name)) s.tertiary to s.onTertiary else if (i % 2 == 0) s.secondaryContainer to s.onSecondaryContainer else s.tertiaryContainer to s.onTertiaryContainer
                tile(b, back, if (name == "play" && !d.playing) min(b.height(), b.width()) / 2 else r)
                glyph(icon(name), b, min(min(b.width(), b.height()) * 0.5f, 34f), front)
                spots += Spot(b, action(name), label(name))
            }
        }
        fun words(box: RectF) {
            tile(box, if (look.back == 2) s.primary else if (look.back == 1) s.primaryContainer else s.surfaceContainer)
            val line = if (look.progress > 0 && box.height() > 84) 20f else 0f
            titles(box.left + 16, box.top + 8, box.width() - 32, box.height() - 16 - line, center = true)
            if (line > 0) bar = RectF(box.left + 16, box.bottom - 10 - line, box.right - 16, box.bottom - 10)
        }
        if (h < 125) {
            cover(RectF(0f, 0f, h, h), d.cover, look.shape, r)
            val names = Keys.fit(look.buttons, ((w - h) * 0.5f).coerceAtLeast(56f))
            val room = Keys.width(names.size) + 4
            words(RectF(h + g, 0f, w - room - g, h)); pads(RectF(w - room, 0f, w, h))
        } else if (h < 250 || w > h * 1.5f) {
            val side = min(h, w * 0.45f)
            cover(RectF(0f, 0f, side, h), d.cover, look.shape, r)
            words(RectF(side + g, 0f, w, h * 0.54f)); pads(RectF(side + g, h * 0.54f + g, w, h))
        } else {
            val keysTop = h - 72; val wordsTop = keysTop - g - 96
            cover(RectF(0f, 0f, w, wordsTop - g), d.cover, look.shape, r)
            words(RectF(0f, wordsTop, w, keysTop - g)); pads(RectF(0f, keysTop, w, h))
        }
    }

    // ---------- Обложка ----------

    private fun picture(box: RectF) {
        val side = min(box.width(), box.height())
        val b = RectF(box.centerX() - side / 2, box.centerY() - side / 2, box.centerX() + side / 2, box.centerY() + side / 2)
        cover(b, d.cover, look.shape, if (kind == WidgetKind.Cover) corner else min(corner, 28f))
        badge(b)
    }

    /** Кнопка «играть» в углу обложки. На большой рядом ещё «дальше». */
    private fun badge(b: RectF) {
        val side = (b.width() * 0.34f).coerceIn(30f, 76f)
        val play = RectF(b.right - side, b.bottom - side, b.right, b.bottom)
        canvas.drawPath(WidgetShapes.path(if (look.button == 0) 2 else look.button, play, side / 2), fill.apply { color = s.primary.toArgb() })
        glyph(icon("play"), play, side * 0.5f, s.onPrimary)
        spots += Spot(play, "toggle", label("play"))
        if (b.width() < 150 || "next" !in look.buttons) return
        val small = side * 0.78f
        val next = RectF(b.left, b.bottom - small, b.left + small, b.bottom)
        canvas.drawOval(next, fill.apply { color = s.secondaryContainer.toArgb() })
        glyph(icon("next"), next, small * 0.5f, s.onSecondaryContainer)
        spots += Spot(next, "next", label("next"))
    }

    // ---------- Статистика ----------

    private fun stats() {
        backdrop()
        val st = d.stats ?: return
        val p = if (min(w, h) < 120) 12f else 18f
        val name = listOf("Сегодня", "За неделю", "За месяц")[look.period]
        val low = h < 125
        val split = low && w > 220 || w > 260 && h < 250
        val left = if (split) w * 0.5f - p else w - 2 * p
        var y = p
        if (!low || h > 84) y += text(name, p, y, left, 13f, 600, ink.second, 1)
        y += text(st.total, p, y, left, fitted(st.total, left, if (low) 24f else 32f, 700), 700, ink.text, 1)
        if (!low && st.streak > 1) {
            val line = plural(st.streak, "день", "дня", "дней") + " подряд"
            val small = fitted(line, left - 44, 12.5f, 600)
            val wide = min(left, paint(small * size, 600, ink.text).measureText(line) + 44)
            val chip = RectF(p, y + 6, p + wide, y + 36)
            canvas.drawRoundRect(chip, 15f, 15f, fill.apply { color = s.tertiaryContainer.toArgb() })
            glyph(Icons.Rounded.LocalFireDepartment, RectF(p + 6, y + 9, p + 30, y + 33), 18f, s.onTertiaryContainer)
            text(line, p + 31, y + 21 - small * size * 0.64f, wide - 36, small, 600, s.onTertiaryContainer, 1)
            y += 36
        }
        if (st.artist.isNotEmpty() && (split && h > 155 || !split && h > 300)) { text("Чаще всего ${st.artist}", p, y + 8, left, fitted("Чаще всего ${st.artist}", left, 12.5f, 500), 500, ink.second, 1); y += 24 }
        val area = if (split) RectF(w * 0.5f + 4, p, w - p, h - p) else RectF(p, y + 14, w - p, h - p)
        if (area.height() < 34) return
        val words = st.names.isNotEmpty() && area.height() > 70
        val floor = area.bottom - if (words) 18 else 0
        val step = area.width() / st.days.size
        val gap = if (st.days.size > 10) 2f else 6f
        val most = (st.days.maxOrNull() ?: 0).coerceAtLeast(1)
        st.days.forEachIndexed { i, ms ->
            val high = ((floor - area.top) * ms / most).coerceAtLeast(min(step - gap, 6f))
            val b = RectF(area.left + i * step + gap / 2, floor - high, area.left + (i + 1) * step - gap / 2, floor)
            val r = min(b.width() / 2, 12f).coerceAtMost(b.height() / 2)
            canvas.drawRoundRect(b, r, r, fill.apply { color = (if (i == st.days.lastIndex) ink.play else ink.play.copy(alpha = 0.32f)).toArgb() })
            if (words) text(st.names[i], area.left + i * step, floor + 4, step, 11f, 500, ink.second, 1, Layout.Alignment.ALIGN_CENTER)
        }
    }

    // ---------- Быстрый запуск ----------

    private fun mixes() {
        backdrop()
        val n = d.mixes.size
        if (n == 0) { text("Выбери, что запускать, в настройках виджета", 16f, h / 2 - 18, w - 32, 13f, 500, ink.second, 2, Layout.Alignment.ALIGN_CENTER); return }
        val p = if (min(w, h) < 110) 8f else 12f
        val g = 8f
        // Столько столбцов, чтобы плитки вышли как можно крупнее и ближе к квадрату
        val cols = (1..n).maxBy { c -> val rows = ceil(n / c.toFloat()); min((w - 2 * p - g * (c - 1)) / c, ((h - 2 * p - g * (rows - 1)) / rows) * 1.35f) }
        val rows = (n + cols - 1) / cols
        val high = (h - 2 * p - g * (rows - 1)) / rows
        d.mixes.forEachIndexed { i, m ->
            val row = i / cols
            val inRow = if (row == rows - 1) n - cols * row else cols
            val wide = (w - 2 * p - g * (inRow - 1)) / inRow
            val x = p + (i % cols) * (wide + g); val y = p + row * (high + g)
            val b = RectF(x, y, x + wide, y + high)
            val (back, front) = when { m.action == "shuffle" -> s.primary to s.onPrimary; i % 3 == 1 -> s.tertiaryContainer to s.onTertiaryContainer; i % 3 == 2 -> s.primaryContainer to s.onPrimaryContainer; else -> s.secondaryContainer to s.onSecondaryContainer }
            val r = min(inner + 4, min(wide, high) / 2)
            canvas.drawRoundRect(b, r, r, fill.apply { color = back.toArgb() })
            fun mark(at: RectF) {
                if (m.cover != null) cover(at, m.cover, look.shape, 12f)
                else glyph(when { m.action == "shuffle" -> Icons.Rounded.Shuffle; m.action == "list/1" -> Icons.Rounded.Favorite; m.action == "search" -> Icons.Rounded.Search; m.action == "stats" -> Icons.Rounded.BarChart; else -> Icons.Rounded.MusicNote }, at, at.width() * 0.72f, front)
            }
            if (wide >= 120 && high < 90) { // значок слева, название справа
                val side = min(high - 12, 44f)
                mark(RectF(x + 10, b.centerY() - side / 2, x + 10 + side, b.centerY() + side / 2))
                block(m.name, x + side + 18, b.top, wide - side - 26, high, m.name.split(" ").minOf { fitted(it, wide - side - 27, 13.5f, 600) }, 600, front, 2)
            } else if (high >= 74 && wide >= 56) {
                val side = min(high - 40, wide - 16).coerceAtMost(72f)
                val top = y + (high - side - 24) / 2
                mark(RectF(b.centerX() - side / 2, top, b.centerX() + side / 2, top + side))
                text(m.name, x + 6, top + side + 5, wide - 12, 12f, 600, front, 1, Layout.Alignment.ALIGN_CENTER)
            } else { val side = min(wide, high) * 0.7f; mark(RectF(b.centerX() - side / 2, b.centerY() - side / 2, b.centerX() + side / 2, b.centerY() + side / 2)) }
            spots += Spot(b, "mix/${m.action}", m.name)
        }
    }

    // ---------- Части ----------

    private fun backdrop() {
        if (look.alpha == 0) return
        val box = RectF(0f, 0f, w, h)
        val a = look.alpha * 255 / 100
        if (look.back == 3 && d.cover != null) {
            val tiny = Bitmap.createScaledBitmap(square(d.cover), 12, 12, true)
            val soft = Bitmap.createScaledBitmap(tiny, 96, 96, true)
            val save = canvas.saveLayerAlpha(box, a)
            canvas.drawRoundRect(box, corner, corner, photo.apply { shader = crop(soft, box); alpha = 255 }); photo.shader = null
            canvas.drawRoundRect(box, corner, corner, fill.apply { color = s.surface.copy(alpha = 0.5f).toArgb() })
            canvas.restoreToCount(save)
        } else canvas.drawRoundRect(box, corner, corner, fill.apply { color = ink.back.toArgb(); alpha = a })
    }

    private fun square(b: Bitmap): Bitmap { val n = min(b.width, b.height); return Bitmap.createBitmap(b, (b.width - n) / 2, (b.height - n) / 2, n, n) }

    private fun crop(b: Bitmap, box: RectF) = android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        val k = maxOf(box.width() / b.width, box.height() / b.height)
        setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(box.centerX() - b.width * k / 2, box.centerY() - b.height * k / 2) })
    }

    private fun cover(box: RectF, image: Bitmap?, shape: Int, radius: Float = inner) {
        // Фигуры нужен квадрат, иначе она вытянется
        val side = min(box.width(), box.height())
        val b = if (shape == 0) box else RectF(box.centerX() - side / 2, box.centerY() - side / 2, box.centerX() + side / 2, box.centerY() + side / 2)
        val path = WidgetShapes.path(shape, b, min(radius, side / 2))
        if (image != null) { canvas.drawPath(path, photo.apply { shader = crop(image, b); alpha = 255 }); photo.shader = null }
        else { canvas.drawPath(path, fill.apply { color = s.secondaryContainer.toArgb() }); glyph(Icons.Rounded.MusicNote, b, side * 0.45f, s.onSecondaryContainer) }
    }

    /** Название и исполнитель. center: по высоте посередине, middle: по ширине. */
    private fun titles(x: Float, y: Float, width: Float, height: Float, center: Boolean, middle: Boolean = false, lines: Int = 2) {
        if (width < 20 || height < 14) return
        val align = if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        val large = (if (height > 74 && w > 300) 19f else if (height > 40) 16f else 14f) * size
        val small = large * 0.8f
        val artist = d.artist.isNotEmpty() && height > large * 2.3f
        val rows = if (lines > 1 && height > large * 2.6f + if (artist) small * 1.4f else 0f) 2 else 1
        val a = layout(d.title, width, large, 700, ink.text, rows, align)
        val b = if (artist) layout(d.artist, width, small, 500, ink.second, 1, align) else null
        var at = if (center) y + (height - a.height - (b?.height ?: 0)) / 2 else y
        a.at(x, at); at += a.height; b?.at(x, at + 1)
    }

    private fun on(name: String) = name == "shuffle" && d.shuffle || name == "repeat" && d.repeat != 0 || name == "like" && d.liked
    private fun action(name: String) = if (name == "play") "toggle" else name
    private fun label(name: String) = if (name == "play") (if (d.playing) "Пауза" else "Играть") else WidgetLook.BUTTONS.first { it.first == name }.second
    private fun icon(name: String) = when (name) {
        "play" -> if (d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
        "next" -> Icons.Rounded.SkipNext
        "previous" -> Icons.Rounded.SkipPrevious
        "shuffle" -> Icons.Rounded.Shuffle
        "repeat" -> if (d.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
        "back10" -> Icons.Rounded.Replay10
        "forward10" -> Icons.Rounded.Forward10
        else -> if (d.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder
    }

    /** Ряд кнопок. «Играть» шире и меняет форму: пилюля на паузе, скруглённый квадрат, когда играет. */
    private fun controls(box: RectF, names: List<String>) {
        val high = box.height()
        val one = min((box.width() - Keys.GAP * (names.size - 1)) / (names.size - 1 + 1.35f), high * 1.5f)
        var x = box.centerX() - (one * (names.size - 1 + 1.35f) + Keys.GAP * (names.size - 1)) / 2
        names.forEach { name ->
            val play = name == "play"
            val b = RectF(x, box.top, x + if (play) one * 1.35f else one, box.bottom); x += b.width() + Keys.GAP
            val active = on(name)
            fill.color = (if (play) ink.play else if (active) s.tertiaryContainer else ink.key).toArgb()
            if (play && look.button > 0) canvas.drawPath(WidgetShapes.path(look.button, b, high / 2), fill)
            else { val r = if (play && d.playing || active) high * 0.3f else high / 2; canvas.drawRoundRect(b, r, r, fill) }
            glyph(icon(name), b, min(high * 0.5f, b.width() * 0.62f), if (play) ink.onPlay else if (active) s.onTertiaryContainer else ink.onKey)
            spots += Spot(b, action(name), label(name))
        }
    }

    private fun glyph(image: ImageVector, box: RectF, side: Float, color: Color) {
        val path = glyphs.getOrPut(image.name) { Path().also { all -> walk(image.root, all) } }
        val save = canvas.save()
        canvas.translate(box.centerX() - side / 2, box.centerY() - side / 2)
        canvas.scale(side / image.viewportWidth, side / image.viewportHeight)
        canvas.drawPath(path, fill.apply { this.color = color.toArgb() })
        canvas.restoreToCount(save)
    }

    private fun paint(size: Float, weight: Int, color: Color) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = font; fontVariationSettings = "'wght' $weight"; textSize = size; this.color = color.toArgb()
        // Почти без фона текст лежит прямо на обоях: мягкая тень держит его читаемым на любых
        if (look.alpha < 40 && kind != WidgetKind.Cover && look.layout == 0) setShadowLayer(3f, 0f, 0.5f, (if (color.luminance() > 0.5f) Color.Black else Color.White).copy(alpha = 0.55f).toArgb())
    }

    private fun layout(text: String, width: Float, size: Float, weight: Int, color: Color, lines: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint(size, weight, color), width.toInt().coerceAtLeast(1)).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setAlignment(align).setIncludePad(false).build()

    private fun StaticLayout.at(x: Float, y: Float) { val save = canvas.save(); canvas.translate(x, y); draw(canvas); canvas.restoreToCount(save) }

    private fun text(text: String, x: Float, y: Float, width: Float, size: Float, weight: Int, color: Color, lines: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
        if (width < 8) return 0f
        val l = layout(text, width, size * this.size, weight, color, lines, align)
        l.at(x, y)
        return l.height.toFloat()
    }

    /** Размер шрифта, при котором строка влезет целиком. Меньше 65% от обычного не становится, дальше уж многоточие. */
    private fun fitted(text: String, width: Float, size: Float, weight: Int): Float {
        val now = paint(size * this.size, weight, Color.Black).measureText(text) + 1
        return if (now <= width) size else size * (width / now).coerceAtLeast(0.65f)
    }

    private fun block(text: String, x: Float, y: Float, width: Float, height: Float, size: Float, weight: Int, color: Color, lines: Int) {
        if (width < 8) return
        val l = layout(text, width, size * this.size, weight, color, lines)
        l.at(x, y + (height - l.height) / 2)
    }

    /** Ползунок отдельной картинкой. Волна бежит, только пока музыка играет. */
    fun slider(fraction: Float): Bitmap? {
        val box = bar ?: return null
        val b = Bitmap.createBitmap((box.width() * scale).roundToInt().coerceAtLeast(1), (box.height() * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(scale, scale) }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        val mid = box.height() / 2
        val end = box.width() - 3
        val at = 3 + (end - 3) * fraction.coerceIn(0f, 1f)
        val accent = if (kind == WidgetKind.Player && look.layout == 1) Color.White else if (look.layout == 2 && look.back != 2) s.primary else ink.play
        if (at + 7 < end) { line.color = accent.copy(alpha = 0.28f).toArgb(); c.drawLine(at + 7, mid, end, mid, line) }
        line.color = accent.toArgb()
        if (at - 6 > 3) {
            val path = Path().apply { moveTo(3f, mid) }
            val tall = if (look.progress == 2 && d.playing) 3.2f else 0f
            var x = 3f
            while (x < at - 6) { x = min(x + 1, at - 6); path.lineTo(x, mid + sin((x - 3) / 22f * 2 * Math.PI).toFloat() * tall * min(1f, min((x - 3) / 8, (at - 6 - x) / 8))) }
            c.drawPath(path, line)
        }
        c.drawLine(at, mid - 6, at, mid + 6, line)
        return b
    }

    private companion object {
        val font by lazy { App.instance.resources.getFont(R.font.google_sans) }
        val glyphs = ConcurrentHashMap<String, Path>()
        fun walk(g: VectorGroup, into: Path) { for (n in g) when (n) {
            is VectorPath -> into.addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath())
            is VectorGroup -> walk(n, into)
        } }
    }
}
