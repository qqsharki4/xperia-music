package icu.xperia.music

import icu.xperia.music.widget.Keys
import icu.xperia.music.widget.WidgetLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLookTest {
    @Test fun survivesSaving() = WidgetLook.STYLES.forEach { (_, l) ->
        val mine = l.copy(buttons = setOf("repeat"), items = listOf("list/5", "shuffle"), hue = -1, queue = false)
        assertEquals(mine, WidgetLook.read(mine.write()))
    }

    @Test fun garbage() {
        assertNull(WidgetLook.read(null)); assertNull(WidgetLook.read("{"))
        assertEquals(WidgetLook(), WidgetLook.read("{}"))
        assertEquals(100, WidgetLook.read("""{"alpha":900}""")!!.alpha)
    }

    /** Кнопок помещается столько, сколько влезает, но «играть» есть всегда. */
    @Test fun buttonsFit() {
        val all = WidgetLook.BUTTONS.map { it.first }.toSet()
        assertEquals(listOf("play"), Keys.fit(all, 60f))
        assertEquals(listOf("play", "next"), Keys.fit(all, 110f))
        assertEquals(listOf("previous", "play", "next"), Keys.fit(all, 160f))
        assertEquals(8, Keys.fit(all, 500f).size)
        assertEquals(listOf("play"), Keys.fit(emptySet(), 500f))
        assertTrue(Keys.width(Keys.fit(all, 240f).size) <= 240f)
    }
}
