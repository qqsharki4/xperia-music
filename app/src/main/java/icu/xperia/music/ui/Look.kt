package icu.xperia.music.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlin.reflect.KProperty

/** Оформление: всё меняется сразу, на глазах, и переживает перезапуск. */
object Look {
    private lateinit var p: SharedPreferences
    private val all = mutableListOf<Kept>()

    private class Kept(val key: String, val start: Int) {
        val state = mutableIntStateOf(start)
        operator fun getValue(owner: Any?, property: KProperty<*>) = state.intValue
        operator fun setValue(owner: Any?, property: KProperty<*>, value: Int) {
            if (value == state.intValue) return
            state.intValue = value
            p.edit { putInt(key, value) }
            icu.xperia.music.widget.Widgets.refresh() // они тоже могут быть в цветах приложения
        }
    }

    private fun kept(key: String, start: Int) = Kept(key, start).also(all::add)

    /** 0 как в системе, 1 светлая, 2 тёмная, 3 чёрная. */
    var theme by kept("look_theme", 0)

    /** Откуда цвета: 0 обложка, 1 обои, 2 свой. */
    var source by kept("look_source", 0)

    /** Свой цвет: оттенок в градусах, −1 серый. */
    var hue by kept("look_hue", 284)

    /** Плеер берёт цвет обложки, даже если у приложения он другой. */
    var coverPlayer by kept("look_cover_player", 1)

    /** Скругление карточек. Остальные скругления меняются вместе с ним. */
    var corner by kept("look_corner", CORNER)

    /** Есть ли зазор между строками группы. */
    var gap by kept("look_gap", 1)

    /** Фон большого плеера, номер из [Back]. */
    var back by kept("look_back", 0)

    /** То же, что corner и gap, но доезжает до нового значения плавно. */
    var smoothCorner by mutableFloatStateOf(CORNER.toFloat()); private set
    var smoothGap by mutableFloatStateOf(1f); private set

    @Composable
    fun Follow() {
        LaunchedEffect(corner) { animate(smoothCorner, corner.toFloat(), 0f, spring(1f, 700f)) { v, _ -> smoothCorner = v } }
        LaunchedEffect(gap) { animate(smoothGap, gap.toFloat(), 0f, spring(1f, 400f)) { v, _ -> smoothGap = v } }
    }

    fun init(context: Context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        all.forEach { it.state.intValue = p.getInt(it.key, it.start) }
        // Раньше был только выключатель живого фона
        if (!p.contains("look_back") && !p.getBoolean("glow", true)) back = Back.Plain.ordinal
        smoothCorner = corner.toFloat(); smoothGap = gap.toFloat()
    }

    val changed get() = all.any { it.state.intValue != it.start }

    fun reset() {
        all.forEach { it.state.intValue = it.start }
        p.edit { all.forEach { putInt(it.key, it.start) } }
    }

    const val CORNER = 26
    const val MAX_CORNER = 34
    val wallpaper get() = Build.VERSION.SDK_INT >= 31
}

enum class Back(val label: String) { Live("Живой"), Smooth("Плавный"), Dots("Точки"), Cover("Обложка"), Plain("Простой") }

/** Скругление с поправкой на настройку. Число: сколько было бы при обычной. */
fun rounded(size: Int): Dp = (size * Look.smoothCorner / Look.CORNER).coerceAtLeast(0f).dp

fun card(size: Int) = RoundedCornerShape(rounded(size))

@Composable
fun isDark(): Boolean = when (Look.theme) { 0 -> isSystemInDarkTheme(); 1 -> false; else -> true }

fun ownSeed(hue: Int) = if (hue < 0) Seed(4.95f, 0.015f) else Seed(Math.toRadians(hue.toDouble()).toFloat(), 0.15f)

/** Цвет, из которого сейчас строится палитра. */
@Composable
fun rememberSeed(player: Boolean = false): Seed {
    val cover by coverSeed.collectAsState()
    val hue = Look.hue
    if (Look.source == 0 || player && Look.coverPlayer == 1) return cover
    if (Look.source == 1 && Build.VERSION.SDK_INT >= 31) {
        val color = LocalContext.current.getColor(android.R.color.system_accent1_500)
        return remember(color) { seedOf(Color(color)) }
    }
    return remember(hue) { ownSeed(hue) }
}
