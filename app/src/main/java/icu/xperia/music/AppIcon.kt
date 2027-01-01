package icu.xperia.music

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import kotlinx.coroutines.flow.MutableStateFlow

/** Рисунок иконки: обычный и маленький одноцветный для шторки. */
enum class IconShape(val label: String, @DrawableRes val plain: Int, @DrawableRes val small: Int) {
    Funnel("Воронка", R.drawable.ic_funnel, R.drawable.ic_funnel_small),
    Tornado("Смерч", R.drawable.ic_tornado, R.drawable.ic_tornado_small),
}

/** Раскраска. Слои рисует design/logo/icons.py, у обычной они свои у каждого рисунка. */
enum class IconStyle(val label: String, private val back: Int, private val funnel: Int, private val tornado: Int) {
    Plain("Обычная", 0, 0, 0),
    Osu("osu!", R.drawable.ic_back_osu, R.drawable.ic_funnel_osu, R.drawable.ic_tornado_osu),
    Googleblue("Google", R.drawable.ic_back_googleblue, R.drawable.ic_funnel_googleblue, R.drawable.ic_tornado_googleblue),
    Googleblue26("Google 26", R.drawable.ic_back_googleblue26, R.drawable.ic_funnel_googleblue26, R.drawable.ic_tornado_googleblue26),
    Google("Цветной", R.drawable.ic_back_google, R.drawable.ic_funnel_google, R.drawable.ic_tornado_google),
    Google26("Перелив", R.drawable.ic_back_google26, R.drawable.ic_funnel_google26, R.drawable.ic_tornado_google26),
    Nasa("NASA", R.drawable.ic_back_nasa, R.drawable.ic_funnel_nasa, R.drawable.ic_tornado_nasa),
    Cyberpunk("Cyberpunk", R.drawable.ic_back_cyberpunk, R.drawable.ic_funnel_cyberpunk, R.drawable.ic_tornado_cyberpunk),
    Psychosis("Psychosis", R.drawable.ic_back_psychosis, R.drawable.ic_funnel_psychosis, R.drawable.ic_tornado_psychosis),
    Space("Космос", R.drawable.ic_back_space, R.drawable.ic_funnel_space, R.drawable.ic_tornado_space),
    Human("Human", R.drawable.ic_back_human, R.drawable.ic_funnel_human, R.drawable.ic_tornado_human),
    Sunset("Закат", R.drawable.ic_back_sunset, R.drawable.ic_funnel_sunset, R.drawable.ic_tornado_sunset),
    Amethyst("Аметист", R.drawable.ic_back_amethyst, R.drawable.ic_funnel_amethyst, R.drawable.ic_tornado_amethyst),
    Aurora("Аврора", R.drawable.ic_back_aurora, R.drawable.ic_funnel_aurora, R.drawable.ic_tornado_aurora),
    Glacier("Ледник", R.drawable.ic_back_glacier, R.drawable.ic_funnel_glacier, R.drawable.ic_tornado_glacier),
    Invincible("Неуязвимый", R.drawable.ic_back_invincible, R.drawable.ic_funnel_invincible, R.drawable.ic_tornado_invincible),
    Sponge("Спанч", R.drawable.ic_back_sponge, R.drawable.ic_funnel_sponge, R.drawable.ic_tornado_sponge),
    Guitar("Guitar", R.drawable.ic_back_guitar, R.drawable.ic_funnel_guitar, R.drawable.ic_tornado_guitar),
    Candy("Candy", R.drawable.ic_back_candy, R.drawable.ic_funnel_candy, R.drawable.ic_tornado_candy),
    Winter("Зима", R.drawable.ic_back_winter, R.drawable.ic_funnel_winter, R.drawable.ic_tornado_winter),
    Avatar("Avatar", R.drawable.ic_back_avatar, R.drawable.ic_funnel_avatar, R.drawable.ic_tornado_avatar);

    fun layers(shape: IconShape): List<Int> = when {
        this != Plain -> listOf(back, if (shape == IconShape.Funnel) funnel else tornado)
        shape == IconShape.Funnel -> listOf(R.color.ic_funnel_bg, shape.plain)
        else -> listOf(R.color.ic_tornado_bg, shape.plain)
    }
}

/** Иконка приложения. Каждая это отдельный вход в манифесте (activity-alias), и включён всегда ровно один. */
data class AppIcon(val shape: IconShape, val style: IconStyle) {
    val label get() = if (style == IconStyle.Plain) shape.label else "${shape.label}, ${style.label}"

    /** Имя для файла переноса. */
    val key get() = "${shape.name}/${style.name}"

    private fun component(context: Context) =
        ComponentName(context.packageName, "icu.xperia.music.Icon${shape.name}${if (style == IconStyle.Plain) "" else style.name}")

    private fun enabled(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == default
        else -> false
    }

    /** Видимая часть иконки. Слои больше неё в полтора раза, как у всех иконок Android. */
    fun picture(context: Context): Bitmap {
        val side = 288; val margin = side / 4
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        style.layers(shape).forEach { context.getDrawable(it)!!.apply { setBounds(-margin, -margin, side + margin, side + margin) }.draw(canvas) }
        return bitmap
    }

    companion object {
        private val default = AppIcon(IconShape.Funnel, IconStyle.Plain)
        private val all = IconShape.entries.flatMap { shape -> IconStyle.entries.map { AppIcon(shape, it) } }

        /** Какая сейчас стоит. Помнит это сам Android, отдельной настройки нет. */
        val current by lazy { MutableStateFlow(all.lastOrNull { it.enabled(App.instance) } ?: default) }

        fun find(key: String) = all.find { it.key == key }

        fun choose(context: Context, icon: AppIcon) {
            // Сначала включаем новую: без единого входа лаунчер убрал бы приложение совсем
            fun set(i: AppIcon, state: Int) = context.packageManager.setComponentEnabledSetting(i.component(context), state, PackageManager.DONT_KILL_APP)
            set(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            all.filter { it != icon && it.enabled(context) }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
            current.value = icon
        }
    }
}
