package icu.xperia.music

import icu.xperia.music.data.Album
import icu.xperia.music.data.ArtistLook
import icu.xperia.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistLookTest {
    private fun track(name: String) = Track(0, 1, name.hashCode().toLong(), name, "Кто", 100, "", "u$name", "", "", 0, 0)
    private val all = listOf("A", "B", "C", "D", "E", "F").map(::track) // от новых к старым
    private fun album(title: String, vararg at: Int) = Album(title, title, "Кто", at.map { all[it] })
    private val albums = listOf(album("плёнка", 2, 3, 5), album("Берег", 1, 4), album("Ярко", 0))
    private fun order(by: Int) = ArtistLook(order = by).sort(albums, all).map { it.title }

    @Test fun orders() {
        assertEquals(listOf("плёнка", "Берег", "Ярко"), order(ArtistLook.COUNT))
        assertEquals(listOf("Ярко", "Берег", "плёнка"), order(ArtistLook.FRESH))
        assertEquals(listOf("Берег", "плёнка", "Ярко"), order(ArtistLook.NAME))
    }
}
