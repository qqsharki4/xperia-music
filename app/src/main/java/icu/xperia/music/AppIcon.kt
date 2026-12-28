package icu.xperia.music

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes

/**
 * Иконки на выбор. Каждая это отдельный вход в приложение в манифесте, и включён всегда ровно один.
 * Новая иконка: строка здесь и activity-alias с тем же именем.
 */
enum class AppIcon(val label: String, private val alias: String, @DrawableRes val picture: Int, @DrawableRes val small: Int, @ColorRes val back: Int) {
    Funnel("Воронка", "IconFunnel", R.drawable.ic_funnel, R.drawable.ic_funnel_small, R.color.ic_funnel_bg),
    Tornado("Смерч", "IconTornado", R.drawable.ic_tornado, R.drawable.ic_tornado_small, R.color.ic_tornado_bg);

    private fun name(context: Context) = ComponentName(context.packageName, "icu.xperia.music.$alias")

    companion object {
        fun current(context: Context): AppIcon =
            entries.find { context.packageManager.getComponentEnabledSetting(it.name(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED } ?: Funnel

        fun choose(context: Context, icon: AppIcon) {
            // Сначала включаем новую: без единого входа лаунчер убрал бы приложение совсем
            fun set(i: AppIcon, state: Int) = context.packageManager.setComponentEnabledSetting(i.name(context), state, PackageManager.DONT_KILL_APP)
            set(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            entries.filter { it != icon }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
        }
    }
}
