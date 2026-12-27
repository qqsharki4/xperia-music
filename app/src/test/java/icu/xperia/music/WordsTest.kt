package icu.xperia.music

import icu.xperia.music.data.matches
import icu.xperia.music.data.searchTerms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    @Test fun empty() = assertTrue(searchTerms("  ").isEmpty())
    @Test fun latin() = assertEquals(listOf("neon"), searchTerms(" Neon "))
    @Test fun translit() = assertEquals(listOf("порезы", "porezy"), searchTerms("Порезы"))
    @Test fun findsBoth() {
        assertEquals(listOf(0..5), matches("Порезы на руках", searchTerms("порезы")))
        assertEquals(listOf(0..5), matches("Porezy na rukah", searchTerms("порезы")))
    }
    @Test fun several() = assertEquals(listOf(0..1, 3..4), matches("na na", searchTerms("na")))
    @Test fun nothing() = assertTrue(matches("Tidal", searchTerms("neon")).isEmpty())
}
