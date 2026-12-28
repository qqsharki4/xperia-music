package icu.xperia.music.data

import java.util.Locale

/** Страна для входа по номеру. mask: как принято писать номер, # это цифра. */
data class Country(val iso: String, val code: String, val mask: String) {
    val name: String = Locale("", iso).getDisplayCountry(Locale("ru")).ifEmpty { iso }
    val flag: String get() = iso.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** Коды стран. Таблица лежит в assets/countries.txt: страна;код;вид номера. Главная страна кода идёт первой. */
class Phones(table: String) {
    val all: List<Country> = table.lines().filter { it.isNotBlank() }.map { line -> line.trim().split(';').let { Country(it[0], it[1], it[2]) } }

    fun byIso(iso: String): Country? = all.find { it.iso.equals(iso, true) }
    fun byCode(code: String): Country? = all.find { it.code == code }

    /** Есть ли коды длиннее, которые так начинаются: тогда рано переходить к номеру. */
    fun longer(code: String) = all.any { it.code.length > code.length && it.code.startsWith(code) }

    /** Делит полный номер на страну и остаток. */
    fun split(digits: String): Pair<Country, String>? = (3 downTo 1).firstNotNullOfOrNull { n ->
        if (digits.length < n) null else byCode(digits.take(n))?.let { c ->
            val rest = digits.drop(n)
            // У России и Казахстана общий код, казахстанские номера начинаются с 6 и 7
            (if (c.code == "7" && rest.firstOrNull() in setOf('6', '7')) byIso("KZ") ?: c else c) to rest
        }
    }

    companion object {
        /** Номер так, как его пишут в стране. Лишние цифры дописываются в конец. */
        fun format(digits: String, mask: String): String {
            val out = StringBuilder(); var i = 0
            for (m in mask) { if (i >= digits.length) break; if (m == '#') out.append(digits[i++]) else out.append(m) }
            return out.toString().trimEnd() + digits.drop(i)
        }

        /** Сколько места ещё ждёт цифр: «### ##» после двух цифр это «# ##». */
        fun rest(count: Int, mask: String): String {
            var left = count; var i = 0
            while (i < mask.length && left > 0) if (mask[i++] == '#') left--
            return if (left > 0) "" else mask.substring(i)
        }
    }
}
