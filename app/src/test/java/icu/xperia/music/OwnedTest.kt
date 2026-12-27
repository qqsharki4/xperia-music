package icu.xperia.music

import icu.xperia.music.data.Owned
import icu.xperia.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnedTest {
    private fun track(id: String, title: String, artist: String, sec: Int) = Track(0, 1, 1, title, artist, sec, "", id, "", "", 0, 0)
    private val mine = track("a", "Порезы на руках", "Фортуна 812", 150)
    private val owned = Owned(listOf(mine, track("b", "Ещё раз", "Кто-то, Другой", 200)))

    @Test fun sameFile() = assertEquals(mine, owned.find(track("a", "Другая подпись", "Кто угодно", 10)))
    @Test fun otherFileSameSong() = assertEquals(mine, owned.find(track("z", "порезы на руках", "ФОРТУНА 812", 151)))
    @Test fun oneOfArtists() = assertEquals("b", owned.find(track("z", "Еще раз", "Другой", 0))?.uniqueId)
    @Test fun noDuration() = assertEquals(mine, owned.find("Порезы на руках", "Фортуна 812 · 2:30"))
    @Test fun otherLength() = assertNull(owned.find(track("z", "Порезы на руках", "Фортуна 812", 190)))
    @Test fun remix() = assertNull(owned.find(track("z", "Порезы на руках (Remix)", "Фортуна 812", 150)))
    @Test fun otherArtist() = assertNull(owned.find(track("z", "Порезы на руках", "Кавер", 150)))
    @Test fun emptyNames() = assertNull(owned.find("...", "", 0))
}
