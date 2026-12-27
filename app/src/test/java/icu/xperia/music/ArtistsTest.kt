package icu.xperia.music

import icu.xperia.music.data.Artists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistsTest {
    private val a = Artists(listOf("MACAN" to "Один", "Скриптонит" to "Два", "Marlow & June" to "Tidal", "Кино" to "Три (feat. Гость)"))

    @Test fun alone() = assertEquals(listOf("MACAN"), a.of("MACAN"))
    @Test fun comma() {
        assertEquals(listOf("Новый", "Другой"), a.of("Новый, Другой"))
        assertEquals(listOf("Новый", "Другой"), a.of("Новый,Другой"))
        assertEquals(listOf("10,000 Maniacs"), a.of("10,000 Maniacs"))
    }
    @Test fun brackets() = assertEquals(listOf("Имя (RU)"), a.of("Имя (RU)"))
    @Test fun feat() {
        assertEquals(listOf("Кто", "Кто-то"), a.of("Кто feat. Кто-то"))
        assertEquals(listOf("Кто", "Кто-то"), a.of("Кто (ft. Кто-то)"))
        assertEquals(listOf("Кто", "Раз", "Два"), a.of("Кто feat. Раз, Два"))
    }
    @Test fun guestInTitle() {
        assertEquals(listOf("Кино", "Гость"), a.of("Кино", "Три (feat. Гость)"))
        assertEquals(listOf("Кино", "Раз", "Два"), a.of("Кино", "Три (feat. Раз & Два) [Remix]"))
        assertEquals(listOf("Кино", "Раз"), a.of("Кино", "Три ft. Раз"))
    }
    @Test fun waysToWriteGuest() {
        for (title in listOf("Песня feat. CUPSIZE", "Песня feat CUPSIZE", "Песня feat.CUPSIZE", "Песня ft. CUPSIZE", "Песня ft CUPSIZE", "Песня Feat. CUPSIZE", "Песня (feat. CUPSIZE)", "Песня [ft. CUPSIZE]",
            "Песня (feat CUPSIZE) (Remix)", "Песня feat. CUPSIZE (prod. Кто-то)", "Песня feat. CUPSIZE prod. Кто-то", "Песня feat. CUPSIZE - Remix", "Песня (Remix feat. CUPSIZE)", "Песня при участии CUPSIZE"))
            assertEquals(title, listOf("Кино", "CUPSIZE"), a.of("Кино", title))
        assertEquals(listOf("Кино"), a.of("Кино", "Live at Ft Worth"))
        assertEquals(listOf("Кино"), a.of("Кино", "Defeat the enemy"))
    }
    @Test fun bandStaysWhole() = assertEquals(listOf("Marlow & June"), a.of("Marlow & June"))
    @Test fun pairOfKnownSplits() {
        assertEquals(listOf("Скриптонит", "Незнакомец"), a.of("Скриптонит & Незнакомец"))
        assertEquals(listOf("Незнакомец", "macan"), a.of("Незнакомец x macan"))
        assertEquals(listOf("MACAN", "Скриптонит"), a.of("MACAN/Скриптонит"))
    }
    @Test fun trickyNames() {
        assertEquals(listOf("Tyler, The Creator"), a.of("Tyler, The Creator"))
        assertEquals(listOf("Earth, Wind & Fire"), a.of("Earth, Wind & Fire"))
        assertEquals(listOf("AC/DC"), a.of("AC/DC"))
        assertEquals(listOf("Lil Nas X"), a.of("Lil Nas X"))
        assertEquals(listOf("Craft"), a.of("Craft", "Left Alone"))
    }
    @Test fun has() {
        assertTrue(a.has("скриптонит", "MACAN, Скриптонит", ""))
        assertFalse(a.has("Скрип", "Скриптонит", ""))
    }
    @Test fun noTwice() = assertEquals(listOf("Кино", "Гость"), a.of("Кино, Гость", "Три (feat. гость)"))
}
