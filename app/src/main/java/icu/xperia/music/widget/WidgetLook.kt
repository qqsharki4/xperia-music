package icu.xperia.music.widget

import org.json.JSONArray
import org.json.JSONObject

/** Виды виджетов. Размер в dp: каким показать, пока виджет ещё не стоит на экране. */
enum class WidgetKind(val title: String, val about: String, val width: Float, val height: Float) {
    Player("Плеер", "Подстраивается под размер: от одной клетки до половины экрана", 350f, 170f),
    Cover("Обложка", "Обложка в форме, которую выберешь", 170f, 170f),
    Stats("Статистика", "Сколько ты слушал и сколько дней подряд", 350f, 170f),
    Mixes("Быстрый запуск", "Плейлисты и перемешивание в одно нажатие", 350f, 170f),
}

/** Как выглядит один виджет. У каждого на экране своё. */
data class WidgetLook(
    /** 0 карточка, 1 постер, 2 плитки. */
    val layout: Int = 0,
    /** Цвет: 0 обложка, 1 обои, 2 как в приложении, 3 свой. */
    val source: Int = 0,
    val hue: Int = 284,
    /** 0 как в системе, 1 светлая, 2 тёмная, 3 чёрная. */
    val theme: Int = 0,
    /** Фон: 0 спокойный, 1 яркий, 2 контрастный, 3 размытая обложка. */
    val back: Int = 0,
    val alpha: Int = 100,
    val corner: Int = 28,
    /** Форма обложки, номер из WidgetShapes. */
    val shape: Int = 0,
    /** Форма кнопки «играть». 0: пилюля на паузе и квадрат, когда играет. */
    val button: Int = 0,
    val buttons: Set<String> = setOf("previous", "next", "like"),
    /** 0 нет, 1 линия, 2 волна. */
    val progress: Int = 2,
    val queue: Boolean = true,
    /** Текст: 0 мелкий, 1 обычный, 2 крупный. */
    val text: Int = 1,
    /** Нажатие мимо кнопок: 0 плеер, 1 приложение, 2 пауза. */
    val tap: Int = 0,
    /** 0 сегодня, 1 неделя, 2 месяц. */
    val period: Int = 1,
    val items: List<String> = listOf("shuffle", "list/1", "search", "stats"),
) {
    fun write(): String = JSONObject().put("layout", layout).put("source", source).put("hue", hue).put("theme", theme).put("back", back).put("alpha", alpha)
        .put("corner", corner).put("shape", shape).put("button", button).put("buttons", JSONArray(buttons.toList())).put("progress", progress).put("queue", queue)
        .put("text", text).put("tap", tap).put("period", period).put("items", JSONArray(items)).toString()

    companion object {
        /** Кнопки в том порядке, в каком стоят. Между ними всегда «играть». */
        val BUTTONS = listOf("shuffle" to "Вперемешку", "previous" to "Назад", "back10" to "−10 секунд", "forward10" to "+10 секунд", "next" to "Дальше", "repeat" to "Повтор", "like" to "Любимое")
        const val MAX_ITEMS = 8

        fun read(text: String?): WidgetLook? = text?.let {
            runCatching {
                val o = JSONObject(it); val d = WidgetLook()
                fun n(key: String, or: Int, max: Int) = o.optInt(key, or).coerceIn(0, max)
                fun list(key: String) = o.optJSONArray(key)?.let { a -> List(a.length()) { i -> a.getString(i) } }
                WidgetLook(
                    n("layout", d.layout, 2), n("source", d.source, 3), o.optInt("hue", d.hue).coerceIn(-1, 360), n("theme", d.theme, 3), n("back", d.back, 3), n("alpha", d.alpha, 100),
                    n("corner", d.corner, 48), n("shape", d.shape, 99), n("button", d.button, 99), list("buttons")?.toSet() ?: d.buttons, n("progress", d.progress, 2), o.optBoolean("queue", d.queue),
                    n("text", d.text, 2), n("tap", d.tap, 2), n("period", d.period, 2), list("items")?.take(MAX_ITEMS) ?: d.items,
                )
            }.getOrNull()
        }

        /** Готовые стили. Кнопки, плейлисты и период при выборе стиля остаются прежними. */
        val STYLES: List<Pair<String, WidgetLook>> = listOf(
            "Мягкий" to WidgetLook(),
            "Сочный" to WidgetLook(back = 1, shape = 2, button = 2),
            "Плитки" to WidgetLook(layout = 2, shape = 0, corner = 26),
            "Постер" to WidgetLook(layout = 1, corner = 32),
            "Контраст" to WidgetLook(back = 2, shape = 1, progress = 1),
            "Туман" to WidgetLook(back = 3, shape = 4, corner = 36),
            "Чёрный" to WidgetLook(theme = 3, corner = 24, shape = 8),
            "Воздух" to WidgetLook(alpha = 0, theme = 2, shape = 3, source = 0),
        )

        fun styled(old: WidgetLook, style: WidgetLook) = style.copy(buttons = old.buttons, queue = old.queue, text = old.text, tap = old.tap, period = old.period, items = old.items)
    }
}
