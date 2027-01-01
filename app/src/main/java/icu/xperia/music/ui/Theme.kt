package icu.xperia.music.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import android.app.Activity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import icu.xperia.music.R
import icu.xperia.music.plugins.PluginUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Оттенок и насыщенность, из которых строится вся палитра приложения. */
data class Seed(val hue: Float, val chroma: Float)

/** Цвет текущей обложки. Его подхватывает всё приложение. */
val coverSeed = MutableStateFlow(Seed(4.95f, 0.15f))

private fun Color.oklab(): FloatArray {
    fun lin(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    val r = lin(red); val g = lin(green); val b = lin(blue)
    val l = cbrt(0.4122215f * r + 0.5363325f * g + 0.0514460f * b)
    val m = cbrt(0.2119035f * r + 0.6806995f * g + 0.1073970f * b)
    val s = cbrt(0.0883025f * r + 0.2817188f * g + 0.6299787f * b)
    return floatArrayOf(
        0.2104543f * l + 0.7936178f * m - 0.0040720f * s,
        1.9779985f * l - 2.4285922f * m + 0.4505937f * s,
        0.0259040f * l + 0.7827718f * m - 0.8086758f * s,
    )
}

/** Цвет заданной светлоты (0..100). Насыщенность снижается, если такого цвета нет на экране. */
internal fun tone(tone: Int, chroma: Float, hue: Float): Color {
    if (tone >= 100) return Color.White
    val lightness = (tone + 16) / 116f
    var c = chroma
    while (true) {
        val a = c * cos(hue); val b = c * sin(hue)
        val l = (lightness + 0.3963378f * a + 0.2158038f * b).pow(3)
        val m = (lightness - 0.1055613f * a - 0.0638542f * b).pow(3)
        val s = (lightness - 0.0894842f * a - 1.2914855f * b).pow(3)
        val rgb = floatArrayOf(
            4.0767417f * l - 3.3077116f * m + 0.2309699f * s,
            -1.2684380f * l + 2.6097574f * m - 0.3413194f * s,
            -0.0041961f * l - 0.7034186f * m + 1.7076147f * s,
        )
        if (c <= 0.002f || rgb.all { it in -0.002f..1.002f }) {
            fun gamma(x: Float) = x.coerceIn(0f, 1f).let { if (it <= 0.0031308f) it * 12.92f else 1.055f * it.pow(1 / 2.4f) - 0.055f }
            return Color(gamma(rgb[0]), gamma(rgb[1]), gamma(rgb[2]))
        }
        c -= 0.006f
    }
}

/** Главный цвет обложки: самый заметный насыщенный оттенок, а не среднее по картинке. */
fun seedOf(image: ImageBitmap): Seed {
    val pixels = image.toPixelMap()
    val weight = FloatArray(24); val sumA = FloatArray(24); val sumB = FloatArray(24)
    val stepX = (pixels.width / 40).coerceAtLeast(1); val stepY = (pixels.height / 40).coerceAtLeast(1)
    var total = 0
    for (y in 0 until pixels.height step stepY) for (x in 0 until pixels.width step stepX) {
        total++
        val (l, a, b) = pixels[x, y].oklab()
        val c = hypot(a, b)
        if (c < 0.03f || l < 0.2f || l > 0.95f) continue
        val i = (((atan2(b, a) + PI) / (2 * PI) * 24).toInt()).coerceIn(0, 23)
        weight[i] += c; sumA[i] += a * c; sumB[i] += b * c
    }
    val best = weight.indices.maxBy { weight[it] }
    if (weight[best] < total * 0.004f) return Seed(4.95f, 0.015f) // чёрно-белая обложка, значит и палитра почти серая
    val a = sumA[best] / weight[best]; val b = sumB[best] / weight[best]
    return Seed(atan2(b, a), (hypot(a, b) * 1.25f).coerceIn(0.07f, 0.17f))
}

/** Цвет, который плавно переходит вслед за состоянием. Анимируется доля, а не сам цвет: иначе при смене темы он отставал бы от остальных. */
@Composable
fun tint(on: Boolean, yes: Color, no: Color): Color {
    val t by animateFloatAsState(if (on) 1f else 0f, spring(1f, 700f), label = "tint")
    return lerp(no, yes, t)
}

/** Оттенок одного цвета, например системного. */
fun seedOf(color: Color): Seed {
    val (_, a, b) = color.oklab()
    return Seed(atan2(b, a), hypot(a, b).coerceIn(0.015f, 0.17f))
}

/** Чёрная тема: фон гаснет совсем, карточки остаются едва заметными. */
internal fun black(s: ColorScheme) = s.copy(
    background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = lerp(Color.Black, s.surfaceContainerLow, 0.6f),
    surfaceContainer = lerp(Color.Black, s.surfaceContainer, 0.8f), surfaceContainerHigh = lerp(Color.Black, s.surfaceContainerHigh, 0.9f),
)

fun seedColor(seed: Seed): Color = tone(40, seed.chroma, seed.hue)

internal fun scheme(seed: Seed, dark: Boolean): ColorScheme {
    val h = seed.hue
    val p = seed.chroma; val s = seed.chroma * 0.4f; val t = seed.chroma * 0.75f; val n = seed.chroma * 0.12f; val v = seed.chroma * 0.2f
    val h3 = h + 1.05f
    return if (dark) darkColorScheme(
        primary = tone(82, p, h), onPrimary = tone(18, p, h), primaryContainer = tone(29, p * 0.55f, h), onPrimaryContainer = tone(93, p * 0.4f, h),
        secondary = tone(82, s, h), onSecondary = tone(20, s, h), secondaryContainer = tone(24, s * 0.75f, h), onSecondaryContainer = tone(90, s, h),
        tertiary = tone(82, t, h3), onTertiary = tone(20, t, h3), tertiaryContainer = tone(29, t * 0.6f, h3), onTertiaryContainer = tone(92, t * 0.6f, h3),
        background = tone(6, n, h), onBackground = tone(92, n, h), surface = tone(6, n, h), onSurface = tone(92, n, h),
        surfaceVariant = tone(30, v, h), onSurfaceVariant = tone(76, v, h), outline = tone(58, v, h), outlineVariant = tone(28, v, h),
        surfaceContainerLowest = tone(3, n, h), surfaceContainerLow = tone(9, n, h), surfaceContainer = tone(12, v, h),
        surfaceContainerHigh = tone(17, v, h), surfaceContainerHighest = tone(23, v, h), surfaceBright = tone(24, v, h), surfaceDim = tone(6, n, h),
        inverseSurface = tone(90, n, h), inverseOnSurface = tone(20, n, h), inversePrimary = tone(40, p, h),
    ) else lightColorScheme(
        primary = tone(40, p, h), onPrimary = Color.White, primaryContainer = tone(88, p * 0.6f, h), onPrimaryContainer = tone(18, p, h),
        secondary = tone(40, s, h), onSecondary = Color.White, secondaryContainer = tone(90, s, h), onSecondaryContainer = tone(18, s, h),
        tertiary = tone(40, t, h3), onTertiary = Color.White, tertiaryContainer = tone(88, t * 0.6f, h3), onTertiaryContainer = tone(18, t, h3),
        background = tone(97, n, h), onBackground = tone(10, n, h), surface = tone(97, n, h), onSurface = tone(10, n, h),
        surfaceVariant = tone(90, v, h), onSurfaceVariant = tone(36, v, h), outline = tone(50, v, h), outlineVariant = tone(80, v, h),
        surfaceContainerLowest = Color.White, surfaceContainerLow = tone(95, n, h), surfaceContainer = tone(93, v, h),
        surfaceContainerHigh = tone(90, v, h), surfaceContainerHighest = tone(87, v, h), surfaceBright = tone(98, n, h), surfaceDim = tone(87, n, h),
        inverseSurface = tone(20, n, h), inverseOnSurface = tone(95, n, h), inversePrimary = tone(80, p, h),
    )
}

private fun mix(a: ColorScheme, b: ColorScheme, t: Float): ColorScheme = if (t >= 1f) b else b.copy(
    primary = lerp(a.primary, b.primary, t), onPrimary = lerp(a.onPrimary, b.onPrimary, t),
    primaryContainer = lerp(a.primaryContainer, b.primaryContainer, t), onPrimaryContainer = lerp(a.onPrimaryContainer, b.onPrimaryContainer, t),
    secondary = lerp(a.secondary, b.secondary, t), secondaryContainer = lerp(a.secondaryContainer, b.secondaryContainer, t),
    onSecondaryContainer = lerp(a.onSecondaryContainer, b.onSecondaryContainer, t),
    tertiary = lerp(a.tertiary, b.tertiary, t), tertiaryContainer = lerp(a.tertiaryContainer, b.tertiaryContainer, t),
    onTertiaryContainer = lerp(a.onTertiaryContainer, b.onTertiaryContainer, t),
    background = lerp(a.background, b.background, t), surface = lerp(a.surface, b.surface, t), onSurface = lerp(a.onSurface, b.onSurface, t),
    onSurfaceVariant = lerp(a.onSurfaceVariant, b.onSurfaceVariant, t), onBackground = lerp(a.onBackground, b.onBackground, t),
    onSecondary = lerp(a.onSecondary, b.onSecondary, t), onTertiary = lerp(a.onTertiary, b.onTertiary, t), surfaceVariant = lerp(a.surfaceVariant, b.surfaceVariant, t),
    outline = lerp(a.outline, b.outline, t), outlineVariant = lerp(a.outlineVariant, b.outlineVariant, t),
    inverseSurface = lerp(a.inverseSurface, b.inverseSurface, t), inverseOnSurface = lerp(a.inverseOnSurface, b.inverseOnSurface, t), inversePrimary = lerp(a.inversePrimary, b.inversePrimary, t),
    surfaceContainerLow = lerp(a.surfaceContainerLow, b.surfaceContainerLow, t), surfaceContainer = lerp(a.surfaceContainer, b.surfaceContainer, t),
    surfaceContainerHigh = lerp(a.surfaceContainerHigh, b.surfaceContainerHigh, t),
    surfaceContainerHighest = lerp(a.surfaceContainerHighest, b.surfaceContainerHighest, t),
)

@OptIn(ExperimentalTextApi::class)
private val sans = FontFamily(listOf(400, 500, 600, 700).map {
    Font(R.font.google_sans, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

private fun type(size: Int, line: Int, weight: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), letterSpacing = spacing.sp)

private val typography = Typography(
    displayLarge = type(56, 60, 700, -1.5), displayMedium = type(44, 48, 700, -1.0), displaySmall = type(36, 40, 700, -0.8),
    headlineLarge = type(32, 38, 700, -0.6), headlineMedium = type(28, 34, 700, -0.4), headlineSmall = type(24, 30, 700, -0.3),
    titleLarge = type(21, 27, 600, -0.1), titleMedium = type(16, 22, 600), titleSmall = type(14, 20, 600),
    bodyLarge = type(16, 23, 400), bodyMedium = type(14, 20, 400), bodySmall = type(12, 17, 400),
    labelLarge = type(14, 20, 600), labelMedium = type(12, 16, 600), labelSmall = type(11, 15, 500),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isDark()
    val black = Look.theme == 3
    val seed = rememberSeed()
    val view = LocalView.current
    // Часы и значки сверху должны читаться, даже если тема не такая, как в системе
    LaunchedEffect(dark) {
        (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }?.run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
    val paint = PluginUi.colors.values.fold(emptyMap<String, Int>()) { all, one -> all + one }
    val target = remember(seed, dark, black, paint) { scheme(seed, dark).let { if (black) black(it) else it }.let { if (paint.isEmpty()) it else it.painted(paint) } }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = mix(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        // Под открытым плеером приложения не видно: перекрашивать его плавно значит зря тормозить плеер
        if (PlayerSheet.covers || Curtain.closed) progress.snapTo(1f) else progress.animateTo(1f, tween(500, easing = LinearOutSlowInEasing))
    }
    Look.Follow()
    MaterialExpressiveTheme(mix(from, to, progress.value), MotionScheme.expressive(), typography = typography) {
        Box(Modifier.fillMaxSize()) { content(); Curtain.Cover() }
    }
}
