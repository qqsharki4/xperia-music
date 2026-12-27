package icu.xperia.music

import icu.xperia.music.data.ArtworkWeb
import icu.xperia.music.data.ArtworkWeb.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ArtworkTest {
    private fun song(title: String, artist: String, seconds: Int, url: String = "https://x/$artist") = Song(title, artist, seconds.toDouble(), url)

    @Test fun letters() {
        assertEquals("fortuna812", ArtworkWeb.letters("ФОРТУНА 812"))
        assertEquals("schukayuyaehzhch", ArtworkWeb.letters("Щука, юя эх ж ч!"))
        assertEquals("obekt", ArtworkWeb.letters("Объект"))
    }

    @Test fun picksOwnSong() {
        val found = listOf(song("порезы на руках", "Другой", 144), song("порезы на руках", "FORTUNA 812", 143), song("порезы на руках", "FORTUNA 812", 190, "https://x/remix"))
        assertEquals("https://x/FORTUNA 812", ArtworkWeb.pick(found, "порезы на руках", "elox1m, ФОРТУНА 812", 144)?.url)
        assertNull(ArtworkWeb.pick(found, "порезы на руках", "Кто-то ещё", 144))
        assertNull(ArtworkWeb.pick(found, "другая песня", "FORTUNA 812", 144))
        assertNull(ArtworkWeb.pick(listOf(song("Песня", "Кино", 100, "")), "Песня", "Кино", 100))
    }

    /** Настоящие базы, идёт отдельным необязательным шагом. */
    @Test fun live() {
        assumeTrue(System.getenv("LIVE_LYRICS") == "1")
        val songs = listOf(Triple("порезы на руках", "ФОРТУНА 812", 144), Triple("я ненавижу себя", "ink street 101", 186), Triple("Группа крови", "Кино", 284), Triple("Нон стоп", "Пошлая Молли", 213), Triple("bad guy", "Billie Eilish", 194))
        val got = songs.count { (title, artist, seconds) ->
            val r = runCatching { ArtworkWeb.find(title, artist, seconds) }
            println("LIVE cover $artist - $title: ${r.exceptionOrNull() ?: r.getOrNull()?.size}")
            (r.getOrNull()?.size ?: 0) > 20_000
        }
        println("LIVE covers $got of ${songs.size}")
        assertTrue(got >= 3)
    }
}
