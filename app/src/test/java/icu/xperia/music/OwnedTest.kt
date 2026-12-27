package icu.xperia.music

import icu.xperia.music.data.Owned
import icu.xperia.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnedTest {
    private fun track(id: String, title: String, artist: String, sec: Int, size: Long) = Track(0, 1, 1, title, artist, sec, "", id, "", "", size, 0)
    private val mine = track("a", "Занозы", "Мистер Модератор, Сода Лав", 150, 5_000_000)
    private val owned = Owned(listOf(mine))

    @Test fun sameFile() = assertEquals(mine, owned.find(track("a", "Другая подпись", "Кто угодно", 10, 1)))
    @Test fun sameFileUploadedAgain() = assertEquals(mine, owned.find(track("z", "занозы", "МИСТЕР МОДЕРАТОР, СОДА ЛАВ", 150, 5_000_000)))
    @Test fun versionWithoutGuest() = assertNull(owned.find(track("z", "Занозы", "Мистер Модератор", 150, 5_000_000)))
    @Test fun otherFileSameNames() = assertNull(owned.find(track("z", "Занозы", "Мистер Модератор, Сода Лав", 150, 4_900_000)))
    @Test fun linkInsteadOfFile() {
        assertEquals(mine, owned.find(track("z", "Занозы", "Мистер Модератор, Сода Лав", 151, 0)))
        assertNull(owned.find(track("z", "Занозы", "Мистер Модератор, Сода Лав", 170, 0)))
    }
    @Test fun onlyNames() {
        assertEquals(mine, owned.find("Занозы", "Мистер Модератор, Сода Лав"))
        assertNull(owned.find("Занозы", "Мистер Модератор"))
        assertNull(owned.find("...", ""))
    }
}
