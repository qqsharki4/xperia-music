package icu.xperia.music.plugins

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** Пункт меню трека или экран, который добавил плагин. */
data class PluginButton(val plugin: String, val screen: Boolean, val method: String, val title: String, val hint: String, val icon: String)

/** Дерево интерфейса от плагина. version нужна, чтобы нажатие попало к своему обработчику. */
class PluginTree(val plugin: String, val place: String, val version: Int, val root: JSONObject)

/** Всё, что плагины добавили в интерфейс. Менять только из главного потока. */
object PluginUi {
    val trees = mutableStateMapOf<Pair<String, String>, PluginTree>()
    val buttons = mutableStateListOf<PluginButton>()
    /** Плагины со своим источником текста. */
    @Volatile var singers = emptyList<String>()
    /** Цвета от плагинов: имя из Material 3 и цвет. */
    var colors by mutableStateOf<Map<String, Map<String, Int>>>(emptyMap())
    /** Экран, который плагин попросил открыть. */
    var asked by mutableStateOf<String?>(null)

    fun at(place: String): List<PluginTree> = trees.values.filter { it.place == place }.sortedBy { it.plugin }
}
